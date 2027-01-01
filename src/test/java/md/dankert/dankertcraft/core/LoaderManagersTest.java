package md.dankert.dankertcraft.core;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LoaderManagersTest {
    @Test
    public void returnsManagersForImplementedLoaders() {
        assertNull(LoaderManagers.forType(LoaderType.VANILLA, "work"));
        LoaderManager fabric = LoaderManagers.forType(LoaderType.FABRIC, "work");
        assertTrue(fabric instanceof FabricManager);
        assertTrue(fabric.type() == LoaderType.FABRIC);
        LoaderManager neoForge = LoaderManagers.forType(LoaderType.NEOFORGE, "work");
        assertTrue(neoForge instanceof NeoForgeManager);
        assertTrue(neoForge.type() == LoaderType.NEOFORGE);
        LoaderManager forge = LoaderManagers.forType(LoaderType.FORGE, "work");
        assertTrue(forge instanceof ForgeManager);
        assertTrue(forge.type() == LoaderType.FORGE);
    }
}
