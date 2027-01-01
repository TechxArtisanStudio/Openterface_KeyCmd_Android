package com.openterface.keymod.ota;

/**
 * Host-side OTA state machine: INFO -&gt; precheck -&gt; [ABORT] -&gt; START -&gt;
 * DATA (whole package verbatim) -&gt; INFO confirm/fence -&gt; APPLY -&gt; wait for the
 * device to reset and re-enter -&gt; INFO accept (installed_version == package
 * fw_version and META state OK).
 *
 * <p>Transfer details are delegated to {@link OtaTransport}; this class has no
 * Android dependencies and is covered by JVM unit tests.
 */
public final class OtaSession {
    public interface Listener {
        void onPhase(String phase, String message);
        void onInfo(OtaInfo info);
        void onProgress(long sent, long total, long elapsedMs);
    }

    public interface CancelToken {
        boolean isCancelled();
    }

    public interface Sleeper {
        void sleep(long ms) throws InterruptedException;
    }

    public static final String PHASE_QUERY = "query";
    public static final String PHASE_ABORT_STALE = "abort_stale";
    public static final String PHASE_START = "start";
    public static final String PHASE_DATA = "data";
    public static final String PHASE_VERIFY = "verify";
    public static final String PHASE_APPLY = "apply";
    public static final String PHASE_REBOOT = "reboot";
    public static final String PHASE_DONE = "done";

    /** Marker used to recognize a boot-stage rejection in {@link #waitForNewFirmware}. */
    static final String BOOT_REJECT_MARKER = "rolled back";

    public static final class Result {
        public final OtaInfo info;
        public final long startedAtMs;
        public final long finishedAtMs;

        Result(OtaInfo info, long startedAtMs, long finishedAtMs) {
            this.info = info;
            this.startedAtMs = startedAtMs;
            this.finishedAtMs = finishedAtMs;
        }
    }

    private final OtaTransport transport;
    private final Listener listener;
    private final CancelToken cancel;
    private final Sleeper sleeper;

    // Tunables (overridable in tests)
    public int infoTimeoutMs = 3000;
    public int startTimeoutMs = 4000;
    public int dataTimeoutMs = 3000;
    public int applyTimeoutMs = 5000;
    public int fenceTimeoutMs = 6000;
    public long rebootDelayMs = 1000;
    public long rebootTimeoutMs = 60000;
    public long pollIntervalMs = 300;
    public int maxRestarts = 2;
    public int dataFrameTimeoutRetries = 5;

    public OtaSession(OtaTransport transport, Listener listener, CancelToken cancel) {
        this(transport, listener, cancel, new Sleeper() {
            @Override
            public void sleep(long ms) throws InterruptedException {
                if (ms > 0) Thread.sleep(ms);
            }
        });
    }

    public OtaSession(OtaTransport transport, Listener listener, CancelToken cancel, Sleeper sleeper) {
        this.transport = transport;
        this.listener = listener;
        this.cancel = cancel;
        this.sleeper = sleeper;
    }

    // ------------------------------------------------------------------ API

    public OtaInfo queryInfo() throws OtaException {
        return queryInfo(infoTimeoutMs);
    }

    public OtaInfo queryInfo(int timeoutMs) throws OtaException {
        OtaReply r = transport.transact(OtaProtocol.CMD_OTA_INFO, new byte[0], timeoutMs);
        OtaInfo info = OtaInfo.parse(r.payload);
        if (info.status != OtaProtocol.STATUS_OK) {
            throw OtaException.forStatus(info.status, "Failed to read device info");
        }
        if (listener != null) {
            listener.onInfo(info);
        }
        return info;
    }

