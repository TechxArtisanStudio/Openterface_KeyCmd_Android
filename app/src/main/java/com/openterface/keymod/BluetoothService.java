package com.openterface.keymod;

import android.annotation.SuppressLint;
import android.app.Service;
import android.bluetooth.BluetoothGattCharacteristic;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.openterface.keymod.input.InputInjectionGate;
import com.openterface.keymod.hid.Ch9329InboundParser;
import com.openterface.keymod.ota.OtaBusy;
import com.openterface.keymod.ota.OtaException;

import com.openterface.keymod.PairingCodeManager;

import com.polidea.rxandroidble2.RxBleClient;
import com.polidea.rxandroidble2.RxBleConnection;
import com.polidea.rxandroidble2.RxBleDevice;
import com.polidea.rxandroidble2.RxBleDeviceServices;
import com.polidea.rxandroidble2.exceptions.BleAlreadyConnectedException;
import com.polidea.rxandroidble2.exceptions.BleCharacteristicNotFoundException;
import com.polidea.rxandroidble2.exceptions.BleDisconnectedException;
import com.polidea.rxandroidble2.exceptions.BleGattException;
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
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.reactivex.Observable;
import io.reactivex.Single;
import io.reactivex.disposables.CompositeDisposable;
import io.reactivex.disposables.Disposable;

public class BluetoothService extends Service {
    private static final String TAG = "BluetoothService";
    private static final String LOG_PREFIX = "[Bluetooth] ";
    // Shared Openterface KM BLE UUID family: <slot>-e3ec-4c1b-96b1-29195b8d5096.
    // Hosts prefer the 128-bit service and fall back to the legacy WCH 0xFFF0 service
    // until every host app ships the new UUIDs (migration stage P2).
    static final UUID SERVICE_UUID = UUID.fromString("00000001-e3ec-4c1b-96b1-29195b8d5096");
    static final UUID LEGACY_SERVICE_UUID = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb");

    static final UUID WRITE_CHARACTERISTIC_UUID = UUID.fromString("00000003-e3ec-4c1b-96b1-29195b8d5096");
    static final UUID NOTIFY_CHARACTERISTIC_UUID = UUID.fromString("00000002-e3ec-4c1b-96b1-29195b8d5096");
    static final UUID LEGACY_WRITE_CHARACTERISTIC_UUID = UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb");
    static final UUID LEGACY_NOTIFY_CHARACTERISTIC_UUID = UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb");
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

    // ── Firmware OTA over CH9329 0x40..0x44 (shared FFF1/FFF2) ──────────
    /** Receives raw FFF1 notification bytes (fed to the OTA CH9329 reply parser). */
    public interface OtaNotificationListener {
        void onOtaNotification(byte[] bytes);
    }
    private final Set<OtaNotificationListener> otaNotificationListeners = new CopyOnWriteArraySet<>();
    /** True once the shared FFF1 notification subscription is active on the current link. */
    private volatile boolean otaNotifySubscribed;
    /** Number of DATA frames allowed in flight during a write-without-response OTA stream. */
    private static final int OTA_STREAM_MAX_INFLIGHT = 2;
    private final Object otaStreamLock = new Object();
    @Nullable private Semaphore otaStreamPermits;
    @Nullable private Object otaStreamToken;
    @Nullable private BluetoothGattCharacteristic otaStreamCharacteristic;
    @Nullable private volatile Throwable otaStreamError;
    private int otaStreamInFlight;

    // ── BLE-Eth tunnel callbacks (shared characteristic FFF1) ─────────
    public interface BleEthDataCallback {
        void onBleEthData(byte[] data);
    }
    private final Set<BleEthDataCallback> bleEthCallbacks = new CopyOnWriteArraySet<>();
    private Disposable bleEthNotifyDisposable;

    private static final int BLE_ETH_TARGET_MTU = 247;
    private static final int BLE_ETH_WRITE_TIMEOUT_MS = 5000;
    /**
     * How long to let RxAndroidBle's priority-change operation occupy the GATT queue before the
     * next operation may start.
     *
     * <p>RxAndroidBle models {@code requestConnectionPriority} as a queued operation whose
     * Completable fires only after the timeout given by the caller (Android has no GATT callback
     * for priority changes). The connection's operation queue is strictly serialized, so passing
     * the old 30 s value meant MTU negotiation, service discovery, notification setup and every
     * HID write sat frozen behind it for 30 seconds after each connect — the "silent stall after
     * connecting" symptom. The HCI request itself is issued synchronously when the operation
     * starts, so a short window is enough and keeps the queue moving.
     */
    private static final long BLE_CONNECTION_PRIORITY_TIMEOUT_MS = 200L;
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
    private volatile BluetoothGattCharacteristic bleEthWriteCharacteristic;
    /**
     * Guards the lazy service discovery for {@link #bleEthWriteCharacteristic}. Only one
     * discovery may be in flight per connection: the HID writer, the BLE-Eth executor and the
     * host-lock poll all need the same characteristic, and each extra discoverServices() would
     * queue behind the others on the single GATT operation slot, turning the first key/mouse
     * report after connecting into a multi-second silent stall.
     */
    private final Object writeCharLock = new Object();
    @Nullable
    private CountDownLatch writeCharDiscoveryLatch;
    private long writeCharDiscoveryStartedAt;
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
     * Motion frames written in a row while keyboard reports are waiting. A moving pointer keeps
     * refilling the merged motion slot, so without a cap it would starve queued key reports
     * (text injection stalls until the pointer stops). After this many motion writes the writer
     * serves one key report, then motion resumes; coalescing keeps pointer travel intact.
     */
    private static final int HID_MOTION_MAX_BURST = 4;
    /** Consecutive motion writes since the last key report. Guarded by {@link #hidWriteLock}. */
    private int hidMotionBurst;
    /**
     * Keyboard report currently being written (0 or 1). Guarded by {@link #hidWriteLock}.
     * Queue depth alone under-counted the in-flight report, so the sender could still keep
     * one extra press/release pair in the pipe while the link was busy; counting it makes the
     * back-pressure reflect what the radio actually still has to carry.
     */
    private int hidKeyInFlight;
    /** Number of queued key reports discarded by a cancel-time priority release. */
    private long hidKeyClearedOnCancel;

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
    /** Monotonic drop counter (not reset by the 2 s stats window); lets callers detect loss. */
    private long hidKeyDroppedTotal;
    /**
     * Smoothed duration of a successful acknowledged key-report write, in milliseconds;
     * 0 until the first key write completes on the current connection. Written only by the
     * HID writer thread, read by the sender to pace itself to the link.
     */
    private volatile long hidKeyWriteRttMs;

