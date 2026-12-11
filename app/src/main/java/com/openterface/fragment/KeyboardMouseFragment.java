package com.openterface.fragment;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.view.Display;
import android.view.LayoutInflater;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.openterface.keymod.ConnectionManager;
import com.openterface.keymod.MainActivity;
import com.openterface.keymod.R;
import com.openterface.keymod.ThemeManager;
import com.openterface.keymod.util.DisplayCompat;
import com.openterface.keymod.basic.KmBasicHoldLockController;
import com.openterface.keymod.fragments.KeyboardMouseSettingsFragment;
import com.openterface.keymod.prefs.KmBasicSubmodePrefs;
import com.hoho.android.usbserial.driver.UsbSerialPort;

/**
 * Standard &quot;Keyboard &amp; Mouse&quot; mode: KM Basic full-screen sub-modes (keyboard, numpad,
 * touchpad; Basic preferences open from the setup icon in the chrome strip). Compose &amp; Send is
 * Keyboard &amp; Mouse Pro only ({@link CompositeFragment}).
 */
public final class KeyboardMouseFragment extends Fragment {

    public static final String EXTRA_INITIAL_SUBMODE = "kb_mouse_initial_submode";

    private static final String ARG_INITIAL_SUBMODE = "initial_submode";
    private static final String STATE_SUBMODE = "state_submode";

    public static final String SUBMODE_KEYBOARD = "keyboard";
    public static final String SUBMODE_NUMPAD = "numpad";
    public static final String SUBMODE_TOUCHPAD = "touchpad";
    /** Legacy intents / saved state only; KM Basic no longer hosts this submode. */
    public static final String SUBMODE_COMPOSE = "compose";
    public static final String SUBMODE_SETTINGS = "settings";

    public UsbSerialPort port;

    private String currentSubmode = SUBMODE_KEYBOARD;

    @Nullable private ImageButton chromeMenu;
    @Nullable private TextView tabKeyboard;
    @Nullable private TextView tabTouch;
    @Nullable private TextView tabNum;
    @Nullable private ImageButton chromeSetup;
    @Nullable private ImageButton chromeModeGuide;
    @Nullable private ImageButton chromeTargetOs;
    @Nullable private ImageView chromeConnectionIcon;
    @Nullable private LinearLayout chromeConnectionWrap;
    @Nullable private View kbMouseHost;

    /** Session-scoped modifier / mouse-button locks for KM Basic sub-modes. */
    private final KmBasicHoldLockController holdLockController = new KmBasicHoldLockController();

    /**
     * Touchpad: allow only normal and reverse portrait. {@link
     * ActivityInfo#SCREEN_ORIENTATION_SENSOR_PORTRAIT} often omits upside-down; {@link
     * ActivityInfo#SCREEN_ORIENTATION_FULL_SENSOR} allows landscape, which we avoid by driving {@link
     * ActivityInfo#SCREEN_ORIENTATION_PORTRAIT} / {@link ActivityInfo#SCREEN_ORIENTATION_REVERSE_PORTRAIT}
     * from the orientation sensor.
     */
    @Nullable
    private OrientationEventListener portraitPairOrientationListener;

    /** Last {@link Activity#setRequestedOrientation} applied for portrait-pair submodes; {@link Integer#MIN_VALUE} = none. */
    private int lastPortraitPairLock = Integer.MIN_VALUE;

    private final MainActivity.OnTargetOsChangeListener basicOsListener =
            os -> {
                refreshBasicEmbeddedChrome();
                notifyKeyboardBodyIfShown();
            };

    public KmBasicHoldLockController getHoldLockController() {
        return holdLockController;
    }

    public static KeyboardMouseFragment newInstance(UsbSerialPort port, @Nullable String initialSubmode) {
        KeyboardMouseFragment f = new KeyboardMouseFragment();
        f.port = port;
        Bundle args = new Bundle();
        if (initialSubmode != null) {
            args.putString(ARG_INITIAL_SUBMODE, initialSubmode);
        }
        f.setArguments(args);
        return f;
    }

