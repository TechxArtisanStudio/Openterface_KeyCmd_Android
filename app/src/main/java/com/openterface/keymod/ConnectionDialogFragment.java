package com.openterface.keymod;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.graphics.PorterDuff;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.cardview.widget.CardView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.textfield.TextInputEditText;
import com.openterface.keymod.hid.Ch9329InboundParser;
import com.polidea.rxandroidble2.RxBleClient;

import java.nio.charset.StandardCharsets;

/**
 * Dialog Fragment for managing device connections (USB and Bluetooth)
 */
public class ConnectionDialogFragment extends DialogFragment {
    
    private static final String TAG = "ConnectionDialog";
    private static final int REQUEST_BLUETOOTH_PERMISSIONS = 1001;

    private ConnectionManager connectionManager;
    private RxBleClient rxBleClient;
    private BluetoothService bluetoothService;
    private boolean isServiceBound = false;

    // UI Components
    private TextView connectionStatus;
    private CardView usbCard;
    private CardView bluetoothCard;
    private TextView usbStatus;
    private TextView bluetoothStatus;
    private ImageView usbStatusIcon;
    private ImageView bluetoothStatusIcon;
    private ImageView usbSignal;
    private ImageView bluetoothSignal;
    private CheckBox autoConnectCheckbox;
    private TextView lastConnectedInfo;
    private View deviceConfigSection;
    private View renameDeviceRow;
    private View ecmNetworkRow;
    private View pairingSecurityRow;

