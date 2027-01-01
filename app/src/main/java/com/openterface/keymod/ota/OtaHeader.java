package com.openterface.keymod.ota;

import java.util.zip.CRC32;

/**
 * 64-byte signed OTA package header:
 *   [ 64B header ][ comp_size bytes raw DEFLATE ][ 64B Ed25519 signature ]
 * The app never verifies the signature or inflates the payload: it only reads
 * the header for pre-flight checks and streams the package bytes untouched.
 */
public final class OtaHeader {
    /**
     * Host-only pre-flight result: the package header's fw_version does not match the OTA
     * version derived from the selected GitHub release tag. Never sent to or returned by
     * the device (device status codes are 0x00..0xFF but this value is not in use by them).
     */
    public static final int CHECK_ERR_RELEASE_MISMATCH = 0x2D;

    public final long magic;
    public final int hdrVer;
    public final int hwId;
    public final int flags;
    public final long fwVersion;
    public final long rawSize;
    public final long compSize;
    public final long rawCrc32;
    public final long compCrc32;
    public final long hdrCrc32;
    public final byte[] payloadHash;
    public final byte[] raw; // 64 header bytes

    private OtaHeader(long magic, int hdrVer, int hwId, int flags, long fwVersion,
                      long rawSize, long compSize, long rawCrc32, long compCrc32,
                      long hdrCrc32, byte[] payloadHash, byte[] raw) {
        this.magic = magic;
        this.hdrVer = hdrVer;
        this.hwId = hwId;
        this.flags = flags;
        this.fwVersion = fwVersion;
        this.rawSize = rawSize;
        this.compSize = compSize;
        this.rawCrc32 = rawCrc32;
        this.compCrc32 = compCrc32;
        this.hdrCrc32 = hdrCrc32;
        this.payloadHash = payloadHash;
        this.raw = raw;
    }

    public static OtaHeader parse(byte[] pkg) throws OtaException {
        if (pkg == null || pkg.length < OtaProtocol.OTA_HDR_SIZE) {
            throw new OtaException(OtaException.LOCAL_PACKAGE,
                    "File too small to be a valid upgrade package (less than 64-byte header)");
        }
        byte[] raw = OtaProtocol.copyOf(pkg, 0, OtaProtocol.OTA_HDR_SIZE);
        long magic = OtaProtocol.le32(raw, 0) & 0xFFFFFFFFL;
        int hdrVer = raw[4] & 0xFF;
        int hwId = raw[5] & 0xFF;
        int flags = (raw[6] & 0xFF) | ((raw[7] & 0xFF) << 8);
        long fwVersion = OtaProtocol.le32(raw, 8) & 0xFFFFFFFFL;
        long rawSize = OtaProtocol.le32(raw, 12) & 0xFFFFFFFFL;
        long compSize = OtaProtocol.le32(raw, 16) & 0xFFFFFFFFL;
        long rawCrc = OtaProtocol.le32(raw, 20) & 0xFFFFFFFFL;
        long compCrc = OtaProtocol.le32(raw, 24) & 0xFFFFFFFFL;
        long hdrCrc = OtaProtocol.le32(raw, 28) & 0xFFFFFFFFL;
        byte[] hash = OtaProtocol.copyOf(raw, 32, 32);
        return new OtaHeader(magic, hdrVer, hwId, flags, fwVersion, rawSize, compSize,
                rawCrc, compCrc, hdrCrc, hash, raw);
    }

    public boolean isSignedFlag() {
        return (flags & OtaProtocol.OTA_HDR_FLAG_SIGNED) != 0;
    }

    public long expectedPackageSize() {
        return OtaProtocol.OTA_HDR_SIZE + compSize + OtaProtocol.OTA_SIG_SIZE;
    }

    public static long crc32(byte[] data, int off, int len) {
        CRC32 crc = new CRC32();
        crc.update(data, off, len);
        return crc.getValue() & 0xFFFFFFFFL;
    }

