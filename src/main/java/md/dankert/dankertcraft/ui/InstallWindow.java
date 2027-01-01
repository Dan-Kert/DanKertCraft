package md.dankert.dankertcraft.ui;

import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.stage.Window;
import md.dankert.dankertcraft.core.LoaderManager;
import md.dankert.dankertcraft.core.LoaderManagers;
import md.dankert.dankertcraft.core.LoaderType;
import md.dankert.dankertcraft.core.ForgeManager;
import md.dankert.dankertcraft.core.ForgeVersions;
import md.dankert.dankertcraft.core.NeoForgeManager;
import md.dankert.dankertcraft.core.NeoForgeVersions;
import md.dankert.dankertcraft.utils.LogService;
import md.dankert.dankertcraft.utils.SystemContext;
import md.dankert.dankertcraft.utils.LanguageStrings;
import md.dankert.dankertcraft.utils.IconProvider;
import md.dankert.dankertcraft.utils.BlockIcons;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.File;
import java.io.FileInputStream;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class InstallWindow {
    private final String workDir = SystemContext.getWorkingDirectory();
    private final LauncherUI launcherUI;

    private List<md.dankert.dankertcraft.cache.CacheManager.VersionEntry> allVersions = new ArrayList<>();
    private List<String> neoForgeGameVersions = new ArrayList<>();
    private List<String> forgeGameVersions = new ArrayList<>();
    private boolean forgeVersionsLoading;
    private boolean forgeVersionsFailed;
    private boolean neoForgeVersionsLoading;
    private boolean neoForgeVersionsFailed;
    private final ListView<md.dankert.dankertcraft.cache.CacheManager.VersionEntry> versionList = new ListView<>();
    private final ComboBox<String> javaVerBox = new ComboBox<>();
    private String currentCategory = "Vanilla";

    private String selectedIconFile;
    private final ImageView iconPreview = new ImageView();

    private final TextField nameField = new TextField("New Build");
    private final TextField nicknameField = new TextField();
    private final TextField ramField = new TextField("4");
    private final Button installBtn = new Button();
    private final Label errorLabel = new Label("");
    
    private String t(String key) {
        return LanguageStrings.get(key);
    }

    public InstallWindow(LauncherUI launcherUI) {
        this.launcherUI = launcherUI;
        this.nicknameField.setText(md.dankert.dankertcraft.config.ConfigManager.getInstance().getUsername());
    }

    public Parent createView(Runnable onClose) {
         selectedIconFile = BlockIcons.random();
         VBox root = new VBox(15);
         root.setPadding(new Insets(30));
         root.setMaxWidth(1100);
         root.setStyle("-fx-background-color: " + Themes.Colors.BG_PRIMARY + ";");

        // --- ШАПКА ---
        HBox header = new HBox();
        header.setAlignment(Pos.CENTER_LEFT);

        Label title = new Label();
        title.textProperty().bind(LanguageStrings.textProperty("label.launcher"));
        title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: " + Themes.Colors.ACCENT_COLOR + ";");

        Button importBtn = new Button();
        // Убрал setGraphic, чтобы смайлик не дублировался с тем, что в LanguageStrings
        importBtn.textProperty().bind(LanguageStrings.textProperty("button.import"));
        importBtn.setAlignment(Pos.CENTER);
        importBtn.setStyle("-fx-background-color: " + Themes.Colors.BG_TERTIARY + "; -fx-text-fill: " + Themes.Colors.TEXT_ON_DARK + "; -fx-padding: 6 15; -fx-cursor: hand; -fx-background-radius: 6;");
        ProgressIndicator importProgress = new ProgressIndicator();
        importProgress.setMaxSize(20, 20);
        importProgress.setVisible(false);
        importProgress.setManaged(false);
        importBtn.setOnAction(e -> importBuildFile(importBtn, importProgress));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        header.getChildren().addAll(title, spacer, importBtn, importProgress);

        // --- ПАНЕЛЬ НАСТРОЕК ---
        VBox leftCard = new VBox(12);
        leftCard.setPrefWidth(320);
        leftCard.setMinWidth(320);
        leftCard.setStyle("-fx-background-color: " + Themes.Colors.BG_SECONDARY + "; -fx-padding: 20; -fx-background-radius: 12; -fx-border-color: " + Themes.Colors.BORDER_COLOR + "; -fx-border-radius: 12;");

        VBox iconBlock = new VBox(12);
        iconBlock.setAlignment(Pos.CENTER);
        iconPreview.setFitWidth(64);
        iconPreview.setFitHeight(64);
        iconPreview.setPreserveRatio(true);
        updateIconPreview(selectedIconFile);

        Button changeIconBtn = new Button();
        changeIconBtn.textProperty().bind(LanguageStrings.textProperty("button.select.icon"));
        changeIconBtn.setGraphic(IconProvider.getIcon(IconProvider.IMAGE, 18));
        changeIconBtn.setStyle("-fx-background-color: " + Themes.Colors.BG_TERTIARY + "; -fx-text-fill: " + Themes.Colors.TEXT_ON_DARK + "; -fx-cursor: hand; -fx-padding: 5 12; -fx-font-size: 12px; -fx-background-radius: 5;");
        changeIconBtn.setOnAction(e -> new IconSelector(newIcon -> {
            selectedIconFile = newIcon;
            updateIconPreview(newIcon);
        }).show());

        iconBlock.getChildren().addAll(iconPreview, changeIconBtn);

        javaVerBox.getItems().setAll("Auto", "System", "Java 8", "Java 17", "Java 21", "Java 25");
        javaVerBox.setValue("Auto");
        javaVerBox.setMaxWidth(Double.MAX_VALUE);

        VBox fields = new VBox(8,
                new Label(t("label.build.name")), nameField,
                new Label(t("label.nickname")), nicknameField,
                new Label(t("label.ram")), ramField,
                new Label(t("label.java.version")), javaVerBox);
        nameField.setMaxWidth(Double.MAX_VALUE);
        nicknameField.setMaxWidth(Double.MAX_VALUE);
        ramField.setMaxWidth(Double.MAX_VALUE);

        errorLabel.setStyle("-fx-text-fill: " + Themes.Colors.ERROR_COLOR + "; -fx-font-size: 12px;");
        errorLabel.setWrapText(true);

        installBtn.textProperty().bind(LanguageStrings.textProperty("button.install"));
        installBtn.setMaxWidth(Double.MAX_VALUE);
        installBtn.setMinHeight(45);
        installBtn.setAlignment(Pos.CENTER);
        installBtn.setStyle("-fx-background-color: " + Themes.Colors.BUTTON_PRIMARY + "; -fx-text-fill: " + Themes.Colors.TEXT_ON_DARK + "; -fx-font-weight: bold; -fx-background-radius: 10; -fx-cursor: hand; -fx-font-size: 15px;");

        leftCard.getChildren().addAll(iconBlock, fields, errorLabel, installBtn);

        // --- КАТЕГОРИИ ---
        HBox categoryBox = new HBox(8);
        categoryBox.setAlignment(Pos.CENTER);
        categoryBox.setMaxWidth(Double.MAX_VALUE);
        ToggleGroup group = new ToggleGroup();
        categoryBox.getChildren().addAll(
                createCategoryBtn("Vanilla", group, true),
                createCategoryBtn("Fabric", group, false),
                createCategoryBtn("Forge", group, false),
                createCategoryBtn("NeoForge", group, false),
                createCategoryBtn("Alpha/Beta", group, false)
        );

        // --- СПИСОК ВЕРСИЙ ---
        VBox versionBox = new VBox(10);
        TextField searchField = new TextField();
        searchField.promptTextProperty().bind(LanguageStrings.textProperty("label.searching"));

        versionList.setPrefHeight(360);
        VBox.setVgrow(versionList, Priority.ALWAYS);
        versionList.setCellFactory(list -> new ListCell<>() {
            private final Label idLabel = new Label();
            private final Region spacer = new Region();
            private final Label dateLabel = new Label();
            private final HBox row = new HBox(10, idLabel, spacer, dateLabel);

            {
                row.setAlignment(Pos.CENTER_LEFT);
                HBox.setHgrow(spacer, Priority.ALWAYS);
                dateLabel.setStyle("-fx-text-fill: " + Themes.Colors.TEXT_SECONDARY + ";");
            }

            @Override
            protected void updateItem(md.dankert.dankertcraft.cache.CacheManager.VersionEntry entry, boolean empty) {
                super.updateItem(entry, empty);
                if (empty || entry == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                idLabel.setText(entry.id);
                dateLabel.setText(formatReleaseDate(entry.releaseTime));
                setText(null);
                setGraphic(row);
            }
        });
        VBox.setVgrow(versionBox, Priority.ALWAYS);
        versionBox.getChildren().addAll(searchField, versionList);

        VBox rightColumn = new VBox(12, categoryBox, versionBox);
        rightColumn.setMaxHeight(Double.MAX_VALUE);
        VBox.setVgrow(rightColumn, Priority.ALWAYS);
        HBox columns = new HBox(20, leftCard, rightColumn);
        HBox.setHgrow(rightColumn, Priority.ALWAYS);
        root.getChildren().addAll(header, columns);
        VBox.setVgrow(columns, Priority.ALWAYS);
        VBox stacked = new VBox(20);
        stacked.setFillWidth(true);
        VBox.setVgrow(versionBox, Priority.ALWAYS);

        java.util.function.Consumer<Double> applyLayout = width -> {
            if (width < 900 && root.getChildren().get(1) != stacked) {
                columns.getChildren().clear();
                stacked.getChildren().setAll(leftCard, rightColumn);
                leftCard.setPrefWidth(-1);
                leftCard.setMinWidth(0);
                root.getChildren().set(1, stacked);
                VBox.setVgrow(stacked, Priority.ALWAYS);
            } else if (width >= 900 && root.getChildren().get(1) != columns) {
                stacked.getChildren().clear();
                columns.getChildren().setAll(leftCard, rightColumn);
                leftCard.setPrefWidth(320);
                leftCard.setMinWidth(320);
                root.getChildren().set(1, columns);
                VBox.setVgrow(columns, Priority.ALWAYS);
            }
        };
        launcherUI.getContentArea().widthProperty().addListener((obs, old, value) -> applyLayout.accept(value.doubleValue()));
        applyLayout.accept(launcherUI.getContentArea().getWidth());

        // --- ЛОГИКА ---
        Runnable validate = () -> {
            String name = nameField.getText().trim();
            String nick = nicknameField.getText().trim();
            String ram = ramField.getText().trim();
            md.dankert.dankertcraft.cache.CacheManager.VersionEntry selectedEntry = versionList.getSelectionModel().getSelectedItem();
            String selectedVer = selectedEntry == null ? null : selectedEntry.id;

            LoaderType loader = LoaderType.fromCategory(currentCategory);
            String folder = loader.folderName(name);
            File instanceDir = new File(workDir, "instances/" + folder);

            boolean hasError = false;
            if (name.isEmpty() || nick.isEmpty() || ram.isEmpty()) {
                errorLabel.setText(t("error.fill.all.fields"));
                hasError = true;
            } else if (selectedVer == null) {
                errorLabel.setText(t("error.select.version"));
                hasError = true;
            } else if (instanceDir.exists()) {
                errorLabel.setText("Сборка уже существует!");
                hasError = true;
            } else {
                errorLabel.setText("");
            }
            installBtn.setDisable(hasError);
        };

        nameField.textProperty().addListener((o, old, n) -> validate.run());
        nicknameField.textProperty().addListener((o, old, n) -> validate.run());
        ramField.textProperty().addListener((o, old, n) -> validate.run());
        versionList.getSelectionModel().selectedItemProperty().addListener((o, old, n) -> validate.run());
        searchField.textProperty().addListener((o, old, n) -> updateVersionList(n));

        group.selectedToggleProperty().addListener((o, oldVal, newVal) -> {
            if (newVal == null) {
                oldVal.setSelected(true);
            } else {
                currentCategory = ((ToggleButton) newVal).getText();
                versionList.getSelectionModel().clearSelection(); // 3. Сброс выбранной версии при смене категории
                updateVersionList(searchField.getText());
                validate.run();
            }
        });

        new Thread(() -> {
            try {
                allVersions = md.dankert.dankertcraft.core.MinecraftInstaller.getInstance(workDir).getAllVersionEntries();
                Platform.runLater(() -> {
                    updateVersionList("");
                    validate.run();
                });
            } catch (Exception e) {
                Platform.runLater(() -> versionList.setPlaceholder(new Label(t("error.connection"))));
            }
        }, "VersionLoader-Thread").start();

        neoForgeVersionsLoading = true;
        versionList.setPlaceholder(new Label(t("neoforge.versions.loading")));
        new Thread(() -> {
            try {
                NeoForgeManager manager = new NeoForgeManager(workDir);
                List<String> supported = NeoForgeVersions.supportedGameVersions(manager.getAvailableVersions());
                Platform.runLater(() -> {
                    neoForgeGameVersions = supported;
                    neoForgeVersionsLoading = false;
                    updateVersionList(searchField.getText());
                    validate.run();
                });
            } catch (Exception error) {
                LogService.warn("[InstallWindow] " + String.format(java.util.Locale.ROOT,
                    t("neoforge.versions.load.failed.log"), error.getMessage()));
                Platform.runLater(() -> {
                    neoForgeVersionsLoading = false;
                    neoForgeVersionsFailed = true;
                    updateVersionList(searchField.getText());
                });
            }
        }, "NeoForgeVersionLoader-Thread").start();

        forgeVersionsLoading = true;
        new Thread(() -> {
            try {
                ForgeManager manager = new ForgeManager(workDir);
                List<String> supported = ForgeVersions.supportedGameVersions(manager.getAvailableVersions());
                Platform.runLater(() -> {
                    forgeGameVersions = supported;
                    forgeVersionsLoading = false;
                    updateVersionList(searchField.getText());
                    validate.run();
                });
            } catch (Exception error) {
                LogService.warn("[InstallWindow] " + String.format(java.util.Locale.ROOT,
                    t("forge.versions.load.failed.log"), error.getMessage()));
                Platform.runLater(() -> {
                    forgeVersionsLoading = false;
                    forgeVersionsFailed = true;
                    updateVersionList(searchField.getText());
                });
            }
        }, "ForgeVersionLoader-Thread").start();

        installBtn.setOnAction(e -> {
            md.dankert.dankertcraft.cache.CacheManager.VersionEntry selectedEntry = versionList.getSelectionModel().getSelectedItem();
            String ver = selectedEntry == null ? null : selectedEntry.id;
            if (ver != null) {
                startInstallation(ver, nameField.getText().trim(), nicknameField.getText().trim(), ramField.getText().trim(), javaVerBox.getValue());
                onClose.run();
             }
         });
        StackPane formCenter = new StackPane(root);
        formCenter.setAlignment(Pos.TOP_CENTER);
        ScrollPane scrollPane = new ScrollPane(formCenter);
        scrollPane.setFitToWidth(true);
        scrollPane.setFitToHeight(true);
        scrollPane.setStyle("-fx-background-color: transparent;");
        return scrollPane;
    }

    private ToggleButton createCategoryBtn(String text, ToggleGroup group, boolean sel) {
        ToggleButton btn = new ToggleButton(text);
        btn.setToggleGroup(group);
        btn.setSelected(sel);
        btn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(btn, Priority.ALWAYS);
        btn.setAlignment(Pos.CENTER);
        btn.getStyleClass().add("category-tab");
        return btn;
    }

    private void updateVersionList(String query) {
        if (allVersions == null) return;
        LoaderManager fabricManager = LoaderManagers.forType(LoaderType.FABRIC, workDir);
        List<md.dankert.dankertcraft.cache.CacheManager.VersionEntry> filtered = allVersions.stream().filter(entry -> {
            String id = entry.id == null ? "" : entry.id;
            boolean matchesQuery = id.toLowerCase().contains(query.toLowerCase());
            boolean isRelease = id.matches("\\d+\\.\\d+(\\.\\d+)?");
            if ("Alpha/Beta".equals(currentCategory)) {
                return matchesQuery && (id.startsWith("a") || id.startsWith("b") || id.contains("infdev"));
            }
            return switch (LoaderType.fromCategory(currentCategory)) {
                case VANILLA -> matchesQuery && isRelease;
                case FABRIC -> matchesQuery && isRelease && fabricManager.isSupported(id);
                case FORGE -> matchesQuery && !forgeVersionsLoading && !forgeVersionsFailed
                    && forgeGameVersions.contains(id);
                case NEOFORGE -> matchesQuery && !neoForgeVersionsLoading && !neoForgeVersionsFailed
                        && neoForgeGameVersions.contains(id);
                default -> matchesQuery;
            };
        }).collect(Collectors.toList());
        Platform.runLater(() -> {
            versionList.getItems().setAll(filtered);
            if (LoaderType.fromCategory(currentCategory) == LoaderType.NEOFORGE) {
                if (neoForgeVersionsLoading) versionList.setPlaceholder(new Label(t("neoforge.versions.loading")));
                else if (neoForgeVersionsFailed) versionList.setPlaceholder(new Label(t("neoforge.versions.error")));
                else versionList.setPlaceholder(new Label(t("label.not.found")));
            } else if (LoaderType.fromCategory(currentCategory) == LoaderType.FORGE) {
                if (forgeVersionsLoading) versionList.setPlaceholder(new Label(t("forge.versions.loading")));
                else if (forgeVersionsFailed) versionList.setPlaceholder(new Label(t("forge.versions.error")));
                else versionList.setPlaceholder(new Label(t("label.not.found")));
            }
        });
    }

    private static String formatReleaseDate(String releaseTime) {
        if (releaseTime == null || releaseTime.isBlank()) return "";
        try {
            return DateTimeFormatter.ofPattern("dd.MM.yyyy").format(Instant.parse(releaseTime)
                    .atZone(java.time.ZoneId.systemDefault()).toLocalDate());
        } catch (Exception ignored) {
            try {
                return DateTimeFormatter.ofPattern("dd.MM.yyyy").format(OffsetDateTime.parse(releaseTime).toLocalDate());
            } catch (Exception ignoredAgain) {
                try {
                    return DateTimeFormatter.ofPattern("dd.MM.yyyy").format(LocalDate.parse(releaseTime));
                } catch (Exception ignoredLast) {
                    return "";
                }
            }
        }
    }

    private void startInstallation(String ver, String name, String nick, String ram, String java) {
        startInstallation(ver, name, nick, ram, java, currentCategory, selectedIconFile);
    }

    private void startInstallation(String ver, String name, String nick, String ram, String java,
                                   String installCategory, String installIcon) {
        try {
            LoaderType loader = LoaderType.fromCategory(installCategory);
            String folderName = loader.folderName(name);
            File instanceDir = new File(workDir, "instances/" + folderName);
            instanceDir.mkdirs();

            // сохраняем выбранную версию Java (или "Auto").
            JsonObject initialJson = new JsonObject();
            File instanceConfigFile = new File(instanceDir, "instance.json");
            if (instanceConfigFile.isFile()) {
                try {
                    JsonObject existing = new Gson().fromJson(Files.readString(instanceConfigFile.toPath(), StandardCharsets.UTF_8), JsonObject.class);
                    if (existing != null) {
                        if ((ram == null || ram.trim().isEmpty())
                                && existing.has("ram") && existing.get("ram").isJsonPrimitive()) {
                            ram = existing.get("ram").getAsString();
                        }
                        if ((nick == null || nick.trim().isEmpty())
                                && existing.has("username") && existing.get("username").isJsonPrimitive()) {
                            nick = existing.get("username").getAsString();
                        }
                    }
                } catch (Exception ignored) { }
            }
            initialJson.addProperty("version", ver);
            initialJson.addProperty("type", loader == LoaderType.VANILLA ? installCategory : loader.displayName());
            initialJson.addProperty("javaPath", java == null || java.isEmpty() ? "Auto" : java);
            initialJson.addProperty("ram", ram);
            initialJson.addProperty("username", nick);
            initialJson.addProperty("downloaded", false);
            Files.writeString(instanceConfigFile.toPath(), new Gson().toJson(initialJson), StandardCharsets.UTF_8);

            final String effectiveRam = ram;
            final String effectiveNick = nick;
            md.dankert.dankertcraft.config.ConfigManager.getInstance().setUsername(nick);
            // Не обновляем грид сейчас — иконка должна появиться только после успешного завершения загрузки
            
            md.dankert.dankertcraft.core.MinecraftInstaller installer = md.dankert.dankertcraft.core.MinecraftInstaller.getInstance(workDir);
            md.dankert.dankertcraft.core.InstallContext installContext = installer.newContext(null);

            DownloadTask task = new DownloadTask("dummy", new File(workDir, "temp")) {
                @Override protected Void call() throws Exception {
                        md.dankert.dankertcraft.core.MinecraftInstaller.InstallType type = switch (loader) {
                            case FABRIC -> md.dankert.dankertcraft.core.MinecraftInstaller.InstallType.FABRIC;
                            case FORGE -> md.dankert.dankertcraft.core.MinecraftInstaller.InstallType.FORGE;
                            case NEOFORGE -> md.dankert.dankertcraft.core.MinecraftInstaller.InstallType.NEOFORGE;
                            default -> md.dankert.dankertcraft.core.MinecraftInstaller.InstallType.VANILLA;
                        };

                    // Установка версии и Java выполняется внутри installer.install()
                    String selectedJava = java == null || java.isEmpty() ? "Auto" : java;
                    try {
                        installer.install(ver, type, selectedJava, this, folderName, installContext);

                        // Сохраняем настройки сборки после успешной установки
                        String finalJavaValue = java == null || java.isEmpty() ? "Auto" : java;
                        JsonObject finalJson = new JsonObject();
                        finalJson.addProperty("version", ver);
                        finalJson.addProperty("type", loader == LoaderType.VANILLA ? installCategory : loader.displayName());
                        finalJson.addProperty("javaPath", finalJavaValue);
                        if (effectiveRam != null) finalJson.addProperty("ram", effectiveRam);
                        if (effectiveNick != null) finalJson.addProperty("username", effectiveNick.trim());
                        if (installIcon != null && !installIcon.isEmpty()) finalJson.addProperty("icon", installIcon);
                        File instanceConfigFile = new File(instanceDir, "instance.json");
                        if (instanceConfigFile.isFile()) {
                            JsonObject existingConfig = new Gson().fromJson(Files.readString(instanceConfigFile.toPath(), StandardCharsets.UTF_8), JsonObject.class);
                            String loaderVersion = md.dankert.dankertcraft.utils.InstanceConfigHelper.getLoaderVersion(existingConfig, loader);
                            if (loaderVersion != null) {
                                md.dankert.dankertcraft.utils.InstanceConfigHelper.setLoaderVersion(finalJson, loader, loaderVersion);
                            }
                        }
                        finalJson.addProperty("downloaded", true);
                        Files.writeString(instanceConfigFile.toPath(), new Gson().toJson(finalJson), StandardCharsets.UTF_8);

                        // После успешного завершения установки — обновим грид чтобы иконка появилась
                        Platform.runLater(() -> launcherUI.refreshGamesGrid());
                    } catch (java.util.concurrent.CancellationException canceled) {
                        LogService.info("[InstallWindow] Установка отменена: " + ver);
                        cancel(false);
                        return null;
                    }
                    return null;
                }
            };
            
            task.setInstaller(installer); // Привязываем installer для поддержки отмены
            task.setInstallContext(installContext);
            // При отмене установки — удаляем временную сборку и скачанные ассеты + runtime
            task.setOnCancelled(ev -> {
                new Thread(() -> {
                    try {
                        if (instanceDir.exists()) {
                            md.dankert.dankertcraft.utils.SystemContext.removeLegacyHomeLink(instanceDir);
                            md.dankert.dankertcraft.utils.SystemContext.deleteDirectory(instanceDir);
                        }
                        LogService.info("[InstallWindow] Удалена отменённая сборка: " + folderName);
                    } catch (Exception ex) {
                        LogService.error("[InstallWindow] Ошибка при очистке отменённой сборки: " + ex.getMessage());
                    }
                }).start();
            });
            Runnable retryInstallation = () -> {
                startInstallation(ver, name, effectiveNick, effectiveRam, java, installCategory, installIcon);
            };
            Runnable closeFailedInstallation = () -> {
                new Thread(() -> {
                    try {
                        if (instanceDir.exists()) {
                            md.dankert.dankertcraft.utils.SystemContext.removeLegacyHomeLink(instanceDir);
                            md.dankert.dankertcraft.utils.SystemContext.deleteDirectory(instanceDir);
                        }
                    } catch (Exception ex) {
                        LogService.error("[InstallWindow] Ошибка при удалении незавершённой сборки: " + ex.getMessage());
                    }
                    launcherUI.getDownloadStatusBar().hideBar();
                }).start();
            };
            launcherUI.getDownloadStatusBar().start(LanguageStrings.get("install") + ": " + name,
                    task, retryInstallation, closeFailedInstallation);
            
            Thread downloadThread = new Thread(task, "InstallThread-" + name);
            downloadThread.setUncaughtExceptionHandler((t, e) -> {
                LogService.error("[" + t.getName() + "] Ошибка во время загрузки", e);
                Platform.runLater(() -> launcherUI.getDownloadStatusBar().hideBar());
            });
            downloadThread.start();
        } catch (Exception ex) { LogService.error(ex.getMessage(), ex); }
    }

    private void updateIconPreview(String fileName) {
        try {
            String resolved = BlockIcons.resolve(fileName, nameField.getText().trim());
            if (resolved == null) {
                iconPreview.setImage(null);
            } else if (resolved.startsWith("custom:")) {
                File customIcon = new File(workDir, "custom_icons" + File.separator
                        + resolved.substring("custom:".length()));
                try (FileInputStream stream = new FileInputStream(customIcon)) {
                    iconPreview.setImage(new Image(stream));
                }
            } else {
                try (var stream = BlockIcons.open(resolved).orElseThrow()) {
                    iconPreview.setImage(new Image(stream));
                }
            }
        } catch (Exception e) {
            iconPreview.setImage(null);
        }
    }

    private void importBuildFile(Button importButton, ProgressIndicator importProgress) {
        Window parent = launcherUI.getMainWindow();
        javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
        fc.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("DanKertCraft Builds", "*.dankertcraft"));
        File f = fc.showOpenDialog(parent);
        if (f == null) return;

        importButton.setDisable(true);
        importProgress.setVisible(true);
        importProgress.setManaged(true);

        Task<Boolean> task = new Task<>() {
            @Override
            protected Boolean call() {
                return md.dankert.dankertcraft.core.BuildService.importBuildFromZip(workDir, f);
            }
        };
        task.setOnSucceeded(event -> {
            importButton.setDisable(false);
            importProgress.setVisible(false);
            importProgress.setManaged(false);
            boolean imported = Boolean.TRUE.equals(task.getValue());
            if (imported) launcherUI.refreshGamesGrid();
            Alert result = new Alert(imported ? Alert.AlertType.INFORMATION : Alert.AlertType.ERROR);
            result.initOwner(parent);
            result.setHeaderText(null);
            result.setContentText(imported ? t("notification.imported") : "Не удалось импортировать сборку. Архив повреждён или содержит недопустимые пути.");
            md.dankert.dankertcraft.utils.UIHelper.showAlert(result);
        });
        task.setOnFailed(event -> {
            importButton.setDisable(false);
            importProgress.setVisible(false);
            importProgress.setManaged(false);
            LogService.error("[InstallWindow] Ошибка фонового импорта", task.getException());
            Alert result = new Alert(Alert.AlertType.ERROR, "Не удалось импортировать сборку.");
            result.initOwner(parent);
            result.setHeaderText(null);
            md.dankert.dankertcraft.utils.UIHelper.showAlert(result);
        });
        Thread importThread = new Thread(task, "BuildImport-" + f.getName());
        importThread.setDaemon(true);
        importThread.start();
    }
}