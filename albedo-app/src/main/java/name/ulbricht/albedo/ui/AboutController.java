package name.ulbricht.albedo.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;

/// The controller of `AboutDialog.fxml`: fills in the versions and the summary of the [AboutViewModel] and forwards
/// the link to the plugins.
final class AboutController {

    private final AboutViewModel model;
    private final Runnable plugins;

    @FXML
    private ImageView icon;
    @FXML
    private Label version;
    @FXML
    private Label runtime;
    @FXML
    private Label summary;

    /// Creates the controller.
    ///
    /// @param model the view model
    /// @param plugins shows the plugins
    AboutController(final AboutViewModel model, final Runnable plugins) {
        this.model = model;
        this.plugins = plugins;
    }

    @FXML
    private void initialize() {
        this.icon.setImage(AppIcons.image(128));
        this.version.setText(this.model.version());
        this.runtime.setText(this.model.runtime());
        this.summary.setText(this.model.summary());
        if (this.model.problems()) {
            this.summary.getStyleClass().add("about-problem");
        }
    }

    @FXML
    private void showPlugins() {
        this.plugins.run();
    }
}
