package md.dankert.dankertcraft.ui;

import com.google.gson.JsonObject;
import md.dankert.dankertcraft.utils.LogService;
import com.google.gson.JsonParser;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Separator;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import md.dankert.dankertcraft.utils.SystemContext;
import md.dankert.dankertcraft.utils.LanguageStrings;
import md.dankert.dankertcraft.utils.InstanceConfigHelper;
import md.dankert.dankertcraft.utils.BlockIcons;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.file.*;
import java.util.Arrays;
import java.util.function.Consumer;

public class Sidebar extends VBox {

    private final String workDir = SystemContext.getWorkingDirectory();
    private final VBox instancesContainer = new VBox(15);
    private final Consumer<String> onInstanceClick;
    private long pressStartTime;
    
    private String t(String key) {
        return LanguageStrings.get(key);
    }

    public Sidebar(Runnable onHomeClick, Runnable onAddClick, Consumer<String> onInstanceClick, Runnable onSettingsClick) {
        this.onInstanceClick = onInstanceClick;

        this.setPrefWidth(85);
        this.setMinWidth(85);
        this.setPadding(new Insets(20, 0, 20, 0));
        this.setAlignment(Pos.TOP_CENTER);
        this.setSpacing(15);

        // Основной стиль
        this.setStyle("-fx-background-color: " + Themes.Colors.BG_SECONDARY + "; -fx-border-color: " + Themes.Colors.BORDER_COLOR + "; -fx-border-width: 0 1 0 0;");

        // Кнопка Логотипа
        Button logoBtn = createSidebarButton("/icons/mak.png", t("sidebar.home"), 55);
        logoBtn.setOnMousePressed(e -> {
            pressStartTime = System.currentTimeMillis();
            logoBtn.setOpacity(0.7);
        });

        logoBtn.setOnMouseReleased(e -> {
            logoBtn.setOpacity(1.0);
            long pressDuration = System.currentTimeMillis() - pressStartTime;
            if (pressDuration >= 500) onSettingsClick.run();
            else onHomeClick.run();
        });

        instancesContainer.setAlignment(Pos.TOP_CENTER);

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        // Кнопка добавления (+)
        Button addBtn = new Button("+");
        addBtn.setTooltip(new Tooltip(t("sidebar.add.version")));
        addBtn.getStyleClass().add("sidebar-add-btn");
        addBtn.setStyle("-fx-background-color: " + Themes.Colors.BG_TERTIARY + "; -fx-text-fill: " + Themes.Colors.SUCCESS_COLOR + "; -fx-font-size: 24px; " +
                "-fx-background-radius: 50; -fx-min-width: 55px; -fx-min-height: 55px; -fx-cursor: hand;");

        addBtn.setOnAction(e -> onAddClick.run());

        this.getChildren().addAll(logoBtn, new Separator(), instancesContainer, spacer, addBtn);

        refresh();
        startWatching();
    }

    public void refresh() {
        Platform.runLater(() -> {
            File instancesDir = new File(workDir, "instances");
            if (!instancesDir.exists()) instancesDir.mkdirs();

            // Берем только реально существующие директории
            File[] folders = instancesDir.listFiles(f -> f.isDirectory() && f.exists());

            instancesContainer.getChildren().clear();
            if (folders != null) {
                // Сортируем для стабильности порядка
                Arrays.sort(folders, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File folder : folders) {
                    String name = folder.getName();
                    if (!InstanceConfigHelper.isInstalled(workDir, name)) continue;
                    String iconName = getIconName(folder);
                    Button btn = createSidebarButton(iconName, name, 45);
                    btn.setOnAction(e -> onInstanceClick.accept(name));
                    instancesContainer.getChildren().add(btn);
                }
            }
        });
    }

    private String getIconName(File instanceFolder) {
        String configuredIcon = null;
        try {
            File configFile = new File(instanceFolder, "instance.json");
            if (configFile.exists()) {
                String content = Files.readString(configFile.toPath());
                JsonObject json = JsonParser.parseString(content).getAsJsonObject();
                configuredIcon = InstanceConfigHelper.getIcon(json, instanceFolder.getName());
            }
        } catch (Exception ignore) {}
        return BlockIcons.resolve(configuredIcon, instanceFolder.getName());
    }

