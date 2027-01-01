package md.dankert.dankertcraft.core;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import md.dankert.dankertcraft.utils.LogService;
import md.dankert.dankertcraft.utils.LanguageStrings;
import md.dankert.dankertcraft.utils.NetworkService;
import md.dankert.dankertcraft.utils.SystemContext;
import md.dankert.dankertcraft.cache.CacheManager;
import md.dankert.dankertcraft.config.ConfigManager;

import java.io.*;
import java.net.ConnectException;
import java.net.MalformedURLException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.stream.Collectors;

/**
 * MinecraftInstaller — точка входа для загрузки и подготовки Minecraft.
 * Поддерживает загрузку JSON-манифестов, JAR-файлов, библиотек и ассетов.
 */
public class MinecraftInstaller {
    private volatile List<CacheManager.VersionEntry> cachedVersionEntries = Collections.emptyList();
    private volatile long versionEntriesLoadedAt;
    private static final long VERSION_ENTRIES_SESSION_TTL_MS = 30 * 60 * 1000L;
    public enum InstallType { VANILLA, FABRIC, FORGE, NEOFORGE }

    private static MinecraftInstaller instance; // Singleton
    private final String workDir;
    private final Gson gson = new Gson();
    private final String osFamily;
    private final AtomicBoolean consoleProgressOpen = new AtomicBoolean();

    // Manifest URLs
    private static final String MANIFEST_URL = "https://launchermeta.mojang.com/mc/game/version_manifest_v2.json";
    private static final String LIBRARIES_URL = "https://files.prismlauncher.org/maven/";
    private static final String ASSETS_URL = "https://resources.download.minecraft.net/";

    private MinecraftInstaller(String workDir) {
        this.workDir = workDir;
        String os = System.getProperty("os.name").toLowerCase();
        if (os.contains("win")) this.osFamily = "windows";
        else if (os.contains("mac")) this.osFamily = "osx";
        else this.osFamily = "linux";
        
        LogService.info("[MinecraftInstaller] Инициализация для платформы: " + osFamily
                   + " (" + System.getProperty("os.name") + ")");
    }

    public static synchronized MinecraftInstaller getInstance(String workDir) {
        if (instance == null) {
            instance = new MinecraftInstaller(workDir);
            LogService.info("[MinecraftInstaller] Singleton создан");
        }
        return instance;
    }

    public void stop() {
        LogService.warn("[MinecraftInstaller] Для отмены передайте контекст операции в cancel(context)");
    }

    public void setPaused(boolean paused) {
        LogService.warn("[MinecraftInstaller] Для паузы передайте контекст операции");
    }

    public boolean isStopped() {
        return false;
    }

    public boolean isPaused() {
        return false;
    }

    public InstallContext newContext(ProgressListener listener) {
        return new InstallContext(listener);
    }

    public void cancel(InstallContext context) {
        if (context == null) return;
        context.cancel();
        NetworkService.cancelDownloads(context);
    }

    public void stop(InstallContext context) {
        cancel(context);
    }

    public void setPaused(InstallContext context, boolean paused) {
        if (context != null) context.setPaused(paused);
    }

    public boolean isStopped(InstallContext context) {
        return context != null && context.isCancelled();
    }

    public boolean isPaused(InstallContext context) {
        return context != null && context.isPaused();
    }

    public static void setupThreadExceptionHandler(Thread thread) {
        thread.setUncaughtExceptionHandler((t, e) -> {
            LogService.error("[" + t.getName() + "] Необработанное исключение в потоке", e);
        });
    }