    /**
     * Run a full update. {@code initialInfo} may be supplied when the caller
     * already queried INFO (e.g. for the pre-flight UI); otherwise it is queried.
     */
    public Result upload(byte[] pkg, OtaInfo initialInfo) throws OtaException {
        long started = System.currentTimeMillis();
        if (pkg == null) {
            throw new OtaException(OtaException.LOCAL_PACKAGE, "No upgrade package selected");
        }
        OtaHeader hdr = OtaHeader.parse(pkg);

        phase(PHASE_QUERY, "Reading device info...");
        OtaInfo info = initialInfo != null ? initialInfo : queryInfo();
        if (info.status != OtaProtocol.STATUS_OK) {
            throw OtaException.forStatus(info.status, "Failed to read device info");
        }
        if (!info.isValidDevice()) {
            throw new OtaException(OtaProtocol.STATUS_ERR_PARAM,
                    "Device INFO reply does not follow the OTA protocol (proto=" + info.proto
                            + ", hw_id=" + info.hwId
                            + "); make sure the device firmware supports OTA");
        }

        // Pre-flight. Any failure here aborts the upload before transmission.
        int check = hdr.validateAgainst(info, pkg.length);
        if (check != OtaProtocol.STATUS_OK) {
            throw new OtaException(check, hdr.describeProblem(check), true);
        }

        int restarts = 0;
        while (true) {
            checkCancelled();
            try {
                if (info != null && info.uploadActive) {
                    phase(PHASE_ABORT_STALE, "Clearing a stale upload session on the device...");
                    abortSession();
                    info = queryInfo();
                }

                phase(PHASE_START, "Sending package header (new version v" + hdr.fwVersion + ")...");
                startSession(hdr, pkg);
                checkCancelled();

                phase(PHASE_DATA, "Transferring upgrade package...");
                transferAndConfirm(pkg, hdr, 0, started);
                checkCancelled();

                phase(PHASE_APPLY, "Transfer complete, verifying and applying...");
                applyAndWait(hdr, started);
                checkCancelled();

                phase(PHASE_REBOOT, "Device is rebooting and verifying the firmware...");
                OtaInfo finalInfo = waitForNewFirmware(hdr.fwVersion);
                long finished = System.currentTimeMillis();
                phase(PHASE_DONE, "Upgrade complete: device is now running v" + finalInfo.installedVersion);
                return new Result(finalInfo, started, finished);
            } catch (OtaException e) {
                if (e.status == OtaException.LOCAL_CANCELLED) {
                    try {
                        if (transport.isConnected()) {
                            transport.transact(OtaProtocol.CMD_OTA_ABORT, new byte[0], 1000);
                        }
                    } catch (OtaException ignored) {
                        // best effort only
                    }
                    throw e;
                }
                boolean restartable = OtaProtocol.isRestartableStatus(e.status)
                        || e.status == OtaException.LOCAL_TRANSPORT;
                if (restartable && restarts < maxRestarts) {
                    restarts++;
                    // Best effort: drop the session, query INFO again and retry.
                    try {
                        abortSession();
                    } catch (OtaException ignored) {
                        // Device may be unresponsive; the next query decides.
                    }
                    try {
                        info = queryInfo();
                    } catch (OtaException ignored) {
                        info = null;
                    }
                    if (info == null) {
                        throw e;
                    }
                    continue;
                }
                throw e;
            }
        }
    }

    // -------------------------------------------------------------- internals

    private void checkCancelled() throws OtaException {
        if (cancel != null && cancel.isCancelled()) {
            throw new OtaException(OtaException.LOCAL_CANCELLED, "Upgrade cancelled");
        }
        if (Thread.currentThread().isInterrupted()) {
            throw new OtaException(OtaException.LOCAL_CANCELLED, "Upgrade cancelled");
        }
    }

    private void phase(String phase, String msg) {
        if (listener != null) {
            listener.onPhase(phase, msg);
        }
    }

    private void reportProgress(long sent, long total, long started) {
        if (listener != null) {
            listener.onProgress(sent, total, System.currentTimeMillis() - started);
        }
    }

