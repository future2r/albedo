package name.ulbricht.albedo.ui;

import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.VBox;

/// The controller of `AboutDialog.fxml`: fills in the versions and lists the languages and the problems of the
/// [AboutViewModel].
final class AboutController {

    private final AboutViewModel model;

    @FXML
    private ImageView icon;
    @FXML
    private Label version;
    @FXML
    private Label runtime;
    @FXML
    private Label noLanguages;
    @FXML
    private VBox languages;
    @FXML
    private Label problemsCaption;
    @FXML
    private VBox problems;

    AboutController(final AboutViewModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        this.icon.setImage(AppIcons.image(128));
        this.version.setText(this.model.version());
        this.runtime.setText(this.model.runtime());
        final var entries = this.model.languages();
        show(this.noLanguages, entries.isEmpty());
        for (final var entry : entries) {
            final var source = new Label(entry.source());
            source.getStyleClass().add("about-source");
            this.languages.getChildren().addAll(new Label(entry.description()), source);
        }
        final var texts = this.model.problems();
        show(this.problemsCaption, !texts.isEmpty());
        show(this.problems, !texts.isEmpty());
        for (final var text : texts) {
            final var label = new Label(text);
            label.getStyleClass().add("about-problem");
            label.setWrapText(true);
            this.problems.getChildren().add(label);
        }
    }

    private static void show(final Node node, final boolean shown) {
        node.setVisible(shown);
        node.setManaged(shown);
    }
}
