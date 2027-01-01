package md.dankert.dankertcraft.core;

import com.google.gson.Gson;
import md.dankert.dankertcraft.utils.LogService;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import md.dankert.dankertcraft.utils.NetworkService;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

public class FabricManager implements LoaderManager {
    private final String workDir;
    private final Gson gson = new Gson();

    public FabricManager(String workDir) {
        this.workDir = workDir;
    }

    @Override
    public LoaderType type() {
        return LoaderType.FABRIC;
    }

    public File getCachedProfilePath(String mcVersion) {
        return new File(workDir, "versions" + File.separator + mcVersion + File.separator
                + mcVersion + "-fabric.json");
    }

    public File getCachedProfilePath(String mcVersion, String loaderVersion) {
        if (loaderVersion == null || loaderVersion.trim().isEmpty()) return getCachedProfilePath(mcVersion);
        return new File(workDir, "versions" + File.separator + mcVersion + File.separator
                + mcVersion + "-fabric-" + loaderVersion.trim() + ".json");
    }

    public File findCachedProfile(String mcVersion, String loaderVersion) {
        File versioned = getCachedProfilePath(mcVersion, loaderVersion);
        if (versioned.isFile()) return versioned;
        File legacy = getCachedProfilePath(mcVersion);
        if (!legacy.isFile()) return versioned;
        if (loaderVersion == null || loaderVersion.trim().isEmpty()) return legacy;
        try (java.io.Reader reader = Files.newBufferedReader(legacy.toPath())) {
            VersionData cached = gson.fromJson(reader, VersionData.class);
            return loaderVersion.equals(getLoaderVersion(cached)) ? legacy : versioned;
        } catch (Exception error) {
            LogService.warn("[Fabric] Не удалось проверить старый кеш профиля: " + error.getMessage());
            return versioned;
        }
    }

    public String getLoaderVersion(VersionData profile) {
        if (profile == null || profile.id == null) return null;
        String prefix = "fabric-loader-";
        if (!profile.id.startsWith(prefix)) return null;
        String value = profile.id.substring(prefix.length());
        int separator = value.indexOf('-');
        return separator > 0 ? value.substring(0, separator) : null;
    }

