package name.ulbricht.albedo.tabs;

import java.nio.charset.Charset;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

import javafx.application.Platform;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;

import name.ulbricht.albedo.Errors;
import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.edit.Fixes;
import name.ulbricht.albedo.core.language.PluginCalls;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.editor.Mark;
import name.ulbricht.albedo.editor.TextEdit;
import name.ulbricht.albedo.spi.CharacterEscaper;
import name.ulbricht.albedo.spi.CommandContext;
import name.ulbricht.albedo.spi.CommandResult;
import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Severity;

import jfx.incubator.scene.control.richtext.TextPos;

/// Changes the text of a document in the background: corrections, formatting, commands of its language and what saving
/// needs. The result replaces the text as one edit, unless the text was edited meanwhile.
final class TextChanges {

    private final TaskService tasks;
    private final BiConsumer<String, Throwable> failed;
    // receives the texts that commands copy
    private Consumer<String> clipboard = TextChanges::copyToSystem;

    /// Creates the changes.
    ///
    /// @param tasks runs the changes
    /// @param failed shows an error with its header
    TextChanges(final TaskService tasks, final BiConsumer<String, Throwable> failed) {
        this.tasks = tasks;
        this.failed = failed;
    }

    /// Applies a correction to the text of a document, as one edit that can be undone, unless the text was edited
    /// since it was checked; the caret goes behind the first change.
    ///
    /// @param tab the document
    /// @param fix the correction, offered for the text as it is now
    /// @return completes on the JavaFX thread with `true` once the text is corrected, `false` if the correction no
    ///     longer fits the text
    CompletableFuture<Boolean> applyFix(final EditorTab tab, final Fix fix) {
        final var editor = tab.editor();
        if (!editor.marksCurrent()) {
            return CompletableFuture.completedFuture(false);
        }
        final var lines = editor.lines();
        return edit(tab, Messages.format("task.fix", tab.name()), lines, () -> {
            final var fixed = Fixes.apply(String.join("\n", lines), fix);
            final var caret = Fixes.caretAfter(fix);
            final var before = fixed.substring(0, Math.min(caret, fixed.length()));
            final var line = (int) before.chars().filter(c -> c == '\n').count();
            return new Fixed(TextEdit.of(lines, fixed), line, before.length() - before.lastIndexOf('\n') - 1);
        }, fixed -> {
            fixed.edit().ifPresent(editor::apply);
            editor.moveTo(fixed.line(), fixed.column());
        }, _ -> Messages.format("error.transform", tab.name()));
    }

    /// A correction to apply on the thread of the user interface, and where the caret goes then.
    private record Fixed(Optional<TextEdit> edit, int line, int column) {
    }

    /// Formats the text of a document with the formatter of its language, in the background; the result
    /// replaces the text as one edit, unless the text was edited meanwhile; it can be undone unless it is
    /// a very large one.
    ///
    /// @param tab the document
    /// @param settings the values of the options of the formatter, with the indentation prescribed for the document
    /// @return completes with `true` once the text is formatted, `false` if the language has no formatter or
    ///     the text could not be formatted
    CompletableFuture<Boolean> format(final EditorTab tab, final FormatSettings settings) {
        final var formatter = tab.document().language().language().flatMap(PluginCalls::formatter);
        if (formatter.isEmpty()) {
            return CompletableFuture.completedFuture(false);
        }
        return transform(tab, Messages.format("task.format", tab.name()),
                text -> formatter.get().format(text, settings));
    }

    /// Formats the text of a document while it is saved, like [#format(EditorTab, FormatSettings)], but the selection
    /// and the focus stay. A text that cannot be formatted, usually because it is not valid yet, stays as it is without
    /// a message, since it is saved all the same.
    ///
    /// @param tab the document
    /// @param formatter the formatter
    /// @param settings the values of the options of the formatter, with the indentation prescribed for the document
    /// @return completes on the JavaFX thread with `false` if the text was edited meanwhile and is not formatted
    CompletableFuture<Boolean> formatAside(final EditorTab tab, final Formatter formatter,
            final FormatSettings settings) {
        return transformAside(tab, Messages.format("task.format", tab.name()),
                text -> PluginCalls.call(formatter, "format", () -> {
                    try {
                        return formatter.format(text, settings);
                    } catch (FormatException _) {
                        return text;
                    }
                }, text));
    }

