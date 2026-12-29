package md.dankert.dankertcraft.mods;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import md.dankert.dankertcraft.mods.ModrinthClient.Dependency;
import md.dankert.dankertcraft.mods.ModrinthClient.ModFile;
import md.dankert.dankertcraft.mods.ModrinthClient.Project;
import md.dankert.dankertcraft.mods.ModrinthClient.Version;
import md.dankert.dankertcraft.utils.NetworkService;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipFile;

/** Resolves Modrinth requirements and tracks dependency ownership in the mods directory. */
public final class DependencyResolver {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int MAX_DEPTH = 5;
    private final File modsDirectory;
    private final File metadataFile;
    private final ModrinthClient client;
    private final Map<String, InstalledMod> installed = new LinkedHashMap<>();
    private final Map<String, String> installedPathByProject = new HashMap<>();

    public static final class InstalledMod {
        public String project_id;
        public String version_id;
        public String mod_id;
        public String mod_version;
        public String filename;
        public boolean installedAsDependency;
        public List<String> requiredBy = new ArrayList<>();
        public String sha1;
        public String sha512;
    }

    public static final class ResolvedMod {
        public Project project;
        public Version version;
        public ModFile file;
        public boolean dependency;
        public final Set<String> requiredBy = new LinkedHashSet<>();
        public final List<ResolvedMod> requiredDependencies = new ArrayList<>();
    }

    public static final class Resolution {
        public final List<ResolvedMod> required = new ArrayList<>();
        public final List<ResolvedMod> optional = new ArrayList<>();
        public final List<String> incompatible = new ArrayList<>();
    }

    public DependencyResolver(File modsDirectory, ModrinthClient client) {
        this.modsDirectory = modsDirectory;
        this.metadataFile = new File(modsDirectory, ".dankert-mods.json");
        this.client = client;
        readMetadata();
    }

    public Resolution resolve(String projectId, String versionId, String gameVersion, String loader) throws IOException {
        projectId = normalizeId(projectId);
        if (projectId == null) throw new IOException("Modrinth project ID is missing");
        refreshInstalledHashMappings();
        Resolution resolution = new Resolution();
        Set<String> visited = new HashSet<>();
        Map<String, ResolvedMod> resolvedByProject = new HashMap<>();
        Version selected = selectVersion(projectId, versionId, gameVersion, loader);
        Project root = client.project(projectId);
        if (!installedPathByProject.containsKey(projectId)) resolution.required.add(resolved(root, selected, false));
        visited.add(projectId);
        walk(selected, projectId, gameVersion, loader, 1, visited, resolvedByProject, resolution);
        return resolution;
    }

    public void addInstalled(ResolvedMod mod, String filename, boolean asDependency) {
        if (mod == null || mod.project == null || mod.file == null) return;
        String canonicalId = projectId(mod.project);
        if (canonicalId == null) return;
        InstalledMod entry = new InstalledMod();
        entry.project_id = canonicalId;
        entry.version_id = mod.version == null ? null : mod.version.id;
        entry.filename = filename;
        entry.installedAsDependency = asDependency || mod.dependency;
        entry.requiredBy = new ArrayList<>(mod.requiredBy);
        entry.sha1 = hash(mod.file, "sha1");
        entry.sha512 = hash(mod.file, "sha512");
        installed.put(entry.project_id, entry);
        installedPathByProject.put(entry.project_id, filename);
        saveMetadata();
    }

    public void mergeInstalledDependencies(Resolution resolution) {
        for (ResolvedMod mod : resolution.required) {
            InstalledMod present = installed.get(projectId(mod.project));
            if (present != null) {
                present.requiredBy.addAll(mod.requiredBy);
                present.requiredBy = new ArrayList<>(new LinkedHashSet<>(present.requiredBy));
            }
        }
        saveMetadata();
    }

    public InstalledMod getInstalled(String projectId) { return installed.get(projectId); }
    public List<InstalledMod> getInstalledMods() { return new ArrayList<>(installed.values()); }
    public InstalledMod getInstalledByFilename(String filename) {
        return installed.values().stream().filter(item -> filename.equals(item.filename)).findFirst().orElse(null);
    }

    public void syncInstalledFiles() throws IOException {
        File[] files = modsDirectory.listFiles((dir, name) -> name.toLowerCase().endsWith(".jar"));
        if (files == null) return;
        for (File file : files) {
            if (getInstalledByFilename(file.getName()) != null) continue;
            for (String algorithm : List.of("SHA-1", "SHA-512")) {
                String value = NetworkService.calculateHash(file, algorithm);
                try {
                    Version version = client.versionFile(value, algorithm.equals("SHA-1") ? "sha1" : "sha512");
                    if (version != null && version.project_id != null && !version.project_id.isBlank()) {
                        InstalledMod item = new InstalledMod();
                        item.project_id = version.project_id.trim();
                        item.version_id = version.id;
                        item.filename = file.getName();
                        item.sha1 = algorithm.equals("SHA-1") ? value : null;
                        item.sha512 = algorithm.equals("SHA-512") ? value : null;
                        installed.put(item.project_id, item);
                        installedPathByProject.put(item.project_id, item.filename);
                        break;
                    }
                } catch (IOException ignored) { }
            }
        }
        saveMetadata();
    }

