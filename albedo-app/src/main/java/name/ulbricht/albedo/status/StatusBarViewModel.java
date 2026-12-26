package name.ulbricht.albedo.status;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.value.ObservableValue;
import javafx.util.Subscription;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.language.LanguageChoice;
import name.ulbricht.albedo.core.language.PluginCalls;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.text.Bom;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.editor.Mark;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.tabs.EditorTab;
import name.ulbricht.albedo.tabs.EditorTabs;
import name.ulbricht.albedo.tabs.Indent;

import jfx.incubator.scene.control.richtext.CodeArea;
import jfx.incubator.scene.control.richtext.SelectionSegment;
import jfx.incubator.scene.control.richtext.TextPos;

/// The view model of the status bar: the running tasks, a notice, and what describes the selected document — the
/// problems marked in it, the position of the caret, the line separator, the encoding and the language. Each field
/// but the position has a menu, described by [MenuEntry] objects.
final class StatusBarViewModel {

    /// How many problems the menu of the marks lists.
    static final int LISTED = 20;

    /// The numbers of spaces the menu of the indentation offers.
    static final List<Integer> SPACES = List.of(2, 4, 8);

    private final EditorTabs tabs;
    private final TaskStatus tasks;
    private final ObservableValue<EditorTab> selected;
    private final ObservableValue<List<Mark>> marks;
    private final ReadOnlyStringWrapper position = new ReadOnlyStringWrapper(this, "position", "");
    private final ReadOnlyStringWrapper separator = new ReadOnlyStringWrapper(this, "separator", "");
    private final ReadOnlyStringWrapper notice = new ReadOnlyStringWrapper(this, "notice", "");
    private Runnable noticeAction = () -> { };
    // shows the problems of every open document
    private Runnable problems = () -> { };
    private Subscription editor = Subscription.EMPTY;

    /// Creates the view model.
    ///
    /// @param tabs the open documents
    /// @param tasks the work that runs in the background
    StatusBarViewModel(final EditorTabs tabs, final TaskService tasks) {
        this.tabs = tabs;
        this.tasks = new TaskStatus(tasks);
        this.selected = tabs.selectedProperty();
        this.marks = this.selected.flatMap(tab -> tab.editor().marksProperty()).map(Mark::problems).orElse(List.of());
        this.selected.subscribe(tab -> {
            this.editor.unsubscribe();
            if (tab == null) {
                this.editor = Subscription.EMPTY;
                this.position.set("");
            } else {
                final var area = tab.editor().area();
                this.editor = area.selectionProperty()
                        .subscribe(selection -> this.position.set(position(area, selection)));
            }
            showSeparator();
        });
        this.selected.flatMap(EditorTab::lineSeparatorProperty).subscribe(_ -> showSeparator());
        this.selected.flatMap(EditorTab::mixedSeparatorsProperty).subscribe(_ -> showSeparator());
    }

    /// Returns the running tasks.
    ///
    /// @return the tasks as the status bar shows them
    TaskStatus tasks() {
        return this.tasks;
    }

    /// Whether a document is selected; the fields that describe it are shown only then.
    ///
    /// @return `true` while a document is selected
    ObservableValue<Boolean> documentProperty() {
        return this.selected.map(_ -> true).orElse(false);
    }

    /// Shows a notice after the running tasks; a click on it runs an action.
    ///
    /// @param text the notice
    /// @param action what a click does
    void notice(final String text, final Runnable action) {
        this.noticeAction = action;
        this.notice.set(text);
    }

    /// Names what the last entry of the menu of the marks does.
    ///
    /// @param action shows the problems of every open document
    void onShowProblems(final Runnable action) {
        this.problems = action;
    }

    /// The notice, empty while there is none.
    ///
    /// @return the property
    ReadOnlyStringProperty noticeProperty() {
        return this.notice.getReadOnlyProperty();
    }

    /// Runs the action of the notice; called when the notice is clicked.
    void noticeClicked() {
        this.noticeAction.run();
    }

    /// Whether problems are marked in the selected document.
    ///
    /// @return `true` while there are some
    ObservableValue<Boolean> marksShownProperty() {
        return this.marks.map(list -> !list.isEmpty());
    }

    /// Whether errors are marked in the selected document.
    ///
    /// @return `true` while there are some
    ObservableValue<Boolean> errorsProperty() {
        return this.marks.map(list -> count(list, Severity.ERROR) > 0);
    }

    /// The numbers of errors and warnings in the selected document.
    ///
    /// @return the text of the field
    ObservableValue<String> marksProperty() {
        return this.marks.map(StatusBarViewModel::marks);
    }

    /// The position of the caret in the selected document, with the number of selected characters.
    ///
    /// @return the property
    ReadOnlyStringProperty positionProperty() {
        return this.position.getReadOnlyProperty();
    }

    /// The line separator of the selected document.
    ///
    /// @return the property
    ReadOnlyStringProperty separatorProperty() {
        return this.separator.getReadOnlyProperty();
    }

