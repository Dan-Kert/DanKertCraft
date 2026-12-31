package md.dankert.dankertcraft.ui;

import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.geometry.Rectangle2D;
import javafx.scene.input.MouseEvent;
import md.dankert.dankertcraft.utils.InstanceConfigHelper;
import md.dankert.dankertcraft.utils.LanguageStrings;
import md.dankert.dankertcraft.utils.SystemContext;
import md.dankert.dankertcraft.utils.LogService;
import md.dankert.dankertcraft.utils.IconProvider;
import md.dankert.dankertcraft.utils.BlockIcons;
import md.dankert.dankertcraft.config.ConfigManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.awt.Desktop;
import java.util.Comparator;
import java.util.function.Consumer;
import javafx.beans.property.BooleanProperty;
import java.util.List;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.stream.Collectors;
import javafx.animation.TranslateTransition;
import javafx.util.Duration;
import javafx.scene.shape.Rectangle;
import java.lang.management.ManagementFactory;
import java.util.regex.Pattern;

public class InstanceView extends VBox {

    private static final double SCREENSHOT_CARD_PADDING = 18;
    private static final double SCREENSHOT_CARD_RADIUS = 16;
    private static final double SCREENSHOT_CARD_BORDER_WIDTH = 1;
    private static final double SCREENSHOT_CARD_SPACING = 16;
    private static final double SCREENSHOT_HEADER_SPACING = 8;
    private static final double SCREENSHOT_TITLE_FONT_SIZE = 16;
    private static final double SCREENSHOT_ASPECT_RATIO = 285.0 / 170.0;
    private static final double SCREENSHOT_TARGET_CELL_WIDTH = 285;
    private static final int SCREENSHOT_MIN_VISIBLE_COUNT = 1;
    private static final double SCREENSHOT_MAX_CELL_WIDTH = SCREENSHOT_TARGET_CELL_WIDTH * 1.25;
    private static final double SCREENSHOT_PREVIEW_RADIUS = 12;
    private static final double SCREENSHOT_PREVIEW_GAP = 16;
    private static final double SCREENSHOT_ZOOM_BUTTON_SIZE = 30;
    private static final double SCREENSHOT_ZOOM_BUTTON_RADIUS = 8;
    private static final double SCREENSHOT_ZOOM_BUTTON_INSET = 10;
    private static final double SCREENSHOT_ZOOM_ICON_SIZE = 16;
    private static final double SCREENSHOT_ARROW_BUTTON_SIZE = 36;
    private static final double SCREENSHOT_ARROW_FONT_SIZE = 26;
    private static final double SCREENSHOT_ANIMATION_MILLIS = 250;
    private static final double SCREENSHOT_IMAGE_RESOLUTION_SCALE = 2;
    private static final double SCREENSHOT_DISABLED_OPACITY = 0.3;
    private static final int SCREENSHOTS_MAX_COUNT = 12;

    private final String workDir = SystemContext.getWorkingDirectory();
    private final String instanceName;
    private JsonObject config;
    private final Runnable onRefreshNeeded; // Чтобы обновить UI после удаления/изменений
    private final java.util.function.BiConsumer<String, String> openModsPage;
    private boolean exporting;
    private MenuItem exportItem;
    private ProgressIndicator exportProgress;

    /**
     * Получить переведённую строку
     */
    private String t(String key) {
        return LanguageStrings.get(key);
    }

