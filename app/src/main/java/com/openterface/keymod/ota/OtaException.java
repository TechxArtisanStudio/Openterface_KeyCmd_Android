package com.openterface.keymod.ota;

/**
 * OTA failure. {@link #status} is a protocol status code, or one of the LOCAL_*
 * codes for transport/timeout/package failures detected locally.
 */
public class OtaException extends Exception {
    public static final int NO_STATUS = -1;
    public static final int LOCAL_TIMEOUT = -2;
    public static final int LOCAL_TRANSPORT = -3;
    public static final int LOCAL_CANCELLED = -4;
    public static final int LOCAL_PACKAGE = -5;
    /** BLE link is not paired/encrypted (pairing with PIN 666666 is required). */
    public static final int LOCAL_SECURITY = -6;

    public final int status;
    public final boolean packageFatal;

    public OtaException(int status, String message) {
        super(message);
        this.status = status;
        this.packageFatal = OtaProtocol.isPackageFatalStatus(status) || status == LOCAL_PACKAGE;
    }

    public OtaException(int status, String message, boolean packageFatal) {
        super(message);
        this.status = status;
        this.packageFatal = packageFatal;
    }

    public OtaException(int status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.packageFatal = OtaProtocol.isPackageFatalStatus(status) || status == LOCAL_PACKAGE;
    }

    public static OtaException forStatus(int status, String prefix) {
        String msg = OtaProtocol.statusMessage(status) + " [" + OtaProtocol.statusName(status) + "]";
        if (prefix != null && !prefix.isEmpty()) {
            msg = prefix + ": " + msg;
        }
        return new OtaException(status, msg);
    }

    public boolean isTimeout() {
        return status == LOCAL_TIMEOUT;
    }

    public boolean isCancelled() {
        return status == LOCAL_CANCELLED;
    }

    public boolean isTransport() {
        return status == LOCAL_TRANSPORT;
    }

    public boolean isSecurity() {
        return status == LOCAL_SECURITY;
    }
}
