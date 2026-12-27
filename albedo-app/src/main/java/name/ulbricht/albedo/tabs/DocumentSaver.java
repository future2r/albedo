package name.ulbricht.albedo.tabs;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Function;

import javafx.application.Platform;

import name.ulbricht.albedo.Errors;
import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.io.DocumentWriter;
import name.ulbricht.albedo.core.io.TextFile;
import name.ulbricht.albedo.core.io.UnmappableException;
import name.ulbricht.albedo.core.language.PluginCalls;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.editor.EditorView;
import name.ulbricht.albedo.spi.CharacterEscaper;

/// Writes the text of a document to a file in the background and brings the document up to date with what the file
/// holds then. The user may go on typing meanwhile.
final class DocumentSaver {

    private static final Executor FX = Platform::runLater;

    private final TaskService tasks;
    private final TextChanges changes;
    private final DocumentAnalysis analysis;
    private final Questions questions;
    private final BiConsumer<EditorTab, Optional<Path>> renamed;

    /// Creates the saver.
    ///
    /// @param tasks runs the writing
    /// @param changes escapes characters in the text
    /// @param analysis checks what was saved
    /// @param questions asks about characters that cannot be saved, and shows errors
    /// @param renamed told about a document that was saved in another file, with its file before
    DocumentSaver(final TaskService tasks, final TextChanges changes, final DocumentAnalysis analysis,
            final Questions questions, final BiConsumer<EditorTab, Optional<Path>> renamed) {
        this.tasks = tasks;
        this.changes = changes;
        this.analysis = analysis;
        this.questions = questions;
        this.renamed = renamed;
    }

    /// Writes a document to a file, which is the file of the document then. If the charset cannot hold a character,
    /// the user decides what to do.
    ///
    /// @param tab the document
    /// @param file the file
    /// @return completes on the JavaFX thread with `true` once it is saved, `false` if the user cancelled, saving
    ///     failed or the document was renamed meanwhile
    CompletableFuture<Boolean> save(final EditorTab tab, final Path file) {
        return write(tab, file, Unmappable.ASK);
    }

    private CompletableFuture<Boolean> write(final EditorTab tab, final Path file, final Unmappable unmappable) {
        final var snapshot = Snapshot.of(tab);
        // only the lines are collected here; joining them takes long for a large text and is left to the task
        final var lines = tab.editor().lines();
        tab.writing(true);
        return this.tasks.run(Messages.format("task.save", tab.name()), () -> {
            final var text = String.join("\n", lines);
            final var saved = DocumentWriter.write(file,
                    new TextFile(text, snapshot.encoding(), snapshot.separator()),
                    unmappable == Unmappable.SUBSTITUTE);
            return new Written(saved.equals(text) ? null : saved, Files.getLastModifiedTime(file));
        }).result().handleAsync((written, error) -> {
            tab.writing(false);
            return error == null ? written(tab, file, snapshot, written) : failed(tab, file, unmappable, error);
        }, FX).thenCompose(Function.identity());
    }

    private CompletableFuture<Boolean> written(final EditorTab tab, final Path file, final Snapshot snapshot,
            final Written written) {
        final var document = tab.document();
        final var editor = tab.editor();
        if (!document.path().equals(snapshot.path())) {
            // the file was renamed meanwhile: the document stays where it is now, with its changes
            tab.update();
            return CompletableFuture.completedFuture(false);
        }
        document.savedAs(file);
        document.modifiedTime(written.time());
        // the file holds this document now: a change on the disk noticed before is overwritten
        tab.hideChanged();
        if (!document.path().equals(snapshot.path())) {
            this.renamed.accept(tab, snapshot.path());
        }
        this.analysis.validateNeighbours(tab);
        // a text that was edited while it was saved differs from the file and stays modified
        final var edited = editor.version() != snapshot.version();
        if (written.substitutes() == null) {
            // a line separator or byte order mark chosen meanwhile is not in the file yet
            if (document.lineSeparator() == snapshot.separator()
                    && document.encoding().equals(snapshot.encoding())) {
                editor.saved(snapshot.state());
            }
        } else if (!edited) {
            tab.update();
            return showSubstitutes(tab, snapshot, written.substitutes());
        }
        tab.update();
        return CompletableFuture.completedFuture(true);
    }

    // the file holds substitutes: show them, so the editor shows what was saved; the model is built in the background,
    // and only if the text was still not edited meanwhile
    private CompletableFuture<Boolean> showSubstitutes(final EditorTab tab, final Snapshot snapshot,
            final String text) {
        return this.tasks.submit(() -> EditorView.model(text)).thenApplyAsync(model -> {
            if (tab.editor().version() == snapshot.version()) {
                tab.editor().showFile(model);
                this.analysis.analyse(tab);
                this.analysis.validateNeighbours(tab);
                tab.update();
            }
            return true;
        }, FX);
    }

    private CompletableFuture<Boolean> failed(final EditorTab tab, final Path file, final Unmappable unmappable,
            final Throwable error) {
        if (Errors.cause(error) instanceof final UnmappableException problem) {
            return askUnmappable(tab, file, unmappable, problem);
        }
        this.questions.failed(Messages.format("error.save", file), error);
        return CompletableFuture.completedFuture(false);
    }

    private CompletableFuture<Boolean> askUnmappable(final EditorTab tab, final Path file,
            final Unmappable unmappable, final UnmappableException problem) {
        final var escaper = unmappable == Unmappable.ASK_AFTER_ESCAPING ? Optional.<CharacterEscaper>empty()
                : tab.document().language().language().flatMap(PluginCalls::escaper);
        final var action = escaper.flatMap(found -> PluginCalls.call(found, "actionName",
                () -> Optional.of(found.actionName()), Optional.empty()));
        return switch (this.questions.askUnmappable(tab, problem, action)) {
            case SUBSTITUTE -> write(tab, file, Unmappable.SUBSTITUTE);
            case ESCAPE -> this.changes.escape(tab, escaper.orElseThrow(), problem.charset())
                    .thenCompose(done -> done ? write(tab, file, Unmappable.ASK_AFTER_ESCAPING)
                            : CompletableFuture.completedFuture(false));
            case CANCEL -> CompletableFuture.completedFuture(false);
        };
    }

    /// What happens to characters the charset cannot hold.
    private enum Unmappable {
        /// The user decides.
        ASK,
        /// The user decides, but the language escaped the text already, so what is left cannot be escaped.
        ASK_AFTER_ESCAPING,
        /// Substitutes are written for them.
        SUBSTITUTE
    }

    /// A document at the moment its text is taken to be saved.
    ///
    /// @param path the file of the document
    /// @param encoding the encoding it is saved in
    /// @param separator the line separator it is saved with
    /// @param version the version of the text
    /// @param state the state of the text in its history
    private record Snapshot(Optional<Path> path, Encoding encoding, LineSeparator separator, long version,
            long state) {

        static Snapshot of(final EditorTab tab) {
            final var document = tab.document();
            return new Snapshot(document.path(), document.encoding(), document.lineSeparator(),
                    tab.editor().version(), tab.editor().state());
        }
    }

    /// A file that was written, with the time it was last modified.
    ///
    /// @param substitutes the text as the file holds it now, if it differs from the text of the editor because
    /// characters were replaced; otherwise `null`
    /// @param time the time of the last modification, taken after writing
    private record Written(String substitutes, FileTime time) {
    }
}
