package md.dankert.dankertcraft.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class VersionListCacheTest {
    @Test
    public void returnsFreshDiskCacheWithinTtlWithoutFetching() throws Exception {
        Path cacheFile = Files.createTempFile("version-list-cache", ".json");
        long savedAt = System.currentTimeMillis();
        Files.writeString(cacheFile, "{\"savedAt\":" + savedAt + ",\"versions\":[\"21.1.1\"]}");
        VersionListCache cache = new VersionListCache(cacheFile.toFile(), 60_000);
        AtomicInteger calls = new AtomicInteger();

        VersionListCache.Snapshot result = cache.load(stale -> {
            calls.incrementAndGet();
            throw new IOException("unexpected network request");
        });

        assertEquals(List.of("21.1.1"), result.versions());
        assertEquals(0, calls.get());
    }

    @Test
    public void fallsBackToStaleDiskCacheAfterRefreshFailureAndKeepsExtraData() throws Exception {
        Path cacheFile = Files.createTempFile("version-list-stale-cache", ".json");
        Files.writeString(cacheFile, "{\"savedAt\":1,\"versions\":[\"21.1.1\"],\"promotions\":{\"1.21.1-recommended\":\"21.1.1\"}}");
        VersionListCache cache = new VersionListCache(cacheFile.toFile(), 1);

        VersionListCache.Snapshot result = cache.load(stale -> {
            assertEquals(Map.of("1.21.1-recommended", "21.1.1"), stale.stringMap("promotions"));
            throw new IOException("offline");
        });

        assertEquals(List.of("21.1.1"), result.versions());
        assertTrue(result.savedAt() == 1L);
        JsonObject persisted = com.google.gson.JsonParser.parseString(Files.readString(cacheFile)).getAsJsonObject();
        assertEquals("21.1.1", persisted.getAsJsonArray("versions").get(0).getAsString());
        assertEquals("21.1.1", persisted.getAsJsonObject("promotions").get("1.21.1-recommended").getAsString());
    }

    @Test
    public void persistsSuccessfulRefreshInExistingCacheFormat() throws Exception {
        Path cacheFile = Files.createTempFile("version-list-refreshed-cache", ".json");
        VersionListCache cache = new VersionListCache(cacheFile.toFile(), 60_000);
        VersionListCache.Snapshot result = cache.load(stale -> stale
                .withVersions(List.of("21.1.2"), System.currentTimeMillis())
                .withStringMap("promotions", Map.of("1.21.1-latest", "21.1.2")));

        JsonObject persisted = com.google.gson.JsonParser.parseString(Files.readString(cacheFile)).getAsJsonObject();
        assertEquals(List.of("21.1.2"), result.versions());
        assertTrue(persisted.has("savedAt"));
        assertEquals("21.1.2", persisted.getAsJsonArray("versions").get(0).getAsString());
        assertEquals("21.1.2", persisted.getAsJsonObject("promotions").get("1.21.1-latest").getAsString());
    }
}
