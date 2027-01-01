package com.openterface.keymod.ota;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure decision logic for the GitHub Releases firmware source: tag parsing, channel filtering,
 * asset selection by product, sorting, version formatting and upgradeability.
 */
public final class ReleaseFilter {
    private ReleaseFilter() {
    }

    public static final String PRODUCT_KVMGO = "kvmgo";
    public static final String PRODUCT_MINI_KVM = "mini-kvm";
    public static final String PRODUCT_KEYMOD_PLUS = "keymod-plus";
    public static final String PRODUCT_KEYMOD_MINI = "keymod-mini";

    public static final int HW_KVMGO = 1;
    public static final int HW_MINI_KVM = 2;
    public static final int HW_KEYMOD = 3;

    /** Candidate is newer than the installed firmware and not below the rollback floor. */
    public static final int UPGRADE_OK = 0;
    /** Candidate is not newer than the installed firmware. */
    public static final int UPGRADE_NOT_NEWER = 1;
    /** Candidate is below the device's rollback floor (device would reject it). */
    public static final int UPGRADE_BELOW_FLOOR = 2;
    /** Device INFO is not available yet. */
    public static final int UPGRADE_NO_DEVICE = 3;

    private static final Pattern TAG_PATTERN = Pattern.compile("^v?(\\d+)\\.(\\d+)\\.(\\d+)$");

