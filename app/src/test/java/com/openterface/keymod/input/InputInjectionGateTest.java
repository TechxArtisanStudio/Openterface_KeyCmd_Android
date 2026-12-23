package com.openterface.keymod.input;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicBoolean;

public class InputInjectionGateTest {

    @Test
    public void idleGateDoesNotBlockManualInput() {
        assertFalse(InputInjectionGate.isActive());
        assertFalse(InputInjectionGate.blocksManualInput());
    }

    @Test
    public void activeSessionBlocksOtherThreadsButAllowsInjectionThread() throws Exception {
        try (InputInjectionGate.Session ignored = InputInjectionGate.begin()) {
            assertTrue(InputInjectionGate.isActive());
            assertFalse("the injection thread must keep sending its own reports",
                    InputInjectionGate.blocksManualInput());

            AtomicBoolean otherThreadBlocked = new AtomicBoolean(false);
            Thread other = new Thread(
                    () -> otherThreadBlocked.set(InputInjectionGate.blocksManualInput()));
            other.start();
            other.join();
            assertTrue("a manual key on another thread must be dropped", otherThreadBlocked.get());
        }
        assertFalse(InputInjectionGate.isActive());
        assertFalse(InputInjectionGate.blocksManualInput());
    }

    @Test
    public void nestedSessionsStayActiveUntilTheOuterOneCloses() {
        InputInjectionGate.Session outer = InputInjectionGate.begin();
        InputInjectionGate.Session inner = InputInjectionGate.begin();
        inner.close();
        inner.close(); // idempotent
        assertTrue(InputInjectionGate.isActive());
        outer.close();
        assertFalse(InputInjectionGate.isActive());
    }
}