    private void checkPause(InstallContext context) {
        while (context.isPaused() && !context.isCancelled()) {
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    // --- MANIFEST & VERSION MANAGEMENT ---

    public List<String> getAllVersionIds() throws IOException {
        return getAllVersionEntries().stream().map(entry -> entry.id).collect(Collectors.toList());
    }

    public synchronized List<CacheManager.VersionEntry> getAllVersionEntries() throws IOException {
        long now = System.currentTimeMillis();
        if (!cachedVersionEntries.isEmpty() && now - versionEntriesLoadedAt < VERSION_ENTRIES_SESSION_TTL_MS) {
            return new ArrayList<>(cachedVersionEntries);
        }
        ConfigManager configMgr = ConfigManager.getInstance();
        CacheManager cacheMgr = CacheManager.getInstance();
        
        if (configMgr.isCacheVersions()) {
            List<CacheManager.VersionEntry> cached = cacheMgr.getVersionEntriesFromCache();
            if (cached != null && !cached.isEmpty()) {
                cachedVersionEntries = List.copyOf(cached);
                versionEntriesLoadedAt = now;
                return new ArrayList<>(cachedVersionEntries);
            }
        }
        
        try {
            String manifestJson = NetworkService.downloadToString(MANIFEST_URL);
            VersionData.Manifest manifest = gson.fromJson(manifestJson, VersionData.Manifest.class);

            List<CacheManager.VersionEntry> entries = new ArrayList<>();
            if (manifest != null && manifest.versions != null) {
                for (VersionData.Manifest.Version v : manifest.versions) {
                    entries.add(new CacheManager.VersionEntry(v.id, v.type, v.releaseTime));
                }
            }
            
            if (configMgr.isCacheVersions() && !entries.isEmpty()) {
                boolean saved = cacheMgr.saveVersionsToCache(entries);
                if (saved) {
                    LogService.info("[MinecraftInstaller] Версии кэшированы успешно");
                } else {
                    LogService.warn("[MinecraftInstaller] Не удалось сохранить версии в кэш");
                }
            }
            
            cachedVersionEntries = List.copyOf(entries);
            versionEntriesLoadedAt = System.currentTimeMillis();
            return new ArrayList<>(cachedVersionEntries);
        } catch (Exception e) {
            LogService.error("[MinecraftInstaller] Ошибка при загрузке версий, пытаемся использовать кэш", e);
            List<CacheManager.VersionEntry> cached = cacheMgr.getStaleVersionEntriesFallback();
            if (!cached.isEmpty()) {
                cachedVersionEntries = List.copyOf(cached);
                versionEntriesLoadedAt = System.currentTimeMillis();
                return new ArrayList<>(cachedVersionEntries);
            }
            throw new IOException(LanguageStrings.get("error.download.versions"), e);
        }
    }

    // --- GAME SETUP & INSTALLATION ---

    /**
     * Подготовка указанной версии: скачивание JSON, JAR, библиотек и ассетов.
     * Может поддерживать Vanilla и Fabric установку.
     */
    public VersionData install(String version, InstallType type, ProgressListener listener) throws IOException {
        return install(version, type, "Auto", listener, null);
    }

    public VersionData install(String version, InstallType type, String javaVersion, ProgressListener listener) throws IOException {
        return install(version, type, javaVersion, listener, null);
    }

    public VersionData install(String version, InstallType type, String javaVersion, ProgressListener listener,
                               String instanceName) throws IOException {
        return install(version, type, javaVersion, listener, instanceName, newContext(listener));
    }

    public VersionData install(String version, InstallType type, String javaVersion, ProgressListener listener,
                               String instanceName, InstallContext context) throws IOException {
        final InstallContext operation = context == null ? newContext(listener) : context;
        operation.setListener(listener);
        LogService.info("[MinecraftInstaller] Начало установки " + type + " Minecraft " + version);

        VersionData data;
        try {
            data = downloadGameFiles(version, operation);
        } catch (IOException error) {
            if (operation.isCancelled()) throw new java.util.concurrent.CancellationException("Установка отменена");
            throw error;
        }
        if (operation.isCancelled()) throw new java.util.concurrent.CancellationException("Установка отменена");

        if (type == InstallType.FABRIC) {
            LogService.info("[MinecraftInstaller] Установка Fabric профиля для версии " + version);
            FabricManager fm = new FabricManager(workDir);
            try {
                fm.prepare(version, null, instanceName, operation);
            } catch (IOException error) {
                if (operation.isCancelled()) throw new java.util.concurrent.CancellationException("Установка отменена");
                throw error;
            }
            if (operation.isCancelled()) throw new java.util.concurrent.CancellationException("Установка отменена");
        }

        if (type == InstallType.FORGE || type == InstallType.NEOFORGE) {
            LoaderType loaderType = type == InstallType.FORGE ? LoaderType.FORGE : LoaderType.NEOFORGE;
            LoaderManager loaderManager = LoaderManagers.forType(loaderType, workDir);
            LogService.info("[MinecraftInstaller] " + String.format(java.util.Locale.ROOT,
                    LanguageStrings.get("minecraft.installer.loader.start"), loaderType.displayName(), version));
            try {
                loaderManager.prepare(version, null, instanceName, operation);
            } catch (IOException error) {
                if (operation.isCancelled()) throw new java.util.concurrent.CancellationException(
                        LanguageStrings.get("minecraft.installer.cancelled"));
                throw error;
            }
            if (operation.isCancelled()) throw new java.util.concurrent.CancellationException(
                    LanguageStrings.get("minecraft.installer.cancelled"));
        }

        // Установка Java с учётом выбора пользователя, после загрузки JSON версии
        try {
            setupJavaRuntime(version, javaVersion, listener, operation);
        } catch (IOException error) {
            if (operation.isCancelled()) throw new java.util.concurrent.CancellationException("Установка отменена");
            throw error;
        }
        if (operation.isCancelled()) throw new java.util.concurrent.CancellationException("Установка отменена");

        return data;
    }

    /**
     * Alias для install() - используется GameLauncher для совместимости.
     */
    public VersionData prepare(String version, ProgressListener listener) throws IOException {
        return prepare(version, "Auto", listener);
    }

    public VersionData prepare(String version, String javaVersion, ProgressListener listener) throws IOException {
        return install(version, InstallType.VANILLA, javaVersion, listener);
    }

    public VersionData prepare(String version, String javaVersion, ProgressListener listener,
                               InstallContext context) throws IOException {
        return install(version, InstallType.VANILLA, javaVersion, listener, null, context);
    }

    /**
     * Скачивание всех файлов игры: JSON манифест, JAR, библиотеки и ассеты.
     */
    private VersionData downloadGameFiles(String version, InstallContext context) throws IOException {
        String versionDir = workDir + File.separator + "versions" + File.separator + version;
        String jsonPath = versionDir + File.separator + version + ".json";
        String jarPath = versionDir + File.separator + version + ".jar";

        LogService.info("[MinecraftInstaller] Загрузка манифеста версий...");
        String manifestJson = NetworkService.downloadToString(MANIFEST_URL, context);
        VersionData.Manifest manifest = gson.fromJson(manifestJson, VersionData.Manifest.class);

        if (manifest == null || manifest.versions == null) {
            throw new IOException("Не удалось прочитать version_manifest_v2.json от Mojang");
        }
        VersionData.Manifest.Version selected = manifest.versions.stream()
                .filter(v -> v.id.equals(version))
                .findFirst()
                .orElseThrow(() -> {
                    LogService.error("[MinecraftInstaller] Версия не найдена: " + version);
                    return new RuntimeException(LanguageStrings.get("error.version.not.found") + " " + version);
                });

        new File(versionDir).mkdirs();
        LogService.info("[MinecraftInstaller] Директория версии: " + versionDir);

        VersionData data = loadValidatedVersionJson(selected, version, jsonPath, context);

        long expectedBytes = 0;
        if (data.downloads != null && data.downloads.client != null) {
            File jar = new File(jarPath);
            if (needsUpdate(jar, data.downloads.client.sha1)) expectedBytes += Math.max(0, data.downloads.client.size);
        }
        expectedBytes += estimateMissingLibraryBytes(data);
        context.setExpectedBytes(context.getTotalBytesDownloaded() + expectedBytes);

        // Скачиваем JAR клиента
        if (data.downloads != null && data.downloads.client != null) {
            File jarFile = new File(jarPath);
            if (needsUpdate(jarFile, data.downloads.client.sha1)) {
                LogService.info("[MinecraftInstaller] Загрузка JAR клиента ("
                           + formatFileSize(data.downloads.client.size) + ")...");
                NetworkService.downloadFile(data.downloads.client.url, jarPath, data.downloads.client.sha1,
                    null, context);
                LogService.info("[MinecraftInstaller] JAR загружен");
            } else {
                LogService.info("[MinecraftInstaller] JAR клиента уже есть");
            }
        }

        // Скачиваем библиотеки и ассеты
        LogService.debug("[MinecraftInstaller] Загрузка библиотек...");
        downloadLibraries(data, context);
        
        if (data.assetIndex != null) {
            LogService.debug("[MinecraftInstaller] Загрузка ассетов (индекс: " + data.assetIndex.id + ")...");
            downloadAssets(data.assetIndex, context);
        }
        
        LogService.info("[MinecraftInstaller] Установка Minecraft " + version + " завершена");
        return data;
    }

    private VersionData loadValidatedVersionJson(VersionData.Manifest.Version selected, String version,
                                                 String jsonPath, InstallContext context) throws IOException {
        File jsonFile = new File(jsonPath);
        if (jsonFile.isFile()) {
            try {
                VersionData cached = parseAndValidateVersionJson(jsonFile, selected, version);
                LogService.info("[MinecraftInstaller] JSON версии прошёл проверку: " + version);
                return cached;
            } catch (IOException invalidCache) {
                LogService.warn("[MinecraftInstaller] Кеш JSON версии повреждён, будет скачан заново: "
                        + invalidCache.getMessage());
                Files.deleteIfExists(jsonFile.toPath());
            }
        }

        IOException lastError = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            if (context.isCancelled()) throw new java.util.concurrent.CancellationException("Установка отменена");
            try {
                LogService.info("[MinecraftInstaller] Загрузка JSON версии " + version
                        + " (попытка " + attempt + "/2)");
                NetworkService.downloadFile(selected.url, jsonPath, selected.sha1, null, context);
                return parseAndValidateVersionJson(jsonFile, selected, version);
            } catch (IOException downloadOrValidationError) {
                lastError = downloadOrValidationError;
                Files.deleteIfExists(jsonFile.toPath());
                if (attempt == 2) break;
                LogService.warn("[MinecraftInstaller] JSON версии не прошёл проверку, повторное скачивание: "
                        + downloadOrValidationError.getMessage());
            }
        }
        throw new IOException("Не удалось получить корректный JSON Minecraft " + version
                + " после двух попыток: " + (lastError == null ? "неизвестная ошибка" : lastError.getMessage()), lastError);
    }

    private VersionData parseAndValidateVersionJson(File jsonFile, VersionData.Manifest.Version manifestEntry,
                                                    String expectedVersion) throws IOException {
        VersionData data;
        try (Reader reader = Files.newBufferedReader(jsonFile.toPath())) {
            data = gson.fromJson(reader, VersionData.class);
        } catch (Exception parseError) {
            throw new IOException("JSON версии не удалось разобрать", parseError);
        }
        if (data == null || !expectedVersion.equals(data.id)) {
            throw new IOException("id в JSON не совпадает: ожидалась " + expectedVersion
                    + ", получено " + (data == null ? "null" : data.id));
        }
        String expectedSha1 = manifestEntry.sha1;
        if (expectedSha1 != null && !expectedSha1.trim().isEmpty()) {
            String actualSha1 = NetworkService.calculateSHA1(jsonFile);
            if (!expectedSha1.equalsIgnoreCase(actualSha1)) {
                throw new IOException("SHA1 JSON версии не совпадает: ожидалось " + expectedSha1
                        + ", получено " + actualSha1);
            }
        }
        return data;
    }

    // --- LIBRARY & ASSET MANAGEMENT ---

    public void downloadLibraries(VersionData data) throws IOException {
        downloadLibraries(data, newContext(null));
    }

    public void downloadLibraries(VersionData data, InstallContext context) throws IOException {
        if (data.libraries == null) return;

        AtomicInteger failedDownloads = context.getErrors();
        ExecutorService executor = Executors.newFixedThreadPool(10);
        long startedAt = System.currentTimeMillis();
        LogService.info("[MinecraftInstaller] Начало загрузки библиотек");

        int totalFiles = 0;
        for (VersionData.Library lib : data.libraries) {
            if (!isLibraryAllowed(lib)) continue;
            totalFiles++;
        }
        reportProgress(context, LanguageStrings.get("progress.downloading.libs"), 0, totalFiles);

        final int[] currentFile = {0};
        final int[] completedFiles = {0};
        final int totalFilesCopy = totalFiles;
        final long[] lastConsoleUpdate = {0};

        for (VersionData.Library lib : data.libraries) {
            if (!isLibraryAllowed(lib)) continue;

            executor.execute(() -> {
                if (context.isCancelled()) return;
                checkPause(context);
                if (context.isCancelled() || Thread.currentThread().isInterrupted()) return;

                try {
                    downloadLibrary(lib, context);
                    synchronized (currentFile) {
                        currentFile[0]++;
                        completedFiles[0]++;
                        reportProgress(context, LanguageStrings.get("progress.downloading.libs"), currentFile[0], totalFilesCopy);
                        long now = System.currentTimeMillis();
                        if (now - lastConsoleUpdate[0] >= 200 || completedFiles[0] == totalFilesCopy) {
                            printConsoleProgress("Библиотеки", completedFiles[0], totalFilesCopy, startedAt);
                            lastConsoleUpdate[0] = now;
                        }
                    }
                } catch (IOException e) {
                    failedDownloads.incrementAndGet();
                    LogService.error("[MinecraftInstaller] Ошибка при загрузке библиотеки " + lib.name + ": " + e.getMessage());
                    synchronized (currentFile) {
                        completedFiles[0]++;
                        long now = System.currentTimeMillis();
                        if (now - lastConsoleUpdate[0] >= 200 || completedFiles[0] == totalFilesCopy) {
                            printConsoleProgress("Библиотеки", completedFiles[0], totalFilesCopy, startedAt);
                            lastConsoleUpdate[0] = now;
                        }
                    }
                }
            });
        }

        waitForFinish(executor, LanguageStrings.get("progress.waiting.libs"), context);
        finishConsoleProgress();
        long seconds = (System.currentTimeMillis() - startedAt) / 1000;
        int completed = currentFile[0];
        LogService.info("[MinecraftInstaller] Итог загрузки библиотек: ок=" + completed
                + ", ошибок=" + failedDownloads.get() + ", " + seconds + " с");
        if (!context.isCancelled() && failedDownloads.get() > 0) {
            throw new IOException("Не скачано библиотек: " + failedDownloads.get());
        }
    }

    private void downloadLibrary(VersionData.Library lib, InstallContext context) throws IOException {
        // Загружаем основной артефакт
        if (lib.downloads != null && lib.downloads.artifact != null) {
            downloadArtifact(lib.downloads.artifact, context);
        } else if (lib.name != null && lib.url != null) {
            // Fallback для старых версий: используем Maven имя
            String path = convertMavenToPath(lib.name);
            downloadArtifactByPath(path, lib.url, null, context);
        }
        
        // Загружаем нативные библиотеки с правильной обработкой платформы
        VersionData.Artifact nativeArt = selectNativeArtifact(lib, osFamily);
        if (nativeArt != null) {
            downloadArtifact(nativeArt, context);
        } else if (lib.natives != null && lib.natives.containsKey(osFamily)
                && (lib.downloads == null || lib.downloads.classifiers == null)) {
                String classifier = replaceNativeArch(lib.natives.get(osFamily));
                if (lib.name != null && classifier != null) {
                    // Старые версии: строим путь с классификатором вручную
                    String mavenName = lib.name + ":" + classifier;
                    String path = convertMavenToPath(mavenName);
                    downloadArtifactByPath(path, LIBRARIES_URL, null, context);
                }
        }
    }

    private long estimateMissingLibraryBytes(VersionData data) {
        if (data.libraries == null) return 0;
        Set<String> countedPaths = new HashSet<>();
        long total = 0;
        for (VersionData.Library library : data.libraries) {
            if (!isLibraryAllowed(library)) continue;
            List<VersionData.Artifact> artifacts = new ArrayList<>();
            if (library.downloads != null && library.downloads.artifact != null) {
                artifacts.add(library.downloads.artifact);
            }
            VersionData.Artifact nativeArtifact = selectNativeArtifact(library, osFamily);
            if (nativeArtifact != null) artifacts.add(nativeArtifact);
            for (VersionData.Artifact artifact : artifacts) {
                if (artifact.path == null || !countedPaths.add(artifact.path)) continue;
                File file = new File(workDir + File.separator + "libraries" + File.separator + artifact.path);
                if (needsUpdate(file, artifact.sha1)) total += Math.max(0, artifact.size);
            }
        }
        return total;
    }
    
    private void downloadArtifact(VersionData.Artifact artifact, InstallContext context) throws IOException {
        String path = artifact.path;
        String sha1 = artifact.sha1;
        File file = new File(workDir + File.separator + "libraries" + File.separator + path);
        
        if (needsUpdate(file, sha1)) {
            file.getParentFile().mkdirs();
            downloadArtifactByPath(path, artifact.url, sha1, true, context);
        }
    }
    
    private void downloadArtifactByPath(String path, String baseUrl, String sha1, InstallContext context) throws IOException {
        downloadArtifactByPath(path, baseUrl, sha1, false, context);
    }

    private void downloadArtifactByPath(String path, String baseUrl, String sha1,
                                        boolean directArtifactUrl, InstallContext context) throws IOException {
        File file = new File(workDir + File.separator + "libraries" + File.separator + path);
        String primaryUrl = directArtifactUrl && baseUrl != null && !baseUrl.trim().isEmpty()
                ? baseUrl.trim() : resolveArtifactUrl(baseUrl, path);

        IOException primaryError;
        try {
            NetworkService.downloadFile(primaryUrl, file.getAbsolutePath(), sha1, null, context);
            return;
        } catch (IOException e) {
            primaryError = e;
        }

        if (context.isCancelled()) throw new java.util.concurrent.CancellationException("Установка отменена");

        String mirrorUrl = LIBRARIES_URL + path;
        try {
            NetworkService.downloadFile(mirrorUrl, file.getAbsolutePath(), sha1, null, context);
        } catch (IOException mirrorError) {
            IOException combined = new IOException("Не удалось загрузить библиотеку " + path
                    + ": официальный/резервный источник недоступен");
            combined.addSuppressed(primaryError);
            combined.addSuppressed(mirrorError);
            throw combined;
        }
    }

    private String resolveArtifactUrl(String baseUrl, String path) {
        if (baseUrl == null || baseUrl.trim().isEmpty()) return "https://libraries.minecraft.net/" + path;
        String trimmedBaseUrl = baseUrl.trim();
        try {
            String urlPath = new java.net.URL(trimmedBaseUrl).getPath();
            if (urlPath != null && urlPath.toLowerCase(Locale.ROOT).endsWith(".jar")) return trimmedBaseUrl;
        } catch (MalformedURLException ignored) {}
        return (trimmedBaseUrl.endsWith("/") ? trimmedBaseUrl : trimmedBaseUrl + "/") + path;
    }

    private void downloadAssets(VersionData.AssetIndex index, InstallContext context) throws IOException {
        String indexName = index.id;
        String path = workDir + File.separator + "assets" + File.separator + "indexes" + File.separator + indexName + ".json";
        File indexFile = new File(path);

        if (needsUpdate(indexFile, index.sha1)) {
            context.addExpectedBytes(Math.max(0, index.size));
            File indexParent = indexFile.getParentFile();
            if (indexParent != null) indexParent.mkdirs();
            NetworkService.downloadFile(index.url, path, index.sha1, null, context);
        }

        JsonObject rootJson;
        try (Reader r = new FileReader(path)) {
            rootJson = gson.fromJson(r, JsonObject.class);
        }

        if (!rootJson.has("objects")) return;
        JsonObject objects = rootJson.getAsJsonObject("objects");

        long expectedAssetBytes = 0;
        for (Map.Entry<String, JsonElement> entry : objects.entrySet()) {
            JsonObject object = entry.getValue().getAsJsonObject();
            long size = object.has("size") ? object.get("size").getAsLong() : 0;
            String hash = object.get("hash").getAsString();
            File file = new File(workDir, "assets" + File.separator + "objects" + File.separator
                + hash.substring(0, 2) + File.separator + hash);
            if (!file.isFile() || size > 0 && file.length() != size) expectedAssetBytes += Math.max(0, size);
        }
        context.addExpectedBytes(expectedAssetBytes);

        boolean isVirtual = rootJson.has("virtual") && rootJson.get("virtual").getAsBoolean();
        boolean mapToResources = rootJson.has("map_to_resources") && rootJson.get("map_to_resources").getAsBoolean();
        boolean isLegacy = isVirtual || mapToResources;

        ExecutorService executor = Executors.newFixedThreadPool(15);
        int totalAssets = objects.size();
        reportProgress(context, LanguageStrings.get("progress.syncing.assets"), 0, totalAssets);
        final int[] currentAsset = {0};
        final int[] completedAssets = {0};
        AtomicInteger errors = context.getErrors();
        AtomicInteger consecutiveNetworkFailures = context.getConsecutiveNetworkFailures();
        AtomicBoolean networkOffline = context.getNetworkOffline();
        final long[] lastProgressAt = {0};
        final long[] lastConsoleUpdate = {0};
        long startedAt = System.currentTimeMillis();
        LogService.info("[MinecraftInstaller] Начало загрузки ассетов: " + totalAssets + " файлов");

        for (Map.Entry<String, JsonElement> entry : objects.entrySet()) {
            String assetName = entry.getKey();
            JsonObject obj = entry.getValue().getAsJsonObject();
            String hash = obj.get("hash").getAsString();
            long size = obj.has("size") ? obj.get("size").getAsLong() : 0;

            executor.execute(() -> {
                if (context.isCancelled()) return;
                checkPause(context);
                if (context.isCancelled() || Thread.currentThread().isInterrupted()) return;
                
                try {
                    String sub = hash.substring(0, 2);
                    File objectFile = new File(workDir, "assets" + File.separator + "objects" + File.separator + sub + File.separator + hash);

                    boolean downloaded = needsUpdate(objectFile, hash);
                    if (downloaded || size > 0 && objectFile.length() != size) {
                        File objParent = objectFile.getParentFile();
                        if (objParent != null) objParent.mkdirs();
                        NetworkService.downloadFile(ASSETS_URL + sub + "/" + hash,
                            objectFile.getAbsolutePath(), hash, null, context);
                        downloaded = true;
                    }

                    if (isLegacy) {
                        File virtualFile;
                        if (mapToResources) {
                            // Resources are mapped later into the instance game directory.
                            virtualFile = null;
                        } else {
                            virtualFile = new File(workDir, "assets" + File.separator + "virtual"
                                    + File.separator + indexName + File.separator + assetName);
                        }
                        if (virtualFile != null && (!virtualFile.exists() || downloaded)) {
                            File virtParent = virtualFile.getParentFile();
                            if (virtParent != null) virtParent.mkdirs();
                            Files.copy(objectFile.toPath(), virtualFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                        }
                    }

                    if (downloaded) consecutiveNetworkFailures.set(0);

                    synchronized (currentAsset) {
                        currentAsset[0]++;
                        completedAssets[0]++;
                        long now = System.currentTimeMillis();
                        if (now - lastProgressAt[0] >= 100 || currentAsset[0] == totalAssets) {
                            reportProgress(context, LanguageStrings.get("progress.syncing.assets"), currentAsset[0], totalAssets);
                            lastProgressAt[0] = now;
                        }
                        if (now - lastConsoleUpdate[0] >= 200 || completedAssets[0] == totalAssets) {
                            printConsoleProgress("Ассеты", completedAssets[0], totalAssets, startedAt);
                            lastConsoleUpdate[0] = now;
                        }
                    }
                } catch (Exception e) {
                    if (!context.isCancelled()) {
                        errors.incrementAndGet();
                        if (isNetworkFailure(e)) {
                            int failures = consecutiveNetworkFailures.incrementAndGet();
                            if (failures >= 20 && networkOffline.compareAndSet(false, true)) {
                                LogService.error("[MinecraftInstaller] Нет соединения с сетью: 20 подряд идущих ошибок ассетов");
                                executor.shutdownNow();
                                NetworkService.cancelDownloads(context);
                            }
                        }
                        LogService.error("[MinecraftInstaller] Ошибка при загрузке ассета "
                                + assetName + ": " + e.getMessage());
                        synchronized (currentAsset) {
                            completedAssets[0]++;
                            long now = System.currentTimeMillis();
                            if (now - lastConsoleUpdate[0] >= 200 || completedAssets[0] == totalAssets) {
                                printConsoleProgress("Ассеты", completedAssets[0], totalAssets, startedAt);
                                lastConsoleUpdate[0] = now;
                            }
                        }
                    }
                }
            });
        }

        waitForFinish(executor, LanguageStrings.get("progress.waiting.assets"), context);
        finishConsoleProgress();
        long seconds = (System.currentTimeMillis() - startedAt) / 1000;
        LogService.info("[MinecraftInstaller] Итог загрузки ассетов: ок=" + currentAsset[0]
                + ", ошибок=" + errors.get() + ", " + seconds + " с");
        if (!context.isCancelled()) {
            syncMappedResourcesForInstances();
        }
        if (!context.isCancelled() && networkOffline.get()) throw new IOException("Нет соединения с сетью");
        if (!context.isCancelled() && errors.get() > 0) throw new IOException("Не скачано ассетов: " + errors.get());
    }

    // --- JAVA RUNTIME MANAGEMENT ---

    public String setupJavaRuntime(String mcVersion, ProgressListener listener) throws IOException {
        return setupJavaRuntime(mcVersion, listener, null);
    }

    public String ensureJavaForMinecraft(String mcVersion, ProgressListener listener, InstallContext context) throws IOException {
        return setupJavaRuntime(mcVersion, listener, context);
    }

    private String setupJavaRuntime(String mcVersion, ProgressListener listener, InstallContext context) throws IOException {
        int requiredVer = getRequiredJavaVersion(mcVersion);
        LogService.info("[MinecraftInstaller] Требуется Java " + requiredVer + " для Minecraft " + mcVersion);

        try {
            JavaService javaService = new JavaService(workDir);
            return javaService.installJavaRuntime(requiredVer, listener, context);
        } catch (Exception e) {
            LogService.error("[MinecraftInstaller] Ошибка при установке Java: " + e.getMessage(), e);
            throw new IOException("Не удалось установить Java " + requiredVer + ": " + e.getMessage(), e);
        }
    }

    public String setupJavaRuntime(String mcVersion, String javaVersion, ProgressListener listener) throws IOException {
        return setupJavaRuntime(mcVersion, javaVersion, listener, null);
    }

    public String setupJavaRuntime(String mcVersion, String javaVersion, ProgressListener listener,
                                   InstallContext context) throws IOException {
        if (javaVersion == null || javaVersion.isEmpty() || javaVersion.equalsIgnoreCase("Auto")) {
            return setupJavaRuntime(mcVersion, listener, context);
        }

        if (javaVersion.equalsIgnoreCase("System")) {
            LogService.info("[MinecraftInstaller] Используется системная Java по явному выбору пользователя");
            return "java";
        }

        try {
            String digits = javaVersion.replaceAll("[^0-9]", "");
            if (digits.isEmpty()) {
                return setupJavaRuntime(mcVersion, listener, context);
            }
            int version = Integer.parseInt(digits);
            LogService.info("[MinecraftInstaller] Установка явно указанной Java " + version);
            JavaService javaService = new JavaService(workDir);
            return javaService.installJavaRuntime(version, listener, context);
        } catch (NumberFormatException nfe) {
            throw new IOException("Неверный формат выбранной Java: '" + javaVersion + "'", nfe);
        } catch (Exception e) {
            String digits = javaVersion.replaceAll("[^0-9]", "");
            int version = digits.isEmpty() ? getRequiredJavaVersion(mcVersion) : Integer.parseInt(digits);
            LogService.error("[MinecraftInstaller] Ошибка при установке Java " + version + ": " + e.getMessage(), e);
            throw new IOException("Не удалось установить Java " + version + ": " + e.getMessage(), e);
        }
    }

    public int getRequiredJavaVersion(String mcVersion) {
        if (mcVersion == null || mcVersion.trim().isEmpty()) {
            throw new IllegalStateException("Не удалось определить требуемую Java: версия Minecraft не указана");
        }

        File jsonFile = new File(workDir, "versions" + File.separator + mcVersion + File.separator + mcVersion + ".json");
        if (jsonFile.exists()) {
            try (Reader reader = new FileReader(jsonFile)) {
                VersionData data = gson.fromJson(reader, VersionData.class);
                if (data != null && mcVersion.equals(data.id) && data.javaVersion != null) {
                    int normalized = normalizeJavaVersion(data.javaVersion.majorVersion);
                    if (normalized > 0) return normalized;
                }
            } catch (Exception e) {
                LogService.warn("[MinecraftInstaller] Не удалось прочитать javaVersion из JSON; версия Java будет определена по версии Minecraft: " + e.getMessage());
            }
        }

        return getRequiredJavaVersionFromMinecraftVersion(mcVersion);
    }

    public int getRequiredJavaVersion(String mcVersion, VersionData versionData) {
        if (versionData != null && mcVersion != null && mcVersion.equals(versionData.id)
                && versionData.javaVersion != null) {
            int normalized = normalizeJavaVersion(versionData.javaVersion.majorVersion);
            if (normalized > 0) return normalized;
        }
        return getRequiredJavaVersionFromMinecraftVersion(mcVersion);
    }

    private int normalizeJavaVersion(int major) {
        if (major == 16) return 17;
        return Math.max(0, major);
    }

    private int getRequiredJavaVersionFromMinecraftVersion(String mcVersion) {
        if (mcVersion == null || mcVersion.trim().isEmpty()) {
            throw new IllegalStateException("Не удалось определить требуемую Java: версия Minecraft не указана");
        }
        if (mcVersion.startsWith("a") || mcVersion.startsWith("b") || mcVersion.startsWith("c") || mcVersion.contains("inf-")) {
            return 8;
        }

        try {
            String cleanV = mcVersion.replaceAll("[^0-9.]", "");
            String[] parts = cleanV.split("\\.");
            if (parts.length >= 1) {
                int major = Integer.parseInt(parts[0]);
                if (major >= 26) return 25;
                if (major == 1 && parts.length >= 2) {
                    int minor = Integer.parseInt(parts[1]);
                    int patch = parts.length >= 3 ? Integer.parseInt(parts[2]) : 0;
                    if (minor > 20 || (minor == 20 && patch >= 5)) return 21;
                    if (minor == 17) return 16;
                    if (minor == 18 || minor == 19) return 17;
                    if (minor == 20) return 17;
                    if (minor < 17) return 8;
                }
                if (parts.length >= 2) {
                    int minor = Integer.parseInt(parts[1]);
                    if (minor >= 21) return 21;
                    if (minor >= 17) return 17;
                }
            }
        } catch (Exception ignored) {
            throw new IllegalStateException("Не удалось определить требуемую Java для Minecraft " + mcVersion
                + ": отсутствуют валидные метаданные версии");
        }
        throw new IllegalStateException("Не удалось определить требуемую Java для Minecraft " + mcVersion
            + ": отсутствуют валидные метаданные версии");
    }

    // --- NATIVES EXTRACTION & CLASSPATH ---

    /**
     * Выбирает нативный артефакт из библиотеки, подходящий для указанной платформы.
     *
     * @param lib версия библиотеки из JSON-манифеста
     * @param osFamily «windows», «osx» или «linux»
     * @return артефакт или null если ничего не найдено
     */
    public static VersionData.Artifact selectNativeArtifact(VersionData.Library lib, String osFamily) {
        if (lib == null || lib.downloads == null || lib.downloads.classifiers == null) return null;
        Map<String, VersionData.Artifact> classifiers = lib.downloads.classifiers;
        boolean arm64 = isArm64();
        if ("linux".equals(osFamily) && arm64) {
            VersionData.Artifact armNative = classifiers.get("natives-linux-arm64");
            if (armNative == null) armNative = classifiers.get("natives-linux-aarch64");
            if (armNative != null) return armNative;
        }

        String classifierKey = null;
        if (lib.natives != null) {
            classifierKey = lib.natives.get(osFamily);
        }
        if (classifierKey == null) return null;
        classifierKey = replaceNativeArch(classifierKey);
        VersionData.Artifact art = classifiers.get(classifierKey);
        if (art == null) art = classifiers.get("natives-" + classifierKey);
        return art;
    }

    private static String replaceNativeArch(String classifier) {
        if (classifier == null) return null;
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        String archValue = arch.contains("64") || arch.equals("aarch64") || arch.equals("arm64") ? "64" : "32";
        return classifier.replace("${arch}", archValue);
    }

    private static boolean isArm64() {
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        return arch.equals("aarch64") || arch.equals("arm64");
    }

    public void extractNatives(VersionData data, File targetNativesDir) throws IOException {
        if (data == null || data.libraries == null) return;
        if (!targetNativesDir.exists()) targetNativesDir.mkdirs();

        for (VersionData.Library lib : data.libraries) {
            if (!isLibraryAllowed(lib)) continue;
            VersionData.Artifact nativeArt = selectNativeArtifact(lib, osFamily);
            if (nativeArt != null) {
                File nativeJar = new File(workDir, "libraries" + File.separator + nativeArt.path);
                if (nativeJar.exists()) unzipNatives(nativeJar, targetNativesDir,
                        lib.extract == null ? Collections.emptyList() : lib.extract.exclude);
            }
        }
    }

    private void unzipNatives(File zipFile, File destDir, List<String> excludedPaths) throws IOException {
        // универсальный распаковщик – извлекает только бинарные файлы из архива
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                String fileName = new File(name).getName();
                String normalizedName = name.replace('\\', '/');
                boolean excluded = excludedPaths != null && excludedPaths.stream()
                    .filter(Objects::nonNull)
                    .map(path -> path.replace('\\', '/'))
                    .anyMatch(path -> path.endsWith("/")
                        ? normalizedName.startsWith(path) : normalizedName.equals(path));
                // фильтруем по расширению, пропускаем мета‑инф
                if (!excluded && (name.endsWith(".so") || name.endsWith(".dll") || name.endsWith(".dylib")) && !name.contains("META-INF")) {
                    File outFile = new File(destDir, fileName);
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        zis.transferTo(fos);
                    }
                    // на Windows права не требуется менять
                    if (!SystemContext.isWindows()) {
                        outFile.setExecutable(true, false);
                        outFile.setReadable(true, false);
                    }
                }
                zis.closeEntry();
            }
        }
    }

    public List<String> getLibrariesPaths(VersionData data) {
        List<String> paths = new ArrayList<>();
        if (data == null || data.libraries == null) return paths;
        for (VersionData.Library lib : data.libraries) {
            if (!isLibraryAllowed(lib)) continue;
            String relativePath = getLibraryClasspathPath(lib);
            if (relativePath == null || relativePath.isEmpty()) continue;
            File libFile = new File(workDir, "libraries/" + relativePath);
            if (libFile.exists()) {
                paths.add(libFile.getAbsolutePath());
            } else {
                LogService.warn("[MinecraftInstaller] Библиотека отсутствует на диске: " + libFile.getAbsolutePath());
            }
        }
        return paths;
    }

    public String getLibraryClasspathPath(VersionData.Library lib) {
        if (lib == null) return null;
        if (lib.downloads != null && lib.downloads.artifact != null) {
            return lib.downloads.artifact.path;
        }
        if (lib.downloads != null && lib.downloads.classifiers != null) return null;
        if (lib.name == null || lib.name.isEmpty()) return null;
        try {
            return convertMavenToPath(lib.name);
        } catch (RuntimeException error) {
            LogService.warn("[MinecraftInstaller] Не удалось разобрать координаты библиотеки: " + lib.name);
            return null;
        }
    }

    public List<String> getClasspath(VersionData data, String version) {
        List<String> cp = getLibrariesPaths(data);
        File clientJar = new File(workDir, "versions/" + version + "/" + version + ".jar");
        if (clientJar.exists()) cp.add(clientJar.getAbsolutePath());
        return cp;
    }

    // --- HELPER METHODS ---

    private void reportProgress(InstallContext context, String stage, int current, int total) {
        context.publishProgress(stage, current, total);
    }

    private void waitForFinish(ExecutorService executor, String label, InstallContext context) {
        executor.shutdown();
        boolean interrupted = false;
        try {
            while (!executor.isTerminated()) {
                if (context.isCancelled()) {
                    executor.shutdownNow();
                    NetworkService.cancelDownloads(context);
                }
                try {
                    executor.awaitTermination(500, TimeUnit.MILLISECONDS);
                } catch (InterruptedException stopWaiting) {
                    interrupted = true;
                    cancel(context);
                    executor.shutdownNow();
                    NetworkService.cancelDownloads(context);
                }
            }
            if (!context.isCancelled()) LogService.debug("[MinecraftInstaller] Загрузка завершена: " + label);
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    public boolean isLibraryAllowed(VersionData.Library lib) {
        if (lib == null) return false;
        if (lib.rules == null) return true;
        boolean allowed = false;
        for (VersionData.Rule r : lib.rules) {
            if (r == null || !matchesRule(r)) continue;
            allowed = "allow".equalsIgnoreCase(r.action);
        }
        return allowed;
    }

    private boolean matchesRule(VersionData.Rule rule) {
        if (rule.os != null) {
            if (rule.os.name != null && !rule.os.name.equalsIgnoreCase(osFamily)) return false;
            if (rule.os.arch != null && !matchesArchitecture(rule.os.arch)) return false;
        }
        if (rule.features != null) {
            for (Map.Entry<String, Boolean> feature : rule.features.entrySet()) {
                // Installer features are not enabled in this launcher.
                if (Boolean.TRUE.equals(feature.getValue())) return false;
            }
        }
        return true;
    }

    private boolean matchesArchitecture(String expression) {
        String arch = System.getProperty("os.arch", "");
        String normalized = arch.toLowerCase(Locale.ROOT);
        try {
            return Pattern.matches(expression, arch)
                    || Pattern.matches(expression, normalized)
                    || (normalized.equals("amd64") && Pattern.matches(expression, "x86_64"))
                    || (normalized.equals("x86_64") && Pattern.matches(expression, "amd64"))
                    || ((normalized.equals("arm64") || normalized.equals("aarch64"))
                    && (Pattern.matches(expression, "arm64") || Pattern.matches(expression, "aarch64")));
        } catch (RuntimeException ignored) {
            return expression.equalsIgnoreCase(arch);
        }
    }

    private boolean needsUpdate(File f, String sha1) {
        if (!f.exists()) return true;
        if (sha1 == null || sha1.isEmpty()) return false;
        try {
            String fileHash = NetworkService.calculateSHA1(f);
            return !fileHash.equalsIgnoreCase(sha1);
        } catch (IOException e) {
            return true;
        }
    }

    private String convertMavenToPath(String maven) {
        String[] p = maven.split(":");
        String path = p[0].replace(".", "/") + "/" + p[1] + "/" + p[2] + "/" + p[1] + "-" + p[2];
        if (p.length > 3) {
            path += "-" + p[3];
        }
        return path + ".jar";
    }

    private String formatFileSize(long bytes) {
        if (bytes == 0) return "0 B";
        long k = 1024;
        String[] sizes = {"B", "KB", "MB", "GB"};
        int i = (int) (Math.log(bytes) / Math.log(k));
        return String.format("%.2f %s", bytes / Math.pow(k, i), sizes[i]);
    }

    public void resetForRetry() {
        // Each retry receives a new InstallContext; no singleton state needs resetting.
    }

    private void printConsoleProgress(String stage, int current, int total, long startedAt) {
        long elapsed = (System.currentTimeMillis() - startedAt) / 1000;
        int width = 10;
        int filled = total > 0 ? (int) ((long) width * current / total) : width;
        StringBuilder bar = new StringBuilder(width);
        for (int i = 0; i < width; i++) bar.append(i < filled ? '#' : '-');
        consoleProgressOpen.set(true);
        System.out.print("\r" + stage + " " + current + "/" + total + " [" + bar + "] " + elapsed + " с");
        if (total > 0 && current >= total) finishConsoleProgress();
        System.out.flush();
    }

    private void finishConsoleProgress() {
        if (consoleProgressOpen.compareAndSet(true, false)) System.out.println();
    }

    private boolean isNetworkFailure(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof UnknownHostException || cause instanceof ConnectException
                    || cause instanceof SocketTimeoutException || cause instanceof NoRouteToHostException
                    || cause instanceof SocketException) return true;
            String message = cause.getMessage();
            if (message != null && (message.matches("(?s).*HTTP (429|5\\d\\d).*"))) return true;
        }
        return false;
    }

    public static class AssetLayout {
        public final boolean mapToResources;
        public final boolean virtual;

        public AssetLayout(boolean mapToResources, boolean virtual) {
            this.mapToResources = mapToResources;
            this.virtual = virtual;
        }
    }

    public AssetLayout readAssetLayout(String assetIndexId) {
        if (assetIndexId == null || assetIndexId.isEmpty()) return new AssetLayout(false, false);
        File indexFile = new File(workDir, "assets" + File.separator + "indexes" + File.separator + assetIndexId + ".json");
        if (!indexFile.isFile()) return new AssetLayout(false, false);
        try (Reader reader = new FileReader(indexFile)) {
            JsonObject root = gson.fromJson(reader, JsonObject.class);
            if (root == null) return new AssetLayout(false, false);
            boolean mapToResources = root.has("map_to_resources") && root.get("map_to_resources").isJsonPrimitive()
                    && root.get("map_to_resources").getAsBoolean();
            boolean virtual = root.has("virtual") && root.get("virtual").isJsonPrimitive()
                    && root.get("virtual").getAsBoolean();
            return new AssetLayout(mapToResources, virtual);
        } catch (Exception error) {
            LogService.warn("[MinecraftInstaller] Не удалось прочитать asset index '" + assetIndexId + "': " + error.getMessage());
            return new AssetLayout(false, false);
        }
    }

    public void syncMappedResources(String assetIndexId, File gameDirectory) throws IOException {
        if (assetIndexId == null || assetIndexId.isEmpty() || gameDirectory == null) return;
        File indexFile = new File(workDir, "assets" + File.separator + "indexes" + File.separator + assetIndexId + ".json");
        if (!indexFile.isFile()) return;
        JsonObject root;
        try (Reader reader = new FileReader(indexFile)) {
            root = gson.fromJson(reader, JsonObject.class);
        }
        if (root == null || !root.has("objects") || !root.get("objects").isJsonObject()) return;

        File resourcesDirectory = new File(gameDirectory, "resources");
        for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("objects").entrySet()) {
            String assetName = entry.getKey();
            JsonElement objectElement = entry.getValue();
            if (!objectElement.isJsonObject()) continue;
            JsonObject object = objectElement.getAsJsonObject();
            if (!object.has("hash") || !object.get("hash").isJsonPrimitive()) continue;

            String hash = object.get("hash").getAsString();
            if (hash.length() < 2) continue;
            File objectFile = new File(workDir, "assets" + File.separator + "objects" + File.separator
                    + hash.substring(0, 2) + File.separator + hash);
            if (!objectFile.isFile()) continue;

            long expectedSize = object.has("size") && object.get("size").isJsonPrimitive()
                    ? object.get("size").getAsLong() : objectFile.length();
            File targetFile = new File(resourcesDirectory, assetName);
            if (targetFile.isFile() && targetFile.length() == expectedSize) continue;
            File targetParent = targetFile.getParentFile();
            if (targetParent != null) targetParent.mkdirs();
            Files.copy(objectFile.toPath(), targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public void syncVirtualAssets(String assetIndexId) throws IOException {
        if (assetIndexId == null || assetIndexId.isEmpty()) return;
        File indexFile = new File(workDir, "assets" + File.separator + "indexes" + File.separator + assetIndexId + ".json");
        if (!indexFile.isFile()) return;
        JsonObject root;
        try (Reader reader = new FileReader(indexFile)) {
            root = gson.fromJson(reader, JsonObject.class);
        }
        if (root == null || !root.has("objects") || !root.get("objects").isJsonObject()) return;

        File virtualDirectory = new File(workDir, "assets" + File.separator + "virtual" + File.separator + assetIndexId);
        for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("objects").entrySet()) {
            String assetName = entry.getKey();
            JsonElement objectElement = entry.getValue();
            if (!objectElement.isJsonObject()) continue;
            JsonObject object = objectElement.getAsJsonObject();
            if (!object.has("hash") || !object.get("hash").isJsonPrimitive()) continue;

            String hash = object.get("hash").getAsString();
            if (hash.length() < 2) continue;
            File objectFile = new File(workDir, "assets" + File.separator + "objects" + File.separator
                    + hash.substring(0, 2) + File.separator + hash);
            if (!objectFile.isFile()) continue;

            long expectedSize = object.has("size") && object.get("size").isJsonPrimitive()
                    ? object.get("size").getAsLong() : objectFile.length();
            File targetFile = new File(virtualDirectory, assetName);
            if (targetFile.isFile() && targetFile.length() == expectedSize) continue;
            File targetParent = targetFile.getParentFile();
            if (targetParent != null) targetParent.mkdirs();
            Files.copy(objectFile.toPath(), targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void syncMappedResourcesForInstances() {
        File instancesDir = new File(workDir, "instances");
        File[] instanceDirectories = instancesDir.isDirectory() ? instancesDir.listFiles(File::isDirectory) : null;
        if (instanceDirectories == null) return;

        for (File instanceDirectory : instanceDirectories) {
            File instanceConfig = new File(instanceDirectory, "instance.json");
            if (!instanceConfig.isFile()) continue;
            try (Reader reader = new FileReader(instanceConfig)) {
                JsonObject config = gson.fromJson(reader, JsonObject.class);
                if (config == null || !config.has("version") || !config.get("version").isJsonPrimitive()) continue;
                String version = config.get("version").getAsString();
                File versionJson = new File(workDir, "versions" + File.separator + version + File.separator + version + ".json");
                if (!versionJson.isFile()) continue;

                try (Reader versionReader = new FileReader(versionJson)) {
                    VersionData versionData = gson.fromJson(versionReader, VersionData.class);
                    if (versionData == null || versionData.assetIndex == null || versionData.assetIndex.id == null) continue;
                    AssetLayout layout = readAssetLayout(versionData.assetIndex.id);
                    if (layout.mapToResources) syncMappedResources(versionData.assetIndex.id, instanceDirectory);
                }
            } catch (Exception error) {
                LogService.warn("[MinecraftInstaller] Не удалось сопоставить assets для инстанса "
                        + instanceDirectory.getName() + ": " + error.getMessage());
            }
        }
    }
}