    public InstanceView(String instanceName, Consumer<String> onLaunch, Runnable onRefreshNeeded, BooleanProperty runningProp, BooleanProperty launchingProp, Consumer<String> onStop,
                        java.util.function.BiConsumer<String, String> openModsPage) {
        this.instanceName = instanceName;
        this.onRefreshNeeded = onRefreshNeeded;
        this.openModsPage = openModsPage;
        loadConfig();

        this.setPadding(new Insets(30, 50, 50, 50));
        this.setSpacing(30);
        this.setMinWidth(0);
        this.setMaxWidth(Double.MAX_VALUE);
        // Allow Themes to control background color
        this.setStyle("");

        // --- ВЕРХНЯЯ ПАНЕЛЬ ---
        HBox topBar = new HBox();
        topBar.setAlignment(Pos.CENTER_RIGHT);

        Button settingsBtn = IconProvider.createButtonWithIcon("button.settings");
        settingsBtn.getStyleClass().add("settings-button");
        settingsBtn.setStyle("-fx-background-color: " + Themes.Colors.BG_TERTIARY + "; -fx-text-fill: white; -fx-padding: 8 15; -fx-background-radius: 5; -fx-cursor: hand;");

        exportProgress = new ProgressIndicator();
        exportProgress.setMaxSize(20, 20);
        exportProgress.setVisible(false);
        exportProgress.setManaged(false);

        ContextMenu settingsMenu = new ContextMenu();
        settingsMenu.getStyleClass().add("instance-settings-menu");

        MenuItem editIcon = new MenuItem(IconProvider.extractText(t("button.change.icon")));
        if (IconProvider.hasIconPrefix(t("button.change.icon"))) {
            editIcon.setGraphic(IconProvider.getIconByName(IconProvider.extractIconName(t("button.change.icon")), 14));
        }
        
        MenuItem editSettings = new MenuItem(IconProvider.extractText(t("button.change.settings")));
        if (IconProvider.hasIconPrefix(t("button.change.settings"))) {
            editSettings.setGraphic(IconProvider.getIconByName(IconProvider.extractIconName(t("button.change.settings")), 14));
        }
        
        MenuItem changeNickname = new MenuItem(IconProvider.extractText(t("button.change.nickname")));
        if (IconProvider.hasIconPrefix(t("button.change.nickname"))) {
            changeNickname.setGraphic(IconProvider.getIconByName(IconProvider.extractIconName(t("button.change.nickname")), 14));
        }
        
        exportItem = new MenuItem(IconProvider.extractText(t("button.export.build")));
        if (IconProvider.hasIconPrefix(t("button.export.build"))) {
            exportItem.setGraphic(IconProvider.getIconByName(IconProvider.extractIconName(t("button.export.build")), 14));
        }
        
        MenuItem delete = new MenuItem(IconProvider.extractText(t("button.delete.build")));
        if (IconProvider.hasIconPrefix(t("button.delete.build"))) {
            delete.setGraphic(IconProvider.getIconByName(IconProvider.extractIconName(t("button.delete.build")), 14));
        }

        delete.getStyleClass().add("danger-menu-item");

        settingsMenu.getItems().addAll(editIcon, editSettings, changeNickname, new SeparatorMenuItem(), exportItem, delete);

        // Обработка клика по кнопке настроек
        settingsBtn.setOnAction(e -> {
            settingsMenu.show(settingsBtn, javafx.geometry.Side.BOTTOM, 0, 5);
        });

        // Логика действий
        editSettings.setOnAction(e -> showEditWindow());
        changeNickname.setOnAction(e -> changePlayerNickname());
        exportItem.setOnAction(e -> exportBuild());
        delete.setOnAction(e -> deleteInstance());
        editIcon.setOnAction(e -> {
            new IconSelector(newIcon -> {
                updateConfigField("icon", newIcon);
                onRefreshNeeded.run();
            }).show();
        });

        topBar.getChildren().addAll(settingsBtn, exportProgress);

        // --- ХЕДЕР (Иконка + Название) ---
        HBox header = new HBox(30);
        header.setAlignment(Pos.CENTER_LEFT);

        String iconName = InstanceConfigHelper.getIcon(config, instanceName);
        ImageView iconView = loadIcon(iconName, 120);

        VBox titleBox = new VBox(5);
        Label title = new Label(instanceName.toUpperCase());
        title.setStyle("-fx-font-size: 32px; -fx-font-weight: bold; -fx-text-fill: white;");

        Label statusLabel = new Label(IconProvider.extractText(t("label.ready")));
        statusLabel.setStyle("-fx-text-fill: " + Themes.Colors.SUCCESS_COLOR + "; -fx-font-size: 14px;");
        titleBox.getChildren().addAll(title, statusLabel);
        header.getChildren().addAll(iconView, titleBox);

        // --- ИНФО-БАР (Статистика) ---
        HBox infoBar = new HBox(40);
        infoBar.setPadding(new Insets(20));
        infoBar.setStyle("-fx-background-radius: 10; -fx-border-color: #252525; -fx-border-radius: 10;");

        // Новое поле хранит секунды; минуты отображения вычисляются из него.
        String playtimeDisplay = "0ч 0м";
        if (config.has("playtimeSeconds")) {
            long minutes = Math.max(0L, config.get("playtimeSeconds").getAsLong()) / 60L;
            long hours = minutes / 60;
            long mins = minutes % 60;
            playtimeDisplay = hours + "ч " + mins + "м";
        } else if (config.has("playtime_minutes")) {
            long minutes = config.get("playtime_minutes").getAsLong();
            long hours = minutes / 60;
            long mins = minutes % 60;
            playtimeDisplay = hours + "ч " + mins + "м";
        } else if (config.has("playtime")) {
            playtimeDisplay = config.get("playtime").getAsString();
        }

        infoBar.getChildren().addAll(
                createInfoStat(t("stat.version"), config.has("version") ? config.get("version").getAsString() : "1.20.1"),
                createInfoStat(t("stat.type"), config.has("type") ? config.get("type").getAsString() : "Vanilla"),
                createInfoStat(t("stat.memory"), (config.has("ram") ? config.get("ram").getAsString() : "4") + " GB"),
                createInfoStat("JAVA", config.has("javaPath") ? config.get("javaPath").getAsString() : "Auto"),
                createInfoStat(t("stat.launches"), config.has("launches") ? String.valueOf(config.get("launches").getAsInt()) : "0"),
                createInfoStat(t("stat.playtime"), playtimeDisplay)
        );

        HBox.setHgrow(infoBar, Priority.ALWAYS);

        // --- КНОПКИ ДЕЙСТВИЙ ---
        HBox actions = new HBox(15);
        actions.setAlignment(Pos.CENTER_LEFT);

        Button playBtn = createActionButton(IconProvider.extractText(t("button.play")), true, "play-btn");
        if (launchingProp != null) playBtn.disableProperty().bind(launchingProp);
        if (IconProvider.hasIconPrefix(t("button.play"))) {
            playBtn.setGraphic(IconProvider.getIconByName(IconProvider.extractIconName(t("button.play")), 16));
            playBtn.getStyleClass().add("icon-" + IconProvider.extractIconName(t("button.play")));
        }
        applyGlassmorphismStyle(playBtn, true, runningProp);
        // bind text to running state: PLAY <-> STOP
        if (runningProp != null) {
            playBtn.textProperty().bind(
                    javafx.beans.binding.Bindings.when(runningProp)
                            .then(LanguageStrings.textProperty("button.stop"))
                            .otherwise(LanguageStrings.textProperty("button.play"))
            );
        }
        playBtn.setOnAction(e -> {
            if (runningProp != null && runningProp.get()) {
                if (onStop != null) onStop.accept(instanceName);
            } else {
                onLaunch.accept(instanceName);
            }
        });

        Button folderBtn = createActionButton(IconProvider.extractText(t("button.open.folder")), false, "folder-btn");
        if (IconProvider.hasIconPrefix(t("button.open.folder"))) {
            folderBtn.setGraphic(IconProvider.getIconByName(IconProvider.extractIconName(t("button.open.folder")), 16));
            folderBtn.getStyleClass().add("icon-" + IconProvider.extractIconName(t("button.open.folder")));
        }
        applyGlassmorphismStyle(folderBtn, false, null);
        folderBtn.setOnAction(e -> openFolderAsync());

        actions.getChildren().addAll(playBtn, folderBtn);

        // Кнопка МОДЫ для Fabric и Forge версий
        String instanceType = config.has("type") ? config.get("type").getAsString() : "Vanilla";
        if ("Fabric".equals(instanceType) || "Forge".equals(instanceType)) {
            Button modsBtn = createActionButton(t("button.mods"), false, "mods-btn");
            applyGlassmorphismStyle(modsBtn, false, null); // false = вторичный стиль
            modsBtn.setOnAction(e -> openModsFolder());
            actions.getChildren().add(modsBtn);
        }

        // Добавляем основные блоки
        this.getChildren().addAll(topBar, header, actions, infoBar);

        // Добавляем секцию скриншотов
        VBox screenshotsSection = createScreenshotsSection();
        this.getChildren().add(screenshotsSection);
    }