    /// The encoding of the selected document.
    ///
    /// @return the text of the field
    ObservableValue<String> encodingProperty() {
        return this.selected.flatMap(EditorTab::encodingProperty).map(StatusBarViewModel::encoding).orElse("");
    }

    /// The language of the selected document.
    ///
    /// @return the text of the field
    ObservableValue<String> languageProperty() {
        return this.selected.flatMap(EditorTab::languageProperty).map(StatusBarViewModel::language).orElse("");
    }

    /// How the lines of the selected document are indented.
    ///
    /// @return the text of the field
    ObservableValue<String> indentProperty() {
        return this.selected.flatMap(EditorTab::indentProperty).map(StatusBarViewModel::indent).orElse("");
    }

    /// Whether the indentation of the selected document comes from an EditorConfig file.
    ///
    /// @return `true` if it does
    ObservableValue<Boolean> configuredProperty() {
        return this.selected.flatMap(EditorTab::indentProperty)
                .map(indent -> indent.source() == Indent.Source.EDITOR_CONFIG).orElse(false);
    }

    /// Whether the language of the selected document was only detected from its content.
    ///
    /// @return `true` for a detected language
    ObservableValue<Boolean> detectedProperty() {
        return this.selected.flatMap(EditorTab::languageProperty)
                .map(choice -> choice instanceof LanguageChoice.ByContent).orElse(false);
    }

    /// Moves the caret of the selected document to another line, after asking which.
    void goToLine() {
        Optional.ofNullable(this.selected.getValue()).ifPresent(this.tabs::goToLine);
    }

    /// Returns the menu of the marks: the first problems, each moving the caret to it, and the list of all of them.
    ///
    /// @return the entries
    List<MenuEntry> markEntries() {
        final var tab = this.selected.getValue();
        if (tab == null) {
            return List.of();
        }
        final var all = Mark.problems(tab.editor().marksProperty().get());
        final var entries = new ArrayList<MenuEntry>();
        for (final var mark : all.subList(0, Math.min(LISTED, all.size()))) {
            entries.add(MenuEntry.plain(Messages.format("status.mark", String.valueOf(mark.line() + 1),
                    mark.message()), () -> tab.editor().moveTo(mark.line(), mark.start()))
                    .styled(mark.styleClass()).verbatim());
        }
        entries.add(MenuEntry.separator());
        entries.add(MenuEntry.plain(Messages.get("status.marks.all"), this.problems));
        return entries;
    }

    /// Returns the menu of the line separator, which chooses another one.
    ///
    /// @return the entries
    List<MenuEntry> separatorEntries() {
        final var tab = this.selected.getValue();
        if (tab == null) {
            return List.of();
        }
        return Arrays.stream(LineSeparator.values())
                .map(choice -> MenuEntry.radio(Messages.get("separator." + choice.name().toLowerCase(Locale.ROOT)),
                        choice == tab.lineSeparatorProperty().get() && !tab.mixedSeparatorsProperty().get(),
                        () -> this.tabs.changeLineSeparator(tab, choice)))
                .toList();
    }

    /// Returns the menu of the indentation: the user chooses spaces or tabs for the document or follows the
    /// EditorConfig files and the language again, unless the language fixes the indentation; below, the EditorConfig
    /// properties that apply and their files, each of which it opens.
    ///
    /// @return the entries
    List<MenuEntry> indentEntries() {
        final var tab = this.selected.getValue();
        if (tab == null) {
            return List.of();
        }
        final var current = tab.indentProperty().get();
        final var chosen = current.source() == Indent.Source.USER;
        final var fixed = this.tabs.indentFixed(tab);
        final var entries = new ArrayList<MenuEntry>();
        for (final var spaces : SPACES) {
            final var unit = " ".repeat(spaces);
            entries.add(MenuEntry.radio(Messages.format("menu.indent.spaces", spaces),
                    chosen && current.unit().equals(unit),
                    () -> this.tabs.chooseIndent(tab, Optional.of(unit))).disabled(fixed));
        }
        entries.add(MenuEntry.radio(Messages.get("menu.indent.tabs"), chosen && current.tabs(),
                () -> this.tabs.chooseIndent(tab, Optional.of("\t"))).disabled(fixed));
        entries.add(MenuEntry.radio(Messages.get("menu.indent.follow"), !chosen,
                () -> this.tabs.chooseIndent(tab, Optional.empty())).disabled(fixed));
        entries.add(MenuEntry.separator());
        final var config = tab.document().editorConfig();
        if (config.isEmpty()) {
            entries.add(MenuEntry.plain(Messages.get("menu.indent.none"), () -> { }).disabled(true));
        }
        config.values().forEach((key, value) -> entries.add(MenuEntry.plain(key + " = " + value, () -> { })
                .disabled(true).verbatim()));
        if (!config.sources().isEmpty()) {
            entries.add(MenuEntry.separator());
        }
        for (final var source : config.sources()) {
            entries.add(MenuEntry.plain(Messages.format("menu.indent.open", source),
                    () -> this.tabs.open(List.of(source))).verbatim());
        }
        return entries;
    }

