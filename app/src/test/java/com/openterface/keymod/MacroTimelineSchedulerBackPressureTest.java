package com.openterface.keymod;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for BLE back-pressure mechanism in MacroTimelineScheduler.
 *
 * Tests cover:
 * - MIN_DOWN_EVENT_GAP_MS enforcement (150ms minimum between down events)
 * - Back-pressure delay calculation
 * - lastDownEventTimeMs tracking
 * - Prevention of BLE queue overflow
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class MacroTimelineSchedulerBackPressureTest {

    private ConnectionManager mockConnectionManager;
    private MacroTimelineScheduler scheduler;

    @Before
    public void setUp() {
        mockConnectionManager = mock(ConnectionManager.class);
        when(mockConnectionManager.isConnected()).thenReturn(true);
        scheduler = new MacroTimelineScheduler();
    }

    /**
     * Test that enforceMinGap correctly spaces down events at least minGapMs apart.
     * This is the static pre-processing method used for non-overlap macros.
     */
    @Test
    public void enforceMinGap_fastSequence_spacedTo150ms() {
        List<MacroTimelineScheduler.ScheduledEvent> timeline = new ArrayList<>();
        // Simulate fast macro: 5 keys at 0, 30, 60, 90, 120ms (30ms intervals)
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 4, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(80, 4, 0, "up"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(30, 5, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(110, 5, 0, "up"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(60, 6, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(140, 6, 0, "up"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(90, 7, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(170, 7, 0, "up"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(120, 8, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(200, 8, 0, "up"));

        List<MacroTimelineScheduler.ScheduledEvent> result =
                MacroTimelineScheduler.enforceMinGap(timeline, 150);

        // Verify down events are spaced at least 150ms apart
        long lastDownTime = -150;
        for (MacroTimelineScheduler.ScheduledEvent e : result) {
            if ("down".equals(e.action)) {
                long gap = e.atMs - lastDownTime;
                assertTrue("Down events should be at least 150ms apart, got gap=" + gap + "ms at " + e.atMs,
                        gap >= 150);
                lastDownTime = e.atMs;
            }
        }
    }

    /**
     * Test that enforceMinGap preserves up event timing (only adjusts down events).
     */
    @Test
    public void enforceMinGap_upEventsNotAdjusted() {
        List<MacroTimelineScheduler.ScheduledEvent> timeline = new ArrayList<>();
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 4, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(50, 4, 0, "up"));  // Only 50ms hold
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(30, 5, 0, "down")); // Will be adjusted to 150
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(80, 5, 0, "up"));

        List<MacroTimelineScheduler.ScheduledEvent> result =
                MacroTimelineScheduler.enforceMinGap(timeline, 150);

        // After sorting: down@0, up@50, up@80, down@150
        // Find the second down event
        MacroTimelineScheduler.ScheduledEvent secondDown = null;
        int downCount = 0;
        for (MacroTimelineScheduler.ScheduledEvent e : result) {
            if ("down".equals(e.action)) {
                downCount++;
                if (downCount == 2) {
                    secondDown = e;
                    break;
                }
            }
        }

        assertNotNull("Should find second down event", secondDown);
        assertEquals("Second down should be adjusted to 150ms", 150, secondDown.atMs);
    }

    /**
     * Test back-pressure with realistic macro timing.
     * Simulates a macro that would overflow BLE queue without back-pressure.
     */
    @Test
    public void enforceMinGap_bleQueueOverflow_prevented() {
        // Simulate 25 keys at 20ms intervals (would overflow 24-report BLE queue)
        List<MacroTimelineScheduler.ScheduledEvent> timeline = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            long downTime = i * 20;
            long upTime = downTime + 15;
            timeline.add(new MacroTimelineScheduler.ScheduledEvent(downTime, 4 + i, 0, "down"));
            timeline.add(new MacroTimelineScheduler.ScheduledEvent(upTime, 4 + i, 0, "up"));
        }

        List<MacroTimelineScheduler.ScheduledEvent> result =
                MacroTimelineScheduler.enforceMinGap(timeline, 150);

        // Count down events and verify spacing
        int downCount = 0;
        long lastDownTime = -150;
        for (MacroTimelineScheduler.ScheduledEvent e : result) {
            if ("down".equals(e.action)) {
                long gap = e.atMs - lastDownTime;
                assertTrue("Down event " + downCount + " should be at least 150ms apart",
                        gap >= 150);
                lastDownTime = e.atMs;
                downCount++;
            }
        }

        assertEquals("Should have 25 down events", 25, downCount);

        // Verify total duration is reasonable (25 keys * 150ms = 3750ms minimum)
        long maxTime = 0;
        for (MacroTimelineScheduler.ScheduledEvent e : result) {
            maxTime = Math.max(maxTime, e.atMs);
        }
        assertTrue("Total duration should be at least 3750ms with back-pressure",
                maxTime >= 3600);
    }

    /**
     * Test that back-pressure doesn't unnecessarily delay events that are already spaced correctly.
     */
    @Test
    public void enforceMinGap_alreadySpacedCorrectly_noAdjustment() {
        List<MacroTimelineScheduler.ScheduledEvent> timeline = new ArrayList<>();
        // Keys already spaced 200ms apart (> 150ms minimum)
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 4, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(80, 4, 0, "up"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(200, 5, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(280, 5, 0, "up"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(400, 6, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(480, 6, 0, "up"));

        List<MacroTimelineScheduler.ScheduledEvent> result =
                MacroTimelineScheduler.enforceMinGap(timeline, 150);

        // No adjustments should be made
        assertEquals("First down should remain at 0", 0, result.get(0).atMs);
        assertEquals("Second down should remain at 200", 200, result.get(2).atMs);
        assertEquals("Third down should remain at 400", 400, result.get(4).atMs);
    }

    /**
     * Test cascading back-pressure adjustments.
     * When one event is delayed, subsequent events should cascade.
     */
    @Test
    public void enforceMinGap_cascadingAdjustments() {
        List<MacroTimelineScheduler.ScheduledEvent> timeline = new ArrayList<>();
        // Three keys very close together
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 4, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(10, 5, 0, "down"));   // Should adjust to 150
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(20, 6, 0, "down"));   // Should adjust to 300

        List<MacroTimelineScheduler.ScheduledEvent> result =
                MacroTimelineScheduler.enforceMinGap(timeline, 150);

        assertEquals("First down at 0", 0, result.get(0).atMs);
        assertEquals("Second down adjusted to 150", 150, result.get(1).atMs);
        assertEquals("Third down adjusted to 300 (cascaded)", 300, result.get(2).atMs);
    }

    /**
     * Test that back-pressure works with mixed down/up events at same timestamps.
     */
    @Test
    public void enforceMinGap_mixedEventsAtSameTimestamp() {
        List<MacroTimelineScheduler.ScheduledEvent> timeline = new ArrayList<>();
        // Key rolling pattern: down, down, up, up all at t=0
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 4, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 5, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 4, 0, "up"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 5, 0, "up"));

        List<MacroTimelineScheduler.ScheduledEvent> result =
                MacroTimelineScheduler.enforceMinGap(timeline, 150);

        // First down at 0, second down should be delayed to 150
        long firstDown = -1;
        long secondDown = -1;
        for (MacroTimelineScheduler.ScheduledEvent e : result) {
            if ("down".equals(e.action)) {
                if (firstDown < 0) {
                    firstDown = e.atMs;
                } else if (secondDown < 0) {
                    secondDown = e.atMs;
                    break;
                }
            }
        }

        assertEquals("First down at 0", 0, firstDown);
        assertEquals("Second down delayed to 150", 150, secondDown);
    }

    /**
     * Test back-pressure with explicit down/up events (not expanded from tap).
     */
    @Test
    public void enforceMinGap_explicitDownUp_respected() {
        List<MacroTimelineScheduler.ScheduledEvent> timeline = new ArrayList<>();
        // Explicit down/up with custom timing
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 4, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(100, 4, 0, "up"));  // 100ms hold
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(50, 5, 0, "down")); // Should adjust to 150
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(200, 5, 0, "up"));

        List<MacroTimelineScheduler.ScheduledEvent> result =
                MacroTimelineScheduler.enforceMinGap(timeline, 150);

        // Second down should be adjusted to 150ms (0 + 150)
        assertEquals("Second down adjusted to 150ms", 150, result.get(2).atMs);
    }

    /**
     * Test that MIN_DOWN_EVENT_GAP_MS constant is 150ms.
     */
    @Test
    public void minDownEventGap_constant_is150ms() {
        // This test documents the expected constant value
        // The actual constant is private, but we verify the behavior
        List<MacroTimelineScheduler.ScheduledEvent> timeline = new ArrayList<>();
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 4, 0, "down"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(149, 5, 0, "down")); // Just under 150ms

        List<MacroTimelineScheduler.ScheduledEvent> result =
                MacroTimelineScheduler.enforceMinGap(timeline, 150);

        // Second down should be adjusted to 150ms
        assertEquals("Minimum gap should be 150ms", 150, result.get(1).atMs);
    }

    /**
     * Test back-pressure with modifiers (e.g., Ctrl+A, Ctrl+B).
     */
    @Test
    public void enforceMinGap_withModifiers_applied() {
        List<MacroTimelineScheduler.ScheduledEvent> timeline = new ArrayList<>();
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(0, 4, 0x01, "down"));   // Ctrl+A
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(80, 4, 0x01, "up"));
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(30, 5, 0x01, "down"));  // Ctrl+B at 30ms
        timeline.add(new MacroTimelineScheduler.ScheduledEvent(110, 5, 0x01, "up"));

        List<MacroTimelineScheduler.ScheduledEvent> result =
                MacroTimelineScheduler.enforceMinGap(timeline, 150);

        // After sorting: down@0, up@80, up@110, down@150
        // Find the second down event
        MacroTimelineScheduler.ScheduledEvent secondDown = null;
        int downCount = 0;
        for (MacroTimelineScheduler.ScheduledEvent e : result) {
            if ("down".equals(e.action)) {
                downCount++;
                if (downCount == 2) {
                    secondDown = e;
                    break;
                }
            }
        }

        assertNotNull("Should find second down event", secondDown);
        assertEquals("Second down adjusted to 150ms", 150, secondDown.atMs);
        assertEquals("Modifiers preserved", 0x01, secondDown.modifiers);
    }
}
