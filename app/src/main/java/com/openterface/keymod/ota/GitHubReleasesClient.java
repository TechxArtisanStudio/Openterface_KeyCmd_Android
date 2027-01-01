package com.openterface.keymod.ota;

import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Fetches the firmware repository's GitHub Releases list.
 *
 * <p>Unauthenticated GitHub API is limited to 60 requests/hour/IP, so results are cached in
 * memory for a few minutes and the UI only fetches on page entry or an explicit refresh.
 * HTTP 403/429 rate-limit responses are mapped to {@link GitHubApiException} carrying the
 * reset timestamp; callers show a message and do not retry automatically.
 */
public class GitHubReleasesClient {

    public static final String REPO = "TechxArtisanStudio/Openterface_KM";
    public static final String RELEASES_URL =
            "https://api.github.com/repos/" + REPO + "/releases?per_page=30";
    public static final long CACHE_TTL_MS = 5 * 60 * 1000L;
    public static final String API_VERSION = "2022-11-28";
    public static final String USER_AGENT = "KeyCmd-Android";

    /** Minimal HTTP GET abstraction so tests can inject local JSON without touching the network. */
    public interface HttpTransport {
        HttpResponse get(String url, Map<String, String> headers) throws IOException;
    }

    public static final class HttpResponse {
        public final int code;
        public final String body;
        public final Map<String, String> headers;