    // --- СЕКЦИЯ СКРИНШОТОВ ---
    private VBox createScreenshotsSection() {
        VBox container = new VBox(SCREENSHOT_CARD_SPACING);
        container.setMinWidth(0);
        container.setMaxWidth(Double.MAX_VALUE);
        container.setStyle("-fx-background-color: " + Themes.Colors.BG_SECONDARY
            + "; -fx-border-color: " + Themes.Colors.BORDER_COLOR
            + "; -fx-border-width: " + SCREENSHOT_CARD_BORDER_WIDTH
            + "; -fx-background-radius: " + SCREENSHOT_CARD_RADIUS
            + "; -fx-border-radius: " + SCREENSHOT_CARD_RADIUS
            + "; -fx-padding: " + SCREENSHOT_CARD_PADDING + ";");
        container.setVisible(false);
        container.setManaged(false);

        Label head = new Label(t("label.screenshots"));
        head.setStyle("-fx-font-size: " + SCREENSHOT_TITLE_FONT_SIZE + "px; -fx-text-fill: "
            + Themes.Colors.TEXT_PRIMARY + "; -fx-font-weight: bold;");
        Button previousButton = createScreenshotArrow("‹");
        Button nextButton = createScreenshotArrow("›");
        HBox navigation = new HBox(SCREENSHOT_HEADER_SPACING, previousButton, nextButton);
        navigation.setAlignment(Pos.CENTER_RIGHT);
        HBox header = new HBox(head, navigation);
        header.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(navigation, Priority.ALWAYS);

        HBox gallery = new HBox(SCREENSHOT_PREVIEW_GAP);
        gallery.setAlignment(Pos.CENTER_LEFT);
        gallery.setManaged(false);
        Pane viewport = new Pane(gallery);
        viewport.setMinWidth(0);
        viewport.setPrefWidth(0);
        viewport.setMaxWidth(Double.MAX_VALUE);
        viewport.setMinHeight(0);
        viewport.setPrefHeight(0);
        viewport.setMaxHeight(Double.MAX_VALUE);
        gallery.setLayoutX(0);
        gallery.setLayoutY(0);

        Rectangle viewportClip = new Rectangle();
        viewportClip.setArcWidth(SCREENSHOT_PREVIEW_RADIUS * 2);
        viewportClip.setArcHeight(SCREENSHOT_PREVIEW_RADIUS * 2);
        viewport.setClip(viewportClip);
        viewport.widthProperty().addListener((observable, oldWidth, newWidth) ->
            viewportClip.setWidth(newWidth.doubleValue()));
        viewport.heightProperty().addListener((observable, oldHeight, newHeight) ->
            viewportClip.setHeight(newHeight.doubleValue()));

        TranslateTransition transition = new TranslateTransition(
            Duration.millis(SCREENSHOT_ANIMATION_MILLIS), gallery);
        int[] firstVisibleIndex = {0};
        int[] visibleCount = {1};
        double[] cellWidth = {SCREENSHOT_TARGET_CELL_WIDTH};
        double[] cellHeight = {SCREENSHOT_TARGET_CELL_WIDTH / SCREENSHOT_ASPECT_RATIO};
        Runnable[] updateNavigation = new Runnable[1];
        Runnable relayout = () -> {
            double viewportWidth = viewport.getWidth();
            if (viewportWidth <= 0) return;

            int count = gallery.getChildren().size();
                visibleCount[0] = Math.max(SCREENSHOT_MIN_VISIBLE_COUNT, (int) Math.round(
                    (viewportWidth + SCREENSHOT_PREVIEW_GAP)
                            / (SCREENSHOT_TARGET_CELL_WIDTH + SCREENSHOT_PREVIEW_GAP)));
                while ((viewportWidth - (visibleCount[0] - 1) * SCREENSHOT_PREVIEW_GAP)
                    / visibleCount[0] > SCREENSHOT_MAX_CELL_WIDTH) {
                visibleCount[0]++;
                }
            cellWidth[0] = (viewportWidth - (visibleCount[0] - 1) * SCREENSHOT_PREVIEW_GAP)
                    / visibleCount[0];
            cellHeight[0] = cellWidth[0] / SCREENSHOT_ASPECT_RATIO;
            int maxIndex = Math.max(0, count - visibleCount[0]);
            firstVisibleIndex[0] = Math.min(firstVisibleIndex[0], maxIndex);

            viewport.setMinHeight(cellHeight[0]);
            viewport.setPrefHeight(cellHeight[0]);
            viewport.resize(viewportWidth, cellHeight[0]);
            gallery.setSpacing(SCREENSHOT_PREVIEW_GAP);
            gallery.resize(count == 0 ? 0
                            : count * cellWidth[0] + (count - 1) * SCREENSHOT_PREVIEW_GAP,
                    cellHeight[0]);
            for (javafx.scene.Node node : gallery.getChildren()) {
                if (!(node instanceof StackPane tile)) continue;
                tile.setMinSize(cellWidth[0], cellHeight[0]);
                tile.setPrefSize(cellWidth[0], cellHeight[0]);
                tile.setMaxSize(cellWidth[0], cellHeight[0]);
                Rectangle tileClip = (Rectangle) tile.getClip();
                tileClip.setWidth(cellWidth[0]);
                tileClip.setHeight(cellHeight[0]);
                ImageView imageView = (ImageView) tile.getProperties().get("screenshotImageView");
                if (imageView != null) {
                    imageView.setFitWidth(cellWidth[0]);
                    imageView.setFitHeight(cellHeight[0]);
                    applyScreenshotCover(imageView, (Image) imageView.getImage());
                }
                Button zoomButton = (Button) tile.getProperties().get("screenshotZoomButton");
                if (zoomButton != null) {
                    StackPane.setMargin(zoomButton, new Insets(0,
                            SCREENSHOT_ZOOM_BUTTON_INSET, SCREENSHOT_ZOOM_BUTTON_INSET, 0));
                }
            }
            gallery.layout();
            transition.stop();
            gallery.setTranslateX(-firstVisibleIndex[0]
                    * (cellWidth[0] + SCREENSHOT_PREVIEW_GAP));
                container.requestLayout();
                InstanceView.this.requestLayout();
            if (updateNavigation[0] != null) updateNavigation[0].run();
        };
        updateNavigation[0] = () -> {
            int maxIndex = Math.max(0, gallery.getChildren().size() - visibleCount[0]);
            boolean atStart = firstVisibleIndex[0] == 0;
            boolean atEnd = firstVisibleIndex[0] >= maxIndex;
            previousButton.setDisable(atStart);
            nextButton.setDisable(atEnd);
            previousButton.setOpacity(atStart ? SCREENSHOT_DISABLED_OPACITY : 1);
            nextButton.setOpacity(atEnd ? SCREENSHOT_DISABLED_OPACITY : 1);
        };
        viewport.widthProperty().addListener((observable, oldWidth, newWidth) -> relayout.run());
        previousButton.setOnAction(event -> moveScreenshotCarousel(
            -1, gallery, transition, firstVisibleIndex, visibleCount,
                cellWidth, updateNavigation[0]));
        nextButton.setOnAction(event -> moveScreenshotCarousel(
            1, gallery, transition, firstVisibleIndex, visibleCount,
                cellWidth, updateNavigation[0]));
        updateNavigation[0].run();

        container.getChildren().addAll(header, viewport);

        // Сканируем файлы в отдельном потоке; Image загружается JavaFX в фоне.
        new Thread(() -> {
            try {
                File screenshotsDir = new File(workDir, "instances/" + instanceName + "/screenshots");
                List<File> images = new ArrayList<>();
                if (screenshotsDir.exists() && screenshotsDir.isDirectory()) {
                    File[] arr = screenshotsDir.listFiles((d, name) -> {
                        String n = name.toLowerCase();
                        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".bmp") || n.endsWith(".gif");
                    });
                    if (arr != null) {
                        images = Arrays.stream(arr)
                                .sorted(Comparator.comparingLong(File::lastModified).reversed())
                                .limit(SCREENSHOTS_MAX_COUNT)
                                .collect(Collectors.toList());
                    }
                }

                List<File> screenshots = images;
                Platform.runLater(() -> {
                    if (screenshots.isEmpty()) return;
                    List<StackPane> tiles = new ArrayList<>();
                    for (File imgFile : screenshots) {
                        try {
                            Image image = new Image(imgFile.toURI().toString(),
                                    SCREENSHOT_TARGET_CELL_WIDTH * SCREENSHOT_IMAGE_RESOLUTION_SCALE,
                                    SCREENSHOT_TARGET_CELL_WIDTH / SCREENSHOT_ASPECT_RATIO
                                            * SCREENSHOT_IMAGE_RESOLUTION_SCALE,
                                    true, true, true);
                            ImageView imageView = new ImageView(image);
                            imageView.setFitWidth(SCREENSHOT_TARGET_CELL_WIDTH);
                            imageView.setFitHeight(SCREENSHOT_TARGET_CELL_WIDTH / SCREENSHOT_ASPECT_RATIO);
                            imageView.setPreserveRatio(true);
                            imageView.setSmooth(true);
                            image.widthProperty().addListener((observable, oldWidth, newWidth) ->
                                    applyScreenshotCover(imageView, image));
                            image.heightProperty().addListener((observable, oldHeight, newHeight) ->
                                    applyScreenshotCover(imageView, image));
                            applyScreenshotCover(imageView, image);

                            StackPane tile = new StackPane(imageView);
                            double initialCellHeight = SCREENSHOT_TARGET_CELL_WIDTH / SCREENSHOT_ASPECT_RATIO;
                            tile.setMinSize(SCREENSHOT_TARGET_CELL_WIDTH, initialCellHeight);
                            tile.setPrefSize(SCREENSHOT_TARGET_CELL_WIDTH, initialCellHeight);
                            tile.setMaxSize(SCREENSHOT_TARGET_CELL_WIDTH, initialCellHeight);
                            Rectangle tileClip = new Rectangle(SCREENSHOT_TARGET_CELL_WIDTH, initialCellHeight);
                            tileClip.setArcWidth(SCREENSHOT_PREVIEW_RADIUS * 2);
                            tileClip.setArcHeight(SCREENSHOT_PREVIEW_RADIUS * 2);
                            tile.setClip(tileClip);
                            tile.setOnMouseClicked(event -> showImageModal(imgFile));

                            Button zoomButton = new Button();
                            zoomButton.setGraphic(IconProvider.getIcon(IconProvider.SEARCH,
                                    (int) SCREENSHOT_ZOOM_ICON_SIZE));
                            zoomButton.setMinSize(SCREENSHOT_ZOOM_BUTTON_SIZE, SCREENSHOT_ZOOM_BUTTON_SIZE);
                            zoomButton.setPrefSize(SCREENSHOT_ZOOM_BUTTON_SIZE, SCREENSHOT_ZOOM_BUTTON_SIZE);
                            zoomButton.setMaxSize(SCREENSHOT_ZOOM_BUTTON_SIZE, SCREENSHOT_ZOOM_BUTTON_SIZE);
                            zoomButton.setStyle("-fx-background-color: " + Themes.Colors.OVERLAY
                                    + "; -fx-background-radius: " + SCREENSHOT_ZOOM_BUTTON_RADIUS
                                    + "; -fx-padding: 0; -fx-cursor: hand;");
                            zoomButton.setOnAction(event -> showImageModal(imgFile));
                            zoomButton.addEventHandler(MouseEvent.MOUSE_CLICKED, MouseEvent::consume);
                            StackPane.setAlignment(zoomButton, Pos.BOTTOM_RIGHT);
                            StackPane.setMargin(zoomButton, new Insets(0,
                                    SCREENSHOT_ZOOM_BUTTON_INSET, SCREENSHOT_ZOOM_BUTTON_INSET, 0));
                            tile.getProperties().put("screenshotImageView", imageView);
                            tile.getProperties().put("screenshotZoomButton", zoomButton);
                            tile.getChildren().add(zoomButton);
                            tiles.add(tile);
                        } catch (Exception ex) {
                            LogService.warn("[InstanceView] Не удалось загрузить скриншот: " + imgFile.getAbsolutePath());
                        }
                    }
                    if (tiles.isEmpty()) return;
                    gallery.getChildren().setAll(tiles);
                    relayout.run();
                    container.setManaged(true);
                    container.setVisible(true);
                });
            } catch (Exception e) {
                LogService.error("[InstanceView] Ошибка при загрузке скриншотов", e);
            }
        }, "Screenshots-Loader").start();

