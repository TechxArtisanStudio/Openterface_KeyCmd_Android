package com.openterface.keymod;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Frame-level macro scheduler with Phase 2 overlap/handoff support.
 *
 * Replaces the recursive Handler chain from Phase 1 with:
 * 1. Absolute-timestamp event execution (down/up pairs sorted by time)
 * 2. Multi-key simultaneous hold via sendKeyboardReport()
 * 3. Overlap/handoff: A up can occur after S down (key rolling)
 * 4. Modifier reference counting — modifiers stay active while ANY held key needs them
 * 5. forceReleaseAll() safety cleanup on completion/cancel
 * 6. 6-key HID limit validation with warning
 * 7. Frame-accurate timing (16.667ms per frame, not 16ms)
 */
public class MacroTimelineScheduler {

    private static final String TAG = "MacroTimelineScheduler";

    /** Exact frame duration at 60fps. Use framesToMs() to convert. */
    private static final double FRAME_DURATION_MS = 1000.0 / 60.0;  // 16.6667ms

    /** HID keyboard report supports max 6 simultaneous non-modifier keys. */
    private static final int MAX_HID_KEYS = 6;

    /** Delay threshold (ms) that breaks an overlap chain. 200ms ≈ 12 frames. */
    private static final long DELAY_BREAK_THRESHOLD_MS = 200;

    /**
     * BLE queue back-pressure threshold.
     * BLE write queue max is 24 (HID_KEY_QUEUE_MAX in BluetoothService).
     * To prevent queue overflow and report drops, we ensure down events are
     * spaced at least this far apart. Matches MIN_SAFE_INTERVAL_MS in MacrosManager.
     */
    private static final int MIN_DOWN_EVENT_GAP_MS = 150;

    // --- Instance state ---

    private final Handler handler = new Handler(Looper.getMainLooper());

    /** Currently held non-modifier keys. */
    private final Set<Integer> heldKeys = new HashSet<>();

    /**
     * Modifier reference counting.
     * Key: modifier bit (0x01=Ctrl, 0x02=Shift, 0x04=Alt, 0x08=Cmd)
     * Value: number of held key-events that require this modifier.
     * A modifier bit is active in heldModifiers iff its refcount > 0.
     */
    private final Map<Integer, Integer> modifierRefCounts = new HashMap<>();

    /**
     * Per-key modifier requirements.
     * Key: keyCode
     * Value: modifier bitmask that this key-event carries.
     * Used on "up" to know which modifier refcounts to decrement.
     */
    private final Map<Integer, Integer> keyModifierReqs = new HashMap<>();

    /** Combined modifier bitmask (derived from modifierRefCounts). */
    private int heldModifiers = 0;

    /** Pre-allocated buffer for sendKeyboardReport to reduce GC pressure. */
    private final int[] keyBuffer = new int[MAX_HID_KEYS];

    private volatile boolean cancelled = false;
    private volatile boolean completed = false;
    private MacroSchedulerListener listener;
    private ConnectionManager connectionManager;

    /** Timestamp of the last down event (for back-pressure). */
    private long lastDownEventTimeMs = -MIN_DOWN_EVENT_GAP_MS;

    // --- Listener interface ---

    public interface MacroSchedulerListener {
        void onEventExecuted(ScheduledEvent event, int index, int total);
        void onComplete();
        void onError(String error);
    }

    public void setListener(MacroSchedulerListener listener) {
        this.listener = listener;
    }

    // --- Frame conversion ---

    /**
     * Convert frame count to milliseconds with proper 60fps precision.
     * Uses 16.667ms per frame (not 16ms) to avoid cumulative drift.
     */
    public static long framesToMs(int frames) {
        return Math.round(frames * FRAME_DURATION_MS);
    }

    // --- Phase 1: Sequential expansion (unchanged) ---

    /**
     * Expand a macro (all tap events) into a sequential down/up timeline.
     * Each tap becomes: down at timestamp, up at timestamp + holdTimeMs.
     * Events are sorted by timestamp.
     */
    public static List<ScheduledEvent> expandMacroToTimeline(
            MacrosManager.Macro macro, long holdTimeMs) {
        List<ScheduledEvent> timeline = new ArrayList<>();

        for (MacrosManager.KeyEvent ke : macro.keyEvents) {
            if ("down".equals(ke.action) || "up".equals(ke.action)) {
                timeline.add(new ScheduledEvent(ke));
            } else {
                // "tap" or null → expand to down + up
                timeline.add(new ScheduledEvent(
                        ke.timestamp, ke.keyCode, ke.modifiers, "down"));
                timeline.add(new ScheduledEvent(
                        ke.timestamp + holdTimeMs, ke.keyCode, ke.modifiers, "up"));
            }
        }

        Collections.sort(timeline, (a, b) -> Long.compare(a.atMs, b.atMs));
        return timeline;
    }

