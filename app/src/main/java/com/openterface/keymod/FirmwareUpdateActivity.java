package com.openterface.keymod;

import android.content.Intent;
import android.content.res.Configuration;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.openterface.keymod.ota.OtaBusy;
import com.openterface.keymod.ota.OtaException;
import com.openterface.keymod.ota.OtaHeader;
import com.openterface.keymod.ota.OtaInfo;
import com.openterface.keymod.ota.OtaManager;
import com.openterface.keymod.ota.OtaProtocol;
import com.openterface.keymod.ota.OtaSession;
import com.polidea.rxandroidble2.RxBleDevice;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Firmware Update screen (KeyMod signed OTA).
 *
 * <p>The app is only the transport: it sends the selected .ota package byte-for-byte to the
 * device with CH9329 commands 0x40..0x44 (INFO / START / DATA / APPLY / ABORT) over the current
 * USB serial or BLE link. The device APP writes STAGING and the device BOOT verifies the
 * Ed25519 signature after reset. The app never verifies signatures or decompresses payloads;
 * it only reads the 64-byte header for local pre-flight checks and progress / error reporting.
 */
public class FirmwareUpdateActivity extends AppCompatActivity {

    private static final String TAG = "FirmwareUpdate";

    /** Refuse to load absurdly large files into memory (valid packages are < 160 KB). */
    private static final int MAX_PACKAGE_BYTES = 4 * 1024 * 1024;
    private static final long PROGRESS_UI_MIN_INTERVAL_MS = 100;

    private enum Transport { NONE, USB, BLE }

    private ExecutorService ioExecutor;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private MaterialButton refreshButton;
    private MaterialButton chooseButton;
    private MaterialButton startButton;
    private MaterialButton cancelButton;
    private TextView connectionText;
    private TextView deviceInfoText;
    private TextView fileNameText;
    private TextView packageInfoText;
    private TextView preflightText;
    private MaterialCardView progressCard;
    private TextView phaseText;
    private LinearProgressIndicator progressBar;
    private TextView progressText;
    private TextView resultText;

    @Nullable private OtaInfo deviceInfo;
    @Nullable private byte[] packageBytes;
    @Nullable private OtaHeader packageHeader;
    @Nullable private String packageFileName;

    private volatile boolean busy;
    private volatile boolean queryInFlight;
    @Nullable private volatile UploadCancel currentCancel;

    // Throttled progress state written by the I/O thread, read on the main thread.
    private volatile long lastProgressSent;
    private volatile long lastProgressTotal;
    private volatile long lastProgressElapsedMs;
    private long lastProgressUiPostMs;

