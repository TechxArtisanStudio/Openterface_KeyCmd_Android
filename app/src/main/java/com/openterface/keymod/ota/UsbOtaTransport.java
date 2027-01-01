package com.openterface.keymod.ota;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.hoho.android.usbserial.driver.UsbSerialDriver;
import com.hoho.android.usbserial.driver.UsbSerialPort;
import com.hoho.android.usbserial.driver.UsbSerialProber;
import com.openterface.keymod.ConnectionManager;

import java.io.IOException;
import java.util.List;

/**
 * KeyMod firmware-update transport over the existing {@link ConnectionManager} USB serial
 * connection (usb-serial-for-android CDC-ACM port).
 *
 * <p>Writes are always whole CH9329 frames (never the 20-byte HID chunking). Replies are
 * captured through a {@link ConnectionManager.UsbInboundTap} fed by the existing serial reader
 * thread, so the transport does not open a second reader on the same port. After APPLY the
 * device resets and re-enumerates: the transport closes the stale link through ConnectionManager
 * and re-opens the port (via ConnectionManager) once the CDC-ACM device is back.
 */
public final class UsbOtaTransport implements OtaTransport, ConnectionManager.UsbInboundTap {
    private static final String TAG = "KeyModOtaUsb";
    private static final int PREFERRED_USB_VENDOR_ID = 0x1a86;
    private static final int PREFERRED_USB_PRODUCT_ID = 0xfe0c;
    private static final String ACTION_USB_PERMISSION =
            "com.openterface.ch32v208serial.USB_PERMISSION";

    private final Context context;
    private final ConnectionManager connectionManager;
    private final Object ioLock = new Object();
    private final Object replyLock = new Object();
    private final Ch9329FrameParser parser;

    private int pendingCmd = -1;
    private OtaReply pendingReply;
    private boolean replyReady;

    private volatile boolean linkUp;
    private volatile UsbSerialPort attachedPort;
    private volatile String lastError;
    private boolean tapRegistered;
    private boolean permissionRequested;
    private long lastConnectAttemptMs;
    private BroadcastReceiver permissionReceiver;
    private boolean permissionReceiverRegistered;

