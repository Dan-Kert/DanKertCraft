package md.dankert.dankertcraft.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.Test;

public class ForgeVersionsTest {
    private static final List<String> VERSIONS = List.of(
            "1.20.1-47.4.31", "1.20.1-47.4.32", "1.20.1-47.4.9",
            "1.12.2-14.23.5.2860", "26.3-66.1.14", "26.2-65.1.8");

    @Test
    public void parsesAndFiltersModernAndLegacyCoordinates() {
        assertEquals("1.20.1", ForgeVersions.parse("1.20.1-47.4.32").minecraftVersion);
        assertEquals(List.of("1.20.1", "26.2", "26.3"), ForgeVersions.supportedGameVersions(VERSIONS));
        assertEquals(List.of("1.20.1-47.4.9", "1.20.1-47.4.31", "1.20.1-47.4.32"),
                ForgeVersions.filterForMinecraft(VERSIONS, "1.20.1"));
        assertTrue(ForgeVersions.isSupportedMinecraft("1.13.2"));
        assertFalse(ForgeVersions.isSupportedMinecraft("1.12.2"));
        assertNull(ForgeVersions.parse("1.20.1-47.4.32-extra"));
    }

    @Test
    public void promotionAndNumericFallbackAreDeterministic() {
        assertEquals("1.20.1-47.4.32", ForgeVersions.pickVersion("1.20.1", VERSIONS,
                Map.of("1.20.1-recommended", "47.4.32", "1.20.1-latest", "47.4.31")));
        assertEquals("1.20.1-47.4.31", ForgeVersions.pickVersion("1.20.1", VERSIONS,
                Map.of("1.20.1-latest", "47.4.31")));
        assertEquals("26.3-66.1.14", ForgeVersions.pickVersion("26.3", VERSIONS, Map.of()));
        assertNull(ForgeVersions.pickVersion("1.12.2", VERSIONS, Map.of()));
    }
}
