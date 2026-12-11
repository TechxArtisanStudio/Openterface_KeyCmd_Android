package com.openterface.keymod;

import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.openterface.keymod.hid.Ch9329InboundParser;
import com.polidea.rxandroidble2.RxBleDevice;

/**
 * Rename Device sheet, mirroring the iOS companion screen.
 *
 * <p>Contents, top to bottom:
 * <ol>
 *   <li>Current device name</li>
 *   <li>New name field with the 1-20 UTF-8 byte rule and a live byte counter</li>
 *   <li>Reboot hint, full-width Save button and "Reset to Factory Name"</li>
 * </ol>
 *
 * <p>Set name uses CH9329 command 0x23 (response 0xA3/0xE3); factory reset uses command
 * 0x31 with a 0x00 payload (response 0xB1/0xF1). The firmware replies before rebooting,
 * so a successful save is confirmed here and then the link drops.
 *
 * <p>Both USB serial and BLE transports are supported: the same frame is routed by
 * {@link UsbModeManager}, and responses arrive through {@link ConnectionManager} or
 * {@link BluetoothService}.
 */
public class RenameDeviceDialogFragment extends DialogFragment
        implements Ch9329InboundParser.BleNameResponseListener {

    private static final String TAG = "RenameDeviceDialog";

    /** Flash write, advertising refresh and notification fit comfortably in 5 s. */
    private static final long WRITE_TIMEOUT_MS = 5000L;
    /** Let the user read the confirmation toast before the sheet closes. */
    private static final long DISMISS_DELAY_MS = 1200L;

    private static final int REQ_NONE = 0;
    private static final int REQ_SET_NAME = 1;
    private static final int REQ_RESET_NAME = 2;

    private TextView currentNameText;
    private TextInputEditText nameEdit;
    private TextView charCountText;
    private TextView errorText;
    private TextView progressText;
    private ProgressBar progressBar;
    private MaterialButton saveButton;
    private MaterialButton resetButton;
    private TextView cancelButton;

    private BluetoothService bluetoothService;
    private ConnectionManager connectionManager;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timeoutRunnable = this::onResponseTimeout;

    private int pendingRequest = REQ_NONE;
    private boolean waitingForResponse;
    private String pendingName;

    private final TextWatcher nameWatcher = new TextWatcher() {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override
        public void afterTextChanged(Editable s) {
            hideError();
            updateCharCount();
        }
    };

    public static RenameDeviceDialogFragment newInstance() {
        return new RenameDeviceDialogFragment();
    }

    public void setBluetoothService(BluetoothService service) {
        this.bluetoothService = service;
    }

    public void setConnectionManager(ConnectionManager manager) {
        this.connectionManager = manager;
    }

    // ---------- Lifecycle ----------

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(DialogFragment.STYLE_NORMAL, 0);
        setCancelable(true);
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() != null && getDialog().getWindow() != null) {
            getDialog().setCanceledOnTouchOutside(true);
            boolean isLandscape = getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_LANDSCAPE;
            int widthFactor = isLandscape ? 92 : 90;
            int width = (getResources().getDisplayMetrics().widthPixels * widthFactor) / 100;
            int height = isLandscape
                    ? (getResources().getDisplayMetrics().heightPixels * 88) / 100
                    : ViewGroup.LayoutParams.WRAP_CONTENT;
            getDialog().getWindow().setLayout(width, height);
            getDialog().getWindow().setBackgroundDrawable(
                    new ColorDrawable(android.graphics.Color.TRANSPARENT));
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.dialog_rename_device, container, false);
        initViews(view);
        setupListeners();
        updateCharCount();
        registerResponseListener();
        return view;
    }

    private void initViews(View view) {
        currentNameText = view.findViewById(R.id.rename_current_name);
        nameEdit = view.findViewById(R.id.rename_name_edit);
        charCountText = view.findViewById(R.id.rename_char_count);
        errorText = view.findViewById(R.id.rename_error_text);
        progressText = view.findViewById(R.id.rename_progress_text);
        progressBar = view.findViewById(R.id.rename_progress_bar);
        saveButton = view.findViewById(R.id.rename_save_button);
        resetButton = view.findViewById(R.id.rename_reset_button);
        cancelButton = view.findViewById(R.id.rename_cancel_button);

        // Only a live BLE link knows which unit this sheet is renaming. A USB session carries no
        // device identity here, and last_ble_device_name may belong to a different unit, so show
        // "Unknown" instead of a misleading name.
        String currentName = null;
        RxBleDevice bleDevice = connectionManager != null ? connectionManager.getBleDevice() : null;
        if (bleDevice != null) {
            currentName = bleDevice.getName();
            if (currentName == null || currentName.isEmpty()) {
                currentName = connectionManager.getLastBleDeviceName();
            }
        }
        currentNameText.setText(currentName != null && !currentName.isEmpty()
                ? currentName
                : getString(R.string.bt_rename_current_unknown));
    }

    private void setupListeners() {
        cancelButton.setOnClickListener(v -> dismiss());
        saveButton.setOnClickListener(v -> onSaveClicked());
        resetButton.setOnClickListener(v -> showResetConfirmation());
        nameEdit.addTextChangedListener(nameWatcher);
    }

    private void registerResponseListener() {
        if (bluetoothService != null) {
            bluetoothService.addBleNameResponseListener(this);
        }
        if (connectionManager != null) {
            connectionManager.addBleNameResponseListener(this);
        }
    }

    private void unregisterResponseListener() {
        if (bluetoothService != null) {
            bluetoothService.removeBleNameResponseListener(this);
        }
        if (connectionManager != null) {
            connectionManager.removeBleNameResponseListener(this);
        }
    }

    // ---------- Requests ----------

    private void onSaveClicked() {
        String name = getEffectiveName();
        BleNameManager.NameError error = BleNameManager.validateName(name);
        if (error != BleNameManager.NameError.OK) {
            showError(errorMessageFor(error));
            return;
        }
        if (!isTransportReady()) {
            showError(getString(R.string.bt_rename_error_not_connected));
            return;
        }

        showProgress(getString(R.string.bt_rename_sending));
        pendingRequest = REQ_SET_NAME;
        pendingName = name;
        startTimeout();

        // Prepare for the expected disconnect after rename: suppress error notification
        // and do a fresh scan to discover the new device name
        if (bluetoothService != null && connectionManager != null) {
            RxBleDevice device = connectionManager.getBleDevice();
            if (device != null) {
                bluetoothService.prepareForRenameReconnect(device.getMacAddress());
            }
        }

        BleNameManager.setName(connectionManager.getUsbPort(), bluetoothService, name);
    }

    private void showResetConfirmation() {
        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle(R.string.bt_rename_reset_confirm_title)
                .setMessage(R.string.bt_rename_reset_confirm_message)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> resetToFactoryName())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void resetToFactoryName() {
        if (!isTransportReady()) {
            showError(getString(R.string.bt_rename_error_not_connected));
            return;
        }
        showProgress(getString(R.string.bt_rename_sending));
        pendingRequest = REQ_RESET_NAME;
        pendingName = null;
        startTimeout();

        // Prepare for the expected disconnect after reset: suppress error notification
        // and do a fresh scan to discover the device with factory name
        if (bluetoothService != null && connectionManager != null) {
            RxBleDevice device = connectionManager.getBleDevice();
            if (device != null) {
                bluetoothService.prepareForRenameReconnect(device.getMacAddress());
            }
        }

        BleNameManager.resetName(connectionManager.getUsbPort(), bluetoothService);
    }

    // ---------- Response Handling ----------

    @Override
    public void onBleNameResponse(byte[] frame) {
        if (isAdded() && getActivity() != null) {
            getActivity().runOnUiThread(() -> handleResponse(frame));
        }
    }

    private void handleResponse(byte[] frame) {
        if (pendingRequest == REQ_NONE || frame == null || frame.length < 7) {
            return;
        }
        int cmd = frame[3] & 0xFF;
        boolean isSetName = cmd == BleNameManager.CMD_BLE_NAME_RESPONSE
                || cmd == BleNameManager.CMD_BLE_NAME_ERROR;
        boolean isReset = cmd == BleNameManager.CMD_SYSTEM_RESET_RESPONSE
                || cmd == BleNameManager.CMD_SYSTEM_RESET_ERROR;
        if (isSetName && pendingRequest != REQ_SET_NAME) {
            return;
        }
        if (isReset && pendingRequest != REQ_RESET_NAME) {
            return;
        }
        if (!isSetName && !isReset) {
            return;
        }

        int status = isSetName
                ? BleNameManager.parseSetNameResponse(frame)
                : BleNameManager.parseResetNameResponse(frame);
        if (status < 0) {
            return; // Invalid frame; let the timeout report the failure.
        }

        boolean isError = cmd == BleNameManager.CMD_BLE_NAME_ERROR
                || cmd == BleNameManager.CMD_SYSTEM_RESET_ERROR;
        int completed = pendingRequest;
        String submittedName = pendingName;
        finishPendingRequest();
        pendingName = null;
        hideProgress();

        if (isError) {
            Log.w(TAG, "Rename failed: request=" + completed
                    + " status=0x" + String.format("%02X", status));
            String detail = BleNameManager.getErrorMessage(status);
            showError(completed == REQ_SET_NAME
                    ? getString(R.string.bt_rename_error, detail)
                    : getString(R.string.bt_rename_reset_error, detail));
            return;
        }

        if (completed == REQ_SET_NAME) {
            onNameSaved(submittedName);
        } else {
            onNameReset();
        }
    }

    private void onNameSaved(@Nullable String renamedTo) {
        lockControlsForDismiss();
        // Keep the stored name in sync so the sheet pre-fills the new value next time.
        if (connectionManager != null && renamedTo != null) {
            RxBleDevice device = connectionManager.getBleDevice();
            if (device != null) {
                connectionManager.renamePairedDevice(device.getMacAddress(), renamedTo);
            }
        }
        if (renamedTo != null) {
            currentNameText.setText(renamedTo);
        }
        UiToastLimiter.show(requireContext(), "ble_rename_success",
                getString(R.string.bt_rename_success, renamedTo), android.widget.Toast.LENGTH_SHORT, 2000);
        handler.postDelayed(this::dismissIfAdded, DISMISS_DELAY_MS);
    }

    private void onNameReset() {
        lockControlsForDismiss();
        currentNameText.setText(R.string.bt_rename_factory_name);
        UiToastLimiter.show(requireContext(), "ble_rename_reset",
                getString(R.string.bt_rename_reset_success),
                android.widget.Toast.LENGTH_SHORT, 2000);
        handler.postDelayed(this::dismissIfAdded, DISMISS_DELAY_MS);
    }

    private void dismissIfAdded() {
        if (isAdded()) {
            dismiss();
        }
    }

    /** The device is rebooting; freeze the sheet until the delayed dismiss lands. */
    private void lockControlsForDismiss() {
        if (saveButton != null) {
            saveButton.setEnabled(false);
        }
        if (resetButton != null) {
            resetButton.setEnabled(false);
        }
        if (nameEdit != null) {
            nameEdit.setEnabled(false);
        }
    }

    // ---------- Validation / State ----------

    private boolean isTransportReady() {
        if (connectionManager == null || !connectionManager.isConnected()) {
            return false;
        }
        if (connectionManager.getUsbPort() != null) {
            return true;
        }
        return bluetoothService != null && bluetoothService.isConnected();
    }

    private String getRawName() {
        Editable text = nameEdit != null ? nameEdit.getText() : null;
        return text != null ? text.toString() : "";
    }

    /**
     * What will actually be sent: the field contents without leading/trailing spaces, matching
     * the trim that {@link ConnectionManager#renamePairedDevice} applies to stored names.
     */
    private String getEffectiveName() {
        return getRawName().trim();
    }

    private void updateCharCount() {
        if (charCountText == null) {
            return;
        }
        int bytes = BleNameManager.utf8Length(getEffectiveName());
        charCountText.setText(getString(R.string.bt_rename_char_count, bytes));
        charCountText.setTextColor(ContextCompat.getColor(requireContext(),
                bytes > BleNameManager.MAX_NAME_LENGTH
                        ? R.color.pairing_destructive
                        : R.color.text_secondary));
        updateSaveButtonState();
    }

    private void updateSaveButtonState() {
        if (saveButton == null) {
            return;
        }
        saveButton.setEnabled(!waitingForResponse
                && BleNameManager.validateName(getEffectiveName()) == BleNameManager.NameError.OK);
    }

    private String errorMessageFor(BleNameManager.NameError error) {
        switch (error) {
            case EMPTY:
                return getString(R.string.bt_rename_error_empty);
            case TOO_LONG:
                return getString(R.string.bt_rename_error_too_long);
            case CONTROL_CHARACTER:
                return getString(R.string.bt_rename_error_control);
            case INVALID_ENCODING:
                return getString(R.string.bt_rename_error_encoding);
            default:
                return "";
        }
    }

    private void showProgress(String message) {
        waitingForResponse = true;
        progressText.setText(message);
        progressText.setVisibility(View.VISIBLE);
        progressBar.setVisibility(View.VISIBLE);
        hideError();
        saveButton.setEnabled(false);
        resetButton.setEnabled(false);
        nameEdit.setEnabled(false);
    }

    private void hideProgress() {
        waitingForResponse = false;
        progressBar.setVisibility(View.GONE);
        progressText.setVisibility(View.GONE);
        resetButton.setEnabled(true);
        nameEdit.setEnabled(true);
        updateSaveButtonState();
    }

    private void showError(String message) {
        waitingForResponse = false;
        progressBar.setVisibility(View.GONE);
        progressText.setVisibility(View.GONE);
        resetButton.setEnabled(true);
        nameEdit.setEnabled(true);
        errorText.setText(message);
        errorText.setVisibility(View.VISIBLE);
        updateSaveButtonState();
    }

    private void hideError() {
        if (errorText != null) {
            errorText.setVisibility(View.GONE);
        }
    }

    // ---------- Timeout ----------

    private void startTimeout() {
        handler.removeCallbacks(timeoutRunnable);
        handler.postDelayed(timeoutRunnable, WRITE_TIMEOUT_MS);
    }

    private void finishPendingRequest() {
        handler.removeCallbacks(timeoutRunnable);
        pendingRequest = REQ_NONE;
        waitingForResponse = false;
    }

    private void onResponseTimeout() {
        if (pendingRequest == REQ_NONE) {
            return;
        }
        Log.w(TAG, "No response for request " + pendingRequest
                + " within " + WRITE_TIMEOUT_MS + " ms");
        pendingRequest = REQ_NONE;
        pendingName = null;
        hideProgress();
        showError(getString(R.string.bt_rename_error_no_response));
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacksAndMessages(null);
        pendingRequest = REQ_NONE;
        waitingForResponse = false;
        pendingName = null;
        unregisterResponseListener();
        super.onDestroyView();
    }
}
