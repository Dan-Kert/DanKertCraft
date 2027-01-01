package md.dankert.dankertcraft.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import org.junit.Test;

public class InstallerLoaderManagerTest {
    @Test
    public void createsUtf8LauncherProfilesOnlyWhenMissing() throws Exception {
        Path installDirectory = Files.createTempDirectory("installer-launcher-profiles");
        Path target = installDirectory.resolve("launcher_profiles.json");
        InstallerLoaderManager.ensureLauncherProfilesForTest(installDirectory.toFile());
        String created = Files.readString(target, StandardCharsets.UTF_8);
        assertTrue(JsonParser.parseString(created).getAsJsonObject().has("profiles"));
        assertEquals("{}", JsonParser.parseString(created).getAsJsonObject().get("profiles").toString());

        String existing = "{\"profiles\":{\"keep\":{\"name\":\"saved\"}}}";
        Files.writeString(target, existing, StandardCharsets.UTF_8);
        InstallerLoaderManager.ensureLauncherProfilesForTest(installDirectory.toFile());
        assertEquals(existing, Files.readString(target, StandardCharsets.UTF_8));
    }

    @Test
    public void formatsInstallerFailuresInRussianAndEnglish() {
        String russian = InstallerLoaderManager.formatInstallerFailureMessage("Forge", 1, "broken", "ru");
        String english = InstallerLoaderManager.formatInstallerFailureMessage("Forge", 1, "broken", "en");
        assertTrue(russian.contains("Установщик Forge"));
        assertTrue(russian.contains("broken"));
        assertTrue(english.contains("Forge installer failed"));
        assertTrue(english.contains("broken"));
        assertFalse(russian.equals(english));
    }

    @Test
    public void rollsBackNewGeneratedProfileWhenInstallFails() throws Exception {
        Path root = Files.createTempDirectory("installer-profile-rollback");
        Path generated = root.resolve("versions/loader/loader.json");
        TestManager manager = new TestManager(root.toString());

        try {
            manager.runWithRollback(generated.toFile(), () -> {
                Files.createDirectories(generated.getParent());
                Files.writeString(generated, "partial profile");
                throw new IOException("simulated cancellation");
            });
        } catch (IOException expected) {
            assertEquals("simulated cancellation", expected.getMessage());
        }

        assertFalse(Files.exists(generated));
        assertFalse(Files.exists(generated.getParent()));
    }

    @Test
    public void restoresPreviousGeneratedProfileWhenInstallFails() throws Exception {
        Path root = Files.createTempDirectory("installer-profile-restore");
        Path generated = root.resolve("versions/loader/loader.json");
        Files.createDirectories(generated.getParent());
        Files.writeString(generated, "previous valid profile");
        TestManager manager = new TestManager(root.toString());

        try {
            manager.runWithRollback(generated.toFile(), () -> {
                Files.writeString(generated, "partial replacement");
                throw new IOException("simulated failure");
            });
        } catch (IOException expected) {
            assertEquals("simulated failure", expected.getMessage());
        }

        assertEquals("previous valid profile", Files.readString(generated));
    }

    private static final class TestManager extends InstallerLoaderManager {
        TestManager(String workDir) { super(workDir); }
        @Override public LoaderType type() { return LoaderType.FORGE; }
        @Override public boolean isSupported(String mcVersion) { return true; }
        @Override public VersionData prepare(String mcVersion, String requestedLoaderVersion, String instanceName,
                                             InstallContext context) { return null; }
        @Override public VersionData loadCachedProfile(String mcVersion, String loaderVersion) { return null; }
        @Override public String resolveLoaderVersion(String mcVersion, String instanceName) { return null; }
        @Override protected String installerHost() { return "example.test"; }
        @Override protected String installerUrl(String loaderVersion) { return "https://example.test/installer.jar"; }
        @Override protected String installerSha1Url(String loaderVersion) { return "https://example.test/installer.jar.sha1"; }
        @Override protected String installerFileName(String loaderVersion) { return "installer.jar"; }
        @Override protected String profileIdPrefix() { return "forge-"; }
        @Override protected String loaderName() { return "Forge"; }
        void runWithRollback(java.io.File file, InstallerAction<Void> action) throws IOException {
            withGeneratedProfileRollback(file, action);
        }
    }
}