    /**
     * Single-owner arbitration for the shared FFF2 characteristic's write type.
     *
     * <p>RxAndroidBle queues {@code writeCharacteristic(characteristic, data)} without cloning
     * the characteristic, and the framework reads {@code getWriteType()} only when the operation
     * reaches the front of the single GATT slot. Motion asks for WRITE_TYPE_NO_RESPONSE while
     * keyboard/HID keys and BLE-Eth ask for WRITE_TYPE_DEFAULT; because all three share one cached
     * object, mutating its write type while another write was still queued could silently
     * downgrade a motion frame to an acknowledged write (one extra connection interval each) or
     * turn a host-lock poll into a droppable no-response write. Ownership is taken before the
     * write type is touched and only handed back from the write's callback (or a watchdog expiry),
     * so no other writer can interleave between setWriteType() and the framework write.
     */
    private final Object fff2WriteLock = new Object();
    private boolean fff2WriteBusy;
    @Nullable private Object fff2WriteToken;
    private long fff2WriteExpiresAt;
    private long fff2WriteStaleReleases;
    private long hidPollSkipped;
    /** Upper bound on how long a poll write may hold FFF2 if its callback never arrives. */
    private static final long FFF2_WRITE_POLL_EXPIRY_MS = 300L;
    /** Acknowledged writes may legitimately wait one BLE_ETH_WRITE_TIMEOUT_MS window. */
    private static final long FFF2_WRITE_ACK_EXPIRY_MS = BLE_ETH_WRITE_TIMEOUT_MS + 1000L;
    private static final long FFF2_WRITE_MOTION_EXPIRY_MS = HID_MOTION_STALL_RESET_MS;
    private static final long HID_MOTION_FFF2_ACQUIRE_TIMEOUT_MS = 600L;
    /** Token of the in-flight fast motion write, so the stall watchdog can release FFF2 too. */
    @Nullable private volatile Object hidMotionFff2Token;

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

        bleEthNotifyDisposable = setupNotificationWithFallback(connection)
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
        if (OtaBusy.isActive()) {
            Log.v(TAG, LOG_PREFIX + "BLE-Eth write ignored during firmware update");
            return;
        }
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

    /** Forget the cached write characteristic; called whenever the GATT link is replaced. */
    private void resetWriteCharacteristicCache() {
        CountDownLatch staleLatch;
        synchronized (writeCharLock) {
            bleEthWriteCharacteristic = null;
            staleLatch = writeCharDiscoveryLatch;
            writeCharDiscoveryLatch = null;
        }
        if (staleLatch != null) {
            // Wake anyone blocked on the old link; they will see the cache is empty.
            staleLatch.countDown();
        }
        resetFff2Arbiter();
    }

    /**
     * Start resolving the write characteristic without blocking the caller. Used right after a
     * connection is established (and by the host-lock poll) so discovery overlaps with the
     * connection setup instead of being triggered by the first HID report.
     */
    private void prefetchWriteCharacteristic(@NonNull RxBleConnection connection) {
        CountDownLatch latch;
        synchronized (writeCharLock) {
            if (bleEthWriteCharacteristic != null || writeCharDiscoveryLatch != null) {
                return;
            }
            latch = new CountDownLatch(1);
            writeCharDiscoveryLatch = latch;
            writeCharDiscoveryStartedAt = SystemClock.uptimeMillis();
        }
        startWriteCharacteristicDiscovery(connection, latch);
    }

    /**
     * Resolve the write characteristic, preferring the shared 128-bit UUID and falling back to
     * the legacy 0xFFF2 characteristic when the firmware does not expose the new one.
     * Only {@link BleCharacteristicNotFoundException} triggers the fallback; other failures
     * (GATT busy, disconnect, permission errors) propagate unchanged.
     */
    static Single<BluetoothGattCharacteristic> getCharacteristicWithFallback(
            @NonNull RxBleDeviceServices services) {
        return services.getCharacteristic(WRITE_CHARACTERISTIC_UUID)
                .onErrorResumeNext(error -> {
                    if (error instanceof BleCharacteristicNotFoundException) {
                        Log.w(TAG, LOG_PREFIX + "Write characteristic "
                                + WRITE_CHARACTERISTIC_UUID
                                + " not found, falling back to legacy "
                                + LEGACY_WRITE_CHARACTERISTIC_UUID);
                        return services.getCharacteristic(LEGACY_WRITE_CHARACTERISTIC_UUID);
                    }
                    return Single.<BluetoothGattCharacteristic>error(error);
                });
    }

    /**
     * Subscribe to TX notifications, preferring the shared 128-bit UUID and falling back to
     * the legacy 0xFFF1 characteristic only when the new characteristic does not exist.
     */
    static Observable<Observable<byte[]>> setupNotificationWithFallback(
            @NonNull RxBleConnection connection) {
        return connection.setupNotification(NOTIFY_CHARACTERISTIC_UUID)
                .onErrorResumeNext(error -> {
                    if (error instanceof BleCharacteristicNotFoundException) {
                        Log.w(TAG, LOG_PREFIX + "Notify characteristic "
                                + NOTIFY_CHARACTERISTIC_UUID
                                + " not found, falling back to legacy "
                                + LEGACY_NOTIFY_CHARACTERISTIC_UUID);
                        return connection.setupNotification(LEGACY_NOTIFY_CHARACTERISTIC_UUID);
                    }
                    return Observable.<Observable<byte[]>>error(error);
                });
    }

    /** Runs the single shared service discovery and releases every waiter when it settles. */
    private void startWriteCharacteristicDiscovery(@NonNull RxBleConnection connection,
                                                  @NonNull CountDownLatch latch) {
        connection.discoverServices()
                .flatMap(BluetoothService::getCharacteristicWithFallback)
                .subscribe(
                        characteristic -> {
                            synchronized (writeCharLock) {
                                if (connection == activeConnection) {
                                    bleEthWriteCharacteristic = characteristic;
                                }
                                if (writeCharDiscoveryLatch == latch) {
                                    writeCharDiscoveryLatch = null;
                                }
                            }
                            Log.i(TAG, LOG_PREFIX + "Write characteristic ready in "
                                    + (SystemClock.uptimeMillis() - writeCharDiscoveryStartedAt)
                                    + "ms");
                            latch.countDown();
                        },
                        throwable -> {
                            Log.e(TAG, LOG_PREFIX + "BLE-Eth get char error: " + throwable);
                            synchronized (writeCharLock) {
                                if (writeCharDiscoveryLatch == latch) {
                                    writeCharDiscoveryLatch = null;
                                }
                            }
                            latch.countDown();
                        });
    }

