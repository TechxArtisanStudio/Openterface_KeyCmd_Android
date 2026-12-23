package com.openterface.keymod.keymap.sender;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.openterface.keymod.ConnectionManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.concurrent.atomic.AtomicBoolean;

@RunWith(RobolectricTestRunner.class)
public class HidKeySinkTest {

    @Test
    public void queuedReportDropMarksSinkStalledAndReleasesKeys() {
        ConnectionManager cm = mock(ConnectionManager.class);
        // Constructor baseline, the two isStalled() calls inside sendKey, the explicit check,
        // and then the drop is observed.
        when(cm.hidKeyDroppedTotal()).thenReturn(0L, 0L, 0L, 0L, 1L);
        when(cm.awaitHidKeyDrain(any())).thenReturn(true);
        when(cm.isConnected()).thenReturn(true);

        HidKeySink sink = new HidKeySink(cm, new AtomicBoolean(false));
        assertFalse(sink.isStalled());

        sink.sendKey(0, 0x04);
        verify(cm).sendRawHIDReport(0, 0x04);

        assertTrue(sink.isStalled());
        verify(cm).releaseHidKeysNow();

        // Once stalled, no further press reports may be queued.
        sink.sendKey(0, 0x05);
        verify(cm, never()).sendRawHIDReport(0, 0x05);
    }

    @Test
    public void linkRttComesFromTheMeasuredBleKeyWrite() {
        ConnectionManager cm = mock(ConnectionManager.class);
        when(cm.hidKeyWriteRttMs()).thenReturn(24);

        HidKeySink sink = new HidKeySink(cm, null);

        org.junit.Assert.assertEquals(24, sink.linkRttMs());
    }
}
