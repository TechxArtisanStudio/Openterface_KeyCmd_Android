package com.openterface.keymod.agent.ui;

import static org.junit.Assert.*;

import com.openterface.keymod.agent.core.AgentPlan;

import org.junit.Test;

import java.lang.reflect.Method;

/**
 * Unit tests for {@link EditPlanSheet}.
 *
 * <p>Tests the payload routing logic in getPayloadText/setPayloadFromText
 * which routes text to the correct field (command/keys/macroId) based on step kind.</p>
 */
public class EditPlanSheetTest {

    // ── Payload routing ───────────────────────────────────────────────

    @Test
    public void testEditableStepPayloadRouting() throws Exception {
        // Create a Sheet instance solely to invoke its private routing methods.
        // No Android UI framework is needed — the methods only switch on kind
        // and read/write EditableStep fields.
        EditPlanSheet sheet = new EditPlanSheet();

        Method getPayload = EditPlanSheet.class.getDeclaredMethod(
                "getPayloadText", EditPlanSheet.EditableStep.class);
        getPayload.setAccessible(true);

        Method setPayload = EditPlanSheet.class.getDeclaredMethod(
                "setPayloadFromText", EditPlanSheet.EditableStep.class, String.class);
        setPayload.setAccessible(true);

        // ── Terminal kind → routes to .command ──
        EditPlanSheet.EditableStep terminalStep =
                new EditPlanSheet.EditableStep(0, "Run ls", "ls -la", "", "", "terminal");
        assertEquals("ls -la", getPayload.invoke(sheet, terminalStep));

        setPayload.invoke(sheet, terminalStep, "pwd");
        assertEquals("pwd", terminalStep.command);
        assertEquals("", terminalStep.keys);     // keys untouched
        assertEquals("", terminalStep.macroId);  // macroId untouched

        // ── HID kind → routes to .keys ──
        EditPlanSheet.EditableStep hidStep =
                new EditPlanSheet.EditableStep(1, "Type text", "", "<CTRL>c", "", "hid");
        assertEquals("<CTRL>c", getPayload.invoke(sheet, hidStep));

        setPayload.invoke(sheet, hidStep, "<CMD>v");
        assertEquals("<CMD>v", hidStep.keys);
        assertEquals("", hidStep.command);   // command untouched
        assertEquals("", hidStep.macroId);   // macroId untouched

        // ── Macro kind → routes to .macroId ──
        EditPlanSheet.EditableStep macroStep =
                new EditPlanSheet.EditableStep(2, "Run macro", "", "", "macro_abc", "macro");
        assertEquals("macro_abc", getPayload.invoke(sheet, macroStep));

        setPayload.invoke(sheet, macroStep, "macro_xyz");
        assertEquals("macro_xyz", macroStep.macroId);
        assertEquals("", macroStep.command);  // command untouched
        assertEquals("", macroStep.keys);     // keys untouched

        // ── Unknown kind → falls through to default (command) ──
        EditPlanSheet.EditableStep unknownStep =
                new EditPlanSheet.EditableStep(3, "Unknown", "fallback_cmd", "", "", "unknown_kind");
        assertEquals("fallback_cmd", getPayload.invoke(sheet, unknownStep));

        setPayload.invoke(sheet, unknownStep, "new_fallback");
        assertEquals("new_fallback", unknownStep.command);
    }

    @Test
    public void testEditableStepConstructorFromAgentPlanStep() {
        // Verify that EditableStep(AgentPlan.Step) copies all fields correctly
        AgentPlan.Step original = new AgentPlan.Step(5, "Test Title",
                "echo hello", "<CTRL>s", "macro_1", "hid");
        EditPlanSheet.EditableStep es = new EditPlanSheet.EditableStep(original);

        assertEquals(5, es.index);
        assertEquals("Test Title", es.title);
        assertEquals("echo hello", es.command);
        assertEquals("<CTRL>s", es.keys);
        assertEquals("macro_1", es.macroId);
        assertEquals("hid", es.kind);
    }

    @Test
    public void testEditableStepConstructorNullSafety() {
        // null command/keys/macroId should become empty strings
        AgentPlan.Step stepWithNulls = new AgentPlan.Step(0, "Title",
                null, null, null, "terminal");
        EditPlanSheet.EditableStep es = new EditPlanSheet.EditableStep(stepWithNulls);

        assertEquals("", es.command);
        assertEquals("", es.keys);
        assertEquals("", es.macroId);
    }
}
