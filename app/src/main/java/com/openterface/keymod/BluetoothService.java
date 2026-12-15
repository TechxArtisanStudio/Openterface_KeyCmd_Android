package com.openterface.keymod;

import android.annotation.SuppressLint;
import android.app.Service;
import android.bluetooth.BluetoothGattCharacteristic;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.openterface.keymod.hid.Ch9329InboundParser;

import com.openterface.keymod.PairingCodeManager;

import com.polidea.rxandroidble2.RxBleClient;
import com.polidea.rxandroidble2.RxBleConnection;
import com.polidea.rxandroidble2.RxBleDevice;
import com.polidea.rxandroidble2.exceptions.BleAlreadyConnectedException;
import com.polidea.rxandroidble2.exceptions.BleDisconnectedException;
import com.polidea.rxandroidble2.scan.ScanSettings;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.reactivex.Observable;
import io.reactivex.disposables.CompositeDisposable;
import io.reactivex.disposables.Disposable;

public class BluetoothService extends Service {
    private static final String TAG = "BluetoothService";
    private static final String LOG_PREFIX = "[Bluetooth] ";
    // The device exposes service 0xFFF0 with 0xFFF1 (notify) and 0xFFF2 (write); the service
    // UUID itself is only needed for advertisement filtering (OpenterfaceBleDeviceNames).
    private static final UUID WRITE_CHARACTERISTIC_UUID = UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb");
    private static final UUID NOTIFY_CHARACTERISTIC_UUID = UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb");
    private static final long RECONNECT_DELAY_MS = 5000; // Reconnect delay: 5 seconds
    private static final long RSSI_POLL_INTERVAL_MS = 2000;
    private static final long RENAME_SCAN_TIMEOUT_MS = 15000; // Timeout for fresh scan after rename

    private final IBinder binder = new BluetoothBinder();
    private RxBleClient rxBleClient;
    private RxBleConnection activeConnection;
    private final CompositeDisposable connectionDisposables = new CompositeDisposable();
    private final Set<String> connectingDevices = new HashSet<>();
    private RxBleDevice connectedDevice;
    private Disposable reconnectDisposable;
    private Disposable rssiPollDisposable;
    private final Set<ConnectionStateListener> connectionStateListeners = new CopyOnWriteArraySet<>();
    private volatile boolean reconnectSuppressed;
    private int alreadyConnectedRetryCount = 0;
    private static final int MAX_ALREADY_CONNECTED_RETRIES = 3;
    private static final long ALREADY_CONNECTED_RETRY_DELAY_MS = 1000;

    /**
     * When true, the next disconnect is expected (device rebooting after rename).
     * Suppress error notifications and do a fresh scan to discover the new device name.
     */
    private volatile boolean pendingRenameReconnect;
    @Nullable
    private String renameReconnectMac;
    @Nullable
    private Disposable renameScanDisposable;
    @Nullable
    private Ch9329InboundParser hostLockInboundParser;
    @Nullable
    private Disposable hostLockNotifyDisposable;

    // ── BLE-Eth tunnel callbacks (shared characteristic FFF1) ─────────
    public interface BleEthDataCallback {
        void onBleEthData(byte[] data);
    }
    private final Set<BleEthDataCallback> bleEthCallbacks = new CopyOnWriteArraySet<>();
    private Disposable bleEthNotifyDisposable;

    private static final int BLE_ETH_TARGET_MTU = 247;
    private static final int BLE_ETH_WRITE_TIMEOUT_MS = 5000;
    private static final int BLE_ETH_INTER_CHUNK_DELAY_MS = 10;
    // Firmware negotiates MTU=60 (ATT payload = 57 bytes).
    // Each BLE write must fit within ATT payload to avoid GATT timeout.
    // Chunks are sent with acknowledged writes (WRITE_TYPE_DEFAULT) for reliable
    // delivery; the firmware reassembles chunks into complete protocol frames.
    private static final int SAFE_BLE_STREAM_CHUNK = 57;
    private static final int BLE_ETH_FRAME_CMD_INDEX = 3;
    private static final int BLE_ETH_CMD_CONNECT = 0x10;
    private static final int BLE_ETH_CMD_DISCONNECT = 0x12;
    private static final int BLE_ETH_CMD_INFO = 0x1F;

