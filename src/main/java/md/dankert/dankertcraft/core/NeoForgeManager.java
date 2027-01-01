package md.dankert.dankertcraft.core;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import md.dankert.dankertcraft.utils.LogService;
import md.dankert.dankertcraft.utils.NetworkService;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Installs and caches modern NeoForge client profiles. */
public class NeoForgeManager extends InstallerLoaderManager {
    private static final Gson GSON = new Gson();
    private final VersionListCache versionCache;

    public NeoForgeManager(String workDir) {
        super(workDir);
        versionCache = new VersionListCache(versionListCacheFile());
    }

    @Override public LoaderType type() { return LoaderType.NEOFORGE; }
    @Override protected String loaderName() { return LoaderType.NEOFORGE.displayName(); }
    @Override protected String installerHost() { return NeoForgeEndpoints.HOST; }
    @Override protected String installerUrl(String version) { return NeoForgeEndpoints.installer(version); }
    @Override protected String installerSha1Url(String version) { return NeoForgeEndpoints.installerSha1(version); }
    @Override protected String installerFileName(String version) { return "neoforge-" + version + "-installer.jar"; }
    @Override protected String profileIdPrefix() { return "neoforge-"; }

    @Override protected boolean matchesProfileId(String id) {
        return id != null && (id.startsWith("neoforge-") || id.matches("^1\\.20\\.1-forge-47\\.[0-9]+(?:\\.[0-9]+)*$"));
    }

    /** Fetches the official list, using a one-hour disk/memory cache and stale-cache fallback. */
    public List<String> getAvailableVersions() throws IOException {
        return getAvailableVersions(null);
    }

    private synchronized List<String> getAvailableVersions(InstallContext context) throws IOException {
        return new ArrayList<>(versionCache.load(stale -> fetchVersions(context, stale)).versions());
    }

    private VersionListCache.Snapshot fetchVersions(InstallContext context, VersionListCache.Snapshot stale)
            throws IOException {
        List<String> staleVersions = stale.versions();
        List<String> fetched = new ArrayList<>();
        boolean modernLoaded = false;
        boolean legacyLoaded = false;
        try {
            JsonObject response = JsonParser.parseString(NetworkService.downloadToStringOnHost(
                    NeoForgeEndpoints.VERSION_LIST, context, NeoForgeEndpoints.HOST)).getAsJsonObject();
            JsonArray values = response.getAsJsonArray("versions");
            if (values == null) throw new IOException(message("neoforge.versions.invalid"));
            for (int i = 0; i < values.size(); i++) {
                if (values.get(i).isJsonPrimitive()) fetched.add(values.get(i).getAsString());
            }
            if (fetched.stream().noneMatch(version -> !NeoForgeEndpoints.isLegacyCoordinate(version))) {
                throw new IOException(message("neoforge.versions.empty"));
            }
            modernLoaded = true;
        } catch (Exception networkError) {
            if (context != null && context.isCancelled()) {
                throw new java.util.concurrent.CancellationException(message("loader.installer.cancelled", loaderName()));
            }
            LogService.warn("[NeoForge] " + message("neoforge.modern.list.failed", networkError.getMessage()));
        }

        try {
            String xml = NetworkService.downloadToStringOnHost(
                    NeoForgeEndpoints.LEGACY_METADATA, context, NeoForgeEndpoints.HOST);
            java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("<version>\\s*([^<]+?)\\s*</version>")
                    .matcher(xml);
            while (matcher.find()) {
                String value = matcher.group(1).trim();
                if (NeoForgeEndpoints.isLegacyCoordinate(value)) fetched.add(value);
            }
            if (!fetched.stream().anyMatch(NeoForgeEndpoints::isLegacyCoordinate)) {
                throw new IOException(message("neoforge.legacy.list.empty"));
            }
            legacyLoaded = true;
        } catch (Exception networkError) {
            if (context != null && context.isCancelled()) {
                throw new java.util.concurrent.CancellationException(message("loader.installer.cancelled", loaderName()));
            }
            LogService.warn("[NeoForge] " + message("neoforge.legacy.list.failed", networkError.getMessage()));
        }

        if (!modernLoaded) {
            for (String version : staleVersions) if (!NeoForgeEndpoints.isLegacyCoordinate(version)) fetched.add(version);
        }
        if (!legacyLoaded) {
            for (String version : staleVersions) if (NeoForgeEndpoints.isLegacyCoordinate(version)) fetched.add(version);
        }

        java.util.LinkedHashSet<String> unique = new java.util.LinkedHashSet<>(fetched);
        fetched = new ArrayList<>(unique);
        if (fetched.isEmpty()) {
            throw new IOException(message("neoforge.versions.failed"));
        }
        return stale.withVersions(fetched, System.currentTimeMillis());
    }

