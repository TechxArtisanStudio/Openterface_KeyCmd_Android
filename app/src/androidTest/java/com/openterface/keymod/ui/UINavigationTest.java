package com.openterface.keymod.ui;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.openterface.keymod.MainActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.swipeLeft;
import static androidx.test.espresso.action.ViewActions.swipeRight;
import static androidx.test.espresso.matcher.ViewMatchers.isRoot;
import static androidx.test.espresso.matcher.ViewMatchers.withId;

/**
 * UI navigation tests.
 * Verifies that navigation between fragments and UI interactions don't cause crashes.
 */
@RunWith(AndroidJUnit4.class)
public class UINavigationTest {

    @Test
    public void navigateBetweenFragments_doesNotCrash() {
        try (ActivityScenario<MainActivity> scenario =
                     ActivityScenario.launch(MainActivity.class)) {

            // Navigate through different fragments
            onView(isRoot()).perform(swipeLeft());
            onView(isRoot()).perform(swipeLeft());
            onView(isRoot()).perform(swipeRight());
            onView(isRoot()).perform(swipeRight());
        }
    }

    @Test
    public void pressBack_singleTime_doesNotCrash() {
        try (ActivityScenario<MainActivity> scenario =
                     ActivityScenario.launch(MainActivity.class)) {

            // Press back once - MainActivity may finish if launched from LaunchPanelActivity
            // This is expected behavior, not a crash
            try {
                pressBack();
            } catch (androidx.test.espresso.NoActivityResumedException e) {
                // Expected: activity finished normally, no crash
            }
        }
    }

    @Test
    public void rapidFragmentSwitching_doesNotCrash() {
        try (ActivityScenario<MainActivity> scenario =
                     ActivityScenario.launch(MainActivity.class)) {

            // Rapidly switch between fragments
            for (int i = 0; i < 10; i++) {
                onView(isRoot()).perform(swipeLeft());
                onView(isRoot()).perform(swipeRight());
            }
        }
    }
}
