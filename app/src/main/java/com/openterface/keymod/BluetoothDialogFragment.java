package com.openterface.keymod;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;

import com.openterface.keymod.hid.Ch9329InboundParser.BleNameResponseListener;

import com.polidea.rxandroidble2.RxBleClient;
import com.polidea.rxandroidble2.RxBleDevice;
import com.polidea.rxandroidble2.scan.ScanSettings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import io.reactivex.disposables.Disposable;

public class BluetoothDialogFragment extends DialogFragment {

    private static final String TAG = "BluetoothDialogFragment";
    private static final String LOG_PREFIX = "[Bluetooth] ";
    private static final int REQUEST_BLUETOOTH_PERMISSIONS = 1001;
    private static final int REQUEST_ENABLE_BLUETOOTH = 1002;
    private static final int REQUEST_CHECK_LOCATION_SETTINGS = 1003;
    private static final int SCAN_DURATION_MS = 12000;

    private BluetoothAdapter bluetoothAdapter;
    private Button turnOnBtButton;
    private TextView btWarningText;
    private ListView devicesListView;
    private Button scanButton;
    private ListDeviceAdapter devicesAdapter;
    private final ArrayList<ListRow> rows = new ArrayList<>();
    private RxBleClient rxBleClient;
    private Disposable scanSubscription;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean isScanning = false;
    private final Object scanLock = new Object();
    private BluetoothService bluetoothService;
    private boolean isServiceBound;
    private ConnectionManager connectionManager;

    /** MAC upper case -> RSSI from current scan session */
    private final Map<String, Integer> rssiByMac = new HashMap<>();

    private final ArrayList<RxBleDevice> scannedDevices = new ArrayList<>();
    private Runnable scanEndRunnable;
    private boolean btReceiverRegistered;

    // Pending BLE rename operation — stores MAC and name while waiting for firmware response
    private String pendingRenameMac;
    private String pendingRenameName;

    public interface BluetoothConnectionListener {
        void onBluetoothConnectionChanged(boolean isConnected);
    }

    private BluetoothConnectionListener connectionListener;

