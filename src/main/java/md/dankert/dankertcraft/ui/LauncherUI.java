package md.dankert.dankertcraft.ui;

import com.google.gson.JsonObject;
import md.dankert.dankertcraft.utils.LogService;
import com.google.gson.JsonParser;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import md.dankert.dankertcraft.core.GameLauncher;

// AWT (referenced via fully-qualified names) and ImageIO for tray icon
import javax.imageio.ImageIO;
import md.dankert.dankertcraft.utils.SingleInstanceManager;
import md.dankert.dankertcraft.utils.SystemContext;
import md.dankert.dankertcraft.utils.LanguageStrings;
import md.dankert.dankertcraft.utils.InstanceConfigHelper;
import md.dankert.dankertcraft.utils.BlockIcons;
import md.dankert.dankertcraft.config.ConfigManager;
import md.dankert.dankertcraft.cache.CacheManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;

public class LauncherUI extends Application {
    private final String workDir = SystemContext.getWorkingDirectory();
    private FlowPane allGamesGrid = new FlowPane();
    private HBox recentGamesBox = new HBox(15);
    private StackPane contentArea = new StackPane();
    private Sidebar sidebar;
    private Stage primaryStage;
    private String currentUsername = "DanKertPlayer";

    // НОВОЕ: Нижняя панель прогресса
    private DownloadStatusBar downloadStatusBar = new DownloadStatusBar();
    // Трекер запущенных процессов: имя -> Process
    private final Map<String, Process> runningProcesses = new ConcurrentHashMap<>();
    // Флаги состояния для binding в UI: имя -> BooleanProperty
    private final Map<String, BooleanProperty> runningProps = new ConcurrentHashMap<>();
    private final Map<String, BooleanProperty> launchingProps = new ConcurrentHashMap<>();
    private final java.util.Set<String> launchesInProgress = ConcurrentHashMap.newKeySet();
    private final Map<String, AtomicBoolean> stopRequests = new ConcurrentHashMap<>();

    @Override
    public void start(Stage primaryStage) {
        this.primaryStage = primaryStage;

        // 1. Загрузка данных
        ConfigManager.getInstance();
        CacheManager.getInstance().clearOldCache();
        this.currentUsername = ConfigManager.getInstance().getUsername();
        // ensure autorun setting is applied on launch in case config was true
        if (ConfigManager.getInstance().getBooleanSetting("autorun_on_startup", false)) {
            try {
                SystemContext.setAutorun(true);
            } catch (Exception e) {
                LogService.error("Failed to apply autorun setting on startup", e);
            }
        }

        cleanupIncompleteInstances();

        // 2. Инициализация UI компонентов
        sidebar = new Sidebar(
                this::showHomeContent,
                this::showInstallPage,
                this::showInstancePage,
                this::showSettingsPage
        );
        sidebar.setMinWidth(80);
        sidebar.setPrefWidth(80);

        contentArea.setStyle("-fx-background-color: " + Themes.Colors.BG_PRIMARY + ";");
        HBox.setHgrow(contentArea, Priority.ALWAYS);

        showHomeContent();

        // 3. Компоновка (Layout)
        VBox rightSide = new VBox(contentArea, downloadStatusBar);
        VBox.setVgrow(contentArea, Priority.ALWAYS);

        HBox mainLayout = new HBox(sidebar, rightSide);
        HBox.setHgrow(rightSide, Priority.ALWAYS);

        Scene scene = new Scene(mainLayout, 1100, 750);

        // 5. Настройка Stage (Окна)
        primaryStage.setTitle("DanKertCraft");
        
        // Включаем поддержку прозрачности для корректного отображения меню с закруглёнными углами
        try {
            primaryStage.initStyle(javafx.stage.StageStyle.DECORATED);
        } catch (Exception ignored) {}

        md.dankert.dankertcraft.utils.UIHelper.configureStage(primaryStage, scene);

        // Не закрываем JVM при закрытии окна — поддерживаем фоновый режим и трей
        Platform.setImplicitExit(false);
        primaryStage.setOnCloseRequest(ev -> {
            // Скрываем окно и остаёмся в фоне, если поддерживается трей
            ev.consume();
            primaryStage.hide();
            LogService.info("[UI] Окно закрыто (скрыто), процесс продолжает работать в фоне");
        });

        primaryStage.show();

        // Инициализируем single-instance командный обработчик и трей
        SingleInstanceManager.setCommandHandler(cmd -> {
            if (cmd == null) return;
            if (cmd.equalsIgnoreCase("show")) {
                Platform.runLater(this::showAndRestore);
            } else if (cmd.startsWith("launch:")) {
                String inst = cmd.substring("launch:".length());
                Platform.runLater(() -> startLaunchThread(inst));
            }
        });
        createSystemTray();

        // 6. Финальная загрузка данных в грид
        refreshGamesGrid();
    }

