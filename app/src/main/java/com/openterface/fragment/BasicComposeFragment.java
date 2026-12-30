package com.openterface.fragment;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import com.openterface.keymod.ConnectionManager;
import com.openterface.keymod.CustomKeyboardView;
import com.openterface.keymod.MainActivity;
import com.openterface.keymod.R;
import com.openterface.keymod.ThemeManager;
import com.openterface.keymod.basic.KmBasicHoldLockController;
import com.openterface.keymod.basic.KmBasicKeyboardPrefs;
import com.openterface.keymod.compose.SavedTextItem;
import com.openterface.keymod.compose.SavedTextRepository;
import com.openterface.keymod.keyboard.BasicKeyboardLayout;
import com.openterface.keymod.keyboard.BasicKeyboardLayoutManager;
import com.openterface.keymod.prefs.KmProComposeDraftRetentionPrefs;
import com.openterface.keymod.prefs.KmProEmbeddedComposeDraftHolder;
import com.openterface.keymod.util.ComposeSendPreviewDialog;
import com.openterface.keymod.util.ComposeSendWarningDialog;
import com.openterface.keymod.util.ComposeSkippedCharsDialog;
import com.openterface.keymod.util.HidTextKeystrokeSender;
import com.openterface.keymod.util.KmProTextSender;
import com.openterface.keymod.util.LayoutProbeHelper;
import com.openterface.keymod.util.MacUnicodeHexAuditFlow;
import com.openterface.keymod.util.ImeComposeSendGate;
import com.openterface.keymod.util.NonAsciiTextHighlighter;
import com.openterface.keymod.widget.ComposeEditText;
import com.openterface.keymod.widget.MaskTransformationMethod;
import com.openterface.keymod.keymap.KeyPlan;
import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.SkippedCharsReport;
import com.openterface.keymod.keymap.UnicodePolicy;
import com.openterface.keymod.prefs.LayoutSettings;
import com.hoho.android.usbserial.driver.UsbSerialPort;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * KM Basic IME-style compose: same send gating as Pro IME sub-compose ({@link ImeComposeSendGate}),
 * with a combined Clear / undo-clear action, Save to library / Saved texts / Send and in-flight cancel
 * (Send becomes Stop).
 */
public class BasicComposeFragment extends Fragment implements ImeSavedTextFragment.Host {

    public static final String ARG_EMBEDDED_IN_KM_PRO = "embedded_in_km_pro";

    private static final String TAG_KM_PRO_HOST = "BasicComposeFragment";

    public static BasicComposeFragment instantiateWithPort(@Nullable UsbSerialPort p) {
        BasicComposeFragment f = new BasicComposeFragment();
        f.port = p;
        return f;
    }

    /**
     * Compose buffer embedded in KM Pro composite (portrait-locked); requests IME when shown.
     */
    @NonNull
    public static BasicComposeFragment instantiateForKmProEmbedded(@Nullable UsbSerialPort p) {
        BasicComposeFragment f = new BasicComposeFragment();
        Bundle args = new Bundle();
        args.putBoolean(ARG_EMBEDDED_IN_KM_PRO, true);
        f.setArguments(args);
        f.port = p;
        return f;
    }

    public UsbSerialPort port;

    private ComposeEditText editor;
    @Nullable private MaterialButton savedTextsBtn;
    private MaterialButton saveLibraryBtn;
    private MaterialButton clearBtn;
    private MaterialButton maskBtn;
    private MaterialButton sendBtn;
    @Nullable private View actionsRow;
    @Nullable private View sendProgressWrap;
    @Nullable private LinearProgressIndicator sendProgressBar;
    @Nullable private android.widget.TextView sendProgressLabel;
    @Nullable private View composeBrandLogo;
    /** KM Pro Compose: same top strip as full keyboard; null when not embedded. */
    @Nullable private CustomKeyboardView kmProShortcutStrip;
    @Nullable private View kmProShortcutStripWrap;
    @Nullable private MainActivity.OnTargetOsChangeListener kmProStripOsListener;
    @Nullable private String undoSnapshot;
    /**
     * True after a programmatic clear while {@link #undoSnapshot} holds the pre-clear buffer; any
     * user edit then clears the snapshot so the action returns to Clear-only.
     */
    private boolean undoClearEligible;
    /** Mask state of the buffer held in {@link #undoSnapshot}, restored by undo-clear. */
    private boolean undoMaskedSnapshot;
    /**
     * True while the editor displays masking dots instead of the real buffer. Only the display is
     * masked: the underlying Editable, and therefore what Send types, stays plain text. Clipboard
     * pastes turn it on by default.
     */
    private boolean textMasked;
    /** Skips user-edit handling in the editor {@link TextWatcher} for programmatic {@link EditText#setText}. */
    private boolean programmaticEditorChange;
    private final AtomicBoolean cancelSend = new AtomicBoolean(false);
    private volatile boolean sending;
    private boolean highlightNonAsciiChars;

    /** Show determinate send progress only for longer sends (avoids flicker on short buffers). */
    private static final int COMPOSE_SEND_PROGRESS_MIN_UNITS = 56;

    private static final long COMPOSE_SEND_PROGRESS_UI_MIN_INTERVAL_MS = 67L;

    /** Last N units: post every update so the bar does not skip ahead then jump to full. */
    private static final int COMPOSE_SEND_PROGRESS_TAIL_UNTHROTTLE = 40;

    private volatile boolean sendProgressUiActive;
    private int lastComposeSendRemainingForA11y = -1;
    private final Object sendProgressPostLock = new Object();
    private long sendProgressLastPostMs;

    /** Match {@link android.Manifest} {@code windowSoftInputMode} for {@link MainActivity}. */
    private static final int ACTIVITY_SOFT_INPUT_MODE =
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;

    private boolean isEmbeddedInKmPro() {
        Bundle a = getArguments();
        return a != null && a.getBoolean(ARG_EMBEDDED_IN_KM_PRO, false);
    }

    /**
     * Safely post a delayed runnable to the fragment's view, guarding against null
     * when the view has been destroyed (e.g., user navigated away).
     */
    private boolean safePostDelayed(Runnable r, long delayMillis) {
        View v = getView();
        if (v == null) {
            return false;
        }
        v.postDelayed(r, delayMillis);
        return true;
    }

    // Layout probe fields
    @Nullable private View layoutProbeStatus;
    @Nullable private android.widget.TextView layoutProbeText;
    @Nullable private ImageView layoutProbeDropdown;
    @Nullable private MaterialButton layoutProbeRecheckBtn;
    private static final String PREF_LAST_PROBE_RESULT = "layout_probe_last_result";
    private static final String PREF_LAST_PROBE_TIME = "layout_probe_last_time";
    private static final long PROBE_VALIDITY_MS = 24 * 60 * 60 * 1000L; // 24 hours
    /** Group 1 result from simple probe: "qwerty", "azerty", or "qwertz" */
    private String probeGroup1Result;

    private String getLayoutDisplayName(BasicKeyboardLayout layout) {
        if (layout == null) return "Unknown";
        switch (layout) {
            case US_QWERTY: return "English (US) ANSI";
            case UK_QWERTY: return "English (UK) ISO";
            case IT_QWERTY: return "Italian (IT) ISO";
            case ES_LATAM_QWERTY: return "Spanish (LatAm) ISO";
            case ES_SPAIN_QWERTY: return "Spanish (ES) ISO";
            case DE_QWERTZ: return "German (DE) ISO";
            case FR_AZERTY: return "French (FR) ISO";
            case BE_AZERTY: return "French (BE) ISO";
            case JP_JIS: return "Japanese (JP) JIS";
            case DK_QWERTY: return "Danish (DK) ISO";
            case PT_QWERTY: return "Portuguese (PT) ISO";
            case AU_QWERTY: return "English (AU) ANSI";
            case CH_QWERTZ: return "German (CH) ISO";
            case NORDIC_QWERTY: return "Nordic (NO/SE/FI) ISO";
            case CA_QWERTY: return "English (CA) ANSI";
            default: return layout.name();
        }
    }

    private void refreshLayoutProbeStatus() {
        if (layoutProbeStatus == null || layoutProbeText == null) return;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        String lastResult = prefs.getString(PREF_LAST_PROBE_RESULT, null);
        long lastTime = prefs.getLong(PREF_LAST_PROBE_TIME, 0);
        long now = System.currentTimeMillis();

        if (lastResult == null || lastTime == 0 || (now - lastTime) > PROBE_VALIDITY_MS) {
            String layoutDisplayName;
            if (isEmbeddedInKmPro()) {
                // KM Pro embedded: read from LayoutSettings (km_pro_keyboard_layout)
                LayoutId currentLayout = LayoutSettings.layout(requireContext());
                layoutDisplayName = getLayoutDisplayNameForKmPro(currentLayout);
            } else {
                // KM Basic standalone: read from BasicKeyboardLayoutManager
                BasicKeyboardLayout currentLayout = BasicKeyboardLayoutManager.get(requireContext()).getCurrentLayout();
                layoutDisplayName = getLayoutDisplayName(currentLayout);
            }
            layoutProbeText.setText(getString(R.string.layout_probe_status_prefix) + " " + layoutDisplayName);
            layoutProbeStatus.setVisibility(View.VISIBLE);
        } else {
            layoutProbeText.setText(getString(R.string.layout_probe_status_prefix) + " " + lastResult + " ✓");
            layoutProbeStatus.setVisibility(View.VISIBLE);
        }
    }

    /**
     * Returns the display name for a KM Pro {@link LayoutId}.
     * Mirrors the layout names used in the KM Pro settings UI.
     */
    private String getLayoutDisplayNameForKmPro(@NonNull LayoutId id) {
        switch (id) {
            case US: return getString(R.string.km_pro_layout_us);
            case UK: return getString(R.string.km_pro_layout_uk);
            case IT: return getString(R.string.km_pro_layout_it);
            case ES_LATAM: return getString(R.string.km_pro_layout_es_latam);
            case ES_SPAIN: return getString(R.string.km_pro_layout_es_spain);
            case DE: return getString(R.string.km_pro_layout_de);
            case FR: return getString(R.string.km_pro_layout_fr);
            case BE: return getString(R.string.km_pro_layout_be);
            case JP: return getString(R.string.km_pro_layout_jp);
            case DK: return getString(R.string.km_pro_layout_dk);
            case PT: return getString(R.string.km_pro_layout_pt);
            case AU: return getString(R.string.km_pro_layout_au);
            case CH: return getString(R.string.km_pro_layout_ch);
            case NORDIC: return getString(R.string.km_pro_layout_nordic);
            case CA: return getString(R.string.km_pro_layout_ca);
            default: return id.displayName();
        }
    }

