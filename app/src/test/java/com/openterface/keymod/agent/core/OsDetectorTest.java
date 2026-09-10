package com.openterface.keymod.agent.core;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.openterface.terminal.SshClient;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Unit tests for {@link OsDetector}.
 *
 * <p>Covers:
 * <ul>
 *   <li>{@code DetectedOS} enum (static factory methods, code/display accessors)</li>
 *   <li>{@code detectOs} async detection flow (mocked SshClient)</li>
 *   <li>{@code detectOsSync} sync detection with cache fast-path</li>
 * </ul>
 */
@RunWith(RobolectricTestRunner.class)
public class OsDetectorTest {

    // ── DetectedOS.fromUname ───────────────────────────────────────────

    @Test
    public void testFromUnameLinux() {
        assertEquals(OsDetector.DetectedOS.LINUX, OsDetector.DetectedOS.fromUname("Linux"));
    }

    @Test
    public void testFromUnameLinuxLowercase() {
        assertEquals(OsDetector.DetectedOS.LINUX, OsDetector.DetectedOS.fromUname("linux"));
    }

    @Test
    public void testFromUnameLinuxWithNewline() {
        assertEquals(OsDetector.DetectedOS.LINUX, OsDetector.DetectedOS.fromUname("Linux\n"));
    }

    @Test
    public void testFromUnameDarwin() {
        assertEquals(OsDetector.DetectedOS.MACOS, OsDetector.DetectedOS.fromUname("Darwin"));
    }

    @Test
    public void testFromUnameDarwinLowercase() {
        assertEquals(OsDetector.DetectedOS.MACOS, OsDetector.DetectedOS.fromUname("darwin"));
    }

    @Test
    public void testFromUnameUnknown() {
        assertEquals(OsDetector.DetectedOS.UNKNOWN, OsDetector.DetectedOS.fromUname("FreeBSD"));
    }

    @Test
    public void testFromUnameEmpty() {
        assertEquals(OsDetector.DetectedOS.UNKNOWN, OsDetector.DetectedOS.fromUname(""));
    }

    @Test
    public void testFromUnameAllUppercase() {
        assertEquals(OsDetector.DetectedOS.LINUX, OsDetector.DetectedOS.fromUname("LINUX"));
        assertEquals(OsDetector.DetectedOS.MACOS, OsDetector.DetectedOS.fromUname("DARWIN"));
    }

    @Test
    public void testFromUnameWhitespaceOnly() {
        assertEquals(OsDetector.DetectedOS.UNKNOWN, OsDetector.DetectedOS.fromUname("   "));
    }

    // ── DetectedOS.fromWindowsOutput ───────────────────────────────────

    @Test
    public void testFromWindowsOutputMicrosoft() {
        assertEquals(OsDetector.DetectedOS.WINDOWS,
                OsDetector.DetectedOS.fromWindowsOutput("Microsoft Windows [Version 10.0.19045]"));
    }

    @Test
    public void testFromWindowsOutputWindowsNt() {
        assertEquals(OsDetector.DetectedOS.WINDOWS,
                OsDetector.DetectedOS.fromWindowsOutput("Windows_NT"));
    }

    @Test
    public void testFromWindowsOutputWindowsLowercase() {
        assertEquals(OsDetector.DetectedOS.WINDOWS,
                OsDetector.DetectedOS.fromWindowsOutput("windows 11"));
    }

    @Test
    public void testFromWindowsOutputNotWindows() {
        assertEquals(OsDetector.DetectedOS.UNKNOWN,
                OsDetector.DetectedOS.fromWindowsOutput("Linux"));
    }

    @Test
    public void testFromWindowsOutputEmpty() {
        assertEquals(OsDetector.DetectedOS.UNKNOWN,
                OsDetector.DetectedOS.fromWindowsOutput(""));
    }

    @Test
    public void testFromWindowsOutputMicrosoftSubstring() {
        // WSL / Cygwin output containing "microsoft" as substring
        assertEquals(OsDetector.DetectedOS.WINDOWS,
                OsDetector.DetectedOS.fromWindowsOutput("microsoft-standard"));
    }

    @Test
    public void testFromWindowsOutputWhitespaceOnly() {
        assertEquals(OsDetector.DetectedOS.UNKNOWN,
                OsDetector.DetectedOS.fromWindowsOutput("   "));
    }

    // ── DetectedOS properties ──────────────────────────────────────────

    @Test
    public void testLinuxProperties() {
        assertEquals("linux", OsDetector.DetectedOS.LINUX.getCode());
        assertEquals("Linux", OsDetector.DetectedOS.LINUX.getDisplayName());
    }