    // Метод для получения статус-бара из других окон (например, InstallWindow)
    public DownloadStatusBar getDownloadStatusBar() {
        return downloadStatusBar;
    }

    /**
     * Восстанавливает окно лаунчера из системного трея (или от скрытия).
     * ДОЛЖЕН вызываться через Platform.runLater() из потоков AWT.
     */
    private void showAndRestore() {
        if (primaryStage != null) {
            primaryStage.show();
            primaryStage.setIconified(false);
            primaryStage.toFront();
            LogService.info("[UI] Окно восстановлено из трея");
        }
    }

    private void startLaunchThread(String instanceName) {
        Process existingProcess = runningProcesses.get(instanceName);
        if (existingProcess != null && existingProcess.isAlive()) return;
        if (!launchesInProgress.add(instanceName)) return;
        stopRequests.remove(instanceName);

        if (!InstanceConfigHelper.isInstalled(workDir, instanceName)) {
            launchesInProgress.remove(instanceName);
                Platform.runLater(() -> md.dankert.dankertcraft.utils.UIHelper.showAlert(
                    new Alert(Alert.AlertType.WARNING, "Сборка не установлена до конца, установите её заново")));
            return;
        }
        BooleanProperty launchingProp = launchingProps.computeIfAbsent(instanceName, k -> new SimpleBooleanProperty(false));
        Platform.runLater(() -> launchingProp.set(true));
        md.dankert.dankertcraft.core.MinecraftInstaller launchInstaller =
            md.dankert.dankertcraft.core.MinecraftInstaller.getInstance(workDir);
        md.dankert.dankertcraft.core.InstallContext launchContext = launchInstaller.newContext(null);

        // Создаем таск для запуска, чтобы StatusBar его видел
        DownloadTask launchTask = new DownloadTask("dummy_url", new File(workDir, "temp")) {
            @Override
            protected Void call() throws Exception {
                Process gameProcess = null;
                final AtomicBoolean processStopRequest = new AtomicBoolean();
                try {
                    updateMessage("Подготовка к запуску...| | ");
                    launchContext.setListener(this);
                    
                    String launchRam = "4";
                    currentUsername = ConfigManager.getInstance().getUsername();

                    try {
                        JsonObject instanceJson = md.dankert.dankertcraft.utils.InstanceConfigHelper
                                .loadInstanceConfig(workDir, instanceName);
                        String configuredRam = md.dankert.dankertcraft.utils.InstanceConfigHelper.getRamGB(instanceJson);
                        if (configuredRam != null) {
                            launchRam = configuredRam.trim();
                        }

                        if (instanceJson.has("username") && !instanceJson.get("username").isJsonNull()) {
                            String configuredUsername = instanceJson.get("username").getAsString();
                            if (configuredUsername != null && !configuredUsername.trim().isEmpty()) {
                                currentUsername = configuredUsername.trim();
                            }
                        }
                    } catch (Exception configError) {
                        LogService.warn("[LauncherUI] Не удалось прочитать настройки сборки: " + configError.getMessage());
                    }

                    LogService.info("[LauncherUI] Запуск сборки " + instanceName + " — RAM: " + launchRam + ", ник: " + currentUsername);

                    GameLauncher launcher = new GameLauncher(workDir);
                    java.util.concurrent.atomic.AtomicBoolean fabricIncompatibility = new java.util.concurrent.atomic.AtomicBoolean();
                    launcher.setGameOutputListener(line -> {
                        String lower = line.toLowerCase(java.util.Locale.ROOT);
                        if (lower.contains("incompatible mods found") || lower.contains("requires fabric-api")) {
                            fabricIncompatibility.set(true);
                        }
                    });

                    // ИСПРАВЛЕНИЕ: Передаем 'this' как ProgressListener
                        final Process launchedProcess = launcher.launch(instanceName, launchRam, currentUsername,
                            this, launchContext);
                    gameProcess = launchedProcess;
                        stopRequests.put(instanceName, processStopRequest);

                    // Регистрируем процесс и отмечаем состояние "запущено" для UI
                    runningProcesses.put(instanceName, launchedProcess);
                    Platform.runLater(() -> launchingProp.set(false));
                    BooleanProperty prop = runningProps.get(instanceName);
                    if (prop != null) {
                        Platform.runLater(() -> prop.set(true));
                    }

                    Platform.runLater(() -> {
                        boolean showLog = md.dankert.dankertcraft.config.ConfigManager.getInstance().getBooleanSetting("show_log_window", false);
                        if (showLog) {
                            LogWindow crashMonitor = new LogWindow(instanceName);
                            crashMonitor.monitor(launchedProcess, processStopRequest);
                        }

                        // Скрывать окно при запуске игры — только если включена настройка
                        boolean hideOnLaunch = md.dankert.dankertcraft.config.ConfigManager.getInstance().getBooleanSetting("hide_launcher_on_game_start", false);
                        if (hideOnLaunch) {
                            primaryStage.hide();
                            LogService.info("[UI] Окно launcher скрыто по настройке hide_on_launch");
                        } else {
                            LogService.info("[UI] Окно launcher оставлено видимым (hide_on_launch выключен)");
                        }
                        // Скрываем статус-бар после успешного старта процесса игры
                        try { downloadStatusBar.hideBarWithAnimation(); } catch (Exception ignored) {}
                    });

                    // Ожидаем завершения игры в отдельном потоке (НЕ в UI)
                    int exitCode;
                    boolean interruptedWhileWaiting = false;
                    while (true) {
                        try {
                            exitCode = launchedProcess.waitFor();
                            break;
                        } catch (InterruptedException interrupted) {
                            interruptedWhileWaiting = true;
                        }
                    }
                    if (interruptedWhileWaiting) Thread.currentThread().interrupt();

                    // Снимаем флаг запущенной сборки
                    runningProcesses.remove(instanceName);
                    stopRequests.remove(instanceName, processStopRequest);
                    boolean stoppedByUser = processStopRequest.get();
                    if (prop != null) {
                        Platform.runLater(() -> prop.set(false));
                    }

                    if (stoppedByUser) {
                        LogService.info("[UI] Игра остановлена пользователем (код " + exitCode + ")");
                    } else {
                        LogService.info("[UI] Игра завершила работу с кодом: " + exitCode);
                    }

                    // Показываем launcher после завершения игры
                    final int completedExitCode = exitCode;
                    Platform.runLater(() -> {
                        primaryStage.show();
                        if (!stoppedByUser && completedExitCode != 0 && fabricIncompatibility.get()) {
                            showModsPage(instanceName, "Fabric", true);
                        } else if (!stoppedByUser && completedExitCode != 0) {
                            md.dankert.dankertcraft.utils.UIHelper.showAlert(new Alert(Alert.AlertType.WARNING,
                                "Игра закрылась с кодом: " + completedExitCode + "\n\nПроверьте логи для деталей."));
                        }
                        downloadStatusBar.hideBar();
                        LogService.info("[UI] Окно launcher показано снова");
                    });
                } catch (Exception ex) {
                    if (launchContext.isCancelled()) {
                        cancel(false);
                        return null;
                    }
                    LogService.error("[UI] Критическая ошибка запуска: " + ex.getMessage(), ex);
                    stopRequests.remove(instanceName, processStopRequest);
                    Platform.runLater(() -> {
                        primaryStage.show();
                        md.dankert.dankertcraft.utils.UIHelper.showAlert(
                            new Alert(Alert.AlertType.ERROR, "Ошибка запуска: " + ex.getMessage()));
                        downloadStatusBar.hideBar();
                    });
                    // Сбрасываем состояние запущенной сборки при ошибке.
                    runningProcesses.remove(instanceName);
                    BooleanProperty propErr = runningProps.get(instanceName);
                    if (propErr != null) {
                        Platform.runLater(() -> propErr.set(false));
                    }
                    throw ex;
                } finally {
                    stopRequests.remove(instanceName, processStopRequest);
                    if (gameProcess != null && gameProcess.isAlive()) {
                        boolean interruptedWhileWaiting = false;
                        while (gameProcess.isAlive()) {
                            try {
                                gameProcess.waitFor();
                            } catch (InterruptedException interrupted) {
                                interruptedWhileWaiting = true;
                            }
                        }
                        if (interruptedWhileWaiting) Thread.currentThread().interrupt();
                    }
                    launchesInProgress.remove(instanceName);
                    Platform.runLater(() -> {
                        if (launchingProp.get()) launchingProp.set(false);
                    });
                }
                return null;
            }
        };

        launchTask.setInstaller(launchInstaller);
        launchTask.setInstallContext(launchContext);

        // Запускаем отображение в статус-баре
        downloadStatusBar.start("Запуск " + instanceName, launchTask);
        try {
            new Thread(launchTask).start();
        } catch (RuntimeException startError) {
            launchesInProgress.remove(instanceName);
            Platform.runLater(() -> launchingProp.set(false));
            throw startError;
        }
    }

