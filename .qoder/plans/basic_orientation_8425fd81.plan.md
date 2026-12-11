# KM Basic: Portrait + Landscape for Keyboard, Touchpad, Numpad

## Summary
All three Basic sub-modes rotate freely with the device (no per-submode orientation locks). Landscape keyboard/numpad keep today's designs. New work: a portrait keyboard deck with a `123` counterpart page, a landscape touchpad layout (buttons left column, pad right), and removal of the forced-landscape entry/guide paths.

## Worktree setup (step 0)
```bash
cd /Users/billywang/project/openterface/app/KeyCmd/Openterface_KeyCmd_Android
git worktree add .worktree-basic-orientation -b ux-dev-261212-basic-orientation main
cp local.properties .worktree-basic-orientation/local.properties
```
All edits happen inside `.worktree-basic-orientation` (same precedent as existing `.worktree-main`; it will show as untracked in the parent tree).

## Orientation policy
`KeyboardMouseFragment` currently locks: keyboard -> `SENSOR_LANDSCAPE`, touchpad -> portrait-pair sensor listener, numpad -> `FULL_SENSOR`.
- Delete `applyOrientationForCurrentSubmode()`, `isPortraitPairLockedSubmode()`, the `portraitPairOrientationListener` block (`ensurePortraitPairOrientationListenerEnabled`, `syncPortraitPairLockFromDisplayRotation`, `updatePortraitPairLockFromSensorDegrees`, `applyPortraitPairLockIfChanged`, `disablePortraitPairOrientationListener`), and `updateKbMouseHostVisibilityForCurrentState()` plus its calls.
- In `onResume()`/`onPause()` keep exactly one policy: `setRequestedOrientation(FULL_SENSOR)` (ignores the user's rotation lock, matching today's numpad behaviour; document why in a comment).
- Drop now-unused imports (`SensorManager`, `OrientationEventListener`, `Surface`, `Display`, `DisplayCompat`).

## Portrait keyboard deck — `BasicPhysicalKeyboardView`
Portrait has ~740dp height but ~360dp width, so 12–14 column rows cannot survive. The view gets an orientation-aware build (`Configuration.ORIENTATION_PORTRAIT` in `bind()`), while landscape rows stay byte-identical.

Deck composition, bottom-anchored inside the existing view (children of the same vertical `LinearLayout`):
1. flex spacer (`height=0, weight=1`)
2. status card (`wrap_content`): read-only latch chips for Ctrl/Shift/Alt/Cmd that light up via `refreshModifierVisuals()`, plus the existing Openterface wordmark (`ic_openterface_wordmark`, tint `text_secondary`, alpha 0.82) — the "quiet upper deck" so latched modifiers are always visible and never covered by a finger.
3. key rows, fixed heights (`newFixedRow(dimen)` sibling to the existing weighted `newRow(float)`).

Page 1 `ABC` (default), 5 rows with 10–11 columns (~30–32dp cells at 390dp):

| Row | Keys | Height |
| --- | --- | --- |
| 1 | `Q W E R T Y U I O P` | `basic_keyboard_portrait_row_height` 56dp |
| 2 | `A S D F G H J K L ; '` | 56dp |
| 3 | `Shift Z X C V B N M , . Shift` | 56dp |
| 4 | `Esc Tab Caps [ ] \ /` + `⌫` | `basic_keyboard_portrait_util_row_height` 48dp |
| 5 | `123` `Ctrl` `Alt` `Cmd` `Space` (wordmark icon) arrows cluster `Enter` | 56dp |

Page 2 `123` (toggled by the same leftmost bottom key, which becomes `ABC`), same 5-row height so the deck does not jump:

| Row | Keys |
| --- | --- |
| 1 | `` ` 1 2 3 4 5 6 7 8 9 0 - = `` (hints `~ ! @ # $ % ^ & * ( ) _ +`) |
| 2 | `[ ] \ ; ' , . /` + `⌫` |
| 3 | `Esc Tab Caps F1 F2 F3 F4` |
| 4 | `F5 F6 F7 F8 F9 F10 F11 F12` |
| 5 | `ABC` + the same modifier/space/arrows/Enter row |

