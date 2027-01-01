package com.openterface.keymod;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.hoho.android.usbserial.driver.UsbSerialDriver;
import com.hoho.android.usbserial.driver.UsbSerialPort;
import com.hoho.android.usbserial.driver.UsbSerialProber;
import com.openterface.keymod.hid.Ch9329InboundParser;
import com.openterface.keymod.input.InputInjectionGate;
import com.polidea.rxandroidble2.RxBleClient;
import com.polidea.rxandroidble2.RxBleDevice;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Centralized connection manager for handling USB and BLE connections
 */
public class ConnectionManager {
    private static final String TAG = "ConnectionManager";
    /**
     * Back-pressure timeout for one text-injection report. Must exceed a single acknowledged
     * BLE write (5 s) so a legitimately slow connection interval does not abort the send;
     * after this the link is treated as stalled and the send stops with an error.
     */
    private static final long AWAIT_HID_KEY_DRAIN_TIMEOUT_MS = 6000L;
    /** Short wait for the cancel-time priority release; the link may be dead. */
    private static final long AWAIT_HID_RELEASE_TIMEOUT_MS = 1500L;
    private static final String PREFS_NAME = "ConnectionPrefs";
    private static final String KEY_LAST_CONNECTION_TYPE = "last_connection_type";
    private static final String KEY_LAST_BLE_DEVICE_MAC = "last_ble_device_mac";
    private static final String KEY_LAST_BLE_DEVICE_NAME = "last_ble_device_name";
    private static final String KEY_AUTO_CONNECT_ENABLED = "auto_connect_enabled";
    private static final String KEY_PAIRED_BLE_JSON = "paired_ble_devices_json";
    private static final String KEY_PAIRED_BLE_LEGACY_MIGRATED = "paired_ble_legacy_prefs_migrated";
    private static final String LEGACY_BT_PREFS = "BluetoothPrefs";
    private static final String LEGACY_PAIRED_DEVICES = "paired_devices";
    private static final String LEGACY_LAST_CONNECTED_PREFIX = "last_connected_times_";
    private static final String ACTION_USB_PERMISSION = "com.openterface.ch32v208serial.USB_PERMISSION";
    private static final int AUTO_CONNECT_TIMEOUT_MS = 5000;
    /** Prefer Openterface / CH32 USB serial (see res/xml/device_filter.xml). */
    private static final int PREFERRED_USB_VENDOR_ID = 0x1a86;
    private static final int PREFERRED_USB_PRODUCT_ID = 0xfe0c;

    public enum ConnectionType {
        NONE,
        USB,
        BLUETOOTH
    }

    public enum ConnectionState {
        DISCONNECTED,
        CONNECTING,
        CONNECTED,
        ERROR
    }

    private final Context context;
    private final SharedPreferences prefs;
    private ConnectionType currentConnectionType = ConnectionType.NONE;
    private ConnectionState currentConnectionState = ConnectionState.DISCONNECTED;
    private UsbSerialPort usbPort;
    private RxBleDevice bleDevice;
    private Integer latestBleRssi;
    private BluetoothService bluetoothService;
    private MainActivity mainActivity; // Reference to activity for retrieving services
    private final MacrosManager macrosManager;
    private final Set<ConnectionStateListener> stateListeners = new CopyOnWriteArraySet<>();
    private BluetoothService.ConnectionStateListener bluetoothServiceStateListener;
    private final Handler timeoutHandler = new Handler(Looper.getMainLooper());
    private boolean isInjectingMacro = false;  // Phase 1: injection isolation flag

    // USB serial reader thread for receiving responses from device
    private Ch9329InboundParser usbInboundParser;
    private Thread usbReaderThread;
    private volatile boolean usbReaderRunning = false;

    public interface ConnectionStateListener {
        void onConnectionStateChanged(ConnectionType type, ConnectionState state);
        void onConnectionError(String error);
        default void onBluetoothRssiChanged(int rssi) {}
    }

    /**
     * Receives every chunk read from the USB serial port before/alongside the regular
     * CH9329 inbound parser. Used by the firmware-update transport to match OTA replies
     * without taking ownership of the reader thread.
     */
    public interface UsbInboundTap {
        void onUsbInboundBytes(byte[] data, int length);
    }

    private final Set<UsbInboundTap> usbInboundTaps = new CopyOnWriteArraySet<>();

    public void addUsbInboundTap(UsbInboundTap tap) {
        if (tap != null) {
            usbInboundTaps.add(tap);
        }
    }

    public void removeUsbInboundTap(UsbInboundTap tap) {
        if (tap != null) {
            usbInboundTaps.remove(tap);
        }
    }

    public ConnectionManager(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.macrosManager = MacrosManager.getInstance(this.context);
    }

    public void setConnectionStateListener(ConnectionStateListener listener) {
        stateListeners.clear();
        if (listener != null) {
            stateListeners.add(listener);
        }
    }

    public void addConnectionStateListener(ConnectionStateListener listener) {
        if (listener != null) {
            stateListeners.add(listener);
        }
    }

    public void removeConnectionStateListener(ConnectionStateListener listener) {
        if (listener != null) {
            stateListeners.remove(listener);
        }
    }

    public ConnectionType getCurrentConnectionType() {
        return currentConnectionType;
    }

    public ConnectionState getCurrentConnectionState() {
        return currentConnectionState;
    }

    public UsbSerialPort getUsbPort() {
        return usbPort;
    }

    /** True when a USB serial port is currently open and the manager reports it connected. */
    public boolean isUsbConnected() {
        return currentConnectionType == ConnectionType.USB
                && currentConnectionState == ConnectionState.CONNECTED
                && usbPort != null;
    }

    public RxBleDevice getBleDevice() {
        return bleDevice;
    }

    public Integer getLatestBleRssi() {
        return latestBleRssi;
    }

