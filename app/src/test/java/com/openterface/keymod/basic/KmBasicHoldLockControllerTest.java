package com.openterface.keymod.basic;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.hoho.android.usbserial.driver.UsbSerialPort;
import com.openterface.keymod.BluetoothService;
import com.openterface.keymod.hid.KeyboardHidTransport;
import com.openterface.keymod.hid.MouseRelHidTransport;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * Unit tests for {@link KmBasicHoldLockController}.
 *
 * <p>Covers:
 * <ul>
 *   <li>Initial state (no locks)</li>
 *   <li>Modifier lock/unlock with HID report verification</li>
 *   <li>Mouse button lock/unlock with HID report verification</li>
 *   <li>reassertKeyboardModifiersIfNeeded</li>
 *   <li>clearAllAndReleaseHid</li>
 *   <li>Listener notifications</li>
 * </ul>
 */
public class KmBasicHoldLockControllerTest {

    private KmBasicHoldLockController controller;
    private UsbSerialPort mockPort;
    private BluetoothService mockBtService;
    private MockedStatic<KeyboardHidTransport> keyboardHidMock;
    private MockedStatic<MouseRelHidTransport> mouseHidMock;

    @Before
    public void setUp() {
        controller = new KmBasicHoldLockController();
        mockPort = mock(UsbSerialPort.class);
        mockBtService = mock(BluetoothService.class);
        keyboardHidMock = Mockito.mockStatic(KeyboardHidTransport.class);
        mouseHidMock = Mockito.mockStatic(MouseRelHidTransport.class);
    }

    @After
    public void tearDown() {
        keyboardHidMock.close();
        mouseHidMock.close();
    }

    // ── Initial state ────────────────────────────────────────────────────

    @Test
    public void initialState_noLocks() {
        assertEquals(0, controller.getLockedModMask());
        assertEquals(0, controller.getLockedMouseMask());
        assertFalse(controller.hasAnyLock());
    }

    // ── Modifier lock ────────────────────────────────────────────────────

    @Test
    public void lockModifier_setsBit() {
        controller.lockModifier(0x01, mockPort, mockBtService, false);
        assertTrue(controller.isModifierLocked(0x01));
        assertEquals(0x01, controller.getLockedModMask());
    }

    @Test
    public void lockModifier_multipleBits() {
        controller.lockModifier(0x01, mockPort, mockBtService, false);
        controller.lockModifier(0x02, mockPort, mockBtService, false);
        assertEquals(0x03, controller.getLockedModMask());
    }

    @Test
    public void lockModifier_sendsHidReport() {
        controller.lockModifier(0x01, mockPort, mockBtService, false);
        keyboardHidMock.verify(() ->
                KeyboardHidTransport.sendKeyReport(mockPort, mockBtService, false, 0x01, 0));
    }

    @Test
    public void lockModifier_idempotent() {
        controller.lockModifier(0x01, mockPort, mockBtService, false);
        controller.lockModifier(0x01, mockPort, mockBtService, false);
        assertEquals(0x01, controller.getLockedModMask());
    }

    @Test
    public void lockModifier_masksTo8Bits() {
        controller.lockModifier(0x1FF, mockPort, mockBtService, false);
        assertEquals(0xFF, controller.getLockedModMask());
    }

    // ── Modifier unlock ──────────────────────────────────────────────────

    @Test
    public void unlockModifier_clearsBit() {
        controller.lockModifier(0x03, mockPort, mockBtService, false);
        controller.unlockModifier(0x01, mockPort, mockBtService, false);
        assertEquals(0x02, controller.getLockedModMask());
    }

    @Test
    public void unlockModifier_lastBit_sendsAllKeysReleased() {
        controller.lockModifier(0x01, mockPort, mockBtService, false);
        controller.unlockModifier(0x01, mockPort, mockBtService, false);
        keyboardHidMock.verify(() ->
                KeyboardHidTransport.sendAllKeysReleased(mockPort, mockBtService, false));
    }

    @Test
    public void unlockModifier_otherBitsRemain_sendsKeyReport() {
        controller.lockModifier(0x03, mockPort, mockBtService, false);
        controller.unlockModifier(0x01, mockPort, mockBtService, false);
        keyboardHidMock.verify(() ->
                KeyboardHidTransport.sendKeyReport(mockPort, mockBtService, false, 0x02, 0));
    }

    // ── Mouse button lock ────────────────────────────────────────────────

    @Test
    public void lockMouseButtons_setsBits() {
        controller.lockMouseButtons(0x01, mockPort, mockBtService, false);
        assertTrue(controller.isMouseLocked(0x01));
        assertEquals(0x01, controller.getLockedMouseMask());
    }

