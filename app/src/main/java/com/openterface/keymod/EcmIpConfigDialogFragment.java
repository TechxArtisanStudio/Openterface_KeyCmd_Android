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
import androidx.fragment.app.DialogFragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.openterface.keymod.hid.Ch9329InboundParser;

/**
 * Dialog fragment for configuring ECM (Ethernet Control Model) IP addresses.
 *
 * <p>Flow:
 * <ol>
 *   <li>Open dialog -> send GET command to read current config</li>
 *   <li>Populate 5 IP input fields with current values</li>
 *   <li>User edits -> real-time IP format validation -> Save button enable/disable</li>
 *   <li>Save -> show progress -> send SET command -> wait for response</li>
 *   <li>Success -> wait ~1.5s for USB re-enumeration -> re-read -> dismiss</li>
 *   <li>Reset -> confirmation dialog -> send reset command -> same flow</li>
 * </ol>
 */
public class EcmIpConfigDialogFragment extends DialogFragment
        implements Ch9329InboundParser.EcmIpResponseListener {

    private static final String TAG = "EcmIpConfigDialog";

    /** Delay after SET success before re-reading (firmware USB re-enumeration). */
    private static final long RE_ENUMERATION_DELAY_MS = 1500;
    /** Timeout waiting for GET response. */
    private static final long RESPONSE_TIMEOUT_MS = 3000;

    /** Pending request kinds, so a late response cannot overwrite a newer request. */
    private static final int REQ_NONE = 0;
    private static final int REQ_GET = 1;
    private static final int REQ_SET = 2;

    // UI references
    private TextInputEditText hostIpEdit;
    private TextInputEditText devIpEdit;
    private TextInputEditText subnetEdit;
    private TextInputEditText targetIpEdit;
    private TextInputEditText targetDevIpEdit;
    private MaterialButton saveButton;
    private MaterialButton resetButton;
    private ProgressBar progressBar;
    private TextView errorText;
    private TextView cancelButton;

    // State
    private BluetoothService bluetoothService;
    private ConnectionManager connectionManager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean waitingForResponse = false;
    private int pendingRequest = REQ_NONE;
    private boolean pendingRefresh = false; // waiting after SET success for re-enumeration
    private final Runnable timeoutRunnable = this::onResponseTimeout;

    // Text watchers for real-time validation
    private final TextWatcher ipValidationWatcher = new TextWatcher() {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override
        public void afterTextChanged(Editable s) {
            updateSaveButtonState();
            hideError();
        }
    };

    public void setBluetoothService(BluetoothService service) {
        this.bluetoothService = service;
    }

    public void setConnectionManager(ConnectionManager manager) {
        this.connectionManager = manager;
    }

    public static EcmIpConfigDialogFragment newInstance() {
        return new EcmIpConfigDialogFragment();
    }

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
        View view = inflater.inflate(R.layout.dialog_ecm_ip_config, container, false);
        initViews(view);
        setupListeners();
        registerResponseListener();
        // Auto-load current config
        fetchCurrentConfig();
        return view;
    }

    private void initViews(View view) {
        hostIpEdit = view.findViewById(R.id.ecm_host_ip_edit);
        devIpEdit = view.findViewById(R.id.ecm_dev_ip_edit);
        subnetEdit = view.findViewById(R.id.ecm_subnet_edit);
        targetIpEdit = view.findViewById(R.id.ecm_target_ip_edit);
        targetDevIpEdit = view.findViewById(R.id.ecm_target_dev_ip_edit);
        saveButton = view.findViewById(R.id.ecm_save_button);
        resetButton = view.findViewById(R.id.ecm_reset_button);
        progressBar = view.findViewById(R.id.ecm_progress_bar);
        errorText = view.findViewById(R.id.ecm_error_text);
        cancelButton = view.findViewById(R.id.ecm_cancel_button);
    }

    private void setupListeners() {
        // Add text watchers for real-time validation
        hostIpEdit.addTextChangedListener(ipValidationWatcher);
        devIpEdit.addTextChangedListener(ipValidationWatcher);
        subnetEdit.addTextChangedListener(ipValidationWatcher);
        targetIpEdit.addTextChangedListener(ipValidationWatcher);
        targetDevIpEdit.addTextChangedListener(ipValidationWatcher);

        // Save button
        saveButton.setOnClickListener(v -> onSaveClicked());

        // Reset button
        resetButton.setOnClickListener(v -> showResetConfirmation());

        // Cancel button
        cancelButton.setOnClickListener(v -> dismiss());
    }

    private void registerResponseListener() {
        // Register on both paths so responses arrive whether the transport is USB or BLE.
        // Both point at the same inbound parser in practice, but registering on both
        // is safer and matches the pairing dialog pattern.
        if (bluetoothService != null) {
            bluetoothService.addEcmIpResponseListener(this);
        }
        if (connectionManager != null) {
            connectionManager.addEcmIpResponseListener(this);
        }
    }

    private void unregisterResponseListener() {
        if (bluetoothService != null) {
            bluetoothService.removeEcmIpResponseListener(this);
        }
        if (connectionManager != null) {
            connectionManager.removeEcmIpResponseListener(this);
        }
    }

    // ---------- Config Fetch ----------

    /**
     * Send GET command to read current ECM IP configuration.
     */
    private void fetchCurrentConfig() {
        if (connectionManager == null) {
            showError(getString(R.string.ecm_error_not_connected));
            return;
        }
        showProgress(getString(R.string.ecm_fetching));
        startTimeout();
        waitingForResponse = true;
        pendingRequest = REQ_GET;
        EcmIpManager.getAll(connectionManager.getUsbPort(), bluetoothService);
    }

    // ---------- Save ----------

    private void onSaveClicked() {
        if (connectionManager == null) {
            showError(getString(R.string.ecm_error_not_connected));
            return;
        }
        if (!validateAllIps()) {
            showError(getString(R.string.ecm_error_invalid_ip));
            return;
        }

        String hostIp = getText(hostIpEdit);
        String devIp = getText(devIpEdit);
        String subnet = getText(subnetEdit);
        String targetIp = getText(targetIpEdit);
        String targetDevIp = getText(targetDevIpEdit);

        EcmIpManager.EcmIpConfig config = new EcmIpManager.EcmIpConfig(
                hostIp, devIp, subnet, targetIp, targetDevIp);

        showProgress(getString(R.string.ecm_saving));
        startTimeout();
        waitingForResponse = true;
        pendingRequest = REQ_SET;

        EcmIpManager.setAll(connectionManager.getUsbPort(), bluetoothService, config);
    }

    // ---------- Reset ----------

    private void showResetConfirmation() {
        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle(R.string.ecm_reset_confirm_title)
                .setMessage(R.string.ecm_reset_confirm_message)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> onResetConfirmed())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void onResetConfirmed() {
        if (connectionManager == null) {
            showError(getString(R.string.ecm_error_not_connected));
            return;
        }
        showProgress(getString(R.string.ecm_saving));
        startTimeout();
        waitingForResponse = true;
        pendingRequest = REQ_SET;
        EcmIpManager.resetToDefaults(connectionManager.getUsbPort(), bluetoothService);
    }

    // ---------- Response Handling (EcmIpResponseListener) ----------

    @Override
    public void onEcmIpResponse(byte[] frame) {
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> handleResponse(frame));
        }
    }

    private void handleResponse(byte[] frame) {
        int cmd = frame.length > 3 ? (frame[3] & 0xFF) : -1;

        // A late response from an earlier request must not touch the current UI state.
        if (cmd == EcmIpManager.CMD_GET_ECM_IP_RESPONSE) {
            if (pendingRequest != REQ_GET) return;
            finishPendingRequest();
            EcmIpManager.EcmIpConfig config = EcmIpManager.parseGetAllResponse(frame);
            if (config != null) {
                populateFields(config);
                hideProgress();
                updateSaveButtonState();
            } else {
                showError(getString(R.string.ecm_error_no_response));
            }
        } else if (cmd == EcmIpManager.CMD_SET_ECM_IP_RESPONSE) {
            if (pendingRequest != REQ_SET) return;
            finishPendingRequest();
            int status = EcmIpManager.parseSetResponse(frame);
            if (status == EcmIpManager.STATUS_SUCCESS) {
                // Success - wait for USB re-enumeration then re-read
                hideProgress();
                pendingRefresh = true;
                handler.postDelayed(() -> {
                    if (isResumed()) {
                        pendingRefresh = false;
                        fetchCurrentConfig();
                    }
                }, RE_ENUMERATION_DELAY_MS);
            } else {
                String errorMsg = EcmIpManager.getErrorMessage(status);
                showError(getString(R.string.ecm_error_save_failed, errorMsg));
            }
        } else if (cmd == EcmIpManager.CMD_ECM_SET_ERROR && pendingRequest == REQ_SET) {
            // A firmware built without ECM support answers 0xE6 with status 0xE3.
            finishPendingRequest();
            int status = frame.length > 5 ? (frame[5] & 0xFF) : -1;
            showError(getString(R.string.ecm_error_save_failed,
                    EcmIpManager.getErrorMessage(status)));
        } else if (cmd == EcmIpManager.CMD_ECM_GET_ERROR && pendingRequest == REQ_GET) {
            finishPendingRequest();
            int status = frame.length > 5 ? (frame[5] & 0xFF) : -1;
            showError(getString(R.string.ecm_error_fetch_failed,
                    EcmIpManager.getErrorMessage(status)));
        }
    }

    private void finishPendingRequest() {
        stopTimeout();
        waitingForResponse = false;
        pendingRequest = REQ_NONE;
    }

    // ---------- Validation ----------

    private boolean validateAllIps() {
        return EcmIpManager.isValidIp(getText(hostIpEdit))
                && EcmIpManager.isValidIp(getText(devIpEdit))
                && EcmIpManager.isValidIp(getText(subnetEdit))
                && EcmIpManager.isValidIp(getText(targetIpEdit))
                && EcmIpManager.isValidIp(getText(targetDevIpEdit));
    }

    private void updateSaveButtonState() {
        boolean allValid = validateAllIps();
        saveButton.setEnabled(allValid && !waitingForResponse);
    }

    // ---------- UI Helpers ----------

    private void populateFields(EcmIpManager.EcmIpConfig config) {
        hostIpEdit.setText(config.hostIp);
        devIpEdit.setText(config.devIp);
        subnetEdit.setText(config.subnetMask);
        targetIpEdit.setText(config.targetHostIp);
        targetDevIpEdit.setText(config.targetDevIp);
    }

    private void showProgress(String message) {
        progressBar.setVisibility(View.VISIBLE);
        errorText.setVisibility(View.GONE);
        saveButton.setEnabled(false);
        resetButton.setEnabled(false);
    }

    private void hideProgress() {
        progressBar.setVisibility(View.GONE);
        resetButton.setEnabled(true);
        updateSaveButtonState();
    }

    private void showError(String message) {
        hideProgress();
        errorText.setText(message);
        errorText.setVisibility(View.VISIBLE);
    }

    private void hideError() {
        errorText.setVisibility(View.GONE);
    }

    private String getText(TextInputEditText edit) {
        Editable text = edit.getText();
        return text != null ? text.toString().trim() : "";
    }

    // ---------- Timeout ----------

    private void startTimeout() {
        handler.postDelayed(timeoutRunnable, RESPONSE_TIMEOUT_MS);
    }

    private void stopTimeout() {
        handler.removeCallbacks(timeoutRunnable);
    }

    private void onResponseTimeout() {
        if (waitingForResponse) {
            waitingForResponse = false;
            pendingRequest = REQ_NONE;
            Log.w(TAG, "onResponseTimeout: no response received within " + RESPONSE_TIMEOUT_MS + "ms");
            showError(getString(R.string.ecm_error_no_response));
        }
    }

    // ---------- Lifecycle ----------

    @Override
    public void onDestroyView() {
        stopTimeout();
        handler.removeCallbacksAndMessages(null);
        unregisterResponseListener();
        super.onDestroyView();
    }
}