    public int getBleSignalDrawableRes() {
        if (currentConnectionType != ConnectionType.BLUETOOTH || currentConnectionState != ConnectionState.CONNECTED) {
            return R.drawable.signal_cellular_alt_off_24px;
        }
        if (latestBleRssi == null || latestBleRssi <= -90) {
            return R.drawable.signal_cellular_alt_off_24px;
        }
        if (latestBleRssi <= -76) {
            return R.drawable.signal_cellular_alt_1_bar_24px;
        }
        if (latestBleRssi <= -61) {
            return R.drawable.signal_cellular_alt_2_bar_24px;
        }
        return R.drawable.signal_cellular_alt_24px;
    }

    /**
     * Set the CH9329 inbound parser for USB response handling.
     * Called from MainActivity after the parser is created.
     */
    public void setUsbInboundParser(Ch9329InboundParser parser) {
        this.usbInboundParser = parser;
        Log.d(TAG, "USB inbound parser set: " + (parser != null));
    }

    /**
     * Register an ECM IP response listener on the shared inbound parser.
     *
     * <p>The same parser instance receives USB serial and BLE bytes, so ECM responses are
     * delivered regardless of the active transport. Used as a fallback when no
     * {@link BluetoothService} binding is available (USB-only sessions).
     */
    public void addEcmIpResponseListener(Ch9329InboundParser.EcmIpResponseListener listener) {
        if (usbInboundParser != null) {
            usbInboundParser.addEcmIpResponseListener(listener);
        }
    }

    public void removeEcmIpResponseListener(Ch9329InboundParser.EcmIpResponseListener listener) {
        if (usbInboundParser != null) {
            usbInboundParser.removeEcmIpResponseListener(listener);
        }
    }

    /**
     * Register a BLE security / pairing response listener on the shared inbound parser.
     * Same fallback as ECM: USB-only sessions receive 0x22 responses through this parser.
     */
    public void addPairingResponseListener(Ch9329InboundParser.PairingResponseListener listener) {
        if (usbInboundParser != null) {
            usbInboundParser.addPairingResponseListener(listener);
        }
    }

    public void removePairingResponseListener(Ch9329InboundParser.PairingResponseListener listener) {
        if (usbInboundParser != null) {
            usbInboundParser.removePairingResponseListener(listener);
        }
    }

    /**
     * Register a BLE name response listener (0xA3/0xE3 and factory-reset 0xB1/0xF1) on the
     * shared inbound parser. Same fallback as ECM: USB-only sessions receive these responses
     * through this parser.
     */
    public void addBleNameResponseListener(Ch9329InboundParser.BleNameResponseListener listener) {
        if (usbInboundParser != null) {
            usbInboundParser.addBleNameResponseListener(listener);
        }
    }

    public void removeBleNameResponseListener(Ch9329InboundParser.BleNameResponseListener listener) {
        if (usbInboundParser != null) {
            usbInboundParser.removeBleNameResponseListener(listener);
        }
    }

    public boolean isConnected() {
        // Validate the actual connection matches the claimed type
        if (currentConnectionState != ConnectionState.CONNECTED) {
            return false;
        }
        
        // Check if the actual connection is available
        boolean hasValidConnection = false;
        if (currentConnectionType == ConnectionType.USB && usbPort != null) {
            hasValidConnection = true;
        } else if (currentConnectionType == ConnectionType.BLUETOOTH && bluetoothService != null && bluetoothService.isConnected()) {
            hasValidConnection = true;
        }
        
        if (!hasValidConnection) {
            Log.w(TAG, "Connection validation failed: type=" + currentConnectionType 
                    + " usbPort=" + (usbPort != null) 
                    + " bluetoothService=" + (bluetoothService != null ? bluetoothService.isConnected() : false));
            
            // Auto-correct if we found an active connection of different type
            if (usbPort != null && currentConnectionType != ConnectionType.USB) {
                Log.i(TAG, "Auto-correcting: actual USB connection found, updating connection type");
                updateConnectionState(ConnectionType.USB, ConnectionState.CONNECTED);
                return true;
            }
            if (bluetoothService != null && bluetoothService.isConnected() && currentConnectionType != ConnectionType.BLUETOOTH) {
                Log.i(TAG, "Auto-correcting: actual Bluetooth connection found, updating connection type");
                updateConnectionState(ConnectionType.BLUETOOTH, ConnectionState.CONNECTED);
                return true;
            }
            
            return false;
        }
        
        return true;
    }

    /**
     * Attempt to auto-connect to last used device
     */
    public void autoConnect() {
        if (!isAutoConnectEnabled()) {
            Log.v(TAG, "Auto-connect is disabled");
            return;
        }

        String lastType = prefs.getString(KEY_LAST_CONNECTION_TYPE, "");
        Log.v(TAG, "Attempting auto-connect, last type: " + lastType);

        if ("USB".equals(lastType)) {
            connectUsb();
        }
        // Bluetooth auto-connect is handled by BluetoothAutoConnectManager in MainActivity.
    }

    /**
     * When several USB serial devices are present, prefer the Openterface CH32 VID/PID from
     * {@code device_filter.xml}; otherwise use the first probed driver.
     */
    private static UsbSerialDriver pickPreferredUsbDriver(List<UsbSerialDriver> drivers) {
        for (UsbSerialDriver d : drivers) {
            UsbDevice dev = d.getDevice();
            if (dev.getVendorId() == PREFERRED_USB_VENDOR_ID
                    && dev.getProductId() == PREFERRED_USB_PRODUCT_ID) {
                return d;
            }
        }
        return drivers.get(0);
    }