    /// Runs a command of the language of a document, in the background, with the text, the caret and the selection
    /// the document has now. A new text replaces the text as one edit; it can be undone unless it is a very
    /// large one. A text for the clipboard is put there. Neither happens if the text was edited meanwhile. If
    /// the command cannot work on the text, its message is shown and the caret moves to where it failed.
    ///
    /// @param tab the document
    /// @param command the command
    /// @return completes with `true` once the text is changed or the clipboard filled, `false` if the command failed
    ///     or the text was edited meanwhile
    CompletableFuture<Boolean> run(final EditorTab tab, final LanguageCommand command) {
        final var editor = tab.editor();
        final var lines = editor.lines();
        final var area = editor.area();
        final var selection = area.getSelection();
        final var caret = offset(lines, area.getCaretPosition());
        final var start = selection == null ? caret : offset(lines, selection.getMin());
        final var end = selection == null ? caret : offset(lines, selection.getMax());
        return edit(tab, command.displayName(), lines, () -> {
            final var text = String.join("\n", lines);
            final var result = Objects.requireNonNull(
                    command.action().run(new CommandContext(text, caret, start, end)), "result");
            return switch (result) {
                case CommandResult.Replace(final var replaced) -> new Outcome(TextEdit.of(lines, replaced), null);
                case CommandResult.Copy(final var copied) -> new Outcome(Optional.empty(), copied);
            };
        }, outcome -> {
            if (outcome.copied() != null) {
                this.clipboard.accept(outcome.copied());
            } else {
                outcome.edit().ifPresent(editor::apply);
            }
        }, _ -> Messages.format("error.command", command.displayName(), tab.name()));
    }

    /// What a command leaves to do on the thread of the user interface: an edit of the text or a text for the
    /// clipboard.
    private record Outcome(Optional<TextEdit> edit, String copied) {
    }

    /// Returns the index of a position in the text that the lines make, joined with `\n`; the start without a
    /// position.
    private static int offset(final List<String> lines, final TextPos position) {
        if (position == null) {
            return 0;
        }
        var offset = 0;
        final var line = Math.min(position.index(), lines.size() - 1);
        for (var i = 0; i < line; i++) {
            offset += lines.get(i).length() + 1;
        }
        return offset + Math.min(position.offset(), lines.isEmpty() ? 0 : lines.get(line).length());
    }

    /// Puts texts on the clipboard in place of the system clipboard, for tests.
    ///
    /// @param target receives every text a command copies
    void clipboard(final Consumer<String> target) {
        this.clipboard = target;
    }

    /// Changes the text of a document, as one edit; it can be undone unless it is a very large one.
    CompletableFuture<Boolean> transform(final EditorTab tab, final String title, final Change change) {
        return transform(tab, title, change, tab.editor()::apply);
    }

    /// Changes the text of a document like [#transform(EditorTab, String, Change)], but while it is saved: the
    /// selection and the focus stay.
    CompletableFuture<Boolean> transformAside(final EditorTab tab, final String title, final Change change) {
        return transform(tab, title, change, tab.editor()::applyAside);
    }

    private CompletableFuture<Boolean> transform(final EditorTab tab, final String title, final Change change,
            final Consumer<TextEdit> apply) {
        final var lines = tab.editor().lines();
        // the lines are compared in the background, so only the lines that differ reach the editor
        return edit(tab, title, lines, () -> TextEdit.of(lines, change.apply(String.join("\n", lines))),
                edit -> edit.ifPresent(apply),
                error -> Messages.format(error instanceof FormatException ? "error.format" : "error.transform",
                        tab.name()));
    }

    /// Works on the text of a document in the background and uses the result on the JavaFX thread, unless the text
    /// was edited meanwhile: then the result belongs to a text that is gone. An error is shown.
    ///
    /// @param tab the document
    /// @param title the name of the task
    /// @param lines the lines of the text as it is now, which the work uses
    /// @param work finds the result, in the background
    /// @param use uses the result
    /// @param header gives the header for an error
    /// @return completes on the JavaFX thread with `true` once the result is used
    private <T> CompletableFuture<Boolean> edit(final EditorTab tab, final String title, final List<String> lines,
            final Callable<T> work, final Consumer<T> use, final Function<Throwable, String> header) {
        final var editor = tab.editor();
        final var version = editor.version();
        return this.tasks.run(title, work).result().handleAsync((result, error) -> {
            if (error != null) {
                final var cause = Errors.cause(error);
                if (cause instanceof final FormatException problem && editor.version() == version) {
                    moveTo(tab, lines, problem);
                }
                this.failed.accept(header.apply(cause), cause);
                return false;
            }
            if (editor.version() != version) {
                return false;
            }
            use.accept(result);
            return true;
        }, Platform::runLater);
    }

    /// Escapes the characters a charset cannot hold, as one edit; it can be undone unless it is a very
    /// large one.
    CompletableFuture<Boolean> escape(final EditorTab tab, final CharacterEscaper escaper,
            final Charset charset) {
        return transformAside(tab, Messages.format("task.escape", tab.name()),
                text -> escaper.escape(text, charset.newEncoder()));
    }

    /// A change of a whole text that may fail.
    @FunctionalInterface
    interface Change {

        String apply(String text) throws Exception;
    }

    /// Moves the caret to where a text could not be formatted or changed.
    private static void moveTo(final EditorTab tab, final List<String> lines, final FormatException problem) {
        if (problem.offset() >= 0) {
            Mark.of(List.of(new Diagnostic(problem.offset(), 0, Severity.ERROR, problem.getMessage())), lines)
                    .stream().findFirst()
                    .ifPresent(mark -> tab.editor().moveTo(mark.line(), mark.start()));
        }
    }

    private static void copyToSystem(final String text) {
        final var content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
    }
}
