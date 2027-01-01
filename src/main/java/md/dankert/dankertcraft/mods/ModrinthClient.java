package md.dankert.dankertcraft.mods;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import md.dankert.dankertcraft.utils.LogService;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Single HTTP and model boundary for the Modrinth v2 API. Call from worker threads. */
public final class ModrinthClient {
    private static final String API = "https://api.modrinth.com/v2";
    private static final String USER_AGENT = "DanKertCraft/1.0 (contact: https://github.com/Dan-Kert/DanKertCraft)";
    private static final long CACHE_TTL_MILLIS = Duration.ofMinutes(5).toMillis();
    private static final Gson GSON = new Gson();
    private static final Map<String, CachedBody> RESPONSE_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, String> AUTHOR_CACHE = new ConcurrentHashMap<>();
    private volatile HttpURLConnection activeSearchRequest;

    public static final class SearchPage {
        public int offset;
        public int limit;
        public int total_hits;
        public List<SearchHit> hits = new ArrayList<>();
    }

    /** The /search response has a different schema than /project/{id}. */
    public static final class SearchHit {
        public String project_id;
        public String slug;
        public String title;
        public String description;
        public String author;
        public String icon_url;
        public List<String> categories = new ArrayList<>();
        public List<String> display_categories = new ArrayList<>();
        public long downloads;
        public long follows;
        public String date_modified;
        public String updated;
        public String latest_version;
        public List<String> versions = new ArrayList<>();
        public String client_side;
        public String server_side;
        public String license;
        public List<String> gallery = new ArrayList<>();
        public String featured_gallery;

        public String id() { return project_id; }
    }

    public static final class SearchParsingResult {
        public final SearchPage page;
        public final int skippedHits;
        private SearchParsingResult(SearchPage page, int skippedHits) {
            this.page = page;
            this.skippedHits = skippedHits;
        }
    }

    public static final class Project {
        public String project_id;
        public String id;
        public String slug;
        public String title;
        public String description;
        public String body;
        public String icon_url;
        public String author;
        public long downloads;
        public long followers;
        public long follows;
        public String date_modified;
        public String updated;
        public String published;
        public List<String> categories = new ArrayList<>();
        public List<String> display_categories = new ArrayList<>();
        public List<String> versions = new ArrayList<>();
        public String latest_version;
        public String source_url;
        public String website_url;
        public String organization;
        public String issues_url;
        public String wiki_url;
        public String discord_url;
        public License license;
        public String client_side;
        public String server_side;
        public List<GalleryImage> gallery = new ArrayList<>();

        /** Returns the API project identifier regardless of which response field supplied it. */
        public String id() {
            if (project_id != null && !project_id.isBlank()) return project_id;
            return id == null || id.isBlank() ? null : id;
        }

        private void normalizeId() {
            String canonical = id();
            project_id = canonical;
            id = canonical;
        }
    }

    public static final class License {
        public String id;
        public String name;
        public String url;
    }

    public static final class GalleryImage {
        public String url;
        public String raw_url;
        public String title;
        public String description;
        public boolean featured;
        public int ordering;
    }

    public static final class Version {
        public String id;
        public String project_id;
        public String name;
        public String version_number;
        public String version_type;
        public String date_published;
        public List<String> game_versions = new ArrayList<>();
        public List<String> loaders = new ArrayList<>();
        public List<ModFile> files = new ArrayList<>();
        public List<Dependency> dependencies = new ArrayList<>();
    }

    public static final class ModFile {
        public String url;
        public String filename;
        public long size;
        public Map<String, String> hashes;
        public boolean primary;
    }

    public static final class Dependency {
        public String project_id;
        public String version_id;
        public String file_name;
        public String dependency_type;
    }

    private static final class CachedBody {
        final long storedAt;
        final String body;
        CachedBody(String body) { this.body = body; this.storedAt = System.currentTimeMillis(); }
    }

    public SearchPage search(String query, String gameVersion, String loader, String index,
                             int offset, int limit, List<String> categories, boolean compatibleOnly) throws IOException {
        return parseSearchPage(get(buildSearchUrl(query, gameVersion, loader, index, offset, limit, categories, compatibleOnly), true)).page;
    }

