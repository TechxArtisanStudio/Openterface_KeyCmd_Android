package com.openterface.keymod.keymap.sender;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.KeyPlan;
import com.openterface.keymod.keymap.KeyReportTranslator;
import com.openterface.keymod.keymap.KeyStroke;
import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;
import com.openterface.keymod.keymap.TargetOs;
import com.openterface.keymod.keymap.tables.LayoutTableUS;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * What the host actually sees while a plan is played: the order of press and release reports,
 * which modifier stays asserted, and where the progress callback fires.
 *
 * <p>Every case runs with {@link ReportPlayer.Tempo#IMMEDIATE}, so the assertions are about
 * report sequence only and never about wall-clock timing.
 */
public class ReportPlayerTest {

    private RecordingKeySink sink;
    private ReportPlayer player;
    private final List<String> progress = new ArrayList<>();

    private final ReportPlayer.ProgressListener recorder = new ReportPlayer.ProgressListener() {
        @Override
        public void onProgress(int completed, int total) {
            progress.add(completed + "/" + total);
        }
    };

    @Before
    public void setUp() {
        sink = new RecordingKeySink();
        player = new ReportPlayer(sink, ReportPlayer.Tempo.IMMEDIATE);
        progress.clear();
    }

    @Test
    public void eachStrokeIsPressedThenReleased() throws Exception {
        KeyPlan plan = KeyPlan.builder()
                .endUnit(new KeyStroke(0, 0x04))
                .endUnit(new KeyStroke(0, 0x05))
                .build();

        ReportPlayer.Outcome outcome = player.play(plan, null, recorder);

        assertEquals(ReportPlayer.Outcome.COMPLETED, outcome);
        assertEquals(Arrays.asList("key(0,4)", "release", "key(0,5)", "release"), sink.reports());
        assertEquals(Arrays.asList("1/2", "2/2"), progress);
    }

    @Test
    public void heldModifierSurvivesTheStrokeAndIsNeverReleasedMidSequence() throws Exception {
        // The macOS Unicode-hex shape: Option down, four digits, Option still down at the end.
        KeyPlan plan = KeyPlan.builder()
                .chord(new KeyStroke(Modifier.LEFT_ALT.mask, 0))
                .chord(new KeyStroke(Modifier.LEFT_ALT.mask, 0x27))
                .chord(new KeyStroke(Modifier.LEFT_ALT.mask, 0x27))
                .chord(new KeyStroke(Modifier.LEFT_ALT.mask, 0x08))
                .endUnitHeld(new KeyStroke(Modifier.LEFT_ALT.mask, 0x26))
                .build();

        player.play(plan, null, recorder);

        assertFalse("a held modifier must not be dropped between strokes",
                sink.reports().contains("release"));
        assertEquals("Option must still be asserted after the last digit",
                "key(4,0)", sink.reports().get(sink.reports().size() - 1));
        assertEquals(Arrays.asList("1/1"), progress);
    }

    @Test
    public void progressIsReportedOncePerUnitAndNeverExceedsTheTotal() throws Exception {
        KeyPlan plan = KeyReportTranslator.translate(
                "a<ENTER>b", LayoutTableUS.table(), TargetOs.MACOS, true);

        player.play(plan, null, recorder);

        assertEquals(3, plan.units());
        assertEquals(Arrays.asList("1/3", "2/3", "3/3"), progress);
    }

    @Test
    public void deadKeyPairReportsOneProgressStep() throws Exception {
        LayoutTable french = LayoutTable.builder(LayoutId.FR)
                .cell(0x04, 'a', 'A')
                .cell(0x2F, '^', '¨')
                .dead(0x2F, LayoutCell.LEVEL_BASE, '^')
                .build();
        KeyPlan plan = KeyReportTranslator.translate("â", french, TargetOs.MACOS, true);

        player.play(plan, null, recorder);

        assertEquals(2, plan.strokeCount());
        assertEquals("one composed character is one step", Arrays.asList("1/1"), progress);
        assertEquals("key(0,47)", sink.reports().get(0));
    }

    @Test
    public void releaseAllDropsAHeldModifier() throws Exception {
        KeyPlan plan = KeyPlan.builder()
                .endUnitHeld(new KeyStroke(Modifier.LEFT_ALT.mask, 0x27))
                .releaseAll()
                .build();

        player.play(plan, null, null);

        assertEquals(Arrays.asList("key(4,39)", "key(4,0)", "release"), sink.reports());
    }

    @Test
    public void cancelBeforeTheFirstStepReleasesAndSendsNothing() throws Exception {
        KeyPlan plan = KeyPlan.builder().endUnit(new KeyStroke(0, 0x04)).build();
        AtomicBoolean cancel = new AtomicBoolean(true);

        ReportPlayer.Outcome outcome = player.play(plan, cancel, recorder);

        assertEquals(ReportPlayer.Outcome.CANCELLED, outcome);
        assertEquals(Arrays.asList("release"), sink.reports());
        assertTrue(progress.isEmpty());
    }

    @Test
    public void cancelReleasesTheKeysAndStopsEarly() throws Exception {
        KeyPlan plan = KeyPlan.builder()
                .endUnit(new KeyStroke(0, 0x04))
                .endUnit(new KeyStroke(0, 0x05))
                .build();
        final AtomicBoolean cancel = new AtomicBoolean(false);
        ReportPlayer.ProgressListener cancelling = new ReportPlayer.ProgressListener() {
            @Override
            public void onProgress(int completed, int total) {
                progress.add(completed + "/" + total);
                cancel.set(true);
            }
        };

        ReportPlayer.Outcome outcome = player.play(plan, cancel, cancelling);

        assertEquals(ReportPlayer.Outcome.CANCELLED, outcome);
        assertEquals(Arrays.asList("1/2"), progress);
        assertFalse("the second stroke must not be sent",
                sink.reports().contains("key(0,5)"));
        assertEquals("cancellation leaves the host with no key held",
                "release", sink.reports().get(sink.reports().size() - 1));
    }

    @Test
    public void emptyPlanCompletesWithoutAnyReport() throws Exception {
        ReportPlayer.Outcome outcome = player.play(KeyPlan.builder().build(), null, recorder);

        assertEquals(ReportPlayer.Outcome.COMPLETED, outcome);
        assertTrue(sink.reports().isEmpty());
        assertTrue(progress.isEmpty());
    }

    @Test
    public void adaptiveTempoKeepsBaseValuesWithoutAMeasurement() {
        ReportPlayer.Tempo tuned =
                ReportPlayer.tuneForLink(ReportPlayer.Tempo.DEFAULT, 0);

        assertTrue("DEFAULT is adaptive", ReportPlayer.Tempo.DEFAULT.adaptive);
        assertEquals(ReportPlayer.DEFAULT_HOLD_MS, tuned.holdMs);
        assertEquals(ReportPlayer.DEFAULT_GAP_MS, tuned.gapMs);
        assertEquals(ReportPlayer.DEFAULT_RELEASE_SETTLE_MS, tuned.releaseSettleMs);
        assertTrue(tuned.adaptive);
    }

    @Test
    public void adaptiveTempoShortensPausesOnAFastLink() {
        // 15 ms write ack: hold 11->floor 12, gap 3->floor 4, settle 7->floor 8.
        ReportPlayer.Tempo fast =
                ReportPlayer.tuneForLink(ReportPlayer.Tempo.DEFAULT, 15);

        assertEquals(12, fast.holdMs);
        assertEquals(4, fast.gapMs);
        assertEquals(8, fast.releaseSettleMs);
        assertTrue(fast.adaptive);
    }

    @Test
    public void adaptiveTempoNeverGoesBelowTheSafeFloors() {
        ReportPlayer.Tempo tiny =
                ReportPlayer.tuneForLink(ReportPlayer.Tempo.DEFAULT, 3);

        assertEquals(ReportPlayer.ADAPTIVE_MIN_HOLD_MS, tiny.holdMs);
        assertEquals(ReportPlayer.ADAPTIVE_MIN_GAP_MS, tiny.gapMs);
        assertEquals(ReportPlayer.ADAPTIVE_MIN_RELEASE_SETTLE_MS, tiny.releaseSettleMs);
    }

    @Test
    public void adaptiveTempoNeverExceedsTheBasePauses() {
        // A slow link already paces the reports through acknowledged writes; sleeps must not
        // stretch past the defaults.
        ReportPlayer.Tempo slow =
                ReportPlayer.tuneForLink(ReportPlayer.Tempo.DEFAULT, 120);

        assertEquals(ReportPlayer.DEFAULT_HOLD_MS, slow.holdMs);
        assertEquals(ReportPlayer.DEFAULT_GAP_MS, slow.gapMs);
        assertEquals(ReportPlayer.DEFAULT_RELEASE_SETTLE_MS, slow.releaseSettleMs);
    }

    @Test
    public void fixedTempoIgnoresTheMeasuredLinkRtt() {
        ReportPlayer.Tempo fixed = new ReportPlayer.Tempo(30, 20, 20);
        ReportPlayer.Tempo tuned = ReportPlayer.tuneForLink(fixed, 15);

        assertFalse(fixed.adaptive);
        assertFalse(tuned.adaptive);
        assertEquals(30, tuned.holdMs);
        assertEquals(20, tuned.gapMs);
        assertEquals(20, tuned.releaseSettleMs);
    }

    @Test
    public void stalledSinkStopsThePlanWithoutCountingUnsentUnits() throws Exception {
        KeyPlan plan = KeyPlan.builder()
                .endUnit(new KeyStroke(0, 0x04))
                .endUnit(new KeyStroke(0, 0x05))
                .build();
        sink.stallAfterNextKey();

        ReportPlayer.Outcome outcome = player.play(plan, null, recorder);

        assertEquals(ReportPlayer.Outcome.STALLED, outcome);
        assertTrue("a stalled unit must not advance progress", progress.isEmpty());
        assertFalse("later strokes must not be attempted after a stall",
                sink.reports().contains("key(0,5)"));
    }
}
