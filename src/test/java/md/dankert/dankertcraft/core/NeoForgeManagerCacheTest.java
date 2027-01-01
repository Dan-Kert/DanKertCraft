package md.dankert.dankertcraft.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;

public class NeoForgeManagerCacheTest {
    @Test
    public void supportCheckUsesOnlyLocalVersionCache() throws Exception {
        Path work = Files.createTempDirectory("neoforge-cache-test");
        NeoForgeManager manager = new NeoForgeManager(work.toString());
        assertFalse(manager.isSupported("1.21.1"));

        Path cache = work.resolve("cache/neoforge-versions.json");
        Files.createDirectories(cache.getParent());
        Files.writeString(cache, "{\"savedAt\":1,\"versions\":[\"21.1.269\",\"26.1.2.130\"]}");
        assertTrue(manager.isSupported("1.21.1"));
        assertTrue(manager.isSupported("26.1.2"));
        assertFalse(manager.isSupported("1.20.1"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void cachedProfileRejectsPathTraversal() throws Exception {
        Path work = Files.createTempDirectory("neoforge-cache-path-test");
        new NeoForgeManager(work.toString()).getCachedProfilePath("1.21.1", "../../escape");
    }

    @Test
    public void loadsLegacy1201ProfileFromNeoForgeCachePath() throws Exception {
        Path work = Files.createTempDirectory("neoforge-legacy-profile-test");
        NeoForgeManager manager = new NeoForgeManager(work.toString());
        Path cache = manager.getCachedProfilePath("1.20.1", "1.20.1-47.1.106").toPath();
        Files.createDirectories(cache.getParent());
        Files.writeString(cache, "{\"id\":\"1.20.1-forge-47.1.106\",\"inheritsFrom\":\"1.20.1\","
                + "\"mainClass\":\"cpw.mods.bootstraplauncher.BootstrapLauncher\",\"libraries\":[]}");

        assertNotNull(manager.loadCachedProfile("1.20.1", "1.20.1-47.1.106"));
        assertTrue(cache.toString().contains("1.20.1-neoforge-1.20.1-47.1.106.json"));
    }
}
