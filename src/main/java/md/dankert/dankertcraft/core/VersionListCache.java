package md.dankert.dankertcraft.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import md.dankert.dankertcraft.utils.LogService;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Shared disk, memory, TTL, and stale-fallback behavior for loader version lists. */
public final class VersionListCache {
    public static final long DEFAULT_TTL_MILLIS = 60L * 60L * 1000L;

    @FunctionalInterface
    public interface Fetcher {
        Snapshot fetch(Snapshot stale) throws IOException;
    }

    public static final class Snapshot {
        private final JsonObject document;

        private Snapshot(JsonObject document) {
            this.document = document.deepCopy();
        }

        public List<String> versions() {
            List<String> result = new ArrayList<>();
            JsonArray values = document.getAsJsonArray("versions");
            if (values != null) {
                for (JsonElement value : values) {
                    if (value.isJsonPrimitive()) result.add(value.getAsString());
                }
            }
            return Collections.unmodifiableList(result);
        }

        public long savedAt() {
            try { return document.get("savedAt").getAsLong(); }
            catch (Exception ignored) { return 0L; }
        }

        public Map<String, String> stringMap(String key) {
            Map<String, String> result = new HashMap<>();
            JsonObject values = document.getAsJsonObject(key);
            if (values != null) {
                for (Map.Entry<String, JsonElement> entry : values.entrySet()) {
                    if (entry.getValue().isJsonPrimitive()) result.put(entry.getKey(), entry.getValue().getAsString());
                }
            }
            return Collections.unmodifiableMap(result);
        }

        public Snapshot withVersions(List<String> versions, long timestamp) {
            JsonObject copy = document.deepCopy();
            copy.addProperty("savedAt", timestamp);
            JsonArray values = new JsonArray();
            versions.forEach(values::add);
            copy.add("versions", values);
            return new Snapshot(copy);
        }

        public Snapshot withStringMap(String key, Map<String, String> values) {
            JsonObject copy = document.deepCopy();
            JsonObject map = new JsonObject();
            values.forEach(map::addProperty);
            copy.add(key, map);
            return new Snapshot(copy);
        }
    }

    private final File file;
    private final long ttlMillis;
    private volatile Snapshot memory;

    public VersionListCache(File file) {
        this(file, DEFAULT_TTL_MILLIS);
    }

    VersionListCache(File file, long ttlMillis) {
        this.file = file;
        this.ttlMillis = ttlMillis;
    }

    public synchronized Snapshot read() {
        if (!file.isFile()) return empty();
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file.toPath(), StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray versions = json.getAsJsonArray("versions");
            if (versions == null) return empty();
            return new Snapshot(json);
        } catch (Exception malformed) {
            return empty();
        }
    }

    public synchronized Snapshot current() {
        return memory == null ? read() : memory;
    }

    public synchronized Snapshot load(Fetcher fetcher) throws IOException {
        long now = System.currentTimeMillis();
        Snapshot disk = read();
        Snapshot prior = memory != null && memory.savedAt() > disk.savedAt() ? memory : disk;
        if (isFresh(memory, now)) return memory;
        if (isFresh(disk, now)) {
            memory = disk;
            return disk;
        }
        try {
            Snapshot fetched = fetcher.fetch(prior);
            if (fetched == null || fetched.versions().isEmpty()) {
                throw new IOException("The version list response was empty.");
            }
            Snapshot timestamped = fetched.withVersions(fetched.versions(), System.currentTimeMillis());
            try { write(timestamped); }
            catch (IOException writeError) {
                LogService.warn("[VersionListCache] Could not persist refreshed version list: " + writeError.getMessage());
            }
            memory = timestamped;
            return timestamped;
        } catch (IOException networkError) {
            if (!prior.versions().isEmpty()) {
                LogService.warn("[VersionListCache] Refresh failed; using stale version list: " + networkError.getMessage());
                memory = prior;
                return prior;
            }
            throw networkError;
        }
    }

    public synchronized void write(Snapshot snapshot) throws IOException {
        File parent = file.getParentFile();
        if (parent != null) Files.createDirectories(parent.toPath());
        File temporary = File.createTempFile(file.getName() + "-", ".tmp", parent);
        try {
            Files.writeString(temporary.toPath(), snapshot.document.toString(), StandardCharsets.UTF_8);
            try {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }

    public boolean isFresh(Snapshot snapshot, long now) {
        if (snapshot == null || snapshot.versions().isEmpty()) return false;
        long age = now - snapshot.savedAt();
        return age >= 0 && age < ttlMillis;
    }

    private static Snapshot empty() {
        JsonObject json = new JsonObject();
        json.addProperty("savedAt", 0L);
        json.add("versions", new JsonArray());
        return new Snapshot(json);
    }
}