    @Override public boolean isSupported(String mcVersion) {
        return !NeoForgeVersions.filterForMinecraft(versionCache.read().versions(), mcVersion).isEmpty();
    }

    public List<String> getVersionsForMinecraft(String mcVersion) throws IOException {
        return NeoForgeVersions.filterForMinecraft(getAvailableVersions(), mcVersion);
    }

    private List<String> getVersionsForMinecraft(String mcVersion, InstallContext context) throws IOException {
        return NeoForgeVersions.filterForMinecraft(getAvailableVersions(context), mcVersion);
    }

    @Override public VersionData prepare(String mcVersion, String requestedLoaderVersion, String instanceName,
                                         InstallContext context) throws IOException {
        InstallContext operation = context == null ? MinecraftInstaller.getInstance(workDir).newContext(null) : context;
        InstallLock installLock = acquireInstallLock(operation);
        try {
        if (NeoForgeVersions.versionPrefixFor(mcVersion).isEmpty()) {
            throw new IOException(message("neoforge.unsupported", mcVersion));
        }
        String selected = requestedLoaderVersion;
        if (selected == null || selected.isBlank()) selected = readSavedLoaderVersion(instanceName);
        if (selected == null || selected.isBlank()) {
            selected = NeoForgeVersions.pickLatest(getVersionsForMinecraft(mcVersion, operation));
            if (selected == null) throw new IOException(message("neoforge.version.none", mcVersion));
        }
        if (!NeoForgeVersions.filterForMinecraft(List.of(selected), mcVersion).contains(selected)) {
            throw new IOException(message("neoforge.version.mismatch", selected, mcVersion));
        }
        String expectedProfileId = NeoForgeEndpoints.isLegacyCoordinate(selected)
                ? "1.20.1-forge-" + NeoForgeEndpoints.legacyForgeVersion(selected)
                : "neoforge-" + selected;
        File cachedProfile = getCachedProfilePath(mcVersion, selected);
        VersionData cached = readGeneratedProfile(cachedProfile, mcVersion, expectedProfileId);
        if (cached != null && areLibrariesAvailable(cached)) {
            saveLoaderVersion(instanceName, selected);
            return cached;
        }
        if (cachedProfile.isFile()) Files.deleteIfExists(cachedProfile.toPath());
        ensureVanillaFiles(mcVersion, instanceName, operation);
        String java = ensureJava(mcVersion, operation);
        File installerJar = downloadInstaller(selected, operation);
        InstallerProfile installerProfile = readInstallerProfile(installerJar);
        if (!mcVersion.equals(installerProfile.minecraftVersion)) {
            throw new IOException(message("loader.installer.game.mismatch", loaderName(), installerProfile.minecraftVersion, mcVersion));
        }
        File generated = generatedProfileFile(installerProfile.versionId);
        VersionData profile = withGeneratedProfileRollback(generated, () -> {
            installClient(installerJar, java, new File(workDir), operation);
            VersionData installedProfile = readGeneratedProfile(generated, mcVersion, installerProfile.versionId);
            if (installedProfile == null) throw new IOException(message("loader.installer.output.missing", loaderName(), installerProfile.versionId));
            downloadAndValidateLibraries(installedProfile, operation);
            if (operation.isCancelled()) throw new java.util.concurrent.CancellationException(message("loader.installer.cancelled", loaderName()));
            writeCachedProfile(generated, cachedProfile);
            return installedProfile;
        });
        if (operation.isCancelled()) throw new java.util.concurrent.CancellationException(message("loader.installer.cancelled", loaderName()));
        saveLoaderVersion(instanceName, selected);
        return profile;
        } finally {
            installLock.close();
        }
    }

