package md.dankert.dankertcraft.core;

import com.google.gson.JsonObject;
import java.util.Locale;

public enum LoaderType {
    VANILLA("Vanilla", "", null, false),
    FABRIC("Fabric", "-fabric", "fabric", true),
    FORGE("Forge", "-forge", "forge", true),
    NEOFORGE("NeoForge", "-neoforge", "neoforge", true);

    private final String displayName;
    private final String folderSuffix;
    private final String modrinthId;
    private final boolean supportsMods;

    LoaderType(String displayName, String folderSuffix, String modrinthId, boolean supportsMods) {
        this.displayName = displayName;
        this.folderSuffix = folderSuffix;
        this.modrinthId = modrinthId;
        this.supportsMods = supportsMods;
    }

    public String displayName() {
        return displayName;
    }

    public String folderName(String baseName) {
        return baseName + folderSuffix;
    }

    public String modrinthId() {
        return modrinthId;
    }

    public boolean supportsMods() {
        return supportsMods;
    }

    public static LoaderType fromCategory(String category) {
        if (category == null) return VANILLA;
        for (LoaderType type : values()) {
            if (type.displayName.equalsIgnoreCase(category.trim())) return type;
        }
        return VANILLA;
    }

    public static LoaderType fromConfig(JsonObject config, String instanceName) {
        if (config != null && config.has("type") && !config.get("type").isJsonNull()) {
            String configuredType = config.get("type").getAsString();
            if (!configuredType.isBlank()) return fromCategory(configuredType);
        }
        if (instanceName == null) return VANILLA;
        String name = instanceName.toLowerCase(Locale.ROOT);
        if (name.endsWith("-neoforge")) return NEOFORGE;
        if (name.endsWith("-forge")) return FORGE;
        if (name.endsWith("-fabric")) return FABRIC;
        return VANILLA;
    }
}
