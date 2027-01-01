package md.dankert.dankertcraft.core;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import md.dankert.dankertcraft.utils.LogService;
import md.dankert.dankertcraft.utils.NetworkService;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Modern Forge installer manager (Minecraft 1.13.2 and newer). */
public class ForgeManager extends InstallerLoaderManager {
    private static final Gson GSON = new Gson();
    private static final Pattern XML_VERSION = Pattern.compile("<version>\\s*([^<]+?)\\s*</version>");
    private final VersionListCache versionCache;

    public ForgeManager(String workDir) {
        super(workDir);
        versionCache = new VersionListCache(versionListCacheFile());
    }

    @Override public LoaderType type() { return LoaderType.FORGE; }
    @Override protected String loaderName() { return LoaderType.FORGE.displayName(); }
    @Override protected String installerHost() { return ForgeEndpoints.METADATA_HOST; }
    @Override protected String installerUrl(String coordinate) { return ForgeEndpoints.installer(coordinate); }
    @Override protected String installerSha1Url(String coordinate) { return ForgeEndpoints.installerSha1(coordinate); }
    @Override protected String installerFileName(String coordinate) { return "forge-" + coordinate + "-installer.jar"; }
    @Override protected String profileIdPrefix() { return "-forge-"; }

    public List<String> getAvailableVersions() throws IOException {
        return getAvailableVersions(null);
    }

    private synchronized List<String> getAvailableVersions(InstallContext context) throws IOException {
        VersionListCache.Snapshot snapshot = versionCache.load(stale -> {
            List<String> metadata;
            try {
                String xml = NetworkService.downloadToStringOnHost(ForgeEndpoints.METADATA, context, ForgeEndpoints.METADATA_HOST);
                metadata = parseMetadata(xml);
                if (metadata.isEmpty()) throw new IOException(message("forge.metadata.empty"));
            } catch (Exception networkError) {
                if (context != null && context.isCancelled()) {
                    throw new java.util.concurrent.CancellationException(message("loader.installer.cancelled", loaderName()));
                }
                throw new IOException(message("forge.metadata.failed"), networkError);
            }
            Map<String, String> promotions = Map.of();
            try {
                String json = NetworkService.downloadToStringOnHost(ForgeEndpoints.PROMOTIONS, context, ForgeEndpoints.PROMOTIONS_HOST);
                JsonObject root = JsonParser.parseString(json).getAsJsonObject();
                JsonObject promoValues = root.getAsJsonObject("promos");
                if (promoValues != null) {
                    java.util.HashMap<String, String> read = new java.util.HashMap<>();
                    for (Map.Entry<String, com.google.gson.JsonElement> entry : promoValues.entrySet()) {
                        if (entry.getValue().isJsonPrimitive()) read.put(entry.getKey(), entry.getValue().getAsString());
                    }
                    promotions = Map.copyOf(read);
                }
            } catch (Exception promotionsError) {
                if (context != null && context.isCancelled()) {
                    throw new java.util.concurrent.CancellationException(message("loader.installer.cancelled", loaderName()));
                }
                LogService.warn("[Forge] " + message("forge.promotions.failed", promotionsError.getMessage()));
                promotions = stale.stringMap("promotions");
            }
            return stale.withVersions(metadata, System.currentTimeMillis()).withStringMap("promotions", promotions);
        });
        return new ArrayList<>(snapshot.versions());
    }

    public Map<String, String> getPromotions() throws IOException {
        return getPromotions(null);
    }

    private Map<String, String> getPromotions(InstallContext context) throws IOException {
        getAvailableVersions(context);
        return versionCache.current().stringMap("promotions");
    }

    public List<String> getVersionsForMinecraft(String mcVersion) throws IOException {
        return ForgeVersions.filterForMinecraft(getAvailableVersions(), mcVersion);
    }

    private List<String> getVersionsForMinecraft(String mcVersion, InstallContext context) throws IOException {
        return ForgeVersions.filterForMinecraft(getAvailableVersions(context), mcVersion);
    }

    @Override public boolean isSupported(String mcVersion) {
        return ForgeVersions.isSupportedMinecraft(mcVersion)
                && !ForgeVersions.filterForMinecraft(versionCache.read().versions(), mcVersion).isEmpty();
    }

