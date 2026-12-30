package com.openterface.keymod.prefs;

import static org.junit.Assert.*;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Unit tests for {@link KmProEmbeddedComposeDraftHolder}.
 *
 * <p>Covers the static draft state machine: save / consume / clear semantics,
 * snapshot field preservation, and one-shot consume behaviour.
 */
public class KmProEmbeddedComposeDraftHolderTest {

    @Before
    @After
    public void resetState() {
        // Each test starts from a clean slate
        KmProEmbeddedComposeDraftHolder.clear();
    }

    // ── Initial state ────────────────────────────────────────────────────

    @Test
    public void consumeDraft_initiallyReturnsNull() {
        assertNull("No draft saved → consumeDraft should return null",
                KmProEmbeddedComposeDraftHolder.consumeDraft());
    }

    // ── Save → Consume round-trip ────────────────────────────────────────

    @Test
    public void saveThenConsume_returnsSnapshot() {
        KmProEmbeddedComposeDraftHolder.saveFromEmbeddedEditor("hello", null, false);

        KmProEmbeddedComposeDraftHolder.Snapshot snap = KmProEmbeddedComposeDraftHolder.consumeDraft();

        assertNotNull(snap);
        assertEquals("hello", snap.editorText);
        assertNull(snap.undoSnapshot);
        assertFalse(snap.highlightNonAscii);
    }

    @Test
    public void consumeIsOneShot() {
        KmProEmbeddedComposeDraftHolder.saveFromEmbeddedEditor("text", null, false);

        assertNotNull("First consume should return the draft",
                KmProEmbeddedComposeDraftHolder.consumeDraft());
        assertNull("Second consume should return null (draft already consumed)",
                KmProEmbeddedComposeDraftHolder.consumeDraft());
    }

    @Test
    public void saveOverwritesPreviousDraft() {
        KmProEmbeddedComposeDraftHolder.saveFromEmbeddedEditor("first", null, false);
        KmProEmbeddedComposeDraftHolder.saveFromEmbeddedEditor("second", "undo2", true);

        KmProEmbeddedComposeDraftHolder.Snapshot snap = KmProEmbeddedComposeDraftHolder.consumeDraft();

        assertNotNull(snap);
        assertEquals("second", snap.editorText);
        assertEquals("undo2", snap.undoSnapshot);
        assertTrue(snap.highlightNonAscii);
    }

    // ── Clear ────────────────────────────────────────────────────────────

    @Test
    public void clearResetsState() {
        KmProEmbeddedComposeDraftHolder.saveFromEmbeddedEditor("draft", "undo", true);
        KmProEmbeddedComposeDraftHolder.clear();

        assertNull("After clear, consumeDraft should return null",
                KmProEmbeddedComposeDraftHolder.consumeDraft());
    }

    @Test
    public void clear_afterConsume_isIdempotent() {
        KmProEmbeddedComposeDraftHolder.saveFromEmbeddedEditor("text", null, false);
        KmProEmbeddedComposeDraftHolder.consumeDraft();
        KmProEmbeddedComposeDraftHolder.clear();
        KmProEmbeddedComposeDraftHolder.clear(); // second clear should not throw

        assertNull(KmProEmbeddedComposeDraftHolder.consumeDraft());
    }

    // ── Snapshot field preservation ──────────────────────────────────────

    @Test
    public void snapshot_preservesHighlightFlag() {
        KmProEmbeddedComposeDraftHolder.saveFromEmbeddedEditor("x", null, true);

        KmProEmbeddedComposeDraftHolder.Snapshot snap = KmProEmbeddedComposeDraftHolder.consumeDraft();

        assertNotNull(snap);
        assertTrue("highlightNonAscii flag should be preserved", snap.highlightNonAscii);
    }

    @Test
    public void snapshot_nullTextBecomesEmpty() {
        // Directly test the Snapshot constructor's null guard
        KmProEmbeddedComposeDraftHolder.Snapshot snap =
                new KmProEmbeddedComposeDraftHolder.Snapshot(null, "test-undo", true);

        assertNotNull(snap);
        assertEquals("", snap.editorText);          // Should be empty string, not null
        assertEquals("test-undo", snap.undoSnapshot);
        assertTrue(snap.highlightNonAscii);
    }

    @Test
    public void snapshot_undoSnapshotPreserved() {
        KmProEmbeddedComposeDraftHolder.saveFromEmbeddedEditor("text", "undo-data", false);

        KmProEmbeddedComposeDraftHolder.Snapshot snap = KmProEmbeddedComposeDraftHolder.consumeDraft();

        assertNotNull(snap);
        assertEquals("undo-data", snap.undoSnapshot);
    }

    @Test
    public void save_emptyString_stillSetsHasDraft() {
        KmProEmbeddedComposeDraftHolder.saveFromEmbeddedEditor("", null, false);

        KmProEmbeddedComposeDraftHolder.Snapshot snap = KmProEmbeddedComposeDraftHolder.consumeDraft();

        assertNotNull("Empty string still counts as a draft", snap);
        assertEquals("", snap.editorText);
    }

    // ── Mask state ───────────────────────────────────────────────────────

    @Test
    public void saveThenConsume_preservesMaskState() {
        KmProEmbeddedComposeDraftHolder.saveFromEmbeddedEditor("secret", "secret-undo", false, true, true);

        KmProEmbeddedComposeDraftHolder.Snapshot snap = KmProEmbeddedComposeDraftHolder.consumeDraft();

        assertNotNull(snap);
        assertEquals("secret", snap.editorText);
        assertEquals("secret-undo", snap.undoSnapshot);
        assertTrue("masked flag should be preserved", snap.masked);
        assertTrue("undo snapshot mask flag should be preserved", snap.undoSnapshotMasked);
    }

    @Test
    public void legacySave_defaultsMaskFlagsToFalse() {
        KmProEmbeddedComposeDraftHolder.saveFromEmbeddedEditor("plain", null, false);

        KmProEmbeddedComposeDraftHolder.Snapshot snap = KmProEmbeddedComposeDraftHolder.consumeDraft();

        assertNotNull(snap);
        assertFalse(snap.masked);
        assertFalse(snap.undoSnapshotMasked);
    }

    @Test
    public void clear_resetsMaskState() {
        KmProEmbeddedComposeDraftHolder.saveFromEmbeddedEditor("secret", "secret-undo", false, true, true);
        KmProEmbeddedComposeDraftHolder.clear();
        KmProEmbeddedComposeDraftHolder.saveFromEmbeddedEditor("plain", null, false);

        KmProEmbeddedComposeDraftHolder.Snapshot snap = KmProEmbeddedComposeDraftHolder.consumeDraft();

        assertNotNull(snap);
        assertFalse(snap.masked);
        assertFalse(snap.undoSnapshotMasked);
    }
}
