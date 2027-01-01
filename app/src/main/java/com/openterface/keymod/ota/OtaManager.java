package com.openterface.keymod.ota;

import android.content.Context;

import androidx.annotation.Nullable;

import com.openterface.keymod.BluetoothService;
import com.openterface.keymod.ConnectionManager;
import com.polidea.rxandroidble2.RxBleDevice;

/**
 * Small facade shared by the firmware-update UI: queries device INFO and runs a full USB/BLE
 * upload while {@link OtaBusy} pauses normal HID output on the same CH9329 link.
 */
public final class OtaManager {
    private OtaManager() {
    }

    public interface SimpleListener {
        void onPhase(String phase, String message);
        void onProgress(long sent, long total, long elapsedMs);
    }

    public static final class UploadOutcome {
        public final OtaInfo info;
        public final long elapsedMs;
        public final long bytesSent;

        UploadOutcome(OtaInfo info, long elapsedMs, long bytesSent) {
            this.info = info;
            this.elapsedMs = elapsedMs;
            this.bytesSent = bytesSent;
        }
    }

    public static boolean isUsbReady(@Nullable ConnectionManager connectionManager) {
        return connectionManager != null && connectionManager.isUsbConnected()
                && connectionManager.getUsbPort() != null;
    }

    public static boolean isBleReady(@Nullable BluetoothService bluetoothService) {
        return bluetoothService != null && bluetoothService.isOtaLinkReady()
                && bluetoothService.getConnectedDevice() != null;
    }

    /** Query OTA_INFO over the current USB serial connection. */
    public static OtaInfo queryUsbInfo(Context context, ConnectionManager connectionManager)
            throws OtaException {
        OtaBusy.setActive(true);
        UsbOtaTransport transport = new UsbOtaTransport(context, connectionManager);
        try {
            transport.open(6000);
            return new OtaSession(transport, null, null).queryInfo();
        } finally {
            transport.close();
            OtaBusy.setActive(false);
        }
    }

    /** Query OTA_INFO over the current BLE connection. */
    public static OtaInfo queryBleInfo(BluetoothService bluetoothService,
                                       @Nullable RxBleDevice device) throws OtaException {
        OtaBusy.setActive(true);
        BleOtaTransport transport = new BleOtaTransport(bluetoothService, device);
        try {
            transport.open(9000);
            return new OtaSession(transport, null, null).queryInfo();
        } finally {
            transport.close();
            OtaBusy.setActive(false);
        }
    }

    /** Full USB update. {@code initialInfo} and {@code progress} may be null. */
    public static UploadOutcome uploadUsb(Context context, ConnectionManager connectionManager,
                                          byte[] pkg, @Nullable OtaInfo initialInfo,
                                          @Nullable final SimpleListener progress,
                                          @Nullable OtaSession.CancelToken cancel)
            throws OtaException {
        OtaBusy.setActive(true);
        UsbOtaTransport transport = new UsbOtaTransport(context, connectionManager);
        long start = System.currentTimeMillis();
        try {
            transport.open(6000);
            OtaSession session = new OtaSession(transport, wrap(progress), cancel);
            OtaSession.Result r = session.upload(pkg, initialInfo);
            return new UploadOutcome(r.info, System.currentTimeMillis() - start, pkg.length);
        } finally {
            transport.close();
            OtaBusy.setActive(false);
        }
    }

    /** Full BLE update. */
    public static UploadOutcome uploadBle(BluetoothService bluetoothService,
                                          @Nullable RxBleDevice device, byte[] pkg,
                                          @Nullable OtaInfo initialInfo,
                                          @Nullable final SimpleListener progress,
                                          @Nullable OtaSession.CancelToken cancel)
            throws OtaException {
        OtaBusy.setActive(true);
        BleOtaTransport transport = new BleOtaTransport(bluetoothService, device);
        long start = System.currentTimeMillis();
        try {
            transport.open(9000);
            OtaSession session = new OtaSession(transport, wrap(progress), cancel);
            OtaSession.Result r = session.upload(pkg, initialInfo);
            return new UploadOutcome(r.info, System.currentTimeMillis() - start, pkg.length);
        } finally {
            transport.close();
            OtaBusy.setActive(false);
        }
    }

    private static OtaSession.Listener wrap(@Nullable final SimpleListener p) {
        if (p == null) return null;
        return new OtaSession.Listener() {
            @Override
            public void onPhase(String phase, String message) {
                p.onPhase(phase, message);
            }

            @Override
            public void onInfo(OtaInfo info) {
            }

            @Override
            public void onProgress(long sent, long total, long elapsedMs) {
                p.onProgress(sent, total, elapsedMs);
            }
        };
    }

    /** Package pre-flight summary (technical, English) for logs and fallback display. */
    public static String describePackage(byte[] pkg, @Nullable OtaInfo info) {
        try {
            OtaHeader h = OtaHeader.parse(pkg);
            StringBuilder sb = new StringBuilder();
            sb.append("Package version: v").append(h.fwVersion)
                    .append("  hw_id=").append(h.hwId)
                    .append("  compressed ").append(h.compSize).append(" B / raw ")
                    .append(h.rawSize).append(" B\n");
            sb.append("File size: ").append(pkg.length).append(" B (expected ")
                    .append(h.expectedPackageSize()).append(" B)\n");
            sb.append("Signed flag: ").append(h.isSignedFlag() ? "yes" : "no");
            sb.append("  header CRC32: ").append(String.format("%08X", h.hdrCrc32));
            int st = h.validateAgainst(info, pkg.length);
            if (st == OtaProtocol.STATUS_OK) {
                sb.append("\nPre-flight check passed, ready to update");
            } else {
                sb.append("\nPre-flight check failed: ").append(h.describeProblem(st));
            }
            return sb.toString();
        } catch (OtaException e) {
            return "Not a valid upgrade package: " + e.getMessage();
        }
    }

    /** Quick check helper: returns the parsed package header or null. */
    @Nullable
    public static OtaHeader parseHeader(byte[] pkg) {
        try {
            return OtaHeader.parse(pkg);
        } catch (OtaException e) {
            return null;
        }
    }
}
