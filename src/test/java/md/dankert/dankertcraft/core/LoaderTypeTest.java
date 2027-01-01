package md.dankert.dankertcraft.core;

import static org.junit.Assert.assertEquals;

import com.google.gson.JsonObject;
import org.junit.Test;

public class LoaderTypeTest {
    @Test
    public void fromCategoryMapsKnownNamesWithoutCaseSensitivity() {
        assertEquals(LoaderType.VANILLA, LoaderType.fromCategory("vanilla"));
        assertEquals(LoaderType.FABRIC, LoaderType.fromCategory("fAbRiC"));
        assertEquals(LoaderType.FORGE, LoaderType.fromCategory("FORGE"));
        assertEquals(LoaderType.NEOFORGE, LoaderType.fromCategory("neoforge"));
        assertEquals(LoaderType.VANILLA, LoaderType.fromCategory("unknown"));
        assertEquals(LoaderType.VANILLA, LoaderType.fromCategory(null));
    }

    @Test
    public void exposesDisplayFolderAndModrinthMetadata() {
        assertEquals("Vanilla", LoaderType.VANILLA.displayName());
        assertEquals("Fabric", LoaderType.FABRIC.displayName());
        assertEquals("Forge", LoaderType.FORGE.displayName());
        assertEquals("NeoForge", LoaderType.NEOFORGE.displayName());
        assertEquals("plain", LoaderType.VANILLA.folderName("plain"));
        assertEquals("plain-fabric", LoaderType.FABRIC.folderName("plain"));
        assertEquals("plain-forge", LoaderType.FORGE.folderName("plain"));
        assertEquals("plain-neoforge", LoaderType.NEOFORGE.folderName("plain"));
        assertEquals(null, LoaderType.VANILLA.modrinthId());
        assertEquals("fabric", LoaderType.FABRIC.modrinthId());
        assertEquals("forge", LoaderType.FORGE.modrinthId());
        assertEquals("neoforge", LoaderType.NEOFORGE.modrinthId());
        assertEquals(false, LoaderType.VANILLA.supportsMods());
        assertEquals(true, LoaderType.FABRIC.supportsMods());
        assertEquals(true, LoaderType.FORGE.supportsMods());
        assertEquals(true, LoaderType.NEOFORGE.supportsMods());
    }

    @Test
    public void fromConfigPrefersTypeAndFallsBackToOrderedSuffixes() {
        JsonObject config = new JsonObject();
        config.addProperty("type", "fAbRiC");
        assertEquals(LoaderType.FABRIC, LoaderType.fromConfig(config, "instance-neoforge"));

        config.addProperty("type", "");
        assertEquals(LoaderType.NEOFORGE, LoaderType.fromConfig(config, "instance-neoforge"));
        assertEquals(LoaderType.FORGE, LoaderType.fromConfig(new JsonObject(), "instance-forge"));
        assertEquals(LoaderType.FABRIC, LoaderType.fromConfig(new JsonObject(), "instance-fabric"));
        assertEquals(LoaderType.VANILLA, LoaderType.fromConfig(new JsonObject(), "instance"));

        config.addProperty("type", "mystery");
        assertEquals(LoaderType.VANILLA, LoaderType.fromConfig(config, "instance-fabric"));
    }
}
