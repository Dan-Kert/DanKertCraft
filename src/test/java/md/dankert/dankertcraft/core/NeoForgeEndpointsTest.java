package md.dankert.dankertcraft.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NeoForgeEndpointsTest {
    @Test
    public void restrictsInstallerDownloadsToOfficialHttpsHost() {
        assertTrue(NeoForgeEndpoints.isAllowedDownloadUrl(
                "https://maven.neoforged.net/releases/net/neoforged/neoforge/21.1.269/file.jar"));
        assertTrue(NeoForgeEndpoints.isAllowedDownloadUrl("https://MAVEN.NEOFORGED.NET/file.jar"));
        assertFalse(NeoForgeEndpoints.isAllowedDownloadUrl("http://maven.neoforged.net/file.jar"));
        assertFalse(NeoForgeEndpoints.isAllowedDownloadUrl("https://maven.neoforged.net.evil.example/file.jar"));
        assertFalse(NeoForgeEndpoints.isAllowedDownloadUrl("https://example.com/file.jar"));
        assertFalse(NeoForgeEndpoints.isAllowedDownloadUrl("https://user@maven.neoforged.net/file.jar"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsPathInjectionInVersion() {
        NeoForgeEndpoints.installer("21.1.269/../../evil");
    }

    @Test
    public void buildsLegacy1201InstallerUrl() {
        assertTrue(NeoForgeEndpoints.isLegacyCoordinate("1.20.1-47.1.106"));
        assertTrue(NeoForgeEndpoints.isValidVersion("1.20.1-47.1.106"));
        assertTrue(NeoForgeEndpoints.installer("1.20.1-47.1.106").equals(
                "https://maven.neoforged.net/releases/net/neoforged/forge/1.20.1-47.1.106/forge-1.20.1-47.1.106-installer.jar"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsLegacyPathInjection() {
        NeoForgeEndpoints.installer("1.20.1-47.1.106/../../evil");
    }
}
