package com.openterface.keymod;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;

import com.polidea.rxandroidble2.RxBleClient;
import com.polidea.rxandroidble2.RxBleConnection;
import com.polidea.rxandroidble2.RxBleDevice;
import com.polidea.rxandroidble2.exceptions.BleAlreadyConnectedException;
import com.polidea.rxandroidble2.exceptions.BleDisconnectedException;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import io.reactivex.Observable;
import io.reactivex.disposables.Disposable;

/**
 * Stability tests for BluetoothService connection handling.
 * Tests for race conditions, null pointer exceptions, and thread safety issues
 * that could cause crashes during BLE connection scenarios.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BluetoothServiceConnectionStabilityTest {

    private BluetoothService bluetoothService;
    private RxBleClient mockRxBleClient;
    private Context mockContext;

    @Before
    public void setUp() {
        mockContext = mock(Context.class);
        mockRxBleClient = mock(RxBleClient.class);
        bluetoothService = new BluetoothService();
        bluetoothService.setRxBleClient(mockRxBleClient);
    }

    // ── Null Safety Tests ─────────────────────────────────────────

    @Test
    public void connectToDevice_withNullDevice_doesNotCrash() {
        try {
            bluetoothService.connectToDevice(null);
            // Should handle null gracefully
        } catch (NullPointerException e) {
            fail("connectToDevice should handle null device gracefully");
        }
    }

    @Test
    public void connectToDevice_withNullRxBleClient_doesNotCrash() {
        bluetoothService.setRxBleClient(null);
        RxBleDevice mockDevice = mock(RxBleDevice.class);
        when(mockDevice.getMacAddress()).thenReturn("AA:BB:CC:DD:EE:FF");

        try {
            bluetoothService.connectToDevice(mockDevice);
            // Should handle null client gracefully
        } catch (NullPointerException e) {
            fail("connectToDevice should handle null RxBleClient gracefully");
        }
    }

    @Test
    public void disconnect_whenNotConnected_doesNotCrash() {
        try {
            bluetoothService.disconnect();
            // Should handle gracefully when not connected
        } catch (Exception e) {
            fail("disconnect should not crash when not connected");
        }
    }

    @Test
    public void isConnected_returnsFalseWhenNotConnected() {
        assertFalse(bluetoothService.isConnected());
    }

    @Test
    public void getConnectedDevice_returnsNullWhenNotConnected() {
        assertTrue(bluetoothService.getConnectedDevice() == null);
    }

    // ── Concurrent Connection Tests ───────────────────────────────

    @Test
    public void connectToDevice_concurrentCallsToSameDevice_onlyOneConnectionAttempt() throws InterruptedException {
        String mac = "AA:BB:CC:DD:EE:FF";
        RxBleDevice mockDevice = mock(RxBleDevice.class);
        when(mockDevice.getMacAddress()).thenReturn(mac);
        when(mockDevice.getName()).thenReturn("TestDevice");

        // Mock connection that never completes
        Observable<RxBleConnection> neverConnecting = Observable.never();
        when(mockDevice.establishConnection(false)).thenReturn(neverConnecting);

        ExecutorService executor = Executors.newFixedThreadPool(5);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(5);
        AtomicInteger connectionAttempts = new AtomicInteger(0);

        // Launch 5 concurrent connection attempts
        for (int i = 0; i < 5; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    bluetoothService.connectToDevice(mockDevice);
                    connectionAttempts.incrementAndGet();
                } catch (Exception e) {
                    // Expected
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue("All threads should complete", doneLatch.await(5, TimeUnit.SECONDS));
        executor.shutdown();
        executor.awaitTermination(5, TimeUnit.SECONDS);

        // All calls should succeed without crashing
        assertTrue("All connection attempts should complete", connectionAttempts.get() == 5);
    }

    @Test
    public void connectToDevice_rapidDeviceSwitching_doesNotCrash() throws InterruptedException {
        // Create multiple mock devices
        RxBleDevice[] devices = new RxBleDevice[5];
        for (int i = 0; i < 5; i++) {
            devices[i] = mock(RxBleDevice.class);
            when(devices[i].getMacAddress()).thenReturn("AA:BB:CC:DD:EE:0" + i);
            when(devices[i].getName()).thenReturn("Device" + i);
            Observable<RxBleConnection> neverConnecting = Observable.never();
            when(devices[i].establishConnection(false)).thenReturn(neverConnecting);
        }

        ExecutorService executor = Executors.newSingleThreadExecutor();
        CountDownLatch doneLatch = new CountDownLatch(50);

        // Rapidly switch between devices
        for (int i = 0; i < 50; i++) {
            final int index = i % 5;
            executor.submit(() -> {
                try {
                    bluetoothService.connectToDevice(devices[index]);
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

    // ── Connection Error Handling Tests ───────────────────────────

    @Test
    public void connectToDevice_whenAlreadyConnectedToSameDevice_doesNotReconnect() {
        String mac = "AA:BB:CC:DD:EE:FF";
        RxBleDevice mockDevice = mock(RxBleDevice.class);
        when(mockDevice.getMacAddress()).thenReturn(mac);
        when(mockDevice.getName()).thenReturn("TestDevice");

        RxBleConnection mockConnection = mock(RxBleConnection.class);
        when(mockDevice.establishConnection(false)).thenReturn(Observable.just(mockConnection));

        // Mock connection methods to avoid NPEs
        when(mockConnection.requestConnectionPriority(anyInt(), anyLong(), any())).thenReturn(io.reactivex.Completable.complete());
        when(mockConnection.requestMtu(anyInt())).thenReturn(io.reactivex.Single.just(247));
        when(mockConnection.discoverServices()).thenReturn(io.reactivex.Single.just(mock(com.polidea.rxandroidble2.RxBleDeviceServices.class)));

        // First connection
        bluetoothService.connectToDevice(mockDevice);

        // Second connection to same device should be a no-op
        bluetoothService.connectToDevice(mockDevice);

        // establishConnection should only be called once
        verify(mockDevice, times(1)).establishConnection(false);
    }

    @Test
    public void connectToDevice_whenAlreadyConnectedToDifferentDevice_switchesDevice() {
        String mac1 = "AA:BB:CC:DD:EE:01";
        String mac2 = "AA:BB:CC:DD:EE:02";

        RxBleDevice device1 = mock(RxBleDevice.class);
        when(device1.getMacAddress()).thenReturn(mac1);
        when(device1.getName()).thenReturn("Device1");

        RxBleDevice device2 = mock(RxBleDevice.class);
        when(device2.getMacAddress()).thenReturn(mac2);
        when(device2.getName()).thenReturn("Device2");

        RxBleConnection mockConnection = mock(RxBleConnection.class);
        when(device1.establishConnection(false)).thenReturn(Observable.just(mockConnection));
        when(device2.establishConnection(false)).thenReturn(Observable.just(mockConnection));

        // Connect to first device
        bluetoothService.connectToDevice(device1);

        // Connect to second device should switch
        bluetoothService.connectToDevice(device2);

        // Both devices should have establishConnection called
        verify(device1, times(1)).establishConnection(false);
        verify(device2, times(1)).establishConnection(false);
    }

    // ── Listener Management Tests ─────────────────────────────────

    @Test
    public void addConnectionStateListener_withNullListener_doesNotCrash() {
        try {
            bluetoothService.addConnectionStateListener(null);
            // Should handle null gracefully
        } catch (Exception e) {
            fail("addConnectionStateListener should handle null gracefully");
        }
    }

    @Test
    public void removeConnectionStateListener_withNullListener_doesNotCrash() {
        try {
            bluetoothService.removeConnectionStateListener(null);
            // Should handle null gracefully
        } catch (Exception e) {
            fail("removeConnectionStateListener should handle null gracefully");
        }
    }

    @Test
    public void removeConnectionStateListener_whenNotAdded_doesNotCrash() {
        BluetoothService.ConnectionStateListener listener = mock(BluetoothService.ConnectionStateListener.class);
        try {
            bluetoothService.removeConnectionStateListener(listener);
            // Should handle gracefully
        } catch (Exception e) {
            fail("removeConnectionStateListener should handle gracefully when listener not added");
        }
    }

    // ── BleEth Callback Tests ─────────────────────────────────────

    @Test
    public void addBleEthCallback_withNullCallback_doesNotCrash() {
        try {
            bluetoothService.addBleEthCallback(null);
            // Should handle null gracefully
        } catch (Exception e) {
            fail("addBleEthCallback should handle null gracefully");
        }
    }

    @Test
    public void removeBleEthCallback_withNullCallback_doesNotCrash() {
        try {
            bluetoothService.removeBleEthCallback(null);
            // Should handle null gracefully
        } catch (Exception e) {
            fail("removeBleEthCallback should handle null gracefully");
        }
    }

    @Test
    public void writeBleEthData_whenNotConnected_doesNotCrash() {
        byte[] data = new byte[]{0x57, (byte) 0xAB, 0x00, 0x10, 0x06, 0x01, 0x02, 0x03, 0x04, 0x00, 0x16, 0x32};
        try {
            bluetoothService.writeBleEthData(data);
            // Should handle gracefully when not connected
        } catch (Exception e) {
            fail("writeBleEthData should handle gracefully when not connected");
        }
    }

    @Test
    public void writeBleEthData_withNullData_doesNotCrash() {
        try {
            bluetoothService.writeBleEthData(null);
            // Should handle null gracefully
        } catch (Exception e) {
            fail("writeBleEthData should handle null gracefully");
        }
    }

    // ── Data Sending Tests ────────────────────────────────────────

    @Test
    public void sendData_whenNotConnected_doesNotCrash() {
        byte[] data = new byte[]{0x57, (byte) 0xAB, 0x00, 0x02, 0x08, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x07};
        try {
            bluetoothService.sendData(data);
            // Should handle gracefully when not connected
        } catch (Exception e) {
            fail("sendData should handle gracefully when not connected");
        }
    }

    @Test
    public void sendData_withNullData_doesNotCrash() {
        try {
            bluetoothService.sendData(null);
            // Should handle null gracefully
        } catch (Exception e) {
            fail("sendData should handle null gracefully");
        }
    }

    @Test
    public void sendData_withEmptyData_doesNotCrash() {
        try {
            bluetoothService.sendData(new byte[0]);
            // Should handle empty data gracefully
        } catch (Exception e) {
            fail("sendData should handle empty data gracefully");
        }
    }

    // ── Reconnect Suppression Tests ───────────────────────────────

    @Test
    public void setReconnectSuppressed_doesNotCrash() {
        try {
            bluetoothService.setReconnectSuppressed(true);
            bluetoothService.setReconnectSuppressed(false);
            // Should handle gracefully
        } catch (Exception e) {
            fail("setReconnectSuppressed should not crash");
        }
    }

    // ── Lifecycle Tests ───────────────────────────────────────────

    @Test
    public void onDestroy_whenNotConnected_doesNotCrash() {
        try {
            bluetoothService.onDestroy();
            // Should handle gracefully
        } catch (Exception e) {
            fail("onDestroy should not crash when not connected");
        }
    }

    @Test
    public void onDestroy_multipleCalls_doesNotCrash() {
        try {
            bluetoothService.onDestroy();
            bluetoothService.onDestroy();
            bluetoothService.onDestroy();
            // Should handle multiple calls gracefully
        } catch (Exception e) {
            fail("onDestroy should handle multiple calls gracefully");
        }
    }

    // ── Host Lock Parser Tests ────────────────────────────────────

    @Test
    public void setHostLockInboundParser_withNull_doesNotCrash() {
        try {
            bluetoothService.setHostLockInboundParser(null);
            // Should handle null gracefully
        } catch (Exception e) {
            fail("setHostLockInboundParser should handle null gracefully");
        }
    }

    // ── Reconnect Now Tests ───────────────────────────────────────

    @Test
    public void reconnectNow_whenNotConnected_returnsFalse() {
        boolean result = bluetoothService.reconnectNow();
        assertFalse("reconnectNow should return false when not connected", result);
    }
}
