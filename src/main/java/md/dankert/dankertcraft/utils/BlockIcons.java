package md.dankert.dankertcraft.utils;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Discovers and resolves bundled build icons. */
public final class BlockIcons {
    private static final String RESOURCE_DIRECTORY = "icons/blocks/";
    private static final String RESOURCE_PREFIX = "/" + RESOURCE_DIRECTORY;
    private static final Pattern NATURAL_PARTS = Pattern.compile("(\\d+|\\D+)");
    private static volatile List<String> cachedIcons;

    private BlockIcons() { }

    /** Returns the naturally sorted names of all bundled block icons. */
    public static List<String> all() {
        List<String> result = cachedIcons;
        if (result == null) {
            synchronized (BlockIcons.class) {
                result = cachedIcons;
                if (result == null) {
                    result = Collections.unmodifiableList(discoverIcons());
                    cachedIcons = result;
                }
            }
        }
        return result;
    }

    /** Selects a random bundled icon, or null when none are available. */
    public static String random() {
        List<String> icons = all();
        return icons.isEmpty() ? null : icons.get(new Random().nextInt(icons.size()));
    }

    /** Selects the same bundled icon for the same key. */
    public static String stableFor(String key) {
        List<String> icons = all();
        if (icons.isEmpty()) return null;
        if (key == null || key.isBlank()) return random();
        return icons.get(Math.floorMod(key.hashCode(), icons.size()));
    }

    /** Opens a bundled icon by its discovered name. */
    public static Optional<InputStream> open(String name) {
        if (name == null || !all().contains(name)) return Optional.empty();
        InputStream stream = BlockIcons.class.getResourceAsStream(RESOURCE_PREFIX + name);
        return Optional.ofNullable(stream);
    }

    /** Resolves a configured icon to a bundled icon, custom icon, or stable fallback. */
    public static String resolve(String iconName, String instanceKey) {
        String requestedName = iconName;
        boolean explicitlyCustom = requestedName != null && requestedName.startsWith("custom:");
        if (explicitlyCustom) requestedName = requestedName.substring("custom:".length());

        if (requestedName != null && !explicitlyCustom && all().contains(requestedName)) {
            return requestedName;
        }

        if (isCustomIcon(requestedName)) {
            return "custom:" + requestedName;
        }

        return stableFor(instanceKey);
    }

    private static boolean isCustomIcon(String name) {
        if (name == null || name.isBlank() || !new File(name).getName().equals(name)) return false;
        File customIcon = new File(SystemContext.getWorkingDirectory(), "custom_icons" + File.separator + name);
        return customIcon.isFile() && customIcon.canRead();
    }

    private static List<String> discoverIcons() {
        Set<String> names = new TreeSet<>(BlockIcons::compareNaturally);
        ClassLoader loader = BlockIcons.class.getClassLoader();
        try {
            Enumeration<URL> resources = loader.getResources(RESOURCE_DIRECTORY);
            while (resources.hasMoreElements()) {
                URL resource = resources.nextElement();
                if ("file".equalsIgnoreCase(resource.getProtocol())) {
                    collectDirectory(Path.of(resource.toURI()), names);
                }
            }
        } catch (Exception ignored) {
            // CodeSource scan below also handles shaded jars and uncommon classloaders.
        }

        try {
            CodeSource codeSource = BlockIcons.class.getProtectionDomain().getCodeSource();
            if (codeSource != null && codeSource.getLocation() != null) {
                URI location = codeSource.getLocation().toURI();
                Path codePath = Path.of(location);
                if (Files.isDirectory(codePath)) {
                    collectDirectory(codePath.resolve(RESOURCE_DIRECTORY), names);
                } else if (Files.isRegularFile(codePath)) {
                    collectJar(codePath.toFile(), names);
                }
            }
        } catch (Exception ignored) {
            // A restricted or custom runtime may not expose CodeSource.
        }
        return new ArrayList<>(names);
    }

    private static void collectDirectory(Path directory, Set<String> names) throws IOException {
        if (!Files.isDirectory(directory)) return;
        try (var files = Files.list(directory)) {
            files.filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(BlockIcons::isSupportedImage)
                    .forEach(names::add);
        }
    }

    private static void collectJar(File jarFile, Set<String> names) throws IOException {
        try (JarFile jar = new JarFile(jarFile)) {
            collectJarEntries(jar, names);
        }
    }

    private static void collectJarEntries(JarFile jar, Set<String> names) {
        Enumeration<JarEntry> entries = jar.entries();
        while (entries.hasMoreElements()) {
            String entryName = entries.nextElement().getName();
            if (!entryName.startsWith(RESOURCE_DIRECTORY)) continue;
            String name = entryName.substring(RESOURCE_DIRECTORY.length());
            if (!name.isEmpty() && !name.contains("/") && isSupportedImage(name)) names.add(name);
        }
    }

    private static boolean isSupportedImage(String name) {
        String lowerName = name.toLowerCase(Locale.ROOT);
        return lowerName.endsWith(".png") || lowerName.endsWith(".gif")
                || lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg");
    }

    private static int compareNaturally(String left, String right) {
        Matcher leftParts = NATURAL_PARTS.matcher(left);
        Matcher rightParts = NATURAL_PARTS.matcher(right);
        while (true) {
            boolean hasLeft = leftParts.find();
            boolean hasRight = rightParts.find();
            if (!hasLeft || !hasRight) {
                if (hasLeft != hasRight) return hasLeft ? 1 : -1;
                return left.compareToIgnoreCase(right);
            }
            String a = leftParts.group();
            String b = rightParts.group();
            int comparison;
            if (Character.isDigit(a.charAt(0)) && Character.isDigit(b.charAt(0))) {
                comparison = compareNumbers(a, b);
            } else {
                comparison = a.compareToIgnoreCase(b);
            }
            if (comparison != 0) return comparison;
        }
    }

    private static int compareNumbers(String left, String right) {
        String normalizedLeft = left.replaceFirst("^0+(?!$)", "");
        String normalizedRight = right.replaceFirst("^0+(?!$)", "");
        int lengthComparison = Integer.compare(normalizedLeft.length(), normalizedRight.length());
        if (lengthComparison != 0) return lengthComparison;
        int valueComparison = normalizedLeft.compareTo(normalizedRight);
        return valueComparison != 0 ? valueComparison : Integer.compare(left.length(), right.length());
    }
}
