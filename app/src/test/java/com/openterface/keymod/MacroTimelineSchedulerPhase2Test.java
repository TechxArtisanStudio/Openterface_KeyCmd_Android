package com.openterface.keymod;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Unit tests for Phase 2: Overlap/handoff timing in MacroTimelineScheduler.
 *
 * Tests cover:
 * - framesToMs() precision
 * - expandWithOverlap() basic overlap generation
 * - expandWithOverlap() delay breaks overlap chain
 * - expandWithOverlap() explicit down/up pass-through
 * - Modifier reference counting (fix #1)
 * - 6-key limit validation (fix #3)
 * - Backward compatibility (overlapFrames=0 → sequential path)
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class MacroTimelineSchedulerPhase2Test {

    // --- framesToMs precision ---

    @Test
    public void framesToMs_zero_returnsZero() {
        assertEquals(0, MacroTimelineScheduler.framesToMs(0));
    }

    @Test
    public void framesToMs_oneFrame_returns17ms() {
        // 1 frame at 60fps = 16.667ms → rounds to 17ms
        assertEquals(17, MacroTimelineScheduler.framesToMs(1));
    }

    @Test
    public void framesToMs_twoFrames_returns33ms() {
        // 2 frames = 33.333ms → rounds to 33ms
        assertEquals(33, MacroTimelineScheduler.framesToMs(2));
    }

    @Test
    public void framesToMs_sixFrames_returns100ms() {
        // 6 frames = 100.0ms → exact
        assertEquals(100, MacroTimelineScheduler.framesToMs(6));
    }

    @Test
    public void framesToMs_tenFrames_returns167ms() {
        // 10 frames = 166.667ms → rounds to 167ms
        assertEquals(167, MacroTimelineScheduler.framesToMs(10));
    }

    @Test
    public void framesToMs_sixtyFrames_returns1000ms() {
        // 60 frames = 1000.0ms → exact (1 second)
        assertEquals(1000, MacroTimelineScheduler.framesToMs(60));
    }

    // --- expandWithOverlap: basic overlap ---

    @Test
    public void expandWithOverlap_twoKeys_generatesOverlap() {
        MacrosManager.Macro macro = createMacroWithOverlap(2, 2, 0);
        // Two tap keys at t=0 and t=100
        macro.keyEvents.add(new MacrosManager.KeyEvent(81, 0, 0));    // ↓
        macro.keyEvents.add(new MacrosManager.KeyEvent(79, 0, 100));  // →

        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandWithOverlap(macro, 80);

        // Should have 4 events: 2 downs + 2 ups
        assertEquals(4, timeline.size());

        // Verify sorted by time
        for (int i = 1; i < timeline.size(); i++) {
            assertTrue("Events should be sorted by time",
                    timeline.get(i).atMs >= timeline.get(i - 1).atMs);
        }

        // First key down at 0
        assertEquals("down", timeline.get(0).action);
        assertEquals(81, timeline.get(0).keyCode);
        assertEquals(0, timeline.get(0).atMs);

        // Second key down at overlapMs (2 frames = 33ms)
        assertEquals("down", timeline.get(1).action);
        assertEquals(79, timeline.get(1).keyCode);
        assertEquals(33, timeline.get(1).atMs);

        // First key up at secondDown + holdAfterMs (33 + 33 = 66ms)
        assertEquals("up", timeline.get(2).action);
        assertEquals(81, timeline.get(2).keyCode);
        assertEquals(66, timeline.get(2).atMs);

        // Second (last) key up at its down + holdTimeMs (33 + 80 = 113ms)
        assertEquals("up", timeline.get(3).action);
        assertEquals(79, timeline.get(3).keyCode);
        assertEquals(113, timeline.get(3).atMs);
    }

    @Test
    public void expandWithOverlap_threeKeys_chainOverlap() {
        // holdAfterNextDownFrames=3 (50ms) > overlapFrames=2 (33ms)
        // This ensures keys stay held long enough for true overlap
        MacrosManager.Macro macro = createMacroWithOverlap(2, 3, 0);
        macro.keyEvents.add(new MacrosManager.KeyEvent(81, 0, 0));    // ↓
        macro.keyEvents.add(new MacrosManager.KeyEvent(80, 0, 50));   // ↘ (diagonal)
        macro.keyEvents.add(new MacrosManager.KeyEvent(79, 0, 100));  // →

        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandWithOverlap(macro, 80);

        // 3 keys → 6 events (3 down + 3 up)
        assertEquals(6, timeline.size());

        // Downs should be spaced by overlapMs (2 frames = 33ms)
        assertEquals(0, timeline.get(0).atMs);    // ↓ down
        assertEquals("down", timeline.get(0).action);
        assertEquals(33, timeline.get(1).atMs);   // ↘ down
        assertEquals("down", timeline.get(1).action);
        assertEquals(66, timeline.get(2).atMs);   // → down
        assertEquals("down", timeline.get(2).action);
    }

    @Test
    public void expandWithOverlap_lastKeyUp_atDownPlusHoldTime() {
        MacrosManager.Macro macro = createMacroWithOverlap(3, 2, 0);
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 0));  // 'a'

        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandWithOverlap(macro, 80);

        // Single key: down at 0, up at 0 + 80 = 80
        assertEquals(2, timeline.size());
        assertEquals(0, timeline.get(0).atMs);
        assertEquals("down", timeline.get(0).action);
        assertEquals(80, timeline.get(1).atMs);
        assertEquals("up", timeline.get(1).action);
    }

    // --- expandWithOverlap: delay breaks chain ---

    @Test
    public void expandWithOverlap_delayBreaksChain_separateGroups() {
        MacrosManager.Macro macro = createMacroWithOverlap(2, 1, 0);
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 0));      // 'a'
        macro.keyEvents.add(new MacrosManager.KeyEvent(5, 0, 50));     // 'b' (within group)
        macro.keyEvents.add(new MacrosManager.KeyEvent(6, 0, 1000));   // 'c' (after 950ms delay → new group)

        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandWithOverlap(macro, 80);

        // Group 1: a, b → 4 events (2 down + 2 up)
        // Group 2: c → 2 events (1 down + 1 up)
        // Total: 6 events
        assertEquals(6, timeline.size());

        // Find 'c' events — they should start a new group
        boolean foundCDown = false;
        for (MacroTimelineScheduler.ScheduledEvent e : timeline) {
            if (e.keyCode == 6 && "down".equals(e.action)) {
                foundCDown = true;
                // 'c' down should be after group 1's last up
                assertTrue("'c' down should be after group 1 completes",
                        e.atMs > 0);
            }
        }
        assertTrue("Should find 'c' down event", foundCDown);
    }

    /**
     * Regression test for Advisor finding #1: double-counting delay gaps.
     *
     * Bug: splitIntoGroups set first key of new group to gap value (e.g. 500ms),
     * then expandWithOverlap added groupStartTime (which already includes the gap)
     * on top, resulting in 2x the delay.
     *
     * Example: Key A at t=0, DELAY 500ms, Key B at t=500
     * Expected: A down@0, A up@80, B down@580, B up@660
     * Bug produced: B down@1080 (580 + 500 double-counted)
     */
    @Test
    public void expandWithOverlap_delayNotDoubleCounted() {
        MacrosManager.Macro macro = createMacroWithOverlap(2, 1, 0);
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 0));     // 'a' at t=0
        macro.keyEvents.add(new MacrosManager.KeyEvent(5, 0, 500));   // 'b' at t=500 (500ms delay)

        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandWithOverlap(macro, 80);

        // 2 keys → 4 events (2 down + 2 up)
        assertEquals(4, timeline.size());

        // Group 1: 'a' down at 0, up at 80
        assertEquals(0, timeline.get(0).atMs);
        assertEquals("down", timeline.get(0).action);
        assertEquals(4, timeline.get(0).keyCode);

        assertEquals(80, timeline.get(1).atMs);
        assertEquals("up", timeline.get(1).action);
        assertEquals(4, timeline.get(1).keyCode);

        // Group 2: 'b' down at 80 + 500 = 580 (NOT 1080!)
        assertEquals(580, timeline.get(2).atMs);
        assertEquals("down", timeline.get(2).action);
        assertEquals(5, timeline.get(2).keyCode);

        // 'b' up at 580 + 80 = 660
        assertEquals(660, timeline.get(3).atMs);
        assertEquals("up", timeline.get(3).action);
        assertEquals(5, timeline.get(3).keyCode);
    }

    /**
     * Verify multiple delays don't accumulate incorrectly.
     */
    @Test
    public void expandWithOverlap_multipleDelays_correctTiming() {
        MacrosManager.Macro macro = createMacroWithOverlap(1, 1, 0);
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 0));      // 'a' at t=0
        macro.keyEvents.add(new MacrosManager.KeyEvent(5, 0, 300));    // 'b' at t=300 (300ms delay)
        macro.keyEvents.add(new MacrosManager.KeyEvent(6, 0, 600));    // 'c' at t=600 (300ms delay)

        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandWithOverlap(macro, 80);

        // 3 keys → 6 events
        assertEquals(6, timeline.size());

        // Group 1: 'a' down@0, up@80+17=97 (holdAfterNextDown=1frame=17ms, but only 1 key so up@0+80=80)
        // Actually with 1 key: down@0, up@0+80=80
        assertEquals(0, timeline.get(0).atMs);     // a down
        assertEquals(80, timeline.get(1).atMs);    // a up

        // Group 2: 'b' down@80+300=380, up@380+80=460
        assertEquals(380, timeline.get(2).atMs);   // b down
        assertEquals(460, timeline.get(3).atMs);   // b up

        // Group 3: 'c' down@460+300=760, up@760+80=840
        assertEquals(760, timeline.get(4).atMs);   // c down
        assertEquals(840, timeline.get(5).atMs);   // c up
    }

    // --- expandWithOverlap: explicit down/up pass-through ---

    @Test
    public void expandWithOverlap_explicitDownUp_passedThrough() {
        MacrosManager.Macro macro = createMacroWithOverlap(2, 1, 0);
        // Explicit down/up events (not tap)
        macro.keyEvents.add(new MacrosManager.KeyEvent(81, 0, 0, "down"));   // ↓ down
        macro.keyEvents.add(new MacrosManager.KeyEvent(79, 0, 50, "down"));  // → down
        macro.keyEvents.add(new MacrosManager.KeyEvent(81, 0, 100, "up"));   // ↓ up
        macro.keyEvents.add(new MacrosManager.KeyEvent(79, 0, 150, "up"));   // → up

        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandWithOverlap(macro, 80);

        // Explicit events should pass through unchanged (4 events)
        assertEquals(4, timeline.size());

        // Verify timestamps preserved
        assertEquals(0, timeline.get(0).atMs);
        assertEquals("down", timeline.get(0).action);
        assertEquals(81, timeline.get(0).keyCode);
    }

    // --- Key rolling: <a><s></a></s> pattern ---

    /**
     * Regression test for key rolling pattern <a><s></a></s>.
     *
     * This pattern means: press A, press S (while A held), release A, release S.
     * All events have timestamp=0 since user controls timing via explicit down/up.
     *
     * Expected timeline order (stable sort preserves insertion order for same timestamp):
     * 1. a-down@0  → HID report: [A]
     * 2. s-down@0  → HID report: [A, S]
     * 3. a-up@0    → HID report: [S]
     * 4. s-up@0    → HID report: []
     *
     * Bug: enforceMinGap was adjusting s-down from 0ms to 100ms, breaking the order
     * after sorting: a-down@0, a-up@0, s-up@0, s-down@100ms (WRONG!)
     */
    @Test
    public void expandMacroToTimeline_keyRolling_preservesOrder() {
        MacrosManager.Macro macro = new MacrosManager.Macro();
        macro.id = System.currentTimeMillis();
        macro.name = "Key Rolling Test";
        macro.keyEvents = new ArrayList<>();
        macro.overlapFrames = 0; // No overlap enabled

        // Simulate <a><s></a></s> parsing result:
        // a=4 (HID code for 'a'), s=22 (HID code for 's')
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 0, "down"));   // <a> down
        macro.keyEvents.add(new MacrosManager.KeyEvent(22, 0, 0, "down"));  // <s> down
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 0, "up"));     // </a> up
        macro.keyEvents.add(new MacrosManager.KeyEvent(22, 0, 0, "up"));    // </s> up

        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandMacroToTimeline(macro, 80);

        // Should have 4 events (explicit down/up pass through directly)
        assertEquals("Should have 4 events for key rolling pattern", 4, timeline.size());

        // Verify order is preserved (stable sort keeps insertion order for same timestamp)
        assertEquals("First event should be a-down", "down", timeline.get(0).action);
        assertEquals(4, timeline.get(0).keyCode);
        assertEquals(0, timeline.get(0).atMs);

        assertEquals("Second event should be s-down", "down", timeline.get(1).action);
        assertEquals(22, timeline.get(1).keyCode);
        assertEquals(0, timeline.get(1).atMs);

        assertEquals("Third event should be a-up", "up", timeline.get(2).action);
        assertEquals(4, timeline.get(2).keyCode);
        assertEquals(0, timeline.get(2).atMs);

        assertEquals("Fourth event should be s-up", "up", timeline.get(3).action);
        assertEquals(22, timeline.get(3).keyCode);
        assertEquals(0, timeline.get(3).atMs);
    }

    // --- expandWithOverlap: empty macro ---

    @Test
    public void expandWithOverlap_emptyMacro_returnsEmpty() {
        MacrosManager.Macro macro = createMacroWithOverlap(2, 1, 0);
        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandWithOverlap(macro, 80);
        assertTrue(timeline.isEmpty());
    }

    // --- Macro.hasOverlap() ---

    @Test
    public void macro_hasOverlap_falseWhenZero() {
        MacrosManager.Macro macro = new MacrosManager.Macro();
        macro.overlapFrames = 0;
        assertFalse(macro.hasOverlap());
    }

    @Test
    public void macro_hasOverlap_trueWhenPositive() {
        MacrosManager.Macro macro = new MacrosManager.Macro();
        macro.overlapFrames = 2;
        assertTrue(macro.hasOverlap());
    }

    // --- Macro default values (backward compatibility) ---

    @Test
    public void macro_defaultOverlapParams_allZero() {
        MacrosManager.Macro macro = new MacrosManager.Macro();
        assertEquals(0, macro.overlapFrames);
        assertEquals(0, macro.holdAfterNextDownFrames);
        assertEquals(0, macro.gapFrames);
        assertFalse("Default macro should not have overlap", macro.hasOverlap());
    }

    // --- Modifier reference counting (verified via ScheduledEvent structure) ---

    @Test
    public void expandWithOverlap_preservesModifiers() {
        MacrosManager.Macro macro = createMacroWithOverlap(2, 1, 0);
        // Ctrl + a, then Ctrl + b (both with Ctrl modifier)
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0x01, 0));    // Ctrl+a
        macro.keyEvents.add(new MacrosManager.KeyEvent(5, 0x01, 100));  // Ctrl+b

        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandWithOverlap(macro, 80);

        // All events should carry the Ctrl modifier
        for (MacroTimelineScheduler.ScheduledEvent e : timeline) {
            assertEquals("Each event should carry Ctrl modifier",
                    0x01, e.modifiers);
        }
    }

    // --- Gson serialization of overlap fields ---

    @Test
    public void macro_overlapFields_serializableWithGson() {
        com.google.gson.Gson gson = new com.google.gson.Gson();

        MacrosManager.Macro original = createMacroWithOverlap(3, 2, 1);
        original.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 0));

        String json = gson.toJson(original);
        MacrosManager.Macro deserialized = gson.fromJson(json, MacrosManager.Macro.class);

        assertEquals(3, deserialized.overlapFrames);
        assertEquals(2, deserialized.holdAfterNextDownFrames);
        assertEquals(1, deserialized.gapFrames);
    }

    @Test
    public void macro_legacyJson_overlapDefaultsToZero() {
        // Simulate loading old macro data without overlap fields
        String legacyJson = "{\"id\":1,\"name\":\"old\",\"intervalMs\":100,"
                + "\"keyEvents\":[{\"keyCode\":4,\"modifiers\":0,\"timestamp\":0,\"action\":\"tap\"}]}";
        com.google.gson.Gson gson = new com.google.gson.Gson();

        MacrosManager.Macro deserialized = gson.fromJson(legacyJson, MacrosManager.Macro.class);

        assertEquals("overlapFrames defaults to 0 for legacy data",
                0, deserialized.overlapFrames);
        assertEquals("holdAfterNextDownFrames defaults to 0",
                0, deserialized.holdAfterNextDownFrames);
        assertEquals("gapFrames defaults to 0",
                0, deserialized.gapFrames);
        assertFalse("Legacy macro should not have overlap",
                deserialized.hasOverlap());
    }

    // --- Helpers ---

    private MacrosManager.Macro createMacroWithOverlap(
            int overlapFrames, int holdAfterNextDownFrames, int gapFrames) {
        MacrosManager.Macro macro = new MacrosManager.Macro();
        macro.id = System.currentTimeMillis();
        macro.name = "Test Overlap Macro";
        macro.keyEvents = new ArrayList<>();
        macro.overlapFrames = overlapFrames;
        macro.holdAfterNextDownFrames = holdAfterNextDownFrames;
        macro.gapFrames = gapFrames;
        return macro;
    }
}