    /**
     * Connect to USB device
     */
    public boolean connectUsb() {
        Log.v(TAG, "Attempting USB connection");
        updateConnectionState(ConnectionType.USB, ConnectionState.CONNECTING);

        UsbManager manager = (UsbManager) context.getSystemService(Context.USB_SERVICE);
        List<UsbSerialDriver> availableDrivers = UsbSerialProber.getDefaultProber().findAllDrivers(manager);
        
        if (availableDrivers.isEmpty()) {
            Log.e(TAG, "No USB serial devices found");
            updateConnectionState(ConnectionType.NONE, ConnectionState.DISCONNECTED);
            notifyError("No USB device found");
            return false;
        }

        UsbSerialDriver driver = pickPreferredUsbDriver(availableDrivers);
        UsbDevice device = driver.getDevice();

        // Check USB permission
        if (!manager.hasPermission(device)) {
            Log.v(TAG, "Requesting USB permission");
            Intent permissionIntent = new Intent(ACTION_USB_PERMISSION);
            PendingIntent pendingIntent = PendingIntent.getBroadcast(
                context, 
                0, 
                permissionIntent, 
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
            manager.requestPermission(device, pendingIntent);
            return false;
        }

        UsbDeviceConnection connection = manager.openDevice(device);
        if (connection == null) {
            Log.e(TAG, "Failed to open USB device connection");
            updateConnectionState(ConnectionType.NONE, ConnectionState.DISCONNECTED);
            notifyError("Failed to open USB connection");
            return false;
        }

        usbPort = driver.getPorts().get(0);
        try {
            usbPort.open(connection);
            usbPort.setParameters(115200, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE);

            // HID helpers used to prefer BLE when still connected; tear down BLE once USB is live.
            if (bluetoothService != null && bluetoothService.isConnected()) {
                Log.v(TAG, "Disconnecting Bluetooth after USB serial is ready");
                bluetoothService.disconnect();
            }

            // Start USB serial reader thread for receiving responses
            startUsbReaderThread();

            // Save last connection
            saveLastConnection(ConnectionType.USB, null, null);

            updateConnectionState(ConnectionType.USB, ConnectionState.CONNECTED);
            Log.v(TAG, "USB connected successfully");
            return true;
            
        } catch (IOException e) {
            Log.e(TAG, "Failed to open USB serial port: " + e.getMessage());
            updateConnectionState(ConnectionType.NONE, ConnectionState.DISCONNECTED);
            notifyError("Failed to open USB port: " + e.getMessage());
            return false;
        }
    }

    /**
     * Connect to BLE device
     */
    public void connectBluetooth(RxBleDevice device) {
        Log.v(TAG, "Connecting to BLE device: " + device.getMacAddress()
                + ", bluetoothService=" + (bluetoothService != null ? "ready" : "NOT_READY"));
        this.bleDevice = device;
        if (bluetoothService != null && bluetoothService.isConnected()) {
            updateConnectionState(ConnectionType.BLUETOOTH, ConnectionState.CONNECTED);
            Log.v(TAG, "Bluetooth service ready, marked as CONNECTED");
        } else {
            updateConnectionState(ConnectionType.BLUETOOTH, ConnectionState.CONNECTING);
            Log.w(TAG, "Bluetooth service not ready yet, service=" + (bluetoothService != null ? "exists" : "NULL"));
        }
        // Last connection + paired list are persisted from BluetoothService callbacks on success.
    }

    /**
     * Disconnect current connection
     */
    public void disconnect() {
        Log.v(TAG, "Disconnecting, type: " + currentConnectionType);

        if (currentConnectionType == ConnectionType.USB && usbPort != null) {
            // Stop USB reader thread first
            stopUsbReaderThread();
            try {
                usbPort.close();
                usbPort = null;
                Log.v(TAG, "USB port closed");
            } catch (IOException e) {
                Log.e(TAG, "Error closing USB port: " + e.getMessage());
            }
        } else if (currentConnectionType == ConnectionType.BLUETOOTH) {
            bleDevice = null;
            // BluetoothService will handle actual disconnection
        }
        
        updateConnectionState(ConnectionType.NONE, ConnectionState.DISCONNECTED);
    }

    /**
     * Update connection state and notify listener
     */
    private void updateConnectionState(ConnectionType type, ConnectionState state) {
        this.currentConnectionType = type;
        this.currentConnectionState = state;
        
        for (ConnectionStateListener listener : stateListeners) {
            listener.onConnectionStateChanged(type, state);
        }
    }

    /**
     * Force-sync BLE connection status from UI/service callbacks.
     */
    public void syncBluetoothConnectionState(boolean connected) {
        if (connected) {
            updateConnectionState(ConnectionType.BLUETOOTH, ConnectionState.CONNECTED);
        } else {
            latestBleRssi = null;
            if (currentConnectionType == ConnectionType.BLUETOOTH) {
                updateConnectionState(ConnectionType.NONE, ConnectionState.DISCONNECTED);
            }
        }
    }

    private void updateBleRssi(int rssi) {
        latestBleRssi = rssi;
        for (ConnectionStateListener listener : stateListeners) {
            listener.onBluetoothRssiChanged(rssi);
        }
    }

    /**
     * Notify error to listener
     */
    private void notifyError(String error) {
        for (ConnectionStateListener listener : stateListeners) {
            listener.onConnectionError(error);
        }
    }

    /**
     * Save last connection info
     */
    private void saveLastConnection(ConnectionType type, String macAddress, String deviceName) {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putString(KEY_LAST_CONNECTION_TYPE, type.name());
        
        if (type == ConnectionType.BLUETOOTH && macAddress != null) {
            editor.putString(KEY_LAST_BLE_DEVICE_MAC, macAddress);
            editor.putString(KEY_LAST_BLE_DEVICE_NAME, deviceName);
        }
        
        editor.apply();
        Log.v(TAG, "Saved last connection: " + type.name());
    }

    /**
     * Get last connected device info
     */
    public String getLastConnectionType() {
        return prefs.getString(KEY_LAST_CONNECTION_TYPE, "NONE");
    }

    public String getLastBleDeviceMac() {
        return prefs.getString(KEY_LAST_BLE_DEVICE_MAC, null);
    }

    public String getLastBleDeviceName() {
        return prefs.getString(KEY_LAST_BLE_DEVICE_NAME, null);
    }

    /**
     * BLE devices the user has successfully connected to, newest first.
     */
    public List<PairedBleDevice> getPairedDevicesByRecency() {
        migrateLegacyBluetoothPrefsIfNeeded();
        List<PairedBleDevice> list = readPairedBleDevicesFromPrefs();
        list.sort(Comparator.comparingLong((PairedBleDevice p) -> p.lastConnectedAtMs).reversed());
        return list;
    }

    /**
     * Upsert a paired device and bump last-connected time (call after a successful GATT connection).
     */
    public void recordPairedDevice(String mac, String name) {
        if (mac == null || mac.isEmpty()) {
            return;
        }
        migrateLegacyBluetoothPrefsIfNeeded();
        String normalizedMac = mac.toUpperCase(Locale.US);
        String safeName = name != null && !name.isEmpty() ? sanitizeBleName(name) : "Unknown";
        List<PairedBleDevice> list = readPairedBleDevicesFromPrefs();
        long now = System.currentTimeMillis();
        boolean found = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).mac.equalsIgnoreCase(normalizedMac)) {
                list.set(i, new PairedBleDevice(normalizedMac, safeName, now));
                found = true;
                break;
            }
        }
        if (!found) {
            list.add(new PairedBleDevice(normalizedMac, safeName, now));
        }
        writePairedBleDevicesToPrefs(list);
    }

    public void forgetPairedDevice(String mac) {
        if (mac == null || mac.isEmpty()) {
            return;
        }
        migrateLegacyBluetoothPrefsIfNeeded();
        String normalizedMac = mac.toUpperCase(Locale.US);
        List<PairedBleDevice> list = readPairedBleDevicesFromPrefs();
        list.removeIf(p -> p.mac.equalsIgnoreCase(normalizedMac));
        writePairedBleDevicesToPrefs(list);

        String lastMac = prefs.getString(KEY_LAST_BLE_DEVICE_MAC, null);
        if (lastMac != null && lastMac.equalsIgnoreCase(normalizedMac)) {
            prefs.edit()
                    .remove(KEY_LAST_BLE_DEVICE_MAC)
                    .remove(KEY_LAST_BLE_DEVICE_NAME)
                    .apply();
        }
    }

    public boolean isPairedBleMac(String mac) {
        if (mac == null) {
            return false;
        }
        migrateLegacyBluetoothPrefsIfNeeded();
        for (PairedBleDevice p : readPairedBleDevicesFromPrefs()) {
            if (p.mac.equalsIgnoreCase(mac)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Check if a MAC address is known (either in paired list or as last connected device).
     * This is more lenient than isPairedBleMac() — it also matches the last connected device
     * even if the paired list is empty (e.g., after app reinstall or data clear).
     */
    public boolean isKnownBleMac(String mac) {
        if (mac == null) {
            return false;
        }
        if (isPairedBleMac(mac)) {
            return true;
        }
        // Also check last_ble_device_mac as fallback
        String lastMac = prefs.getString(KEY_LAST_BLE_DEVICE_MAC, null);
        if (lastMac != null && lastMac.equalsIgnoreCase(mac)) {
            Log.d(TAG, "isKnownBleMac: matched last_ble_device_mac=" + lastMac);
            return true;
        }
        return false;
    }

    /**
     * Update the display name for a paired BLE device (after a successful BLE name change).
     * Also updates KEY_LAST_BLE_DEVICE_NAME if this is the last connected device.
     */
    public void renamePairedDevice(String mac, String newName) {
        if (mac == null || mac.isEmpty() || newName == null || newName.isEmpty()) {
            return;
        }
        migrateLegacyBluetoothPrefsIfNeeded();
        String normalizedMac = mac.toUpperCase(Locale.US);
        String safeName = sanitizeBleName(newName);
        List<PairedBleDevice> list = readPairedBleDevicesFromPrefs();
        boolean found = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).mac.equalsIgnoreCase(normalizedMac)) {
                PairedBleDevice old = list.get(i);
                list.set(i, new PairedBleDevice(old.mac, safeName, old.lastConnectedAtMs));
                found = true;
                break;
            }
        }
        if (found) {
            writePairedBleDevicesToPrefs(list);
            Log.d(TAG, "renamePairedDevice: updated mac=" + normalizedMac + " name=" + safeName);
        } else {
            Log.w(TAG, "renamePairedDevice: device not found mac=" + normalizedMac);
        }

        // Also update last connection name if this is the last connected device
        String lastMac = prefs.getString(KEY_LAST_BLE_DEVICE_MAC, null);
        if (lastMac != null && lastMac.equalsIgnoreCase(normalizedMac)) {
            prefs.edit().putString(KEY_LAST_BLE_DEVICE_NAME, safeName).apply();
        }
    }

    private void migrateLegacyBluetoothPrefsIfNeeded() {
        if (prefs.getBoolean(KEY_PAIRED_BLE_LEGACY_MIGRATED, false)) {
            return;
        }
        List<PairedBleDevice> merged = new ArrayList<>();
        SharedPreferences legacy = context.getSharedPreferences(LEGACY_BT_PREFS, Context.MODE_PRIVATE);
        Set<String> legacySet = legacy.getStringSet(LEGACY_PAIRED_DEVICES, null);
        SimpleDateFormat legacyFmt =
                new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
        if (legacySet != null) {
            for (String entry : legacySet) {
                if (entry == null) {
                    continue;
                }
                String[] parts = entry.split(";", 2);
                if (parts.length < 2) {
                    continue;
                }
                String mac = parts[0].toUpperCase(Locale.US);
                String name = sanitizeBleName(parts[1]);
                long lastMs = System.currentTimeMillis();
                String ts = legacy.getString(LEGACY_LAST_CONNECTED_PREFIX + mac, null);
                if (ts != null) {
                    try {
                        java.util.Date d = legacyFmt.parse(ts);
                        if (d != null) {
                            lastMs = d.getTime();
                        }
                    } catch (ParseException ignored) {
                    }
                }
                merged.add(new PairedBleDevice(mac, name, lastMs));
            }
        }
        String lastMac = prefs.getString(KEY_LAST_BLE_DEVICE_MAC, null);
        String lastName = prefs.getString(KEY_LAST_BLE_DEVICE_NAME, null);
        if (lastMac != null && !lastMac.isEmpty()) {
            String norm = lastMac.toUpperCase(Locale.US);
            boolean exists = false;
            for (PairedBleDevice p : merged) {
                if (p.mac.equalsIgnoreCase(norm)) {
                    exists = true;
                    break;
                }
            }
            if (!exists) {
                merged.add(
                        new PairedBleDevice(
                                norm,
                                lastName != null ? sanitizeBleName(lastName) : "Unknown",
                                System.currentTimeMillis()));
            }
        }
        if (!merged.isEmpty()) {
            writePairedBleDevicesToPrefs(merged);
        }
        SharedPreferences.Editor legEd = legacy.edit();
        legEd.remove(LEGACY_PAIRED_DEVICES);
        for (String key : legacy.getAll().keySet()) {
            if (key != null && key.startsWith(LEGACY_LAST_CONNECTED_PREFIX)) {
                legEd.remove(key);
            }
        }
        legEd.apply();
        prefs.edit().putBoolean(KEY_PAIRED_BLE_LEGACY_MIGRATED, true).apply();
        Log.v(TAG, "Migrated legacy BluetoothPrefs paired devices into ConnectionPrefs");
    }

    private List<PairedBleDevice> readPairedBleDevicesFromPrefs() {
        List<PairedBleDevice> out = new ArrayList<>();
        String json = prefs.getString(KEY_PAIRED_BLE_JSON, null);
        if (json == null || json.isEmpty()) {
            return out;
        }
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                String mac = o.optString("mac", "");
                String name = o.optString("name", "Unknown");
                long last = o.optLong("last", 0L);
                if (!mac.isEmpty()) {
                    out.add(new PairedBleDevice(mac.toUpperCase(Locale.US), name, last));
                }
            }
        } catch (JSONException e) {
            Log.w(TAG, "Failed to parse paired BLE JSON, resetting list", e);
        }
        return out;
    }

    private void writePairedBleDevicesToPrefs(List<PairedBleDevice> devices) {
        JSONArray arr = new JSONArray();
        for (PairedBleDevice p : devices) {
            JSONObject o = new JSONObject();
            try {
                o.put("mac", p.mac);
                o.put("name", p.name);
                o.put("last", p.lastConnectedAtMs);
                arr.put(o);
            } catch (JSONException e) {
                Log.w(TAG, "Failed to serialize paired device", e);
            }
        }
        prefs.edit().putString(KEY_PAIRED_BLE_JSON, arr.toString()).apply();
    }

    private static String sanitizeBleName(String name) {
        if (name == null) {
            return "Unknown";
        }
        return name.replaceAll("[^\\p{Print}]", "").trim();
    }

    /**
     * Auto-connect settings
     */
    public boolean isAutoConnectEnabled() {
        return prefs.getBoolean(KEY_AUTO_CONNECT_ENABLED, true);
    }

    public void setAutoConnectEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_CONNECT_ENABLED, enabled).apply();
    }

    /**
     * Clear saved connection data
     */
    public void clearLastConnection() {
        prefs.edit()
            .remove(KEY_LAST_CONNECTION_TYPE)
            .remove(KEY_LAST_BLE_DEVICE_MAC)
            .remove(KEY_LAST_BLE_DEVICE_NAME)
            .apply();
    }

    /**
     * Set MainActivity reference for service access
     */
    public void setMainActivity(MainActivity activity) {
        this.mainActivity = activity;
        Log.v(TAG, "MainActivity reference set");
    }

    /**
     * Set BluetoothService for BLE HID sending
     */
    public void setBluetoothService(BluetoothService service) {
        if (this.bluetoothService != null && bluetoothServiceStateListener != null) {
            this.bluetoothService.removeConnectionStateListener(bluetoothServiceStateListener);
        }
        this.bluetoothService = service;
        if (this.bluetoothService != null) {
            bluetoothServiceStateListener = new BluetoothService.ConnectionStateListener() {
                @Override
                public void onBluetoothConnecting(RxBleDevice device) {
                    bleDevice = device;
                    updateConnectionState(ConnectionType.BLUETOOTH, ConnectionState.CONNECTING);
                }

                @Override
                public void onBluetoothConnected(RxBleDevice device) {
                    bleDevice = device;
                    String mac = device.getMacAddress();
                    String name = sanitizeBleName(device.getName());
                    recordPairedDevice(mac, name);
                    saveLastConnection(ConnectionType.BLUETOOTH, mac, name);
                    updateConnectionState(ConnectionType.BLUETOOTH, ConnectionState.CONNECTED);
                }

                @Override
                public void onBluetoothDisconnected(RxBleDevice device) {
                    latestBleRssi = null;
                    if (currentConnectionType == ConnectionType.BLUETOOTH) {
                        updateConnectionState(ConnectionType.NONE, ConnectionState.DISCONNECTED);
                    }
                }

                @Override
                public void onBluetoothError(RxBleDevice device, String error) {
                    latestBleRssi = null;
                    updateConnectionState(ConnectionType.BLUETOOTH, ConnectionState.ERROR);
                    notifyError(error);
                }

                @Override
                public void onBluetoothRssiChanged(RxBleDevice device, int rssi) {
                    updateBleRssi(rssi);
                }
            };
            this.bluetoothService.addConnectionStateListener(bluetoothServiceStateListener);
        } else {
            bluetoothServiceStateListener = null;
        }
        Log.v(TAG, "BluetoothService set for HID sending: " + (service != null ? "valid" : "NULL"));
    }

    /**
     * Get or attempt to recover BluetoothService reference
     */
    private BluetoothService getBluetoothService() {
        if (bluetoothService != null) {
            return bluetoothService;
        }
        
        // Try to get from MainActivity context if available
        if (mainActivity != null) {
            Log.v(TAG, "BluetoothService reference is NULL, attempting recovery from MainActivity...");
            BluetoothService service = mainActivity.getBluetoothService();
            if (service != null) {
                this.bluetoothService = service;
                Log.v(TAG, "Successfully recovered BluetoothService from MainActivity");
                return service;
            }
        }
        
        Log.w(TAG, "BluetoothService reference is NULL and cannot be recovered");
        return null;
    }

    /**
     * Send HID keyboard event
     * @param modifiers Modifier keys (Ctrl, Shift, Alt, etc.)
     * @param keyCode HID key code
     */
    public void sendKeyEvent(int modifiers, int keyCode) {
        if (InputInjectionGate.blocksManualInput()) {
            Log.v(TAG, "Manual key event ignored during text injection");
            return;
        }
        BluetoothService service = bluetoothService;

        Log.i(TAG, "KEY_ATTEMPT keyCode=" + keyCode
                + " modifiers=" + modifiers
                + " connected=" + isConnected()
                + " type=" + currentConnectionType
                + " state=" + currentConnectionState
                + " usbPort=" + (usbPort != null ? "valid" : "NULL")
                + " bluetoothService=" + (service != null ? (service.isConnected() ? "connected" : "disconnected") : "NULL"));

        if (!isConnected()) {
            Log.w(TAG, "Cannot send key event: not connected");
            return;
        }

        // For Bluetooth: try to recover service if null
        if (currentConnectionType == ConnectionType.BLUETOOTH && service == null) {
            service = getBluetoothService();
            if (service == null) {
                Log.e(TAG, "ERROR: Bluetooth type selected but bluetoothService is NULL and cannot be recovered!");
                return;
            }
        }

        HIDSender.sendKeyEvent(usbPort, service, modifiers, keyCode);

        // Phase 1: Macro injection events do not trigger recording (prevent macro-recording-macro loops)
        if (isInjectingMacro) {
            return;
        }

        // Record user-generated outbound key events for macro capture.
        if (macrosManager.shouldRecordKeyEvent()) {
            macrosManager.recordKeyEvent(keyCode, modifiers);
        }
    }

    /**
     * Send HID key release
     */
    public void sendKeyRelease() {
        if (InputInjectionGate.blocksManualInput()) {
            Log.v(TAG, "Manual key release ignored during text injection");
            return;
        }
        sendKeyReleaseInternal();
    }

    /** Ungated release used by forced release paths such as cancel/stall recovery. */
    private void sendKeyReleaseInternal() {
        BluetoothService service = bluetoothService;
        
        Log.i(TAG, "KEY_RELEASE_ATTEMPT connected=" + isConnected()
                + " type=" + currentConnectionType
                + " state=" + currentConnectionState
                + " usbPort=" + (usbPort != null ? "valid" : "NULL")
                + " bluetoothService=" + (service != null ? (service.isConnected() ? "connected" : "disconnected") : "NULL"));

        if (!isConnected()) {
            Log.w(TAG, "Cannot send key release: not connected");
            return;
        }
        
        // For Bluetooth: try to recover service if null
        if (currentConnectionType == ConnectionType.BLUETOOTH && service == null) {
            service = getBluetoothService();
            if (service == null) {
                Log.e(TAG, "ERROR: Bluetooth type selected but bluetoothService is NULL and cannot be recovered!");
                return;
            }
        }
        
        HIDSender.sendKeyRelease(usbPort, service);
    }

    /**
     * Send a full HID keyboard report with multiple simultaneous keys.
     * @param modifiers Modifier byte
     * @param keyCodes Key codes to include (up to 6; empty = release all)
     */
    public void sendKeyboardReport(int modifiers, int[] keyCodes) {
        if (InputInjectionGate.blocksManualInput()) {
            Log.v(TAG, "Manual keyboard report ignored during text injection");
            return;
        }
        if (!isConnected()) {
            Log.w(TAG, "Cannot send keyboard report: not connected");
            return;
        }
        BluetoothService service = bluetoothService;
        if (currentConnectionType == ConnectionType.BLUETOOTH && service == null) {
            service = getBluetoothService();
            if (service == null) {
                Log.e(TAG, "ERROR: Bluetooth type selected but bluetoothService is NULL!");
                return;
            }
        }
        HIDSender.sendKeyboardReport(usbPort, service, modifiers, keyCodes);
    }

    /**
     * Waits for the BLE key-report queue (including the report currently being written) to
     * hold at most one report before the next report is queued, so text injection is paced by
     * the link instead of overflowing the queue. USB writes are synchronous, so this is a
     * no-op there; the main thread also returns immediately
     * (see {@link BluetoothService#awaitHidKeyQueue}).
     *
     * @return false when the link stalled, disconnected or was cancelled while waiting
     */
    public boolean awaitHidKeyDrain() {
        return awaitHidKeyDrain(null);
    }

    /**
     * Cancel-aware variant of {@link #awaitHidKeyDrain()}. The timeout is deliberately longer
     * than one acknowledged BLE write (5 s) so a single slow write is allowed to finish before
     * the sender gives up and reports the link as stalled.
     */
    public boolean awaitHidKeyDrain(@Nullable AtomicBoolean cancel) {
        if (currentConnectionType != ConnectionType.BLUETOOTH) {
            return true;
        }
        BluetoothService service = bluetoothService;
        if (service == null) {
            return false;
        }
        return service.awaitHidKeyQueue(1, AWAIT_HID_KEY_DRAIN_TIMEOUT_MS, cancel);
    }

    /**
     * Number of key reports the BLE queue has dropped over the service lifetime. USB reports are
     * synchronous and never dropped, so this is 0 there.
     */
    public long hidKeyDroppedTotal() {
        if (currentConnectionType != ConnectionType.BLUETOOTH) {
            return 0L;
        }
        BluetoothService service = bluetoothService;
        return service != null ? service.hidKeyDroppedTotal() : 0L;
    }

    /**
     * Smoothed duration of one acknowledged BLE key-report write in ms, or 0 when unknown
     * (USB is synchronous, or no key report has been written on this link yet).
     */
    public int hidKeyWriteRttMs() {
        if (currentConnectionType != ConnectionType.BLUETOOTH) {
            return 0;
        }
        BluetoothService service = bluetoothService;
        return service != null ? service.hidKeyWriteRttMs() : 0;
    }

    /**
     * Cancel/abort path: discards queued key reports and puts the all-keys-released report at
     * the head of the BLE queue, so a stopped send never leaves a key held or keeps typing
     * through the backlog. USB releases synchronously through the normal path.
     */
    public void releaseHidKeysNow() {
        if (!isConnected()) {
            return;
        }
        BluetoothService service = bluetoothService;
        if (currentConnectionType == ConnectionType.BLUETOOTH) {
            if (service == null) {
                service = getBluetoothService();
            }
            if (service != null) {
                byte[] release = HIDSender.buildKeyReleasePacket();
                // Short wait: the release is already at the head of the queue; if the link is
                // dead we must not freeze the cancel path for the full drain timeout.
                service.sendHidReleasePriority(release, AWAIT_HID_RELEASE_TIMEOUT_MS);
                return;
            }
        }
        sendKeyReleaseInternal();
    }

    /**
     * Send a raw HID keyboard report with the given modifier byte and key code.
     * Unlike sendKeyEvent(), this does NOT skip keyCode=0, allowing pure modifier
     * press/release packets needed for macOS Unicode hex input (Option + hex digits).
     */
    public void sendRawHIDReport(int modifier, int keyCode) {
        if (InputInjectionGate.blocksManualInput()) {
            Log.v(TAG, "Manual raw HID report ignored during text injection");
            return;
        }
        if (!isConnected()) return;
        BluetoothService service = bluetoothService;
        if (currentConnectionType == ConnectionType.BLUETOOTH && service == null) {
            service = getBluetoothService();
            if (service == null) return;
        }
        // Build CH9329 keyboard packet: 5-byte header + modifier + reserved + 6 key slots + checksum
        byte[] header = {(byte)0x57, (byte)0xAB, 0x00, 0x02, 0x08};
        byte[] data = new byte[14];
        System.arraycopy(header, 0, data, 0, 5);
        data[5] = (byte) modifier;
        data[6] = 0;
        data[7] = (byte) keyCode;
        // slots 2-6 = 0
        int sum = 0;
        for (int i = 0; i < 13; i++) sum += (data[i] & 0xFF);
        data[13] = (byte)(sum & 0xFF);
        HIDSender.sendPacket(usbPort, service, data, "RawHID");
    }

    /**
     * Send a Consumer Control (multimedia) report.
     * Uses CH9329 command 0x03 for Consumer Control page (0x0C) HID codes.
     *
     * @param consumerCode Consumer Control usage code (e.g. 0xB5=Next, 0xCD=Play/Pause)
     *                     Use 0 to release
     */
    public void sendConsumerControl(int consumerCode) {
        if (InputInjectionGate.blocksManualInput()) {
            Log.v(TAG, "Manual consumer control ignored during text injection");
            return;
        }
        if (!isConnected()) return;
        BluetoothService service = bluetoothService;
        if (currentConnectionType == ConnectionType.BLUETOOTH && service == null) {
            service = getBluetoothService();
            if (service == null) return;
        }
        // CH9329 Consumer Control packet: 57 AB 00 03 02 + 2-byte code (LE) + checksum
        byte[] header = {(byte)0x57, (byte)0xAB, 0x00, 0x03, 0x02};
        byte[] data = new byte[8];
        System.arraycopy(header, 0, data, 0, 5);
        data[5] = (byte)(consumerCode & 0xFF);
        data[6] = (byte)((consumerCode >> 8) & 0xFF);
        int sum = 0;
        for (int i = 0; i < 7; i++) sum += (data[i] & 0xFF);
        data[7] = (byte)(sum & 0xFF);
        HIDSender.sendPacket(usbPort, service, data, "ConsumerCtrl");
    }

    /**
     * Send HID mouse movement
     * @param deltaX X movement (-128 to 127)
     * @param deltaY Y movement (-128 to 127)
     * @param buttons Mouse buttons (bitmask)
     */
    public void sendMouseMovement(int deltaX, int deltaY, int buttons) {
        if (!isConnected()) {
            Log.w(TAG, "Cannot send mouse movement: not connected");
            return;
        }
        HIDSender.sendMouseMovement(usbPort, bluetoothService, deltaX, deltaY, buttons);
    }

    /**
     * Send a paced relative mouse report built by {@link MouseReportSender} (movement,
     * buttons and wheel in one frame). Resolves the Bluetooth service the same way as
     * {@link #sendKeyboardReport} and skips the packet pacing sleep — the sender thread
     * already throttles to ~125 Hz.
     *
     * @param deltaX relative X (-127..127)
     * @param deltaY relative Y (-127..127)
     * @param buttons HID button bitmask (left=1, right=2, middle=4)
     * @param wheel vertical wheel notches (-127..127)
     */
    public void sendMouseReport(int deltaX, int deltaY, int buttons, int wheel) {
        if (!isConnected()) {
            return;
        }
        BluetoothService service = bluetoothService;
        if (currentConnectionType == ConnectionType.BLUETOOTH && service == null) {
            service = getBluetoothService();
            if (service == null) {
                return;
            }
        }
        HIDSender.sendMouseReport(usbPort, service, deltaX, deltaY, buttons, wheel);
    }

    /**
     * Send touchpad scroll (wheel + horizontal pan), matching Keyboard and Mouse two-finger scroll.
     *
     * @param deltaX horizontal scroll delta (clamped to -127..127)
     * @param deltaY vertical wheel delta (clamped to -127..127)
     */
    public void sendScroll(int deltaX, int deltaY) {
        if (!isConnected()) {
            Log.w(TAG, "Cannot send scroll: not connected");
            return;
        }
        HIDSender.sendScroll(usbPort, bluetoothService, deltaX, deltaY);
    }

    /**
     * Send HID mouse click
     * @param button Button (1=left, 2=right, 4=middle)
     * @param press True for press, false for release
     */
    public void sendMouseClick(int button, boolean press) {
        if (!isConnected()) {
            Log.w(TAG, "Cannot send mouse click: not connected");
            return;
        }
        HIDSender.sendMouseClick(usbPort, bluetoothService, button, press);
    }

    /**
     * Send HID gamepad event
     * @param buttons Gamepad buttons bitmask
     * @param leftX Left stick X (-128 to 127)
     * @param leftY Left stick Y (-128 to 127)
     * @param rightX Right stick X (-128 to 127)
     * @param rightY Right stick Y (-128 to 127)
     */
    public void sendGamepadEvent(int buttons, int leftX, int leftY, int rightX, int rightY) {
        if (!isConnected()) {
            Log.w(TAG, "Cannot send gamepad event: not connected");
            return;
        }
        HIDSender.sendGamepadEvent(usbPort, bluetoothService, buttons, leftX, leftY, rightX, rightY);
    }

    // ---------- USB Serial Reader Thread ----------

    /**
     * Start a background thread to read USB serial responses.
     * This feeds data to the Ch9329InboundParser for parsing responses like ECM IP config.
     */
    private void startUsbReaderThread() {
        if (usbReaderThread != null && usbReaderThread.isAlive()) {
            Log.w(TAG, "USB reader thread already running");
            return;
        }
        if (usbInboundParser == null) {
            Log.w(TAG, "Cannot start USB reader: parser not set");
            return;
        }
        usbReaderRunning = true;
        usbReaderThread = new Thread(() -> {
            byte[] buffer = new byte[256];
            int readCount = 0;
            boolean linkLost = false;
            Log.d(TAG, "USB reader thread started");
            while (usbReaderRunning) {
                UsbSerialPort port = usbPort;
                if (port == null) {
                    Log.d(TAG, "USB reader: port is null, exiting");
                    break;
                }
                try {
                    int numBytesRead = port.read(buffer, 500); // 500ms timeout
                    readCount++;
                    if (numBytesRead > 0) {
                        Log.d(TAG, "USB read " + numBytesRead + " bytes (count=" + readCount + ")");
                        // Feed OTA taps first so a firmware-update exchange gets the raw bytes
                        // without waiting for the generic parser.
                        for (UsbInboundTap tap : usbInboundTaps) {
                            try {
                                tap.onUsbInboundBytes(buffer, numBytesRead);
                            } catch (RuntimeException e) {
                                Log.w(TAG, "USB inbound tap failed: " + e.getMessage());
                            }
                        }
                        if (usbInboundParser != null) {
                            usbInboundParser.append(buffer, numBytesRead);
                        }
                    } else if (readCount <= 5 || readCount % 50 == 0) {
                        // Log first 5 and every 50th empty read to avoid spam
                        Log.d(TAG, "USB read returned " + numBytesRead + " (count=" + readCount + ")");
                    }
                } catch (IOException e) {
                    if (!usbReaderRunning) {
                        break; // expected: StopUsbReaderThread() closed the port
                    }
                    Log.e(TAG, "USB read error, treating the link as lost: " + e.getMessage());
                    linkLost = true;
                    break;
                }
            }
            Log.d(TAG, "USB reader thread stopped after " + readCount + " reads");
            if (linkLost) {
                onUsbReaderLinkLost();
            }
        }, "USB-Serial-Reader");
        usbReaderThread.setDaemon(true);
        usbReaderThread.start();
    }

    /**
     * The reader thread died on an IOException. Without this the port reference would stay
     * non-null, {@link #isConnected()} would keep reporting CONNECTED and every command sent
     * afterwards would be answered by nobody — the UI then only sees timeouts until the whole
     * app is restarted. Dropping the port lets upper layers fall back to BLE or report an
     * honest disconnect.
     */
    private void onUsbReaderLinkLost() {
        usbReaderRunning = false;
        UsbSerialPort port = usbPort;
        usbPort = null;
        if (port != null) {
            try {
                port.close();
            } catch (IOException e) {
                Log.w(TAG, "USB link lost; closing the stale port failed: " + e.getMessage());
            }
        }
        if (currentConnectionType == ConnectionType.USB) {
            updateConnectionState(ConnectionType.NONE, ConnectionState.DISCONNECTED);
        }
        notifyError("USB link lost: the device stopped responding. Reconnect the cable.");
    }

    /**
     * Stop the USB serial reader thread.
     */
    private void stopUsbReaderThread() {
        usbReaderRunning = false;
        if (usbReaderThread != null) {
            Log.d(TAG, "Stopping USB reader thread");
            usbReaderThread.interrupt();
            try {
                usbReaderThread.join(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            usbReaderThread = null;
        }
    }

    /**
     * Phase 1: Set macro injection flag.
     * When true, key events from macro playback will not trigger recording.
     * This prevents macro-recording-macro loops.
     */
    public void setInjectingMacro(boolean injecting) {
        this.isInjectingMacro = injecting;
        Log.v(TAG, "Macro injection flag set to: " + injecting);
    }

    /**
     * Phase 1: Check if currently injecting macro events.
     */
    public boolean isInjectingMacro() {
        return isInjectingMacro;
    }
}
