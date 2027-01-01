package com.openterface.keymod.ota;

/**
 * Transport abstraction for the CH9329 OTA command family. Implementations:
 * {@link UsbOtaTransport} (CDC-ACM through ConnectionManager, ack per frame)
 * and {@link BleOtaTransport} (GATT through BluetoothService,
 * write-without-response DATA stream with an INFO fence).
 */
public interface OtaTransport {
    /** Reliable request/response: send one CH9329 frame, wait for its reply. */
    OtaReply transact(int cmd, byte[] payload, int timeoutMs) throws OtaException;

    /** True when DATA frames are sent without waiting for per-frame replies. */
    boolean supportsUnackedData();

    /**
     * Send one DATA frame without waiting for its reply. Must apply
     * back-pressure (e.g. wait for onCharacteristicWrite) before returning.
     */
    void sendDataFrame(byte[] payload, int timeoutMs) throws OtaException;

    /**
     * Called before a write-without-response DATA stream starts. Transports
     * that pipeline DATA frames take exclusive ownership of the write
     * characteristic here.
     */
    default void beginDataStream() throws OtaException {
    }

    /** Called after the DATA stream ends (success, error or shortfall). */
    default void endDataStream() {
    }

    /** Called once APPLY was accepted: the device is about to reset. */
    void onApplyAccepted();

    /** Whether the underlying link is currently open. */
    boolean isConnected();

    /**
     * Try to (re)open the link after the device reset. Returns true when the
     * link is ready for a transact(INFO) probe. Implementations must be cheap
     * to call repeatedly from a polling loop.
     */
    boolean reconnect(long timeoutMs) throws OtaException;

    /** Release all resources (idempotent). */
    void close();

    /** Short human-readable description for logs / UI. */
    String describe();
}
