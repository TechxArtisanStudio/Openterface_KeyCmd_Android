package com.openterface.keymod.ota;

/**
 * Incremental CH9329 reply-frame parser for a byte stream (serial or BLE
 * notifications). Same resync rules as tools/ota_upload.py:
 *
 * <pre>
 *   frame = 57 AB addr cmd len payload[len] checksum
 *   checksum = low 8 bits of the sum of all preceding bytes
 * </pre>
 *
 * <p>Reply cmd byte: request command with bit 7 set (ACK, {cmd|0x80}) or bits
 * 7+6 set (NAK, {cmd|0xC0}); for the OTA family 0x40..0x44 the reply byte is
 * always 0xC0..0xC4. The sink receives both the low-6-bit form ({@code rawCmd
 * & 0x3F}, matching the host tool filter) and the raw cmd byte.
 */
public final class Ch9329FrameParser {
    public interface Sink {
        void onFrame(int cmd, int rawCmd, byte[] payload);
    }

    private byte[] buf = new byte[512];
    private int len = 0;
    private final Sink sink;

    public Ch9329FrameParser(Sink sink) {
        this.sink = sink;
    }

    public synchronized void reset() {
        len = 0;
    }

    public synchronized void feed(byte[] data, int offset, int count) {
        if (data == null || count <= 0) {
            return;
        }
        ensureCapacity(len + count);
        System.arraycopy(data, offset, buf, len, count);
        len += count;
        parse();
    }

    public synchronized void feed(byte[] data) {
        if (data != null) {
            feed(data, 0, data.length);
        }
    }

    private void ensureCapacity(int need) {
        if (need <= buf.length) {
            return;
        }
        int cap = buf.length;
        while (cap < need) {
            cap *= 2;
        }
        byte[] nb = new byte[cap];
        System.arraycopy(buf, 0, nb, 0, len);
        buf = nb;
    }

    private void drop(int n) {
        if (n >= len) {
            len = 0;
            return;
        }
        System.arraycopy(buf, n, buf, 0, len - n);
        len -= n;
    }

    private void parse() {
        while (true) {
            // Find frame header 57 AB.
            int idx = -1;
            for (int i = 0; i + 1 < len; i++) {
                if ((buf[i] & 0xFF) == OtaProtocol.FRAME_HEAD_0
                        && (buf[i + 1] & 0xFF) == OtaProtocol.FRAME_HEAD_1) {
                    idx = i;
                    break;
                }
            }
            if (idx < 0) {
                // Keep a trailing 0x57 that may start a split header.
                if (len > 1) {
                    byte last = buf[len - 1];
                    len = 0;
                    if ((last & 0xFF) == OtaProtocol.FRAME_HEAD_0) {
                        buf[0] = last;
                        len = 1;
                    }
                }
                return;
            }
            if (idx > 0) {
                drop(idx);
            }
            if (len < 5) {
                return;
            }
            int plen = buf[4] & 0xFF;
            int total = 6 + plen;
            if (len < total) {
                return;
            }
            int sum = OtaProtocol.checksum(buf, 0, total - 1);
            if (sum == (buf[total - 1] & 0xFF)) {
                int rawCmd = buf[3] & 0xFF;
                byte[] payload = OtaProtocol.copyOf(buf, 5, plen);
                int cmd = rawCmd & 0x3F;
                drop(total);
                if (sink != null) {
                    try {
                        sink.onFrame(cmd, rawCmd, payload);
                    } catch (RuntimeException ignored) {
                        // A misbehaving sink must not wedge the parser.
                    }
                }
            } else {
                // Bad checksum: resync one byte forward.
                drop(1);
            }
        }
    }
}
