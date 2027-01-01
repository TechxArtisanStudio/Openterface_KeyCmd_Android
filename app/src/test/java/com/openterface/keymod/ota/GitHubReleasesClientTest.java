package com.openterface.keymod.ota;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** GitHub Releases client tests using local JSON samples and a fake transport (no network). */
public class GitHubReleasesClientTest {

    /** Local sample mirroring the GitHub releases API shape (newest first). */
    static final String SAMPLE_JSON = "[\n"
            + "  {\n"
            + "    \"tag_name\": \"v1.2.17\",\n"
            + "    \"name\": \"KeyMod firmware 1.2.17 (Beta)\",\n"
            + "    \"body\": \"Beta release notes\\n- fix pairing\\n- improve OTA\",\n"
            + "    \"published_at\": \"2027-01-01T09:30:00Z\",\n"
            + "    \"prerelease\": true,\n"
            + "    \"draft\": false,\n"
            + "    \"html_url\": \"https://github.com/TechxArtisanStudio/Openterface_KM/releases/tag/v1.2.17\",\n"
            + "    \"assets\": [\n"
            + "      {\"name\": \"openterface-km-firmware-keymod-plus-v10217.ota\", \"size\": 150001,"
            + " \"browser_download_url\": \"https://github.com/TechxArtisanStudio/Openterface_KM/releases/download/v1.2.17/openterface-km-firmware-keymod-plus-v10217.ota\","
            + " \"digest\": \"sha256:abcdef\"},\n"
            + "      {\"name\": \"openterface-km-firmware-keymod-plus-v1.2.bin\", \"size\": 204800,"
            + " \"browser_download_url\": \"https://github.com/TechxArtisanStudio/Openterface_KM/releases/download/v1.2.17/openterface-km-firmware-keymod-plus-v1.2.bin\"}\n"
            + "    ]\n"
            + "  },\n"
            + "  {\n"
            + "    \"tag_name\": \"v1.2.16\",\n"
            + "    \"name\": \"KeyMod firmware 1.2.16\",\n"
            + "    \"body\": \"Stable release notes\",\n"
            + "    \"published_at\": \"2026-12-20T08:00:00Z\",\n"
            + "    \"prerelease\": false,\n"
            + "    \"draft\": false,\n"
            + "    \"html_url\": \"https://github.com/TechxArtisanStudio/Openterface_KM/releases/tag/v1.2.16\",\n"
            + "    \"assets\": [\n"
            + "      {\"name\": \"openterface-km-firmware-keymod-plus-v10216.ota\", \"size\": 148000,"
            + " \"browser_download_url\": \"https://github.com/TechxArtisanStudio/Openterface_KM/releases/download/v1.2.16/openterface-km-firmware-keymod-plus-v10216.ota\"},\n"
            + "      {\"name\": \"openterface-km-firmware-keymod-mini-v10216.ota\", \"size\": 147000,"
            + " \"browser_download_url\": \"https://github.com/TechxArtisanStudio/Openterface_KM/releases/download/v1.2.16/openterface-km-firmware-keymod-mini-v10216.ota\"},\n"
            + "      {\"name\": \"openterface-km-firmware-kvmgo-v10216.ota\", \"size\": 146000,"
            + " \"browser_download_url\": \"https://github.com/TechxArtisanStudio/Openterface_KM/releases/download/v1.2.16/openterface-km-firmware-kvmgo-v10216.ota\"},\n"
            + "      {\"name\": \"openterface-km-firmware-mini-kvm-v10216.ota\", \"size\": 145000,"
            + " \"browser_download_url\": \"https://github.com/TechxArtisanStudio/Openterface_KM/releases/download/v1.2.16/openterface-km-firmware-mini-kvm-v10216.ota\"},\n"
            + "      {\"name\": \"openterface-km-firmware-keymod-plus-v1.2.hex\", \"size\": 512000,"
            + " \"browser_download_url\": \"https://github.com/TechxArtisanStudio/Openterface_KM/releases/download/v1.2.16/openterface-km-firmware-keymod-plus-v1.2.hex\"}\n"
            + "    ]\n"
            + "  },\n"
            + "  {\n"
            + "    \"tag_name\": \"v1.2.18\",\n"
            + "    \"name\": \"Draft release\",\n"
            + "    \"body\": \"\",\n"
            + "    \"published_at\": \"2027-01-02T00:00:00Z\",\n"
            + "    \"prerelease\": false,\n"
            + "    \"draft\": true,\n"
            + "    \"html_url\": \"\",\n"
            + "    \"assets\": [\n"
            + "      {\"name\": \"openterface-km-firmware-keymod-plus-v10218.ota\", \"size\": 151000,"
            + " \"browser_download_url\": \"https://example.invalid/draft.ota\"}\n"
            + "    ]\n"
            + "  },\n"
            + "  {\n"
            + "    \"tag_name\": \"v0.0.6\",\n"
            + "    \"name\": \"v0.0.6\",\n"
            + "    \"body\": \"Old release before the OTA pipeline\",\n"
            + "    \"published_at\": \"2026-11-18T00:00:00Z\",\n"
            + "    \"prerelease\": false,\n"
            + "    \"draft\": false,\n"
            + "    \"html_url\": \"https://github.com/TechxArtisanStudio/Openterface_KM/releases/tag/v0.0.6\",\n"
            + "    \"assets\": [\n"
            + "      {\"name\": \"openterface-km-firmware-keymod-plus.bin\", \"size\": 204800,"
            + " \"browser_download_url\": \"https://github.com/TechxArtisanStudio/Openterface_KM/releases/download/v0.0.6/openterface-km-firmware-keymod-plus.bin\"},\n"
            + "      {\"name\": \"openterface-km-firmware-keymod-plus.hex\", \"size\": 620000,"
            + " \"browser_download_url\": \"https://github.com/TechxArtisanStudio/Openterface_KM/releases/download/v0.0.6/openterface-km-firmware-keymod-plus.hex\"}\n"
            + "    ]\n"
            + "  },\n"
            + "  {\n"
            + "    \"tag_name\": \"not-a-version\",\n"
            + "    \"name\": \"Nightly\",\n"
            + "    \"prerelease\": false,\n"
            + "    \"draft\": false,\n"
            + "    \"assets\": []\n"
            + "  }\n"
            + "]";

