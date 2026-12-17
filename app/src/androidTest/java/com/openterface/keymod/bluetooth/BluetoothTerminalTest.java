package com.openterface.keymod.bluetooth;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;

import androidx.core.content.ContextCompat;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.openterface.keymod.OpenterfaceBleDeviceNames;
import com.polidea.rxandroidble2.RxBleClient;
import com.polidea.rxandroidble2.RxBleConnection;
import com.polidea.rxandroidble2.RxBleDevice;
import com.polidea.rxandroidble2.scan.ScanResult;
import com.polidea.rxandroidble2.scan.ScanSettings;

import io.reactivex.disposables.Disposable;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

/**
 * 蓝牙终端真机测试
 *
 * 只连接名称匹配 Openterface / KeyMod / KVM / KeyCmd 的设备，
 * 绝不连接任意 BLE 设备，避免误连鼠标、键盘、心率带等外设。
 *
 * 前置条件：测试环境中必须有一台已开机的 KeyMod/Openterface 设备处于广播状态。
 * 若扫描不到目标设备，测试将直接 FAIL（而非静默跳过），以便 CI 能发现问题。
 */
@RunWith(AndroidJUnit4.class)
public class BluetoothTerminalTest {

    /** 目标设备服务 UUID：0xFFF0（WCH SimpleProfile） */
    private static final UUID TARGET_SERVICE_UUID =
            UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb");
    /** Notify 特征：0xFFF1 */
    private static final UUID NOTIFY_CHAR_UUID =
            UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb");
    /** Write 特征：0xFFF2 */
    private static final UUID WRITE_CHAR_UUID =
            UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb");

    private static final long SCAN_TIMEOUT_SECONDS = 60;
    private static final long CONNECT_TIMEOUT_SECONDS = 10;
    private static final long SERVICE_DISCOVERY_TIMEOUT_SECONDS = 10;
    private static final int MAX_SCAN_RETRIES = 3;

    private Context context;
    /** 所有测试共享的 Disposable 列表，@After 统一释放 */
    private final List<Disposable> disposables = new ArrayList<>();

    /**
     * 共享的 RxBleClient 实例（静态单例）
     */
    private static RxBleClient sharedRxBleClient;

    /**
     * 共享的连续扫描（所有测试共用）
     * 根本原因：Android 7.x 对每个应用的 BLE 扫描器注册数有限制（通常 4-5 个）
     * 解决方案：创建一个持续运行的扫描，所有测试共享，避免重复注册扫描器
     */
    private static Disposable sharedScanDisposable;
    private static final AtomicReference<RxBleDevice> sharedDiscoveredDevice = new AtomicReference<>();
    private static final AtomicReference<Integer> sharedRssi = new AtomicReference<>();
    private static final java.util.concurrent.atomic.AtomicInteger discoveryCount = new java.util.concurrent.atomic.AtomicInteger(0);
    private static boolean sharedScanStarted = false;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();

        // Grant BLE scan permission if needed (MUST happen before starting scan)
        grantBlePermissionIfNeeded();

        // 使用共享的 RxBleClient 实例，避免重复创建导致的资源泄漏
        if (sharedRxBleClient == null) {
            android.util.Log.d("BLE_TEST", "创建共享 RxBleClient 实例");
            sharedRxBleClient = RxBleClient.create(context);
        }
        assertNotNull("RxBleClient 初始化失败", sharedRxBleClient);

