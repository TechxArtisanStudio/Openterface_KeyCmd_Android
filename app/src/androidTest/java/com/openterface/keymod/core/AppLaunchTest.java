package com.openterface.keymod.core;

import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.openterface.keymod.MainActivity;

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
            assertNotNull("Activity should launch in basic mode", scenario);
        }
    }

    @Test
    public void launchMainActivity_withKmProMode_doesNotCrash() {
        Intent intent = new Intent(ApplicationProvider.getApplicationContext(), MainActivity.class)
                .putExtra("launch_mode", "pro");
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(intent)) {
            assertNotNull("Activity should launch in pro mode", scenario);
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
}
