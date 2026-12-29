package md.dankert.dankertcraft.mods;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/** Executable smoke check for the distinct /search DTO and exact catalog URL facets. */
public final class ModrinthClientSearchParsingCheck {
    private ModrinthClientSearchParsingCheck() { }

    public static void main(String[] args) throws Exception {
        String sample = """
                {"offset":0,"limit":20,"total_hits":1,"hits":[{
                  "project_id":"xaeros-minimap-id","slug":"xaeros-minimap","title":"Xaero's Minimap",
                  "description":"A minimap mod","author":"Xaero","icon_url":"https://cdn.example/icon.png",
                  "categories":["fabric","adventure"],"display_categories":["Adventure"],"downloads":12345,
                  "follows":321,"date_modified":"2026-01-02T03:04:05Z","latest_version":"v1",
                  "versions":["v1"],"client_side":"required","server_side":"optional",
                  "license":"MIT","gallery":["https://cdn.example/gallery.png"],
                  "featured_gallery":"https://cdn.example/featured.png","unknown_future_field":{"x":1}
                                },{
                                    "project_id":"broken-hit","title":"Broken shape","license":{"id":"MIT"},
                                    "gallery":[{"url":"https://cdn.example/broken.png"}]
                                }]}
                """;
        ModrinthClient.SearchParsingResult parsed = ModrinthClient.parseSearchPage(sample);
        if (parsed.page.hits.size() != 1) throw new AssertionError("Expected one valid hit");
        if (parsed.skippedHits != 1) throw new AssertionError("Malformed hits must be skipped individually");
        ModrinthClient.SearchHit hit = parsed.page.hits.get(0);
        if (!"MIT".equals(hit.license)) throw new AssertionError("Search license must remain a string");
        if (hit.gallery.size() != 1 || !hit.gallery.get(0).endsWith("gallery.png")) {
            throw new AssertionError("Search gallery must parse as string URLs");
        }
        if (hit.follows != 321) throw new AssertionError("Search followers field is named follows");

        ModrinthClient.Project normalized = ModrinthClient.parseProjectResponse("{\"id\":\"canonical-id\",\"slug\":\"sample\"}");
        if (!"canonical-id".equals(normalized.id()) || !"canonical-id".equals(normalized.project_id)) {
            throw new AssertionError("Project id must normalize to the canonical ID field");
        }

        String url = ModrinthClient.buildSearchUrl("Xaero's Minimap", "26.3", "fabric", "downloads", 40, 20, null, true);
        String facets = URLDecoder.decode(url.substring(url.indexOf("facets=") + 7, url.indexOf("&index=")), StandardCharsets.UTF_8);
        if (!"[[\"project_type:mod\"],[\"categories:fabric\"],[\"versions:26.3\"]]".equals(facets)) {
            throw new AssertionError("Unexpected facets: " + facets);
        }
        if (!url.contains("offset=40&limit=20") || !url.contains("index=downloads")) {
            throw new AssertionError("Pagination or sorting missing from URL: " + url);
        }
        System.out.println("Modrinth search DTO and URL facets: OK");

        if (args.length > 0 && "--network".equals(args[0])) runLiveChecks();
    }

    private static void runLiveChecks() throws Exception {
        ModrinthClient client = new ModrinthClient();
        ModrinthClient.SearchPage xaero = client.search("Xaero's Minimap", "26.3", "fabric", "relevance", 0, 20, null, true);
        boolean found = xaero.hits.stream().anyMatch(hit -> "xaeros-minimap".equals(hit.slug));
        if (!found) throw new AssertionError("Xaero's Minimap not returned for Fabric 26.3");

        ModrinthClient.SearchPage popular = client.search("", "26.3", "fabric", "downloads", 20, 20, null, false);
        ModrinthClient.SearchPage categorized = client.search("", "26.3", "fabric", "downloads", 0, 20,
                java.util.List.of("utility"), false);
        if (popular.hits.isEmpty() || categorized.hits.isEmpty()) throw new AssertionError("Expected live catalog results");

        ModrinthClient.Project project = client.project("xaeros-minimap");
        String id = project.project_id == null ? project.id : project.project_id;
        if (client.versions(id, "26.3", "fabric").isEmpty()) throw new AssertionError("No live compatible Xaero version");
        System.out.println("Live Modrinth search, empty query, category+sort, offset, details and versions: OK");
    }
}
