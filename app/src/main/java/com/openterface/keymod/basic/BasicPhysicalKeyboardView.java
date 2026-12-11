package com.openterface.keymod.basic;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.ArrayMap;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import com.openterface.keymod.MainActivity;
import com.openterface.keymod.R;
import com.openterface.keymod.hid.HostKeyboardLockLeds;
import com.openterface.keymod.hid.KeyboardHidTransport;
import com.openterface.keymod.keyboard.BasicKeyboardLayout;
import com.openterface.keymod.keyboard.BasicKeyboardLayoutManager;
import com.openterface.keymod.keyboard.KeyBinding;
import com.openterface.keymod.keyboard.KeyCapInfo;
import com.openterface.target.CH9329MSKBMap;
import com.hoho.android.usbserial.driver.UsbSerialPort;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * KM Basic physical-style keyboard (F-row, QWERTY, modifiers). No shortcut strip.
 */
public class BasicPhysicalKeyboardView extends LinearLayout {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final BasicKeyPreview keyPreview = new BasicKeyPreview();
    @Nullable
    private MainActivity mainActivity;
    @Nullable
    private UsbSerialPort port;

    /**
     * Sticky mode: latched modifier bits (USB HID boot keyboard modifier byte). Left: Ctrl 0x01,
     * Shift 0x02, Alt 0x04, Win 0x08; right: CtrlR 0x10, ShiftR 0x20, AltR 0x40, WinR 0x80. Momentary
     * taps use usages 0xE0–0xE7 in the key slot via {@link #tapModifierMomentary(int)}.
     */
    private int stickyModMask;
    private boolean capsLock;

    /** Cached from SharedPreferences at bind() start — avoids per-key SP reads during rebuild. */
    private boolean longPressHoldMode;

    /**
     * Layout that was last built by {@link #bind}. When the layout and target OS are unchanged, we
     * skip the expensive rebuild (removeAllViews + 6× addRowXxx + inflateKey per key) and only
     * refresh modifier visuals.
     */
    @Nullable private BasicKeyboardLayout lastBuiltLayout;
    /** Target OS ("macos"/"windows"/etc.) of the last build — bottom row depends on it. */
    @Nullable private String lastBuiltTargetOs;

    @Nullable
    private View shiftKeyLeft;
    @Nullable
    private View shiftKeyRight;
    @Nullable
    private View capsKeyView;
    /** UK L-shaped Enter key parts (reserved for future modifier visual refresh). */
    private View enterKeyTopView;
    private View enterKeyBottomView;

    private final HostKeyboardLockLeds.Listener hostKeyboardLockListener =
            (numLock, hostCaps, scrollLock) -> {
                if (!hostCapsKnown()) {
                    // Host LED state was cleared (disconnect): drop the local Caps estimate too, so the
                    // next connection does not inherit the previous host's Caps Lock.
                    capsLock = false;
                }
                refreshModifierVisuals();
            };

    private final List<View> ctrlModifierKeys = new ArrayList<>(2);
    private final List<View> altModifierKeys = new ArrayList<>(2);
    private final List<View> winModifierKeys = new ArrayList<>(2);

    /** CH9329 extended keyboard codes (same as Pro momentary modifiers). */
    private static final int HID_EXT_LCTRL = 0xE0;
    private static final int HID_EXT_LSHIFT = 0xE1;
    private static final int HID_EXT_LALT = 0xE2;
    private static final int HID_EXT_LGUI = 0xE3;
    private static final int HID_EXT_RCTRL = 0xE4;
    private static final int HID_EXT_RSHIFT = 0xE5;
    private static final int HID_EXT_RALT = 0xE6;
    private static final int HID_EXT_RGUI = 0xE7;

    /**
     * Per–modifier-key view: boot modifier byte bits for each finger that completed chord long-press
     * and has not released (multi-touch chord). OR of all values is the effective chord mask.
     */
    private final ArrayMap<View, Integer> chordSustainBootByView = new ArrayMap<>();
    private View chordLongPressAnchor;
    private int chordLongPressPendingMask;
    /** Extended HID code for the modifier key being chord-held (for fallback send). */
    private int chordActiveExtKey;
    /** True after we sent a sustained modifier-down to the host (needs release on UP / clear). */
    private boolean chordHostHoldSent;
    private final Runnable chordLongPressRunnable = this::onChordLongPressThreshold;
    private final Runnable physicalKeyReleaseRunnable = this::runPhysicalKeyRelease;
    private final Runnable macCapsDelayedReleaseRunnable =
            () -> {
                runPhysicalKeyRelease();
                refreshModifierVisuals();
            };

    /**
     * macOS distinguishes Caps tap (input-source / Chinese-English toggle) vs long-press (Caps Lock) by hold time.
     * Hold slightly above the host threshold so long-press reliably engages Caps Lock.
     */
    private static final long MAC_CAPS_LONG_PRESS_MS = 500L;
    private static final long MAC_CAPS_MIN_TAP_HOLD_MS = 30L;
    @Nullable private KmBasicHoldLockController kmBasicHoldLockController;
    @Nullable private BasicHoldLockPopup activeHoldLockPopup;
    private final Runnable holdLockPopupRunnable = this::onHoldLockPopupTimeout;
    @Nullable private View holdLockPopupAnchorView;
    /**
     * True from modifier ACTION_DOWN until UP/CANCEL/dismiss for hold-lock. Do not rely on {@link
     * View#isPressed()} at the 1s timeout — many key surfaces clear pressed during chord sustain.
     */
    private boolean holdLockFingerDown;
    /**
     * Latest raw finger position while waiting for / using the hold-lock popup. The popup uses this
     * as gesture origin (not ACTION_DOWN) so a ~1s press does not consume the vertical budget and
     * “swipe up toward the lock” is measured from where the finger was when the lock appeared.
     */
    private float holdLockGestureRawX;
    private float holdLockGestureRawY;
    private int holdLockPendingModMask;
    private final KmBasicHoldLockController.Listener kmBasicHoldLockListener =
            controller -> {
                if (isAttachedToWindow()) {
                    refreshModifierVisuals();
                }
            };

    private final SharedPreferences.OnSharedPreferenceChangeListener kmBasicPrefListener =
            (sharedPreferences, key) -> {
                if (KmBasicKeyboardPrefs.PREF_LONG_PRESS_BEHAVIOR.equals(key)) {
                    MainActivity ma = mainActivity;
                    if (ma != null && isAttachedToWindow()) {
                        bind(ma, port);
                    }
                    return;
                }
                if (!KmBasicKeyboardPrefs.PREF_KEY.equals(key)) {
                    return;
                }
                stickyModMask = 0;
                capsLock = false;
                MainActivity ma = mainActivity;
                if (ma != null && isAttachedToWindow()) {
                    bind(ma, port);
                }
            };

    private final BasicKeyboardLayoutManager.OnLayoutChangedListener layoutChangedListener =
            newLayout -> {
                MainActivity ma = mainActivity;
                if (ma != null && isAttachedToWindow()) {
                    bind(ma, port);
                }
            };

    public BasicPhysicalKeyboardView(Context context) {
        super(context);
        init();
    }

    public BasicPhysicalKeyboardView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public BasicPhysicalKeyboardView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setOrientation(VERTICAL);
        setBaselineAligned(false);
        if (!isInEditMode()) {
            setSaveEnabled(false);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!isInEditMode()) {
            PreferenceManager.getDefaultSharedPreferences(getContext())
                    .registerOnSharedPreferenceChangeListener(kmBasicPrefListener);
            HostKeyboardLockLeds.get().addListener(hostKeyboardLockListener);
            BasicKeyboardLayoutManager.get(getContext()).addLayoutChangedListener(layoutChangedListener);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (!isInEditMode()) {
            HostKeyboardLockLeds.get().removeListener(hostKeyboardLockListener);
            PreferenceManager.getDefaultSharedPreferences(getContext())
                    .unregisterOnSharedPreferenceChangeListener(kmBasicPrefListener);
            BasicKeyboardLayoutManager.get(getContext()).removeLayoutChangedListener(layoutChangedListener);
        }
        super.onDetachedFromWindow();
    }

    public void bind(@Nullable MainActivity activity, @Nullable UsbSerialPort usbPort) {
        keyPreview.dismiss();
        handler.removeCallbacks(chordLongPressRunnable);
        handler.removeCallbacks(holdLockPopupRunnable);
        dismissHoldLockPopup();
        handler.removeCallbacks(physicalKeyReleaseRunnable);
        clearChordHoldState();
        // Cache preference once before rebuilding ~80 keys — avoids repeated SharedPreferences I/O
        longPressHoldMode = KmBasicKeyboardPrefs.isLongPressSustainedHoldMode(getContext());
        mainActivity = activity;
        port = usbPort;

        // Skip expensive rebuild if the layout and target OS haven't changed (submode switch,
        // orientation change, or onResume). The existing view tree and modifier references remain
        // valid.
        BasicKeyboardLayout currentLayout =
                BasicKeyboardLayoutManager.get(getContext()).getCurrentLayout();
        String currentTargetOs =
                activity != null ? activity.getTargetOs().toLowerCase(Locale.US) : "";
        if (currentLayout == lastBuiltLayout
                && currentTargetOs.equals(lastBuiltTargetOs)
                && getChildCount() > 0
                && activity != null) {
            refreshModifierVisuals();
            return;
        }

        // Layout or target OS changed (or first build): tear down and rebuild the entire keyboard.
        shiftKeyLeft = null;
        shiftKeyRight = null;
        capsKeyView = null;
        enterKeyTopView = null;
        enterKeyBottomView = null;
        ctrlModifierKeys.clear();
        altModifierKeys.clear();
        winModifierKeys.clear();
        removeAllViews();
        if (activity == null) {
            return;
        }
        addRowEscF();
        addRowNumbers();
        addRowQwerty1();
        addRowQwerty2();
        addRowQwerty3();
        addRowBottom();
        addLShapeEnterKey(); // Add L-shaped Enter key that spans Row 1 and Row 2
        lastBuiltLayout = currentLayout;
        lastBuiltTargetOs = currentTargetOs;
        refreshModifierVisuals();
    }

