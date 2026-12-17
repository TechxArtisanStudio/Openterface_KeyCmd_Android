package com.openterface.keymod;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Unit tests for MacroTimelineScheduler
 * Phase 1: Timeline expansion, min gap enforcement, backward compatibility
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class MacroTimelineSchedulerTest {

    @Test
    public void expandMacroToTimeline_emptyMacro_returnsEmptyList() {
        MacrosManager.Macro macro = createMacro();
        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandMacroToTimeline(macro, 80);
        assertTrue("Empty macro should produce empty timeline", timeline.isEmpty());
    }

    @Test
    public void expandMacroToTimeline_oldFormatTap_expandsToDownUp() {
        // Old format: action = "tap" (or null)
        MacrosManager.Macro macro = createMacro();
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 0));  // Key code 4 = 'a'

        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandMacroToTimeline(macro, 80);

        assertEquals("Tap should expand to 2 events", 2, timeline.size());
        assertEquals("First event should be down", "down", timeline.get(0).action);
        assertEquals("Second event should be up", "up", timeline.get(1).action);
        assertEquals("Down event at timestamp 0", 0, timeline.get(0).atMs);
        assertEquals("Up event at timestamp 80 (hold time)", 80, timeline.get(1).atMs);
    }

    @Test
    public void expandMacroToTimeline_newFormatDownUp_preservedAsIs() {
        // New format: explicit down/up
        MacrosManager.Macro macro = createMacro();
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 0, "down"));
        macro.keyEvents.add(new MacrosManager.KeyEvent(5, 0, 50, "down"));
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 100, "up"));
        macro.keyEvents.add(new MacrosManager.KeyEvent(5, 0, 150, "up"));

        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandMacroToTimeline(macro, 80);

        assertEquals("Should have 4 events", 4, timeline.size());
        assertEquals("Event 0: down at 0", 0, timeline.get(0).atMs);
        assertEquals("Event 1: down at 50", 50, timeline.get(1).atMs);
        assertEquals("Event 2: up at 100", 100, timeline.get(2).atMs);
        assertEquals("Event 3: up at 150", 150, timeline.get(3).atMs);
    }

    @Test
    public void expandMacroToTimeline_multipleTaps_expandsAll() {
        // Simulate "sajui" macro with 5 keys
        MacrosManager.Macro macro = createMacro();
        macro.keyEvents.add(new MacrosManager.KeyEvent(22, 0, 0));    // 's'
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 100));   // 'a'
        macro.keyEvents.add(new MacrosManager.KeyEvent(12, 0, 200));  // 'j'
        macro.keyEvents.add(new MacrosManager.KeyEvent(24, 0, 300));  // 'u'
        macro.keyEvents.add(new MacrosManager.KeyEvent(8, 0, 400));   // 'i'

        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandMacroToTimeline(macro, 80);

        assertEquals("5 taps should expand to 10 events", 10, timeline.size());

        // Verify first key 's'
        assertEquals("Event 0: 's' down at 0", 0, timeline.get(0).atMs);
        assertEquals("down", timeline.get(0).action);
        assertEquals("Event 1: 's' up at 80", 80, timeline.get(1).atMs);
        assertEquals("up", timeline.get(1).action);

        // Verify last key 'i'
        assertEquals("Event 8: 'i' down at 400", 400, timeline.get(8).atMs);
        assertEquals("down", timeline.get(8).action);
        assertEquals("Event 9: 'i' up at 480", 480, timeline.get(9).atMs);
        assertEquals("up", timeline.get(9).action);
    }

    @Test
    public void expandMacroToTimeline_sortedByTimestamp() {
        // Events out of order
        MacrosManager.Macro macro = createMacro();
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 200, "down"));
        macro.keyEvents.add(new MacrosManager.KeyEvent(5, 0, 100, "down"));
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 300, "up"));
        macro.keyEvents.add(new MacrosManager.KeyEvent(5, 0, 250, "up"));

        List<MacroTimelineScheduler.ScheduledEvent> timeline =
                MacroTimelineScheduler.expandMacroToTimeline(macro, 80);

        assertEquals("Should be sorted by timestamp", 100, timeline.get(0).atMs);
        assertEquals("Should be sorted by timestamp", 200, timeline.get(1).atMs);
        assertEquals("Should be sorted by timestamp", 250, timeline.get(2).atMs);
        assertEquals("Should be sorted by timestamp", 300, timeline.get(3).atMs);
    }

    @Test
    public void enforceMinGap_noGapNeeded_unchanged() {
        List<MacroTimelineScheduler.ScheduledEvent> timeline = new ArrayList<>();
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 4, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(80, 4, 0, "up"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(200, 5, 0, "down"));  // 200ms gap, > 100ms min
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(280, 5, 0, "up"));

        List<MacroTimelineScheduler.ScheduledEvent> result =
                MacroTimelineScheduler.enforceMinGap(timeline, 100);

        assertEquals("No adjustment needed", 200, result.get(2).atMs);
    }

    @Test
    public void enforceMinGap_gapTooSmall_adjusted() {
        List<MacroTimelineScheduler.ScheduledEvent> timeline = new ArrayList<>();
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 4, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(80, 4, 0, "up"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(50, 5, 0, "down"));  // Only 50ms gap, < 100ms min
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(130, 5, 0, "up"));

        List<MacroTimelineScheduler.ScheduledEvent> result =
                MacroTimelineScheduler.enforceMinGap(timeline, 100);

        // Second down should be adjusted to 100ms (0 + 100)
        assertEquals("Second down adjusted to 100ms", 100, result.get(2).atMs);
    }

    @Test
    public void enforceMinGap_multipleAdjustments_cascading() {
        List<MacroTimelineScheduler.ScheduledEvent> timeline = new ArrayList<>();
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 4, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(30, 5, 0, "down"));   // Adjust to 100
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(60, 6, 0, "down"));   // Adjust to 200

        List<MacroTimelineScheduler.ScheduledEvent> result =
                MacroTimelineScheduler.enforceMinGap(timeline, 100);

        assertEquals("First down at 0", 0, result.get(0).atMs);
        assertEquals("Second down adjusted to 100", 100, result.get(1).atMs);
        assertEquals("Third down adjusted to 200", 200, result.get(2).atMs);
    }

    @Test
    public void enforceMinGap_emptyList_returnsEmpty() {
        List<MacroTimelineScheduler.ScheduledEvent> timeline = new ArrayList<>();
        List<MacroTimelineScheduler.ScheduledEvent> result =
                MacroTimelineScheduler.enforceMinGap(timeline, 100);
        assertTrue("Empty list should remain empty", result.isEmpty());
    }

    @Test
    public void enforceMinGap_onlyUpEvents_noAdjustment() {
        // Up events should not trigger gap enforcement
        List<MacroTimelineScheduler.ScheduledEvent> timeline = new ArrayList<>();
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 4, 0, "up"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(10, 5, 0, "up"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(20, 6, 0, "up"));

        List<MacroTimelineScheduler.ScheduledEvent> result =
                MacroTimelineScheduler.enforceMinGap(timeline, 100);

        assertEquals("Up events not adjusted", 0, result.get(0).atMs);
        assertEquals("Up events not adjusted", 10, result.get(1).atMs);
        assertEquals("Up events not adjusted", 20, result.get(2).atMs);
    }

    @Test
    public void scheduledEvent_toString_containsAllFields() {
        MacroTimelineScheduler.ScheduledEvent event =
                new MacroTimelineScheduler.ScheduledEvent(100, 4, 1, "down");

        String str = event.toString();

        assertTrue("Should contain atMs", str.contains("100"));
        assertTrue("Should contain keyCode", str.contains("4"));
        assertTrue("Should contain modifiers", str.contains("1"));
        assertTrue("Should contain action", str.contains("down"));
    }

    @Test
    public void scheduledEvent_fromKeyEvent_copiesFields() {
        MacrosManager.KeyEvent keyEvent = new MacrosManager.KeyEvent(4, 1, 100, "down");
        MacroTimelineScheduler.ScheduledEvent event =
                new MacroTimelineScheduler.ScheduledEvent(keyEvent);

        assertEquals("atMs copied", 100, event.atMs);
        assertEquals("keyCode copied", 4, event.keyCode);
        assertEquals("modifiers copied", 1, event.modifiers);
        assertEquals("action copied", "down", event.action);
    }

    @Test
    public void scheduledEvent_fromKeyEventNullAction_defaultsToTap() {
        MacrosManager.KeyEvent keyEvent = new MacrosManager.KeyEvent(4, 0, 100);
        // action is "tap" by default in KeyEvent constructor
        MacroTimelineScheduler.ScheduledEvent event =
                new MacroTimelineScheduler.ScheduledEvent(keyEvent);

        assertEquals("Null action defaults to tap", "tap", event.action);
    }

    // Helper method to create a macro
    private MacrosManager.Macro createMacro() {
        MacrosManager.Macro macro = new MacrosManager.Macro();
        macro.id = System.currentTimeMillis();
        macro.name = "Test Macro";
        macro.keyEvents = new ArrayList<>();
        return macro;
    }
}
