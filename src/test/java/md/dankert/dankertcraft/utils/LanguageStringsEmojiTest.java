package md.dankert.dankertcraft.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;

public class LanguageStringsEmojiTest {
    private static final Pattern TRANSLATION = Pattern.compile(
            "(?:ru|en)\\.put\\(\\\"[^\\\"]+\\\",\\s*\\\"([^\\\"]*)\\\"\\s*\\);", Pattern.DOTALL);

    @Test
    public void translationValuesContainNoEmoji() throws IOException {
        Path sourcePath = Path.of("src/main/java/md/dankert/dankertcraft/utils/LanguageStrings.java");
        String source = Files.readString(sourcePath);
        Matcher matcher = TRANSLATION.matcher(source);
        int translationsChecked = 0;
        while (matcher.find()) {
            String value = matcher.group(1);
            translationsChecked++;
            assertFalse("Emoji found in translation: " + value, containsEmoji(value));
        }
        assertTrue("Expected to inspect translation map entries", translationsChecked > 0);
    }

    private static boolean containsEmoji(String text) {
        return text.codePoints().anyMatch(codePoint -> {
            if (codePoint == 0x2713 || codePoint == 0x25CF) return false;
            return codePoint >= 0x1F000 && codePoint <= 0x1FAFF
                    || codePoint >= 0x2600 && codePoint <= 0x27BF
                    || codePoint >= 0x2B00 && codePoint <= 0x2BFF
                    || codePoint >= 0x23E9 && codePoint <= 0x23FA
                    || codePoint >= 0x231A && codePoint <= 0x231B
                    || codePoint == 0x24C2;
        });
    }
}
