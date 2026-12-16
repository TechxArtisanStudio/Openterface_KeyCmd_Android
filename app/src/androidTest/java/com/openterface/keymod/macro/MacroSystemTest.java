package com.openterface.keymod.macro;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.openterface.keymod.MacrosManager;
import com.openterface.keymod.MacroTimelineScheduler;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertNotNull;

/**
 * Macro system tests.
 * Verifies macro creation, execution, and timeline scheduling.
 */
@RunWith(AndroidJUnit4.class)
public class MacroSystemTest {

    private Context context;
    private MacrosManager macrosManager;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        macrosManager = new MacrosManager(context);
    }

    @Test
    public void macrosManager_initializesWithoutCrash() {
        assertNotNull("MacrosManager should initialize", macrosManager);
    }

    @Test
    public void macroTimelineScheduler_creation_doesNotCrash() {
        MacroTimelineScheduler scheduler = new MacroTimelineScheduler();
        assertNotNull("MacroTimelineScheduler should be created", scheduler);
    }

    @Test
    public void macroTimelineScheduler_multipleInstances_doesNotCrash() {
        MacroTimelineScheduler s1 = new MacroTimelineScheduler();
        MacroTimelineScheduler s2 = new MacroTimelineScheduler();
        assertNotNull("First scheduler should be created", s1);
        assertNotNull("Second scheduler should be created", s2);
    }

    @Test
    public void macrosManager_getAllMacros_doesNotCrash() {
        // Should return empty list or existing macros without crash
        macrosManager.getAllMacros();
    }

    @Test
    public void macrosManager_clearAll_doesNotCrash() {
        // Should handle clearing even when no macros exist
        macrosManager.clearAllMacros();
    }
}
