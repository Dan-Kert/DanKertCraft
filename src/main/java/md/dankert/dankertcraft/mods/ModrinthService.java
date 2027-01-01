package md.dankert.dankertcraft.mods;

import java.util.ArrayList;
import java.util.List;

/** Compatibility facade for legacy Modrinth UI call sites. Network behavior lives in ModrinthClient. */
public final class ModrinthService {
    private static final ModrinthClient CLIENT = new ModrinthClient();

    public static final class ModHit {
        public String project_id;
        public String title;
        public String description;
        public String icon_url;
        public String author;
    }

    public static final class ModInfo {
        public String id;
        public String name;
        public String description;
        public String author;
        public String version;
        public String downloadUrl;
        public String imageUrl;
        public String projectUrl;
        public List<String> gameVersions = new ArrayList<>();
        public String loaders;
        public long downloads;

        @Override public String toString() { return name + " (" + downloads + " скачиваний)"; }
    }

    public static List<ModHit> searchMods(String query, String gameVersion, String loader) {
        try {
            ModrinthClient.SearchPage page = CLIENT.search(query, gameVersion, loader, "relevance", 0, 20, null, true);
            List<ModHit> hits = new ArrayList<>();
            if (page != null && page.hits != null) for (ModrinthClient.SearchHit project : page.hits) hits.add(toHit(project));
            return hits;
        } catch (Exception ignored) { return new ArrayList<>(); }
    }

    public static String getBestDownloadLink(String projectId, String gameVersion, String loader) {
        return getLatestDownloadUrl(projectId, gameVersion, loader);
    }

    public static List<ModInfo> searchModsAdvanced(String query, String gameVersion, String loader) throws Exception {
        ModrinthClient.SearchPage page = CLIENT.search(query, gameVersion, loader, "relevance", 0, 20, null, true);
        List<ModInfo> results = new ArrayList<>();
        if (page != null && page.hits != null) for (ModrinthClient.SearchHit project : page.hits) results.add(toInfo(project));
        return results;
    }

    public static String getLatestDownloadUrl(String projectId, String gameVersion, String loader) {
        try {
            for (ModrinthClient.Version version : CLIENT.versions(projectId, gameVersion, loader)) {
                if (version.files == null || version.files.isEmpty()) continue;
                ModrinthClient.ModFile file = version.files.stream().filter(item -> item.primary).findFirst().orElse(version.files.get(0));
                return file.url;
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static ModHit toHit(ModrinthClient.SearchHit project) {
        ModHit hit = new ModHit();
        hit.project_id = project.project_id;
        hit.title = project.title;
        hit.description = project.description;
        hit.icon_url = project.icon_url;
        hit.author = project.author;
        return hit;
    }

    private static ModInfo toInfo(ModrinthClient.SearchHit project) {
        ModInfo info = new ModInfo();
        info.id = project.project_id;
        info.name = project.title;
        info.description = project.description;
        info.author = project.author;
        info.imageUrl = project.icon_url;
        info.projectUrl = "https://modrinth.com/mod/" + (project.slug == null ? info.id : project.slug);
        info.downloads = project.downloads;
        return info;
    }
}