    private void abortSession() throws OtaException {
        OtaReply r = transport.transact(OtaProtocol.CMD_OTA_ABORT, new byte[0], infoTimeoutMs);
        if (!r.ok()) {
            throw OtaException.forStatus(r.status(), "ABORT failed");
        }
    }

    private void startSession(OtaHeader hdr, byte[] pkg) throws OtaException {
        OtaException last = null;
        // START is not idempotent (a second START during an active session is
        // ERR_STATE), so on a lost reply check INFO before re-sending.
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                OtaReply r = transport.transact(OtaProtocol.CMD_OTA_START, hdr.raw, startTimeoutMs);
                int st = r.status();
                if (st != OtaProtocol.STATUS_OK) {
                    throw OtaException.forStatus(st, "START rejected by device");
                }
                return;
            } catch (OtaException e) {
                last = e;
                if (!e.isTimeout() && e.status != OtaException.LOCAL_TRANSPORT) {
                    throw e;
                }
                try {
                    OtaInfo now = queryInfo(2000);
                    if (now.uploadActive) {
                        return; // the lost START actually opened the session
                    }
                } catch (OtaException ignored) {
                    // keep retrying START
                }
            }
        }
        throw last != null ? last : new OtaException(OtaException.LOCAL_TIMEOUT, "START got no reply");
    }

    /**
     * Send DATA from {@code startOffset} to the end and confirm via INFO that
     * the device received exactly the package length (resuming from the
     * device's reported received count if a fence shows a shortfall).
     */
    private void transferAndConfirm(byte[] pkg, OtaHeader hdr, long startOffset, long started)
            throws OtaException {
        long total = pkg.length;
        long offset = startOffset;
        int fenceFailures = 0;
        int stalledFences = 0;

        while (true) {
            checkCancelled();
            if (transport.supportsUnackedData()) {
                long before = offset;
                transport.beginDataStream();
                try {
                    offset = streamData(pkg, total, offset, started);
                } finally {
                    transport.endDataStream();
                }
                long sentThisRound = offset - before;
                // Fence: a reliable (with-response) INFO. ATT requests are
                // processed in order by the device, so its reply means every
                // preceding write-without-response was consumed.
                OtaInfo fenced = fenceInfo();
                long received = fenced.received;
                if (received == total) {
                    reportProgress(total, total, started);
                    return;
                }
                if (received > total) {
                    throw new OtaException(OtaProtocol.STATUS_ERR_SIZE,
                            "Device reports " + received + " bytes received, more than package size " + total);
                }
                if (received == offset) {
                    if (sentThisRound == 0 || ++stalledFences > 4) {
                        throw new OtaException(OtaException.LOCAL_TRANSPORT,
                                "BLE transfer stalled: device received " + received + "/" + total + " bytes");
                    }
                } else {
                    stalledFences = 0;
                }
                offset = received;
                if (offset < total) {
                    phase(PHASE_DATA, "Device received " + offset + "/" + total + " bytes, resuming...");
                    reportProgress(offset, total, started);
                }
            } else {
                offset = transferUsb(pkg, total, offset, started);
                // Reliable INFO confirmation after all DATA frames.
                OtaInfo confirmed = fenceInfo();
                if (confirmed.received == total) {
                    reportProgress(total, total, started);
                    return;
                }
                if (confirmed.received > total) {
                    throw new OtaException(OtaProtocol.STATUS_ERR_SIZE,
                            "Device reports " + confirmed.received + " bytes received, more than package size " + total);
                }
                if (confirmed.received <= offset) {
                    if (++fenceFailures > 4) {
                        throw new OtaException(OtaProtocol.STATUS_ERR_SIZE,
                                "Data confirmation failed: device received only "
                                        + confirmed.received + "/" + total + " bytes");
                    }
                }
                offset = confirmed.received;
                phase(PHASE_DATA, "Device received " + offset + "/" + total + " bytes, resuming...");
                reportProgress(offset, total, started);
            }
        }
    }

    private OtaInfo fenceInfo() throws OtaException {
        OtaException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return queryInfo(fenceTimeoutMs);
            } catch (OtaException e) {
                last = e;
            }
        }
        throw last != null ? last : new OtaException(OtaException.LOCAL_TIMEOUT, "INFO fence got no reply");
    }

    /** USB: one frame at a time, each waiting for its ACK. Returns total when done. */
    private long transferUsb(byte[] pkg, long total, long offset, long started) throws OtaException {
        int consecutiveTimeouts = 0;
        while (offset < total) {
            checkCancelled();
            int n = (int) Math.min(OtaProtocol.OTA_DATA_MAX, total - offset);
            byte[] payload = OtaProtocol.buildDataPayload((int) offset, pkg, (int) offset, n);
            OtaReply r;
            try {
                r = transport.transact(OtaProtocol.CMD_OTA_DATA, payload, dataTimeoutMs);
            } catch (OtaException e) {
                if (e.isTimeout() && consecutiveTimeouts < dataFrameTimeoutRetries) {
                    consecutiveTimeouts++;
                    // Ambiguous: resend the same offset. If the device already
                    // applied it, it answers ERR_OFFSET with received == offset+n.
                    continue;
                }
                throw e;
            }
            consecutiveTimeouts = 0;
            int st = r.status();
            long received = r.payload.length >= OtaProtocol.OTA_DATA_REPLY_LEN
                    ? (r.le32(1) & 0xFFFFFFFFL) : -1;

            if ((st == OtaProtocol.STATUS_OK || st == OtaProtocol.STATUS_ERR_OFFSET)
                    && received == offset + n) {
                offset += n;
                reportProgress(offset, total, started);
                continue;
            }
            if (st == OtaProtocol.STATUS_ERR_OFFSET && received >= 0 && received < offset) {
                // Device expects an earlier offset: rewind and resend from there.
                offset = received;
                phase(PHASE_DATA, "Device asked to resume from byte " + offset);
                reportProgress(offset, total, started);
                continue;
            }
            if (st == OtaProtocol.STATUS_ERR_OFFSET && received > offset + n && received <= total) {
                // The device already has more than we thought.
                offset = received;
                reportProgress(offset, total, started);
                continue;
            }
            if (st == OtaProtocol.STATUS_OK && received >= 0 && received > offset && received <= total) {
                offset = received;
                reportProgress(offset, total, started);
                continue;
            }
            if (st == OtaProtocol.STATUS_ERR_CRC || st == OtaProtocol.STATUS_ERR_SIZE
                    || st == OtaProtocol.STATUS_ERR_STATE || st == OtaProtocol.STATUS_ERR_FLASH) {
                throw OtaException.forStatus(st,
                        "DATA transfer failed (offset=" + offset + ")");
            }
            throw OtaException.forStatus(st,
                    "DATA rejected by device (offset=" + offset + ", device received=" + received + ")");
        }
        return total;
    }

    /**
     * BLE: write-without-response DATA frames as fast as the transport's
     * write-callback back-pressure allows. Returns the offset reached when
     * the stream ended or a write failed (the caller fences with INFO).
     */
    private long streamData(byte[] pkg, long total, long offset, long started) throws OtaException {
        while (offset < total) {
            checkCancelled();
            int n = (int) Math.min(OtaProtocol.OTA_DATA_MAX, total - offset);
            byte[] payload = OtaProtocol.buildDataPayload((int) offset, pkg, (int) offset, n);
            try {
                transport.sendDataFrame(payload, dataTimeoutMs);
            } catch (OtaException e) {
                if (e.isCancelled()) {
                    throw e;
                }
                // Stop streaming and let the INFO fence reveal what the device
                // actually received; the next round resumes from there.
                return offset;
            }
            offset += n;
            reportProgress(offset, total, started);
        }
        return total;
    }

    private void applyAndWait(OtaHeader hdr, long started) throws OtaException {
        boolean accepted = false;
        OtaException last = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            checkCancelled();
            try {
                OtaReply r = transport.transact(OtaProtocol.CMD_OTA_APPLY, new byte[0], applyTimeoutMs);
                int st = r.status();
                if (st == OtaProtocol.STATUS_OK) {
                    accepted = true;
                    break;
                }
                if (st == OtaProtocol.STATUS_ERR_STATE_META) {
                    // Session stays active: retry APPLY.
                    last = OtaException.forStatus(st, "APPLY failed");
                    safeSleep(200);
                    continue;
                }
                throw OtaException.forStatus(st, "APPLY rejected by device");
            } catch (OtaException e) {
                if (e.isTimeout() || e.status == OtaException.LOCAL_TRANSPORT) {
                    // The reply can be lost when the device resets right away.
                    accepted = true;
                    break;
                }
                throw e;
            }
        }
        if (!accepted) {
            throw last != null ? last : new OtaException(OtaException.LOCAL_TIMEOUT, "APPLY got no reply");
        }
        transport.onApplyAccepted();
    }

    private OtaInfo waitForNewFirmware(long expectedVersion) throws OtaException {
        try {
            sleeper.sleep(rebootDelayMs);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new OtaException(OtaException.LOCAL_CANCELLED, "Upgrade cancelled", ie);
        }
        long deadline = System.currentTimeMillis() + rebootTimeoutMs;
        OtaInfo lastInfo = null;
        String lastError = null;
        boolean sawPending = false;

        while (System.currentTimeMillis() < deadline) {
            checkCancelled();
            try {
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0) {
                    break;
                }
                boolean ready = transport.isConnected()
                        || transport.reconnect(Math.min(10000, remaining));
                if (ready) {
                    OtaInfo info = queryInfo(2000);
                    lastInfo = info;
                    if (info.metaState == OtaProtocol.META_PENDING) {
                        sawPending = true;
                    }
                    if (info.metaState == OtaProtocol.META_FAIL) {
                        String msg = "Device rejected the package during boot verification"
                                + " (signature/hash/CRC check failed) and rolled back to the previous"
                                + " firmware (now running v" + info.installedVersion + ", META="
                                + info.metaSummary() + ")";
                        throw new OtaException(OtaProtocol.STATUS_ERR_SIG, msg);
                    }
                    if (info.installedVersion == expectedVersion
                            && info.metaState == OtaProtocol.META_OK) {
                        return info;
                    }
                    lastError = "Device still reports installed_version=" + info.installedVersion
                            + ", META=" + info.metaSummary();
                }
            } catch (OtaException e) {
                if (e.status == OtaProtocol.STATUS_ERR_SIG && e.getMessage() != null
                        && e.getMessage().contains(BOOT_REJECT_MARKER)) {
                    throw e;
                }
                lastError = e.getMessage();
                if (e.isTimeout() || e.status == OtaException.LOCAL_TRANSPORT) {
                    // The link may be a stale handle to the pre-reset device.
                    transport.onApplyAccepted();
                }
            }
            try {
                sleeper.sleep(pollIntervalMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw new OtaException(OtaException.LOCAL_CANCELLED, "Upgrade cancelled", ie);
            }
        }
        String detail = lastInfo != null ? ("last state: installed_version=" + lastInfo.installedVersion
                + ", META=" + lastInfo.metaSummary())
                : ("last error: " + (lastError != null ? lastError : "device did not reconnect"));
        throw new OtaException(OtaException.LOCAL_TIMEOUT,
                "Timed out waiting for the device to reboot into the new firmware ("
                        + (rebootTimeoutMs / 1000) + " s)"
                        + (sawPending ? "; device was in the PENDING verification stage" : "")
                        + "; " + detail);
    }

    private void safeSleep(long ms) {
        try {
            sleeper.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