    // Останавливает запущенный процесс игры для указанной сборки (если найден)
    private void stopInstance(String instanceName) {
        Process p = runningProcesses.get(instanceName);
        if (p != null && p.isAlive()) {
            try {
                LogService.info("[UI] Останавливаем экземпляр: " + instanceName);
                stopRequests.computeIfAbsent(instanceName, key -> new AtomicBoolean()).set(true);
                p.destroy();
            } catch (Exception e) {
                stopRequests.remove(instanceName);
                LogService.error("[UI] Не удалось остановить экземпляр: " + instanceName, e);
            }
        }
    }

    // --- ВСТРОЕННЫЕ СТРАНИЦЫ ---
    public javafx.stage.Window getMainWindow() {
        return primaryStage;
    }

    public StackPane getContentArea() {
        return contentArea;
    }

     public void showSettingsPage() {
        contentArea.getChildren().clear();
        contentArea.getChildren().add(new SettingsWindow(this).createView());
    }

    public void showInstallPage() {
        contentArea.getChildren().clear();
        contentArea.getChildren().add(new InstallWindow(this).createView(this::showHomeContent));
    }

    public void showModsPage(String instanceName, String instanceType) {
        showModsPage(instanceName, instanceType, false);
    }

    private void showModsPage(String instanceName, String instanceType, boolean offerMissingDependencies) {
        contentArea.getChildren().clear();
        ModsPage modsPage = new ModsPage(this, instanceName, instanceType);
        contentArea.getChildren().add(modsPage.createView(showInstancePageFor(instanceName)));
        if (offerMissingDependencies) Platform.runLater(modsPage::promptInstallMissing);
    }