    // --- Phase 2: Overlap expansion ---

    /**
     * Expand a macro with overlap/handoff timing.
     *
     * Algorithm:
     * 1. Split key events into groups separated by delays (>200ms gaps).
     *    Delays break the overlap chain. Each group tracks its delay offset
     *    from the previous group's end.
     * 2. Within each group, generate overlapping down/up events:
     *    - Key[i] down at T[i]
     *    - Key[i+1] down at T[i] + overlapFrames
     *    - Key[i] up at Key[i+1].down + holdAfterNextDownFrames
     *    - Last key up at lastDown + holdTimeMs
     * 3. Groups are separated by the original delay.
     *
     * Explicit down/up events in the macro are passed through unchanged.
     *
     * @param macro         The macro to expand (must have overlapFrames > 0)
     * @param holdTimeMs    How long the last key in a group is held
     * @return              Sorted timeline of ScheduledEvents
     */
    public static List<ScheduledEvent> expandWithOverlap(
            MacrosManager.Macro macro, long holdTimeMs) {

        long overlapMs = framesToMs(macro.overlapFrames);
        long holdAfterMs = framesToMs(macro.holdAfterNextDownFrames);

        // Step 1: Split into groups by delay breaks
        List<List<MacrosManager.KeyEvent>> groups = splitIntoGroups(macro.keyEvents);
        List<Long> groupDelays = computeGroupDelays(macro.keyEvents);

        // Step 2: Build timeline with overlap within each group
        List<ScheduledEvent> timeline = new ArrayList<>();
        long groupStartTime = 0;

        for (int g = 0; g < groups.size(); g++) {
            List<MacrosManager.KeyEvent> group = groups.get(g);
            if (group.isEmpty()) continue;

            // Apply delay offset for groups after the first
            if (g > 0) {
                long prevEnd = timeline.isEmpty() ? 0
                        : timeline.get(timeline.size() - 1).atMs;
                long delay = groupDelays.get(g);
                groupStartTime = prevEnd + delay;
            }

            // Separate explicit down/up events from tap events
            List<MacrosManager.KeyEvent> tapKeys = new ArrayList<>();
            for (MacrosManager.KeyEvent ke : group) {
                if ("down".equals(ke.action) || "up".equals(ke.action)) {
                    // Explicit events pass through with group offset
                    timeline.add(new ScheduledEvent(
                            groupStartTime + ke.timestamp,
                            ke.keyCode, ke.modifiers, ke.action));
                } else {
                    tapKeys.add(ke);
                }
            }

            // Generate overlapping down/up for tap keys
            if (!tapKeys.isEmpty()) {
                generateOverlapEvents(tapKeys, groupStartTime,
                        overlapMs, holdAfterMs, holdTimeMs, timeline);
            }
        }

        Collections.sort(timeline, (a, b) -> Long.compare(a.atMs, b.atMs));
        return timeline;
    }

    /**
     * Split key events into groups separated by large timestamp gaps (delays).
     * A gap >= DELAY_BREAK_THRESHOLD_MS starts a new group.
     * All keys within a group have timestamps relative to the group start (first key = 0).
     */
    private static List<List<MacrosManager.KeyEvent>> splitIntoGroups(
            List<MacrosManager.KeyEvent> keyEvents) {
        List<List<MacrosManager.KeyEvent>> groups = new ArrayList<>();
        List<MacrosManager.KeyEvent> current = new ArrayList<>();
        long groupBaseTimestamp = 0;

        for (int i = 0; i < keyEvents.size(); i++) {
            MacrosManager.KeyEvent ke = keyEvents.get(i);

            if (i > 0 && !current.isEmpty()) {
                long gap = ke.timestamp - keyEvents.get(i - 1).timestamp;
                if (gap >= DELAY_BREAK_THRESHOLD_MS) {
                    // Delay breaks the overlap chain
                    groups.add(current);
                    current = new ArrayList<>();
                    groupBaseTimestamp = ke.timestamp;
                }
            }

            // Add key with timestamp relative to group start
            current.add(new MacrosManager.KeyEvent(
                    ke.keyCode, ke.modifiers, ke.timestamp - groupBaseTimestamp, ke.action));
        }

        if (!current.isEmpty()) {
            groups.add(current);
        }
        return groups;
    }