    private Button createSidebarButton(String iconPath, String tooltipText, int size) {
    Button btn = new Button();
    
    // Убираем стандартный фон, рамки и настраиваем курсор
    btn.setStyle(
        "-fx-background-color: transparent; " + // Делаем кнопку прозрачной
        "-fx-background-insets: 0; " +          // Убираем системные отступы фона
        "-fx-padding: 0; " +                     // Убираем внутренние пустые поля
        "-fx-cursor: hand;"                      // Указатель при наведении
    );

    ImageView iv = new ImageView();
    iv.setFitWidth(size);
    iv.setFitHeight(size);
    iv.setPreserveRatio(true);
    iv.setSmooth(true);

    try {
        Image img = null;
        if (iconPath != null && iconPath.startsWith("custom:")) {
            File file = new File(workDir, "custom_icons" + File.separator + iconPath.replace("custom:", ""));
            if (file.exists()) {
                try (FileInputStream stream = new FileInputStream(file)) { img = new Image(stream); }
            }
        } else if (iconPath != null && iconPath.startsWith("/")) {
            InputStream is = getClass().getResourceAsStream(iconPath);
            if (is != null) {
                try (is) { img = new Image(is); }
            }
        } else if (iconPath != null) {
            String resolved = BlockIcons.resolve(iconPath, tooltipText);
            if (resolved != null && resolved.startsWith("custom:")) {
                File file = new File(workDir, "custom_icons" + File.separator
                        + resolved.substring("custom:".length()));
                try (FileInputStream stream = new FileInputStream(file)) { img = new Image(stream); }
            } else if (resolved != null) {
                try (InputStream stream = BlockIcons.open(resolved).orElseThrow()) { img = new Image(stream); }
            }
        }
        iv.setImage(img);
    } catch (Exception e) {
        LogService.error("[Sidebar] Ошибка загрузки иконки " + iconPath + ": " + e.getMessage());
    }

    btn.setGraphic(iv);
    
    // Тултип (подсказка при наведении)
    if (tooltipText != null && !tooltipText.isEmpty()) {
        btn.setTooltip(new Tooltip(tooltipText));
    }

    // Добавляем эффект изменения прозрачности при наведении и нажатии
    btn.setOnMouseEntered(e -> btn.setOpacity(0.85));
    btn.setOnMouseExited(e -> btn.setOpacity(1.0));
    btn.setOnMousePressed(e -> btn.setOpacity(0.6));
    btn.setOnMouseReleased(e -> btn.setOpacity(0.85));

    return btn;
}
    private void startWatching() {
        Thread watcherThread = new Thread(() -> {
            try {
                Path instancesPath = Paths.get(workDir, "instances");
                if (!Files.exists(instancesPath)) Files.createDirectories(instancesPath);

                WatchService watcher = FileSystems.getDefault().newWatchService();

                // Регистрируем корень и все подпапки
                registerRecursive(instancesPath, watcher);

                while (!Thread.currentThread().isInterrupted()) {
                    WatchKey key = watcher.take();
                    Thread.sleep(500); // Даем время файлам "остыть"

                    boolean shouldRefresh = false;
                    for (WatchEvent<?> event : key.pollEvents()) {
                        WatchEvent.Kind<?> kind = event.kind();

                        // Если создана новая папка - регистрируем её тоже
                        if (kind == StandardWatchEventKinds.ENTRY_CREATE) {
                            Path context = (Path) event.context();
                            Path fullPath = ((Path) key.watchable()).resolve(context);
                            if (Files.isDirectory(fullPath)) {
                                registerRecursive(fullPath, watcher);
                            }
                        }
                        shouldRefresh = true;
                    }

                    if (shouldRefresh) {
                        refresh();
                    }

                    if (!key.reset()) break;
                }
            } catch (Exception e) {
                LogService.error("[Sidebar] Ошибка наблюдателя: " + e.getMessage());
            }
        });
        watcherThread.setDaemon(true);
        watcherThread.start();
    }

    // Вспомогательный метод для глубокой регистрации
    private void registerRecursive(Path root, WatchService watcher) throws java.io.IOException {
        root.register(watcher,
                StandardWatchEventKinds.ENTRY_CREATE,
                StandardWatchEventKinds.ENTRY_DELETE,
                StandardWatchEventKinds.ENTRY_MODIFY);

        // Также регистрируем все существующие папки инстансов
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(root)) {
            for (Path path : stream) {
                if (Files.isDirectory(path)) {
                    path.register(watcher,
                            StandardWatchEventKinds.ENTRY_CREATE,
                            StandardWatchEventKinds.ENTRY_DELETE,
                            StandardWatchEventKinds.ENTRY_MODIFY);
                }
            }
        }
    }
}