package name.ulbricht.albedo.tabs;

import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

/// The controller of `FindBarView.fxml`: binds the fields to the [FindBarViewModel] and handles the keys.
final class FindBarController {

    private static final PseudoClass INVALID = PseudoClass.getPseudoClass("invalid");

    private final FindBarViewModel model;

    @FXML
    private Parent root;
    @FXML
    private TextField find;
    @FXML
    private ToggleButton matchCase;
    @FXML
    private ToggleButton wholeWord;
    @FXML
    private ToggleButton regex;
    @FXML
    private Label count;
    @FXML
    private Node replaceRow;
    @FXML
    private TextField replace;

    FindBarController(final FindBarViewModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        this.find.textProperty().bindBidirectional(this.model.findProperty());
        this.replace.textProperty().bindBidirectional(this.model.replaceProperty());
        this.matchCase.selectedProperty().bindBidirectional(this.model.matchCaseProperty());
        this.wholeWord.selectedProperty().bindBidirectional(this.model.wholeWordProperty());
        this.regex.selectedProperty().bindBidirectional(this.model.regexProperty());
        this.count.textProperty().bind(this.model.countProperty());
        this.model.findInvalidProperty().subscribe(invalid -> this.find.pseudoClassStateChanged(INVALID, invalid));
        this.model.replaceInvalidProperty()
                .subscribe(invalid -> this.replace.pseudoClassStateChanged(INVALID, invalid));
        this.replaceRow.visibleProperty().bind(this.model.replacingProperty());
        this.replaceRow.managedProperty().bind(this.replaceRow.visibleProperty());
    }

    /// Returns the root of the view.
    ///
    /// @return the bar
    Parent root() {
        return this.root;
    }

    /// Gives the field of the text to find the focus and selects its text.
    void focus() {
        this.find.requestFocus();
        this.find.selectAll();
    }

    @FXML
    private void findKeyPressed(final KeyEvent event) {
        if (event.getCode() == KeyCode.ENTER) {
            this.model.next(!event.isShiftDown());
            event.consume();
        }
    }

    @FXML
    private void replaceKeyPressed(final KeyEvent event) {
        if (event.getCode() == KeyCode.ENTER) {
            this.model.replaceOne();
            event.consume();
        }
    }

    @FXML
    private void barKeyPressed(final KeyEvent event) {
        if (event.getCode() == KeyCode.ESCAPE) {
            this.model.close();
            event.consume();
        }
    }

    @FXML
    private void previous() {
        this.model.next(false);
    }

    @FXML
    private void next() {
        this.model.next(true);
    }

    @FXML
    private void close() {
        this.model.close();
    }

    @FXML
    private void replaceOne() {
        this.model.replaceOne();
    }

    @FXML
    private void replaceAll() {
        this.model.replaceAll();
    }
}
