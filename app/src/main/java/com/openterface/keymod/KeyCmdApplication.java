package com.openterface.keymod;

import android.app.Application;
import android.util.Log;

import com.openterface.keymod.gamepad.GamepadLayoutPresetRepository;

import java.io.IOException;

import io.reactivex.exceptions.UndeliverableException;
import io.reactivex.plugins.RxJavaPlugins;

/**
 * Applies persisted app locale before any activity is created.
 */
public class KeyCmdApplication extends Application {

    private static final String TAG = "KeyCmdApplication";

    @Override
    public void onCreate() {
        super.onCreate();
        installRxErrorHandler();
        AppLocaleManager.applyPersistedLocales(this);
        GamepadLayoutPresetRepository presetRepository = new GamepadLayoutPresetRepository(this);
        presetRepository.ensureMigratedFromLegacy();
        presetRepository.syncBundledPresetsFromAssets();
    }

    /**
     * RxJava2 turns an error that arrives after its subscriber was disposed into an
     * UndeliverableException; with no handler installed the default one rethrows it on the
     * producing thread and kills the process (observed in the BLE scan/connect streams when a
     * panel closes mid operation). Follows the RxJavaPlugins guidance: benign cancellation
     * leftovers are ignored, the rest is logged — except errors that indicate a bug in our own
     * chain, which go back to the uncaught handler so they are not silently hidden.
     */
    private void installRxErrorHandler() {
        RxJavaPlugins.setErrorHandler(
                error -> {
                    Throwable cause = error;
                    if (cause instanceof UndeliverableException && cause.getCause() != null) {
                        cause = cause.getCause();
                    }
                    if (cause instanceof IOException || cause instanceof InterruptedException) {
                        // Bluetooth socket closed / thread interrupted while an operation was
                        // in flight. Its subscriber is already gone, so there is nobody to tell.
                        Log.v(TAG, "Ignoring Rx stream error after cancellation: " + cause);
                        return;
                    }
                    if (cause instanceof NullPointerException
                            || cause instanceof IllegalArgumentException
                            || cause instanceof IllegalStateException) {
                        // These come from a broken chain or from RxJava's own contract checks
                        // (e.g. a Disposable that was never implemented).
                        Thread.currentThread()
                                .getUncaughtExceptionHandler()
                                .uncaughtException(Thread.currentThread(), cause);
                        return;
                    }
                    Log.w(TAG, "Undeliverable Rx error", cause);
                });
    }
}
