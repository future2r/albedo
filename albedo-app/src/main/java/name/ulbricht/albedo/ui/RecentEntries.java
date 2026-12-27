package name.ulbricht.albedo.ui;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import javafx.beans.binding.Bindings;
import javafx.collections.ListChangeListener;
import javafx.scene.Node;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.VBox;

import name.ulbricht.albedo.Messages;

/// Shows the files or the folders used last in the File menu and on the welcome page, and follows their list.
final class RecentEntries {

    // how many files and folders the welcome page lists
    private static final int WELCOME_ENTRIES = 5;

    private final RecentList list;
    private final Kind kind;
    private final BiConsumer<RecentEntries, RecentList.Entry> open;

    /// Creates the entries of a list.
    ///
    /// @param list the files or folders
    /// @param kind what the list holds
    /// @param open opens an entry the user picks
    RecentEntries(final RecentList list, final Kind kind, final BiConsumer<RecentEntries, RecentList.Entry> open) {
        this.list = list;
        this.kind = kind;
        this.open = open;
    }

    /// Returns the list that is shown.
    ///
    /// @return the list
    RecentList list() {
        return this.list;
    }

    /// Returns what the user is told about an entry that is gone.
    ///
    /// @return the message
    String missingMessage() {
        return Messages.get(this.kind == Kind.FOLDERS ? "error.missingFolder" : "error.missing");
    }

    /// Fills a menu with the entries, now and whenever the list changes.
    ///
    /// @param menu the menu
    void fill(final Menu menu) {
        follow(() -> {
            final var items = new ArrayList<MenuItem>();
            for (final var entry : this.list.entries()) {
                final var item = new MenuItem(label(entry.path()));
                item.setMnemonicParsing(false);
                markMissing(item.getStyleClass(), entry);
                item.setOnAction(_ -> this.open.accept(this, entry));
                items.add(item);
            }
            final var clear = new MenuItem(Messages.get("menu.file.recent.clear"));
            clear.setOnAction(_ -> this.list.clear());
            items.add(new SeparatorMenuItem());
            items.add(clear);
            menu.getItems().setAll(items);
        });
        menu.disableProperty().bind(Bindings.isEmpty(this.list.entries()));
    }

    /// Fills a box of the welcome page with links to the first entries, now and whenever the list changes; without
    /// entries it is hidden.
    ///
    /// @param box the box; its first child is the title of the list and stays
    void fill(final VBox box) {
        final var title = box.getChildren().getFirst();
        follow(() -> {
            final var links = this.list.entries().stream().limit(WELCOME_ENTRIES).map(this::link).toList();
            box.getChildren().setAll(title);
            box.getChildren().addAll(links);
        });
        final var filled = Bindings.isNotEmpty(this.list.entries());
        box.visibleProperty().bind(filled);
        box.managedProperty().bind(filled);
    }

    private void follow(final Runnable fill) {
        this.list.entries().addListener((ListChangeListener<RecentList.Entry>) _ -> fill.run());
        fill.run();
    }

    private Node link(final RecentList.Entry entry) {
        final var name = entry.path().getFileName();
        final var link = new Hyperlink(name == null ? entry.path().toString() : name.toString());
        link.setMnemonicParsing(false);
        link.setTooltip(new Tooltip(label(entry.path())));
        markMissing(link.getStyleClass(), entry);
        link.setOnAction(_ -> this.open.accept(this, entry));
        return link;
    }

    // the path of a folder; the name of a file and, after it, its folder
    private String label(final Path path) {
        final var name = path.getFileName();
        final var parent = path.getParent();
        return this.kind == Kind.FOLDERS || name == null || parent == null ? path.toString()
                : Messages.format("recent.file", name, parent);
    }

    // marks an entry that was found missing: a click removes it
    private static void markMissing(final List<String> styleClass, final RecentList.Entry entry) {
        if (entry.missing()) {
            styleClass.add("recent-missing");
        }
    }

    /// What a list holds.
    enum Kind {
        /// Files, each shown with its folder.
        FILES,
        /// Folders.
        FOLDERS
    }
}
