package name.ulbricht.albedo.tabs;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javafx.application.Platform;

import name.ulbricht.albedo.core.language.PluginCalls;
import name.ulbricht.albedo.core.outline.OutlineIndex;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.validation.DiskTexts;
import name.ulbricht.albedo.core.validation.FolderContext;
import name.ulbricht.albedo.editor.EditorView;
import name.ulbricht.albedo.editor.Mark;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.ValidationContext;

/// Checks the open documents and finds their structure, in the background and one look at a document at a time. A
/// document that was compared with other files in its folder is checked again when one of them changes.
final class DocumentAnalysis {

    private static final Executor FX = Platform::runLater;

    private final TaskService tasks;
    // the files a validator compares with, read as a document of them would be read
    private final DiskTexts diskTexts;
    private final Supplier<List<EditorTab>> tabs;
    // the documents being checked in the background, and those to check again once that is done
    private final Set<EditorTab> validating = new HashSet<>();
    private final Set<EditorTab> validateAgain = new HashSet<>();
    // what waits for the marks of a document to fit its text again, run once its next check is done
    private final Map<EditorTab, List<Runnable>> checked = new HashMap<>();
    // the documents whose structure is being found in the background, and those to look at again once that is done
    private final Set<EditorTab> outlining = new HashSet<>();
    private final Set<EditorTab> outlineAgain = new HashSet<>();
    // the documents whose last check compared them with other files in their folder, with the names of the files read
    private final Map<EditorTab, Set<String>> comparing = new HashMap<>();

    /// Creates the analysis.
    ///
    /// @param tasks runs the validators and outliners
    /// @param diskTexts reads the files a validator compares with
    /// @param tabs gives the open documents
    DocumentAnalysis(final TaskService tasks, final DiskTexts diskTexts, final Supplier<List<EditorTab>> tabs) {
        this.tasks = tasks;
        this.diskTexts = diskTexts;
        this.tabs = tabs;
    }

    /// Checks the text of a document and finds its structure, both in the background.
    void analyse(final EditorTab tab) {
        // both read the same lines, which are copied on the JavaFX thread: once is enough
        final var lines = new TextLines(tab.editor());
        validate(tab, lines);
        outline(tab, lines);
    }

    /// The lines of a document as they are now, copied the first time they are needed.
    private static final class TextLines {

        private final EditorView editor;
        private List<String> lines;

        TextLines(final EditorView editor) {
            this.editor = editor;
        }

        List<String> get() {
            if (this.lines == null) {
                this.lines = this.editor.lines();
            }
            return this.lines;
        }
    }

    /// Finds the structure of the text of a document in the background with the outliner of its language, unless
    /// the text was edited meanwhile. An outliner that fails leaves the structure empty and not complete.
    private void outline(final EditorTab tab, final TextLines text) {
        final var editor = tab.editor();
        final var choice = tab.document().language();
        final var language = choice.language();
        final var outliner = language.flatMap(PluginCalls::outliner);
        if (outliner.isEmpty()) {
            tab.outline(OutlineIndex.EMPTY);
            return;
        }
        if (!tab.outlineProperty().get().available()) {
            // the language has just got an outliner: its structure is on its way
            tab.outline(OutlineIndex.PENDING);
        }
        if (!this.outlining.add(tab)) {
            // one look at a document at a time: the next one starts when the running one is done
            this.outlineAgain.add(tab);
            return;
        }
        final var version = editor.version();
        final var lines = text.get();
        final var module = language.get();
        this.tasks.submit(() -> PluginCalls.call(module, "outline",
                () -> OutlineIndex.of(outliner.get().outline(String.join("\n", lines)), outliner.get(), lines),
                OutlineIndex.of(new Outline(List.of(), false), _ -> Outline.EMPTY, lines)))
                .whenCompleteAsync((index, _) -> {
                    this.outlining.remove(tab);
                    if (index != null && editor.version() == version && choice.equals(tab.document().language())
                            && this.tabs.get().contains(tab)) {
                        tab.outline(index);
                    }
                    if (this.outlineAgain.remove(tab) && this.tabs.get().contains(tab)) {
                        outline(tab, new TextLines(editor));
                    }
                }, FX);
    }

    /// Checks the text of a document in the background with the validator of its language and marks the
    /// problems, unless the text was edited meanwhile. A validator that fails finds none.
    private void validate(final EditorTab tab) {
        validate(tab, new TextLines(tab.editor()));
    }

