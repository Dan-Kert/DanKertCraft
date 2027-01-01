package md.dankert.dankertcraft.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;

public class ForgeManagerCacheTest {
    @Test
    public void supportCheckUsesOnlyLocalVersionCacheAndMinimumVersion() throws Exception {
        Path work = Files.createTempDirectory("forge-cache-test");
        ForgeManager manager = new ForgeManager(work.toString());
        assertFalse(manager.isSupported("1.20.1"));

        Path cache = work.resolve("cache/forge-versions.json");
        Files.createDirectories(cache.getParent());
        Files.writeString(cache, "{\"savedAt\":1,\"versions\":[\"1.12.2-14.23.5.2860\",\"1.20.1-47.4.32\",\"26.3-66.1.14\"]}");
        assertTrue(manager.isSupported("1.20.1"));
        assertTrue(manager.isSupported("26.3"));
        assertFalse(manager.isSupported("1.12.2"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void cachedProfileRejectsPathTraversal() throws Exception {
        Path work = Files.createTempDirectory("forge-cache-path-test");
        new ForgeManager(work.toString()).getCachedProfilePath("1.20.1", "../../escape");
    }

    @Test
    public void missingLibraryInProfileIsRejected() throws Exception {
        Path work = Files.createTempDirectory("forge-cache-profile-test");
        ForgeManager manager = new ForgeManager(work.toString());

        Path profilePath = manager.getCachedProfilePath("1.20.1", "47.4.32").toPath();
        Files.createDirectories(profilePath.getParent());
        Files.writeString(profilePath, "{\"id\":\"1.20.1-forge-47.4.32\",\"inheritsFrom\":\"1.20.1\",\"mainClass\":\"test.Main\",\"libraries\":[{\"name\":\"cpw.mods:missing:1.0\",\"downloads\":{\"artifact\":{\"path\":\"cpw/mods/missing/1.0/missing-1.0.jar\",\"url\":\"https://maven.minecraftforge.net/cpw/mods/missing/1.0/missing-1.0.jar\",\"sha1\":\"0000000000000000000000000000000000000000\"}}}]}");

        assertNull("Profile with missing library should be rejected", manager.loadCachedProfile("1.20.1", "47.4.32"));
    }

    @Test
    public void rejectsPartialCachedProfileWithMissingLibrary() throws Exception {
        Path work = Files.createTempDirectory("forge-partial-profile-test");
        ForgeManager manager = new ForgeManager(work.toString());
        Path profilePath = manager.getCachedProfilePath("1.20.1", "47.4.32").toPath();
        Files.createDirectories(profilePath.getParent());
        Files.writeString(profilePath, "{\"id\":\"1.20.1-forge-47.4.32\",\"inheritsFrom\":\"1.20.1\",\"mainClass\":\"cpw.mods.bootstraplauncher.BootstrapLauncher\",\"libraries\":[{\"name\":\"cpw.mods:missing:1.0\",\"downloads\":{\"artifact\":{\"path\":\"cpw/mods/missing/1.0/missing-1.0.jar\",\"url\":\"https://maven.minecraftforge.net/cpw/mods/missing/1.0/missing-1.0.jar\",\"sha1\":\"0000000000000000000000000000000000000000\"}}}]}" );
        assertNull(manager.loadCachedProfile("1.20.1", "47.4.32"));
    }

    @Test
    public void rejectsCachedProfileWhenLibraryHashDoesNotMatch() throws Exception {
        Path work = Files.createTempDirectory("forge-bad-library-hash-test");
        ForgeManager manager = new ForgeManager(work.toString());
        Path profilePath = manager.getCachedProfilePath("1.20.1", "47.4.32").toPath();
        Path libraryPath = work.resolve("libraries/cpw/mods/example/1.0/example-1.0.jar");
        Files.createDirectories(profilePath.getParent());
        Files.createDirectories(libraryPath.getParent());
        Files.writeString(libraryPath, "not-the-expected-library-bytes");
        Files.writeString(profilePath, "{\"id\":\"1.20.1-forge-47.4.32\",\"inheritsFrom\":\"1.20.1\","
                + "\"mainClass\":\"cpw.mods.bootstraplauncher.BootstrapLauncher\",\"libraries\":[{"
                + "\"name\":\"cpw.mods:example:1.0\",\"downloads\":{\"artifact\":{"
                + "\"path\":\"cpw/mods/example/1.0/example-1.0.jar\",\"sha1\":"
                + "\"0000000000000000000000000000000000000000\"}}}]}");

        assertNull(manager.loadCachedProfile("1.20.1", "47.4.32"));
    }
}