    @Test
    public void testMacOsProperties() {
        assertEquals("macos", OsDetector.DetectedOS.MACOS.getCode());
        assertEquals("macOS", OsDetector.DetectedOS.MACOS.getDisplayName());
    }

    @Test
    public void testWindowsProperties() {
        assertEquals("windows", OsDetector.DetectedOS.WINDOWS.getCode());
        assertEquals("Windows", OsDetector.DetectedOS.WINDOWS.getDisplayName());
    }

    @Test
    public void testUnknownDefaultsToMacos() {
        // UNKNOWN has its own distinct code so callers can tell "detection failed"
        // apart from a real OS (see comment in OsDetector.java).
        assertEquals("unknown", OsDetector.DetectedOS.UNKNOWN.getCode());
        assertEquals("Unknown", OsDetector.DetectedOS.UNKNOWN.getDisplayName());
    }

    // ── Enum completeness ──────────────────────────────────────────────

    @Test
    public void testEnumHasFourValues() {
        assertEquals(4, OsDetector.DetectedOS.values().length);
    }

    // ── detectOs: async detection with mocked SshClient ────────────────

    /** Helper: wait for detectOs callback and return the result. */
    private OsDetector.DetectedOS awaitDetect(SshClient ssh, String fallback) throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<OsDetector.DetectedOS> ref = new AtomicReference<>();
        OsDetector.detectOs(ssh, fallback, os -> {
            ref.set(os);
            latch.countDown();
        });
        assertTrue("detectOs should complete within 10s", latch.await(10, TimeUnit.SECONDS));
        return ref.get();
    }

    /** Helper: stub executeCommand to respond based on the command string. */
    private void stubCommand(SshClient mock, String cmd, String output, int exitCode) {
        stubCommand(mock, cmd, output, exitCode, null);
    }

    private void stubCommand(SshClient mock, String cmd, String output, int exitCode, String error) {
        doAnswer(inv -> {
            String c = inv.getArgument(0);
            SshClient.ExecCallback cb = inv.getArgument(2);
            if (c.equals(cmd)) {
                if (error != null) {
                    cb.onError(error);
                } else {
                    cb.onOutput(output);
                    cb.onComplete(exitCode, output);
                }
            }
            return null;
        }).when(mock).executeCommand(eq(cmd), anyInt(), any(SshClient.ExecCallback.class));
    }

    @Test
    public void testDetectOsUnameLinux() throws Exception {
        SshClient ssh = mock(SshClient.class);
        stubCommand(ssh, "uname -s", "Linux\n", 0);

        assertEquals(OsDetector.DetectedOS.LINUX, awaitDetect(ssh, "macos"));
        // ver and echo %OS% should NOT be called when uname succeeds
        verify(ssh, never()).executeCommand(eq("ver"), anyInt(), any());
        verify(ssh, never()).executeCommand(eq("echo %OS%"), anyInt(), any());
    }

    @Test
    public void testDetectOsUnameDarwin() throws Exception {
        SshClient ssh = mock(SshClient.class);
        stubCommand(ssh, "uname -s", "Darwin\n", 0);

        assertEquals(OsDetector.DetectedOS.MACOS, awaitDetect(ssh, "linux"));
    }

    @Test
    public void testDetectOsUnameFailsVerSucceeds() throws Exception {
        SshClient ssh = mock(SshClient.class);
        stubCommand(ssh, "uname -s", null, -1, "command not found");
        stubCommand(ssh, "ver", "Microsoft Windows [Version 10.0.19045]\r\n", 0);

        assertEquals(OsDetector.DetectedOS.WINDOWS, awaitDetect(ssh, "linux"));
        verify(ssh, never()).executeCommand(eq("echo %OS%"), anyInt(), any());
    }

    @Test
    public void testDetectOsUnameAndVerFailEchoOsSucceeds() throws Exception {
        SshClient ssh = mock(SshClient.class);
        stubCommand(ssh, "uname -s", null, -1, "command not found");
        stubCommand(ssh, "ver", null, -1, "command not found");
        stubCommand(ssh, "echo %OS%", "Windows_NT\r\n", 0);

        assertEquals(OsDetector.DetectedOS.WINDOWS, awaitDetect(ssh, "linux"));
    }

    @Test
    public void testDetectOsAllCommandsFailFallbackLinux() throws Exception {
        SshClient ssh = mock(SshClient.class);
        stubCommand(ssh, "uname -s", null, -1, "fail");
        stubCommand(ssh, "ver", null, -1, "fail");
        stubCommand(ssh, "echo %OS%", null, -1, "fail");

        assertEquals(OsDetector.DetectedOS.LINUX, awaitDetect(ssh, "linux"));
    }

    @Test
    public void testDetectOsAllCommandsFailFallbackWindows() throws Exception {
        SshClient ssh = mock(SshClient.class);
        stubCommand(ssh, "uname -s", null, -1, "fail");
        stubCommand(ssh, "ver", null, -1, "fail");
        stubCommand(ssh, "echo %OS%", null, -1, "fail");

        assertEquals(OsDetector.DetectedOS.WINDOWS, awaitDetect(ssh, "windows"));
    }

    @Test
    public void testDetectOsAllCommandsFailFallbackMacos() throws Exception {
        SshClient ssh = mock(SshClient.class);
        stubCommand(ssh, "uname -s", null, -1, "fail");
        stubCommand(ssh, "ver", null, -1, "fail");
        stubCommand(ssh, "echo %OS%", null, -1, "fail");

        assertEquals(OsDetector.DetectedOS.MACOS, awaitDetect(ssh, "macos"));
    }

    @Test
    public void testDetectOsAllCommandsFailFallbackUnknownDefaultsLinux() throws Exception {
        SshClient ssh = mock(SshClient.class);
        stubCommand(ssh, "uname -s", null, -1, "fail");
        stubCommand(ssh, "ver", null, -1, "fail");
        stubCommand(ssh, "echo %OS%", null, -1, "fail");

        // An unrecognized fallback string defaults to LINUX (see default branch in switch)
        assertEquals(OsDetector.DetectedOS.LINUX, awaitDetect(ssh, "freebsd"));
    }

    @Test
    public void testDetectOsExceptionDuringDetectionFallsBack() throws Exception {
        SshClient ssh = mock(SshClient.class);
        doThrow(new RuntimeException("SSH disconnected"))
                .when(ssh).executeCommand(anyString(), anyInt(), any(SshClient.ExecCallback.class));

        // Exception caught internally, falls back to user config
        assertEquals(OsDetector.DetectedOS.LINUX, awaitDetect(ssh, "linux"));
    }

    // ── detectOsSync: cache fast-path and fallback ─────────────────────

    @Test
    public void testDetectOsSyncCacheHitLinux() throws Exception {
        SshClient ssh = mock(SshClient.class);
        when(ssh.getCachedOs()).thenReturn("linux");

        OsDetector.DetectedOS result = OsDetector.detectOsSync(ssh, "windows");

        assertEquals(OsDetector.DetectedOS.LINUX, result);
        // No SSH commands should be issued when cache hits
        verify(ssh, never()).executeCommand(anyString(), anyInt(), any());
    }

    @Test
    public void testDetectOsSyncCacheHitMacos() throws Exception {
        SshClient ssh = mock(SshClient.class);
        when(ssh.getCachedOs()).thenReturn("macos");

        assertEquals(OsDetector.DetectedOS.MACOS, OsDetector.detectOsSync(ssh, "linux"));
        verify(ssh, never()).executeCommand(anyString(), anyInt(), any());
    }

    @Test
    public void testDetectOsSyncCacheHitWindows() throws Exception {
        SshClient ssh = mock(SshClient.class);
        when(ssh.getCachedOs()).thenReturn("windows");

        assertEquals(OsDetector.DetectedOS.WINDOWS, OsDetector.detectOsSync(ssh, "linux"));
        verify(ssh, never()).executeCommand(anyString(), anyInt(), any());
    }

    @Test
    public void testDetectOsSyncCacheNullFallsThrough() throws Exception {
        SshClient ssh = mock(SshClient.class);
        when(ssh.getCachedOs()).thenReturn(null);
        stubCommand(ssh, "uname -s", "Linux\n", 0);

        assertEquals(OsDetector.DetectedOS.LINUX, OsDetector.detectOsSync(ssh, "windows"));
        // Should have issued uname since cache was null
        verify(ssh).executeCommand(eq("uname -s"), anyInt(), any());
    }

    @Test
    public void testDetectOsSyncCacheUnrecognizedFallsThrough() throws Exception {
        SshClient ssh = mock(SshClient.class);
        when(ssh.getCachedOs()).thenReturn("freebsd");  // not linux/macos/windows
        stubCommand(ssh, "uname -s", "Linux\n", 0);

        // Unrecognized cache value should fall through to full detection
        assertEquals(OsDetector.DetectedOS.LINUX, OsDetector.detectOsSync(ssh, "macos"));
        verify(ssh).executeCommand(eq("uname -s"), anyInt(), any());
    }
}
