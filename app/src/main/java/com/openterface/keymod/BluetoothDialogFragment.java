package com.openterface.keymod;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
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

import com.polidea.rxandroidble2.RxBleClient;
import com.polidea.rxandroidble2.RxBleDevice;
import com.polidea.rxandroidble2.scan.ScanRecord;
import com.polidea.rxandroidble2.scan.ScanResult;
import com.polidea.rxandroidble2.scan.ScanSettings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import io.reactivex.disposables.Disposable;

public class BluetoothDialogFragment extends DialogFragment {

    private static final String TAG = "BluetoothDialogFragment";
    private static final String LOG_PREFIX = "[Bluetooth] ";
    private static final int REQUEST_BLUETOOTH_PERMISSIONS = 1001;
    private static final int REQUEST_ENABLE_BLUETOOTH = 1002;
    private static final int REQUEST_CHECK_LOCATION_SETTINGS = 1003;
    /**
     * One discovery cycle: the system discovery service is kept running while our own BLE scan
     * stays registered. Measured on the Android 16 (MTK) device: a lone BluetoothLeScanner client
     * was delivered 0 hits for the target over 16 solo passes (79 s) while other advertisers kept
     * arriving at the usual rate, with a narrow ~10% duty cycle programmed for the lone client.
     * With discovery running alongside it the target was received in all 6 cycles over two runs
     * (10 and 16 hits). A third-party BLE scanner app fails the same way on that phone, so this is
     * a workaround for the platform, not a correction of our scan settings. Discovery auto-finishes
     * after roughly 12 s, so the session restarts it for every cycle.
     */
    private static final int DISCOVERY_CYCLE_MS = 12500;
    /** Number of discovery cycles one scan session runs. */
    private static final int DISCOVERY_CYCLES = 3;
    /** Total scan window of one session. */
    private static final int SCAN_DURATION_MS = DISCOVERY_CYCLE_MS * DISCOVERY_CYCLES;

    /**
     * Debug switch for the scan list: when true every advertisement seen on air is listed, which is
     * useful while chasing a device that does not show up, but floods the list with the dozens of
     * unrelated named devices the discovery phase reports. Off by default.
     */
    private static final boolean SHOW_ALL_DEVICES = false;

    /**
     * Strength a weakly identified device must reach to be listed anyway. 0xFFF0 is the WCH
     * SimpleProfile default and many unrelated products advertise it, so a UUID-only hit is a
     * weak signal; a device this close is almost certainly the one the user is holding the phone
     * next to, while a stranger's box two rooms away lands around -90 dBm. This keeps the list
     * usable without hard-coding a payload rule that a firmware update could invalidate.
     */
    private static final int NEARBY_RSSI_DBM = -75;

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
    /**
     * Application context cached while the fragment is attached. Scan callbacks and posted
     * runnables outlive onDestroyView, so requireContext()/getString() must not be used there.
     */
    private Context appContext;

    /** Built from appContext when MainActivity has not injected one; app-scoped, so it survives. */
    private ConnectionManager fallbackCm;

    /** MAC upper case -> RSSI from current scan session */
    private final Map<String, Integer> rssiByMac = new HashMap<>();

    /** MAC upper case -> parsed advertisement facts, used to tell our firmware from look-alikes. */
    private final Map<String, OpenterfaceBleDeviceNames.AdvertFacts> advertByMac = new HashMap<>();