    /**
     * Compute the delay (gap) before each group.
     * Index 0 = 0 (no delay before first group).
     * Index g > 0 = gap between last key of group g-1 and first key of group g.
     */
    private static List<Long> computeGroupDelays(List<MacrosManager.KeyEvent> keyEvents) {
        List<Long> delays = new ArrayList<>();
        if (keyEvents.isEmpty()) return delays;

        delays.add(0L); // First group has no delay

        for (int i = 1; i < keyEvents.size(); i++) {
            long gap = keyEvents.get(i).timestamp - keyEvents.get(i - 1).timestamp;
            if (gap >= DELAY_BREAK_THRESHOLD_MS) {
                delays.add(gap);
            }
        }

        return delays;
    }

    /**
     * Generate overlapping down/up events for a group of tap keys.
     *
     * For N keys with overlap:
     *   Key[0] down at T[0]
     *   Key[1] down at T[0] + overlapMs
     *   Key[0] up   at Key[1].down + holdAfterMs
     *   Key[2] down at Key[1].down + overlapMs
     *   Key[1] up   at Key[2].down + holdAfterMs
     *   ...
     *   Key[N-1] up at Key[N-1].down + holdTimeMs
     */
    private static void generateOverlapEvents(
            List<MacrosManager.KeyEvent> tapKeys,
            long groupStartTime,
            long overlapMs,
            long holdAfterMs,
            long holdTimeMs,
            List<ScheduledEvent> timeline) {

        long[] downTimes = new long[tapKeys.size()];

        // Calculate down times with overlap
        downTimes[0] = groupStartTime + tapKeys.get(0).timestamp;
        for (int i = 1; i < tapKeys.size(); i++) {
            // Each subsequent key's down is overlapMs after the previous key's down
            // (not the previous key's own timestamp — overlap is the spacing)
            downTimes[i] = downTimes[i - 1] + overlapMs;
        }

        // Generate down events
        for (int i = 0; i < tapKeys.size(); i++) {
            MacrosManager.KeyEvent ke = tapKeys.get(i);
            timeline.add(new ScheduledEvent(
                    downTimes[i], ke.keyCode, ke.modifiers, "down"));
        }

        // Generate up events
        for (int i = 0; i < tapKeys.size(); i++) {
            MacrosManager.KeyEvent ke = tapKeys.get(i);
            long upTime;
            if (i < tapKeys.size() - 1) {
                // Key[i] up at Key[i+1].down + holdAfterMs
                upTime = downTimes[i + 1] + holdAfterMs;
            } else {
                // Last key up at its own down + holdTimeMs
                upTime = downTimes[i] + holdTimeMs;
            }
            timeline.add(new ScheduledEvent(
                    upTime, ke.keyCode, ke.modifiers, "up"));
        }
    }

    // --- Phase 1: enforceMinGap (unchanged, only used for non-overlap macros) ---

    /**
     * Ensure minimum gap between consecutive down events.
     * Only called for non-overlap macros (Phase 1 path).
     */
    public static List<ScheduledEvent> enforceMinGap(
            List<ScheduledEvent> timeline, int minGapMs) {
        if (timeline.isEmpty()) return timeline;

        List<ScheduledEvent> result = new ArrayList<>();
        long lastDownTime = -minGapMs;

        for (ScheduledEvent e : timeline) {
            ScheduledEvent adjusted = new ScheduledEvent(
                    e.atMs, e.keyCode, e.modifiers, e.action);

            if ("down".equals(e.action)) {
                if (e.atMs - lastDownTime < minGapMs) {
                    adjusted.atMs = lastDownTime + minGapMs;
                    Log.v(TAG, "Adjusted down event gap: keyCode=" + e.keyCode
                            + " from " + e.atMs + " to " + adjusted.atMs);
                }
                lastDownTime = adjusted.atMs;
            }

            result.add(adjusted);
        }

        Collections.sort(result, (a, b) -> Long.compare(a.atMs, b.atMs));
        return result;
    }

    // --- Execution ---