    /**
     * Same checks (and same order) as the firmware's ota_header_validate()
     * plus the host-side total-length check. Returns STATUS_OK or a status code.
     */
    public int validateLocal() {
        if (magic != OtaProtocol.OTA_HDR_MAGIC || hdrVer != OtaProtocol.OTA_HEADER_VERSION) {
            return OtaProtocol.STATUS_ERR_HDR;
        }
        long crc = crc32(raw, 0, 28);
        if (crc != hdrCrc32) {
            return OtaProtocol.STATUS_ERR_HDR;
        }
        if (!isSignedFlag()) {
            return OtaProtocol.STATUS_ERR_SIG;
        }
        if (compSize == 0 || compSize > OtaProtocol.OTA_MAX_COMP_SIZE) {
            return OtaProtocol.STATUS_ERR_SIZE;
        }
        if (rawSize == 0 || rawSize > OtaProtocol.OTA_APP_SIZE) {
            return OtaProtocol.STATUS_ERR_SIZE;
        }
        if (compSize > rawSize) {
            return OtaProtocol.STATUS_ERR_SIZE;
        }
        if (fwVersion == 0) {
            return OtaProtocol.STATUS_ERR_PARAM;
        }
        return OtaProtocol.STATUS_OK;
    }

    /**
     * Full pre-flight check of a package against a live device INFO reply.
     * Returns STATUS_OK or the first failing status code.
     */
    public int validateAgainst(OtaInfo info, long packageLength) {
        return validateAgainst(info, packageLength, 0);
    }

    /**
     * Same as {@link #validateAgainst(OtaInfo, long)} plus an optional release-tag check:
     * when {@code expectedFwVersion > 0}, the package header's fw_version must equal the OTA
     * version derived from the selected release tag, otherwise the asset does not belong to
     * the tag and is rejected with {@link #CHECK_ERR_RELEASE_MISMATCH}.
     */
    public int validateAgainst(OtaInfo info, long packageLength, long expectedFwVersion) {
        int local = validateLocal();
        if (local != OtaProtocol.STATUS_OK) {
            return local;
        }
        if (packageLength != expectedPackageSize()) {
            return OtaProtocol.STATUS_ERR_SIZE;
        }
        if (info != null) {
            if (info.proto != OtaProtocol.OTA_PROTO_VERSION) {
                return OtaProtocol.STATUS_ERR_PARAM;
            }
            if (info.hwId != hwId) {
                return OtaProtocol.STATUS_ERR_HW;
            }
            if (info.maxCompSize > 0 && compSize > info.maxCompSize) {
                return OtaProtocol.STATUS_ERR_SIZE;
            }
            if (info.maxRawSize > 0 && rawSize > info.maxRawSize) {
                return OtaProtocol.STATUS_ERR_SIZE;
            }
            if (fwVersion < info.rollbackFloor) {
                return OtaProtocol.STATUS_ERR_ROLLBACK;
            }
        }
        if (expectedFwVersion > 0 && fwVersion != expectedFwVersion) {
            return CHECK_ERR_RELEASE_MISMATCH;
        }
        return OtaProtocol.STATUS_OK;
    }

    /** Technical description for a failed pre-flight code. */
    public String describeProblem(int code) {
        switch (code) {
            case OtaProtocol.STATUS_ERR_HDR:
                return "Invalid package header: magic/header version/header CRC32 check failed";
            case OtaProtocol.STATUS_ERR_SIG:
                return "Package is not signed (signed flag is not set in the header)";
            case OtaProtocol.STATUS_ERR_SIZE:
                if (compSize == 0 || compSize > OtaProtocol.OTA_MAX_COMP_SIZE
                        || rawSize == 0 || rawSize > OtaProtocol.OTA_APP_SIZE || compSize > rawSize) {
                    return "Package size out of range: comp_size=" + compSize + " raw_size=" + rawSize;
                }
                return "Package file length mismatch: actual size does not match header comp_size"
                        + " (expected 64 + comp_size + 64)";
            case OtaProtocol.STATUS_ERR_PARAM:
                return "Invalid package header fields (fw_version is 0 or protocol version unsupported)";
            case OtaProtocol.STATUS_ERR_HW:
                return "Hardware mismatch: package hw_id=" + hwId + " does not match this device";
            case OtaProtocol.STATUS_ERR_ROLLBACK:
                return "Version too low: package fw_version=" + fwVersion
                        + " is below the device rollback floor";
            case CHECK_ERR_RELEASE_MISMATCH:
                return "Package fw_version=" + fwVersion
                        + " does not match the selected release version";
            default:
                return OtaProtocol.statusMessage(code);
        }
    }
}
