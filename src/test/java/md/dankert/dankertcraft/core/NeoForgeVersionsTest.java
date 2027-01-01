package md.dankert.dankertcraft.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class NeoForgeVersionsTest {
    @Test
    public void mapsMinecraftVersionsToNeoForgePrefixes() {
        assertEquals("21.1.", NeoForgeVersions.versionPrefixFor("1.21.1"));
        assertEquals("21.0.", NeoForgeVersions.versionPrefixFor("1.21"));
        assertEquals("20.4.", NeoForgeVersions.versionPrefixFor("1.20.4"));
        assertEquals("1.20.1-47.1.", NeoForgeVersions.versionPrefixFor("1.20.1"));
        assertEquals("", NeoForgeVersions.versionPrefixFor("1.19.4"));
        assertEquals("26.1.0.", NeoForgeVersions.versionPrefixFor("26.1"));
        assertEquals("26.1.2.", NeoForgeVersions.versionPrefixFor("26.1.2"));
    }

    @Test
    public void filtersNumericallyAndChoosesStableBeforeBeta() {
        List<String> all = List.of("21.1.9", "21.1.20-beta", "21.1.100", "21.0.50", "21.1.200-alpha", "21.1.201-snapshot");
        assertEquals(List.of("21.1.9", "21.1.20-beta", "21.1.100", "21.1.200-alpha", "21.1.201-snapshot"),
                NeoForgeVersions.filterForMinecraft(all, "1.21.1"));
        assertEquals("21.1.100", NeoForgeVersions.pickLatest(all));
        assertEquals("21.1.99", NeoForgeVersions.pickLatest(List.of("21.1.99", "21.1.100-beta")));
        assertEquals("21.1.20-beta", NeoForgeVersions.pickLatest(List.of("21.1.20-beta", "21.1.19-beta")));
        assertNull(NeoForgeVersions.pickLatest(List.of("21.1.99-alpha", "21.1.100-snapshot")));
    }

    @Test
    public void mapsOnlyKnownReleaseFamiliesBackToGameVersions() {
        List<String> games = NeoForgeVersions.supportedGameVersions(List.of(
            "21.1.269", "21.0.100", "20.4.250", "26.1.0.100", "26.1.2.130",
            "26.1.2.131-beta", "19.4.50"));
        assertTrue(games.containsAll(List.of("1.20.4", "1.21", "1.21.1", "26.1", "26.1.2")));
        assertEquals(5, games.size());
    }

    @Test
    public void supportsLegacy1201ForgeCoordinates() {
        List<String> all = List.of("1.20.1-47.1.105", "1.20.1-47.1.106", "21.1.269");
        assertEquals(List.of("1.20.1-47.1.105", "1.20.1-47.1.106"),
                NeoForgeVersions.filterForMinecraft(all, "1.20.1"));
        assertEquals("1.20.1-47.1.106", NeoForgeVersions.pickLatest(all));
        assertTrue(NeoForgeVersions.supportedGameVersions(all).contains("1.20.1"));
    }
}