    /// Checks the text of a document as [#validate(EditorTab)] does, with its lines taken once for more work.
    private void validate(final EditorTab tab, final TextLines text) {
        final var editor = tab.editor();
        final var language = tab.document().language();
        final var validator = language.language().flatMap(PluginCalls::validator);
        if (validator.isEmpty()) {
            editor.marks(List.of());
            runChecked(tab);
            return;
        }
        if (!this.validating.add(tab)) {
            // one check of a document at a time: the next one starts when the running one is done
            this.validateAgain.add(tab);
            return;
        }
        final var version = editor.version();
        final var lines = text.get();
        final var context = tab.document().path().map(this::folderContext);
        this.tasks.submit(() -> PluginCalls.call(validator.get(), "validate",
                () -> Mark.of(validator.get().validate(String.join("\n", lines),
                        context.map(ValidationContext.class::cast).orElse(ValidationContext.NONE)), lines),
                List.<Mark>of()))
                .whenCompleteAsync((marks, error) -> {
                    this.validating.remove(tab);
                    if (marks != null && editor.version() == version && language.equals(tab.document().language())
                            && this.tabs.get().contains(tab)) {
                        editor.marks(marks);
                        if (context.filter(FolderContext::used).isPresent()) {
                            this.comparing.put(tab, context.get().readNames());
                        } else {
                            this.comparing.remove(tab);
                        }
                    }
                    if (this.validateAgain.remove(tab) && this.tabs.get().contains(tab)) {
                        validate(tab);
                    }
                    if (!this.validating.contains(tab)) {
                        // no other check follows: what waits for this one learns whether the marks fit now
                        runChecked(tab);
                    }
                }, FX);
    }

    /// Runs what waits for the next check of a document.
    private void runChecked(final EditorTab tab) {
        final var waiting = this.checked.remove(tab);
        if (waiting != null) {
            waiting.forEach(Runnable::run);
        }
    }

    /// Returns the corrections offered at the caret of a document. If the text was edited since its last check, it
    /// is checked now, and the corrections follow from the new marks; if it is edited again meanwhile, there are
    /// none.
    ///
    /// @param tab the document
    /// @return completes on the JavaFX thread with the corrections, empty if there are none
    CompletableFuture<List<Fix>> fixesAtCaret(final EditorTab tab) {
        final var editor = tab.editor();
        if (editor.marksCurrent()) {
            return CompletableFuture.completedFuture(editor.fixesAtCaret());
        }
        final var result = new CompletableFuture<List<Fix>>();
        this.checked.computeIfAbsent(tab, _ -> new ArrayList<>())
                .add(() -> result.complete(editor.marksCurrent() ? editor.fixesAtCaret() : List.of()));
        validate(tab);
        return result;
    }

    /// Returns what a validator may know about the folder of a file: the other files there, and the lines of the
    /// documents open there at this moment, which count instead of their files.
    private FolderContext folderContext(final Path file) {
        final var own = file.toAbsolutePath().normalize();
        final var open = new HashMap<String, List<String>>();
        for (final var other : this.tabs.get()) {
            other.document().path().map(path -> path.toAbsolutePath().normalize())
                    .filter(path -> !path.equals(own) && path.getParent().equals(own.getParent()))
                    .ifPresent(path -> open.put(path.getFileName().toString(), other.editor().lines()));
        }
        return new FolderContext(own, open, this.diskTexts);
    }

    /// Checks again the documents in the folder of a document whose last check read its file, since its text changed:
    /// it was edited, read again or saved.
    void validateNeighbours(final EditorTab tab) {
        tab.document().path().ifPresent(file -> {
            final var name = String.valueOf(file.getFileName());
            validateNeighbours(file.getParent(), Optional.of(tab), read -> read.contains(name));
        });
    }

    /// Checks again every document that was compared with the files of a folder, since files there may have
    /// appeared, gone, been renamed or changed on the disk.
    ///
    /// @param folder the folder
    /// @param changed the document that caused it and need not be checked again, if it is one
    void validateFolder(final Path folder, final Optional<EditorTab> changed) {
        validateNeighbours(folder, changed, _ -> true);
    }

    private void validateNeighbours(final Path folder, final Optional<EditorTab> changed,
            final Predicate<Set<String>> affected) {
        List.copyOf(this.comparing.entrySet()).stream()
                .filter(entry -> affected.test(entry.getValue()))
                .map(Map.Entry::getKey)
                .filter(tab -> changed.filter(tab::equals).isEmpty() && this.tabs.get().contains(tab))
                .filter(tab -> isIn(tab, folder))
                .forEach(this::validate);
    }

    /// Checks again what was compared with the files of a folder whose content changed on the disk.
    ///
    /// @param folder the folder
    void changedOnDisk(final Path folder) {
        // a file may have changed without a new time or size
        this.diskTexts.forget(folder);
        validateFolder(folder, Optional.empty());
    }

    /// Forgets a document that was closed.
    ///
    /// @param tab the document, no longer one of the open ones
    void closed(final EditorTab tab) {
        this.comparing.remove(tab);
        // what waits for a check of the document learns that its marks no longer count
        runChecked(tab);
        tab.document().path().map(Path::getParent).ifPresent(folder -> {
            // the file counts again instead of the text that was not saved, if it is still there
            validateFolder(folder, Optional.empty());
            if (this.tabs.get().stream().noneMatch(other -> isIn(other, folder))) {
                this.diskTexts.forget(folder);
            }
        });
    }

    private static boolean isIn(final EditorTab tab, final Path folder) {
        final var target = folder.toAbsolutePath().normalize();
        return tab.document().path().filter(file -> target.equals(file.toAbsolutePath().normalize().getParent()))
                .isPresent();
    }
}