    public UsbOtaTransport(Context context, ConnectionManager connectionManager) {
        Context app = context.getApplicationContext();
        this.context = app != null ? app : context;
        this.connectionManager = connectionManager;
        this.parser = new Ch9329FrameParser(new Ch9329FrameParser.Sink() {
            @Override
            public void onFrame(int cmd, int rawCmd, byte[] payload) {
                synchronized (replyLock) {
                    // OTA requests 0x40..0x44 are answered with 0xC0..0xC4 (both ACK and NAK
                    // frames carry bits 7+6 set for this command family), so match the raw byte.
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

    @Override
    public void onUsbInboundBytes(byte[] data, int length) {
        parser.feed(data, 0, length);
    }

    private void ensureTap() {
        if (!tapRegistered) {
            connectionManager.addUsbInboundTap(this);
            tapRegistered = true;
        }
        ensurePermissionReceiver();
    }

    private void removeTap() {
        if (tapRegistered) {
            connectionManager.removeUsbInboundTap(this);
            tapRegistered = false;
        }
        removePermissionReceiver();
    }

    /**
     * After APPLY the device resets and re-enumerates, which drops the USB permission granted
     * to the old device node. ConnectionManager requests permission again through a package
     * broadcast; MainActivity's receiver may be paused while this screen is in front, so the
     * OTA transport listens for the result itself and reconnects the serial port.
     */
    private void ensurePermissionReceiver() {
        if (permissionReceiverRegistered) {
            return;
        }
        permissionReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent intent) {
                if (intent == null || !ACTION_USB_PERMISSION.equals(intent.getAction())) {
                    return;
                }
                UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                boolean granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false);
                if (granted) {
                    permissionRequested = false;
                    Handler main = new Handler(Looper.getMainLooper());
                    main.post(() -> {
                        try {
                            if (!connectionManager.isUsbConnected()) {
                                connectionManager.connectUsb();
                            }
                        } catch (RuntimeException e) {
                            lastError = "USB reconnect failed: " + e.getMessage();
                        }
                    });
                } else {
                    permissionRequested = false;
                    lastError = "USB permission denied"
                            + (device != null ? " (" + device.getDeviceName() + ")" : "");
                }
            }
        };
        try {
            IntentFilter filter = new IntentFilter(ACTION_USB_PERMISSION);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(permissionReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                context.registerReceiver(permissionReceiver, filter);
            }
            permissionReceiverRegistered = true;
        } catch (RuntimeException e) {
            permissionReceiver = null;
            Log.w(TAG, "Could not register USB permission receiver: " + e.getMessage());
        }
    }

    private void removePermissionReceiver() {
        if (permissionReceiverRegistered && permissionReceiver != null) {
            try {
                context.unregisterReceiver(permissionReceiver);
            } catch (RuntimeException ignored) {
            }
        }
        permissionReceiverRegistered = false;
        permissionReceiver = null;
    }

    /** Open the transport on the current USB connection (or wait for it to appear). */
    public void open(long timeoutMs) throws OtaException {
        synchronized (ioLock) {
            ensureTap();
            parser.reset();
            permissionRequested = false;
            if (attachIfConnected()) {
                return;
            }
            if (!waitForLink(timeoutMs)) {
                throw new OtaException(OtaException.LOCAL_TRANSPORT,
                        "USB serial device not connected"
                                + (lastError != null ? ": " + lastError : ""));
            }
        }
    }

    private boolean attachIfConnected() {
        UsbSerialPort port = connectionManager.getUsbPort();
        if (connectionManager.isUsbConnected() && port != null) {
            try {
                if (port.isOpen()) {
                    if (attachedPort != port) {
                        parser.reset();
                        attachedPort = port;
                    }
                    linkUp = true;
                    lastError = null;
                    return true;
                }
            } catch (RuntimeException e) {
                lastError = "port state error: " + e.getMessage();
            }
        }
        return false;
    }

    private boolean waitForLink(long timeoutMs) {
        long deadline = System.currentTimeMillis() + Math.max(0L, timeoutMs);
        while (true) {
            if (attachIfConnected()) {
                return true;
            }
            tryConnectOnce();
            if (attachIfConnected()) {
                return true;
            }
            long remaining = deadline - System.currentTimeMillis();
            if (remaining <= 0) {
                return false;
            }
            try {
                Thread.sleep(Math.min(remaining, 150L));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    /**
     * One cheap probe: if a serial driver is present and permitted, ask ConnectionManager to
     * open it; if permission is missing, trigger its permission request once.
     */
    private void tryConnectOnce() {
        long now = System.currentTimeMillis();
        if (now - lastConnectAttemptMs < 300L) {
            return;
        }
        UsbManager usbManager = (UsbManager) context.getSystemService(Context.USB_SERVICE);
        if (usbManager == null) {
            return;
        }
        List<UsbSerialDriver> drivers =
                UsbSerialProber.getDefaultProber().findAllDrivers(usbManager);
        if (drivers.isEmpty()) {
            lastError = "waiting for the KeyMod USB device to enumerate";
            return;
        }
        UsbDevice device = pickPreferredDriver(drivers).getDevice();
        if (usbManager.hasPermission(device)) {
            lastConnectAttemptMs = now;
            boolean ok = connectionManager.connectUsb();
            if (!ok && connectionManager.getUsbPort() == null) {
                lastError = "connection manager could not open the USB serial port";
            }
        } else if (!permissionRequested) {
            permissionRequested = true;
            lastConnectAttemptMs = now;
            // Requests USB permission through the app's existing receiver; returns false now.
            connectionManager.connectUsb();
            lastError = "waiting for USB permission";
        }
    }

    private static UsbSerialDriver pickPreferredDriver(List<UsbSerialDriver> drivers) {
        for (UsbSerialDriver d : drivers) {
            UsbDevice dev = d.getDevice();
            if (dev.getVendorId() == PREFERRED_USB_VENDOR_ID
                    && dev.getProductId() == PREFERRED_USB_PRODUCT_ID) {
                return d;
            }
        }
        return drivers.get(0);
    }

    // ---------------------------------------------------------- OtaTransport

    @Override
    public OtaReply transact(int cmd, byte[] payload, int timeoutMs) throws OtaException {
        synchronized (ioLock) {
            if (!isConnected()) {
                throw new OtaException(OtaException.LOCAL_TRANSPORT,
                        "USB serial link is not connected"
                                + (lastError != null ? ": " + lastError : ""));
            }
            byte[] frame = OtaProtocol.buildFrame(cmd, payload);
            synchronized (replyLock) {
                pendingCmd = cmd;
                pendingReply = null;
                replyReady = false;
            }
            long deadline = System.currentTimeMillis() + timeoutMs;
            UsbSerialPort port = attachedPort;
            try {
                if (port == null) {
                    throw new IOException("USB port is null");
                }
                port.write(frame, Math.max(200, Math.min(timeoutMs, 3000)));
            } catch (IOException | RuntimeException e) {
                synchronized (replyLock) {
                    pendingCmd = -1;
                }
                lastError = "USB write failed: " + e.getMessage();
                linkUp = false;
                throw new OtaException(OtaException.LOCAL_TRANSPORT, lastError, e);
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
                        "USB serial link was lost during the transfer");
            }
            throw new OtaException(OtaException.LOCAL_TIMEOUT,
                    "Timed out waiting for OTA reply (cmd=0x" + Integer.toHexString(cmd)
                            + ", " + timeoutMs + " ms)");
        }
    }

    @Override
    public boolean supportsUnackedData() {
        return false;
    }

    @Override
    public void sendDataFrame(byte[] payload, int timeoutMs) throws OtaException {
        throw new OtaException(OtaException.LOCAL_TRANSPORT,
                "USB transport does not use the unacknowledged DATA stream");
    }

    @Override
    public void onApplyAccepted() {
        linkUp = false;
        attachedPort = null;
        // Close the stale CDC-ACM link now so the reset is noticed promptly; reconnect() will
        // open a fresh port once the device has re-enumerated.
        try {
            connectionManager.disconnect();
        } catch (RuntimeException e) {
            Log.w(TAG, "Closing the USB link after APPLY failed: " + e.getMessage());
        }
    }

    @Override
    public boolean isConnected() {
        if (!linkUp) {
            return false;
        }
        UsbSerialPort port = attachedPort;
        if (port == null || port != connectionManager.getUsbPort()
                || !connectionManager.isUsbConnected()) {
            return false;
        }
        try {
            return port.isOpen();
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public boolean reconnect(long timeoutMs) throws OtaException {
        // Keep each reconnect slice short so the session loop can observe cancellation.
        long slice = Math.max(300L, Math.min(timeoutMs, 2000L));
        if (waitForLink(slice)) {
            return true;
        }
        return false;
    }

    @Override
    public void close() {
        linkUp = false;
        attachedPort = null;
        removeTap();
        synchronized (replyLock) {
            pendingCmd = -1;
            pendingReply = null;
            replyReady = false;
            replyLock.notifyAll();
        }
    }

    @Override
    public String describe() {
        UsbSerialPort port = attachedPort;
        if (port == null) {
            return "USB serial (KeyMod CDC-ACM)";
        }
        try {
            return "USB serial " + port.getDevice().getDeviceName();
        } catch (RuntimeException e) {
            return "USB serial (KeyMod CDC-ACM)";
        }
    }
}