    /**
     * KM Basic no longer exposes Compose &amp; Send; map legacy {@link #SUBMODE_COMPOSE} requests to
     * keyboard.
     */
    @Nullable
    public static String normalizeKmBasicSubmode(@Nullable String submode) {
        if (SUBMODE_COMPOSE.equals(submode)) {
            return SUBMODE_KEYBOARD;
        }
        return submode;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            currentSubmode =
                    normalizeKmBasicSubmode(
                            savedInstanceState.getString(STATE_SUBMODE, SUBMODE_KEYBOARD));
        } else {
            Bundle args = getArguments();
            if (args != null && args.containsKey(ARG_INITIAL_SUBMODE)) {
                String s = normalizeKmBasicSubmode(args.getString(ARG_INITIAL_SUBMODE));
                if (s != null && isKnownSubmode(s)) {
                    currentSubmode = s;
                }
            } else {
                // No explicit initial submode: restore the user's last-selected submode from prefs
                // (defaults to "touchpad" on first launch) instead of the field default "keyboard",
                // which would otherwise overwrite the prefs in onViewCreated → showSubmode.
                Context ctx = getContext();
                if (ctx != null) {
                    currentSubmode = KmBasicSubmodePrefs.getSubmode(ctx);
                }
            }
        }
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_keyboard_mouse, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        applyKmBasicRootLandscapeSafeInsets(view);
        kbMouseHost = view.findViewById(R.id.kb_mouse_host);
        View chromeInset = view.findViewById(R.id.km_basic_chrome_inset_container);
        applyKmBasicChromeTopInset(chromeInset);
        wireChrome(view);
        showSubmode(currentSubmode);
    }

    /**
     * In landscape, side system bars and cutouts are applied <strong>once</strong> on this host root
     * ({@code max(navigationBars, displayCutout)} on each horizontal axis), matching {@link
     * com.openterface.fragment.BasicComposeFragment#setupBasicComposeImeInsets}. Sub-fragments keep
     * only the fixed {@code basic_keyboard_content_inset} dimens horizontally so we do not stack the
     * same nav/cutout inset again on the keyboard / touchpad / numpad (which produced a dead band /
     * black strip on some phones in landscape).
     */
    private void applyKmBasicRootLandscapeSafeInsets(@NonNull View kbMouseRoot) {
        final int baseStart = ViewCompat.getPaddingStart(kbMouseRoot);
        final int baseTop = kbMouseRoot.getPaddingTop();
        final int baseEnd = ViewCompat.getPaddingEnd(kbMouseRoot);
        final int baseBottom = kbMouseRoot.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(
                kbMouseRoot,
                (v, windowInsets) -> {
                    boolean landscape =
                            v.getResources().getConfiguration().orientation
                                    == Configuration.ORIENTATION_LANDSCAPE;
                    int padStart = baseStart;
                    int padEnd = baseEnd;
                    if (landscape) {
                        Insets bars =
                                windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars());
                        Insets cut =
                                windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout());
                        padStart = baseStart + Math.max(bars.left, cut.left);
                        padEnd = baseEnd + Math.max(bars.right, cut.right);
                    }
                    ViewCompat.setPaddingRelative(v, padStart, baseTop, padEnd, baseBottom);
                    return windowInsets;
                });
        ViewCompat.requestApplyInsets(kbMouseRoot);
    }

    /**
     * Adds top padding only to the tab chrome strip (not the whole KM Basic host), using status-bar
     * insets. Scoped this way so we do not shrink the keyboard area or affect other activities.
     * Avoids merging displayCutout into top (can over-pad on some devices when combined with
     * statusBars).
     *
     * <p>Landscape horizontal clearing of side system bars lives on {@link
     * #applyKmBasicRootLandscapeSafeInsets(View)} so chrome and body share one inset; do not add
     * duplicate end padding here.
     */
    private void applyKmBasicChromeTopInset(@Nullable View chromeInsetContainer) {
        if (chromeInsetContainer == null) {
            return;
        }
        final int baseStart = ViewCompat.getPaddingStart(chromeInsetContainer);
        final int baseTop = chromeInsetContainer.getPaddingTop();
        final int baseEnd = ViewCompat.getPaddingEnd(chromeInsetContainer);
        final int baseBottom = chromeInsetContainer.getPaddingBottom();
        final int minTop =
                getResources().getDimensionPixelSize(R.dimen.km_basic_chrome_min_top_padding);

        ViewCompat.setOnApplyWindowInsetsListener(
                chromeInsetContainer,
                (v, windowInsets) -> {
                    int statusTop =
                            windowInsets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
                    int topPad = baseTop + (statusTop > 0 ? statusTop : minTop);
                    ViewCompat.setPaddingRelative(v, baseStart, topPad, baseEnd, baseBottom);
                    return windowInsets;
                });
        ViewCompat.requestApplyInsets(chromeInsetContainer);
    }

    @Override
    public void onResume() {
        super.onResume();
        applyOrientationForCurrentSubmode();
        updateKbMouseHostVisibilityForCurrentState();
        MainActivity ma = mainActivity();
        if (ma != null) {
            ma.addOsChangeListener(basicOsListener);
        }
        refreshBasicEmbeddedChrome();
        notifyKeyboardBodyIfShown();
    }

    @Override
    public void onPause() {
        disablePortraitPairOrientationListener();
        if (getActivity() != null) {
            getActivity().setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
        }
        MainActivity ma = mainActivity();
        if (ma != null) {
            ma.removeOsChangeListener(basicOsListener);
        }
        super.onPause();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        View root = getView();
        if (root != null) {
            ViewCompat.requestApplyInsets(root);
        }
        updateKbMouseHostVisibilityForCurrentState();
        refreshBasicEmbeddedChrome();
        notifyKeyboardBodyIfShown();
    }

    /**
     * Full-width PC keyboard is only practical in landscape. Touchpad allows only the two portrait
     * directions (see portrait-pair listener). Numpad and settings follow full rotation.
     */
    private void applyOrientationForCurrentSubmode() {
        Activity activity = getActivity();
        if (activity == null) {
            return;
        }
        if (SUBMODE_KEYBOARD.equals(currentSubmode)) {
            disablePortraitPairOrientationListener();
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        } else if (isPortraitPairLockedSubmode()) {
            ensurePortraitPairOrientationListenerEnabled();
        } else {
            disablePortraitPairOrientationListener();
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
        }
    }

    private boolean isPortraitPairLockedSubmode() {
        return SUBMODE_TOUCHPAD.equals(currentSubmode);
    }

    private void disablePortraitPairOrientationListener() {
        if (portraitPairOrientationListener != null) {
            portraitPairOrientationListener.disable();
        }
        lastPortraitPairLock = Integer.MIN_VALUE;
    }

    private void ensurePortraitPairOrientationListenerEnabled() {
        Activity activity = getActivity();
        if (activity == null || !isPortraitPairLockedSubmode()) {
            return;
        }
        if (portraitPairOrientationListener == null) {
            portraitPairOrientationListener =
                    new OrientationEventListener(
                            activity.getApplicationContext(), SensorManager.SENSOR_DELAY_NORMAL) {
                        @Override
                        public void onOrientationChanged(int orientation) {
                            Activity a = getActivity();
                            if (!isAdded() || a == null || !isPortraitPairLockedSubmode()) {
                                return;
                            }
                            updatePortraitPairLockFromSensorDegrees(orientation);
                        }
                    };
        }
        if (!portraitPairOrientationListener.canDetectOrientation()) {
            lastPortraitPairLock = Integer.MIN_VALUE;
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
            return;
        }
        syncPortraitPairLockFromDisplayRotation();
        portraitPairOrientationListener.enable();
    }

    private void syncPortraitPairLockFromDisplayRotation() {
        Activity activity = getActivity();
        if (activity == null || !isPortraitPairLockedSubmode()) {
            return;
        }
        int lock;
        switch (DisplayCompat.getRotation(activity)) {
            case Surface.ROTATION_180:
                lock = ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT;
                break;
            case Surface.ROTATION_0:
            case Surface.ROTATION_90:
            case Surface.ROTATION_270:
            default:
                lock = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
                break;
        }
        applyPortraitPairLockIfChanged(activity, lock);
    }

    private void updatePortraitPairLockFromSensorDegrees(int orientationDegrees) {
        if (orientationDegrees == OrientationEventListener.ORIENTATION_UNKNOWN) {
            return;
        }
        Activity activity = getActivity();
        if (activity == null || !isPortraitPairLockedSubmode()) {
            return;
        }
        int lock;
        if (orientationDegrees >= 315 || orientationDegrees < 45) {
            lock = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        } else if (orientationDegrees >= 135 && orientationDegrees < 225) {
            lock = ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT;
        } else {
            // Device held in a landscape band: keep UI in default portrait (never landscape).
            lock = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        }
        applyPortraitPairLockIfChanged(activity, lock);
    }

    private void applyPortraitPairLockIfChanged(@NonNull Activity activity, int lock) {
        if (lock == lastPortraitPairLock) {
            return;
        }
        lastPortraitPairLock = lock;
        activity.setRequestedOrientation(lock);
    }

    private void wireChrome(@NonNull View root) {
        chromeMenu = root.findViewById(R.id.basic_km_menu_button);
        tabKeyboard = root.findViewById(R.id.basic_km_tab_keyboard);
        tabTouch = root.findViewById(R.id.basic_km_tab_touchpad);
        tabNum = root.findViewById(R.id.basic_km_tab_numpad);
        chromeSetup = root.findViewById(R.id.basic_km_setup_button);
        chromeModeGuide = root.findViewById(R.id.basic_km_mode_guide);
        chromeTargetOs = root.findViewById(R.id.basic_km_target_os);
        chromeConnectionWrap = root.findViewById(R.id.basic_km_connection);
        chromeConnectionIcon = root.findViewById(R.id.basic_km_connection_icon);

        if (chromeMenu != null) {
            chromeMenu.setOnClickListener(
                    v -> {
                        MainActivity ma = mainActivity();
                        if (ma != null) {
                            ma.openDrawerForBasic();
                        }
                    });
        }
        if (tabKeyboard != null) {
            tabKeyboard.setOnClickListener(v -> requestSubmode(SUBMODE_KEYBOARD));
        }
        if (tabTouch != null) {
            tabTouch.setOnClickListener(v -> requestSubmode(SUBMODE_TOUCHPAD));
        }
        if (tabNum != null) {
            tabNum.setOnClickListener(v -> requestSubmode(SUBMODE_NUMPAD));
        }
        if (chromeSetup != null) {
            chromeSetup.setOnClickListener(v -> requestSubmode(SUBMODE_SETTINGS));
        }
        if (chromeModeGuide != null) {
            chromeModeGuide.setOnClickListener(
                    v -> {
                        MainActivity ma = mainActivity();
                        if (ma != null) {
                            ma.openModeGuideFromEmbeddedChrome();
                        }
                    });
        }
        if (chromeTargetOs != null) {
            chromeTargetOs.setOnClickListener(
                    v -> {
                        MainActivity ma = mainActivity();
                        if (ma != null) {
                            ma.showTargetOsPickerDialogFromBasic();
                        }
                    });
        }
        if (chromeConnectionWrap != null) {
            chromeConnectionWrap.setOnClickListener(
                    v -> {
                        MainActivity ma = mainActivity();
                        if (ma != null) {
                            ma.showConnectionDialogFromBasic();
                        }
                    });
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_SUBMODE, currentSubmode);
    }

    @Override
    public void onDestroy() {
        MainActivity ma = mainActivity();
        if (ma != null) {
            holdLockController.clearAllAndReleaseHid(
                    port, ma.getBluetoothService(), ma.isBluetoothServiceBound());
        } else {
            holdLockController.clearAllAndReleaseHid(null, null, false);
        }
        super.onDestroy();
    }

    /** Called from {@link com.openterface.keymod.MainActivity} when the serial port changes. */
    public void onPortChanged(UsbSerialPort newPort) {
        MainActivity ma = mainActivity();
        UsbSerialPort oldPort = port;
        if (newPort == null && ma != null && holdLockController.hasAnyLock()) {
            holdLockController.clearAllAndReleaseHid(
                    oldPort, ma.getBluetoothService(), ma.isBluetoothServiceBound());
        }
        port = newPort;
        Fragment child = getChildFragmentManager().findFragmentById(R.id.kb_mouse_host);
        if (child instanceof BasicKeyboardFragment) {
            ((BasicKeyboardFragment) child).onHostPortChanged(newPort);
        } else if (child instanceof BasicNumPadFragment) {
            ((BasicNumPadFragment) child).onHostPortChanged(newPort);
        } else if (child instanceof BasicTouchpadFragment) {
            ((BasicTouchpadFragment) child).onHostPortChanged(newPort);
        }
        refreshBasicEmbeddedChrome();
        notifyKeyboardBodyIfShown();
    }

    public void requestSubmode(@NonNull String submode) {
        showSubmode(submode);
    }

    /**
     * Switch submode for guide/tutorial purposes WITHOUT persisting to prefs.
     * The user's actual preference stays intact, so after the tutorial ends
     * the previously selected submode is still remembered.
     */
    public void requestSubmodeForGuide(@NonNull String submode) {
        showSubmode(submode, false);
    }

    @NonNull
    public String getCurrentSubmodePublic() {
        return currentSubmode;
    }

    public void refreshBasicEmbeddedChrome() {
        MainActivity ma = mainActivity();
        if (ma == null) {
            return;
        }
        if (chromeTargetOs != null) {
            ma.applyBasicTargetOsIcon(chromeTargetOs);
        }
        ConnectionManager cm = ma.getConnectionManager();
        if (cm != null && chromeConnectionIcon != null) {
            ma.applyBasicConnectionIcon(
                    chromeConnectionIcon, cm.getCurrentConnectionType(), cm.getCurrentConnectionState());
        }
        updateTabSelection();
    }

    private void updateTabSelection() {
        if (tabKeyboard != null) {
            tabKeyboard.setSelected(SUBMODE_KEYBOARD.equals(currentSubmode));
        }
        if (tabTouch != null) {
            tabTouch.setSelected(SUBMODE_TOUCHPAD.equals(currentSubmode));
        }
        if (tabNum != null) {
            tabNum.setSelected(SUBMODE_NUMPAD.equals(currentSubmode));
        }
        if (chromeSetup != null) {
            boolean settings = SUBMODE_SETTINGS.equals(currentSubmode);
            chromeSetup.setSelected(settings);
            int tint =
                    settings
                            ? ThemeManager.getColorPrimary(chromeSetup.getContext())
                            : ContextCompat.getColor(chromeSetup.getContext(), R.color.text_secondary);
            chromeSetup.setImageTintList(ColorStateList.valueOf(tint));
        }
    }

    private void notifyKeyboardBodyIfShown() {
        Fragment child = getChildFragmentManager().findFragmentById(R.id.kb_mouse_host);
        if (child instanceof BasicKeyboardFragment) {
            ((BasicKeyboardFragment) child).bindKeyboard();
        }
    }

    private void showSubmode(@NonNull String submode) {
        showSubmode(submode, true);
    }

    private void showSubmode(@NonNull String submode, boolean persist) {
        submode = normalizeKmBasicSubmode(submode);
        if (!isKnownSubmode(submode)) {
            submode = SUBMODE_KEYBOARD;
        }
        currentSubmode = submode;
        // Persist the submode so switching away and back restores the user's choice.
        // Skip "settings" because it's an overlay, not a real tab (keyboard/touchpad/numpad).
        if (!SUBMODE_SETTINGS.equals(submode) && persist) {
            KmBasicSubmodePrefs.setSubmode(requireContext(), submode);
        }
        applyOrientationForCurrentSubmode();
        updateKbMouseHostVisibilityForCurrentState();
        Fragment f = buildChildForSubmode(submode);
        FragmentTransaction tx = getChildFragmentManager().beginTransaction();
        tx.replace(R.id.kb_mouse_host, f);
        tx.runOnCommit(
                () -> {
                    if (!isAdded()) {
                        return;
                    }
                    notifyKeyboardBodyIfShown();
                });
        if (getChildFragmentManager().isStateSaved()) {
            tx.commitAllowingStateLoss();
        } else {
            tx.commit();
        }
        refreshBasicEmbeddedChrome();
    }

    /**
     * Avoids one squeezed portrait layout pass of the full PC keyboard: when the keyboard submode
     * is active but the device is still portrait (before {@link #applyOrientationForCurrentSubmode}
     * takes effect), the host stays {@link View#GONE} until {@link #onConfigurationChanged} runs in
     * landscape.
     */
    private void updateKbMouseHostVisibilityForCurrentState() {
        if (kbMouseHost == null) {
            return;
        }
        if (!SUBMODE_KEYBOARD.equals(currentSubmode)) {
            kbMouseHost.setVisibility(View.VISIBLE);
            return;
        }
        int o = getResources().getConfiguration().orientation;
        kbMouseHost.setVisibility(o == Configuration.ORIENTATION_PORTRAIT ? View.GONE : View.VISIBLE);
    }

    @NonNull
    private Fragment buildChildForSubmode(@NonNull String submode) {
        switch (submode) {
            case SUBMODE_KEYBOARD:
                return BasicKeyboardFragment.instantiateWithPort(port);
            case SUBMODE_NUMPAD:
                return BasicNumPadFragment.instantiateWithPort(port);
            case SUBMODE_TOUCHPAD:
                return BasicTouchpadFragment.instantiateWithPort(port);
            case SUBMODE_SETTINGS:
                return new KeyboardMouseSettingsFragment();
            default:
                return BasicKeyboardFragment.instantiateWithPort(port);
        }
    }

    private static boolean isKnownSubmode(@Nullable String s) {
        return SUBMODE_KEYBOARD.equals(s)
                || SUBMODE_NUMPAD.equals(s)
                || SUBMODE_TOUCHPAD.equals(s)
                || SUBMODE_SETTINGS.equals(s);
    }

    @Nullable
    private MainActivity mainActivity() {
        if (getActivity() instanceof MainActivity) {
            return (MainActivity) getActivity();
        }
        return null;
    }
}
