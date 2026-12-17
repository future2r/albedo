package name.ulbricht.albedo.outline;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

import name.ulbricht.albedo.core.outline.OutlineIndex;

/// The controller of `OutlineView.fxml`: binds the filter to the [OutlineViewModel], fills the tree with the parts,
/// keeps the parts the user opened open when the structure is found again, selects the part at the caret and goes
/// to a part on a click or Enter.
final class OutlineController {

    private final OutlineViewModel model;
    // the item of each part that is shown, by its place: two parts may have the same path, and a structure that is
    // found again without a change brings new parts, but no new items
    private final Map<Place, TreeItem<OutlineIndex.Node>> items = new HashMap<>();
    // whether the tree is being filled or selected by the view model, not by the user
    private boolean updating;
    // whether the tree shows every part open, as while the user filters
    private boolean all;

    @FXML
    private Parent root;
    @FXML
    private TextField filter;
    @FXML
    private TreeView<OutlineIndex.Node> tree;
    @FXML
    private Label placeholder;
    @FXML
    private Label incomplete;

    OutlineController(final OutlineViewModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        this.filter.textProperty().bindBidirectional(this.model.filterProperty());
        this.placeholder.textProperty().bind(this.model.placeholderProperty());
        this.placeholder.visibleProperty().bind(this.model.placeholderProperty().map(text -> !text.isEmpty()));
        this.incomplete.visibleProperty().bind(this.model.incompleteProperty());
        this.incomplete.managedProperty().bind(this.incomplete.visibleProperty());
        // the root is not shown, but only an expanded root shows its children
        final var top = new TreeItem<OutlineIndex.Node>();
        top.setExpanded(true);
        this.tree.setRoot(top);
        this.tree.setCellFactory(_ -> new NodeCell());
        this.model.shownProperty().subscribe(this::fill);
        // a filter that keeps every part changes nothing else
        this.model.filterProperty().subscribe(() -> {
            if (filtered() != this.all) {
                fill(this.model.shownProperty().get());
            }
        });
        this.model.atCaretProperty().subscribe(this::select);
    }

    /// Returns the root of the view.
    ///
    /// @return the view
    Parent root() {
        return this.root;
    }

    /// Gives the filter the focus and selects its text.
    void focus() {
        this.filter.requestFocus();
        this.filter.selectAll();
    }

    private void fill(final List<OutlineIndex.Node> nodes) {
        this.updating = true;
        try {
            this.items.clear();
            this.all = filtered();
            this.tree.getRoot().getChildren().setAll(nodes.stream().map(this::item).toList());
        } finally {
            this.updating = false;
        }
        select(this.model.atCaretProperty().get());
    }

    private boolean filtered() {
        return !this.model.filterProperty().get().isBlank();
    }

    private TreeItem<OutlineIndex.Node> item(final OutlineIndex.Node node) {
        final var item = new TreeItem<>(node);
        this.items.put(Place.of(node), item);
        if (!node.children().isEmpty()) {
            item.getChildren().setAll(node.children().stream().map(this::item).toList());
            // the parts at the top are open at first
            item.setExpanded(this.all || this.model.expanded(node));
            item.expandedProperty().subscribe(open -> {
                if (!this.updating && !this.all) {
                    this.model.expanded(node, open);
                }
            });
        }
        return item;
    }

    // selects the part at the caret, opening the parts around it, without moving the caret
    private void select(final Optional<OutlineIndex.Node> node) {
        final var item = node.map(found -> this.items.get(Place.of(found)));
        if (item.isEmpty()) {
            this.tree.getSelectionModel().clearSelection();
            return;
        }
        this.updating = true;
        try {
            for (var parent = item.get().getParent(); parent != null; parent = parent.getParent()) {
                parent.setExpanded(true);
            }
        } finally {
            this.updating = false;
        }
        this.tree.getSelectionModel().select(item.get());
        final var row = this.tree.getRow(item.get());
        if (row >= 0) {
            this.tree.scrollTo(Math.max(0, row - 2));
        }
    }

    @FXML
    private void filterKeyPressed(final KeyEvent event) {
        if (event.getCode() == KeyCode.DOWN && !this.tree.getRoot().getChildren().isEmpty()) {
            this.tree.requestFocus();
            if (this.tree.getSelectionModel().isEmpty()) {
                this.tree.getSelectionModel().select(0);
            }
            event.consume();
        } else if (event.getCode() == KeyCode.ENTER && !this.tree.getRoot().getChildren().isEmpty()) {
            this.model.first().ifPresent(this.model::go);
            event.consume();
        }
    }

    @FXML
    private void treeKeyPressed(final KeyEvent event) {
        if (event.getCode() == KeyCode.ENTER) {
            final var item = this.tree.getSelectionModel().getSelectedItem();
            if (item != null) {
                this.model.go(item.getValue());
                event.consume();
            }
        }
    }

    /// Where a part is in the structure; no two parts on a level start at the same character.
    ///
    /// @param start the index of its first character
    /// @param depth its level
    private record Place(int start, int depth) {

        static Place of(final OutlineIndex.Node node) {
            return new Place(node.symbol().start(), node.depth());
        }
    }

    /// Shows a part with the icon of its kind, its name and, greyed, its detail.
    private final class NodeCell extends TreeCell<OutlineIndex.Node> {

        private final Region icon = new Region();
        private final Label name = new Label();
        private final Label detail = new Label();
        private final HBox box = new HBox(this.icon, this.name, this.detail);

        NodeCell() {
            this.box.getStyleClass().add("outline-node");
            this.detail.getStyleClass().add("outline-detail");
            // a click on the part, not on the arrow that opens it, goes there
            this.box.setOnMouseClicked(event -> {
                if (event.getButton() == MouseButton.PRIMARY && !isEmpty() && getItem() != null) {
                    OutlineController.this.model.go(getItem());
                }
            });
        }

        @Override
        protected void updateItem(final OutlineIndex.Node node, final boolean empty) {
            super.updateItem(node, empty);
            setText(null);
            if (empty || node == null) {
                setGraphic(null);
                setAccessibleText(null);
                return;
            }
            this.icon.getStyleClass().setAll("outline-icon",
                    "outline-" + node.symbol().kind().name().toLowerCase(Locale.ROOT));
            this.name.setText(node.symbol().name());
            this.detail.setText(node.symbol().detail());
            this.detail.setVisible(!node.symbol().detail().isEmpty());
            this.detail.setManaged(this.detail.isVisible());
            setGraphic(this.box);
            // the labels are its graphic, which a screen reader does not read
            setAccessibleText(node.symbol().detail().isEmpty() ? node.symbol().name()
                    : node.symbol().name() + ", " + node.symbol().detail());
        }
    }
}
