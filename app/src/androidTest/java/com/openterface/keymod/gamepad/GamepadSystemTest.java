package com.openterface.keymod.gamepad;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.openterface.keymod.GamepadConfigManager;
import com.openterface.keymod.GamepadLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Gamepad system tests.
 * Verifies gamepad configuration and layout management.
 */
@RunWith(AndroidJUnit4.class)
public class GamepadSystemTest {

    private Context context;
    private GamepadConfigManager configManager;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        configManager = new GamepadConfigManager(context);
    }

    @Test
    public void gamepadConfigManager_initializesWithoutCrash() {
        assertNotNull("GamepadConfigManager should initialize", configManager);
    }

    @Test
    public void gamepadLayout_enumValues_doNotCrash() {
        // GamepadLayout is an enum, verify values are accessible
        GamepadLayout[] layouts = GamepadLayout.values();
        assertNotNull("Layouts should not be null", layouts);
        assertTrue("Should have at least one layout", layouts.length > 0);
    }

    @Test
    public void gamepadConfigManager_loadLayoutPositions_doesNotCrash() {
        // Should return empty map or positions without crash
        configManager.loadLayoutPositions(GamepadLayout.XBOX);
    }

    @Test
    public void gamepadConfigManager_multipleInstances_doesNotCrash() {
        GamepadConfigManager cm1 = new GamepadConfigManager(context);
        GamepadConfigManager cm2 = new GamepadConfigManager(context);
        assertNotNull("First instance should be created", cm1);
        assertNotNull("Second instance should be created", cm2);
    }
}