    private final BroadcastReceiver btStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(intent.getAction())) {
                int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
                Log.v(TAG, LOG_PREFIX + "BT state changed to: " + state);
                if (state == BluetoothAdapter.STATE_OFF) {
                    stopScan();
                    scannedDevices.clear();
                    rssiByMac.clear();
                    if (connectionListener != null) {
                        connectionListener.onBluetoothConnectionChanged(false);
                    }
                }
                updateBluetoothState();
                rebuildDeviceList();
            }
        }
    };

    private final BluetoothService.ConnectionStateListener bleStateListener =
            new BluetoothService.ConnectionStateListener() {
                @Override
                public void onBluetoothConnecting(RxBleDevice device) {
                    postRebuild();
                }

                @Override
                public void onBluetoothConnected(RxBleDevice device) {
                    if (device != null) {
                        String mac = device.getMacAddress().toUpperCase(Locale.US);
                        scannedDevices.removeIf(d -> d.getMacAddress().equalsIgnoreCase(mac));
                    }
                    postRebuild();
                }

                @Override
                public void onBluetoothDisconnected(RxBleDevice device) {
                    postRebuild();
                }

                @Override
                public void onBluetoothError(RxBleDevice device, String error) {
                    postRebuild();
                }

                @Override
                public void onBluetoothRssiChanged(RxBleDevice device, int rssi) {
                    if (device != null) {
                        rssiByMac.put(device.getMacAddress().toUpperCase(Locale.US), rssi);
                    }
                    postRebuild();
                }
            };

    // BLE name response listener — handles firmware response for 0x23 command
    private final BleNameResponseListener bleNameResponseListener = frame -> {
        int status = BleNameManager.parseSetNameResponse(frame);
        if (isAdded() && getActivity() != null) {
            final int result = status;
            getActivity().runOnUiThread(() -> onBleNameResultReceived(result));
        }
    };

    private void postRebuild() {
        if (isAdded()) {
            mainHandler.post(this::rebuildDeviceList);
        }
    }

    private final ServiceConnection serviceConnection =
            new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, IBinder service) {
                    BluetoothService.BluetoothBinder binder = (BluetoothService.BluetoothBinder) service;
                    bluetoothService = binder.getService();
                    isServiceBound = true;
                    bluetoothService.setRxBleClient(rxBleClient);
                    bluetoothService.addConnectionStateListener(bleStateListener);
                    bluetoothService.addBleNameResponseListener(bleNameResponseListener);
                    boolean isConnected = bluetoothService.isConnected();
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) requireActivity()).isBluetoothConnected = isConnected;
                    }
                    if (connectionListener != null) {
                        connectionListener.onBluetoothConnectionChanged(isConnected);
                    }
                    if (bluetoothAdapter != null
                            && bluetoothAdapter.isEnabled()
                            && isServiceBound
                            && bluetoothService != null) {
                        RxBleDevice connectedDevice = bluetoothService.getConnectedDevice();
                        if (connectedDevice != null) {
                            rebuildDeviceList();
                        } else {
                            connectMostRecentPairedIfIdle();
                        }
                    }
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    if (bluetoothService != null) {
                        bluetoothService.removeConnectionStateListener(bleStateListener);
                        bluetoothService.removeBleNameResponseListener(bleNameResponseListener);
                    }
                    isServiceBound = false;
                    bluetoothService = null;
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) requireActivity()).isBluetoothConnected = false;
                    }
                    if (connectionListener != null) {
                        connectionListener.onBluetoothConnectionChanged(false);
                    }
                }
            };

    private static final int TYPE_HEADER_PAIRED = 0;
    private static final int TYPE_ROW_PAIRED = 1;
    private static final int TYPE_HEADER_SCANNED = 2;
    private static final int TYPE_ROW_SCANNED = 3;

    private static class ListRow {
        final int type;
        final String headerTitle;
        final PairedBleDevice paired;
        final RxBleDevice scannedDevice;
        final int rssi;

        static ListRow headerPaired(@NonNull Context ctx) {
            return new ListRow(TYPE_HEADER_PAIRED, ctx.getString(R.string.bt_header_paired_devices), null, null, 0);
        }

        static ListRow headerScanned(@NonNull Context ctx) {
            return new ListRow(TYPE_HEADER_SCANNED, ctx.getString(R.string.bt_header_new_devices_scan), null, null, 0);
        }

        static ListRow paired(PairedBleDevice p, int rssi) {
            return new ListRow(TYPE_ROW_PAIRED, null, p, null, rssi);
        }

        static ListRow scanned(RxBleDevice d, int rssi) {
            return new ListRow(TYPE_ROW_SCANNED, null, null, d, rssi);
        }

        private ListRow(
                int type,
                String headerTitle,
                PairedBleDevice paired,
                RxBleDevice scannedDevice,
                int rssi) {
            this.type = type;
            this.headerTitle = headerTitle;
            this.paired = paired;
            this.scannedDevice = scannedDevice;
            this.rssi = rssi;
        }
    }

    private class ListDeviceAdapter extends ArrayAdapter<ListRow> {
        ListDeviceAdapter(Context context, ArrayList<ListRow> list) {
            super(context, 0, list);
        }

        @NonNull
        @Override
        public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            ListRow row = getItem(position);
            if (row == null) {
                return convertView;
            }
            int type = row.type;
            if (type == TYPE_HEADER_PAIRED || type == TYPE_HEADER_SCANNED) {
                if (convertView == null
                        || convertView.getTag() == null
                        || !convertView.getTag().equals("HEADER")) {
                    convertView =
                            LayoutInflater.from(getContext())
                                    .inflate(android.R.layout.simple_list_item_1, parent, false);
                    convertView.setTag("HEADER");
                }
                TextView textView = convertView.findViewById(android.R.id.text1);
                textView.setText(row.headerTitle);
                textView.setTextSize(14);
                textView.setTypeface(null, android.graphics.Typeface.BOLD);
                textView.setTextColor(ContextCompat.getColor(getContext(), R.color.text_secondary));
                convertView.setBackgroundColor(ContextCompat.getColor(getContext(), R.color.bluetooth_surface));
                convertView.setEnabled(false);
                convertView.setOnClickListener(null);
            } else {
                if (convertView == null
                        || convertView.getTag() == null
                        || !convertView.getTag().equals("DEVICE")) {
                    convertView =
                            LayoutInflater.from(getContext())
                                    .inflate(R.layout.list_item_bluetooth_device, parent, false);
                    convertView.setTag("DEVICE");
                }
                TextView nameView = convertView.findViewById(R.id.device_name);
                TextView addressView = convertView.findViewById(R.id.device_address);
                TextView detailView = convertView.findViewById(R.id.last_connected);

                if (type == TYPE_ROW_PAIRED && row.paired != null) {
                    String mac = row.paired.mac;
                    nameView.setText(row.paired.name);
                    addressView.setText(mac);
                    String status = pairedStatusLine(mac, row.rssi);
                    detailView.setText(status);
                    detailView.setVisibility(View.VISIBLE);
                } else if (type == TYPE_ROW_SCANNED && row.scannedDevice != null) {
                    String deviceName = sanitizeDeviceName(row.scannedDevice.getName());
                    nameView.setText(deviceName);
                    addressView.setText(row.scannedDevice.getMacAddress());
                    if (row.rssi != 0) {
                        Context ctx = getContext();
                        if (ctx != null) {
                            String distance = BluetoothDialogFragment.this.rssiToEstimatedDistance(row.rssi);
                            String signalStrength =
                                    row.rssi >= -50
                                            ? ctx.getString(R.string.bt_signal_excellent)
                                            : row.rssi >= -70
                                                    ? ctx.getString(R.string.bt_signal_good)
                                                    : ctx.getString(R.string.bt_signal_weak);
                            detailView.setText(
                                    ctx.getString(
                                            R.string.bt_scanned_device_detail,
                                            signalStrength,
                                            row.rssi,
                                            distance));
                        }
                        detailView.setVisibility(View.VISIBLE);
                    } else {
                        detailView.setVisibility(View.GONE);
                    }
                }
            }
            return convertView;
        }

        @Override
        public int getItemViewType(int position) {
            return getItem(position).type;
        }

        @Override
        public int getViewTypeCount() {
            return 4;
        }

        @Override
        public boolean isEnabled(int position) {
            int t = getItem(position).type;
            return t == TYPE_ROW_PAIRED || t == TYPE_ROW_SCANNED;
        }
    }

    private String pairedStatusLine(String macUpper, int scanRssi) {
        if (isServiceBound
                && bluetoothService != null
                && bluetoothService.isConnected()
                && bluetoothService.getConnectedDevice() != null
                && bluetoothService.getConnectedDevice().getMacAddress().equalsIgnoreCase(macUpper)) {
            if (scanRssi != 0) {
                return getString(R.string.bt_paired_connected_rssi, scanRssi);
            }
            return getString(R.string.connected);
        }
        String last = formatRelativeTime(getCm().getPairedDevicesByRecency(), macUpper);
        if (scanRssi != 0) {
            if (last != null) {
                return getString(R.string.bt_paired_last_and_rssi, last, scanRssi);
            }
            return getString(R.string.bt_paired_in_range_rssi, scanRssi);
        }
        return last != null ? last : getString(R.string.bt_paired_saved_not_in_range);
    }

    private String formatRelativeTime(List<PairedBleDevice> pairedList, String macUpper) {
        for (PairedBleDevice p : pairedList) {
            if (p.mac.equalsIgnoreCase(macUpper)) {
                return formatAge(p.lastConnectedAtMs);
            }
        }
        return null;
    }

    private String formatAge(long lastMs) {
        long diff = System.currentTimeMillis() - lastMs;
        int minutes = (int) (diff / 60000);
        int hours = (int) (diff / 3600000);
        int days = (int) (diff / 86400000);
        if (minutes < 1) {
            return getString(R.string.bt_last_used_just_now);
        }
        if (minutes < 60) {
            return getString(R.string.bt_last_used_minutes_ago, minutes);
        }
        if (hours < 24) {
            return getString(R.string.bt_last_used_hours_ago, hours);
        }
        if (days < 7) {
            return getString(R.string.bt_last_used_days_ago, days);
        }
        String dateStr =
                new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
                        .format(new java.util.Date(lastMs));
        return getString(R.string.bt_last_used_date, dateStr);
    }

    private String sanitizeDeviceName(String name) {
        if (name == null) {
            return getString(R.string.bt_device_name_unknown);
        }
        return name.replaceAll("[^\\p{Print}]", "").trim();
    }

    public void setRxBleClient(RxBleClient client) {
        this.rxBleClient = client;
    }

    public void setConnectionManager(ConnectionManager manager) {
        this.connectionManager = manager;
    }

    public void setConnectionListener(BluetoothConnectionListener listener) {
        this.connectionListener = listener;
    }

    private ConnectionManager getCm() {
        if (connectionManager != null) {
            return connectionManager;
        }
        // Fall back to MainActivity's ConnectionManager to ensure we use the same
        // paired device list (same SharedPreferences instance).
        if (getActivity() instanceof MainActivity) {
            return ((MainActivity) getActivity()).getConnectionManager();
        }
        // Safety fallback: SharedPreferences are keyed by file name ("ConnectionPrefs"),
        // so a new ConnectionManager instance will still read/write the same data.
        return new ConnectionManager(requireContext());
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setCancelable(true);
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.activity_bluetooth, container, false);
        initializeUIComponents(view);
        initializeBluetooth();
        bindService();
        IntentFilter btFilter = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
        requireContext().registerReceiver(btStateReceiver, btFilter);
        btReceiverRegistered = true;
        rebuildDeviceList();
        return view;
    }

    private void bindService() {
        Intent intent = new Intent(requireContext(), BluetoothService.class);
        requireContext().bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE);
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() != null) {
            getDialog().setCanceledOnTouchOutside(true);
        }
        if (getDialog() != null && getDialog().getWindow() != null) {
            DisplayMetrics displayMetrics = new DisplayMetrics();
            requireActivity().getWindowManager().getDefaultDisplay().getMetrics(displayMetrics);
            int screenWidth = displayMetrics.widthPixels;
            int screenHeight = displayMetrics.heightPixels;
            boolean isLandscape =
                    getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;

            int dialogWidth = isLandscape ? (int) (screenWidth * 0.9) : (int) (screenWidth * 0.666);
            int dialogHeight = isLandscape ? (int) (screenHeight * 0.88) : (int) (screenHeight * 0.666);

            getDialog().getWindow().setLayout(dialogWidth, dialogHeight);
            getDialog().getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            Log.v(TAG, LOG_PREFIX + "Dialog size set to width: " + dialogWidth + ", height: " + dialogHeight);
        }
    }

    private void initializeUIComponents(View view) {
        turnOnBtButton = view.findViewById(R.id.turn_on_bt_button);
        btWarningText = view.findViewById(R.id.bt_warning_text);
        devicesListView = view.findViewById(R.id.devices_list);
        scanButton = view.findViewById(R.id.scan_button);

        devicesAdapter = new ListDeviceAdapter(requireContext(), rows);
        devicesListView.setAdapter(devicesAdapter);

        turnOnBtButton.setOnClickListener(v -> {
            enableBluetooth();
        });

        devicesListView.setOnItemClickListener(
                (parent, v, position, id) -> {
                    ListRow row = rows.get(position);
                    if (row.type == TYPE_ROW_PAIRED && row.paired != null) {
                        if (isCurrentlyConnectedTo(row.paired.mac)) {
                            confirmDisconnect(row.paired.name);
                        } else {
                            connectToMac(row.paired.mac, row.paired.name);
                        }
                    } else if (row.type == TYPE_ROW_SCANNED && row.scannedDevice != null) {
                        String n = sanitizeDeviceName(row.scannedDevice.getName());
                        String mac = row.scannedDevice.getMacAddress();
                        if (OpenterfaceBleDeviceNames.matchesAdvertisedName(n)
                                || OpenterfaceBleDeviceNames.matchesKnownOui(mac)) {
                            connectToMac(mac, n);
                        } else {
                            showToast(getString(R.string.bt_toast_select_supported_device));
                        }
                    }
                });

        devicesListView.setOnItemLongClickListener(
                (parent, v, position, id) -> {
                    ListRow row = rows.get(position);
                    if (row.type != TYPE_ROW_PAIRED || row.paired == null) {
                        showToast(getString(R.string.bt_toast_only_saved_can_forget));
                        return false;
                    }
                    String mac = row.paired.mac;
                    String deviceName = row.paired.name;

                    // Both connected and disconnected paired devices can be renamed or forgotten.
                    String[] options = new String[]{
                            getString(R.string.bt_rename),
                            getString(R.string.bt_forget_device_title)
                    };

                    new AlertDialog.Builder(requireContext())
                            .setTitle(deviceName)
                            .setItems(options, (dialog, which) -> {
                                if (which == 0) {
                                    // Rename
                                    showRenameDialog(mac, deviceName);
                                } else {
                                    // Forget
                                    showForgetDialog(mac, deviceName);
                                }
                            })
                            .show();
                    return true;
                });

        scanButton.setOnClickListener(
                v -> {
                    if (bluetoothAdapter != null && bluetoothAdapter.isEnabled()) {
                        if (!isScanning) {
                            startBleScan();
                        } else {
                            showToast(getString(R.string.bt_toast_scan_already_in_progress));
                        }
                    } else {
                        showToast(getString(R.string.bt_toast_enable_bluetooth_first));
                    }
                });
    }

    private boolean isCurrentlyConnectedTo(String mac) {
        return isServiceBound
                && bluetoothService != null
                && bluetoothService.isConnected()
                && bluetoothService.getConnectedDevice() != null
                && bluetoothService.getConnectedDevice().getMacAddress().equalsIgnoreCase(mac);
    }

    private void showForgetDialog(String mac, String deviceName) {
        if (isCurrentlyConnectedTo(mac)) {
            bluetoothService.disconnect();
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.bt_forget_device_title)
                .setMessage(getString(R.string.bt_forget_device_message, deviceName, mac))
                .setPositiveButton(R.string.bt_forget_confirm, (dialog, which) -> {
                    getCm().forgetPairedDevice(mac);
                    scannedDevices.removeIf(d -> d.getMacAddress().equalsIgnoreCase(mac));
                    rebuildDeviceList();
                    showToast(getString(R.string.bt_device_forgotten_toast, deviceName));
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showRenameDialog(String mac, String currentName) {
        if (!isCurrentlyConnectedTo(mac)) {
            showToast(getString(R.string.bt_rename_need_connected));
            return;
        }

        android.widget.EditText input = new android.widget.EditText(requireContext());
        input.setText(currentName);
        input.setSelection(input.getText().length());
        input.setHint(R.string.bt_rename_hint);

        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.bt_rename_title)
                .setMessage(getString(R.string.bt_rename_message))
                .setView(input)
                .setPositiveButton(R.string.bt_rename_confirm, (dialog, which) -> {
                    String newName = input.getText().toString().trim();
                    if (newName.isEmpty()) {
                        showToast(getString(R.string.bt_rename_empty));
                        return;
                    }
                    if (newName.length() > BleNameManager.MAX_NAME_LENGTH) {
                        showToast(getString(R.string.bt_rename_too_long));
                        return;
                    }

                    // Store pending rename info for response handler
                    pendingRenameMac = mac;
                    pendingRenameName = newName;

                    // Send 0x23 command to change BLE name on firmware
                    MainActivity activity = (MainActivity) getActivity();
                    if (activity != null) {
                        // Set flag to suppress connection error toasts during rename
                        // (firmware auto-reboots after CMD 0x23, causing BleDisconnectedException)
                        activity.setBleRenameInProgress(true);

                        BleNameManager.setName(
                                activity.getConnectionManager().getUsbPort(),
                                bluetoothService,
                                newName);

                        // Show "sending" state — success/error will be shown when firmware responds
                        showToast(getString(R.string.bt_rename_sending));
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * Handle BLE name change response from firmware.
     * Called when 0xA3 (success) or 0xE3 (error) response is received.
     */
    private void onBleNameResultReceived(int status) {
        // Clear the rename-in-progress flag regardless of outcome
        MainActivity activity = (MainActivity) getActivity();
        if (activity != null) {
            activity.setBleRenameInProgress(false);
        }

        if (status == BleNameManager.STATUS_SUCCESS) {
            // Success — update local paired device name and rebuild list
            if (pendingRenameMac != null && pendingRenameName != null) {
                getCm().renamePairedDevice(pendingRenameMac, pendingRenameName);
                rebuildDeviceList();
                showToast(getString(R.string.bt_rename_success, pendingRenameName));
            } else {
                showToast(getString(R.string.bt_rename_success_generic));
            }
        } else {
            // Error — show error message
            String errorMsg = BleNameManager.getErrorMessage(status);
            showToast(getString(R.string.bt_rename_error, errorMsg));
        }
        // Clear pending rename state
        pendingRenameMac = null;
        pendingRenameName = null;
    }

    private void confirmDisconnect(String displayName) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.bt_disconnect_confirm_title)
                .setMessage(getString(R.string.bt_disconnect_confirm_message, displayName))
                .setPositiveButton(
                        R.string.bt_disconnect_confirm,
                        (d, w) -> {
                            if (isServiceBound && bluetoothService != null) {
                                bluetoothService.disconnect();
                            }
                            showToast(getString(R.string.bt_disconnected_toast, displayName));
                        })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void connectToMac(String mac, String displayNameForToast) {
        if (!isServiceBound || bluetoothService == null) {
            showToast(getString(R.string.bt_toast_service_unavailable));
            return;
        }
        if (rxBleClient == null) {
            return;
        }
        RxBleDevice device = rxBleClient.getBleDevice(mac);
        if (bluetoothService.isConnected()
                && bluetoothService.getConnectedDevice() != null
                && bluetoothService.getConnectedDevice().getMacAddress().equalsIgnoreCase(mac)) {
            showToast(getString(R.string.bt_toast_device_already_connected));
            return;
        }
        showToast(getString(R.string.bt_toast_connecting_to, displayNameForToast));
        bluetoothService.connectToDevice(device);
    }

    private void connectMostRecentPairedIfIdle() {
        if (bluetoothAdapter == null
                || !bluetoothAdapter.isEnabled()
                || !isServiceBound
                || bluetoothService == null
                || bluetoothService.isConnected()
                || isScanning) {
            return;
        }
        List<PairedBleDevice> pl = getCm().getPairedDevicesByRecency();
        if (!pl.isEmpty()) {
            bluetoothService.connectToDevice(rxBleClient.getBleDevice(pl.get(0).mac));
        }
    }

    private void initializeBluetooth() {
        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
        if (bluetoothAdapter == null) {
            Log.v(TAG, LOG_PREFIX + "Bluetooth not supported on this device");
            showToast(getString(R.string.bt_toast_bt_not_supported));
            updateBluetoothState();
            return;
        }

        boolean hasRequiredPermissions;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            boolean hasBluetoothConnect =
                    ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_CONNECT)
                            == PackageManager.PERMISSION_GRANTED;
            boolean hasBluetoothScan =
                    ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_SCAN)
                            == PackageManager.PERMISSION_GRANTED;
            hasRequiredPermissions = hasBluetoothConnect && hasBluetoothScan;
        } else {
            hasRequiredPermissions =
                    ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                            == PackageManager.PERMISSION_GRANTED;
        }

        if (hasRequiredPermissions) {
            updateBluetoothState();
        } else {
            checkPermissions();
        }
    }

    private void checkPermissions() {
        String[] permissions;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            permissions =
                    new String[] {
                        Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT
                    };
        } else {
            permissions = new String[] {Manifest.permission.ACCESS_FINE_LOCATION};
        }

        ArrayList<String> permissionsToRequest = new ArrayList<>();
        for (String permission : permissions) {
            if (ContextCompat.checkSelfPermission(requireContext(), permission)
                    != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(permission);
            }
        }

        if (!permissionsToRequest.isEmpty()) {
            requestPermissions(permissionsToRequest.toArray(new String[0]), REQUEST_BLUETOOTH_PERMISSIONS);
        } else {
            initializeBluetooth();
        }
    }

    private void enableBluetooth() {
        if (bluetoothAdapter == null) {
            return;
        }

        boolean hasPermission;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            hasPermission =
                    ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_CONNECT)
                            == PackageManager.PERMISSION_GRANTED;
        } else {
            hasPermission =
                    ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                            == PackageManager.PERMISSION_GRANTED;
        }

        if (!hasPermission) {
            checkPermissions();
            return;
        }
        if (!bluetoothAdapter.isEnabled()) {
            Intent enableBtIntent = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
            startActivityForResult(enableBtIntent, REQUEST_ENABLE_BLUETOOTH);
        } else if (isServiceBound && bluetoothService.isConnected()) {
            showToast(getString(R.string.bt_toast_already_connected_one_device));
            rebuildDeviceList();
        } else if (!isScanning && isServiceBound) {
            connectMostRecentPairedIfIdle();
            if (getCm().getPairedDevicesByRecency().isEmpty()) {
                startBleScan();
            }
        } else if (!isScanning) {
            startBleScan();
        }
    }

    private void updateBluetoothState() {
        if (bluetoothAdapter == null) {
            turnOnBtButton.setEnabled(false);
            btWarningText.setVisibility(View.GONE);
            return;
        }
        boolean enabled = bluetoothAdapter.isEnabled();
        turnOnBtButton.setVisibility(enabled ? View.GONE : View.VISIBLE);
        btWarningText.setVisibility(enabled ? View.GONE : View.VISIBLE);
        scanButton.setEnabled(enabled);
    }

    /**
     * Returns true if location services are enabled, or if running on Android 12+
     * (where the BLUETOOTH_SCAN permission with neverForLocation makes location
     * services unnecessary for BLE scanning).
     */
    private boolean isLocationServicesEnabled() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            return true;
        }
        LocationManager locationManager =
                (LocationManager) requireContext().getSystemService(Context.LOCATION_SERVICE);
        return locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                || locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
    }

    private void promptEnableLocationServices() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.bt_location_dialog_title)
                .setMessage(R.string.bt_location_dialog_message)
                .setPositiveButton(
                        R.string.bt_enable_location,
                        (dialog, which) -> {
                            Intent intent = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
                            try {
                                startActivityForResult(intent, REQUEST_CHECK_LOCATION_SETTINGS);
                            } catch (android.content.ActivityNotFoundException e) {
                                Log.e(TAG, LOG_PREFIX + "Location settings activity not found", e);
                                showToast(getString(R.string.bt_toast_location_required));
                            }
                        })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void startBleScan() {
        if (rxBleClient == null) {
            Log.e(TAG, LOG_PREFIX + "RxBleClient is not initialized");
            showToast(getString(R.string.bt_toast_scanning_unavailable));
            return;
        }

        boolean hasPermission;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            hasPermission =
                    ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_SCAN)
                            == PackageManager.PERMISSION_GRANTED;
        } else {
            hasPermission =
                    ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                            == PackageManager.PERMISSION_GRANTED;
        }

        if (!hasPermission) {
            Log.w(TAG, LOG_PREFIX + "Required permission not granted for BLE scanning");
            checkPermissions();
            return;
        }

        if (!isLocationServicesEnabled()) {
            Log.w(TAG, LOG_PREFIX + "Location services disabled, prompting user to enable");
            promptEnableLocationServices();
            return;
        }

        synchronized (scanLock) {
            if (isScanning) {
                Log.v(TAG, LOG_PREFIX + "Scan already in progress, ignoring startBleScan");
                return;
            }
            isScanning = true;
            mainHandler.post(() -> scanButton.setEnabled(false));
        }

        Log.v(TAG, LOG_PREFIX + "Starting BLE scan for Openterface / KeyCmd devices...");
        showToast(getString(R.string.bt_toast_scanning_started));

        rssiByMac.clear();
        scannedDevices.clear();
        rebuildDeviceList();

        if (scanEndRunnable != null) {
            mainHandler.removeCallbacks(scanEndRunnable);
        }
        scanEndRunnable =
                () -> {
                    stopScan();
                    rebuildDeviceList();
                };
        mainHandler.postDelayed(scanEndRunnable, SCAN_DURATION_MS);

        ScanSettings scanSettings =
                new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();

        synchronized (scanLock) {
            scanSubscription =
                    rxBleClient
                            .scanBleDevices(scanSettings)
                            .timeout(SCAN_DURATION_MS, TimeUnit.MILLISECONDS)
                            .subscribe(
                                    scanResult -> {
                                        RxBleDevice device = scanResult.getBleDevice();
                                        String deviceName = sanitizeDeviceName(device.getName());
                                        String deviceAddress = device.getMacAddress();
                                        Log.d(TAG, LOG_PREFIX + "Scan result: name='" + deviceName + "' mac=" + deviceAddress);
                                        // Accept devices matching:
                                        // 1. Known advertised name pattern (openterface|kvm|keymod|keycmd)
                                        // 2. Already-paired/known MAC address
                                        // 3. Known OUI prefix (catches renamed devices)
                                        boolean nameMatch = OpenterfaceBleDeviceNames.matchesAdvertisedName(deviceName);
                                        boolean knownMac = getCm().isKnownBleMac(deviceAddress);
                                        boolean ouiMatch = OpenterfaceBleDeviceNames.matchesKnownOui(deviceAddress);
                                        Log.d(TAG, LOG_PREFIX + "Scan filter: nameMatch=" + nameMatch + " knownMac=" + knownMac + " ouiMatch=" + ouiMatch);
                                        if (!nameMatch && !knownMac && !ouiMatch) {
                                            return;
                                        }
                                        int rssi = scanResult.getRssi();
                                        synchronized (scanLock) {
                                            rssiByMac.put(deviceAddress.toUpperCase(Locale.US), rssi);
                                            if (getCm().isKnownBleMac(deviceAddress)) {
                                                mainHandler.post(this::rebuildDeviceList);
                                                return;
                                            }
                                            boolean exists = false;
                                            for (RxBleDevice d : scannedDevices) {
                                                if (d.getMacAddress().equalsIgnoreCase(deviceAddress)) {
                                                    exists = true;
                                                    break;
                                                }
                                            }
                                            if (!exists) {
                                                scannedDevices.add(device);
                                            }
                                            mainHandler.post(this::rebuildDeviceList);
                                        }
                                    },
                                    throwable -> {
                                        Log.e(TAG, LOG_PREFIX + "Scan error: " + throwable.getMessage(), throwable);
                                        showToast(getString(R.string.bt_toast_scan_finished));
                                        synchronized (scanLock) {
                                            isScanning = false;
                                            mainHandler.post(() -> scanButton.setEnabled(true));
                                        }
                                        if (scanEndRunnable != null) {
                                            mainHandler.removeCallbacks(scanEndRunnable);
                                        }
                                        rebuildDeviceList();
                                    },
                                    () -> {
                                        synchronized (scanLock) {
                                            isScanning = false;
                                            mainHandler.post(() -> scanButton.setEnabled(true));
                                        }
                                        if (scanEndRunnable != null) {
                                            mainHandler.removeCallbacks(scanEndRunnable);
                                        }
                                        rebuildDeviceList();
                                    });
        }
    }

    private void stopScan() {
        synchronized (scanLock) {
            if (scanSubscription != null && !scanSubscription.isDisposed()) {
                scanSubscription.dispose();
            }
            if (scanEndRunnable != null) {
                mainHandler.removeCallbacks(scanEndRunnable);
                scanEndRunnable = null;
            }
            if (isScanning) {
                isScanning = false;
                mainHandler.post(() -> scanButton.setEnabled(true));
            }
        }
    }

    private void rebuildDeviceList() {
        rows.clear();
        rows.add(ListRow.headerPaired(requireContext()));
        List<PairedBleDevice> paired = getCm().getPairedDevicesByRecency();
        for (PairedBleDevice p : paired) {
            int rssi = rssiByMac.getOrDefault(p.mac.toUpperCase(Locale.US), 0);
            rows.add(ListRow.paired(p, rssi));
        }
        rows.add(ListRow.headerScanned(requireContext()));
        for (RxBleDevice d : scannedDevices) {
            int rssi = rssiByMac.getOrDefault(d.getMacAddress().toUpperCase(Locale.US), 0);
            rows.add(ListRow.scanned(d, rssi));
        }
        if (devicesAdapter != null) {
            mainHandler.post(() -> devicesAdapter.notifyDataSetChanged());
        }
    }

    private String rssiToEstimatedDistance(int rssi) {
        if (rssi == 0) {
            return "?";
        }
        double txPower = -59.0;
        double n = 2.0;
        double distance = Math.pow(10.0, (txPower - rssi) / (10.0 * n));
        if (distance < 1.0) {
            return getString(R.string.bt_distance_cm, (int) (distance * 100));
        } else if (distance < 10.0) {
            return getString(R.string.bt_distance_m_one, distance);
        } else {
            return getString(R.string.bt_distance_m_many, distance);
        }
    }

    private void showToast(String message) {
        if (isAdded() && getContext() != null) {
            mainHandler.post(() -> UiToastLimiter.show(getContext(), message));
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_BLUETOOTH_PERMISSIONS) {
            boolean allGranted = true;
            for (int i = 0; i < grantResults.length; i++) {
                if (grantResults[i] != PackageManager.PERMISSION_GRANTED) {
                    allGranted = false;
                    if (!ActivityCompat.shouldShowRequestPermissionRationale(requireActivity(), permissions[i])) {
                        showPermissionSettingsDialog();
                    }
                }
            }
            if (allGranted && isServiceBound) {
                connectMostRecentPairedIfIdle();
            } else {
                showToast(getString(R.string.bt_toast_permissions_denied));
                updateBluetoothState();
            }
        }
    }

    private void showPermissionSettingsDialog() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.bt_permission_dialog_title)
                .setMessage(R.string.bt_permission_dialog_message)
                .setPositiveButton(
                        R.string.bt_open_system_settings,
                        (dialog, which) -> {
                            Intent intent = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                            intent.setData(android.net.Uri.parse("package:" + requireContext().getPackageName()));
                            startActivity(intent);
                        })
                .setNegativeButton(R.string.settings_history_cancel, (dialog, which) -> dismiss())
                .setCancelable(false)
                .show();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_ENABLE_BLUETOOTH) {
            if (resultCode == requireActivity().RESULT_OK) {
                showToast(getString(R.string.bt_toast_bt_enabled));
                updateBluetoothState();
                if (isServiceBound) {
                    connectMostRecentPairedIfIdle();
                    if (!isScanning) {
                        startBleScan();
                    }
                }
            } else {
                updateBluetoothState();
                showToast(getString(R.string.bt_toast_bt_not_enabled));
            }
        } else if (requestCode == REQUEST_CHECK_LOCATION_SETTINGS) {
            if (isLocationServicesEnabled()) {
                Log.v(TAG, LOG_PREFIX + "Location services enabled, starting BLE scan");
                if (isServiceBound && bluetoothAdapter.isEnabled() && !isScanning) {
                    startBleScan();
                }
            } else {
                Log.w(TAG, LOG_PREFIX + "Location services still disabled after settings return");
                showToast(getString(R.string.bt_toast_location_required));
            }
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        stopScan();
        if (btReceiverRegistered) {
            requireContext().unregisterReceiver(btStateReceiver);
            btReceiverRegistered = false;
        }
        if (bluetoothService != null) {
            bluetoothService.removeConnectionStateListener(bleStateListener);
        }
        if (isServiceBound) {
            requireContext().unbindService(serviceConnection);
            isServiceBound = false;
        }
        Log.v(TAG, LOG_PREFIX + "Dialog destroyed, connection maintained by BluetoothService");
    }
}