    // ------------------------------------------------------------- JSON parsing

    @Test
    public void parsesSampleJsonFields() throws Exception {
        List<FirmwareRelease> releases = GitHubReleasesClient.parseReleases(SAMPLE_JSON);
        assertEquals(5, releases.size());

        FirmwareRelease beta = releases.get(0);
        assertEquals("v1.2.17", beta.tag);
        assertEquals(10217L, beta.otaVersion);
        assertEquals("KeyMod firmware 1.2.17 (Beta)", beta.name);
        assertEquals("Beta release notes\n- fix pairing\n- improve OTA", beta.notes);
        assertEquals("2027-01-01T09:30:00Z", beta.publishedAt);
        assertTrue(beta.prerelease);
        assertFalse(beta.draft);
        assertTrue(beta.htmlUrl.endsWith("/releases/tag/v1.2.17"));
        assertEquals(2, beta.assets.size());
        assertEquals("openterface-km-firmware-keymod-plus-v10217.ota",
                beta.assets.get(0).name);
        assertEquals(150001L, beta.assets.get(0).size);
        assertEquals("sha256:abcdef", beta.assets.get(0).digest);
        assertTrue(beta.assets.get(0).browserDownloadUrl.endsWith(".ota"));

        FirmwareRelease stable = releases.get(1);
        assertEquals(10216L, stable.otaVersion);
        assertFalse(stable.prerelease);
        assertNull(stable.assets.get(0).digest);

        FirmwareRelease draft = releases.get(2);
        assertTrue(draft.draft);
        assertEquals(10218L, draft.otaVersion);

        FirmwareRelease old = releases.get(3);
        assertEquals("v0.0.6", old.tag);
        assertEquals(6L, old.otaVersion);

        FirmwareRelease invalid = releases.get(4);
        assertEquals(-1L, invalid.otaVersion);
        assertTrue(invalid.assets.isEmpty());
    }

