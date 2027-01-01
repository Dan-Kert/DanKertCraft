package md.dankert.dankertcraft.utils;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.Test;

public class TranslationLookupCompletenessTest {
    private static final Pattern LOOKUP = Pattern.compile(
            "(?:LanguageStrings\\s*\\.\\s*(?:get|getText|getStringProperty|textProperty)|\\bt)"
                    + "\\s*\\(\\s*\"([^\"]+)\"");
    private static final List<String> DYNAMIC_KEY_PREFIXES = List.of("mods.category.");

    @Test
    public void everyLiteralTranslationLookupExistsInBothLocales() throws IOException {
        Path sourceRoot = Path.of("src/main/java");
        Set<String> keys = new TreeSet<>();
        try (Stream<Path> sourceFiles = Files.walk(sourceRoot)) {
            for (Path sourceFile : sourceFiles.filter(path -> path.toString().endsWith(".java")).toList()) {
                Matcher matcher = LOOKUP.matcher(Files.readString(sourceFile));
                while (matcher.find()) {
                    String key = matcher.group(1);
                    if (isDynamicKey(key)) continue;
                    keys.add(key);
                }
            }
        }

        assertTrue("Expected to discover literal translation lookups", !keys.isEmpty());
        Set<String> missingRussian = LanguageStrings.getMissingKeys(keys, "ru");
        Set<String> missingEnglish = LanguageStrings.getMissingKeys(keys, "en");
        assertTrue("Missing Russian translation keys: " + missingRussian, missingRussian.isEmpty());
        assertTrue("Missing English translation keys: " + missingEnglish, missingEnglish.isEmpty());
    }

    private static boolean isDynamicKey(String key) {
        return DYNAMIC_KEY_PREFIXES.stream().anyMatch(key::startsWith);
    }
}
