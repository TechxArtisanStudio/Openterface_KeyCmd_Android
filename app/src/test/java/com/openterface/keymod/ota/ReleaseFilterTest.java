package com.openterface.keymod.ota;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Pure release filtering / version selection / upgradeability tests (no network). */
public class ReleaseFilterTest {

    // ------------------------------------------------------------- helpers

    static FirmwareRelease.Asset asset(String name, long size) {
        return new FirmwareRelease.Asset(name, size,
                "https://github.com/TechxArtisanStudio/Openterface_KM/releases/download/v1.2.16/" + name,
                null);
    }

    static FirmwareRelease release(String tag, boolean prerelease, boolean draft,
                                   FirmwareRelease.Asset... assets) {
        return new FirmwareRelease(tag, ReleaseFilter.parseTagToOta(tag), "Release " + tag,
                "- item one\n- item two", "2027-01-01T10:00:00Z", prerelease, draft,
                "https://github.com/TechxArtisanStudio/Openterface_KM/releases/tag/" + tag,
                null, null, 0, null, Arrays.asList(assets));
    }

    static OtaInfo info(int hwId, long installed, long floor) {
        return new OtaInfo(0, 1, hwId, false, installed, floor,
                OtaProtocol.OTA_MAX_COMP_SIZE, OtaProtocol.OTA_APP_SIZE, 0,
                OtaProtocol.META_OK, 0, OtaProtocol.META_OK, 1);
    }

    // ------------------------------------------------------------- tag parsing

    @Test
    public void parseTagToOta() {
        assertEquals(10215L, ReleaseFilter.parseTagToOta("v1.2.15"));
        assertEquals(7L, ReleaseFilter.parseTagToOta("v0.0.7"));
        assertEquals(10203L, ReleaseFilter.parseTagToOta("1.2.3"));
        assertEquals(-1L, ReleaseFilter.parseTagToOta("v1.2"));
        assertEquals(-1L, ReleaseFilter.parseTagToOta("v1.2.3-beta"));
        assertEquals(-1L, ReleaseFilter.parseTagToOta("nightly"));
        assertEquals(-1L, ReleaseFilter.parseTagToOta(""));
        assertEquals(-1L, ReleaseFilter.parseTagToOta(null));
        assertEquals(-1L, ReleaseFilter.parseTagToOta("v1.100.0"));
        assertEquals(-1L, ReleaseFilter.parseTagToOta("v1.2.100"));
    }

    @Test
    public void formatVersion() {
        assertEquals("v1.2.15", ReleaseFilter.formatVersion(10215));
        assertEquals("7", ReleaseFilter.formatVersion(7));
        assertEquals("v1.0.0", ReleaseFilter.formatVersion(10000));
        assertEquals("42", ReleaseFilter.formatVersion(42));
    }

    // ------------------------------------------------------------- product mapping

    @Test
    public void hwIdMapsToProduct() {
        assertEquals("kvmgo", ReleaseFilter.productForHwId(1));
        assertEquals("mini-kvm", ReleaseFilter.productForHwId(2));
        assertEquals("keymod-plus", ReleaseFilter.productForHwId(3));
        assertNull(ReleaseFilter.productForHwId(0));
        assertNull(ReleaseFilter.productForHwId(9));

        assertEquals("keymod-plus", ReleaseFilter.assetProductFor(3, null));
        assertEquals("keymod-plus", ReleaseFilter.assetProductFor(3, "keymod-plus"));
        assertEquals("keymod-mini", ReleaseFilter.assetProductFor(3, "keymod-mini"));
        assertEquals("kvmgo", ReleaseFilter.assetProductFor(1, "keymod-mini"));
        assertEquals("mini-kvm", ReleaseFilter.assetProductFor(2, null));
        assertNull(ReleaseFilter.assetProductFor(9, null));

        assertEquals("openterface-km-firmware-keymod-plus-v10216.ota",
                ReleaseFilter.expectedAssetName("keymod-plus", 10216));
    }

    // ------------------------------------------------------------- filtering

    @Test
    public void stableAndBetaChannelFiltering() {
        List<FirmwareRelease> raw = Arrays.asList(
                release("v1.2.16", false, false,
                        asset("openterface-km-firmware-keymod-plus-v10216.ota", 150000)),
                release("v1.2.17", true, false,
                        asset("openterface-km-firmware-keymod-plus-v10217.ota", 150000)),
                release("v1.2.18", false, true,
                        asset("openterface-km-firmware-keymod-plus-v10218.ota", 150000)));

        List<FirmwareRelease> stable = ReleaseFilter.filter(raw, false, "keymod-plus");
        assertEquals(1, stable.size());
        assertEquals("v1.2.16", stable.get(0).tag);
        assertFalse(stable.get(0).prerelease);

        List<FirmwareRelease> beta = ReleaseFilter.filter(raw, true, "keymod-plus");
        assertEquals(2, beta.size());
        assertEquals("v1.2.17", beta.get(0).tag); // sorted by ota descending
        assertTrue(beta.get(0).prerelease);
        assertEquals("v1.2.16", beta.get(1).tag);
        assertFalse(beta.get(1).prerelease);

        // Drafts are never shown, even on the Beta channel.
        for (FirmwareRelease r : beta) {
            assertFalse(r.draft);
            assertFalse("v1.2.18".equals(r.tag));
        }
    }