    /// Returns the menu of the encoding, which reopens or saves the document in another charset and switches the
    /// byte order mark.
    ///
    /// @return the entries
    List<MenuEntry> encodingEntries() {
        final var tab = this.selected.getValue();
        if (tab == null) {
            return List.of();
        }
        final var current = tab.encodingProperty().get();
        return List.of(
                MenuEntry.plain(Messages.get("menu.encoding.reopen"), () -> this.tabs.reopenWithEncoding(tab))
                        .disabled(tab.document().path().isEmpty()),
                MenuEntry.plain(Messages.get("menu.encoding.save"), () -> this.tabs.saveWithEncoding(tab)),
                MenuEntry.separator(),
                MenuEntry.check(Messages.get("menu.encoding.bom"), current.bom(),
                        () -> this.tabs.changeByteOrderMark(tab, !current.bom()))
                        .disabled(!Bom.supports(current.charset())));
    }

    /// Returns the menu of the language: plain text and every language, the current one checked; choosing one makes
    /// it the user's choice.
    ///
    /// @return the entries
    List<MenuEntry> languageEntries() {
        final var tab = this.selected.getValue();
        if (tab == null) {
            return List.of();
        }
        final var current = tab.document().language().language();
        final var entries = new ArrayList<MenuEntry>();
        entries.add(languageEntry(tab, Optional.empty(), current));
        if (!this.tabs.languages().isEmpty()) {
            entries.add(MenuEntry.separator());
        }
        for (final var known : this.tabs.languages()) {
            entries.add(languageEntry(tab, Optional.of(known), current));
        }
        return entries;
    }

    private MenuEntry languageEntry(final EditorTab tab, final Optional<Language> choice,
            final Optional<Language> current) {
        return MenuEntry.check(name(choice), choice.equals(current), () -> this.tabs.chooseLanguage(tab, choice))
                .verbatim();
    }

    /// Returns the name of a language, or its identifier if the language module fails to tell the name; without a
    /// language the name of plain text.
    private static String name(final Optional<Language> language) {
        return language.map(PluginCalls::displayName).orElseGet(() -> Messages.get("status.language.plain"));
    }

    private void showSeparator() {
        final var tab = this.selected.getValue();
        this.separator.set(tab == null ? ""
                : separator(tab.lineSeparatorProperty().get(), tab.mixedSeparatorsProperty().get()));
    }

    /// Describes the caret position and the selection, with line and column counted from 1.
    ///
    /// @param area the editor
    /// @param selection the selection, `null` if there is none
    /// @return the text of the field
    static String position(final CodeArea area, final SelectionSegment selection) {
        if (selection == null) {
            return "";
        }
        final var caret = selection.getCaret();
        final var text = Messages.format("status.position", String.valueOf(caret.index() + 1),
                String.valueOf(caret.offset() + 1));
        final var count = selected(area, selection.getMin(), selection.getMax());
        return count == 0 ? text : text + " " + Messages.format("status.selected", String.valueOf(count));
    }

    /// Counts the characters between two positions; each line separator counts as one.
    private static int selected(final CodeArea area, final TextPos min, final TextPos max) {
        if (min.index() == max.index()) {
            return max.offset() - min.offset();
        }
        var count = area.getPlainText(min.index()).length() - min.offset() + 1;
        for (var line = min.index() + 1; line < max.index(); line++) {
            count += area.getPlainText(line).length() + 1;
        }
        return count + max.offset();
    }

    /// Describes the problems of a document.
    ///
    /// @param marks the marks of the document
    /// @return the numbers of errors and warnings
    static String marks(final List<Mark> marks) {
        return Messages.format("status.marks", count(marks, Severity.ERROR), count(marks, Severity.WARNING));
    }

    /// Describes the line separator of a document.
    ///
    /// @param separator the line separator
    /// @param mixed whether the file has more than one kind of separator
    /// @return the text of the field
    static String separator(final LineSeparator separator, final boolean mixed) {
        return mixed ? Messages.format("status.separator.mixed", separator.name()) : separator.name();
    }

    /// Describes the indentation of a document: the number of spaces of one level, or the width of a tab.
    ///
    /// @param indent the indentation
    /// @return the text of the field
    static String indent(final Indent indent) {
        return indent.tabs() ? Messages.format("status.indent.tabs", indent.tabWidth())
                : Messages.format("status.indent.spaces", indent.unit().length());
    }

    /// Describes an encoding: the name of the charset, and whether the file starts with a byte order mark.
    ///
    /// @param encoding the encoding
    /// @return the text of the field
    static String encoding(final Encoding encoding) {
        final var name = encoding.charset().name();
        return encoding.bom() ? Messages.format("status.encoding.bom", name) : name;
    }

    /// Describes the language of a document: the name of the language, or plain text.
    ///
    /// @param choice the language of the document
    /// @return the text of the field
    static String language(final LanguageChoice choice) {
        return name(choice.language());
    }

    private static long count(final List<Mark> marks, final Severity severity) {
        return marks.stream().filter(mark -> mark.severity() == severity).count();
    }
}