    public static String buildSearchUrl(String query, String gameVersion, String loader, String index,
                                        int offset, int limit, List<String> categories, boolean compatibleOnly) {
        List<String> facets = new ArrayList<>();
        facets.add("[\"project_type:mod\"]");
        if (loader != null && !loader.isBlank()) facets.add("[\"categories:" + loader.toLowerCase() + "\"]");
        if (compatibleOnly && gameVersion != null && !gameVersion.isBlank()) {
            facets.add("[\"versions:" + gameVersion + "\"]");
        }
        if (categories != null && !categories.isEmpty()) {
            List<String> categoryGroup = new ArrayList<>();
            for (String category : categories) categoryGroup.add("\"categories:" + category + "\"");
            facets.add("[" + String.join(",", categoryGroup) + "]");
        }
        return API + "/search?query=" + enc(query == null ? "" : query)
                + "&facets=" + enc("[" + String.join(",", facets) + "]")
                + "&index=" + enc(index == null ? "relevance" : index)
                + "&offset=" + Math.max(0, offset) + "&limit=" + Math.max(1, Math.min(100, limit));
    }

    public static SearchParsingResult parseSearchPage(String json) throws IOException {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            SearchPage page = new SearchPage();
            page.offset = intValue(root, "offset");
            page.limit = intValue(root, "limit");
            page.total_hits = intValue(root, "total_hits");
            JsonArray hits = root.has("hits") && root.get("hits").isJsonArray() ? root.getAsJsonArray("hits") : new JsonArray();
            int skipped = 0;
            for (int i = 0; i < hits.size(); i++) {
                try {
                    if (!hits.get(i).isJsonObject()) throw new IllegalStateException("hit is not an object");
                    SearchHit hit = GSON.fromJson(hits.get(i), SearchHit.class);
                    if (hit == null || hit.project_id == null || hit.project_id.isBlank()) {
                        throw new IllegalStateException("hit has no project_id");
                    }
                    page.hits.add(hit);
                } catch (RuntimeException error) {
                    skipped++;
                    LogService.warn("[ModrinthClient] Пропущен некорректный результат поиска Modrinth #" + i + ": " + error.getMessage());
                }
            }
            return new SearchParsingResult(page, skipped);
        } catch (RuntimeException error) {
            throw new IOException("Invalid Modrinth search response", error);
        }
    }

    private static int intValue(JsonObject object, String key) {
        try { return object.has(key) ? object.get(key).getAsInt() : 0; }
        catch (RuntimeException ignored) { return 0; }
    }

    public Project project(String idOrSlug) throws IOException {
        return parseProjectResponse(get(API + "/project/" + encPath(idOrSlug)));
    }

    public static Project parseProjectResponse(String json) {
        Project project = GSON.fromJson(json, Project.class);
        if (project != null) project.normalizeId();
        return project;
    }

    public String projectAuthor(Project project) {
        if (project == null) return null;
        String id = project.id();
        if (id == null || id.isBlank()) return null;
        String cached = AUTHOR_CACHE.get(id);
        if (cached != null) return cached;
        try {
            JsonArray members = JsonParser.parseString(get(API + "/project/" + encPath(id) + "/members")).getAsJsonArray();
            String first = null;
            for (int i = 0; i < members.size(); i++) {
                JsonObject member = members.get(i).getAsJsonObject();
                JsonObject user = member.has("user") && member.get("user").isJsonObject()
                        ? member.getAsJsonObject("user") : null;
                String username = user == null || !user.has("username") ? null : user.get("username").getAsString();
                if (username == null || username.isBlank()) continue;
                if (first == null) first = username;
                if ("owner".equalsIgnoreCase(member.has("role") ? member.get("role").getAsString() : "")) {
                    AUTHOR_CACHE.put(id, username);
                    return username;
                }
            }
            if (first != null) {
                AUTHOR_CACHE.put(id, first);
                return first;
            }
        } catch (Exception ignored) {
            // Some projects omit members; organization metadata is a safe fallback.
        }
        String organization = project.organization;
        if (organization != null && !organization.isBlank()) {
            try {
                JsonObject result = JsonParser.parseString(get(API + "/organization/" + encPath(organization))).getAsJsonObject();
                String name = stringValue(result, "name");
                if (name == null) name = stringValue(result, "title");
                if (name != null && !name.isBlank()) {
                    AUTHOR_CACHE.put(id, name);
                    return name;
                }
            } catch (Exception ignored) { }
        }
        return null;
    }

    private static String stringValue(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : null;
    }

    public List<Version> versions(String projectId, String gameVersion, String loader) throws IOException {
        String url = API + "/project/" + encPath(projectId) + "/version";
        if (gameVersion != null && !gameVersion.isBlank()) url += "?game_versions=" + enc("[\"" + gameVersion + "\"]");
        if (loader != null && !loader.isBlank()) url += (url.contains("?") ? "&" : "?") + "loaders=" + enc("[\"" + loader.toLowerCase() + "\"]");
        JsonArray array = JsonParser.parseString(get(url)).getAsJsonArray();
        List<Version> result = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) result.add(GSON.fromJson(array.get(i), Version.class));
        return result;
    }

    public Version version(String versionId) throws IOException {
        return GSON.fromJson(get(API + "/version/" + encPath(versionId)), Version.class);
    }

    public Version versionFile(String hash, String algorithm) throws IOException {
        return GSON.fromJson(get(API + "/version_file/" + encPath(hash) + "?algorithm=" + enc(algorithm)), Version.class);
    }

    public Version updateVersion(String hash, String algorithm, String gameVersion, String loader) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("hash", hash);
        body.addProperty("algorithm", algorithm);
        body.add("loaders", GSON.toJsonTree(List.of(loader.toLowerCase())));
        body.add("game_versions", GSON.toJsonTree(List.of(gameVersion)));
        return GSON.fromJson(post(API + "/version_files/update", body.toString()), Version.class);
    }

    private String get(String url) throws IOException {
        return get(url, false);
    }

    private String get(String url, boolean search) throws IOException {
        CachedBody cached = RESPONSE_CACHE.get(url);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.storedAt < CACHE_TTL_MILLIS) return cached.body;
        String response = request(url, null, search);
        RESPONSE_CACHE.put(url, new CachedBody(response));
        RESPONSE_CACHE.entrySet().removeIf(entry -> now - entry.getValue().storedAt > CACHE_TTL_MILLIS);
        return response;
    }

    private String post(String url, String json) throws IOException {
        return request(url, json, false);
    }

    private String request(String address, String requestBody, boolean search) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(address).openConnection();
                if (search) activeSearchRequest = connection;
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(20000);
                connection.setRequestProperty("User-Agent", USER_AGENT);
                connection.setRequestProperty("Accept", "application/json");
                if (requestBody != null) {
                    connection.setRequestMethod("POST");
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    connection.getOutputStream().write(requestBody.getBytes(StandardCharsets.UTF_8));
                }
                int status = connection.getResponseCode();
                if (status == 429 && attempt == 0) {
                    long waitSeconds = parseRetryAfter(connection.getHeaderField("Retry-After"));
                    connection.disconnect();
                    sleep(waitSeconds);
                    continue;
                }
                if (status < 200 || status >= 300) throw new IOException("Modrinth HTTP " + status + " for " + address);
                try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    input.transferTo(output);
                    return output.toString(StandardCharsets.UTF_8);
                }
            } catch (IOException error) {
                last = error;
                if (attempt == 1) break;
                sleep(1);
            } finally {
                if (connection != null) {
                    if (search && activeSearchRequest == connection) activeSearchRequest = null;
                    connection.disconnect();
                }
            }
        }
        throw last == null ? new IOException("Modrinth request failed") : last;
    }

    public void cancelSearch() {
        HttpURLConnection request = activeSearchRequest;
        if (request != null) request.disconnect();
    }

    private static long parseRetryAfter(String value) {
        try { return Math.max(1, Math.min(10, Long.parseLong(value))); }
        catch (Exception ignored) { return 2; }
    }

    private static void sleep(long seconds) throws IOException {
        try { Thread.sleep(seconds * 1000L); }
        catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException("Modrinth request interrupted", error);
        }
    }

    private static String enc(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private static String encPath(String value) { return value == null ? "" : value.replace("/", ""); }
}
