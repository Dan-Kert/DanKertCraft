package md.dankert.dankertcraft.core;

public final class LoaderManagers {
    private LoaderManagers() { }

    public static LoaderManager forType(LoaderType type, String workDir) {
        if (type == LoaderType.FABRIC) return new FabricManager(workDir);
        if (type == LoaderType.FORGE) return new ForgeManager(workDir);
        if (type == LoaderType.NEOFORGE) return new NeoForgeManager(workDir);
        return null;
    }
}
