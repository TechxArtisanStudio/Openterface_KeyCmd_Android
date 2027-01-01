package com.openterface.keymod.ota;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.util.Log;

import androidx.annotation.Nullable;

import com.openterface.keymod.BluetoothService;
import com.openterface.keymod.PairingCodeManager;
import com.polidea.rxandroidble2.RxBleDevice;

/**
 * KeyMod firmware-update transport over the existing RxAndroidBle {@link BluetoothService}
 * (service FFF0 legacy / shared 128-bit family, write FFF2, notify FFF1).
 *
 * <p>The link must be bonded/encrypted (static PIN 666666): the firmware rejects plaintext
 * writes with GATT 0x05 and guest links with status 0xE7.
 *
 * <ul>
 *   <li>INFO / START / ABORT / APPLY: acknowledged writes ({@code WRITE_TYPE_DEFAULT}), waiting
 *       for the matching reply notification on FFF1.</li>
 *   <li>DATA: whole 138-byte frames ({@code WRITE_TYPE_NO_RESPONSE}) pipelined with a 2-frame
 *       in-flight window; the reliable INFO fence after the stream reveals what the device
 *       actually received and the session resumes from there.</li>
 *   <li>APPLY: after the reply the device resets and disconnects; the transport rebuilds the
 *       GATT link and waits for notifications / MTU to be ready again.</li>
 * </ul>
 */
public final class BleOtaTransport implements OtaTransport, BluetoothService.OtaNotificationListener {
    private static final String TAG = "KeyModOtaBle";

    private final BluetoothService bluetoothService;
    @Nullable
    private RxBleDevice device;
    private final Object ioLock = new Object();
    private final Object replyLock = new Object();
    private final Ch9329FrameParser parser;

    private int pendingCmd = -1;
    private OtaReply pendingReply;
    private boolean replyReady;
    private volatile boolean closed;
    private boolean listenerRegistered;

    public BleOtaTransport(BluetoothService bluetoothService,
                           @Nullable RxBleDevice device) {
        this.bluetoothService = bluetoothService;
        this.device = device;
        this.parser = new Ch9329FrameParser(new Ch9329FrameParser.Sink() {
            @Override
            public void onFrame(int cmd, int rawCmd, byte[] payload) {
                synchronized (replyLock) {
                    // OTA requests 0x40..0x44 are answered with 0xC0..0xC4; match the raw byte
                    // so unrelated 0x81 GET_INFO replies are never mistaken for a START reply.
                    if (pendingCmd >= 0 && rawCmd == ((pendingCmd | 0xC0) & 0xFF)) {
                        pendingReply = new OtaReply(pendingCmd, payload);
                        replyReady = true;
                        pendingCmd = -1;
                        replyLock.notifyAll();
                    }
                }
            }
        });
    }

    // ------------------------------------------------------------- lifecycle

    /** Open the transport on the connected BluetoothService link (waits up to timeoutMs). */
    public void open(long timeoutMs) throws OtaException {
        synchronized (ioLock) {
            closed = false;
            if (bluetoothService == null) {
                throw new OtaException(OtaException.LOCAL_TRANSPORT, "Bluetooth service is not available");
            }
            if (device == null) {
                device = bluetoothService.getConnectedDevice();
            }
            if (device == null) {
                throw new OtaException(OtaException.LOCAL_TRANSPORT, "No Bluetooth device connected");
            }
            checkBonded();
            registerListener();
            parser.reset();
            if (isConnected()) {
                return;
            }
            if (!bluetoothService.otaReconnect(device, timeoutMs) || !isConnected()) {
                throw new OtaException(OtaException.LOCAL_TRANSPORT,
                        "Bluetooth link to " + device.getMacAddress() + " is not ready");
            }
        }
    }

    private void registerListener() {
        if (!listenerRegistered && bluetoothService != null) {
            bluetoothService.addOtaNotificationListener(this);
            bluetoothService.clearPendingHidForOta();
            listenerRegistered = true;
        }
    }