    @Test
    public void assetSelectionIgnoresNonOtaAssetsAndWrongVersion() {
        List<FirmwareRelease> raw = Collections.singletonList(
                release("v1.2.16", false, false,
                        asset("openterface-km-firmware-keymod-plus-v1.2.bin", 1024),
                        asset("openterface-km-firmware-keymod-plus-v10216.hex", 2048),
                        asset("openterface-km-firmware-keymod-plus-v10216.elf", 4096),
                        asset("openterface-km-firmware-keymod-plus-v10216.map", 128),
                        asset("openterface-km-firmware-keymod-plus-v10215.ota", 150000),
                        asset("openterface-km-firmware-keymod-plus-v10216.ota", 148000)));

        List<FirmwareRelease> out = ReleaseFilter.filter(raw, false, "keymod-plus");
        assertEquals(1, out.size());
        FirmwareRelease rel = out.get(0);
        assertTrue(rel.hasOtaAsset());
        assertEquals("openterface-km-firmware-keymod-plus-v10216.ota", rel.otaAssetName);
        assertEquals(148000L, rel.otaAssetSize);
        assertTrue(rel.otaAssetUrl.endsWith("openterface-km-firmware-keymod-plus-v10216.ota"));

        // Different product (hw_id 1 / 2) finds no asset in this release.
        assertTrue(ReleaseFilter.filter(raw, false, "kvmgo").isEmpty());
        assertTrue(ReleaseFilter.filter(raw, false, "mini-kvm").isEmpty());
    }

    @Test
    public void hw3SelectsKeymodPlusOrMiniAsset() {
        List<FirmwareRelease> raw = Collections.singletonList(
                release("v1.2.16", false, false,
                        asset("openterface-km-firmware-keymod-plus-v10216.ota", 150000),
                        asset("openterface-km-firmware-keymod-mini-v10216.ota", 149000)));

        List<FirmwareRelease> plus = ReleaseFilter.filter(raw, false, "keymod-plus");
        assertEquals(1, plus.size());
        assertEquals("openterface-km-firmware-keymod-plus-v10216.ota", plus.get(0).otaAssetName);

        List<FirmwareRelease> mini = ReleaseFilter.filter(raw, false, "keymod-mini");
        assertEquals(1, mini.size());
        assertEquals("openterface-km-firmware-keymod-mini-v10216.ota", mini.get(0).otaAssetName);
        assertEquals(149000L, mini.get(0).otaAssetSize);
    }

    @Test
    public void releaseWithoutOtaYieldEmptyState() {
        // Current upstream releases (v0.0.x) only ship .bin/.hex images and no .ota asset.
        List<FirmwareRelease> raw = Arrays.asList(
                release("v0.0.6", false, false,
                        asset("openterface-km-firmware-keymod-plus.bin", 200000),
                        asset("openterface-km-firmware-keymod-plus.hex", 600000)),
                release("v0.0.5", false, false,
                        asset("openterface-km-firmware-kvmgo.bin", 180000)),
                release("nightly-build", false, false,
                        asset("openterface-km-firmware-keymod-plus-v10216.ota", 150000)));

        assertTrue(ReleaseFilter.filter(raw, false, "keymod-plus").isEmpty());
        assertTrue(ReleaseFilter.filter(raw, true, "keymod-plus").isEmpty());
        assertFalse(ReleaseFilter.hasProductAsset(raw, "keymod-plus"));
    }

    @Test
    public void sortingDescendingAndLatestUpgradable() {
        List<FirmwareRelease> raw = Arrays.asList(
                release("v1.2.15", false, false,
                        asset("openterface-km-firmware-keymod-plus-v10215.ota", 150000)),
                release("v1.2.17", false, false,
                        asset("openterface-km-firmware-keymod-plus-v10217.ota", 150000)),
                release("v1.2.16", false, false,
                        asset("openterface-km-firmware-keymod-plus-v10216.ota", 150000)),
                release("v1.2.14", false, false,
                        asset("openterface-km-firmware-keymod-plus-v10214.ota", 150000)));

        List<FirmwareRelease> sorted = ReleaseFilter.filter(raw, false, "keymod-plus");
        assertEquals(4, sorted.size());
        assertEquals(10217L, sorted.get(0).otaVersion);
        assertEquals(10216L, sorted.get(1).otaVersion);
        assertEquals(10215L, sorted.get(2).otaVersion);
        assertEquals(10214L, sorted.get(3).otaVersion);

        OtaInfo dev = info(3, 10215, 10215);
        FirmwareRelease latest = ReleaseFilter.latestUpgradable(sorted, dev);
        assertNotNull(latest);
        assertEquals("v1.2.17", latest.tag);

        // With a floor above the newest release nothing is upgradable.
        assertNull(ReleaseFilter.latestUpgradable(sorted, info(3, 10215, 10300)));
    }