    /**
     * Parses a release tag {@code vX.Y.Z} into the OTA version {@code X*10000 + Y*100 + Z}.
     * Returns -1 when the tag cannot be parsed or minor/patch are out of range.
     */
    public static long parseTagToOta(@Nullable String tag) {
        if (tag == null) {
            return -1;
        }
        Matcher m = TAG_PATTERN.matcher(tag.trim());
        if (!m.matches()) {
            return -1;
        }
        try {
            long major = Long.parseLong(m.group(1));
            long minor = Long.parseLong(m.group(2));
            long patch = Long.parseLong(m.group(3));
            if (major > 400 || minor >= 100 || patch >= 100) {
                return -1;
            }
            return major * 10000 + minor * 100 + patch;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * Formats an OTA version number: values >= 10000 as {@code vX.Y.Z}, historical raw
     * build numbers as plain digits.
     */
    public static String formatVersion(long version) {
        if (version >= 10000) {
            long major = version / 10000;
            long minor = (version / 100) % 100;
            long patch = version % 100;
            return "v" + major + "." + minor + "." + patch;
        }
        return String.valueOf(version);
    }

    /** Base product prefix derived from OTA INFO {@code hw_id}, or null when unknown. */
    @Nullable
    public static String productForHwId(int hwId) {
        switch (hwId) {
            case HW_KVMGO:
                return PRODUCT_KVMGO;
            case HW_MINI_KVM:
                return PRODUCT_MINI_KVM;
            case HW_KEYMOD:
                return PRODUCT_KEYMOD_PLUS;
            default:
                return null;
        }
    }

    /**
     * Asset product for the device. {@code hw_id == 3} is shared by KeyMod Plus and KeyMod Mini,
     * so the stored model preference decides; anything other than {@link #PRODUCT_KEYMOD_MINI}
     * falls back to {@link #PRODUCT_KEYMOD_PLUS}.
     */
    @Nullable
    public static String assetProductFor(int hwId, @Nullable String selectedKeymodModel) {
        if (hwId == HW_KEYMOD) {
            return PRODUCT_KEYMOD_MINI.equals(selectedKeymodModel)
                    ? PRODUCT_KEYMOD_MINI : PRODUCT_KEYMOD_PLUS;
        }
        return productForHwId(hwId);
    }

    public static boolean isHwKeymod(int hwId) {
        return hwId == HW_KEYMOD;
    }

    /** Expected release asset name for a product and OTA version. */
    public static String expectedAssetName(String product, long otaVersion) {
        return "openterface-km-firmware-" + product + "-v" + otaVersion + ".ota";
    }

    /**
     * Filters releases for a channel and product:
     * <ul>
     *   <li>drafts are always dropped;</li>
     *   <li>stable channel drops pre-releases, Beta keeps them;</li>
     *   <li>releases with an unparseable tag are dropped;</li>
     *   <li>only the exact {@code openterface-km-firmware-<product>-v<ota>.ota} asset counts
     *       (.bin/.hex/.elf/.map are never considered);</li>
     *   <li>result is sorted by OTA version descending.</li>
     * </ul>
     */
    public static List<FirmwareRelease> filter(@Nullable List<FirmwareRelease> releases,
                                               boolean includeBeta,
                                               @Nullable String product) {
        List<FirmwareRelease> out = new ArrayList<>();
        if (releases == null || product == null || product.isEmpty()) {
            return out;
        }
        for (FirmwareRelease rel : releases) {
            if (rel == null || rel.draft) {
                continue;
            }
            if (rel.prerelease && !includeBeta) {
                continue;
            }
            long ota = rel.otaVersion >= 0 ? rel.otaVersion : parseTagToOta(rel.tag);
            if (ota < 0) {
                continue;
            }
            String expected = expectedAssetName(product, ota);
            FirmwareRelease.Asset match = null;
            for (FirmwareRelease.Asset a : rel.assets) {
                if (a != null && expected.equals(a.name)) {
                    match = a;
                    break;
                }
            }
            if (match == null) {
                continue;
            }
            out.add(rel.withOtaAsset(match));
        }
        Collections.sort(out, new Comparator<FirmwareRelease>() {
            @Override
            public int compare(FirmwareRelease a, FirmwareRelease b) {
                return Long.compare(b.otaVersion, a.otaVersion);
            }
        });
        return out;
    }

    /** True when any release in the list carries the given product's .ota asset. */
    public static boolean hasProductAsset(@Nullable List<FirmwareRelease> releases,
                                          String product) {
        if (releases == null) {
            return false;
        }
        for (FirmwareRelease rel : releases) {
            if (rel == null || rel.draft) {
                continue;
            }
            long ota = rel.otaVersion >= 0 ? rel.otaVersion : parseTagToOta(rel.tag);
            if (ota < 0) {
                continue;
            }
            String expected = expectedAssetName(product, ota);
            for (FirmwareRelease.Asset a : rel.assets) {
                if (a != null && expected.equals(a.name)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Upgradeability of a candidate OTA version against live device INFO.
     * Requires {@code candidate > installedVersion} and {@code candidate >= rollbackFloor}.
     */
    public static int upgradeability(@Nullable OtaInfo info, long candidateOta) {
        if (info == null) {
            return UPGRADE_NO_DEVICE;
        }
        if (candidateOta <= info.installedVersion) {
            return UPGRADE_NOT_NEWER;
        }
        if (candidateOta < info.rollbackFloor) {
            return UPGRADE_BELOW_FLOOR;
        }
        return UPGRADE_OK;
    }

    /** First upgradable release in the sorted list, or null. */
    @Nullable
    public static FirmwareRelease latestUpgradable(@Nullable List<FirmwareRelease> sorted,
                                                   @Nullable OtaInfo info) {
        if (sorted == null) {
            return null;
        }
        for (FirmwareRelease rel : sorted) {
            if (rel != null && upgradeability(info, rel.otaVersion) == UPGRADE_OK) {
                return rel;
            }
        }
        return null;
    }

    /** Formats {@code vX.Y.Z} as the release tag string. */
    public static String tagForOta(long otaVersion) {
        return formatVersion(otaVersion).toLowerCase(Locale.US);
    }

    /** Short release notes summary for list display (first non-empty lines, trimmed). */
    public static String summarizeNotes(@Nullable String notes, int maxChars) {
        if (notes == null) {
            return "";
        }
        String text = notes.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (text.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String line : text.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(trimmed);
            if (sb.length() >= maxChars) {
                break;
            }
        }
        if (sb.length() > maxChars) {
            return sb.substring(0, Math.max(0, maxChars - 1)).trim() + "…";
        }
        return sb.toString();
    }

    /** Formats an ISO-8601 timestamp as YYYY-MM-DD for display; returns input if unparseable. */
    public static String formatDate(@Nullable String iso) {
        if (iso == null) {
            return "";
        }
        String s = iso.trim();
        if (s.length() >= 10 && s.charAt(4) == '-' && s.charAt(7) == '-') {
            return s.substring(0, 10);
        }
        return s;
    }
}
