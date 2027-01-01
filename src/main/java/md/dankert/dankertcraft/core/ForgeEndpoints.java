package md.dankert.dankertcraft.core;

import md.dankert.dankertcraft.utils.LanguageStrings;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.regex.Pattern;

/** Official Forge metadata and installer endpoints. */
public final class ForgeEndpoints {
    public static final String MIN_SUPPORTED_MC = "1.13.2"; // Older Forge distributions are intentionally deferred to a separate stage.
    public static final String METADATA_HOST = "maven.minecraftforge.net";
    public static final String PROMOTIONS_HOST = "files.minecraftforge.net";
    public static final String METADATA = "https://maven.minecraftforge.net/net/minecraftforge/forge/maven-metadata.xml";
    public static final String PROMOTIONS = "https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json";
    private static final String INSTALLER_BASE = "https://maven.minecraftforge.net/net/minecraftforge/forge/";
    private static final Pattern VERSION = Pattern.compile("^[0-9]+(?:\\.[0-9]+)+(?:-[A-Za-z0-9][A-Za-z0-9.-]*)?$");

    private ForgeEndpoints() { }

    public static String installer(String coordinate) {
        if (!isValidCoordinate(coordinate)) throw new IllegalArgumentException(LanguageStrings.get("forge.coordinate.invalid"));
        return INSTALLER_BASE + coordinate + "/forge-" + coordinate + "-installer.jar";
    }

    public static String installerSha1(String coordinate) { return installer(coordinate) + ".sha1"; }

    public static boolean isValidCoordinate(String coordinate) {
        if (coordinate == null || !VERSION.matcher(coordinate).matches()) return false;
        return ForgeVersions.parse(coordinate) != null;
    }

    public static boolean isAllowedUrl(String value, String expectedHost) {
        if (value == null || expectedHost == null) return false;
        try {
            URI uri = new URI(value);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && expectedHost.equalsIgnoreCase(uri.getHost())
                    && uri.getUserInfo() == null
                    && (uri.getPort() == -1 || uri.getPort() == 443);
        } catch (URISyntaxException ignored) { return false; }
    }
}