    // ------------------------------------------------------------- upgradeability

    @Test
    public void upgradeabilityRequiresNewerThanInstalledAndAtLeastFloor() {
        OtaInfo dev = info(3, 10215, 10215);
        assertEquals(ReleaseFilter.UPGRADE_OK,
                ReleaseFilter.upgradeability(dev, 10216));
        assertEquals(ReleaseFilter.UPGRADE_NOT_NEWER,
                ReleaseFilter.upgradeability(dev, 10215));
        assertEquals(ReleaseFilter.UPGRADE_NOT_NEWER,
                ReleaseFilter.upgradeability(dev, 10000));

        // Upstream tags v0.0.x (ota 1..6) are older than the bench device (installed 10215).
        assertEquals(ReleaseFilter.UPGRADE_NOT_NEWER,
                ReleaseFilter.upgradeability(dev, 6));

        // Newer than installed but below the rollback floor -> rejected by the device.
        OtaInfo highFloor = info(3, 10000, 10215);
        assertEquals(ReleaseFilter.UPGRADE_BELOW_FLOOR,
                ReleaseFilter.upgradeability(highFloor, 10210));
        assertEquals(ReleaseFilter.UPGRADE_OK,
                ReleaseFilter.upgradeability(highFloor, 10215));
        assertEquals(ReleaseFilter.UPGRADE_BELOW_FLOOR,
                ReleaseFilter.upgradeability(info(3, 10215, 10300), 10216));

        assertEquals(ReleaseFilter.UPGRADE_NO_DEVICE,
                ReleaseFilter.upgradeability(null, 10216));
    }

    // ------------------------------------------------------------- header tag check

    static byte[] packageBytes(int hwId, long fwVersion) {
        byte[] comp = new byte[32];
        byte[] hdr = OtaProtocolTest.makeHeader(hwId, fwVersion, comp.length, comp.length);
        byte[] sig = new byte[64];
        return OtaProtocol.concat(OtaProtocol.concat(hdr, comp), sig);
    }

    @Test
    public void headerFwVersionMustMatchReleaseTagVersion() throws Exception {
        OtaInfo dev = info(3, 10000, 10000);
        byte[] pkg = packageBytes(3, 10215);
        OtaHeader header = OtaHeader.parse(pkg);
        assertEquals(10215L, header.fwVersion);

        // Matching release tag -> OK.
        assertEquals(OtaProtocol.STATUS_OK,
                header.validateAgainst(dev, pkg.length, 10215L));
        // Existing two-argument API remains valid for local file selection.
        assertEquals(OtaProtocol.STATUS_OK, header.validateAgainst(dev, pkg.length));

        // Tag v1.2.16 (10216) but the asset header says 10215 -> rejected.
        assertEquals(OtaHeader.CHECK_ERR_RELEASE_MISMATCH,
                header.validateAgainst(dev, pkg.length, 10216L));
        assertEquals(OtaHeader.CHECK_ERR_RELEASE_MISMATCH,
                header.validateAgainst(dev, pkg.length, 7L));
        assertTrue(header.describeProblem(OtaHeader.CHECK_ERR_RELEASE_MISMATCH)
                .toLowerCase().contains("does not match"));

        // Other pre-flight failures still take precedence over the tag check.
        assertEquals(OtaProtocol.STATUS_ERR_HW,
                header.validateAgainst(info(2, 10000, 10000), pkg.length, 10216L));
        assertEquals(OtaProtocol.STATUS_ERR_SIZE,
                header.validateAgainst(dev, pkg.length - 1, 10216L));
    }

    @Test
    public void notesSummaryAndDateFormatting() {
        assertEquals("line1\nline2",
                ReleaseFilter.summarizeNotes("\n line1 \r\n\n line2 \n", 100));
        String longNotes = new String(new char[300]).replace('\0', 'x');
        String summary = ReleaseFilter.summarizeNotes(longNotes, 40);
        assertTrue(summary.length() <= 40);
        assertTrue(summary.endsWith("…"));
        assertEquals("2027-01-01", ReleaseFilter.formatDate("2027-01-01T10:20:30Z"));
        assertEquals("", ReleaseFilter.formatDate(null));
    }
}
