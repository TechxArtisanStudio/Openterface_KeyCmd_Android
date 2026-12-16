package com.openterface.keymod;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.bluetooth.BluetoothGattCharacteristic;

import com.polidea.rxandroidble2.RxBleConnection;
import com.polidea.rxandroidble2.RxBleDeviceServices;
import com.polidea.rxandroidble2.exceptions.BleCharacteristicNotFoundException;

import io.reactivex.Observable;
import io.reactivex.Single;
import io.reactivex.observers.TestObserver;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.UUID;

/**
 * Verifies the P2 host discovery rule: shared 128-bit Openterface KM UUIDs are preferred and
 * the legacy WCH 0xFFF1/0xFFF2 characteristics are used only when the new ones are absent.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BluetoothServiceUuidFallbackTest {

    private static final UUID SHARED_SERVICE = UUID.fromString("00000001-e3ec-4c1b-96b1-29195b8d5096");
    private static final UUID SHARED_NOTIFY = UUID.fromString("00000002-e3ec-4c1b-96b1-29195b8d5096");
    private static final UUID SHARED_WRITE = UUID.fromString("00000003-e3ec-4c1b-96b1-29195b8d5096");
    private static final UUID LEGACY_SERVICE = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb");
    private static final UUID LEGACY_NOTIFY = UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb");
    private static final UUID LEGACY_WRITE = UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb");

    @Test
    public void constants_defineSharedFamilyAndLegacyFallback() {
        assertEquals(SHARED_SERVICE, BluetoothService.SERVICE_UUID);
        assertEquals(SHARED_NOTIFY, BluetoothService.NOTIFY_CHARACTERISTIC_UUID);
        assertEquals(SHARED_WRITE, BluetoothService.WRITE_CHARACTERISTIC_UUID);
        assertEquals(LEGACY_SERVICE, BluetoothService.LEGACY_SERVICE_UUID);
        assertEquals(LEGACY_NOTIFY, BluetoothService.LEGACY_NOTIFY_CHARACTERISTIC_UUID);
        assertEquals(LEGACY_WRITE, BluetoothService.LEGACY_WRITE_CHARACTERISTIC_UUID);
    }

    @Test
    public void writeCharacteristic_prefersSharedUuid() {
        RxBleDeviceServices services = mock(RxBleDeviceServices.class);
        BluetoothGattCharacteristic shared = mock(BluetoothGattCharacteristic.class);
        when(services.getCharacteristic(SHARED_WRITE)).thenReturn(Single.just(shared));

        BluetoothGattCharacteristic result =
                BluetoothService.getCharacteristicWithFallback(services).blockingGet();

        assertSame(shared, result);
        verify(services).getCharacteristic(SHARED_WRITE);
        verify(services, never()).getCharacteristic(LEGACY_WRITE);
    }

    @Test
    public void writeCharacteristic_fallsBackToLegacyWhenSharedMissing() {
        RxBleDeviceServices services = mock(RxBleDeviceServices.class);
        BluetoothGattCharacteristic legacy = mock(BluetoothGattCharacteristic.class);
        when(services.getCharacteristic(SHARED_WRITE))
                .thenReturn(Single.error(new BleCharacteristicNotFoundException(SHARED_WRITE)));
        when(services.getCharacteristic(LEGACY_WRITE)).thenReturn(Single.just(legacy));

        BluetoothGattCharacteristic result =
                BluetoothService.getCharacteristicWithFallback(services).blockingGet();

        assertSame(legacy, result);
        verify(services).getCharacteristic(SHARED_WRITE);
        verify(services).getCharacteristic(LEGACY_WRITE);
    }

    @Test
    public void writeCharacteristic_propagatesNonDiscoveryErrorsWithoutFallback() {
        RxBleDeviceServices services = mock(RxBleDeviceServices.class);
        IllegalStateException gattBusy = new IllegalStateException("gatt busy");
        when(services.getCharacteristic(SHARED_WRITE)).thenReturn(Single.error(gattBusy));

        TestObserver<BluetoothGattCharacteristic> observer =
                BluetoothService.getCharacteristicWithFallback(services).test();

        observer.assertError(gattBusy);
        verify(services, never()).getCharacteristic(LEGACY_WRITE);
    }

    @Test
    public void writeCharacteristic_surfacesLegacyMissWhenBothAreMissing() {
        RxBleDeviceServices services = mock(RxBleDeviceServices.class);
        BleCharacteristicNotFoundException legacyMissing =
                new BleCharacteristicNotFoundException(LEGACY_WRITE);
        when(services.getCharacteristic(SHARED_WRITE))
                .thenReturn(Single.error(new BleCharacteristicNotFoundException(SHARED_WRITE)));
        when(services.getCharacteristic(LEGACY_WRITE)).thenReturn(Single.error(legacyMissing));

        TestObserver<BluetoothGattCharacteristic> observer =
                BluetoothService.getCharacteristicWithFallback(services).test();

        observer.assertError(legacyMissing);
        verify(services).getCharacteristic(LEGACY_WRITE);
    }

    @Test
    public void notification_prefersSharedUuid() {
        RxBleConnection connection = mock(RxBleConnection.class);
        Observable<byte[]> notifications = Observable.just(new byte[]{0x57});
        when(connection.setupNotification(SHARED_NOTIFY))
                .thenReturn(Observable.just(notifications));

        Observable<byte[]> result =
                BluetoothService.setupNotificationWithFallback(connection).blockingFirst();

        assertSame(notifications, result);
        verify(connection).setupNotification(SHARED_NOTIFY);
        verify(connection, never()).setupNotification(LEGACY_NOTIFY);
    }

    @Test
    public void notification_fallsBackToLegacyWhenSharedMissing() {
        RxBleConnection connection = mock(RxBleConnection.class);
        Observable<byte[]> legacyNotifications = Observable.just(new byte[]{0x52});
        when(connection.setupNotification(SHARED_NOTIFY))
                .thenReturn(Observable.error(new BleCharacteristicNotFoundException(SHARED_NOTIFY)));
        when(connection.setupNotification(LEGACY_NOTIFY))
                .thenReturn(Observable.just(legacyNotifications));

        Observable<byte[]> result =
                BluetoothService.setupNotificationWithFallback(connection).blockingFirst();

        assertSame(legacyNotifications, result);
        verify(connection).setupNotification(SHARED_NOTIFY);
        verify(connection).setupNotification(LEGACY_NOTIFY);
    }

    @Test
    public void notification_propagatesNonDiscoveryErrorsWithoutFallback() {
        RxBleConnection connection = mock(RxBleConnection.class);
        IllegalStateException gattBusy = new IllegalStateException("gatt busy");
        when(connection.setupNotification(SHARED_NOTIFY))
                .thenReturn(Observable.error(gattBusy));

        TestObserver<Observable<byte[]>> observer =
                BluetoothService.setupNotificationWithFallback(connection).test();

        observer.assertError(gattBusy);
        verify(connection, never()).setupNotification(LEGACY_NOTIFY);
    }
}