    @Test
    public void lockMouseButtons_sendsRelButtonsNoMotion() {
        controller.lockMouseButtons(0x01, mockPort, mockBtService, false);
        mouseHidMock.verify(() ->
                MouseRelHidTransport.sendRelButtonsNoMotion(mockPort, mockBtService, false, 0x01));
    }

    @Test
    public void unlockMouseButtons_allReleased() {
        controller.lockMouseButtons(0x01, mockPort, mockBtService, false);
        controller.unlockMouseButtons(0x01, mockPort, mockBtService, false);
        mouseHidMock.verify(() ->
                MouseRelHidTransport.releaseAll(mockPort, mockBtService, false));
    }

    @Test
    public void unlockMouseButtons_partialRemain() {
        controller.lockMouseButtons(0x03, mockPort, mockBtService, false);
        controller.unlockMouseButtons(0x01, mockPort, mockBtService, false);
        mouseHidMock.verify(() ->
                MouseRelHidTransport.sendRelButtonsNoMotion(mockPort, mockBtService, false, 0x02));
    }

    // ── reassert ─────────────────────────────────────────────────────────

    @Test
    public void reassertKeyboardModifiersIfNeeded_withLock() {
        controller.lockModifier(0x01, mockPort, mockBtService, false);
        keyboardHidMock.clearInvocations();

        controller.reassertKeyboardModifiersIfNeeded(mockPort, mockBtService, false);
        keyboardHidMock.verify(() ->
                KeyboardHidTransport.sendKeyReport(mockPort, mockBtService, false, 0x01, 0));
    }

    @Test
    public void reassertKeyboardModifiersIfNeeded_noLock() {
        controller.reassertKeyboardModifiersIfNeeded(mockPort, mockBtService, false);
        keyboardHidMock.verify(() ->
                KeyboardHidTransport.sendKeyReport(any(), any(), anyBoolean(), anyInt(), anyInt()),
                never());
    }

    // ── clearAll ─────────────────────────────────────────────────────────

    @Test
    public void clearAllAndReleaseHid_clearsBothMasks() {
        controller.lockModifier(0x01, mockPort, mockBtService, false);
        controller.lockMouseButtons(0x01, mockPort, mockBtService, false);
        controller.clearAllAndReleaseHid(mockPort, mockBtService, false);

        assertEquals(0, controller.getLockedModMask());
        assertEquals(0, controller.getLockedMouseMask());
        assertFalse(controller.hasAnyLock());
    }

    @Test
    public void clearAllAndReleaseHid_callsBothRelease() {
        controller.clearAllAndReleaseHid(mockPort, mockBtService, false);
        keyboardHidMock.verify(() ->
                KeyboardHidTransport.sendAllKeysReleased(mockPort, mockBtService, false));
        mouseHidMock.verify(() ->
                MouseRelHidTransport.releaseAll(mockPort, mockBtService, false));
    }

    // ── Listener notifications ───────────────────────────────────────────

    @Test
    public void listener_notifiedOnLock() {
        KmBasicHoldLockController.Listener listener = mock(KmBasicHoldLockController.Listener.class);
        controller.addListener(listener);

        controller.lockModifier(0x01, mockPort, mockBtService, false);
        verify(listener).onKmBasicHoldLocksChanged(controller);
    }

    @Test
    public void listener_notifiedOnUnlock() {
        KmBasicHoldLockController.Listener listener = mock(KmBasicHoldLockController.Listener.class);
        controller.addListener(listener);
        controller.lockModifier(0x01, mockPort, mockBtService, false);
        reset(listener);

        controller.unlockModifier(0x01, mockPort, mockBtService, false);
        verify(listener).onKmBasicHoldLocksChanged(controller);
    }

    @Test
    public void listener_notifiedOnClear() {
        KmBasicHoldLockController.Listener listener = mock(KmBasicHoldLockController.Listener.class);
        controller.addListener(listener);
        controller.lockModifier(0x01, mockPort, mockBtService, false);
        reset(listener);

        controller.clearAllAndReleaseHid(mockPort, mockBtService, false);
        verify(listener).onKmBasicHoldLocksChanged(controller);
    }

    @Test
    public void listener_removedNotNotified() {
        KmBasicHoldLockController.Listener listener = mock(KmBasicHoldLockController.Listener.class);
        controller.addListener(listener);
        controller.removeListener(listener);

        controller.lockModifier(0x01, mockPort, mockBtService, false);
        verify(listener, never()).onKmBasicHoldLocksChanged(any());
    }

    @Test
    public void listener_nullListener_ignored() {
        controller.addListener(null); // should not throw
        controller.lockModifier(0x01, mockPort, mockBtService, false); // should not throw
    }
}
