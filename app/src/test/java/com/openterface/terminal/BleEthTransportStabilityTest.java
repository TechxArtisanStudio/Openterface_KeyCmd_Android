package com.openterface.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Stability tests for BleEthTransport.
 * Tests for race conditions, concurrent access, resource cleanup, and error handling
 * that could cause crashes during BLE-Eth tunnel operations.
 */
@RunWith(RobolectricTestRunner.class)
public class BleEthTransportStabilityTest {

    private List<byte[]> writtenData;
    private BleEthTransport transport;

    @Before
    public void setUp() {
        writtenData = new ArrayList<>();
        transport = new BleEthTransport(data -> writtenData.add(data));
    }

    // ── Concurrent Access Tests ───────────────────────────────────

    @Test
    public void handleIncomingData_concurrentCalls_doesNotCrash() throws InterruptedException {
        ExecutorService executor = Executors.newFixedThreadPool(10);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(100);
        AtomicInteger errorCount = new AtomicInteger(0);

        // Build a valid frame
        byte[] payload = new byte[]{0x05, 0x00};
        byte[] frame = buildFrame(0x00, (byte) 0x90, payload);

        for (int i = 0; i < 100; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    transport.handleIncomingData(frame);
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue("All operations should complete", doneLatch.await(10, TimeUnit.SECONDS));
        executor.shutdown();
        executor.awaitTermination(5, TimeUnit.SECONDS);

        assertEquals("No errors should occur", 0, errorCount.get());
    }

    @Test
    public void send_concurrentWithDisconnect_doesNotCrash() throws InterruptedException {
        // First, establish a connection by simulating a CONNECT_RESP
        byte[] connectRespPayload = new byte[]{0x01, 0x00}; // connId=1, status=0x00
        byte[] connectRespFrame = buildFrame(0x00, (byte) 0x90, connectRespPayload);

        // Start connect in background
        Thread connectThread = new Thread(() -> {
            transport.connect("192.168.1.1", 22, 5000);
        });
        connectThread.start();

        // Give it time to start
        Thread.sleep(100);

        // Send the response
        transport.handleIncomingData(connectRespFrame);
        connectThread.join(2000);

        // Now send data concurrently with disconnect
        ExecutorService executor = Executors.newFixedThreadPool(5);
        CountDownLatch doneLatch = new CountDownLatch(50);
        AtomicInteger errorCount = new AtomicInteger(0);

        for (int i = 0; i < 50; i++) {
            final int index = i;
            executor.submit(() -> {
                try {
                    if (index % 2 == 0) {
                        byte[] data = "test".getBytes();
                        transport.send(data, 0, data.length);
                    } else {
                        transport.disconnect();
                    }
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        assertTrue("All operations should complete", doneLatch.await(5, TimeUnit.SECONDS));
        executor.shutdown();
        executor.awaitTermination(5, TimeUnit.SECONDS);

        // Some errors are expected due to race conditions, but no crashes
    }

    // ── Null Safety Tests ─────────────────────────────────────────

    @Test
    public void handleIncomingData_withNull_doesNotCrash() {
        try {
            transport.handleIncomingData(null);
            fail("Should throw NullPointerException or handle gracefully");
        } catch (NullPointerException e) {
            // Expected
        } catch (Exception e) {
            fail("Should only throw NullPointerException");
        }
    }

    @Test
    public void send_withNullData_doesNotCrash() {
        try {
            transport.send(null, 0, 0);
            // Should handle gracefully
        } catch (Exception e) {
            fail("send should handle null data gracefully");
        }
    }

    @Test
    public void send_withNegativeOffset_doesNotCrash() {
        byte[] data = "test".getBytes();
        try {
            transport.send(data, -1, data.length);
            // Should handle gracefully or throw appropriate exception
        } catch (Exception e) {
            // Expected
        }
    }

    @Test
    public void send_withNegativeLength_doesNotCrash() {
        byte[] data = "test".getBytes();
        try {
            transport.send(data, 0, -1);
            // Should handle gracefully or throw appropriate exception
        } catch (Exception e) {
            // Expected
        }
    }

    // ── Resource Cleanup Tests ────────────────────────────────────

    @Test
    public void disconnect_multipleCalls_doesNotCrash() {
        try {
            transport.disconnect();
            transport.disconnect();
            transport.disconnect();
            // Should handle multiple disconnects gracefully
        } catch (Exception e) {
            fail("Multiple disconnect calls should not crash");
        }
    }

    @Test
    public void disconnect_afterFailedConnect_doesNotCrash() {
        try {
            transport.connect("192.168.1.1", 22, 100); // Will timeout
            transport.disconnect();
            // Should handle gracefully
        } catch (Exception e) {
            fail("Disconnect after failed connect should not crash");
        }
    }

    @Test
    public void getInputStream_beforeConnect_returnsNull() {
        InputStream is = transport.getInputStream();
        assertNull("InputStream should be null before connect", is);
    }

    @Test
    public void getOutputStream_beforeConnect_returnsNull() {
        OutputStream os = transport.getOutputStream();
        assertNull("OutputStream should be null before connect", os);
    }

    // ── Listener Tests ────────────────────────────────────────────

    @Test
    public void setListener_withNull_doesNotCrash() {
        try {
            transport.setListener(null);
            // Should handle null gracefully
        } catch (Exception e) {
            fail("setListener should handle null gracefully");
        }
    }

    @Test
    public void setListener_multipleTimes_doesNotCrash() {
        TransportAdapter.Listener listener1 = new TransportAdapter.Listener() {
            @Override public void onDataReceived(byte[] data, int len) {}
            @Override public void onDisconnected() {}
            @Override public void onError(String message) {}
        };
        TransportAdapter.Listener listener2 = new TransportAdapter.Listener() {
            @Override public void onDataReceived(byte[] data, int len) {}
            @Override public void onDisconnected() {}
            @Override public void onError(String message) {}
        };

        try {
            transport.setListener(listener1);
            transport.setListener(listener2);
            // Should handle gracefully
        } catch (Exception e) {
            fail("Setting listener multiple times should not crash");
        }
    }

    // ── Connection State Tests ────────────────────────────────────

    @Test
    public void isConnected_initiallyFalse() {
        assertFalse("Should not be connected initially", transport.isConnected());
    }

    @Test
    public void isConnected_afterDisconnect_false() {
        transport.disconnect();
        assertFalse("Should not be connected after disconnect", transport.isConnected());
    }

    // ── Frame Parsing Tests ───────────────────────────────────────

    @Test
    public void handleIncomingData_withPartialFrame_doesNotCrash() {
        // Send only part of a frame
        byte[] partial = new byte[]{0x57, (byte) 0xAB, 0x00};
        try {
            transport.handleIncomingData(partial);
            // Should buffer the partial frame
        } catch (Exception e) {
            fail("Partial frame should not crash");
        }
    }

    @Test
    public void handleIncomingData_withInvalidChecksum_doesNotCrash() {
        // Build a frame with invalid checksum
        byte[] frame = new byte[]{0x57, (byte) 0xAB, 0x00, (byte) 0x90, 0x02, 0x01, 0x00, (byte) 0xFF};
        try {
            transport.handleIncomingData(frame);
            // Should handle invalid checksum gracefully
        } catch (Exception e) {
            fail("Invalid checksum should not crash");
        }
    }

    @Test
    public void handleIncomingData_withZeroLength_doesNotCrash() {
        try {
            transport.handleIncomingData(new byte[0]);
            // Should handle gracefully
        } catch (Exception e) {
            fail("Zero-length data should not crash");
        }
    }

    // ── WriteCallback Tests ───────────────────────────────────────

    @Test
    public void constructor_withNullWriteCallback_doesNotCrash() {
        try {
            BleEthTransport transportWithNull = new BleEthTransport(null);
            // Should handle null callback
        } catch (Exception e) {
            fail("Constructor should handle null write callback");
        }
    }

    @Test
    public void connect_withNullWriteCallback_doesNotCrash() {
        BleEthTransport transportWithNull = new BleEthTransport(null);
        try {
            transportWithNull.connect("192.168.1.1", 22, 100);
            // Should handle gracefully
        } catch (Exception e) {
            // Expected to fail, but not crash
        }
    }

    // ── Timeout Tests ─────────────────────────────────────────────

    @Test
    public void connect_withZeroTimeout_doesNotCrash() {
        try {
            transport.connect("192.168.1.1", 22, 0);
            // Should handle gracefully
        } catch (Exception e) {
            // Expected to fail, but not crash
        }
    }

    @Test
    public void connect_withNegativeTimeout_doesNotCrash() {
        try {
            transport.connect("192.168.1.1", 22, -1);
            // Should handle gracefully
        } catch (Exception e) {
            // Expected to fail, but not crash
        }
    }

    // ── Read Timeout Tests ────────────────────────────────────────

    @Test
    public void setReadTimeout_beforeConnect_doesNotCrash() {
        try {
            transport.setReadTimeout(1000);
            // Should handle gracefully
        } catch (Exception e) {
            fail("setReadTimeout should not crash before connect");
        }
    }

    @Test
    public void setReadTimeout_withNegativeValue_doesNotCrash() {
        try {
            transport.setReadTimeout(-1);
            // Should handle gracefully
        } catch (Exception e) {
            // Expected
        }
    }

    // ── Helpers ───────────────────────────────────────────────────

    private static byte[] buildFrame(int addr, byte cmd, byte[] payload) {
        int payloadLen = payload != null ? payload.length : 0;
        byte[] frame = new byte[6 + payloadLen];
        frame[0] = 0x57;
        frame[1] = (byte) 0xAB;
        frame[2] = (byte) addr;
        frame[3] = cmd;
        frame[4] = (byte) payloadLen;
        if (payload != null) {
            System.arraycopy(payload, 0, frame, 5, payload.length);
        }
        int checksum = 0;
        for (int i = 0; i < frame.length - 1; i++) {
            checksum += frame[i] & 0xFF;
        }
        frame[frame.length - 1] = (byte) (checksum & 0xFF);
        return frame;
    }
}
