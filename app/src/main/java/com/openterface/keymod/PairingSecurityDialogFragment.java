package com.openterface.keymod;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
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
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.openterface.keymod.hid.Ch9329InboundParser;
import com.polidea.rxandroidble2.RxBleDevice;

/**
 * Pairing &amp; Security panel, mirroring the iOS companion screen.
 *
 * <p>Contents, top to bottom:
 * <ol>
 *   <li>Paired phone count and slot limit (CMD 0x22 sub 0x03)</li>
 *   <li>Current pairing PIN, masked until revealed (CMD 0x22 sub 0x07), with copy/share</li>
 *   <li>Change PIN: two six-digit fields, saved with CMD 0x22 sub 0x04</li>
 *   <li>Forget Pairing on This Phone: local disconnect + app pairing records (BLE only)</li>
 *   <li>Reset Pairing: erase all bonds and restart the device (CMD 0x22 sub 0x02)</li>
 * </ol>
 *
 * <p>All security commands run over USB serial or an encrypted BLE link. On an unencrypted
 * BLE link the firmware drops the frame without answering, so the UI reports a timeout.
 */
public class PairingSecurityDialogFragment extends DialogFragment
        implements Ch9329InboundParser.PairingResponseListener {

    private static final String TAG = "PairingSecurityDialog";

    /** Firmware answers quickly; 3 s covers a slow BLE connection interval. */
    private static final long READ_TIMEOUT_MS = 3000L;
    /** Flash write plus acknowledgement. */
    private static final long WRITE_TIMEOUT_MS = 5000L;

    private static final int REQ_NONE = 0;
    private static final int REQ_PIN = 1;
    private static final int REQ_STATUS = 2;
    private static final int REQ_SET_PIN = 3;
    private static final int REQ_ERASE = 4;

    /** Payload length of each 0xA2 response kind (header says LEN, no status byte). */
    private static final int LEN_PIN_RESPONSE = 7;
    private static final int LEN_STATUS_RESPONSE = 3;
    private static final int LEN_ACK = 1;

    private TextView pairedPhonesText;
    private View slotWarningRow;
    private TextView pinValueText;
    private ImageView pinToggleIcon;
    private View pinCopyRow;
    private View pinShareRow;
    private View forgetSection;
    private TextInputEditText newPinEdit;
    private TextInputEditText confirmPinEdit;
    private MaterialButton saveButton;
    private MaterialButton forgetButton;
    private MaterialButton resetButton;
    private ProgressBar progressBar;
    private TextView progressText;
    private TextView errorText;
    private TextView cancelButton;

    private BluetoothService bluetoothService;
    private ConnectionManager connectionManager;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timeoutRunnable = this::onResponseTimeout;

    private int pendingRequest = REQ_NONE;
    private boolean waitingForResponse = false;
    /** Last PIN read from (or written to) the device; null while unknown. */
    private String currentPin;
    private boolean pinRevealed = false;

    private final TextWatcher pinWatcher = new TextWatcher() {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override
        public void afterTextChanged(Editable s) {
            hideError();
            updateSaveButtonState();
        }
    };

    public static PairingSecurityDialogFragment newInstance() {
        return new PairingSecurityDialogFragment();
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
        View view = inflater.inflate(R.layout.dialog_pairing_security, container, false);
        initViews(view);
        setupListeners();
        updatePinDisplay();
        updateSaveButtonState();
        registerResponseListener();
        fetchPin();
        return view;
    }

    private void initViews(View view) {
        pairedPhonesText = view.findViewById(R.id.pairing_paired_phones);
        slotWarningRow = view.findViewById(R.id.pairing_slot_warning);
        pinValueText = view.findViewById(R.id.pairing_pin_value);
        pinToggleIcon = view.findViewById(R.id.pairing_pin_toggle);
        pinCopyRow = view.findViewById(R.id.pairing_pin_copy);
        pinShareRow = view.findViewById(R.id.pairing_pin_share);
        forgetSection = view.findViewById(R.id.pairing_forget_section);
        newPinEdit = view.findViewById(R.id.pairing_new_pin);
        confirmPinEdit = view.findViewById(R.id.pairing_confirm_pin);
        saveButton = view.findViewById(R.id.pairing_save_button);
        forgetButton = view.findViewById(R.id.pairing_forget_button);
        resetButton = view.findViewById(R.id.pairing_reset_button);
        progressBar = view.findViewById(R.id.pairing_progress_bar);
        progressText = view.findViewById(R.id.pairing_progress_text);
        errorText = view.findViewById(R.id.pairing_error_text);
        cancelButton = view.findViewById(R.id.pairing_cancel_button);

        // "Forget Pairing on This Phone" only makes sense for a BLE session.
        boolean isBleSession = connectionManager != null
                && connectionManager.getCurrentConnectionType()
                == ConnectionManager.ConnectionType.BLUETOOTH;
        if (forgetSection != null) {
            forgetSection.setVisibility(isBleSession ? View.VISIBLE : View.GONE);
        }
    }

    private void setupListeners() {
        cancelButton.setOnClickListener(v -> dismiss());
        saveButton.setOnClickListener(v -> onSaveClicked());
        resetButton.setOnClickListener(v -> showResetConfirmation());
        if (forgetButton != null) {
            forgetButton.setOnClickListener(v -> onForgetPairingClicked());
        }
        pinToggleIcon.setOnClickListener(v -> togglePinVisibility());
        pinCopyRow.setOnClickListener(v -> copyPin());
        pinShareRow.setOnClickListener(v -> sharePin());

        newPinEdit.addTextChangedListener(pinWatcher);
        confirmPinEdit.addTextChangedListener(pinWatcher);
    }

    private void registerResponseListener() {
        // Register on both paths: the BluetoothService parser handles BLE and the shared USB
        // parser handles USB-only sessions. Both point at the same inbound parser in practice,
        // and duplicate delivery is harmless because the state machine drops stale frames.
        if (bluetoothService != null) {
            bluetoothService.addPairingResponseListener(this);
        }
        if (connectionManager != null) {
            connectionManager.addPairingResponseListener(this);
        }
    }

    private void unregisterResponseListener() {
        if (bluetoothService != null) {
            bluetoothService.removePairingResponseListener(this);
        }
        if (connectionManager != null) {
            connectionManager.removePairingResponseListener(this);
        }
    }

    // ---------- Requests ----------

    private void fetchPin() {
        if (!isTransportReady()) {
            showError(getString(R.string.pairing_error_not_connected));
            return;
        }
        showProgress(getString(R.string.pairing_fetching));
        pendingRequest = REQ_PIN;
        startTimeout(READ_TIMEOUT_MS);
        PairingCodeManager.readPin(connectionManager.getUsbPort(), bluetoothService);
    }

    private void fetchStatus() {
        if (!isTransportReady()) {
            return;
        }
        pendingRequest = REQ_STATUS;
        startTimeout(READ_TIMEOUT_MS);
        PairingCodeManager.readStatus(connectionManager.getUsbPort(), bluetoothService);
    }

    private void onSaveClicked() {
        String newPin = getText(newPinEdit);
        String confirmPin = getText(confirmPinEdit);

        if (!PairingCodeManager.isValidPin(newPin)) {
            showError(getString(R.string.pairing_pin_invalid));
            return;
        }
        if (!newPin.equals(confirmPin)) {
            showError(getString(R.string.pairing_pin_mismatch));
            return;
        }
        if (!isTransportReady()) {
            showError(getString(R.string.pairing_error_not_connected));
            return;
        }

        showProgress(getString(R.string.pairing_saving));
        pendingRequest = REQ_SET_PIN;
        startTimeout(WRITE_TIMEOUT_MS);
        PairingCodeManager.setPin(connectionManager.getUsbPort(), bluetoothService, newPin);
    }

    private void showResetConfirmation() {
        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle(R.string.pairing_reset_confirm_title)
                .setMessage(R.string.pairing_reset_confirm_message)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> onResetConfirmed())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void onResetConfirmed() {
        if (!isTransportReady()) {
            showError(getString(R.string.pairing_error_not_connected));
            return;
        }
        showProgress(getString(R.string.pairing_saving));
        pendingRequest = REQ_ERASE;
        startTimeout(WRITE_TIMEOUT_MS);
        PairingCodeManager.eraseAll(connectionManager.getUsbPort(), bluetoothService);
    }

    // ---------- Response Handling ----------

    @Override
    public void onPairingResponse(byte[] frame) {
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> handleResponse(frame));
        }
    }

    private void handleResponse(byte[] frame) {
        if (pendingRequest == REQ_NONE || frame == null || frame.length < 6) {
            return;
        }
        int cmd = frame[3] & 0xFF;
        int status = PairingCodeManager.parseCommandStatus(frame);
        if (status < 0) {
            return; // invalid frame; let the timeout report it
        }
        boolean isError = cmd == PairingCodeManager.CMD_SECURITY_ERROR;

        if (isError) {
            handleErrorResponse(status);
            return;
        }

        int payloadLen = frame[4] & 0xFF;
        switch (pendingRequest) {
            case REQ_PIN:
                if (payloadLen != LEN_PIN_RESPONSE) return;
                finishPendingRequest();
                currentPin = PairingCodeManager.parsePinResponse(frame);
                hideProgress();
                if (currentPin != null) {
                    hideError();
                    updatePinDisplay();
                } else {
                    updatePinDisplay();
                    // The frame reached us but carried a non-digit payload or a bad checksum;
                    // report that as an invalid frame rather than "Unknown error (0x00)".
                    showError(getString(R.string.pairing_pin_unavailable,
                            PairingCodeManager.getErrorMessage(-1)));
                }
                fetchStatus();
                break;

            case REQ_STATUS:
                if (payloadLen != LEN_STATUS_RESPONSE) return;
                finishPendingRequest();
                handleStatusResponse(frame);
                hideProgress();
                break;

            case REQ_SET_PIN:
                if (payloadLen != LEN_ACK) return;
                finishPendingRequest();
                onPinSaved();
                break;

            case REQ_ERASE:
                if (payloadLen != LEN_ACK) return;
                finishPendingRequest();
                onPairingReset();
                break;

            default:
                break;
        }
    }

    private void handleErrorResponse(int status) {
        String message = PairingCodeManager.getErrorMessage(status);
        switch (pendingRequest) {
            case REQ_PIN:
                finishPendingRequest();
                hideProgress();
                updatePinDisplay();
                showError(getString(R.string.pairing_pin_unavailable, message));
                fetchStatus();
                break;

            case REQ_STATUS:
                finishPendingRequest();
                hideProgress();
                showStatusUnknown();
                break;

            case REQ_SET_PIN:
                finishPendingRequest();
                showError(getString(R.string.pairing_error_save_failed, message));
                break;

            case REQ_ERASE:
                finishPendingRequest();
                showError(getString(R.string.pairing_reset_failed, message));
                break;

            default:
                break;
        }
    }

    private void handleStatusResponse(byte[] frame) {
        PairingCodeManager.PairingStatus status = PairingCodeManager.parseStatusResponse(frame);
        if (status == null) {
            showStatusUnknown();
            return;
        }
        pairedPhonesText.setText(
                getString(R.string.pairing_paired_phones, status.bondCount, status.slotLimit));
        slotWarningRow.setVisibility(status.isSlotFull() ? View.VISIBLE : View.GONE);
    }

    private void onPinSaved() {
        String newPin = getText(newPinEdit);
        currentPin = newPin;
        hideProgress();
        newPinEdit.setText("");
        confirmPinEdit.setText("");
        updatePinDisplay();
        hideError();
        UiToastLimiter.show(requireContext(), "pairing_pin_saved",
                getString(R.string.pairing_pin_saved), android.widget.Toast.LENGTH_SHORT, 1800);
        // A new PIN can fill the slot the same way; refresh the count once more.
        fetchStatus();
    }

    private void onPairingReset() {
        hideProgress();
        currentPin = null;
        updatePinDisplay();
        UiToastLimiter.show(requireContext(), "pairing_reset_sent",
                getString(R.string.pairing_reset_sent), android.widget.Toast.LENGTH_LONG, 2500);
        // The firmware replies before rebooting; the link drops right after.
        handler.postDelayed(() -> {
            if (isAdded()) {
                dismiss();
            }
        }, 1200L);
    }

    // ---------- UI Actions ----------

    private void togglePinVisibility() {
        pinRevealed = !pinRevealed;
        updatePinDisplay();
    }

    private void updatePinDisplay() {
        if (pinValueText == null) {
            return;
        }
        if (currentPin == null) {
            pinValueText.setText(R.string.pairing_pin_unknown);
            pinRevealed = false;
        } else {
            pinValueText.setText(pinRevealed
                    ? currentPin
                    : PairingCodeManager.maskPin(currentPin));
        }
        pinToggleIcon.setImageResource(pinRevealed
                ? R.drawable.ic_visibility_off_24
                : R.drawable.ic_visibility_24);
        pinToggleIcon.setContentDescription(getString(pinRevealed
                ? R.string.pairing_pin_hide
                : R.string.pairing_pin_show));

        boolean available = currentPin != null;
        setRowEnabled(pinCopyRow, available);
        setRowEnabled(pinShareRow, available);
    }

    private void setRowEnabled(View row, boolean enabled) {
        if (row == null) {
            return;
        }
        row.setEnabled(enabled);
        row.setClickable(enabled);
        row.setAlpha(enabled ? 1f : 0.4f);
    }

    private void copyPin() {
        if (currentPin == null) {
            return;
        }
        ClipboardManager clipboard =
                (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText(
                getString(R.string.pairing_pin_share_subject), currentPin));
        UiToastLimiter.show(requireContext(), "pairing_pin_copied",
                getString(R.string.pairing_pin_copied), android.widget.Toast.LENGTH_SHORT, 1800);
    }

    private void sharePin() {
        if (currentPin == null) {
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.pairing_pin_share_subject));
        send.putExtra(Intent.EXTRA_TEXT,
                getString(R.string.pairing_pin_share_text, currentPin));
        try {
            startActivity(Intent.createChooser(send,
                    getString(R.string.pairing_pin_share)));
        } catch (android.content.ActivityNotFoundException e) {
            Log.w(TAG, "No activity to share the PIN: " + e.getMessage());
        }
    }

    private void onForgetPairingClicked() {
        // Local-only: the device keeps its bond, so "Reset Pairing" is still required to free
        // the slot. This matches the iOS screen, which also only clears the app-side record.
        RxBleDevice device = connectionManager != null ? connectionManager.getBleDevice() : null;
        if (device != null && connectionManager != null) {
            connectionManager.forgetPairedDevice(device.getMacAddress());
        }
        if (bluetoothService != null) {
            bluetoothService.disconnect();
        } else if (connectionManager != null) {
            connectionManager.disconnect();
        }
        UiToastLimiter.show(requireContext(), "pairing_forget_done",
                getString(R.string.pairing_forget_done), android.widget.Toast.LENGTH_SHORT, 1800);
        dismiss();
    }

    // ---------- Validation / State ----------

    private boolean isTransportReady() {
        if (connectionManager == null || !connectionManager.isConnected()) {
            return false;
        }
        // A live connection state is not enough: one of the two sinks must still be usable,
        // otherwise the command is dropped and the UI can only report a timeout.
        if (connectionManager.getUsbPort() != null) {
            return true;
        }
        return bluetoothService != null && bluetoothService.isConnected();
    }

    private void updateSaveButtonState() {
        if (saveButton == null) {
            return;
        }
        String newPin = getText(newPinEdit);
        String confirmPin = getText(confirmPinEdit);
        boolean valid = PairingCodeManager.isValidPin(newPin)
                && newPin.equals(confirmPin)
                && !waitingForResponse;
        saveButton.setEnabled(valid);
    }

    private void showStatusUnknown() {
        pairedPhonesText.setText(R.string.pairing_paired_phones_unknown);
        slotWarningRow.setVisibility(View.GONE);
    }

    private void showProgress(String message) {
        waitingForResponse = true;
        progressText.setText(message);
        progressText.setVisibility(View.VISIBLE);
        progressBar.setVisibility(View.VISIBLE);
        hideError();
        saveButton.setEnabled(false);
        resetButton.setEnabled(false);
        if (forgetButton != null) {
            forgetButton.setEnabled(false);
        }
    }

    private void hideProgress() {
        waitingForResponse = false;
        progressBar.setVisibility(View.GONE);
        progressText.setVisibility(View.GONE);
        resetButton.setEnabled(true);
        if (forgetButton != null) {
            forgetButton.setEnabled(true);
        }
        updateSaveButtonState();
    }

    private void showError(String message) {
        waitingForResponse = false;
        progressBar.setVisibility(View.GONE);
        progressText.setVisibility(View.GONE);
        resetButton.setEnabled(true);
        if (forgetButton != null) {
            forgetButton.setEnabled(true);
        }
        errorText.setText(message);
        errorText.setVisibility(View.VISIBLE);
        updateSaveButtonState();
    }

    private void hideError() {
        if (errorText != null) {
            errorText.setVisibility(View.GONE);
        }
    }

    private String getText(TextInputEditText edit) {
        Editable text = edit != null ? edit.getText() : null;
        return text != null ? text.toString().trim() : "";
    }

    // ---------- Timeout ----------

    private void startTimeout(long timeoutMs) {
        handler.removeCallbacks(timeoutRunnable);
        handler.postDelayed(timeoutRunnable, timeoutMs);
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
        int timedOut = pendingRequest;
        pendingRequest = REQ_NONE;
        waitingForResponse = false;
        Log.w(TAG, "No response for request " + timedOut + " within timeout");
        hideProgress();
        if (timedOut == REQ_STATUS) {
            showStatusUnknown();
        }
        showError(getString(R.string.pairing_error_no_response));
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacksAndMessages(null);
        pendingRequest = REQ_NONE;
        waitingForResponse = false;
        unregisterResponseListener();
        super.onDestroyView();
    }
}