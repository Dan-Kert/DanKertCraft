package md.dankert.dankertcraft.utils;

import javafx.scene.image.Image;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.stage.Stage;
import javafx.stage.Window;
import md.dankert.dankertcraft.ui.Themes;

import java.io.InputStream;

public class UIHelper {
    public static void configureStage(Stage stage, Scene scene) {
        setAppIcon(stage);
        Themes.applyTheme(scene);
        stage.setScene(scene);
    }

    public static void configureStage(Stage stage) {
        setAppIcon(stage);
        if (stage.getScene() != null) Themes.applyTheme(stage.getScene());
    }

    public static void prepareAlert(Alert alert) {
        alert.setOnShown(event -> {
            Scene scene = alert.getDialogPane().getScene();
            if (scene != null) {
                Themes.applyTheme(scene);
                Window window = scene.getWindow();
                if (window instanceof Stage) setAppIcon((Stage) window);
            }
        });
    }

    public static void showAlert(Alert alert) {
        prepareAlert(alert);
        alert.show();
    }

    public static java.util.Optional<javafx.scene.control.ButtonType> showAlertAndWait(Alert alert) {
        prepareAlert(alert);
        return alert.showAndWait();
    }

    public static void setAppIcon(Stage stage) {
        if (!stage.getIcons().isEmpty()) return;
        try {
            InputStream is = UIHelper.class.getResourceAsStream("/icons/mak.png");
            if (is != null) stage.getIcons().add(new Image(is));
        } catch (Exception ignored) {
            // не критично
        }
    }
}
