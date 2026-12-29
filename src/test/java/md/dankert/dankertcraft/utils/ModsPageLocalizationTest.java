package md.dankert.dankertcraft.utils;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;

public class ModsPageLocalizationTest {
    private static final Pattern LOOKUP = Pattern.compile(
            "(?:LanguageStrings\\.(?:get|getText|getStringProperty)|detailTab)\\(\\s*\"([^\"]+)\"");

    @Test
    public void everyModsPageTranslationKeyExistsInRussianAndEnglish() throws IOException {
        Path sourceRoot = Path.of("src/main/java/md/dankert/dankertcraft/ui/ModsPage.java");
        Set<String> keys = new TreeSet<>();
        String source = Files.readString(sourceRoot);
        Matcher matcher = LOOKUP.matcher(source);
        while (matcher.find()) {
            keys.add(matcher.group(1));
        }
        for (String category : new String[] {
                "fabric", "neoforge", "babric", "forge", "quilt", "bukkit", "datapack", "equipment", "cursed",
                "mobs", "food", "liteloader", "folia", "minigame", "transportation", "social", "magic", "storage",
                "technology", "worldgen", "game-mechanics", "economy", "management", "optimization", "library", "utility",
                "adventure", "decoration", "lightweight", "multiplayer", "paper", "purpur", "spigot", "sponge", "velocity",
                "waterfall", "bungeecord", "vanilla", "canvas", "iris", "optifine", "minecraft", "modloader", "rift", "geyser",
                "fabric/forge", "client", "server", "resourcepack", "shader", "ornithe", "legacy-fabric", "bta-babric", "nilloader"}) {
            keys.add("mods.category." + category);
        }
        Set<String> missingRussian = LanguageStrings.getMissingKeys(keys, "ru");
        Set<String> missingEnglish = LanguageStrings.getMissingKeys(keys, "en");
        assertTrue("Missing Russian translation keys: " + missingRussian, missingRussian.isEmpty());
        assertTrue("Missing English translation keys: " + missingEnglish, missingEnglish.isEmpty());
    }
}
