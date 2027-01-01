package md.dankert.dankertcraft.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.math.BigInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Network-free parsing and selection of Forge release coordinates. */
public final class ForgeVersions {
    private static final Pattern COORDINATE = Pattern.compile("^(\\d+(?:\\.\\d+){1,2})-(\\d+(?:\\.[0-9]+)*)$");
    private static final Pattern MINECRAFT_RELEASE = Pattern.compile("^\\d+(?:\\.\\d+){1,2}$");

    private ForgeVersions() { }

    public static final class Entry {
        public final String minecraftVersion;
        public final String forgeVersion;
        public final String coordinate;

        Entry(String minecraftVersion, String forgeVersion, String coordinate) {
            this.minecraftVersion = minecraftVersion;
            this.forgeVersion = forgeVersion;
            this.coordinate = coordinate;
        }
    }

    public static Entry parse(String coordinate) {
        if (coordinate == null) return null;
        Matcher matcher = COORDINATE.matcher(coordinate.trim());
        if (!matcher.matches()) return null;
        String minecraft = matcher.group(1);
        if (!isReleaseGameVersion(minecraft)) return null;
        return new Entry(minecraft, matcher.group(2), matcher.group(1) + "-" + matcher.group(2));
    }

    public static boolean isSupportedMinecraft(String version) {
        return isReleaseGameVersion(version) && compareMinecraftVersions(version, ForgeEndpoints.MIN_SUPPORTED_MC) >= 0;
    }

    public static List<String> supportedGameVersions(Collection<String> coordinates) {
        Set<String> unique = new LinkedHashSet<>();
        if (coordinates != null) {
            for (String coordinate : coordinates) {
                Entry entry = parse(coordinate);
                if (entry != null && isSupportedMinecraft(entry.minecraftVersion)) unique.add(entry.minecraftVersion);
            }
        }
        List<String> result = new ArrayList<>(unique);
        result.sort(ForgeVersions::compareMinecraftVersions);
        return result;
    }

    public static List<String> filterForMinecraft(Collection<String> coordinates, String minecraftVersion) {
        if (!isSupportedMinecraft(minecraftVersion) || coordinates == null) return List.of();
        List<String> result = new ArrayList<>();
        for (String coordinate : coordinates) {
            Entry entry = parse(coordinate);
            if (entry != null && minecraftVersion.equals(entry.minecraftVersion)) result.add(entry.coordinate);
        }
        result.sort(ForgeVersions::compareCoordinates);
        return result;
    }

    public static String pickVersion(String minecraftVersion, Collection<String> coordinates,
                                     Map<String, String> promotions) {
        List<String> candidates = filterForMinecraft(coordinates, minecraftVersion);
        if (candidates.isEmpty()) return null;
        if (promotions != null) {
            String recommended = promotionCoordinate(minecraftVersion, promotions.get(minecraftVersion + "-recommended"));
            if (recommended != null && candidates.contains(recommended)) return recommended;
            String latest = promotionCoordinate(minecraftVersion, promotions.get(minecraftVersion + "-latest"));
            if (latest != null && candidates.contains(latest)) return latest;
        }
        return candidates.get(candidates.size() - 1);
    }

    static int compareMinecraftVersions(String left, String right) {
        return compareComponents(left, right);
    }

    static int compareForgeVersions(String left, String right) {
        return compareComponents(left, right);
    }

    private static int compareCoordinates(String left, String right) {
        Entry a = parse(left);
        Entry b = parse(right);
        int game = compareMinecraftVersions(a.minecraftVersion, b.minecraftVersion);
        return game != 0 ? game : compareForgeVersions(a.forgeVersion, b.forgeVersion);
    }

    private static int compareComponents(String left, String right) {
        String[] a = left.split("\\.");
        String[] b = right.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            BigInteger av = i < a.length ? new BigInteger(a[i]) : BigInteger.ZERO;
            BigInteger bv = i < b.length ? new BigInteger(b[i]) : BigInteger.ZERO;
            int comparison = av.compareTo(bv);
            if (comparison != 0) return comparison;
        }
        return 0;
    }

    private static String promotionCoordinate(String minecraftVersion, String forgeVersion) {
        if (forgeVersion == null || !forgeVersion.matches("\\d+(?:\\.\\d+)*")) return null;
        String coordinate = minecraftVersion + "-" + forgeVersion;
        Entry entry = parse(coordinate);
        return entry == null ? null : entry.coordinate;
    }

    private static boolean isReleaseGameVersion(String version) {
        return version != null && MINECRAFT_RELEASE.matcher(version).matches();
    }
}
