package md.dankert.dankertcraft.mods;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class ModrinthProjectIdTest {
    @Test
    public void responseWithLegacyIdNormalizesCanonicalProjectId() {
        ModrinthClient.Project project = ModrinthClient.parseProjectResponse("{\"id\":\"canonical-id\"}");
        assertEquals("canonical-id", project.id());
        assertEquals("canonical-id", project.project_id);
    }

    @Test
    public void canonicalProjectIdTakesPriorityAndBlankValuesAreMissing() {
        ModrinthClient.Project project = ModrinthClient.parseProjectResponse(
                "{\"project_id\":\"canonical\",\"id\":\"legacy\"}");
        assertEquals("canonical", project.id());
        assertNull(new ModrinthClient.Project().id());
    }
}