    @Nullable
    private BluetoothGattCharacteristic getBleEthWriteCharacteristic(RxBleConnection connection) {
        if (bleEthWriteCharacteristic != null) {
            return bleEthWriteCharacteristic;
        }

        CountDownLatch latch;
        boolean startDiscovery = false;
        synchronized (writeCharLock) {
            if (bleEthWriteCharacteristic != null) {
                return bleEthWriteCharacteristic;
            }
            latch = writeCharDiscoveryLatch;
            if (latch == null) {
                latch = new CountDownLatch(1);
                writeCharDiscoveryLatch = latch;
                writeCharDiscoveryStartedAt = SystemClock.uptimeMillis();
                startDiscovery = true;
            }
        }
        if (startDiscovery) {
            startWriteCharacteristicDiscovery(connection, latch);
        }

        try {
            if (!latch.await(BLE_ETH_WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                Log.e(TAG, LOG_PREFIX + "BLE-Eth get characteristic timed out");
                synchronized (writeCharLock) {
                    if (writeCharDiscoveryLatch == latch) {
                        writeCharDiscoveryLatch = null;
                    }
                }
                return null;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Log.w(TAG, LOG_PREFIX + "BLE-Eth get characteristic interrupted");
            return null;
        }

        BluetoothGattCharacteristic resolved = bleEthWriteCharacteristic;
        if (resolved == null) {
            Log.e(TAG, LOG_PREFIX + "BLE-Eth write characteristic unavailable");
        }
        return resolved;
    }

    /**
     * Tries to become the sole writer of FFF2 without blocking. Returns an ownership token, or
     * null when another write is in flight (or its watchdog has not expired yet).
     */
    @Nullable
    private Object tryAcquireFff2(String owner, long expiryMs) {
        synchronized (fff2WriteLock) {
            long now = SystemClock.uptimeMillis();
            expireStaleFff2Locked(now);
            if (fff2WriteBusy) {
                return null;
            }
            Object token = new Object();
            fff2WriteBusy = true;
            fff2WriteToken = token;
            fff2WriteExpiresAt = now + expiryMs;
            return token;
        }
    }

    /**
     * Blocking acquire used by the dedicated HID writer thread and the BLE-Eth executor. The
     * caller must not hold {@link #hidWriteLock} while waiting.
     */
    @Nullable
    private Object acquireFff2(String owner, long expiryMs, long timeoutMs) {
        long deadline = SystemClock.uptimeMillis() + timeoutMs;
        synchronized (fff2WriteLock) {
            while (true) {
                long now = SystemClock.uptimeMillis();
                expireStaleFff2Locked(now);
                if (!fff2WriteBusy) {
                    Object token = new Object();
                    fff2WriteBusy = true;
                    fff2WriteToken = token;
                    fff2WriteExpiresAt = now + expiryMs;
                    return token;
                }
                long remaining = deadline - now;
                if (remaining <= 0) {
                    Log.w(TAG, LOG_PREFIX + "FFF2 write busy, " + owner + " gave up waiting");
                    return null;
                }
                try {
                    fff2WriteLock.wait(remaining);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            }
        }
    }

    /** Watchdog: a write whose callback never arrived must not wedge the shared characteristic. */
    private void expireStaleFff2Locked(long now) {
        if (!fff2WriteBusy || now < fff2WriteExpiresAt) {
            return;
        }
        fff2WriteStaleReleases++;
        Log.w(TAG, LOG_PREFIX + "FFF2 write ownership expired without callback; releasing. total="
                + fff2WriteStaleReleases);
        fff2WriteBusy = false;
        fff2WriteToken = null;
        fff2WriteExpiresAt = 0L;
        fff2WriteLock.notifyAll();
    }

    /** Idempotent ownership release; a stale callback cannot release a newer owner's token. */
    private void releaseFff2(@Nullable Object token) {
        if (token == null) {
            return;
        }
        boolean released = false;
        synchronized (fff2WriteLock) {
            if (fff2WriteBusy && fff2WriteToken == token) {
                fff2WriteBusy = false;
                fff2WriteToken = null;
                fff2WriteExpiresAt = 0L;
                fff2WriteLock.notifyAll();
                released = true;
            }
        }
        if (released) {
            synchronized (hidWriteLock) {
                hidWriteLock.notifyAll();
            }
        }
    }

    /** Drops ownership state when the GATT link is replaced; old callbacks become no-ops. */
    private void resetFff2Arbiter() {
        synchronized (fff2WriteLock) {
            if (fff2WriteBusy) {
                Log.v(TAG, LOG_PREFIX + "Resetting FFF2 write arbiter on link teardown");
            }
            fff2WriteBusy = false;
            fff2WriteToken = null;
            fff2WriteExpiresAt = 0L;
            fff2WriteLock.notifyAll();
        }
        hidMotionFff2Token = null;
    }

    private boolean writeBleEthChunk(RxBleConnection connection,
                                     BluetoothGattCharacteristic characteristic,
                                     byte[] data,
                                     boolean acknowledgedWrite) {
        // BLE-Eth stream chunks and HID key reports both need delivery guarantees, so they stay
        // acknowledged (WRITE_TYPE_DEFAULT) regardless of the legacy flag. Only the fast motion
        // path uses write-without-response. FFF2 ownership must be taken before setWriteType()
        // and held until this write's callback: the framework reads the write type when the
        // queued operation executes, not when it is enqueued.
        Object fff2Token = acquireFff2("bleEth/hid-key", FFF2_WRITE_ACK_EXPIRY_MS,
                BLE_ETH_WRITE_TIMEOUT_MS);
        if (fff2Token == null) {
            Log.e(TAG, LOG_PREFIX + "BLE-Eth/HID write skipped: FFF2 ownership wait timed out");
            return false;
        }
        try {
            characteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);

            CountDownLatch writeLatch = new CountDownLatch(1);
            final boolean[] writeSucceeded = new boolean[1];

            connection.writeCharacteristic(characteristic, data)
                    .subscribe(
                            writtenBytes -> {
                                writeSucceeded[0] = true;
                                releaseFff2(fff2Token);
                                writeLatch.countDown();
                            },
                            throwable -> {
                                Log.e(TAG, LOG_PREFIX + "BLE-Eth write error: " + throwable);
                                releaseFff2(fff2Token);
                                writeLatch.countDown();
                            }
                    );

            try {
                if (!writeLatch.await(BLE_ETH_WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                    Log.e(TAG, LOG_PREFIX + "BLE-Eth write timed out");
                    releaseFff2(fff2Token);
                    return false;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                Log.w(TAG, LOG_PREFIX + "BLE-Eth write interrupted");
                releaseFff2(fff2Token);
                return false;
            }

            return writeSucceeded[0];
        } catch (RuntimeException e) {
            releaseFff2(fff2Token);
            throw e;
        }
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
                setupNotificationWithFallback(connection)
                        .flatMap(obs -> {
                            // Outer emission means the CCCD write finished and FFF1 notifications
                            // are now enabled; only then is the link ready for OTA writes.
                            otaNotifySubscribed = true;
                            return obs;
                        })
                        .subscribe(
                                bytes -> {
                                    if (bytes == null || bytes.length == 0) return;
                                    Log.v(TAG, LOG_PREFIX + "BLE RX " + bytes.length + " bytes: " + bytesToHex(bytes));
                                    // 0) Firmware-update reply parser (CH9329 0x40..0x44 replies)
                                    if (!otaNotificationListeners.isEmpty()) {
                                        for (OtaNotificationListener listener : otaNotificationListeners) {
                                            try {
                                                listener.onOtaNotification(bytes);
                                            } catch (RuntimeException e) {
                                                Log.w(TAG, LOG_PREFIX + "OTA notification listener failed: " + e);
                                            }
                                        }
                                    }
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
                                throwable -> {
                                    otaNotifySubscribed = false;
                                    Log.w(
                                            TAG,
                                            LOG_PREFIX
                                                    + "Shared notify subscription error: "
                                                    + throwable);
                                });
        if (hostLockNotifyDisposable != null) {
            connectionDisposables.add(hostLockNotifyDisposable);
        }
    }

    private void stopHostLockBleNotifications() {
        otaNotifySubscribed = false;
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

        if (device == null) {
            Log.w(TAG, LOG_PREFIX + "Cannot connect to null device");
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
                            resetWriteCharacteristicCache();
                            alreadyConnectedRetryCount = 0;
                            Log.v(TAG, LOG_PREFIX + "Connected to " + sanitizeDeviceName(device.getName()) + " (" + deviceAddress + ")");
                            // Order matters: the operation queue is serialized, and listeners are
                            // notified only at the end so the host-lock poll cannot queue its own
                            // discovery ahead of these. Issue the connection-priority request
                            // first (it holds the queue only for a short bounded window), then
                            // MTU, then the shared service discovery for FFF2.
                            connection.requestConnectionPriority(
                                            android.bluetooth.BluetoothGatt.CONNECTION_PRIORITY_HIGH,
                                            BLE_CONNECTION_PRIORITY_TIMEOUT_MS,
                                            TimeUnit.MILLISECONDS)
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
                            startRssiPolling();
                            // Resolve FFF2 up front so the first HID report does not trigger a
                            // discovery of its own and does not race the host-lock poll for the
                            // single GATT operation slot.
                            prefetchWriteCharacteristic(connection);
                            notifyBluetoothConnected(device);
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
                            resetWriteCharacteristicCache();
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
                                if (OtaBusy.isActive() && !isRenameDisconnect) {
                                    // Device reset after APPLY or link drop during an OTA: expected,
                                    // do not raise a user-facing connection error toast.
                                    Log.i(TAG, LOG_PREFIX + "Connection error during firmware update: " + errorMessage);
                                } else {
                                    notifyBluetoothError(device, errorMessage);
                                }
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
        if (OtaBusy.isActive()) {
            Log.v(TAG, LOG_PREFIX + "HID report ignored during firmware update");
            return;
        }
        if (InputInjectionGate.blocksManualInput() && isKeyboardLikeReport(keyBoardData)) {
            Log.v(TAG, LOG_PREFIX + "Manual keyboard report ignored during text injection");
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

    /**
     * CH9329 keyboard (0x02) or consumer-control (0x03) report. Mouse reports are excluded:
     * pointer movement is safe to interleave with text injection and must not be swallowed by
     * the manual-input gate.
     */
    private static boolean isKeyboardLikeReport(@Nullable byte[] data) {
        if (data == null || data.length <= 3) {
            return false;
        }
        if ((data[0] & 0xFF) != 0x57 || (data[1] & 0xFF) != 0xAB || (data[2] & 0xFF) != 0x00) {
            return false;
        }
        int cmd = data[3] & 0xFF;
        return cmd == 0x02 || cmd == 0x03;
    }

    /**
     * Blocks the calling thread until the queue plus any in-flight write is at most
     * {@code maxPending} reports, or {@code timeoutMs} elapses, or {@code cancel} turns true.
     *
     * <p>Acknowledged BLE writes only fit about one report per connection interval, which is
     * slower than a text sender producing press+release reports on a fixed 50 ms per character
     * cadence. Without this back-pressure the bounded key queue overflows and drops the oldest
     * report, leaving characters missing or keys stuck down. Main-thread callers return
     * immediately so UI key taps are never blocked.
     *
     * @return true when the pipe drained to the requested depth; false on timeout, cancel,
     *         interruption or disconnect. Callers on the main thread always get true.
     */
    public boolean awaitHidKeyQueue(int maxPending, long timeoutMs) {
        return awaitHidKeyQueue(maxPending, timeoutMs, null);
    }

    /**
     * Cancel-aware variant of {@link #awaitHidKeyQueue(int, long)}. The cancel flag is polled
     * on every wake-up so stopping a text send never waits out the whole timeout.
     */
    public boolean awaitHidKeyQueue(int maxPending, long timeoutMs,
                                    @Nullable AtomicBoolean cancel) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return true;
        }
        long deadline = SystemClock.uptimeMillis() + Math.max(0L, timeoutMs);
        synchronized (hidWriteLock) {
            while (pendingKeyCountLocked() > maxPending
                    && activeConnection != null
                    && (cancel == null || !cancel.get())) {
                long remaining = deadline - SystemClock.uptimeMillis();
                if (remaining <= 0L) {
                    return false;
                }
                try {
                    hidWriteLock.wait(Math.min(remaining, 10L));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
            return activeConnection != null
                    && pendingKeyCountLocked() <= maxPending
                    && (cancel == null || !cancel.get());
        }
    }

    /**
     * Waits until every queued key report has been written and nothing is in flight.
     * Used after a cancel-time priority release so the all-keys-released report reaches the
     * host before the UI reports the send as stopped.
     */
    public boolean awaitHidKeyEmpty(long timeoutMs) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return false;
        }
        long deadline = SystemClock.uptimeMillis() + Math.max(0L, timeoutMs);
        synchronized (hidWriteLock) {
            while ((!hidKeyQueue.isEmpty() || hidKeyInFlight > 0) && activeConnection != null) {
                long remaining = deadline - SystemClock.uptimeMillis();
                if (remaining <= 0L) {
                    break;
                }
                try {
                    hidWriteLock.wait(Math.min(remaining, 10L));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
            return hidKeyQueue.isEmpty() && hidKeyInFlight == 0;
        }
    }

    /**
     * Cancel path: drops queued key reports (their presses must not reach the host after the
     * user stopped) and puts the all-keys-released report at the head of the queue, ahead of
     * anything else that may still arrive, then waits for it to be written.
     *
     * @return true when the release report was written (or is queued on the main thread)
     */
    public boolean sendHidReleasePriority(@Nullable byte[] releasePacket, long timeoutMs) {
        if (releasePacket == null || releasePacket.length == 0) {
            return false;
        }
        if (activeConnection == null) {
            return false;
        }
        final byte[] packet = Arrays.copyOf(releasePacket, releasePacket.length);
        ensureHidWriterStarted();
        synchronized (hidWriteLock) {
            int cleared = hidKeyQueue.size();
            if (cleared > 0) {
                hidKeyQueue.clear();
                hidKeyClearedOnCancel += cleared;
                Log.w(TAG, LOG_PREFIX + "HID cancel: cleared " + cleared
                        + " pending key reports before release");
            }
            hidKeyQueue.addFirst(packet);
            hidWriteLock.notifyAll();
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return true;
        }
        return awaitHidKeyEmpty(timeoutMs);
    }

    /** Guarded by {@link #hidWriteLock}: queued key reports plus the one being written. */
    private int pendingKeyCountLocked() {
        return hidKeyQueue.size() + hidKeyInFlight;
    }

    /** Called by the writer thread once a key report write returns (success or failure). */
    private void finishHidKeyInFlight() {
        synchronized (hidWriteLock) {
            if (hidKeyInFlight > 0) {
                hidKeyInFlight--;
            }
            hidWriteLock.notifyAll();
        }
    }

    /**
     * Total key reports dropped because the queue was full, over the whole service lifetime.
     * Callers that inject text compare against a baseline so an overflow is reported instead of
     * silently arriving as missing characters.
     */
    public long hidKeyDroppedTotal() {
        synchronized (hidWriteLock) {
            return hidKeyDroppedTotal;
        }
    }

    /** Smoothed key-report write duration in ms, or 0 before the first write on this link. */
    public int hidKeyWriteRttMs() {
        long rtt = hidKeyWriteRttMs;
        return rtt > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) rtt;
    }

    /** EWMA (3/4 old, 1/4 new) over successful key-report writes; 1 ms floor. */
    private void recordHidKeyWriteRtt(long elapsedMs) {
        if (elapsedMs < 0 || elapsedMs > 2000L) {
            return;
        }
        long sample = Math.max(1L, elapsedMs);
        long previous = hidKeyWriteRttMs;
        hidKeyWriteRttMs = previous == 0L ? sample : (previous * 3L + sample + 2L) / 4L;
    }

    /** FIFO with bounded depth: on overflow the oldest report goes, so input stays current. */
    private void enqueueKeyLocked(byte[] packet) {
        if (hidKeyQueue.size() >= HID_KEY_QUEUE_MAX) {
            byte[] dropped = hidKeyQueue.poll();
            hidKeyDropped++;
            hidKeyDroppedTotal++;
            if (hidKeyDropped % 50 == 0) {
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
            hidKeyWriteRttMs = 0L;
            hidWriteLock.notifyAll();
            if (hidMotionFff2Token != null) {
                hidMotionFff2Token = null;
                hidMotionInFlight.set(0);
            }
            if (thread != null) {
                thread.interrupt();
            }
        }
        resetFff2Arbiter();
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
                        boolean keyWaiting = !hidKeyQueue.isEmpty();
                        boolean keyTurn = keyWaiting
                                && (hidPendingMotion == null
                                        || hidMotionBurst >= HID_MOTION_MAX_BURST);
                        if (hidPendingMotion != null && !keyTurn) {
                            packet = hidPendingMotion;
                            hidPendingMotion = null;
                            hidMotionBurst++;
                            motion = true;
                            break;
                        }
                        if (keyWaiting) {
                            // Key writes go through writeBleEthChunk(), which takes FFF2 ownership
                            // itself, so handing them to the BLE stack here is safe as soon as no
                            // motion write is in flight.
                            packet = hidKeyQueue.poll();
                            hidKeyInFlight++;
                            hidMotionBurst = 0;
                            hidWriteLock.notifyAll();
                            motion = false;
                            break;
                        }
                    }
                    try {
                        // The gate being shut means a motion write is queued but not executed yet.
                        // Starting a key write at this moment would have to wait for FFF2
                        // ownership anyway (and would only delay the pointer), so wait for the
                        // gate here. The bounded wait doubles as the stall watchdog tick.
                        hidWriteLock.wait(gateOpen ? 0L : HID_MOTION_STALL_RESET_MS / 8);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }
            if (packet == null || activeConnection == null) {
                if (!motion && packet != null) {
                    finishHidKeyInFlight();
                }
                continue;
            }
            if (OtaBusy.isActive()) {
                // Firmware update owns the CH9329 link; drop stale reports queued before it began.
                if (!motion) {
                    finishHidKeyInFlight();
                }
                continue;
            }
            if (motion) {
                // No sleep needed: the in-flight gate and FFF2 arbiter pace motion to the radio.
                writeHidReportFast(packet);
            } else {
                boolean written = false;
                long startedAt = SystemClock.uptimeMillis();
                try {
                    written = writeHidReport(packet);
                } finally {
                    if (written) {
                        recordHidKeyWriteRtt(SystemClock.uptimeMillis() - startedAt);
                    }
                    finishHidKeyInFlight();
                }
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
            // The write never called back. Release both the gate and its FFF2 ownership: a
            // relative report is a delta, so the lost frame costs resolution, never travel.
            Object staleToken = hidMotionFff2Token;
            hidMotionFff2Token = null;
            releaseFff2(staleToken);
            hidMotionInFlight.set(0);
            hidMotionStallResets++;
            Log.w(TAG, LOG_PREFIX + "Motion write stalled >" + HID_MOTION_STALL_RESET_MS
                    + "ms without callback, gate released. resets=" + hidMotionStallResets);
            return true;
        }
        return false;
    }

    /** Blocking single-report write; runs on the HID writer thread. */
    private boolean writeHidReport(byte[] packet) {
        RxBleConnection connection = activeConnection;
        if (connection == null) {
            Log.w(TAG, LOG_PREFIX + "Skipping HID write after disconnect");
            return false;
        }
        BluetoothGattCharacteristic characteristic = getBleEthWriteCharacteristic(connection);
        if (characteristic == null) {
            Log.e(TAG, LOG_PREFIX + "HID write characteristic unavailable");
            return false;
        }
        if (!writeBleEthChunk(connection, characteristic, packet, true)) {
            Log.e(TAG, LOG_PREFIX + "BLE HID write failed packet=" + bytesToHex(packet));
            return false;
        }
        return true;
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
            hidMotionSent++;
            writeHidReport(packet);
            return;
        }
        // Acquire FFF2 before touching its write type, and keep ownership until the write's
        // callback: a queued write observes whatever write type the shared characteristic holds
        // when it actually executes.
        Object fff2Token = acquireFff2("motion", FFF2_WRITE_MOTION_EXPIRY_MS,
                HID_MOTION_FFF2_ACQUIRE_TIMEOUT_MS);
        if (fff2Token == null) {
            // Shared characteristic stayed busy; put the delta back so no travel distance is lost.
            requeueMotion(packet);
            return;
        }
        hidMotionSent++;
        // Declare the frame in flight before subscribing — a synchronous callback would otherwise
        // observe the gate as open and let a second frame slip in.
        hidMotionInFlight.set(1);
        hidMotionInFlightSince = SystemClock.uptimeMillis();
        hidMotionFff2Token = fff2Token;
        final AtomicBoolean settled = new AtomicBoolean(false);
        characteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
        try {
            connection.writeCharacteristic(characteristic, packet)
                    .subscribe(
                            writtenBytes -> releaseMotionGate(settled, fff2Token),
                            throwable -> {
                                hidMotionFailed++;
                                Log.e(TAG, LOG_PREFIX + "Fast HID write error: " + throwable);
                                releaseMotionGate(settled, fff2Token);
                            }
                    );
        } catch (RuntimeException e) {
            Log.e(TAG, LOG_PREFIX + "Fast HID write threw: " + e);
            requeueMotion(packet);
            releaseMotionGate(settled, fff2Token);
        }
    }

    /** Puts an unsent relative frame back into the pending slot, preserving button ordering. */
    private void requeueMotion(byte[] packet) {
        synchronized (hidWriteLock) {
            if (hidPendingMotion == null) {
                hidPendingMotion = packet;
            } else if (hidPendingMotion[6] == packet[6]) {
                // packet is older than the pending frame; merge keeps the newer button state.
                hidPendingMotion = mergeMotion(packet, hidPendingMotion);
                hidMotionCoalesced++;
            } else {
                // Older button state must be delivered on its own before the newer one.
                enqueueKeyLocked(packet);
            }
            hidWriteLock.notifyAll();
        }
    }

    /** Opens the motion gate and releases FFF2 ownership exactly once per write. */
    private void releaseMotionGate(AtomicBoolean settled, @Nullable Object fff2Token) {
        if (!settled.compareAndSet(false, true)) {
            releaseFff2(fff2Token);
            return;
        }
        // If the stall watchdog already gave up on this token and a newer frame is in flight,
        // leave the gate alone: only the token that is still current may open it.
        boolean current = fff2Token == hidMotionFff2Token;
        if (current) {
            hidMotionFff2Token = null;
            hidMotionInFlight.set(0);
        }
        releaseFff2(fff2Token);
        if (current) {
            synchronized (hidWriteLock) {
                hidWriteLock.notifyAll();
            }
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
        long pollSkipped;
        long fff2Stale;
        int keyQ;
        int keyInFlight;
        long clearedOnCancel;
        synchronized (hidWriteLock) {
            in = hidMotionIn;
            sent = hidMotionSent;
            failed = hidMotionFailed;
            coalesced = hidMotionCoalesced;
            resets = hidMotionStallResets;
            dropped = hidKeyDropped;
            pollSkipped = hidPollSkipped;
            keyQ = hidKeyQueue.size();
            keyInFlight = hidKeyInFlight;
            clearedOnCancel = hidKeyClearedOnCancel;
            hidMotionIn = 0;
            hidMotionSent = 0;
            hidMotionFailed = 0;
            hidMotionCoalesced = 0;
            hidMotionStallResets = 0;
            hidKeyDropped = 0;
            hidPollSkipped = 0;
            hidKeyClearedOnCancel = 0;
            hidStatWindowStart = now;
            synchronized (fff2WriteLock) {
                fff2Stale = fff2WriteStaleReleases;
                fff2WriteStaleReleases = 0;
            }
        }
        Log.i(TAG, LOG_PREFIX + "HID 2s motion in=" + in + " sent=" + sent
                + " coalesced=" + coalesced + " failed=" + failed + " stallResets=" + resets
                + " keyDropped=" + dropped + " pollSkipped=" + pollSkipped
                + " fff2Stale=" + fff2Stale + " inflight=" + hidMotionInFlight.get()
                + " keyQ=" + keyQ + " keyInFlight=" + keyInFlight
                + " keyClearedOnCancel=" + clearedOnCancel);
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
        if (OtaBusy.isActive()) {
            return;
        }
        RxBleConnection connection = activeConnection;
        if (connection == null || packet == null) {
            return;
        }
        BluetoothGattCharacteristic cached = bleEthWriteCharacteristic;
        if (cached != null) {
            writePollPacket(connection, cached, packet);
            return;
        }
        // Not resolved yet: join the shared discovery instead of running another
        // discoverServices() that would contend with the HID path on the GATT queue. The next
        // 450 ms tick picks up the cached characteristic once discovery settles.
        prefetchWriteCharacteristic(connection);
    }

    private void writePollPacket(RxBleConnection connection,
                                 BluetoothGattCharacteristic characteristic,
                                 byte[] packet) {
        // Poll is a disposable heartbeat: if FFF2 is busy with HID/BLE-Eth, skip this 450 ms tick
        // instead of queueing behind it or racing its write type.
        Object fff2Token = tryAcquireFff2("poll", FFF2_WRITE_POLL_EXPIRY_MS);
        if (fff2Token == null) {
            synchronized (hidWriteLock) {
                hidPollSkipped++;
            }
            return;
        }
        boolean noResponse =
                (characteristic.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)
                        != 0;
        characteristic.setWriteType(noResponse
                ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
        try {
            connection.writeCharacteristic(characteristic, packet)
                    .subscribe(
                            written -> {
                                releaseFff2(fff2Token);
                                pollWriteFailureLogged = false;
                            },
                            throwable -> {
                                releaseFff2(fff2Token);
                                logPollWriteFailure(throwable);
                            }
                    );
        } catch (RuntimeException e) {
            releaseFff2(fff2Token);
            logPollWriteFailure(e);
        }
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

    // ───────────────────────── Firmware OTA (CH9329 0x40..0x44) ─────────────

    /** Register a listener receiving raw FFF1 notification bytes for OTA reply parsing. */
    public void addOtaNotificationListener(OtaNotificationListener listener) {
        if (listener != null) {
            otaNotificationListeners.add(listener);
        }
    }

    public void removeOtaNotificationListener(OtaNotificationListener listener) {
        if (listener != null) {
            otaNotificationListeners.remove(listener);
        }
    }

    /** True when a BLE connection is up and the shared FFF1 notification subscription is active. */
    public boolean isOtaLinkReady() {
        return activeConnection != null && otaNotifySubscribed;
    }

    /** Drop HID reports queued before an OTA session took over the link. */
    public void clearPendingHidForOta() {
        synchronized (hidWriteLock) {
            hidPendingMotion = null;
            hidKeyQueue.clear();
            hidWriteLock.notifyAll();
        }
    }

    private static OtaException mapBleWriteError(String what, Throwable t) {
        if (t instanceof BleGattException) {
            int status = ((BleGattException) t).getStatus();
            if (status == 5 || status == 15) {
                return new OtaException(OtaException.LOCAL_SECURITY,
                        "Bluetooth link is not paired/encrypted; the device rejected the write"
                                + " (GATT status " + status + "). Pair with PIN "
                                + PairingCodeManager.DEFAULT_PIN + " first.", t);
            }
            return new OtaException(OtaException.LOCAL_TRANSPORT,
                    what + " failed (GATT status " + status + ")", t);
        }
        if (t instanceof BleDisconnectedException || t instanceof BleAlreadyConnectedException) {
            return new OtaException(OtaException.LOCAL_TRANSPORT, what + " failed: BLE disconnected", t);
        }
        return new OtaException(OtaException.LOCAL_TRANSPORT, what + " failed: " + t, t);
    }

    /**
     * Send one whole CH9329 frame with an acknowledged write (WRITE_TYPE_DEFAULT) and wait for
     * the write callback. Takes FFF2 ownership before changing the shared characteristic's write
     * type and releases it once the write has settled.
     */
    public void otaWriteReliable(byte[] frame, int timeoutMs) throws OtaException {
        RxBleConnection connection = activeConnection;
        if (connection == null || !otaNotifySubscribed) {
            throw new OtaException(OtaException.LOCAL_TRANSPORT, "BLE link is not ready");
        }
        BluetoothGattCharacteristic characteristic = getBleEthWriteCharacteristic(connection);
        if (characteristic == null) {
            throw new OtaException(OtaException.LOCAL_TRANSPORT, "BLE write characteristic unavailable");
        }
        long acquireTimeout = Math.max(500L, Math.min(timeoutMs, 3000L));
        Object token = acquireFff2("ota", Math.max(FFF2_WRITE_ACK_EXPIRY_MS, acquireTimeout + 1500L),
                acquireTimeout);
        if (token == null) {
            throw new OtaException(OtaException.LOCAL_TIMEOUT, "BLE write characteristic busy (OTA)");
        }
        CountDownLatch latch = new CountDownLatch(1);
        final Throwable[] error = new Throwable[1];
        try {
            characteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
            connection.writeCharacteristic(characteristic, frame)
                    .subscribe(
                            writtenBytes -> latch.countDown(),
                            throwable -> {
                                error[0] = throwable;
                                latch.countDown();
                            });
        } catch (RuntimeException e) {
            releaseFff2(token);
            throw new OtaException(OtaException.LOCAL_TRANSPORT,
                    "BLE write failed to start: " + e.getMessage(), e);
        }
        try {
            if (!latch.await(Math.max(200L, Math.min(timeoutMs, 5000L)), TimeUnit.MILLISECONDS)) {
                releaseFff2(token);
                throw new OtaException(OtaException.LOCAL_TIMEOUT,
                        "BLE write callback timed out after " + timeoutMs + " ms");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            releaseFff2(token);
            throw new OtaException(OtaException.LOCAL_CANCELLED, "BLE write interrupted", e);
        }
        releaseFff2(token);
        if (error[0] != null) {
            throw mapBleWriteError("OTA write", error[0]);
        }
    }

    /**
     * Begin an OTA DATA stream of write-without-response frames. Takes exclusive FFF2 ownership
     * for the whole stream so the shared characteristic stays at WRITE_TYPE_NO_RESPONSE, and
     * resets the in-flight frame window (flow control).
     */
    public void otaBeginStream(int timeoutMs) throws OtaException {
        otaEndStream();
        RxBleConnection connection = activeConnection;
        if (connection == null || !otaNotifySubscribed) {
            throw new OtaException(OtaException.LOCAL_TRANSPORT, "BLE link is not ready");
        }
        BluetoothGattCharacteristic characteristic = getBleEthWriteCharacteristic(connection);
        if (characteristic == null) {
            throw new OtaException(OtaException.LOCAL_TRANSPORT, "BLE write characteristic unavailable");
        }
        long acquireTimeout = Math.max(500L, Math.min(timeoutMs, 3000L));
        Object token = acquireFff2("ota-stream", 600_000L, acquireTimeout);
        if (token == null) {
            throw new OtaException(OtaException.LOCAL_TIMEOUT, "BLE write characteristic busy (OTA)");
        }
        synchronized (otaStreamLock) {
            otaStreamToken = token;
            otaStreamCharacteristic = characteristic;
            otaStreamPermits = new Semaphore(OTA_STREAM_MAX_INFLIGHT, true);
            otaStreamError = null;
            otaStreamInFlight = 0;
        }
        synchronized (hidWriteLock) {
            hidPendingMotion = null;
            hidKeyQueue.clear();
            hidWriteLock.notifyAll();
        }
        characteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
    }

    /**
     * Queue one DATA frame as WRITE_TYPE_NO_RESPONSE. Back-pressure: at most
     * {@link #OTA_STREAM_MAX_INFLIGHT} frames are in flight; this method blocks until a permit
     * is free, then returns without waiting for that frame's callback.
     */
    public void otaWriteStreamFrame(byte[] frame, int timeoutMs) throws OtaException {
        Semaphore permits;
        Object token;
        BluetoothGattCharacteristic characteristic;
        synchronized (otaStreamLock) {
            token = otaStreamToken;
            permits = otaStreamPermits;
            characteristic = otaStreamCharacteristic;
            if (token == null || permits == null || characteristic == null) {
                throw new OtaException(OtaException.LOCAL_TRANSPORT, "OTA data stream is not active");
            }
            if (otaStreamError != null) {
                throw new OtaException(OtaException.LOCAL_TRANSPORT,
                        "BLE OTA data write failed: " + otaStreamError);
            }
        }
        RxBleConnection connection = activeConnection;
        if (connection == null) {
            throw new OtaException(OtaException.LOCAL_TRANSPORT, "BLE disconnected");
        }
        boolean acquired;
        try {
            acquired = permits.tryAcquire(Math.max(50L, timeoutMs), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OtaException(OtaException.LOCAL_CANCELLED, "OTA data write interrupted", e);
        }
        if (!acquired) {
            throw new OtaException(OtaException.LOCAL_TIMEOUT,
                    "BLE OTA data write back-pressure timed out");
        }
        synchronized (otaStreamLock) {
            if (otaStreamError != null) {
                permits.release();
                throw new OtaException(OtaException.LOCAL_TRANSPORT,
                        "BLE OTA data write failed: " + otaStreamError);
            }
            if (otaStreamToken != token) {
                permits.release();
                throw new OtaException(OtaException.LOCAL_TRANSPORT, "OTA data stream has ended");
            }
            otaStreamInFlight++;
        }
        try {
            connection.writeCharacteristic(characteristic, frame)
                    .subscribe(
                            writtenBytes -> onOtaStreamWriteDone(permits, null),
                            throwable -> onOtaStreamWriteDone(permits, throwable));
        } catch (RuntimeException e) {
            onOtaStreamWriteDone(permits, e);
            throw new OtaException(OtaException.LOCAL_TRANSPORT,
                    "BLE OTA data write failed to start: " + e.getMessage(), e);
        }
    }

    private void onOtaStreamWriteDone(Semaphore permits, @Nullable Throwable error) {
        synchronized (otaStreamLock) {
            if (otaStreamInFlight > 0) {
                otaStreamInFlight--;
            }
            if (error != null && otaStreamError == null) {
                otaStreamError = error;
                Log.e(TAG, LOG_PREFIX + "OTA data write error: " + error);
            }
            otaStreamLock.notifyAll();
        }
        permits.release();
    }

    /** Finish the OTA DATA stream: wait briefly for callbacks, then release FFF2 ownership. */
    public void otaEndStream() {
        Object token;
        synchronized (otaStreamLock) {
            token = otaStreamToken;
            if (token == null) {
                return;
            }
            long deadline = SystemClock.uptimeMillis() + 2000L;
            while (otaStreamInFlight > 0) {
                long remaining = deadline - SystemClock.uptimeMillis();
                if (remaining <= 0) {
                    break;
                }
                try {
                    otaStreamLock.wait(remaining);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            otaStreamToken = null;
            otaStreamPermits = null;
            otaStreamCharacteristic = null;
            otaStreamInFlight = 0;
        }
        releaseFff2(token);
    }

    /**
     * Reconnect to {@code device} for a firmware update: waits up to a short slice for the link
     * and notification subscription to become ready, (re)starting a connection attempt when none
     * is in progress. Returns false when the slice expires (the caller polls again).
     */
    public boolean otaReconnect(@NonNull RxBleDevice device, long timeoutMs) throws OtaException {
        if (rxBleClient == null) {
            throw new OtaException(OtaException.LOCAL_TRANSPORT, "RxBleClient is not initialized");
        }
        String mac = device.getMacAddress();
        long startedAt = SystemClock.uptimeMillis();
        long deadline = startedAt + Math.max(0L, Math.min(timeoutMs, 2000L));
        boolean rebuilt = false;
        while (true) {
            if (isOtaLinkReady() && connectedDevice != null
                    && mac.equalsIgnoreCase(connectedDevice.getMacAddress())) {
                return true;
            }
            boolean connecting;
            synchronized (connectingDevices) {
                connecting = connectingDevices.contains(mac);
            }
            if (!connecting) {
                boolean sameLinked = activeConnection != null && connectedDevice != null
                        && mac.equalsIgnoreCase(connectedDevice.getMacAddress());
                if (!sameLinked) {
                    if (activeConnection != null || connectedDevice != null) {
                        teardownCurrentConnection();
                    }
                    connectToDevice(device);
                } else if (!isOtaLinkReady() && !rebuilt
                        && SystemClock.uptimeMillis() - startedAt >= 400L) {
                    // GATT still up but notifications never finished subscribing (e.g. stale
                    // link after the device rebooted): rebuild once and keep waiting.
                    rebuilt = true;
                    teardownCurrentConnection();
                    connectToDevice(device);
                }
            }
            long remaining = deadline - SystemClock.uptimeMillis();
            if (remaining <= 0) {
                return false;
            }
            try {
                Thread.sleep(Math.min(remaining, 150L));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new OtaException(OtaException.LOCAL_CANCELLED, "Reconnect interrupted", e);
            }
        }
    }

    /** Tear down the current GATT link and immediately start reconnecting to the same device. */
    public void otaRebuildLink(@Nullable RxBleDevice device) {
        if (device == null) {
            return;
        }
        Log.i(TAG, LOG_PREFIX + "OTA: rebuilding link to "
                + sanitizeDeviceName(device.getName()) + " (" + device.getMacAddress() + ")");
        teardownCurrentConnection();
        connectToDevice(device);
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
        otaEndStream();
        otaNotifySubscribed = false;
        connectionDisposables.dispose();
        bleEthWriteExecutor.shutdownNow();
        stopHidWriter();
        stopRssiPolling();
        stopRenameScan();
        if (connectedDevice != null) {
            notifyBluetoothDisconnected(connectedDevice);
        }
        activeConnection = null;
        resetWriteCharacteristicCache();
        connectedDevice = null;
        stopReconnect();
        clearRenameReconnectState();
        Log.v(TAG, LOG_PREFIX + "BluetoothService destroyed");
    }

    public void disconnect() {
        if (activeConnection != null) {
            RxBleDevice previousDevice = connectedDevice;
            otaEndStream();
            stopHostLockBleNotifications();
            connectionDisposables.clear();
            stopRssiPolling();
            activeConnection = null;
            resetWriteCharacteristicCache();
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
        otaEndStream();
        stopHostLockBleNotifications();
        stopBleEthNotifications();
        stopRssiPolling();
        stopReconnect();
        connectionDisposables.clear();
        activeConnection = null;
        resetWriteCharacteristicCache();
        connectedDevice = null;
        synchronized (connectingDevices) {
            connectingDevices.clear();
        }
    }
}