    public List<InstalledMod> removeRequirement(String projectId) {
        List<InstalledMod> orphaned = new ArrayList<>();
        for (InstalledMod item : installed.values()) {
            if (item.requiredBy == null) continue;
            item.requiredBy.remove(projectId);
            if (item.installedAsDependency && item.requiredBy.isEmpty()) orphaned.add(item);
        }
        saveMetadata();
        return orphaned;
    }

    public void removeInstalled(String projectId) {
        installed.remove(projectId);
        installedPathByProject.remove(projectId);
        saveMetadata();
    }

    public void renameInstalled(String projectId, String filename) {
        InstalledMod item = installed.get(projectId);
        if (item != null) {
            item.filename = filename;
            if (filename.endsWith(".disabled")) installedPathByProject.remove(projectId);
            else installedPathByProject.put(projectId, filename);
            saveMetadata();
        }
    }

    public void registerManual(String filename, String modId, String modVersion, String sha1, String sha512) {
        if (filename == null || filename.isBlank()) return;
        InstalledMod item = new InstalledMod();
        item.mod_id = modId;
        item.mod_version = modVersion;
        item.project_id = "local:" + (modId == null || modId.isBlank() ? filename : modId);
        item.filename = filename;
        item.sha1 = sha1;
        item.sha512 = sha512;
        installed.put(item.project_id, item);
        if (!filename.endsWith(".disabled")) installedPathByProject.put(item.project_id, filename);
        saveMetadata();
    }

    public Version selectVersion(String projectId, String requestedVersionId, String gameVersion, String loader) throws IOException {
        List<Version> compatible = client.versions(projectId, gameVersion, loader);
        if (requestedVersionId != null && !requestedVersionId.isBlank()) {
            for (Version version : compatible) if (requestedVersionId.equals(version.id)) return version;
            Version exact = client.version(requestedVersionId);
            if (!isCompatible(exact, gameVersion, loader)) throw new IOException("Requested Modrinth version is incompatible: " + requestedVersionId);
            return exact;
        }
        return compatible.stream().sorted(Comparator
                .comparingInt((Version v) -> "release".equalsIgnoreCase(v.version_type) ? 0 : "beta".equalsIgnoreCase(v.version_type) ? 1 : 2)
                .thenComparing((Version v) -> v.date_published == null ? "" : v.date_published, Comparator.reverseOrder()))
            .findFirst().orElseThrow(() -> new IOException("No compatible Modrinth version for " + projectId));
    }

    public String findProjectForModId(String modId) throws IOException {
        try {
            Project direct = client.project(modId);
            if (direct != null && projectId(direct) != null) return projectId(direct);
        } catch (IOException ignored) { }
        ModrinthClient.SearchPage page = client.search(modId, null, null, "relevance", 0, 20, null, false);
        if (page == null || page.hits == null) return null;
        for (ModrinthClient.SearchHit project : page.hits) {
            if (modId.equalsIgnoreCase(project.slug) || modId.equalsIgnoreCase(project.project_id)) return project.project_id;
        }
        return null;
    }

    private void walk(Version version, String requiredBy, String gameVersion, String loader, int depth,
                      Set<String> visited, Map<String, ResolvedMod> resolvedByProject,
                      Resolution result) throws IOException {
        if (version.dependencies == null) return;
        for (Dependency dependency : version.dependencies) {
            String type = dependency.dependency_type == null ? "" : dependency.dependency_type.toLowerCase();
            String id = normalizeId(dependency.project_id);
            if (id == null && dependency.version_id != null && !dependency.version_id.isBlank()) {
                try { id = normalizeId(client.version(dependency.version_id).project_id); }
                catch (IOException ignored) { }
            }
            if ("incompatible".equals(type)) {
                result.incompatible.add(id == null ? dependency.file_name : id);
                continue;
            }
            if ("optional".equals(type)) {
                if (id == null || id.isBlank()) continue;
                ResolvedMod optional = createResolved(id, dependency.version_id, gameVersion, loader, true);
                if (optional != null) {
                    result.optional.add(optional);
                    Set<String> optionalVisited = new HashSet<>();
                    optionalVisited.add(id);
                    Resolution optionalResolution = new Resolution();
                    walk(optional.version, requiredBy, gameVersion, loader, depth + 1,
                            optionalVisited, new HashMap<>(), optionalResolution);
                    optional.requiredDependencies.addAll(optionalResolution.required);
                }
                continue;
            }
            if (!"required".equals(type) || id == null || id.isBlank()) continue;
            if (installedPathByProject.containsKey(id)) {
                InstalledMod existing = installed.get(id);
                if (existing != null) existing.requiredBy.add(requiredBy);
                continue;
            }
            ResolvedMod alreadyResolved = resolvedByProject.get(id);
            if (alreadyResolved != null) {
                alreadyResolved.requiredBy.add(requiredBy);
                continue;
            }
            if (depth > MAX_DEPTH || !visited.add(id)) continue;
            ResolvedMod mod = createResolved(id, dependency.version_id, gameVersion, loader, true);
            if (mod == null) continue;
            mod.requiredBy.add(requiredBy);
            result.required.add(mod);
            resolvedByProject.put(id, mod);
            walk(mod.version, id, gameVersion, loader, depth + 1, visited, resolvedByProject, result);
        }
        saveMetadata();
    }