    private final ExecutorService bleEthWriteExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "BleEth-WriteExecutor");
        thread.setDaemon(true);
        return thread;
    });
    @Nullable
    private BluetoothGattCharacteristic bleEthWriteCharacteristic;
    private volatile boolean pollWriteFailureLogged;

    /**
     * Dedicated serialized writer for HID reports (keyboard 0x02, mouse 0x05).
     *
     * <p>These arrive at up to ~30 reports/s from {@code MouseReportSender}; running each one
     * through its own {@code discoverServices()} round trip (the old implementation) floods the
     * GATT stack and drops the connection outright. One thread, one cached characteristic,
     * blocking writes — the latch wait doubles as natural backpressure.
     *
     * <p>An acknowledged BLE write costs one connection interval (tens of milliseconds), so the
     * link can only carry roughly 15–30 reports per second in total. Sharing one FIFO between
     * keyboard and mouse meant a burst of key repeats filled the queue and every mouse report
     * behind it was dropped — the cursor simply froze while a key was being held.
     *
     * <p>So motion gets its own single slot: a new report is <em>merged</em> into the pending
     * one (relative mouse reports are cumulative) instead of being dropped, and the writer always
     * drains that slot first. Keyboard reports keep a FIFO because order matters there.
     */
    private final Object hidWriteLock = new Object();
    @Nullable private byte[] hidPendingMotion;
    private final java.util.ArrayDeque<byte[]> hidKeyQueue = new java.util.ArrayDeque<>();
    private static final int HID_KEY_QUEUE_MAX = 24;

    /**
     * In-flight gate for the fire-and-forget motion path.
     *
     * <p>{@code writeCharacteristic().subscribe()} returns immediately and the actual GATT write is
     * queued inside the stack, one operation at a time. Without a gate the writer pushed a frame
     * every 5 ms into a queue the radio drains at one connection interval (15–30 ms), so the
     * backlog grew without bound and the cursor froze while it drained — the "stuck for a second,
     * then jumps to where I pointed" symptom.
     *
     * <p>Allowing a single outstanding motion frame turns the slot hand-off into real
     * back-pressure: the link sets the pace, newer frames keep merging into the pending slot, and
     * nothing queues up. A relative report only carries a delta, so dropping resolution under load
     * is safe — travel distance is preserved by the merge.
     */
    private final AtomicInteger hidMotionInFlight = new AtomicInteger();
    private static final int HID_MOTION_MAX_INFLIGHT = 1;
    /** If a write never calls back, release the gate so motion cannot wedge forever. */
    private static final long HID_MOTION_STALL_RESET_MS = 400L;
    private volatile long hidMotionInFlightSince;
    /** Diagnostic counters, dumped every 2 s while motion is flowing. */
    private long hidMotionIn;
    private long hidMotionSent;
    private long hidMotionFailed;
    private long hidMotionStallResets;
    private long hidStatWindowStart;
    @Nullable private Thread hidWriteThread;
    private long hidMotionCoalesced;
    private long hidKeyDropped;

    /** Register for BLE-Eth tunnel data notifications. */
    public void addBleEthCallback(BleEthDataCallback callback) {
        if (callback != null) {
            bleEthCallbacks.add(callback);
            Log.i(TAG, LOG_PREFIX + "BLE-Eth callback registered. Total callbacks: " + bleEthCallbacks.size());
            // Note: We do NOT create a separate notification subscription here.
            // The host lock notification (startHostLockBleNotifications) already subscribes
            // to FFF1 and dispatches to BLE-Eth callbacks. Creating a second subscription
            // would cause duplicate delivery and corrupt frame parsing for split frames.
            if (hostLockNotifyDisposable != null) {
                Log.v(TAG, LOG_PREFIX + "BLE-Eth callbacks will receive data via shared host lock subscription");
            } else {
                Log.w(TAG, LOG_PREFIX + "No active BLE notification subscription yet - callbacks will not receive data until connected");
            }
        }
    }

    /** Unregister a BLE-Eth data callback. */
    public void removeBleEthCallback(BleEthDataCallback callback) {
        if (callback != null) {
            bleEthCallbacks.remove(callback);
            Log.v(TAG, LOG_PREFIX + "BLE-Eth callback unregistered. Remaining callbacks: " + bleEthCallbacks.size());
        }
        if (bleEthCallbacks.isEmpty() && bleEthNotifyDisposable != null) {
            Log.i(TAG, LOG_PREFIX + "No more BLE-Eth callbacks, stopping notifications");
            stopBleEthNotifications();
        }
    }

    private void startBleEthNotifications(RxBleConnection connection) {
        if (bleEthNotifyDisposable != null) {
            Log.w(TAG, LOG_PREFIX + "BLE-Eth notifications already active, skipping setup");
            return;
        }

        Log.i(TAG, LOG_PREFIX + "Starting BLE-Eth notification subscription for characteristic " + NOTIFY_CHARACTERISTIC_UUID);

        bleEthNotifyDisposable = connection.setupNotification(NOTIFY_CHARACTERISTIC_UUID)
            .flatMap(notificationObservable -> {
                Log.v(TAG, LOG_PREFIX + "BLE-Eth notification setup successful, subscribing to observable");
                return notificationObservable;
            })
            .subscribe(
                bytes -> {
                    Log.v(TAG, LOG_PREFIX + "BLE-Eth notification received: " + bytes.length + " bytes: " + bytesToHex(bytes));
                    int callbackCount = bleEthCallbacks.size();
                    Log.v(TAG, LOG_PREFIX + "BLE-Eth dispatching " + bytes.length + " bytes to " + callbackCount + " callbacks");
                    for (BleEthDataCallback callback : bleEthCallbacks) {
                        try {
                            callback.onBleEthData(bytes);
                        } catch (Exception e) {
                            Log.e(TAG, LOG_PREFIX + "BLE-Eth callback threw exception: " + e.getMessage(), e);
                        }
                    }
                },
                error -> {
                    Log.e(TAG, LOG_PREFIX + "BLE-Eth notification error: " + error.getClass().getSimpleName() + " - " + error.getMessage(), error);
                    bleEthNotifyDisposable = null;
                },
                () -> {
                    Log.w(TAG, LOG_PREFIX + "BLE-Eth notifications completed (unexpected)");
                    bleEthNotifyDisposable = null;
                }
            );

        connectionDisposables.add(bleEthNotifyDisposable);
        Log.i(TAG, LOG_PREFIX + "BLE-Eth notification subscription added to connectionDisposables");
    }

    private void stopBleEthNotifications() {
        if (bleEthNotifyDisposable != null) {
            Log.v(TAG, LOG_PREFIX + "Stopping BLE-Eth notifications");
            bleEthNotifyDisposable.dispose();
            connectionDisposables.remove(bleEthNotifyDisposable);
            bleEthNotifyDisposable = null;
            Log.i(TAG, LOG_PREFIX + "BLE-Eth notifications stopped");
        } else {
            Log.v(TAG, LOG_PREFIX + "stopBleEthNotifications called but no active subscription");
        }
    }

    /** Write raw data to the BLE characteristic. Control frames use acknowledged writes. */
    public void writeBleEthData(byte[] data) {
        if (activeConnection == null) {
            Log.w(TAG, LOG_PREFIX + "Cannot write BLE-Eth data: no active connection");
            return;
        }
        Log.v(TAG, LOG_PREFIX + "BLE-Eth TX " + data.length + " bytes: " + bytesToHex(data));

        byte[] frame = Arrays.copyOf(data, data.length);
        bleEthWriteExecutor.execute(() -> writeBleEthInternal(frame));
    }

    private void writeBleEthInternal(byte[] data) {
        RxBleConnection connection = activeConnection;
        if (connection == null) {
            Log.w(TAG, LOG_PREFIX + "Skipping BLE-Eth write after disconnect");
            return;
        }

        BluetoothGattCharacteristic characteristic = getBleEthWriteCharacteristic(connection);
        if (characteristic == null) {
            return;
        }

        boolean useAcknowledgedWrite = isControlFrame(data);

        if (data.length <= SAFE_BLE_STREAM_CHUNK) {
            writeBleEthChunk(connection, characteristic, data, useAcknowledgedWrite);
            return;
        }

        writeBleEthFragmented(connection, characteristic, data);
    }

    private void writeBleEthFragmented(RxBleConnection connection,
                                       BluetoothGattCharacteristic characteristic,
                                       byte[] data) {
        try {
            int offset = 0;
            while (offset < data.length) {
                int chunkLen = Math.min(SAFE_BLE_STREAM_CHUNK, data.length - offset);
                byte[] chunk = new byte[chunkLen];
                System.arraycopy(data, offset, chunk, 0, chunkLen);
                offset += chunkLen;
                boolean lastChunk = offset >= data.length;
                Log.v(TAG, LOG_PREFIX + "BLE-Eth TX chunk: " + chunk.length + " bytes"
                        + (lastChunk ? " (last)" : ""));

                if (!writeBleEthChunk(connection, characteristic, chunk, false)) {
                    return;
                }

                if (!lastChunk) {
                    Thread.sleep(BLE_ETH_INTER_CHUNK_DELAY_MS);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.w(TAG, LOG_PREFIX + "BLE-Eth fragmented write interrupted");
        }
    }

    @Nullable
    private BluetoothGattCharacteristic getBleEthWriteCharacteristic(RxBleConnection connection) {
        if (bleEthWriteCharacteristic != null) {
            return bleEthWriteCharacteristic;
        }

        CountDownLatch characteristicLatch = new CountDownLatch(1);
        final BluetoothGattCharacteristic[] characteristicHolder = new BluetoothGattCharacteristic[1];

        connection.discoverServices()
                .flatMap(services -> services.getCharacteristic(WRITE_CHARACTERISTIC_UUID))
                .subscribe(
                        characteristic -> {
                            bleEthWriteCharacteristic = characteristic;
                            characteristicHolder[0] = characteristic;
                            characteristicLatch.countDown();
                        },
                        throwable -> {
                            Log.e(TAG, LOG_PREFIX + "BLE-Eth get char error: " + throwable);
                            characteristicLatch.countDown();
                        }
                );

        try {
            if (!characteristicLatch.await(BLE_ETH_WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                Log.e(TAG, LOG_PREFIX + "BLE-Eth get characteristic timed out");
                return null;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.w(TAG, LOG_PREFIX + "BLE-Eth get characteristic interrupted");
            return null;
        }

        if (characteristicHolder[0] == null) {
            Log.e(TAG, LOG_PREFIX + "BLE-Eth write characteristic unavailable");
        }
        return characteristicHolder[0];
    }

    private boolean writeBleEthChunk(RxBleConnection connection,
                                     BluetoothGattCharacteristic characteristic,
                                     byte[] data,
                                     boolean acknowledgedWrite) {
        // Always use acknowledged writes (WRITE_TYPE_DEFAULT) to ensure reliable
        // delivery to the firmware. The iOS version uses acknowledged writes for
        // all BLE-Eth data, which is why it works reliably. WRITE_TYPE_NO_RESPONSE
        // can silently drop packets if the firmware's BLE reception is busy.
        characteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);

        CountDownLatch writeLatch = new CountDownLatch(1);
        final boolean[] writeSucceeded = new boolean[1];

        connection.writeCharacteristic(characteristic, data)
                .subscribe(
                        writtenBytes -> {
                            writeSucceeded[0] = true;
                            writeLatch.countDown();
                        },
                        throwable -> {
                            Log.e(TAG, LOG_PREFIX + "BLE-Eth write error: " + throwable);
                            writeLatch.countDown();
                        }
                );

        try {
            if (!writeLatch.await(BLE_ETH_WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                Log.e(TAG, LOG_PREFIX + "BLE-Eth write timed out");
                return false;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.w(TAG, LOG_PREFIX + "BLE-Eth write interrupted");
            return false;
        }

        return writeSucceeded[0];
    }

    private boolean isControlFrame(byte[] data) {
        if (data == null || data.length <= BLE_ETH_FRAME_CMD_INDEX) {
            return false;
        }
        int cmd = data[BLE_ETH_FRAME_CMD_INDEX] & 0xFF;
        return cmd == BLE_ETH_CMD_CONNECT
                || cmd == BLE_ETH_CMD_DISCONNECT
                || cmd == BLE_ETH_CMD_INFO;
    }

    public interface ConnectionStateListener {
        void onBluetoothConnecting(RxBleDevice device);
        void onBluetoothConnected(RxBleDevice device);
        void onBluetoothDisconnected(RxBleDevice device);
        void onBluetoothError(RxBleDevice device, String error);
        void onBluetoothRssiChanged(RxBleDevice device, int rssi);
    }

    public class BluetoothBinder extends Binder {
        public BluetoothService getService() {
            return BluetoothService.this;
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    public void setRxBleClient(RxBleClient client) {
        this.rxBleClient = client;
    }

    /**
     * When true, {@link #scheduleReconnect} is a no-op (used during BluetoothAutoConnectManager
     * multi-device attempts to avoid racing with its retry loop).
     */
    public void setReconnectSuppressed(boolean suppressed) {
        this.reconnectSuppressed = suppressed;
    }

    /** Shared with USB serial; inbound notify bytes are parsed for host keyboard LED state. */
    public void setHostLockInboundParser(@Nullable Ch9329InboundParser parser) {
        hostLockInboundParser = parser;
        RxBleConnection connection = activeConnection;
        if (parser != null && connection != null) {
            startHostLockBleNotifications(connection);
        }
    }

    /**
     * Set a listener for USB mode status responses (CMD 0xB0) on the BLE inbound parser.
     * If the parser already exists and a connection is active, the listener is attached immediately.
     */
    public void setUsbModeResponseListener(@Nullable Ch9329InboundParser.UsbModeResponseListener listener) {
        Ch9329InboundParser parser = hostLockInboundParser;
        if (parser != null) {
            parser.setUsbModeResponseListener(listener);
        }
    }

    /** Register a BLE name response listener. Safe to call from multiple Fragments. */
    public void addBleNameResponseListener(Ch9329InboundParser.BleNameResponseListener listener) {
        Ch9329InboundParser parser = hostLockInboundParser;
        if (parser != null) {
            parser.addBleNameResponseListener(listener);
        }
    }

    /** Unregister a BLE name response listener. */
    public void removeBleNameResponseListener(Ch9329InboundParser.BleNameResponseListener listener) {
        Ch9329InboundParser parser = hostLockInboundParser;
        if (parser != null) {
            parser.removeBleNameResponseListener(listener);
        }
    }

    /** Register an ECM IP response listener. Safe to call from multiple Fragments. */
    public void addEcmIpResponseListener(Ch9329InboundParser.EcmIpResponseListener listener) {
        Ch9329InboundParser parser = hostLockInboundParser;
        if (parser != null) {
            parser.addEcmIpResponseListener(listener);
        }
    }

    /** Unregister an ECM IP response listener. */
    public void removeEcmIpResponseListener(Ch9329InboundParser.EcmIpResponseListener listener) {
        Ch9329InboundParser parser = hostLockInboundParser;
        if (parser != null) {
            parser.removeEcmIpResponseListener(listener);
        }
    }

    /** Register a BLE security / pairing response listener. Safe to call from multiple Fragments. */
    public void addPairingResponseListener(Ch9329InboundParser.PairingResponseListener listener) {
        Ch9329InboundParser parser = hostLockInboundParser;
        if (parser != null) {
            parser.addPairingResponseListener(listener);
        }
    }

    /** Unregister a BLE security / pairing response listener. */
    public void removePairingResponseListener(Ch9329InboundParser.PairingResponseListener listener) {
        Ch9329InboundParser parser = hostLockInboundParser;
        if (parser != null) {
            parser.removePairingResponseListener(listener);
        }
    }

    private void startHostLockBleNotifications(@NonNull RxBleConnection connection) {
        stopHostLockBleNotifications();
        // Always set up the shared notification subscription on BLE connect.
        // It dispatches to BOTH the host lock parser AND BLE-Eth callbacks.
        // Without this, BLE-Eth won't receive any responses from the firmware.
        hostLockNotifyDisposable =
                connection.setupNotification(NOTIFY_CHARACTERISTIC_UUID)
                        .flatMap(obs -> obs)
                        .subscribe(
                                bytes -> {
                                    if (bytes == null || bytes.length == 0) return;
                                    Log.v(TAG, LOG_PREFIX + "BLE RX " + bytes.length + " bytes: " + bytesToHex(bytes));
                                    // 1) Dispatch to host lock inbound parser (existing use)
                                    if (hostLockInboundParser != null) {
                                        hostLockInboundParser.append(bytes, bytes.length);
                                    }
                                    // 2) Dispatch ALL notifications to BLE-Eth callbacks.
                                    //    The BLE-Eth frame parser (BleEthTransport) accumulates
                                    //    partial bytes and only emits frames when a complete
                                    //    57 AB header + payload + checksum is received.
                                    //    Filtering here would drop continuation bytes and break
                                    //    multi-notification frames.
                                    if (!bleEthCallbacks.isEmpty()) {
                                        Log.v(TAG, LOG_PREFIX + "BLE-Eth dispatching " + bytes.length + " bytes to " + bleEthCallbacks.size() + " callbacks");
                                        for (BleEthDataCallback cb : bleEthCallbacks) {
                                            cb.onBleEthData(bytes);
                                        }
                                    }
                                },
                                throwable ->
                                        Log.w(
                                                TAG,
                                                LOG_PREFIX
                                                        + "Shared notify subscription error: "
                                                        + throwable));
        if (hostLockNotifyDisposable != null) {
            connectionDisposables.add(hostLockNotifyDisposable);
        }
    }

    private void stopHostLockBleNotifications() {
        if (hostLockNotifyDisposable != null && !hostLockNotifyDisposable.isDisposed()) {
            hostLockNotifyDisposable.dispose();
            connectionDisposables.remove(hostLockNotifyDisposable);
        }
        hostLockNotifyDisposable = null;
    }

    public void addConnectionStateListener(ConnectionStateListener listener) {
        if (listener != null) {
            connectionStateListeners.add(listener);
        }
    }

    public void removeConnectionStateListener(ConnectionStateListener listener) {
        if (listener != null) {
            connectionStateListeners.remove(listener);
        }
    }

    private void notifyBluetoothConnecting(RxBleDevice device) {
        for (ConnectionStateListener listener : connectionStateListeners) {
            listener.onBluetoothConnecting(device);
        }
    }

    private void notifyBluetoothConnected(RxBleDevice device) {
        for (ConnectionStateListener listener : connectionStateListeners) {
            listener.onBluetoothConnected(device);
        }
    }

    private void notifyBluetoothDisconnected(RxBleDevice device) {
        for (ConnectionStateListener listener : connectionStateListeners) {
            listener.onBluetoothDisconnected(device);
        }
    }

    private void notifyBluetoothError(RxBleDevice device, String error) {
        for (ConnectionStateListener listener : connectionStateListeners) {
            listener.onBluetoothError(device, error);
        }
    }

    private void notifyBluetoothRssiChanged(RxBleDevice device, int rssi) {
        for (ConnectionStateListener listener : connectionStateListeners) {
            listener.onBluetoothRssiChanged(device, rssi);
        }
    }

    private void startRssiPolling() {
        stopRssiPolling();
        rssiPollDisposable =
                Observable.interval(0, RSSI_POLL_INTERVAL_MS, TimeUnit.MILLISECONDS)
                        .subscribe(
                                tick -> {
                                    RxBleConnection connection = activeConnection;
                                    RxBleDevice device = connectedDevice;
                                    if (connection == null || device == null) {
                                        return;
                                    }
                                    connection.readRssi()
                                            .subscribe(
                                                    rssi -> notifyBluetoothRssiChanged(device, rssi),
                                                    throwable ->
                                                            Log.w(
                                                                    TAG,
                                                                    LOG_PREFIX
                                                                            + "RSSI read failed: "
                                                                            + throwable));
                                },
                                throwable ->
                                        Log.w(
                                                TAG,
                                                LOG_PREFIX + "RSSI polling stopped: " + throwable));
        connectionDisposables.add(rssiPollDisposable);
    }

    private void stopRssiPolling() {
        if (rssiPollDisposable != null && !rssiPollDisposable.isDisposed()) {
            rssiPollDisposable.dispose();
            connectionDisposables.remove(rssiPollDisposable);
        }
        rssiPollDisposable = null;
    }

    public void connectToDevice(RxBleDevice device) {
        if (rxBleClient == null) {
            Log.e(TAG, LOG_PREFIX + "RxBleClient is not initialized");
            return;
        }

        String deviceAddress = device.getMacAddress();

        // Check if already connected to this device
        if (isConnected() && connectedDevice != null &&
                connectedDevice.getMacAddress().equals(deviceAddress)) {
            Log.v(TAG, LOG_PREFIX + "Already connected to device: " + sanitizeDeviceName(device.getName()) + " (" + deviceAddress + ")");
            return;
        }

        // Tear down the previous connection before starting a new one.
        // Without this, the old GATT connection lingers in connectionDisposables
        // alongside the new one.  Android's BLE stack typically allows only one
        // active GATT connection, so the old one causes BleDisconnectedException
        // on the new attempt.
        if (connectedDevice != null
                && !connectedDevice.getMacAddress().equals(deviceAddress)) {
            Log.v(TAG, LOG_PREFIX + "Switching device from "
                    + sanitizeDeviceName(connectedDevice.getName())
                    + " (" + connectedDevice.getMacAddress() + ") to "
                    + sanitizeDeviceName(device.getName())
                    + " (" + deviceAddress + ")");
            teardownCurrentConnection();
        }

        synchronized (connectingDevices) {
            if (connectingDevices.contains(deviceAddress)) {
                Log.v(TAG, LOG_PREFIX + "Already connecting to device: " + sanitizeDeviceName(device.getName()) + " (" + deviceAddress + ")");
                return;
            }
            connectingDevices.add(deviceAddress);
        }

        stopReconnect(); // Clear previous reconnect attempts
        connectedDevice = device;
        notifyBluetoothConnecting(device);

        Disposable connectionDisposable = device.establishConnection(false)
                .doOnDispose(() -> {
                    synchronized (connectingDevices) {
                        connectingDevices.remove(deviceAddress);
                    }
                    Log.v(TAG, LOG_PREFIX + "Connection disposed for device: " + sanitizeDeviceName(device.getName()));
                })
                .subscribe(
                        connection -> {
                            synchronized (connectingDevices) {
                                connectingDevices.remove(deviceAddress);
                            }
                            // Guard: if the user switched to another device while
                            // this connection was being established, ignore the result.
                            if (connectedDevice == null
                                    || !connectedDevice.getMacAddress().equals(deviceAddress)) {
                                Log.v(TAG, LOG_PREFIX + "Stale connection callback for "
                                        + deviceAddress + ", current device is "
                                        + (connectedDevice != null ? connectedDevice.getMacAddress() : "null"));
                                return;
                            }
                            activeConnection = connection;
                            bleEthWriteCharacteristic = null;
                            alreadyConnectedRetryCount = 0;
                            Log.v(TAG, LOG_PREFIX + "Connected to " + sanitizeDeviceName(device.getName()) + " (" + deviceAddress + ")");
                            notifyBluetoothConnected(device);
                            startRssiPolling();
                            // Ask for the shortest usable connection interval. The link carries at
                            // most one HID write per interval, so this is the single biggest lever
                            // on pointer latency: HIGH typically buys 11.25–15 ms instead of the
                            // 30–50 ms a peripheral picks by default. The peer may refuse, which
                            // is harmless -- the connection simply keeps its current parameters.
                            connection.requestConnectionPriority(
                                            android.bluetooth.BluetoothGatt.CONNECTION_PRIORITY_HIGH,
                                            30L,
                                            TimeUnit.SECONDS)
                                    .subscribe(
                                            () -> Log.i(TAG, LOG_PREFIX
                                                    + "BLE connection priority -> HIGH (requested)"),
                                            throwable -> Log.w(TAG, LOG_PREFIX
                                                    + "BLE priority request failed, keeping default: "
                                                    + throwable)
                                    );
                            connection.requestMtu(BLE_ETH_TARGET_MTU)
                                    .subscribe(
                                            mtu -> {
                                                Log.i(TAG, LOG_PREFIX + "BLE MTU negotiated: " + mtu);
                                                startHostLockBleNotifications(connection);
                                            },
                                            throwable -> {
                                                Log.w(TAG, LOG_PREFIX + "BLE MTU request failed, continuing: " + throwable);
                                                startHostLockBleNotifications(connection);
                                            }
                                    );
                        },
                        throwable -> {
                            synchronized (connectingDevices) {
                                connectingDevices.remove(deviceAddress);
                            }
                            // Guard: if the user switched to another device, do not
                            // update state or schedule reconnect for the old device.
                            if (connectedDevice != null
                                    && !connectedDevice.getMacAddress().equals(deviceAddress)) {
                                Log.v(TAG, LOG_PREFIX + "Stale error callback for "
                                        + deviceAddress + ", current device is "
                                        + connectedDevice.getMacAddress() + " - ignoring");
                                return;
                            }
                            Log.e(TAG, LOG_PREFIX + "Connection error for device " + sanitizeDeviceName(device.getName()) + " (" + deviceAddress + "): " + throwable.toString());
                            activeConnection = null;
                            bleEthWriteCharacteristic = null;
                            stopHostLockBleNotifications();
                            // If we're expecting a rename disconnect, suppress error notification
                            // and do a fresh scan to discover the new device name
                            boolean isRenameDisconnect = pendingRenameReconnect
                                    && renameReconnectMac != null
                                    && renameReconnectMac.equalsIgnoreCase(deviceAddress);
                            if (!isRenameDisconnect) {
                                // Check if we're in the handover window (invite was issued recently)
                                String mac = device.getMacAddress();
                                PairingCodeManager.IssuedInvite invite =
                                        PairingCodeManager.getIssuedInvite(mac);
                                String errorMessage;
                                if (invite != null) {
                                    // Firmware rejects reconnects during the ~30s handover window
                                    errorMessage = getString(R.string.pairing_invite_handover_reconnect_blocked);
                                    Log.i(TAG, LOG_PREFIX + "Connection failed during handover window, "
                                            + "firmware will reject reconnect for ~30s");
                                } else {
                                    errorMessage = throwable.toString();
                                }
                                notifyBluetoothError(device, errorMessage);
                                notifyBluetoothDisconnected(device);
                            } else {
                                Log.i(TAG, LOG_PREFIX + "Rename disconnect detected, will fresh-scan for new name");
                            }
                            stopRssiPolling();
                            // BleAlreadyConnectedException: the previous GATT connection on this
                            // device hasn't fully released at the OS level yet.  Retry after a
                            // short delay to give Android's BLE stack time to clean up.
                            if (throwable instanceof BleAlreadyConnectedException) {
                                if (alreadyConnectedRetryCount < MAX_ALREADY_CONNECTED_RETRIES) {
                                    alreadyConnectedRetryCount++;
                                    Log.w(TAG, LOG_PREFIX + "Device already connected at GATT level, "
                                            + "retry " + alreadyConnectedRetryCount
                                            + "/" + MAX_ALREADY_CONNECTED_RETRIES
                                            + " after " + ALREADY_CONNECTED_RETRY_DELAY_MS + "ms");
                                    Observable.timer(ALREADY_CONNECTED_RETRY_DELAY_MS,
                                            TimeUnit.MILLISECONDS)
                                            .subscribe(
                                                    ignored -> {
                                                        if (connectedDevice != null
                                                                && connectedDevice.getMacAddress()
                                                                        .equals(deviceAddress)) {
                                                            connectToDevice(device);
                                                        }
                                                    },
                                                    err -> Log.e(TAG, LOG_PREFIX
                                                            + "Already-connected retry error: "
                                                            + err));
                                    return;
                                }
                                Log.e(TAG, LOG_PREFIX
                                        + "BleAlreadyConnectedException persisted after "
                                        + MAX_ALREADY_CONNECTED_RETRIES + " retries");
                                alreadyConnectedRetryCount = 0;
                            }
                            // Check if the error is a BleDisconnectedException with status 255
                            if (throwable instanceof BleDisconnectedException) {
                                String errorMessage = throwable.toString();
                                // Parse status from message (e.g., "with status 255")
                                Pattern pattern = Pattern.compile("with status (\\d+)");
                                Matcher matcher = pattern.matcher(errorMessage);
                                if (matcher.find()) {
                                    int status = Integer.parseInt(matcher.group(1));
                                    if (status == 255) {
                                        Log.w(TAG, LOG_PREFIX + "Skipping reconnect due to GATT_OUT_OF_RANGE error (status 255)");
                                        return;
                                    }
                                }
                            }
                            if (!reconnectSuppressed) {
                                if (isRenameDisconnect) {
                                    // Use fresh scan to discover the new device name
                                    scheduleRenameReconnect(deviceAddress);
                                } else {
                                    scheduleReconnect(device);
                                }
                            }
                        }
                );
        connectionDisposables.add(connectionDisposable);
    }

    private void scheduleReconnect(RxBleDevice device) {
        if (reconnectSuppressed) {
            return;
        }
        stopReconnect();
        // A pairing reset leaves the device with an empty table. Reconnecting right away re-pairs
        // with this phone's still stored bond and writes a fresh record back before the empty
        // table can even be read, so the pause is added to the normal delay.
        long pauseMs = PairingCodeManager.reconnectPauseRemainingMs();
        if (pauseMs > 0L) {
            Log.i(TAG, LOG_PREFIX + "Reconnect deferred " + pauseMs + " ms: pairing reset");
        }
        reconnectDisposable = Observable.timer(RECONNECT_DELAY_MS + pauseMs, TimeUnit.MILLISECONDS)
                .subscribe(
                        aLong -> {
                            if (connectedDevice != null && connectedDevice.getMacAddress().equals(device.getMacAddress())) {
                                Log.v(TAG, LOG_PREFIX + "Attempting to reconnect to " + sanitizeDeviceName(device.getName()));
                                connectToDevice(device);
                            }
                        },
                        throwable -> Log.e(TAG, LOG_PREFIX + "Reconnect scheduling error: " + throwable.toString())
                );
        connectionDisposables.add(reconnectDisposable);
    }

    private void stopReconnect() {
        if (reconnectDisposable != null && !reconnectDisposable.isDisposed()) {
            reconnectDisposable.dispose();
            connectionDisposables.remove(reconnectDisposable);
        }
    }

    /**
     * Prepare for a rename disconnect: suppress error notifications and plan a fresh scan
     * to discover the new device name after the device reboots.
     *
     * @param mac The MAC address of the device being renamed
     */
    public void prepareForRenameReconnect(@NonNull String mac) {
        Log.i(TAG, LOG_PREFIX + "Preparing for rename reconnect, mac=" + mac);
        pendingRenameReconnect = true;
        renameReconnectMac = mac;
    }

    /**
     * Schedule a fresh scan to discover the device with its new name after a rename.
     * This avoids using the cached RxBleDevice object which has the old name.
     *
     * @param mac The MAC address to scan for
     */
    @SuppressLint("CheckResult")
    private void scheduleRenameReconnect(@NonNull String mac) {
        stopReconnect();
        stopRenameScan();

        // Wait for device to reboot before scanning
        reconnectDisposable = Observable.timer(RECONNECT_DELAY_MS, TimeUnit.MILLISECONDS)
                .subscribe(
                        aLong -> startRenameScan(mac),
                        throwable -> {
                            Log.e(TAG, LOG_PREFIX + "Rename reconnect scheduling error: " + throwable.toString());
                            clearRenameReconnectState();
                        }
                );
        connectionDisposables.add(reconnectDisposable);
    }

    /**
     * Start a BLE scan to find the device by MAC address and discover its new name.
     * Once found, connect using the fresh RxBleDevice object.
     */
    @SuppressLint("MissingPermission")
    private void startRenameScan(@NonNull String mac) {
        Log.i(TAG, LOG_PREFIX + "Starting fresh scan for renamed device: " + mac);

        ScanSettings scanSettings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build();

        renameScanDisposable = rxBleClient.scanBleDevices(scanSettings)
                .timeout(RENAME_SCAN_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .subscribe(
                        scanResult -> {
                            RxBleDevice freshDevice = scanResult.getBleDevice();
                            if (freshDevice.getMacAddress().equalsIgnoreCase(mac)) {
                                // Found the device with new name!
                                String newName = freshDevice.getName();
                                Log.i(TAG, LOG_PREFIX + "Found renamed device! MAC=" + mac
                                        + " new name=" + sanitizeDeviceName(newName));
                                stopRenameScan();
                                clearRenameReconnectState();
                                // Update connectedDevice reference to the fresh device
                                connectedDevice = freshDevice;
                                connectToDevice(freshDevice);
                            }
                        },
                        throwable -> {
                            Log.w(TAG, LOG_PREFIX + "Rename scan ended without finding device, "
                                    + "falling back to cached device. Error: " + throwable.toString());
                            clearRenameReconnectState();
                            // Fall back to cached device if scan times out
                            if (connectedDevice != null && connectedDevice.getMacAddress().equalsIgnoreCase(mac)) {
                                connectToDevice(connectedDevice);
                            }
                        }
                );
        connectionDisposables.add(renameScanDisposable);
    }

    private void stopRenameScan() {
        if (renameScanDisposable != null && !renameScanDisposable.isDisposed()) {
            renameScanDisposable.dispose();
            connectionDisposables.remove(renameScanDisposable);
            renameScanDisposable = null;
        }
    }

    private void clearRenameReconnectState() {
        pendingRenameReconnect = false;
        renameReconnectMac = null;
    }

    /**
     * Queue a CH9329 report (keyboard / mouse / consumer control) for the BLE link.
     *
     * <p>Writes are serialized on a dedicated writer thread and reuse the cached write
     * characteristic. The previous implementation ran a fresh {@code discoverServices()} per
     * report, which at mouse rates (~30 reports/s) saturated the GATT stack and ended up
     * dropping the whole connection — taking the on-screen keyboard down with it.
     */
    @SuppressLint("CheckResult")
    public void sendData(byte[] keyBoardData) {
        if (keyBoardData == null || keyBoardData.length == 0) {
            return;
        }
        if (activeConnection == null) {
            Log.w(TAG, LOG_PREFIX + "Cannot send data: No active connection, packet=" + bytesToHex(keyBoardData));
            if (connectedDevice != null) {
                Log.v(TAG, LOG_PREFIX + "Attempting to reconnect before sending data");
                connectToDevice(connectedDevice);
            }
            return;
        }

        final byte[] packet = Arrays.copyOf(keyBoardData, keyBoardData.length);
        ensureHidWriterStarted();
        synchronized (hidWriteLock) {
            if (isRelativeMouseReport(packet)) {
                hidMotionIn++;
                // Motion is cumulative: merge into the pending frame instead of queueing, so a
                // slow link costs resolution but never loses travel distance.
                if (hidPendingMotion == null) {
                    hidPendingMotion = packet;
                } else if (hidPendingMotion[6] == packet[6]) {
                    hidPendingMotion = mergeMotion(hidPendingMotion, packet);
                    hidMotionCoalesced++;
                } else {
                    // Button state changed (click / release): the older frame must reach the
                    // target on its own or the click would be swallowed by the merge.
                    enqueueKeyLocked(hidPendingMotion);
                    hidPendingMotion = packet;
                }
            } else {
                enqueueKeyLocked(packet);
            }
            hidWriteLock.notifyAll();
        }
        maybeLogHidStats();
    }

    /** FIFO with bounded depth: on overflow the oldest report goes, so input stays current. */
    private void enqueueKeyLocked(byte[] packet) {
        if (hidKeyQueue.size() >= HID_KEY_QUEUE_MAX) {
            byte[] dropped = hidKeyQueue.poll();
            if (hidKeyDropped++ % 50 == 0) {
                Log.w(TAG, LOG_PREFIX + "HID queue full, dropped oldest=" + bytesToHex(dropped)
                        + " total=" + hidKeyDropped);
            }
        }
        hidKeyQueue.add(packet);
    }

    private void stopHidWriter() {
        synchronized (hidWriteLock) {
            Thread thread = hidWriteThread;
            hidWriteThread = null;
            hidPendingMotion = null;
            hidKeyQueue.clear();
            if (thread != null) {
                thread.interrupt();
            }
        }
    }

    private void ensureHidWriterStarted() {
        synchronized (hidWriteLock) {
            if (hidWriteThread != null) {
                return;
            }
            Thread thread = new Thread(this::hidWriteLoop, "BleHid-Writer");
            thread.setDaemon(true);
            hidWriteThread = thread;
            thread.start();
        }
    }

    private void hidWriteLoop() {
        while (true) {
            byte[] packet;
            boolean motion;
            synchronized (hidWriteLock) {
                while (true) {
                    boolean gateOpen = motionGateOpen();
                    if (gateOpen) {
                        if (hidPendingMotion != null) {
                            packet = hidPendingMotion;
                            hidPendingMotion = null;
                            motion = true;
                            break;
                        }
                        if (!hidKeyQueue.isEmpty()) {
                            // Nothing is on the wire right now, so it is safe to touch the shared
                            // characteristic's write type: keys go first, motion would only be
                            // delayed by one frame.
                            packet = hidKeyQueue.poll();
                            motion = false;
                            break;
                        }
                    }
                    try {
                        // The gate being shut means a motion write is queued but not executed yet.
                        // Writing a key at this moment would rewrite the shared characteristic's
                        // write type before that queued write runs, silently degrading the motion
                        // frame to an acknowledged write -- one extra connection interval per
                        // frame, which is exactly the "keyboard in use => pointer feels laggy"
                        // symptom. So wait for the gate instead of scribbling on the shared
                        // characteristic. The bounded wait doubles as the stall watchdog tick.
                        hidWriteLock.wait(gateOpen ? 0L : HID_MOTION_STALL_RESET_MS / 8);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }
            if (packet == null || activeConnection == null) {
                continue;
            }
            if (motion) {
                hidMotionSent++;
                // No sleep needed: the in-flight gate below already paces motion to the radio.
                writeHidReportFast(packet);
            } else {
                writeHidReport(packet);
            }
        }
    }

    /**
     * @return true when a new motion frame may be handed to the stack, i.e. the previous one has
     *         been settled (or has been hanging long enough to be written off).
     */
    private boolean motionGateOpen() {
        if (hidMotionInFlight.get() < HID_MOTION_MAX_INFLIGHT) {
            return true;
        }
        if (SystemClock.uptimeMillis() - hidMotionInFlightSince >= HID_MOTION_STALL_RESET_MS) {
            // The write never called back. Release the gate: a relative report is a delta, so the
            // lost frame costs resolution, never travel distance.
            hidMotionInFlight.set(0);
            hidMotionStallResets++;
            Log.w(TAG, LOG_PREFIX + "Motion write stalled >" + HID_MOTION_STALL_RESET_MS
                    + "ms without callback, gate released. resets=" + hidMotionStallResets);
            return true;
        }
        return false;
    }

    /** Blocking single-report write; runs on the HID writer thread. */
    private void writeHidReport(byte[] packet) {
        RxBleConnection connection = activeConnection;
        if (connection == null) {
            Log.w(TAG, LOG_PREFIX + "Skipping HID write after disconnect");
            return;
        }
        BluetoothGattCharacteristic characteristic = getBleEthWriteCharacteristic(connection);
        if (characteristic == null) {
            Log.e(TAG, LOG_PREFIX + "HID write characteristic unavailable");
            return;
        }
        if (!writeBleEthChunk(connection, characteristic, packet, true)) {
            Log.e(TAG, LOG_PREFIX + "BLE HID write failed packet=" + bytesToHex(packet));
        }
    }

    /**
     * Fire-and-forget motion write (write-without-response).
     *
     * <p>Acknowledged writes pin throughput to one report per connection interval, which is why
     * the pointer used to crawl. Motion is self-correcting — a lost frame is covered by the next
     * one — so it can safely skip the acknowledgement. Key reports stay acknowledged.
     */
    @SuppressLint("CheckResult")
    private void writeHidReportFast(byte[] packet) {
        RxBleConnection connection = activeConnection;
        if (connection == null) {
            return;
        }
        BluetoothGattCharacteristic characteristic = getBleEthWriteCharacteristic(connection);
        if (characteristic == null) {
            Log.e(TAG, LOG_PREFIX + "HID write characteristic unavailable");
            return;
        }
        int properties = characteristic.getProperties();
        if ((properties & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) == 0) {
            // No write-without-response support: use the acknowledged path, whose latch wait is
            // back-pressure of its own.
            writeHidReport(packet);
            return;
        }
        // Declare the frame in flight before subscribing — a synchronous callback would otherwise
        // observe the gate as open and let a second frame slip in.
        hidMotionInFlight.set(1);
        hidMotionInFlightSince = SystemClock.uptimeMillis();
        final AtomicBoolean settled = new AtomicBoolean(false);
        characteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
        connection.writeCharacteristic(characteristic, packet)
                .subscribe(
                        writtenBytes -> releaseMotionGate(settled),
                        throwable -> {
                            hidMotionFailed++;
                            Log.e(TAG, LOG_PREFIX + "Fast HID write error: " + throwable);
                            releaseMotionGate(settled);
                        }
                );
    }

    /** Opens the motion gate exactly once per write, then wakes the writer. */
    private void releaseMotionGate(AtomicBoolean settled) {
        if (!settled.compareAndSet(false, true)) {
            return;
        }
        hidMotionInFlight.set(0);
        synchronized (hidWriteLock) {
            hidWriteLock.notifyAll();
        }
    }

    /**
     * Every 2 s, dump how many motion frames were produced versus actually written.
     *
     * <p>This is the only place that can tell "the app stopped producing" apart from "the link
     * stopped accepting" — the symptom looks identical on the target screen.
     */
    private void maybeLogHidStats() {
        long now = SystemClock.uptimeMillis();
        long start = hidStatWindowStart;
        if (start == 0L) {
            hidStatWindowStart = now;
            return;
        }
        if (now - start < 2000L) {
            return;
        }
        long in;
        long sent;
        long failed;
        long coalesced;
        long resets;
        long dropped;
        int keyQ;
        synchronized (hidWriteLock) {
            in = hidMotionIn;
            sent = hidMotionSent;
            failed = hidMotionFailed;
            coalesced = hidMotionCoalesced;
            resets = hidMotionStallResets;
            dropped = hidKeyDropped;
            keyQ = hidKeyQueue.size();
            hidMotionIn = 0;
            hidMotionSent = 0;
            hidMotionFailed = 0;
            hidMotionCoalesced = 0;
            hidMotionStallResets = 0;
            hidKeyDropped = 0;
            hidStatWindowStart = now;
        }
        Log.i(TAG, LOG_PREFIX + "HID 2s motion in=" + in + " sent=" + sent
                + " coalesced=" + coalesced + " failed=" + failed + " stallResets=" + resets
                + " keyDropped=" + dropped + " inflight=" + hidMotionInFlight.get()
                + " keyQ=" + keyQ);
    }

    /** CH9329 relative mouse frame: {@code 57 AB 00 05 05 01 <buttons> <dx> <dy> <wheel> SUM}. */
    private static boolean isRelativeMouseReport(byte[] packet) {
        return packet.length == 11
                && packet[0] == 0x57
                && (packet[1] & 0xFF) == 0xAB
                && packet[3] == 0x05;
    }

    /** Sum two pending motion frames; button state comes from the newer one. */
    private static byte[] mergeMotion(byte[] older, byte[] newer) {
        byte[] out = Arrays.copyOf(newer, newer.length);
        out[7] = (byte) clampDelta((older[7]) + (newer[7]));
        out[8] = (byte) clampDelta((older[8]) + (newer[8]));
        out[9] = (byte) clampDelta((older[9]) + (newer[9]));
        int sum = 0;
        for (int i = 0; i < out.length - 1; i++) {
            sum += (out[i] & 0xFF);
        }
        out[out.length - 1] = (byte) (sum & 0xFF);
        return out;
    }

    private static int clampDelta(int value) {
        return Math.max(-127, Math.min(127, value));
    }

    /**
     * Lightweight poll write: reuses cached FFF2, skips per-packet logging, drops while
     * disconnected. Used by host-lock polling at 450 ms cadence.
     */
    @SuppressLint("CheckResult")
    public void sendPollPacket(byte[] packet) {
        RxBleConnection connection = activeConnection;
        if (connection == null || packet == null) {
            return;
        }
        BluetoothGattCharacteristic cached = bleEthWriteCharacteristic;
        if (cached != null) {
            writePollPacket(connection, cached, packet);
            return;
        }
        connection.discoverServices()
                .flatMap(services -> services.getCharacteristic(WRITE_CHARACTERISTIC_UUID))
                .subscribe(
                        characteristic -> {
                            bleEthWriteCharacteristic = characteristic;
                            writePollPacket(connection, characteristic, packet);
                        },
                        this::logPollWriteFailure
                );
    }

    private void writePollPacket(RxBleConnection connection,
                                 BluetoothGattCharacteristic characteristic,
                                 byte[] packet) {
        connection.writeCharacteristic(characteristic, packet)
                .subscribe(
                        written -> pollWriteFailureLogged = false,
                        this::logPollWriteFailure
                );
    }

    private void logPollWriteFailure(Throwable throwable) {
        if (pollWriteFailureLogged) {
            return;
        }
        pollWriteFailureLogged = true;
        Log.w(TAG, LOG_PREFIX + "Host-lock poll write failed: " + throwable.getMessage());
    }

    private String bytesToHex(byte[] data) {
        StringBuilder sb = new StringBuilder();
        for (byte b : data) {
            sb.append(String.format("%02X", b));
        }
        return sb.toString();
    }

    public RxBleDevice getConnectedDevice() {
        return connectedDevice;
    }

    public boolean isConnected() {
        return activeConnection != null;
    }

    private String sanitizeDeviceName(String name) {
        if (name == null) return "Unknown";
        return name.replaceAll("[^\\p{Print}]", "").trim();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        connectionDisposables.dispose();
        bleEthWriteExecutor.shutdownNow();
        stopHidWriter();
        stopRssiPolling();
        stopRenameScan();
        if (connectedDevice != null) {
            notifyBluetoothDisconnected(connectedDevice);
        }
        activeConnection = null;
        bleEthWriteCharacteristic = null;
        connectedDevice = null;
        stopReconnect();
        clearRenameReconnectState();
        Log.v(TAG, LOG_PREFIX + "BluetoothService destroyed");
    }

    public void disconnect() {
        if (activeConnection != null) {
            RxBleDevice previousDevice = connectedDevice;
            stopHostLockBleNotifications();
            connectionDisposables.clear();
            stopRssiPolling();
            activeConnection = null;
            bleEthWriteCharacteristic = null;
            connectedDevice = null;
            if (previousDevice != null) {
                notifyBluetoothDisconnected(previousDevice);
            }
            Log.v(TAG, LOG_PREFIX + "Bluetooth disconnected");
        }
    }

    /**
     * Rebuild the link to the same device: new GATT handle, new encryption handshake.
     *
     * <p>A connection can survive as a zombie after the peripheral reboots or the OS drops
     * the link encryption: {@link #isConnected()} keeps returning true, writes are swallowed
     * by the firmware and every request times out. Tearing the link down is the only way out,
     * and doing it here avoids asking the user to restart the app.
     *
     * @return true when a reconnect was started
     */
    public boolean reconnectNow() {
        RxBleDevice device = connectedDevice;
        if (device == null) {
            Log.w(TAG, LOG_PREFIX + "reconnectNow: no device to reconnect to");
            return false;
        }
        Log.i(TAG, LOG_PREFIX + "Rebuilding link to " + sanitizeDeviceName(device.getName())
                + " (" + device.getMacAddress() + ")");
        // Silent teardown: the caller keeps its session and expects the same device back.
        // connectToDevice() emits the CONNECTING/CONNECTED pair itself.
        teardownCurrentConnection();
        connectToDevice(device);
        return true;
    }

    /**
     * Tear down the current connection without notifying listeners.
     * Used internally by {@link #connectToDevice} when switching between devices,
     * so the old GATT connection is fully cleaned up before the new one starts.
     * Listeners are not notified because the caller will immediately emit
     * onBluetoothConnecting for the new device.
     */
    private void teardownCurrentConnection() {
        stopHostLockBleNotifications();
        stopBleEthNotifications();
        stopRssiPolling();
        stopReconnect();
        connectionDisposables.clear();
        activeConnection = null;
        bleEthWriteCharacteristic = null;
        connectedDevice = null;
        synchronized (connectingDevices) {
            connectingDevices.clear();
        }
    }
}