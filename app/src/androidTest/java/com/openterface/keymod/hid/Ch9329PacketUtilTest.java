package com.openterface.keymod.hid;

import static org.junit.Assert.*;

import org.junit.Test;
import org.junit.runner.RunWith;

import androidx.test.ext.junit.runners.AndroidJUnit4;

/**
 * CH9329 HID包工具类测试
 * 测试校验和计算和十六进制转换功能
 */
@RunWith(AndroidJUnit4.class)
public class Ch9329PacketUtilTest {

    // ========== 校验和计算测试 ==========

    @Test
    public void testMakeChecksum_simplePacket() {
        // 测试简单的数据包校验和
        // 57AB0002080000040000000000 = 键盘报告（无修饰键，按下A键）
        String packet = "57AB0002080000040000000000";
        String checksum = Ch9329PacketUtil.makeChecksum(packet);

        assertNotNull("校验和不应为空", checksum);
        assertEquals("校验和应为2个字符", 2, checksum.length());

        // 手动计算：57+AB+00+02+08+00+00+04+00+00+00+00+00 = 272, 272%256 = 16 = 0x10
        assertEquals("校验和应为10", "10", checksum);
    }

    @Test
    public void testMakeChecksum_withModifiers() {
        // 测试带修饰键的数据包
        // 57AB0002080100040000000000 = 键盘报告（左Ctrl + A键）
        String packet = "57AB0002080100040000000000";
        String checksum = Ch9329PacketUtil.makeChecksum(packet);

        assertNotNull("校验和不应为空", checksum);
        // 手动计算：57+AB+00+02+08+01+00+04+00+00+00+00+00 = 273, 273%256 = 17 = 0x11
        assertEquals("校验和应为11", "11", checksum);
    }

    @Test
    public void testMakeChecksum_mouseReport() {
        // 测试鼠标报告校验和
        // 57AB00050501000000000D = 鼠标报告（左键按下，无移动）
        String packet = "57AB00050501000000000D";
        String checksum = Ch9329PacketUtil.makeChecksum(packet);

        assertNotNull("校验和不应为空", checksum);
        // 手动计算：57+AB+00+05+05+01+00+00+00+00+0D = 282, 282%256 = 26 = 0x1A
        assertEquals("校验和应为1A", "1A", checksum);
    }

    @Test
    public void testMakeChecksum_overflow() {
        // 测试校验和溢出（超过255）
        // 构造一个总和超过255的数据包
        String packet = "FFFFFFFFFFFFFFFF";
        String checksum = Ch9329PacketUtil.makeChecksum(packet);

        assertNotNull("校验和不应为空", checksum);
        // 8个FF = 8*255 = 2040, 2040 % 256 = 248 = 0xF8
        assertEquals("校验和应正确处理溢出", "F8", checksum);
    }

    @Test
    public void testMakeChecksum_emptyString() {
        // 测试空字符串
        String packet = "";
        String checksum = Ch9329PacketUtil.makeChecksum(packet);

        assertNotNull("校验和不应为空", checksum);
        assertEquals("空字符串校验和应为00", "00", checksum);
    }

    @Test
    public void testMakeChecksum_singleByte() {
        // 测试单字节
        String packet = "FF";
        String checksum = Ch9329PacketUtil.makeChecksum(packet);

        assertEquals("单字节校验和应为其本身", "FF", checksum);
    }

    // ========== 十六进制字符串转字节数组测试 ==========

    @Test
    public void testHexStringToByteArray_simpleConversion() {
        // 测试简单的十六进制转换
        String hex = "57AB";
        byte[] bytes = Ch9329PacketUtil.hexStringToByteArray(hex);

        assertNotNull("字节数组不应为空", bytes);
        assertEquals("字节数组长度应为2", 2, bytes.length);
        assertEquals("第一个字节应为0x57", (byte) 0x57, bytes[0]);
        assertEquals("第二个字节应为0xAB", (byte) 0xAB, bytes[1]);
    }

    @Test
    public void testHexStringToByteArray_fullKeyboardReport() {
        // 测试完整的键盘报告转换
        String hex = "57AB00020800000400000000006C";
        byte[] bytes = Ch9329PacketUtil.hexStringToByteArray(hex);

        assertNotNull("字节数组不应为空", bytes);
        assertEquals("字节数组长度应为14", 14, bytes.length);

        // 验证关键字节
        assertEquals("帧头第一个字节", (byte) 0x57, bytes[0]);
        assertEquals("帧头第二个字节", (byte) 0xAB, bytes[1]);
        assertEquals("命令字节", (byte) 0x02, bytes[3]);
        assertEquals("校验和字节", (byte) 0x6C, bytes[13]);
    }