    /**
     * Проверяет поддержку Fabric (версии >= 1.14).
     * Fabric официально не поддерживает старые версии вроде 1.12.2 без сторонних патчей.
     */
    @Override
    public boolean isSupported(String mcVersion) {
        try {
            String clean = mcVersion.split("-")[0].replaceAll("[^0-9.]", "");
            String[] parts = clean.split("\\.");
            if (parts.length < 2) return false;
            int major = Integer.parseInt(parts[0]);
            int minor = Integer.parseInt(parts[1]);
            return major > 1 || (major == 1 && minor >= 14);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Основная задача FabricManager: получить JSON профиля Fabric
     * и скачать специфичные для него библиотеки.
     */
    public VersionData prepare(String mcVersion) throws IOException {
        return prepare(mcVersion, null, null, MinecraftInstaller.getInstance(workDir).newContext(null));
    }

    public VersionData prepare(String mcVersion, String requestedLoaderVersion, String instanceName) throws IOException {
        return prepare(mcVersion, requestedLoaderVersion, instanceName,
                MinecraftInstaller.getInstance(workDir).newContext(null));
    }

    @Override
    public VersionData prepare(String mcVersion, String requestedLoaderVersion, String instanceName,
                               InstallContext context) throws IOException {
        if (!isSupported(mcVersion)) {
            throw new RuntimeException("Fabric не поддерживает версии старше 1.14");
        }

        String loaderVer = requestedLoaderVersion;
        if (loaderVer == null || loaderVer.trim().isEmpty()) {
            loaderVer = readSavedLoaderVersion(instanceName);
        }

        if (loaderVer == null || loaderVer.isEmpty()) {
            File legacyCache = getCachedProfilePath(mcVersion);
            if (legacyCache.isFile()) {
                try (java.io.Reader reader = Files.newBufferedReader(legacyCache.toPath())) {
                    VersionData cached = gson.fromJson(reader, VersionData.class);
                    loaderVer = getLoaderVersion(cached);
                    if (loaderVer != null) {
                        saveLoaderVersion(instanceName, loaderVer);
                        LogService.info("[Fabric] Версия loader восстановлена из старого кеша: " + loaderVer);
                    }
                } catch (Exception error) {
                    LogService.warn("[Fabric] Старый кеш профиля не удалось прочитать: " + error.getMessage());
                }
            }
        }

        LogService.info("[Fabric] Подготовка профиля для версии Minecraft: " + mcVersion);

        if (loaderVer == null || loaderVer.isEmpty()) {
            String loaderMetaUrl = "https://meta.fabricmc.net/v2/versions/loader/" + mcVersion;
            String loaderMetaJson = NetworkService.downloadToString(loaderMetaUrl, context);
            JsonArray loaders = gson.fromJson(loaderMetaJson, JsonArray.class);

            if (loaders == null || loaders.size() == 0) {
                throw new RuntimeException("Fabric Loader не найден для версии " + mcVersion);
            }

            loaderVer = loaders.get(0).getAsJsonObject()
                    .get("loader").getAsJsonObject()
                    .get("version").getAsString();
            saveLoaderVersion(instanceName, loaderVer);
        }

        LogService.info("[Fabric] Используется Fabric Loader " + loaderVer);

        // 2. Получаем полный JSON профиля (аналог ванильного 1.14.4.json, но для Fabric)
        String profileUrl = "https://meta.fabricmc.net/v2/versions/loader/" +
                mcVersion + "/" + loaderVer + "/profile/json";

        String profileJson = NetworkService.downloadToString(profileUrl, context);
        VersionData fabricData = gson.fromJson(profileJson, VersionData.class);
        if (fabricData == null) throw new IOException("Пустой Fabric profile для loader " + loaderVer);
        if (fabricData.inheritsFrom != null && !mcVersion.equals(fabricData.inheritsFrom)) {
            throw new IOException("Fabric profile наследуется от " + fabricData.inheritsFrom
                + ", ожидалась версия Minecraft " + mcVersion);
        }
        File cachedProfile = getCachedProfilePath(mcVersion, loaderVer);
        File parent = cachedProfile.getParentFile();
        if (parent != null) Files.createDirectories(parent.toPath());
        Files.writeString(cachedProfile.toPath(), profileJson);
        saveLoaderVersion(instanceName, loaderVer);

        // 3. Скачиваем библиотеки Fabric (интермедиар, лоадер и т.д.)
        LogService.info("[Fabric] Скачивание библиотек Fabric...");
        MinecraftInstaller.getInstance(workDir).downloadLibraries(fabricData, context);

        return fabricData;
    }

    @Override
    public VersionData loadCachedProfile(String mcVersion, String loaderVersion) throws IOException {
        File profile = findCachedProfile(mcVersion, loaderVersion);
        if (!profile.isFile()) return null;
        try (java.io.Reader reader = Files.newBufferedReader(profile.toPath())) {
            return gson.fromJson(reader, VersionData.class);
        }
    }

    @Override
    public String resolveLoaderVersion(String mcVersion, String instanceName) {
        String saved = readSavedLoaderVersion(instanceName);
        if (saved != null && !saved.isEmpty()) return saved;

        try {
            File legacy = getCachedProfilePath(mcVersion);
            if (legacy.isFile()) {
                try (java.io.Reader reader = Files.newBufferedReader(legacy.toPath())) {
                    String version = getLoaderVersion(gson.fromJson(reader, VersionData.class));
                    if (version != null) {
                        saveLoaderVersion(instanceName, version);
                        return version;
                    }
                }
            }

            File versionDirectory = getCachedProfilePath(mcVersion).getParentFile();
            File[] profiles = versionDirectory == null ? null : versionDirectory.listFiles((dir, name) ->
                    name.startsWith(mcVersion + "-fabric-") && name.endsWith(".json"));
            if (profiles != null) {
                java.util.Arrays.sort(profiles, java.util.Comparator.comparingLong(File::lastModified).reversed());
                for (File profileFile : profiles) {
                    try (java.io.Reader reader = Files.newBufferedReader(profileFile.toPath())) {
                        String version = getLoaderVersion(gson.fromJson(reader, VersionData.class));
                        if (version != null) {
                            saveLoaderVersion(instanceName, version);
                            return version;
                        }
                    }
                }
            }
        } catch (Exception error) {
            LogService.warn("[Fabric] Не удалось восстановить loader из локального профиля: " + error.getMessage());
        }
        return null;
    }

    private String readSavedLoaderVersion(String instanceName) {
        if (instanceName == null || instanceName.trim().isEmpty()) return null;
        File configFile = new File(workDir, "instances" + File.separator + instanceName
                + File.separator + "instance.json");
        if (!configFile.isFile()) return null;
        try {
            JsonObject config = com.google.gson.JsonParser.parseString(Files.readString(configFile.toPath())).getAsJsonObject();
                return md.dankert.dankertcraft.utils.InstanceConfigHelper.getLoaderVersion(config, LoaderType.FABRIC);
        } catch (Exception error) {
            LogService.warn("[Fabric] Не удалось прочитать fabricLoader из instance.json: " + error.getMessage());
            return null;
        }
    }

    private void saveLoaderVersion(String instanceName, String loaderVersion) {
        if (instanceName == null || instanceName.trim().isEmpty() || loaderVersion == null || loaderVersion.isEmpty()) return;
        File configFile = new File(workDir, "instances" + File.separator + instanceName
                + File.separator + "instance.json");
        if (!configFile.isFile()) return;
        try {
            JsonObject config = com.google.gson.JsonParser.parseString(Files.readString(configFile.toPath())).getAsJsonObject();
            md.dankert.dankertcraft.utils.InstanceConfigHelper.setLoaderVersion(config, LoaderType.FABRIC, loaderVersion);
            Files.writeString(configFile.toPath(), new Gson().toJson(config));
        } catch (Exception error) {
            LogService.warn("[Fabric] Не удалось сохранить fabricLoader в instance.json: " + error.getMessage());
        }
    }
}