    private void showLayoutProbeVerifyDialog(MainActivity ma, ConnectionManager cm, String text, boolean editorIsSourceBuffer) {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_layout_probe_initial, null);
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.layout_probe_verify_title)
                .setView(dialogView)
                .setPositiveButton(R.string.layout_probe_verify_send_probe, (dialog, which) -> {
                    sendProbeAndShowSelection(ma, cm, text, editorIsSourceBuffer);
                })
                .setNegativeButton(R.string.layout_probe_verify_skip, (dialog, which) -> {
                    sendBufferAfterGate(ma, cm, text, editorIsSourceBuffer);
                })
                .setCancelable(false)
                .show();
    }

    private void sendProbeAndShowSelection(MainActivity ma, ConnectionManager cm, String text, boolean editorIsSourceBuffer) {
        LayoutProbeHelper.sendProbeCharacters(requireContext(), cm);

        safePostDelayed(() -> {
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.layout_probe_check_title)
                    .setMessage(R.string.layout_probe_check_message)
                    .setPositiveButton(R.string.layout_probe_check_ok, (dialog, which) -> {
                        showLayoutSelectionDialog(ma, cm, text, editorIsSourceBuffer);
                    })
                    .setCancelable(false)
                    .show();
        }, 800);
    }

    private void showLayoutSelectionDialog(MainActivity ma, ConnectionManager cm, String text, boolean editorIsSourceBuffer) {
        String[] options = {
                getString(R.string.layout_probe_result_qwerty),
                getString(R.string.layout_probe_result_azerty),
                getString(R.string.layout_probe_result_qwertz),
                getString(R.string.layout_probe_result_other)
        };

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.layout_probe_what_do_you_see)
                .setItems(options, (dialog, which) -> {
                    // Save Group 1 result for detailed probe matching
                    probeGroup1Result = options[which];

                    // User selected a layout family - now show detailed confirmation
                    BasicKeyboardLayout familyDefault;
                    String[] detailedOptions;
                    BasicKeyboardLayout[] detailedLayouts;

                    switch (which) {
                        case 0: // QWERTY family
                            BasicKeyboardLayout[] qwertyLayouts = {
                                    BasicKeyboardLayout.US_QWERTY,
                                    BasicKeyboardLayout.UK_QWERTY,
                                    BasicKeyboardLayout.AU_QWERTY,
                                    BasicKeyboardLayout.CA_QWERTY,
                                    BasicKeyboardLayout.IT_QWERTY,
                                    BasicKeyboardLayout.ES_LATAM_QWERTY,
                                    BasicKeyboardLayout.ES_SPAIN_QWERTY,
                                    BasicKeyboardLayout.PT_QWERTY,
                                    BasicKeyboardLayout.DK_QWERTY,
                                    BasicKeyboardLayout.NORDIC_QWERTY,
                                    BasicKeyboardLayout.JP_JIS
                            };
                            detailedOptions = new String[qwertyLayouts.length + 1];
                            detailedLayouts = new BasicKeyboardLayout[qwertyLayouts.length + 1];
                            for (int i = 0; i < qwertyLayouts.length; i++) {
                                detailedOptions[i] = getLayoutDisplayName(qwertyLayouts[i]);
                                detailedLayouts[i] = qwertyLayouts[i];
                            }
                            detailedOptions[qwertyLayouts.length] = getString(R.string.layout_probe_other);
                            detailedLayouts[qwertyLayouts.length] = null;
                            familyDefault = BasicKeyboardLayout.US_QWERTY;
                            break;
                        case 1: // AZERTY family
                            BasicKeyboardLayout[] azertyLayouts = {
                                    BasicKeyboardLayout.FR_AZERTY,
                                    BasicKeyboardLayout.BE_AZERTY
                            };
                            detailedOptions = new String[azertyLayouts.length + 1];
                            detailedLayouts = new BasicKeyboardLayout[azertyLayouts.length + 1];
                            for (int i = 0; i < azertyLayouts.length; i++) {
                                detailedOptions[i] = getLayoutDisplayName(azertyLayouts[i]);
                                detailedLayouts[i] = azertyLayouts[i];
                            }
                            detailedOptions[azertyLayouts.length] = getString(R.string.layout_probe_other);
                            detailedLayouts[azertyLayouts.length] = null;
                            familyDefault = BasicKeyboardLayout.FR_AZERTY;
                            break;
                        case 2: // QWERTZ family
                            BasicKeyboardLayout[] qwertzLayouts = {
                                    BasicKeyboardLayout.DE_QWERTZ,
                                    BasicKeyboardLayout.CH_QWERTZ
                            };
                            detailedOptions = new String[qwertzLayouts.length + 1];
                            detailedLayouts = new BasicKeyboardLayout[qwertzLayouts.length + 1];
                            for (int i = 0; i < qwertzLayouts.length; i++) {
                                detailedOptions[i] = getLayoutDisplayName(qwertzLayouts[i]);
                                detailedLayouts[i] = qwertzLayouts[i];
                            }
                            detailedOptions[qwertzLayouts.length] = getString(R.string.layout_probe_other);
                            detailedLayouts[qwertzLayouts.length] = null;
                            familyDefault = BasicKeyboardLayout.DE_QWERTZ;
                            break;
                        default: // Other - skip detailed, use US QWERTY
                            familyDefault = BasicKeyboardLayout.US_QWERTY;
                            detailedOptions = null;
                            detailedLayouts = null;
                            break;
                    }

                    if (detailedOptions == null || detailedLayouts == null) {
                        // User selected "Other" at family level, skip detailed
                        applyProbeResult(familyDefault, options[which], cm);
                        return;
                    }

                    // Show detailed layout selection
                    showDetailedLayoutSelectionDialog(detailedOptions, detailedLayouts, familyDefault, cm);
                })
                .setOnCancelListener(dialog -> {
                    // User cancelled, don't send
                })
                .show();
    }

    private void showDetailedLayoutSelectionDialog(String[] options, BasicKeyboardLayout[] layouts, BasicKeyboardLayout fallback, ConnectionManager cm) {
        // Add "Run detailed probe" option at the end
        String[] extendedOptions = new String[options.length + 1];
        System.arraycopy(options, 0, extendedOptions, 0, options.length);
        extendedOptions[options.length] = getString(R.string.layout_probe_run_detailed);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.layout_probe_select_specific)
                .setItems(extendedOptions, (dialog, which) -> {
                    if (which == options.length) {
                        // User selected "Run detailed probe"
                        startDetailedProbe(cm);
                        return;
                    }
                    BasicKeyboardLayout selected = layouts[which];
                    if (selected == null) {
                        selected = fallback; // Use family default for "Other"
                    }
                    String resultText = getLayoutDisplayName(selected);
                    applyProbeResult(selected, resultText, cm);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void startDetailedProbe(ConnectionManager cm) {
        // Clear Group 1 first, then send Group 2
        LayoutProbeHelper.sendBackspaces(requireContext(), cm);
        safePostDelayed(() -> {
            LayoutProbeHelper.sendProbeCharactersGroup2(requireContext(), cm);
            safePostDelayed(() -> {
                showDetailedProbeGroup2Dialog(cm);
            }, 1500);
        }, 800);
    }

    private void showDetailedProbeGroup2Dialog(ConnectionManager cm) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.layout_probe_step_of, 2))
                .setItems(new String[] { "asdf", "qsdf", getString(R.string.layout_probe_other) }, (dialog, which) -> {
                    String group2Result;
                    switch (which) {
                        case 0: group2Result = "asdf"; break;
                        case 1: group2Result = "qsdf"; break;
                        default: group2Result = "other"; break;
                    }
                    continueDetailedProbeGroup3(cm, group2Result);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void continueDetailedProbeGroup3(ConnectionManager cm, String group2Result) {
        // Clear Group 2, then send Group 3
        LayoutProbeHelper.sendBackspacesGroup23(requireContext(), cm);
        safePostDelayed(() -> {
            LayoutProbeHelper.sendProbeCharactersGroup3(requireContext(), cm);
            safePostDelayed(() -> {
                showDetailedProbeGroup3Dialog(cm, group2Result);
            }, 1500);
        }, 800);
    }

    private void showDetailedProbeGroup3Dialog(ConnectionManager cm, String group2Result) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.layout_probe_step_of, 3))
                .setItems(new String[] { "zxcv", "wxcv", "yxcv", getString(R.string.layout_probe_other) }, (dialog, which) -> {
                    String group3Result;
                    switch (which) {
                        case 0: group3Result = "zxcv"; break;
                        case 1: group3Result = "wxcv"; break;
                        case 2: group3Result = "yxcv"; break;
                        default: group3Result = "other"; break;
                    }
                    continueDetailedProbeGroup4(cm, group2Result, group3Result);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void continueDetailedProbeGroup4(ConnectionManager cm, String group2Result, String group3Result) {
        // Clear Group 3, then send Group 4
        LayoutProbeHelper.sendBackspacesGroup23(requireContext(), cm);
        safePostDelayed(() -> {
            LayoutProbeHelper.sendProbeCharactersGroup4(requireContext(), cm);
            safePostDelayed(() -> {
                showDetailedProbeGroup4Dialog(cm, group2Result, group3Result);
            }, 1500);
        }, 800);
    }

    private void showDetailedProbeGroup4Dialog(ConnectionManager cm, String group2Result, String group3Result) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.layout_probe_step_of, 4))
                .setItems(new String[] { "12345", "&é\"'(", getString(R.string.layout_probe_other) }, (dialog, which) -> {
                    String group4Result;
                    switch (which) {
                        case 0: group4Result = "12345"; break;
                        case 1: group4Result = "12345alt"; break;
                        default: group4Result = "other"; break;
                    }
                    continueDetailedProbeGroup5(cm, group2Result, group3Result, group4Result);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void continueDetailedProbeGroup5(ConnectionManager cm, String group2Result, String group3Result, String group4Result) {
        // Clear Group 4, then send Group 5
        LayoutProbeHelper.sendBackspacesGroup456(requireContext(), cm);
        safePostDelayed(() -> {
            LayoutProbeHelper.sendProbeCharactersGroup5(requireContext(), cm);
            safePostDelayed(() -> {
                showDetailedProbeGroup5Dialog(cm, group2Result, group3Result, group4Result);
            }, 1500);
        }, 800);
    }

    private void showDetailedProbeGroup5Dialog(ConnectionManager cm, String group2Result, String group3Result, String group4Result) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.layout_probe_step_of, 5))
                .setItems(new String[] { "ioplkj", "ioplkj with different symbols", getString(R.string.layout_probe_other) }, (dialog, which) -> {
                    String group5Result;
                    switch (which) {
                        case 0: group5Result = "ioplkj"; break;
                        case 1: group5Result = "ioplkjalt"; break;
                        default: group5Result = "other"; break;
                    }
                    continueDetailedProbeGroup6(cm, group2Result, group3Result, group4Result, group5Result);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void continueDetailedProbeGroup6(ConnectionManager cm, String group2Result, String group3Result, String group4Result, String group5Result) {
        // Clear Group 5, then send Group 6
        LayoutProbeHelper.sendBackspacesGroup456(requireContext(), cm);
        safePostDelayed(() -> {
            LayoutProbeHelper.sendProbeCharactersGroup6(requireContext(), cm);
            safePostDelayed(() -> {
                showDetailedProbeGroup6Dialog(cm, group2Result, group3Result, group4Result, group5Result);
            }, 1500);
        }, 800);
    }

    private void showDetailedProbeGroup6Dialog(ConnectionManager cm, String group2Result, String group3Result, String group4Result, String group5Result) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.layout_probe_step_of, 6))
                .setItems(new String[] { "!@#$%", "!\"£$%", "!\"§$%", "!\"#¤%", "!\"·$%", "!\"#$%", "+\"*ç%", getString(R.string.layout_probe_other) }, (dialog, which) -> {
                    String group6Result;
                    switch (which) {
                        case 0: group6Result = "!@#$%"; break;
                        case 1: group6Result = "!\"£$%"; break;
                        case 2: group6Result = "!\"§$%"; break;
                        case 3: group6Result = "!\"#¤%"; break;
                        case 4: group6Result = "!\"·$%"; break;
                        case 5: group6Result = "!\"#$%"; break;
                        case 6: group6Result = "+\"*ç%"; break;
                        default: group6Result = "other"; break;
                    }
                    continueDetailedProbeGroup7(cm, group2Result, group3Result, group4Result, group5Result, group6Result);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void continueDetailedProbeGroup7(ConnectionManager cm, String group2Result, String group3Result, String group4Result, String group5Result, String group6Result) {
        // Clear Group 6, then send Group 7
        LayoutProbeHelper.sendBackspacesGroup456(requireContext(), cm);
        safePostDelayed(() -> {
            LayoutProbeHelper.sendProbeCharactersGroup7(requireContext(), cm);
            safePostDelayed(() -> {
                showDetailedProbeGroup7Dialog(cm, group2Result, group3Result, group4Result, group5Result, group6Result);
            }, 1500);
        }, 800);
    }

    private void showDetailedProbeGroup7Dialog(ConnectionManager cm, String group2Result, String group3Result, String group4Result, String group5Result, String group6Result) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.layout_probe_step_of, 7))
                .setItems(new String[] { "/", "-", "!", "=", getString(R.string.layout_probe_other) }, (dialog, which) -> {
                    String group7Result;
                    switch (which) {
                        case 0: group7Result = "/"; break;
                        case 1: group7Result = "-"; break;
                        case 2: group7Result = "!"; break;
                        case 3: group7Result = "="; break;
                        default: group7Result = "other"; break;
                    }
                    continueDetailedProbeGroup8(cm, group2Result, group3Result, group4Result, group5Result, group6Result, group7Result);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void continueDetailedProbeGroup8(ConnectionManager cm, String group2Result, String group3Result, String group4Result, String group5Result, String group6Result, String group7Result) {
        // Clear Group 7, then send Group 8
        LayoutProbeHelper.sendBackspacesGroup7(requireContext(), cm);
        safePostDelayed(() -> {
            LayoutProbeHelper.sendProbeCharactersGroup8(requireContext(), cm);
            safePostDelayed(() -> {
                showDetailedProbeGroup8Dialog(cm, group2Result, group3Result, group4Result, group5Result, group6Result, group7Result);
            }, 1500);
        }, 800);
    }

    private void showDetailedProbeGroup8Dialog(ConnectionManager cm, String group2Result, String group3Result, String group4Result, String group5Result, String group6Result, String group7Result) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.layout_probe_step_of, 8))
                .setItems(new String[] { ";=", "òì", "Ñ¡", ";^", "ç«", "æ´", getString(R.string.layout_probe_other) }, (dialog, which) -> {
                    String group8Result;
                    switch (which) {
                        case 0: group8Result = ";="; break;
                        case 1: group8Result = "òì"; break;
                        case 2: group8Result = "Ñ¡"; break;
                        case 3: group8Result = ";^"; break;
                        case 4: group8Result = "ç«"; break;
                        case 5: group8Result = "æ´"; break;
                        default: group8Result = "other"; break;
                    }
                    finishDetailedProbe(cm, group2Result, group3Result, group4Result, group5Result, group6Result, group7Result, group8Result);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void finishDetailedProbe(ConnectionManager cm, String group2Result, String group3Result, String group4Result, String group5Result, String group6Result, String group7Result, String group8Result) {
        // Match layout based on all 8 group results
        BasicKeyboardLayout detectedLayout = matchLayoutFromProbeResults(group2Result, group3Result, group4Result, group5Result, group6Result, group7Result, group8Result);
        String resultText = getLayoutDisplayName(detectedLayout);

        // Clear Group 8
        LayoutProbeHelper.sendBackspacesGroup8(requireContext(), cm);

        // Show completion dialog with detected layout
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.layout_probe_complete_title)
                .setMessage(getString(R.string.layout_probe_complete_message, resultText))
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    applyProbeResult(detectedLayout, resultText, cm);
                })
                .setNegativeButton(R.string.layout_probe_complete_redetect, (dialog, which) -> {
                    // User wants to re-detect, start from Group 1 again
                    MainActivity ma = (MainActivity) getActivity();
                    if (ma != null) {
                        showLayoutProbeVerifyDialog(ma, cm, "", false);
                    }
                })
                .show();
    }

    private BasicKeyboardLayout matchLayoutFromProbeResults(String group2, String group3, String group4, String group5, String group6, String group7, String group8) {
        // Verified probe results per layout (from BasicKeyboardLayout.java):
        //
        // Group 1: qwerty (US/UK/AU/CA/IT/ES_LATAM/ES_SPAIN/PT/DK/NORDIC/JP) / azerty (FR/BE) / qwertz (DE/CH)
        // Group 2: asdf (QWERTY/QWERTZ) / qsdf (AZERTY)
        // Group 3: zxcv (QWERTY) / wxcv (AZERTY) / yxcv (QWERTZ)
        // Group 6 (Shift+1..5): !@#$% (US/AU/CA) / !"£$% (UK/IT) / !"§$% (DE) / !"#¤% (DK/NORDIC) / !"·$% (ES_SPAIN) / !"#$% (ES_LATAM/JP/PT) / +"*ç% (CH)
        // Group 7 (HID 0x38): / (US/UK/AU/CA/JP) / - (IT/ES_LATAM/ES_SPAIN/DE/CH/DK/NORDIC/PT) / ! (FR) / = (BE)
        // Group 8 (HID 0x33+0x2E): ;= (US/UK/AU/CA) / òì (IT) / Ñ¡ (ES_SPAIN/ES_LATAM) / ;^ (JP) / ç« (PT) / æ´ (DK/NORDIC) / ö^ (CH)

        // AZERTY family: Group 1 = "azerty" or Group 2 = "qsdf" or Group 3 = "wxcv"
        if ("azerty".equals(probeGroup1Result) || "qsdf".equals(group2) || "wxcv".equals(group3)) {
            // Use Group 7 to distinguish FR from BE
            if ("=".equals(group7)) {
                return BasicKeyboardLayout.BE_AZERTY;
            }
            return BasicKeyboardLayout.FR_AZERTY;
        }

        // QWERTZ family: Group 1 = "qwertz" or Group 3 = "yxcv"
        if ("qwertz".equals(probeGroup1Result) || "yxcv".equals(group3)) {
            // Distinguish DE from CH via Group 6
            if ("+\"*ç%".equals(group6)) {
                return BasicKeyboardLayout.CH_QWERTZ;
            }
            return BasicKeyboardLayout.DE_QWERTZ;
        }

        // QWERTY family: Group 1 = "qwerty" or Group 2 = "asdf" or Group 3 = "zxcv"
        if ("qwerty".equals(probeGroup1Result) || "asdf".equals(group2) || "zxcv".equals(group3)) {
            // Use Group 6 first for layouts with unique Shift+number patterns
            if ("!\"§$%".equals(group6)) {
                return BasicKeyboardLayout.DE_QWERTZ; // fallback if QWERTZ detection missed
            }
            if ("+\"*ç%".equals(group6)) {
                return BasicKeyboardLayout.CH_QWERTZ; // fallback if QWERTZ detection missed
            }
            if ("!\"#¤%".equals(group6)) {
                // DK and NORDIC share this G6 signature; distinguish via Group 8
                if ("æ´".equals(group8)) {
                    // DK and NORDIC are indistinguishable by probe; default to DK
                    return BasicKeyboardLayout.DK_QWERTY;
                }
            }
            if ("!\"·$%".equals(group6)) {
                return BasicKeyboardLayout.ES_SPAIN_QWERTY;
            }

            // Use Group 8 as primary discriminator for remaining QWERTY layouts
            if ("òì".equals(group8)) {
                return BasicKeyboardLayout.IT_QWERTY;
            }
            if (";^".equals(group8)) {
                return BasicKeyboardLayout.JP_JIS;
            }
            if ("ç«".equals(group8)) {
                return BasicKeyboardLayout.PT_QWERTY;
            }
            if ("æ´".equals(group8)) {
                // DK or NORDIC (fallback if G6 didn't match)
                return BasicKeyboardLayout.DK_QWERTY;
            }
            if ("Ñ¡".equals(group8)) {
                // ES_LATAM has Group 6 = !"#$% (same as US); ES_SPAIN already matched above
                return BasicKeyboardLayout.ES_LATAM_QWERTY;
            }
            // Group 8 = ";=" → US, UK, AU, or CA
            if ("!\"£$%".equals(group6)) {
                return BasicKeyboardLayout.UK_QWERTY;
            }
            // US/AU/CA all produce G6="!@#$%" and G8=";=" - indistinguishable by probe
            // Default to US QWERTY; user can manually switch to AU/CA if needed
            return BasicKeyboardLayout.US_QWERTY;
        }

        // Fallback
        return BasicKeyboardLayout.US_QWERTY;
    }

    /** Maps a probe result layout to the matching KM Pro layout id. */
    @NonNull
    private static LayoutId kmProLayoutIdFor(@NonNull BasicKeyboardLayout layout) {
        switch (layout) {
            case US_QWERTY: return LayoutId.US;
            case UK_QWERTY: return LayoutId.UK;
            case AU_QWERTY: return LayoutId.AU;
            case CA_QWERTY: return LayoutId.CA;
            case IT_QWERTY: return LayoutId.IT;
            case ES_LATAM_QWERTY: return LayoutId.ES_LATAM;
            case ES_SPAIN_QWERTY: return LayoutId.ES_SPAIN;
            case DE_QWERTZ: return LayoutId.DE;
            case CH_QWERTZ: return LayoutId.CH;
            case FR_AZERTY: return LayoutId.FR;
            case BE_AZERTY: return LayoutId.BE;
            case JP_JIS: return LayoutId.JP;
            case DK_QWERTY: return LayoutId.DK;
            case PT_QWERTY: return LayoutId.PT;
            case NORDIC_QWERTY: return LayoutId.NORDIC;
            default: return LayoutId.US;
        }
    }

    private void applyProbeResult(BasicKeyboardLayout layout, String resultText, ConnectionManager cm) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        prefs.edit()
                .putString(PREF_LAST_PROBE_RESULT, resultText)
                .putLong(PREF_LAST_PROBE_TIME, System.currentTimeMillis())
                .apply();

        BasicKeyboardLayoutManager.get(requireContext()).setLayout(layout);
        if (isEmbeddedInKmPro()) {
            // Keep the KM Pro layout preference in lockstep: KM Pro text injection resolves
            // LayoutSettings (km_pro_keyboard_layout), so updating only the Basic preference
            // left the sender on the old table (e.g. detection showed English (US) ✓ while
            // text was still typed with the German QWERTZ table, swapping y/z).
            LayoutSettings.setLayout(requireContext(), kmProLayoutIdFor(layout));
        }
        refreshLayoutProbeStatus();

        Toast.makeText(requireContext(),
                getString(R.string.layout_probe_auto_switched, getLayoutDisplayName(layout)),
                Toast.LENGTH_SHORT).show();

        LayoutProbeHelper.sendBackspaces(requireContext(), cm);

        // Do not auto-send the pending text here: probe characters/backspaces are still being
        // flushed asynchronously on the probe executor, and sending text concurrently garbles output.
        // The editor keeps its content; the user can press Send again once the probe has finished.
    }

    private void onLayoutProbeRecheckClicked() {
        MainActivity ma = mainActivity();
        if (ma == null) return;
        ConnectionManager cm = ma.getConnectionManager();
        if (cm == null || !cm.isConnected()) {
            Toast.makeText(requireContext(), R.string.layout_probe_not_connected, Toast.LENGTH_SHORT).show();
            return;
        }
        sendProbeAndShowSelection(ma, cm, "", false);
    }

    /**
     * Show a dialog allowing the user to manually select a keyboard layout.
     * Available directly from the "Layout: ????" status row in Compose & Send.
     */
    private void showLayoutPickerDialog() {
        final BasicKeyboardLayoutManager layoutManager = BasicKeyboardLayoutManager.get(requireContext());
        final BasicKeyboardLayout[] layoutOrder = {
                BasicKeyboardLayout.US_QWERTY,
                BasicKeyboardLayout.UK_QWERTY,
                BasicKeyboardLayout.IT_QWERTY,
                BasicKeyboardLayout.ES_LATAM_QWERTY,
                BasicKeyboardLayout.ES_SPAIN_QWERTY,
                BasicKeyboardLayout.DE_QWERTZ,
                BasicKeyboardLayout.FR_AZERTY,
                BasicKeyboardLayout.BE_AZERTY,
                BasicKeyboardLayout.JP_JIS,
                BasicKeyboardLayout.DK_QWERTY,
                BasicKeyboardLayout.PT_QWERTY,
                BasicKeyboardLayout.AU_QWERTY,
                BasicKeyboardLayout.CH_QWERTZ,
                BasicKeyboardLayout.NORDIC_QWERTY,
                BasicKeyboardLayout.CA_QWERTY
        };
        // Mirrors layoutOrder 1:1 so the KM Pro preference can be updated in lockstep.
        final LayoutId[] kmProLayoutIds = {
                LayoutId.US,
                LayoutId.UK,
                LayoutId.IT,
                LayoutId.ES_LATAM,
                LayoutId.ES_SPAIN,
                LayoutId.DE,
                LayoutId.FR,
                LayoutId.BE,
                LayoutId.JP,
                LayoutId.DK,
                LayoutId.PT,
                LayoutId.AU,
                LayoutId.CH,
                LayoutId.NORDIC,
                LayoutId.CA
        };

        final String[] displayNames = new String[layoutOrder.length];
        for (int i = 0; i < displayNames.length; i++) {
            displayNames[i] = getLayoutDisplayName(layoutOrder[i]);
        }

        final boolean embedded = isEmbeddedInKmPro();
        int checkedIndex = -1;
        if (embedded) {
            LayoutId current = LayoutSettings.layout(requireContext());
            for (int i = 0; i < kmProLayoutIds.length; i++) {
                if (kmProLayoutIds[i] == current) {
                    checkedIndex = i;
                    break;
                }
            }
        } else {
            BasicKeyboardLayout currentLayout = layoutManager.getCurrentLayout();
            for (int i = 0; i < layoutOrder.length; i++) {
                if (layoutOrder[i] == currentLayout) {
                    checkedIndex = i;
                    break;
                }
            }
        }

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.layout_probe_select_specific)
                .setSingleChoiceItems(displayNames, checkedIndex, (dialog, which) -> {
                    if (which >= 0 && which < layoutOrder.length) {
                        layoutManager.setLayout(layoutOrder[which]);
                        if (embedded) {
                            LayoutSettings.setLayout(requireContext(), kmProLayoutIds[which]);
                        }
                        // Clear the cached probe result so the status row reflects the
                        // manually-picked layout instead of a stale auto-detected value.
                        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
                        prefs.edit().remove(PREF_LAST_PROBE_RESULT).remove(PREF_LAST_PROBE_TIME).apply();
                        refreshLayoutProbeStatus();
                        Toast.makeText(requireContext(),
                                getString(R.string.layout_probe_auto_switched, displayNames[which]),
                                Toast.LENGTH_SHORT).show();
                    }
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void saveKmProEmbeddedDraftIfNeeded() {
        if (!isEmbeddedInKmPro() || getContext() == null) {
            return;
        }
        if (!KmProComposeDraftRetentionPrefs.read(requireContext())) {
            return;
        }
        if (sending) {
            return;
        }
        if (editor == null) {
            return;
        }
        String text = editor.getText() != null ? editor.getText().toString() : "";
        KmProEmbeddedComposeDraftHolder.saveFromEmbeddedEditor(
                text, undoSnapshot, highlightNonAsciiChars, textMasked, undoMaskedSnapshot);
    }

    private void restoreKmProEmbeddedDraftIfNeeded() {
        if (!isEmbeddedInKmPro() || getContext() == null || editor == null) {
            return;
        }
        if (!KmProComposeDraftRetentionPrefs.read(requireContext())) {
            return;
        }
        KmProEmbeddedComposeDraftHolder.Snapshot d = KmProEmbeddedComposeDraftHolder.consumeDraft();
        if (d == null) {
            return;
        }
        String et = d.editorText != null ? d.editorText : "";
        runWithProgrammaticEditorChange(() -> editor.setText(et));
        if (et.isEmpty()) {
            undoSnapshot = d.undoSnapshot;
            undoClearEligible = undoSnapshot != null && !undoSnapshot.isEmpty();
            undoMaskedSnapshot = d.undoSnapshotMasked;
            setTextMasked(false);
        } else {
            undoSnapshot = null;
            undoClearEligible = false;
            undoMaskedSnapshot = false;
            setTextMasked(d.masked);
        }
        highlightNonAsciiChars = d.highlightNonAscii;
        refreshToolbarState();
        refreshComposeBrandLogoVisibility();
        refreshEditorNonAsciiHighlights(false);
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_basic_compose, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        editor = view.findViewById(R.id.basic_compose_editor);
        editor.setImeOptions(editor.getImeOptions() | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        editor.setOnClipboardPasteListener(this::onEditorClipboardPaste);
        savedTextsBtn = view.findViewById(R.id.basic_compose_saved_texts);
        saveLibraryBtn = view.findViewById(R.id.basic_compose_save_library);
        clearBtn = view.findViewById(R.id.basic_compose_clear);
        maskBtn = view.findViewById(R.id.basic_compose_mask);
        sendBtn = view.findViewById(R.id.basic_compose_send);
        actionsRow = view.findViewById(R.id.basic_compose_actions);
        sendProgressWrap = view.findViewById(R.id.basic_compose_send_progress_wrap);
        sendProgressBar = view.findViewById(R.id.basic_compose_send_progress);
        sendProgressLabel = view.findViewById(R.id.basic_compose_send_progress_label);
        composeBrandLogo = view.findViewById(R.id.basic_compose_brand_logo);

        // Layout probe status row
        layoutProbeStatus = view.findViewById(R.id.basic_compose_layout_probe_status);
        layoutProbeText = view.findViewById(R.id.basic_compose_layout_probe_text);
        layoutProbeDropdown = view.findViewById(R.id.basic_compose_layout_probe_dropdown);
        layoutProbeRecheckBtn = view.findViewById(R.id.basic_compose_layout_probe_recheck);

        if (layoutProbeText != null) {
            layoutProbeText.setOnClickListener(v -> showLayoutPickerDialog());
        }
        if (layoutProbeDropdown != null) {
            layoutProbeDropdown.setOnClickListener(v -> showLayoutPickerDialog());
        }

        clearBtn.setOnClickListener(v -> onClearOrUndoClearClicked());
        maskBtn.setOnClickListener(v -> onMaskClicked());
        sendBtn.setOnClickListener(v -> onSendClicked());
        if (savedTextsBtn != null) {
            savedTextsBtn.setOnClickListener(v -> onSavedTextsClicked());
        }
        saveLibraryBtn.setOnClickListener(v -> onSaveLibraryClicked());

        if (layoutProbeRecheckBtn != null) {
            layoutProbeRecheckBtn.setOnClickListener(v -> onLayoutProbeRecheckClicked());
        }

        prepareComposeSendProgressIndicator();

        editor.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        if (!programmaticEditorChange
                                && undoClearEligible
                                && s != null
                                && s.length() > 0) {
                            undoClearEligible = false;
                            undoSnapshot = null;
                        }
                        refreshToolbarState();
                        refreshComposeBrandLogoVisibility();
                        refreshEditorNonAsciiHighlights(false);
                        resetMaskWhenBufferEmpty();
                    }
                });
        refreshToolbarState();
        refreshComposeBrandLogoVisibility();
        setupBasicComposeImeInsets(view);
        refreshComposeLayoutState(view);
        view.post(() -> refreshComposeLayoutState(view));

        setupKmProEmbeddedShortcutStripIfNeeded(view);

        restoreKmProEmbeddedDraftIfNeeded();

        // Initialize layout probe status
        refreshLayoutProbeStatus();
    }

    @Override
    public void onDestroyView() {
        tearDownKmProEmbeddedShortcutStripIfNeeded();
        hideSendProgressUi();
        sendProgressWrap = null;
        sendProgressBar = null;
        sendProgressLabel = null;
        maskBtn = null;
        textMasked = false;
        undoMaskedSnapshot = false;
        super.onDestroyView();
    }

    private void prepareComposeSendProgressIndicator() {
        if (sendProgressBar != null) {
            sendProgressBar.setIndeterminate(false);
            sendProgressBar.setMax(1000);
        }
    }

    /**
     * Posts compose send progress UI work only while the fragment view is attached, so HID thread
     * callbacks cannot resurrect UI after teardown or completion.
     */
    private void postComposeProgressUi(@NonNull Runnable r) {
        if (getActivity() == null || !isAdded() || getView() == null) {
            return;
        }
        getActivity().runOnUiThread(r);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        View v = getView();
        if (v != null) {
            refreshComposeLayoutState(v);
        }
        prepareComposeSendProgressIndicator();
    }

    /**
     * Portrait: always show Clear / undo-clear / Send and let the editor fill the available compose area
     * so there is no large dead gap above the action row.
     *
     * <p>Landscape: while the IME is open (non-zero bottom IME inset), hide the action row and let
     * the editor use {@code MATCH_PARENT} so typing space is maximized. When the keyboard is
     * dismissed or minimized (IME inset back to 0), show the row again so Send / Clear / undo-clear stay
     * reachable without rotating to portrait.
     */
    private void refreshComposeLayoutState(@NonNull View root) {
        if (actionsRow == null || editor == null) {
            return;
        }
        boolean landscape =
                root.getResources().getConfiguration().orientation
                        == Configuration.ORIENTATION_LANDSCAPE;
        int imeBottom = 0;
        WindowInsetsCompat windowInsets = ViewCompat.getRootWindowInsets(root);
        if (windowInsets != null) {
            imeBottom = windowInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
        }
        boolean hideActionsForLandscapeIme = landscape && imeBottom > 0;

        actionsRow.setVisibility(hideActionsForLandscapeIme ? View.GONE : View.VISIBLE);

        ViewGroup.LayoutParams lp = editor.getLayoutParams();
        if (lp != null) {
            lp.height =
                    (!landscape || hideActionsForLandscapeIme)
                            ? ViewGroup.LayoutParams.MATCH_PARENT
                            : ViewGroup.LayoutParams.WRAP_CONTENT;
            editor.setLayoutParams(lp);
        }

        refreshComposeBrandLogoVisibility();
        root.post(root::requestLayout);
    }

    /**
     * Pad the compose root by {@link WindowInsetsCompat.Type#ime()} bottom so the editor and
     * action row stay above the soft keyboard, and by {@link WindowInsetsCompat.Type#navigationBars()}
     * (merged with {@link WindowInsetsCompat.Type#displayCutout()}) on left / right / bottom so
     * content is not clipped under the system nav bar in portrait (when the IME is hidden) nor
     * under the side nav strip in either landscape orientation. Top is left to
     * {@link KeyboardMouseFragment#applyKmBasicChromeTopInset} since the chrome strip above this
     * fragment owns the status-bar inset. With {@code targetSdk 35} the framework no longer
     * auto-pads under {@code setDecorFitsSystemWindows(true)}, so each fragment must apply its own
     * insets — same pattern as {@link BasicNumPadFragment#installNumpadContentInsets}. Bottom uses
     * {@link Math#max} of {@code ime} and {@code navigationBars} (rather than additive) so the
     * action row is not pushed above the open keyboard with a visible nav-bar-sized gap.
     */
    private void setupBasicComposeImeInsets(@NonNull View root) {
        final int baseStart = ViewCompat.getPaddingStart(root);
        final int baseTop = root.getPaddingTop();
        final int baseEnd = ViewCompat.getPaddingEnd(root);
        final int baseBottom = root.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(
                root,
                (v, windowInsets) -> {
                    Insets bars =
                            windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars());
                    Insets cut =
                            windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout());
                    int imeBottom = windowInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
                    int leftInset = Math.max(bars.left, cut.left);
                    int rightInset = Math.max(bars.right, cut.right);
                    int bottomInset = Math.max(imeBottom, Math.max(bars.bottom, cut.bottom));
                    ViewCompat.setPaddingRelative(
                            v,
                            baseStart + leftInset,
                            baseTop,
                            baseEnd + rightInset,
                            baseBottom + bottomInset);
                    refreshComposeLayoutState(v);
                    return windowInsets;
                });
        root.post(() -> ViewCompat.requestApplyInsets(root));
        root.postDelayed(() -> ViewCompat.requestApplyInsets(root), 120);
    }

    @Override
    public void onResume() {
        super.onResume();
        Window w = requireActivity().getWindow();
        w.setSoftInputMode(ACTIVITY_SOFT_INPUT_MODE);
        View v = getView();
        if (v != null) {
            v.post(() -> ViewCompat.requestApplyInsets(v));
            v.postDelayed(() -> ViewCompat.requestApplyInsets(v), 120);
        }
        if (isEmbeddedInKmPro()) {
            requestEditorImeForKmProEmbedded();
        }
    }

    @Override
    public void onPause() {
        saveKmProEmbeddedDraftIfNeeded();
        if (getActivity() != null) {
            getActivity().getWindow().setSoftInputMode(ACTIVITY_SOFT_INPUT_MODE);
        }
        super.onPause();
    }

    /** When hosted inside KM Pro Compose tab: focus editor and show soft keyboard. */
    public void requestEditorImeForKmProEmbedded() {
        if (!isEmbeddedInKmPro() || editor == null || !isAdded()) {
            return;
        }
        editor.requestFocus();
        InputMethodManager imm =
                (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm == null) {
            return;
        }
        editor.post(() -> imm.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT));
        editor.postDelayed(() -> imm.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT), 220);
    }

    private void onSavedTextsClicked() {
        if (sending) {
            return;
        }
        MainActivity ma = mainActivity();
        if (ma == null) {
            return;
        }
        ma.showImeSavedTextOverlay(this);
    }

    private void onSaveLibraryClicked() {
        if (sending) {
            return;
        }
        SavedTextRepository repo = new SavedTextRepository(requireContext());
        SavedTextItem added = repo.addFromPlainText(readCurrentEditorText());
        if (added == null) {
            Toast.makeText(requireContext(), R.string.ime_saved_text_save_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(requireContext(), R.string.ime_saved_text_saved, Toast.LENGTH_SHORT).show();
    }

    private void runWithProgrammaticEditorChange(@NonNull Runnable r) {
        programmaticEditorChange = true;
        try {
            r.run();
        } finally {
            programmaticEditorChange = false;
        }
    }

    private void onClearOrUndoClearClicked() {
        if (sending || editor == null) {
            return;
        }
        if (undoClearEligible && undoSnapshot != null && !undoSnapshot.isEmpty()) {
            performUndoClear();
            return;
        }
        Editable cur = editor.getText();
        if (cur == null || cur.length() == 0) {
            return;
        }
        undoSnapshot = cur.toString();
        undoMaskedSnapshot = textMasked;
        undoClearEligible = true;
        runWithProgrammaticEditorChange(() -> editor.setText(""));
        setTextMasked(false);
        refreshToolbarState();
    }

    private void performUndoClear() {
        if (sending || editor == null || undoSnapshot == null) {
            return;
        }
        final String snap = undoSnapshot;
        final boolean snapMasked = undoMaskedSnapshot;
        runWithProgrammaticEditorChange(
                () -> {
                    editor.setText(snap);
                    int len = editor.getText() != null ? editor.getText().length() : 0;
                    editor.setSelection(len);
                });
        setTextMasked(snapMasked);
        undoSnapshot = null;
        undoClearEligible = false;
        undoMaskedSnapshot = false;
        refreshToolbarState();
    }

    /** Mask button: toggles masking dots for the current buffer. */
    private void onMaskClicked() {
        if (sending || editor == null) {
            return;
        }
        Editable cur = editor.getText();
        if (cur == null || cur.length() == 0) {
            return;
        }
        setTextMasked(!textMasked);
    }

    /**
     * Called after clipboard text has been inserted (context-menu Paste or an IME clipboard chip).
     * Anything that arrives from the clipboard is masked by default.
     */
    private void onEditorClipboardPaste() {
        if (sending || editor == null) {
            return;
        }
        Editable cur = editor.getText();
        if (cur == null || cur.length() == 0 || textMasked) {
            return;
        }
        Log.i(TAG_KM_PRO_HOST, "Clipboard paste detected (" + cur.length() + " chars); masking buffer");
        setTextMasked(true);
        if (isAdded()) {
            Toast.makeText(requireContext(), R.string.compose_mask_auto_on, Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Applies or clears the masking dots on the editor. The buffer itself is untouched, so Send
     * still types the real characters and the Clear/undo snapshot keeps the plain text.
     */
    private void setTextMasked(boolean masked) {
        textMasked = masked;
        if (editor == null) {
            return;
        }
        int selStart = editor.getSelectionStart();
        int selEnd = editor.getSelectionEnd();
        editor.setTransformationMethod(masked ? MaskTransformationMethod.getInstance() : null);
        Editable text = editor.getText();
        int len = text != null ? text.length() : 0;
        if (selStart >= 0 && selEnd >= 0) {
            int lo = Math.min(Math.min(selStart, selEnd), len);
            int hi = Math.min(Math.max(selStart, selEnd), len);
            if (editor.getSelectionStart() != lo || editor.getSelectionEnd() != hi) {
                editor.setSelection(lo, hi);
            }
        }
        refreshMaskButtonState();
    }

    /** Clears masking once the buffer is emptied by editing (Clear handles its own reset). */
    private void resetMaskWhenBufferEmpty() {
        if (!textMasked || editor == null) {
            return;
        }
        Editable cur = editor.getText();
        if (cur != null && cur.length() > 0) {
            return;
        }
        editor.post(
                () -> {
                    if (editor == null || sending || !textMasked || !isAdded() || getView() == null) {
                        return;
                    }
                    Editable posted = editor.getText();
                    if (posted == null || posted.length() == 0) {
                        setTextMasked(false);
                    }
                });
    }

    private void refreshMaskButtonState() {
        if (maskBtn == null || editor == null) {
            return;
        }
        Editable t = editor.getText();
        boolean hasText = t != null && t.length() > 0;
        boolean enabled = hasText && !sending;
        maskBtn.setEnabled(enabled);
        maskBtn.setAlpha(enabled ? 1f : 0.45f);
        maskBtn.setIconResource(
                textMasked ? R.drawable.ic_visibility_24 : R.drawable.ic_visibility_off_24);
        maskBtn.setContentDescription(
                getString(textMasked ? R.string.compose_mask_show : R.string.compose_mask_hide));
        Context ctx = maskBtn.getContext();
        int primary =
                MaterialColors.getColor(
                        maskBtn,
                        com.google.android.material.R.attr.colorPrimary,
                        ThemeManager.getColorPrimary(ctx));
        int primaryContainer =
                MaterialColors.getColor(
                        maskBtn,
                        com.google.android.material.R.attr.colorPrimaryContainer,
                        ThemeManager.getColorPrimaryContainer(ctx));
        int onPrimaryContainer =
                MaterialColors.getColor(
                        maskBtn,
                        com.google.android.material.R.attr.colorOnPrimaryContainer,
                        primaryContainer);
        int outline =
                MaterialColors.getColor(
                        maskBtn,
                        com.google.android.material.R.attr.colorOutline,
                        ContextCompat.getColor(ctx, R.color.divider));
        int onSurface =
                MaterialColors.getColor(
                        maskBtn,
                        com.google.android.material.R.attr.colorOnSurface,
                        ContextCompat.getColor(ctx, R.color.text_primary));
        if (textMasked) {
            maskBtn.setBackgroundTintList(ColorStateList.valueOf(primaryContainer));
            maskBtn.setStrokeColor(ColorStateList.valueOf(primary));
            maskBtn.setIconTint(ColorStateList.valueOf(onPrimaryContainer));
        } else {
            maskBtn.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
            maskBtn.setStrokeColor(ColorStateList.valueOf(outline));
            maskBtn.setIconTint(ColorStateList.valueOf(onSurface));
        }
    }

    private void onSendClicked() {
        MainActivity ma = mainActivity();
        if (ma == null || editor == null || sendBtn == null) {
            return;
        }
        if (sending) {
            cancelSend.set(true);
            return;
        }
        ConnectionManager cm = ma.getConnectionManager();
        String text = editor.getText() != null ? editor.getText().toString() : "";

        // Check if we need to show layout probe dialog (first time or expired)
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        long lastProbeTime = prefs.getLong(PREF_LAST_PROBE_TIME, 0);
        long now = System.currentTimeMillis();
        boolean needsProbe = lastProbeTime == 0 || (now - lastProbeTime) > PROBE_VALIDITY_MS;

        if (needsProbe && cm != null && cm.isConnected()) {
            showLayoutProbeVerifyDialog(ma, cm, text, true);
        } else {
            sendBufferAfterGate(ma, cm, text, true);
        }
    }

    private void sendBufferAfterGate(
            @NonNull MainActivity ma,
            @Nullable ConnectionManager cm,
            @NonNull String text,
            boolean editorIsSourceBuffer) {
        ImeComposeSendGate.SendAssessment assessment = ImeComposeSendGate.assess(cm, text);
        if (assessment.hardBlockReasonResId != null) {
            Toast.makeText(requireContext(), assessment.hardBlockReasonResId, Toast.LENGTH_SHORT).show();
            return;
        }
        if (assessment.warningInfo != null) {
            showComposeSendWarningDialog(ma, cm, assessment.warningInfo, text, editorIsSourceBuffer);
            return;
        }
        startSend(ma, cm, text, editorIsSourceBuffer, false);
    }

    private void showComposeSendWarningDialog(
            @NonNull MainActivity ma,
            @Nullable ConnectionManager cm,
            @NonNull ImeComposeSendGate.WarningInfo warningInfo,
            @NonNull String pendingSendText,
            boolean editorIsSourceBuffer) {
        if (editor == null || sending) {
            return;
        }
        final Runnable sendWithUnicodeHostEntry =
                isEmbeddedInKmPro() && warningInfo.hasNonAscii
                        ? () -> {
                            MainActivity maNow = mainActivity();
                            if (maNow == null || editor == null || sending) {
                                return;
                            }
                            String now =
                                    editorIsSourceBuffer
                                            ? (editor.getText() != null ? editor.getText().toString() : "")
                                            : pendingSendText;
                            ImeComposeSendGate.SendAssessment reassess =
                                    ImeComposeSendGate.assess(cm, now);
                            if (reassess.hardBlockReasonResId != null) {
                                Toast.makeText(
                                                requireContext(),
                                                reassess.hardBlockReasonResId,
                                                Toast.LENGTH_SHORT)
                                        .show();
                                refreshToolbarState();
                                return;
                            }
                            showUnicodeHostSendConfirmDialog(maNow, cm, now, editorIsSourceBuffer);
                        }
                        : null;
        ComposeSendWarningDialog.show(
                requireContext(),
                warningInfo,
                pendingSendText,
                () -> {
                    MainActivity ma2 = mainActivity();
                    if (ma2 == null || editor == null || sending) {
                        return;
                    }
                    String now =
                            editorIsSourceBuffer
                                    ? (editor.getText() != null ? editor.getText().toString() : "")
                                    : pendingSendText;
                    ImeComposeSendGate.SendAssessment reassess =
                            ImeComposeSendGate.assess(cm, now);
                    if (reassess.hardBlockReasonResId != null) {
                        Toast.makeText(requireContext(), reassess.hardBlockReasonResId, Toast.LENGTH_SHORT)
                                .show();
                        refreshToolbarState();
                        return;
                    }
                    startSend(ma2, cm, now, editorIsSourceBuffer, false);
                },
                () -> runComposeSendCheck(pendingSendText, editorIsSourceBuffer),
                () -> {
                    String preview =
                            editorIsSourceBuffer
                                    ? (editor != null && editor.getText() != null
                                            ? editor.getText().toString()
                                            : "")
                                    : pendingSendText;
                    if (preview.isEmpty()) {
                        return;
                    }
                    ComposeSendPreviewDialog.show(requireContext(), preview);
                },
                ma.getTargetOs(),
                sendWithUnicodeHostEntry,
                () -> {
                    String preview =
                            editorIsSourceBuffer
                                    ? (editor != null && editor.getText() != null
                                            ? editor.getText().toString()
                                            : "")
                                    : pendingSendText;
                    if (preview.isEmpty()) {
                        return;
                    }
                    ComposeSendPreviewDialog.showUnicodeHostPlan(
                            requireContext(), preview, ma.getTargetOs());
                },
                "macos".equalsIgnoreCase(ma.getTargetOs())
                        ? () -> MacUnicodeHexAuditFlow.start(ma, ma.getConnectionManager())
                        : null);
    }

    /**
     * The warning dialog's Check action. Keeps the existing non-ASCII highlight, and in KM Pro
     * (where the send is layout-aware) also runs the real translator with the current layout and
     * target OS so the user sees which characters would actually be skipped instead of every
     * code point above ASCII.
     */
    private void runComposeSendCheck(
            @NonNull String pendingSendText,
            boolean editorIsSourceBuffer) {
        highlightNonAsciiChars = true;
        if (editor != null) {
            editor.requestFocus();
        }
        if (!isEmbeddedInKmPro() || !isAdded()) {
            refreshEditorNonAsciiHighlights(true);
            return;
        }
        if (editor == null || editor.getText() == null) {
            return;
        }
        String text =
                editorIsSourceBuffer
                        ? editor.getText().toString()
                        : pendingSendText;
        if (text.isEmpty()) {
            refreshEditorNonAsciiHighlights(false);
            return;
        }
        LayoutSettings.Resolved resolved = LayoutSettings.resolve(requireContext());
        // "Send anyway" sends with Unicode host entry off, so the primary list uses the same
        // policy; the second list shows what remains skipped on the host Unicode path.
        KeyPlan plan =
                com.openterface.keymod.keymap.sender.TextSender.plan(
                        text, resolved.table, resolved.targetOs, UnicodePolicy.OFF);
        Set<Integer> targets = SkippedCharsReport.codePoints(plan.skipped());
        applyEditorHighlights(editor.getText(), targets, false);
        if (plan.skipped().isEmpty()) {
            Toast.makeText(
                            requireContext(),
                            R.string.compose_check_all_typeable,
                            Toast.LENGTH_SHORT)
                    .show();
        } else {
            KeyPlan unicodePlan =
                    com.openterface.keymod.keymap.sender.TextSender.plan(
                            text, resolved.table, resolved.targetOs, UnicodePolicy.ON);
            ComposeSkippedCharsDialog.showCheck(
                    requireContext(), plan.skipped(), unicodePlan.skipped());
        }
    }

    private void showUnicodeHostSendConfirmDialog(
            @NonNull MainActivity ma,
            @Nullable ConnectionManager cm,
            @NonNull String text,
            boolean clearEditorAfterSuccess) {
        if (!isAdded()) {
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.compose_unicode_confirm_title)
                .setMessage(R.string.compose_unicode_confirm_message)
                .setIcon(R.drawable.ic_experiment_24px)
                .setNegativeButton(R.string.compose_unicode_confirm_cancel, null)
                .setPositiveButton(
                        R.string.compose_unicode_confirm_continue,
                        (dialog, which) ->
                                startSend(ma, cm, text, clearEditorAfterSuccess, true))
                .show();
    }

    private void startSend(
            @NonNull MainActivity ma,
            @Nullable ConnectionManager cm,
            @NonNull String text,
            boolean clearEditorAfterSuccess,
            boolean allowUnicode) {
        cancelSend.set(false);
        sending = true;

        final String targetOs = ma.getTargetOs();
        final int sentLen = text.length();
        final boolean embeddedInKmPro = isEmbeddedInKmPro();

        // KM Pro embedded uses KmProTextSender (layout-aware), KM Basic standalone uses HidTextKeystrokeSender
        final int totalUnits;
        if (embeddedInKmPro) {
            android.content.Context ctx = requireContext();
            com.openterface.keymod.keymap.sender.TextSender sender = null;
            totalUnits = com.openterface.keymod.keymap.sender.TextSender.countUnits(text,
                    com.openterface.keymod.prefs.LayoutSettings.resolve(ctx).table,
                    com.openterface.keymod.keymap.TargetOs.fromPref(targetOs),
                    allowUnicode ? UnicodePolicy.ON : UnicodePolicy.OFF);
        } else {
            totalUnits = HidTextKeystrokeSender.countSendUnits(text, allowUnicode, targetOs);
        }
        final boolean showSendProgress = totalUnits >= COMPOSE_SEND_PROGRESS_MIN_UNITS;
        sendProgressUiActive = showSendProgress;
        lastComposeSendRemainingForA11y = showSendProgress ? totalUnits : -1;
        sendProgressLastPostMs = 0L;

        if (editor != null) {
            editor.setEnabled(false);
        }
        refreshToolbarState();

        if (showSendProgress) {
            postComposeProgressUi(
                    () -> {
                        if (!isAdded() || getView() == null || !sending || !sendProgressUiActive) {
                            return;
                        }
                        if (sendProgressWrap != null) {
                            sendProgressWrap.setVisibility(View.VISIBLE);
                        }
                        if (sendProgressBar != null) {
                            sendProgressBar.setIndeterminate(false);
                            setSendProgress(0, false);
                        }
                        if (sendProgressLabel != null) {
                            sendProgressLabel.setText(
                                    getString(R.string.compose_send_remaining, totalUnits));
                        }
                        lastComposeSendRemainingForA11y = totalUnits;
                        if (sendBtn != null) {
                            sendBtn.setContentDescription(
                                    getString(R.string.compose_stop_a11y_with_remaining, totalUnits));
                        }
                    });
        }

        new Thread(
                        () -> {
                            boolean cancelled = false;
                            boolean linkStalled = false;
                            List<KeyPlan.Skipped> kmProSkipped = Collections.emptyList();
                            try {
                                if (embeddedInKmPro) {
                                    // KM Pro embedded: use layout-aware KmProTextSender
                                    android.content.Context ctx = requireContext();
                                    final int finalTotal = totalUnits;
                                    com.openterface.keymod.keymap.sender.ReportPlayer.ProgressListener kmProProgress =
                                            showSendProgress
                                                    ? (completed, total) -> {
                                                        if (getActivity() == null || !isAdded()) {
                                                            return;
                                                        }
                                                        postThrottledSendProgress(completed, finalTotal);
                                                    }
                                                    : null;
                                    com.openterface.keymod.keymap.sender.TextSender.Result kmProResult =
                                            KmProTextSender.send(text, cm, ctx,
                                                    allowUnicode ? UnicodePolicy.ON : UnicodePolicy.OFF,
                                                    cancelSend, kmProProgress);
                                    if (kmProResult.outcome
                                            == com.openterface.keymod.keymap.sender.TextSender.Outcome.CANCELLED) {
                                        cancelled = true;
                                    } else if (kmProResult.outcome
                                            == com.openterface.keymod.keymap.sender.TextSender.Outcome.LINK_STALLED) {
                                        linkStalled = true;
                                    } else if (kmProResult.outcome
                                            == com.openterface.keymod.keymap.sender.TextSender.Outcome.COMPLETED) {
                                        kmProSkipped = kmProResult.skipped();
                                    }
                                    if (cancelSend.get()) {
                                        cancelled = true;
                                    }
                                } else {
                                    // KM Basic standalone: use HidTextKeystrokeSender
                                    final HidTextKeystrokeSender.SendProgressListener progressListener =
                                            showSendProgress
                                                    ? (completed, total) -> {
                                                        if (getActivity() == null || !isAdded()) {
                                                            return;
                                                        }
                                                        postThrottledSendProgress(completed, total);
                                                    }
                                                    : null;
                                    HidTextKeystrokeSender.Result result =
                                            HidTextKeystrokeSender.send(
                                                    text, cm, targetOs, allowUnicode, cancelSend, progressListener);
                                    cancelled = (result == HidTextKeystrokeSender.Result.CANCELLED);
                                }
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                cancelled = true;
                            } catch (Exception e) {
                                postSendFinished(
                                        () -> {
                                            sending = false;
                                            if (editor != null) {
                                                editor.setEnabled(true);
                                            }
                                            refreshToolbarState();
                                            Toast.makeText(
                                                            requireContext(),
                                                            e.getMessage(),
                                                            Toast.LENGTH_SHORT)
                                                    .show();
                                        });
                                return;
                            }
                            final boolean finalCancelled = cancelled;
                            final boolean finalLinkStalled = linkStalled;
                            final List<KeyPlan.Skipped> finalKmProSkipped = kmProSkipped;
                            postSendFinished(
                                    () -> {
                                        sending = false;
                                        if (editor != null) {
                                            editor.setEnabled(true);
                                        }
                                        refreshToolbarState();
                                        if (finalCancelled) {
                                            Toast.makeText(
                                                            requireContext(),
                                                            R.string.compose_cancelled,
                                                            Toast.LENGTH_SHORT)
                                                    .show();
                                        } else if (finalLinkStalled) {
                                            Toast.makeText(
                                                            requireContext(),
                                                            R.string.compose_send_link_stalled,
                                                            Toast.LENGTH_LONG)
                                                    .show();
                                        } else {
                                            undoSnapshot = null;
                                            undoClearEligible = false;
                                            highlightNonAsciiChars = false;
                                            refreshEditorNonAsciiHighlights(false);
                                            if (!finalKmProSkipped.isEmpty() && isAdded()) {
                                                // The sender skips characters it cannot type rather
                                                // than guessing a key; say which ones and why so a
                                                // short paste is never silent.
                                                ComposeSkippedCharsDialog.show(
                                                        requireContext(), finalKmProSkipped);
                                            } else {
                                                Toast.makeText(
                                                                requireContext(),
                                                                getString(R.string.compose_sent, sentLen),
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                            }
                                            if (clearEditorAfterSuccess
                                                    && editor != null
                                                    && !isEmbeddedInKmPro()) {
                                                runWithProgrammaticEditorChange(
                                                        () -> editor.setText(""));
                                                setTextMasked(false);
                                            }
                                            refreshToolbarState();
                                        }
                                    });
                        },
                        "basic-compose-send")
                .start();
    }

    private void postThrottledSendProgress(int completed, int total) {
        if (total <= 0) {
            return;
        }
        final int totalClamped = total;
        final int done = Math.min(Math.max(0, completed), totalClamped);
        final int remaining = totalClamped - done;
        final boolean atEnd = done >= totalClamped;
        final boolean inTail = remaining <= COMPOSE_SEND_PROGRESS_TAIL_UNTHROTTLE;
        long now = SystemClock.uptimeMillis();
        synchronized (sendProgressPostLock) {
            if (!atEnd
                    && !inTail
                    && (now - sendProgressLastPostMs) < COMPOSE_SEND_PROGRESS_UI_MIN_INTERVAL_MS) {
                return;
            }
            sendProgressLastPostMs = now;
        }
        final int remainingLabel = Math.max(0, remaining);
        postComposeProgressUi(
                () -> {
                    if (!isAdded() || getView() == null || !sending || !sendProgressUiActive) {
                        return;
                    }
                    if (sendProgressWrap != null) {
                        sendProgressWrap.setVisibility(View.VISIBLE);
                    }
                    if (sendProgressBar != null) {
                        sendProgressBar.setIndeterminate(false);
                        int p;
                        if (atEnd) {
                            p = 1000;
                        } else {
                            // Round for smoother motion; stay below max until the true completion frame.
                            p = Math.min(999, Math.round(1000f * done / (float) totalClamped));
                        }
                        // Same animation mode throughout so the last segment does not snap after motion.
                        setSendProgress(p, true);
                    }
                    if (sendProgressLabel != null) {
                        sendProgressLabel.setText(
                                getString(R.string.compose_send_remaining, remainingLabel));
                    }
                    lastComposeSendRemainingForA11y = remainingLabel;
                    if (sendBtn != null) {
                        sendBtn.setContentDescription(
                                getString(
                                        R.string.compose_stop_a11y_with_remaining, remainingLabel));
                    }
                });
    }

    private void setSendProgress(int progress, boolean animate) {
        // setProgress(int, boolean) requires API 26+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            sendProgressBar.setProgress(progress, animate);
        } else {
            sendProgressBar.setProgress(progress);
        }
    }

    private void hideSendProgressUi() {
        sendProgressUiActive = false;
        lastComposeSendRemainingForA11y = -1;
        if (sendProgressWrap != null) {
            sendProgressWrap.setVisibility(View.GONE);
        }
        if (sendProgressBar != null) {
            sendProgressBar.setIndeterminate(false);
            setSendProgress(0, false);
        }
        if (sendProgressLabel != null) {
            sendProgressLabel.setText("");
        }
    }

    private void refreshEditorNonAsciiHighlights(boolean showNoneFoundToast) {
        if (editor == null || editor.getText() == null) {
            return;
        }
        Editable editable = editor.getText();
        if (!highlightNonAsciiChars) {
            NonAsciiTextHighlighter.clear(editable);
            return;
        }
        // KM Pro can type many non-ASCII characters through its layout table / dead keys, so the
        // highlight must cover only what the translator would actually skip. Basic keeps the
        // legacy all-non-ASCII highlight because its sender has no layout table.
        Set<Integer> layoutSkipped =
                isEmbeddedInKmPro() ? layoutSkippedCodePoints(editable.toString()) : null;
        applyEditorHighlights(editable, layoutSkipped, showNoneFoundToast);
    }

    @NonNull
    private Set<Integer> layoutSkippedCodePoints(@NonNull String text) {
        if (!isAdded()) {
            return Collections.emptySet();
        }
        LayoutSettings.Resolved resolved = LayoutSettings.resolve(requireContext());
        // Same policy as the "Send anyway" path the warning dialog guards.
        KeyPlan plan =
                com.openterface.keymod.keymap.sender.TextSender.plan(
                        text, resolved.table, resolved.targetOs, UnicodePolicy.OFF);
        return SkippedCharsReport.codePoints(plan.skipped());
    }

    private void applyEditorHighlights(
            @NonNull Editable editable,
            @Nullable Set<Integer> codePoints,
            boolean showNoneFoundToast) {
        int color =
                MaterialColors.getColor(
                        editor,
                        com.google.android.material.R.attr.colorTertiaryContainer,
                        ThemeManager.getColorPrimaryContainer(editor.getContext()));
        int highlighted = NonAsciiTextHighlighter.apply(editable, color, codePoints);
        if (highlighted == 0) {
            highlightNonAsciiChars = false;
            NonAsciiTextHighlighter.clear(editable);
            if (showNoneFoundToast) {
                Toast.makeText(
                                requireContext(),
                                R.string.compose_send_warning_no_non_ascii_found,
                                Toast.LENGTH_SHORT)
                        .show();
            }
        }
    }

    private void postSendFinished(Runnable r) {
        if (getActivity() != null) {
            getActivity().runOnUiThread(r);
        }
    }

    private void refreshComposeBrandLogoVisibility() {
        if (composeBrandLogo == null || editor == null) {
            return;
        }
        if (isEmbeddedInKmPro()) {
            composeBrandLogo.setVisibility(View.GONE);
            return;
        }
        Editable text = editor.getText();
        WindowInsetsCompat windowInsets = ViewCompat.getRootWindowInsets(editor);
        boolean imeVisible =
                windowInsets != null && windowInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom > 0;
        boolean emptyBuffer = text == null || text.length() == 0;
        // KM Pro embeds this fragment with the soft keyboard shown; do not tie visibility to IME or the
        // wordmark never appears (standalone Basic Compose still hides while IME is up).
        boolean imeAllowsLogo = isEmbeddedInKmPro() || !imeVisible;
        boolean showLogo = !sending && imeAllowsLogo && emptyBuffer;
        composeBrandLogo.setVisibility(showLogo ? View.VISIBLE : View.GONE);
    }

    private void refreshToolbarState() {
        if (sendBtn == null || clearBtn == null || saveLibraryBtn == null) {
            return;
        }
        if (!sending) {
            hideSendProgressUi();
        }
        MainActivity ma = mainActivity();
        ConnectionManager cm = ma != null ? ma.getConnectionManager() : null;
        String t = editor != null && editor.getText() != null ? editor.getText().toString() : "";
        ImeComposeSendGate.SendAssessment assessment = ImeComposeSendGate.assess(cm, t);
        boolean canSend = assessment.canSend();
        boolean showWarning = canSend && assessment.warningInfo != null;
        boolean showNonAsciiWarningInKmPro =
                showWarning
                        && isEmbeddedInKmPro()
                        && assessment.warningInfo != null
                        && assessment.warningInfo.hasNonAscii;
        boolean darkMode =
                (sendBtn.getResources().getConfiguration().uiMode
                                & Configuration.UI_MODE_NIGHT_MASK)
                        == Configuration.UI_MODE_NIGHT_YES;

        int primary =
                MaterialColors.getColor(
                        sendBtn,
                        com.google.android.material.R.attr.colorPrimary,
                        ThemeManager.getColorPrimary(sendBtn.getContext()));
        int outline =
                MaterialColors.getColor(
                        sendBtn,
                        com.google.android.material.R.attr.colorOutline,
                        ContextCompat.getColor(sendBtn.getContext(), R.color.divider));
        int onSurface =
                MaterialColors.getColor(
                        sendBtn,
                        com.google.android.material.R.attr.colorOnSurface,
                        ContextCompat.getColor(sendBtn.getContext(), R.color.text_primary));
        int warning =
                MaterialColors.getColor(
                        sendBtn,
                        com.google.android.material.R.attr.colorTertiary,
                        ThemeManager.getColorPrimary(sendBtn.getContext()));
        ColorStateList primaryStroke = ColorStateList.valueOf(primary);
        ColorStateList outlineStroke = ColorStateList.valueOf(outline);
        ColorStateList warningStroke = ColorStateList.valueOf(warning);
        ColorStateList primaryIcon = ColorStateList.valueOf(primary);
        ColorStateList warningIcon = ColorStateList.valueOf(warning);
        ColorStateList mutedIcon = ColorStateList.valueOf(onSurface);
        int white = ContextCompat.getColor(sendBtn.getContext(), android.R.color.white);
        ColorStateList whiteStroke = ColorStateList.valueOf(white);
        ColorStateList whiteIcon = ColorStateList.valueOf(white);

        if (editor != null) {
            // Frame border uses state_activated in basic_compose_editor_background: show shape theme
            // (colorPrimary stroke) whenever the buffer has content, independent of send gating.
            editor.setActivated(!t.isEmpty());
        }

        if (savedTextsBtn != null) {
            savedTextsBtn.setEnabled(!sending);
            savedTextsBtn.setAlpha(sending ? 0.45f : 1f);
        }
        saveLibraryBtn.setEnabled(!sending);
        saveLibraryBtn.setAlpha(sending ? 0.45f : 1f);

        if (sending) {
            sendBtn.setText("");
            sendBtn.setIconResource(R.drawable.ic_compose_stop_24);
            if (sendProgressUiActive && lastComposeSendRemainingForA11y >= 0) {
                sendBtn.setContentDescription(
                        getString(
                                R.string.compose_stop_a11y_with_remaining,
                                lastComposeSendRemainingForA11y));
            } else {
                sendBtn.setContentDescription(getString(R.string.compose_stop));
            }
            sendBtn.setEnabled(true);
            sendBtn.setAlpha(1f);
            sendBtn.setStrokeColor(primaryStroke);
            sendBtn.setIconTint(primaryIcon);
            clearBtn.setEnabled(false);
            clearBtn.setAlpha(0.45f);
        } else {
            sendBtn.setText("");
            sendBtn.setIconResource(R.drawable.ic_compose_send_24);
            sendBtn.setContentDescription(getString(R.string.compose_send));
            sendBtn.setEnabled(true);
            sendBtn.setAlpha(canSend ? 1f : 0.45f);
            boolean showUndoClear =
                    undoClearEligible
                            && undoSnapshot != null
                            && !undoSnapshot.isEmpty()
                            && t.isEmpty();
            boolean canClearOrUndo = showUndoClear || !t.isEmpty();
            if (showUndoClear) {
                clearBtn.setIconResource(R.drawable.ic_compose_undo_24);
                clearBtn.setContentDescription(getString(R.string.compose_redo_clear));
            } else {
                clearBtn.setIconResource(R.drawable.ic_compose_clear_24);
                clearBtn.setContentDescription(getString(R.string.compose_clear));
            }
            clearBtn.setEnabled(canClearOrUndo);
            clearBtn.setAlpha(canClearOrUndo ? 1f : 0.45f);

            if (!canSend) {
                sendBtn.setStrokeColor(outlineStroke);
                sendBtn.setIconTint(mutedIcon);
            } else if (showNonAsciiWarningInKmPro) {
                // Keep this clearly actionable in KM Pro Compose when non-ASCII warning is present.
                if (darkMode) {
                    sendBtn.setStrokeColor(whiteStroke);
                    sendBtn.setIconTint(whiteIcon);
                } else {
                    // In light mode, match neighboring action buttons (neutral dark icon + outline).
                    sendBtn.setStrokeColor(outlineStroke);
                    sendBtn.setIconTint(mutedIcon);
                }
            } else if (showWarning) {
                sendBtn.setStrokeColor(warningStroke);
                sendBtn.setIconTint(warningIcon);
            } else {
                sendBtn.setStrokeColor(primaryStroke);
                sendBtn.setIconTint(primaryIcon);
            }
        }
        refreshMaskButtonState();
        refreshComposeBrandLogoVisibility();
    }

    @Nullable
    private MainActivity mainActivity() {
        if (requireActivity() instanceof MainActivity) {
            return (MainActivity) requireActivity();
        }
        return null;
    }

    public void onHostPortChanged(@Nullable UsbSerialPort newPort) {
        port = newPort;
        if (kmProShortcutStrip != null) {
            kmProShortcutStrip.setPort(newPort);
        }
    }

    /**
     * KM Pro embedded Compose: apply the same USB port and swipe-up hold-lock controller as the
     * main {@link CustomKeyboardView} slot.
     */
    public void syncKmProEmbeddedShortcutStripFromCompositeHost(
            @Nullable UsbSerialPort hostPort, @Nullable KmBasicHoldLockController holdLockController) {
        if (!isEmbeddedInKmPro() || kmProShortcutStrip == null) {
            return;
        }
        kmProShortcutStrip.setPort(hostPort);
        kmProShortcutStrip.setHoldLockController(holdLockController);
    }

    @Nullable
    public CustomKeyboardView getKmProEmbeddedShortcutStripOrNull() {
        return kmProShortcutStrip;
    }

    private void setupKmProEmbeddedShortcutStripIfNeeded(@NonNull View root) {
        kmProShortcutStripWrap = root.findViewById(R.id.basic_compose_km_pro_shortcut_strip_wrap);
        kmProShortcutStrip = root.findViewById(R.id.basic_compose_km_pro_shortcut_strip);
        if (!isEmbeddedInKmPro()
                || kmProShortcutStripWrap == null
                || kmProShortcutStrip == null) {
            return;
        }
        kmProShortcutStripWrap.setVisibility(View.VISIBLE);
        kmProShortcutStrip.setShortcutsStripOnly(true);
        kmProShortcutStrip.setShowExtraPortraitKeys(false);
        kmProShortcutStrip.setPort(port);
        kmProShortcutStrip.reloadForCurrentOrientation();
        if (requireActivity() instanceof MainActivity) {
            MainActivity ma = (MainActivity) requireActivity();
            kmProStripOsListener =
                    os -> {
                        if (kmProShortcutStrip != null) {
                            kmProShortcutStrip.reloadForTargetOs();
                        }
                    };
            ma.addOsChangeListener(kmProStripOsListener);
            kmProShortcutStrip.setOnTopModeShortcutListener(ma::switchToLaunchMode);
        }
        Fragment host = getParentFragment();
        if (host instanceof CompositeFragment) {
            ((CompositeFragment) host).syncKmProComposeShortcutStripFromKeyboardHost();
        }
    }

    private void tearDownKmProEmbeddedShortcutStripIfNeeded() {
        MainActivity ma = mainActivity();
        if (kmProStripOsListener != null && ma != null) {
            ma.removeOsChangeListener(kmProStripOsListener);
        }
        kmProStripOsListener = null;
        if (kmProShortcutStrip != null) {
            kmProShortcutStrip.setOnTopModeShortcutListener(null);
            kmProShortcutStrip.setHoldLockController(null);
        }
        kmProShortcutStrip = null;
        kmProShortcutStripWrap = null;
    }

    // --- ImeSavedTextFragment.Host ---

    @NonNull
    @Override
    public String readCurrentEditorText() {
        if (editor == null || editor.getText() == null) {
            return "";
        }
        return editor.getText().toString();
    }

    @Override
    public void onLoadIntoEditor(@NonNull String content) {
        if (editor == null || sending) {
            return;
        }
        undoSnapshot = null;
        undoClearEligible = false;
        undoMaskedSnapshot = false;
        runWithProgrammaticEditorChange(
                () -> {
                    editor.setText(content);
                    editor.setSelection(content.length());
                });
        // Saved texts and shared (ACTION_SEND) text are not clipboard pastes: show them as-is.
        setTextMasked(false);
        refreshToolbarState();
    }

    /**
     * Load text into the editor from external sources (e.g., shared text from other apps).
     * This is a public wrapper for onLoadIntoEditor.
     */
    public void loadTextIntoEditor(@NonNull String content) {
        onLoadIntoEditor(content);
    }

    @Override
    public void onSendSavedText(@NonNull String content) {
        MainActivity ma = mainActivity();
        if (ma == null || sending) {
            return;
        }
        ConnectionManager cm = ma.getConnectionManager();
        sendBufferAfterGate(ma, cm, content, false);
    }
}