    @Test
    public void testHexStringToByteArray_allZeros() {
        // 测试全零数据
        String hex = "00000000";
        byte[] bytes = Ch9329PacketUtil.hexStringToByteArray(hex);

        assertNotNull("字节数组不应为空", bytes);
        assertEquals("字节数组长度应为4", 4, bytes.length);

        for (byte b : bytes) {
            assertEquals("所有字节应为0", (byte) 0x00, b);
        }
    }

    @Test
    public void testHexStringToByteArray_allOnes() {
        // 测试全FF数据
        String hex = "FFFFFFFF";
        byte[] bytes = Ch9329PacketUtil.hexStringToByteArray(hex);

        assertNotNull("字节数组不应为空", bytes);
        assertEquals("字节数组长度应为4", 4, bytes.length);

        for (byte b : bytes) {
            assertEquals("所有字节应为0xFF", (byte) 0xFF, b);
        }
    }

    @Test
    public void testHexStringToByteArray_lowercaseHex() {
        // 测试小写十六进制
        String hex = "57ab";
        byte[] bytes = Ch9329PacketUtil.hexStringToByteArray(hex);

        assertNotNull("字节数组不应为空", bytes);
        assertEquals("字节数组长度应为2", 2, bytes.length);
        assertEquals("第一个字节应为0x57", (byte) 0x57, bytes[0]);
        assertEquals("第二个字节应为0xAB", (byte) 0xAB, bytes[1]);
    }

    @Test
    public void testHexStringToByteArray_mixedCase() {
        // 测试混合大小写
        String hex = "57Ab";
        byte[] bytes = Ch9329PacketUtil.hexStringToByteArray(hex);

        assertNotNull("字节数组不应为空", bytes);
        assertEquals("字节数组长度应为2", 2, bytes.length);
        assertEquals("第一个字节应为0x57", (byte) 0x57, bytes[0]);
        assertEquals("第二个字节应为0xAB", (byte) 0xAB, bytes[1]);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testHexStringToByteArray_oddLength() {
        // 测试奇数长度（应该抛出异常）
        String hex = "57A";
        Ch9329PacketUtil.hexStringToByteArray(hex);
    }

    @Test
    public void testHexStringToByteArray_emptyString() {
        // 测试空字符串
        String hex = "";
        byte[] bytes = Ch9329PacketUtil.hexStringToByteArray(hex);

        assertNotNull("字节数组不应为空", bytes);
        assertEquals("字节数组长度应为0", 0, bytes.length);
    }

    // ========== 综合测试 ==========

    @Test
    public void testRoundTrip_keyboardReport() {
        // 测试键盘报告的完整往返：构建 -> 校验和 -> 转字节
        String packet = "57AB0002080000040000000000";
        String checksum = Ch9329PacketUtil.makeChecksum(packet);
        String fullPacket = packet + checksum;
        byte[] bytes = Ch9329PacketUtil.hexStringToByteArray(fullPacket);

        assertNotNull("字节数组不应为空", bytes);
        assertEquals("字节数组长度应为14", 14, bytes.length);
        assertEquals("最后一个字节应为校验和", (byte) 0x10, bytes[13]);
    }

    @Test
    public void testRoundTrip_mouseReport() {
        // 测试鼠标报告的完整往返
        String packet = "57AB00050501000000000D";
        String checksum = Ch9329PacketUtil.makeChecksum(packet);
        String fullPacket = packet + checksum;
        byte[] bytes = Ch9329PacketUtil.hexStringToByteArray(fullPacket);

        assertNotNull("字节数组不应为空", bytes);
        assertEquals("字节数组长度应为12", 12, bytes.length);
        assertEquals("最后一个字节应为校验和", (byte) 0x1A, bytes[11]);
    }

    @Test
    public void testChecksumConsistency() {
        // 测试校验和的一致性：相同输入应产生相同输出
        String packet = "57AB0002080000040000000000";

        String checksum1 = Ch9329PacketUtil.makeChecksum(packet);
        String checksum2 = Ch9329PacketUtil.makeChecksum(packet);
        String checksum3 = Ch9329PacketUtil.makeChecksum(packet);

        assertEquals("多次调用应产生相同校验和", checksum1, checksum2);
        assertEquals("多次调用应产生相同校验和", checksum2, checksum3);
    }
}
