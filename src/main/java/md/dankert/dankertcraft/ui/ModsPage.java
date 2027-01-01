package md.dankert.dankertcraft.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import javafx.beans.binding.Bindings;
import javafx.animation.PauseTransition;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.concurrent.WorkerStateEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.*;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;
import javafx.util.Duration;
import md.dankert.dankertcraft.core.InstallContext;
import md.dankert.dankertcraft.mods.DependencyResolver;
import md.dankert.dankertcraft.core.LoaderType;
import md.dankert.dankertcraft.mods.ModrinthClient;
import md.dankert.dankertcraft.mods.ModrinthClient.ModFile;
import md.dankert.dankertcraft.mods.ModrinthClient.Project;
import md.dankert.dankertcraft.mods.ModrinthClient.SearchHit;
import md.dankert.dankertcraft.mods.ModrinthClient.Version;
import md.dankert.dankertcraft.utils.ExternalLink;
import md.dankert.dankertcraft.utils.IconProvider;
import md.dankert.dankertcraft.utils.ImageLoader;
import md.dankert.dankertcraft.utils.InstanceConfigHelper;
import md.dankert.dankertcraft.utils.LanguageStrings;
import md.dankert.dankertcraft.utils.NetworkService;
import md.dankert.dankertcraft.utils.SystemContext;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Mod-management page hosted inside the launcher content area. */
public final class ModsPage {
    private final LauncherUI launcher;
    private final String instanceName;
    private final String instanceType;
    private final String workDir = SystemContext.getWorkingDirectory();
    private final File instanceDir;
    private final File modsDir;
    private final String gameVersion;
    private final String configError;
    private final ModrinthClient client = new ModrinthClient();
    private final DependencyResolver resolver;
    private final ExecutorService io = Executors.newFixedThreadPool(3, runnable -> {
        Thread thread = new Thread(runnable, "ModsPage-IO");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicLong searchGeneration = new AtomicLong();
    private final AtomicLong linkGeneration = new AtomicLong();
    private final java.util.concurrent.ConcurrentHashMap<String, Long> recentExternalLinks = new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<Future<?>> activeImageLoads = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
    private Future<?> searchFuture;
    private String currentQuery = "";
    private int searchOffset;
    private int totalHits;
    private boolean loadingMore;
    private final List<SearchHit> searchResults = new ArrayList<>();
    private final List<LocalMod> localMods = new ArrayList<>();
    private final TextField localSearch = new TextField();
    private final TextField catalogSearch = new TextField();
    private final TextField linkInput = new TextField();
    private final VBox installedList = new VBox(8);
    private final VBox catalogList = new VBox(8);
    private final Label catalogState = new Label();
    private ProgressIndicator catalogBusy;
    private final Label counterLabel = new Label("—");
    private final ComboBox<String> sortBox = new ComboBox<>();
    private final MenuButton indexMenu = new MenuButton();
    private String currentIndex = "relevance";
    private final ToggleButton compatibleOnly = new ToggleButton();
    private final Set<String> categories = new LinkedHashSet<>();
    private final PauseTransition searchDebounce = new PauseTransition(Duration.millis(350));
    private final PauseTransition linkDebounce = new PauseTransition(Duration.millis(400));
    private final StackPane page = new StackPane();
    private final VBox overlayCard = new VBox(12);
    private VBox overlayHost;
    private SearchHit selectedProject;
    private VBox detailsPane;
    private HBox installFooter;
    private StackPane detailsOverlay;
    private ParallelTransition detailsTransition;
    private boolean detailsClosing;
    private List<ModrinthClient.GalleryImage> gallery = List.of();
    private int galleryIndex;
    private String loader;
    private File replacingFile;
    private VBox linkPreview;
    private VBox catalogLinkContainer;
    private Project selectedProjectDetails;
    private boolean installedMode;
    private static final class LocalMod {
        final File file;
        String modId;
        String name;
        String version;
        String author;
        String iconPath;
        boolean enabled;
        boolean updateAvailable;
        Version updateVersion;
        DependencyResolver.InstalledMod metadata;
        LocalMod(File file) { this.file = file; this.enabled = !file.getName().endsWith(".disabled"); }
    }

    public ModsPage(LauncherUI launcher, String instanceName, String instanceType) {
        this.launcher = launcher;
        this.instanceName = instanceName;
        this.instanceType = instanceType == null ? "Vanilla" : instanceType;
        this.instanceDir = new File(workDir, "instances" + File.separator + instanceName);
        this.modsDir = new File(instanceDir, "mods");
        JsonObject config = InstanceConfigHelper.loadInstanceConfig(workDir, instanceName);
        String version = config.has("version") && !config.get("version").isJsonNull() ? config.get("version").getAsString() : "";
        File configFile = new File(instanceDir, "instance.json");
        this.configError = !configFile.isFile() || version.isBlank() ? LanguageStrings.get("mods.error.version") : null;
        this.gameVersion = version;
        LoaderType loaderType = LoaderType.fromCategory(this.instanceType);
        this.loader = loaderType.modrinthId() == null ? "" : loaderType.modrinthId();
        this.resolver = new DependencyResolver(modsDir, client);
    }

    public Parent createView(Runnable onBack) {
        VBox shell = new VBox(12);
        shell.setPadding(new Insets(16));
        shell.getStyleClass().add("mods-page");
        page.setOnKeyPressed(event -> {
            if (event.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                if (detailsOverlay != null && detailsOverlay.isManaged()) closeDetails();
                else onBack.run();
            }
        });
        if (!LoaderType.fromCategory(instanceType).supportsMods()) {
            VBox empty = new VBox(12);
            empty.setAlignment(Pos.CENTER);
            Label message = new Label(LanguageStrings.get("mods.fabric.required"));
            message.getStyleClass().add("mods-empty-message");
            Button installFabric = new Button(LanguageStrings.get("mods.fabric.install"));
            installFabric.getStyleClass().add("button-primary");
            installFabric.setOnAction(event -> { onBack.run(); launcher.showInstallPage(); });
            empty.getChildren().addAll(message, installFabric);
            shell.getChildren().addAll(empty);
            page.getChildren().setAll(shell);
            return page;
        }
        if (configError != null) {
            Label error = new Label(configError);
            error.getStyleClass().add("mods-error");
            shell.getChildren().addAll(error);
            page.getChildren().setAll(shell);
            return page;
        }

        ToggleGroup tabs = new ToggleGroup();
        ToggleButton installedTab = tab(LanguageStrings.get("mods.installed"), tabs, true);
        ToggleButton catalogTab = tab(LanguageStrings.get("mods.catalog"), tabs, false);
        HBox tabRow = new HBox(installedTab, catalogTab);
        tabRow.setAlignment(Pos.CENTER_LEFT);
        tabRow.getStyleClass().add("mods-segmented-tabs");
        VBox viewHost = new VBox();
        VBox installedView = createInstalledView();
        VBox catalogView = createCatalogView();
        viewHost.getChildren().add(installedView);
        VBox.setVgrow(viewHost, Priority.ALWAYS);
        tabs.selectedToggleProperty().addListener((obs, old, selected) -> {
            if (selected == catalogTab) {
                viewHost.getChildren().setAll(catalogView);
                if (searchResults.isEmpty() && !loadingMore) runSearch(true, catalogBusy);
            }
            else viewHost.getChildren().setAll(installedView);
        });
        shell.getChildren().addAll(tabRow, viewHost);
        VBox.setVgrow(viewHost, Priority.ALWAYS);
        page.getChildren().setAll(shell);
        if (detailsOverlay != null) page.getChildren().add(detailsOverlay);
        page.setOnDragOver(event -> {
            Dragboard dragboard = event.getDragboard();
            if (dragboard.hasFiles() && dragboard.getFiles().stream().allMatch(file -> file.getName().toLowerCase().endsWith(".jar"))) {
                event.acceptTransferModes(TransferMode.COPY);
            }
            event.consume();
        });
        page.setOnDragDropped(event -> {
            List<File> files = event.getDragboard().getFiles();
            boolean accepted = files != null && !files.isEmpty() && files.stream().allMatch(file -> file.getName().toLowerCase().endsWith(".jar"));
            if (accepted) inspectDirectJar(files.get(0));
            event.setDropCompleted(accepted);
            event.consume();
        });
        loadInstalledMods();
        return page;
    }

    public void promptInstallMissing() {
        showChoice(LanguageStrings.get("mods.launch.incompatible"), LanguageStrings.get("mods.install.missing"),
                this::checkMissingDependencies, () -> { });
    }

    private ToggleButton tab(String text, ToggleGroup group, boolean selected) {
        ToggleButton button = new ToggleButton(text);
        button.setToggleGroup(group);
        button.setSelected(selected);
        button.getStyleClass().add("category-tab");
        return button;
    }

    private VBox createInstalledView() {
        VBox view = new VBox(10);
        HBox tools = new HBox(8);
        tools.setAlignment(Pos.CENTER_LEFT);
        localSearch.setPromptText(LanguageStrings.get("mods.search.installed"));
        localSearch.textProperty().addListener((obs, old, value) -> renderInstalled());
        sortBox.getItems().setAll(LanguageStrings.get("mods.sort.name"), LanguageStrings.get("mods.sort.date"));
        sortBox.setValue(sortBox.getItems().get(0));
        sortBox.setOnAction(event -> renderInstalled());
        Button open = new Button(LanguageStrings.get("mods.open.folder"));
        open.setOnAction(event -> openFolder());
        Button add = new Button(LanguageStrings.get("mods.add.file"));
        add.setOnAction(event -> chooseJar());
        Button updateAll = new Button(LanguageStrings.get("mods.check.updates"));
        updateAll.setOnAction(event -> checkUpdates());
        tools.getChildren().addAll(localSearch, sortBox, open, add, updateAll);
        HBox.setHgrow(localSearch, Priority.ALWAYS);
        ScrollPane scroll = new ScrollPane(installedList);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("mods-results-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        counterLabel.getStyleClass().add("mods-muted");
        view.getChildren().addAll(tools, counterLabel, scroll);
        return view;
    }

    private VBox createCatalogView() {
        VBox view = new VBox(10);
        catalogLinkContainer = new VBox(8);
        catalogLinkContainer.getStyleClass().add("mods-link-preview-container");
        catalogLinkContainer.visibleProperty().bind(Bindings.isNotEmpty(catalogLinkContainer.getChildren()));
        catalogLinkContainer.managedProperty().bind(catalogLinkContainer.visibleProperty());
        HBox search = new HBox(8);
        search.setAlignment(Pos.CENTER_LEFT);
        catalogSearch.setPromptText(LanguageStrings.get("mods.search.or.link"));
        catalogSearch.getStyleClass().add("mods-search-field");
        catalogSearch.setMinWidth(0);
        HBox.setHgrow(catalogSearch, Priority.ALWAYS);
        ProgressIndicator busy = new ProgressIndicator();
        catalogBusy = busy;
        busy.setMaxSize(20, 20);
        busy.setVisible(false);
        busy.managedProperty().bind(busy.visibleProperty());
        catalogSearch.setOnAction(event -> { searchDebounce.stop(); runSearch(true, busy); });
        indexMenu.getStyleClass().add("mods-filter-button");
        indexMenu.setText(LanguageStrings.get("mods.sort.relevance"));
        indexMenu.setMinWidth(Region.USE_PREF_SIZE);
        ToggleGroup indexGroup = new ToggleGroup();
        addSortItem(indexMenu, indexGroup, "mods.sort.relevance", "relevance");
        addSortItem(indexMenu, indexGroup, "mods.sort.downloads", "downloads");
        addSortItem(indexMenu, indexGroup, "mods.sort.followers", "follows");
        addSortItem(indexMenu, indexGroup, "mods.sort.updated", "updated");
        addSortItem(indexMenu, indexGroup, "mods.sort.newest", "newest");
        compatibleOnly.getStyleClass().add("mods-filter-button");
        compatibleOnly.setText("✓  " + LanguageStrings.get("mods.compatible"));
        compatibleOnly.setSelected(true);
        MenuButton categoryMenu = new MenuButton(LanguageStrings.get("mods.categories"));
        categoryMenu.getStyleClass().add("mods-filter-button");
        categoryMenu.setMinWidth(Region.USE_PREF_SIZE);
        java.util.Map<String, CheckMenuItem> categoryItems = new java.util.LinkedHashMap<>();
        Runnable[] refreshCategoryMenu = new Runnable[1];
        refreshCategoryMenu[0] = () -> {
            categoryMenu.setText(categories.isEmpty()
                    ? LanguageStrings.get("mods.categories")
                    : String.format(LanguageStrings.get("mods.categories.count"), categories.size()));
            categoryItems.forEach((category, item) -> item.setSelected(categories.contains(category)));
        };
        categoryMenu.getItems().clear();
        for (String category : List.of("adventure", "decoration", "utility", "optimization", "technology", "library")) {
            CheckMenuItem item = new CheckMenuItem(categoryLabel(category));
            item.setSelected(categories.contains(category));
            item.setOnAction(event -> {
                if (item.isSelected()) categories.add(category); else categories.remove(category);
                refreshCategoryMenu[0].run();
                runSearch(true, busy);
            });
            categoryItems.put(category, item);
            categoryMenu.getItems().add(item);
        }
        search.getChildren().addAll(catalogSearch, indexMenu, categoryMenu, compatibleOnly);
        catalogSearch.textProperty().addListener((obs, old, value) -> {
            String text = value == null ? "" : value.trim();
            currentQuery = text;
            if (text.startsWith("http://") || text.startsWith("https://") || text.toLowerCase().endsWith(".jar")) {
                searchDebounce.stop();
                previewLink(text);
                return;
            }
            if (linkPreview != null && catalogLinkContainer != null) {
                catalogLinkContainer.getChildren().remove(linkPreview);
                linkPreview = null;
            }
            searchDebounce.setOnFinished(event -> runSearch(true, busy));
            searchDebounce.playFromStart();
        });
        compatibleOnly.setOnAction(event -> {
            compatibleOnly.setText((compatibleOnly.isSelected() ? "✓  " : "") + LanguageStrings.get("mods.compatible"));
            runSearch(true, busy);
        });
        catalogState.visibleProperty().bind(Bindings.createBooleanBinding(
            () -> (catalogState.getText() != null && !catalogState.getText().isEmpty()) || catalogState.getGraphic() != null,
            catalogState.textProperty(), catalogState.graphicProperty()));
        catalogState.managedProperty().bind(catalogState.visibleProperty());
        catalogState.getStyleClass().add("mods-catalog-state");
        ScrollPane resultsScroll = new ScrollPane(catalogList);
        resultsScroll.setFitToWidth(true);
        resultsScroll.getStyleClass().add("mods-results-scroll");
        resultsScroll.vvalueProperty().addListener((obs, old, value) -> {
            if (value.doubleValue() > 0.94 && !loadingMore && searchOffset < totalHits) runSearch(false, busy);
        });
        HBox content = new HBox(12, resultsScroll);
        content.getStyleClass().add("mods-catalog-content");
        detailsPane = new VBox(8);
        detailsPane.setMinWidth(400);
        detailsPane.setMaxWidth(780);
        detailsPane.prefWidthProperty().bind(page.widthProperty().multiply(0.62));
        detailsPane.prefHeightProperty().bind(page.heightProperty());
        detailsPane.setPadding(new Insets(20));
        detailsPane.getStyleClass().add("mods-details-drawer");
        detailsPane.setVisible(false);
        detailsPane.setManaged(false);
        detailsOverlay = new StackPane();
        detailsOverlay.getStyleClass().add("mods-details-overlay");
        Region scrim = new Region();
        scrim.getStyleClass().add("mods-details-scrim");
        scrim.setOnMouseClicked(event -> closeDetails());
        detailsOverlay.getChildren().addAll(scrim, detailsPane);
        StackPane.setAlignment(detailsPane, Pos.CENTER_RIGHT);
        detailsOverlay.setOpacity(0);
        detailsPane.setOpacity(0);
        detailsOverlay.setVisible(false);
        detailsOverlay.setManaged(false);
        HBox.setHgrow(resultsScroll, Priority.ALWAYS);
        VBox.setVgrow(content, Priority.ALWAYS);
        view.getChildren().addAll(search, catalogLinkContainer, catalogState, content);
        return view;
    }

    private void addSortItem(MenuButton menu, ToggleGroup group, String labelKey, String value) {
        RadioMenuItem item = new RadioMenuItem(LanguageStrings.get(labelKey));
        item.setToggleGroup(group);
        item.setSelected("relevance".equals(value));
        item.setOnAction(event -> {
            currentIndex = value;
            menu.setText(LanguageStrings.get(labelKey));
            if (catalogBusy != null) runSearch(true, catalogBusy);
        });
        menu.getItems().add(item);
    }

    private void runSearch(boolean reset, ProgressIndicator busy) {
        if (loader.isBlank() || gameVersion.isBlank()) return;
        if (reset) {
            searchGeneration.incrementAndGet();
            client.cancelSearch();
            if (searchFuture != null) searchFuture.cancel(true);
            searchOffset = 0;
        } else if (loadingMore) return;
        loadingMore = true;
        busy.setVisible(true);
        catalogState.setGraphic(busy);
        catalogState.setText(searchResults.isEmpty() ? LanguageStrings.get("mods.loading") : LanguageStrings.get("mods.loading.more"));
        long generation = searchGeneration.get();
        int offset = searchOffset;
        String query = currentQuery;
        String index = currentIndex;
        boolean onlyCompatible = compatibleOnly.isSelected();
        List<String> selectedCategories = new ArrayList<>(categories);
        String requestedLoader = loader;
        String requestedVersion = gameVersion;
        searchFuture = io.submit(() -> {
            try {
                ModrinthClient.SearchPage result = client.search(query, requestedVersion, requestedLoader, index,
                        offset, 20, selectedCategories, onlyCompatible);
                Platform.runLater(() -> {
                    if (generation != searchGeneration.get()) return;
                    if (result != null && result.hits != null) {
                        if (reset) {
                            searchResults.clear();
                            catalogList.getChildren().clear();
                        }
                        totalHits = result.total_hits;
                        searchResults.addAll(result.hits);
                        for (SearchHit project : result.hits) catalogList.getChildren().add(createProjectCard(project));
                        searchOffset = result.offset + result.limit;
                        loadingMore = false;
                        showSearchState(busy);
                    } else {
                        catalogState.setGraphic(null);
                        catalogState.setText(LanguageStrings.get("mods.catalog.error"));
                    }
                    loadingMore = false;
                    busy.setVisible(false);
                });
            } catch (Exception error) {
                Platform.runLater(() -> {
                    if (generation != searchGeneration.get()) return;
                    catalogState.setText(LanguageStrings.get("mods.catalog.error"));
                    Button retry = new Button(LanguageStrings.get("mods.retry"));
                    retry.getStyleClass().add("button-secondary");
                    retry.setOnAction(event -> runSearch(true, busy));
                    catalogState.setGraphic(retry);
                    loadingMore = false;
                    busy.setVisible(false);
                });
            }
        });
    }

    private void showSearchState(ProgressIndicator busy) {
        busy.setVisible(false);
        if (!searchResults.isEmpty()) {
            catalogState.setText(loadingMore ? LanguageStrings.get("mods.loading.more") : "");
            catalogState.setGraphic(null);
            return;
        }
        if (compatibleOnly.isSelected()) {
            catalogState.setText(String.format(LanguageStrings.get("mods.no.compatible.results"), gameVersion));
            Button removeFilter = new Button(LanguageStrings.get("mods.remove.compatibility.filter"));
            removeFilter.getStyleClass().add("button-secondary");
            removeFilter.setOnAction(event -> {
                compatibleOnly.setSelected(false);
                compatibleOnly.setText(LanguageStrings.get("mods.compatible"));
                runSearch(true, busy);
            });
            catalogState.setGraphic(removeFilter);
        } else {
            catalogState.setText(LanguageStrings.get("mods.no.results"));
            catalogState.setGraphic(null);
        }
    }

    private static String indexValue(String label) {
        if (label == null) return "relevance";
        return switch (label) {
            case "Скачивания", "Downloads" -> "downloads";
            case "Подписчики", "Followers" -> "follows";
            case "Обновлённые", "Updated" -> "updated";
            case "Новые", "Newest" -> "newest";
            default -> "relevance";
        };
    }

    private static String categoryLabel(String category) {
        if (category == null) return "";
        String key = "mods.category." + category.toLowerCase();
        String translated = LanguageStrings.get(key);
        return translated.equals(key) ? category.replace('_', ' ') : translated;
    }

    private VBox createProjectCard(SearchHit project) {
        HBox card = new HBox(12);
        card.setPadding(new Insets(10));
        card.getStyleClass().add("mods-project-card");
        card.setMinHeight(116);
        card.setPrefHeight(116);
        card.setMaxHeight(116);
        ImageView icon = new ImageView();
        icon.setFitWidth(64);
        icon.setFitHeight(64);
        icon.setPreserveRatio(true);
        icon.setClip(roundedClip(64, 64));
        icon.getStyleClass().add("mods-project-icon");
        StackPane iconHolder = iconHolder(64, icon);
        loadIcon(project.icon_url, icon);
        VBox text = new VBox(4);
        Label name = new Label(project.title == null ? project.slug : project.title);
        name.getStyleClass().add("mods-card-title");
        Label author = muted(project.author == null ? "" : project.author);
        Label description = muted(project.description == null ? "" : project.description);
        description.setWrapText(true);
        description.setMaxHeight(32);
        description.getStyleClass().add("mods-card-description");
        Label statistics = muted(String.format(LanguageStrings.get("mods.project.stats"), compact(project.downloads), compact(project.follows),
                project.date_modified == null ? "—" : project.date_modified.substring(0, Math.min(10, project.date_modified.length()))));
        FlowPane categoryTags = new FlowPane(5, 4);
        List<String> tags = project.display_categories != null && !project.display_categories.isEmpty()
                ? project.display_categories : project.categories;
        if (tags != null) for (String category : tags.stream().limit(3).toList()) {
            Label chip = new Label(categoryLabel(category));
            chip.getStyleClass().add("mods-tag-chip");
            categoryTags.getChildren().add(chip);
        }
        String projectId = project.id();
        LocalMod installedMod = localMods.stream().filter(mod -> mod.metadata != null
            && projectId.equals(mod.metadata.project_id)).findFirst().orElse(null);
        boolean installed = installedMod != null || resolver.getInstalled(projectId) != null;
        boolean updateAvailable = installedMod != null && installedMod.updateAvailable;
        Button action = new Button(LanguageStrings.get(updateAvailable ? "mods.update"
            : installed ? "mods.installed.yes" : "mods.install"));
        action.setDisable(installed && !updateAvailable);
        action.getStyleClass().add(installed && !updateAvailable ? "button-secondary" : "button-primary");
        action.setOnAction(event -> {
            event.consume();
            if (updateAvailable) updateMod(installedMod);
            else if (!installed) resolveAndConfirm(projectId, null);
        });
        card.setOnMouseClicked(event -> {
            installedMode = false;
            showProjectDetails(project);
        });
        card.setOnMouseEntered(event -> card.getStyleClass().add("hovered"));
        card.setOnMouseExited(event -> card.getStyleClass().remove("hovered"));
        Region spacer = new Region();
        HBox right = new HBox(spacer, action);
        right.setAlignment(Pos.CENTER_RIGHT);
        right.setMinWidth(118);
        HBox.setHgrow(spacer, Priority.ALWAYS);
        text.getChildren().addAll(name, author, description, categoryTags, statistics);
        HBox.setHgrow(text, Priority.ALWAYS);
        card.getChildren().addAll(iconHolder, text, right);
        VBox wrapper = new VBox(card);
        wrapper.getStyleClass().add("mods-project-card-wrapper");
        return wrapper;
    }

    private void showProjectDetails(SearchHit hit) {
        if (detailsTransition != null) detailsTransition.stop();
        detailsClosing = false;
        final boolean projectInstalledMode = installedMode;
        selectedProject = hit;
        selectedProjectDetails = null;
        detailsOverlay.setVisible(true);
        detailsOverlay.setManaged(true);
        detailsPane.setVisible(true);
        detailsPane.setManaged(true);
        detailsOverlay.setOpacity(0);
        detailsPane.setOpacity(0);
        detailsPane.setTranslateX(Math.max(400, page.getWidth()));
        detailsPane.getChildren().clear();

        VBox content = new VBox(12);
        content.getStyleClass().add("mods-details-content");
        ImageView largeIcon = new ImageView();
        largeIcon.setFitWidth(72);
        largeIcon.setFitHeight(72);
        largeIcon.setPreserveRatio(true);
        largeIcon.setClip(roundedClip(72, 72));
        StackPane largeIconHolder = iconHolder(72, largeIcon);
        loadIcon(hit.icon_url, largeIcon);
        Label title = new Label(hit.title == null ? hit.slug : hit.title);
        title.getStyleClass().add("mods-detail-title");
        Label author = muted(hit.author == null ? "" : hit.author);
        author.setVisible(hit.author != null && !hit.author.isBlank());
        author.setManaged(author.isVisible());
        Label metadata = muted(String.format(LanguageStrings.get("mods.project.stats"), compact(hit.downloads),
            compact(hit.follows), hit.date_modified == null ? "—" : hit.date_modified.substring(0, Math.min(10, hit.date_modified.length()))));
        VBox identityText = new VBox(5, title, metadata);
        if (author.isManaged()) identityText.getChildren().add(1, author);
        HBox identity = new HBox(12, largeIconHolder, identityText);
        identity.setAlignment(Pos.CENTER_LEFT);
        Label loading = muted(LanguageStrings.get("mods.loading"));
        content.getChildren().addAll(identity, loading);
        ScrollPane detailScroll = new ScrollPane(content);
        detailScroll.setFitToWidth(true);
        detailScroll.getStyleClass().add("mods-details-scroll");
        VBox.setVgrow(detailScroll, Priority.ALWAYS);
        detailsPane.getChildren().add(detailScroll);
        if (!installedMode) {
            HBox loadingFooter = new HBox(muted(LanguageStrings.get("mods.loading")));
            loadingFooter.getStyleClass().add("mods-install-footer");
            detailsPane.getChildren().add(loadingFooter);
        }
        animateDetailsOpen();

        io.submit(() -> {
            try {
                String projectId = hit.project_id;
                Project full = client.project(projectId);
                String resolvedAuthor = hit.author == null || hit.author.isBlank()
                    ? client.projectAuthor(full) : hit.author;
                String id = full.id();
                List<Version> versions = projectInstalledMode ? List.of() : client.versions(id, gameVersion, loader);
                DependencyResolver.Resolution dependencyPreview = projectInstalledMode || versions.isEmpty()
                        ? new DependencyResolver.Resolution() : previewDependencies(id, versions.get(0));
                Platform.runLater(() -> {
                    if (selectedProject != hit || !detailsPane.isManaged()) return;
                    selectedProjectDetails = full;
                    if (resolvedAuthor != null && !resolvedAuthor.isBlank()) {
                        author.setText(resolvedAuthor);
                        author.setManaged(true);
                        author.setVisible(true);
                    }
                    String updated = full.updated == null ? full.date_modified : full.updated;
                    metadata.setText(String.format(LanguageStrings.get("mods.project.stats"),
                            compact(full.downloads), compact(full.follows > 0 ? full.follows : full.followers),
                            updated == null ? "—" : updated.substring(0, Math.min(10, updated.length()))));
                    content.getChildren().remove(loading);
                    Label dependenciesTitle = new Label(LanguageStrings.get("mods.will.also.install"));
                    dependenciesTitle.getStyleClass().add("mods-section-title");
                    VBox dependencies = dependencyNames(dependencyPreview, id);

                        String descriptionText = full.body == null ? full.description : full.body;
                        VBox description = renderMarkdown(descriptionText, projectBaseUrl(full));
                        VBox descriptionSection = description.getChildren().isEmpty()
                            ? null : detailSection("mods.description.title", description);
                        FlowPane galleryGrid = createGalleryGrid(full);
                        VBox gallerySection = detailSection("mods.gallery.title", galleryGrid);
                    VBox links = createProjectLinks(full);
                    Label license = muted(LanguageStrings.get("mods.license") + ": "
                            + (full.license == null ? "—" : joinNonEmpty(full.license.name, full.license.id)));
                    Label sides = muted(LanguageStrings.get("mods.support") + ": " + joinNonEmpty(full.client_side, full.server_side));
                        VBox linksSection = detailSection("mods.links.title", new VBox(8, links, license, sides));
                            if (descriptionSection != null) content.getChildren().add(descriptionSection);
                            content.getChildren().addAll(gallerySection, linksSection);
                            if (!projectInstalledMode) {
                            VBox versionsSection = detailSection("mods.versions.title", new VBox(8,
                                dependenciesTitle, dependencies, versionList(versions)));
                            content.getChildren().add(versionsSection);
                            }
                            detailsPane.getChildren().setAll(detailScroll);
                            if (!projectInstalledMode) attachInstallFooter(detailScroll, versions, id);
                });
            } catch (Exception error) {
                Platform.runLater(() -> {
                    if (selectedProject == hit) {
                        content.getChildren().clear();
                        Label errorMessage = muted(LanguageStrings.get("mods.details.error"));
                        Button retry = new Button(LanguageStrings.get("mods.retry"));
                        retry.getStyleClass().add("button-secondary");
                        retry.setOnAction(event -> showProjectDetails(hit));
                        content.getChildren().addAll(errorMessage, retry);
                    }
                });
            }
        });
    }

    private void attachInstallFooter(ScrollPane detailScroll, List<Version> versions, String projectId) {
        ComboBox<Version> versionChoice = new ComboBox<>();
        versionChoice.getItems().setAll(versions);
        if (!versions.isEmpty()) versionChoice.setValue(versions.get(0));
        versionChoice.setCellFactory(list -> versionCell());
        versionChoice.setButtonCell(versionCell());
        versionChoice.setMaxWidth(Double.MAX_VALUE);
        Button action = new Button();
        action.getStyleClass().add("button-primary");
        LocalMod installed = localMods.stream().filter(mod -> mod.metadata != null
                && projectId.equals(mod.metadata.project_id)).findFirst().orElse(null);
        boolean installedAlready = installed != null || resolver.getInstalled(projectId) != null;
        boolean updateAvailable = installed != null && installed.updateAvailable;
        if (updateAvailable) {
            action.setText(LanguageStrings.get("mods.update"));
            action.setOnAction(event -> updateMod(installed));
        } else if (installedAlready) {
            action.setText(LanguageStrings.get("mods.installed.yes"));
            action.setDisable(true);
        } else {
            action.setText(LanguageStrings.get("mods.install"));
            action.setDisable(versions.isEmpty());
            action.setOnAction(event -> resolveAndConfirm(projectId,
                    versionChoice.getValue() == null ? null : versionChoice.getValue().id));
        }
        installFooter = new HBox(10, versionChoice, action);
        installFooter.getStyleClass().add("mods-install-footer");
        HBox.setHgrow(versionChoice, Priority.ALWAYS);
        detailsPane.getChildren().setAll(detailScroll, installFooter);
    }

    private void animateDetailsOpen() {
        TranslateTransition slide = new TranslateTransition(Duration.millis(280), detailsPane);
        slide.setFromX(Math.max(400, page.getWidth()));
        slide.setToX(0);
        slide.setInterpolator(Interpolator.EASE_OUT);
        FadeTransition panelFade = new FadeTransition(Duration.millis(250), detailsPane);
        panelFade.setFromValue(0);
        panelFade.setToValue(1);
        panelFade.setInterpolator(Interpolator.EASE_OUT);
        FadeTransition scrimFade = new FadeTransition(Duration.millis(260), detailsOverlay);
        scrimFade.setFromValue(0);
        scrimFade.setToValue(1);
        scrimFade.setInterpolator(Interpolator.EASE_OUT);
        detailsTransition = new ParallelTransition(slide, panelFade, scrimFade);
        detailsTransition.play();
    }

    private VBox detailSection(String titleKey, javafx.scene.Node body) {
        Label title = new Label(LanguageStrings.get(titleKey));
        title.getStyleClass().add("mods-detail-section-title");
        VBox section = new VBox(8, title, body);
        section.getStyleClass().add("mods-detail-section");
        return section;
    }

    private VBox versionList(List<Version> versions) {
        VBox rows = new VBox(6);
        if (versions.isEmpty()) {
            rows.getChildren().add(muted(LanguageStrings.get("mods.versions.none")));
            return rows;
        }
        for (Version version : versions) {
            Label versionName = new Label(version.version_number == null ? version.id : version.version_number);
            versionName.getStyleClass().add("mods-card-title");
            Label details = muted(joinNonEmpty(version.version_type,
                    version.date_published == null ? "" : version.date_published.substring(0, Math.min(10, version.date_published.length()))));
            HBox row = new HBox(10, new VBox(2, versionName, details));
            row.getStyleClass().add("mods-version-row");
            row.setAlignment(Pos.CENTER_LEFT);
            rows.getChildren().add(row);
        }
        return rows;
    }

    private void closeDetails() {
        if (detailsPane == null || detailsOverlay == null || !detailsOverlay.isManaged() || detailsClosing) return;
        detailsClosing = true;
        selectedProject = null;
        if (detailsTransition != null) detailsTransition.stop();
        TranslateTransition slide = new TranslateTransition(Duration.millis(260), detailsPane);
        slide.setToX(Math.max(400, page.getWidth()));
        slide.setInterpolator(Interpolator.EASE_IN);
        FadeTransition panelFade = new FadeTransition(Duration.millis(240), detailsPane);
        panelFade.setToValue(0);
        panelFade.setInterpolator(Interpolator.EASE_IN);
        FadeTransition scrimFade = new FadeTransition(Duration.millis(240), detailsOverlay);
        scrimFade.setToValue(0);
        scrimFade.setInterpolator(Interpolator.EASE_IN);
        detailsTransition = new ParallelTransition(slide, panelFade, scrimFade);
        detailsTransition.setOnFinished(event -> {
            detailsPane.getChildren().clear();
            detailsPane.setTranslateX(0);
            detailsPane.setVisible(false);
            detailsPane.setManaged(false);
            detailsOverlay.setVisible(false);
            detailsOverlay.setManaged(false);
            detailsClosing = false;
        });
        detailsTransition.play();
    }

    private VBox dependencyNames(DependencyResolver.Resolution resolution, String rootProjectId) {
        VBox list = new VBox(4);
        List<DependencyResolver.ResolvedMod> dependencies = resolution == null ? List.of()
                : resolution.required.stream().filter(item -> item.project != null
                && !java.util.Objects.equals(rootProjectId, item.project.id())).toList();
        if (dependencies.isEmpty()) {
            list.getChildren().add(muted(LanguageStrings.get("mods.dependencies.none")));
            return list;
        }
        for (DependencyResolver.ResolvedMod item : dependencies) {
            String title = item.project.title == null ? item.project.slug : item.project.title;
            list.getChildren().add(muted("• " + title));
        }
        return list;
    }

    private DependencyResolver.Resolution previewDependencies(String projectId, Version version) {
        try { return resolver.resolve(projectId, version.id, gameVersion, loader); }
        catch (Exception error) {
            md.dankert.dankertcraft.utils.LogService.warn("[ModsPage] Не удалось показать зависимости для " + projectId, error);
            return new DependencyResolver.Resolution();
        }
    }

    private FlowPane createGalleryGrid(Project full) {
        gallery = full.gallery == null ? List.of() : full.gallery;
        galleryIndex = 0;
        FlowPane grid = new FlowPane(10, 10);
        grid.getStyleClass().add("mods-gallery-grid");
        for (int index = 0; index < gallery.size(); index++) {
            final int selectedIndex = index;
            ModrinthClient.GalleryImage image = gallery.get(index);
            ImageView thumbnail = new ImageView();
            thumbnail.setFitWidth(190);
            thumbnail.setFitHeight(120);
            thumbnail.setPreserveRatio(true);
            thumbnail.setSmooth(true);
            thumbnail.setClip(roundedClip(190, 120));
            loadIcon(image.url, thumbnail, 380, 240);
            StackPane tile = new StackPane(thumbnail);
            tile.getStyleClass().add("mods-gallery-tile");
            tile.setOnMouseClicked(event -> {
                galleryIndex = selectedIndex;
                showFullscreenGallery();
            });
            grid.getChildren().add(tile);
        }
        if (gallery.isEmpty()) grid.getChildren().add(muted(LanguageStrings.get("mods.gallery.none")));
        return grid;
    }

    private VBox createProjectLinks(Project full) {
        VBox links = new VBox(4);
        addExternalLink(links, "Modrinth", "https://modrinth.com/mod/" + (full.slug == null ? full.id : full.slug));
        addExternalLink(links, LanguageStrings.get("mods.link.website"), full.website_url);
        addExternalLink(links, LanguageStrings.get("mods.link.sources"), full.source_url);
        addExternalLink(links, "Issues", full.issues_url);
        addExternalLink(links, "Wiki", full.wiki_url);
        addExternalLink(links, "Discord", full.discord_url);
        return links;
    }

    private void addExternalLink(VBox host, String label, String url) {
        if (url == null || url.isBlank()) return;
        Hyperlink link = new Hyperlink(label);
        link.getStyleClass().add("mods-external-link");
        link.setOnAction(event -> openExternal(url));
        host.getChildren().add(link);
    }

    private void showFullscreenGallery() {
        if (gallery.isEmpty()) return;
        ImageView fullImage = new ImageView();
        fullImage.setPreserveRatio(true);
        fullImage.setSmooth(true);
        fullImage.setFitWidth(0);
        fullImage.setFitHeight(0);
        String source = gallery.get(galleryIndex).raw_url == null || gallery.get(galleryIndex).raw_url.isBlank()
                ? gallery.get(galleryIndex).url : gallery.get(galleryIndex).raw_url;
        loadIcon(resolveUrl(source, projectBaseUrl(selectedProjectDetails)), fullImage, 0, 0, image -> {
            double maximumWidth = Math.max(640, page.getWidth() * 0.85);
            double maximumHeight = Math.max(360, page.getHeight() * 0.8);
            double factor = Math.min(1d, Math.min(maximumWidth / image.getWidth(), maximumHeight / image.getHeight()));
            if (factor < 1d) {
                fullImage.setFitWidth(image.getWidth() * factor);
                fullImage.setFitHeight(image.getHeight() * factor);
            }
        }, () -> { });
        Button close = new Button("×");
        close.setOnAction(event -> page.getChildren().removeIf(node -> node.getStyleClass().contains("mods-gallery-fullscreen")));
        StackPane overlay = new StackPane(fullImage, close);
        overlay.getStyleClass().add("mods-gallery-fullscreen");
        StackPane.setAlignment(close, Pos.TOP_RIGHT);
        page.getChildren().add(overlay);
    }

    private ListCell<Version> versionCell() {
        return new ListCell<>() {
            @Override protected void updateItem(Version version, boolean empty) {
                super.updateItem(version, empty);
                setText(empty || version == null ? null : version.version_number + " · " + version.version_type
                        + " · " + (version.date_published == null ? "—" : version.date_published.substring(0, Math.min(10, version.date_published.length()))));
            }
        };
    }

    private VBox renderMarkdown(String markdown, String baseUrl) {
        try {
            return new MarkdownRenderer(this::imageNode, this::openExternal).render(markdown, baseUrl);
        } catch (RuntimeException error) {
            md.dankert.dankertcraft.utils.LogService.warn("[ModsPage] Не удалось отобразить описание проекта Modrinth: "
                    + error.getClass().getName() + ": " + String.valueOf(error.getMessage()).replaceAll("[\\r\\n]+", " "));
            VBox fallback = new VBox(8);
            Label message = new Label("Не удалось отобразить описание");
            Button open = new Button("Открыть на Modrinth");
            open.setOnAction(event -> openExternal(baseUrl));
            fallback.getChildren().addAll(message, open);
            return fallback;
        }
    }

    private javafx.scene.Node imageNode(String source, String alt, int requestedWidth, int requestedHeight, String linkTarget) {
        String url = source;
        if (isSvgUrl(url)) {
            Label badge = new Label(alt == null || alt.isBlank() ? LanguageStrings.get("mods.image.badge") : alt);
            badge.getStyleClass().add("mods-markdown-badge");
            return badge;
        }
        ImageView image = new ImageView();
        image.setPreserveRatio(true);
        image.setSmooth(true);
        image.getStyleClass().add("mods-markdown-image");
        StackPane container = new StackPane(image);
        int maxWidth = (int) Math.max(240, Math.min(1100, detailsPane == null ? 760 : detailsPane.getWidth() - 48));
        Future<?> load = ImageLoader.getInstance().load(url, 0, 0, image, loaded -> {
            if (requestedWidth > 0 || requestedHeight > 0) {
                image.setFitWidth(requestedWidth > 0 ? Math.min(requestedWidth, loaded.getWidth()) : 0);
                image.setFitHeight(requestedHeight > 0 ? Math.min(requestedHeight, loaded.getHeight()) : 0);
            } else if (loaded.getWidth() > maxWidth) image.setFitWidth(maxWidth);
        }, () -> {
            container.getChildren().clear();
            Label badge = new Label(alt == null || alt.isBlank() ? LanguageStrings.get("mods.image.badge") : alt);
            badge.getStyleClass().add("mods-markdown-badge");
            container.getChildren().add(badge);
        });
        if (load != null) activeImageLoads.add(load);
        return container;
    }

    private static String resolveUrl(String url, String baseUrl) {
        if (url == null || url.isBlank()) return "";
        try { return URI.create(baseUrl == null ? "https://modrinth.com/" : baseUrl).resolve(url.replace(" ", "%20")).toString(); }
        catch (IllegalArgumentException ignored) { return url; }
    }

    private static boolean isSvgUrl(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase();
        return lower.contains("img.shields.io/") || lower.contains("badgen.net/") || lower.matches(".*\\.svg(?:[?#].*)?$");
    }

    private static String projectBaseUrl(Project project) {
        String slug = project.slug == null ? project.id() : project.slug;
        return "https://modrinth.com/mod/" + (slug == null ? "" : slug);
    }

    private void openExternal(String address) {
        if (address == null || address.isBlank()) return;
        long now = System.currentTimeMillis();
        Long previous = recentExternalLinks.put(address, now);
        recentExternalLinks.entrySet().removeIf(entry -> now - entry.getValue() > 5_000);
        if (previous != null && now - previous < 500) {
            md.dankert.dankertcraft.utils.LogService.info("[ModsPage] Повторное открытие внешней ссылки пропущено: " + address);
            return;
        }
        ExternalLink.open(launcher.getHostServices(), address, () -> showMessage(LanguageStrings.get("link.copied"), false));
    }

    private void resolveAndConfirm(String projectId, String versionId) {
        if (gameVersion.isBlank()) { showMessage(LanguageStrings.get("mods.error.version"), false); return; }
        showMessage(LanguageStrings.get("mods.resolving"), false);
        io.submit(() -> {
            try {
                DependencyResolver.Resolution resolution = resolver.resolve(projectId, versionId, gameVersion, loader);
                Platform.runLater(() -> showInstallConfirmation(resolution, null));
            } catch (Exception error) {
                Platform.runLater(() -> showMessage(LanguageStrings.get("mods.resolve.error") + ": " + safeMessage(error), true));
            }
        });
    }

    private void showInstallConfirmation(DependencyResolver.Resolution resolution, File directJar) {
        List<DependencyResolver.ResolvedMod> selected = new ArrayList<>(resolution.required);
        List<CheckBox> optionalBoxes = new ArrayList<>();
        List<DependencyResolver.ResolvedMod> optionals = resolution.optional;
        long[] totalBytes = {selected.stream().mapToLong(item -> item.file.size).sum() + (directJar == null ? 0 : directJar.length())};
        overlayCard.getChildren().clear();
        Label header = new Label(LanguageStrings.get("mods.confirm.install"));
        header.getStyleClass().add("mods-detail-title");
        VBox entries = new VBox(4);
        for (DependencyResolver.ResolvedMod item : selected) {
            entries.getChildren().add(muted("• " + (item.project.title == null ? item.project.slug : item.project.title)
                    + (item.dependency ? " · " + LanguageStrings.get("mods.dependency") : "")));
        }
        if (directJar != null) entries.getChildren().add(muted("• " + directJar.getName()));
        Label size = muted(String.format(LanguageStrings.get("mods.total.size"), humanBytes(totalBytes[0])));
        for (DependencyResolver.ResolvedMod item : optionals) {
            List<DependencyResolver.ResolvedMod> optionalAdded = new ArrayList<>();
            CheckBox optional = new CheckBox(LanguageStrings.get("mods.optional") + ": " + item.project.title);
            optional.getStyleClass().add("mods-compatible-toggle");
            optional.setOnAction(event -> {
                if (optional.isSelected()) {
                    List<DependencyResolver.ResolvedMod> branch = new ArrayList<>();
                    branch.add(item);
                    branch.addAll(item.requiredDependencies);
                    for (DependencyResolver.ResolvedMod candidate : branch) {
                        boolean exists = selected.stream().anyMatch(value -> java.util.Objects.equals(value.project.id(), candidate.project.id()));
                        if (!exists) {
                            selected.add(candidate);
                            optionalAdded.add(candidate);
                            totalBytes[0] += candidate.file.size;
                        }
                    }
                } else {
                    selected.removeAll(optionalAdded);
                    for (DependencyResolver.ResolvedMod removed : optionalAdded) totalBytes[0] -= removed.file.size;
                    optionalAdded.clear();
                }
                size.setText(String.format(LanguageStrings.get("mods.total.size"), humanBytes(totalBytes[0])));
            });
            optionalBoxes.add(optional);
            entries.getChildren().add(optional);
        }
        if (!resolution.incompatible.isEmpty()) entries.getChildren().add(muted(
                LanguageStrings.get("mods.incompatible.warning") + " " + String.join(", ", resolution.incompatible)));
        Button install = new Button(LanguageStrings.get("mods.install"));
        install.getStyleClass().add("button-primary");
        Button cancel = new Button(LanguageStrings.get("mods.cancel"));
        HBox buttons = new HBox(8, install, cancel);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        install.setOnAction(event -> {
            hideOverlay();
            startInstall(new ArrayList<>(selected), directJar);
        });
        cancel.setOnAction(event -> hideOverlay());
        overlayCard.getChildren().addAll(header, entries, size, buttons);
        showOverlay();
    }

    private void startInstall(List<DependencyResolver.ResolvedMod> mods, File directJar) {
        File selectedReplacement = replacingFile;
        replacingFile = null;
        long total = mods.stream().mapToLong(item -> item.file.size).sum() + (directJar == null ? 0 : directJar.length());
        InstallContext context = new InstallContext(null);
        context.setExpectedBytes(total);
        DownloadTask task = new DownloadTask("dummy_url", new File(modsDir, "unused")) {
            @Override protected Void call() throws Exception {
                Files.createDirectories(modsDir.toPath());
                if (directJar != null) {
                    File dest = uniqueDestination(directJar.getName());
                    Files.copy(directJar.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    LocalMod local = new LocalMod(dest);
                    parseModMetadata(dest, false, local);
                        String manualId = local.modId == null ? "unknown-" + dest.getName() : local.modId;
                        resolver.registerManual(dest.getName(), manualId, local.version,
                            NetworkService.calculateHash(dest, "SHA-1"), NetworkService.calculateHash(dest, "SHA-512"));
                    if (directJar.getAbsolutePath().contains("dankert-mod-")) Files.deleteIfExists(directJar.toPath());
                }
                int completed = 0;
                for (DependencyResolver.ResolvedMod mod : mods) {
                    if (mod.file.size > 200L * 1024 * 1024) throw new IOException(LanguageStrings.get("mods.jar.too.large"));
                    String filename = safeFilename(mod.file.filename);
                        File destination = selectedReplacement != null && mods.size() == 1
                            ? selectedReplacement : uniqueDestination(filename);
                    context.publishProgress(String.format(LanguageStrings.get("mods.downloading"), mod.project.title), completed, mods.size());
                    String sha1 = hash(mod.file, "sha1");
                    String sha512 = hash(mod.file, "sha512");
                    if (sha1 != null) NetworkService.downloadFile(mod.file.url, destination.getAbsolutePath(), sha1, "SHA-1", null, context);
                    else if (sha512 != null) NetworkService.downloadFile(mod.file.url, destination.getAbsolutePath(), sha512, "SHA-512", null, context);
                    else NetworkService.downloadFile(mod.file.url, destination.getAbsolutePath(), null, "SHA-1", null, context);
                    resolver.addInstalled(mod, destination.getName(), mod.dependency);
                    completed++;
                    context.publishProgress(LanguageStrings.get("mods.installing"), completed, mods.size());
                }
                loadInstalledMods();
                return null;
            }
        };
        task.setInstallContext(context);
        launcher.getDownloadStatusBar().start(LanguageStrings.get("mods.installing"), task,
            () -> { replacingFile = selectedReplacement; startInstall(mods, directJar); },
            () -> launcher.getDownloadStatusBar().hideBar());
        Thread worker = new Thread(task, "ModInstaller-" + instanceName);
        worker.setDaemon(true);
        worker.start();
    }

    private void loadInstalledMods() {
        io.submit(() -> {
            List<LocalMod> loaded = new ArrayList<>();
            try { resolver.syncInstalledFiles(); } catch (IOException ignored) { }
            File[] files = modsDir.listFiles((dir, name) -> name.toLowerCase().endsWith(".jar") || name.toLowerCase().endsWith(".jar.disabled"));
            if (files != null) for (File file : files) {
                LocalMod mod = new LocalMod(file);
                parseModMetadata(file, false, mod);
                mod.metadata = resolver.getInstalledByFilename(file.getName());
                if (mod.metadata == null) {
                    String manualId = mod.modId == null ? "unknown-" + file.getName() : mod.modId;
                    try {
                        resolver.registerManual(file.getName(), manualId, mod.version,
                                NetworkService.calculateHash(file, "SHA-1"), NetworkService.calculateHash(file, "SHA-512"));
                        mod.metadata = resolver.getInstalledByFilename(file.getName());
                    } catch (IOException ignored) { }
                }
                loaded.add(mod);
            }
            Platform.runLater(() -> { localMods.clear(); localMods.addAll(loaded); renderInstalled(); });
        });
    }

    private void renderInstalled() {
        if (!Platform.isFxApplicationThread()) { Platform.runLater(this::renderInstalled); return; }
        String query = localSearch.getText() == null ? "" : localSearch.getText().toLowerCase();
        List<LocalMod> filtered = localMods.stream().filter(mod -> mod.file.getName().toLowerCase().contains(query)
                || (mod.name != null && mod.name.toLowerCase().contains(query))).collect(java.util.stream.Collectors.toList());
        if (LanguageStrings.get("mods.sort.date").equals(sortBox.getValue())) filtered.sort(Comparator.comparingLong((LocalMod mod) -> mod.file.lastModified()).reversed());
        else filtered.sort(Comparator.comparing(mod -> mod.name == null ? mod.file.getName() : mod.name, String.CASE_INSENSITIVE_ORDER));
        installedList.getChildren().clear();
        int disabled = 0;
        for (LocalMod mod : filtered) {
            if (!mod.enabled) disabled++;
            installedList.getChildren().add(createLocalCard(mod));
        }
        counterLabel.setText(String.format(LanguageStrings.get("mods.counter"), localMods.size(), disabled,
            localMods.stream().filter(mod -> mod.updateAvailable).count()));
    }

    private HBox createLocalCard(LocalMod mod) {
        HBox card = new HBox(10);
        card.setAlignment(Pos.CENTER_LEFT);
        card.setPadding(new Insets(8));
        card.getStyleClass().add("mods-local-card");
        ImageView icon = new ImageView();
        icon.setFitWidth(40); icon.setFitHeight(40); icon.setPreserveRatio(true);
        StackPane iconHolder = iconHolder(40, icon);
        Image embedded = mod.iconPath == null ? null : ImageLoader.getInstance().loadEmbedded(mod.file, mod.iconPath);
        if (embedded != null) {
            icon.setImage(embedded);
        } else if (mod.metadata != null && mod.metadata.project_id != null) {
            io.submit(() -> {
                try {
                    Project project = client.project(mod.metadata.project_id);
                    if (project.icon_url != null) Platform.runLater(() -> loadIcon(project.icon_url, icon, 40, 40));
                    else Platform.runLater(() -> showImageFallback(icon, mod.name));
                } catch (Exception ignored) {
                    Platform.runLater(() -> showImageFallback(icon, mod.name));
                }
            });
        } else {
            showImageFallback(icon, mod.name);
        }
        VBox labels = new VBox(3);
        Label name = new Label(mod.name == null ? mod.file.getName() : mod.name);
        name.getStyleClass().add("mods-card-title");
        boolean modrinthSource = mod.metadata != null && mod.metadata.project_id != null
            && !mod.metadata.project_id.startsWith("local:");
        String source = LanguageStrings.get(modrinthSource ? "mods.source.modrinth" : "mods.source.local");
        Label detail = muted(joinNonEmpty(mod.version, mod.author, source,
            mod.metadata != null && mod.metadata.installedAsDependency ? LanguageStrings.get("mods.dependency") : ""));
        labels.getChildren().addAll(name, detail);
        Region spacer = new Region(); HBox.setHgrow(spacer, Priority.ALWAYS);
        Button toggle = new Button(mod.enabled ? LanguageStrings.get("mods.disable") : LanguageStrings.get("mods.enable"));
        toggle.setOnAction(event -> toggleMod(mod));
        Button update = new Button(LanguageStrings.get("mods.update"));
        update.setVisible(mod.updateAvailable);
        update.setManaged(update.isVisible());
        update.setOnAction(event -> updateMod(mod));
        Button pageButton = new Button(LanguageStrings.get("mods.project.page"));
        pageButton.getStyleClass().add("button-secondary");
        pageButton.setDisable(!modrinthSource);
        pageButton.setVisible(modrinthSource);
        pageButton.setManaged(modrinthSource);
        pageButton.setOnAction(event -> openInstalledProject(mod));
        Button delete = new Button();
        delete.setAccessibleText(LanguageStrings.get("mods.delete.card"));
        delete.setTooltip(new Tooltip(LanguageStrings.get("mods.delete.card")));
        delete.setGraphic(IconProvider.getIcon(IconProvider.DELETE, 16));
        delete.getStyleClass().add("mods-delete-button");
        delete.setOnAction(event -> removeLocalMod(mod));
        card.getChildren().addAll(iconHolder, labels, spacer, update, pageButton, toggle, delete);
        return card;
    }

    private void openInstalledProject(LocalMod mod) {
        if (mod == null || mod.metadata == null || mod.metadata.project_id == null
                || mod.metadata.project_id.startsWith("local:")) return;
        io.submit(() -> {
            try {
                Project project = client.project(mod.metadata.project_id);
                String author = client.projectAuthor(project);
                SearchHit hit = new SearchHit();
                hit.project_id = project.id();
                hit.slug = project.slug;
                hit.title = project.title;
                hit.description = project.description;
                hit.author = author == null ? project.author : author;
                hit.icon_url = project.icon_url;
                hit.downloads = project.downloads;
                hit.follows = project.follows > 0 ? project.follows : project.followers;
                hit.date_modified = project.updated == null ? project.date_modified : project.updated;
                hit.categories = project.categories;
                hit.display_categories = project.display_categories;
                Platform.runLater(() -> {
                    installedMode = true;
                    showProjectDetails(hit);
                });
            } catch (Exception error) {
                Platform.runLater(() -> showMessage(LanguageStrings.get("mods.details.error"), true));
            }
        });
    }

    private void toggleMod(LocalMod mod) {
        File target = mod.enabled ? new File(mod.file.getParentFile(), mod.file.getName() + ".disabled")
                : new File(mod.file.getParentFile(), mod.file.getName().substring(0, mod.file.getName().length() - ".disabled".length()));
        try {
            Files.move(mod.file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            if (mod.metadata != null) resolver.renameInstalled(mod.metadata.project_id, target.getName());
            loadInstalledMods();
        }
        catch (IOException error) { showMessage(safeMessage(error), true); }
    }

    private void removeLocalMod(LocalMod mod) {
        String modName = mod.name == null ? mod.file.getName() : mod.name;
        int dependentCount = mod.metadata == null || mod.metadata.requiredBy == null
                ? 0 : mod.metadata.requiredBy.size();
        String confirmation = String.format(LanguageStrings.get("mods.delete.card.confirm"), modName, dependentCount);
        showChoice(confirmation, LanguageStrings.get("mods.delete.card"), () -> {
            try {
                List<DependencyResolver.InstalledMod> orphaned = new ArrayList<>();
                if (mod.metadata != null) {
                    String ownerId = mod.metadata.mod_id == null ? mod.metadata.project_id : mod.metadata.mod_id;
                    orphaned.addAll(resolver.removeRequirement(ownerId));
                }
                Files.deleteIfExists(mod.file.toPath());
                if (mod.metadata != null) resolver.removeInstalled(mod.metadata.project_id);
                if (orphaned.isEmpty()) {
                    loadInstalledMods();
                    return;
                }
                showChoice(String.format(LanguageStrings.get("mods.orphaned.dependencies"), orphaned.size()),
                        LanguageStrings.get("mods.remove.dependencies"), () -> deleteOrphanedDependencies(orphaned),
                        this::loadInstalledMods);
            } catch (IOException error) {
                showMessage(safeMessage(error), true);
            }
        }, () -> { });
    }

    private void deleteOrphanedDependencies(List<DependencyResolver.InstalledMod> orphaned) {
        List<DependencyResolver.InstalledMod> removalQueue = new ArrayList<>(orphaned);
        Set<String> visited = new HashSet<>();
        for (int index = 0; index < removalQueue.size(); index++) {
            DependencyResolver.InstalledMod item = removalQueue.get(index);
            if (item == null || !visited.add(item.project_id)) continue;
            String ownerId = item.mod_id == null ? item.project_id : item.mod_id;
            removalQueue.addAll(resolver.removeRequirement(ownerId));
        }
        for (DependencyResolver.InstalledMod item : removalQueue) {
            if (item == null || !visited.contains(item.project_id)) continue;
            try {
                Files.deleteIfExists(new File(modsDir, item.filename).toPath());
                resolver.removeInstalled(item.project_id);
            } catch (IOException error) {
                md.dankert.dankertcraft.utils.LogService.warn("[ModsPage] Не удалось удалить осиротевшую зависимость " + item.filename, error);
            }
        }
        loadInstalledMods();
    }

    private void checkUpdates() {
        io.submit(() -> {
            for (LocalMod mod : localMods) {
                if (!mod.file.getName().endsWith(".jar")) continue;
                try {
                    String sha1 = NetworkService.calculateSHA1(mod.file);
                    Version updated = client.updateVersion(sha1, "sha1", gameVersion, loader);
                    if (updated != null && (mod.metadata == null || !updated.id.equals(mod.metadata.version_id))) {
                        mod.updateAvailable = true;
                        mod.updateVersion = updated;
                    }
                } catch (Exception ignored) { }
            }
            Platform.runLater(this::renderInstalled);
        });
    }

    private void updateMod(LocalMod mod) {
        if (mod.updateVersion != null) installVersion(mod.updateVersion, mod.file);
    }

    private void installVersion(Version version) { installVersion(version, null); }

    private void installVersion(Version version, File replace) {
        io.submit(() -> {
            try {
                DependencyResolver.ResolvedMod resolved = new DependencyResolver.ResolvedMod();
                resolved.project = client.project(version.project_id);
                resolved.version = version;
                resolved.file = version.files.stream().filter(file -> file.primary).findFirst().orElse(version.files.get(0));
                if (replace != null) {
                    LocalMod current = localMods.stream().filter(mod -> mod.file.equals(replace)).findFirst().orElse(null);
                    if (current != null && current.metadata != null) {
                        resolved.dependency = current.metadata.installedAsDependency;
                        if (current.metadata.requiredBy != null) resolved.requiredBy.addAll(current.metadata.requiredBy);
                    }
                }
                Platform.runLater(() -> {
                    replacingFile = replace;
                    DependencyResolver.Resolution resolution = new DependencyResolver.Resolution();
                    resolution.required.add(resolved);
                    showInstallConfirmation(resolution, null);
                });
            } catch (Exception error) { Platform.runLater(() -> showMessage(safeMessage(error), true)); }
        });
    }

    private void checkMissingDependencies() {
        showMessage(LanguageStrings.get("mods.scanning.dependencies"), false);
        io.submit(() -> {
            Set<String> installedIds = new HashSet<>();
            for (LocalMod mod : localMods) if (mod.enabled && mod.modId != null) installedIds.add(mod.modId);
            List<String> missingIds = new ArrayList<>();
            for (LocalMod mod : localMods) {
                if (!mod.enabled || !mod.file.getName().endsWith(".jar")) continue;
                JsonObject json = fabricMetadata(mod.file);
                if (json == null || !json.has("depends")) continue;
                JsonObject depends = json.getAsJsonObject("depends");
                for (String id : depends.keySet()) {
                    if (Set.of("minecraft", "java", "fabricloader").contains(id.toLowerCase()) || installedIds.contains(id)) continue;
                    if (!missingIds.contains(id)) missingIds.add(id);
                }
            }
            DependencyResolver.Resolution combined = new DependencyResolver.Resolution();
            for (String modId : missingIds) {
                try {
                    String projectId = resolver.findProjectForModId(modId);
                    if (projectId != null) combined.required.addAll(resolver.resolve(projectId, null, gameVersion, loader).required);
                } catch (Exception ignored) { }
            }
            Platform.runLater(() -> {
                if (combined.required.isEmpty()) showMessage(missingIds.isEmpty() ? LanguageStrings.get("mods.dependencies.ok") : LanguageStrings.get("mods.dependencies.not.found"), false);
                else showInstallConfirmation(combined, null);
            });
        });
    }

    private void chooseJar() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(LanguageStrings.get("mods.add.file"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Mod JAR", "*.jar"));
        File file = chooser.showOpenDialog(launcher.getMainWindow());
        if (file != null) inspectDirectJar(file);
    }

    private void inspectDirectJar(File file) {
        if (file.length() > 200L * 1024 * 1024) { showMessage(LanguageStrings.get("mods.jar.too.large"), true); return; }
        io.submit(() -> {
            JsonObject fabric = fabricMetadata(file);
            if (fabric == null) { Platform.runLater(() -> showMessage(LanguageStrings.get("mods.jar.invalid"), true)); return; }
            DependencyResolver.Resolution resolution = resolveFabricMetadataDependencies(fabric);
            String modId = fabric.has("id") ? fabric.get("id").getAsString() : file.getName();
            String message = String.format(LanguageStrings.get("mods.jar.confirm"), fabric.has("name") ? fabric.get("name").getAsString() : modId,
                    fabric.has("version") ? fabric.get("version").getAsString() : "—");
            Platform.runLater(() -> {
                showInstallConfirmation(resolution, file);
                overlayCard.getChildren().add(1, muted(message));
            });
        });
    }

    private DependencyResolver.Resolution resolveFabricMetadataDependencies(JsonObject fabric) {
        DependencyResolver.Resolution result = new DependencyResolver.Resolution();
        if (!fabric.has("depends") || !fabric.get("depends").isJsonObject() || loader.isBlank()) return result;
        for (String modId : fabric.getAsJsonObject("depends").keySet()) {
            if (Set.of("minecraft", "java", "fabricloader").contains(modId.toLowerCase())) continue;
            if (localMods.stream().anyMatch(mod -> mod.enabled && modId.equals(mod.modId))) continue;
            try {
                String projectId = resolver.findProjectForModId(modId);
                if (projectId == null) continue;
                DependencyResolver.Resolution dependency = resolver.resolve(projectId, null, gameVersion, loader);
                for (DependencyResolver.ResolvedMod item : dependency.required) {
                    item.requiredBy.add(modId);
                    result.required.add(item);
                }
                result.incompatible.addAll(dependency.incompatible);
            } catch (Exception ignored) { }
        }
        return result;
    }

    private VBox createCatalogLinkPanel() {
        catalogLinkContainer = new VBox(8);
        catalogLinkContainer.getStyleClass().add("mods-link-panel");
        linkInput.setPromptText(LanguageStrings.get("mods.link.prompt.catalog"));
        Button add = new Button(LanguageStrings.get("mods.add.link"));
        add.getStyleClass().add("button-secondary");
        add.setOnAction(event -> { linkDebounce.stop(); previewLink(linkInput.getText()); });
        linkInput.setOnAction(event -> { linkDebounce.stop(); previewLink(linkInput.getText()); });
        linkInput.textProperty().addListener((obs, old, value) -> {
            linkDebounce.setOnFinished(event -> previewLink(value));
            linkDebounce.playFromStart();
        });
        HBox row = new HBox(8, linkInput, add);
        HBox.setHgrow(linkInput, Priority.ALWAYS);
        catalogLinkContainer.getChildren().add(row);
        return catalogLinkContainer;
    }

    private void previewLink(String rawValue) {
        String value = rawValue == null ? "" : rawValue.trim();
        long generation = linkGeneration.incrementAndGet();
        if (catalogLinkContainer == null) return;
        if (linkPreview != null) catalogLinkContainer.getChildren().remove(linkPreview);
        linkPreview = null;
        if (value.isBlank()) return;
        File localJar = new File(value);
        if (localJar.isFile() && localJar.getName().toLowerCase().endsWith(".jar")) {
            JsonObject metadata = fabricMetadata(localJar);
            if (metadata == null) { showLinkPreviewError(LanguageStrings.get("mods.jar.invalid")); return; }
            showLocalJarPreview(localJar, metadata);
            return;
        }
        if (value.toLowerCase().contains("curseforge.com")) {
            showLinkPreviewError(LanguageStrings.get("mods.curseforge.unsupported"));
            return;
        }
        if (value.startsWith("https://modrinth.com/mod/")) {
            try {
                String[] parts = URI.create(value).getPath().split("/");
                String slug = parts.length > 2 ? parts[2] : "";
                String versionId = parts.length > 4 && "version".equals(parts[3]) ? parts[4] : null;
                if (slug.isBlank()) throw new IllegalArgumentException("missing slug");
                io.submit(() -> {
                    try {
                        Project project = client.project(slug);
                        String id = project.id();
                        if (id == null) throw new IOException("Modrinth project response has no ID");
                        List<Version> versions = client.versions(id, gameVersion, loader);
                        Version selected = versions.stream().filter(version -> versionId != null && versionId.equals(version.id))
                                .findFirst().orElse(versions.isEmpty() ? null : versions.get(0));
                        Platform.runLater(() -> { if (generation == linkGeneration.get()) showModrinthPreview(project, selected); });
                    } catch (Exception error) {
                        Platform.runLater(() -> { if (generation == linkGeneration.get()) showLinkPreviewError(LanguageStrings.get("mods.catalog.error")); });
                    }
                });
                return;
            } catch (Exception ignored) { }
        }
        try {
            URL url = URI.create(value).toURL();
            if (!"https".equalsIgnoreCase(url.getProtocol()) || !url.getPath().toLowerCase().endsWith(".jar")) {
                throw new IllegalArgumentException("HTTPS JAR URL required");
            }
            io.submit(() -> {
                try {
                    HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                    connection.setRequestMethod("HEAD");
                    connection.setConnectTimeout(10000);
                    connection.setReadTimeout(15000);
                    connection.setRequestProperty("User-Agent", "DanKertCraft/1.0");
                    long size = connection.getContentLengthLong();
                    int status = connection.getResponseCode();
                    connection.disconnect();
                    if (status < 200 || status >= 400 || size > 200L * 1024 * 1024) throw new IOException("invalid JAR URL");
                    String name = new File(url.getPath()).getName();
                    Platform.runLater(() -> { if (generation == linkGeneration.get()) showRemoteJarPreview(url, name, size); });
                } catch (Exception error) {
                    Platform.runLater(() -> { if (generation == linkGeneration.get()) showLinkPreviewError(LanguageStrings.get("mods.link.invalid")); });
                }
            });
        } catch (Exception error) {
            showLinkPreviewError(LanguageStrings.get("mods.link.invalid"));
        }
    }

    private void showModrinthPreview(Project project, Version version) {
        VBox preview = createPreviewCard(project.icon_url, project.title, project.author,
                version == null ? LanguageStrings.get("mods.compatibility.unknown") : version.version_number + " · " + version.version_type
                        + " · " + (version.files == null || version.files.isEmpty() ? "—" : humanBytes(version.files.get(0).size))
                        + " · " + LanguageStrings.get("mods.compatible"));
        Button install = new Button(LanguageStrings.get("mods.install"));
        install.getStyleClass().add("button-primary");
        install.setDisable(version == null || version.files == null || version.files.isEmpty());
        String id = project.id();
        install.setOnAction(event -> resolveAndConfirm(id, version == null ? null : version.id));
        preview.getChildren().add(install);
        attachLinkPreview(preview);
    }

    private void showRemoteJarPreview(URL url, String name, long size) {
        VBox preview = createPreviewCard(null, name, LanguageStrings.get("mods.direct.jar"),
            (size < 0 ? "—" : humanBytes(size)) + " · " + LanguageStrings.get("mods.version.after.download")
                + " · " + LanguageStrings.get("mods.compatibility.on.install"));
        Button install = new Button(LanguageStrings.get("mods.install"));
        install.getStyleClass().add("button-primary");
        install.setOnAction(event -> startDirectUrlDownload(url));
        preview.getChildren().add(install);
        attachLinkPreview(preview);
    }

    private void showLocalJarPreview(File file, JsonObject metadata) {
        String title = metadata.has("name") ? metadata.get("name").getAsString() : file.getName();
        String version = metadata.has("version") ? metadata.get("version").getAsString() : "—";
        VBox preview = createPreviewCard(null, title, version, humanBytes(file.length()) + " · Fabric JAR");
        Button install = new Button(LanguageStrings.get("mods.install"));
        install.getStyleClass().add("button-primary");
        install.setOnAction(event -> inspectDirectJar(file));
        preview.getChildren().add(install);
        attachLinkPreview(preview);
    }

    private VBox createPreviewCard(String iconUrl, String title, String subtitle, String details) {
        VBox preview = new VBox(8);
        preview.getStyleClass().add("mods-link-preview");
        ImageView icon = new ImageView();
        icon.setFitWidth(48);
        icon.setFitHeight(48);
        icon.setPreserveRatio(true);
        if (iconUrl != null) loadIcon(iconUrl, icon);
        StackPane iconBox = iconHolder(48, icon);
        VBox labels = new VBox(3, new Label(title == null ? "Mod" : title), muted(subtitle), muted(details));
        labels.getStyleClass().add("mods-preview-labels");
        HBox summary = new HBox(10, iconBox, labels);
        summary.setAlignment(Pos.CENTER_LEFT);
        preview.getChildren().add(summary);
        return preview;
    }

    private void attachLinkPreview(VBox preview) {
        if (linkPreview != null) catalogLinkContainer.getChildren().remove(linkPreview);
        linkPreview = preview;
        catalogLinkContainer.getChildren().add(preview);
    }

    private void showLinkPreviewError(String message) {
        if (catalogLinkContainer == null) return;
        VBox preview = new VBox(4);
        preview.getStyleClass().add("mods-link-preview");
        Label label = new Label(message);
        label.getStyleClass().add("mods-error");
        preview.getChildren().add(label);
        attachLinkPreview(preview);
    }

    private void startDirectUrlDownload(URL url) {
        io.submit(() -> {
            File temp = null;
            try {
                HttpURLConnection head = (HttpURLConnection) url.openConnection();
                head.setRequestMethod("HEAD");
                head.setConnectTimeout(10000);
                head.setReadTimeout(15000);
                head.setRequestProperty("User-Agent", "DanKertCraft/1.0");
                long length = head.getContentLengthLong();
                String contentType = head.getContentType();
                int status = head.getResponseCode();
                head.disconnect();
                if (status < 200 || status >= 400) throw new IOException("HTTP " + status);
                if (length > 200L * 1024 * 1024) throw new IOException(LanguageStrings.get("mods.jar.too.large"));
                if (contentType != null && !contentType.contains("java-archive") && !contentType.contains("octet-stream")
                        && !contentType.contains("application/zip")) throw new IOException(LanguageStrings.get("mods.link.invalid"));
                temp = File.createTempFile("dankert-mod-", ".jar");
                File downloaded = temp;
                InstallContext context = new InstallContext(null);
                context.setExpectedBytes(Math.max(0, length));
                DownloadTask task = new DownloadTask("dummy_url", downloaded) {
                    @Override protected Void call() throws Exception {
                        context.publishProgress(LanguageStrings.get("mods.downloading"), 0, 1);
                        NetworkService.downloadFile(url.toString(), downloaded.getAbsolutePath(), null, "SHA-1",
                            (done, total) -> { if (total > 0) context.setExpectedBytes(total); }, context,
                            200L * 1024 * 1024);
                        if (downloaded.length() > 200L * 1024 * 1024) throw new IOException(LanguageStrings.get("mods.jar.too.large"));
                        NetworkService.calculateSHA1(downloaded); // Verify readability and record the local checksum.
                        context.publishProgress(LanguageStrings.get("mods.installing"), 1, 1);
                        return null;
                    }
                };
                task.setInstallContext(context);
                launcher.getDownloadStatusBar().start(LanguageStrings.get("mods.downloading"), task,
                    () -> startDirectUrlDownload(url), () -> launcher.getDownloadStatusBar().hideBar());
                task.addEventHandler(WorkerStateEvent.WORKER_STATE_SUCCEEDED, event -> inspectDirectJar(downloaded));
                task.addEventHandler(WorkerStateEvent.WORKER_STATE_FAILED, event -> downloaded.delete());
                task.addEventHandler(WorkerStateEvent.WORKER_STATE_CANCELLED, event -> downloaded.delete());
                new Thread(task, "DirectModDownload").start();
            } catch (Exception error) {
                if (temp != null) temp.delete();
                Platform.runLater(() -> showMessage(safeMessage(error), true));
            }
        });
    }

    private void showChoice(String message, String acceptText, Runnable accept, Runnable cancel) {
        overlayCard.getChildren().clear();
        Label text = new Label(message);
        text.setWrapText(true);
        text.getStyleClass().add("mods-dialog-text");
        Button yes = new Button(acceptText);
        yes.getStyleClass().add("button-primary");
        Button no = new Button(LanguageStrings.get("mods.cancel"));
        yes.setOnAction(event -> { hideOverlay(); accept.run(); });
        no.setOnAction(event -> { hideOverlay(); cancel.run(); });
        HBox actions = new HBox(8, yes, no);
        actions.setAlignment(Pos.CENTER_RIGHT);
        overlayCard.getChildren().addAll(text, actions);
        showOverlay();
    }

    private void showMessage(String message, boolean error) {
        overlayCard.getChildren().clear();
        Label text = new Label(message);
        text.setWrapText(true);
        text.getStyleClass().add(error ? "mods-error" : "mods-dialog-text");
        Button close = new Button(LanguageStrings.get("close"));
        close.setOnAction(event -> hideOverlay());
        overlayCard.getChildren().addAll(text, close);
        showOverlay();
    }

    private void showOverlay() {
        if (overlayHost != null) page.getChildren().remove(overlayHost);
        overlayHost = new VBox(overlayCard);
        overlayHost.setAlignment(Pos.CENTER);
        overlayHost.getStyleClass().add("mods-overlay-host");
        overlayCard.setMaxWidth(560);
        overlayCard.setPadding(new Insets(18));
        overlayCard.getStyleClass().add("mods-overlay-card");
        page.getChildren().add(overlayHost);
    }

    private void hideOverlay() { if (overlayHost != null) page.getChildren().remove(overlayHost); overlayHost = null; }

    private void openFolder() {
        io.submit(() -> {
            try { Files.createDirectories(modsDir.toPath()); if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(modsDir); }
            catch (Exception error) { Platform.runLater(() -> showMessage(safeMessage(error), true)); }
        });
    }

    private void loadIcon(String url, ImageView view) {
        loadIcon(url, view, 64, 64);
    }

    private void loadIcon(String url, ImageView view, int width, int height) {
        loadIcon(url, view, width, height, null, () -> showImageFallback(view, null));
    }

    private void loadIcon(String url, ImageView view, int width, int height,
                          java.util.function.Consumer<Image> onSuccess, Runnable onError) {
        if (url == null || url.isBlank()) {
            Platform.runLater(onError == null ? () -> showImageFallback(view, null) : onError);
            return;
        }
        Future<?> future = ImageLoader.getInstance().load(url, width, height, view, onSuccess,
                onError == null ? () -> showImageFallback(view, null) : onError);
        if (future != null) {
            activeImageLoads.add(future);
        }
    }

    private void showImageFallback(ImageView view, String letter) {
        if (view == null) return;
        view.setImage(null);
        if (letter != null) view.setUserData(letter);
        if (view.getParent() instanceof StackPane holder) {
            for (javafx.scene.Node node : holder.getChildren()) {
                if (node instanceof Label placeholder) {
                    String fallback = letter == null || letter.isBlank()
                            ? "◈" : letter.trim().substring(0, 1).toUpperCase();
                    placeholder.setText(fallback);
                    placeholder.getStyleClass().add("mods-image-fallback-letter");
                    break;
                }
            }
        }
    }

    private void loadEmbeddedIcon(LocalMod mod, ImageView view) {
        if (mod == null) return;
        io.submit(() -> {
            Image embedded = mod.iconPath == null ? null : ImageLoader.getInstance().loadEmbedded(mod.file, mod.iconPath);
            if (embedded != null) Platform.runLater(() -> view.setImage(embedded));
            else Platform.runLater(() -> showImageFallback(view, mod.name));
        });
    }

    private static JsonObject fabricMetadata(File jar) {
        try (ZipFile zip = new ZipFile(jar)) {
            ZipEntry entry = zip.getEntry("fabric.mod.json");
            if (entry == null) return null;
            try (var input = zip.getInputStream(entry)) { return JsonParser.parseReader(new java.io.InputStreamReader(input)).getAsJsonObject(); }
        } catch (Exception ignored) { return null; }
    }

    private void parseModMetadata(File file, boolean register, LocalMod result) {
        JsonObject json = fabricMetadata(file);
        if (json == null) return;
        result.modId = json.has("id") ? json.get("id").getAsString() : null;
        result.name = json.has("name") ? json.get("name").getAsString() : result.modId;
        result.version = json.has("version") ? json.get("version").getAsString() : null;
        result.author = json.has("authors") && json.get("authors").isJsonArray() && !json.getAsJsonArray("authors").isEmpty()
                ? json.getAsJsonArray("authors").get(0).isJsonObject() ? json.getAsJsonArray("authors").get(0).getAsJsonObject().get("name").getAsString()
                : json.getAsJsonArray("authors").get(0).getAsString() : null;
        result.iconPath = json.has("icon") && json.get("icon").isJsonPrimitive() ? json.get("icon").getAsString() : null;
    }

    private static Rectangle roundedClip(double width, double height) {
        Rectangle rectangle = new Rectangle(width, height);
        rectangle.setArcWidth(10); rectangle.setArcHeight(10);
        return rectangle;
    }

    private static StackPane iconHolder(double size, ImageView image) {
        Label placeholder = new Label("◈");
        placeholder.getStyleClass().add("mods-icon-placeholder");
        placeholder.setMinSize(size, size);
        placeholder.setPrefSize(size, size);
        placeholder.setMaxSize(size, size);
        StackPane holder = new StackPane(placeholder, image);
        holder.setMinSize(size, size);
        holder.setPrefSize(size, size);
        holder.setMaxSize(size, size);
        return holder;
    }

    private static Label muted(String text) {
        Label label = new Label(text == null ? "" : text);
        label.setWrapText(true);
        label.getStyleClass().add("mods-muted");
        return label;
    }

    private static String hash(ModFile file, String algorithm) {
        return file.hashes == null ? null : file.hashes.get(algorithm);
    }

    private File uniqueDestination(String name) throws IOException {
        String safe = safeFilename(name);
        File target = new File(modsDir, safe);
        if (!target.exists()) return target;
        String base = safe.toLowerCase().endsWith(".jar") ? safe.substring(0, safe.length() - 4) : safe;
        for (int i = 2; ; i++) {
            target = new File(modsDir, base + "-" + i + ".jar");
            if (!target.exists()) return target;
        }
    }

    private static String safeFilename(String name) {
        String safe = name == null ? "mod.jar" : new File(name).getName().replaceAll("[^A-Za-z0-9._ -]", "_");
        if (!safe.toLowerCase().endsWith(".jar")) safe += ".jar";
        return safe;
    }

    private static String humanBytes(long bytes) { return String.format("%.1f MB", bytes / 1_000_000.0); }
    private static String compact(long value) { return value >= 1_000_000 ? String.format("%.1fM", value / 1_000_000d) : value >= 1000 ? String.format("%.1fK", value / 1000d) : Long.toString(value); }
    private static String safeMessage(Throwable error) { return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage(); }
    private static String joinNonEmpty(String... values) { return java.util.Arrays.stream(values).filter(value -> value != null && !value.isBlank()).reduce((a, b) -> a + " · " + b).orElse(""); }

    private static String markdownToText(String markdown) {
        if (markdown == null) return "";
        return markdown.replaceAll("!\\[[^]]*]\\([^)]*\\)", "")
                .replaceAll("\\[([^]]+)]\\(([^)]+)\\)", "$1 ($2)")
                .replaceAll("(?m)^#{1,6}\\s*", "")
                .replaceAll("[*_`~]", "").replace("\r", "").trim();
    }
}
