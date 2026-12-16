package com.openterface.keymod.connection;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.openterface.keymod.ConnectionManager;
import com.openterface.keymod.UsbModeManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

/**
 * Connection manager tests.
 * Verifies USB/BLE connection initialization and state management.
 */
@RunWith(AndroidJUnit4.class)
public class ConnectionManagerTest {

    private Context context;
    private ConnectionManager connectionManager;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        connectionManager = new ConnectionManager(context);
    }

    @Test
    public void connectionManager_initializesWithoutCrash() {
        assertNotNull("ConnectionManager should initialize", connectionManager);
    }

    @Test
    public void connectionManager_getUsbPort_doesNotCrash() {
        // Should return null or port without crash when not connected
        connectionManager.getUsbPort();
    }

    @Test
    public void connectionManager_checkConnectionState_doesNotCrash() {
        // Should not crash even when no device is connected
        boolean isConnected = connectionManager.isConnected();
        assertFalse("Should not be connected initially", isConnected);
    }

    @Test
    public void connectionManager_disconnect_whenNotConnected_doesNotCrash() {
        // Should handle disconnect gracefully when not connected
        connectionManager.disconnect();
    }

    @Test
    public void connectionManager_multipleInit_doesNotCrash() {
        // Multiple initializations should not cause issues
        ConnectionManager cm1 = new ConnectionManager(context);
        ConnectionManager cm2 = new ConnectionManager(context);
        assertNotNull("First instance should be created", cm1);
        assertNotNull("Second instance should be created", cm2);
    }
}
