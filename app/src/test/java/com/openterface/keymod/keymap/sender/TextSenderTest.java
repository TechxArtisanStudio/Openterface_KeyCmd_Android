package com.openterface.keymod.keymap.sender;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keymap.KeyPlan;
import com.openterface.keymod.keymap.LayoutTableRegistry;
import com.openterface.keymod.keymap.TargetOs;
import com.openterface.keymod.keymap.UnicodePolicy;

import org.junit.Before;
import org.junit.Test;

/**
 * Tests for the KM Pro text door: text plus a layout must produce reports for <em>that</em>
 * layout, and a character the layout cannot type must follow the {@link UnicodePolicy}
 * instead of being guessed.
 */
public class TextSenderTest {

    private RecordingKeySink sink;

    @Before
    public void setUp() {
        sink = new RecordingKeySink();
    }

    // ── Layout is honoured ───────────────────────────────────────────────

    @Test
    public void sendsThroughTheCurrentLayout() throws InterruptedException {
        TextSender.send("y", sink, LayoutTableRegistry.table(
                com.openterface.keymod.keymap.LayoutId.DE), TargetOs.MACOS,
                UnicodePolicy.OFF, null, null);
        assertEquals("key(0,29)", sink.keyReports().get(0));

        sink.clear();
        TextSender.send("y", sink, LayoutTableRegistry.table(
                com.openterface.keymod.keymap.LayoutId.US), TargetOs.MACOS,
                UnicodePolicy.OFF, null, null);
        assertEquals("key(0,28)", sink.keyReports().get(0));
        assertNotEquals(sink.keyReports().get(0), "key(0,29)");
    }

    @Test
    public void uppercaseGoesThroughTheShiftLevel() throws InterruptedException {
        TextSender.send("Y", sink, LayoutTableRegistry.table(
                com.openterface.keymod.keymap.LayoutId.US), TargetOs.MACOS,
                UnicodePolicy.OFF, null, null);

        assertTrue(sink.keyReports().get(0).startsWith("key(2,"));
    }

    // ── Policy decides the Unicode fallback ──────────────────────────────

    @Test
    public void policyOffSkipsCharactersTheLayoutCannotType() {
        KeyPlan plan = TextSender.plan("中", LayoutTableRegistry.table(null), TargetOs.MACOS,
                UnicodePolicy.OFF);

        assertEquals(0, plan.actions().size());
        assertEquals(1, plan.skipped().size());
        assertEquals(KeyPlan.SkipReason.UNICODE_DISABLED, plan.skipped().get(0).reason);
    }

    @Test
    public void policyOnTypesTheUnicodeSequence() throws InterruptedException {
        TextSender.Result result = TextSender.send("中", sink,
                LayoutTableRegistry.table(null), TargetOs.MACOS, UnicodePolicy.ON, null, null);

        assertEquals(TextSender.Outcome.COMPLETED, result.outcome);
        assertEquals(0, result.skipped().size());
        // Option is asserted before the digits and only released at the end.
        assertEquals("key(4,0)", sink.reports().get(0));
        assertEquals("release", sink.reports().get(sink.reports().size() - 1));
    }

    @Test
    public void linuxDefaultsToUnicodeAndOtherHostsDoNot() {
        assertEquals(UnicodePolicy.ON, UnicodePolicy.forTargetOs(TargetOs.LINUX));
        assertEquals(UnicodePolicy.OFF, UnicodePolicy.forTargetOs(TargetOs.MACOS));
        assertEquals(UnicodePolicy.OFF, UnicodePolicy.forTargetOs(TargetOs.WINDOWS));
    }

    // ── Connection / counting ────────────────────────────────────────────

    @Test
    public void aDisconnectedSinkSendsNothing() throws InterruptedException {
        sink.setConnected(false);

        TextSender.Result result = TextSender.send("abc", sink,
                LayoutTableRegistry.table(null), TargetOs.MACOS, UnicodePolicy.OFF, null, null);

        assertEquals(TextSender.Outcome.NOT_CONNECTED, result.outcome);
        assertTrue(sink.reports().isEmpty());
    }

    @Test
    public void aStalledSinkReportsLinkStalled() throws InterruptedException {
        sink.stallAfterNextKey();

        TextSender.Result result = TextSender.send("abc", sink,
                LayoutTableRegistry.table(null), TargetOs.MACOS, UnicodePolicy.OFF, null, null);

        assertEquals(TextSender.Outcome.LINK_STALLED, result.outcome);
        assertTrue("no character after the stalled one may be typed",
                sink.keyReports().size() == 1);
    }

    @Test
    public void countUnitsMatchesWhatIsReported() {
        assertEquals(3, TextSender.countUnits("abc", LayoutTableRegistry.table(null),
                TargetOs.MACOS, UnicodePolicy.OFF));
        // Characters that need two strokes are still one unit; a dead-key pair must not
        // advance the progress bar twice.
        assertEquals(1, TextSender.countUnits("a", LayoutTableRegistry.table(null),
                TargetOs.MACOS, UnicodePolicy.OFF));
    }
}