    @Override public VersionData loadCachedProfile(String mcVersion, String loaderVersion) throws IOException {
        if (loaderVersion == null || loaderVersion.isBlank()) return null;
        String expectedProfileId = NeoForgeEndpoints.isLegacyCoordinate(loaderVersion)
                ? "1.20.1-forge-" + NeoForgeEndpoints.legacyForgeVersion(loaderVersion)
                : "neoforge-" + loaderVersion;
        VersionData profile = readGeneratedProfile(getCachedProfilePath(mcVersion, loaderVersion), mcVersion,
                expectedProfileId);
        return profile != null && areLibrariesAvailable(profile) ? profile : null;
    }

    @Override public String resolveLoaderVersion(String mcVersion, String instanceName) {
        String saved = readSavedLoaderVersion(instanceName);
        if (saved != null && NeoForgeEndpoints.isValidVersion(saved)
            && NeoForgeVersions.filterForMinecraft(List.of(saved), mcVersion).contains(saved)) {
            try { if (loadCachedProfile(mcVersion, saved) != null) return saved; }
            catch (IOException ignored) { }
        }
        File directory = getCachedProfilePath(mcVersion, "").getParentFile();
        File[] profiles = directory == null ? null : directory.listFiles((dir, name) ->
                (name.startsWith(mcVersion + "-neoforge-") || name.startsWith(mcVersion + "-forge-"))
                        && name.endsWith(".json"));
        if (profiles == null) return null;
        java.util.Arrays.sort(profiles, java.util.Comparator.comparingLong(File::lastModified).reversed());
        for (File file : profiles) {
            try {
                VersionData data = GSON.fromJson(Files.readString(file.toPath()), VersionData.class);
                String version = null;
                if (data != null && data.id != null && data.id.startsWith("neoforge-")) {
                    version = data.id.substring("neoforge-".length());
                } else if (data != null && data.id != null && data.id.matches("^1\\.20\\.1-forge-47\\.[0-9]+(?:\\.[0-9]+)*$")) {
                    version = data.id.replace("1.20.1-forge-", "1.20.1-");
                }
                if (version != null && NeoForgeEndpoints.isValidVersion(version)
                    && NeoForgeVersions.filterForMinecraft(List.of(version), mcVersion).contains(version)
                    && loadCachedProfile(mcVersion, version) != null) {
                    saveLoaderVersion(instanceName, version);
                    return version;
                }
            } catch (Exception error) {
                LogService.warn("[NeoForge] " + message("neoforge.profile.inspect", error.getMessage()));
            }
        }
        return null;
    }

    public File getCachedProfilePath(String mcVersion, String loaderVersion) {
        if (loaderVersion != null && !loaderVersion.isBlank() && !NeoForgeEndpoints.isValidVersion(loaderVersion)) {
            throw new IllegalArgumentException(message("neoforge.version.invalid"));
        }
        String suffix = loaderVersion == null || loaderVersion.isBlank() ? "" : "-" + loaderVersion;
        return new File(workDir, "versions" + File.separator + mcVersion + File.separator
                + mcVersion + "-neoforge" + suffix + ".json");
    }

    private File versionListCacheFile() {
        return new File(workDir, "cache" + File.separator + "neoforge-versions.json");
    }

}
