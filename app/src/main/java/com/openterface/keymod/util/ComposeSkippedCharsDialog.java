package com.openterface.keymod.util;

import android.content.Context;

import androidx.annotation.NonNull;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.openterface.keymod.R;
import com.openterface.keymod.keymap.KeyPlan;
import com.openterface.keymod.keymap.SkippedCharsReport;

import java.util.List;

/**
 * Tells the user which characters a send could not type, and why.
 *
 * <p>The sender never substitutes a wrong key for a missing character, so without this dialog
 * the gap is silent: the text arrives shorter than typed. Shown after a compose send when
 * {@code TextSender.Result.skipped()} is non-empty.
 */
public final class ComposeSkippedCharsDialog {

    /** Upper bound on listed code points per reason so a huge untypeable text stays readable. */
    private static final int MAX_ENTRIES_PER_SECTION = 40;

    private ComposeSkippedCharsDialog() {
    }

    public static void show(@NonNull Context context, @NonNull List<KeyPlan.Skipped> skipped) {
        List<SkippedCharsReport.Section> sections = SkippedCharsReport.sections(skipped);
        if (sections.isEmpty()) {
            return;
        }

        StringBuilder body =
                new StringBuilder(
                        context.getString(
                                R.string.compose_skipped_intro,
                                SkippedCharsReport.totalCount(skipped)));
        appendSections(body, context, sections);
        body.append("\n\n").append(context.getString(R.string.compose_skipped_hint));

        showBody(context, body);
    }

    /**
     * Compose Check view: lists what a plain ("send anyway") send skips, then what would still
     * be skipped when the host Unicode entry path is used. Without the second half the check
     * would claim characters are untypeable when "Send using host Unicode entry" can type them.
     */
    public static void showCheck(
            @NonNull Context context,
            @NonNull List<KeyPlan.Skipped> directSkipped,
            @NonNull List<KeyPlan.Skipped> unicodeSkipped) {
        List<SkippedCharsReport.Section> directSections =
                SkippedCharsReport.sections(directSkipped);
        if (directSections.isEmpty()) {
            return;
        }
        StringBuilder body =
                new StringBuilder(
                        context.getString(
                                R.string.compose_skipped_intro,
                                SkippedCharsReport.totalCount(directSkipped)));
        appendSections(body, context, directSections);
        body.append("\n\n").append(context.getString(R.string.compose_skipped_hint));

        body.append("\n\n").append(context.getString(R.string.compose_check_with_host_unicode));
        List<SkippedCharsReport.Section> unicodeSections =
                SkippedCharsReport.sections(unicodeSkipped);
        if (unicodeSections.isEmpty()) {
            body.append("\n").append(context.getString(R.string.compose_check_all_typeable));
        } else {
            appendSections(body, context, unicodeSections);
        }

        showBody(context, body);
    }

    private static void showBody(@NonNull Context context, @NonNull CharSequence body) {
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.compose_skipped_title)
                .setMessage(body)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private static void appendSections(
            @NonNull StringBuilder body,
            @NonNull Context context,
            @NonNull List<SkippedCharsReport.Section> sections) {
        for (SkippedCharsReport.Section section : sections) {
            body.append("\n\n")
                    .append(context.getString(reasonLabelRes(section.reason)))
                    .append(" (")
                    .append(section.totalCount)
                    .append(")");
            int shown = 0;
            for (SkippedCharsReport.Entry entry : section.entries) {
                if (shown >= MAX_ENTRIES_PER_SECTION) {
                    body.append("\n… ")
                            .append(
                                    context.getString(
                                            R.string.compose_skipped_more,
                                            section.entries.size() - shown));
                    break;
                }
                body.append("\n• ").append(entry.display());
                shown++;
            }
        }
    }

    private static int reasonLabelRes(@NonNull KeyPlan.SkipReason reason) {
        switch (reason) {
            case NO_MAPPING:
                return R.string.compose_skipped_reason_no_mapping;
            case UNSUPPORTED_OS_SEQUENCE:
                return R.string.compose_skipped_reason_unsupported_os_sequence;
            case UNICODE_DISABLED:
            default:
                return R.string.compose_skipped_reason_unicode_disabled;
        }
    }
}
