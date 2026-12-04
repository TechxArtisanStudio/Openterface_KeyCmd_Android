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
import androidx.appcompat.app.AlertDialog;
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
 *   <li>One-time invite code: issue (sub 0x0A), copy/share, cancel (sub 0x0B); a reopened
 *       panel restores the countdown from the invite status query (sub 0x0C)</li>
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

    /**
     * Transport recovery: after an unanswered request the BLE link is rebuilt once and the
     * request is retried, because a link the firmware no longer accepts looks connected forever
     * and used to need a full app restart.
     */
    private static final long RECOVERY_GUARD_MS = 30_000L;
    private static final long RECOVERY_DELAY_MS = 1200L;
    private static final long RECOVERY_READY_POLL_MS = 700L;
    private static final int RECOVERY_READY_POLLS = 8;

    private static final int REQ_NONE = 0;
    private static final int REQ_PIN = 1;
    private static final int REQ_STATUS = 2;
    private static final int REQ_SET_PIN = 3;
    private static final int REQ_ERASE = 4;
    private static final int REQ_INVITE_ISSUE = 5;
    private static final int REQ_INVITE_CANCEL = 6;
    private static final int REQ_INVITE_STATUS = 7;
    private static final int REQ_SET_SLOT = 8;

    /** Payload length of each 0xA2 response kind (header says LEN, no status byte). */
    private static final int LEN_PIN_RESPONSE = 7;
    private static final int LEN_STATUS_RESPONSE = 3;
    private static final int LEN_ACK = 1;
    private static final int LEN_INVITE_ISSUE_RESPONSE = 9;
    private static final int LEN_INVITE_STATUS_RESPONSE = 4;

    /** The expiry line turns red for the last minute of the share window. */
    private static final long INVITE_URGENT_REMAINING_MS = 60_000L;

    /**
     * Reclaiming the link for an explicit panel action. Issuing or cancelling a code needs a live
     * link, so the handover guard is lifted for this window and the panel waits this long for the
     * rebuilt link before it reports a disconnect.
     */
    private static final long LINK_RECLAIM_WINDOW_MS = 20_000L;
    private static final long LINK_RECLAIM_POLL_MS = 500L;
    private static final int LINK_RECLAIM_POLLS = 12;

    /**
     * How long automatic reconnects stay out after a reset. The device comes back with an empty
     * pairing table, and the next link re-pairs with this phone's stored bond and writes a record
     * straight back into it; the window is time to read the empty table and raise the limit over USB.
     */
    private static final long RESET_RECONNECT_PAUSE_MS = 30_000L;

    /**
     * USB carries 0x22 one way only: the firmware applies the frame but never answers it
     * (logcat shows 0x02 rebooting the device while every USB read returns 0 bytes). A write is
     * therefore given a short window for an acknowledgement and silence after it means "applied".
     */
    private static final long USB_SILENT_ACK_MS = 800L;

    private TextView pairedPhonesText;
    private View slotWarningRow;
    private TextView slotWarningText;
    private MaterialButton raiseSlotLimitButton;
    private TextView pinValueText;
    private ImageView pinToggleIcon;
    private View pinCopyRow;
    private View pinShareRow;
    private View pinCopiedRow;
    private View pinSavedRow;
    private TextView pinErrorText;
    private View inviteIssueButton;
    private View inviteActiveGroup;
    private TextView inviteCodeText;
    private TextView inviteExpiresText;
    private View inviteCopyRow;
    private View inviteShareRow;
    private View inviteCancelButton;
    private View inviteStatusRow;
    private TextView inviteNoticeText;
    private TextView inviteErrorText;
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
    private MaterialButton retryButton;
    private View unsupportedNotice;
    private View mainScroll;
    private View erasedScroll;
    private View forgottenScroll;
    private View forgottenDeviceRow;
    private TextView forgottenDeviceName;
    private View forgottenCopyName;

    /** True while a security operation is in flight; prevents accidental dismiss. */
    private boolean operationInProgress;

    /** Device name captured before "forget pairing" so it can be shown in the instruction page. */
    @Nullable private String forgottenDeviceNameValue;

    private BluetoothService bluetoothService;
    private ConnectionManager connectionManager;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timeoutRunnable = this::onResponseTimeout;
    private final Runnable inviteTicker = new Runnable() {
        @Override
        public void run() {
            if (!inviteActive) {
                return;
            }
            if (System.currentTimeMillis() >= inviteDeadlineMs) {
                onInviteExpired();
                return;
            }
            // Refresh every second: the remaining part of the label counts down.
            updateInviteDisplay();
            handler.postDelayed(this, 1000L);
        }
    };

    /** Inline acknowledgement rows fade out on their own, like the iOS sheet's labels. */
    private final Runnable pinCopiedHider = () -> {
        if (pinCopiedRow != null) {
            pinCopiedRow.setVisibility(View.GONE);
        }
    };
    private final Runnable pinSavedHider = () -> {
        if (pinSavedRow != null) {
            pinSavedRow.setVisibility(View.GONE);
        }
    };

    private int pendingRequest = REQ_NONE;
    private boolean waitingForResponse = false;
    /** Last PIN read from (or written to) the device; null while unknown. */
    private String currentPin;
    private boolean pinRevealed = false;

    /** True while an invite code is outstanding, whether issued here or by another session. */
    private boolean inviteActive = false;
    /** Six-digit code issued in this session; null when the code was never shown to us. */
    @Nullable private String inviteCode;
    /** Wall-clock deadline of the outstanding invite; only meaningful while {@link #inviteActive}. */
    private long inviteDeadlineMs = 0L;
    /** The on-open invite probe stays silent: older firmware answers with an error or not at all. */
    private boolean silentInviteProbe = false;

    /** Request the Retry button must resend; REQ_NONE while the button is hidden. */
    private int retryRequest = REQ_NONE;

    /** Pairing limit reported by sub 0x03, or 0 when unknown. Invites need at least 2. */
    private int slotLimit = 0;

    /**
     * Bonded phones the device reports, or 0 when unknown. This is the number of records on the
     * device, not the number of live links: disconnecting a phone leaves its record behind.
     */
    private int bondCount = 0;

    /** True while this panel holds the link down so another phone can take the handover. */
    private boolean linkReleasedForHandover = false;

    /** Guards against a reconnect loop when the link stays dead. */
    private long lastTransportRecoveryMs = 0L;

    private final TextWatcher pinWatcher = new TextWatcher() {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override
        public void afterTextChanged(Editable s) {
            hideError();
            hidePinMessages();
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

    @Override
    public void onResume() {
        super.onResume();
        // A code can be consumed or expire while the app sits in the background. Probing keeps
        // the digits this session already showed; it only re-syncs the remaining lifetime.
        if (!waitingForResponse && pendingRequest == REQ_NONE) {
            fetchInviteStatus();
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.dialog_pairing_security, container, false);
        initViews(view);
        setupListeners();
        // The panel is rebuilt on every open, so the code this process issued has to be brought
        // back before the first paint; the device only hands the digits out once.
        restoreIssuedInvite();
        updatePinDisplay();
        updateSaveButtonState();
        updateInviteDisplay();
        registerResponseListener();
        fetchPin();
        return view;
    }

    private void initViews(View view) {
        pairedPhonesText = view.findViewById(R.id.pairing_paired_phones);
        slotWarningRow = view.findViewById(R.id.pairing_slot_warning);
        slotWarningText = view.findViewById(R.id.pairing_slot_warning_text);
        raiseSlotLimitButton = view.findViewById(R.id.pairing_raise_slot_limit_button);
        pinValueText = view.findViewById(R.id.pairing_pin_value);
        pinToggleIcon = view.findViewById(R.id.pairing_pin_toggle);
        pinCopyRow = view.findViewById(R.id.pairing_pin_copy);
        pinShareRow = view.findViewById(R.id.pairing_pin_share);
        pinCopiedRow = view.findViewById(R.id.pairing_pin_copied_row);
        pinSavedRow = view.findViewById(R.id.pairing_pin_saved_row);
        pinErrorText = view.findViewById(R.id.pairing_pin_error);
        inviteIssueButton = view.findViewById(R.id.pairing_invite_issue_button);
        inviteActiveGroup = view.findViewById(R.id.pairing_invite_active);
        inviteCodeText = view.findViewById(R.id.pairing_invite_code);
        inviteExpiresText = view.findViewById(R.id.pairing_invite_expires);
        inviteCopyRow = view.findViewById(R.id.pairing_invite_copy);
        inviteShareRow = view.findViewById(R.id.pairing_invite_share);
        inviteCancelButton = view.findViewById(R.id.pairing_invite_cancel);
        inviteStatusRow = view.findViewById(R.id.pairing_invite_status);
        inviteNoticeText = view.findViewById(R.id.pairing_invite_notice);
        inviteErrorText = view.findViewById(R.id.pairing_invite_error);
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
        retryButton = view.findViewById(R.id.pairing_retry_button);
        unsupportedNotice = view.findViewById(R.id.pairing_unsupported_notice);
        forgottenDeviceRow = view.findViewById(R.id.pairing_forgotten_device_row);
        forgottenDeviceName = view.findViewById(R.id.pairing_forgotten_device_name);
        forgottenCopyName = view.findViewById(R.id.pairing_forgotten_copy_name);
        mainScroll = view.findViewById(R.id.pairing_main_scroll);
        erasedScroll = view.findViewById(R.id.pairing_erased_scroll);
        forgottenScroll = view.findViewById(R.id.pairing_forgotten_scroll);

        // "Forget Pairing on This Phone" only makes sense for a BLE session.
        boolean isBleSession = connectionManager != null
                && connectionManager.getCurrentConnectionType()
                == ConnectionManager.ConnectionType.BLUETOOTH;
        if (forgetSection != null) {
            forgetSection.setVisibility(isBleSession ? View.VISIBLE : View.GONE);
        }

        // Disable interactive dismiss while a security operation is in progress.
        // Mirrors iOS's .interactiveDismissDisabled(isBusy).
        updateDialogCancelable();
    }

    private void setupListeners() {
        cancelButton.setOnClickListener(v -> dismiss());
        saveButton.setOnClickListener(v -> onSaveClicked());
        resetButton.setOnClickListener(v -> showResetConfirmation());
        if (forgetButton != null) {
            forgetButton.setOnClickListener(v -> onForgetPairingClicked());
        }
        if (raiseSlotLimitButton != null) {
            raiseSlotLimitButton.setOnClickListener(v -> onRaiseSlotLimitClicked());
        }
        if (retryButton != null) {
            retryButton.setOnClickListener(v -> onRetryClicked());
        }
        if (forgottenCopyName != null) {
            forgottenCopyName.setOnClickListener(v -> copyForgottenDeviceName());
        }
        pinToggleIcon.setOnClickListener(v -> togglePinVisibility());
        pinCopyRow.setOnClickListener(v -> copyPin());
        pinShareRow.setOnClickListener(v -> sharePin());
        inviteIssueButton.setOnClickListener(v -> onIssueInviteClicked());
        inviteCopyRow.setOnClickListener(v -> copyInviteCode());
        inviteShareRow.setOnClickListener(v -> shareInviteCode());
        inviteCancelButton.setOnClickListener(v -> onCancelInviteClicked());
        // Long press on the code itself copies it, matching the iOS sheet.
        inviteCodeText.setOnLongClickListener(v -> {
            copyInviteCode();
            return true;
        });

        newPinEdit.addTextChangedListener(pinWatcher);
        confirmPinEdit.addTextChangedListener(pinWatcher);
    }

    /**
     * Disable interactive dismiss while a security operation is in flight.
     * Mirrors iOS's .interactiveDismissDisabled(isBusy).
     */
    private void updateDialogCancelable() {
        if (getDialog() != null) {
            getDialog().setCanceledOnTouchOutside(!operationInProgress);
            // STYLE_NO_FRAME is not used, so setCancelable only affects the back key.
            // The real swipe-to-dismiss guard is setCanceledOnTouchOutside.
        }
    }

    private void copyForgottenDeviceName() {
        if (forgottenDeviceNameValue == null || forgottenDeviceNameValue.isEmpty()) {
            return;
        }
        ClipboardManager clipboard =
                (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("device_name", forgottenDeviceNameValue));
        UiToastLimiter.show(requireContext(), "pairing_forgotten_name_copied",
                getString(R.string.pairing_forgotten_name_copied),
                android.widget.Toast.LENGTH_SHORT, 1800);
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
        if (isUsbSession()) {
            // Nothing is readable on this channel, so do not wait out a timeout that cannot be met.
            currentPin = null;
            updatePinDisplay();
            showStatusUnknown();
            return;
        }
        showProgress(getString(R.string.pairing_fetching));
        pendingRequest = REQ_PIN;
        startTimeout(READ_TIMEOUT_MS);
        if (!PairingCodeManager.readPin(connectionManager.getUsbPort(), bluetoothService)) {
            onDispatchFailed(false);
        }
    }

    private void fetchStatus() {
        if (!isTransportReady()) {
            return;
        }
        if (isUsbSession()) {
            showStatusUnknown();
            return;
        }
        pendingRequest = REQ_STATUS;
        startTimeout(READ_TIMEOUT_MS);
        if (!PairingCodeManager.readStatus(connectionManager.getUsbPort(), bluetoothService)) {
            finishPendingRequest();
            showStatusUnknown();
            fetchInviteStatus();
        }
    }

    /**
     * Ask the device whether an invite is still outstanding. Only one request may be in flight,
     * so this runs after the bond status round trip; failures stay silent because firmware
     * without invite support answers with an error or not at all.
     */
    private void fetchInviteStatus() {
        if (!isTransportReady() || waitingForResponse) {
            return;
        }
        if (isUsbSession()) {
            // Same one-way channel: keep whatever this session issued instead of probing.
            revertToIssuedInvite();
            return;
        }
        silentInviteProbe = true;
        pendingRequest = REQ_INVITE_STATUS;
        startTimeout(READ_TIMEOUT_MS);
        if (!PairingCodeManager.readInviteStatus(connectionManager.getUsbPort(), bluetoothService)) {
            // Probe only: never surface a failure the user did not ask for.
            finishPendingRequest();
            silentInviteProbe = false;
            revertToIssuedInvite();
        }
    }

    private void onSaveClicked() {
        String newPin = getText(newPinEdit);
        String confirmPin = getText(confirmPinEdit);

        if (!PairingCodeManager.isValidPin(newPin)) {
            showPinError(R.string.pairing_pin_invalid);
            return;
        }
        if (!newPin.equals(confirmPin)) {
            showPinError(R.string.pairing_pin_mismatch);
            return;
        }
        if (!isTransportReady()) {
            showError(getString(R.string.pairing_error_not_connected));
            return;
        }

        showProgress(getString(R.string.pairing_saving));
        pendingRequest = REQ_SET_PIN;
        startTimeout(ackTimeout(WRITE_TIMEOUT_MS));
        if (!PairingCodeManager.setPin(connectionManager.getUsbPort(), bluetoothService, newPin)) {
            onDispatchFailed(false);
        }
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
        startTimeout(ackTimeout(WRITE_TIMEOUT_MS));
        if (!PairingCodeManager.eraseAll(connectionManager.getUsbPort(), bluetoothService)) {
            onDispatchFailed(false);
        }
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

        // Header only: the payload may carry the PIN or an invite code, so it stays out of logcat.
        int payloadLen = frame[4] & 0xFF;
        Log.d(TAG, "Pairing response cmd=0x" + String.format("%02X", cmd)
                + " len=" + payloadLen + " status=0x" + String.format("%02X", status)
                + " pending=" + pendingRequest);

        if (isError) {
            handleErrorResponse(status);
            return;
        }

        switch (pendingRequest) {
            case REQ_PIN:
                if (payloadLen != LEN_PIN_RESPONSE) {
                    // The device answered but with an unexpected frame shape: clear the pending
                    // state immediately so the user is not stuck waiting for a timeout that can
                    // no longer be satisfied (the device will not send a second reply).
                    Log.w(TAG, "Ignoring PIN frame with payload len " + payloadLen
                            + " (expected " + LEN_PIN_RESPONSE + ")");
                    finishPendingRequest();
                    hideProgress();
                    updatePinDisplay();
                    showError(getString(R.string.pairing_pin_unavailable,
                            PairingCodeManager.getErrorMessage(-1)));
                    fetchStatus();
                    return;
                }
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
                if (payloadLen != LEN_STATUS_RESPONSE) {
                    // Over USB the frame can carry a different length than on BLE; without this
                    // line the panel just times out and the bond table looks unreadable.
                    Log.w(TAG, "Ignoring status frame with payload len " + payloadLen
                            + " (expected " + LEN_STATUS_RESPONSE + ")");
                    finishPendingRequest();
                    hideProgress();
                    showStatusUnknown();
                    fetchInviteStatus();
                    return;
                }
                finishPendingRequest();
                handleStatusResponse(frame);
                hideProgress();
                fetchInviteStatus();
                break;

            case REQ_SET_PIN:
                if (payloadLen != LEN_ACK) {
                    Log.w(TAG, "Ignoring set-PIN ack with payload len " + payloadLen
                            + " (expected " + LEN_ACK + ")");
                    finishPendingRequest();
                    hideProgress();
                    showError(getString(R.string.pairing_error_save_failed,
                            PairingCodeManager.getErrorMessage(-1)));
                    return;
                }
                finishPendingRequest();
                onPinSaved();
                break;

            case REQ_ERASE:
                if (payloadLen != LEN_ACK) {
                    Log.w(TAG, "Ignoring erase ack with payload len " + payloadLen
                            + " (expected " + LEN_ACK + ")");
                    finishPendingRequest();
                    hideProgress();
                    showError(getString(R.string.pairing_reset_failed,
                            PairingCodeManager.getErrorMessage(-1)));
                    return;
                }
                finishPendingRequest();
                onPairingReset();
                break;

            case REQ_SET_SLOT:
                if (payloadLen != LEN_ACK) {
                    Log.w(TAG, "Ignoring set-slot ack with payload len " + payloadLen
                            + " (expected " + LEN_ACK + ")");
                    finishPendingRequest();
                    hideProgress();
                    showError(getString(R.string.pairing_raise_slot_failed,
                            PairingCodeManager.getErrorMessage(-1)));
                    return;
                }
                finishPendingRequest();
                onSlotLimitRaised();
                break;

            case REQ_INVITE_ISSUE:
                if (payloadLen != LEN_INVITE_ISSUE_RESPONSE) {
                    Log.w(TAG, "Ignoring invite-issue response with payload len " + payloadLen
                            + " (expected " + LEN_INVITE_ISSUE_RESPONSE + ")");
                    finishPendingRequest();
                    hideProgress();
                    showInviteError(getString(R.string.pairing_invite_error_invalid));
                    return;
                }
                finishPendingRequest();
                onInviteIssued(PairingCodeManager.parseInviteIssueResponse(frame));
                break;

            case REQ_INVITE_CANCEL:
                if (payloadLen != LEN_ACK) {
                    Log.w(TAG, "Ignoring invite-cancel ack with payload len " + payloadLen
                            + " (expected " + LEN_ACK + ")");
                    finishPendingRequest();
                    hideProgress();
                    showInviteError(getString(R.string.pairing_invite_error_no_response));
                    return;
                }
                finishPendingRequest();
                onInviteCancelled();
                break;

            case REQ_INVITE_STATUS:
                // The firmware may return 4 or 5 bytes for invite status.
                // 4 bytes: [status] [active] [remaining lo] [remaining hi]
                // 5 bytes: [status] [active] [remaining lo] [remaining hi] [extra]
                if (payloadLen != LEN_INVITE_STATUS_RESPONSE && payloadLen != LEN_INVITE_STATUS_RESPONSE + 1) {
                    Log.w(TAG, "Ignoring invite-status response with payload len " + payloadLen
                            + " (expected " + LEN_INVITE_STATUS_RESPONSE + " or " + (LEN_INVITE_STATUS_RESPONSE + 1) + ")");
                    finishPendingRequest();
                    hideProgress();
                    silentInviteProbe = false;
                    revertToIssuedInvite();
                    return;
                }
                finishPendingRequest();
                onInviteStatusRead(PairingCodeManager.parseInviteStatusResponse(frame));
                break;

            default:
                break;
        }
    }

    private void handleErrorResponse(int status) {
        String message = PairingCodeManager.getErrorMessage(status);
        // 0xE3 = firmware doesn't support the pairing/security command at all.
        if (status == PairingCodeManager.ERROR_UNSUPPORTED) {
            finishPendingRequest();
            hideProgress();
            showUnsupportedNotice();
            return;
        }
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
                fetchInviteStatus();
                break;

            case REQ_SET_PIN:
                finishPendingRequest();
                showError(getString(R.string.pairing_error_save_failed, message));
                break;

            case REQ_ERASE:
                finishPendingRequest();
                showError(getString(R.string.pairing_reset_failed, message));
                break;

            case REQ_INVITE_ISSUE:
            case REQ_INVITE_CANCEL:
                // 0xE2 covers "firmware predates the subcommand" as well as a semantic refusal
                // (e.g. a pairing limit of 1 leaves nowhere to hand the device to), so the code
                // is logged and the user gets the reason that actually applies.
                finishPendingRequest();
                Log.w(TAG, "Invite command rejected: status=0x"
                        + String.format("%02X", status) + " (" + message + ")");
                showInviteError(inviteRejectionText(status));
                break;

            case REQ_INVITE_STATUS:
                // Probe only: firmware without invite support stays quiet on the panel.
                finishPendingRequest();
                silentInviteProbe = false;
                hideProgress();
                revertToIssuedInvite();
                break;

            case REQ_SET_SLOT:
                finishPendingRequest();
                showError(getString(R.string.pairing_raise_slot_failed, message));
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
        // When bondCount exceeds slotLimit, "X of Y" looks like a bug (e.g. "2 of 1").
        // Show just the count; the warning text below explains the situation.
        pairedPhonesText.setText(status.bondCount > status.slotLimit
                ? getString(R.string.pairing_paired_phones_over_limit, status.bondCount)
                : getString(R.string.pairing_paired_phones, status.bondCount, status.slotLimit));
        slotLimit = status.slotLimit;
        bondCount = status.bondCount;
        slotWarningRow.setVisibility(status.isSlotFull() ? View.VISIBLE : View.GONE);
        if (slotWarningText != null) {
            // More bonds than the limit means the device kept entries it can no longer accept:
            // a plain "slot full" label would leave the user wondering why it never goes down.
            slotWarningText.setText(status.bondCount > status.slotLimit
                    ? getString(R.string.pairing_bonds_over_limit,
                            status.bondCount, status.slotLimit)
                    : getString(R.string.pairing_slot_full));
        }
        updateRaiseSlotLimitButton();
    }

    /**
     * Sub 0x05 is the one security command the firmware refuses on BLE (it changes the access
     * model, so it is USB-only), which is why the button is hidden unless USB is the live link.
     */
    private void onRaiseSlotLimitClicked() {
        if (connectionManager == null || connectionManager.getUsbPort() == null) {
            showError(getString(R.string.pairing_raise_slot_usb_only));
            return;
        }
        if (!isTransportReady()) {
            showError(getString(R.string.pairing_error_not_connected));
            return;
        }
        hideError();
        showProgress(getString(R.string.pairing_raise_slot_setting));
        pendingRequest = REQ_SET_SLOT;
        startTimeout(ackTimeout(WRITE_TIMEOUT_MS));
        if (!PairingCodeManager.setSlotLimit(connectionManager.getUsbPort(),
                bluetoothService, 2)) {
            onDispatchFailed(false);
        }
    }

    private void onSlotLimitRaised() {
        hideProgress();
        hideError();
        slotLimit = Math.max(slotLimit, 2);
        updateRaiseSlotLimitButton();
        UiToastLimiter.show(requireContext(), "pairing_raise_slot_done",
                getString(R.string.pairing_raise_slot_done),
                android.widget.Toast.LENGTH_SHORT, 1800);
        // Read the limit back so the panel shows the value the device actually stored.
        fetchStatus();
    }

    private void onPinSaved() {
        String newPin = getText(newPinEdit);
        currentPin = newPin;
        hideProgress();
        newPinEdit.setText("");
        confirmPinEdit.setText("");
        updatePinDisplay();
        hideError();
        hidePinError();
        showPinSaved();
        // A new PIN can fill the slot the same way; refresh the count once more.
        fetchStatus();
    }

    private void onPairingReset() {
        hideProgress();
        currentPin = null;
        updatePinDisplay();
        // The device reboots with its RAM cleared, so any invite outstanding here is gone too.
        PairingCodeManager.forgetIssuedInvite();
        // The link is about to drop with the reboot: nothing left to take back.
        linkReleasedForHandover = false;
        // The table is empty now. Keep every automatic reconnect out for a moment, otherwise this
        // phone re-pairs at once and the record is written straight back.
        PairingCodeManager.pauseReconnectFor(RESET_RECONNECT_PAUSE_MS);

        // Clear any stored device info so the app doesn't auto-repair on reconnect.
        if (connectionManager != null) {
            connectionManager.clearLastConnection();
        }
        // Actively disconnect the BLE link; the firmware will also drop it on reboot.
        if (bluetoothService != null) {
            bluetoothService.disconnect();
        } else if (connectionManager != null) {
            connectionManager.disconnect();
        }

        // Show the erased guide view instead of just a toast, matching iOS behavior.
        if (erasedScroll != null) {
            erasedScroll.setVisibility(View.VISIBLE);
        }
        if (forgottenScroll != null) {
            forgottenScroll.setVisibility(View.GONE);
        }
        if (mainScroll != null) {
            mainScroll.setVisibility(View.GONE);
        }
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
            // "------" reads like a PIN that is merely hidden; on USB it can never be fetched.
            pinValueText.setText(isUsbSession()
                    ? R.string.pairing_pin_usb_unreadable
                    : R.string.pairing_pin_unknown);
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
        showPinCopied();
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
        // iOS shows a confirmation sheet before forgetting. Mirror that here.
        String deviceName = getDeviceDisplayName();
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.pairing_forget_confirm_title)
                .setMessage(getString(R.string.pairing_forget_confirm_message, deviceName))
                .setPositiveButton(android.R.string.ok, (dialog, which) -> doForgetPairing())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void doForgetPairing() {
        // Local-only: the device keeps its bond, so "Reset Pairing" is still required to free
        // the slot. This matches the iOS screen, which also only clears the app-side record.
        RxBleDevice device = connectionManager != null ? connectionManager.getBleDevice() : null;
        if (device != null && connectionManager != null) {
            connectionManager.forgetPairedDevice(device.getMacAddress());
        }
        // This phone is leaving on purpose: do not hold a handover guard against its own return.
        PairingCodeManager.forgetIssuedInvite();
        if (bluetoothService != null) {
            bluetoothService.disconnect();
        } else if (connectionManager != null) {
            connectionManager.disconnect();
        }
        // Show the forgotten guide view instead of just a toast, matching iOS behavior.
        String deviceName = getDeviceDisplayName();
        forgottenDeviceNameValue = deviceName;
        if (forgottenDeviceName != null) {
            forgottenDeviceName.setText(deviceName);
        }
        if (forgottenDeviceRow != null) {
            forgottenDeviceRow.setVisibility(View.VISIBLE);
        }
        if (forgottenScroll != null) {
            forgottenScroll.setVisibility(View.VISIBLE);
        }
        if (erasedScroll != null) {
            erasedScroll.setVisibility(View.GONE);
        }
        if (mainScroll != null) {
            mainScroll.setVisibility(View.GONE);
        }
    }

    // ---------- One-time invite code ----------

    private void onIssueInviteClicked() {
        withLink(this::issueInviteNow);
    }

    private void issueInviteNow() {
        if (!isTransportReady()) {
            showInviteError(getString(R.string.pairing_invite_error_disconnected));
            return;
        }
        if (isUsbSession()) {
            // The digits only travel back in the reply, which this firmware never sends on USB.
            showInviteError(getString(R.string.pairing_invite_needs_bluetooth));
            return;
        }
        if (slotLimit > 0 && slotLimit < 2) {
            // A handover needs a free slot. Issuing now would produce a code nobody can use,
            // which the newcomer would experience as the device refusing the invite.
            showInviteError(getString(R.string.pairing_invite_needs_two_slots, slotLimit));
            return;
        }
        hideInviteError();
        setInviteNotice(null);
        showProgress(getString(R.string.pairing_invite_issuing));
        pendingRequest = REQ_INVITE_ISSUE;
        startTimeout(WRITE_TIMEOUT_MS);
        if (!PairingCodeManager.issueInvite(connectionManager.getUsbPort(), bluetoothService)) {
            onDispatchFailed(true);
        }
    }

    private void onCancelInviteClicked() {
        if (!inviteActive) {
            return;
        }
        // The link was released for the handover, so sub 0x0B needs it back first.
        withLink(this::sendCancelInvite);
    }

    /**
     * Send sub 0x0B. Kept separate from the click handler because the transport-recovery retry
     * re-runs it: a retry must not depend on the panel still showing the code (the state probe
     * may already have cleared it, which used to leave the progress row stuck on "Cancelling…").
     */
    private void sendCancelInvite() {
        if (!isTransportReady()) {
            showInviteError(getString(R.string.pairing_invite_error_disconnected));
            return;
        }
        hideInviteError();
        showProgress(getString(R.string.pairing_invite_cancelling));
        pendingRequest = REQ_INVITE_CANCEL;
        startTimeout(ackTimeout(WRITE_TIMEOUT_MS));
        if (!PairingCodeManager.cancelInvite(connectionManager.getUsbPort(), bluetoothService)) {
            onDispatchFailed(true);
        }
    }

    private void onInviteIssued(@Nullable PairingCodeManager.InviteCode invite) {
        hideProgress();
        if (invite == null) {
            // The frame reached us but the payload did not parse as status + code + TTL.
            showInviteError(getString(R.string.pairing_invite_error_invalid));
            return;
        }
        hideInviteError();
        inviteActive = true;
        inviteCode = invite.code;
        int ttl = invite.ttlSeconds > 0
                ? invite.ttlSeconds : PairingCodeManager.DEFAULT_INVITE_TTL_SECONDS;
        inviteDeadlineMs = System.currentTimeMillis() + ttl * 1000L;
        // Outlive this Fragment: reopening the sheet must show the same digits, not "------".
        PairingCodeManager.rememberInvite(inviteDeviceKey(), inviteCode, inviteDeadlineMs);
        updateInviteDisplay();
        startInviteTicker();
        releaseLinkForHandover();
    }

    /**
     * Drop this phone's BLE link so the invite window is actually usable. While the previous
     * owner keeps the GATT connection the device stays occupied: the newcomer either cannot see
     * it or is asked for the permanent PIN, which rejects the invite code. The link stays down
     * until the code expires or is cancelled, because every reconnect path is suppressed while a
     * handover is pending.
     */
    private void releaseLinkForHandover() {
        if (connectionManager == null || connectionManager.getUsbPort() != null) {
            return; // USB session: the radio is not contended.
        }
        if (bluetoothService == null || !bluetoothService.isConnected()) {
            return;
        }
        // Dropped immediately, not after a delay: the sheet is usually dismissed right after the
        // code is copied, and a pending UI callback would be cancelled with the view. The digits
        // are remembered separately, so reopening the sheet still shows them.
        bluetoothService.disconnect();
        linkReleasedForHandover = true;
        setInviteNotice(getString(R.string.pairing_invite_link_released));
    }

    /**
     * The handover is over: this panel was the one that let the radio go, so it takes it back.
     * Only reached while the panel is still up (expiry, cancel, or the code turning inactive),
     * which is exactly when the user is looking at the sheet and expects the link to return.
     */
    private void restoreLinkAfterHandover() {
        if (!linkReleasedForHandover) {
            return;
        }
        linkReleasedForHandover = false;
        if (bluetoothService == null || bluetoothService.isConnected()
                || connectionManager == null || connectionManager.getUsbPort() != null) {
            return;
        }
        RxBleDevice device = connectionManager.getBleDevice();
        if (device == null) {
            return;
        }
        Log.i(TAG, "Invite finished, taking the BLE link back");
        PairingCodeManager.allowLinkReclaim(LINK_RECLAIM_WINDOW_MS);
        bluetoothService.connectToDevice(device);
    }

    /**
     * Run {@code action} once the device can take a frame. Releasing the link for a handover takes
     * the radio down on purpose, but the panel must still be able to cancel the code or issue a
     * fresh one: those taps reclaim the link first instead of failing with "disconnected".
     */
    private void withLink(Runnable action) {
        if (isTransportReady() || !isRecoverableBleSession()) {
            action.run();
            return;
        }
        RxBleDevice device = connectionManager.getBleDevice();
        PairingCodeManager.allowLinkReclaim(LINK_RECLAIM_WINDOW_MS);
        showProgress(getString(R.string.pairing_reconnecting));
        bluetoothService.connectToDevice(device);
        handler.postDelayed(() -> awaitLinkThen(action, LINK_RECLAIM_POLLS),
                LINK_RECLAIM_POLL_MS);
    }

    private void awaitLinkThen(Runnable action, int pollsLeft) {
        if (!isAdded()) {
            return;
        }
        if (isTransportReady()) {
            action.run();
            return;
        }
        if (pollsLeft <= 0) {
            hideProgress();
            showInviteError(getString(R.string.pairing_invite_error_disconnected));
            return;
        }
        handler.postDelayed(() -> awaitLinkThen(action, pollsLeft - 1), LINK_RECLAIM_POLL_MS);
    }

    /** True when a BLE link could be rebuilt: not USB, service up, and a device still known. */
    private boolean isRecoverableBleSession() {
        return connectionManager != null
                && connectionManager.getUsbPort() == null
                && connectionManager.getBleDevice() != null
                && bluetoothService != null;
    }

    private void onInviteCancelled() {
        hideProgress();
        hideInviteError();
        PairingCodeManager.forgetIssuedInvite();
        setInviteIdle();
        restoreLinkAfterHandover();
        setInviteNotice(getString(R.string.pairing_invite_cancelled));
    }

    private void onInviteStatusRead(@Nullable PairingCodeManager.InviteStatus status) {
        silentInviteProbe = false;
        hideProgress();
        if (status == null) {
            // Unparsable reply: the probe told us nothing, so keep whatever the panel shows
            // instead of making a possibly live code look cancelled.
            return;
        }
        if (!status.active || status.remainingSeconds <= 0) {
            // Consumed, expired or cancelled on the device while we were still showing it.
            boolean wasShowing = inviteActive;
            PairingCodeManager.forgetIssuedInvite();
            setInviteIdle();
            // The code is gone, so the handover is over and this phone may hold the link again.
            restoreLinkAfterHandover();
            if (wasShowing) {
                setInviteNotice(getString(R.string.pairing_invite_expired));
            }
            return;
        }
        // Keep the digits when this session issued them: the firmware only sends the code once.
        inviteActive = true;
        inviteDeadlineMs = System.currentTimeMillis() + status.remainingSeconds * 1000L;
        PairingCodeManager.rememberInvite(inviteDeviceKey(), inviteCode, inviteDeadlineMs);
        updateInviteDisplay();
        startInviteTicker();
    }

    private void onInviteExpired() {
        // Expiry closes the share window on the device too; there is nothing left to cancel.
        PairingCodeManager.forgetIssuedInvite();
        setInviteIdle();
        restoreLinkAfterHandover();
        setInviteNotice(getString(R.string.pairing_invite_expired));
    }

    /** Bring back the code this process issued, so dismissing the sheet no longer hides it. */
    private void restoreIssuedInvite() {
        PairingCodeManager.IssuedInvite remembered =
                PairingCodeManager.getIssuedInvite(inviteDeviceKey());
        if (remembered == null) {
            return;
        }
        inviteActive = true;
        inviteCode = remembered.code;
        inviteDeadlineMs = remembered.deadlineMs;
        // Refresh the UI so the restored digits and countdown are visible immediately; without
        // this the panel would show stale idle state until the next call happens to repaint.
        updateInviteDisplay();
        startInviteTicker();
    }

    /**
     * Fall back to the locally remembered invite after a failed status probe. Old firmware that
     * cannot answer sub 0x0C used to make the panel drop a code the device still accepted.
     */
    private void revertToIssuedInvite() {
        PairingCodeManager.IssuedInvite remembered =
                PairingCodeManager.getIssuedInvite(inviteDeviceKey());
        if (remembered == null) {
            setInviteIdle();
            return;
        }
        inviteActive = true;
        inviteCode = remembered.code;
        inviteDeadlineMs = remembered.deadlineMs;
        updateInviteDisplay();
        startInviteTicker();
    }

    private void setInviteIdle() {
        inviteActive = false;
        inviteCode = null;
        inviteDeadlineMs = 0L;
        handler.removeCallbacks(inviteTicker);
        updateInviteDisplay();
    }

    /**
     * Identifies the device the code belongs to. A remembered code must never surface on another
     * device's panel; USB-only sessions have no stable address and stay on a single device anyway.
     */
    private String inviteDeviceKey() {
        RxBleDevice device = connectionManager != null ? connectionManager.getBleDevice() : null;
        return device != null ? device.getMacAddress() : null;
    }

    /**
     * Best-effort display name for the current device.
     * Prefers the cached name from ConnectionManager, falls back to the live BLE device's name.
     */
    private String getDeviceDisplayName() {
        if (connectionManager != null) {
            String cached = connectionManager.getLastBleDeviceName();
            if (cached != null && !cached.isEmpty()) {
                return cached;
            }
        }
        RxBleDevice device = connectionManager != null ? connectionManager.getBleDevice() : null;
        if (device != null && device.getName() != null && !device.getName().isEmpty()) {
            return device.getName();
        }
        return getString(R.string.settings_device_status_unknown);
    }

    private void startInviteTicker() {
        handler.removeCallbacks(inviteTicker);
        handler.postDelayed(inviteTicker, 1000L);
    }

    private void setInviteNotice(@Nullable String message) {
        if (inviteNoticeText == null) {
            return;
        }
        if (message == null) {
            inviteNoticeText.setVisibility(View.GONE);
        } else {
            inviteNoticeText.setText(message);
            inviteNoticeText.setVisibility(View.VISIBLE);
        }
    }

    private void updateInviteDisplay() {
        if (inviteIssueButton == null) {
            return;
        }
        inviteIssueButton.setVisibility(inviteActive ? View.GONE : View.VISIBLE);
        inviteIssueButton.setEnabled(!waitingForResponse);
        inviteActiveGroup.setVisibility(inviteActive ? View.VISIBLE : View.GONE);
        if (!inviteActive) {
            return;
        }
        boolean codeKnown = inviteCode != null;
        inviteCodeText.setText(codeKnown ? inviteCode : getString(R.string.pairing_invite_unknown));
        inviteExpiresText.setText(inviteExpiryLabel());
        inviteExpiresText.setTextColor(requireContext().getColor(
                inviteRemainingMs() <= INVITE_URGENT_REMAINING_MS
                        ? R.color.pairing_destructive
                        : R.color.text_secondary));
        inviteStatusRow.setVisibility(codeKnown ? View.VISIBLE : View.GONE);
        setRowEnabled(inviteCopyRow, codeKnown && !waitingForResponse);
        setRowEnabled(inviteShareRow, codeKnown && !waitingForResponse);
        setRowEnabled(inviteCancelButton, !waitingForResponse);
    }

    private long inviteRemainingMs() {
        return inviteDeadlineMs - System.currentTimeMillis();
    }

    private String inviteExpiryLabel() {
        return getString(R.string.pairing_invite_expires_at_remaining,
                formatInviteClock(inviteDeadlineMs), formatInviteRemaining(inviteRemainingMs()));
    }

    private void showInviteError(String message) {
        hideProgress();
        if (inviteErrorText == null) {
            return;
        }
        inviteErrorText.setText(message);
        inviteErrorText.setVisibility(View.VISIBLE);
    }

    private void hideInviteError() {
        if (inviteErrorText != null) {
            inviteErrorText.setVisibility(View.GONE);
        }
    }

    /**
     * Build the inline rejection text. Only 0xE3 means "no invite support in this firmware";
     * anything else is a refusal whose status code is worth showing, and a pairing limit of 1
     * is the most common reason the firmware refuses even when the feature exists.
     */
    private String inviteRejectionText(int status) {
        if (status == PairingCodeManager.ERROR_UNSUPPORTED) {
            return getString(R.string.pairing_invite_unsupported);
        }
        String text = getString(R.string.pairing_invite_rejected,
                String.format("0x%02X", status));
        if (slotLimit > 0 && slotLimit < 2) {
            text += " " + getString(R.string.pairing_invite_needs_two_slots, slotLimit);
        } else if (bondCount > 0 && bondCount >= slotLimit) {
            // The device has no free record for the newcomer, so the invite would be unusable.
            text += " " + getString(R.string.pairing_bonds_over_limit, bondCount, slotLimit);
        }
        return text;
    }

    private String formatInviteClock(long deadlineMs) {
        boolean is24Hour = android.text.format.DateFormat.is24HourFormat(requireContext());
        java.text.SimpleDateFormat format = new java.text.SimpleDateFormat(
                is24Hour ? "HH:mm:ss" : "h:mm:ss a", java.util.Locale.getDefault());
        return format.format(new java.util.Date(deadlineMs));
    }

    private static String formatInviteRemaining(long remainingMs) {
        long seconds = Math.max(0L, remainingMs / 1000L);
        return String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60L, seconds % 60L);
    }

    private void copyInviteCode() {
        if (inviteCode == null) {
            return;
        }
        ClipboardManager clipboard =
                (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText(
                getString(R.string.pairing_invite_share_subject), inviteCode));
        UiToastLimiter.show(requireContext(), "pairing_invite_copied",
                getString(R.string.pairing_invite_copied), android.widget.Toast.LENGTH_SHORT, 1800);
    }

    private void shareInviteCode() {
        if (inviteCode == null) {
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.pairing_invite_share_subject));
        send.putExtra(Intent.EXTRA_TEXT,
                getString(R.string.pairing_invite_share_text, inviteCode));
        try {
            startActivity(Intent.createChooser(send,
                    getString(R.string.pairing_invite_share)));
        } catch (android.content.ActivityNotFoundException e) {
            Log.w(TAG, "No activity to share the invite code: " + e.getMessage());
        }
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

    /** True when the live link is the USB serial channel rather than BLE. */
    private boolean isUsbSession() {
        return connectionManager != null && connectionManager.getUsbPort() != null;
    }

    /** USB answers nothing, so waiting 3-5 s there only delays the inevitable. */
    private long ackTimeout(long timeoutMs) {
        return isUsbSession() ? Math.min(timeoutMs, USB_SILENT_ACK_MS) : timeoutMs;
    }

    /**
     * Apply "silence after a USB write" as success. Reads never get that far: they are skipped on
     * USB, and issuing an invite is refused because its digits live in the reply.
     *
     * @return true when the request was resolved by the silence itself
     */
    private boolean applyUsbSilence(int request) {
        switch (request) {
            case REQ_SET_PIN:
                Log.i(TAG, "USB write unanswered, treating set-PIN as applied");
                onPinSaved();
                return true;
            case REQ_ERASE:
                Log.i(TAG, "USB write unanswered, treating erase as applied");
                onPairingReset();
                return true;
            case REQ_SET_SLOT:
                Log.i(TAG, "USB write unanswered, treating slot limit as applied");
                onSlotLimitRaised();
                return true;
            case REQ_INVITE_CANCEL:
                Log.i(TAG, "USB write unanswered, treating invite cancel as applied");
                onInviteCancelled();
                return true;
            default:
                return false;
        }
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
        updatePinValidation();
        updateRaiseSlotLimitButton();
    }

    /**
     * The limit bump is deliberately hidden unless it can work: iOS cannot offer it at all,
     * and the firmware rejects sub 0x05 on a BLE link with 0xE5.
     */
    private void updateRaiseSlotLimitButton() {
        if (raiseSlotLimitButton == null) {
            return;
        }
        boolean usbSession = connectionManager != null && connectionManager.getUsbPort() != null;
        // slotLimit is 0 when it could not be read (always the case on USB), which is exactly when
        // the repair button matters most: raising the limit is the USB-only command.
        boolean canRaise = usbSession && (slotLimit == 0 || slotLimit < 2);
        raiseSlotLimitButton.setVisibility(canRaise ? View.VISIBLE : View.GONE);
        raiseSlotLimitButton.setEnabled(!waitingForResponse);
    }

    /** Live PIN validation, inline under the fields the way the iOS sheet shows it. */
    private void updatePinValidation() {
        if (pinErrorText == null || newPinEdit == null || confirmPinEdit == null) {
            return;
        }
        String newPin = getText(newPinEdit);
        String confirmPin = getText(confirmPinEdit);
        if (newPin.isEmpty() && confirmPin.isEmpty()) {
            hidePinError();
        } else if (!PairingCodeManager.isValidPin(newPin)) {
            showPinError(R.string.pairing_pin_invalid);
        } else if (!newPin.equals(confirmPin)) {
            showPinError(R.string.pairing_pin_mismatch);
        } else {
            hidePinError();
        }
    }

    private void showPinError(int messageRes) {
        if (pinErrorText == null) {
            return;
        }
        pinErrorText.setText(messageRes);
        pinErrorText.setVisibility(View.VISIBLE);
    }

    private void hidePinError() {
        if (pinErrorText != null) {
            pinErrorText.setVisibility(View.GONE);
        }
    }

    private void showPinCopied() {
        if (pinCopiedRow == null) {
            return;
        }
        pinCopiedRow.setVisibility(View.VISIBLE);
        handler.removeCallbacks(pinCopiedHider);
        handler.postDelayed(pinCopiedHider, 3000L);
    }

    private void showPinSaved() {
        if (pinSavedRow == null) {
            return;
        }
        pinSavedRow.setVisibility(View.VISIBLE);
        handler.removeCallbacks(pinSavedHider);
        handler.postDelayed(pinSavedHider, 4000L);
    }

    private void hidePinMessages() {
        handler.removeCallbacks(pinCopiedHider);
        handler.removeCallbacks(pinSavedHider);
        if (pinCopiedRow != null) {
            pinCopiedRow.setVisibility(View.GONE);
        }
        if (pinSavedRow != null) {
            pinSavedRow.setVisibility(View.GONE);
        }
    }

    private void showUnsupportedNotice() {
        // Firmware doesn't support the pairing/security command (0xE3).
        // Show the notice banner and hide the main content that requires firmware support.
        if (unsupportedNotice != null) {
            unsupportedNotice.setVisibility(View.VISIBLE);
        }
        if (mainScroll != null) {
            mainScroll.setVisibility(View.GONE);
        }
        if (erasedScroll != null) {
            erasedScroll.setVisibility(View.GONE);
        }
        if (forgottenScroll != null) {
            forgottenScroll.setVisibility(View.GONE);
        }
        // Also show a brief toast to inform the user.
        if (isAdded()) {
            UiToastLimiter.show(requireContext(), "pairing_unsupported",
                    getString(R.string.pairing_unsupported_firmware),
                    android.widget.Toast.LENGTH_LONG, 4000);
        }
    }

    private void showStatusUnknown() {
        pairedPhonesText.setText(R.string.pairing_paired_phones_unknown);
        // The count is unknown too: a stale value must not drive the invite rejection text.
        bondCount = 0;
        if (slotWarningText != null) {
            // A bare dash reads like "zero phones"; say that the table could not be read.
            slotWarningText.setText(isUsbSession()
                    ? R.string.pairing_usb_no_readback
                    : R.string.pairing_status_unknown_hint);
            slotWarningRow.setVisibility(View.VISIBLE);
        }
        updateRaiseSlotLimitButton();
    }

    private void showProgress(String message) {
        waitingForResponse = true;
        operationInProgress = true;
        updateDialogCancelable();
        // Any explicit request supersedes the silent invite probe, including its quiet failures.
        silentInviteProbe = false;
        progressText.setText(message);
        progressText.setVisibility(View.VISIBLE);
        progressBar.setVisibility(View.VISIBLE);
        hideError();
        hideInviteError();
        hideRetryButton();
        saveButton.setEnabled(false);
        resetButton.setEnabled(false);
        if (forgetButton != null) {
            forgetButton.setEnabled(false);
        }
        updateRaiseSlotLimitButton();
        updateInviteDisplay();
    }

    private void hideProgress() {
        waitingForResponse = false;
        operationInProgress = false;
        updateDialogCancelable();
        progressBar.setVisibility(View.GONE);
        progressText.setVisibility(View.GONE);
        resetButton.setEnabled(true);
        if (forgetButton != null) {
            forgetButton.setEnabled(true);
        }
        updateSaveButtonState();
        updateInviteDisplay();
    }

    private void hideRetryButton() {
        retryRequest = REQ_NONE;
        if (retryButton != null) {
            retryButton.setVisibility(View.GONE);
        }
    }

    private void showError(String message) {
        showError(message, false);
    }

    /**
     * Show an error message. When {@code showRetry} is true, also show a Retry button
     * so the user can re-fetch the status/PIN without closing and reopening the panel.
     */
    private void showError(String message, boolean showRetry) {
        waitingForResponse = false;
        operationInProgress = false;
        updateDialogCancelable();
        progressBar.setVisibility(View.GONE);
        progressText.setVisibility(View.GONE);
        resetButton.setEnabled(true);
        if (forgetButton != null) {
            forgetButton.setEnabled(true);
        }
        errorText.setText(message);
        errorText.setVisibility(View.VISIBLE);
        if (retryButton != null) {
            retryButton.setVisibility(showRetry ? View.VISIBLE : View.GONE);
        }
        updateSaveButtonState();
        updateInviteDisplay();
    }

    private void hideError() {
        if (errorText != null) {
            errorText.setVisibility(View.GONE);
        }
        hideRetryButton();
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
        boolean silent = silentInviteProbe;
        Log.w(TAG, "No response for request " + timedOut + " within timeout");
        if (isUsbSession() && applyUsbSilence(timedOut)) {
            return;
        }
        if (!silent && attemptTransportRecovery(timedOut)) {
            return;
        }
        pendingRequest = REQ_NONE;
        silentInviteProbe = false;
        waitingForResponse = false;
        hideProgress();
        if (silent) {
            // Older firmware never answers the invite probe: keep the code this process issued
            // instead of blanking a code the device may still accept.
            if (timedOut == REQ_STATUS) {
                showStatusUnknown();
            }
            revertToIssuedInvite();
            return;
        }
        if (timedOut == REQ_INVITE_ISSUE || timedOut == REQ_INVITE_CANCEL) {
            showInviteError(getString(isTransportReady()
                    ? R.string.pairing_invite_error_no_response
                    : R.string.pairing_invite_error_disconnected));
            return;
        }
        if (timedOut == REQ_STATUS) {
            // The bond table could not be read: show the "unknown" inline hint in the panel
            // rather than a generic error toast, which would be redundant and confusing.
            showStatusUnknown();
            // Offer a retry so the user does not have to close and reopen the panel.
            retryRequest = REQ_STATUS;
            if (retryButton != null) {
                retryButton.setVisibility(View.VISIBLE);
            }
        } else if (timedOut == REQ_PIN) {
            // PIN fetch failed: show error with retry button.
            retryRequest = REQ_PIN;
            showError(getString(R.string.pairing_error_no_response), true);
        } else {
            showError(getString(R.string.pairing_error_no_response));
        }
        if (timedOut == REQ_PIN) {
            // The on-open chain is PIN -> bond status -> invite probe. A PIN that never answers
            // must not hide the bond table: status is what the invite guard reads.
            fetchStatus();
        } else if (timedOut == REQ_STATUS) {
            fetchInviteStatus();
        }
    }

    /**
     * Retry the request that timed out. Only the PIN read and the bond status show the button, and
     * the two are different commands, so the failed request is remembered instead of assumed.
     */
    private void onRetryClicked() {
        int request = retryRequest;
        hideRetryButton();
        hideError();
        if (!isTransportReady()) {
            showError(getString(R.string.pairing_error_not_connected));
            return;
        }
        dispatchRequest(request);
    }

    /**
     * The frame never left the app (no usable transport). Report an honest disconnect instead
     * of waiting out a timeout that cannot be satisfied.
     */
    private void onDispatchFailed(boolean invite) {
        finishPendingRequest();
        hideProgress();
        if (invite) {
            showInviteError(getString(R.string.pairing_invite_error_disconnected));
        } else {
            showError(getString(R.string.pairing_error_not_connected));
        }
    }

    /**
     * The link claims to be connected but nothing comes back. Rebuild it (new GATT, new
     * encryption) and retry the request, so a zombie link no longer requires an app restart.
     * Writes are not retried: their side effects are the user's to repeat.
     */
    private boolean attemptTransportRecovery(int request) {
        if (request == REQ_SET_PIN || request == REQ_ERASE || request == REQ_SET_SLOT) {
            return false;
        }
        if (connectionManager == null || bluetoothService == null) {
            return false;
        }
        if (connectionManager.getUsbPort() != null) {
            // USB failure is a different animal: the panel cannot reopen the port, so the
            // user has to replug the cable (ConnectionManager now reports that honestly).
            return false;
        }
        if (!bluetoothService.isConnected()) {
            return false;
        }
        if (System.currentTimeMillis() - lastTransportRecoveryMs < RECOVERY_GUARD_MS) {
            return false;
        }
        if (!bluetoothService.reconnectNow()) {
            return false;
        }
        lastTransportRecoveryMs = System.currentTimeMillis();
        Log.w(TAG, "Transport looks alive but silent, rebuilding the BLE link and retrying "
                + request);
        finishPendingRequest();
        silentInviteProbe = false;
        showProgress(getString(R.string.pairing_reconnecting));
        handler.postDelayed(() -> retryRequestWhenReady(request, RECOVERY_READY_POLLS),
                RECOVERY_DELAY_MS);
        return true;
    }

    /** Wait for the rebuilt link to report CONNECTED, then resend the same request once. */
    private void retryRequestWhenReady(int request, int pollsLeft) {
        if (!isAdded()) {
            return;
        }
        if (!isTransportReady()) {
            if (pollsLeft <= 0) {
                hideProgress();
                if (request == REQ_INVITE_ISSUE || request == REQ_INVITE_CANCEL) {
                    showInviteError(getString(R.string.pairing_invite_error_disconnected));
                } else {
                    showError(getString(R.string.pairing_error_not_connected));
                }
                return;
            }
            handler.postDelayed(() -> retryRequestWhenReady(request, pollsLeft - 1),
                    RECOVERY_READY_POLL_MS);
            return;
        }
        dispatchRequest(request);
    }

    private void dispatchRequest(int request) {
        switch (request) {
            case REQ_PIN:
                fetchPin();
                break;
            case REQ_STATUS:
                fetchStatus();
                break;
            case REQ_INVITE_ISSUE:
                onIssueInviteClicked();
                break;
            case REQ_INVITE_CANCEL:
                sendCancelInvite();
                break;
            default:
                hideProgress();
                break;
        }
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