    /**
     * Execute a timeline of scheduled events.
     */
    public void execute(List<ScheduledEvent> timeline, ConnectionManager cm) {
        if (timeline == null || timeline.isEmpty()) {
            Log.w(TAG, "Empty timeline, nothing to execute");
            if (listener != null) listener.onComplete();
            return;
        }

        this.connectionManager = cm;
        this.cancelled = false;
        this.completed = false;
        this.heldKeys.clear();
        this.heldModifiers = 0;
        this.modifierRefCounts.clear();
        this.keyModifierReqs.clear();
        this.lastDownEventTimeMs = -MIN_DOWN_EVENT_GAP_MS;

        long startTime = android.os.SystemClock.elapsedRealtime();
        Log.v(TAG, "Starting timeline execution with " + timeline.size() + " events");

        executeFromIndex(timeline, startTime, 0);
    }

    private void executeFromIndex(
            List<ScheduledEvent> timeline, long startTime, int index) {
        if (cancelled) {
            Log.v(TAG, "Timeline execution cancelled at index " + index);
            forceReleaseAll();
            return;
        }

        if (index >= timeline.size()) {
            completed = true;
            Log.v(TAG, "Timeline execution complete");
            forceReleaseAll();
            if (listener != null) listener.onComplete();
            return;
        }

        ScheduledEvent event = timeline.get(index);
        long elapsed = android.os.SystemClock.elapsedRealtime() - startTime;
        long delay = Math.max(0, event.atMs - elapsed);

        // Back-pressure: ensure down events are spaced at least MIN_DOWN_EVENT_GAP_MS apart
        // to prevent BLE queue overflow and report drops
        if ("down".equals(event.action)) {
            long timeSinceLastDown = elapsed - lastDownEventTimeMs;
            if (timeSinceLastDown < MIN_DOWN_EVENT_GAP_MS) {
                long extraDelay = MIN_DOWN_EVENT_GAP_MS - timeSinceLastDown;
                delay = Math.max(delay, extraDelay);
                Log.v(TAG, "Back-pressure: delaying down event by " + extraDelay + "ms"
                        + " (keyCode=" + event.keyCode + ")");
            }
        }

        handler.postDelayed(() -> {
            if (cancelled) {
                forceReleaseAll();
                return;
            }

            if (connectionManager == null || !connectionManager.isConnected()) {
                Log.w(TAG, "Connection lost during timeline execution at index " + index);
                forceReleaseAll();
                if (listener != null) listener.onError("Connection lost");
                return;
            }

            applyEvent(event);

            // Track last down event time for back-pressure
            if ("down".equals(event.action)) {
                lastDownEventTimeMs = android.os.SystemClock.elapsedRealtime() - startTime;
            }

            if (listener != null) {
                listener.onEventExecuted(event, index, timeline.size());
            }

            executeFromIndex(timeline, startTime, index + 1);
        }, delay);
    }

    /**
     * Apply a single event, updating held-keys and modifier state.
     *
     * Modifier reference counting (Phase 2 fix #1):
     * - On "down": increment refcount for each modifier bit the event carries.
     *   Store the event's modifier mask in keyModifierReqs for this keyCode.
     * - On "up": look up the key's modifier requirements from keyModifierReqs,
     *   decrement refcounts, remove modifier bits only when refcount reaches 0.
     *
     * This ensures that when key A (with Ctrl) is released while key B (also with Ctrl)
     * is still held, Ctrl stays active.
     */
    private void applyEvent(ScheduledEvent event) {
        if ("down".equals(event.action)) {
            heldKeys.add(event.keyCode);
            keyModifierReqs.put(event.keyCode, event.modifiers);
            addModifierRefs(event.modifiers);
            Log.v(TAG, "Key down: keyCode=" + event.keyCode
                    + ", modifiers=0x" + Integer.toHexString(event.modifiers)
                    + ", heldKeys=" + heldKeys.size()
                    + ", heldModifiers=0x" + Integer.toHexString(heldModifiers));
        } else if ("up".equals(event.action)) {
            heldKeys.remove(event.keyCode);
            Integer reqs = keyModifierReqs.remove(event.keyCode);
            if (reqs != null) {
                removeModifierRefs(reqs);
            }
            Log.v(TAG, "Key up: keyCode=" + event.keyCode
                    + ", heldKeys=" + heldKeys.size()
                    + ", heldModifiers=0x" + Integer.toHexString(heldModifiers));
        }

        sendCombinedReport();
    }