    @Test
    public void missingOptionalFieldsDoNotCrash() throws Exception {
        String json = "[\n"
                + "  {\"tag_name\": \"v1.2.20\"},\n"
                + "  {\"tag_name\": \"v1.2.21\", \"prerelease\": false, \"assets\": null},\n"
                + "  {\"tag_name\": \"v1.2.22\", \"assets\": [{\"name\": \"\"}, null, 5]},\n"
                + "  {\"name\": \"no tag\", \"prerelease\": true, \"assets\": []},\n"
                + "  null,\n"
                + "  \"nope\"\n"
                + "]";
        List<FirmwareRelease> releases = GitHubReleasesClient.parseReleases(json);
        assertEquals(4, releases.size());

        FirmwareRelease minimal = releases.get(0);
        assertEquals("v1.2.20", minimal.tag);
        assertEquals(10220L, minimal.otaVersion);
        assertEquals("", minimal.name);
        assertEquals("", minimal.notes);
        assertEquals("", minimal.publishedAt);
        assertFalse(minimal.prerelease);
        assertFalse(minimal.draft);
        assertTrue(minimal.assets.isEmpty());
        assertNull(minimal.otaAssetName);

        FirmwareRelease nullAssets = releases.get(1);
        assertTrue(nullAssets.assets.isEmpty());
        assertFalse(nullAssets.prerelease);

        // Assets with empty names / non-object entries are skipped.
        assertTrue(releases.get(2).assets.isEmpty());

        // Missing tag -> unparseable OTA version (-1), later dropped by the filter.
        assertEquals(-1L, releases.get(3).otaVersion);
        assertTrue(releases.get(3).prerelease);
    }

    @Test
    public void invalidResponsesRaiseApiException() {
        try {
            GitHubReleasesClient.parseReleases("not json");
            fail("expected GitHubApiException");
        } catch (GitHubReleasesClient.GitHubApiException expected) {
            assertEquals(-1, expected.httpCode);
        }
        try {
            GitHubReleasesClient.parseReleases("{\"message\": \"Not Found\"}");
            fail("expected GitHubApiException");
        } catch (GitHubReleasesClient.GitHubApiException expected) {
            assertEquals(-1, expected.httpCode);
        }
        try {
            GitHubReleasesClient.parseReleases("");
            fail("expected GitHubApiException");
        } catch (GitHubReleasesClient.GitHubApiException expected) {
            assertFalse(expected.rateLimited);
        }
    }

    @Test
    public void sampleJsonFiltersForStableAndBetaChannels() throws Exception {
        List<FirmwareRelease> raw = GitHubReleasesClient.parseReleases(SAMPLE_JSON);

        List<FirmwareRelease> stable = ReleaseFilter.filter(raw, false, "keymod-plus");
        assertEquals(1, stable.size());
        assertEquals("v1.2.16", stable.get(0).tag);
        assertEquals(148000L, stable.get(0).otaAssetSize);

        List<FirmwareRelease> beta = ReleaseFilter.filter(raw, true, "keymod-plus");
        assertEquals(2, beta.size());
        assertEquals("v1.2.17", beta.get(0).tag);
        assertTrue(beta.get(0).prerelease);
        assertEquals("v1.2.16", beta.get(1).tag);

        // Drafts and invalid tags are never returned.
        for (FirmwareRelease r : beta) {
            assertFalse(r.draft);
            assertFalse("not-a-version".equals(r.tag));
            assertTrue(r.otaVersion > 0);
        }

        // hw_id 1 / 2 resolve to their own products.
        List<FirmwareRelease> kvmgo = ReleaseFilter.filter(raw, false, "kvmgo");
        assertEquals(1, kvmgo.size());
        assertEquals("openterface-km-firmware-kvmgo-v10216.ota", kvmgo.get(0).otaAssetName);
        List<FirmwareRelease> miniKvm = ReleaseFilter.filter(raw, false, "mini-kvm");
        assertEquals(1, miniKvm.size());
        assertEquals("openterface-km-firmware-mini-kvm-v10216.ota", miniKvm.get(0).otaAssetName);

        // KeyMod Mini picks its own asset from the same release.
        List<FirmwareRelease> keymodMini = ReleaseFilter.filter(raw, false, "keymod-mini");
        assertEquals(1, keymodMini.size());
        assertEquals("openterface-km-firmware-keymod-mini-v10216.ota",
                keymodMini.get(0).otaAssetName);

        // Using only the old v0.0.6 release (no .ota) gives the empty state.
        List<FirmwareRelease> oldOnly = GitHubReleasesClient.parseReleases(
                "[{\"tag_name\":\"v0.0.6\",\"prerelease\":false,\"draft\":false,"
                        + "\"assets\":[{\"name\":\"openterface-km-firmware-keymod-plus.bin\","
                        + "\"size\":204800,\"browser_download_url\":\"https://example.invalid/a.bin\"}]}]");
        assertTrue(ReleaseFilter.filter(oldOnly, true, "keymod-plus").isEmpty());
    }

    // ------------------------------------------------------------- caching / HTTP mapping

