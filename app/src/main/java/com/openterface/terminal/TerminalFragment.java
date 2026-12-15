package com.openterface.terminal;

import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SearchView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import java.text.SimpleDateFormat;
import java.util.Locale;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import com.openterface.keymod.BluetoothService;
import com.openterface.keymod.ConnectionManager;
import com.openterface.keymod.CustomKeyboardView;
import com.openterface.keymod.MainActivity;
import com.openterface.keymod.R;

/**
 * Main fragment hosting the terminal UI.
 * Integrates SSH client, transport layer, and connection dialog.
 */
public class TerminalFragment extends Fragment {

    private static final String TAG = "TerminalFragment";

    /** Active SocketFactory for tunnelling SSH traffic (BLE-Eth or null for direct/USB ECM). */
    private static com.jcraft.jsch.SocketFactory activeSocketFactory;

    /** Active SshClient — allows executing commands through the existing SSH session. */
    private static SshClient activeSshClient;

    /** Last used transport mode: true = USB ECM, false = BLE-Eth. */
    private static boolean lastConnectionWasUsb = true;

    /** Returns whether the last SSH connection used USB ECM transport. */
    public static boolean wasLastConnectionUsb() {
        return lastConnectionWasUsb;
    }

    /** Returns the active SocketFactory for use by external components (e.g. SshKeyPusher). */
    @Nullable
    public static com.jcraft.jsch.SocketFactory getActiveSocketFactory() {
        return activeSocketFactory;
    }

    /** Returns the active SshClient, or null if no SSH session is connected. */
    @Nullable
    public static SshClient getActiveSshClient() {
        return activeSshClient;
    }

    public static TerminalFragment newInstance() {
        return new TerminalFragment();
    }

    @Nullable private View rootView;
    private FrameLayout contentContainer;
    private TerminalView terminalView;
    private TerminalSession terminalSession;

    // Custom keyboard (TerminalKeyboardTransport)
    private LinearLayout terminalKeyboardSlot;
    @Nullable private CustomKeyboardView terminalKeyboardView;
    @Nullable private TerminalKeyboardTransport terminalKeyboardTransport;
    private boolean customKeyboardVisible = false;

    // Submode management (Keyboard/Compose)
    private enum TerminalSubmode { KEYBOARD, COMPOSE }
    private TerminalSubmode currentSubmode = TerminalSubmode.KEYBOARD;
    @Nullable private ImageButton terminalTabKeyboard;
    @Nullable private ImageButton terminalTabCompose;
    @Nullable private LinearLayout terminalComposeContainer;
    @Nullable private EditText terminalComposeEditor;
    @Nullable private MaterialButton terminalComposeClearBtn;
    @Nullable private MaterialButton terminalComposeLibraryBtn;
    @Nullable private MaterialButton terminalComposeSaveBtn;
    @Nullable private MaterialButton terminalComposeSendBtn;
    @Nullable private FrameLayout terminalComposeShortcutStripWrap;
    @Nullable private CustomKeyboardView terminalComposeShortcutStrip;

    // Terminal IME surface: hidden EditText that pops the system IME above the custom keyboard.
    // Text diffs are forwarded to TerminalSession (same pattern as KM Pro's imeHost).
    @Nullable private EditText terminalImeHost;
    private boolean imeSurfaceVisible = false;
    @Nullable private TextWatcher terminalImeTextWatcher;
    private String terminalImeLastProcessed = "";

    // Landscape split keyboard views (only non-null in landscape)
    @Nullable private CustomKeyboardView terminalKeyboardViewLeft;
    @Nullable private CustomKeyboardView terminalKeyboardViewRight;
    @Nullable private TerminalKeyboardTransport terminalKeyboardTransportLeft;
    @Nullable private TerminalKeyboardTransport terminalKeyboardTransportRight;
    @Nullable private FrameLayout terminalSplitTopLeft;
    @Nullable private FrameLayout terminalSplitTopRight;

    // Landscape keyboard state management
    private enum LandscapeKeyboardState { HIDDEN, SPLIT, FULLSCREEN }
    private LandscapeKeyboardState landscapeKeyboardState = LandscapeKeyboardState.HIDDEN;
    @Nullable private CustomKeyboardView terminalFullscreenKeyboardView;
    @Nullable private TerminalKeyboardTransport terminalFullscreenTransport;

    private Button connectBtn;
    private MaterialButton transportBtn;
    private TextView statusText;
    private TextView hostLabel;
    private LinearLayout connectionOverlay;

    private MainActivity mainActivity;
    private TerminalPrefs prefs;
    private CredentialManager credentialManager;

    // SSH connection state
    private SshClient sshClient;
    private UsbEcmTransport usbEcmTransport;
    private BleEthTransport bleEthTransport;
    private BleEthSocketFactory bleEthSocketFactory;
    private BluetoothService.BleEthDataCallback bleEthCallback;
    private boolean isSshConnected = false;
    /**
     * Thread currently running the SSH connection handshake.
     * When a new connection is started while this thread is still handshaking,
     * it is interrupted so the old JSch session doesn't corrupt the new connection
     * (fixes Cipher.isCBC() NPE caused by disconnect() during mid-handshake).
     */
    @Nullable private Thread connectionThread;
    private volatile boolean viewDestroyed = false;

    @Nullable
    private String activeSessionHost;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (context instanceof MainActivity) {
            mainActivity = (MainActivity) context;
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        prefs = new TerminalPrefs(requireContext());
        credentialManager = new CredentialManager(requireContext());
        credentialManager.migrateFromTerminalPrefs(requireContext());
        credentialManager.ensureDefaultKeyCmdProfile();

        // Use a FrameLayout container so we can swap layouts on orientation change
        contentContainer = new FrameLayout(requireContext());
        contentContainer.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        inflateTerminalLayout(inflater, contentContainer);
        initTerminal();
        setupListeners();
        updateConnectionState();

        // Restore keyboard visibility state and submode after process death
        if (savedInstanceState != null) {
            boolean wasKeyboardVisible = savedInstanceState.getBoolean("custom_keyboard_visible", false);
            if (wasKeyboardVisible) {
                // Delay to ensure View is fully initialized.
                // Note: Do NOT set customKeyboardVisible here — showCustomKeyboard()
                // checks it as an early-return guard and will skip showing the keyboard.
                rootView.post(this::showCustomKeyboard);
            }

            // Restore submode
            String submodeName = savedInstanceState.getString("terminal_submode");
            if (submodeName != null) {
                try {
                    TerminalSubmode savedSubmode = TerminalSubmode.valueOf(submodeName);
                    if (savedSubmode != currentSubmode) {
                        rootView.post(() -> switchSubmode(savedSubmode));
                    }
                } catch (IllegalArgumentException ignored) {}
            }

            // Restore compose editor content
            String composeText = savedInstanceState.getString("terminal_compose_text");
            if (composeText != null && terminalComposeEditor != null) {
                terminalComposeEditor.setText(composeText);
            }
        }

        return contentContainer;
    }

    /**
     * Inflate the appropriate terminal layout (portrait or landscape) into the container.
     * Android resource qualifiers handle portrait vs landscape selection automatically.
     */
    private void inflateTerminalLayout(@NonNull LayoutInflater inflater,
                                       @NonNull ViewGroup container) {
        View view = inflater.inflate(R.layout.fragment_terminal, container, false);
        container.addView(view);
        initViews(view);

        // In landscape, the split keyboards are always visible in the layout —
        // attach their transports immediately so they are ready for input.
        boolean isLandscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        if (isLandscape) {
            // Always create the top shortcut panels (they don't need a terminal session).
            setupLandscapeTopPanels();
            // Attach transports only when the terminal session is already available.
            if (terminalSession != null) {
                attachLandscapeSplitKeyboardTransport();
            }
        }
    }

    /**
     * Re-inflate the terminal layout after orientation change.
     * Preserves SSH connection and terminal session, only rebuilds views.
     */
    private void reInflateLayout() {
        if (contentContainer == null) return;
        viewDestroyed = false; // reset for new view hierarchy

        // Clean up old view references but preserve SSH/session state
        teardownTerminalKeyboard();
        contentContainer.removeAllViews();

        inflateTerminalLayout(LayoutInflater.from(requireContext()), contentContainer);

        // Rebind the preserved terminal session to the new TerminalView
        // (initTerminal() only creates a new session if null, here we just rebind)
        if (terminalView != null && terminalSession != null) {
            terminalView.setTerminalSession(terminalSession);
            terminalView.setFontSize(prefs.getFontSize());
        }

        setupListeners();
        updateConnectionState();

        // Restore keyboard visibility
        if (customKeyboardVisible) {
            rootView.post(this::showCustomKeyboard);
        }
    }