    /**
     * Increment reference counts for each modifier bit in the mask.
     */
    private void addModifierRefs(int modifierMask) {
        for (int bit = 0; bit < 8; bit++) {
            int mod = 1 << bit;
            if ((modifierMask & mod) != 0) {
                modifierRefCounts.merge(mod, 1, Integer::sum);
            }
        }
        recalcHeldModifiers();
    }

    /**
     * Decrement reference counts for each modifier bit in the mask.
     */
    private void removeModifierRefs(int modifierMask) {
        for (int bit = 0; bit < 8; bit++) {
            int mod = 1 << bit;
            if ((modifierMask & mod) != 0) {
                Integer count = modifierRefCounts.get(mod);
                if (count != null) {
                    if (count <= 1) {
                        modifierRefCounts.remove(mod);
                    } else {
                        modifierRefCounts.put(mod, count - 1);
                    }
                }
            }
        }
        recalcHeldModifiers();
    }

    /**
     * Recalculate heldModifiers from modifierRefCounts.
     * A modifier bit is active iff its refcount > 0.
     */
    private void recalcHeldModifiers() {
        heldModifiers = 0;
        for (Map.Entry<Integer, Integer> entry : modifierRefCounts.entrySet()) {
            if (entry.getValue() > 0) {
                heldModifiers |= entry.getKey();
            }
        }
    }

    /**
     * Send a combined HID keyboard report with all currently held keys.
     *
     * Phase 2 fixes:
     * - Pre-allocated buffer (fix #10: reduce GC pressure)
     * - 6-key limit validation with warning (fix #3)
     */
    private void sendCombinedReport() {
        if (connectionManager == null) return;

        int keyCount = heldKeys.size();

        // Validate 6-key HID limit
        if (keyCount > MAX_HID_KEYS) {
            Log.w(TAG, "HID 6-key limit exceeded: " + keyCount
                    + " keys held. Keys beyond 6 will be dropped. "
                    + "Consider reducing overlap or splitting the macro.");
        }

        // Use pre-allocated buffer, capped at MAX_HID_KEYS
        int reportSize = Math.min(keyCount, MAX_HID_KEYS);
        int i = 0;
        for (int k : heldKeys) {
            if (i >= reportSize) break;
            keyBuffer[i++] = k;
        }

        // Build the report array (copy from buffer to avoid exposing internal state)
        int[] keys = new int[reportSize];
        System.arraycopy(keyBuffer, 0, keys, 0, reportSize);

        connectionManager.sendKeyboardReport(heldModifiers, keys);
    }

    /**
     * Force release all held keys and modifiers.
     * Safety cleanup called on completion, cancel, or error.
     */
    public void forceReleaseAll() {
        heldKeys.clear();
        heldModifiers = 0;
        modifierRefCounts.clear();
        keyModifierReqs.clear();

        if (connectionManager != null) {
            connectionManager.sendKeyboardReport(0, new int[0]);
            Log.v(TAG, "Force released all keys");
        }
    }

    /**
     * Cancel execution. The scheduler will stop after the current event
     * and force-release all held keys.
     */
    public void cancel() {
        if (!completed) {
            cancelled = true;
            Log.v(TAG, "Cancelling timeline execution");
        }
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public boolean isCompleted() {
        return completed;
    }

    // --- ScheduledEvent data class ---

    /**
     * A single event in the macro timeline.
     * Each event has an absolute timestamp (atMs), a key code, modifier mask,
     * and action ("down" or "up").
     */
    public static class ScheduledEvent {
        public long atMs;
        public int keyCode;
        public int modifiers;
        public String action;  // "down" | "up"

        public ScheduledEvent(long atMs, int keyCode, int modifiers, String action) {
            this.atMs = atMs;
            this.keyCode = keyCode;
            this.modifiers = modifiers;
            this.action = action;
        }

        public ScheduledEvent(MacrosManager.KeyEvent ke) {
            this.atMs = ke.timestamp;
            this.keyCode = ke.keyCode;
            this.modifiers = ke.modifiers;
            this.action = ke.action != null ? ke.action : "tap";
        }

        @Override
        public String toString() {
            return "ScheduledEvent{atMs=" + atMs + ", keyCode=" + keyCode
                    + ", modifiers=0x" + Integer.toHexString(modifiers)
                    + ", action=" + action + "}";
        }
    }
}