    private boolean isMomentaryChordMode() {
        return KmBasicKeyboardPrefs.isMomentaryChordMode(getContext());
    }

    private void clearChordHoldState() {
        handler.removeCallbacks(chordLongPressRunnable);
        handler.removeCallbacks(holdLockPopupRunnable);
        dismissHoldLockPopup();
        if (chordHostHoldSent || !chordSustainBootByView.isEmpty()) {
            MainActivity ma = mainActivity;
            if (ma != null) {
                KeyboardHidTransport.sendAllKeysReleased(
                        port, ma.getBluetoothService(), ma.isBluetoothServiceBound());
                reassertLockedKeyboardAfterAllKeysReleased();
            }
        }
        chordHostHoldSent = false;
        chordSustainBootByView.clear();
        chordLongPressAnchor = null;
    }

    private void onChordLongPressThreshold() {
        if (chordLongPressAnchor == null) {
            return;
        }
        View anchor = chordLongPressAnchor;
        int contrib = bootMaskForChordFinger(chordLongPressPendingMask, chordActiveExtKey);
        if (contrib == 0) {
            return;
        }
        chordSustainBootByView.put(anchor, contrib);
        if (KmBasicKeyboardPrefs.isChordSustainHidEnabled(getContext())) {
            MainActivity ma = mainActivity;
            if (ma != null) {
                int agg = chordSustainAggregateBootMaskOr0();
                if (agg != 0) {
                    KeyboardHidTransport.sendKeyReport(
                            port,
                            ma.getBluetoothService(),
                            ma.isBluetoothServiceBound(),
                            mergedChordSustainModifierBootMask(),
                            0);
                } else {
                    KeyboardHidTransport.sendKeyReport(
                            port,
                            ma.getBluetoothService(),
                            ma.isBluetoothServiceBound(),
                            lockedModsOr0(),
                            chordActiveExtKey);
                }
                chordHostHoldSent = true;
            } else {
                chordHostHoldSent = false;
            }
        } else {
            chordHostHoldSent = false;
        }
        keyPreview.dismiss();
        refreshModifierVisuals();
    }

    private int shiftMaskBoth() {
        return parseMod("Shift") | parseMod("ShiftR");
    }

    /** True when either Shift side is active (sticky, locked, or chord-held). */
    private boolean stickyShiftLayer() {
        return ((stickyModMask | lockedModsOr0()) & shiftMaskBoth()) != 0;
    }

    /** Sticky latched shift, lock, or chord mode with Shift long-held. */
    private boolean shiftLayerActive() {
        if (isMomentaryChordMode()) {
            return ((chordSustainAggregateBootMaskOr0() | lockedModsOr0()) & shiftMaskBoth()) != 0;
        }
        return stickyShiftLayer();
    }

    private void tapModifierMomentary(int extendedKeyCode) {
        MainActivity ma = mainActivity;
        if (ma == null) {
            return;
        }
        KeyboardHidTransport.sendKeyReport(
                port,
                ma.getBluetoothService(),
                ma.isBluetoothServiceBound(),
                lockedModsOr0() | chordSustainAggregateBootMaskOr0(),
                extendedKeyCode);
        handler.postDelayed(
                () -> {
                    KeyboardHidTransport.sendAllKeysReleased(
                            port,
                            ma.getBluetoothService(),
                            ma.isBluetoothServiceBound());
                    reassertLockedKeyboardAfterAllKeysReleased();
                },
                30);
    }

    private void reassertLockedKeyboardAfterAllKeysReleased() {
        MainActivity ma = mainActivity;
        if (ma == null || kmBasicHoldLockController == null) {
            return;
        }
        kmBasicHoldLockController.reassertKeyboardModifiersIfNeeded(
                port, ma.getBluetoothService(), ma.isBluetoothServiceBound());
    }

    private void dismissHoldLockPopup() {
        if (activeHoldLockPopup != null) {
            activeHoldLockPopup.dismiss();
            activeHoldLockPopup = null;
        }
        holdLockPopupAnchorView = null;
        holdLockFingerDown = false;
    }

    private void onHoldLockPopupTimeout() {
        if (holdLockPopupAnchorView == null || !holdLockFingerDown) {
            return;
        }
        keyPreview.dismiss();
        activeHoldLockPopup = new BasicHoldLockPopup();
        activeHoldLockPopup.show(holdLockPopupAnchorView, holdLockGestureRawX, holdLockGestureRawY);
    }

    private void clearChordUiPreserveHostForLock() {
        handler.removeCallbacks(chordLongPressRunnable);
        handler.removeCallbacks(holdLockPopupRunnable);
        dismissHoldLockPopup();
        chordSustainBootByView.clear();
        chordHostHoldSent = false;
        chordLongPressAnchor = null;
    }

    public void setHoldLockController(@Nullable KmBasicHoldLockController controller) {
        if (kmBasicHoldLockController != null) {
            kmBasicHoldLockController.removeListener(kmBasicHoldLockListener);
        }
        kmBasicHoldLockController = controller;
        if (kmBasicHoldLockController != null) {
            kmBasicHoldLockController.addListener(kmBasicHoldLockListener);
        }
    }