    private final ActivityResultLauncher<String[]> openPackageLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    loadPackage(uri);
                }
            });

    private static final class UploadCancel implements OtaSession.CancelToken {
        private final AtomicBoolean cancelled = new AtomicBoolean(false);

        void cancel() {
            cancelled.set(true);
        }

        @Override
        public boolean isCancelled() {
            return cancelled.get();
        }
    }

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        AppLocaleManager.applyPersistedLocales(this);
        ThemeManager.applyTheme(this);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_firmware_update);
        setupWindowInsets();
        applyNonImmersiveSystemBars();

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        ioExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "FirmwareUpdateIo");
            t.setDaemon(true);
            return t;
        });

        connectionText = findViewById(R.id.fw_connection_text);
        deviceInfoText = findViewById(R.id.fw_device_info_text);
        refreshButton = findViewById(R.id.fw_refresh_button);
        chooseButton = findViewById(R.id.fw_choose_button);
        startButton = findViewById(R.id.fw_start_button);
        cancelButton = findViewById(R.id.fw_cancel_button);
        fileNameText = findViewById(R.id.fw_file_name_text);
        packageInfoText = findViewById(R.id.fw_package_info_text);
        preflightText = findViewById(R.id.fw_preflight_text);
        progressCard = findViewById(R.id.fw_progress_card);
        phaseText = findViewById(R.id.fw_phase_text);
        progressBar = findViewById(R.id.fw_progress_bar);
        progressText = findViewById(R.id.fw_progress_text);
        resultText = findViewById(R.id.fw_result_text);

        refreshButton.setOnClickListener(v -> {
            if (!busy) {
                refreshDeviceInfo(false);
            }
        });
        chooseButton.setOnClickListener(v -> {
            if (!busy) {
                openPackagePicker();
            }
        });
        startButton.setOnClickListener(v -> startUpload());
        cancelButton.setOnClickListener(v -> requestCancel());

        updateUiState();
        refreshDeviceInfo(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyNonImmersiveSystemBars();
        if (!busy && !queryInFlight && deviceInfo == null) {
            refreshDeviceInfo(false);
        }
    }

    @Override
    protected void onDestroy() {
        UploadCancel cancel = currentCancel;
        if (cancel != null) {
            cancel.cancel();
        }
        if (ioExecutor != null) {
            ioExecutor.shutdownNow();
        }
        super.onDestroy();
    }

    // ---------------------------------------------------------------- chrome

    private void setupWindowInsets() {
        View root = findViewById(R.id.firmware_update_root);
        if (root == null) {
            return;
        }
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    private void applyNonImmersiveSystemBars() {
        if (Build.VERSION.SDK_INT < 35) {
            int bg = ContextCompat.getColor(this, R.color.background_light);
            getWindow().setStatusBarColor(bg);
            getWindow().setNavigationBarColor(bg);
        }
        View decor = getWindow().getDecorView();
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), decor);
        controller.show(WindowInsetsCompat.Type.systemBars());
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        controller.setAppearanceLightStatusBars(!night);
        controller.setAppearanceLightNavigationBars(!night);
    }

    // ---------------------------------------------------------------- device info

    @Nullable
    private ConnectionManager getConnectionManager() {
        return MainActivity.getStaticConnectionManager();
    }

    @Nullable
    private BluetoothService getBluetoothService() {
        return MainActivity.getStaticBluetoothService();
    }

    private Transport detectTransport() {
        if (OtaManager.isUsbReady(getConnectionManager())) {
            return Transport.USB;
        }
        if (OtaManager.isBleReady(getBluetoothService())) {
            return Transport.BLE;
        }
        return Transport.NONE;
    }

    private void refreshDeviceInfo(final boolean silent) {
        if (busy || queryInFlight) {
            return;
        }
        final Transport t = detectTransport();
        updateConnectionUi(t);
        if (t == Transport.NONE) {
            deviceInfo = null;
            deviceInfoText.setText(R.string.fw_device_not_connected);
            updateUiState();
            return;
        }
        queryInFlight = true;
        deviceInfoText.setText(R.string.fw_device_connecting);
        if (!silent) {
            updateUiState();
        }
        final ConnectionManager cm = getConnectionManager();
        final BluetoothService bleService = getBluetoothService();
        final RxBleDevice bleDevice = bleService != null ? bleService.getConnectedDevice() : null;
        ioExecutor.execute(() -> {
            OtaInfo info = null;
            OtaException error = null;
            try {
                if (t == Transport.USB && cm != null) {
                    info = OtaManager.queryUsbInfo(getApplicationContext(), cm);
                } else if (t == Transport.BLE && bleService != null) {
                    info = OtaManager.queryBleInfo(bleService, bleDevice);
                } else {
                    throw new OtaException(OtaException.LOCAL_TRANSPORT, "Connection is not ready");
                }
                if (!info.isValidDevice()) {
                    error = new OtaException(OtaProtocol.STATUS_ERR_PARAM,
                            getString(R.string.fw_error_device_invalid));
                    info = null;
                }
            } catch (OtaException e) {
                error = e;
            } catch (RuntimeException e) {
                error = new OtaException(OtaException.LOCAL_TRANSPORT,
                        String.valueOf(e.getMessage()), e);
            }
            final OtaInfo finalInfo = info;
            final OtaException finalError = error;
            mainHandler.post(() -> {
                if (isDestroyed()) {
                    return;
                }
                queryInFlight = false;
                if (finalInfo != null) {
                    deviceInfo = finalInfo;
                    deviceInfoText.setText(getString(R.string.fw_device_info,
                            finalInfo.hwId, finalInfo.installedVersion, finalInfo.rollbackFloor));
                    if (!silent) {
                        clearResult();
                    }
                } else {
                    deviceInfo = null;
                    String detail = finalError != null && finalError.getMessage() != null
                            ? finalError.getMessage() : "";
                    deviceInfoText.setText(getString(R.string.fw_error_device_info, detail));
                    if (!silent && packageBytes != null && finalError != null
                            && finalError.status == OtaException.LOCAL_SECURITY) {
                        showResult(getString(R.string.fw_result_failed,
                                getString(R.string.fw_error_security)));
                    }
                }
                refreshPackageViews();
                updateUiState();
            });
        });
    }

    private void updateConnectionUi(Transport t) {
        if (t == Transport.USB) {
            connectionText.setText(R.string.fw_connection_usb);
        } else if (t == Transport.BLE) {
            connectionText.setText(R.string.fw_connection_ble);
        } else {
            connectionText.setText(R.string.fw_connection_none);
        }
    }

    // ---------------------------------------------------------------- package

    private void openPackagePicker() {
        try {
            openPackageLauncher.launch(new String[]{"*/*"});
        } catch (RuntimeException e) {
            Log.w(TAG, "No document picker available: " + e.getMessage());
            showResult(getString(R.string.fw_result_failed,
                    String.valueOf(e.getMessage())));
        }
    }

    private void loadPackage(final Uri uri) {
        final String name = queryDisplayName(uri);
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (RuntimeException ignored) {
            // Not all providers grant persistable permissions; reading once is enough.
        }
        clearResult();
        final ConnectionManager cm = getConnectionManager();
        final BluetoothService bleService = getBluetoothService();
        final String displayName = name != null ? name : uri.getLastPathSegment();
        ioExecutor.execute(() -> {
            byte[] bytes = null;
            String readError = null;
            try {
                bytes = readAllBytes(uri);
            } catch (IOException | RuntimeException e) {
                readError = String.valueOf(e.getMessage());
            }
            final byte[] finalBytes = bytes;
            final String finalReadError = readError;
            mainHandler.post(() -> {
                if (isDestroyed()) {
                    return;
                }
                packageBytes = null;
                packageHeader = null;
                packageFileName = displayName;
                fileNameText.setText(displayName != null ? displayName : getString(R.string.fw_no_package));
                if (finalBytes == null) {
                    packageInfoText.setVisibility(View.GONE);
                    preflightText.setText(getString(R.string.fw_read_package_failed,
                            finalReadError != null ? finalReadError : ""));
                    preflightText.setTextColor(ContextCompat.getColor(this,
                            R.color.settings_error_text));
                    updateUiState();
                    return;
                }
                OtaHeader header = null;
                String parseError = null;
                try {
                    header = OtaHeader.parse(finalBytes);
                } catch (OtaException e) {
                    parseError = e.getMessage();
                }
                if (header == null) {
                    packageInfoText.setVisibility(View.GONE);
                    preflightText.setText(getString(R.string.fw_invalid_package,
                            parseError != null ? parseError : ""));
                    preflightText.setTextColor(ContextCompat.getColor(this,
                            R.color.settings_error_text));
                    updateUiState();
                    return;
                }
                packageBytes = finalBytes;
                packageHeader = header;
                packageInfoText.setVisibility(View.VISIBLE);
                packageInfoText.setText(getString(R.string.fw_package_info,
                        header.fwVersion,
                        header.hwId,
                        header.rawSize,
                        header.compSize,
                        finalBytes.length,
                        header.expectedPackageSize(),
                        getString(header.isSignedFlag() ? R.string.fw_signed_yes : R.string.fw_signed_no)));
                refreshPackageViews();
                updateUiState();
            });
        });
    }

    @Nullable
    private String queryDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    return c.getString(idx);
                }
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    private byte[] readAllBytes(Uri uri) throws IOException {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("Input stream unavailable");
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                if (out.size() > MAX_PACKAGE_BYTES) {
                    throw new IOException("File is too large to be a firmware package");
                }
            }
            return out.toByteArray();
        }
    }

    /** Returns STATUS_OK, -1 (no package) or -2 (device info not available yet). */
    private int computePreflight() {
        if (packageBytes == null || packageHeader == null) {
            return -1;
        }
        if (deviceInfo == null) {
            return -2;
        }
        return packageHeader.validateAgainst(deviceInfo, packageBytes.length);
    }

    private void refreshPackageViews() {
        int check = computePreflight();
        if (check == -1) {
            preflightText.setText(R.string.fw_preflight_idle);
            preflightText.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        } else if (check == -2) {
            preflightText.setText(R.string.fw_preflight_idle);
            preflightText.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        } else if (check == OtaProtocol.STATUS_OK) {
            preflightText.setText(R.string.fw_preflight_ok);
            preflightText.setTextColor(ContextCompat.getColor(this, R.color.connected));
        } else {
            preflightText.setText(getString(R.string.fw_preflight_failed, describePreflightProblem(check)));
            preflightText.setTextColor(ContextCompat.getColor(this, R.color.settings_error_text));
        }
    }

    private String describePreflightProblem(int code) {
        switch (code) {
            case OtaProtocol.STATUS_ERR_HDR:
                return getString(R.string.fw_error_hdr);
            case OtaProtocol.STATUS_ERR_HW:
                return getString(R.string.fw_error_hw);
            case OtaProtocol.STATUS_ERR_ROLLBACK:
                return getString(R.string.fw_error_rollback);
            case OtaProtocol.STATUS_ERR_SIZE:
                return getString(R.string.fw_error_size);
            case OtaProtocol.STATUS_ERR_SIG:
                return getString(R.string.fw_error_unsigned);
            case OtaProtocol.STATUS_ERR_PARAM:
                return getString(R.string.fw_error_param);
            default:
                return getString(R.string.fw_error_generic, code & 0xFF);
        }
    }

    // ---------------------------------------------------------------- upload

    private void startUpload() {
        if (busy) {
            return;
        }
        if (packageBytes == null || packageHeader == null || deviceInfo == null) {
            return;
        }
        final int check = computePreflight();
        if (check != OtaProtocol.STATUS_OK) {
            showResult(getString(R.string.fw_result_failed, describePreflightProblem(check)));
            return;
        }
        final Transport t = detectTransport();
        if (t == Transport.NONE) {
            showResult(getString(R.string.fw_result_failed,
                    getString(R.string.fw_device_not_connected)));
            updateConnectionUi(Transport.NONE);
            return;
        }
        final byte[] pkg = packageBytes;
        final OtaInfo initialInfo = deviceInfo;
        final ConnectionManager cm = getConnectionManager();
        final BluetoothService bleService = getBluetoothService();
        final RxBleDevice bleDevice = bleService != null ? bleService.getConnectedDevice() : null;
        final UploadCancel cancel = new UploadCancel();
        currentCancel = cancel;
        busy = true;
        clearResult();
        progressCard.setVisibility(View.VISIBLE);
        phaseText.setText(R.string.fw_phase_query);
        progressBar.setProgress(0);
        progressText.setText(R.string.fw_progress_waiting);
        lastProgressSent = 0;
        lastProgressTotal = pkg.length;
        lastProgressElapsedMs = 0;
        lastProgressUiPostMs = 0;
        updateUiState();

        final OtaManager.SimpleListener listener = new OtaManager.SimpleListener() {
            @Override
            public void onPhase(String phase, String message) {
                if (isDestroyed()) {
                    return;
                }
                final int labelRes = phaseLabelRes(phase);
                mainHandler.post(() -> {
                    if (isDestroyed() || cancel.isCancelled() && !OtaSession.PHASE_ABORT_STALE.equals(phase)) {
                        return;
                    }
                    phaseText.setText(labelRes);
                });
            }

            @Override
            public void onProgress(long sent, long total, long elapsedMs) {
                lastProgressSent = sent;
                lastProgressTotal = total;
                lastProgressElapsedMs = elapsedMs;
                long now = System.currentTimeMillis();
                boolean boundary = sent <= 0 || sent >= total;
                if (!boundary && now - lastProgressUiPostMs < PROGRESS_UI_MIN_INTERVAL_MS) {
                    return;
                }
                lastProgressUiPostMs = now;
                mainHandler.post(FirmwareUpdateActivity.this::renderProgress);
            }
        };

        ioExecutor.execute(() -> {
            try {
                OtaManager.UploadOutcome outcome;
                if (t == Transport.USB) {
                    outcome = OtaManager.uploadUsb(getApplicationContext(), cm, pkg,
                            initialInfo, listener, cancel);
                } else {
                    outcome = OtaManager.uploadBle(bleService, bleDevice,
                            pkg, initialInfo, listener, cancel);
                }
                mainHandler.post(() -> onUploadFinished(outcome, null, cancel.isCancelled(), t));
            } catch (OtaException e) {
                mainHandler.post(() -> onUploadFinished(null, e, cancel.isCancelled() || e.isCancelled(), t));
            } catch (RuntimeException e) {
                OtaException wrapped = new OtaException(OtaException.LOCAL_TRANSPORT,
                        String.valueOf(e.getMessage()), e);
                mainHandler.post(() -> onUploadFinished(null, wrapped, cancel.isCancelled(), t));
            }
        });
    }

    private void requestCancel() {
        UploadCancel cancel = currentCancel;
        if (cancel != null && !cancel.isCancelled()) {
            cancel.cancel();
            phaseText.setText(R.string.fw_cancelling);
            cancelButton.setEnabled(false);
        }
    }

    private void renderProgress() {
        if (isDestroyed()) {
            return;
        }
        long sent = Math.max(0, lastProgressSent);
        long total = Math.max(1, lastProgressTotal);
        long elapsed = Math.max(0, lastProgressElapsedMs);
        int permille = (int) Math.min(1000, sent * 1000 / total);
        progressBar.setProgress(permille);
        int percent = (int) (sent * 100 / total);
        double speed = elapsed > 0 ? (sent * 1000.0 / elapsed) : 0.0;
        String rate = formatBytes((long) speed);
        String eta;
        if (speed > 1.0 && sent < total) {
            eta = formatSeconds((long) ((total - sent) / speed));
        } else if (sent >= total) {
            eta = formatSeconds(0);
        } else {
            eta = "--";
        }
        progressText.setText(getString(R.string.fw_progress_stats, percent,
                formatBytes(sent), formatBytes(total), rate, eta));
    }

    private void onUploadFinished(@Nullable OtaManager.UploadOutcome outcome,
                                  @Nullable OtaException error,
                                  boolean cancelled,
                                  Transport transport) {
        if (isDestroyed()) {
            return;
        }
        busy = false;
        currentCancel = null;
        if (outcome != null) {
            deviceInfo = outcome.info;
            if (outcome.info != null) {
                deviceInfoText.setText(getString(R.string.fw_device_info,
                        outcome.info.hwId, outcome.info.installedVersion,
                        outcome.info.rollbackFloor));
            }
            long total = Math.max(1, lastProgressTotal);
            lastProgressSent = total;
            lastProgressElapsedMs = outcome.elapsedMs;
            renderProgress();
            phaseText.setText(R.string.fw_phase_done);
            progressBar.setProgress(1000);
            long version = packageHeader != null ? packageHeader.fwVersion
                    : (outcome.info != null ? outcome.info.installedVersion : 0);
            showResult(getString(R.string.fw_result_success, version));
            updateConnectionUi(detectTransport());
            refreshPackageViews();
            updateUiState();
            return;
        }
        if (cancelled || (error != null && error.isCancelled())) {
            showResult(getString(R.string.fw_result_cancelled));
        } else if (error != null) {
            String base = describeOtaError(error);
            String detail = error.getMessage() != null ? error.getMessage() : "";
            showResult(getString(R.string.fw_result_failed,
                    getString(R.string.fw_result_detail, base, detail)));
        } else {
            showResult(getString(R.string.fw_result_failed,
                    getString(R.string.fw_error_generic, 0)));
        }
        updateConnectionUi(detectTransport());
        refreshPackageViews();
        updateUiState();
        // The device may have rebooted (APPLY / boot rollback); refresh INFO in the background
        // without overwriting the result text.
        if (error == null || !error.isSecurity()) {
            mainHandler.postDelayed(() -> {
                if (!isDestroyed() && !busy) {
                    refreshDeviceInfo(true);
                }
            }, 1500);
        }
    }

    private String describeOtaError(OtaException e) {
        switch (e.status) {
            case OtaProtocol.STATUS_ERR_HDR:
                return getString(R.string.fw_error_hdr);
            case OtaProtocol.STATUS_ERR_HW:
                return getString(R.string.fw_error_hw);
            case OtaProtocol.STATUS_ERR_ROLLBACK:
                return getString(R.string.fw_error_rollback);
            case OtaProtocol.STATUS_ERR_SIG:
                return getString(R.string.fw_error_sig);
            case OtaProtocol.STATUS_ERR_HASH:
                return getString(R.string.fw_error_hash);
            case OtaProtocol.STATUS_ERR_SIZE:
                return getString(R.string.fw_error_size);
            case OtaProtocol.STATUS_ERR_CRC:
                return getString(R.string.fw_error_crc);
            case OtaProtocol.STATUS_ERR_OFFSET:
                return getString(R.string.fw_error_offset);
            case OtaProtocol.STATUS_ERR_FLASH:
                return getString(R.string.fw_error_flash);
            case OtaProtocol.STATUS_ERR_STATE:
            case OtaProtocol.STATUS_ERR_CMD:
            case OtaProtocol.STATUS_ERR_PARAM_GENERIC:
                return getString(R.string.fw_error_state);
            case OtaProtocol.STATUS_ERR_STATE_META:
                return getString(R.string.fw_error_state_meta);
            case OtaProtocol.STATUS_ERR_PARAM:
                return getString(R.string.fw_error_param);
            case OtaProtocol.STATUS_ERR_DENIED:
                return getString(R.string.fw_error_denied);
            case OtaException.LOCAL_TIMEOUT:
                return getString(R.string.fw_error_timeout);
            case OtaException.LOCAL_TRANSPORT:
                return getString(R.string.fw_error_transport);
            case OtaException.LOCAL_SECURITY:
                return getString(R.string.fw_error_security);
            case OtaException.LOCAL_PACKAGE:
                return getString(R.string.fw_error_package);
            case OtaException.LOCAL_CANCELLED:
                return getString(R.string.fw_result_cancelled);
            default:
                return getString(R.string.fw_error_generic, e.status & 0xFF);
        }
    }

    private static int phaseLabelRes(String phase) {
        if (phase == null) {
            return R.string.fw_phase_query;
        }
        switch (phase) {
            case OtaSession.PHASE_ABORT_STALE:
                return R.string.fw_phase_abort_stale;
            case OtaSession.PHASE_START:
                return R.string.fw_phase_start;
            case OtaSession.PHASE_DATA:
                return R.string.fw_phase_data;
            case OtaSession.PHASE_VERIFY:
                return R.string.fw_phase_verify;
            case OtaSession.PHASE_APPLY:
                return R.string.fw_phase_apply;
            case OtaSession.PHASE_REBOOT:
                return R.string.fw_phase_reboot;
            case OtaSession.PHASE_DONE:
                return R.string.fw_phase_done;
            case OtaSession.PHASE_QUERY:
            default:
                return R.string.fw_phase_query;
        }
    }

    // ---------------------------------------------------------------- UI state

    private void showResult(String text) {
        resultText.setVisibility(View.VISIBLE);
        resultText.setText(text);
    }

    private void clearResult() {
        resultText.setVisibility(View.GONE);
        resultText.setText("");
    }

    private void updateUiState() {
        boolean running = busy;
        boolean hasPackage = packageBytes != null && packageHeader != null;
        boolean ready = hasPackage && deviceInfo != null
                && computePreflight() == OtaProtocol.STATUS_OK && !running && !queryInFlight;

        chooseButton.setEnabled(!running);
        chooseButton.setAlpha(running ? 0.5f : 1f);
        refreshButton.setEnabled(!running && !queryInFlight);
        refreshButton.setAlpha((!running && !queryInFlight) ? 1f : 0.5f);
        startButton.setEnabled(ready);
        cancelButton.setVisibility(running ? View.VISIBLE : View.GONE);
        cancelButton.setEnabled(running && currentCancel != null && !currentCancel.isCancelled());
        if (!running && progressCard.getVisibility() == View.VISIBLE && resultText.getVisibility() == View.GONE) {
            progressCard.setVisibility(View.GONE);
        }
        if (running) {
            progressCard.setVisibility(View.VISIBLE);
        }
        if (OtaBusy.isActive() && !running) {
            startButton.setEnabled(false);
        }
    }

    // ---------------------------------------------------------------- formatting

    private static String formatBytes(long bytes) {
        if (bytes < 0) {
            bytes = 0;
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024) {
            return String.format(Locale.US, "%.1f KB", kb);
        }
        return String.format(Locale.US, "%.2f MB", kb / 1024.0);
    }

    private static String formatSeconds(long seconds) {
        if (seconds <= 0) {
            return "0 s";
        }
        if (seconds < 60) {
            return seconds + " s";
        }
        long min = seconds / 60;
        long sec = seconds % 60;
        return String.format(Locale.US, "%d:%02d", min, sec);
    }
}