    private void initViews(View view) {
        rootView = view;
        terminalView = view.findViewById(R.id.terminal_view);
        connectBtn = view.findViewById(R.id.terminal_connect_btn);
        transportBtn = view.findViewById(R.id.terminal_transport_btn);
        statusText = view.findViewById(R.id.terminal_status);
        hostLabel = view.findViewById(R.id.terminal_host_label);
        connectionOverlay = view.findViewById(R.id.terminal_connection_overlay);

        // Initialize submode UI
        terminalTabKeyboard = view.findViewById(R.id.terminal_tab_keyboard);
        terminalTabCompose = view.findViewById(R.id.terminal_tab_compose);
        terminalComposeContainer = view.findViewById(R.id.terminal_compose_container);
        terminalComposeEditor = view.findViewById(R.id.terminal_compose_editor);
        terminalComposeClearBtn = view.findViewById(R.id.terminal_compose_clear);
        terminalComposeLibraryBtn = view.findViewById(R.id.terminal_compose_library);
        terminalComposeSaveBtn = view.findViewById(R.id.terminal_compose_save);
        terminalComposeSendBtn = view.findViewById(R.id.terminal_compose_send);
        terminalComposeShortcutStripWrap = view.findViewById(R.id.terminal_compose_shortcut_strip_wrap);
        terminalComposeShortcutStrip = view.findViewById(R.id.terminal_compose_shortcut_strip);

        // Set initial submode state (keyboard selected)
        if (terminalTabKeyboard != null) {
            terminalTabKeyboard.setSelected(true);
        }
        if (terminalTabCompose != null) {
            terminalTabCompose.setSelected(false);
        }

        // Set up submode tab click listeners
        if (terminalTabKeyboard != null) {
            terminalTabKeyboard.setOnClickListener(v -> switchSubmode(TerminalSubmode.KEYBOARD));
        }
        if (terminalTabCompose != null) {
            terminalTabCompose.setOnClickListener(v -> switchSubmode(TerminalSubmode.COMPOSE));
        }

        // Set up compose button listeners
        if (terminalComposeSendBtn != null) {
            terminalComposeSendBtn.setOnClickListener(v -> sendComposeToTerminal());
        }
        if (terminalComposeClearBtn != null) {
            terminalComposeClearBtn.setOnClickListener(v -> clearComposeEditor());
        }
        if (terminalComposeLibraryBtn != null) {
            terminalComposeLibraryBtn.setOnClickListener(v -> showComposeLibraryComingSoon());
        }
        if (terminalComposeSaveBtn != null) {
            terminalComposeSaveBtn.setOnClickListener(v -> showComposeLibraryComingSoon());
        }

        boolean isLandscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;

        if (isLandscape) {
            // Ensure keyboard toggle labels read terminal's state, not KM Pro's leftover preference.
            // Terminal always starts with IME surface hidden (built-in keyboard).
            try {
                com.openterface.keymod.prefs.KmProSubmodePrefs.setPortraitInputSurface(
                        requireContext(), false);
            } catch (Exception ignored) {}
            // Landscape split layout: left keyboard | center terminal | right keyboard
            terminalKeyboardViewLeft = view.findViewById(R.id.terminal_keyboard_view_left);
            terminalKeyboardViewRight = view.findViewById(R.id.terminal_keyboard_view_right);
            terminalSplitTopLeft = view.findViewById(R.id.terminal_split_top_left);
            terminalSplitTopRight = view.findViewById(R.id.terminal_split_top_right);
            terminalKeyboardSlot = null;
            terminalImeHost = null;
            // Landscape keyboard starts hidden
            landscapeKeyboardState = LandscapeKeyboardState.HIDDEN;
        } else {
            // Portrait layout: terminal on top, keyboard slot below with IME host
            terminalKeyboardSlot = view.findViewById(R.id.terminal_keyboard_slot);
            terminalImeHost = view.findViewById(R.id.terminal_ime_host);
            terminalKeyboardViewLeft = null;
            terminalKeyboardViewRight = null;
            terminalSplitTopLeft = null;
            terminalSplitTopRight = null;
        }
    }

    private void initTerminal() {
        if (terminalSession == null) {
            terminalSession = new TerminalSession(
                    prefs.getTerminalRows(),
                    prefs.getTerminalCols(),
                    prefs.getScrollbackSize()
            );
        }
        terminalView.setTerminalSession(terminalSession);
        terminalView.setFontSize(prefs.getFontSize());
    }

    /**
     * Dynamically create CustomKeyboardView and inject TerminalKeyboardTransport.
     * Portrait: single keyboard in terminalKeyboardSlot.
     * Landscape: two split keyboards (terminalKeyboardViewLeft, terminalKeyboardViewRight)
     * already inflated from XML — only create transports here.
     * Key presses are sent to terminalSession (which exists even when SSH is not connected).
     */
    private void attachKeyboardTransport() {
        if (terminalSession == null) return;

        boolean isLandscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;

        if (isLandscape) {
            attachLandscapeSplitKeyboardTransport();
        } else {
            attachPortraitKeyboardTransport();
        }
    }