    private View.OnTouchListener createChordModifierTouchListener(
            final int extendedKeyCode, final int holdModMask, final Supplier<String> previewText) {
        return (v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    handler.removeCallbacks(chordLongPressRunnable);
                    handler.removeCallbacks(holdLockPopupRunnable);
                    dismissHoldLockPopup();
                    v.setPressed(true);
                    BasicKeyFeedback.performKeyHaptic(v);
                    chordActiveExtKey = extendedKeyCode;
                    chordLongPressAnchor = v;
                    chordLongPressPendingMask = holdModMask;
                    holdLockPopupAnchorView = v;
                    holdLockFingerDown = true;
                    holdLockPendingModMask = holdModMask;
                    holdLockGestureRawX = event.getRawX();
                    holdLockGestureRawY = event.getRawY();
                    handler.postDelayed(
                            chordLongPressRunnable,
                            ViewConfiguration.get(v.getContext()).getLongPressTimeout());
                    handler.postDelayed(holdLockPopupRunnable, KmBasicHoldLockTiming.HOLD_LOCK_POPUP_MS);
                    if (previewText != null) {
                        keyPreview.show(v, previewText.get());
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    boolean inside = BasicKeyFeedback.isPointerInsideView(v, event);
                    if (activeHoldLockPopup != null) {
                        v.setPressed(true);
                        holdLockGestureRawX = event.getRawX();
                        holdLockGestureRawY = event.getRawY();
                        activeHoldLockPopup.updatePointer(
                                event.getRawX(), event.getRawY());
                        return true;
                    }
                    if (inside) {
                        holdLockGestureRawX = event.getRawX();
                        holdLockGestureRawY = event.getRawY();
                    }
                    v.setPressed(inside);
                    if (!inside) {
                        handler.removeCallbacks(chordLongPressRunnable);
                        handler.removeCallbacks(holdLockPopupRunnable);
                        dismissHoldLockPopup();
                        keyPreview.dismiss();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    handler.removeCallbacks(chordLongPressRunnable);
                    handler.removeCallbacks(holdLockPopupRunnable);
                    holdLockFingerDown = false;
                    v.setPressed(false);
                    keyPreview.dismiss();
                    boolean committedLock = false;
                    if (activeHoldLockPopup != null) {
                        activeHoldLockPopup.updatePointer(event.getRawX(), event.getRawY());
                        committedLock = activeHoldLockPopup.commitIfLockSelected();
                        dismissHoldLockPopup();
                    }
                    if (committedLock && kmBasicHoldLockController != null) {
                        MainActivity maLock = mainActivity;
                        if (maLock != null) {
                            kmBasicHoldLockController.lockModifier(
                                    holdLockPendingModMask,
                                    port,
                                    maLock.getBluetoothService(),
                                    maLock.isBluetoothServiceBound());
                        }
                        clearChordUiPreserveHostForLock();
                        refreshModifierVisuals();
                        chordLongPressAnchor = null;
                        holdLockPopupAnchorView = null;
                        return true;
                    }
                    if (chordSustainBootByView.containsKey(v)) {
                        releaseChordSustainFingerForView(v);
                    } else if (BasicKeyFeedback.isPointerInsideView(v, event)) {
                        MainActivity maTap = mainActivity;
                        if (kmBasicHoldLockController != null
                                && maTap != null
                                && kmBasicHoldLockController.isModifierLocked(
                                        holdLockPendingModMask)) {
                            kmBasicHoldLockController.unlockModifier(
                                    holdLockPendingModMask,
                                    port,
                                    maTap.getBluetoothService(),
                                    maTap.isBluetoothServiceBound());
                        } else {
                            tapModifierMomentary(extendedKeyCode);
                        }
                    }
                    chordLongPressAnchor = null;
                    holdLockPopupAnchorView = null;
                    refreshModifierVisuals();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(chordLongPressRunnable);
                    handler.removeCallbacks(holdLockPopupRunnable);
                    dismissHoldLockPopup();
                    v.setPressed(false);
                    keyPreview.dismiss();
                    if (chordSustainBootByView.containsKey(v)) {
                        releaseChordSustainFingerForView(v);
                    }
                    chordLongPressAnchor = null;
                    holdLockPopupAnchorView = null;
                    refreshModifierVisuals();
                    return true;
                default:
                    return false;
            }
        };
    }

    private void wireChordModifierTouch(View v, int extendedKeyCode, int holdModMask, Supplier<String> preview) {
        applyHoldLockModifierKeySurface(v);
        v.setOnTouchListener(createChordModifierTouchListener(extendedKeyCode, holdModMask, preview));
    }

    private void wireBottomModifier(
            View v, String which, int extKey, int holdMask, int stickyMaskBit, Supplier<String> preview) {
        if (isMomentaryChordMode()) {
            // Lists are also used in chord mode for locked / chord-held visuals (see
            // applyModifierVisualsChordMode); sticky registration alone would leave them empty here.
            registerModifierKeyInSideLists(which, v);
            wireChordModifierTouch(v, extKey, holdMask, preview);
        } else {
            wireStickyModifierTap(v, which, stickyMaskBit, preview);
        }
    }

    private void wireShiftKey(View v, boolean isLeft, Supplier<String> preview) {
        if (isLeft) {
            shiftKeyLeft = v;
        } else {
            shiftKeyRight = v;
        }
        if (isMomentaryChordMode()) {
            int ext = isLeft ? HID_EXT_LSHIFT : HID_EXT_RSHIFT;
            int hold = isLeft ? parseMod("Shift") : parseMod("ShiftR");
            wireChordModifierTouch(v, ext, hold, preview);
        } else {
            styleStickyModifierKeySurface(v);
            int bit = isLeft ? parseMod("Shift") : parseMod("ShiftR");
            v.setOnTouchListener(createStickyModifierWithLockListener(bit, preview));
        }
    }

    private void refreshModifierVisuals() {
        if (isMomentaryChordMode()) {
            applyModifierVisualsChordMode();
        } else {
            refreshStickyModifierVisuals();
        }
    }

    /** Chord-held key, locked modifiers, and caps highlight. */
    private void applyModifierVisualsChordMode() {
        int locked = lockedModsOr0();
        if (shiftKeyLeft != null) {
            shiftKeyLeft.setSelected(
                    chordSustainBootByView.containsKey(shiftKeyLeft)
                            || (locked & parseMod("Shift")) != 0);
        }
        if (shiftKeyRight != null) {
            shiftKeyRight.setSelected(
                    chordSustainBootByView.containsKey(shiftKeyRight)
                            || (locked & parseMod("ShiftR")) != 0);
        }
        applyChordOrLockVisualSide(ctrlModifierKeys, parseMod("Ctrl"), parseMod("CtrlR"), locked);
        applyChordOrLockVisualSide(altModifierKeys, parseMod("Alt"), parseMod("AltR"), locked);
        applyChordOrLockVisualSide(winModifierKeys, parseMod("Win"), parseMod("WinR"), locked);
        if (capsKeyView != null) {
            capsKeyView.setSelected(effectiveCapsLockForUi());
        }
    }

    private void applyChordOrLockVisualSide(
            List<View> keys, int leftBit, int rightBit, int lockedMask) {
        if (keys.size() > 0) {
            View v = keys.get(0);
            v.setSelected(chordSustainBootByView.containsKey(v) || (lockedMask & leftBit) != 0);
        }
        if (keys.size() > 1) {
            View v = keys.get(1);
            v.setSelected(chordSustainBootByView.containsKey(v) || (lockedMask & rightBit) != 0);
        }
    }

    private int parseMod(String name) {
        return Integer.parseInt(CH9329MSKBMap.KBShortCutKey().get(name), 16);
    }

    private int stickyModifiersMask() {
        return stickyModMask;
    }

    private int lockedModsOr0() {
        return kmBasicHoldLockController != null
                ? kmBasicHoldLockController.getLockedModMask()
                : 0;
    }

    private int chordSustainAggregateBootMaskOr0() {
        int agg = 0;
        for (int i = 0; i < chordSustainBootByView.size(); i++) {
            agg |= chordSustainBootByView.valueAt(i);
        }
        return agg;
    }

    private int bootModifierMaskFromExtendedKey(int extKey) {
        switch (extKey) {
            case HID_EXT_LCTRL:
                return parseMod("Ctrl");
            case HID_EXT_LSHIFT:
                return parseMod("Shift");
            case HID_EXT_LALT:
                return parseMod("Alt");
            case HID_EXT_LGUI:
                return parseMod("Win");
            case HID_EXT_RCTRL:
                return parseMod("CtrlR");
            case HID_EXT_RSHIFT:
                return parseMod("ShiftR");
            case HID_EXT_RALT:
                return parseMod("AltR");
            case HID_EXT_RGUI:
                return parseMod("WinR");
            default:
                return 0;
        }
    }

    private int bootMaskForChordFinger(int holdModMask, int extKey) {
        return holdModMask != 0 ? holdModMask : bootModifierMaskFromExtendedKey(extKey);
    }

    /**
     * One finger released from chord sustain: refresh host modifiers for any remaining chord fingers
     * or locks only.
     */
    private void releaseChordSustainFingerForView(View v) {
        if (!chordSustainBootByView.containsKey(v)) {
            return;
        }
        chordSustainBootByView.remove(v);
        if (!chordHostHoldSent) {
            refreshModifierVisuals();
            return;
        }
        MainActivity ma = mainActivity;
        if (ma == null) {
            chordHostHoldSent = false;
            refreshModifierVisuals();
            return;
        }
        KeyboardHidTransport.sendAllKeysReleased(
                port, ma.getBluetoothService(), ma.isBluetoothServiceBound());
        if (!chordSustainBootByView.isEmpty()) {
            int agg = chordSustainAggregateBootMaskOr0();
            if (agg != 0) {
                KeyboardHidTransport.sendKeyReport(
                        port,
                        ma.getBluetoothService(),
                        ma.isBluetoothServiceBound(),
                        mergedChordSustainModifierBootMask(),
                        0);
            } else {
                KeyboardHidTransport.sendKeyReport(
                        port,
                        ma.getBluetoothService(),
                        ma.isBluetoothServiceBound(),
                        lockedModsOr0(),
                        chordActiveExtKey);
            }
            chordHostHoldSent = true;
        } else {
            reassertLockedKeyboardAfterAllKeysReleased();
            chordHostHoldSent = false;
        }
        refreshModifierVisuals();
    }

    /**
     * Boot keyboard modifier byte for chord sustain / reassert HID sends: combine swipe-up locks with
     * the OR of all chord-held fingers so a second send does not drop locked bits or other chord
     * fingers.
     */
    private int mergedChordSustainModifierBootMask() {
        return lockedModsOr0() | chordSustainAggregateBootMaskOr0();
    }

    private int effectiveModifiersMask() {
        int base = isMomentaryChordMode() ? chordSustainAggregateBootMaskOr0() : stickyModifiersMask();
        return base | lockedModsOr0();
    }

    /**
     * Modifier byte for a physical key press. The app never compensates letter case with Shift: Caps
     * Lock is a host latch, toggled by the Caps key sending a real {@code 0x39} report. Adding Shift
     * on top of a host Caps Lock would flip the letter back to lower case.
     */
    private int effectiveModifiersForPhysicalKey(boolean needsShiftForSymbol) {
        int mods = effectiveModifiersMask();
        if (needsShiftForSymbol) {
            mods |= parseMod("Shift");
        }
        return mods;
    }

    /**
     * Whether a pressed letter is rendered upper case on the host: the host Caps Lock (or the local
     * estimate while the LED state is unknown) XOR the Shift the app sends.
     */
    private boolean letterUpperCaseForUi() {
        return effectiveCapsLockForUi() != shiftLayerActive();
    }

    private void tapKey(int hidCode, boolean needsShiftForSymbol) {
        MainActivity ma = mainActivity;
        if (ma == null) {
            return;
        }
        int mods = effectiveModifiersForPhysicalKey(needsShiftForSymbol);
        KeyboardHidTransport.sendKeyReport(
                port,
                ma.getBluetoothService(),
                ma.isBluetoothServiceBound(),
                mods,
                hidCode);
        scheduleReleaseAfterPhysicalKey();
    }

    /** HID key-down only (sustained-hold mode); pair with {@link #scheduleReleaseAfterPhysicalKey}. */
    private void sendPhysicalKeyDown(int hidCode, boolean needsShiftForSymbol) {
        MainActivity ma = mainActivity;
        if (ma == null) {
            return;
        }
        int mods = effectiveModifiersForPhysicalKey(needsShiftForSymbol);
        KeyboardHidTransport.sendKeyReport(
                port,
                ma.getBluetoothService(),
                ma.isBluetoothServiceBound(),
                mods,
                hidCode);
    }

    private void scheduleReleaseAfterPhysicalKey() {
        handler.removeCallbacks(physicalKeyReleaseRunnable);
        handler.postDelayed(physicalKeyReleaseRunnable, 30);
    }

    private void runPhysicalKeyRelease() {
        MainActivity ma = mainActivity;
        if (ma == null) {
            return;
        }
        KeyboardHidTransport.sendAllKeysReleased(
                port,
                ma.getBluetoothService(),
                ma.isBluetoothServiceBound());
        reassertLockedKeyboardAfterAllKeysReleased();
        if (KmBasicKeyboardPrefs.isChordSustainHidEnabled(getContext())
                && !chordSustainBootByView.isEmpty()) {
            int agg = chordSustainAggregateBootMaskOr0();
            if (agg != 0) {
                KeyboardHidTransport.sendKeyReport(
                        port,
                        ma.getBluetoothService(),
                        ma.isBluetoothServiceBound(),
                        mergedChordSustainModifierBootMask(),
                        0);
            } else if (chordActiveExtKey != 0) {
                KeyboardHidTransport.sendKeyReport(
                        port,
                        ma.getBluetoothService(),
                        ma.isBluetoothServiceBound(),
                        lockedModsOr0(),
                        chordActiveExtKey);
            }
            chordHostHoldSent = true;
        }
    }

    /** True when the layer-3 modifier (AltGr / right Alt) is latched or held. */
    private boolean altGrLayerActive() {
        return (effectiveModifiersMask() & parseMod("AltR")) != 0;
    }

    /**
     * Press preview text for one key cap: AltGr label, then letter case, then Shift label.
     * See {@link KeyPreviewResolver} for the priority rules.
     */
    private String previewKeyCap(KeyCapInfo cap) {
        return KeyPreviewResolver.resolve(
                cap.primaryLabel,
                cap.shiftLabel,
                cap.altGrLabel,
                altGrLayerActive(),
                shiftLayerActive(),
                letterUpperCaseForUi());
    }

    private void toggleStickyModBit(int bit) {
        stickyModMask ^= bit;
    }

    /**
     * Tracks the local Caps Lock estimate, used only for the key highlight while the host LED state is
     * unknown. The real toggle always happens on the host, via the {@code 0x39} report the Caps key sends.
     */
    private void tapModifierToggle(String which) {
        if ("caps".equals(which) && !hostCapsKnown()) {
            capsLock = !capsLock;
        }
    }

    private boolean effectiveCapsLockForUi() {
        if (hostCapsKnown()) {
            return hostCapsLock();
        }
        return capsLock;
    }

    /** True once the host has reported its LED state, making its Caps Lock authoritative. */
    private static boolean hostCapsKnown() {
        return HostKeyboardLockLeds.get().hasReceivedLedFromHost();
    }

    private static boolean hostCapsLock() {
        return HostKeyboardLockLeds.get().isCapsLock();
    }

    private void refreshStickyModifierVisuals() {
        int locked = lockedModsOr0();
        if (shiftKeyLeft != null) {
            shiftKeyLeft.setSelected((stickyModMask & parseMod("Shift")) != 0
                    || (locked & parseMod("Shift")) != 0);
        }
        if (shiftKeyRight != null) {
            shiftKeyRight.setSelected((stickyModMask & parseMod("ShiftR")) != 0
                    || (locked & parseMod("ShiftR")) != 0);
        }
        refreshStickySideKeys(ctrlModifierKeys, parseMod("Ctrl"), parseMod("CtrlR"));
        refreshStickySideKeys(altModifierKeys, parseMod("Alt"), parseMod("AltR"));
        refreshStickySideKeys(winModifierKeys, parseMod("Win"), parseMod("WinR"));
        if (capsKeyView != null) {
            capsKeyView.setSelected(effectiveCapsLockForUi());
        }
    }

    private void refreshStickySideKeys(List<View> keys, int leftBit, int rightBit) {
        int locked = lockedModsOr0();
        if (keys.size() > 0) {
            keys.get(0).setSelected((stickyModMask & leftBit) != 0 || (locked & leftBit) != 0);
        }
        if (keys.size() > 1) {
            keys.get(1).setSelected((stickyModMask & rightBit) != 0 || (locked & rightBit) != 0);
        }
    }

    private static void setSelectedOnModifierKeys(List<View> keys, boolean selected) {
        for (int i = 0, n = keys.size(); i < n; i++) {
            keys.get(i).setSelected(selected);
        }
    }

    /**
     * Background for every key that participates in KM Basic swipe-up lock (Shift/Ctrl/Alt/Win
     * and Caps in sticky mode): {@code state_selected} shows primary stroke + container fill.
     */
    private static void applyHoldLockModifierKeySurface(View v) {
        v.setBackgroundResource(R.drawable.basic_shift_key_background);
    }

    /** Same drawable/states as chord modifiers: latched / locked uses {@code state_selected}. */
    private void styleStickyModifierKeySurface(View v) {
        applyHoldLockModifierKeySurface(v);
    }

    /** Adds a bottom-row modifier view to the side lists used by {@link #refreshModifierVisuals()}. */
    private void registerModifierKeyInSideLists(String which, View v) {
        switch (which) {
            case "ctrl":
                ctrlModifierKeys.add(v);
                break;
            case "alt":
                altModifierKeys.add(v);
                break;
            case "win":
                winModifierKeys.add(v);
                break;
            default:
                break;
        }
    }

    private void registerStickyModifierKey(String which, View v) {
        styleStickyModifierKeySurface(v);
        registerModifierKeyInSideLists(which, v);
    }

    private void wireStickyModifierTap(View v, String which, int stickyMaskBit, Supplier<String> previewText) {
        registerStickyModifierKey(which, v);
        v.setOnTouchListener(createStickyModifierWithLockListener(stickyMaskBit, previewText));
    }

    private View.OnTouchListener createStickyModifierWithLockListener(
            final int stickyMaskBit, final Supplier<String> previewText) {
        return (v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    handler.removeCallbacks(holdLockPopupRunnable);
                    dismissHoldLockPopup();
                    v.setPressed(true);
                    BasicKeyFeedback.performKeyHaptic(v);
                    holdLockPopupAnchorView = v;
                    holdLockFingerDown = true;
                    holdLockPendingModMask = stickyMaskBit;
                    holdLockGestureRawX = event.getRawX();
                    holdLockGestureRawY = event.getRawY();
                    handler.postDelayed(holdLockPopupRunnable, KmBasicHoldLockTiming.HOLD_LOCK_POPUP_MS);
                    if (previewText != null) {
                        keyPreview.show(v, previewText.get());
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    boolean insideSticky = BasicKeyFeedback.isPointerInsideView(v, event);
                    if (activeHoldLockPopup != null) {
                        v.setPressed(true);
                        holdLockGestureRawX = event.getRawX();
                        holdLockGestureRawY = event.getRawY();
                        activeHoldLockPopup.updatePointer(
                                event.getRawX(), event.getRawY());
                        return true;
                    }
                    if (insideSticky) {
                        holdLockGestureRawX = event.getRawX();
                        holdLockGestureRawY = event.getRawY();
                    }
                    v.setPressed(insideSticky);
                    if (!insideSticky) {
                        handler.removeCallbacks(holdLockPopupRunnable);
                        dismissHoldLockPopup();
                        keyPreview.dismiss();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    handler.removeCallbacks(holdLockPopupRunnable);
                    holdLockFingerDown = false;
                    v.setPressed(false);
                    keyPreview.dismiss();
                    boolean committedStickyLock = false;
                    if (activeHoldLockPopup != null) {
                        activeHoldLockPopup.updatePointer(
                                event.getRawX(), event.getRawY());
                        committedStickyLock = activeHoldLockPopup.commitIfLockSelected();
                        dismissHoldLockPopup();
                    }
                    MainActivity maSticky = mainActivity;
                    if (committedStickyLock
                            && kmBasicHoldLockController != null
                            && maSticky != null) {
                        stickyModMask &= ~stickyMaskBit;
                        kmBasicHoldLockController.lockModifier(
                                holdLockPendingModMask,
                                port,
                                maSticky.getBluetoothService(),
                                maSticky.isBluetoothServiceBound());
                        refreshModifierVisuals();
                        holdLockPopupAnchorView = null;
                        return true;
                    }
                    if (BasicKeyFeedback.isPointerInsideView(v, event) && maSticky != null) {
                        if (kmBasicHoldLockController != null
                                && kmBasicHoldLockController.isModifierLocked(stickyMaskBit)) {
                            kmBasicHoldLockController.unlockModifier(
                                    stickyMaskBit,
                                    port,
                                    maSticky.getBluetoothService(),
                                    maSticky.isBluetoothServiceBound());
                        } else {
                            toggleStickyModBit(stickyMaskBit);
                        }
                        refreshModifierVisuals();
                    }
                    holdLockPopupAnchorView = null;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(holdLockPopupRunnable);
                    dismissHoldLockPopup();
                    v.setPressed(false);
                    keyPreview.dismiss();
                    holdLockPopupAnchorView = null;
                    return true;
                default:
                    return false;
            }
        };
    }

    private static void applyKeyCellMargins(LinearLayout.LayoutParams lp, Context context) {
        int mh = context.getResources().getDimensionPixelSize(R.dimen.basic_keyboard_key_margin_h);
        int mv = context.getResources().getDimensionPixelSize(R.dimen.basic_keyboard_key_margin_v);
        lp.setMargins(mh, mv, mh, mv);
    }

    private View inflateKey(LinearLayout row, String label, @Nullable String hint, float weight) {
        return inflateKey(row, label, hint, null, null, weight, 0, 0);
    }

    /**
     * Icon-only key variant (no hint, no altGr hint).
     */
    private View inflateKey(
            LinearLayout row,
            String label,
            @Nullable String hint,
            float weight,
            @DrawableRes int iconRes,
            @StringRes int iconContentDescRes) {
        return inflateKey(row, label, hint, null, null, weight, iconRes, iconContentDescRes);
    }

    /**
     * @param iconContentDescRes used when {@code iconRes != 0} for accessibility; ignored when no
     *     icon.
     */
    private View inflateKey(
            LinearLayout row,
            String label,
            @Nullable String hint,
            @Nullable String altGrHint,
            @Nullable String kanaHint,
            float weight,
            @DrawableRes int iconRes,
            @StringRes int iconContentDescRes) {
        View v = LayoutInflater.from(getContext()).inflate(R.layout.basic_key_button, row, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, weight);
        applyKeyCellMargins(lp, getContext());
        v.setLayoutParams(lp);
        TextView lab = v.findViewById(R.id.basic_key_label);
        TextView h = v.findViewById(R.id.basic_key_hint);
        TextView altGrH = v.findViewById(R.id.basic_key_altgr_hint);
        TextView kanaH = v.findViewById(R.id.basic_key_kana_hint);
        ImageView icon = v.findViewById(R.id.basic_key_icon);
        if (iconRes != 0) {
            lab.setVisibility(GONE);
            h.setVisibility(GONE);
            altGrH.setVisibility(GONE);
            kanaH.setVisibility(GONE);
            icon.setVisibility(VISIBLE);
            icon.setImageResource(iconRes);
            ColorStateList iconTint =
                    AppCompatResources.getColorStateList(getContext(), R.color.basic_key_icon_tint);
            icon.setImageTintList(
                    iconTint != null
                            ? iconTint
                            : ColorStateList.valueOf(
                                    ContextCompat.getColor(getContext(), R.color.text_primary)));
            String cd = getContext().getString(iconContentDescRes);
            icon.setContentDescription(cd);
            v.setContentDescription(cd);
        } else {
            icon.setVisibility(GONE);
            lab.setVisibility(VISIBLE);
            lab.setText(label);
            if (hint != null && !hint.isEmpty()) {
                h.setText(hint);
                h.setVisibility(VISIBLE);
            } else {
                h.setVisibility(GONE);
            }
            if (altGrHint != null && !altGrHint.isEmpty()) {
                altGrH.setText(altGrHint);
                altGrH.setVisibility(VISIBLE);
            } else {
                altGrH.setVisibility(GONE);
            }
            if (kanaHint != null && !kanaHint.isEmpty()) {
                kanaH.setText(kanaHint);
                kanaH.setVisibility(VISIBLE);
            } else {
                kanaH.setVisibility(GONE);
            }
            v.setContentDescription(null);
        }
        row.addView(v);
        return v;
    }

    /**
     * Space bar uses the wide Openterface wordmark; {@link #inflateKey} defaults to arrow-icon size, so
     * expand the icon to fit the key cell with horizontal insets and height from
     * {@code km_openterface_wordmark_keyboard_*}.
     */
    private void applySpaceBarBrandIconLayout(View keyRoot) {
        ImageView icon = keyRoot.findViewById(R.id.basic_key_icon);
        if (icon == null || icon.getVisibility() != VISIBLE) {
            return;
        }
        int horizontalPad =
                getResources()
                        .getDimensionPixelSize(
                                R.dimen.km_openterface_wordmark_keyboard_padding_horizontal);
        int logoHeight =
                getResources().getDimensionPixelSize(R.dimen.km_openterface_wordmark_keyboard_height);
        icon.setPadding(horizontalPad, 0, horizontalPad, 0);
        icon.setImageAlpha(210);
        FrameLayout.LayoutParams flp =
                new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, logoHeight);
        flp.gravity = Gravity.CENTER;
        icon.setLayoutParams(flp);
        icon.setAdjustViewBounds(true);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
    }

    /**
     * Arrow cluster keys use Material Symbols–style {@code keyboard_arrow_*_24} vectors (centered icon).
     */
    private View inflateArrowKey(LinearLayout row, @DrawableRes int iconRes, @StringRes int cdRes, float weight) {
        View v = LayoutInflater.from(getContext()).inflate(R.layout.basic_key_arrow_button, row, false);
        // If the parent is vertical, weight applies to height and width should fill;
        // if horizontal, weight applies to width and height should fill (original behavior).
        LinearLayout.LayoutParams lp;
        if (row.getOrientation() == VERTICAL) {
            lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, weight);
        } else {
            lp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, weight);
        }
        applyKeyCellMargins(lp, getContext());
        v.setLayoutParams(lp);
        ImageView icon = v.findViewById(R.id.basic_key_arrow_icon);
        icon.setImageResource(iconRes);
        icon.setContentDescription(getContext().getString(cdRes));
        row.addView(v);
        return v;
    }

    private void wireTap(View v, Runnable onTap, Supplier<String> previewText) {
        v.setOnTouchListener(
                (view, event) ->
                        BasicKeyFeedback.handleStandardKeyTouch(
                                view, event, onTap, keyPreview, previewText));
    }

    private boolean isMacTarget() {
        return mainActivity != null && "macos".equals(mainActivity.getTargetOs());
    }

    /**
     * KM Basic Caps on macOS: short hold (~30 ms) for input-source / Chinese-English toggle; long-press for Caps Lock.
     * Other target OS: same as a normal tap (toggle Caps in one shot).
     */
    private void wireMacAwareCapsKey(View v, Supplier<String> previewText) {
        final boolean[] longFired = {false};
        final Runnable[] pendingLong = {null};
        final long[] downAt = {0L};
        final boolean[] keyDownActive = {false};

        v.setOnTouchListener(
                (view, event) -> {
                    if (!isMacTarget()) {
                        return BasicKeyFeedback.handleStandardKeyTouch(
                                view,
                                event,
                                () -> {
                        tapKey(0x39, false);
                                    if (!HostKeyboardLockLeds.get().hasReceivedLedFromHost()) {
                                        capsLock = !capsLock;
                                    }
                                    refreshModifierVisuals();
                                },
                                keyPreview,
                                previewText);
                    }
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            longFired[0] = false;
                            downAt[0] = SystemClock.uptimeMillis();
                            keyDownActive[0] = true;
                            handler.removeCallbacks(macCapsDelayedReleaseRunnable);
                            handler.removeCallbacks(physicalKeyReleaseRunnable);
                            if (pendingLong[0] != null) {
                                handler.removeCallbacks(pendingLong[0]);
                                pendingLong[0] = null;
                            }
                            pendingLong[0] =
                                    () -> {
                                        longFired[0] = true;
                                        BasicKeyFeedback.performKeyHaptic(view);
                                        pendingLong[0] = null;
                                    };
                            handler.postDelayed(pendingLong[0], MAC_CAPS_LONG_PRESS_MS);
                            view.setPressed(true);
                            BasicKeyFeedback.performKeyHaptic(view);
                            if (previewText != null) {
                                String t = previewText.get();
                                if (t != null && !t.isEmpty()) {
                                    keyPreview.show(view, t);
                                }
                            }
                            sendPhysicalKeyDown(0x39, false);
                            return true;
                        case MotionEvent.ACTION_MOVE: {
                            boolean inside = BasicKeyFeedback.isPointerInsideView(view, event);
                            view.setPressed(inside);
                            if (inside) {
                                if (previewText != null) {
                                    String t = previewText.get();
                                    if (t != null && !t.isEmpty()) {
                                        keyPreview.show(view, t);
                                    }
                                }
                            } else {
                                keyPreview.dismiss();
                                if (pendingLong[0] != null) {
                                    handler.removeCallbacks(pendingLong[0]);
                                    pendingLong[0] = null;
                                }
                                if (keyDownActive[0]) {
                                    scheduleMacCapsKeyRelease(longFired[0], downAt[0], false);
                                    keyDownActive[0] = false;
                                }
                            }
                            return true;
                        }
                        case MotionEvent.ACTION_UP:
                            view.setPressed(false);
                            keyPreview.dismiss();
                            if (pendingLong[0] != null) {
                                handler.removeCallbacks(pendingLong[0]);
                                pendingLong[0] = null;
                            }
                            if (keyDownActive[0]) {
                                boolean inside = BasicKeyFeedback.isPointerInsideView(view, event);
                                scheduleMacCapsKeyRelease(longFired[0], downAt[0], inside);
                                keyDownActive[0] = false;
                            }
                            return true;
                        case MotionEvent.ACTION_CANCEL:
                            view.setPressed(false);
                            keyPreview.dismiss();
                            if (pendingLong[0] != null) {
                                handler.removeCallbacks(pendingLong[0]);
                                pendingLong[0] = null;
                            }
                            if (keyDownActive[0]) {
                                scheduleMacCapsKeyRelease(longFired[0], downAt[0], false);
                                keyDownActive[0] = false;
                            }
                            return true;
                        default:
                            return false;
                    }
                });
    }

    private void scheduleMacCapsKeyRelease(boolean longFired, long downAtMs, boolean commitInside) {
        long elapsed = SystemClock.uptimeMillis() - downAtMs;
        if (!longFired) {
            long delay =
                    elapsed < MAC_CAPS_MIN_TAP_HOLD_MS
                            ? MAC_CAPS_MIN_TAP_HOLD_MS - elapsed
                            : 0;
            handler.postDelayed(macCapsDelayedReleaseRunnable, delay);
        } else {
            runPhysicalKeyRelease();
            if (commitInside && !HostKeyboardLockLeds.get().hasReceivedLedFromHost()) {
                capsLock = !capsLock;
            }
            refreshModifierVisuals();
        }
    }

    /**
     * Repeat vs sustained hold per {@link KmBasicKeyboardPrefs#PREF_LONG_PRESS_BEHAVIOR}; includes auto-repeat
     * or HID hold for the same logical key.
     *
     * @param needsShiftForSymbol queried on every press rather than captured once: a rebuild can
     *     happen while Shift is still latched (changing the target OS does not destroy this view), so
     *     a cached boolean would keep adding Shift after the user released it.
     * @return the touch listener that was set on the view.
     *         Most call sites can ignore this; it is returned so that callers (e.g. the L-shaped
     *         Enter key) can wrap the listener to sync state across multiple views.
     */
    private View.OnTouchListener wireKeyedRepeatOrHold(
            View v,
            int hidCode,
            Supplier<Boolean> needsShiftForSymbol,
            Supplier<String> previewText) {
        View.OnTouchListener listener;
        if (longPressHoldMode) {
            listener = BasicKeyFeedback.sustainedKeyTouchListener(
                    () -> sendPhysicalKeyDown(hidCode, needsShiftForSymbol.get()),
                    this::scheduleReleaseAfterPhysicalKey,
                    keyPreview,
                    previewText);
        } else {
            listener = BasicKeyFeedback.repeatableKeyTouchListener(
                    () -> tapKey(hidCode, needsShiftForSymbol.get()), keyPreview, previewText);
        }
        v.setOnTouchListener(listener);
        return listener;
    }

    /** Row container; {@code heightWeight} is the vertical share (Basic full keyboard uses {@code 1:1:2:2:2:2}). */
    private LinearLayout newRow(float heightWeight) {
        LinearLayout row = new LinearLayout(getContext());
        row.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, 0, heightWeight));
        row.setOrientation(HORIZONTAL);
        addView(row);
        return row;
    }

    private void addRowEscF() {
        LinearLayout row = newRow(1f);
        int[] codes = new int[] {
                0x29, 0x3A, 0x3B, 0x3C, 0x3D, 0x3E, 0x3F, 0x40, 0x41, 0x42, 0x43, 0x44, 0x45
        };
        String[] labels = new String[] {
                "Esc", "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12"
        };
        for (int i = 0; i < labels.length; i++) {
            View k = inflateKey(row, labels[i], null, 1f);
            int code = codes[i];
            final String lab = labels[i];
            // Preview X bias: ESC–F6 → t=0 (max right), F7–F12 → t=1 (max left).
            float t = (i <= 6) ? 0f : 1f;
            k.setTag(R.id.basic_key_preview_offset_x, t);
            // Suppress extraUp so preview stays on the key's own row.
            k.setTag(R.id.basic_key_preview_no_extra_up, Boolean.TRUE);
            wireKeyedRepeatOrHold(k, code, () -> false, () -> lab);
        }
    }

    private void addRowNumbers() {
        LinearLayout row = newRow(1f);

        // Get current layout from the layout manager
        BasicKeyboardLayout layout = BasicKeyboardLayoutManager.get(getContext()).getCurrentLayout();
        KeyBinding[] bindings = layout.getNumberRowMappings();

        for (int i = 0; i < bindings.length; i++) {
            KeyBinding binding = bindings[i];
            KeyCapInfo cap = binding.cap;
            float w = i == bindings.length - 1 ? 1.4f : 1f;
            View k = inflateKey(row, cap.primaryLabel, cap.shiftLabel, cap.altGrLabel, cap.kanaLabel, w, 0, 0);
            // Preview X bias: left half → t=0 (max right), right half → t=1 (max left).
            float t = (i <= 6) ? 0f : 1f;
            k.setTag(R.id.basic_key_preview_offset_x, t);
            k.setTag(R.id.basic_key_preview_no_extra_up, Boolean.TRUE);
            wireKeyedRepeatOrHold(
                    k,
                    binding.primaryHidCode,
                    () -> binding.hasShiftLayer() && shiftLayerActive(),
                    () -> previewKeyCap(cap));
        }
    }

    private void addRowQwerty1() {
        LinearLayout row = newRow(2f);
        // Get current layout from the layout manager
        BasicKeyboardLayout layout = BasicKeyboardLayoutManager.get(getContext()).getCurrentLayout();
        KeyBinding[] bindings = layout.getQwertyRow1Mappings();
        for (int i = 0; i < bindings.length; i++) {
            KeyBinding binding = bindings[i];
            KeyCapInfo cap = binding.cap;
            // Skip Enter key for ISO layouts (UK/IT/ES/DE/FR/BE/JP/DK/PT/CH/NORDIC) - handled by addLShapeEnterKey()
            boolean isIsoLayout = layout == BasicKeyboardLayout.UK_QWERTY
                    || layout == BasicKeyboardLayout.IT_QWERTY
                    || layout == BasicKeyboardLayout.ES_LATAM_QWERTY
                    || layout == BasicKeyboardLayout.ES_SPAIN_QWERTY
                    || layout == BasicKeyboardLayout.DE_QWERTZ
                    || layout == BasicKeyboardLayout.FR_AZERTY
                    || layout == BasicKeyboardLayout.BE_AZERTY
                    || layout == BasicKeyboardLayout.JP_JIS
                    || layout == BasicKeyboardLayout.DK_QWERTY
                    || layout == BasicKeyboardLayout.PT_QWERTY
                    || layout == BasicKeyboardLayout.CH_QWERTZ
                    || layout == BasicKeyboardLayout.NORDIC_QWERTY;
            if (isIsoLayout && cap.primaryLabel.equals("Enter")) continue;
            boolean isTab = (i == 0);
            float w = isTab ? 1.3f : 1f;
            View k = inflateKey(row, cap.primaryLabel, cap.shiftLabel, cap.altGrLabel, cap.kanaLabel, w, 0, 0);
            wireKeyedRepeatOrHold(
                    k,
                    binding.primaryHidCode,
                    () -> binding.hasShiftLayer() && shiftLayerActive(),
                    () -> previewKeyCap(cap));
        }
    }

    private void addRowQwerty2() {
        LinearLayout row = newRow(2f);
        // Get current layout to determine Caps Lock width
        // US ANSI: Caps Lock is 1.5u; UK ISO: Caps Lock is 1.25u
        BasicKeyboardLayout layout = BasicKeyboardLayoutManager.get(getContext()).getCurrentLayout();
        float capsWeight = (layout == BasicKeyboardLayout.US_QWERTY) ? 1.5f : 1.25f;

        // Caps key label depends on layout (French/Belgian: "Verr Maj", others: "Caps")
        String capsLabel = (layout == BasicKeyboardLayout.FR_AZERTY || layout == BasicKeyboardLayout.BE_AZERTY) ? "Verr Maj" : "Caps";

        // Caps key is layout-independent (same in all layouts)
        View capsKey = inflateKey(row, capsLabel, null, capsWeight);
        capsKeyView = capsKey;
        if (isMomentaryChordMode()) {
            wireMacAwareCapsKey(capsKey, () -> capsLabel);
        } else {
            styleStickyModifierKeySurface(capsKey);
            wireTap(
                    capsKey,
                    () -> {
                        // Caps Lock is a host latch: send the real key so the host toggles its own state.
                        tapKey(0x39, false);
                        // Local estimate only drives the highlight while the LED state is unknown.
                        tapModifierToggle("caps");
                        refreshModifierVisuals();
                    },
                    () -> capsLabel);
        }

        // Get bindings for the rest of the row
        KeyBinding[] bindings = layout.getQwertyRow2Mappings();
        for (int i = 0; i < bindings.length; i++) {
            KeyBinding binding = bindings[i];
            KeyCapInfo cap = binding.cap;
            // Skip Enter key for ISO layouts (UK/IT/ES/DE/FR/BE/JP/DK/PT/CH/NORDIC) - handled by addLShapeEnterKey()
            boolean isIsoLayout = layout == BasicKeyboardLayout.UK_QWERTY
                    || layout == BasicKeyboardLayout.IT_QWERTY
                    || layout == BasicKeyboardLayout.ES_LATAM_QWERTY
                    || layout == BasicKeyboardLayout.ES_SPAIN_QWERTY
                    || layout == BasicKeyboardLayout.DE_QWERTZ
                    || layout == BasicKeyboardLayout.FR_AZERTY
                    || layout == BasicKeyboardLayout.BE_AZERTY
                    || layout == BasicKeyboardLayout.JP_JIS
                    || layout == BasicKeyboardLayout.DK_QWERTY
                    || layout == BasicKeyboardLayout.PT_QWERTY
                    || layout == BasicKeyboardLayout.CH_QWERTZ
                    || layout == BasicKeyboardLayout.NORDIC_QWERTY;
            if (isIsoLayout && cap.primaryLabel.equals("Enter")) continue;
            View k = inflateKey(row, cap.primaryLabel, cap.shiftLabel, cap.altGrLabel, cap.kanaLabel, 1f, 0, 0);
            wireKeyedRepeatOrHold(
                    k,
                    binding.primaryHidCode,
                    () -> binding.hasShiftLayer() && shiftLayerActive(),
                    () -> previewKeyCap(cap));
        }
    }

    private void addRowQwerty3() {
        LinearLayout row = newRow(2f);
        // Get current layout from the layout manager
        BasicKeyboardLayout layout = BasicKeyboardLayoutManager.get(getContext()).getCurrentLayout();
        KeyBinding[] bindings = layout.getQwertyRow3Mappings();
        // US ANSI: Left Shift 2.25u, Right Shift 2.75u
        // UK/IT/ES/DE/FR/BE/DK/PT/CH/NORDIC ISO: Left Shift 1.25u (narrower, extra key next to it), Right Shift 1.75u
        // JP JIS: same as US (no extra key next to Shift)
        boolean isIsoShiftLayout = layout == BasicKeyboardLayout.UK_QWERTY
                || layout == BasicKeyboardLayout.IT_QWERTY
                || layout == BasicKeyboardLayout.ES_LATAM_QWERTY
                || layout == BasicKeyboardLayout.ES_SPAIN_QWERTY
                || layout == BasicKeyboardLayout.DE_QWERTZ
                || layout == BasicKeyboardLayout.FR_AZERTY
                || layout == BasicKeyboardLayout.BE_AZERTY
                || layout == BasicKeyboardLayout.DK_QWERTY
                || layout == BasicKeyboardLayout.PT_QWERTY
                || layout == BasicKeyboardLayout.CH_QWERTZ
                || layout == BasicKeyboardLayout.NORDIC_QWERTY;
        float leftShiftWeight = isIsoShiftLayout ? 1.25f : 2.25f;
        float rightShiftWeight = isIsoShiftLayout ? 1.75f : 2.75f;

        for (int i = 0; i < bindings.length; i++) {
            KeyBinding binding = bindings[i];
            KeyCapInfo cap = binding.cap;
            // Check if this is a Shift key (label can be "Shift" or "Maj" for French)
            boolean isShift = cap.primaryLabel.equals("Shift") || cap.primaryLabel.equals("Maj");
            float w;
            if (isShift) {
                // Determine if this is left or right shift based on position
                boolean isLeftShift = (i == 0); // First Shift is left, last Shift is right
                w = isLeftShift ? leftShiftWeight : rightShiftWeight;
                View k = inflateKey(row, cap.primaryLabel, cap.shiftLabel, cap.altGrLabel, cap.kanaLabel, w, 0, 0);
                wireShiftKey(k, isLeftShift, () -> cap.primaryLabel);
            } else {
                w = 1f;
                View k = inflateKey(row, cap.primaryLabel, cap.shiftLabel, cap.altGrLabel, cap.kanaLabel, w, 0, 0);
                wireKeyedRepeatOrHold(
                        k,
                        binding.primaryHidCode,
                        () -> binding.hasShiftLayer() && shiftLayerActive(),
                        () -> previewKeyCap(cap));
            }
        }
    }

    /**
     * Add L-shaped Enter key using two synchronized keys (Row 1 wide + Row 2 narrow).
     * <p>
     * Since BasicPhysicalKeyboardView extends LinearLayout (not FrameLayout), we cannot overlay
     * a single view spanning two rows. Instead, we use two keys with synchronized state:
     * - Row 1: wide Enter (1.75f), rounded top corners, square bottom
     * - Row 2: narrow Enter (1.25f), square top corners, rounded bottom
     * Both keys share pressed/highlight state for unified feel.
     * </p>
     */
    private void addLShapeEnterKey() {
        BasicKeyboardLayout layout = BasicKeyboardLayoutManager.get(getContext()).getCurrentLayout();
        // ISO layouts with L-shaped Enter key (not US ANSI)
        boolean isIsoEnterLayout = layout == BasicKeyboardLayout.UK_QWERTY
                || layout == BasicKeyboardLayout.IT_QWERTY
                || layout == BasicKeyboardLayout.ES_LATAM_QWERTY
                || layout == BasicKeyboardLayout.ES_SPAIN_QWERTY
                || layout == BasicKeyboardLayout.DE_QWERTZ
                || layout == BasicKeyboardLayout.FR_AZERTY
                || layout == BasicKeyboardLayout.BE_AZERTY
                || layout == BasicKeyboardLayout.JP_JIS
                || layout == BasicKeyboardLayout.DK_QWERTY
                || layout == BasicKeyboardLayout.PT_QWERTY
                || layout == BasicKeyboardLayout.CH_QWERTZ
                || layout == BasicKeyboardLayout.NORDIC_QWERTY;
        if (!isIsoEnterLayout) return;

        // Find Row 1 and Row 2
        View row1 = getChildAt(2); // QWERTY1
        View row2 = getChildAt(3); // QWERTY2
        if (!(row1 instanceof LinearLayout) || !(row2 instanceof LinearLayout)) return;

        LinearLayout row1Layout = (LinearLayout) row1;
        LinearLayout row2Layout = (LinearLayout) row2;

        // Create top Enter (Row 1)
        View topEnter = createEnterKey(getContext(), true, 1.75f);
        row1Layout.addView(topEnter);

        // Create bottom Enter (Row 2)
        View bottomEnter = createEnterKey(getContext(), false, 1.25f);
        row2Layout.addView(bottomEnter);

        // Wire up both keys to send Enter, capturing the listeners
        View.OnTouchListener origTopListener = wireKeyedRepeatOrHold(topEnter, 0x28, () -> false, () -> "Enter");
        View.OnTouchListener origBottomListener = wireKeyedRepeatOrHold(bottomEnter, 0x28, () -> false, () -> "Enter");

        // Wrap the listeners to sync pressed state between the two Enter parts
        topEnter.setOnTouchListener((v, event) -> {
            boolean result = origTopListener.onTouch(v, event);
            bottomEnter.setPressed(v.isPressed());
            return result;
        });
        bottomEnter.setOnTouchListener((v, event) -> {
            boolean result = origBottomListener.onTouch(v, event);
            topEnter.setPressed(v.isPressed());
            return result;
        });

        enterKeyTopView = topEnter;
        enterKeyBottomView = bottomEnter;
    }

    private View createEnterKey(Context ctx, boolean isTop, float weight) {
        // Inflate the standard key layout
        View v = LayoutInflater.from(ctx).inflate(R.layout.basic_key_button, null);

        // Set layout parameters with the specified weight
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, weight);
        applyKeyCellMargins(lp, ctx);
        // Remove vertical margin between the two Enter keys
        if (isTop) {
            lp.bottomMargin = 0;
        } else {
            lp.topMargin = 0;
        }
        v.setLayoutParams(lp);

        // Configure the key based on whether it's top or bottom part
        TextView label = v.findViewById(R.id.basic_key_label);
        TextView hint = v.findViewById(R.id.basic_key_hint);
        TextView altGrHint = v.findViewById(R.id.basic_key_altgr_hint);

        if (isTop) {
            // Top part: show "Enter" label, use top-specific background
            label.setText("Enter");
            v.setBackgroundResource(R.drawable.key_background_enter_top);
        } else {
            // Bottom part: no label, use bottom-specific background
            label.setVisibility(View.GONE);
            hint.setVisibility(View.GONE);
            altGrHint.setVisibility(View.GONE);
            v.setBackgroundResource(R.drawable.key_background_enter_bottom);
        }

        // Make sure the key is focusable and clickable
        v.setClickable(true);
        v.setFocusable(true);

        return v;
    }

    private void addRowBottom() {
        LinearLayout row = newRow(2f);
        BasicKeyboardLayout layout = BasicKeyboardLayoutManager.get(getContext()).getCurrentLayout();
        if (layout == BasicKeyboardLayout.JP_JIS) {
            addJpBottomRow(row);
            return;
        }
        MainActivity ma = mainActivity;
        String os = ma != null ? ma.getTargetOs().toLowerCase(Locale.US) : "macos";
        if ("macos".equals(os)) {
            addMacBottomRow(row);
        } else {
            addWinBottomRow(row);
        }
    }

    private void addJpBottomRow(LinearLayout row) {
        MainActivity ma = mainActivity;
        String os = ma != null ? ma.getTargetOs().toLowerCase(Locale.US) : "macos";
        if ("macos".equals(os)) {
            addJpMacBottomRow(row);
        } else {
            addJpWinBottomRow(row);
        }
    }

    /**
     * Mac JIS bottom row.
     *
     * <p>Mirrors the Mac JIS keyboard layout: 英数 (Eisu, HID 0x90) and カナ (Kana, HID 0x88) sit
     * symmetrically on either side of the Space bar. 英数 switches the IME to alphanumeric
     * (direct) input; カナ switches to kana mode. Neither 無変換 nor 変換 exists on Mac JIS.
     */
    private void addJpMacBottomRow(LinearLayout row) {
        // Ctrl
        View k0 = inflateKey(row, "Ctrl", null, null, null, 1f, 0, 0);
        wireBottomModifier(k0, "ctrl", HID_EXT_LCTRL, parseMod("Ctrl"), parseMod("Ctrl"), () -> "Ctrl");

        // ⌥ (Option / Left Alt)
        View k1 = inflateKey(row, "⌥", null, null, null, 1f, 0, 0);
        wireBottomModifier(k1, "alt", HID_EXT_LALT, parseMod("Alt"), parseMod("Alt"), () -> "⌥");

        // 英数 — exits kana mode, enters alphanumeric direct input (HID 0x90)
        View k2 = inflateKey(row, "英数", null, null, null, 1f, 0, 0);
        wireKeyedRepeatOrHold(k2, 0x90, () -> false, () -> "英数");

        // Space
        View k3 = inflateKey(row, "", null, null, null, 3f, R.drawable.ic_openterface_wordmark, R.string.Space_Button);
        applySpaceBarBrandIconLayout(k3);
        wireKeyedRepeatOrHold(k3, 0x2C, () -> false, () -> "Space");

        // カナ — enters kana mode (HID 0x88), symmetric with 英数
        View k4 = inflateKey(row, "カナ", null, null, null, 1f, 0, 0);
        wireKeyedRepeatOrHold(k4, 0x88, () -> false, () -> "カナ");

        // ⌥ (Option / Right Alt)
        View k5 = inflateKey(row, "⌥", null, null, null, 1f, 0, 0);
        wireBottomModifier(k5, "alt", HID_EXT_RALT, parseMod("AltR"), parseMod("AltR"), () -> "⌥");

        // Ctrl
        View k6 = inflateKey(row, "Ctrl", null, null, null, 1f, 0, 0);
        wireBottomModifier(k6, "ctrl", HID_EXT_RCTRL, parseMod("CtrlR"), parseMod("CtrlR"), () -> "Ctrl");

        // Arrow cluster
        row.addView(createArrowCluster(4f));
    }

    /**
     * Windows / Linux JIS bottom row.
     *
     * <p>Mirrors the Windows JIS keyboard layout: 無変換 (Muhenkan, HID 0x8B), 変換 (Henkan, HID 0x8A),
     * and カナ (Kana, HID 0x88) sit between Alt and the right-side modifiers. 英数 does not
     * exist as a separate key — its function is merged with CapsLock.
     */
    private void addJpWinBottomRow(LinearLayout row) {
        MainActivity ma = mainActivity;
        String os = ma != null ? ma.getTargetOs().toLowerCase(Locale.US) : "windows";
        boolean isWindows = "windows".equals(os);
        boolean isLinux = "linux".equals(os);
        String guiLabel = isLinux ? getContext().getString(R.string.km_basic_key_sup) : getContext().getString(R.string.Win);

        // Ctrl
        View k0 = inflateKey(row, "Ctrl", null, null, null, 1f, 0, 0);
        wireBottomModifier(k0, "ctrl", HID_EXT_LCTRL, parseMod("Ctrl"), parseMod("Ctrl"), () -> "Ctrl");

        // Win / Super
        View k1 = isWindows
                ? inflateKey(row, "", null, null, null, 1f, R.drawable.ic_os_windows, R.string.km_basic_cd_windows_modifier)
                : inflateKey(row, guiLabel, null, null, null, 1f, 0, 0);
        wireBottomModifier(k1, "win", HID_EXT_LGUI, parseMod("Win"), parseMod("Win"), () -> guiLabel);

        // Alt
        View k2 = inflateKey(row, "Alt", null, null, null, 1f, 0, 0);
        wireBottomModifier(k2, "alt", HID_EXT_LALT, parseMod("Alt"), parseMod("Alt"), () -> "Alt");

        // 無変換 (Muhenkan — non-conversion, HID 0x8B)
        View k3 = inflateKey(row, "無変換", null, null, null, 1f, 0, 0);
        wireKeyedRepeatOrHold(k3, 0x8B, () -> false, () -> "無変換");

        // Space
        View k4 = inflateKey(row, "", null, null, null, 2f, R.drawable.ic_openterface_wordmark, R.string.Space_Button);
        applySpaceBarBrandIconLayout(k4);
        wireKeyedRepeatOrHold(k4, 0x2C, () -> false, () -> "Space");

        // 変換 (Henkan — conversion, HID 0x8A)
        View k5 = inflateKey(row, "変換", null, null, null, 1f, 0, 0);
        wireKeyedRepeatOrHold(k5, 0x8A, () -> false, () -> "変換");

        // カナ (Katakana/Kana, HID 0x88)
        View k6 = inflateKey(row, "カナ", null, null, null, 1f, 0, 0);
        wireKeyedRepeatOrHold(k6, 0x88, () -> false, () -> "カナ");

        // Alt (right)
        View k7 = inflateKey(row, "Alt", null, null, null, 1f, 0, 0);
        wireBottomModifier(k7, "alt", HID_EXT_RALT, parseMod("AltR"), parseMod("AltR"), () -> "Alt");

        // Menu / App
        View k8 = isWindows
                ? inflateKey(row, "", null, null, null, 1f, R.drawable.ic_list_alt_24, R.string.km_basic_cd_application_key)
                : inflateKey(row, "Menu", null, null, null, 1f, 0, 0);
        wireKeyedRepeatOrHold(k8, 0x65, () -> false, () -> "Menu");

        // Ctrl (right)
        View k9 = inflateKey(row, "Ctrl", null, null, null, 1f, 0, 0);
        wireBottomModifier(k9, "ctrl", HID_EXT_RCTRL, parseMod("CtrlR"), parseMod("CtrlR"), () -> "Ctrl");

        // Arrow cluster
        row.addView(createArrowCluster(4f));
    }

    /**
     * Arrow keys in a 3-column cluster (same total horizontal weight as four single keys on Mac).
     * Left arrow and right arrow each span the full cluster height;
     * up arrow and down arrow stack vertically in the middle column.
     * Icons use Material Symbols style keyboard_arrow_*_24 drawables.
     */
    private View createArrowCluster(float horizontalWeight) {
        Context c = getContext();

        // Root: horizontal cluster with three equal-weight columns.
        LinearLayout cluster = new LinearLayout(c);
        cluster.setOrientation(HORIZONTAL);
        cluster.setBaselineAligned(false);
        LinearLayout.LayoutParams clusterLp =
                new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, horizontalWeight);
        applyKeyCellMargins(clusterLp, c);
        cluster.setLayoutParams(clusterLp);

        // Left column: left arrow spans both rows.
        LinearLayout leftCol = newVerticalColumn(1f);
        View left = inflateArrowKey(leftCol, R.drawable.keyboard_arrow_left_24, R.string.Left_arrow, 1f);
        wireKeyedRepeatOrHold(left, 0x50, () -> false, () -> "\u2190");

        // Middle column: up on top, down on bottom (fill full column width).
        LinearLayout middleCol = newVerticalColumn(1f);
        View up = inflateArrowKey(middleCol, R.drawable.keyboard_arrow_up_24, R.string.Up_arrow, 1f);
        wireKeyedRepeatOrHold(up, 0x52, () -> false, () -> "\u2191");
        View down = inflateArrowKey(middleCol, R.drawable.keyboard_arrow_down_24, R.string.Down_arrow, 1f);
        wireKeyedRepeatOrHold(down, 0x51, () -> false, () -> "\u2193");

        // Right column: right arrow spans both rows.
        LinearLayout rightCol = newVerticalColumn(1f);
        View right = inflateArrowKey(rightCol, R.drawable.keyboard_arrow_right_24, R.string.Right_arrow, 1f);
        wireKeyedRepeatOrHold(right, 0x4F, () -> false, () -> "\u2192");

        cluster.addView(leftCol);
        cluster.addView(middleCol);
        cluster.addView(rightCol);
        return cluster;
    }

    private LinearLayout newVerticalColumn(float weight) {
        Context c = getContext();
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(VERTICAL);
        col.setBaselineAligned(false);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, weight));
        return col;
    }

    private void addMacBottomRow(LinearLayout row) {
        String[] labels = {"Ctrl", "\u2325", "\u2318", "Space", "\u2318", "\u2325"};
        float[] w = {1f, 1f, 1f, 3f, 1f, 1f};
        View k0 = inflateKey(row, labels[0], null, w[0]);
        wireBottomModifier(
                k0, "ctrl", HID_EXT_LCTRL, parseMod("Ctrl"), parseMod("Ctrl"), () -> labels[0]);
        View k1 = inflateKey(row, labels[1], null, w[1]);
        wireBottomModifier(k1, "alt", HID_EXT_LALT, parseMod("Alt"), parseMod("Alt"), () -> labels[1]);
        View k2 = inflateKey(row, labels[2], null, w[2]);
        wireBottomModifier(k2, "win", HID_EXT_LGUI, parseMod("Win"), parseMod("Win"), () -> labels[2]);
        View k3 =
                inflateKey(
                        row,
                        "",
                        null,
                        w[3],
                        R.drawable.ic_openterface_wordmark,
                        R.string.Space_Button);
        applySpaceBarBrandIconLayout(k3);
        wireKeyedRepeatOrHold(k3, 0x2C, () -> false, () -> labels[3]);
        View k4 = inflateKey(row, labels[4], null, w[4]);
        wireBottomModifier(k4, "win", HID_EXT_RGUI, parseMod("WinR"), parseMod("WinR"), () -> labels[4]);
        View k5 = inflateKey(row, labels[5], null, w[5]);
        wireBottomModifier(k5, "alt", HID_EXT_RALT, parseMod("AltR"), parseMod("AltR"), () -> labels[5]);
        row.addView(createArrowCluster(4f));
    }

    private void addWinBottomRow(LinearLayout row) {
        MainActivity ma = mainActivity;
        String os = ma != null ? ma.getTargetOs().toLowerCase(Locale.US) : "windows";
        boolean isWindows = "windows".equals(os);
        boolean isLinux = "linux".equals(os);
        String guiLabel =
                isLinux
                        ? getContext().getString(R.string.km_basic_key_sup)
                        : getContext().getString(R.string.Win);

        String[] labels = {"Ctrl", guiLabel, "Alt", "Space", "Alt", "App", "Ctrl"};
        float[] w = {1f, 1f, 1f, 3f, 1f, 1f, 1f};
        View k0 = inflateKey(row, labels[0], null, w[0]);
        wireBottomModifier(
                k0, "ctrl", HID_EXT_LCTRL, parseMod("Ctrl"), parseMod("Ctrl"), () -> labels[0]);
        View k1 =
                isWindows
                        ? inflateKey(
                                row,
                                "",
                                null,
                                w[1],
                                R.drawable.ic_os_windows,
                                R.string.km_basic_cd_windows_modifier)
                        : inflateKey(row, labels[1], null, w[1]);
        wireBottomModifier(
                k1,
                "win",
                HID_EXT_LGUI,
                parseMod("Win"),
                parseMod("Win"),
                () -> (isLinux ? getContext().getString(R.string.km_basic_key_sup) : getContext().getString(R.string.Win)));
        View k2 = inflateKey(row, labels[2], null, w[2]);
        wireBottomModifier(k2, "alt", HID_EXT_LALT, parseMod("Alt"), parseMod("Alt"), () -> labels[2]);
        View k3 =
                inflateKey(
                        row,
                        "",
                        null,
                        w[3],
                        R.drawable.ic_openterface_wordmark,
                        R.string.Space_Button);
        applySpaceBarBrandIconLayout(k3);
        wireKeyedRepeatOrHold(k3, 0x2C, () -> false, () -> labels[3]);
        View k4 = inflateKey(row, labels[4], null, w[4]);
        wireBottomModifier(k4, "alt", HID_EXT_RALT, parseMod("AltR"), parseMod("AltR"), () -> labels[4]);
        View k5 =
                isWindows
                        ? inflateKey(
                                row,
                                "",
                                null,
                                w[5],
                                R.drawable.ic_list_alt_24,
                                R.string.km_basic_cd_application_key)
                        : inflateKey(row, labels[5], null, w[5]);
        wireKeyedRepeatOrHold(k5, 0x65, () -> false, () -> labels[5]);
        View k6 = inflateKey(row, labels[6], null, w[6]);
        wireBottomModifier(
                k6, "ctrl", HID_EXT_RCTRL, parseMod("CtrlR"), parseMod("CtrlR"), () -> labels[6]);
        row.addView(createArrowCluster(4f));
    }

    public void onHostPortChanged(@Nullable UsbSerialPort newPort) {
        port = newPort;
    }
}