    private ResolvedMod createResolved(String id, String versionId, String gameVersion, String loader, boolean required) throws IOException {
        Version version = selectVersion(id, versionId, gameVersion, loader);
        Project project = client.project(id);
        ResolvedMod resolved = resolved(project, version, required);
        return resolved;
    }

    private static ResolvedMod resolved(Project project, Version version, boolean dependency) throws IOException {
        if (version.files == null || version.files.isEmpty()) throw new IOException("No downloadable file for " + projectId(project));
        ResolvedMod result = new ResolvedMod();
        result.project = project;
        result.version = version;
        result.file = version.files.stream().filter(file -> file.primary).findFirst().orElse(version.files.get(0));
        result.dependency = dependency;
        return result;
    }

    private static boolean isCompatible(Version version, String gameVersion, String loader) {
        return version != null && (version.game_versions == null || version.game_versions.contains(gameVersion))
                && (version.loaders == null || version.loaders.stream().anyMatch(value -> value.equalsIgnoreCase(loader)));
    }

    private void refreshInstalledHashMappings() throws IOException {
        File[] files = modsDirectory.listFiles((dir, name) -> name.endsWith(".jar") && !name.endsWith(".disabled.jar"));
        if (files == null) return;
        for (File file : files) {
            boolean known = installed.values().stream().anyMatch(entry -> file.getName().equals(entry.filename));
            if (known) continue;
            for (String algorithm : List.of("SHA-1", "SHA-512")) {
                String value = NetworkService.calculateHash(file, algorithm);
                try {
                    Version version = client.versionFile(value, algorithm.equals("SHA-1") ? "sha1" : "sha512");
                    if (version != null && normalizeId(version.project_id) != null) {
                        InstalledMod item = new InstalledMod();
                        item.project_id = normalizeId(version.project_id);
                        item.version_id = version.id;
                        item.filename = file.getName();
                        item.sha1 = algorithm.equals("SHA-1") ? value : null;
                        item.sha512 = algorithm.equals("SHA-512") ? value : null;
                        installed.put(item.project_id, item);
                        installedPathByProject.put(item.project_id, file.getName());
                        break;
                    }
                } catch (IOException ignored) { }
            }
        }
        saveMetadata();
    }

    private void readMetadata() {
        try {
            if (!metadataFile.isFile()) return;
            Type type = new TypeToken<Map<String, InstalledMod>>() { }.getType();
            Map<String, InstalledMod> loaded = GSON.fromJson(Files.readString(metadataFile.toPath()), type);
            if (loaded == null) return;
            for (Map.Entry<String, InstalledMod> entry : loaded.entrySet()) {
                InstalledMod item = entry.getValue();
                if (item == null) continue;
                String id = normalizeId(item.project_id);
                if (id == null) id = normalizeId(entry.getKey());
                if (id == null) continue;
                item.project_id = id;
                installed.put(id, item);
                if (item.filename == null || item.filename.endsWith(".disabled")) continue;
                if (new File(modsDirectory, item.filename).isFile()) installedPathByProject.put(id, item.filename);
            }
        } catch (Exception ignored) { }
    }

    private void saveMetadata() {
        try {
            Files.createDirectories(modsDirectory.toPath());
            File tmp = new File(metadataFile.getParentFile(), metadataFile.getName() + ".tmp");
            Files.writeString(tmp.toPath(), GSON.toJson(installed));
            Files.move(tmp.toPath(), metadataFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception ignored) { }
    }

    private static String hash(ModFile file, String name) {
        return file.hashes == null ? null : file.hashes.get(name);
    }

    private static String projectId(Project project) {
        return project == null ? null : normalizeId(project.id());
    }

    private static String normalizeId(String id) {
        return id == null || id.isBlank() ? null : id.trim();
    }
}