        return container;
    }

    private Button createScreenshotArrow(String symbol) {
        Button button = new Button(symbol);
        button.setMinSize(SCREENSHOT_ARROW_BUTTON_SIZE, SCREENSHOT_ARROW_BUTTON_SIZE);
        button.setPrefSize(SCREENSHOT_ARROW_BUTTON_SIZE, SCREENSHOT_ARROW_BUTTON_SIZE);
        button.setMaxSize(SCREENSHOT_ARROW_BUTTON_SIZE, SCREENSHOT_ARROW_BUTTON_SIZE);
        button.setStyle("-fx-background-color: transparent; -fx-text-fill: " + Themes.Colors.TEXT_SECONDARY
                + "; -fx-font-size: " + SCREENSHOT_ARROW_FONT_SIZE + "px; -fx-padding: 0; -fx-cursor: hand;");
        button.setOnMouseEntered(event -> {
            if (!button.isDisabled()) {
                button.setStyle("-fx-background-color: transparent; -fx-text-fill: " + Themes.Colors.TEXT_PRIMARY
                        + "; -fx-font-size: " + SCREENSHOT_ARROW_FONT_SIZE + "px; -fx-padding: 0; -fx-cursor: hand;");
            }
        });
        button.setOnMouseExited(event -> button.setStyle(
                "-fx-background-color: transparent; -fx-text-fill: " + Themes.Colors.TEXT_SECONDARY
                        + "; -fx-font-size: " + SCREENSHOT_ARROW_FONT_SIZE + "px; -fx-padding: 0; -fx-cursor: hand;"));
        return button;
    }

    private void moveScreenshotCarousel(int direction, HBox gallery, TranslateTransition transition,
                                        int[] firstVisibleIndex, int[] visibleCount,
                                        double[] cellWidth, Runnable updateNavigation) {
        int maxIndex = Math.max(0, gallery.getChildren().size() - visibleCount[0]);
        firstVisibleIndex[0] = Math.max(0,
                Math.min(maxIndex, firstVisibleIndex[0] + direction));
        transition.stop();
        transition.setFromX(gallery.getTranslateX());
        transition.setToX(-firstVisibleIndex[0] * (cellWidth[0] + SCREENSHOT_PREVIEW_GAP));
        transition.setDuration(Duration.millis(SCREENSHOT_ANIMATION_MILLIS));
        transition.setOnFinished(event -> updateNavigation.run());
        updateNavigation.run();
        transition.playFromStart();
    }

    private void applyScreenshotCover(ImageView imageView, Image image) {
        double imageWidth = image.getWidth();
        double imageHeight = image.getHeight();
        if (imageWidth <= 0 || imageHeight <= 0) return;

        double targetRatio = SCREENSHOT_ASPECT_RATIO;
        double sourceRatio = imageWidth / imageHeight;
        double viewportWidth = imageWidth;
        double viewportHeight = imageHeight;
        double x = 0;
        double y = 0;
        if (sourceRatio > targetRatio) {
            viewportWidth = imageHeight * targetRatio;
            x = (imageWidth - viewportWidth) / 2;
        } else {
            viewportHeight = imageWidth / targetRatio;
            y = (imageHeight - viewportHeight) / 2;
        }
        imageView.setViewport(new Rectangle2D(x, y, viewportWidth, viewportHeight));
    }

    // --- МОДАЛЬНОЕ ОКНО НАСТРОЕК ---
    private void changePlayerNickname() {
        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        md.dankert.dankertcraft.utils.UIHelper.setAppIcon(stage);
        stage.setTitle(t("window.rename.nick"));
        stage.setWidth(400);
        stage.setHeight(200);

        VBox layout = new VBox(20);
        layout.setPadding(new Insets(25));
        layout.setStyle("-fx-background-color: " + Themes.Colors.BG_PRIMARY + ";");
        layout.setAlignment(Pos.CENTER);

        Label label = new Label(IconProvider.extractText(t("label.nick.new")));
        label.setStyle("-fx-font-size: 14px; -fx-text-fill: " + Themes.Colors.TEXT_PRIMARY + ";");

        String instanceUsername = config.has("username") && !config.get("username").isJsonNull()
                ? config.get("username").getAsString()
                : ConfigManager.getInstance().getUsername();
        if (instanceUsername == null || instanceUsername.trim().isEmpty()) {
            instanceUsername = ConfigManager.getInstance().getUsername();
        }
        TextField nicknameField = new TextField(instanceUsername);
        nicknameField.setPrefHeight(40);
        nicknameField.setStyle("-fx-font-size: 13px; -fx-padding: 10px; -fx-background-color: " + Themes.Colors.BG_SECONDARY + "; -fx-text-fill: white; -fx-border-color: " + Themes.Colors.SUCCESS_COLOR + "; -fx-border-radius: 5;");

        HBox btnBox = new HBox(10);
        btnBox.setAlignment(Pos.CENTER);

        Button saveBtn = new Button(IconProvider.extractText(t("button.save")));
        if (IconProvider.hasIconPrefix(t("button.save"))) {
            saveBtn.setGraphic(IconProvider.getIconByName(IconProvider.extractIconName(t("button.save")), 14));
        }
        saveBtn.setPrefWidth(100);
        saveBtn.setStyle("-fx-background-color: " + Themes.Colors.SUCCESS_COLOR + "; -fx-text-fill: white; -fx-cursor: hand; -fx-background-radius: 5;");
        saveBtn.setOnAction(e -> {
            String newNickname = nicknameField.getText().trim();
            if (!newNickname.isEmpty()) {
                ConfigManager.getInstance().setUsername(newNickname);
                updateConfigField("username", newNickname);
                stage.close();
            }
        });

        Button cancelBtn = new Button(IconProvider.extractText(t("button.cancel")));
        cancelBtn.setPrefWidth(100);
        cancelBtn.setStyle("-fx-background-color: " + Themes.Colors.BG_TERTIARY + "; -fx-text-fill: white; -fx-cursor: hand; -fx-background-radius: 5;");
        cancelBtn.setOnAction(e -> stage.close());

        btnBox.getChildren().addAll(saveBtn, cancelBtn);
        layout.getChildren().addAll(label, nicknameField, btnBox);

        Scene scene = new Scene(layout);
        stage.setScene(scene);
        md.dankert.dankertcraft.utils.UIHelper.configureStage(stage);
        stage.showAndWait();
    }

    private void showEditWindow() {
        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        md.dankert.dankertcraft.utils.UIHelper.setAppIcon(stage);
        stage.setTitle(t("window.settings") + instanceName);

        VBox root = new VBox(20);
        root.setPadding(new Insets(30));
        root.setStyle("-fx-background-color: " + Themes.Colors.BG_PRIMARY + "; -fx-border-color: " + Themes.Colors.BORDER_COLOR + "; -fx-border-width: 1;");
        root.setAlignment(Pos.CENTER_LEFT);

        Label head = new Label(IconProvider.extractText(t("label.launch.params")));
        head.setStyle("-fx-text-fill: white; -fx-font-size: 20px; -fx-font-weight: bold;");

        // Поле ОЗУ
        Label ramLabel = new Label(IconProvider.extractText(t("label.memory")) + " (ГБ)");
        ramLabel.setStyle("-fx-text-fill: " + Themes.Colors.TEXT_SECONDARY + "; -fx-font-size: 12px;");

        String originalRam = config.has("ram") && !config.get("ram").isJsonNull()
            ? config.get("ram").getAsString() : "4";
        TextField ramField = new TextField(originalRam);
        ramField.setPromptText(t("label.ram.example"));
        ramField.setStyle("-fx-background-color: " + Themes.Colors.BG_SECONDARY + "; -fx-text-fill: white; -fx-border-color: " + Themes.Colors.BORDER_COLOR + "; " +
                "-fx-background-radius: 5; -fx-border-radius: 5; -fx-padding: 10;");

        // Выбор Java
        Label javaLabel = new Label(IconProvider.extractText(t("label.java")));
        javaLabel.setStyle("-fx-text-fill: " + Themes.Colors.TEXT_SECONDARY + "; -fx-font-size: 12px;");

        ComboBox<String> javaBox = new ComboBox<>();
        // добавляем возможность автоподбора
        javaBox.getItems().addAll("Auto", "System", "Java 8", "Java 17", "Java 21", "Java 25");
        // Пытаемся поставить то, что уже сохранено в конфиге
        javaBox.setValue(config.has("javaPath") ? config.get("javaPath").getAsString() : "Auto");
        javaBox.setMaxWidth(Double.MAX_VALUE);
        javaBox.setStyle("-fx-background-color: " + Themes.Colors.BG_SECONDARY + "; -fx-border-color: " + Themes.Colors.BORDER_COLOR + "; -fx-padding: 5;");

        // Кнопка сохранения
        Button saveBtn = new Button(IconProvider.extractText(t("button.save.changes")));
        if (IconProvider.hasIconPrefix(t("button.save.changes"))) {
            saveBtn.setGraphic(IconProvider.getIconByName(IconProvider.extractIconName(t("button.save.changes")), 14));
        }
        saveBtn.setMaxWidth(Double.MAX_VALUE);
        saveBtn.setCursor(javafx.scene.Cursor.HAND);
        saveBtn.setStyle("-fx-background-color: #27ae60; -fx-text-fill: white; -fx-font-weight: bold; " +
                "-fx-padding: 12; -fx-background-radius: 5; -fx-font-size: 14px;");

        saveBtn.setOnAction(e -> {
            String enteredRam = ramField.getText().trim();
            if (!enteredRam.equals(originalRam.trim())) {
                String validationMessage = validateRamSetting(enteredRam);
                if (validationMessage != null) {
                        md.dankert.dankertcraft.utils.UIHelper.showAlertAndWait(
                            new Alert(Alert.AlertType.WARNING, validationMessage, ButtonType.OK));
                    return;
                }
                updateConfigField("ram", enteredRam);
            }
            updateConfigField("javaPath", javaBox.getValue());
            stage.close();
            if (onRefreshNeeded != null) onRefreshNeeded.run();
        });

        root.getChildren().addAll(head, ramLabel, ramField, javaLabel, javaBox, new Region(), saveBtn);

        Scene scene = new Scene(root, 380, 480);

        // CSS для полной кастомизации ComboBox и его выпадающего списка
        scene.getStylesheets().add("data:text/css," +
                ".combo-box .list-cell { -fx-text-fill: white; -fx-background-color: #1a1a1a; -fx-padding: 10; }" +
                ".combo-box-base { -fx-background-color: #1a1a1a; -fx-text-fill: white; }" +
                ".combo-box .arrow-button { -fx-background-color: #1a1a1a; }" +
                ".combo-box .arrow { -fx-background-color: white; }" +
                ".list-view { -fx-background-color: #1a1a1a; -fx-border-color: #333; }" +
                ".list-cell:filled:selected { -fx-background-color: #27ae60; }" +
                ".list-cell:filled:hover { -fx-background-color: #2c2c2c; }");

        stage.setScene(scene);
        md.dankert.dankertcraft.utils.UIHelper.configureStage(stage);
        stage.show();
    }

    private String validateRamSetting(String value) {
        if (value == null || !Pattern.matches("\\d+(?:[.,]\\d+)?", value.trim())) {
            return "Введите объём ОЗУ числом в гигабайтах, например 4 или 2,5.";
        }

        final double gigabytes;
        try {
            gigabytes = Double.parseDouble(value.trim().replace(',', '.'));
        } catch (NumberFormatException error) {
            return "Не удалось разобрать объём ОЗУ. Введите число в гигабайтах.";
        }
        if (!Double.isFinite(gigabytes) || gigabytes < 1.0) {
            return "Объём ОЗУ должен быть не меньше 1 ГБ.";
        }

        try {
            java.lang.management.OperatingSystemMXBean operatingSystem = ManagementFactory.getOperatingSystemMXBean();
            if (operatingSystem instanceof com.sun.management.OperatingSystemMXBean) {
                long totalBytes = ((com.sun.management.OperatingSystemMXBean) operatingSystem).getTotalMemorySize();
                if (totalBytes > 0) {
                    double maxGigabytes = totalBytes * 0.8 / (1024.0 * 1024.0 * 1024.0);
                    if (gigabytes <= maxGigabytes) return null;
                    return String.format(java.util.Locale.ROOT,
                            "Объём ОЗУ не должен превышать 80%% физической памяти (%.2f ГБ).",
                            maxGigabytes);
                }
            }
        } catch (Exception error) {
            LogService.warn("[InstanceView] Не удалось определить физическую память для проверки RAM: " + error.getMessage());
        }
        return "Не удалось определить физическую память компьютера, поэтому значение ОЗУ не сохранено.";
    }

    private void updateConfigField(String key, String value) {
        config.addProperty(key, value);
        InstanceConfigHelper.saveInstanceConfig(workDir, instanceName, config);
    }

    private void deleteInstance() {
        boolean confirmed = showConfirmationDialog(t("confirm.delete.title"), t("confirm.delete.message") + "\n\n" + t("confirm.delete.irreversible"));
        if (confirmed) {
            // Асинхронное удаление в фоновом потоке чтобы не зависла UI
            new Thread(() -> {
                try {
                    File folder = new File(workDir, "instances/" + instanceName);
                    if (!folder.exists()) {
                        LogService.warn("[InstanceView] Папка сборки не найдена: " + folder.getAbsolutePath());
                        return;
                    }

                    LogService.info("[InstanceView] Начало удаления сборки: " + instanceName);
                    SystemContext.removeLegacyHomeLink(folder);

                    long[] deletedCount = {0};
                    long[] totalCount = {0};

                    // Первый проход - подсчёт
                    try (var stream = Files.walk(folder.toPath())) {
                        totalCount[0] = stream.count();
                    }

                    // Второй проход - удаление
                    try (var stream = Files.walk(folder.toPath())
                        .sorted(Comparator.reverseOrder())) {
                        stream.forEach(path -> {
                            try {
                                Files.delete(path);
                                deletedCount[0]++;
                            } catch (Exception e) {
                                LogService.warn("[InstanceView] Не удалось удалить: " + path + ", " + e.getMessage());
                            }
                        });
                    }

                    LogService.info("[InstanceView] ✅ Сборка удалена (файлов: " + deletedCount[0] + "/" + totalCount[0] + ")");
                    Platform.runLater(() -> {
                        onRefreshNeeded.run();
                        showStyledDialog(t("notification.instance.deleted"), t("notification.instance.deleted.content") + " " + instanceName, false);
                    });
                } catch (Exception e) {
                    LogService.error("[InstanceView] Ошибка удаления сборки", e);
                    Platform.runLater(() -> showStyledDialog(t("error"), "Ошибка удаления: " + e.getMessage(), true));
                }
            }, "InstanceDeleter-Thread").start();
        }
    }

    // --- АСИНХРОННОЕ ОТКРЫТИЕ ПАПКИ (БЕЗ ЗАВИСАНИЙ) ---
    private void openModsFolder() {
        openModsPage.accept(instanceName, config.has("type") ? config.get("type").getAsString() : "Vanilla");
    }

    private void openFolderAsync() {
        new Thread(() -> {
            try {
                File folder = new File(workDir, "instances/" + instanceName);
                if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().open(folder);
                }
            } catch (Exception e) {
                LogService.error("[InstanceView] Ошибка открытия папки сборки", e);
                Platform.runLater(() -> showStyledDialog(t("error"), "Не удалось открыть папку: " + e.getMessage(), true));
            }
        }, "FolderOpener-Thread").start();
    }

    private void loadConfig() {
        this.config = InstanceConfigHelper.loadInstanceConfig(workDir, instanceName);
    }

    private VBox createInfoStat(String label, String value) {
        VBox box = new VBox(5);
        Label lbl = new Label(label);
        lbl.setStyle("-fx-text-fill: " + Themes.Colors.TEXT_SECONDARY + "; -fx-font-size: 10px; -fx-font-weight: bold;");
        Label val = new Label(value);
        val.setStyle("-fx-text-fill: " + Themes.Colors.TEXT_PRIMARY + "; -fx-font-size: 14px;");
        box.getChildren().addAll(lbl, val);
        return box;
    }

    private Button createActionButton(String text, boolean primary, String cssClass) {
        Button b = new Button(text);
        // Добавляем классы для возможности стилизации через CSS
        b.getStyleClass().add("instance-action-button");
        if (primary) b.getStyleClass().add("primary");
        if (cssClass != null) b.getStyleClass().add(cssClass);
        // Оставляем минимальную инлайн-стилизацию для надёжности (можно переопределить в CSS)
        b.setStyle("-fx-cursor: hand; " + (primary ? "-fx-font-size: 16px;" : "-fx-font-size: 12px;"));
        return b;
    }

    private void applyGlassmorphismStyle(Button button, boolean isPrimary, BooleanProperty runningProp) {
        // 1. Сбрасываем фон и настраиваем базовый вид через один вызов setStyle
        // Это гарантированно уберет "черноту" стандартной кнопки
        button.setStyle(
                "-fx-background-color: transparent; " + // Не даём общему .button стилю окрасить вторичные кнопки
                        "-fx-background-radius: 8; " +
                        "-fx-focus-color: transparent; " +      // Убираем рамку фокуса
                        "-fx-faint-focus-color: transparent; " +
                        "-fx-effect: none; " +
                        "-fx-cursor: hand; " +
                        "-fx-text-fill: white; " +              // Цвет текста
                        "-fx-font-family: 'Segoe UI', sans-serif;"
        );

        // 2. Устанавливаем программный фон (теперь он будет виден сквозь прозрачный CSS)
        button.setBackground(new Background(new BackgroundFill(Color.TRANSPARENT, new CornerRadii(8), Insets.EMPTY)));

        // 3. Настройка обводки (Border)
        if (isPrimary) {
            boolean running = runningProp != null && runningProp.get();
            setPlayButtonBackground(button, false);
            updatePlayButtonStyle(button, running, false);
            if (runningProp != null) {
                runningProp.addListener((observable, oldValue, newValue) ->
                        updatePlayButtonStyle(button, newValue, button.isHover()));
            }
        } else {
            // Обычные кнопки: тонкая белая линия
            button.setBorder(new Border(new BorderStroke(
                    Color.web("#FFFFFF", 0.15),
                    BorderStrokeStyle.SOLID, new CornerRadii(8), new BorderWidths(1)
            )));
        }

        if (isPrimary) {
            button.setOnMouseEntered(e -> {
                setPlayButtonBackground(button, true);
                updatePlayButtonStyle(button, runningProp != null && runningProp.get(), true);
            });
            button.setOnMouseExited(e -> {
                setPlayButtonBackground(button, false);
                updatePlayButtonStyle(button, runningProp != null && runningProp.get(), false);
            });
        } else {
            button.setOnMouseEntered(e -> button.setOpacity(0.6));
            button.setOnMouseExited(e -> button.setOpacity(1.0));
        }
    }

    private void setPlayButtonBackground(Button button, boolean hovered) {
        String background = hovered ? Themes.Colors.BG_TERTIARY : Themes.Colors.BG_PRIMARY;
        button.setStyle(
                "-fx-background-color: " + background + "; " +
                        "-fx-background-radius: 8; " +
                        "-fx-focus-color: transparent; " +
                        "-fx-faint-focus-color: transparent; " +
                        "-fx-effect: none; " +
                        "-fx-cursor: hand; " +
                        "-fx-text-fill: white; " +
                        "-fx-font-family: 'Segoe UI', sans-serif;"
        );
    }

    private void updatePlayButtonStyle(Button button, boolean running, boolean hovered) {
        String stateColor = running ? Themes.Colors.ERROR_COLOR : Themes.Colors.SUCCESS_COLOR;
        button.setBorder(new Border(new BorderStroke(
                Color.web(stateColor, hovered ? 0.95 : 0.65),
                BorderStrokeStyle.SOLID, new CornerRadii(8), new BorderWidths(1.2))));
    }

    private ImageView loadIcon(String iconPath, int size) {
        ImageView iv = new ImageView();
        iv.setFitWidth(size); iv.setFitHeight(size);
        iv.setPreserveRatio(true);
        try {
            String resolved = BlockIcons.resolve(iconPath, instanceName);
            if (resolved == null) return iv;
            Image img;
            if (resolved.startsWith("custom:")) {
                File f = new File(workDir, "custom_icons" + File.separator
                        + resolved.substring("custom:".length()));
                try (FileInputStream fis = new FileInputStream(f)) { img = new Image(fis); }
            } else {
                try (InputStream stream = BlockIcons.open(resolved).orElseThrow()) {
                    img = new Image(stream);
                }
            }
            iv.setImage(img);
        } catch (Exception e) { 
            LogService.error("[InstanceView] Ошибка обновления поля конфига", e);
        }
        return iv;
    }

    private void showImageModal(File imgFile) {
        // Open screenshot with system default image viewer
        new Thread(() -> {
            try {
                if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().open(imgFile);
                } else {
                    LogService.warn("[InstanceView] Desktop не поддерживается на этой платформе");
                    Platform.runLater(() -> showStyledDialog(t("error"), "Системное приложение для просмотра недоступно", true));
                }
            } catch (Exception e) {
                LogService.error("[InstanceView] Ошибка открытия изображения", e);
                Platform.runLater(() -> showStyledDialog(t("error"), "Не удалось открыть скриншот: " + e.getMessage(), true));
            }
        }, "ScreenshotOpener-Thread").start();
    }

    private void exportBuild() {
        if (exporting) return;

        String configuredPath = ConfigManager.getInstance().getExportPath();
        File initialDirectory = configuredPath != null && !configuredPath.trim().isEmpty()
                ? new File(configuredPath)
                : new File(workDir, "exports");
        if (!initialDirectory.isDirectory() && !initialDirectory.mkdirs()) {
            initialDirectory = new File(workDir, "exports");
            initialDirectory.mkdirs();
        }

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle(t("export"));
        fileChooser.setInitialFileName(instanceName + ".dankertcraft");
        fileChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("DanKertCraft Builds", "*.dankertcraft"));
        if (initialDirectory.isDirectory()) fileChooser.setInitialDirectory(initialDirectory);
        File exportTarget = fileChooser.showSaveDialog(getScene() == null ? null : getScene().getWindow());
        if (exportTarget == null) return;
        if (!exportTarget.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".dankertcraft")) {
            exportTarget = new File(exportTarget.getParentFile(), exportTarget.getName() + ".dankertcraft");
        }
        final File targetFile = exportTarget;

        exporting = true;
        exportItem.setDisable(true);
        exportProgress.setVisible(true);
        exportProgress.setManaged(true);

        Task<File> task = new Task<>() {
            @Override
            protected File call() {
                return md.dankert.dankertcraft.core.BuildService.exportBuildAsZip(workDir, instanceName, targetFile);
            }
        };
        task.setOnSucceeded(event -> {
            exporting = false;
            exportItem.setDisable(false);
            exportProgress.setVisible(false);
            exportProgress.setManaged(false);
            File exportFile = task.getValue();
            if (exportFile != null) {
                showExportResultDialog(exportFile, null);
            } else {
                showExportResultDialog(null, t("error.export"));
            }
        });
        task.setOnFailed(event -> {
            exporting = false;
            exportItem.setDisable(false);
            exportProgress.setVisible(false);
            exportProgress.setManaged(false);
            showExportResultDialog(null, t("error.export") + ": " + task.getException().getMessage());
            LogService.error("[InstanceView] Ошибка фонового экспорта", task.getException());
        });
        Thread exportThread = new Thread(task, "BuildExport-" + instanceName);
        exportThread.setDaemon(true);
        exportThread.start();
    }

    private void showExportResultDialog(File exportFile, String errorMessage) {
        boolean success = exportFile != null;
        Stage stage = new Stage();
        if (getScene() != null) stage.initOwner(getScene().getWindow());
        stage.initModality(Modality.APPLICATION_MODAL);
        md.dankert.dankertcraft.utils.UIHelper.setAppIcon(stage);

        VBox root = new VBox(12);
        root.setPadding(new Insets(18));
        root.getStyleClass().add("dialog-root");

        Label heading = new Label(success ? t("notification.export.success") : t("error.export"));
        heading.getStyleClass().add("dialog-title");

        HBox messageRow = new HBox(8);
        messageRow.setAlignment(Pos.CENTER_LEFT);
        if (success) {
            Label savedLabel = new Label(t("notification.export.content"));
            savedLabel.getStyleClass().add("dialog-body");
            TextField savedPath = new TextField(exportFile.getAbsolutePath());
            savedPath.setEditable(false);
            savedPath.setStyle("-fx-background-color: transparent; -fx-text-fill: white; -fx-border-color: transparent;");
            HBox.setHgrow(savedPath, Priority.ALWAYS);
            messageRow.getChildren().addAll(savedLabel, savedPath);
        } else {
            Label errorLabel = new Label(errorMessage == null ? t("error.export") : errorMessage);
            errorLabel.getStyleClass().add("dialog-body");
            errorLabel.setWrapText(true);
            errorLabel.setMaxWidth(520);
            messageRow.getChildren().add(errorLabel);
        }

        HBox buttons = new HBox(8);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        if (success) {
            Button openFolder = new Button(t("button.export.open.folder"));
            openFolder.getStyleClass().add("dialog-ok");
            openFolder.setOnAction(event -> openExportFolderAsync(exportFile));
            buttons.getChildren().add(openFolder);
        }
        Button ok = new Button(t("button.ok"));
        ok.getStyleClass().addAll("dialog-ok", success ? "primary" : "danger");
        ok.setOnAction(event -> stage.close());
        buttons.getChildren().add(ok);

        root.getChildren().addAll(heading, messageRow, buttons);
        stage.setScene(new Scene(root));
        md.dankert.dankertcraft.utils.UIHelper.configureStage(stage);
        stage.setTitle(success ? t("export") : t("error"));
        stage.sizeToScene();
        stage.show();
    }

    private void openExportFolderAsync(File exportFile) {
        File parent = exportFile.getAbsoluteFile().getParentFile();
        if (parent == null) return;
        Thread openFolderThread = new Thread(() -> {
            try {
                if (!Desktop.isDesktopSupported()) throw new UnsupportedOperationException("Desktop API недоступен");
                Desktop desktop = Desktop.getDesktop();
                try {
                    desktop.browseFileDirectory(exportFile);
                } catch (Exception browseError) {
                    desktop.open(parent);
                }
            } catch (Exception e) {
                LogService.error("[InstanceView] Не удалось открыть папку экспорта", e);
            }
        }, "ExportFolderOpener");
        openFolderThread.setDaemon(true);
        openFolderThread.start();
    }

    private void showError(String message) {
        showStyledDialog(t("error"), message, true);
    }

    private void showStyledDialog(String title, String content, boolean isError) {
        Stage stage = new Stage();
        if (getScene() != null) stage.initOwner(getScene().getWindow());
        stage.initModality(Modality.APPLICATION_MODAL);
        md.dankert.dankertcraft.utils.UIHelper.setAppIcon(stage);

        VBox root = new VBox(12);
        root.setPadding(new Insets(18));
        root.getStyleClass().addAll("dialog-root");

        Label head = new Label(title);
        head.getStyleClass().add("dialog-title");

        Label body = new Label(content);
        body.getStyleClass().add("dialog-body");
        body.setWrapText(true);

        Button ok = new Button(t("button.ok"));
        ok.getStyleClass().addAll("dialog-ok", isError ? "danger" : "primary");
        ok.setOnAction(e -> stage.close());

        root.getChildren().addAll(head, body, ok);
        Scene scene = new Scene(root, 520, 180);
        stage.setScene(scene);
        md.dankert.dankertcraft.utils.UIHelper.configureStage(stage);
        stage.setTitle(title);
        stage.show();
    }

    private boolean showConfirmationDialog(String title, String message) {
        final boolean[] result = {false};
        // Run on JavaFX thread and block until user responds
        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        md.dankert.dankertcraft.utils.UIHelper.setAppIcon(stage);

        VBox root = new VBox(12);
        root.setPadding(new Insets(16));
        root.getStyleClass().add("confirm-root");

        Label head = new Label(title);
        head.getStyleClass().add("dialog-title");

        Label body = new Label(message);
        body.getStyleClass().add("dialog-body");
        body.setWrapText(true);

        HBox btns = new HBox(8);
        btns.setAlignment(Pos.CENTER_RIGHT);

        Button no = new Button(t("button.no"));
        no.getStyleClass().addAll("dialog-no");
        no.setOnAction(e -> {
            result[0] = false;
            stage.close();
        });

        Button yes = new Button(t("button.yes"));
        yes.getStyleClass().addAll("dialog-yes", "danger");
        yes.setOnAction(e -> {
            result[0] = true;
            stage.close();
        });

        btns.getChildren().addAll(no, yes);

        root.getChildren().addAll(head, body, btns);
        Scene scene = new Scene(root, 480, 160);
        stage.setScene(scene);
        md.dankert.dankertcraft.utils.UIHelper.configureStage(stage);
        stage.setTitle(title);
        stage.showAndWait();
        return result[0];
    }
}