package md.dankert.dankertcraft.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class JavaServiceTest {
    @Test
    public void choosesForgeJavaByMinecraftGeneration() {
        JavaService service = new JavaService("work");
        assertEquals(8, service.determineRequiredJavaVersionForLoader("1.13.2", LoaderType.FORGE));
        assertEquals(8, service.determineRequiredJavaVersionForLoader("1.14.4", LoaderType.FORGE));
        assertEquals(8, service.determineRequiredJavaVersionForLoader("1.15.2", LoaderType.FORGE));
        assertEquals(8, service.determineRequiredJavaVersionForLoader("1.16.5", LoaderType.FORGE));
        assertEquals(16, service.determineRequiredJavaVersionForLoader("1.17.1", LoaderType.FORGE));
        assertEquals(17, service.determineRequiredJavaVersionForLoader("1.18", LoaderType.FORGE));
        assertEquals(17, service.determineRequiredJavaVersionForLoader("1.18.2", LoaderType.FORGE));
        assertEquals(17, service.determineRequiredJavaVersionForLoader("1.19.4", LoaderType.FORGE));
        assertEquals(17, service.determineRequiredJavaVersionForLoader("1.20.1", LoaderType.NEOFORGE));
        assertEquals(21, service.determineRequiredJavaVersionForLoader("1.20.5", LoaderType.FORGE));
        assertEquals(21, service.determineRequiredJavaVersionForLoader("1.21.1", LoaderType.FORGE));
    }

    @Test
    public void existingGenericSelectionCoversLegacyAndModernMinecraft() {
        JavaService service = new JavaService("work");
        assertEquals(8, service.determineRequiredJavaVersion("1.16.5"));
        assertEquals(16, service.determineRequiredJavaVersion("1.17.1"));
        assertEquals(17, service.determineRequiredJavaVersion("1.20.1"));
        assertEquals(21, service.determineRequiredJavaVersion("1.20.5"));
        assertEquals(21, service.determineRequiredJavaVersion("1.21.1"));
        assertEquals(25, service.determineRequiredJavaVersion("26.1.2"));
    }
}