    @SuppressLint("MissingPermission")
    private void checkBonded() throws OtaException {
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) {
                return; // cannot inspect the bond; the GATT write will report auth failures
            }
            BluetoothDevice bt = adapter.getRemoteDevice(device.getMacAddress());
            if (bt.getBondState() != BluetoothDevice.BOND_BONDED) {
                throw new OtaException(OtaException.LOCAL_SECURITY,
                        "Bluetooth device is not paired. Pair it first (PIN "
                                + PairingCodeManager.DEFAULT_PIN + "), then retry.");
            }
        } catch (IllegalArgumentException e) {
            throw new OtaException(OtaException.LOCAL_SECURITY,
                    "Invalid Bluetooth address: " + device.getMacAddress(), e);
        }
    }

    private boolean isTargetDevice() {
        if (bluetoothService == null || device == null) {
            return false;
        }
        RxBleDevice connected = bluetoothService.getConnectedDevice();
        return connected != null
                && device.getMacAddress().equalsIgnoreCase(connected.getMacAddress());
    }

    @Override
    public void onOtaNotification(byte[] bytes) {
        if (bytes != null && bytes.length > 0) {
            parser.feed(bytes, 0, bytes.length);
        }
    }

    // ---------------------------------------------------------- OtaTransport

    @Override
    public OtaReply transact(int cmd, byte[] payload, int timeoutMs) throws OtaException {
        synchronized (ioLock) {
            if (closed || bluetoothService == null) {
                throw new OtaException(OtaException.LOCAL_TRANSPORT, "BLE OTA transport is closed");
            }
            if (!isConnected()) {
                throw new OtaException(OtaException.LOCAL_TRANSPORT, "BLE link is not connected");
            }
            byte[] frame = OtaProtocol.buildFrame(cmd, payload);
            synchronized (replyLock) {
                pendingCmd = cmd;
                pendingReply = null;
                replyReady = false;
            }
            long deadline = System.currentTimeMillis() + timeoutMs;
            try {
                bluetoothService.otaWriteReliable(frame, Math.min(timeoutMs, 5000));
            } catch (OtaException e) {
                synchronized (replyLock) {
                    pendingCmd = -1;
                }
                throw e;
            }
            synchronized (replyLock) {
                long remaining = deadline - System.currentTimeMillis();
                while (!replyReady && pendingCmd == cmd) {
                    if (remaining <= 0) {
                        break;
                    }
                    try {
                        replyLock.wait(Math.min(remaining, 250L));
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        pendingCmd = -1;
                        throw new OtaException(OtaException.LOCAL_CANCELLED, "Operation cancelled", ie);
                    }
                    remaining = deadline - System.currentTimeMillis();
                }
                OtaReply reply = replyReady ? pendingReply : null;
                pendingCmd = -1;
                pendingReply = null;
                replyReady = false;
                if (reply != null) {
                    return reply;
                }
            }
            if (!isConnected()) {
                throw new OtaException(OtaException.LOCAL_TRANSPORT,
                        "BLE link was lost while waiting for the reply");
            }
            throw new OtaException(OtaException.LOCAL_TIMEOUT,
                    "Timed out waiting for BLE OTA reply notification (cmd=0x"
                            + Integer.toHexString(cmd) + ", " + timeoutMs + " ms)");
        }
    }

    @Override
    public boolean supportsUnackedData() {
        return true;
    }

    @Override
    public void beginDataStream() throws OtaException {
        synchronized (ioLock) {
            if (closed || bluetoothService == null) {
                throw new OtaException(OtaException.LOCAL_TRANSPORT, "BLE OTA transport is closed");
            }
            if (!isConnected()) {
                throw new OtaException(OtaException.LOCAL_TRANSPORT, "BLE link is not connected");
            }
            bluetoothService.otaBeginStream(3000);
        }
    }

    @Override
    public void sendDataFrame(byte[] payload, int timeoutMs) throws OtaException {
        synchronized (ioLock) {
            if (closed || !isConnected()) {
                throw new OtaException(OtaException.LOCAL_TRANSPORT, "BLE link is not connected");
            }
            byte[] frame = OtaProtocol.buildFrame(OtaProtocol.CMD_OTA_DATA, payload);
            if (frame.length > 247 - 3) {
                throw new OtaException(OtaException.LOCAL_TRANSPORT,
                        "OTA DATA frame too long for MTU 247: " + frame.length + " bytes");
            }
            bluetoothService.otaWriteStreamFrame(frame, timeoutMs);
        }
    }

    @Override
    public void endDataStream() {
        if (bluetoothService != null) {
            bluetoothService.otaEndStream();
        }
    }

    @Override
    public void onApplyAccepted() {
        // The device resets shortly after accepting APPLY: rebuild the GATT link now so the
        // polling loop in OtaSession.waitForNewFirmware() picks up the fresh connection.
        synchronized (ioLock) {
            if (bluetoothService != null && device != null) {
                bluetoothService.otaRebuildLink(device);
            }
        }
    }

    @Override
    public boolean isConnected() {
        return !closed && bluetoothService != null && device != null
                && bluetoothService.isOtaLinkReady() && isTargetDevice();
    }

    @Override
    public boolean reconnect(long timeoutMs) throws OtaException {
        if (closed || bluetoothService == null || device == null) {
            return false;
        }
        return bluetoothService.otaReconnect(device, timeoutMs);
    }

    @Override
    public void close() {
        closed = true;
        endDataStream();
        if (bluetoothService != null && listenerRegistered) {
            bluetoothService.removeOtaNotificationListener(this);
            listenerRegistered = false;
        }
        synchronized (replyLock) {
            pendingCmd = -1;
            pendingReply = null;
            replyReady = false;
            replyLock.notifyAll();
        }
    }

    @SuppressLint("MissingPermission")
    @Override
    public String describe() {
        if (device == null) {
            return "BLE (KeyMod)";
        }
        String name = null;
        try {
            name = device.getName();
        } catch (RuntimeException ignored) {
            // fall through to the MAC address
        }
        return "BLE " + (name != null && !name.isEmpty() ? name : "KeyMod")
                + " (" + device.getMacAddress() + ")";
    }
}