Implementation notes:
- Reuse every existing wiring helper unchanged: `inflateKey`, `applyKeyCellMargins`, `createArrowCluster`, `wireKeyedRepeatOrHold`, `wireShiftKey`, `wireMacAwareCapsKey`, `wireBottomModifier`, `applySpaceBarBrandIconLayout`.
- New fields: `boolean portraitDeck`, `int portraitPage` (session only, never persisted; resets to `ABC` when returning to portrait). Page toggle = `wireTap(k, () -> { clearChordHoldState(); portraitPage = other; rebuildPortraitDeck(); })`; latched modifiers survive because `stickyModMask`/`KmBasicHoldLockController` live outside the views. `rebuildPortraitDeck()` reuses the existing clear/rebuild sequence from `bind()` and ends with `refreshModifierVisuals()`.
- Shift/caps/ctrl/alt/win view refs (`shiftKeyLeft`, `shiftKeyRight`, `capsKeyView`, `ctrlModifierKeys`, …) must be reset before each rebuild so `refreshModifierVisuals()` never touches detached views.
- Deck width guard for tablets/large phones: `basic_keyboard_portrait_deck_max_width` (600dp) applied as the view's `lp.width` + `layout_gravity=center_horizontal` from `BasicKeyboardFragment.onViewCreated`/`onConfigurationChanged` when portrait.
- Label sizing: convert `basic_key_label` in `basic_key_button.xml` to `androidx.appcompat.widget.AppCompatTextView` with `app:autoSizeTextType="uniform"`, `app:autoSizeMinTextSize="9sp"`, `app:autoSizeMaxTextSize="@dimen/basic_keyboard_key_text_size"` so `Caps`/`Shift`/`Space` fit 30dp cells; hint text uses `@dimen/basic_keyboard_hint_text_size`. Add the two dimens to `values/dimens.xml` (14sp / 10sp) and `values-land/dimens.xml` (16sp / 12sp).
- `BasicKeyboardFragment` needs no rebuild logic (it already calls `bindKeyboard()` on `onConfigurationChanged`); only the deck-width/gravity handling is added.

## Landscape touchpad
New `app/src/main/res/layout-land/fragment_basic_touchpad.xml`, same IDs as the portrait file:
- `[L/M/R vertical column, weight 1, left] [ pad FrameLayout, weight 3 ]`; the column stacks `L`, `M`, `R` with 8dp gaps, each `weight 1` (L/R `1.2`), min width `@dimen/basic_touchpad_mouse_column_horizontal_padding`-based padding.
- The pad block keeps `km_basic_touchpad_surface` + `TouchPadView` + `BasicPortraitScrollStripView` (now at the pad's right edge) + brand wordmark at the bottom, so the strip sits between pad and screen edge as today.
- `BasicTouchpadFragment`: switch to the same host pattern as `BasicNumPadFragment` (inflate into a host `FrameLayout` in `onCreateView`, shared `inflateAndWireTouchpad()`), re-inflate in `onConfigurationChanged`, and `mouseStripBinder.detach()` before re-attaching. Portrait XML stays unchanged.

## Numpad
`layout/` (5×8) and `layout-land/` (8×5) already exist, and `FULL_SENSOR` is already applied. Work here is verification plus polish only: confirm the landscape variant renders after rotation in the new free-rotation model (earlier `artifacts/mode-pages` shots captured the keyboard because the quick-start guide forced keyboard + landscape), fix any margin/text overflow found, and keep the re-inflate path.

## MainActivity / guide
- Remove `shouldLockLandscapeForKmBasicKeyboardIntent(...)`, `initialSubmodeImpliesFullKeyboard(...)` and the three `setRequestedOrientation(SENSOR_LANDSCAPE)` calls (onCreate ~457, `showKeyboardMouseFragment` ~1988, `showKmBasicQuickStartOverlay` ~2718) so entering Basic keeps the current orientation and the tour no longer rotates the device.
- `ModeTutorialSteps.kmBasicQuickStart` step targets `R.id.basic_physical_keyboard` / `basic_keyboard_surface` stay valid in portrait; verify overlay anchor + `450` offset still point at the deck.

## Harness, strings, docs
- `scripts/screenshot-capture/actions/mode_pages_capture.actions`: add `PREPARE_CAPTURE` before each `LAUNCH_KM_BASIC` (stale tutorial pref was why numpad shots showed the keyboard) and add `07-km-basic-keyboard-portrait`, `08-km-basic-keyboard-portrait-123`, `09-km-basic-touchpad-landscape`; keep the existing six.
- New strings: `kb_basic_keyboard_page_123_cd`, `kb_basic_keyboard_page_abc_cd` in `values/strings.xml`, propagated with `scripts/generate_translated_strings.py` (or the repo's usual locale pass).
- `CHANGELOG.md`: one entry for Basic orientation support. `docs/USER_GUIDE.md` Orientation section: note KM Basic sub-modes now follow device rotation.

## Verification
1. `./gradlew :app:assembleDebug` in the worktree; fix lint/warnings touched by the change.
2. Install and capture via `scripts/emulator_install_debug_restart.sh` + `scripts/screenshot-capture/capture_mode_page_screenshots.sh` into `artifacts/basic-orientation/`; inspect: keyboard portrait (both pages), keyboard landscape (unchanged), touchpad portrait (unchanged) + landscape, numpad portrait + landscape.
3. Manual matrix on device/emulator: rotate in each submode while holding a latched modifier (state must survive); page toggle keeps latch; key preview + hold-lock popup positions in portrait; top-row preview not clipped; touchpad L/M/R + strip scrolling in landscape; chrome tabs selectable in both orientations.
4. Regression: KM Pro (composite/split), Gamepad, Terminal still lock/reset orientation as before; leaving Basic restores normal rotation.

## Non-goals / risks
- KM Pro landscape/portrait logic untouched.
- `FULL_SENSOR` ignores the user's rotation lock (consistent with today's numpad); switch to `UNSPECIFIED` only if that is preferred later.
- Portrait deck leaves a calm upper area by design; if it feels too empty in review, the follow-up is the pad-on-top hybrid (not in this plan).