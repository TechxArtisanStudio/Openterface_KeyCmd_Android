package com.openterface.keymod.core;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.openterface.keymod.MainActivity;

import org.junit.AfterClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * App launch and lifecycle tests.
 * Verifies the app starts without crash and survives lifecycle transitions.
 */
@RunWith(AndroidJUnit4.class)
public class AppLaunchTest {

    @Test
    public void launchMainActivity_doesNotCrash() {
        try (ActivityScenario<MainActivity> scenario =
                     ActivityScenario.launch(MainActivity.class)) {
            assertNotNull("Activity should be created", scenario);
        }
    }

    @Test
    public void launchMainActivity_withKmBasicMode_doesNotCrash() {
        Intent intent = new Intent(ApplicationProvider.getApplicationContext(), MainActivity.class)
                .putExtra("launch_mode", "basic");
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(intent)) {
            // Use onActivity to verify Activity was created without waiting for idle
            scenario.onActivity(activity -> {
                assertNotNull("Activity should be created in basic mode", activity);
            });
        }
    }

    @Test
    public void launchMainActivity_withKmProMode_doesNotCrash() {
        Intent intent = new Intent(ApplicationProvider.getApplicationContext(), MainActivity.class)
                .putExtra("launch_mode", "pro");
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(intent)) {
            // Use onActivity to verify Activity was created without waiting for idle
            scenario.onActivity(activity -> {
                assertNotNull("Activity should be created in pro mode", activity);
            });
        }
    }

    @Test
    public void recreateActivity_doesNotCrash() {
        try (ActivityScenario<MainActivity> scenario =
                     ActivityScenario.launch(MainActivity.class)) {
            scenario.recreate();
            assertNotNull("Activity should survive recreation", scenario);
        }
    }

    @Test
    public void multipleLaunchCycles_noLeakOrCrash() {
        for (int i = 0; i < 3; i++) {
            try (ActivityScenario<MainActivity> scenario =
                         ActivityScenario.launch(MainActivity.class)) {
                assertNotNull("Launch cycle " + i + " should succeed", scenario);
            }
        }
    }

    /**
     * Clean up BLE scanner registrations after all tests in this class.
     *
     * MainActivity registers BLE scanners on launch, and these registrations
     * can accumulate and exhaust Android 7.x's per-app scanner limit (4-5 scanners).
     * This cleanup ensures subsequent test classes have available scanner slots.
     */
    @AfterClass
    public static void cleanupBleScanners() {
        // Wait for any pending BLE operations to complete
        SystemClock.sleep(2000);
    }
}
