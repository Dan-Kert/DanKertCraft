package md.dankert.dankertcraft.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure version mapping and selection helpers for NeoForge. */
public final class NeoForgeVersions {
    private static final Pattern GAME_VERSION = Pattern.compile("^(\\d+)\\.(\\d+)(?:\\.(\\d+))?$");
    private static final Pattern NUMERIC_PREFIX = Pattern.compile("^(\\d+(?:\\.\\d+)*)(?:-([A-Za-z0-9][A-Za-z0-9.-]*))?$");

    private NeoForgeVersions() { }

    public static String versionPrefixFor(String minecraftVersion) {
        if (minecraftVersion == null) return "";
        Matcher matcher = GAME_VERSION.matcher(minecraftVersion.trim());
        if (!matcher.matches()) return "";
        int major = Integer.parseInt(matcher.group(1));
        int minor = Integer.parseInt(matcher.group(2));
        int patch = matcher.group(3) == null ? 0 : Integer.parseInt(matcher.group(3));
        if (major == 1) {
            if (minor < 20) return "";
            if (minor == 20 && patch == 1) return "1.20.1-47.1.";
            if (minor == 20 && patch == 0) return "20.0.";
            if (minor == 20 && patch < 2) return "20.1.";
            return minor + "." + (matcher.group(3) == null ? 0 : patch) + ".";
        }
        if (major >= 26) {
            return major + "." + minor + "." + (matcher.group(3) == null ? 0 : patch) + ".";
        }
        return "";
    }

    public static List<String> filterForMinecraft(Collection<String> allVersions, String minecraftVersion) {
        String prefix = versionPrefixFor(minecraftVersion);
        if (prefix.isEmpty() || allVersions == null) return List.of();
        List<String> matches = new ArrayList<>();
        for (String version : allVersions) {
            if (version != null && version.startsWith(prefix) && isValidVersion(version)) matches.add(version);
        }
        matches.sort(NeoForgeVersions::compareVersions);
        return matches;
    }

    public static String pickLatest(Collection<String> versions) {
        if (versions == null) return null;
        List<String> stable = new ArrayList<>();
        List<String> beta = new ArrayList<>();
        for (String version : versions) {
            if (!isAutoPickable(version)) continue;
            if (NeoForgeEndpoints.isLegacyCoordinate(version) || version.substring(numericBase(version).length()).isEmpty()) stable.add(version);
            else beta.add(version);
        }
        List<String> preferred = stable.isEmpty() ? beta : stable;
        return preferred.stream().max(NeoForgeVersions::compareNumericVersions).orElse(null);
    }

    public static List<String> supportedGameVersions(Collection<String> allVersions) {
        if (allVersions == null) return List.of();
        Set<String> result = new LinkedHashSet<>();
        for (String version : allVersions) {
            if (version == null || !isValidVersion(version)) continue;
            if (!NeoForgeEndpoints.isLegacyCoordinate(version)
                    && !version.substring(numericBase(version).length()).isEmpty()) continue;
            String base = NeoForgeEndpoints.isLegacyCoordinate(version) ? version : numericBase(version);
            String gameVersion = gameVersionForBase(base);
            if (gameVersion != null) result.add(gameVersion);
        }
        List<String> sorted = new ArrayList<>(result);
        sorted.sort(NeoForgeVersions::compareVersions);
        return sorted;
    }

    static int compareVersions(String left, String right) {
        int numeric = compareNumericVersions(left, right);
        if (numeric != 0) return numeric;
        return Integer.compare(suffixPreference(left), suffixPreference(right));
    }

    private static int compareNumericVersions(String left, String right) {
        String leftBase = numericBase(left);
        String rightBase = numericBase(right);
        String[] a = leftBase.split("\\.");
        String[] b = rightBase.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int av = i < a.length ? parseInt(a[i]) : 0;
            int bv = i < b.length ? parseInt(b[i]) : 0;
            if (av != bv) return Integer.compare(av, bv);
        }
        return 0;
    }

    private static String gameVersionForBase(String base) {
        if (NeoForgeEndpoints.isLegacyCoordinate(base)) return "1.20.1";
        if (base.startsWith("26.")) {
            String[] parts = base.split("\\.");
            if (parts.length < 3) return null;
            if ("0".equals(parts[2])) return parts[0] + "." + parts[1];
            return parts[0] + "." + parts[1] + "." + parts[2];
        }
        String[] parts = base.split("\\.");
        if (parts.length < 2) return null;
        int minor = parseInt(parts[0]);
        int patch = parseInt(parts[1]);
        if (minor >= 20 && minor <= 25) return patch == 0 ? "1." + minor : "1." + minor + "." + patch;
        return null;
    }

    private static boolean isValidVersion(String version) {
        if (NeoForgeEndpoints.isLegacyCoordinate(version)) return true;
        Matcher matcher = NUMERIC_PREFIX.matcher(version);
        return matcher.matches() && matcher.group(1).split("\\.").length >= 3;
    }

    private static boolean isAutoPickable(String version) {
        if (NeoForgeEndpoints.isLegacyCoordinate(version)) return true;
        if (!isValidVersion(version)) return false;
        String suffix = version.substring(numericBase(version).length()).toLowerCase();
        return suffix.isEmpty() || suffix.startsWith("-beta");
    }

    private static int suffixPreference(String version) {
        if (NeoForgeEndpoints.isLegacyCoordinate(version)) return 2;
        String suffix = version.substring(numericBase(version).length()).toLowerCase();
        if (suffix.isEmpty()) return 2;
        if (suffix.startsWith("-beta")) return 1;
        return 0;
    }

    private static String numericBase(String version) {
        if (NeoForgeEndpoints.isLegacyCoordinate(version)) {
            return NeoForgeEndpoints.legacyForgeVersion(version);
        }
        Matcher matcher = NUMERIC_PREFIX.matcher(version);
        return matcher.matches() ? matcher.group(1) : "";
    }

    private static int parseInt(String value) {
        try { return Integer.parseInt(value); } catch (NumberFormatException ignored) { return 0; }
    }
}
