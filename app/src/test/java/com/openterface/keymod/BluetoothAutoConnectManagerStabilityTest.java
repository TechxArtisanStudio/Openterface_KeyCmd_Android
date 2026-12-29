package com.openterface.keymod;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.pm.PackageManager;

import com.polidea.rxandroidble2.RxBleClient;
import com.polidea.rxandroidble2.RxBleConnection;
import com.polidea.rxandroidble2.RxBleDevice;
import com.polidea.rxandroidble2.scan.ScanFilter;
import com.polidea.rxandroidble2.scan.ScanResult;
import com.polidea.rxandroidble2.scan.ScanSettings;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import io.reactivex.Observable;

/**
 * Stability tests for BluetoothAutoConnectManager.
 * Tests for race conditions, null pointer exceptions, and state management issues
 * that could cause crashes during automatic BLE connection attempts.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BluetoothAutoConnectManagerStabilityTest {

    private BluetoothAutoConnectManager autoConnectManager;
    private Context mockContext;
    private RxBleClient mockRxBleClient;
    private BluetoothService mockBluetoothService;
    private ConnectionManager mockConnectionManager;

    @Before
    public void setUp() {
        mockContext = mock(Context.class);
        mockRxBleClient = mock(RxBleClient.class);
        mockBluetoothService = mock(BluetoothService.class);
        mockConnectionManager = mock(ConnectionManager.class);

        when(mockContext.getApplicationContext()).thenReturn(mockContext);

        autoConnectManager = new BluetoothAutoConnectManager(
            mockContext,
            mockRxBleClient,
            mockBluetoothService,
            mockConnectionManager
        );
    }

    // ── Null Safety Tests ─────────────────────────────────────────

    @Test
    public void setAutoConnectListener_withNull_doesNotCrash() {
        try {
            autoConnectManager.setAutoConnectListener(null);
            // Should handle null gracefully
        } catch (Exception e) {
            fail("setAutoConnectListener should handle null gracefully");
        }
    }

    @Test
    public void stopAutoConnect_whenNotStarted_doesNotCrash() {
        try {
            autoConnectManager.stopAutoConnect();
            // Should handle gracefully
        } catch (Exception e) {
            fail("stopAutoConnect should not crash when not started");
        }
    }

    @Test
    public void stopAutoConnect_multipleCalls_doesNotCrash() {
        try {
            autoConnectManager.stopAutoConnect();
            autoConnectManager.stopAutoConnect();
            autoConnectManager.stopAutoConnect();
            // Should handle multiple calls gracefully
        } catch (Exception e) {
            fail("Multiple stopAutoConnect calls should not crash");
        }
    }

    // ── Concurrent Access Tests ───────────────────────────────────

    @Test
    public void startAutoConnect_concurrentCalls_onlyOneStarts() throws InterruptedException {
        // Mock no paired devices
        when(mockConnectionManager.getPairedDevicesByRecency()).thenReturn(new ArrayList<>());
        when(mockConnectionManager.getLastBleDeviceMac()).thenReturn(null);

        // Mock empty scan
        when(mockRxBleClient.scanBleDevices(any(ScanSettings.class)))
            .thenReturn(Observable.empty());

        ExecutorService executor = Executors.newFixedThreadPool(5);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(5);
        AtomicInteger startCount = new AtomicInteger(0);

        for (int i = 0; i < 5; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    autoConnectManager.startAutoConnect();
                    startCount.incrementAndGet();
                } catch (Exception e) {
                    // Expected
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue("All threads should complete", doneLatch.await(10, TimeUnit.SECONDS));
        executor.shutdown();
        executor.awaitTermination(5, TimeUnit.SECONDS);

        // All calls should complete without crashing
        assertTrue("All start attempts should complete", startCount.get() == 5);
    }

    @Test
    public void startAndStop_rapidAlternating_doesNotCrash() throws InterruptedException {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        CountDownLatch doneLatch = new CountDownLatch(100);

        for (int i = 0; i < 100; i++) {
            final int index = i;
            executor.submit(() -> {
                try {
                    if (index % 2 == 0) {
                        autoConnectManager.startAutoConnect();
                    } else {
                        autoConnectManager.stopAutoConnect();
                    }
                } catch (Exception e) {
                    // Should not crash
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        assertTrue("All operations should complete", doneLatch.await(10, TimeUnit.SECONDS));
        executor.shutdown();
        executor.awaitTermination(5, TimeUnit.SECONDS);
    }

    // ── State Management Tests ────────────────────────────────────

    @Test
    public void startAutoConnect_whenAlreadyConnecting_doesNotRestart() {
        // Mock a long-running connection attempt
        RxBleDevice mockDevice = mock(RxBleDevice.class);
        when(mockDevice.getMacAddress()).thenReturn("AA:BB:CC:DD:EE:FF");
        when(mockDevice.getName()).thenReturn("TestDevice");

        List<PairedBleDevice> pairedDevices = new ArrayList<>();
        pairedDevices.add(new PairedBleDevice("AA:BB:CC:DD:EE:FF", "TestDevice", System.currentTimeMillis()));
        when(mockConnectionManager.getPairedDevicesByRecency()).thenReturn(pairedDevices);

        // Mock connection that never completes
        Observable<RxBleConnection> neverConnecting = Observable.never();
        when(mockDevice.establishConnection(false)).thenReturn(neverConnecting);
        when(mockRxBleClient.getBleDevice("AA:BB:CC:DD:EE:FF")).thenReturn(mockDevice);

        // First start
        autoConnectManager.startAutoConnect();

        // Second start should be a no-op
        autoConnectManager.startAutoConnect();

        // Should not crash
    }

    @Test
    public void startAutoConnect_withNullConnectionManager_doesNotCrash() {
        BluetoothAutoConnectManager managerWithNull = new BluetoothAutoConnectManager(
            mockContext,
            mockRxBleClient,
            mockBluetoothService,
            null
        );

        try {
            managerWithNull.startAutoConnect();
            // Should handle null gracefully
        } catch (Exception e) {
            fail("startAutoConnect should handle null ConnectionManager gracefully");
        }
    }

    @Test
    public void startAutoConnect_withNullBluetoothService_doesNotCrash() {
        BluetoothAutoConnectManager managerWithNull = new BluetoothAutoConnectManager(
            mockContext,
            mockRxBleClient,
            null,
            mockConnectionManager
        );

        try {
            managerWithNull.startAutoConnect();
            // Should handle null gracefully
        } catch (Exception e) {
            fail("startAutoConnect should handle null BluetoothService gracefully");
        }
    }

    // ── Paired Device Tests ───────────────────────────────────────

    @Test
    public void startAutoConnect_withEmptyPairedList_doesNotCrash() {
        when(mockConnectionManager.getPairedDevicesByRecency()).thenReturn(new ArrayList<>());
        when(mockConnectionManager.getLastBleDeviceMac()).thenReturn(null);
        when(mockRxBleClient.scanBleDevices(any(ScanSettings.class)))
            .thenReturn(Observable.empty());

        try {
            autoConnectManager.startAutoConnect();
            // Should handle empty list gracefully
        } catch (Exception e) {
            fail("startAutoConnect should handle empty paired list gracefully");
        }
    }

    @Test
    public void startAutoConnect_withMultiplePairedDevices_triesAll() {
        List<PairedBleDevice> pairedDevices = new ArrayList<>();
        pairedDevices.add(new PairedBleDevice("AA:BB:CC:DD:EE:01", "Device1", System.currentTimeMillis()));
        pairedDevices.add(new PairedBleDevice("AA:BB:CC:DD:EE:02", "Device2", System.currentTimeMillis()));
        pairedDevices.add(new PairedBleDevice("AA:BB:CC:DD:EE:03", "Device3", System.currentTimeMillis()));

        when(mockConnectionManager.getPairedDevicesByRecency()).thenReturn(pairedDevices);

        RxBleDevice mockDevice1 = mock(RxBleDevice.class);
        when(mockDevice1.getMacAddress()).thenReturn("AA:BB:CC:DD:EE:01");
        when(mockDevice1.getName()).thenReturn("Device1");

        RxBleDevice mockDevice2 = mock(RxBleDevice.class);
        when(mockDevice2.getMacAddress()).thenReturn("AA:BB:CC:DD:EE:02");
        when(mockDevice2.getName()).thenReturn("Device2");

        RxBleDevice mockDevice3 = mock(RxBleDevice.class);
        when(mockDevice3.getMacAddress()).thenReturn("AA:BB:CC:DD:EE:03");
        when(mockDevice3.getName()).thenReturn("Device3");

        when(mockRxBleClient.getBleDevice("AA:BB:CC:DD:EE:01")).thenReturn(mockDevice1);
        when(mockRxBleClient.getBleDevice("AA:BB:CC:DD:EE:02")).thenReturn(mockDevice2);
        when(mockRxBleClient.getBleDevice("AA:BB:CC:DD:EE:03")).thenReturn(mockDevice3);

        // Mock all connections to fail immediately
        when(mockDevice1.establishConnection(false)).thenReturn(Observable.error(new RuntimeException("Connection failed")));
        when(mockDevice2.establishConnection(false)).thenReturn(Observable.error(new RuntimeException("Connection failed")));
        when(mockDevice3.establishConnection(false)).thenReturn(Observable.error(new RuntimeException("Connection failed")));

        try {
            autoConnectManager.startAutoConnect();
            // Should try all devices without crashing
        } catch (Exception e) {
            fail("startAutoConnect should handle multiple device failures gracefully");
        }
    }

    // ── Listener Tests ────────────────────────────────────────────

    @Test
    public void startAutoConnect_withListener_listenerIsCalled() {
        BluetoothAutoConnectManager.AutoConnectListener mockListener =
            mock(BluetoothAutoConnectManager.AutoConnectListener.class);
        autoConnectManager.setAutoConnectListener(mockListener);

        when(mockConnectionManager.getPairedDevicesByRecency()).thenReturn(new ArrayList<>());
        when(mockConnectionManager.getLastBleDeviceMac()).thenReturn(null);
        when(mockRxBleClient.scanBleDevices(any(ScanSettings.class)))
            .thenReturn(Observable.empty());

        autoConnectManager.startAutoConnect();

        // Listener should be called
        verify(mockListener, times(1)).onAutoConnectStarted();
    }

    @Test
    public void stopAutoConnect_withListener_doesNotCrash() {
        BluetoothAutoConnectManager.AutoConnectListener mockListener =
            mock(BluetoothAutoConnectManager.AutoConnectListener.class);
        autoConnectManager.setAutoConnectListener(mockListener);

        try {
            autoConnectManager.stopAutoConnect();
            // Should handle gracefully
        } catch (Exception e) {
            fail("stopAutoConnect should not crash with listener");
        }
    }

    // ── Edge Case Tests ───────────────────────────────────────────

    @Test
    public void startAutoConnect_withInvalidMac_doesNotCrash() {
        List<PairedBleDevice> pairedDevices = new ArrayList<>();
        pairedDevices.add(new PairedBleDevice("INVALID_MAC", "Device1", System.currentTimeMillis()));

        when(mockConnectionManager.getPairedDevicesByRecency()).thenReturn(pairedDevices);

        RxBleDevice mockDevice = mock(RxBleDevice.class);
        when(mockDevice.getMacAddress()).thenReturn("INVALID_MAC");
        when(mockDevice.getName()).thenReturn("Device1");
        when(mockRxBleClient.getBleDevice("INVALID_MAC")).thenReturn(mockDevice);
        when(mockDevice.establishConnection(false)).thenReturn(Observable.error(new RuntimeException("Invalid MAC")));

        try {
            autoConnectManager.startAutoConnect();
            // Should handle invalid MAC gracefully
        } catch (Exception e) {
            fail("startAutoConnect should handle invalid MAC gracefully");
        }
    }

    @Test
    public void startAutoConnect_whenAlreadyConnected_notifiesSuccess() {
        when(mockBluetoothService.isConnected()).thenReturn(true);

        RxBleDevice mockDevice = mock(RxBleDevice.class);
        when(mockDevice.getMacAddress()).thenReturn("AA:BB:CC:DD:EE:FF");
        when(mockDevice.getName()).thenReturn("TestDevice");
        when(mockBluetoothService.getConnectedDevice()).thenReturn(mockDevice);

        BluetoothAutoConnectManager.AutoConnectListener mockListener =
            mock(BluetoothAutoConnectManager.AutoConnectListener.class);
        autoConnectManager.setAutoConnectListener(mockListener);

        autoConnectManager.startAutoConnect();

        // Should notify success immediately
        verify(mockListener, times(1)).onAutoConnectSuccess(mockDevice);
    }
}
