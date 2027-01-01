package md.dankert.dankertcraft.core;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import md.dankert.dankertcraft.utils.LanguageStrings;
import md.dankert.dankertcraft.utils.LogService;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Resolves launcher-profile arguments and merges loader classpaths without network or process state. */
public final class ProfileArguments {
    private static final Gson GSON = new Gson();
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([^}]+)}");

    private ProfileArguments() { }

    public static List<String> collect(List<VersionData> profiles, boolean jvm, Map<String, String> placeholders) {
        List<String> collected = new ArrayList<>();
        if (profiles == null) return collected;
        for (VersionData profile : profiles) {
            if (profile == null) continue;
            if (profile.arguments != null) {
                List<Object> source = jvm ? profile.arguments.jvm : profile.arguments.game;
                if (source != null) for (Object value : source) appendArgumentValue(collected, value, placeholders, jvm);
            } else if (!jvm && profile.minecraftArguments != null && !profile.minecraftArguments.trim().isEmpty()) {
                for (String argument : profile.minecraftArguments.trim().split("\\s+")) {
                    addResolvedArgument(collected, argument, placeholders, false);
                }
            }
        }
        return collected;
    }

    public static List<String> normalizeJvmArguments(List<String> profileArguments) {
        List<String> normalized = new ArrayList<>();
        for (int i = 0; i < profileArguments.size(); i++) {
            String argument = profileArguments.get(i);
            if ("-cp".equals(argument) || "-classpath".equals(argument)) {
                if (i + 1 < profileArguments.size()) i++;
                continue;
            }
            if (argument.startsWith("-Djava.library.path=")) continue;
            normalized.add(argument);
        }
        for (int i = 0; i < normalized.size(); i++) {
            Matcher matcher = PLACEHOLDER.matcher(normalized.get(i));
            List<String> unresolved = new ArrayList<>();
            while (matcher.find()) unresolved.add(matcher.group(1));
            if (!unresolved.isEmpty()) {
                LogService.warn("[ProfileArguments] " + String.format(java.util.Locale.ROOT,
                    LanguageStrings.get("profile.arguments.unresolved.removed"), String.join(", ", unresolved)));
                normalized.set(i, matcher.replaceAll(""));
            }
        }
        return normalized;
    }

    static List<String> mergeLoaderClasspath(List<String> vanillaClasspath, List<String> loaderLibraries) {
        List<String> merged = new ArrayList<>();
        Map<String, Integer> indexes = new java.util.LinkedHashMap<>();
        for (String path : vanillaClasspath) {
            String key = libraryKey(path);
            if (key != null && indexes.containsKey(key)) continue;
            if (key != null) indexes.put(key, merged.size());
            merged.add(path);
        }
        for (String path : loaderLibraries) {
            String key = libraryKey(path);
            if (key == null) {
                merged.add(path);
                continue;
            }
            Integer existing = indexes.get(key);
            if (existing != null) merged.set(existing, path);
            else {
                indexes.put(key, merged.size());
                merged.add(path);
            }
        }
        return merged;
    }

    static String libraryKey(String absolutePath) {
        if (absolutePath == null) return null;
        String normalized = absolutePath.replace('\\', '/');
        int marker = normalized.lastIndexOf("/libraries/");
        if (marker < 0) return null;
        String relative = normalized.substring(marker + "/libraries/".length());
        String[] parts = relative.split("/");
        if (parts.length < 4) return null;
        String filename = parts[parts.length - 1];
        String artifact = parts[parts.length - 3];
        String version = parts[parts.length - 2];
        String base = artifact + "-" + version;
        String classifier = filename.equals(base + ".jar") ? ""
                : filename.startsWith(base + "-") && filename.endsWith(".jar")
                ? filename.substring(base.length() + 1, filename.length() - 4) : null;
        if (classifier == null) return null;
        StringBuilder group = new StringBuilder();
        for (int i = 0; i < parts.length - 3; i++) {
            if (group.length() > 0) group.append('.');
            group.append(parts[i]);
        }
        return group + ":" + artifact + ":" + classifier;
    }

    private static void appendArgumentValue(List<String> result, Object raw, Map<String, String> placeholders, boolean jvm) {
        JsonElement value = GSON.toJsonTree(raw);
        if (value == null || value.isJsonNull()) return;
        if (value.isJsonPrimitive()) {
            addResolvedArgument(result, value.getAsString(), placeholders, jvm);
            return;
        }
        if (!value.isJsonObject()) return;
        JsonObject conditional = value.getAsJsonObject();
        if (!matchesRules(conditional.getAsJsonArray("rules"))) return;
        JsonElement argumentValue = conditional.get("value");
        if (argumentValue == null || argumentValue.isJsonNull()) return;
        if (argumentValue.isJsonArray()) {
            for (JsonElement element : argumentValue.getAsJsonArray()) {
                if (element.isJsonPrimitive()) addResolvedArgument(result, element.getAsString(), placeholders, jvm);
            }
        } else if (argumentValue.isJsonPrimitive()) addResolvedArgument(result, argumentValue.getAsString(), placeholders, jvm);
    }

    private static boolean matchesRules(JsonArray rules) {
        if (rules == null) return true;
        boolean allowed = false;
        for (JsonElement element : rules) {
            if (!element.isJsonObject()) continue;
            JsonObject rule = element.getAsJsonObject();
            if (!matchesRule(rule)) continue;
            allowed = "allow".equalsIgnoreCase(string(rule, "action", "disallow"));
        }
        return allowed;
    }

    private static boolean matchesRule(JsonObject rule) {
        JsonElement osElement = rule.get("os");
        if (osElement != null && osElement.isJsonObject()) {
            JsonObject os = osElement.getAsJsonObject();
            String expectedName = string(os, "name", null);
            if (expectedName != null && !expectedName.equalsIgnoreCase(osFamily())) return false;
            String expectedArch = string(os, "arch", null);
            if (expectedArch != null && !matchesArchitecture(expectedArch)) return false;
        }
        JsonElement features = rule.get("features");
        if (features != null && features.isJsonObject()) {
            for (Map.Entry<String, JsonElement> feature : features.getAsJsonObject().entrySet()) {
                if (feature.getValue().isJsonPrimitive() && feature.getValue().getAsBoolean()) return false;
            }
        }
        return true;
    }

    private static String osFamily() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) return "windows";
        if (os.contains("mac")) return "osx";
        return "linux";
    }

    private static boolean matchesArchitecture(String expression) {
        String arch = System.getProperty("os.arch", "");
        String normalized = arch.toLowerCase();
        try {
            return Pattern.matches(expression, arch) || Pattern.matches(expression, normalized)
                    || (normalized.equals("amd64") && Pattern.matches(expression, "x86_64"))
                    || (normalized.equals("x86_64") && Pattern.matches(expression, "amd64"))
                    || ((normalized.equals("arm64") || normalized.equals("aarch64"))
                    && (Pattern.matches(expression, "arm64") || Pattern.matches(expression, "aarch64")));
        } catch (RuntimeException ignored) { return expression.equalsIgnoreCase(arch); }
    }

    private static String string(JsonObject object, String key, String fallback) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : fallback;
    }

    private static void addResolvedArgument(List<String> result, String argument, Map<String, String> placeholders, boolean jvm) {
        Matcher matcher = PLACEHOLDER.matcher(argument);
        StringBuffer resolved = new StringBuffer();
        while (matcher.find()) {
            String replacement = placeholders.get(matcher.group(1));
            if (replacement == null) {
                if (jvm) LogService.warn("[ProfileArguments] " + String.format(java.util.Locale.ROOT,
                    LanguageStrings.get("profile.arguments.unresolved.one"), matcher.group(1)));
                replacement = "";
            }
            matcher.appendReplacement(resolved, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(resolved);
        result.add(resolved.toString());
    }
}