    static final class FakeTransport implements GitHubReleasesClient.HttpTransport {
        final AtomicInteger calls = new AtomicInteger();
        GitHubReleasesClient.HttpResponse response;

        FakeTransport(GitHubReleasesClient.HttpResponse response) {
            this.response = response;
        }

        @Override
        public GitHubReleasesClient.HttpResponse get(String url, Map<String, String> headers)
                throws IOException {
            calls.incrementAndGet();
            return response;
        }
    }

    @Test
    public void cachesResponsesAndHonoursForceRefreshAndTtl() throws Exception {
        Map<String, String> headers = new HashMap<>();
        headers.put("Content-Type", "application/json");
        FakeTransport transport = new FakeTransport(
                new GitHubReleasesClient.HttpResponse(200, SAMPLE_JSON, headers));
        AtomicLong now = new AtomicLong(1_000_000L);
        GitHubReleasesClient client = new GitHubReleasesClient(transport, now::get,
                GitHubReleasesClient.CACHE_TTL_MS);

        List<FirmwareRelease> first = client.getReleases(false);
        assertEquals(5, first.size());
        assertEquals(1, transport.calls.get());

        // Cached within TTL: no extra request.
        List<FirmwareRelease> second = client.getReleases(false);
        assertEquals(5, second.size());
        assertEquals(1, transport.calls.get());

        // Cache expiry triggers a new request.
        now.addAndGet(GitHubReleasesClient.CACHE_TTL_MS + 1);
        client.getReleases(false);
        assertEquals(2, transport.calls.get());

        // Explicit refresh always hits the transport.
        client.getReleases(true);
        assertEquals(3, transport.calls.get());

        // clearCache forces the next call to fetch again.
        client.clearCache();
        assertNull(client.peekCache());
        client.getReleases(false);
        assertEquals(4, transport.calls.get());
    }

    @Test
    public void rateLimit403MapsResetTimeWithoutRetrying() throws Exception {
        Map<String, String> headers = new HashMap<>();
        headers.put("X-RateLimit-Remaining", "0");
        headers.put("X-RateLimit-Reset", "1900000000");
        FakeTransport transport = new FakeTransport(
                new GitHubReleasesClient.HttpResponse(403,
                        "{\"message\":\"API rate limit exceeded\"}", headers));
        AtomicLong now = new AtomicLong(1_900_000_000_000L / 1000L * 1000L);
        GitHubReleasesClient client = new GitHubReleasesClient(transport, now::get,
                GitHubReleasesClient.CACHE_TTL_MS);

        try {
            client.getReleases(false);
            fail("expected rate limit exception");
        } catch (GitHubReleasesClient.GitHubApiException e) {
            assertTrue(e.rateLimited);
            assertEquals(403, e.httpCode);
            assertEquals(1900000000L, e.rateLimitResetEpochSeconds);
        }
        // No automatic retry loop, and the failed response was not cached.
        assertEquals(1, transport.calls.get());
        assertNull(client.peekCache());
    }

    @Test
    public void serverErrorIsNotReportedAsRateLimit() throws Exception {
        FakeTransport transport = new FakeTransport(
                new GitHubReleasesClient.HttpResponse(500, "oops", Collections.emptyMap()));
        GitHubReleasesClient client = new GitHubReleasesClient(transport,
                () -> 1_000_000L, GitHubReleasesClient.CACHE_TTL_MS);
        try {
            client.getReleases(false);
            fail("expected API exception");
        } catch (GitHubReleasesClient.GitHubApiException e) {
            assertFalse(e.rateLimited);
            assertEquals(500, e.httpCode);
        }
        assertEquals(1, transport.calls.get());
    }

    @Test
    public void networkErrorPropagatesAndServesNothing() throws Exception {
        GitHubReleasesClient.HttpTransport failing = (url, headers) -> {
            throw new IOException("offline");
        };
        GitHubReleasesClient client = new GitHubReleasesClient(failing,
                () -> 1_000_000L, GitHubReleasesClient.CACHE_TTL_MS);
        try {
            client.getReleases(false);
            fail("expected IOException");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().toLowerCase(Locale.US).contains("offline"));
        }
    }

    @Test
    public void releaseUrlAndHeadersMatchSpec() {
        assertEquals("https://api.github.com/repos/TechxArtisanStudio/Openterface_KM/releases?per_page=30",
                GitHubReleasesClient.RELEASES_URL);
        assertNotNull(GitHubReleasesClient.defaultTransport());
    }
}
