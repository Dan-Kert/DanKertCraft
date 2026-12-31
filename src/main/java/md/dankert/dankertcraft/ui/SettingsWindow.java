package md.dankert.dankertcraft.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.util.StringConverter;
import md.dankert.dankertcraft.config.ConfigManager;
import md.dankert.dankertcraft.cache.CacheManager;
import md.dankert.dankertcraft.utils.LogService;
import md.dankert.dankertcraft.utils.LanguageStrings;
import md.dankert.dankertcraft.utils.SystemContext;
import md.dankert.dankertcraft.utils.IconProvider;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

public class SettingsWindow {

    private final LauncherUI launcherUI;

    public SettingsWindow(LauncherUI launcherUI) {
        this.launcherUI = launcherUI;
    }

    public Parent createView() {
        ScrollPane scrollPane = new ScrollPane();
        scrollPane.setFitToWidth(true);
        scrollPane.setStyle("-fx-background-color: transparent;");

        VBox layout = new VBox(15);
        layout.setAlignment(Pos.TOP_CENTER);
        layout.setMaxWidth(760);
        layout.setPadding(new Insets(30));
        layout.getStyleClass().add("settings-layout");

        // ЗАГОЛОВОК
        Label title = new Label();
        title.textProperty().bind(LanguageStrings.textProperty("settings.header"));
        title.getStyleClass().add("settings-title");

        // 1. АСЕТЫ
        VBox assetsBox = createSettingSection(
                LanguageStrings.textProperty("settings.assets"),
                LanguageStrings.textProperty("settings.assets.desc"),
                createCleanButton("button.delete.assets", () -> {
                    deleteDirectory(new File(SystemContext.getWorkingDirectory(), "assets"));
                    showNotification(LanguageStrings.get("notification.assets.deleted"));
                }), IconProvider.PALETTE
        );

        // 2. JAVA
        VBox javaBox = createSettingSection(
                LanguageStrings.textProperty("settings.java"),
                LanguageStrings.textProperty("settings.java.desc"),
                createCleanButton("button.delete.java", () -> {
                    deleteDirectory(new File(SystemContext.getWorkingDirectory(), "runtime"));
                    showNotification(LanguageStrings.get("notification.java.deleted"));
                }), IconProvider.COFFEE
        );

        // 2.1 КЭШ
        VBox cacheBox = createSettingSection(
                LanguageStrings.textProperty("settings.cache"),
                LanguageStrings.textProperty("settings.cache.desc"),
                createCleanButton("button.delete.cache", () -> {
                    CacheManager.getInstance().clearAllCache();
                    deleteDirectory(new File(SystemContext.getWorkingDirectory(), "cache"));
                    showNotification(LanguageStrings.get("notification.cache.cleared"));
                }), IconProvider.DELETE
        );

        // 2.2 ПОЛНЫЙ СБРОС ДАННЫХ
        VBox fullResetBox = createSettingSection(
                LanguageStrings.textProperty("settings.delete"),
                LanguageStrings.textProperty("settings.delete.desc"),
                createCleanButton("button.delete.minecraft", () -> {
                    // подтверждаем действие перед удалением
                    Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
                    confirm.setTitle(LanguageStrings.get("settings.delete"));
                    confirm.setHeaderText(LanguageStrings.get("settings.delete.confirm"));
                    confirm.setContentText("");
                    confirm.initOwner(launcherUI.getMainWindow());
                    md.dankert.dankertcraft.utils.UIHelper.showAlertAndWait(confirm).ifPresent(r -> {
                        if (r == ButtonType.OK) {
                            // удаляем основные папки, но сохраняем конфиг
                            String wd = SystemContext.getWorkingDirectory();
                            deleteDirectory(new File(wd, "assets"));
                            deleteDirectory(new File(wd, "runtime"));
                            deleteDirectory(new File(wd, "cache"));
                            deleteDirectory(new File(wd, "legacy-home"));
                            File instancesDir = new File(wd, "instances");
                            File[] instances = instancesDir.listFiles(File::isDirectory);
                            if (instances != null) {
                                for (File instance : instances) {
                                    SystemContext.removeLegacyHomeLink(instance);
                                }
                            }
                            deleteDirectory(instancesDir);
                            showNotification(LanguageStrings.get("settings.delete"));
                        }
                    });
                }), IconProvider.ERASER
        );

        // 3. СКРЫТИЕ ЛАУНЧЕРА
        VBox hideBox = createSettingSection(
                LanguageStrings.textProperty("settings.hide"),
                LanguageStrings.textProperty("settings.hide.desc"),
                createCheckBoxSetting("settings.hide", "hide_launcher_on_game_start"), IconProvider.EYE
        );

        // 3.1 ОКНО ЛОГОВ ПОСЛЕ ИГРЫ
        VBox logWindowBox = createSettingSection(
                LanguageStrings.textProperty("settings.logwindow"),
                LanguageStrings.textProperty("settings.logwindow.desc"),
                createCheckBoxSetting("settings.logwindow", "show_log_window"), IconProvider.FILE_TEXT
        );

        // 4. АВТОЗАПУСК
        VBox autoRunBox = createSettingSection(
                LanguageStrings.textProperty("settings.autorun"),
                LanguageStrings.textProperty("settings.autorun.desc"),
                createCheckBoxSetting("settings.autorun", "autorun_on_startup",
                    sel -> SystemContext.setAutorun(sel)), IconProvider.ROCKET
        );

        // 5. ЯЗЫК
        VBox languageBox = new VBox(12);
        Label langTitle = new Label();
        langTitle.textProperty().bind(LanguageStrings.textProperty("settings.language.title"));
        langTitle.setGraphic(IconProvider.getIcon(IconProvider.WEB, 18));
        langTitle.setGraphicTextGap(8);

        ComboBox<String> langCombo = new ComboBox<>();
        langCombo.getItems().setAll(ConfigManager.SUPPORTED_LANGUAGES);
        StringConverter<String> languageConverter = new StringConverter<>() {
            @Override
            public String toString(String languageCode) {
                if (ConfigManager.LANGUAGE_RUSSIAN.equals(languageCode)) {
                    return LanguageStrings.get(ConfigManager.LANGUAGE_RUSSIAN_NAME_KEY);
                }
                if (ConfigManager.LANGUAGE_ENGLISH.equals(languageCode)) {
                    return LanguageStrings.get(ConfigManager.LANGUAGE_ENGLISH_NAME_KEY);
                }
                return LanguageStrings.get(ConfigManager.LANGUAGE_ENGLISH_NAME_KEY);
            }

            @Override
            public String fromString(String displayName) {
                return null;
            }
        };
        langCombo.setConverter(languageConverter);
        langCombo.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(String languageCode, boolean empty) {
                super.updateItem(languageCode, empty);
                setText(empty ? null : languageConverter.toString(languageCode));
            }
        });
        ListCell<String> selectedLanguageCell = new ListCell<>() {
            @Override
            protected void updateItem(String languageCode, boolean empty) {
                super.updateItem(languageCode, empty);
                setText(empty ? null : languageConverter.toString(languageCode));
            }
        };
        langCombo.setButtonCell(selectedLanguageCell);
        langCombo.setValue(LanguageStrings.getCurrentLanguage());
        langCombo.setPrefWidth(250);

        langCombo.setOnAction(e -> {
            LanguageStrings.setLanguage(langCombo.getValue());
            // Уведомление берем через t() т.к. оно разовое
            showNotification(LanguageStrings.get("notification.language.changed"));
        });

        languageBox.getChildren().addAll(langTitle, langCombo);
        languageBox.getStyleClass().add("settings-section");

        layout.getChildren().addAll(
                title, new Separator(),
                assetsBox, new Separator(),
                javaBox, new Separator(),
                cacheBox, new Separator(),
                fullResetBox, new Separator(),
                hideBox, new Separator(),
                logWindowBox, new Separator(),
                autoRunBox, new Separator(),
                languageBox
        );

        StackPane centered = new StackPane(layout);
        centered.setAlignment(Pos.TOP_CENTER);
        scrollPane.setContent(centered);
        return scrollPane;
    }

    // Вспомогательный метод для создания секции с привязкой текста
    private VBox createSettingSection(javafx.beans.value.ObservableValue<String> titleBinding, javafx.beans.value.ObservableValue<String> descBinding, Node control, String iconPath) {
        VBox box = new VBox(8);
        Label titleLabel = new Label();
        titleLabel.textProperty().bind(titleBinding);
        titleLabel.setGraphic(IconProvider.getIcon(iconPath, 18));
        titleLabel.setGraphicTextGap(8);
        titleLabel.getStyleClass().add("settings-section-title");

        Label descLabel = new Label();
        descLabel.textProperty().bind(descBinding);
        descLabel.getStyleClass().add("settings-desc");
        descLabel.setWrapText(true);
        box.getChildren().addAll(titleLabel, descLabel, control);
        box.getStyleClass().add("settings-section");
        return box;
    }

    private Node createCheckBoxSetting(String labelKey, String configKey) {
        return createCheckBoxSetting(labelKey, configKey, null);
    }

    private Node createCheckBoxSetting(String labelKey, String configKey, java.util.function.Consumer<Boolean> callback) {
        CheckBox checkBox = new CheckBox();
        checkBox.textProperty().bind(LanguageStrings.textProperty(labelKey));
        checkBox.getStyleClass().add("settings-desc");
        boolean value = ConfigManager.getInstance().getBooleanSetting(configKey, false);
        checkBox.setSelected(value);
        checkBox.setOnAction(e -> {
            boolean sel = checkBox.isSelected();
            ConfigManager.getInstance().setBooleanSetting(configKey, sel);
            if (callback != null) callback.accept(sel);
        });
        return checkBox;
    }

    private Button createCleanButton(String labelKey, Runnable action) {
        Button btn = new Button();
        btn.textProperty().bind(LanguageStrings.textProperty(labelKey));
        btn.setPrefWidth(250);
        btn.getStyleClass().add("settings-clean-btn");
        btn.setOnAction(e -> {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
            confirm.setTitle(LanguageStrings.get("notification.confirm"));
            confirm.setContentText(LanguageStrings.get("confirm.proceed"));
            confirm.initOwner(launcherUI.getMainWindow());
            if (md.dankert.dankertcraft.utils.UIHelper.showAlertAndWait(confirm).orElse(ButtonType.CANCEL) == ButtonType.OK) {
                action.run();
            }
        });
        return btn;
    }

    private void deleteDirectory(File dir) {
        if (dir == null) return;
        Path path = dir.toPath();
        try {
            if (isLinkOrReparsePoint(path)) {
                Files.deleteIfExists(path);
                return;
            }
            if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                File[] files = dir.listFiles();
                if (files != null) {
                    for (File file : files) deleteDirectory(file);
                }
            }
            Files.deleteIfExists(path);
        } catch (IOException | SecurityException error) {
            LogService.warn("[SettingsWindow] Не удалось удалить " + path + ": " + error.getMessage());
        }
    }

    private boolean isLinkOrReparsePoint(Path path) {
        if (Files.isSymbolicLink(path)) return true;
        try {
            Object reparsePoint = Files.getAttribute(path, "dos:reparsePoint", LinkOption.NOFOLLOW_LINKS);
            if (Boolean.TRUE.equals(reparsePoint)) return true;
        } catch (IOException | UnsupportedOperationException | IllegalArgumentException ignored) {
        }
        try {
            Object attributes = Files.getAttribute(path, "dos:attributes", LinkOption.NOFOLLOW_LINKS);
            return attributes instanceof Number && ((((Number) attributes).intValue() & 0x400) != 0);
        } catch (IOException | UnsupportedOperationException | IllegalArgumentException ignored) {
            return false;
        }
    }

    private void showNotification(String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.initOwner(launcherUI.getMainWindow());
        alert.setTitle(LanguageStrings.get("notification.success"));
        alert.setHeaderText(null);
        alert.setContentText(message);
        md.dankert.dankertcraft.utils.UIHelper.showAlertAndWait(alert);
    }
}