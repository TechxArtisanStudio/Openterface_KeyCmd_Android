package com.openterface.keymod.gamepad;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Gson document for gamepad layout presets (shareable JSON).
 * <p><b>Field intent:</b> Most {@link LayoutGlobals} and {@link GamepadModule} fields are
 * <em>runtime-effective</em> (loaded into prefs / {@link com.openterface.keymod.GamepadView}).
 * Exceptions called out in {@link LayoutGlobals} / {@link GamepadModule} JavaDoc:
 * {@code layout.stickLayoutTemplate} (geometry hint only; not applied automatically at runtime),
 * {@code layout.faceButtonTemplate} (hint; positions live in {@code modules}),
 * and {@code layout.backgroundImageEncoding} / {@code backgroundImageMediaType} /
 * {@code backgroundImageData} (portable interchange; cleared after import — see
 * {@link GamepadLayoutPresetBackgroundCodec#prepareForPersistence}).
 */
@SuppressWarnings("unused")
public class GamepadLayoutPresetDocument {

    public String format;
    public int schemaVersion;
    public Meta meta;
    public LayoutGlobals layout;
    public List<GamepadModule> modules;

    /**
     * Cross / floating / clicky DPAD arm overlay for rendering (handles legacy {@link GamepadModule#dpadDirectionIconsVisible}).
     */
    @NonNull
    public static String effectiveDpadCrossArmDecoration(@Nullable GamepadModule m) {
        if (m == null || !GamepadLayoutPresetConstants.MODULE_TYPE_DPAD.equals(m.type)) {
            return GamepadLayoutPresetConstants.DPAD_CROSS_ARM_DECORATION_NONE;
        }
        if (!GamepadDpadVariantArt.usesCrossArmDecoration(m.dpadVariant)) {
            return GamepadLayoutPresetConstants.DPAD_CROSS_ARM_DECORATION_NONE;
        }
        if (m.dpadCrossArmDecoration != null && !m.dpadCrossArmDecoration.trim().isEmpty()) {
            return GamepadLayoutPresetConstants.normalizeDpadCrossArmDecoration(m.dpadCrossArmDecoration);
        }
        if (Boolean.TRUE.equals(m.dpadDirectionIconsVisible)) {
            return GamepadLayoutPresetConstants.DPAD_CROSS_ARM_DECORATION_ICONS;
        }
        return GamepadLayoutPresetConstants.DPAD_CROSS_ARM_DECORATION_LABELS;
    }

    private static void normalizeDpadCrossArmDecorationOnModule(@Nullable GamepadModule m) {
        if (m == null || !GamepadLayoutPresetConstants.MODULE_TYPE_DPAD.equals(m.type)) {
            return;
        }
        if (!GamepadDpadVariantArt.usesCrossArmDecoration(m.dpadVariant)) {
            m.dpadCrossArmDecoration = null;
            m.dpadDirectionIconsVisible = null;
            return;
        }
        if (m.dpadCrossArmDecoration != null && !m.dpadCrossArmDecoration.trim().isEmpty()) {
            if (!GamepadLayoutPresetConstants.isAllowedDpadCrossArmDecoration(m.dpadCrossArmDecoration)) {
                throw new IllegalArgumentException("Module " + m.id + ": invalid dpadCrossArmDecoration");
            }
            m.dpadCrossArmDecoration =
                    GamepadLayoutPresetConstants.normalizeDpadCrossArmDecoration(m.dpadCrossArmDecoration);
            m.dpadDirectionIconsVisible = null;
            return;
        }
        if (Boolean.TRUE.equals(m.dpadDirectionIconsVisible)) {
            m.dpadCrossArmDecoration = GamepadLayoutPresetConstants.DPAD_CROSS_ARM_DECORATION_ICONS;
        } else {
            m.dpadCrossArmDecoration = GamepadLayoutPresetConstants.DPAD_CROSS_ARM_DECORATION_LABELS;
        }
        m.dpadDirectionIconsVisible = null;
    }

    public static class Meta {
        public String id;
        public String displayName;
        public String description;
        public String exportedAt;
        public String sourceAppVersion;
        /** Optional human-readable author for exported JSON; null when unset. */
        @Nullable public String creator;
    }

    public static class LayoutGlobals {
        public float mouseSensitivity = 1.0f;
        /** Optional extra multiplier for right-stick mouse mode (null = use app default tuning). */
        @Nullable public Float rightStickMouseGain;
        /**
         * Optional multiplier for {@code MOUSE_BUTTON} draw radius (touchpad L/M/R). Null = 1.0.
         * Valid range when set: {@code [0.5, 2.0]}.
         */
        @Nullable public Float touchpadMouseButtonScale;
        public boolean showTwoButtons;
        @Nullable public String backgroundImageFile;
        public float backgroundScale = 1.0f;
        public float backgroundOffsetX;
        public float backgroundOffsetY;
        /**
         * <b>Interchange only</b> (share/import): encoding for {@link #backgroundImageData}
         * (e.g. {@link GamepadLayoutPresetConstants#BACKGROUND_EMBED_ENCODING_BASE64}).
         * Cleared after the image is written to {@link #backgroundImageFile} so layout JSON in prefs stays small.
         */
        @Nullable public String backgroundImageEncoding;
        /**
         * <b>Interchange only</b> — declared media type; must match decoded bytes (e.g.
         * {@link GamepadLayoutPresetConstants#BACKGROUND_MEDIA_TYPE_PNG}). Cleared with other embed fields after import.
         */
        @Nullable public String backgroundImageMediaType;
        /** <b>Interchange only</b> — raw base64 body (no {@code data:} URL prefix). Cleared after import. */
        @Nullable public String backgroundImageData;
        /**
         * Optional preset geometry hint: {@link GamepadLayoutPresetConstants#STICK_LAYOUT_SYMMETRICAL},
         * {@link GamepadLayoutPresetConstants#STICK_LAYOUT_OFFSET}, or {@link GamepadLayoutPresetConstants#STICK_LAYOUT_PARALLEL}.
         * <p><b>Metadata only</b> — validated but not consumed to reposition modules at runtime; authors
         * and UIs may use it for labels or future layout assist.
         */
        @Nullable public String stickLayoutTemplate;
        /**
         * Optional face cluster hint (Nintendo / Xbox / PlayStation anchors); see
         * {@link GamepadFaceButtonTemplates}. <b>Metadata / template driver</b> — actual cap positions and
         * keys are defined by {@code modules}; this string is kept for export and tooling.
         */
        @Nullable public String faceButtonTemplate;
        /** When true, device tilt can drive relative pointer movement (see gamepad screen + USER_GUIDE). */
        @Nullable public Boolean gyroEnabled;
        /**
         * Optional override (ms): finger must stay down at least this long before a diagonal hold/turbo
         * gesture can commit on lift. Range {@code [0, 1000]} when set. {@code null} = use app default from
         * preferences (see {@link com.openterface.keymod.gamepad.GamepadPreferenceKeys#GESTURE_LOCK_MIN_PRESS_MS}).
         */
        @Nullable public Integer gestureLockMinPressMs;
        /**
         * Optional override: multiplier on diagonal gesture min/cancel radii (larger = need a longer stroke).
         * Range {@code [0.5, 3.0]} when set. {@code null} = use app default from preferences
         * ({@link com.openterface.keymod.gamepad.GamepadPreferenceKeys#GESTURE_LOCK_DIAGONAL_RADIUS_SCALE}).
         */
        @Nullable public Float gestureLockDiagonalRadiusScale;
        /**
         * Optional override (ms): delay between turbo on/off half-steps when latched. Range {@code [25, 300]} when set.
         * {@code null} = use app default from preferences
         * ({@link com.openterface.keymod.gamepad.GamepadPreferenceKeys#TURBO_PULSE_PERIOD_MS}).
         */
        @Nullable public Integer turboPulsePeriodMs;
        /**
         * Custom canvas fill when no {@link #backgroundImageFile} (packed ARGB). Null = use built-in default gradient
         * unless only {@link #backgroundPattern} is set (pattern over default gradient).
         */
        @Nullable public Integer backgroundFillArgb;
        /**
         * Subtle procedural pattern over fill or default gradient; see
         * {@link GamepadLayoutPresetConstants#BACKGROUND_PATTERN_NONE} and related ids.
         */
        @Nullable public String backgroundPattern;
    }

    /** Preset JSON object {@code gestureLock}: four diagonal slots. */
    public static class GestureLockConfig {
        @Nullable public GestureLockSlot upLeft;
        @Nullable public GestureLockSlot upRight;
        @Nullable public GestureLockSlot downLeft;
        @Nullable public GestureLockSlot downRight;
    }

    /** One slot: {@code action} plus optional override HID codes for {@code key_*} actions. */
    public static class GestureLockSlot {
        @Nullable public String action;
        @Nullable public Integer hidKey;
        @Nullable public Integer modifierMask;
    }

    /**
     * One drawable plus touch target on the gamepad canvas.
     * <p><b>Layers:</b> {@code id} is <em>which</em> control (e.g. {@code stick_left}, {@code stick_right}).
     * {@code type} is <em>what the host receives</em>
     * ({@code STICK_KEY}, {@code STICK_MOUSE}, {@code DPAD}, {@code BUTTON}, {@code SCROLL_STRIP}, …). Fields such as
     * {@code dpadVariant}, {@code dpadSplitGapRatio}, {@code stickMouseSensitivity}, and
     * {@code stickVisualVariant} are <em>parameters</em> on that same module, not separate module types.
     * See {@code docs/USER_GUIDE.md} (Gamepad module model) and {@code .cursor/plans/gamepad_module_taxonomy.plan.md}
     * for user vocabulary and roadmap.
     */
    public static class GamepadModule {
        public String id;
        public String type;
        public int zIndex;
        public float scale = 1.0f;
        public float anchorX;
        public float anchorY;
        @Nullable public Float widthNorm;
        @Nullable public Float heightNorm;
        /**
         * Optional short label (max {@link GamepadCapLabels#MAX_CAP_LABEL_CODE_POINTS} code points): centered on
         * BUTTON / MOUSE_BUTTON / SHOULDER / TRIGGER caps; STICK_KEY / STICK_MOUSE thumb cap center; DPAD hub center;
         * TOUCHPAD center title (defaults to {@code TOUCHPAD} when null).
         */
        @Nullable public String displayLabel;
        /**
         * Optional ARGB for {@link #displayLabel}. Null = theme / module-style default (face button cap style for
         * BUTTON / MOUSE_BUTTON; blended accent for touchpad title; white on shoulder/trigger when unset; stick /
         * D-pad hub uses theme-appropriate contrast).
         */
        @Nullable public Integer displayLabelColorArgb;
        /** STICK_* / DPAD: HID key codes for four-way digital input (virtual stick ring or D-pad). */
        @Nullable public Integer stickUpKey;
        @Nullable public Integer stickLeftKey;
        @Nullable public Integer stickDownKey;
        @Nullable public Integer stickRightKey;
        /**
         * Optional hub / inner-disc key for STICK_KEY or cross DPAD. {@code null} = hub sends no key
         * (dead zone until user maps one in stick config).
         */
        @Nullable public Integer stickCenterKey;
        /** DPAD: visual/interaction variant (e.g. {@link GamepadLayoutPresetConstants#DPAD_VARIANT_CROSS}). */
        @Nullable public String dpadVariant;
        /**
         * DPAD {@code split} only: center gap as a fraction of radius; see
         * {@link GamepadLayoutPresetConstants#DPAD_SPLIT_GAP_RATIO_DEFAULT}.
         */
        @Nullable public Float dpadSplitGapRatio;
        /**
         * DPAD {@code split} only: center-to-outer-edge distance as a fraction of {@code half}; see
         * {@link GamepadLayoutPresetConstants#DPAD_SPLIT_OUTER_REACH_RATIO_DEFAULT}.
         */
        @Nullable public Float dpadSplitOuterReachRatio;
        /**
         * DPAD cross-style arms only ({@code cross}, {@code floating}, {@code clicky}): {@link GamepadLayoutPresetConstants#DPAD_CROSS_ARM_DECORATION_NONE},
         * {@link GamepadLayoutPresetConstants#DPAD_CROSS_ARM_DECORATION_LABELS}, or {@link GamepadLayoutPresetConstants#DPAD_CROSS_ARM_DECORATION_ICONS}.
         * Ignored for split/disc/pivot; normalized when validating presets.
         */
        @Nullable public String dpadCrossArmDecoration;
        /**
         * Legacy: when {@code true} and {@link #dpadCrossArmDecoration} is unset, treated as {@code icons}.
         * Cleared during validation when {@link #dpadCrossArmDecoration} is canonical.
         */
        @Nullable public Boolean dpadDirectionIconsVisible;
        /** Optional thumbstick cap look (reserved; null = default). */
        @Nullable public String stickVisualVariant;
        /** BUTTON: primary HID key and modifier bitmask (same encoding as GamepadFragment). */
        @Nullable public Integer hidKey;
        @Nullable public Integer modifierMask;
        /**
         * BUTTON: when {@code false}, do not draw the mapped-key pill under the cap; {@code null} = show
         * (default). Independent of the global “key mapping hints” toolbar toggle.
         */
        @Nullable public Boolean mappedKeyLabelVisible;
        /**
         * BUTTON / SHOULDER / TRIGGER / MOUSE_BUTTON: when {@code true}, hold/turbo gestures are enabled.
         * With {@link #gestureLock} absent or all {@code none}, defaults apply on pointer-up diagonals:
         * up-right → {@code hold_lock}, up-left → {@code turbo} (see {@link GamepadGestureLock}).
         * {@code null} or {@code false} = off unless {@link #gestureLock} supplies a non-{@code none} action.
         */
        @Nullable public Boolean keyboardHoldLock;
        /**
         * Optional per-diagonal swipe actions (hold lock, turbo, alternate key). When present with any
         * non-{@code none} slot, diagonal classification is used; otherwise legacy vertical hold-lock
         * applies if {@link #keyboardHoldLock} is true.
         */
        @Nullable public GestureLockConfig gestureLock;
        /**
         * BUTTON / SHOULDER / TRIGGER / MOUSE_BUTTON: optional per-module override for minimum press (ms) before a
         * diagonal hold/turbo gesture commits; {@code null} inherits {@link LayoutGlobals#gestureLockMinPressMs} then prefs.
         */
        @Nullable public Integer gestureLockMinPressMs;
        /**
         * Per-module override for diagonal min/cancel radius scale; {@code null} inherits
         * {@link LayoutGlobals#gestureLockDiagonalRadiusScale} then prefs.
         */
        @Nullable public Float gestureLockDiagonalRadiusScale;
        /**
         * Per-module override for turbo half-step period (ms); {@code null} inherits {@link LayoutGlobals#turboPulsePeriodMs}
         * then prefs.
         */
        @Nullable public Integer turboPulsePeriodMs;

        /**
         * BUTTON: shape from square ({@code 0}) to circle ({@code 1}); see
         * {@link GamepadLayoutPresetConstants#clampButtonCornerRadiusNorm}.
         */
        @Nullable public Float buttonCornerRadiusNorm;
        /**
         * BUTTON: horizontal half-size relative to the layout face radius ({@code null} = {@code 1});
         * see {@link GamepadLayoutPresetConstants#clampButtonWidthRatio}.
         */
        @Nullable public Float buttonWidthRatio;
        /**
         * BUTTON: vertical half-size relative to the layout face radius ({@code null} = {@code 1});
         * see {@link GamepadLayoutPresetConstants#clampButtonHeightRatio}.
         */
        @Nullable public Float buttonHeightRatio;
        /** BUTTON: clockwise rotation in degrees ({@code null} = {@code 0}); see {@link GamepadLayoutPresetConstants#clampButtonRotationDeg}. */
        @Nullable public Float buttonRotationDeg;
        /** MOUSE_BUTTON: 1 = left, 2 = middle, 3 = right (same convention as {@code sendMouseClick}). */
        @Nullable public Integer mouseButton;
        /** TRIGGER: reserved for future analog simulation; <b>not read</b> by current rendering/input — metadata only. */
        @Nullable public Boolean triggerAnalog;
        /** TRIGGER: {@link GamepadLayoutPresetConstants#TRIGGER_VARIANT_DIGITAL} and siblings (UI / future use). */
        @Nullable public String triggerVariant;
        /**
         * STICK_MOUSE only: pointer movement gain {@code [0.25, 4]}. Null uses {@link LayoutGlobals#rightStickMouseGain}
         * or built-in default.
         */
        @Nullable public Float stickMouseSensitivity;
        /**
         * STICK_MOUSE only: optional hub (inner disc) keyboard HID key while the finger stays in the hub.
         * When non-null, {@link #stickPointerCenterMouseMask} is ignored for hub presses.
         */
        @Nullable public Integer stickPointerCenterKey;
        /**
         * STICK_MOUSE only: HID relative-mouse button mask for hub press when {@link #stickPointerCenterKey} is null.
         * Use {@code 1} (left), {@code 2} (right), or {@code 4} (middle); null defaults to left ({@code 1}).
         */
        @Nullable public Integer stickPointerCenterMouseMask;
        /**
         * SCROLL_STRIP only: wheel rate multiplier when null defaults to {@code 1.0}; valid range {@code [0.25, 4]}.
         */
        @Nullable public Float scrollStripSensitivity;
        /** SCROLL_STRIP only: when {@code true}, flip vertical wheel sign vs finger motion. */
        @Nullable public Boolean scrollStripInvertY;
        /**
         * MACRO: ID of the macro to trigger (references MacrosManager.Macro.id).
         * When this module is pressed, the specified macro is played back.
         * Phase 3 of macro system enhancement.
         */
        @Nullable public Long macroId;
        /**
         * MACRO: trigger mode - how the macro is activated.
         * null or "tap" = trigger on press; "long" = trigger on long press; "combo" = trigger with combination.
         */
        @Nullable public String macroTriggerMode;
        /**
         * MACRO: for "combo" trigger mode, the HID key that must be held while pressing this module.
         * Only used when macroTriggerMode is "combo".
         */
        @Nullable public Integer macroComboKey;
        /**
         * Optional per-module accent (ARGB). Null = theme default for sticks/D-pad and template colors for face
         * buttons; see {@link GamepadModuleAccent}.
         */
        @Nullable public Integer moduleAccentArgb;
    }

    public static boolean looksLikeDocument(String json) {
        if (json == null) {
            return false;
        }
        String t = json.trim();
        return t.startsWith("{")
                && t.contains("\"format\"")
                && t.contains(GamepadLayoutPresetConstants.DOCUMENT_FORMAT);
    }

    @Nullable
    public static GamepadLayoutPresetDocument parseOrNull(String json) {
        try {
            GamepadLayoutPresetDocument d = new Gson().fromJson(json, GamepadLayoutPresetDocument.class);
            if (d == null || d.format == null) {
                return null;
            }
            return d;
        } catch (JsonSyntaxException e) {
            return null;
        }
    }

    public static String toJsonPretty(GamepadLayoutPresetDocument doc) {
        return new GsonBuilder().setPrettyPrinting().create().toJson(doc);
    }

    private static void requireValidHidUsageKey(
            @NonNull String moduleId, @NonNull Integer hidKey, @NonNull String fieldLabel) {
        requireValidHidUsageKey(moduleId, hidKey.intValue(), fieldLabel);
    }

    private static void requireValidHidUsageKey(
            @NonNull String moduleId, int code, @NonNull String fieldLabel) {
        if (!GamepadLayoutPresetConstants.isValidHidUsageKey(code)) {
            throw new IllegalArgumentException(
                    "Module "
                            + moduleId
                            + ": "
                            + fieldLabel
                            + " must be in ["
                            + GamepadLayoutPresetConstants.HID_USAGE_KEYCODE_MIN
                            + ", "
                            + GamepadLayoutPresetConstants.HID_USAGE_KEYCODE_MAX
                            + "]");
        }
    }

    public static void validateOrThrow(GamepadLayoutPresetDocument d) throws IllegalArgumentException {
        if (d == null) {
            throw new IllegalArgumentException("null document");
        }
        if (!GamepadLayoutPresetConstants.DOCUMENT_FORMAT.equals(d.format)) {
            throw new IllegalArgumentException("Unknown format: " + d.format);
        }
        if (d.schemaVersion < GamepadLayoutPresetConstants.SCHEMA_VERSION_V1
                || d.schemaVersion > GamepadLayoutPresetConstants.SCHEMA_VERSION) {
            throw new IllegalArgumentException("Unsupported schemaVersion: " + d.schemaVersion);
        }
        if (d.layout == null) {
            throw new IllegalArgumentException("Missing layout");
        }
        if (d.layout.rightStickMouseGain != null) {
            float rg = d.layout.rightStickMouseGain;
            if (rg < 0.25f || rg > 4.0f) {
                throw new IllegalArgumentException("layout.rightStickMouseGain must be in [0.25, 4]");
            }
        }
        if (d.layout.touchpadMouseButtonScale != null) {
            float t = d.layout.touchpadMouseButtonScale;
            if (t < 0.5f || t > 2.0f) {
                throw new IllegalArgumentException("layout.touchpadMouseButtonScale must be in [0.5, 2]");
            }
        }
        if (d.layout.gestureLockMinPressMs != null) {
            int g = d.layout.gestureLockMinPressMs;
            if (g < 0 || g > 1000) {
                throw new IllegalArgumentException("layout.gestureLockMinPressMs must be in [0, 1000]");
            }
        }
        if (d.layout.gestureLockDiagonalRadiusScale != null) {
            float s = d.layout.gestureLockDiagonalRadiusScale;
            if (s < 0.5f || s > 3.0f || Float.isNaN(s) || Float.isInfinite(s)) {
                throw new IllegalArgumentException("layout.gestureLockDiagonalRadiusScale must be in [0.5, 3]");
            }
        }
        if (d.layout.turboPulsePeriodMs != null) {
            int t = d.layout.turboPulsePeriodMs;
            if (t < GamepadGestureLockSensitivity.TURBO_PULSE_PERIOD_MS_MIN
                    || t > GamepadGestureLockSensitivity.TURBO_PULSE_PERIOD_MS_MAX) {
                throw new IllegalArgumentException(
                        "layout.turboPulsePeriodMs must be in ["
                                + GamepadGestureLockSensitivity.TURBO_PULSE_PERIOD_MS_MIN
                                + ", "
                                + GamepadGestureLockSensitivity.TURBO_PULSE_PERIOD_MS_MAX
                                + "]");
            }
        }
        validateBackgroundEmbed(d.layout);
        validateBackgroundFillAndPattern(d.layout);
        validateMetaCreator(d.meta);
        if (d.modules == null) {
            d.modules = new ArrayList<>();
        }
        GamepadLayoutPresetUpgrader.upgradeToLatest(d);
        GamepadLayoutPresetUpgrader.normalizeBundledMouseButtonModuleScales(d);
        GamepadLayoutDocEditor.normalizeModuleZOrder(d);
        if (d.schemaVersion != GamepadLayoutPresetConstants.SCHEMA_VERSION) {
            throw new IllegalArgumentException("Unsupported schemaVersion after upgrade: " + d.schemaVersion);
        }
        if (d.layout.stickLayoutTemplate != null) {
            String t = d.layout.stickLayoutTemplate;
            if (!GamepadLayoutPresetConstants.STICK_LAYOUT_SYMMETRICAL.equals(t)
                    && !GamepadLayoutPresetConstants.STICK_LAYOUT_OFFSET.equals(t)
                    && !GamepadLayoutPresetConstants.STICK_LAYOUT_PARALLEL.equals(t)) {
                throw new IllegalArgumentException("layout.stickLayoutTemplate must be symmetrical, offset, or parallel");
            }
        }
        if (d.layout.faceButtonTemplate != null) {
            String ft = d.layout.faceButtonTemplate.trim();
            if (ft.isEmpty()) {
                d.layout.faceButtonTemplate = null;
            } else if (!GamepadLayoutPresetConstants.isAllowedFaceButtonTemplate(ft)) {
                throw new IllegalArgumentException("layout.faceButtonTemplate is not a known template id");
            } else {
                d.layout.faceButtonTemplate = ft;
            }
        }
        GamepadModule btnA = findModule(d.modules, "button_a");
        if (btnA != null) {
            if (!GamepadLayoutPresetConstants.MODULE_TYPE_BUTTON.equals(btnA.type)) {
                throw new IllegalArgumentException("button_a must be BUTTON type");
            }
            if (btnA.hidKey == null) {
                throw new IllegalArgumentException("button_a missing hidKey");
            }
            requireValidHidUsageKey(btnA.id, btnA.hidKey, "hidKey");
        }
        if (d.layout.showTwoButtons) {
            if (btnA == null) {
                throw new IllegalArgumentException("showTwoButtons requires BUTTON module id=button_a");
            }
            GamepadModule btnB = findModule(d.modules, "button_b");
            if (btnB == null || !GamepadLayoutPresetConstants.MODULE_TYPE_BUTTON.equals(btnB.type)
                    || btnB.hidKey == null) {
                throw new IllegalArgumentException("showTwoButtons requires BUTTON module id=button_b with hidKey");
            }
            requireValidHidUsageKey(btnB.id, btnB.hidKey, "hidKey");
        }
        int mouseButtonCount = 0;
        int scrollStripCount = 0;
        int shoulderCount = 0;
        int triggerCount = 0;
        int macroCount = 0;
        Set<String> seenModuleIds = new HashSet<>();
        for (GamepadModule m : d.modules) {
            if (m == null || m.id == null || m.type == null) {
                throw new IllegalArgumentException("Invalid module entry");
            }
            if (!seenModuleIds.add(m.id)) {
                throw new IllegalArgumentException("Duplicate module id: " + m.id);
            }
            if (m.scale <= 0 || m.scale > 4.0f) {
                throw new IllegalArgumentException("Module " + m.id + ": scale out of range (0,4]");
            }
            if (m.anchorX < 0 || m.anchorX > 1 || m.anchorY < 0 || m.anchorY > 1) {
                throw new IllegalArgumentException("Module " + m.id + ": anchor must be in [0,1]");
            }
            if (m.moduleAccentArgb != null) {
                int a = argbAlphaFromPackedInt(m.moduleAccentArgb);
                if (a < 64) {
                    throw new IllegalArgumentException("Module " + m.id + ": moduleAccentArgb alpha must be >= 64");
                }
            }
            if (m.displayLabel != null) {
                String dl = m.displayLabel.trim();
                if (!dl.isEmpty()
                        && GamepadCapLabels.codePointCount(dl) > GamepadCapLabels.MAX_CAP_LABEL_CODE_POINTS) {
                    throw new IllegalArgumentException("Module " + m.id + ": displayLabel exceeds "
                            + GamepadCapLabels.MAX_CAP_LABEL_CODE_POINTS + " Unicode code points");
                }
            }
            if (m.displayLabelColorArgb != null) {
                int a = argbAlphaFromPackedInt(m.displayLabelColorArgb);
                if (a < 64) {
                    throw new IllegalArgumentException("Module " + m.id + ": displayLabelColorArgb alpha must be >= 64");
                }
            }
            if (m.scrollStripSensitivity != null
                    && !GamepadLayoutPresetConstants.MODULE_TYPE_SCROLL_STRIP.equals(m.type)) {
                throw new IllegalArgumentException("Module " + m.id + ": scrollStripSensitivity only on SCROLL_STRIP");
            }
            if (m.scrollStripInvertY != null
                    && !GamepadLayoutPresetConstants.MODULE_TYPE_SCROLL_STRIP.equals(m.type)) {
                throw new IllegalArgumentException("Module " + m.id + ": scrollStripInvertY only on SCROLL_STRIP");
            }
            if (m.stickVisualVariant != null) {
                String sv = m.stickVisualVariant.trim();
                if (!sv.isEmpty()) {
                    if (!GamepadLayoutPresetConstants.MODULE_TYPE_STICK_KEY.equals(m.type)
                            && !GamepadLayoutPresetConstants.MODULE_TYPE_STICK_MOUSE.equals(m.type)) {
                        throw new IllegalArgumentException("Module " + m.id + ": stickVisualVariant only on STICK_*");
                    }
                    if (!GamepadLayoutPresetConstants.isAllowedStickVisualVariant(sv)) {
                        throw new IllegalArgumentException("Module " + m.id + ": invalid stickVisualVariant");
                    }
                }
            }
            if (m.buttonCornerRadiusNorm != null
                    && !GamepadLayoutPresetConstants.MODULE_TYPE_BUTTON.equals(m.type)) {
                throw new IllegalArgumentException("Module " + m.id + ": buttonCornerRadiusNorm only on BUTTON");
            }
            if ((m.buttonWidthRatio != null || m.buttonHeightRatio != null || m.buttonRotationDeg != null)
                    && !GamepadLayoutPresetConstants.MODULE_TYPE_BUTTON.equals(m.type)) {
                throw new IllegalArgumentException("Module " + m.id + ": button shape ratios/rotation only on BUTTON");
            }
            if (GamepadLayoutPresetConstants.MODULE_TYPE_STICK_KEY.equals(m.type)
                    || GamepadLayoutPresetConstants.MODULE_TYPE_STICK_MOUSE.equals(m.type)
                    || GamepadLayoutPresetConstants.MODULE_TYPE_DPAD.equals(m.type)) {
                if (!GamepadLayoutPresetConstants.isStickModuleId(m.id)) {
                    throw new IllegalArgumentException("Unknown stick module id: " + m.id);
                }
                if (m.id.startsWith("stick_left_") && !GamepadLayoutPresetConstants.isAuxLeftStickModuleId(m.id)) {
                    throw new IllegalArgumentException("Invalid stick_left_* module id: " + m.id);
                }
                if (GamepadLayoutPresetConstants.isObsoleteRemovedThumbStickId(m.id)) {
                    throw new IllegalArgumentException("Obsolete stick module id (no longer supported): " + m.id);
                }
                if (GamepadLayoutPresetConstants.isAuxLeftStickModuleId(m.id)
                        && GamepadLayoutPresetConstants.MODULE_TYPE_DPAD.equals(m.type)) {
                    String dv = m.dpadVariant != null ? m.dpadVariant.trim().toLowerCase(java.util.Locale.ROOT) : "";
                    if (!GamepadLayoutPresetConstants.DPAD_VARIANT_CROSS.equals(dv)) {
                        throw new IllegalArgumentException("Module " + m.id
                                + ": extra left DPAD supports dpadVariant cross only");
                    }
                }
                if (GamepadLayoutPresetConstants.MODULE_TYPE_DPAD.equals(m.type)) {
                    if (m.dpadVariant == null || m.dpadVariant.trim().isEmpty()) {
                        throw new IllegalArgumentException("Module " + m.id + ": DPAD requires dpadVariant");
                    }
                    if (!GamepadLayoutPresetConstants.isAllowedDpadVariant(m.dpadVariant.trim())) {
                        throw new IllegalArgumentException("Module " + m.id + ": invalid dpadVariant");
                    }
                    String dv = m.dpadVariant.trim().toLowerCase(java.util.Locale.ROOT);
                    if (m.dpadSplitGapRatio != null) {
                        if (Float.isNaN(m.dpadSplitGapRatio) || Float.isInfinite(m.dpadSplitGapRatio)) {
                            throw new IllegalArgumentException("Module " + m.id + ": invalid dpadSplitGapRatio");
                        }
                        if (!GamepadLayoutPresetConstants.DPAD_VARIANT_SPLIT.equals(dv)) {
                            throw new IllegalArgumentException("Module " + m.id
                                    + ": dpadSplitGapRatio is only valid for dpadVariant split");
                        }
                        float g = m.dpadSplitGapRatio;
                        if (g < GamepadLayoutPresetConstants.DPAD_SPLIT_GAP_RATIO_MIN
                                || g > GamepadLayoutPresetConstants.DPAD_SPLIT_GAP_RATIO_MAX) {
                            throw new IllegalArgumentException("Module " + m.id + ": dpadSplitGapRatio out of range");
                        }
                    }
                    if (m.dpadSplitOuterReachRatio != null) {
                        if (Float.isNaN(m.dpadSplitOuterReachRatio) || Float.isInfinite(m.dpadSplitOuterReachRatio)) {
                            throw new IllegalArgumentException("Module " + m.id + ": invalid dpadSplitOuterReachRatio");
                        }
                        if (!GamepadLayoutPresetConstants.DPAD_VARIANT_SPLIT.equals(dv)) {
                            throw new IllegalArgumentException("Module " + m.id
                                    + ": dpadSplitOuterReachRatio is only valid for dpadVariant split");
                        }
                        float o = m.dpadSplitOuterReachRatio;
                        if (o < GamepadLayoutPresetConstants.DPAD_SPLIT_OUTER_REACH_RATIO_MIN
                                || o > GamepadLayoutPresetConstants.DPAD_SPLIT_OUTER_REACH_RATIO_MAX) {
                            throw new IllegalArgumentException("Module " + m.id + ": dpadSplitOuterReachRatio out of range");
                        }
                        float gEff = GamepadLayoutPresetConstants.clampDpadSplitGapRatio(m.dpadSplitGapRatio);
                        if (o <= GamepadLayoutPresetConstants.minOuterReachRatioForGapRatio(gEff) - 0.001f) {
                            throw new IllegalArgumentException("Module " + m.id
                                    + ": dpadSplitOuterReachRatio too small for this dpadSplitGapRatio");
                        }
                    }
                    normalizeDpadCrossArmDecorationOnModule(m);
                }
                if (m.stickMouseSensitivity != null) {
                    if (!GamepadLayoutPresetConstants.MODULE_TYPE_STICK_MOUSE.equals(m.type)) {
                        throw new IllegalArgumentException("Module " + m.id + ": stickMouseSensitivity only on STICK_MOUSE");
                    }
                    float s = m.stickMouseSensitivity;
                    if (Float.isNaN(s) || Float.isInfinite(s) || s < 0.25f || s > 4.0f) {
                        throw new IllegalArgumentException("Module " + m.id + ": stickMouseSensitivity must be in [0.25, 4]");
                    }
                }
                if ((GamepadLayoutPresetConstants.MODULE_TYPE_STICK_KEY.equals(m.type)
                        || GamepadLayoutPresetConstants.MODULE_TYPE_DPAD.equals(m.type))
                        && (m.stickUpKey == null || m.stickLeftKey == null
                        || m.stickDownKey == null || m.stickRightKey == null)) {
                    throw new IllegalArgumentException("Module " + m.id + ": STICK_KEY/DPAD needs four direction keys");
                }
                if (GamepadLayoutPresetConstants.MODULE_TYPE_STICK_KEY.equals(m.type)
                        || GamepadLayoutPresetConstants.MODULE_TYPE_DPAD.equals(m.type)) {
                    requireValidHidUsageKey(m.id, m.stickUpKey, "stickUpKey");
                    requireValidHidUsageKey(m.id, m.stickLeftKey, "stickLeftKey");
                    requireValidHidUsageKey(m.id, m.stickDownKey, "stickDownKey");
                    requireValidHidUsageKey(m.id, m.stickRightKey, "stickRightKey");
                }
                if (m.stickCenterKey != null) {
                    if (!GamepadLayoutPresetConstants.MODULE_TYPE_STICK_KEY.equals(m.type)
                            && !GamepadLayoutPresetConstants.MODULE_TYPE_DPAD.equals(m.type)) {
                        throw new IllegalArgumentException("Module " + m.id + ": stickCenterKey only on STICK_KEY/DPAD");
                    }
                    requireValidHidUsageKey(m.id, m.stickCenterKey, "stickCenterKey");
                }
                if (m.stickPointerCenterKey != null) {
                    if (!GamepadLayoutPresetConstants.MODULE_TYPE_STICK_MOUSE.equals(m.type)) {
                        throw new IllegalArgumentException("Module " + m.id + ": stickPointerCenterKey only on STICK_MOUSE");
                    }
                    requireValidHidUsageKey(m.id, m.stickPointerCenterKey, "stickPointerCenterKey");
                }
                if (m.stickPointerCenterMouseMask != null) {
                    if (!GamepadLayoutPresetConstants.MODULE_TYPE_STICK_MOUSE.equals(m.type)) {
                        throw new IllegalArgumentException("Module " + m.id
                                + ": stickPointerCenterMouseMask only on STICK_MOUSE");
                    }
                    int mk = m.stickPointerCenterMouseMask;
                    if (mk != 1 && mk != 2 && mk != 4) {
                        throw new IllegalArgumentException("Module " + m.id
                                + ": stickPointerCenterMouseMask must be 1, 2, or 4");
                    }
                }
            } else if (GamepadLayoutPresetConstants.MODULE_TYPE_BUTTON.equals(m.type)) {
                if (m.hidKey == null) {
                    throw new IllegalArgumentException("Module " + m.id + ": BUTTON needs hidKey");
                }
                requireValidHidUsageKey(m.id, m.hidKey, "hidKey");
                if (!m.id.matches("button_[a-z0-9]+")) {
                    throw new IllegalArgumentException("Invalid button id: " + m.id);
                }
                if (m.buttonCornerRadiusNorm != null) {
                    if (m.buttonCornerRadiusNorm.isNaN() || m.buttonCornerRadiusNorm.isInfinite()) {
                        throw new IllegalArgumentException("Module " + m.id + ": invalid buttonCornerRadiusNorm");
                    }
                    float c = m.buttonCornerRadiusNorm;
                    if (c < GamepadLayoutPresetConstants.BUTTON_CORNER_RADIUS_NORM_MIN
                            || c > GamepadLayoutPresetConstants.BUTTON_CORNER_RADIUS_NORM_MAX) {
                        throw new IllegalArgumentException("Module " + m.id + ": buttonCornerRadiusNorm out of range");
                    }
                }
                if (m.buttonWidthRatio != null) {
                    if (m.buttonWidthRatio.isNaN() || m.buttonWidthRatio.isInfinite()) {
                        throw new IllegalArgumentException("Module " + m.id + ": invalid buttonWidthRatio");
                    }
                    float w = m.buttonWidthRatio;
                    if (w < GamepadLayoutPresetConstants.BUTTON_WIDTH_RATIO_MIN
                            || w > GamepadLayoutPresetConstants.BUTTON_WIDTH_RATIO_MAX) {
                        throw new IllegalArgumentException("Module " + m.id + ": buttonWidthRatio out of range");
                    }
                }
                if (m.buttonHeightRatio != null) {
                    if (m.buttonHeightRatio.isNaN() || m.buttonHeightRatio.isInfinite()) {
                        throw new IllegalArgumentException("Module " + m.id + ": invalid buttonHeightRatio");
                    }
                    float hh = m.buttonHeightRatio;
                    if (hh < GamepadLayoutPresetConstants.BUTTON_HEIGHT_RATIO_MIN
                            || hh > GamepadLayoutPresetConstants.BUTTON_HEIGHT_RATIO_MAX) {
                        throw new IllegalArgumentException("Module " + m.id + ": buttonHeightRatio out of range");
                    }
                }
                if (m.buttonRotationDeg != null) {
                    if (m.buttonRotationDeg.isNaN() || m.buttonRotationDeg.isInfinite()) {
                        throw new IllegalArgumentException("Module " + m.id + ": invalid buttonRotationDeg");
                    }
                }
            } else if (GamepadLayoutPresetConstants.MODULE_TYPE_TOUCHPAD.equals(m.type)) {
                if (!GamepadLayoutPresetConstants.isTouchpadModuleId(m.id)) {
                    throw new IllegalArgumentException("Invalid TOUCHPAD id (expected touchpad_<n>): " + m.id);
                }
                if (m.widthNorm == null || m.heightNorm == null
                        || m.widthNorm <= 0 || m.widthNorm > 1 || m.heightNorm <= 0 || m.heightNorm > 1) {
                    throw new IllegalArgumentException("Module " + m.id + ": TOUCHPAD needs widthNorm/heightNorm in (0,1]");
                }
            } else if (GamepadLayoutPresetConstants.MODULE_TYPE_SCROLL_STRIP.equals(m.type)) {
                scrollStripCount++;
                if (!GamepadLayoutPresetConstants.isScrollStripModuleId(m.id)) {
                    throw new IllegalArgumentException("Invalid SCROLL_STRIP id (expected scroll_strip_<n>): " + m.id);
                }
                if (m.widthNorm == null || m.heightNorm == null
                        || m.widthNorm <= 0 || m.widthNorm > 1 || m.heightNorm <= 0 || m.heightNorm > 1) {
                    throw new IllegalArgumentException("Module " + m.id + ": SCROLL_STRIP needs widthNorm/heightNorm in (0,1]");
                }
                if (m.scrollStripSensitivity != null) {
                    float s = m.scrollStripSensitivity;
                    if (Float.isNaN(s) || Float.isInfinite(s) || s < 0.25f || s > 4.0f) {
                        throw new IllegalArgumentException("Module " + m.id + ": scrollStripSensitivity must be in [0.25, 4]");
                    }
                }
            } else if (GamepadLayoutPresetConstants.MODULE_TYPE_MOUSE_BUTTON.equals(m.type)) {
                mouseButtonCount++;
                boolean canonicalMouseBtn = GamepadLayoutPresetConstants.MOUSE_BTN_LEFT_ID.equals(m.id)
                        || GamepadLayoutPresetConstants.MOUSE_BTN_MIDDLE_ID.equals(m.id)
                        || GamepadLayoutPresetConstants.MOUSE_BTN_RIGHT_ID.equals(m.id);
                if (!canonicalMouseBtn && !GamepadLayoutPresetConstants.isMouseButtonCopyModuleId(m.id)) {
                    throw new IllegalArgumentException("Invalid MOUSE_BUTTON id: " + m.id);
                }
                if (m.mouseButton == null || m.mouseButton < 1 || m.mouseButton > 3) {
                    throw new IllegalArgumentException("Module " + m.id + ": MOUSE_BUTTON needs mouseButton 1–3");
                }
                if (canonicalMouseBtn) {
                    if ((GamepadLayoutPresetConstants.MOUSE_BTN_LEFT_ID.equals(m.id) && m.mouseButton != 1)
                            || (GamepadLayoutPresetConstants.MOUSE_BTN_MIDDLE_ID.equals(m.id) && m.mouseButton != 2)
                            || (GamepadLayoutPresetConstants.MOUSE_BTN_RIGHT_ID.equals(m.id) && m.mouseButton != 3)) {
                        throw new IllegalArgumentException("Module " + m.id + ": id does not match mouseButton value");
                    }
                }
            } else if (GamepadLayoutPresetConstants.MODULE_TYPE_SHOULDER.equals(m.type)) {
                shoulderCount++;
                if (m.hidKey == null) {
                    throw new IllegalArgumentException("Module " + m.id + ": SHOULDER needs hidKey");
                }
                requireValidHidUsageKey(m.id, m.hidKey, "hidKey");
                if (!GamepadLayoutPresetConstants.SHOULDER_L_ID.equals(m.id)
                        && !GamepadLayoutPresetConstants.SHOULDER_R_ID.equals(m.id)) {
                    throw new IllegalArgumentException("SHOULDER id must be shoulder_l or shoulder_r");
                }
            } else if (GamepadLayoutPresetConstants.MODULE_TYPE_TRIGGER.equals(m.type)) {
                triggerCount++;
                if (m.hidKey == null) {
                    throw new IllegalArgumentException("Module " + m.id + ": TRIGGER needs hidKey");
                }
                requireValidHidUsageKey(m.id, m.hidKey, "hidKey");
                if (!GamepadLayoutPresetConstants.TRIGGER_L_ID.equals(m.id)
                        && !GamepadLayoutPresetConstants.TRIGGER_R_ID.equals(m.id)) {
                    throw new IllegalArgumentException("TRIGGER id must be trigger_l or trigger_r");
                }
                if (m.triggerVariant != null && !m.triggerVariant.trim().isEmpty()
                        && !GamepadLayoutPresetConstants.isAllowedTriggerVariant(m.triggerVariant.trim())) {
                    throw new IllegalArgumentException("Module " + m.id + ": invalid triggerVariant");
                }
            } else if (GamepadLayoutPresetConstants.MODULE_TYPE_MACRO.equals(m.type)) {
                macroCount++;
                if (m.macroId == null) {
                    throw new IllegalArgumentException("Module " + m.id + ": MACRO needs macroId");
                }
                // Validate trigger mode if specified
                if (m.macroTriggerMode != null && !m.macroTriggerMode.trim().isEmpty()) {
                    String mode = m.macroTriggerMode.trim();
                    if (!"tap".equals(mode) && !"long".equals(mode) && !"combo".equals(mode)) {
                        throw new IllegalArgumentException("Module " + m.id + ": invalid macroTriggerMode '" + mode + "'");
                    }
                    // combo mode requires macroComboKey
                    if ("combo".equals(mode) && m.macroComboKey == null) {
                        throw new IllegalArgumentException("Module " + m.id + ": combo trigger requires macroComboKey");
                    }
                }
            } else {
                throw new IllegalArgumentException("Unknown module type: " + m.type);
            }
            if (GamepadGestureLock.moduleGesturesEnabled(m)) {
                if (!GamepadGestureLock.gesturesAllowedModuleType(m.type)) {
                    throw new IllegalArgumentException(
                            "Module " + m.id
                                    + ": keyboardHoldLock / gestureLock is only valid for BUTTON, SHOULDER, TRIGGER, or MOUSE_BUTTON");
                }
            }
            GamepadGestureLock.validateGestureLockOnModule(m);
            validateModuleGestureTimingFields(m);
        }
        if (mouseButtonCount > GamepadLayoutPresetConstants.MAX_MOUSE_BUTTON_MODULES) {
            throw new IllegalArgumentException("Too many MOUSE_BUTTON modules (max "
                    + GamepadLayoutPresetConstants.MAX_MOUSE_BUTTON_MODULES + ")");
        }
        if (scrollStripCount > GamepadLayoutPresetConstants.MAX_SCROLL_STRIP_MODULES) {
            throw new IllegalArgumentException("Too many SCROLL_STRIP modules (max "
                    + GamepadLayoutPresetConstants.MAX_SCROLL_STRIP_MODULES + ")");
        }
        if (shoulderCount > GamepadLayoutPresetConstants.MAX_SHOULDER_MODULES) {
            throw new IllegalArgumentException("Too many SHOULDER modules (max "
                    + GamepadLayoutPresetConstants.MAX_SHOULDER_MODULES + ")");
        }
        if (triggerCount > GamepadLayoutPresetConstants.MAX_TRIGGER_MODULES) {
            throw new IllegalArgumentException("Too many TRIGGER modules (max "
                    + GamepadLayoutPresetConstants.MAX_TRIGGER_MODULES + ")");
        }
        if (macroCount > GamepadLayoutPresetConstants.MAX_MACRO_MODULES) {
            throw new IllegalArgumentException("Too many MACRO modules (max "
                    + GamepadLayoutPresetConstants.MAX_MACRO_MODULES + ")");
        }
    }

    /** ARGB packed int; JVM-safe (no {@code android.graphics.Color} stub needed in unit tests). */
    private static int argbAlphaFromPackedInt(int colorArgb) {
        return (colorArgb >>> 24) & 0xFF;
    }

    private static void validateModuleGestureTimingFields(@NonNull GamepadModule m) throws IllegalArgumentException {
        boolean hasAny = m.gestureLockMinPressMs != null
                || m.gestureLockDiagonalRadiusScale != null
                || m.turboPulsePeriodMs != null;
        if (!hasAny) {
            return;
        }
        if (!GamepadGestureLock.gesturesAllowedModuleType(m.type)) {
            throw new IllegalArgumentException(
                    "Module "
                            + m.id
                            + ": gestureLockMinPressMs / gestureLockDiagonalRadiusScale / turboPulsePeriodMs are only valid for BUTTON, SHOULDER, TRIGGER, or MOUSE_BUTTON");
        }
        if (m.gestureLockMinPressMs != null) {
            int g = m.gestureLockMinPressMs;
            if (g < 0 || g > 1000) {
                throw new IllegalArgumentException(
                        "Module " + m.id + ": gestureLockMinPressMs must be in [0, 1000] when set");
            }
        }
        if (m.gestureLockDiagonalRadiusScale != null) {
            float s = m.gestureLockDiagonalRadiusScale;
            if (Float.isNaN(s) || Float.isInfinite(s) || s < 0.5f || s > 3.0f) {
                throw new IllegalArgumentException(
                        "Module " + m.id + ": gestureLockDiagonalRadiusScale must be in [0.5, 3] when set");
            }
        }
        if (m.turboPulsePeriodMs != null) {
            int t = m.turboPulsePeriodMs;
            if (t < GamepadGestureLockSensitivity.TURBO_PULSE_PERIOD_MS_MIN
                    || t > GamepadGestureLockSensitivity.TURBO_PULSE_PERIOD_MS_MAX) {
                throw new IllegalArgumentException(
                        "Module "
                                + m.id
                                + ": turboPulsePeriodMs must be in ["
                                + GamepadGestureLockSensitivity.TURBO_PULSE_PERIOD_MS_MIN
                                + ", "
                                + GamepadGestureLockSensitivity.TURBO_PULSE_PERIOD_MS_MAX
                                + "] when set");
            }
        }
    }

    private static void validateMetaCreator(@Nullable Meta meta) throws IllegalArgumentException {
        if (meta == null || meta.creator == null) {
            return;
        }
        String c = meta.creator.trim();
        if (c.isEmpty()) {
            meta.creator = null;
            return;
        }
        if (c.length() > GamepadLayoutPresetConstants.META_CREATOR_MAX_CHARS) {
            throw new IllegalArgumentException(
                    "meta.creator exceeds " + GamepadLayoutPresetConstants.META_CREATOR_MAX_CHARS + " characters");
        }
        for (int i = 0; i < c.length(); i++) {
            char ch = c.charAt(i);
            if (ch == '\n' || ch == '\r' || ch == '\t') {
                throw new IllegalArgumentException("meta.creator must not contain line breaks or tabs");
            }
        }
        meta.creator = c;
    }

    /**
     * Validates and normalizes {@code meta.creator} (trim, length, no line breaks) for UI / prefs persistence.
     */
    public static void validateMetaCreatorForUi(@NonNull Meta meta) throws IllegalArgumentException {
        validateMetaCreator(meta);
    }

    private static void validateBackgroundEmbed(LayoutGlobals L) {
        String enc = trimOrNull(L.backgroundImageEncoding);
        String mime = trimOrNull(L.backgroundImageMediaType);
        String data = stripBase64Whitespace(L.backgroundImageData);
        boolean hasData = data != null && !data.isEmpty();
        boolean any = enc != null || mime != null || hasData;
        if (!any) {
            return;
        }
        if (enc == null || mime == null || !hasData) {
            throw new IllegalArgumentException(
                    "layout backgroundImageEncoding, backgroundImageMediaType, and backgroundImageData must all be set together");
        }
        if (!GamepadLayoutPresetConstants.BACKGROUND_EMBED_ENCODING_BASE64.equalsIgnoreCase(enc)) {
            throw new IllegalArgumentException("Unsupported backgroundImageEncoding");
        }
        if (!GamepadLayoutPresetConstants.isAllowedBackgroundEmbedMediaType(mime)) {
            throw new IllegalArgumentException("Unsupported backgroundImageMediaType");
        }
        if (data.length() > GamepadLayoutPresetConstants.MAX_BACKGROUND_EMBED_BASE64_CHARS) {
            throw new IllegalArgumentException("backgroundImageData too large");
        }
    }

    private static void validateBackgroundFillAndPattern(LayoutGlobals L) {
        if (L.backgroundPattern != null) {
            String raw = L.backgroundPattern.trim();
            if (raw.isEmpty()) {
                L.backgroundPattern = null;
            } else if (!GamepadLayoutPresetConstants.isAllowedBackgroundPattern(raw)) {
                throw new IllegalArgumentException("layout.backgroundPattern is not a known pattern id");
            } else if (GamepadLayoutPresetConstants.BACKGROUND_PATTERN_NONE.equalsIgnoreCase(raw)) {
                L.backgroundPattern = null;
            } else {
                L.backgroundPattern = raw.toLowerCase(java.util.Locale.ROOT);
            }
        }
    }

    @Nullable
    private static String trimOrNull(@Nullable String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    @Nullable
    private static String stripBase64Whitespace(@Nullable String s) {
        if (s == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!Character.isWhitespace(c)) {
                sb.append(c);
            }
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    @Nullable
    private static GamepadModule findModule(List<GamepadModule> modules, String id) {
        for (GamepadModule m : modules) {
            if (m != null && id.equals(m.id)) {
                return m;
            }
        }
        return null;
    }
}