    @Override public VersionData prepare(String mcVersion, String requestedLoaderVersion, String instanceName,
                                         InstallContext context) throws IOException {
        InstallContext operation = context == null ? MinecraftInstaller.getInstance(workDir).newContext(null) : context;
        InstallLock installLock = acquireInstallLock(operation);
        try {
        if (!ForgeVersions.isSupportedMinecraft(mcVersion)) {
            throw new IOException(message("forge.unsupported", mcVersion, ForgeEndpoints.MIN_SUPPORTED_MC));
        }
        List<String> candidates = getVersionsForMinecraft(mcVersion, operation);
        String selected = resolveRequestedVersion(mcVersion, requestedLoaderVersion, candidates);
        if (requestedLoaderVersion != null && !requestedLoaderVersion.isBlank() && selected == null) {
            throw new IOException(message("forge.version.mismatch", requestedLoaderVersion, mcVersion));
        }
        if (selected == null) selected = resolveRequestedVersion(mcVersion, readSavedLoaderVersion(instanceName), candidates);
        if (selected == null) selected = forgeVersionOf(ForgeVersions.pickVersion(mcVersion, candidates, getPromotions(operation)));
        if (selected == null) throw new IOException(message("forge.version.none", mcVersion));

        File cachedProfile = getCachedProfilePath(mcVersion, selected);
        VersionData cached = readCachedProfile(cachedProfile, mcVersion, selected);
        if (cached != null && areLibrariesAvailable(cached)) {
            saveLoaderVersion(instanceName, selected);
            return cached;
        }
        if (cachedProfile.isFile()) Files.deleteIfExists(cachedProfile.toPath());
        ensureVanillaFiles(mcVersion, instanceName, operation);
        String java = ensureJava(mcVersion, operation);
        File installerJar = downloadInstaller(mcVersion + "-" + selected, operation);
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
        String forgeVersion = loaderVersion != null && loaderVersion.matches("\\d+(?:\\.\\d+)*")
            ? loaderVersion : forgeVersionOf(resolveRequestedVersion(mcVersion, loaderVersion,
                ForgeVersions.filterForMinecraft(versionCache.read().versions(), mcVersion)));
        if (forgeVersion == null) return null;
        VersionData profile = readCachedProfile(getCachedProfilePath(mcVersion, forgeVersion), mcVersion, forgeVersion);
        return profile != null && areLibrariesAvailable(profile) ? profile : null;
    }

    @Override public String resolveLoaderVersion(String mcVersion, String instanceName) {
        if (!ForgeVersions.isSupportedMinecraft(mcVersion)) return null;
        String saved = readSavedLoaderVersion(instanceName);
        String candidate = resolveRequestedVersion(mcVersion, saved,
            ForgeVersions.filterForMinecraft(versionCache.read().versions(), mcVersion));
        if (candidate != null) {
            String resolved = forgeVersionOf(candidate);
            try { if (loadCachedProfile(mcVersion, resolved) != null) return resolved; }
            catch (IOException ignored) { }
        }
        if (saved != null && saved.matches("\\d+(?:\\.\\d+)*")) {
            try {
                if (loadCachedProfile(mcVersion, saved) != null) return saved;
            } catch (IOException ignored) { }
        }
        File directory = getCachedProfilePath(mcVersion, "").getParentFile();
        File[] profiles = directory == null ? null : directory.listFiles((dir, name) ->
                name.startsWith(mcVersion + "-forge-") && name.endsWith(".json"));
        if (profiles == null) return null;
        java.util.Arrays.sort(profiles, java.util.Comparator.comparingLong(File::lastModified).reversed());
        for (File file : profiles) {
            try {
                VersionData profile = GSON.fromJson(Files.readString(file.toPath()), VersionData.class);
                String version = profile == null ? null : forgeVersionFromProfileId(profile.id, mcVersion);
                if (version != null && loadCachedProfile(mcVersion, version) != null) {
                    saveLoaderVersion(instanceName, version);
                    return version;
                }
            } catch (Exception error) {
                LogService.warn("[Forge] " + message("forge.profile.inspect", error.getMessage()));
            }
        }
        return null;
    }

    public File getCachedProfilePath(String mcVersion, String forgeVersion) {
        if (!ForgeVersions.isSupportedMinecraft(mcVersion)) {
            throw new IllegalArgumentException(message("forge.mc.version.invalid"));
        }
        if (forgeVersion != null && !forgeVersion.isBlank() && !forgeVersion.matches("\\d+(?:\\.\\d+)*")) {
            throw new IllegalArgumentException(message("forge.version.invalid"));
        }
        String suffix = forgeVersion == null || forgeVersion.isBlank() ? "" : "-" + forgeVersion;
        return new File(workDir, "versions" + File.separator + mcVersion + File.separator
                + mcVersion + "-forge" + suffix + ".json");
    }

    private List<String> parseMetadata(String xml) {
        List<String> versions = new ArrayList<>();
        Matcher matcher = XML_VERSION.matcher(xml);
        while (matcher.find()) {
            String version = matcher.group(1).trim();
            if (ForgeVersions.parse(version) != null) versions.add(version);
        }
        return versions;
    }

    private VersionData readCachedProfile(File file, String mcVersion, String forgeVersion) throws IOException {
        if (!file.isFile()) return null;
        try {
            VersionData profile = GSON.fromJson(Files.readString(file.toPath()), VersionData.class);
            if (profile == null || !mcVersion.equals(profile.inheritsFrom) || profile.mainClass == null
                    || profile.mainClass.isBlank() || profile.libraries == null
                    || !forgeVersion.equals(forgeVersionFromProfileId(profile.id, mcVersion))) return null;
            return profile;
        } catch (Exception malformed) {
            LogService.warn("[Forge] " + message("forge.profile.invalid", file.getName()));
            return null;
        }
    }

    private String resolveRequestedVersion(String mcVersion, String value, List<String> candidates) {
        if (value == null || value.isBlank()) return null;
        ForgeVersions.Entry entry = ForgeVersions.parse(value);
        if (entry != null && mcVersion.equals(entry.minecraftVersion) && candidates.contains(entry.coordinate)) return entry.coordinate;
        String suffix = "-" + value.trim();
        for (String candidate : candidates) if (candidate.startsWith(mcVersion + "-") && candidate.endsWith(suffix)) return candidate;
        return null;
    }

    private String forgeVersionOf(String coordinate) {
        ForgeVersions.Entry entry = ForgeVersions.parse(coordinate);
        return entry == null ? null : entry.forgeVersion;
    }

    private String forgeVersionFromProfileId(String profileId, String mcVersion) {
        if (profileId == null || !profileId.startsWith(mcVersion + "-forge-")) return null;
        String version = profileId.substring((mcVersion + "-forge-").length());
        return version.matches("\\d+(?:\\.\\d+)*") ? version : null;
    }

    private File versionListCacheFile() {
        return new File(workDir, "cache" + File.separator + "forge-versions.json");
    }
}