        public HttpResponse(int code, @Nullable String body, @Nullable Map<String, String> headers) {
            this.code = code;
            this.body = body == null ? "" : body;
            Map<String, String> lower = new HashMap<>();
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    if (e.getKey() != null) {
                        lower.put(e.getKey().toLowerCase(java.util.Locale.US),
                                e.getValue() == null ? "" : e.getValue());
                    }
                }
            }
            this.headers = Collections.unmodifiableMap(lower);
        }

        @Nullable
        public String header(String name) {
            return headers.get(name.toLowerCase(java.util.Locale.US));
        }
    }

    /** Error response from the GitHub API (non-200 or invalid JSON). */
    public static final class GitHubApiException extends Exception {
        public final int httpCode;
        public final boolean rateLimited;
        /** Epoch seconds when the rate limit resets, or 0 when unknown. */
        public final long rateLimitResetEpochSeconds;

        public GitHubApiException(int httpCode, String message) {
            this(httpCode, message, false, 0);
        }

        public GitHubApiException(int httpCode, String message, boolean rateLimited,
                                  long rateLimitResetEpochSeconds) {
            super(message);
            this.httpCode = httpCode;
            this.rateLimited = rateLimited;
            this.rateLimitResetEpochSeconds = rateLimitResetEpochSeconds;
        }
    }

    private final HttpTransport transport;
    private final LongSupplier clock;
    private final long cacheTtlMs;
    private final Object lock = new Object();

    @Nullable private List<FirmwareRelease> cache;
    private long cacheAtMs;

    public GitHubReleasesClient() {
        this(defaultTransport(), System::currentTimeMillis, CACHE_TTL_MS);
    }

    /** Test seam: inject transport, clock and TTL. */
    public GitHubReleasesClient(HttpTransport transport, LongSupplier clock, long cacheTtlMs) {
        this.transport = transport;
        this.clock = clock;
        this.cacheTtlMs = cacheTtlMs;
    }

    /**
     * Returns the parsed releases (newest first as returned by GitHub). Serves the in-memory
     * cache when it is still fresh unless {@code forceRefresh} is true.
     */
    public List<FirmwareRelease> getReleases(boolean forceRefresh)
            throws GitHubApiException, IOException {
        synchronized (lock) {
            long now = clock.getAsLong();
            if (!forceRefresh && cache != null && now - cacheAtMs < cacheTtlMs) {
                return cache;
            }
            HttpResponse resp = transport.get(RELEASES_URL, requestHeaders());
            if (resp.code != HttpURLConnection.HTTP_OK) {
                throw toApiException(resp, now);
            }
            List<FirmwareRelease> parsed = parseReleases(resp.body);
            cache = Collections.unmodifiableList(parsed);
            cacheAtMs = clock.getAsLong();
            return cache;
        }
    }

    /** Drops the cached list (e.g. after a successful update). */
    public void clearCache() {
        synchronized (lock) {
            cache = null;
            cacheAtMs = 0;
        }
    }

    @Nullable
    public List<FirmwareRelease> peekCache() {
        synchronized (lock) {
            return cache;
        }
    }

    private GitHubApiException toApiException(HttpResponse resp, long nowMs) {
        String remaining = resp.header("x-ratelimit-remaining");
        String resetHeader = resp.header("x-ratelimit-reset");
        long resetEpoch = parseLong(resetHeader, 0);
        boolean rateLimited = false;
        if (resp.code == 403 || resp.code == 429) {
            if ("0".equals(remaining) || resp.code == 429 || resetHeader != null) {
                rateLimited = true;
            }
            if (resetEpoch <= 0) {
                long retryAfter = parseLong(resp.header("retry-after"), -1);
                if (retryAfter > 0) {
                    resetEpoch = nowMs / 1000L + retryAfter;
                }
            }
        }
        String message = "GitHub API request failed (HTTP " + resp.code + ")"
                + (rateLimited ? ", rate limit exceeded" : "");
        return new GitHubApiException(resp.code, message, rateLimited, resetEpoch);
    }

    private static Map<String, String> requestHeaders() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Accept", "application/vnd.github+json");
        headers.put("X-GitHub-Api-Version", API_VERSION);
        headers.put("User-Agent", USER_AGENT);
        return headers;
    }

    // ---------------------------------------------------------------- parsing

    /**
     * Parses a GitHub releases JSON array. Missing optional fields fall back to safe defaults
     * (prerelease/draft = false, empty notes/assets) and never crash.
     */
    public static List<FirmwareRelease> parseReleases(@Nullable String json)
            throws GitHubApiException {
        if (json == null || json.trim().isEmpty()) {
            throw new GitHubApiException(-1, "Empty response from GitHub");
        }
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (JsonSyntaxException e) {
            throw new GitHubApiException(-1, "Invalid JSON from GitHub: " + e.getMessage());
        }
        if (root == null || !root.isJsonArray()) {
            throw new GitHubApiException(-1, "Unexpected GitHub response (expected an array)");
        }
        List<FirmwareRelease> out = new ArrayList<>();
        JsonArray array = root.getAsJsonArray();
        for (JsonElement element : array) {
            if (element == null || !element.isJsonObject()) {
                continue;
            }
            JsonObject o = element.getAsJsonObject();
            String tag = getString(o, "tag_name");
            long ota = ReleaseFilter.parseTagToOta(tag);
            String name = getString(o, "name");
            String notes = getString(o, "body");
            String publishedAt = getString(o, "published_at");
            boolean prerelease = getBoolean(o, "prerelease", false);
            boolean draft = getBoolean(o, "draft", false);
            String htmlUrl = getString(o, "html_url");

            List<FirmwareRelease.Asset> assets = new ArrayList<>();
            JsonElement assetsEl = o.get("assets");
            if (assetsEl != null && assetsEl.isJsonArray()) {
                for (JsonElement ae : assetsEl.getAsJsonArray()) {
                    if (ae == null || !ae.isJsonObject()) {
                        continue;
                    }
                    JsonObject ao = ae.getAsJsonObject();
                    String assetName = getString(ao, "name");
                    if (assetName == null || assetName.isEmpty()) {
                        continue;
                    }
                    long size = getLong(ao, "size", 0);
                    String url = getString(ao, "browser_download_url");
                    String digest = getString(ao, "digest");
                    assets.add(new FirmwareRelease.Asset(assetName, size, url, digest));
                }
            }
            out.add(new FirmwareRelease(tag, ota, name, notes, publishedAt, prerelease, draft,
                    htmlUrl, null, null, 0, null, assets));
        }
        return out;
    }

    @Nullable
    private static String getString(JsonObject o, String key) {
        JsonElement el = o.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return null;
        }
        try {
            return el.getAsString();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static boolean getBoolean(JsonObject o, String key, boolean fallback) {
        JsonElement el = o.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return el.getAsBoolean();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static long getLong(JsonObject o, String key, long fallback) {
        JsonElement el = o.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return el.getAsLong();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static long parseLong(@Nullable String s, long fallback) {
        if (s == null || s.trim().isEmpty()) {
            return fallback;
        }
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    // ---------------------------------------------------------------- default HTTP

    public static HttpTransport defaultTransport() {
        return new HttpTransport() {
            @Override
            public HttpResponse get(String url, Map<String, String> headers) throws IOException {
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                try {
                    conn.setRequestMethod("GET");
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(30000);
                    conn.setInstanceFollowRedirects(true);
                    for (Map.Entry<String, String> e : headers.entrySet()) {
                        conn.setRequestProperty(e.getKey(), e.getValue());
                    }
                    int code = conn.getResponseCode();
                    InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                    String body = readBody(in);
                    Map<String, String> respHeaders = new HashMap<>();
                    for (Map.Entry<String, List<String>> e : conn.getHeaderFields().entrySet()) {
                        if (e.getKey() != null && e.getValue() != null && !e.getValue().isEmpty()) {
                            respHeaders.put(e.getKey(), e.getValue().get(0));
                        }
                    }
                    return new HttpResponse(code, body, respHeaders);
                } finally {
                    conn.disconnect();
                }
            }
        };
    }

    @Nullable
    private static String readBody(@Nullable InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                if (out.size() > 4 * 1024 * 1024) {
                    throw new IOException("GitHub response too large");
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            in.close();
        }
    }
}
