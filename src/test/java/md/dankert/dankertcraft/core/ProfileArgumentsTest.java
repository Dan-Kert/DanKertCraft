package md.dankert.dankertcraft.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class ProfileArgumentsTest {
    private final Gson gson = new Gson();

    @Test
        public void resolvesNeoForge1211FixtureArguments() throws Exception {
        VersionData profile = loadFixture("/loaders/neoforge-21.1.269-version.json");
        assertTrue(profile.libraries.stream().anyMatch(library -> "cpw.mods:bootstraplauncher:2.0.2".equals(library.name)));
        Map<String, String> placeholders = Map.of(
                "version_name", "1.21.1",
                "library_directory", "/game/libraries",
                "classpath_separator", ":");
        List<String> jvm = ProfileArguments.normalizeJvmArguments(ProfileArguments.collect(List.of(profile), true, placeholders));
        List<String> game = ProfileArguments.collect(List.of(profile), false, placeholders);
        assertTrue(jvm.contains("-p"));
        assertTrue(jvm.contains("--add-modules"));
        assertTrue(jvm.contains("ALL-MODULE-PATH"));
        assertTrue(jvm.contains("--add-opens"));
        assertTrue(jvm.contains("--add-exports"));
        assertTrue(jvm.stream().anyMatch(value -> value.startsWith("-DlibraryDirectory=/game/libraries")));
        assertTrue(jvm.stream().anyMatch(value -> value.contains("/game/libraries/cpw/mods/bootstraplauncher/2.0.2")));
        assertFalse(jvm.stream().anyMatch(value -> value.contains("${")));
        assertTrue(game.containsAll(List.of("--fml.neoForgeVersion", "21.1.269", "--fml.mcVersion", "1.21.1", "--launchTarget", "forgeclient")));
    }

    @Test
        public void resolvesNeoForge261FixtureAndRemovesLegacyJvmClasspathFlags() throws Exception {
        VersionData profile = loadFixture("/loaders/neoforge-26.1.2.130-version.json");
        assertTrue(profile.libraries.stream().anyMatch(library -> "net.neoforged.fancymodloader:loader:11.0.15".equals(library.name)));
        List<String> jvm = ProfileArguments.normalizeJvmArguments(ProfileArguments.collect(List.of(profile), true,
                Map.of("library_directory", "/game/libraries")));
        List<String> game = ProfileArguments.collect(List.of(profile), false, Map.of());
        assertEquals("net.neoforged.fml.startup.Client", profile.mainClass);
        assertTrue(jvm.contains("--add-opens"));
        assertTrue(jvm.contains("--add-exports"));
        assertTrue(jvm.stream().anyMatch(value -> value.equals("-DlibraryDirectory=/game/libraries")));
        assertTrue(game.containsAll(List.of("--fml.neoForgeVersion", "26.1.2.130", "--fml.mcVersion", "26.1.2")));

        List<String> normalized = ProfileArguments.normalizeJvmArguments(new ArrayList<>(List.of(
                "-cp", "old-classpath", "-Djava.library.path=/old/natives", "-Xmx2G", "-Dvalue=${missing}")));
        assertEquals(List.of("-Xmx2G", "-Dvalue="), normalized);
    }

    @Test
    public void mergesLoaderVersionsAndClassifiersWithStableOrdering() {
        List<String> vanilla = List.of(
                "/game/versions/1.21.1/1.21.1.jar",
                "/game/libraries/org/example/core/1.0/core-1.0.jar",
                "/game/libraries/org/example/native/1.0/native-1.0-linux.jar");
        List<String> loader = List.of(
                "/game/libraries/org/example/core/2.0/core-2.0.jar",
                "/game/libraries/org/example/native/1.0/native-1.0-windows.jar",
                "/game/libraries/net/neoforged/loader/1.0/loader-1.0.jar");
        assertEquals(List.of(vanilla.get(0), loader.get(0), vanilla.get(2), loader.get(1), loader.get(2)),
                GameLauncher.mergeLoaderClasspath(vanilla, loader));

        List<String> replacement = List.of("/game/libraries/org/example/core/1.0/core-1.0.jar");
        assertEquals(List.of(vanilla.get(0), replacement.get(0), vanilla.get(2)),
                GameLauncher.mergeLoaderClasspath(vanilla, replacement));
    }

    @Test
    public void resolvesForge1201ProfileAndLaunchArguments() throws Exception {
        VersionData profile = loadFixture("/loaders/forge-1.20.1-47.4.32-version.json");
        assertEquals("1.20.1-forge-47.4.32", profile.id);
        assertEquals("cpw.mods.bootstraplauncher.BootstrapLauncher", profile.mainClass);
        List<String> jvm = ProfileArguments.normalizeJvmArguments(ProfileArguments.collect(List.of(profile), true,
                Map.of("library_directory", "/game/libraries", "classpath_separator", ":")));
        List<String> game = ProfileArguments.collect(List.of(profile), false, Map.of());
        assertTrue(jvm.contains("--add-modules"));
        assertTrue(jvm.contains("ALL-MODULE-PATH"));
        assertTrue(jvm.stream().anyMatch(value -> value.contains("/game/libraries/cpw/mods/bootstraplauncher/1.1.2")));
        assertTrue(game.containsAll(List.of("--launchTarget", "forgeclient", "--fml.forgeVersion", "47.4.32")));
    }

    @Test
    public void resolvesLegacyNeoForge1201ProfileAndLaunchArguments() throws Exception {
        VersionData profile = loadFixture("/loaders/neoforge-legacy-1.20.1-47.1.106-version.json");
        assertEquals("1.20.1-forge-47.1.106", profile.id);
        assertEquals("cpw.mods.bootstraplauncher.BootstrapLauncher", profile.mainClass);
        List<String> jvm = ProfileArguments.normalizeJvmArguments(ProfileArguments.collect(List.of(profile), true,
                Map.of("library_directory", "/game/libraries", "classpath_separator", ":")));
        List<String> game = ProfileArguments.collect(List.of(profile), false, Map.of());
        assertTrue(jvm.contains("--add-modules"));
        assertTrue(jvm.stream().anyMatch(value -> value.contains("/game/libraries/cpw/mods/bootstraplauncher/1.1.2")));
        assertTrue(game.containsAll(List.of("--launchTarget", "forgeclient", "--fml.forgeVersion", "47.1.106", "--fml.mcVersion", "1.20.1")));
    }

    @Test
    public void resolvesForge263ProfileAndPreservesInstallerGeneratedUrlLessLibraryMetadata() throws Exception {
        VersionData profile = loadFixture("/loaders/forge-26.3-66.1.14-version.json");
        assertEquals("26.3-forge-66.1.14", profile.id);
        assertEquals("net.minecraftforge.bootstrap.ForgeBootstrap", profile.mainClass);
        assertTrue(ProfileArguments.collect(List.of(profile), false, Map.of())
                .containsAll(List.of("--launchTarget", "forge_client")));
        VersionData.Library client = profile.libraries.stream()
                .filter(library -> library.name.endsWith(":client")).findFirst().orElseThrow();
        assertEquals("", client.downloads.artifact.url);
        assertEquals("eaad6d0d50037e76705f6c43401d19a506014e57", client.downloads.artifact.sha1);
    }

    private VersionData loadFixture(String resource) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(getClass().getResourceAsStream(resource), StandardCharsets.UTF_8)) {
            return gson.fromJson(reader, VersionData.class);
        }
    }
}
