package com.openterface.keymod.terminal;

import android.content.Context;
import android.os.SystemClock;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.openterface.terminal.BleEthSocket;
import com.openterface.terminal.BleEthSocketFactory;
import com.openterface.terminal.BleEthTransport;
import com.openterface.terminal.TransportAdapter;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

/**
 * BLE Terminal 真机测试
 * 测试 BleEthSocket、BleEthTransport 和 BleEthSocketFactory 的功能
 * 需要连接真实的 KeyMod/Openterface 设备
 */
@RunWith(AndroidJUnit4.class)
public class BleTerminalTest {

    private Context context;
    private BleEthTransport transport;
    private final java.util.List<byte[]> writtenData = new java.util.ArrayList<>();

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        writtenData.clear();
    }

    @After
    public void tearDown() {
        if (transport != null) {
            transport.disconnect();
        }
    }

    /**
     * 测试 BleEthSocket 创建
     */
    @Test
    public void testBleEthSocketCreation() {
        BleEthTransport mockTransport = createMockTransport();
        BleEthSocket socket = new BleEthSocket(mockTransport);

        assertNotNull("Socket 不应为空", socket);
        assertFalse("Socket 初始状态应为未连接", socket.isConnected());
    }

    /**
     * 测试 BleEthSocket 状态管理
     */
    @Test
    public void testBleEthSocketStateManagement() {
        BleEthTransport mockTransport = createMockTransport();
        BleEthSocket socket = new BleEthSocket(mockTransport);

        assertFalse("初始状态应为未连接", socket.isConnected());
        assertTrue("初始状态应为已关闭", socket.isClosed());

        // 模拟连接
        try {
            socket.connectTunnel("192.168.1.100", 22, 5000);
            // 注意：实际连接需要真实设备，这里只测试 API 调用
        } catch (IOException e) {
            // 预期的异常，因为没有真实设备
        }
    }

    /**
     * 测试 BleEthSocket 超时设置
     */
    @Test
    public void testBleEthSocketTimeout() {
        BleEthTransport mockTransport = createMockTransport();
        BleEthSocket socket = new BleEthSocket(mockTransport);

        socket.setSoTimeout(5000);
        assertEquals("超时设置应为 5000ms", 5000, socket.getSoTimeout());

        socket.setSoTimeout(0);
        assertEquals("超时设置应为 0ms", 0, socket.getSoTimeout());
    }

    /**
     * 测试 BleEthSocketFactory 创建 Socket
     */
    @Test
    public void testBleEthSocketFactoryCreation() {
        BleEthTransport mockTransport = createMockTransport();
        BleEthSocketFactory factory = new BleEthSocketFactory(mockTransport, "192.168.1.100", 22);

        assertNotNull("SocketFactory 不应为空", factory);

        try {
            Socket socket = factory.createSocket("192.168.1.100", 22);
            assertNotNull("创建的 Socket 不应为空", socket);
            assertTrue("创建的 Socket 应为 BleEthSocket 类型", socket instanceof BleEthSocket);
        } catch (IOException e) {
            // 预期的异常，因为没有真实设备
        }
    }

    /**
     * 测试 BleEthSocketFactory 获取输入流
     */
    @Test
    public void testBleEthSocketFactoryInputStream() {
        BleEthTransport mockTransport = createMockTransport();
        BleEthSocketFactory factory = new BleEthSocketFactory(mockTransport, "192.168.1.100", 22);

        try {
            Socket socket = factory.createSocket("192.168.1.100", 22);
            InputStream inputStream = factory.getInputStream(socket);
            // 输入流可能为空，因为连接未建立
            // 这里只测试 API 调用不会崩溃
        } catch (IOException e) {
            // 预期的异常
        }
    }

    /**
     * 测试 BleEthSocketFactory 获取输出流
     */
    @Test
    public void testBleEthSocketFactoryOutputStream() {
        BleEthTransport mockTransport = createMockTransport();
        BleEthSocketFactory factory = new BleEthSocketFactory(mockTransport, "192.168.1.100", 22);

        try {
            Socket socket = factory.createSocket("192.168.1.100", 22);
            OutputStream outputStream = factory.getOutputStream(socket);
            // 输出流可能为空，因为连接未建立
            // 这里只测试 API 调用不会崩溃
        } catch (IOException e) {
            // 预期的异常
        }
    }

    /**
     * 测试 BleEthTransport 连接状态
     */
    @Test
    public void testBleEthTransportConnectionState() {
        BleEthTransport mockTransport = createMockTransport();

        assertFalse("初始状态应为未连接", mockTransport.isConnected());
    }

    /**
     * 测试 BleEthTransport 监听器设置
     */
    @Test
    public void testBleEthTransportListener() {
        BleEthTransport mockTransport = createMockTransport();

        TransportAdapter.Listener listener = new TransportAdapter.Listener() {
            @Override
            public void onDisconnected() {
                // 测试监听器
            }

            @Override
            public void onDataReceived(byte[] data, int length) {
                // 测试监听器
            }

            @Override
            public void onError(String message) {
                // 测试监听器
            }
        };

        mockTransport.setListener(listener);
        // 测试 API 调用不会崩溃
    }

    /**
     * 测试 BleEthTransport 数据发送
     */
    @Test
    public void testBleEthTransportSendData() {
        BleEthTransport mockTransport = createMockTransport();

        // 在未连接状态下，send 应该直接返回，不写入数据
        byte[] testData = "test data".getBytes();
        mockTransport.send(testData, 0, testData.length);

        // 未连接时不应该有数据写入
        assertTrue("未连接时不应该有写入的数据", writtenData.isEmpty());
    }

    /**
     * 测试 BleEthTransport 断开连接
     */
    @Test
    public void testBleEthTransportDisconnect() {
        BleEthTransport mockTransport = createMockTransport();

        mockTransport.disconnect();
        assertFalse("断开后应为未连接状态", mockTransport.isConnected());
    }

    /**
     * 测试 BleEthSocket 关闭
     */
    @Test
    public void testBleEthSocketClose() throws IOException {
        BleEthTransport mockTransport = createMockTransport();
        BleEthSocket socket = new BleEthSocket(mockTransport);

        socket.close();
        assertTrue("关闭后应为已关闭状态", socket.isClosed());
        assertFalse("关闭后应为未连接状态", socket.isConnected());
    }

    /**
     * 测试 BleEthSocket TCP NoDelay 设置
     */
    @Test
    public void testBleEthSocketTcpNoDelay() throws Exception {
        BleEthTransport mockTransport = createMockTransport();
        BleEthSocket socket = new BleEthSocket(mockTransport);

        // BLE-Eth 不支持 TCP NoDelay，应该是空操作
        socket.setTcpNoDelay(true);
        socket.setTcpNoDelay(false);
        // 测试 API 调用不会崩溃
    }

    /**
     * 测试 BleEthSocket 输入输出流
     */
    @Test
    public void testBleEthSocketStreams() {
        BleEthTransport mockTransport = createMockTransport();
        BleEthSocket socket = new BleEthSocket(mockTransport);

        // 在未连接状态下，流应该为空
        InputStream inputStream = socket.getInputStream();
        OutputStream outputStream = socket.getOutputStream();

        // 这里只测试 API 调用不会崩溃
        // 实际流会在连接后初始化
    }

    /**
     * 测试 BleEthTransport 读取超时设置
     */
    @Test
    public void testBleEthTransportReadTimeout() {
        BleEthTransport mockTransport = createMockTransport();

        mockTransport.setReadTimeout(5000);
        // 测试 API 调用不会崩溃
    }

    /**
     * 测试 BleEthTransport 处理传入数据
     */
    @Test
    public void testBleEthTransportHandleIncomingData() {
        BleEthTransport mockTransport = createMockTransport();

        byte[] testData = new byte[]{0x57, (byte) 0xAB, 0x00, 0x10, 0x06, 0x01, 0x02, 0x03, 0x04, 0x00, 0x16, 0x00};
        mockTransport.handleIncomingData(testData);

        // 测试 API 调用不会崩溃
    }

    /**
     * 创建模拟的 BleEthTransport 用于测试
     */
    private BleEthTransport createMockTransport() {
        return new BleEthTransport(data -> {
            writtenData.add(data);
        });
    }
}