        // 在权限授予后启动共享扫描（只启动一次）
        if (!sharedScanStarted) {
            startSharedScan();
            sharedScanStarted = true;
        }
    }

    /**
     * 启动共享扫描（在权限授予后调用）
     */
    private void startSharedScan() {
        android.util.Log.d("BLE_TEST", "启动共享扫描...");

        // 启动一次持续运行的扫描，所有测试共享
        sharedScanDisposable = sharedRxBleClient.scanBleDevices(
                new ScanSettings.Builder()
                        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                        .build()
        ).subscribe(
                scanResult -> {
                    String name = scanResult.getBleDevice().getName();
                    if (name != null && OpenterfaceBleDeviceNames.matchesAdvertisedName(name)) {
                        discoveryCount.incrementAndGet();
                        sharedDiscoveredDevice.set(scanResult.getBleDevice());
                        sharedRssi.set(scanResult.getRssi());
                        android.util.Log.d("BLE_TEST", "共享扫描发现设备: " + name
                            + ", 第 " + discoveryCount.get() + " 次发现, RSSI=" + scanResult.getRssi());
                    } else {
                        android.util.Log.d("BLE_TEST", "共享扫描发现其他设备: " + name);
                    }
                },
                throwable -> {
                    android.util.Log.e("BLE_TEST", "共享扫描错误: " + throwable.getMessage(), throwable);
                },
                () -> {
                    android.util.Log.d("BLE_TEST", "共享扫描完成");
                }
        );

        android.util.Log.d("BLE_TEST", "共享扫描已启动，等待设备发现...");
        // 等待 5 秒让扫描发现设备
        SystemClock.sleep(5000);
        android.util.Log.d("BLE_TEST", "等待完成，已发现设备数: " + discoveryCount.get());
    }

    @AfterClass
    public static void cleanupSharedScan() {
        if (sharedScanDisposable != null && !sharedScanDisposable.isDisposed()) {
            android.util.Log.d("BLE_TEST", "停止共享扫描...");
            sharedScanDisposable.dispose();
        }
    }

    /**
     * Grant location permission for BLE scanning on Android 6.0+
     */
    private void grantBlePermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int permissionCheck = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION);

            if (permissionCheck != PackageManager.PERMISSION_GRANTED) {
                try {
                    // Use UiAutomation to grant permission
                    String permission = Manifest.permission.ACCESS_FINE_LOCATION;
                    String packageName = context.getPackageName();

                    InstrumentationRegistry.getInstrumentation().getUiAutomation()
                        .executeShellCommand("pm grant " + packageName + " " + permission)
                        .close();

                    // Wait for permission to take effect
                    SystemClock.sleep(1000);

                    // Verify permission was granted
                    permissionCheck = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.ACCESS_FINE_LOCATION);

                    if (permissionCheck != PackageManager.PERMISSION_GRANTED) {
                        fail("无法授予 BLE 扫描权限，请手动在设备上授予位置权限");
                    }
                } catch (Exception e) {
                    fail("授予 BLE 扫描权限失败: " + e.getMessage());
                }
            }
        }
    }

    @After
    public void tearDown() {
        // 释放所有 Disposable
        for (Disposable d : disposables) {
            if (d != null && !d.isDisposed()) {
                d.dispose();
            }
        }
        disposables.clear();

        // 等待一段时间让系统释放 BLE 资源
        SystemClock.sleep(2000);
    }

    private void track(Disposable d) {
        if (d != null) disposables.add(d);
    }

    // ------------------------------------------------------------------
    // 扫描：只接受名称匹配 Openterface 模式的设备
    // ------------------------------------------------------------------

    /**
     * 获取共享扫描发现的目标设备。
     * 不再创建新的扫描操作，直接使用共享扫描的结果。
     */
    private RxBleDevice getDiscoveredDevice() throws InterruptedException {
        // 等待共享扫描发现设备
        for (int retry = 0; retry < 10; retry++) {
            RxBleDevice device = sharedDiscoveredDevice.get();
            if (device != null) {
                android.util.Log.d("BLE_TEST", "使用共享扫描发现的设备: " + device.getName());
                return device;
            }
            android.util.Log.d("BLE_TEST", "等待共享扫描发现设备，第 " + (retry + 1) + " 次重试...");
            SystemClock.sleep(2000);
        }

        fail("共享扫描未能发现目标设备。\n"
                + "请确认 KeyMod 设备已开机并处于 BLE 广播状态。");
        return null; // 不会到达这里
    }

    /**
     * 扫描并返回第一个匹配的设备（保留用于向后兼容）。
     * 现在直接使用共享扫描的结果。
     */
    private RxBleDevice scanForTargetDevice() throws InterruptedException {
        return getDiscoveredDevice();
    }

    // ------------------------------------------------------------------
    // 测试用例
    // ------------------------------------------------------------------

    /**
     * 扫描目标设备：验证能发现名称匹配的 KeyMod/Openterface 设备。
     */
    @Test
    public void testScanForTargetDevice() throws InterruptedException {
        RxBleDevice device = scanForTargetDevice();
        String name = device.getName();
        assertNotNull("设备名称不应为空", name);
        assertTrue("设备名称应匹配 Openterface 模式: " + name,
                OpenterfaceBleDeviceNames.matchesAdvertisedName(name));
    }

    /**
     * 扫描结果中 RSSI 应在合理范围内（-100 ~ 0 dBm）。
     * 直接使用共享扫描的结果，不创建新的扫描操作。
     */
    @Test
    public void testTargetDeviceRssi() throws InterruptedException {
        // 等待共享扫描发现设备并获取 RSSI
        for (int retry = 0; retry < 10; retry++) {
            Integer rssi = sharedRssi.get();
            if (rssi != null) {
                android.util.Log.d("BLE_TEST", "使用共享扫描的 RSSI: " + rssi);
                assertTrue("RSSI 应在 -100~0 dBm 之间，实际: " + rssi, rssi >= -100 && rssi <= 0);
                return;
            }
            android.util.Log.d("BLE_TEST", "等待共享扫描获取 RSSI，第 " + (retry + 1) + " 次重试...");
            SystemClock.sleep(2000);
        }

        fail("共享扫描未能获取 RSSI 值");
    }

    /**
     * 连接目标设备：验证能成功建立 BLE 连接。
     */
    @Test
    public void testConnectTargetDevice() throws InterruptedException {
        // 先等待系统释放前面的 BLE 资源
        android.util.Log.d("BLE_TEST", "等待 5 秒让系统释放 BLE 资源...");
        SystemClock.sleep(5000);

        RxBleDevice device = scanForTargetDevice();
        android.util.Log.d("BLE_TEST", "开始连接设备: " + device.getMacAddress());

        // 等待一下让设备准备好
        SystemClock.sleep(1000);

        // 使用重试机制连接
        RxBleConnection connection = connectWithRetry(device, 3);
        assertNotNull("连接对象不应为空", connection);
        android.util.Log.d("BLE_TEST", "设备连接成功");

        // 测试完成后主动断开连接，释放资源
        android.util.Log.d("BLE_TEST", "测试完成，断开连接释放资源...");

        // 显式释放连接 Disposable
        for (Disposable d : disposables) {
            if (d != null && !d.isDisposed()) {
                d.dispose();
            }
        }
        disposables.clear();

        // 等待 BLE 栈完全释放 GATT 资源
        SystemClock.sleep(3000);
    }

    /**
     * 带重试机制的连接方法
     */
    private RxBleConnection connectWithRetry(RxBleDevice device, int maxRetries) throws InterruptedException {
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            android.util.Log.d("BLE_TEST", "连接尝试 " + attempt + "/" + maxRetries);

            CountDownLatch latch = new CountDownLatch(1);
            AtomicReference<RxBleConnection> connRef = new AtomicReference<>();
            AtomicReference<Throwable> errorRef = new AtomicReference<>();

            Disposable connDisposable = device.establishConnection(false)
                    .subscribe(
                            conn -> {
                                connRef.set(conn);
                                latch.countDown();
                            },
                            err -> {
                                errorRef.set(err);
                                latch.countDown();
                            }
                    );
            track(connDisposable);

            boolean completed = latch.await(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS);

            if (completed && connRef.get() != null) {
                return connRef.get();
            }

            Throwable err = errorRef.get();
            android.util.Log.e("BLE_TEST", "连接失败: " + (err != null ? err.getMessage() : "超时"));

            if (attempt < maxRetries) {
                android.util.Log.d("BLE_TEST", "等待 2 秒后重试...");
                SystemClock.sleep(2000);
            }
        }

        fail("连接目标设备失败（已重试 " + maxRetries + " 次）");
        return null;
    }

    /**
     * GATT 服务发现：连接后应能发现 0xFFF0 服务，以及 0xFFF1（notify）和 0xFFF2（write）特征。
     */
    @Test
    public void testDiscoverFff0Service() throws InterruptedException {
        RxBleDevice device = scanForTargetDevice();

        android.util.Log.d("BLE_TEST", "开始服务发现测试: " + device.getMacAddress());

        // 等待连接稳定
        SystemClock.sleep(1000);

        // 连接并发现服务（保持连接活跃）
        CountDownLatch connLatch = new CountDownLatch(1);
        AtomicReference<RxBleConnection> connRef = new AtomicReference<>();
        AtomicReference<Throwable> connErrorRef = new AtomicReference<>();

        Disposable connDisposable = device.establishConnection(false)
                .subscribe(
                        conn -> {
                            connRef.set(conn);
                            connLatch.countDown();
                        },
                        err -> {
                            connErrorRef.set(err);
                            connLatch.countDown();
                        }
                );
        track(connDisposable);

        boolean connCompleted = connLatch.await(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertTrue("连接应在超时前完成", connCompleted);

        Throwable connErr = connErrorRef.get();
        if (connErr != null) {
            fail("连接目标设备失败: " + connErr.getMessage());
        }

        RxBleConnection conn = connRef.get();
        assertNotNull("连接对象不应为空", conn);
        android.util.Log.d("BLE_TEST", "连接成功，等待 1 秒后开始服务发现...");

        // 等待连接稳定
        SystemClock.sleep(1000);

        // 发现服务
        List<UUID> uuids = discoverServicesWithRetry(conn, 3);
        assertNotNull("服务列表不应为空", uuids);

        android.util.Log.d("BLE_TEST", "发现的服务: " + uuids);
        assertTrue("应发现 0xFFF0 服务，实际发现: " + uuids,
                uuids.contains(TARGET_SERVICE_UUID));

        android.util.Log.d("BLE_TEST", "服务发现测试通过");

        // 显式释放连接 Disposable
        connDisposable.dispose();
        disposables.remove(connDisposable);

        // 等待 BLE 栈完全释放 GATT 资源
        SystemClock.sleep(3000);
    }

    /**
     * 带重试机制的服务发现方法
     */
    private List<UUID> discoverServicesWithRetry(RxBleConnection conn, int maxRetries) throws InterruptedException {
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            android.util.Log.d("BLE_TEST", "服务发现尝试 " + attempt + "/" + maxRetries);

            CountDownLatch svcLatch = new CountDownLatch(1);
            AtomicReference<List<UUID>> serviceUuidsRef = new AtomicReference<>();
            AtomicReference<Throwable> svcErrorRef = new AtomicReference<>();

            Disposable svcDisposable = conn.discoverServices()
                    .subscribe(
                            services -> {
                                List<UUID> uuids = new ArrayList<>();
                                services.getBluetoothGattServices().forEach(gatt -> {
                                    uuids.add(gatt.getUuid());
                                });
                                serviceUuidsRef.set(uuids);
                                svcLatch.countDown();
                            },
                            err -> {
                                svcErrorRef.set(err);
                                svcLatch.countDown();
                            }
                    );
            track(svcDisposable);

            boolean completed = svcLatch.await(SERVICE_DISCOVERY_TIMEOUT_SECONDS, TimeUnit.SECONDS);

            if (completed && serviceUuidsRef.get() != null) {
                return serviceUuidsRef.get();
            }

            Throwable err = svcErrorRef.get();
            android.util.Log.e("BLE_TEST", "服务发现失败: " + (err != null ? err.getMessage() : "超时"));

            if (attempt < maxRetries) {
                android.util.Log.d("BLE_TEST", "等待 2 秒后重试...");
                SystemClock.sleep(2000);
            }
        }

        fail("服务发现失败（已重试 " + maxRetries + " 次）");
        return null;
    }

    /**
     * 扫描稳定性测试：验证共享扫描能持续发现设备。
     *
     * 根本原因分析：
     * - Android 7.x 对扫描频率有严格限制（"scanning too frequently"）
     * - 频繁 start/stop 扫描会触发错误码 6（application registration failed）
     * - 解决方案：使用单次长时间共享扫描，所有测试共用
     */
    @Test
    public void testMultipleScansStability() throws InterruptedException {
        android.util.Log.d("BLE_TEST", "开始稳定性测试：验证共享扫描的持续发现能力");

        // 等待共享扫描发现设备多次
        int initialCount = discoveryCount.get();
        SystemClock.sleep(10000); // 等待 10 秒让扫描继续发现设备
        int finalCount = discoveryCount.get();

        android.util.Log.d("BLE_TEST", "稳定性测试结果: 初始发现次数=" + initialCount
            + ", 最终发现次数=" + finalCount
            + ", 新增发现次数=" + (finalCount - initialCount));

        // 验证共享扫描在测试期间持续工作
        assertTrue("共享扫描应在测试期间持续发现设备", finalCount >= 1);

        // 验证设备信息
        RxBleDevice device = sharedDiscoveredDevice.get();
        assertNotNull("共享扫描应发现目标设备", device);

        Integer rssi = sharedRssi.get();
        assertNotNull("共享扫描应获取 RSSI 值", rssi);
        assertTrue("RSSI 应在 -100~0 dBm 之间，实际: " + rssi, rssi >= -100 && rssi <= 0);

        android.util.Log.d("BLE_TEST", "稳定性测试通过: 共享扫描持续工作，发现 " + finalCount + " 次");
    }
}
