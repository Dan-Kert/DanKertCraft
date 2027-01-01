package md.dankert.dankertcraft.core;

import md.dankert.dankertcraft.utils.LanguageStrings;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.regex.Pattern;

/** Centralized official NeoForge Maven endpoints and strict download URL checks. */
public final class NeoForgeEndpoints {
    public static final String HOST = "maven.neoforged.net";
    public static final String VERSION_LIST = "https://maven.neoforged.net/api/maven/versions/releases/net/neoforged/neoforge";
    public static final String LEGACY_METADATA = "https://maven.neoforged.net/releases/net/neoforged/forge/maven-metadata.xml";
    private static final String RELEASES = "https://maven.neoforged.net/releases/net/neoforged/neoforge/";
    private static final String LEGACY_RELEASES = "https://maven.neoforged.net/releases/net/neoforged/forge/";
    private static final Pattern VERSION = Pattern.compile("^[0-9]+(?:\\.[0-9]+)+(?:-[A-Za-z0-9][A-Za-z0-9.-]*)?$");

    private NeoForgeEndpoints() { }

    public static String installer(String version) {
        if (isLegacyCoordinate(version)) {
            return LEGACY_RELEASES + version + "/forge-" + version + "-installer.jar";
        }
        if (!isValidVersion(version)) throw new IllegalArgumentException(LanguageStrings.get("neoforge.version.invalid"));
        return RELEASES + version + "/neoforge-" + version + "-installer.jar";
    }

    public static boolean isValidVersion(String version) {
        return version != null && (isLegacyCoordinate(version)
                || (VERSION.matcher(version).matches() && !version.startsWith("1.20.1-47.")));
    }

    public static String installerSha1(String version) {
        return installer(version) + ".sha1";
    }

    public static boolean isAllowedDownloadUrl(String value) {
        if (value == null) return false;
        try {
            URI uri = new URI(value);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && HOST.equalsIgnoreCase(uri.getHost())
                    && uri.getUserInfo() == null
                    && (uri.getPort() == -1 || uri.getPort() == 443);
        } catch (URISyntaxException ignored) {
            return false;
        }
    }

    public static void requireAllowedDownloadUrl(String value) {
        if (!isAllowedDownloadUrl(value)) {
                throw new IllegalArgumentException(String.format(java.util.Locale.ROOT,
                    LanguageStrings.get("loader.url.rejected"), HOST));
        }
    }

    public static boolean isLegacyCoordinate(String version) {
        return version != null && version.matches("^1\\.20\\.1-47\\.[0-9]+(?:\\.[0-9]+)*$");
    }

    public static String legacyForgeVersion(String coordinate) {
        if (!isLegacyCoordinate(coordinate)) return null;
        return coordinate.substring("1.20.1-".length());
    }
}