    // BLE Rename state
    private View renameDialogView;
    private TextInputEditText renameNameEdit;
    private TextView renameCharCount;
    private TextView renameErrorText;
    private boolean waitingForBleNameResponse = false;
    private String pendingBleName;
    private static final long BLE_RENAME_TIMEOUT_MS = 5000L;
    private final Handler renameHandler = new Handler(android.os.Looper.getMainLooper());
    private final Runnable renameTimeoutRunnable = this::onBleRenameTimeout;
    private final Ch9329InboundParser.BleNameResponseListener bleNameResponseListener =
            frame -> {
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> handleBleNameResponse(frame));
                }
            };
    private final ConnectionManager.ConnectionStateListener connectionStateListener =
            new ConnectionManager.ConnectionStateListener() {
                @Override
                public void onConnectionStateChanged(
                        ConnectionManager.ConnectionType type,
                        ConnectionManager.ConnectionState state) {
                    if (getActivity() != null) {
                        getActivity()
                                .runOnUiThread(
                                        () -> {
                                            updateUI();
                                            if (listener != null) {
                                                listener.onConnectionChanged(type, state);
                                            }
                                        });
                    }
                }

                @Override
                public void onConnectionError(String error) {
                    if (getActivity() != null) {
                        getActivity()
                                .runOnUiThread(
                                        () ->
                                                UiToastLimiter.show(
                                                        requireContext(),
                                                        "connection_error",
                                                        error,
                                                        android.widget.Toast.LENGTH_SHORT,
                                                        1800));
                    }
                }

                @Override
                public void onBluetoothRssiChanged(int rssi) {
                    if (getActivity() != null) {
                        getActivity().runOnUiThread(ConnectionDialogFragment.this::updateUI);
                    }
                }
            };

    public interface ConnectionDialogListener {
        void onConnectionChanged(ConnectionManager.ConnectionType type, ConnectionManager.ConnectionState state);
    }

    private ConnectionDialogListener listener;

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            BluetoothService.BluetoothBinder binder = (BluetoothService.BluetoothBinder) service;
            bluetoothService = binder.getService();
            isServiceBound = true;
            bluetoothService.setRxBleClient(rxBleClient);
            Log.v(TAG, "Bound to BluetoothService");
            updateBluetoothStatus();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            isServiceBound = false;
            bluetoothService = null;
            Log.v(TAG, "Unbound from BluetoothService");
        }
    };

    public static ConnectionDialogFragment newInstance() {
        return new ConnectionDialogFragment();
    }

    public void setConnectionManager(ConnectionManager manager) {
        this.connectionManager = manager;
    }

    public void setRxBleClient(RxBleClient client) {
        this.rxBleClient = client;
    }

    public void setConnectionDialogListener(ConnectionDialogListener listener) {
        this.listener = listener;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Use app theme so light/dark mode is applied automatically.
        setStyle(DialogFragment.STYLE_NORMAL, 0);
        setCancelable(true);
    }

    @Override
    public void onStart() {
        super.onStart();
        // Set dialog width and transparent window background so rounded corners render cleanly.
        if (getDialog() != null && getDialog().getWindow() != null) {
            getDialog().setCanceledOnTouchOutside(true);
            boolean isLandscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
            int widthFactor = isLandscape ? 92 : 90;
            int width = (getResources().getDisplayMetrics().widthPixels * widthFactor) / 100;
            int height = isLandscape ? (getResources().getDisplayMetrics().heightPixels * 88) / 100 : ViewGroup.LayoutParams.WRAP_CONTENT;
            getDialog().getWindow().setLayout(width, height);
            getDialog().getWindow().setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.dialog_connection, container, false);
        initViews(view);
        setupListeners();
        updateUI();
        
        // Bind to BluetoothService
        Intent intent = new Intent(requireContext(), BluetoothService.class);
        requireContext().bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE);
        
        return view;
    }

    private void initViews(View view) {
        connectionStatus = view.findViewById(R.id.connection_status);
        usbCard = view.findViewById(R.id.usb_card);
        bluetoothCard = view.findViewById(R.id.bluetooth_card);
        usbStatus = view.findViewById(R.id.usb_status);
        bluetoothStatus = view.findViewById(R.id.bluetooth_status);
        usbStatusIcon = view.findViewById(R.id.usb_status_icon);
        bluetoothStatusIcon = view.findViewById(R.id.bluetooth_status_icon);
        usbSignal = view.findViewById(R.id.usb_signal);
        bluetoothSignal = view.findViewById(R.id.bluetooth_signal);
        autoConnectCheckbox = view.findViewById(R.id.auto_connect_checkbox);
        lastConnectedInfo = view.findViewById(R.id.last_connected_info);
        deviceConfigSection = view.findViewById(R.id.device_config_section);
        renameDeviceRow = view.findViewById(R.id.rename_device_row);
        ecmNetworkRow = view.findViewById(R.id.ecm_network_row);
        pairingSecurityRow = view.findViewById(R.id.pairing_security_row);

        // Set initial auto-connect state
        if (connectionManager != null) {
            autoConnectCheckbox.setChecked(connectionManager.isAutoConnectEnabled());
        }
    }

    private void setupListeners() {
        usbCard.setOnClickListener(v -> {
            Log.v(TAG, "USB card clicked");
            handleUsbConnection();
        });

        bluetoothCard.setOnClickListener(v -> {
            Log.v(TAG, "Bluetooth card clicked");
            handleBluetoothConnection();
        });

        autoConnectCheckbox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (connectionManager != null) {
                connectionManager.setAutoConnectEnabled(isChecked);
            }
        });

        // Device config rows (visible when BLE connected). Guard against layout variants
        // (e.g. layout-land) that may not declare the section.
        if (renameDeviceRow != null) {
            renameDeviceRow.setOnClickListener(v -> showRenameDeviceDialog());
        }
        if (ecmNetworkRow != null) {
            ecmNetworkRow.setOnClickListener(v -> showEcmNetworkDialog());
        }
        // Pairing & Security uses CH9329 0x22, which the firmware answers over USB and over
        // an encrypted BLE link.
        if (pairingSecurityRow != null) {
            pairingSecurityRow.setOnClickListener(v -> showPairingSecurityDialog());
        }

        // Observe connection state without replacing activity listeners.
        if (connectionManager != null) {
            connectionManager.addConnectionStateListener(connectionStateListener);
        }
    }

    private void handleUsbConnection() {
        if (connectionManager == null) return;

        ConnectionManager.ConnectionType currentType = connectionManager.getCurrentConnectionType();
        
        if (currentType == ConnectionManager.ConnectionType.USB && 
            connectionManager.getCurrentConnectionState() == ConnectionManager.ConnectionState.CONNECTED) {
            // Disconnect USB
            connectionManager.disconnect();
            UiToastLimiter.show(requireContext(), "usb_disconnected",
                    getString(R.string.connection_toast_usb_disconnected), android.widget.Toast.LENGTH_SHORT, 1800);
        } else {
            // Disconnect Bluetooth if connected
            if (currentType == ConnectionManager.ConnectionType.BLUETOOTH && isServiceBound && bluetoothService != null) {
                bluetoothService.disconnect();
            }
            
            // Connect USB
            boolean success = connectionManager.connectUsb();
            if (success) {
                UiToastLimiter.show(requireContext(), "usb_connected",
                        getString(R.string.connection_toast_usb_connected), android.widget.Toast.LENGTH_SHORT, 1800);
            }
        }
        
        updateUI();
    }

    private void handleBluetoothConnection() {
        if (connectionManager == null) return;

        Log.v(TAG, "handleBluetoothConnection called");
        ConnectionManager.ConnectionType currentType = connectionManager.getCurrentConnectionType();

        // Always open Bluetooth Settings from this card (disconnect only from that screen).
        if (currentType == ConnectionManager.ConnectionType.USB) {
            Log.v(TAG, "Disconnecting USB first before Bluetooth settings");
            connectionManager.disconnect();
        }

        if (checkBluetoothPermissions()) {
            Log.v(TAG, "Permissions granted, showing Bluetooth dialog");
            showBluetoothDeviceDialog();
        } else {
            Log.v(TAG, "Requesting Bluetooth permissions");
            requestBluetoothPermissions();
        }

        updateUI();
    }

    private void showBluetoothDeviceDialog() {
        Log.v(TAG, "showBluetoothDeviceDialog called");
        if (getParentFragmentManager().findFragmentByTag("BluetoothDialog") != null) {
            Log.v(TAG, "Bluetooth dialog already shown; skipping duplicate show");
            return;
        }
        // Show the existing BluetoothDialogFragment
        BluetoothDialogFragment dialog = new BluetoothDialogFragment();
        dialog.setRxBleClient(rxBleClient);
        if (connectionManager != null) {
            dialog.setConnectionManager(connectionManager);
        }
        dialog.setConnectionListener(isConnected -> {
            Log.v(TAG, "Bluetooth connection state changed: " + isConnected);
            if (isConnected) {
                // Wait a bit for the service to update
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                    if (isServiceBound && bluetoothService != null && connectionManager != null) {
                        com.polidea.rxandroidble2.RxBleDevice connectedDevice = bluetoothService.getConnectedDevice();
                        if (connectedDevice != null) {
                            Log.v(TAG, "Updating ConnectionManager with BLE device: " + connectedDevice.getMacAddress());
                            connectionManager.connectBluetooth(connectedDevice);
                        } else {
                            Log.w(TAG, "Connected device is null");
                        }
                    } else {
                        Log.w(TAG, "Service not bound or ConnectionManager is null - isServiceBound: " + isServiceBound + ", bluetoothService: " + (bluetoothService != null) + ", connectionManager: " + (connectionManager != null));
                    }
                    updateUI();
                }, 500);
            } else {
                if (connectionManager != null && 
                    connectionManager.getCurrentConnectionType() == ConnectionManager.ConnectionType.BLUETOOTH) {
                    connectionManager.disconnect();
                }
                updateUI();
            }
        });
        
        try {
            Log.v(TAG, "Showing BluetoothDialogFragment");
            dialog.show(getParentFragmentManager(), "BluetoothDialog");
        } catch (Exception e) {
            Log.e(TAG, "Error showing BluetoothDialogFragment: " + e.getMessage(), e);
            UiToastLimiter.show(requireContext(), "bt_dialog_open_error",
                    getString(R.string.connection_toast_bt_dialog_error, e.getMessage()), android.widget.Toast.LENGTH_LONG, 2500);
        }
    }

    private boolean checkBluetoothPermissions() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            // Android 12 and above
            return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                   ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED;
        } else {
            // Android 11 and below - need location permission for BLE scanning
            return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        }
    }

    private void requestBluetoothPermissions() {
        Log.v(TAG, "Requesting permissions from Fragment");
        UiToastLimiter.show(requireContext(), "bt_permission_request",
                getString(R.string.connection_toast_requesting_bt_permissions), android.widget.Toast.LENGTH_SHORT, 2000);
        
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            // Android 12 and above
            requestPermissions(
                    new String[]{Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN},
                    REQUEST_BLUETOOTH_PERMISSIONS);
        } else {
            // Android 11 and below
            requestPermissions(
                    new String[]{Manifest.permission.ACCESS_FINE_LOCATION},
                    REQUEST_BLUETOOTH_PERMISSIONS);
        }
    }

    private void updateUI() {
        if (connectionManager == null) return;

        ConnectionManager.ConnectionType type = connectionManager.getCurrentConnectionType();
        ConnectionManager.ConnectionState state = connectionManager.getCurrentConnectionState();

        // Update main status text
        String statusText = "";
        switch (state) {
            case CONNECTED:
                statusText = getString(
                        R.string.connection_status_connected_line,
                        getString(R.string.status_connected),
                        type == ConnectionManager.ConnectionType.USB
                                ? getString(R.string.connection_medium_usb)
                                : getString(R.string.connection_medium_bluetooth));
                break;
            case CONNECTING:
                statusText = getString(R.string.status_connecting);
                break;
            case DISCONNECTED:
                statusText = getString(R.string.status_disconnected);
                break;
        }
        connectionStatus.setText(statusText);

        // Update USB status
        updateUsbStatus();

        // Update Bluetooth status
        updateBluetoothStatus();

        // Update device config section visibility (show only when BLE connected)
        updateDeviceConfigSection();

        // Update last connected info
        updateLastConnectedInfo();
    }

    private void updateDeviceConfigSection() {
        if (connectionManager == null || deviceConfigSection == null) return;

        boolean isBleConnected =
                connectionManager.getCurrentConnectionType() == ConnectionManager.ConnectionType.BLUETOOTH
                        && connectionManager.getCurrentConnectionState()
                        == ConnectionManager.ConnectionState.CONNECTED;
        boolean isUsbConnected =
                connectionManager.getCurrentConnectionType() == ConnectionManager.ConnectionType.USB
                        && connectionManager.getCurrentConnectionState()
                        == ConnectionManager.ConnectionState.CONNECTED;

        // Show section when either BLE or USB is connected
        deviceConfigSection.setVisibility((isBleConnected || isUsbConnected) ? View.VISIBLE : View.GONE);

        // Rename Device is BLE-only (uses BLE name command)
        renameDeviceRow.setVisibility(isBleConnected ? View.VISIBLE : View.GONE);

        // ECM Network works on both transports: commands 0x26/0x27 are handled by the
        // firmware regardless of whether the bytes arrive over USB serial or BLE.
        ecmNetworkRow.setVisibility((isBleConnected || isUsbConnected) ? View.VISIBLE : View.GONE);

        // Pairing & Security follows the same rule as ECM: 0x22 is handled on both
        // transports (BLE requires an encrypted link, which a paired phone has).
        if (pairingSecurityRow != null) {
            pairingSecurityRow.setVisibility((isBleConnected || isUsbConnected)
                    ? View.VISIBLE : View.GONE);
        }
    }

    private void updateUsbStatus() {
        if (connectionManager == null) return;

        boolean isUsbConnected = connectionManager.getCurrentConnectionType() == ConnectionManager.ConnectionType.USB &&
                                connectionManager.getCurrentConnectionState() == ConnectionManager.ConnectionState.CONNECTED;

        int connected = ContextCompat.getColor(requireContext(), R.color.connected);
        int idle = ContextCompat.getColor(requireContext(), R.color.text_secondary);

        if (isUsbConnected) {
            usbStatus.setText(R.string.connected);
            usbStatusIcon.setImageResource(R.drawable.ic_usb_24);
            usbStatusIcon.setColorFilter(connected, PorterDuff.Mode.SRC_IN);
            if (usbSignal != null) {
                usbSignal.setVisibility(View.VISIBLE);
                usbSignal.setColorFilter(connected, PorterDuff.Mode.SRC_IN);
            }
        } else {
            usbStatus.setText(R.string.not_connected);
            usbStatusIcon.setImageResource(R.drawable.ic_usb_off_24);
            usbStatusIcon.setColorFilter(idle, PorterDuff.Mode.SRC_IN);
            if (usbSignal != null) usbSignal.setVisibility(View.GONE);
        }
    }

    private void updateBluetoothStatus() {
        if (connectionManager == null) return;

        BluetoothManager btMgr = (BluetoothManager) requireContext().getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = btMgr != null ? btMgr.getAdapter() : null;
        boolean btOff = adapter == null || !adapter.isEnabled();

        boolean isBluetoothConnected =
                connectionManager.getCurrentConnectionType() == ConnectionManager.ConnectionType.BLUETOOTH
                        && connectionManager.getCurrentConnectionState()
                                == ConnectionManager.ConnectionState.CONNECTED;
        boolean isBluetoothConnecting =
                connectionManager.getCurrentConnectionType() == ConnectionManager.ConnectionType.BLUETOOTH
                        && connectionManager.getCurrentConnectionState()
                                == ConnectionManager.ConnectionState.CONNECTING;

        int connected = ThemeManager.getColorPrimary(requireContext());
        int idle = ContextCompat.getColor(requireContext(), R.color.text_secondary);

        if (btOff) {
            bluetoothStatusIcon.clearAnimation();
            bluetoothStatus.setText(R.string.not_connected);
            bluetoothStatusIcon.setImageResource(R.drawable.ic_bluetooth_disabled_24);
            bluetoothStatusIcon.setColorFilter(idle, PorterDuff.Mode.SRC_IN);
            if (bluetoothSignal != null) bluetoothSignal.setVisibility(View.GONE);
        } else if (isBluetoothConnected) {
            bluetoothStatusIcon.clearAnimation();
            String deviceName = connectionManager.getLastBleDeviceName();
            if (deviceName != null && !deviceName.isEmpty()) {
                bluetoothStatus.setText(
                        getString(
                                R.string.bluetooth_status_connected_with_hint,
                                deviceName,
                                getString(R.string.bluetooth_card_tap_hint)));
            } else {
                bluetoothStatus.setText(getString(R.string.connected));
            }
            bluetoothStatusIcon.setImageResource(R.drawable.ic_bluetooth_connected_24);
            bluetoothStatusIcon.setColorFilter(connected, PorterDuff.Mode.SRC_IN);
            if (bluetoothSignal != null) {
                bluetoothSignal.setImageResource(connectionManager.getBleSignalDrawableRes());
                bluetoothSignal.setVisibility(View.VISIBLE);
                bluetoothSignal.setColorFilter(connected, PorterDuff.Mode.SRC_IN);
            }
        } else if (isBluetoothConnecting) {
            bluetoothStatus.setText(R.string.status_connecting);
            bluetoothStatusIcon.setImageResource(R.drawable.ic_bluetooth_connecting_24);
            bluetoothStatusIcon.setColorFilter(idle, PorterDuff.Mode.SRC_IN);
            if (bluetoothStatusIcon.getAnimation() == null) {
                android.view.animation.Animation spin =
                        android.view.animation.AnimationUtils.loadAnimation(
                                requireContext(), R.anim.connection_spinning);
                bluetoothStatusIcon.startAnimation(spin);
            }
            if (bluetoothSignal != null) bluetoothSignal.setVisibility(View.GONE);
        } else {
            bluetoothStatusIcon.clearAnimation();
            bluetoothStatus.setText(R.string.not_connected);
            bluetoothStatusIcon.setImageResource(R.drawable.ic_bluetooth_24);
            bluetoothStatusIcon.setColorFilter(idle, PorterDuff.Mode.SRC_IN);
            if (bluetoothSignal != null) bluetoothSignal.setVisibility(View.GONE);
        }
    }

    private void updateLastConnectedInfo() {
        if (connectionManager == null) return;

        String lastType = connectionManager.getLastConnectionType();
        
        if ("NONE".equals(lastType) || lastType.isEmpty()) {
            lastConnectedInfo.setText(R.string.last_connected_none);
            lastConnectedInfo.setVisibility(View.VISIBLE);
        } else if ("USB".equals(lastType)) {
            lastConnectedInfo.setText(R.string.last_connected_usb);
            lastConnectedInfo.setVisibility(View.VISIBLE);
        } else if ("BLUETOOTH".equals(lastType)) {
            String deviceName = connectionManager.getLastBleDeviceName();
            if (deviceName != null) {
                lastConnectedInfo.setText(getString(R.string.last_connected_bluetooth, deviceName));
                lastConnectedInfo.setVisibility(View.VISIBLE);
            }
        }
    }

    // ---------- Rename Device Dialog ----------

    private void showRenameDeviceDialog() {
        if (connectionManager == null || !isServiceBound || bluetoothService == null) {
            UiToastLimiter.show(requireContext(), "rename_not_connected",
                    getString(R.string.ecm_error_not_connected), android.widget.Toast.LENGTH_SHORT, 1800);
            return;
        }

        // Inflate the rename dialog layout
        renameDialogView = getLayoutInflater().inflate(R.layout.dialog_ble_name_input, null);
        renameNameEdit = renameDialogView.findViewById(R.id.ble_name_input);
        renameCharCount = renameDialogView.findViewById(R.id.ble_name_char_count);
        TextView renameHint = renameDialogView.findViewById(R.id.ble_name_hint);

        // Pre-fill with current device name
        String currentName = connectionManager.getLastBleDeviceName();
        if (currentName != null && !currentName.isEmpty()) {
            renameNameEdit.setText(currentName);
            renameNameEdit.setSelection(currentName.length());
        }

        // Update hint and char count
        renameHint.setText(R.string.bt_rename_hint);
        updateCharCount();

        // Add text watcher for char count
        renameNameEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                updateCharCount();
            }
        });

        androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle(R.string.bt_rename_title)
                .setView(renameDialogView)
                .setPositiveButton(R.string.bt_rename_save, null) // Set to null to handle later
                .setNegativeButton(android.R.string.cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            android.widget.Button saveButton = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE);
            saveButton.setOnClickListener(v -> {
                String newName = renameNameEdit.getText() != null
                        ? renameNameEdit.getText().toString().trim() : "";
                if (newName.isEmpty()) {
                    showErrorInRenameDialog(getString(R.string.bt_rename_error_empty));
                    return;
                }
                // Validate length in bytes (UTF-8)
                byte[] nameBytes = newName.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                if (nameBytes.length > BleNameManager.MAX_NAME_LENGTH) {
                    showErrorInRenameDialog(getString(R.string.bt_rename_error_too_long));
                    return;
                }
                // Send the rename command
                sendBleNameCommand(dialog, newName);
            });
        });

        dialog.show();
    }

    private void updateCharCount() {
        if (renameCharCount != null && renameNameEdit != null) {
            String text = renameNameEdit.getText() != null ? renameNameEdit.getText().toString() : "";
            int byteLength = text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            renameCharCount.setText(getString(R.string.bt_rename_char_count, byteLength));
        }
    }

    private void onBleRenameTimeout() {
        if (!waitingForBleNameResponse) {
            return;
        }
        waitingForBleNameResponse = false;
        pendingBleName = null;
        unregisterBleNameListener();
        if (renameDialog != null && renameDialog.isShowing()) {
            renameDialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setEnabled(true);
            renameDialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
        }
        showErrorInRenameDialog(getString(R.string.ecm_error_no_response));
    }

    private void unregisterBleNameListener() {
        if (bluetoothService != null) {
            bluetoothService.removeBleNameResponseListener(bleNameResponseListener);
        }
    }

    private void showErrorInRenameDialog(String error) {
        if (renameDialogView != null) {
            TextView errorText = renameDialogView.findViewById(R.id.ble_name_hint);
            if (errorText != null) {
                errorText.setText(error);
                errorText.setTextColor(0xFFD32F2F); // Red color for error
            }
        }
    }

    private void sendBleNameCommand(androidx.appcompat.app.AlertDialog dialog, String name) {
        if (connectionManager == null || bluetoothService == null) return;

        waitingForBleNameResponse = true;
        pendingBleName = name;

        // Register listener for response plus a timeout so the dialog cannot stay locked.
        bluetoothService.addBleNameResponseListener(bleNameResponseListener);
        renameHandler.removeCallbacks(renameTimeoutRunnable);
        renameHandler.postDelayed(renameTimeoutRunnable, BLE_RENAME_TIMEOUT_MS);

        // Send the command
        BleNameManager.setName(connectionManager.getUsbPort(), bluetoothService, name);

        // Show progress
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
        if (renameDialogView != null) {
            TextView hint = renameDialogView.findViewById(R.id.ble_name_hint);
            if (hint != null) {
                hint.setText(R.string.bt_rename_sending);
                hint.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
            }
        }

        // Store dialog reference for later dismissal
        this.renameDialog = dialog;
    }

    private androidx.appcompat.app.AlertDialog renameDialog;

    private void handleBleNameResponse(byte[] frame) {
        if (!waitingForBleNameResponse) return;
        waitingForBleNameResponse = false;
        renameHandler.removeCallbacks(renameTimeoutRunnable);

        // Unregister listener
        unregisterBleNameListener();

        int status = BleNameManager.parseSetNameResponse(frame);
        String renamedTo = pendingBleName;
        pendingBleName = null;

        if (status == BleNameManager.STATUS_SUCCESS) {
            // Keep the stored name in sync so the next dialog pre-fills the new value.
            if (connectionManager != null && renamedTo != null
                    && connectionManager.getBleDevice() != null) {
                connectionManager.renamePairedDevice(
                        connectionManager.getBleDevice().getMacAddress(), renamedTo);
            }
            // Success - dismiss dialog and show message
            if (renameDialog != null && renameDialog.isShowing()) {
                renameDialog.dismiss();
            }
            UiToastLimiter.show(requireContext(), "ble_rename_success",
                    getString(R.string.bt_rename_success), android.widget.Toast.LENGTH_SHORT, 2000);
            // The device will reboot and reconnect automatically
        } else {
            // Error
            String errorMsg = BleNameManager.getErrorMessage(status);
            if (renameDialogView != null) {
                showErrorInRenameDialog(getString(R.string.bt_rename_error, errorMsg));
            }
            if (renameDialog != null) {
                renameDialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                renameDialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
            }
        }
    }

    // ---------- Pairing & Security Dialog ----------

    private void showPairingSecurityDialog() {
        if (connectionManager == null || !connectionManager.isConnected()) {
            UiToastLimiter.show(requireContext(), "pairing_not_connected",
                    getString(R.string.pairing_error_not_connected),
                    android.widget.Toast.LENGTH_SHORT, 1800);
            return;
        }

        try {
            PairingSecurityDialogFragment dialog = PairingSecurityDialogFragment.newInstance();
            dialog.setBluetoothService(bluetoothService);
            dialog.setConnectionManager(connectionManager);
            dialog.show(getParentFragmentManager(), "PairingSecurityDialog");
        } catch (Exception e) {
            Log.e(TAG, "Error showing pairing security dialog: " + e.getMessage(), e);
            String detail = e.getMessage() != null
                    ? e.getMessage() : e.getClass().getSimpleName();
            UiToastLimiter.show(requireContext(), "pairing_dialog_error",
                    getString(R.string.pairing_dialog_open_error, detail),
                    android.widget.Toast.LENGTH_LONG, 2500);
        }
    }

    // ---------- ECM Network Dialog ----------

    private void showEcmNetworkDialog() {
        // ECM commands are transport-agnostic (0x26/0x27 over USB serial or BLE), so only a
        // live connection is required — a bound BluetoothService is not mandatory.
        if (connectionManager == null || !connectionManager.isConnected()) {
            UiToastLimiter.show(requireContext(), "ecm_not_connected",
                    getString(R.string.ecm_error_not_connected), android.widget.Toast.LENGTH_SHORT, 1800);
            return;
        }

        try {
            EcmIpConfigDialogFragment dialog = EcmIpConfigDialogFragment.newInstance();
            dialog.setBluetoothService(bluetoothService);
            dialog.setConnectionManager(connectionManager);
            dialog.show(getParentFragmentManager(), "EcmIpConfigDialog");
        } catch (Exception e) {
            Log.e(TAG, "Error showing ECM IP config dialog: " + e.getMessage(), e);
            UiToastLimiter.show(requireContext(), "ecm_dialog_error",
                    getString(R.string.ecm_error_save_failed, e.getMessage()),
                    android.widget.Toast.LENGTH_LONG, 2500);
        }
    }

    @Override
    public void onDestroyView() {
        if (connectionManager != null) {
            connectionManager.removeConnectionStateListener(connectionStateListener);
        }
        renameHandler.removeCallbacks(renameTimeoutRunnable);
        waitingForBleNameResponse = false;
        pendingBleName = null;
        unregisterBleNameListener();
        renameDialog = null;
        renameDialogView = null;
        super.onDestroyView();
        if (isServiceBound) {
            requireContext().unbindService(serviceConnection);
            isServiceBound = false;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        Log.v(TAG, "onRequestPermissionsResult called with requestCode: " + requestCode);
        if (requestCode == REQUEST_BLUETOOTH_PERMISSIONS) {
            Log.v(TAG, "Permission result - length: " + grantResults.length + ", result: " + (grantResults.length > 0 ? grantResults[0] : "none"));
            
            boolean allGranted = true;
            if (grantResults.length > 0) {
                for (int result : grantResults) {
                    if (result != PackageManager.PERMISSION_GRANTED) {
                        allGranted = false;
                        break;
                    }
                }
            } else {
                allGranted = false;
            }
            
            if (allGranted) {
                Log.v(TAG, "Bluetooth permissions GRANTED, showing device dialog");
                UiToastLimiter.show(requireContext(), "bt_permission_granted",
                        getString(R.string.connection_toast_bt_permission_granted), android.widget.Toast.LENGTH_SHORT, 2000);
                showBluetoothDeviceDialog();
            } else {
                Log.v(TAG, "Bluetooth permissions DENIED");
                UiToastLimiter.show(requireContext(),
                    "bt_permission_denied",
                    getString(R.string.connection_toast_bt_permission_denied),
                    android.widget.Toast.LENGTH_LONG,
                    2500);
            }
        }
    }
}