    private Runnable showInstancePageFor(String instanceName) {
        return () -> {
            contentArea.getChildren().clear();
            BooleanProperty running = runningProps.computeIfAbsent(instanceName, key -> new SimpleBooleanProperty(false));
            BooleanProperty launching = launchingProps.computeIfAbsent(instanceName, key -> new SimpleBooleanProperty(false));
            contentArea.getChildren().add(wrapInScroll(new InstanceView(instanceName, this::startLaunchThread,
                    this::showHomeContent, running, launching, this::stopInstance,
                    (name, type) -> showModsPage(name, type))));
        };
    }

    private ScrollPane wrapInScroll(InstanceView instanceView) {
        ScrollPane scrollPane = new ScrollPane(instanceView);
        scrollPane.setFitToWidth(true);
        scrollPane.setFitToHeight(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setStyle("-fx-background: transparent; -fx-background-color: transparent;");
        scrollPane.getStyleClass().add("instance-page-scroll");
        scrollPane.setVvalue(0);
        return scrollPane;
    }

     private void showHomeContent() {
        contentArea.getChildren().clear();
        VBox homeLayout = new VBox(25);
        homeLayout.setPadding(new Insets(30));

        // Увеличиваем NewsPanel
        NewsPanel newsPanel = new NewsPanel();
        VBox.setVgrow(newsPanel, Priority.ALWAYS);

        Label allTitle = new Label();
        allTitle.textProperty().bind(LanguageStrings.textProperty("menu.all.title"));
        allTitle.setStyle("-fx-font-weight: bold; -fx-opacity: 0.4; -fx-font-size: 11px;");

        allGamesGrid.setHgap(20);
        allGamesGrid.setVgap(20);

        ScrollPane scroll = new ScrollPane(homeLayout);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent;");

        homeLayout.getChildren().addAll(newsPanel, allTitle, allGamesGrid);
        contentArea.getChildren().add(scroll);
    }

    public void refreshGamesGrid() {
        Platform.runLater(() -> {
            allGamesGrid.getChildren().clear();
            File instancesDir = new File(workDir, "instances");
            if (!instancesDir.exists()) instancesDir.mkdirs();
            File[] folders = instancesDir.listFiles(File::isDirectory);
            if (folders != null) {
                Arrays.sort(folders, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File f : folders) {
                    if (InstanceConfigHelper.isInstalled(workDir, f.getName())) {
                        allGamesGrid.getChildren().add(createGameCard(f.getName()));
                    }
                }
            }
            // updateRecentList(); // Удалено: показываем только все сборки
            if (sidebar != null) sidebar.refresh();
        });
    }

    private void cleanupIncompleteInstances() {
        String osName = System.getProperty("os.name", "").toLowerCase();
        if (osName.contains("win")) {
            File workDirectory = new File(workDir);
            String absolutePath = workDirectory.getAbsolutePath();
            if (absolutePath.length() > 120) {
                LogService.warn("[LauncherUI] Папка данных слишком глубоко, возможны ошибки Windows (лимит 260 символов)");
            }
            for (int i = 0; i < absolutePath.length(); i++) {
                if (absolutePath.charAt(i) > 127) {
                    LogService.info("[LauncherUI] Путь папки данных содержит символы вне ASCII: " + absolutePath);
                    break;
                }
            }
        }

        File instancesDir = new File(workDir, "instances");
        if (!instancesDir.exists()) instancesDir.mkdirs();
        File[] folders = instancesDir.listFiles(File::isDirectory);
        if (folders == null) return;

        for (File folder : folders) {
            if (!InstanceConfigHelper.isInstalled(workDir, folder.getName())) {
                if (containsUserData(folder)) {
                    LogService.warn("[LauncherUI] Недоустановленная сборка " + folder.getName()
                            + " содержит пользовательские данные, пропуск");
                } else {
                    SystemContext.removeLegacyHomeLink(folder);
                    md.dankert.dankertcraft.utils.SystemContext.deleteDirectory(folder);
                    LogService.info("[LauncherUI] Удалена недоустановленная сборка " + folder.getName());
                }
            }
        }
    }

    private boolean containsUserData(File instanceDir) {
        String[] names = {"saves", "mods", "resourcepacks", "screenshots"};
        for (String name : names) {
            File folder = new File(instanceDir, name);
            if (folder.isDirectory()) {
                File[] children = folder.listFiles();
                if (children != null && children.length > 0) return true;
            }
        }
        return false;
    }

    private void updateRecentList() {
        recentGamesBox.getChildren().clear();
        File instancesDir = new File(workDir, "instances");
        File[] folders = instancesDir.listFiles(File::isDirectory);
        if (folders != null && folders.length > 0) {
            Arrays.sort(folders, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            for (int i = 0; i < Math.min(folders.length, 3); i++) {
                recentGamesBox.getChildren().add(createRecentMiniCard(folders[i].getName()));
            }
        }
    }

    private VBox createGameCard(String name) {
        VBox card = new VBox(12);
        card.getStyleClass().add("game-card");
        card.setAlignment(Pos.CENTER);
        card.setPadding(new Insets(15));
        card.setPrefSize(160, 190);
        card.getChildren().addAll(createIconForInstance(name, 80), new Label(name));
        card.setOnMouseClicked(e -> showInstancePage(name));
        return card;
    }

    private StackPane createIconForInstance(String instanceName, int size) {
        String iconName = getIconNameFromInstance(instanceName);
        ImageView iv = createIcon(iconName, size);
        StackPane sp = new StackPane(iv);
        sp.setPrefSize(size, size);
        sp.setMaxSize(size, size);
        // Если iconName == null — показываем индикатор загрузки
        if (iconName == null) {
            ProgressIndicator pi = new ProgressIndicator();
            pi.setPrefSize(Math.max(24, size/3), Math.max(24, size/3));
            Label lbl = new Label(LanguageStrings.get("label.downloading"));
            lbl.setStyle("-fx-text-fill: " + Themes.Colors.TEXT_SECONDARY + "; -fx-font-size: 11px;");
            VBox overlay = new VBox(6, pi, lbl);
            overlay.setAlignment(Pos.CENTER);
            sp.getChildren().add(overlay);
        }
        return sp;
    }

    private HBox createRecentMiniCard(String name) {
        HBox card = new HBox(12);
        card.getStyleClass().add("recent-card");
        card.setAlignment(Pos.CENTER_LEFT);
        card.setPadding(new Insets(10, 15, 10, 15));
        card.setPrefWidth(280);
        card.getChildren().addAll(createIcon(getIconNameFromInstance(name), 40), new Label(name));
        card.setOnMouseClicked(e -> showInstancePage(name));
        return card;
    }

    private void showInstancePage(String instanceName) {
        Platform.runLater(() -> {
            contentArea.getChildren().clear();
            BooleanProperty prop = runningProps.computeIfAbsent(instanceName, k -> new SimpleBooleanProperty(false));
            BooleanProperty launching = launchingProps.computeIfAbsent(instanceName, k -> new SimpleBooleanProperty(false));
                InstanceView view = new InstanceView(instanceName, this::startLaunchThread, this::showHomeContent,
                    prop, launching, this::stopInstance, (name, type) -> showModsPage(name, type));
            contentArea.getChildren().add(wrapInScroll(view));
        });
    }

    private String getIconNameFromInstance(String instanceName) {
        String configuredIcon = null;
        try {
            File configFile = new File(workDir, "instances" + File.separator + instanceName + File.separator + "instance.json");
            if (configFile.exists()) {
                JsonObject json = JsonParser.parseString(Files.readString(configFile.toPath())).getAsJsonObject();
                boolean downloaded = json.has("downloaded") && json.get("downloaded").getAsBoolean();
                if (!downloaded) return null; // не показываем иконку пока не скачано полностью
                if (json.has("icon")) configuredIcon = json.get("icon").getAsString();
            }
        } catch (Exception e) {}
        return BlockIcons.resolve(configuredIcon, instanceName);
    }

    private ImageView createIcon(String iconName, int size) {
        ImageView iv = new ImageView();
        iv.setFitWidth(size); iv.setFitHeight(size);
        iv.setPreserveRatio(true);
        try {
            if (iconName == null) {
                // Не показываем дефолтную иконку, пока ресурс ещё не скачан
                iv.setOpacity(0.0);
                return iv;
            }

            Image img = null;
            String resolved = BlockIcons.resolve(iconName, null);
            if (resolved != null && resolved.startsWith("custom:")) {
                // Используем File.separator для кроссплатформности
                File file = new File(workDir, "custom_icons" + File.separator
                        + resolved.substring("custom:".length()));
                if (file.exists() && file.canRead()) {
                    try (FileInputStream fis = new FileInputStream(file)) {
                        img = new Image(fis);
                        if (img.isError()) {
                            LogService.warn("[LauncherUI] Ошибка загрузки кастомной иконки (образ некорректен) " + iconName);
                            img = null;
                        }
                    } catch (Exception e) {
                        LogService.warn("[LauncherUI] Ошибка загрузки кастомной иконки " + iconName + ": " + e.getMessage());
                    }
                }
            } else if (resolved != null) {
                try (InputStream stream = BlockIcons.open(resolved).orElseThrow()) {
                    img = new Image(stream);
                    if (img.isError()) {
                        LogService.warn("[LauncherUI] Ошибка загрузки иконки (образ некорректен) " + resolved);
                        img = null;
                    }
                } catch (Exception e) {
                    LogService.warn("[LauncherUI] Ошибка преобразования потока иконки: " + e.getMessage());
                }
            }
            if (img != null) {
                iv.setImage(img);
            } else {
                LogService.warn("[LauncherUI] Не удалось загрузить иконку для " + iconName);
            }
        } catch (Exception e) {
            LogService.error("[LauncherUI] Ошибка при загрузке иконки: " + e.getMessage(), e);
        }
        return iv;
    }

    private void createSystemTray() {
        TrayManager.install(primaryStage, workDir, name -> startLaunchThread(name));
    }



    /**
     * Собирает список до 3-х недавно запущенных инстансов (по last_launch).
     */

    public static void main(String[] args) {
        final int SINGLE_PORT = 42345;
        if (!SingleInstanceManager.tryAcquire(SINGLE_PORT)) {
            SingleInstanceManager.notifyExisting(SINGLE_PORT, "show");
            System.exit(0);
        }
        launch(args);
    }
}