    private final ArrayList<RxBleDevice> scannedDevices = new ArrayList<>();
    /** MAC upper case -> name resolved from device name or the advertisement payload. */
    private final Map<String, String> nameByMac = new HashMap<>();
    /** Advertisements received in the current scan, matched or not (used for the empty hint). */
    private int advSeenCount;
    /**
     * Scanned rows that survived shouldList() in the last rebuild. scannedDevices keeps every
     * advertiser, so its size cannot tell whether the scanned section ended up empty.
     */
    private int listedScannedCount;
    /** MACs already logged as "not an Openterface advertisement" (one log line per device). */
    private final Set<String> filteredMacs = new HashSet<>();
    /** Coalesces burst advertisement callbacks into one list rebuild. */
    private boolean listRebuildPending;
    private Runnable scanEndRunnable;
    /** Delayed phase starters of the running session, cancelled together with it. */
    private final ArrayList<Runnable> sessionRunnables = new ArrayList<>();
    private boolean btReceiverRegistered;
    /** True while the ACTION_FOUND receiver for the system discovery phase is registered. */
    private boolean discoveryReceiverRegistered;
    /** Context that registered the receivers / bound the service; unregister needs the same one. */
    private Context receiversContext;
    private Context bindContext;
    /** MACs already logged during the current discovery phase (one log line per device). */
    private final Set<String> discoveryLoggedMacs = new HashSet<>();
    /**
     * Label of the phase the running scan pass belongs to, printed with every MATCH/NO-MATCH line
     * so a capture can be split per phase without cross-referencing timestamps.
     */
    private volatile String scanPhase = "idle";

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
                    advertByMac.clear();
                    if (connectionListener != null) {
                        connectionListener.onBluetoothConnectionChanged(false);
                    }
                }
                updateBluetoothState();
                rebuildDeviceList();
            }
        }
    };

    /**
     * Results of BluetoothAdapter.startDiscovery(), i.e. the system discovery service the Settings
     * bluetooth page itself uses. Unlike BluetoothLeScanner it reports classic (BR/EDR) devices as
     * well as LE ones, and it is a different code path inside the stack, so a device that is
     * invisible to the in-app LE scan can still show up here.
     */
    private final BroadcastReceiver discoveryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (dev == null) {
                    return;
                }
                int rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, (short) 0);
                addDiscoveryDevice(dev, rssi);
            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                Log.v(TAG, LOG_PREFIX + "Discovery finished, devices so far=" + scannedDevices.size()
                        + " discovered=" + discoveryLoggedMacs.size());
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
            ListRow row = rowAt(position);
            if (row == null) {
                // Never return null: AbsListView treats a null getView() result as a hard error.
                // A scan result can arrive while the list is being re-laid out, so fall back to an
                // empty single-line row instead of crashing.
                if (convertView == null) {
                    convertView =
                            LayoutInflater.from(getContext())
                                    .inflate(android.R.layout.simple_list_item_1, parent, false);
                }
                convertView.setTag(null);
                TextView textView = convertView.findViewById(android.R.id.text1);
                textView.setText("");
                convertView.setEnabled(false);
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
                    nameView.setText(displayName(row.scannedDevice));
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

        /**
         * The adapter's list is rebuilt (cleared then refilled) whenever a scan result arrives,
         * while ListView still draws with the row count of the previous layout pass. During that
         * window dispatchDraw -&gt; isEnabled/getItemViewType can ask for a position that no longer
         * exists, which threw IndexOutOfBoundsException and killed the process mid-scan.
         */
        private ListRow rowAt(int position) {
            if (position < 0 || position >= getCount()) {
                return null;
            }
            return getItem(position);
        }

        @Override
        public int getItemViewType(int position) {
            ListRow row = rowAt(position);
            return row == null ? TYPE_ROW_SCANNED : row.type;
        }

        @Override
        public int getViewTypeCount() {
            return 4;
        }

        @Override
        public boolean isEnabled(int position) {
            ListRow row = rowAt(position);
            if (row == null) {
                return false;
            }
            return row.type == TYPE_ROW_PAIRED || row.type == TYPE_ROW_SCANNED;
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
            // Called from the Rx scan callback, which can deliver one last result after the
            // dialog was closed; requireContext()/getString() then threw
            // "Fragment not attached to a context" and crashed the app.
            Context ctx = appContext;
            if (ctx == null) {
                ctx = isAdded() ? getContext() : null;
            }
            return ctx != null ? ctx.getString(R.string.bt_device_name_unknown) : "unknown";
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

    /**
     * ConnectionManager is injected by MainActivity once the activity is up, but scan callbacks can
     * land before that and after onDestroyView. It therefore must never be built from
     * requireContext(): that throws "Fragment not attached to a context" and killed the process
     * every time the panel was closed mid-scan.
     */
    private ConnectionManager getCm() {
        if (connectionManager != null) {
            return connectionManager;
        }
        if (fallbackCm == null) {
            Context ctx = appContext != null ? appContext : getContext();
            if (ctx == null) {
                return null;
            }
            fallbackCm = new ConnectionManager(ctx);
        }
        return fallbackCm;
    }

    /** String lookup that works after detach (requireContext()/getString() would throw). */
    private String str(int resId, Object... formatArgs) {
        Context ctx = appContext != null ? appContext : getContext();
        return ctx == null ? "" : ctx.getString(resId, formatArgs);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Cached here, not in onCreateView: it must stay valid for the whole fragment lifetime so
        // late scan callbacks still have something to read.
        Context ctx = getContext();
        if (ctx != null) {
            appContext = ctx.getApplicationContext();
        }
        setCancelable(true);
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        appContext = requireContext().getApplicationContext();
        View view = inflater.inflate(R.layout.activity_bluetooth, container, false);
        initializeUIComponents(view);
        initializeBluetooth();
        bindService();
        if (!btReceiverRegistered) {
            IntentFilter btFilter = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
            receiversContext = requireContext();
            receiversContext.registerReceiver(btStateReceiver, btFilter);
            btReceiverRegistered = true;
        }
        if (!discoveryReceiverRegistered) {
            IntentFilter discFilter = new IntentFilter(BluetoothDevice.ACTION_FOUND);
            discFilter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
            receiversContext = requireContext();
            receiversContext.registerReceiver(discoveryReceiver, discFilter);
            discoveryReceiverRegistered = true;
        }
        rebuildDeviceList();
        return view;
    }

    private void bindService() {
        Context ctx = requireContext();
        bindContext = ctx;
        Intent intent = new Intent(ctx, BluetoothService.class);
        ctx.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE);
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
                        String n = resolveName(row.scannedDevice);
                        String mac = row.scannedDevice.getMacAddress();
                        // shouldList() already narrowed the list to plausible Openterface devices,
                        // so no second check is needed here. Should it be a look-alike after all,
                        // the GATT setup finds no 0xFFF0 service and the attempt fails with a toast.
                        connectToMac(mac, n);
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
                    if (isServiceBound
                            && bluetoothService.isConnected()
                            && bluetoothService.getConnectedDevice() != null
                            && bluetoothService.getConnectedDevice().getMacAddress().equalsIgnoreCase(mac)) {
                        bluetoothService.disconnect();
                    }
                    new AlertDialog.Builder(requireContext())
                            .setTitle(R.string.bt_forget_device_title)
                            .setMessage(
                                    getString(R.string.bt_forget_device_message, deviceName, mac))
                            .setPositiveButton(
                                    R.string.bt_forget_confirm,
                                    (dialog, which) -> {
                                        getCm().forgetPairedDevice(mac);
                                        scannedDevices.removeIf(d -> d.getMacAddress().equalsIgnoreCase(mac));
                                        rebuildDeviceList();
                                        showToast(
                                                getString(R.string.bt_device_forgotten_toast, deviceName));
                                    })
                            .setNegativeButton(android.R.string.cancel, null)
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
        // New (scanned) devices likely need pairing — hint the default PIN before the system dialog appears.
        if (!getCm().isKnownBleMac(mac)) {
            showToast(getString(R.string.bt_pairing_pin_hint, PairingCodeManager.DEFAULT_PIN));
        }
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
        advertByMac.clear();
        scannedDevices.clear();
        nameByMac.clear();
        filteredMacs.clear();
        advSeenCount = 0;
        rebuildDeviceList();

        if (scanEndRunnable != null) {
            mainHandler.removeCallbacks(scanEndRunnable);
        }
        scanEndRunnable =
                () -> {
                    stopScan();
                    rebuildDeviceList();
                    warnIfNoMatch();
                };
        mainHandler.postDelayed(scanEndRunnable, SCAN_DURATION_MS);

        // Every cycle keeps two scan clients alive at once: our own BluetoothLeScanner
        // subscription and the system discovery service. That combination is what makes the
        // controller deliver the advertisement stream (see DISCOVERY_CYCLE_MS). The report mode
        // alternates across cycles (extended, legacy, extended); both modes received hits in the
        // measured concurrent sessions, so the alternation is kept as a fallback rather than a
        // measured requirement.
        Log.v(TAG, LOG_PREFIX + "Scan session start: " + DISCOVERY_CYCLES + " x "
                + DISCOVERY_CYCLE_MS + "ms of concurrent discovery + BLE scan");
        discoveryLoggedMacs.clear();
        synchronized (sessionRunnables) {
            sessionRunnables.clear();
        }
        for (int cycle = 0; cycle < DISCOVERY_CYCLES; cycle++) {
            final int index = cycle;
            // Cycles 0 and 2 register extended reports (legacy=false), cycle 1 legacy reports.
            final boolean legacy = cycle % 2 != 0;
            long delay = (long) cycle * DISCOVERY_CYCLE_MS;
            if (cycle == 0) {
                startDiscoveryCycle(index, legacy);
            } else {
                scheduleSessionPhase(() -> startDiscoveryCycle(index, legacy), delay);
            }
        }
    }

    /**
     * Starts one discovery cycle: registers (or re-registers) our BLE scan, then restarts the
     * system discovery service on top of it. Discovery is cancelled first because a still running
     * one would make startDiscovery() a no-op and the radio would fall back to the narrow window.
     */
    private void startDiscoveryCycle(int index, boolean legacy) {
        startScanPass(legacy, "cycle" + index + "-legacy=" + legacy, true);
        startSystemDiscovery();
    }

    /**
     * Schedules one phase of the running session. Unlike a bare postDelayed this can be cancelled
     * from stopScan(), otherwise a phase keeps starting after the dialog is gone and leaves an LE
     * scan running in the background.
     */
    private void scheduleSessionPhase(Runnable phase, long delayMs) {
        synchronized (sessionRunnables) {
            sessionRunnables.add(phase);
        }
        mainHandler.postDelayed(phase, delayMs);
    }

    /**
     * Runs BluetoothAdapter.startDiscovery() for the first phase of a scan session. It goes
     * through the system discovery service instead of BluetoothLeScanner, and it is the same
     * service the system Bluetooth page relies on.
     */
    private void startSystemDiscovery() {
        if (bluetoothAdapter == null) {
            bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
        }
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled()) {
            Log.w(TAG, LOG_PREFIX + "Discovery skipped: bluetooth unavailable");
            return;
        }
        try {
            if (bluetoothAdapter.isDiscovering()) {
                bluetoothAdapter.cancelDiscovery();
            }
            boolean started = bluetoothAdapter.startDiscovery();
            Log.v(TAG, LOG_PREFIX + "Discovery start result=" + started);
        } catch (SecurityException e) {
            Log.e(TAG, LOG_PREFIX + "Discovery denied: " + e.getMessage(), e);
        }
    }

    /** Adds a device reported by the system discovery service to the scanned list. */
    private void addDiscoveryDevice(BluetoothDevice dev, int rssi) {
        String mac = dev.getAddress();
        if (mac == null || mac.isEmpty()) {
            return;
        }
        String macKey = mac.toUpperCase(Locale.US);
        String name = dev.getName();
        if (discoveryLoggedMacs.add(macKey)) {
            Log.v(TAG, LOG_PREFIX + "DISC mac=" + mac
                    + " name=" + name
                    + " type=" + dev.getType()
                    + " rssi=" + rssi);
        }
        synchronized (scanLock) {
            if (name != null && !name.trim().isEmpty()) {
                nameByMac.put(macKey, name.trim());
            }
            rssiByMac.put(macKey, rssi);
            if (!getCm().isKnownBleMac(mac)) {
                addDeviceIfAbsent(scannedDevices, rxBleClient.getBleDevice(mac));
            }
            scheduleListRebuild();
        }
    }

    private void startScanPass(boolean legacy, String phaseLabel, boolean cancelDiscoveryFirst) {
        if (cancelDiscoveryFirst) {
            // Hand the radio back from inquiry before this cycle's LE scan re-registers.
            try {
                if (bluetoothAdapter != null && bluetoothAdapter.isDiscovering()) {
                    bluetoothAdapter.cancelDiscovery();
                }
            } catch (SecurityException ignored) {
                // Nothing to cancel if the platform refuses; the pass still runs.
            }
        }
        ScanSettings scanSettings =
                new ScanSettings.Builder()
                        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                        // RxAndroidBle defaults to legacy=true and only forwards this flag to
                        // the platform on API 26+; older releases silently stay on legacy.
                        .setLegacy(legacy)
                        .build();
        synchronized (scanLock) {
            if (scanSubscription != null && !scanSubscription.isDisposed()) {
                scanSubscription.dispose();
            }
            scanPhase = phaseLabel;
            Log.v(TAG, LOG_PREFIX + "Pass start phase=" + phaseLabel
                    + " legacy=" + legacy
                    + " advs so far=" + advSeenCount
                    + " devices so far=" + scannedDevices.size());
            scanSubscription =
                    rxBleClient
                            .scanBleDevices(scanSettings)
                            .subscribe(
                                    this::handleScanResult,
                                    throwable -> {
                                        Log.e(TAG, LOG_PREFIX + "Scan error: " + throwable.getMessage(), throwable);
                                        showToastRes(R.string.bt_toast_scan_finished);
                                        stopScan();
                                        rebuildDeviceList();
                                    },
                                    () -> Log.v(TAG, LOG_PREFIX + "Pass end phase=" + phaseLabel));
        }
    }

    private void handleScanResult(ScanResult scanResult) {
        RxBleDevice device = scanResult.getBleDevice();
        ScanRecord rec = scanResult.getScanRecord();
        // BluetoothDevice#getName() comes back null on some ROMs (MIUI), so try the name parsed
        // out of the advertisement / scan response before falling back to "unknown".
        String rawName = device.getName();
        if (rawName == null && rec != null) {
            rawName = rec.getDeviceName();
        }
        String deviceName = sanitizeDeviceName(rawName);
        String deviceAddress = device.getMacAddress();
        // Every advertisement is collected here; shouldList() decides what reaches the list.
        // The name / UUID checks below only drive the MATCH vs NO-MATCH log lines.
        boolean nameMatch = OpenterfaceBleDeviceNames.matchesAdvertisedName(deviceName);
        boolean serviceUuidMatch = rec != null
                && OpenterfaceBleDeviceNames.matchesServiceUuids(rec.getServiceUuids());
        // Legacy 0xFFF0 is a weak signal on its own (WCH SimpleProfile default), so keep the raw
        // facts around: shouldList decides with them once the list is rebuilt.
        OpenterfaceBleDeviceNames.AdvertFacts facts =
                OpenterfaceBleDeviceNames.inspect(rec == null ? null : rec.getBytes());
        boolean knownMac = getCm().isKnownBleMac(deviceAddress);
        advSeenCount++;
        String macKey = deviceAddress.toUpperCase(Locale.US);
        if (nameMatch || serviceUuidMatch || facts.targetUuid) {
            // Log every hit: this is the line that proves the target device was actually seen.
            Log.v(TAG, LOG_PREFIX + "MATCH phase=" + scanPhase + " mac=" + deviceAddress
                    + " name=" + rawName
                    + " rssi=" + scanResult.getRssi()
                    + " mfr=" + (facts.manufacturerHex == null ? "none" : facts.manufacturerHex)
                    + " uuids=" + (rec == null ? "null" : rec.getServiceUuids())
                    + " bytes=" + (rec == null ? "null" : java.util.Arrays.toString(rec.getBytes())));
        } else if (!knownMac && filteredMacs.add(macKey)) {
            Log.v(TAG, LOG_PREFIX + "NO-MATCH phase=" + scanPhase + " mac=" + deviceAddress
                    + " name=" + rawName
                    + " rssi=" + scanResult.getRssi()
                    + " mfr=" + (facts.manufacturerHex == null ? "none" : facts.manufacturerHex)
                    + " uuids=" + (rec == null ? "null" : rec.getServiceUuids())
                    + " bytes=" + (rec == null ? "null" : java.util.Arrays.toString(rec.getBytes())));
        }
        int rssi = scanResult.getRssi();
        synchronized (scanLock) {
            // A nameless advertisement must not wipe the name that discovery or an earlier
            // advertisement already resolved for this MAC.
            if (rawName != null && !rawName.trim().isEmpty()) {
                nameByMac.put(macKey, deviceName);
            }
            rssiByMac.put(macKey, rssi);
            advertByMac.put(macKey, facts);
            if (!knownMac) {
                // Paired devices already have their own section.
                addDeviceIfAbsent(scannedDevices, device);
            }
            scheduleListRebuild();
        }
    }

    private void stopScan() {
        scanPhase = "idle";
        try {
            if (bluetoothAdapter != null && bluetoothAdapter.isDiscovering()) {
                bluetoothAdapter.cancelDiscovery();
            }
        } catch (SecurityException e) {
            Log.w(TAG, LOG_PREFIX + "cancelDiscovery denied: " + e.getMessage());
        }
        synchronized (sessionRunnables) {
            for (Runnable phase : sessionRunnables) {
                mainHandler.removeCallbacks(phase);
            }
            sessionRunnables.clear();
        }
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

    private static void addDeviceIfAbsent(List<RxBleDevice> target, RxBleDevice device) {
        String mac = device.getMacAddress();
        for (RxBleDevice existing : target) {
            if (existing.getMacAddress().equalsIgnoreCase(mac)) {
                return;
            }
        }
        target.add(device);
    }

    private int rssiOf(RxBleDevice device) {
        return rssiByMac.getOrDefault(device.getMacAddress().toUpperCase(Locale.US), 0);
    }

    /** Row label for a scanned device: advertisement name first, since getName() is null on MIUI. */
    private String resolveName(RxBleDevice device) {
        String resolved = nameByMac.get(device.getMacAddress().toUpperCase(Locale.US));
        return resolved != null ? resolved : sanitizeDeviceName(device.getName());
    }

    /**
     * Label for the scanned list. Among the advertisers that pass {@link #shouldList}, nameless
     * ones are common, so fall back to the MAC address instead of showing a wall of "unknown
     * device" rows that cannot be told apart.
     */
    private String displayName(RxBleDevice device) {
        String name = resolveName(device);
        if (name == null || name.trim().isEmpty() || name.equals(str(R.string.bt_device_name_unknown))) {
            return device.getMacAddress();
        }
        return name;
    }

    /**
     * Tells the user when a finished scan saw advertisements but none matched the Openterface
     * name/UUID/MAC rules, instead of leaving a silently empty list behind.
     */
    private void warnIfNoMatch() {
        // scannedDevices keeps every advertiser seen, so the empty-state check must use the rows
        // that survived shouldList(), not that list's size (it is never empty on a busy air).
        if (listedScannedCount > 0 || advSeenCount == 0) {
            return;
        }
        if (!getCm().getPairedDevicesByRecency().isEmpty()) {
            return;
        }
        Log.w(TAG, LOG_PREFIX + "Scan matched 0 of " + advSeenCount + " advertisements");
        showToastRes(R.string.bt_toast_no_match, advSeenCount);
    }

    /**
     * Keeps the scanned list readable: an entry is listed only when it is recognisably an
     * Openterface peripheral. Unrelated nearby devices (headphones, TVs, phones) are dropped —
     * the system discovery phase reports dozens of them and they bury the real targets.
     *
     * <p>The rules run from strongest to weakest signal:
     *
     * <ol>
     *   <li>a MAC this app already paired with;
     *   <li>an advertised name matching a product pattern ({@code openterface|kvm|keymod|keycmd});
     *   <li>0xFFF0 advertised the way our firmware does — in an <em>incomplete</em> 16-bit list and
     *       without manufacturer data;
     *   <li>otherwise a 0xFFF0 hit is only trusted when the device is within
     *       {@link #NEARBY_RSSI_DBM}.
     * </ol>
     *
     * <p>Step 3/4 exist because 0xFFF0 is the WCH SimpleProfile default and is <b>not</b> unique:
     * a KVM box named {@code MC1FFB14} (company id 0x0003 manufacturer data, complete UUID list,
     * -91 dBm) was listed as a target by the old UUID-only rule.
     *
     * <p>Flip {@link #SHOW_ALL_DEVICES} to true to list everything again, which is what is needed
     * when a device refuses to appear and its raw advertisement has to be inspected.
     */
    private boolean shouldList(RxBleDevice device) {
        if (SHOW_ALL_DEVICES) {
            return true;
        }
        String mac = device.getMacAddress();
        if (mac == null) {
            return false;
        }
        if (getCm().isKnownBleMac(mac)) {
            return true;
        }
        String macKey = mac.toUpperCase(Locale.US);
        // A product name is the strongest hint there is: the firmware ships it, or the user typed it.
        if (OpenterfaceBleDeviceNames.matchesAdvertisedName(nameByMac.get(macKey))) {
            return true;
        }
        OpenterfaceBleDeviceNames.AdvertFacts facts = advertByMac.get(macKey);
        if (facts == null || !facts.targetUuid) {
            return false;
        }
        if (facts.uuidListIncomplete || !facts.manufacturerData) {
            return true;
        }
        return rssiByMac.getOrDefault(macKey, Integer.MIN_VALUE) >= NEARBY_RSSI_DBM;
    }

    private void rebuildDeviceList() {
        Context ctx = appContext;
        if (ctx == null) {
            // Nothing to draw into once the view is gone; the list is rebuilt on re-attach.
            if (!isAdded() || getContext() == null) {
                return;
            }
            ctx = requireContext();
        }
        rows.clear();
        rows.add(ListRow.headerPaired(ctx));
        List<PairedBleDevice> paired = getCm().getPairedDevicesByRecency();
        for (PairedBleDevice p : paired) {
            int rssi = rssiByMac.getOrDefault(p.mac.toUpperCase(Locale.US), 0);
            rows.add(ListRow.paired(p, rssi));
        }
        rows.add(ListRow.headerScanned(ctx));
        // Strongest signal first: the device in front of the user ends up at the top. The copy is
        // taken under scanLock because scan callbacks append to scannedDevices from a binder thread.
        ArrayList<RxBleDevice> ordered;
        synchronized (scanLock) {
            ordered = new ArrayList<>(scannedDevices);
        }
        ordered.sort((a, b) -> Integer.compare(rssiOf(b), rssiOf(a)));
        listedScannedCount = 0;
        for (RxBleDevice d : ordered) {
            if (!shouldList(d)) {
                continue;
            }
            listedScannedCount++;
            rows.add(ListRow.scanned(d, rssiOf(d)));
        }
        if (devicesAdapter != null) {
            mainHandler.post(() -> devicesAdapter.notifyDataSetChanged());
        }
    }

    /** Advertisement callbacks arrive in bursts; one rebuild per 250 ms is enough to keep up. */
    private void scheduleListRebuild() {
        if (listRebuildPending) {
            return;
        }
        listRebuildPending = true;
        mainHandler.postDelayed(
                () -> {
                    listRebuildPending = false;
                    rebuildDeviceList();
                },
                250);
    }

    private String rssiToEstimatedDistance(int rssi) {
        if (rssi == 0) {
            return "?";
        }
        double txPower = -59.0;
        double n = 2.0;
        double distance = Math.pow(10.0, (txPower - rssi) / (10.0 * n));
        if (distance < 1.0) {
            return str(R.string.bt_distance_cm, (int) (distance * 100));
        } else if (distance < 10.0) {
            return str(R.string.bt_distance_m_one, distance);
        } else {
            return str(R.string.bt_distance_m_many, distance);
        }
    }

    /** Resolves the string against the cached application context (safe off the main thread). */
    private void showToastRes(int resId, Object... formatArgs) {
        Context ctx = appContext;
        if (ctx == null) {
            ctx = isAdded() ? getContext() : null;
        }
        if (ctx != null) {
            showToast(ctx.getString(resId, formatArgs));
        }
    }

    private void showToast(String message) {
        Context ctx = appContext;
        if (ctx == null) {
            ctx = isAdded() ? getContext() : null;
        }
        if (ctx != null) {
            Context target = ctx;
            mainHandler.post(() -> UiToastLimiter.show(target, message));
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
        // Unregistering needs the exact context that registered; requireContext() can already be
        // gone by now (that mismatch is what used to throw here).
        Context recvCtx = receiversContext;
        if (recvCtx != null) {
            if (btReceiverRegistered) {
                try {
                    recvCtx.unregisterReceiver(btStateReceiver);
                } catch (IllegalArgumentException ignored) {
                    // Already gone with the activity.
                }
                btReceiverRegistered = false;
            }
            if (discoveryReceiverRegistered) {
                try {
                    recvCtx.unregisterReceiver(discoveryReceiver);
                } catch (IllegalArgumentException ignored) {
                    // Already gone with the activity.
                }
                discoveryReceiverRegistered = false;
            }
        }
        receiversContext = null;
        if (bluetoothService != null) {
            bluetoothService.removeConnectionStateListener(bleStateListener);
        }
        if (isServiceBound && bindContext != null) {
            try {
                bindContext.unbindService(serviceConnection);
            } catch (IllegalArgumentException ignored) {
                // Already unbound.
            }
            isServiceBound = false;
        }
        bindContext = null;
        Log.v(TAG, LOG_PREFIX + "Dialog destroyed, connection maintained by BluetoothService");
    }
}
