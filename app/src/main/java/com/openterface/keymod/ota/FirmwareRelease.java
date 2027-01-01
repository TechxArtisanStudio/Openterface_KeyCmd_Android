package com.openterface.keymod.ota;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One GitHub release of the firmware repository, optionally resolved to the .ota asset
 * that matches the connected device's product.
 *
 * <p>Pure Java (no Android dependencies) so the model, filtering and version logic can be
 * unit-tested on the JVM.
 */
public final class FirmwareRelease {

    /** A GitHub release asset. */
    public static final class Asset {
        public final String name;
        public final long size;
        public final String browserDownloadUrl;
        /** Optional GitHub API digest, e.g. {@code sha256:<hex>}; may be null. */
        @Nullable public final String digest;

        public Asset(String name, long size, String browserDownloadUrl, @Nullable String digest) {
            this.name = name == null ? "" : name;
            this.size = size;
            this.browserDownloadUrl = browserDownloadUrl == null ? "" : browserDownloadUrl;
            this.digest = digest;
        }
    }

    public final String tag;
    /** OTA version derived from {@link #tag} (X*10000+Y*100+Z), or -1 when the tag is invalid. */
    public final long otaVersion;
    /** Human readable release title (may be empty). */
    public final String name;
    /** Release notes / body (may be empty). */
    public final String notes;
    /** ISO-8601 publication timestamp from GitHub. */
    public final String publishedAt;
    /** True for GitHub pre-releases (Beta channel); decided by the API flag, not the tag string. */
    public final boolean prerelease;
    public final boolean draft;
    public final String htmlUrl;

    /** Matched .ota asset for the requested product, or null when the release has none. */
    @Nullable public final String otaAssetName;
    @Nullable public final String otaAssetUrl;
    public final long otaAssetSize;
    @Nullable public final String otaAssetDigest;

    public final List<Asset> assets;

    public FirmwareRelease(String tag, long otaVersion, String name, String notes,
                           String publishedAt, boolean prerelease, boolean draft,
                           String htmlUrl, @Nullable String otaAssetName,
                           @Nullable String otaAssetUrl, long otaAssetSize,
                           @Nullable String otaAssetDigest, @Nullable List<Asset> assets) {
        this.tag = tag == null ? "" : tag;
        this.otaVersion = otaVersion;
        this.name = name == null ? "" : name;
        this.notes = notes == null ? "" : notes;
        this.publishedAt = publishedAt == null ? "" : publishedAt;
        this.prerelease = prerelease;
        this.draft = draft;
        this.htmlUrl = htmlUrl == null ? "" : htmlUrl;
        this.otaAssetName = otaAssetName;
        this.otaAssetUrl = otaAssetUrl;
        this.otaAssetSize = otaAssetSize;
        this.otaAssetDigest = otaAssetDigest;
        this.assets = assets == null
                ? Collections.<Asset>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(assets));
    }

    /** Returns a copy of this release resolved to the given .ota asset. */
    public FirmwareRelease withOtaAsset(Asset asset) {
        return new FirmwareRelease(tag, otaVersion, name, notes, publishedAt, prerelease, draft,
                htmlUrl, asset.name, asset.browserDownloadUrl, asset.size, asset.digest, assets);
    }

    public boolean hasOtaAsset() {
        return otaAssetName != null && !otaAssetName.isEmpty()
                && otaAssetUrl != null && !otaAssetUrl.isEmpty();
    }

    /** Version label shown in the UI: vX.Y.Z for OTA-style numbers, raw number otherwise. */
    public String versionLabel() {
        return ReleaseFilter.formatVersion(otaVersion);
    }
}