    /** Portrait: inflate CustomKeyboardView into keyboard slot, set up single transport. */
    private void attachPortraitKeyboardTransport() {
        if (terminalKeyboardSlot == null || terminalSession == null) return;

        if (terminalKeyboardView == null) {
            // Inflate from XML to get keyBackground, theme, padding attributes
            View inflated = LayoutInflater.from(requireContext())
                    .inflate(R.layout.fragment_keyboard, terminalKeyboardSlot, false);
            terminalKeyboardView = inflated.findViewById(R.id.keyboard_view);
            terminalKeyboardSlot.addView(inflated, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0, 1f));

            OutputStream sessionOutput = createTerminalSessionOutput();
            terminalKeyboardTransport = new TerminalKeyboardTransport(sessionOutput);
            terminalKeyboardView.setTransport(terminalKeyboardTransport);

            // IME toggle: toggle between custom keyboard letter body and system IME.
            // Unlike KM Pro (which uses a shared preference), the terminal tracks its
            // own IME state locally so it does not follow KM Pro's last-used mode.
            terminalKeyboardView.setOnKmProSecondaryLayoutToggleListener(source -> {
                if (imeSurfaceVisible) {
                    hideTerminalImeSurface();
                } else {
                    showTerminalImeSurface();
                }
                refreshTerminalToggleKeyLabel();
            });
            // Ensure the toggle key label reflects the terminal's own state,
            // not whatever KM Pro last wrote to KmProSubmodePrefs.
            refreshTerminalToggleKeyLabel();
        }
    }

    /** Landscape: set up transports on the two split keyboard views. */
    private void attachLandscapeSplitKeyboardTransport() {
        if (terminalSession == null) return;

        if (terminalKeyboardViewLeft == null || terminalKeyboardViewRight == null) return;

        // Set split parts when keyboard is actually shown
        terminalKeyboardViewLeft.setSplitPart(CustomKeyboardView.SPLIT_LEFT);
        terminalKeyboardViewRight.setSplitPart(CustomKeyboardView.SPLIT_RIGHT);
        terminalKeyboardViewLeft.setSplitPartner(terminalKeyboardViewRight);
        terminalKeyboardViewRight.setSplitPartner(terminalKeyboardViewLeft);

        if (terminalKeyboardTransportLeft == null) {
            OutputStream leftOutput = createTerminalSessionOutput();
            terminalKeyboardTransportLeft = new TerminalKeyboardTransport(leftOutput);
            terminalKeyboardViewLeft.setTransport(terminalKeyboardTransportLeft);

            // Toggle listener: switch between split and fullscreen
            terminalKeyboardViewLeft.setOnKmProSecondaryLayoutToggleListener(source -> {
                toggleLandscapeKeyboardMode();
            });
        }

        if (terminalKeyboardTransportRight == null) {
            OutputStream rightOutput = createTerminalSessionOutput();
            terminalKeyboardTransportRight = new TerminalKeyboardTransport(rightOutput);
            terminalKeyboardViewRight.setTransport(terminalKeyboardTransportRight);

            terminalKeyboardViewRight.setOnKmProSecondaryLayoutToggleListener(source -> {
                toggleLandscapeKeyboardMode();
            });
        }

        setupLandscapeTopPanels();
    }

    /**
     * Build and attach the 3-row scrollable top shortcut panel in landscape split mode.
     * Uses post() to wait for layout pass so dimensions are valid.
     * Does NOT set splitPart here — that happens when the keyboard is actually shown.
     */
    private void setupLandscapeTopPanels() {
        if (terminalKeyboardViewLeft == null || terminalKeyboardViewRight == null
                || terminalSplitTopLeft == null || terminalSplitTopRight == null) {
            return;
        }
        terminalKeyboardViewLeft.post(() -> {
            if (terminalKeyboardViewLeft == null
                    || terminalSplitTopLeft == null || terminalSplitTopRight == null) {
                return;
            }
            terminalKeyboardViewLeft.createSplitLandscapeTopPanel(
                    terminalSplitTopLeft, null, terminalSplitTopRight);
        });
    }

    // ── Landscape keyboard state management ──────────────────────────────────

    /** Show the split keyboard: left keyboard | terminal | right keyboard. */
    private void showLandscapeSplitKeyboard() {
        // Remove any fullscreen overlay first
        removeFullscreenKeyboardOverlay();

        // Attach transports and set split parts if not done yet
        attachLandscapeSplitKeyboardTransport();

        // Show left/right columns
        View leftCol = terminalKeyboardViewLeft != null
                ? (View) terminalKeyboardViewLeft.getParent() : null;
        View rightCol = terminalKeyboardViewRight != null
                ? (View) terminalKeyboardViewRight.getParent() : null;
        setColumnWeight(leftCol, 1f, View.VISIBLE);
        setColumnWeight(rightCol, 1f, View.VISIBLE);

        // Terminal gets weight=2 (center column, proportional)
        View displayArea = rootView != null ? rootView.findViewById(R.id.terminal_display_area) : null;
        setWeight(displayArea, 2f);

        landscapeKeyboardState = LandscapeKeyboardState.SPLIT;
        refreshLandscapeToggleKeyLabel(true);
        Log.v(TAG, "Landscape split keyboard shown");
    }

    /**
     * Show the fullscreen keyboard: a single keyboard overlays the entire terminal area.
     * Keyboard is added as a child of terminal_display_area (FrameLayout).
     */
    private void showLandscapeFullscreenKeyboard() {
        View displayArea = rootView != null ? rootView.findViewById(R.id.terminal_display_area) : null;
        if (!(displayArea instanceof FrameLayout)) return;
        FrameLayout displayFrame = (FrameLayout) displayArea;

        // Hide split columns
        View leftCol = terminalKeyboardViewLeft != null
                ? (View) terminalKeyboardViewLeft.getParent() : null;
        View rightCol = terminalKeyboardViewRight != null
                ? (View) terminalKeyboardViewRight.getParent() : null;
        setColumnWeight(leftCol, 0f, View.GONE);
        setColumnWeight(rightCol, 0f, View.GONE);

        // Terminal fills full width
        setWeight(displayArea, 1f);

        // Create fullscreen keyboard overlay if not yet created
        if (terminalFullscreenKeyboardView == null && terminalSession != null) {
            View inflated = LayoutInflater.from(requireContext())
                    .inflate(R.layout.fragment_keyboard, displayFrame, false);
            terminalFullscreenKeyboardView = inflated.findViewById(R.id.keyboard_view);
            displayFrame.addView(inflated, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));

            OutputStream output = createTerminalSessionOutput();
            terminalFullscreenTransport = new TerminalKeyboardTransport(output);
            terminalFullscreenKeyboardView.setTransport(terminalFullscreenTransport);

            terminalFullscreenKeyboardView.setOnKmProSecondaryLayoutToggleListener(source -> {
                toggleLandscapeKeyboardMode();
            });

            if (isAdded()) {
                String label = getString(R.string.km_pro_secondary_toggle_full_short);
                terminalFullscreenKeyboardView.setSecondaryToggleLabelOverride(label);
                terminalFullscreenKeyboardView.reloadForCurrentOrientation();
            }
        } else if (terminalFullscreenKeyboardView != null) {
            View parent = (View) terminalFullscreenKeyboardView.getParent();
            if (parent != null) parent.setVisibility(View.VISIBLE);
        }

        landscapeKeyboardState = LandscapeKeyboardState.FULLSCREEN;
        refreshLandscapeToggleKeyLabel(false);
        Log.v(TAG, "Landscape fullscreen keyboard shown");
    }

    /** Remove the fullscreen keyboard overlay from display area. */
    private void removeFullscreenKeyboardOverlay() {
        if (terminalFullscreenKeyboardView != null) {
            View parent = (View) terminalFullscreenKeyboardView.getParent();
            if (parent != null) {
                parent.setVisibility(View.GONE);
            }
        }
    }

    /** Hide all landscape keyboards. Terminal takes full area. */
    private void hideLandscapeKeyboard() {
        View leftCol = terminalKeyboardViewLeft != null
                ? (View) terminalKeyboardViewLeft.getParent() : null;
        View rightCol = terminalKeyboardViewRight != null
                ? (View) terminalKeyboardViewRight.getParent() : null;
        setColumnWeight(leftCol, 0f, View.GONE);
        setColumnWeight(rightCol, 0f, View.GONE);

        removeFullscreenKeyboardOverlay();

        View displayArea = rootView != null ? rootView.findViewById(R.id.terminal_display_area) : null;
        setWeight(displayArea, 1f);

        landscapeKeyboardState = LandscapeKeyboardState.HIDDEN;
        Log.v(TAG, "Landscape keyboard hidden");
    }

    /** Toggle between split and fullscreen keyboard modes in landscape. */
    private void toggleLandscapeKeyboardMode() {
        if (landscapeKeyboardState == LandscapeKeyboardState.SPLIT) {
            showLandscapeFullscreenKeyboard();
        } else if (landscapeKeyboardState == LandscapeKeyboardState.FULLSCREEN) {
            showLandscapeSplitKeyboard();
        } else {
            showLandscapeSplitKeyboard();
        }
    }

    /**
     * Refresh the landscape toggle key label ("Split"/"Full") on both split keyboard views.
     * Uses the secondaryToggleLabelOverride API so terminal state does not affect KM Pro preferences.
     */
    private void refreshLandscapeToggleKeyLabel(boolean isSplit) {
        if (!isAdded()) return;
        try {
            String label = getString(isSplit
                    ? R.string.km_pro_secondary_toggle_split_short
                    : R.string.km_pro_secondary_toggle_full_short);
            if (terminalKeyboardViewLeft != null) {
                terminalKeyboardViewLeft.setSecondaryToggleLabelOverride(label);
                terminalKeyboardViewLeft.reloadForCurrentOrientation();
            }
            if (terminalKeyboardViewRight != null) {
                terminalKeyboardViewRight.setSecondaryToggleLabelOverride(label);
                terminalKeyboardViewRight.reloadForCurrentOrientation();
            }
        } catch (Exception ignored) {}
    }

    /** Helper: set layout_weight on a view (must be child of LinearLayout). */
    private void setWeight(View view, float weight) {
        if (view == null) return;
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) lp).weight = weight;
            view.setLayoutParams(lp);
        }
    }

    /** Helper: set both weight and visibility on a keyboard column. */
    private void setColumnWeight(View column, float weight, int visibility) {
        if (column == null) return;
        setWeight(column, weight);
        column.setVisibility(visibility);
    }

    /**
     * Create an OutputStream that forwards writes to the current terminalSession.
     * The OutputStream accesses terminalSession by field reference, so it automatically
     * uses the current session even after resetTerminalSession().
     */
    private OutputStream createTerminalSessionOutput() {
        return new OutputStream() {
            @Override
            public void write(int b) {
                if (terminalSession != null) {
                    terminalSession.onKeyInput(new byte[]{(byte) b});
                }
            }

            @Override
            public void write(byte[] b) {
                if (terminalSession != null) {
                    terminalSession.onKeyInput(b);
                }
            }

            @Override
            public void write(byte[] b, int off, int len) {
                if (terminalSession != null) {
                    byte[] sub = new byte[len];
                    System.arraycopy(b, off, sub, 0, len);
                    terminalSession.onKeyInput(sub);
                }
            }
        };
    }

    /**
     * Show the custom keyboard.
     * Portrait: makes the keyboard slot visible and hides IME surface.
     * Landscape: shows the split keyboard if hidden; does nothing if already visible.
     */
    private void showCustomKeyboard() {
        boolean isLandscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        if (isLandscape) {
            // In landscape, show split keyboard if hidden
            if (landscapeKeyboardState == LandscapeKeyboardState.HIDDEN) {
                showLandscapeSplitKeyboard();
            }
            return;
        }

        if (terminalKeyboardSlot == null) {
            Log.w(TAG, "showCustomKeyboard: terminalKeyboardSlot is null");
            return;
        }
        if (customKeyboardVisible && !imeSurfaceVisible) return; // already showing

        try {
            attachKeyboardTransport();
            hideTerminalImeSurface();
            terminalKeyboardSlot.setVisibility(View.VISIBLE);
            if (terminalKeyboardView != null) {
                terminalKeyboardView.setKmProPortraitLetterBodyVisible(true);
            }
            customKeyboardVisible = true;
            Log.v(TAG, "Custom keyboard shown successfully");
        } catch (Exception e) {
            Log.e(TAG, "Failed to show custom keyboard, falling back to system IME", e);
            if (terminalView != null) {
                terminalView.showKeyboard();
            }
        }
    }

    /** Hide the custom keyboard in portrait. No-op in landscape. */
    private void hideCustomKeyboard() {
        boolean isLandscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        if (isLandscape) return; // Landscape split keyboards are always visible

        if (terminalKeyboardSlot == null) return;
        if (!customKeyboardVisible) return;

        terminalKeyboardSlot.setVisibility(View.GONE);
        customKeyboardVisible = false;
        Log.v(TAG, "Custom keyboard hidden");
    }

    // ── Terminal IME surface (portrait only) ─────────────────────────────────

    /**
     * Show the terminal IME surface: hide custom keyboard letter body, show IME host EditText,
     * focus it to trigger the system IME. Text changes are forwarded to the terminal session.
     * Mirrors KM Pro's showKmProImeSurface() pattern.
     */
    private void showTerminalImeSurface() {
        if (!isAdded() || imeSurfaceVisible) return;
        if (terminalImeHost == null || terminalKeyboardView == null
                || terminalKeyboardSlot == null) return;

        hideCustomKeyboard();

        // Ensure keyboard slot is visible so IME host is part of the layout
        terminalKeyboardSlot.setVisibility(View.VISIBLE);
        customKeyboardVisible = true;

        // Hide custom keyboard letter body, keep shortcut strip visible
        terminalKeyboardView.setKmProPortraitLetterBodyVisible(false);

        // Show and focus IME host to trigger system IME
        terminalImeHost.setVisibility(View.VISIBLE);
        terminalImeHost.requestFocus();
        attachTerminalImeTextWatcher();
        InputMethodManager imm =
                (InputMethodManager)
                        requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            terminalImeHost.post(
                    () -> imm.showSoftInput(terminalImeHost,
                            InputMethodManager.SHOW_IMPLICIT));
        }

        imeSurfaceVisible = true;
        Log.v(TAG, "Terminal IME surface shown");
    }

    /** Hide the terminal IME surface: hide IME host, restore custom keyboard letter body. */
    private void hideTerminalImeSurface() {
        if (!imeSurfaceVisible) return;

        detachTerminalImeTextWatcher();
        if (terminalImeHost != null) {
            InputMethodManager imm =
                    (InputMethodManager)
                            requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(terminalImeHost.getWindowToken(), 0);
            }
            terminalImeHost.clearFocus();
            terminalImeHost.setVisibility(View.GONE);
            terminalImeLastProcessed = "";
        }
        if (terminalKeyboardView != null) {
            terminalKeyboardView.setKmProPortraitLetterBodyVisible(true);
        }

        imeSurfaceVisible = false;
        Log.v(TAG, "Terminal IME surface hidden");
    }

    /**
     * Refresh the terminal keyboard's IME toggle key label ("IME"/"BI") based on the
     * terminal's own imeSurfaceVisible state. Also writes to KmProSubmodePrefs so the
     * shared toggle label stays in sync and so KM Pro restores this state when the user
     * switches back to KM Pro mode.
     */
    private void refreshTerminalToggleKeyLabel() {
        if (!isAdded() || terminalKeyboardView == null) return;
        try {
            String label = getString(imeSurfaceVisible
                    ? R.string.km_pro_secondary_toggle_built_in_short
                    : R.string.km_pro_secondary_toggle_ime_short);
            terminalKeyboardView.setSecondaryToggleLabelOverride(label);
            terminalKeyboardView.reloadForCurrentOrientation();
        } catch (Exception ignored) {}
    }

    /**
     * Attach a TextWatcher to terminalImeHost that diffs text changes and forwards them
     * to terminalSession as byte input (same pattern as KmProImeDirectSendController but
     * sends to TerminalSession instead of HID).
     */
    private void attachTerminalImeTextWatcher() {
        if (terminalImeHost == null || terminalImeTextWatcher != null) return;
        terminalImeLastProcessed = safeImeText();
        terminalImeTextWatcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (terminalSession == null || terminalImeHost == null) return;
                final String now = s.toString();
                final String oldS = terminalImeLastProcessed;
                if (oldS.equals(now)) return;
                // Compute LCP-based diff and send to terminal
                int lcp = 0;
                int n = Math.min(oldS.length(), now.length());
                while (lcp < n && oldS.charAt(lcp) == now.charAt(lcp)) lcp++;
                int deleteCount = oldS.length() - lcp;
                for (int i = 0; i < deleteCount; i++) {
                    terminalSession.onKeyInput(new byte[]{0x7F}); // Backspace
                }
                String insert = now.substring(lcp);
                if (!insert.isEmpty()) {
                    terminalSession.onKeyInput(insert.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                terminalImeLastProcessed = now;
            }
        };
        terminalImeHost.addTextChangedListener(terminalImeTextWatcher);
    }

    private void detachTerminalImeTextWatcher() {
        if (terminalImeHost != null && terminalImeTextWatcher != null) {
            terminalImeHost.removeTextChangedListener(terminalImeTextWatcher);
        }
        terminalImeTextWatcher = null;
    }

    private String safeImeText() {
        if (terminalImeHost == null) return "";
        Editable ed = terminalImeHost.getText();
        return ed != null ? ed.toString() : "";
    }

    // ── Keyboard teardown ────────────────────────────────────────────────────

    /** Remove keyboard views and reset state. Called on SSH disconnect. */
    private void teardownTerminalKeyboard() {
        if (rootView == null) return;

        boolean isLandscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;

        // Hide IME surface first
        hideTerminalImeSurface();

        if (isLandscape) {
            // Landscape: disconnect split and fullscreen keyboard transports
            if (terminalKeyboardTransportLeft != null) {
                terminalKeyboardTransportLeft.disconnect();
                terminalKeyboardTransportLeft = null;
            }
            if (terminalKeyboardTransportRight != null) {
                terminalKeyboardTransportRight.disconnect();
                terminalKeyboardTransportRight = null;
            }
            if (terminalKeyboardViewLeft != null) {
                terminalKeyboardViewLeft.clearCustomTransport();
            }
            if (terminalKeyboardViewRight != null) {
                terminalKeyboardViewRight.clearCustomTransport();
            }
            if (terminalFullscreenTransport != null) {
                terminalFullscreenTransport.disconnect();
                terminalFullscreenTransport = null;
            }
            if (terminalFullscreenKeyboardView != null) {
                terminalFullscreenKeyboardView.clearCustomTransport();
                // Remove fullscreen keyboard overlay from its parent
                View fsParent = (View) terminalFullscreenKeyboardView.getParent();
                if (fsParent != null && fsParent.getParent() instanceof ViewGroup) {
                    ((ViewGroup) fsParent.getParent()).removeView(fsParent);
                }
            }
            terminalFullscreenKeyboardView = null;
            landscapeKeyboardState = LandscapeKeyboardState.HIDDEN;
        } else {
            // Portrait: disconnect single keyboard transport
            if (terminalKeyboardTransport != null) {
                terminalKeyboardTransport.disconnect();
                terminalKeyboardTransport = null;
            }
            if (terminalKeyboardView != null) {
                terminalKeyboardView.clearCustomTransport();
            }
            if (terminalKeyboardSlot != null) {
                terminalKeyboardSlot.removeAllViews();
                terminalKeyboardSlot.setVisibility(View.GONE);
            }
            terminalKeyboardView = null;
        }
        customKeyboardVisible = false;
    }

    /** Toggle custom keyboard visibility (portrait only). */
    private void toggleCustomKeyboard() {
        boolean isLandscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        if (isLandscape) return; // No-op in landscape

        if (customKeyboardVisible) {
            hideCustomKeyboard();
        } else {
            showCustomKeyboard();
        }
    }

    private void setupListeners() {
        connectBtn.setOnClickListener(v -> {
            Log.v(TAG, "TerminalFragment connectBtn clicked, isSshConnected=" + isSshConnected);
            if (isSessionActive()) {
                disconnect();
            } else {
                showConnectionDialog();
            }
        });

        terminalView.setOnClickListener(v -> {
            // In compose mode, don't toggle keyboard - the compose editor handles input
            if (currentSubmode == TerminalSubmode.COMPOSE) return;

            boolean isLandscape = getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_LANDSCAPE;
            if (isLandscape) {
                // In landscape: tap shows split keyboard if hidden, hides if showing
                if (landscapeKeyboardState == LandscapeKeyboardState.HIDDEN) {
                    showLandscapeSplitKeyboard();
                } else {
                    hideLandscapeKeyboard();
                }
            } else {
                // In portrait, tapping terminal toggles custom keyboard
                if (terminalView != null) {
                    toggleCustomKeyboard();
                }
            }
        });

        // Known issue, not handled here: toggling the system IME covers the custom
        // keyboard slot. The old assumption ("adjustResize shrinks the window for the IME")
        // does not hold — setImmersiveMode() keeps SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN and the
        // edge-to-edge mode switches decor-fits off, so the window never resizes for the IME.
        // Reproduced with the external mouse disconnected, so it predates edge-to-edge.
        // Fix direction: listen to WindowInsetsCompat.Type.ime(), which is delivered whether
        // or not the window resizes, and offset the slot by its bottom inset. The equivalent
        // visible-frame padding lives in AgentFragment.setupKeyboardHandler().
    }

    private void updateConnectionState() {
        // Update status text
        if (statusText != null) {
            if (isSshConnected) {
                statusText.setText(R.string.terminal_connected);
            } else {
                statusText.setText(R.string.terminal_disconnected);
            }
        }

        // Update host label
        if (hostLabel != null) {
            if (isSessionActive()) {
                hostLabel.setVisibility(View.VISIBLE);
                String hostText = activeSessionHost != null ? activeSessionHost : "";
                hostLabel.setText(hostText);
                Log.v(TAG, "Host label set to VISIBLE, text=" + hostText
                        + ", isSshConnected=" + isSshConnected);
            } else {
                hostLabel.setVisibility(View.GONE);
                Log.v(TAG, "Host label set to GONE, isSshConnected=" + isSshConnected);
            }
        } else {
            Log.v(TAG, "hostLabel is null, cannot update visibility");
        }

        // Update connect/disconnect button - always visible
        if (connectBtn != null) {
            connectBtn.setVisibility(View.VISIBLE);
            if (isSessionActive()) {
                connectBtn.setText(R.string.terminal_disconnect);
                connectionOverlay.setVisibility(View.GONE);
            } else {
                connectBtn.setText(R.string.terminal_connect);
                // Show connection overlay when disconnected
                if (connectionOverlay != null) {
                    connectionOverlay.setVisibility(View.VISIBLE);
                }
            }
        }

        // Update transport type button
        if (transportBtn != null) {
            if (isSessionActive()) {
                if (bleEthTransport != null) {
                    transportBtn.setText(R.string.terminal_transport_ble);
                    transportBtn.setIconResource(R.drawable.ic_bluetooth_24);
                } else {
                    transportBtn.setText(R.string.terminal_transport_usb);
                    transportBtn.setIconResource(R.drawable.ic_usb_24);
                }
                transportBtn.setVisibility(View.VISIBLE);
            } else {
                transportBtn.setVisibility(View.GONE);
            }
        }
    }

    /**
     * Show SSH connection dialog with card-style device list and transport selection.
     */
    private void showConnectionDialog() {
        if (getContext() == null) return;

        View dialogView = LayoutInflater.from(getContext())
                .inflate(R.layout.terminal_connection_dialog, null);

        // Bind UI elements
        RadioGroup transportGroup = dialogView.findViewById(R.id.terminal_transport_group);
        RadioButton usbRadio = dialogView.findViewById(R.id.transport_usb);
        RadioButton bleRadio = dialogView.findViewById(R.id.transport_ble);
        LinearLayout deviceListContainer = dialogView.findViewById(R.id.device_list_container);
        TextView emptyText = dialogView.findViewById(R.id.device_empty_text);
        TextView longPressHint = dialogView.findViewById(R.id.long_press_hint);
        MaterialButton addProfileBtn = dialogView.findViewById(R.id.add_profile_button);
        View titleContainer = dialogView.findViewById(R.id.title_container);
        ImageView searchButton = dialogView.findViewById(R.id.search_device_button);
        SearchView searchView = dialogView.findViewById(R.id.device_search_view);
        // Load all profiles
        final List<CredentialProfile> allProfiles = credentialManager.getAllProfiles();
        final int[] selectedProfileIndex = {-1};

        // Resolve theme colors for card styling
        final TypedValue primaryTypedValue = new TypedValue();
        requireContext().getTheme().resolveAttribute(
                com.google.android.material.R.attr.colorPrimary, primaryTypedValue, true);
        final int themePrimary = primaryTypedValue.data;

        if (allProfiles.isEmpty()) {
            deviceListContainer.setVisibility(View.GONE);
            titleContainer.setVisibility(View.GONE);
            longPressHint.setVisibility(View.GONE);
            emptyText.setVisibility(View.VISIBLE);
            addProfileBtn.setVisibility(View.VISIBLE);
            addProfileBtn.setOnClickListener(v -> {
                Intent intent = new Intent(requireContext(), CredentialActivity.class);
                requireContext().startActivity(intent);
            });
        } else {
            // Build initial list (no filter)
            buildDeviceList(allProfiles, selectedProfileIndex, deviceListContainer,
                    "", themePrimary);

            // Toggle search view visibility
            searchButton.setOnClickListener(v -> {
                boolean showing = searchView.getVisibility() == View.VISIBLE;
                if (showing) {
                    // Hide search, show title
                    searchView.setVisibility(View.GONE);
                    searchView.setQuery("", false);
                    titleContainer.setVisibility(View.VISIBLE);
                    buildDeviceList(allProfiles, selectedProfileIndex, deviceListContainer,
                            "", themePrimary);
                } else {
                    // Show search, hide title
                    titleContainer.setVisibility(View.GONE);
                    searchView.setVisibility(View.VISIBLE);
                    searchView.requestFocus();
                }
            });

            // Filter list on search text change
            searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
                @Override
                public boolean onQueryTextSubmit(String query) {
                    return false;
                }

                @Override
                public boolean onQueryTextChange(String newText) {
                    String query = newText != null ? newText.toLowerCase() : "";
                    buildDeviceList(allProfiles, selectedProfileIndex, deviceListContainer,
                            query, themePrimary);
                    return true;
                }
            });

            addProfileBtn.setVisibility(View.GONE);
        }

        // Check transport availability and set defaults
        boolean usbAvailable = isUsbEcmAvailable();
        boolean bleAvailable = isBleAvailable();

        if (usbAvailable && !bleAvailable) {
            transportGroup.check(R.id.transport_usb);
            bleRadio.setEnabled(false);
        } else if (bleAvailable && !usbAvailable) {
            transportGroup.check(R.id.transport_ble);
            usbRadio.setEnabled(false);
        } else if (bleAvailable) {
            transportGroup.check(R.id.transport_ble);
        } else if (!usbAvailable && !bleAvailable) {
            Toast.makeText(getContext(), R.string.terminal_disconnected_hint, Toast.LENGTH_SHORT).show();
            return;
        }

        new MaterialAlertDialogBuilder(requireContext())
                .setView(dialogView)
                .setPositiveButton(R.string.terminal_connect, (dialog, which) -> {
                    if (allProfiles.isEmpty()) {
                        Toast.makeText(getContext(), R.string.terminal_no_devices, Toast.LENGTH_SHORT).show();
                        return;
                    }

                    if (selectedProfileIndex[0] < 0 || selectedProfileIndex[0] >= allProfiles.size()) {
                        Toast.makeText(getContext(), R.string.terminal_select_device, Toast.LENGTH_SHORT).show();
                        return;
                    }

                    CredentialProfile profile = allProfiles.get(selectedProfileIndex[0]);
                    String host = profile.getHost();
                    int finalPort = profile.getPort();
                    String username = profile.getUsername();

                    if (host == null || host.isEmpty() || username == null || username.isEmpty()) {
                        Toast.makeText(getContext(), R.string.terminal_host_username_required, Toast.LENGTH_SHORT).show();
                        return;
                    }

                    boolean useUsb = transportGroup.getCheckedRadioButtonId() == R.id.transport_usb;

                    // Save selected profile as active
                    credentialManager.setActiveProfileId(profile.getId());

                    Log.v(TAG, "Dialog positive: authType=" + profile.getAuthType() + " useUsb=" + useUsb);
                    connect(profile, useUsb);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * Build the device card list inside the container, filtered by searchQuery.
     * Pre-selects the active profile. Shows empty text if no matches.
     */
    private void buildDeviceList(List<CredentialProfile> allProfiles,
                                  int[] selectedProfileIndex,
                                  LinearLayout deviceListContainer,
                                  String searchQuery, int themePrimary) {
        deviceListContainer.removeAllViews();
        selectedProfileIndex[0] = -1;

        // Filter profiles by name, description, or tags
        List<CredentialProfile> filtered = new ArrayList<>();
        List<Integer> originalIndices = new ArrayList<>();
        for (int i = 0; i < allProfiles.size(); i++) {
            CredentialProfile p = allProfiles.get(i);
            if (searchQuery.isEmpty()) {
                filtered.add(p);
                originalIndices.add(i);
            } else {
                boolean matches = p.getDisplayLabel().toLowerCase().contains(searchQuery)
                        || p.getShortDescription().toLowerCase().contains(searchQuery);
                if (!matches) {
                    // Check if any tag matches
                    for (String tag : p.getTags()) {
                        if (tag.toLowerCase().contains(searchQuery)) {
                            matches = true;
                            break;
                        }
                    }
                }
                if (matches) {
                    filtered.add(p);
                    originalIndices.add(i);
                }
            }
        }

        if (filtered.isEmpty()) {
            TextView noMatch = new TextView(getContext());
            noMatch.setText(R.string.terminal_no_match);
            noMatch.setTextSize(14f);
            noMatch.setTextColor(getResources().getColor(R.color.text_secondary));
            noMatch.setGravity(android.view.Gravity.CENTER);
            noMatch.setPadding(0, 24, 0, 24);
            deviceListContainer.addView(noMatch);
            return;
        }

        final LayoutInflater cardInflater = LayoutInflater.from(getContext());
        CredentialProfile activeProfile = credentialManager.getActiveProfile();

        for (int i = 0; i < filtered.size(); i++) {
            final CredentialProfile profile = filtered.get(i);
            final int originalIndex = originalIndices.get(i);

            View cardView = cardInflater.inflate(
                    R.layout.item_dialog_device, deviceListContainer, false);

            MaterialCardView card = cardView.findViewById(R.id.device_card);
            ImageView radioIndicator = cardView.findViewById(R.id.device_radio);
            TextView nameText = cardView.findViewById(R.id.device_name);
            TextView descText = cardView.findViewById(R.id.device_details);

            nameText.setText(profile.getDisplayLabel());
            descText.setText(profile.getShortDescription());

            applyUnselectedCardStyle(card, radioIndicator, nameText, descText);

            // Pre-select active profile
            boolean isActive = activeProfile != null
                    && profile.getId().equals(activeProfile.getId());
            if (isActive) {
                selectedProfileIndex[0] = originalIndex;
                applySelectedCardStyle(card, radioIndicator, nameText, descText, themePrimary);
            }

            card.setOnClickListener(v -> {
                int prevIndex = selectedProfileIndex[0];
                selectedProfileIndex[0] = originalIndex;

                // Reset previously selected card
                if (prevIndex >= 0 && prevIndex < deviceListContainer.getChildCount()) {
                    View prevChild = deviceListContainer.getChildAt(prevIndex);
                    if (prevChild instanceof MaterialCardView) {
                        MaterialCardView prevCard = (MaterialCardView) prevChild;
                        ImageView prevRadio = prevCard.findViewById(R.id.device_radio);
                        TextView prevName = prevCard.findViewById(R.id.device_name);
                        TextView prevDesc = prevCard.findViewById(R.id.device_details);
                        applyUnselectedCardStyle(prevCard, prevRadio, prevName, prevDesc);
                    }
                }

                applySelectedCardStyle(card, radioIndicator, nameText, descText, themePrimary);
            });

            card.setOnLongClickListener(v -> {
                showDeviceInfoDialog(profile);
                return true;
            });

            deviceListContainer.addView(cardView);
        }
    }

    /**
     * Apply selected card style: theme primary border + bullseye radio indicator.
     * Uses MaterialCardView API so stroke/color are set via properties.
     */
    private void applySelectedCardStyle(MaterialCardView card, ImageView radio,
                                         TextView nameText, TextView descText, int themePrimary) {
        // Card: soft light-gray stroke via MaterialCardView stroke API
        int strokeWidth = (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 1.5f, getResources().getDisplayMetrics());
        card.setStrokeWidth(strokeWidth);
        card.setStrokeColor(0xFFBDBDBD);
        card.setCardBackgroundColor(getResources().getColor(R.color.terminal_toolbar_background));

        // Radio indicator: ring with inner dot (bullseye style)
        GradientDrawable ringBg = new GradientDrawable();
        ringBg.setShape(GradientDrawable.OVAL);
        int radioSize = (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 20, getResources().getDisplayMetrics());
        ringBg.setSize(radioSize, radioSize);
        ringBg.setColor(android.graphics.Color.TRANSPARENT);
        ringBg.setStroke(
                (int) TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_DIP, 2, getResources().getDisplayMetrics()),
                themePrimary);

        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(themePrimary);

        int gap = (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 5, getResources().getDisplayMetrics());
        LayerDrawable radioBg = new LayerDrawable(
                new android.graphics.drawable.Drawable[]{ringBg, dotBg});
        radioBg.setLayerInset(1, gap, gap, gap, gap);
        radio.setImageDrawable(radioBg);

        nameText.setTextColor(getResources().getColor(R.color.text_primary));
        descText.setTextColor(getResources().getColor(R.color.text_secondary));
    }

    /**
     * Apply unselected card style: no stroke + hollow gray radio indicator.
     */
    private void applyUnselectedCardStyle(MaterialCardView card, ImageView radio,
                                           TextView nameText, TextView descText) {
        card.setStrokeWidth(0);
        card.setCardBackgroundColor(getResources().getColor(R.color.terminal_toolbar_background));

        GradientDrawable radioBg = new GradientDrawable();
        radioBg.setShape(GradientDrawable.OVAL);
        int radioSize = (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 20, getResources().getDisplayMetrics());
        radioBg.setSize(radioSize, radioSize);
        radioBg.setStroke(
                (int) TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_DIP, 2, getResources().getDisplayMetrics()),
                getResources().getColor(R.color.gray_400));
        radio.setImageDrawable(radioBg);

        nameText.setTextColor(getResources().getColor(R.color.text_primary));
        descText.setTextColor(getResources().getColor(R.color.text_secondary));
    }

    /**
     * Show a device info dialog with full profile details when the user
     * long-presses a device card in the connection dialog.
     */
    private void showDeviceInfoDialog(CredentialProfile profile) {
        if (getContext() == null) return;

        View dialogView = LayoutInflater.from(getContext())
                .inflate(R.layout.dialog_device_info, null);

        TextView nameText = dialogView.findViewById(R.id.info_device_name);
        TextView hostText = dialogView.findViewById(R.id.info_host);
        TextView portText = dialogView.findViewById(R.id.info_port);
        TextView usernameText = dialogView.findViewById(R.id.info_username);
        TextView authTypeText = dialogView.findViewById(R.id.info_auth_type);
        TextView tagsText = dialogView.findViewById(R.id.info_tags);
        TextView notesText = dialogView.findViewById(R.id.info_notes);
        TextView createdText = dialogView.findViewById(R.id.info_created);
        TextView updatedText = dialogView.findViewById(R.id.info_updated);

        nameText.setText(profile.getDisplayLabel());
        hostText.setText(profile.getHost() != null ? profile.getHost() : "");
        portText.setText(String.valueOf(profile.getPort()));
        usernameText.setText(profile.getUsername() != null ? profile.getUsername() : "");

        String authType = profile.isSshKeyAuth()
                ? getString(R.string.credential_auth_type_ssh_key)
                : getString(R.string.credential_auth_type_password);
        authTypeText.setText(authType);

        List<String> tags = profile.getTags();
        if (tags != null && !tags.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < tags.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(tags.get(i));
            }
            tagsText.setText(sb.toString());
        } else {
            tagsText.setText(R.string.terminal_device_info_no_tags);
            tagsText.setTextColor(getResources().getColor(R.color.text_secondary));
        }

        String notes = profile.getNotes();
        if (notes != null && !notes.isEmpty()) {
            notesText.setText(notes);
        } else {
            notesText.setText(R.string.terminal_device_info_no_notes);
            notesText.setTextColor(getResources().getColor(R.color.text_secondary));
        }

        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
        createdText.setText(dateFormat.format(new Date(profile.getCreatedAt())));
        updatedText.setText(dateFormat.format(new Date(profile.getUpdatedAt())));

        new MaterialAlertDialogBuilder(requireContext())
                .setView(dialogView)
                .setNegativeButton(R.string.credential_edit, (dialog, which) -> {
                    Intent intent = new Intent(requireContext(), CredentialActivity.class);
                    intent.putExtra(CredentialActivity.EXTRA_EDIT_PROFILE_ID, profile.getId());
                    requireContext().startActivity(intent);
                })
                .setPositiveButton(R.string.terminal_device_info_close, null)
                .show();
    }

    private boolean isSessionActive() {
        return isSshConnected;
    }

    /**
     * Get the current SshClient instance (for cross-fragment access, e.g. Agent executor).
     * Returns null if SSH is not connected.
     */
    @Nullable
    public SshClient getSshClient() {
        return isSshConnected ? sshClient : null;
    }

    /** Check if SSH session is active (for cross-fragment access). */
    public boolean isSshSessionActive() {
        return isSshConnected;
    }

    private void resetTerminalSession() {
        terminalSession = new TerminalSession(
                prefs.getTerminalRows(),
                prefs.getTerminalCols(),
                prefs.getScrollbackSize()
        );
        terminalView.setTerminalSession(terminalSession);
    }

    /**
     * Connect to SSH via the selected transport.
     */
    private void connect(CredentialProfile profile, boolean useUsb) {
        Log.v(TAG, "connect called: authType=" + profile.getAuthType() + " useUsb=" + useUsb);
        lastConnectionWasUsb = useUsb;
        activeSessionHost = profile.getHost();
        statusText.setText(R.string.terminal_connecting);

        if (useUsb) {
            connectUsbEcm(profile);
        } else {
            connectBleEth(profile);
        }
    }

    /**
     * Connect via USB ECM transport (direct socket).
     */
    private void connectUsbEcm(CredentialProfile profile) {
        final String host = profile.getHost();
        final int port = profile.getPort();
        final String username = profile.getUsername();
        final String password = profile.getPassword();

        // Interrupt any previous connection thread still mid-handshake.
        // Without this, the old thread's JSch session would continue using the
        // transport we're about to replace, causing Cipher.isCBC() NPE in JSch.
        Thread oldConnThread = connectionThread;
        if (oldConnThread != null && oldConnThread.isAlive()) {
            oldConnThread.interrupt();
        }

        // Clean up old SSH client: null listener so its errors don't surface as UI dialogs.
        // Only call disconnect() if the handshake has completed — calling disconnect()
        // during mid-handshake triggers Cipher.isCBC() NPE in JSch.
        if (sshClient != null) {
            sshClient.setListener(null);
            if (sshClient.isConnected()) {
                sshClient.disconnect();
            }
            sshClient = null;
        }

        usbEcmTransport = new UsbEcmTransport();

        // Set up transport listener BEFORE connect so the read thread can deliver data.
        usbEcmTransport.setListener(new TransportAdapter.Listener() {
            @Override
            public void onDataReceived(byte[] data, int len) {
                if (sshClient != null) {
                    sshClient.onDataReceivedFromTransport(data, len);
                }
            }

            @Override
            public void onDisconnected() {
                mainHandler.post(() -> {
                    if (viewDestroyed) return;
                    isSshConnected = false;
                    teardownTerminalKeyboard();
                    if (statusText != null) {
                        statusText.setText(R.string.terminal_disconnected);
                    }
                    if (connectBtn != null) {
                        connectBtn.setText(R.string.terminal_connect);
                    }
                    if (connectionOverlay != null) {
                        connectionOverlay.setVisibility(View.VISIBLE);
                    }
                    if (terminalView != null) {
                        terminalView.postInvalidate();
                    }
                });
            }

            @Override
            public void onError(String message) {
                Log.e(TAG, "SSH error: " + message);
                mainHandler.post(() -> {
                    if (viewDestroyed || getContext() == null) return;
                    String displayMessage;
                    if (message != null && message.contains("AUTH_FAILED")) {
                        displayMessage = getString(R.string.terminal_auth_failed);
                    } else {
                        displayMessage = getFriendlyErrorMessage(message);
                    }
                    if (statusText != null) {
                        statusText.setText(displayMessage);
                    }
                    showSshErrorDialog(displayMessage, message);
                    isSshConnected = false;
                    teardownTerminalKeyboard();
                    updateConnectionState();
                });
            }
        });

        // First establish TCP connection
        new Thread(() -> {
            connectionThread = Thread.currentThread();
            usbEcmTransport.connect(host, port, 15000);

            if (!usbEcmTransport.isConnected()) {
                mainHandler.post(() -> {
                    if (viewDestroyed || getContext() == null) return;
                    if (statusText != null) {
                        statusText.setText(getString(R.string.terminal_connection_failed) + ": USB ECM");
                    }
                    if (connectionOverlay != null) {
                        connectionOverlay.setVisibility(View.VISIBLE);
                    }
                });
                if (connectionThread == Thread.currentThread()) {
                    connectionThread = null;
                }
                return;
            }

            // Then establish SSH session over the TCP connection
            // Use the actual host from the dialog, not from prefs.
            runSshSession(profile, usbEcmTransport);
            if (connectionThread == Thread.currentThread()) {
                connectionThread = null;
            }
        }).start();
    }

    /**
     * Connect via BLE-Eth transport. Uses the app's BluetoothService.
     * Runs cleanup and connection on background thread to avoid blocking UI.
     */
    private void connectBleEth(CredentialProfile profile) {
        final String host = profile.getHost();
        final int port = profile.getPort();
        Log.v(TAG, "connectBleEth called");
        if (mainActivity == null) {
            Log.e(TAG, "connectBleEth: mainActivity is null");
            return;
        }
        BluetoothService bluetoothService = mainActivity.getBluetoothService();
        Log.v(TAG, "connectBleEth: bluetoothService=" + (bluetoothService != null)
                + " isConnected=" + (bluetoothService != null && bluetoothService.isConnected()));
        if (bluetoothService == null || !bluetoothService.isConnected()) {
            mainHandler.post(() -> {
                if (viewDestroyed || getContext() == null) return;
                if (statusText != null) {
                    statusText.setText(R.string.terminal_connection_failed + ": BLE not connected");
                }
                if (connectionOverlay != null) {
                    connectionOverlay.setVisibility(View.VISIBLE);
                }
            });
            return;
        }

        // Run cleanup and connection on background thread to avoid ANR
        new Thread(() -> {
            // IMPORTANT: Interrupt any previous connection thread that is still
            // mid-handshake. If we don't, the old thread's JSch session continues
            // using the transport/socket we're about to tear down, causing a
            // Cipher.isCBC() NullPointerException inside JSch when the old handshake
            // tries to access a cipher that was invalidated by our disconnect below.
            Thread oldConnThread = connectionThread;
            if (oldConnThread != null && oldConnThread.isAlive()
                    && oldConnThread != Thread.currentThread()) {
                oldConnThread.interrupt();
            }

            // Clear the SSH client listener BEFORE tearing down the old session.
            // This prevents the old session's "End of IO Stream Read" error from
            // being displayed to the user when we're about to start a new session.
            if (sshClient != null) {
                sshClient.setListener(null);
                // Only call disconnect() if the handshake has completed (shell may be open).
                // If the handshake is still in progress, calling disconnect() closes the
                // JSch session while its connect() method is mid-handshake, which triggers
                // Cipher.isCBC() NPE in JSch. Let the interrupted thread fail naturally
                // when the transport below is torn down.
                if (sshClient.isConnected()) {
                    sshClient.disconnect();
                }
                sshClient = null;
                Log.v(TAG, "connectBleEth: old SSH session silently cleaned up");
            }

            // Record this thread as the active connection thread so the next
            // connectBleEth() call can interrupt us if the user switches credentials.
            connectionThread = Thread.currentThread();

            // Clean up any previous BLE-Eth connection
            if (bleEthCallback != null) {
                bluetoothService.removeBleEthCallback(bleEthCallback);
                bleEthCallback = null;
            }
            if (bleEthTransport != null) {
                bleEthTransport.disconnect();
                bleEthTransport = null;
            }
            if (bleEthSocketFactory != null) {
                bleEthSocketFactory = null;
            }

            // Send DISCONNECT for all possible connection slots (0-5) to clean up
            // any stale firmware state. The firmware's TCP tunnel slot may be stuck
            // from a previous stalled session, causing new CONNECT to fail.
            for (int cid = 0; cid <= 5; cid++) {
                byte[] cleanupFrame = buildDisconnectFrame(cid);
                Log.v(TAG, "connectBleEth: sending cleanup DISCONNECT for connId=" + cid);
                bluetoothService.writeBleEthData(cleanupFrame);
                try { Thread.sleep(50); } catch (InterruptedException ignored) {}
            }
            // Wait for firmware to process DISCONNECT frames.
            // Firmware typically completes within 500ms; 3000ms provides safe margin
            // for BLE latency and edge cases without excessive user wait time.
            Log.v(TAG, "connectBleEth: waiting 3000ms for firmware cleanup");
            try { Thread.sleep(3000); } catch (InterruptedException ignored) {}
            Log.v(TAG, "connectBleEth: cleanup complete, creating new BleEthTransport");

            // Show "Connecting..." status on UI
            mainHandler.post(() -> {
                if (!viewDestroyed && statusText != null) {
                    statusText.setText(R.string.terminal_connecting);
                }
            });

            bleEthTransport = new BleEthTransport(bluetoothService::writeBleEthData);
            Log.v(TAG, "connectBleEth: BleEthTransport created");

            // Register for incoming BLE-Eth data
            bleEthCallback = data -> {
                Log.v(TAG, "BLE-Eth callback: received " + data.length + " bytes");
                BleEthTransport transport = bleEthTransport;
                if (transport != null && !viewDestroyed) {
                    transport.handleIncomingData(data);
                }
            };
            Log.v(TAG, "connectBleEth: registering BLE-Eth callback with BluetoothService");
            bluetoothService.addBleEthCallback(bleEthCallback);
            Log.v(TAG, "connectBleEth: callback registered, starting connect thread");

            // Create SocketFactory that bridges JSch to BleEthTransport.
            // Pass the real target host/port so connectTunnel() sends the correct CONNECT frame.
            bleEthSocketFactory = new BleEthSocketFactory(bleEthTransport, host, port);
            Log.v(TAG, "connectBleEth: SocketFactory created, starting SSH session");

            // Start SSH session (SocketFactory handles BLE-Eth connect)
            Log.v(TAG, "BLE-Eth SSH connect thread started");
            runSshSessionWithSocketFactory(profile, bleEthTransport, bleEthSocketFactory);
            Log.v(TAG, "BLE-Eth SSH connect thread finished");
            // Clear the connection thread reference — handshake is done (succeeded or failed).
            // If a new connectBleEth() started after us, it would have already overwritten this.
            if (connectionThread == Thread.currentThread()) {
                connectionThread = null;
            }
        }, "BLE-Eth-Connect").start();
    }

    /**
     * Create the shared SSH client listener.
     * Handles connect/disconnect lifecycle, data routing, and error display.
     * Used by both {@link #runSshSession} and {@link #runSshSessionWithSocketFactory}.
     */
    private SshClient.Listener createSshListener() {
        return new SshClient.Listener() {
            @Override
            public void onConnected() {
                mainHandler.post(() -> {
                    if (viewDestroyed) return;
                    isSshConnected = true;
                    // Register SshClient with MainActivity so Agent tab can access it
                    if (mainActivity != null) {
                        mainActivity.setSshClient(sshClient);
                    }
                    if (terminalView != null) {
                        terminalView.resetScrollX();
                    }
                    updateConnectionState();
                    // Only show custom keyboard if in keyboard submode
                    if (currentSubmode == TerminalSubmode.KEYBOARD) {
                        mainHandler.postDelayed(() -> {
                            if (!viewDestroyed && rootView != null && isSshConnected) {
                                showCustomKeyboard();
                            }
                        }, 150);
                    }
                });
                // Start the shell channel (runs on background thread)
                SshClient client = sshClient;
                if (client != null && !viewDestroyed) {
                    client.startShell(terminalSession);
                }
            }

            @Override
            public void onDisconnected() {
                mainHandler.post(() -> {
                    if (viewDestroyed) return;
                    isSshConnected = false;
                    // Unregister from MainActivity
                    if (mainActivity != null) {
                        mainActivity.setSshClient(null);
                    }
                    updateConnectionState();
                    teardownTerminalKeyboard();
                    if (terminalView != null) {
                        terminalView.resetScrollX();
                        terminalView.postInvalidate();
                    }
                });
            }

            @Override
            public void onDataReceived(byte[] data, int len) {
                terminalSession.append(data, len);
                mainHandler.post(() -> {
                    if (!viewDestroyed && terminalView != null) {
                        terminalView.invalidate();
                    }
                });
            }

            @Override
            public void onError(String message) {
                Log.e(TAG, "SSH error: " + message);
                mainHandler.post(() -> {
                    if (viewDestroyed || getContext() == null) return;
                    String displayMessage;
                    if (message != null && message.contains("AUTH_FAILED")) {
                        displayMessage = getString(R.string.terminal_auth_failed);
                    } else {
                        displayMessage = getFriendlyErrorMessage(message);
                    }
                    if (statusText != null) {
                        statusText.setText(displayMessage);
                    }
                    // Show the actual technical error in a copyable dialog so the
                    // user can report it for debugging.
                    showSshErrorDialog(displayMessage, message);
                    isSshConnected = false;
                    teardownTerminalKeyboard();
                    updateConnectionState();
                });
            }
        };
    }

    /**
     * Run the SSH session with a custom SocketFactory (for BLE-Eth).
     */
    private void runSshSessionWithSocketFactory(CredentialProfile profile,
                                                 TransportAdapter transport,
                                                 com.jcraft.jsch.SocketFactory socketFactory) {
        activeSocketFactory = socketFactory;
        sshClient = new SshClient(profile, transport, socketFactory);
        activeSshClient = sshClient;
        sshClient.setContext(getContext());
        sshClient.setListener(createSshListener());
        sshClient.connect(profile);
    }

    /**
     * Run the SSH session over an established transport (USB ECM - direct socket).
     */
    private void runSshSession(CredentialProfile profile, TransportAdapter transport) {
        sshClient = new SshClient(profile, transport);
        activeSshClient = sshClient;
        sshClient.setContext(getContext());
        sshClient.setListener(createSshListener());
        sshClient.connect(profile);
    }

    /**
     * Disconnect the current SSH session.
     */
    private void disconnect() {
        activeSocketFactory = null;
        activeSshClient = null;
        // Interrupt any in-progress connection thread (e.g. if user clicks Disconnect
        // while a handshake is still running — though normally this path is only reached
        // after a successful connection).
        Thread connThread = connectionThread;
        if (connThread != null && connThread.isAlive()) {
            connThread.interrupt();
        }
        connectionThread = null;
        if (sshClient != null) {
            sshClient.disconnect();
            sshClient = null;
        }
        // Unregister from MainActivity so Agent tab no longer sees a dead client
        if (mainActivity != null) {
            mainActivity.setSshClient(null);
        }
        // Clean up BLE-Eth callback
        if (bleEthCallback != null && mainActivity != null) {
            BluetoothService bs = mainActivity.getBluetoothService();
            if (bs != null) {
                bs.removeBleEthCallback(bleEthCallback);
            }
            bleEthCallback = null;
        }
        bleEthTransport = null;
        bleEthSocketFactory = null;
        usbEcmTransport = null;
        isSshConnected = false;
        if (terminalView != null) {
            terminalView.resetScrollX();
        }
        teardownTerminalKeyboard();
        updateConnectionState();
    }

    /**
     * Build a raw DISCONNECT BLE-Eth frame for a given connection ID.
     */
    private static byte[] buildDisconnectFrame(int connId) {
        byte[] frame = new byte[7];
        frame[0] = 0x57;
        frame[1] = (byte) 0xAB;
        frame[2] = 0x00;  // addr
        frame[3] = 0x12;  // CMD_DISCONNECT
        frame[4] = 0x01;  // payload length
        frame[5] = (byte) connId;
        int checksum = 0;
        for (int i = 0; i < 6; i++) {
            checksum += frame[i] & 0xFF;
        }
        frame[6] = (byte) (checksum & 0xFF);
        return frame;
    }

    /**
     * Convert byte array to hex string for logging.
     */
    private static String bytesToHex(byte[] data) {
        if (data == null) return "null";
        StringBuilder sb = new StringBuilder(data.length * 3);
        for (byte b : data) {
            sb.append(String.format("%02X ", b & 0xFF));
        }
        return sb.toString().trim();
    }

    private boolean isUsbEcmAvailable() {
        if (mainActivity == null) return false;
        ConnectionManager cm = mainActivity.getConnectionManager();
        return cm != null && cm.isConnected();
    }

    private boolean isBleAvailable() {
        if (mainActivity == null) return false;
        BluetoothService bluetoothService = mainActivity.getBluetoothService();
        return bluetoothService != null && bluetoothService.isConnected();
    }

    /**
     * Convert technical error messages to user-friendly ones.
     * @param errorMessage The raw error message from SSH client
     * @return A user-friendly error message
     */
    private String getFriendlyErrorMessage(String errorMessage) {
        if (errorMessage == null) {
            return getString(R.string.terminal_connection_failed);
        }

        String lowerError = errorMessage.toLowerCase();

        // SSH key format / parse errors
        if (lowerError.contains("invalid key") || lowerError.contains("unknown key")
                || lowerError.contains("key format") || lowerError.contains("bad key")
                || lowerError.contains("pem") || lowerError.contains("invalid privatekey")
                || lowerError.contains("failed to parse")) {
            return getString(R.string.terminal_connection_failed)
                    + ": SSH Key format error — check log for details";
        }

        // Publickey auth rejected by server
        if (lowerError.contains("publickey") && (lowerError.contains("fail")
                || lowerError.contains("denied") || lowerError.contains("no more"))) {
            return getString(R.string.terminal_auth_failed)
                    + " (SSH key rejected by server)";
        }

        // Connection refused - target host is reachable but not accepting connections
        if (lowerError.contains("connection refused") || lowerError.contains("refused")) {
            return getString(R.string.terminal_connection_failed) + ": " + getString(R.string.terminal_error_connection_refused);
        }

        // Connection timeout - network issue or host not responding
        if (lowerError.contains("timeout") || lowerError.contains("timed out")) {
            return getString(R.string.terminal_connection_failed) + ": " + getString(R.string.terminal_error_connection_timeout);
        }

        // Unknown host - DNS resolution failed.
        // NOTE: Distinguishes from "UnknownHostKey" (JSch host-key verification failure)
        // which contains "UnknownHostKey" but the user only sees "unknownhost" when
        // mapped to the i18n "Unknown host" message above. We check the more specific
        // JSch message "UnknownHostKey" first so it has its own mapping.
        if (lowerError.contains("unknownhostkey") || lowerError.contains("unknown host key")) {
            return getString(R.string.terminal_connection_failed) + ": " + getString(R.string.terminal_error_host_key_unknown);
        }

        if (lowerError.contains("unknownhost") || lowerError.contains("unknown host") || lowerError.contains("resolve")) {
            return getString(R.string.terminal_connection_failed) + ": " + getString(R.string.terminal_error_unknown_host);
        }

        // No route to host - network routing issue
        if (lowerError.contains("no route") || lowerError.contains("network is unreachable")) {
            return getString(R.string.terminal_connection_failed) + ": " + getString(R.string.terminal_error_no_route);
        }

        // For other errors, show a generic message — the raw technical error
        // is shown in the error dialog (see showSshErrorDialog).
        return getString(R.string.terminal_connection_failed) + ": " + getString(R.string.terminal_error_generic);
    }

    /**
     * Show a dialog with the SSH error. Includes a friendly summary and the raw
     * technical message so the user can copy/report it for debugging.
     */
    private void showSshErrorDialog(String friendlyMessage, String rawMessage) {
        if (getContext() == null) return;
        String raw = (rawMessage != null) ? rawMessage : "(no details)";
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.terminal_connection_failed)
                .setMessage(friendlyMessage + "\n\nTechnical details:\n" + raw)
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton(R.string.credential_key_copy, (dialog, which) -> {
                    // Copy raw error to clipboard for bug reporting
                    android.content.ClipboardManager clip =
                            (android.content.ClipboardManager) requireContext()
                                    .getSystemService(Context.CLIPBOARD_SERVICE);
                    clip.setPrimaryClip(
                            android.content.ClipData.newPlainText("SSH Error", raw));
                    Toast.makeText(getContext(), "Error copied", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    @Override
    public void onResume() {
        super.onResume();
        // Re-attach SshClient listener after returning from another tab.
        // onDestroyView() detached it to prevent callbacks to destroyed Views,
        // but the SSH connection stays alive across tab switches.
        if (sshClient != null && isSshConnected && !viewDestroyed) {
            sshClient.setListener(createSshListener());
        }
        updateConnectionState();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Re-inflate layout to switch between portrait and landscape layouts.
        // MainActivity uses configChanges="orientation" so the Activity
        // is not recreated; only onConfigurationChanged is called.
        reInflateLayout();
        // Notify remote PTY of new terminal size after rotation.
        if (sshClient != null && isSshConnected && terminalSession != null) {
            mainHandler.postDelayed(() -> {
                if (sshClient != null && isSshConnected && terminalSession != null) {
                    sshClient.resizeTerminal(terminalSession.getColumns(), terminalSession.getRows());
                }
            }, 300);  // Wait for layout to complete and onSizeChanged() to update dimensions
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("custom_keyboard_visible", customKeyboardVisible);
        outState.putString("terminal_submode", currentSubmode.name());
        if (terminalComposeEditor != null) {
            String composeText = terminalComposeEditor.getText().toString();
            if (!composeText.isEmpty()) {
                outState.putString("terminal_compose_text", composeText);
            }
        }
    }

    @Override
    public void onDestroyView() {
        // 1. Set guard flag FIRST to prevent background callbacks from accessing Views
        viewDestroyed = true;

        // 2. Cancel all Handler callbacks to prevent accessing destroyed Views
        mainHandler.removeCallbacksAndMessages(null);

        // 3. Detach SshClient listener so background read thread doesn't push data
        //    to a destroyed terminalView. SSH connection stays alive across tab switches.
        if (sshClient != null) {
            sshClient.setListener(null);
        }

        // 4. Clean up keyboard transport (keyboard is owned by this fragment)
        teardownTerminalKeyboard();

        // 5. Clear all View references to prevent memory leaks
        rootView = null;
        terminalView = null;
        terminalKeyboardSlot = null;
        terminalImeHost = null;
        terminalKeyboardView = null;
        terminalKeyboardViewLeft = null;
        terminalKeyboardViewRight = null;
        terminalSplitTopLeft = null;
        terminalSplitTopRight = null;
        terminalFullscreenKeyboardView = null;
        terminalFullscreenTransport = null;
        connectBtn = null;
        transportBtn = null;
        statusText = null;
        hostLabel = null;
        connectionOverlay = null;
        mainActivity = null;
        terminalTabCompose = null;
        terminalComposeContainer = null;
        terminalComposeEditor = null;
        terminalComposeClearBtn = null;
        terminalComposeLibraryBtn = null;
        terminalComposeSaveBtn = null;
        terminalComposeSendBtn = null;
        terminalComposeShortcutStripWrap = null;
        terminalComposeShortcutStrip = null;

        super.onDestroyView();
    }

    // ── Submode switching (Keyboard/Compose) ──────────────────────────────────

    private void switchSubmode(TerminalSubmode next) {
        if (currentSubmode == next) return;
        currentSubmode = next;

        if (terminalTabKeyboard != null) terminalTabKeyboard.setSelected(next == TerminalSubmode.KEYBOARD);
        if (terminalTabCompose != null) terminalTabCompose.setSelected(next == TerminalSubmode.COMPOSE);

        if (next == TerminalSubmode.KEYBOARD) {
            if (terminalComposeContainer != null) terminalComposeContainer.setVisibility(View.GONE);
            if (terminalComposeShortcutStripWrap != null) terminalComposeShortcutStripWrap.setVisibility(View.GONE);
            hideTerminalComposeIme();
            if (customKeyboardVisible && terminalKeyboardSlot != null) {
                terminalKeyboardSlot.setVisibility(View.VISIBLE);
            }
        } else {
            if (terminalKeyboardSlot != null) terminalKeyboardSlot.setVisibility(View.GONE);
            hideCustomKeyboard();
            if (terminalComposeContainer != null) terminalComposeContainer.setVisibility(View.VISIBLE);
            if (terminalComposeShortcutStripWrap != null) {
                terminalComposeShortcutStripWrap.setVisibility(View.VISIBLE);
                // Set shortcuts strip only mode for smaller key height (same as KM Pro compose)
                if (terminalComposeShortcutStrip != null) {
                    terminalComposeShortcutStrip.setShortcutsStripOnly(true);
                    terminalComposeShortcutStrip.reloadForCurrentOrientation();
                }
            }
            showTerminalComposeIme();
        }
    }

    private void showTerminalComposeIme() {
        if (terminalComposeEditor == null || !isAdded()) return;
        terminalComposeEditor.requestFocus();
        InputMethodManager imm = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) terminalComposeEditor.post(() -> imm.showSoftInput(terminalComposeEditor, InputMethodManager.SHOW_IMPLICIT));
    }

    private void hideTerminalComposeIme() {
        if (terminalComposeEditor == null) return;
        InputMethodManager imm = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(terminalComposeEditor.getWindowToken(), 0);
        terminalComposeEditor.clearFocus();
    }

    private void sendComposeToTerminal() {
        if (terminalSession == null || terminalComposeEditor == null) return;
        String text = terminalComposeEditor.getText().toString();
        if (text.isEmpty()) {
            if (isAdded()) Toast.makeText(getContext(), R.string.terminal_compose_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        terminalSession.onKeyInput(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        terminalComposeEditor.setText("");
        if (isAdded()) Toast.makeText(getContext(), R.string.terminal_compose_sent, Toast.LENGTH_SHORT).show();
    }

    private void clearComposeEditor() {
        if (terminalComposeEditor != null) terminalComposeEditor.setText("");
    }

    private void showComposeLibraryComingSoon() {
        if (isAdded()) Toast.makeText(getContext(), R.string.terminal_compose_library_coming_soon, Toast.LENGTH_SHORT).show();
    }
}
