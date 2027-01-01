package md.dankert.dankertcraft.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import com.google.gson.JsonObject;
import md.dankert.dankertcraft.core.LoaderType;
import org.junit.Test;

public class InstanceConfigHelperLoaderVersionTest {
    @Test
    public void usesLegacyFabricFieldAndGenericFieldForOtherLoaders() {
        JsonObject config = new JsonObject();
        InstanceConfigHelper.setLoaderVersion(config, LoaderType.FABRIC, "0.16.10");
        assertEquals("0.16.10", config.get("fabricLoader").getAsString());
        assertFalse(config.has("loaderVersion"));
        assertEquals("0.16.10", InstanceConfigHelper.getLoaderVersion(config, LoaderType.FABRIC));

        for (LoaderType type : new LoaderType[] {LoaderType.VANILLA, LoaderType.FORGE, LoaderType.NEOFORGE}) {
            JsonObject otherConfig = new JsonObject();
            InstanceConfigHelper.setLoaderVersion(otherConfig, type, "1.2.3");
            assertEquals("1.2.3", otherConfig.get("loaderVersion").getAsString());
            assertFalse(otherConfig.has("fabricLoader"));
            assertEquals("1.2.3", InstanceConfigHelper.getLoaderVersion(otherConfig, type));
        }
    }

    @Test
    public void missingVersionFieldReturnsNullWithoutAddingFields() {
        JsonObject config = new JsonObject();
        assertNull(InstanceConfigHelper.getLoaderVersion(config, LoaderType.FABRIC));
        assertNull(InstanceConfigHelper.getLoaderVersion(config, LoaderType.FORGE));
        assertFalse(config.has("fabricLoader"));
        assertFalse(config.has("loaderVersion"));
    }
}
