package com.openterface.keymod.ota;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.hoho.android.usbserial.driver.UsbSerialPort;
import com.openterface.keymod.HIDSender;
import com.openterface.keymod.UsbModeManager;

import org.junit.After;
import org.junit.Test;

/**
 * OTA gating: while {@link OtaBusy} is active no keyboard/mouse or USB-mode frame may be written
 * to the shared CH9329 link (the OTA session owns it); once inactive the paths resume.
 */
public class OtaGatingTest {

    @After
    public void tearDown() {
        OtaBusy.setActive(false);
    }

    @Test
    public void hidSenderPacketIsDroppedDuringOtaAndResumesAfter() throws Exception {
        UsbSerialPort port = mock(UsbSerialPort.class);
        byte[] keyPacket = HIDSender.buildKeyReleasePacket();

        OtaBusy.setActive(true);
        assertTrue(OtaBusy.isActive());
        HIDSender.sendPacket(port, null, keyPacket, "Keyboard");
        verify(port, never()).write(any(byte[].class), anyInt());

        OtaBusy.setActive(false);
        assertFalse(OtaBusy.isActive());
        HIDSender.sendPacket(port, null, keyPacket, "Keyboard");
        verify(port).write(any(byte[].class), anyInt());
    }

    @Test
    public void hidSenderMouseReportIsDroppedDuringOtaAndResumesAfter() throws Exception {
        UsbSerialPort port = mock(UsbSerialPort.class);

        OtaBusy.setActive(true);
        HIDSender.sendMouseReport(port, null, 3, -4, 0, 1);
        verify(port, never()).write(any(byte[].class), anyInt());

        OtaBusy.setActive(false);
        HIDSender.sendMouseReport(port, null, 3, -4, 0, 1);
        verify(port).write(any(byte[].class), anyInt());
    }

    @Test
    public void usbModeCommandIsRejectedDuringOtaAndResumesAfter() throws Exception {
        UsbSerialPort port = mock(UsbSerialPort.class);
        byte[] readCmd = new byte[]{0x57, (byte) 0xAB, 0x00, 0x24, 0x00, 0x24};

        OtaBusy.setActive(true);
        assertFalse(UsbModeManager.sendCommand(port, null, readCmd, "Read USB Mode Status"));
        verify(port, never()).write(any(byte[].class), anyInt());

        OtaBusy.setActive(false);
        assertTrue(UsbModeManager.sendCommand(port, null, readCmd, "Read USB Mode Status"));
        verify(port).write(any(byte[].class), anyInt());
    }
}
