package com.openterface.keymod;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Macros Manager - Handles recording, playback, and management of key sequences
 * Matches iOS MacrosManager.swift functionality
 */
public class MacrosManager {

    private static final String TAG = "MacrosManager";
    private static final String PREFS_NAME = "MacrosPrefs";
    private static final String KEY_MACROS_LIST = "macros_list";
    private static final String KEY_RECORDING = "is_recording";
    private static final String KEY_PLAYING = "is_playing";
    private static final int MIN_SAFE_INTERVAL_MS = 150;  // BLE 链路最低安全间隔（从 100ms 提高到 150ms 防止漏打）
    private static final int KEY_HOLD_TIME_MS = 80;       // 按键按住时间
    private static volatile MacrosManager instance;

    private final SharedPreferences prefs;
    private final Gson gson;
    private List<Macro> macros;
    private Macro currentRecordingMacro;
    private boolean isRecording;
    private volatile boolean isPlaying;
    private MacrosListener listener;
    private MacroTimelineScheduler currentScheduler;  // 当前执行的调度器

    // Background single-thread executor for macro playback to avoid blocking the main thread
    private static final ExecutorService MACRO_PLAYBACK_EXECUTOR =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "macro-playback");
                t.setDaemon(true);
                return t;
            });

    // Handler for posting callbacks back to the UI thread from background
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    public static MacrosManager getInstance(Context context) {
        if (instance == null) {
            synchronized (MacrosManager.class) {
                if (instance == null) {
                    instance = new MacrosManager(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    public MacrosManager(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        gson = new Gson();
        macros = loadMacros();
        // Recover from crash: reset stale recording/playing flags from previous session
        recoverFromCrash();
    }

    /**
     * Recover from a previous crashed session.
     * If the app was killed while recording or playing, the flags in SharedPreferences
     * will be stale. Reset them to prevent inconsistent state.
     */
    private void recoverFromCrash() {
        boolean wasRecording = prefs.getBoolean(KEY_RECORDING, false);
        boolean wasPlaying = prefs.getBoolean(KEY_PLAYING, false);

        if (wasRecording) {
            Log.w(TAG, "Recovering from crash: was recording, resetting state");
            prefs.edit().putBoolean(KEY_RECORDING, false).apply();
        }

        if (wasPlaying) {
            Log.w(TAG, "Recovering from crash: was playing, resetting state");
            prefs.edit().putBoolean(KEY_PLAYING, false).apply();
        }

        isRecording = false;
        isPlaying = false;
    }

    /**
     * Load macros from SharedPreferences with error handling.
     * If deserialization fails (corrupted JSON, schema mismatch), returns empty list
     * and logs the error instead of crashing.
     * Also migrates old macros to the current schema version.
     */
    private List<Macro> loadMacros() {
        String json = prefs.getString(KEY_MACROS_LIST, null);
        if (json == null) {
            return new ArrayList<>();
        }
        try {
            Type type = new TypeToken<List<Macro>>(){}.getType();
            List<Macro> result = gson.fromJson(json, type);
            if (result == null) {
                Log.w(TAG, "loadMacros: Gson returned null, returning empty list");
                return new ArrayList<>();
            }
            // Validate and migrate each macro
            List<Macro> validMacros = new ArrayList<>();
            boolean needsSave = false;
            for (int i = 0; i < result.size(); i++) {
                Macro m = result.get(i);
                if (m != null && m.keyEvents != null) {
                    // Migrate old macros (schemaVersion 0 or 1 → current version 2)
                    if (m.schemaVersion < 2) {
                        migrateMacro(m);
                        needsSave = true;
                    }
                    validMacros.add(m);
                } else {
                    Log.w(TAG, "loadMacros: skipping invalid macro at index " + i);
                }
            }
            // Save migrated macros back to preferences
            if (needsSave) {
                Log.v(TAG, "loadMacros: migrated " + validMacros.size() + " macros to schema version 2");
                macros = validMacros;
                saveMacros();
            }
            return validMacros;
        } catch (Exception e) {
            Log.e(TAG, "loadMacros: failed to deserialize macros, returning empty list", e);
            // Optionally: backup corrupted JSON for debugging
            // prefs.edit().putString("macros_list_corrupted_backup", json).apply();
            return new ArrayList<>();
        }
    }

    /**
     * Migrate a macro from an older schema version to the current version.
     * Currently migrates from version 1 (no schemaVersion field) to version 2.
     */
    private void migrateMacro(Macro m) {
        // Version 1 → 2: Ensure overlap fields have valid defaults
        // Gson will have set missing int fields to 0, which is correct for our defaults
        // But we explicitly set schemaVersion to mark it as migrated
        if (m.schemaVersion < 1) {
            // Version 0 (implicit): Old macro without schemaVersion field
            // Ensure keyEvents is initialized (should already be checked by caller)
            if (m.keyEvents == null) {
                m.keyEvents = new ArrayList<>();
            }
            // Ensure all KeyEvent actions are set (old macros might have null action)
            for (KeyEvent ke : m.keyEvents) {
                if (ke.action == null) {
                    ke.action = "tap";
                }
            }
            m.schemaVersion = 1;
        }
        if (m.schemaVersion < 2) {
            // Version 1 → 2: Phase 2 overlap fields already default to 0 via class definition
            // Just mark as version 2
            m.schemaVersion = 2;
        }
    }

    /**
     * Save macros to SharedPreferences with error handling.
     */
    private void saveMacros() {
        try {
            String json = gson.toJson(macros);
            prefs.edit().putString(KEY_MACROS_LIST, json).apply();
            Log.v(TAG, "Saved " + macros.size() + " macros");
        } catch (Exception e) {
            Log.e(TAG, "saveMacros: failed to serialize macros", e);
            // Don't crash - just log the error
        }
    }

    /**
     * Start recording a new macro
     */
    public void startRecording(String name) {
        if (isRecording) {
            Log.w(TAG, "Already recording a macro");
            return;
        }

        currentRecordingMacro = new Macro();
        currentRecordingMacro.name = name;
        currentRecordingMacro.id = System.currentTimeMillis();
        currentRecordingMacro.createdAt = System.currentTimeMillis();
        currentRecordingMacro.keyEvents = new ArrayList<>();
        isRecording = true;
        
        prefs.edit().putBoolean(KEY_RECORDING, true).apply();
        Log.v(TAG, "Started recording macro: " + name);
        
        if (listener != null) {
            listener.onRecordingStarted(currentRecordingMacro);
        }
    }

    /**
     * Stop recording and save the macro
     */
    public void stopRecording() {
        if (!isRecording || currentRecordingMacro == null) {
            return;
        }

        isRecording = false;
        prefs.edit().putBoolean(KEY_RECORDING, false).apply();
        
        if (currentRecordingMacro.keyEvents != null && !currentRecordingMacro.keyEvents.isEmpty()) {
            // Calculate total duration
            long lastTime = currentRecordingMacro.keyEvents.get(currentRecordingMacro.keyEvents.size() - 1).timestamp;
            currentRecordingMacro.duration = lastTime;
            
            macros.add(currentRecordingMacro);
            saveMacros();
            Log.v(TAG, "Saved macro: " + currentRecordingMacro.name + " with " + 
                  currentRecordingMacro.keyEvents.size() + " events");
            
            if (listener != null) {
                listener.onMacroSaved(currentRecordingMacro);
            }
        } else {
            Log.w(TAG, "Discarded empty macro");
        }
        
        currentRecordingMacro = null;
    }

    /**
     * Record a key event during macro recording
     */
    public void recordKeyEvent(int keyCode, int modifiers) {
        if (!shouldRecordKeyEvent()) {
            return;
        }

        long timestamp = System.currentTimeMillis() - currentRecordingMacro.createdAt;
        KeyEvent event = new KeyEvent(keyCode, modifiers, timestamp);
        currentRecordingMacro.keyEvents.add(event);
        
        Log.v(TAG, "Recorded key event: keyCode=" + keyCode + ", timestamp=" + timestamp);
        
        if (listener != null) {
            listener.onKeyEventRecorded(event);
        }
    }

    /**
     * Recording should only capture user-originated key events.
     */
    public boolean shouldRecordKeyEvent() {
        return isRecording && !isPlaying && currentRecordingMacro != null;
    }

    /**
     * Play back a macro using the timeline scheduler.
     *
     * Phase 1 fix:
     * - Uses MacroTimelineScheduler instead of recursive Handler chain
     * - Enforces minimum safe interval between down events
     * - Forces all-keys-up release at the end (prevents stuck keys)
     * - Sets injection flag on ConnectionManager to prevent recording loops
     */
    public void playMacro(Macro macro, ConnectionManager connectionManager) {
        if (isPlaying) {
            Log.w(TAG, "Already playing a macro");
            return;
        }
        if (macro == null || macro.keyEvents == null || macro.keyEvents.isEmpty()) {
            Log.w(TAG, "Empty macro, nothing to play");
            return;
        }
        if (connectionManager == null || !connectionManager.isConnected()) {
            Log.w(TAG, "Cannot play macro: not connected");
            return;
        }

        isPlaying = true;
        prefs.edit().putBoolean(KEY_PLAYING, true).apply();
        Log.v(TAG, "Playing macro: " + macro.name + " with " + macro.keyEvents.size() + " events");

        if (listener != null) {
            listener.onPlaybackStarted(macro);
        }

        // Set injection flag to prevent recording loops
        if (connectionManager != null) {
            connectionManager.setInjectingMacro(true);
        }

        // Wait for connection to be ready before starting
        waitForConnectionReady(connectionManager, () -> {
            try {
                // Expand macro to timeline (down/up events)
                List<MacroTimelineScheduler.ScheduledEvent> timeline;

                if (macro.hasOverlap()) {
                    // Phase 2: Use overlap-aware expansion
                    timeline = MacroTimelineScheduler.expandWithOverlap(macro, KEY_HOLD_TIME_MS);
                    Log.v(TAG, "Expanded timeline with overlap: " + timeline.size() + " events, overlap="
                            + macro.overlapFrames + "F, holdAfter=" + macro.holdAfterNextDownFrames + "F");
                    // Skip enforceMinGap for overlap events — overlap intentionally places down events
                    // closer than MIN_SAFE_INTERVAL_MS (e.g., 2 frames = 33ms < 100ms)
                } else {
                    // Phase 1: Sequential expansion with min gap enforcement
                    timeline = MacroTimelineScheduler.expandMacroToTimeline(macro, KEY_HOLD_TIME_MS);
                    // Skip enforceMinGap when macro contains explicit down/up events —
                    // user is controlling timing manually (e.g., <a><s></a></s> for key rolling)
                    if (hasExplicitDownUpEvents(macro)) {
                        Log.v(TAG, "Expanded timeline with explicit down/up events: " + timeline.size()
                                + " events, skipping enforceMinGap");
                    } else {
                        int safeInterval = getSafeIntervalMs(macro.intervalMs);
                        timeline = MacroTimelineScheduler.enforceMinGap(timeline, safeInterval);
                        Log.v(TAG, "Expanded timeline: " + timeline.size() + " events, safe interval: " + safeInterval + "ms");
                    }
                }

                // Create and execute scheduler
                currentScheduler = new MacroTimelineScheduler();
                currentScheduler.setListener(new MacroTimelineScheduler.MacroSchedulerListener() {
                    @Override
                    public void onEventExecuted(MacroTimelineScheduler.ScheduledEvent event, int index, int total) {
                        Log.v(TAG, "Macro event " + (index + 1) + "/" + total + ": " + event);
                    }

                    @Override
                    public void onComplete() {
                        Log.v(TAG, "Macro playback complete: " + macro.name);
                        isPlaying = false;
                        currentScheduler = null;
                        prefs.edit().putBoolean(KEY_PLAYING, false).apply();

                        // Clear injection flag
                        if (connectionManager != null) {
                            connectionManager.setInjectingMacro(false);
                        }

                        if (listener != null) {
                            listener.onPlaybackComplete(macro);
                        }
                    }

                    @Override
                    public void onError(String error) {
                        Log.w(TAG, "Macro playback error: " + error);
                        isPlaying = false;
                        currentScheduler = null;
                        prefs.edit().putBoolean(KEY_PLAYING, false).apply();

                        // Clear injection flag
                        if (connectionManager != null) {
                            connectionManager.setInjectingMacro(false);
                        }
                    }
                });

                currentScheduler.execute(timeline, connectionManager);
            } catch (Exception e) {
                Log.e(TAG, "playMacro: failed to start playback", e);
                isPlaying = false;
                prefs.edit().putBoolean(KEY_PLAYING, false).apply();
                if (connectionManager != null) {
                    connectionManager.setInjectingMacro(false);
                }
                if (listener != null) {
                    listener.onPlaybackStopped();
                }
            }
        }, 300);  // Wait up to 300ms for connection
    }

    /**
     * Get safe interval based on user setting, with minimum floor.
     * Prevents down-down events from being too close (BLE reliability).
     */
    private int getSafeIntervalMs(int userInterval) {
        return Math.max(userInterval, MIN_SAFE_INTERVAL_MS);
    }

    /**
     * Check if a macro contains any explicit down/up events.
     * When true, the user is controlling timing manually (e.g., <a><s></a></s> for key rolling),
     * so enforceMinGap should be skipped to preserve event ordering.
     */
    private boolean hasExplicitDownUpEvents(Macro macro) {
        if (macro.keyEvents == null) return false;
        for (KeyEvent ke : macro.keyEvents) {
            if ("down".equals(ke.action) || "up".equals(ke.action)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Wait for connection to be ready before starting macro playback.
     * Polls every 50ms up to timeoutMs.
     */
    private void waitForConnectionReady(ConnectionManager cm, Runnable onReady, int timeoutMs) {
        if (cm != null && cm.isConnected()) {
            onReady.run();
            return;
        }

        Handler handler = new Handler(Looper.getMainLooper());
        long start = android.os.SystemClock.elapsedRealtime();

        Runnable poll = new Runnable() {
            @Override
            public void run() {
                if (cm != null && cm.isConnected()) {
                    onReady.run();
                } else if (android.os.SystemClock.elapsedRealtime() - start < timeoutMs) {
                    handler.postDelayed(this, 50);
                } else {
                    Log.w(TAG, "Connection not ready after " + timeoutMs + "ms, aborting macro");
                    isPlaying = false;
                    prefs.edit().putBoolean(KEY_PLAYING, false).apply();
                    if (cm != null) {
                        cm.setInjectingMacro(false);
                    }
                }
            }
        };
        handler.post(poll);
    }

    /**
     * Background playback loop: sends key events sequentially based on their
     * recorded timestamps, using SystemClock.sleep instead of Handler.postDelayed
     * to avoid repeated main-thread hops.
     */
    private void runMacroPlayback(Macro macro, ConnectionManager connectionManager) {
        final List<KeyEvent> events = macro.keyEvents;
        long lastTimestamp = 0L;

        // Minimum safe gap between events (ms). BLE links may drop very short
        // press/release sequences, so we keep a small floor. This is much
        // faster than the original 80ms + 120ms release delay.
        final long MIN_EVENT_GAP_MS = 10L;

        for (int i = 0; i < events.size(); i++) {
            // Check cancel flag on every iteration for responsive stopPlayback
            if (!isPlaying) {
                Log.v(TAG, "Macro playback cancelled at index " + i);
                finishPlayback(macro, true);
                return;
            }

            // Check connection before each event
            if (connectionManager == null || !connectionManager.isConnected()) {
                Log.w(TAG, "Connection lost during macro playback at index " + i);
                finishPlayback(macro, true);
                return;
            }

            KeyEvent event = events.get(i);

            // Compute wait time from recorded timestamps
            long waitMs;
            if (i == 0) {
                waitMs = event.timestamp;
            } else {
                waitMs = event.timestamp - lastTimestamp;
            }
            waitMs = Math.max(waitMs, MIN_EVENT_GAP_MS);

            if (waitMs > 0) {
                SystemClock.sleep(waitMs);
            }

            // Re-check cancel after sleeping (stopPlayback may have been called)
            if (!isPlaying) {
                finishPlayback(macro, true);
                return;
            }

            // Send press + release back-to-back
            connectionManager.sendKeyEvent(event.modifiers, event.keyCode);
            Log.v(TAG, "Macro send key: keyCode=" + event.keyCode + ", modifiers=" + event.modifiers);

            connectionManager.sendKeyRelease();
            Log.v(TAG, "Macro sent key release");

            lastTimestamp = event.timestamp;
        }

        // Normal completion
        finishPlayback(macro, false);
    }

    /**
     * Called on the background thread when playback finishes or is cancelled.
     * Posts listener callbacks on the UI thread.
     */
    private void finishPlayback(Macro macro, boolean cancelled) {
        isPlaying = false;
        prefs.edit().putBoolean(KEY_PLAYING, false).apply();

        uiHandler.post(() -> {
            if (listener != null) {
                if (cancelled) {
                    listener.onPlaybackStopped();
                } else {
                    Log.v(TAG, "Macro playback complete: " + (macro != null ? macro.name : ""));
                    listener.onPlaybackComplete(macro);
                }
            }
        });
    }

    /**
     * Stop macro playback. The background loop detects isPlaying == false
     * and handles the onPlaybackStopped callback via finishPlayback.
     */
    public void stopPlayback() {
        isPlaying = false;
        prefs.edit().putBoolean(KEY_PLAYING, false).apply();

        // Cancel current scheduler and force release all keys
        if (currentScheduler != null) {
            currentScheduler.cancel();
            currentScheduler.forceReleaseAll();
            currentScheduler = null;
        }

        Log.v(TAG, "Stopped macro playback");

        if (listener != null) {
            listener.onPlaybackStopped();
        }
    }

    /**
     * Delete a macro
     */
    public void deleteMacro(Macro macro) {
        macros.remove(macro);
        saveMacros();
        Log.v(TAG, "Deleted macro: " + macro.name);
        
        if (listener != null) {
            listener.onMacroDeleted(macro);
        }
    }

    /**
     * Update an existing macro name.
     */
    public boolean renameMacro(long macroId, String newName) {
        if (newName == null || newName.trim().isEmpty()) {
            return false;
        }

        for (Macro macro : macros) {
            if (macro.id == macroId) {
                macro.name = newName.trim();
                saveMacros();
                return true;
            }
        }
        return false;
    }

    /**
     * Replace key events for an existing macro and recalculate duration.
     */
    public boolean updateMacroEvents(long macroId, List<KeyEvent> newEvents) {
        if (newEvents == null) {
            return false;
        }

        for (Macro macro : macros) {
            if (macro.id == macroId) {
                macro.keyEvents = new ArrayList<>(newEvents);
                if (!macro.keyEvents.isEmpty()) {
                    macro.duration = macro.keyEvents.get(macro.keyEvents.size() - 1).timestamp;
                } else {
                    macro.duration = 0;
                }
                saveMacros();
                return true;
            }
        }

        return false;
    }

    /**
     * Create a new macro directly from editor content.
     */
    public Macro createMacro(String name, List<KeyEvent> events) {
        return createMacro(name, "", 100, false, 0L, 0, 0L, events);
    }

    /**
     * Create a new macro from the editor fields.
     */
    public Macro createMacro(String name,
                             String data,
                             int intervalMs,
                             boolean isScheduled,
                             long scheduledAtMillis,
                             int repeatCount,
                             long repeatIntervalSeconds,
                             List<KeyEvent> events) {
        return createMacro(name, data, intervalMs, isScheduled, scheduledAtMillis,
                repeatCount, repeatIntervalSeconds, events, 0, 0, 0);
    }

    /**
     * Create a new macro with overlap timing parameters (Phase 2).
     *
     * @param overlapFrames           Frames of overlap between consecutive keys (0 = disabled)
     * @param holdAfterNextDownFrames Extra frames to hold prev key after next is pressed
     * @param gapFrames               Minimum gap frames between independent action groups
     */
    public Macro createMacro(String name,
                             String data,
                             int intervalMs,
                             boolean isScheduled,
                             long scheduledAtMillis,
                             int repeatCount,
                             long repeatIntervalSeconds,
                             List<KeyEvent> events,
                             int overlapFrames,
                             int holdAfterNextDownFrames,
                             int gapFrames) {
        Macro macro = new Macro();
        macro.id = System.currentTimeMillis();
        macro.name = name;
        macro.createdAt = System.currentTimeMillis();
        macro.data = data;
        macro.intervalMs = intervalMs;
        macro.isScheduled = isScheduled;
        macro.scheduledAtMillis = scheduledAtMillis;
        macro.repeatCount = repeatCount;
        macro.repeatIntervalSeconds = repeatIntervalSeconds;
        macro.keyEvents = events != null ? new ArrayList<>(events) : new ArrayList<>();
        macro.duration = macro.keyEvents.isEmpty() ? 0 : macro.keyEvents.get(macro.keyEvents.size() - 1).timestamp;
        macro.overlapFrames = overlapFrames;
        macro.holdAfterNextDownFrames = holdAfterNextDownFrames;
        macro.gapFrames = gapFrames;

        macros.add(macro);
        saveMacros();
        return macro;
    }

    /**
     * Update name and key events of an existing macro.
     */
    public boolean updateMacro(long macroId, String name, List<KeyEvent> events) {
        return updateMacro(macroId, name, "", 100, false, 0L, 0, 0L, events);
    }

    /**
     * Update all editor fields of an existing macro.
     */
    public boolean updateMacro(long macroId,
                               String name,
                               String data,
                               int intervalMs,
                               boolean isScheduled,
                               long scheduledAtMillis,
                               int repeatCount,
                               long repeatIntervalSeconds,
                               List<KeyEvent> events) {
        return updateMacro(macroId, name, data, intervalMs, isScheduled, scheduledAtMillis,
                repeatCount, repeatIntervalSeconds, events, 0, 0, 0);
    }

    /**
     * Update all editor fields including overlap timing (Phase 2).
     */
    public boolean updateMacro(long macroId,
                               String name,
                               String data,
                               int intervalMs,
                               boolean isScheduled,
                               long scheduledAtMillis,
                               int repeatCount,
                               long repeatIntervalSeconds,
                               List<KeyEvent> events,
                               int overlapFrames,
                               int holdAfterNextDownFrames,
                               int gapFrames) {
        if (name == null || name.trim().isEmpty() || events == null) {
            return false;
        }

        for (Macro macro : macros) {
            if (macro.id == macroId) {
                macro.name = name.trim();
                macro.data = data;
                macro.intervalMs = intervalMs;
                macro.isScheduled = isScheduled;
                macro.scheduledAtMillis = scheduledAtMillis;
                macro.repeatCount = repeatCount;
                macro.repeatIntervalSeconds = repeatIntervalSeconds;
                macro.keyEvents = new ArrayList<>(events);
                macro.duration = macro.keyEvents.isEmpty() ? 0 : macro.keyEvents.get(macro.keyEvents.size() - 1).timestamp;
                macro.overlapFrames = overlapFrames;
                macro.holdAfterNextDownFrames = holdAfterNextDownFrames;
                macro.gapFrames = gapFrames;
                saveMacros();
                return true;
            }
        }

        return false;
    }

    /**
     * Get all macros
     */
    public List<Macro> getAllMacros() {
        return new ArrayList<>(macros);
    }

    /**
     * Get macro by ID
     */
    public Macro getMacroById(long id) {
        for (Macro macro : macros) {
            if (macro.id == id) {
                return macro;
            }
        }
        return null;
    }

    /**
     * Check if currently recording
     */
    public boolean isRecording() {
        return isRecording;
    }

    /**
     * Check if currently playing
     */
    public boolean isPlaying() {
        return isPlaying;
    }

    /**
     * Get current recording macro
     */
    public Macro getCurrentRecordingMacro() {
        return currentRecordingMacro;
    }

    /**
     * Set listener for macro events
     */
    public void setListener(MacrosListener listener) {
        this.listener = listener;
    }

    /**
     * Get the current listener for macro events.
     * Used by Agent executor to save/restore listener during playback.
     */
    @Nullable
    public MacrosListener getListener() {
        return listener;
    }

    /**
     * Export macros to JSON string
     */
    public String exportMacros() {
        return gson.toJson(macros);
    }

    /**
     * Import macros from JSON string with error handling.
     */
    public void importMacros(String json) {
        try {
            Type type = new TypeToken<List<Macro>>(){}.getType();
            List<Macro> importedMacros = gson.fromJson(json, type);

            if (importedMacros != null) {
                // Validate each macro before adding
                List<Macro> validMacros = new ArrayList<>();
                for (Macro m : importedMacros) {
                    if (m != null && m.keyEvents != null) {
                        validMacros.add(m);
                    } else {
                        Log.w(TAG, "importMacros: skipping invalid macro");
                    }
                }
                macros.addAll(validMacros);
                saveMacros();
                Log.v(TAG, "Imported " + validMacros.size() + " macros");

                if (listener != null) {
                    listener.onMacrosImported(validMacros);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "importMacros: failed to parse JSON", e);
            // Don't crash - just log the error
        }
    }

    /**
     * Clear all macros
     */
    public void clearAllMacros() {
        macros.clear();
        saveMacros();
        Log.v(TAG, "Cleared all macros");
        
        if (listener != null) {
            listener.onMacrosCleared();
        }
    }

    // Listener interface
    public interface MacrosListener {
        void onRecordingStarted(Macro macro);
        void onKeyEventRecorded(KeyEvent event);
        void onMacroSaved(Macro macro);
        void onPlaybackStarted(Macro macro);
        void onPlaybackComplete(Macro macro);
        void onPlaybackStopped();
        void onMacroDeleted(Macro macro);
        void onMacrosImported(List<Macro> macros);
        void onMacrosCleared();
    }

    // Data classes
    public static class Macro {
        /**
         * Schema version for migration support.
         * Version 1: Initial version (no explicit version field)
         * Version 2: Added overlapFrames, holdAfterNextDownFrames, gapFrames (Phase 2)
         * Macros without schemaVersion are treated as version 1.
         */
        public int schemaVersion = 2;

        public long id;
        public String name;
        public String data;
        public int intervalMs = 100;
        public boolean isScheduled = false;
        public long scheduledAtMillis = 0L;
        public int repeatCount = 0;
        public long repeatIntervalSeconds = 0L;
        public long createdAt;
        public long duration;
        public List<KeyEvent> keyEvents;

        // Phase 2: Overlap timing parameters (in frames at 60fps, 1 frame ≈ 16.667ms)
        // All default to 0 = disabled (backward compatible with Phase 1 behavior)
        public int overlapFrames = 0;        // How many frames the next key's down precedes the previous key's up
        public int holdAfterNextDownFrames = 0; // Extra frames to hold prev key after next key is pressed
        public int gapFrames = 0;            // Minimum gap (in frames) between independent action groups

        public Macro() {}

        public int getKeyCount() {
            return keyEvents != null ? keyEvents.size() : 0;
        }

        public String getFormattedDuration() {
            long seconds = duration / 1000;
            long millis = duration % 1000;
            return String.format("%d.%03ds", seconds, millis);
        }

        /**
         * Check if overlap timing is enabled.
         */
        public boolean hasOverlap() {
            return overlapFrames > 0;
        }
    }

    public static class KeyEvent {
        public int keyCode;
        public int modifiers;
        public long timestamp;
        public String action;  // "down" | "up" | "tap" (null = "tap" for backward compatibility)

        public KeyEvent() {}

        public KeyEvent(int keyCode, int modifiers, long timestamp) {
            this.keyCode = keyCode;
            this.modifiers = modifiers;
            this.timestamp = timestamp;
            this.action = "tap";  // Default for backward compatibility
        }

        public KeyEvent(int keyCode, int modifiers, long timestamp, String action) {
            this.keyCode = keyCode;
            this.modifiers = modifiers;
            this.timestamp = timestamp;
            this.action = action;
        }

        /**
         * Check if this is a down event
         */
        public boolean isDown() {
            return "down".equals(action);
        }

        /**
         * Check if this is an up event
         */
        public boolean isUp() {
            return "up".equals(action);
        }

        /**
         * Check if this is a tap event (down + up combined)
         */
        public boolean isTap() {
            return action == null || "tap".equals(action);
        }
    }
}
