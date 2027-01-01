package com.openterface.keymod.ota;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * Downloads a release asset via its {@code browser_download_url}. GitHub answers with a 302
 * redirect to objects.githubusercontent.com, so redirects are followed manually (HTTPS only)
 * while reporting progress and honouring cancellation. The whole .ota package (~150 KB) is
 * buffered in memory, its size is checked against the GitHub asset size (one retry on
 * mismatch) and the optional {@code sha256:} digest is verified when present.
 */
public final class FirmwareDownloader {
    private FirmwareDownloader() {
    }

    /** Sanity cap: valid .ota packages are well under 200 KB. */
    public static final int MAX_PACKAGE_BYTES = 4 * 1024 * 1024;
    public static final int MAX_REDIRECTS = 5;
    public static final int CONNECT_TIMEOUT_MS = 20000;
    public static final int READ_TIMEOUT_MS = 45000;

    public interface ProgressListener {
        void onProgress(long received, long total);
    }

    /**
     * Downloads the asset bytes.
     *
     * @param url            HTTPS asset URL (browser_download_url)
     * @param expectedSize   asset size from the GitHub API, or <= 0 to skip the size check
     * @param digest         optional {@code sha256:<hex>} digest from the GitHub API
     * @param progress       optional progress callback (bytes received, total or -1)
     * @param cancel         optional cancellation token
     * @throws IOException   network failure, bad HTTP status, size or digest mismatch
     * @throws OtaException  LOCAL_CANCELLED when cancelled
     */
    public static byte[] download(String url, long expectedSize, @Nullable String digest,
                                  @Nullable ProgressListener progress,
                                  @Nullable OtaSession.CancelToken cancel)
            throws IOException, OtaException {
        if (url == null || url.trim().isEmpty()) {
            throw new IOException("Download URL is empty");
        }
        int attempts = expectedSize > 0 ? 2 : 1;
        IOException lastError = null;
        for (int attempt = 0; attempt < attempts; attempt++) {
            checkCancelled(cancel);
            try {
                byte[] data = fetch(url, expectedSize, progress, cancel);
                verifyDigest(data, digest);
                return data;
            } catch (SizeMismatchException e) {
                lastError = e;
                // Size mismatch: retry once, then report the failure.
            }
        }
        throw lastError != null ? lastError : new IOException("Download failed");
    }

    private static final class SizeMismatchException extends IOException {
        SizeMismatchException(String message) {
            super(message);
        }
    }

    private static byte[] fetch(String initialUrl, long expectedSize,
                                @Nullable ProgressListener progress,
                                @Nullable OtaSession.CancelToken cancel)
            throws IOException, OtaException {
        String current = initialUrl;
        for (int redirect = 0; redirect <= MAX_REDIRECTS; redirect++) {
            requireHttps(current);
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            try {
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                conn.setInstanceFollowRedirects(false);
                conn.setRequestProperty("User-Agent", GitHubReleasesClient.USER_AGENT);
                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String location = conn.getHeaderField("Location");
                    if (location == null || location.trim().isEmpty()) {
                        throw new IOException("Redirect without Location header (HTTP " + code + ")");
                    }
                    current = new URL(new URL(current), location.trim()).toString();
                    continue;
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    throw new IOException("Download failed (HTTP " + code + ")");
                }
                long contentLength = conn.getContentLengthLong();
                long total = expectedSize > 0 ? expectedSize
                        : (contentLength > 0 ? contentLength : -1);
                long received = 0;
                if (progress != null) {
                    progress.onProgress(0, total);
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                try (InputStream in = conn.getInputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        checkCancelled(cancel);
                        out.write(buf, 0, n);
                        received += n;
                        if (out.size() > MAX_PACKAGE_BYTES) {
                            throw new IOException(
                                    "Downloaded file is too large to be a firmware package");
                        }
                        if (progress != null) {
                            progress.onProgress(received, total);
                        }
                    }
                }
                byte[] data = out.toByteArray();
                if (expectedSize > 0 && data.length != expectedSize) {
                    throw new SizeMismatchException("Size mismatch: downloaded " + data.length
                            + " bytes, expected " + expectedSize);
                }
                return data;
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    private static void requireHttps(String url) throws IOException {
        if (!url.toLowerCase(Locale.US).startsWith("https://")) {
            throw new IOException("Only HTTPS downloads are allowed");
        }
    }

    private static void checkCancelled(@Nullable OtaSession.CancelToken cancel)
            throws OtaException {
        if (cancel != null && cancel.isCancelled()) {
            throw new OtaException(OtaException.LOCAL_CANCELLED, "Download cancelled");
        }
    }

    static void verifyDigest(byte[] data, @Nullable String digest) throws IOException {
        String expected = sha256FromDigest(digest);
        if (expected == null) {
            return;
        }
        String actual = sha256Hex(data);
        if (!actual.equals(expected)) {
            throw new IOException("SHA-256 mismatch: downloaded " + actual
                    + ", expected " + expected);
        }
    }

    static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(data);
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format(Locale.US, "%02x", b & 0xFF));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /** Extracts the sha256 hex part from {@code sha256:<hex>}, or null when absent/unsupported. */
    @Nullable
    public static String sha256FromDigest(@Nullable String digest) {
        if (digest == null) {
            return null;
        }
        String d = digest.trim().toLowerCase(Locale.US);
        if (!d.startsWith("sha256:")) {
            return null;
        }
        String hex = d.substring("sha256:".length()).trim();
        return hex.isEmpty() ? null : hex;
    }
}
