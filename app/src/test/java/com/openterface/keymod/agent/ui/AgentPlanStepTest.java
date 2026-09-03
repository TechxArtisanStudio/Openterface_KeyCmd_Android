package com.openterface.keymod.agent.ui;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Unit tests for {@link AgentPlanStep}.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AgentPlanStepTest {

    // ── Kind enum ───────────────────────────────────────────────────────

    @Test
    public void testKindEnumValues() {
        AgentPlanStep.Kind[] kinds = AgentPlanStep.Kind.values();
        assertEquals("Should have exactly 3 kinds", 3, kinds.length);
        assertNotNull(AgentPlanStep.Kind.TERMINAL);
        assertNotNull(AgentPlanStep.Kind.MACRO);
        assertNotNull(AgentPlanStep.Kind.HID);
    }

    // ── toJSONObject ────────────────────────────────────────────────────

    @Test
    public void testToJSONObjectTerminal() throws Exception {
        AgentPlanStep step = new AgentPlanStep(1, "Run ls", "List files",
                AgentPlanStep.Kind.TERMINAL);
        JSONObject json = step.toJSONObject();
        assertEquals(1, json.getInt("index"));
        assertEquals("Run ls", json.getString("title"));
        assertEquals("List files", json.getString("subtitle"));
        assertEquals("TERMINAL", json.getString("kind"));
    }

    @Test
    public void testToJSONObjectHid() throws Exception {
        AgentPlanStep step = new AgentPlanStep(2, "Press Enter", null,
                AgentPlanStep.Kind.HID);
        JSONObject json = step.toJSONObject();
        assertEquals(2, json.getInt("index"));
        assertEquals("Press Enter", json.getString("title"));
        assertFalse("Null subtitle should be absent from JSON", json.has("subtitle"));
        assertEquals("HID", json.getString("kind"));
    }

    @Test
    public void testToJSONObjectMacro() throws Exception {
        AgentPlanStep step = new AgentPlanStep(0, "Run macro", "Deploy",
                AgentPlanStep.Kind.MACRO);
        JSONObject json = step.toJSONObject();
        assertEquals(0, json.getInt("index"));
        assertEquals("MACRO", json.getString("kind"));
    }

    @Test
    public void testToJSONObjectNullSubtitle() throws Exception {
        AgentPlanStep step = new AgentPlanStep(5, "Step", null,
                AgentPlanStep.Kind.TERMINAL);
        JSONObject json = step.toJSONObject();
        // org.json: put(key, null) removes the key
        assertFalse("Null subtitle should not be in JSON", json.has("subtitle"));
    }

    // ── fromJSONObject ──────────────────────────────────────────────────

    @Test
    public void testFromJSONObjectRoundTrip() {
        AgentPlanStep original = new AgentPlanStep(3, "Check status",
                "Verify service", AgentPlanStep.Kind.TERMINAL);
        JSONObject json = original.toJSONObject();
        AgentPlanStep restored = AgentPlanStep.fromJSONObject(json);

        assertEquals(original.index, restored.index);
        assertEquals(original.title, restored.title);
        assertEquals(original.subtitle, restored.subtitle);
        assertEquals(original.kind, restored.kind);
    }

    @Test
    public void testFromJSONObjectRoundTripWithNullSubtitle() {
        AgentPlanStep original = new AgentPlanStep(1, "Press key", null,
                AgentPlanStep.Kind.HID);
        JSONObject json = original.toJSONObject();
        AgentPlanStep restored = AgentPlanStep.fromJSONObject(json);

        assertEquals(original.index, restored.index);
        assertEquals(original.title, restored.title);
        assertNull("Null subtitle should survive round trip", restored.subtitle);
        assertEquals(original.kind, restored.kind);
    }

    @Test
    public void testFromJSONObjectMissingFields() {
        JSONObject empty = new JSONObject();
        AgentPlanStep step = AgentPlanStep.fromJSONObject(empty);

        assertEquals("Missing index should default to 0", 0, step.index);
        assertEquals("Missing title should default to 'Step'", "Step", step.title);
        assertNull("Missing subtitle should be null", step.subtitle);
        assertEquals("Missing kind should default to TERMINAL",
                AgentPlanStep.Kind.TERMINAL, step.kind);
    }

    @Test
    public void testFromJSONObjectInvalidKind() {
        JSONObject json = new JSONObject();
        try {
            json.put("index", 1);
            json.put("title", "Test");
            json.put("kind", "INVALID_KIND");
        } catch (Exception e) {
            fail("JSON setup failed: " + e.getMessage());
        }

        AgentPlanStep step = AgentPlanStep.fromJSONObject(json);
        assertEquals("Invalid kind should fallback to TERMINAL",
                AgentPlanStep.Kind.TERMINAL, step.kind);
    }

    @Test
    public void testFromJSONObjectAllKinds() {
        for (AgentPlanStep.Kind kind : AgentPlanStep.Kind.values()) {
            AgentPlanStep original = new AgentPlanStep(0, "test", null, kind);
            JSONObject json = original.toJSONObject();
            AgentPlanStep restored = AgentPlanStep.fromJSONObject(json);
            assertEquals("Kind " + kind + " should survive round trip",
                    kind, restored.kind);
        }
    }
}
