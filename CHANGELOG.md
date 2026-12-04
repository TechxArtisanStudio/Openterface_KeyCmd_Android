# Changelog

All notable changes to this project are documented in this file.

The format is inspired by [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## Unreleased

### Connection & Security

- **Pairing & Security panel**: The connection sheet's **Pairing & Security** row is now functional over **USB serial** and an **encrypted BLE link** (firmware CH9329 command `0x22`). The panel mirrors the iOS screen: **paired phones** count with a slot-full warning (sub `0x03`), the current **6-digit pairing PIN** with hide / copy / share (sub `0x07`), **Change Pairing PIN** with a masked confirmation flow (sub `0x04`), **Forget Pairing on This Phone** (clears the app-side record and disconnects; BLE sessions only), and **Reset Pairing and Restart** behind a confirmation dialog (sub `0x02` — erases all bonds, restores the default PIN **666666**, keeps one pairing slot, then reboots the device). Success and error responses (`0xA2` / `0xE2`) are routed through `Ch9329InboundParser` to `PairingCodeManager`, which is covered by golden-frame unit tests. Unencrypted BLE links are dropped by the firmware, so the panel reports a timeout with a hint to pair first.
- **One-time invite code**: The **Pairing & Security** panel can hand the device over to another phone without revealing the permanent PIN. **Issue invite code** sends `0x22` sub `0x0A` with a 300 s TTL (the firmware clamps to 30–600 s) and shows the six-digit code in large type with **Copy**, **Share code**, the local expiry time and **Cancel invite** (sub `0x0B`). The panel counts down and clears itself when the code expires; the expiry line turns red for the last minute. Reopening the panel (or returning from the background) restores the remaining lifetime from the invite status query (sub `0x0C`) without dropping digits this session already showed; the digits are withheld across processes because the firmware only returns them once, at issue time. The on-open probe stays silent on firmware that answers with an error or not at all. A `0xE2` on an invite command is reported inline under the section: `0xE3` (unsupported) shows the firmware-upgrade prompt, any other status shows the code that was refused plus a note when the pairing limit is still 1 — invites need a limit of 2 or more, which is a USB-only setting. Timeouts and malformed replies get their own inline messages and leave the controls tappable for a retry. Nothing is persisted: the code lives in the device's RAM and is consumed by the first successful pairing, which also disconnects the previous phone. Golden frames, lifetime clamping and both parsers are covered by unit tests.
- **Pairing reset that stays empty**: A `0x02` erase only helps while nothing reconnects — the device comes back with an empty table, and the next link re-pairs with the phone's still stored bond and writes a fresh record straight back, which is why the panel could report `2 of N` right after a reset. Automatic reconnects (`BluetoothService.scheduleReconnect()`, `BluetoothAutoConnectManager.startAutoConnect()`) now stand down for 30 s after a reset, so the empty table can be read, the limit raised over USB, and the phone re-paired deliberately. The panel no longer just closes: it shows a post-reset screen (the PIN is back to **666666**, forget the device in the system Bluetooth settings, pair the new phone, change the PIN), and **Forget Pairing** explains the same split — the app can only drop its own record, because `BluetoothDevice.removeBond()` needs a privileged permission, so the system-level bond has to be removed in Settings. Invite handovers keep every implicit reconnect (`scheduleReconnect()`, `sendData()`, `reconnectNow()`) out while a code is outstanding, and the panel reclaims the link for 20 s when the code is cancelled or replaced.
- **Stale link recovery**: A dead-but-referenced transport no longer turns into "restart the app". The USB reader thread previously `break`-ed on any `IOException` and kept `usbPort` non-null, so `isConnected()` stayed `CONNECTED` while nothing was ever read again — every panel request ended in a bogus "No response from device". It now closes the stale port, clears the reference, reports the disconnect and lets the caller fall back. `UsbModeManager.sendCommand()` also falls back to BLE when the USB write throws and returns whether the frame reached a transport, so the panel can say "Disconnected before the device responded" instead of waiting out a timeout. Finally, an unanswered read request rebuilds the BLE link once (new GATT handle, new encryption handshake, `BluetoothService.reconnectNow()`) and resends the same request, which is what a full app restart used to be needed for. Writes (PIN save, factory reset) are never retried automatically, and a 30 s guard prevents reconnect loops.
- **Rename Device (iOS-style)**: Replaces the old alert dialog with a sheet that mirrors the iOS companion screen: a **Cancel** pill, the current **Device Name**, a **New name** field with a live `x/20` UTF-8 byte counter, **Reset to Factory Name**, and a full-width orange **Save**. Names are validated in `BleNameManager` (1–20 UTF-8 bytes after trimming, no C0/C1/DEL control characters, no invisible format characters, no unpaired surrogates) before command `0x23` is sent; **Reset to Factory Name** sends `0x31` with payload `0x00` behind a confirmation, and both paths run over **USB serial** and **BLE**. Responses `0xA3`/`0xE3` and `0xB1`/`0xF1` are routed through `Ch9329InboundParser` and `ConnectionManager` with a 5 s timeout. Because the OUI filter was removed, BLE scanning and auto-reconnect now accept the **0xFFF0 service UUID** (still advertised after a rename) in addition to the name pattern and known MACs; the unused `0xFFE0` service constant in `BluetoothService` was removed. The `0xFFF0` rule is **temporary** and must be replaced once the product UUID is confirmed (see `OpenterfaceBleDeviceNames.SERVICE_UUIDS`; it is the WCH SDK default and not unique to this hardware). The new name validation, golden frames and UUID matching are covered by unit tests.

### Documentation

- **USER_GUIDE:** Settings entry point (navigation drawer **Settings** row), **Connection** steps (USB/BLE from the header connection sheet, not removed General buttons), **General** settings list (auto-connect, display, theme — not connection type pickers), build JDK note (**17+**), technical **version** row (points at `app/build.gradle` instead of a stale `1.0`), product intro link (**openterface.com** + repo). **video_script:** in-app name **KeyCmd** (replaces **KeyMod**). Older changelog entries may still say **KeyMod** where that matched the release at the time.

### Keyboard & Mouse Pro

- Removed the fourth fixed-strip swipe page (hub quick toggles for Row 1 profiles and Rows 2–3 strip profiles). Preference files for those legacy slots may still exist on disk; switching profiles uses **Keyboard & Mouse Pro** setup and **Shortcut Hub** as before. **Keyboard strip preset** JSON may still declare `fixedRowBuiltinPages: 4` from older exports; it is accepted on import and normalized to **3**.

### Gamepad

- **Cross-device layouts**: On the gamepad canvas, **BUTTON**, **STICK_*** / **DPAD**, **MOUSE_BUTTON** (touchpad L/M/R), and **SHOULDER** / **TRIGGER** module **draw sizes** scale with the smaller **content** edge (`min(width, height)` after safe-area insets), using **800 px** as the reference min-edge (legacy fixed-pixel bases matched that order of magnitude). Very small or very large surfaces are **clamped** so controls stay tappable. **TOUCHPAD** size is unchanged (it already uses `widthNorm` / `heightNorm`). **Preset JSON** is unchanged—no new export fields.

## [0.15] — 2026-05-09

### Release summary (pull request and GitHub release)

KeyMod **0.15** (`versionCode` **15**) ships the **gamepad** preset pipeline (**preset store v7**, layout schema **v6**–**v7**), **multi-touchpad** layouts, touchpad **mouse button** sizing, the **Keyboard & Mouse (Basic)** tier (keyboard, numpad, touchpad, and IME with shared HID helpers, haptics, long-press repeat, and key preview), and **KeyMod** branding on the welcome flow and build artifacts while keeping **`com.openterface.keymod`** for in-place upgrades. Recent **gamepad UI** work includes preset list fixes, **AppCompat** preset picker, bundled **emu-6** layout, **navigation drawer** edge lock in gamepad mode, diagonal gesture tuning, **export creator** i18n, and **toolbar** order (**preset cycle** before **active preset** dropdown). **Keyboard & Mouse Pro** (composite) is unchanged. See **Full change list** for breaking migrations.

### Highlights

- **Gamepad**: Preset **v7** store and schema **v6** / **v7** (optional **`stick_left`**, classic and two-buttons built-ins removed from disk); **multi-touchpads**; aux stick defaults; **mouse button** scale and **`touchpadMouseButtonScale`**.
- **Keyboard & Mouse (Basic)**: Dedicated surfaces, portrait/landscape numpad, IME **ASCII-only** send gate, immersive behavior while Basic is visible; full keyboard insets, **long-press repeat**, **key preview**.
- **Branding**: **KeyMod** app name, welcome wordmark, **KeyMod** APK/CI artifact prefix.
- **Gamepad UI**: Preset picker and list UX, **chrome bar** puts **cycle preset** left of **preset dropdown**.

### Full change list

- **Gamepad (breaking)**: Preset store **v7** removes the built-in **Two buttons** (`preset_two_buttons`) and **Classic_1–Classic_4** layouts (`preset_classic_*`) from the on-disk index and deletes their JSON files. If the active preset was one of those, the app switches to **`preset_default`** and applies it. Only **`preset_default`** remains **deletion-protected**; the classic factory-reset toolbar control and overflow **Reset layout** action are removed with those presets.
- **Gamepad (breaking)**: Preset schema **v6** removes optional extra-thumb module ids (`stick_key_extra`, `stick_aux_*`). Upgrading **v5 → v6** renames a lone `stick_key_extra` back to **`stick_right`** and drops duplicate extras when both slots exist. The **Add module** menu no longer offers an extra thumb; **right stick** pointer (mouse) mode keeps per-module **`stickMouseSensitivity`** and the in-dialog pointer sensitivity slider.
- **Gamepad (breaking)**: Preset schema **v7** — **`stick_left`** is optional (a layout may have **no** left-thumb modules). **v6 → v7** is a no-op version bump. **Add module → D-Pad / Stick** inserts **`stick_left`** when that id is missing, otherwise **`stick_left_2`**, **`stick_left_3`**, …. **`stick_left`** can be removed like extras. When the applied layout has **no** eligible left-thumb module, **`GamepadLayoutPresetApplier`** removes legacy prefs **`gamepad_stick_mode`**, **`gamepad_stick_up`**, **`gamepad_stick_left`**, **`gamepad_stick_down`**, **`gamepad_stick_right`**, **`gamepad_stick_size`**; if only **`stick_left_2+`** exist, prefs mirror the **lowest-numbered** aux module.
- **Branding**: The app’s display name is **KeyMod**; the **Welcome** screen shows the **KeyMod** wordmark; other in-app surfaces (nav, composite, gamepad, etc.) still use the **Openterface** wordmark where applicable; CI artifact names and APK filename prefix use **KeyMod**; `applicationId` remains **`com.openterface.keymod`** (existing installs upgrade in place).
- **Gamepad**: presets may include **multiple touchpads** (`touchpad_1`, `touchpad_2`, …); **Add module → Touchpad** allocates the next id and a slightly offset anchor. Bundled **L/M/R mouse buttons** are added only when missing (shared across touchpads); removing the **last** touchpad still removes those buttons if present.
- **Gamepad**: **`stick_left_2+`** default to **D-pad cross** + WASD; **split** D-pad is not allowed on those ids (global hit-target collision). Aux modules support **D-pad cross**, **stick keys**, or **stick mouse** in configuration.
- **Gamepad**: touchpad **L/M/R mouse buttons** use a larger default draw radius; bundled modules no longer inherit a mistaken **0.38** module scale (legacy saves are normalized on load). Optional layout field **`touchpadMouseButtonScale`** (0.5–2×) is configurable via touchpad long-press **Mouse button size…**; each mouse module also has **This button size…** for its own **scale**.
- **Gamepad UI**: Top chrome bar shows **preset cycle** (swap icon) before the **active preset** dropdown chip.
- **Keyboard & Mouse (Basic)**: full-screen mode hides the main app header; dedicated **Basic** keyboard, **numpad**, **touchpad**, and **IME** compose surfaces replace the old `CustomKeyboardView` shortcut strip for this tier. Row-1 chrome mirrors menu, sub-modes, target OS, and connection. Shared **HID transport** helpers (`KeyboardHidTransport`, `MouseRelHidTransport`, `Ch9329PacketUtil`) are introduced and wired from `CustomKeyboardView` for keyboard reports. The unused `KbMousePlaceholderFragment` placeholder is removed. Key taps use **pressed-state** visuals, **haptic** feedback (same `haptic_feedback` preference as Pro), and **theme** key surfaces via `key_background` (`colorSurfaceContainerHighest` idle, `colorPrimaryContainer` pressed). **Portrait**: row-1 chrome no longer uses `HorizontalScrollView` + weighted `wrap_content` (which could collapse the keyboard height to zero); `BasicKeyboardFragment` rebuilds on `onConfigurationChanged` because `MainActivity` lists `orientation` in `configChanges`. While **Keyboard & Mouse (Basic)** is showing, **immersive system UI is disabled** (`systemUiVisibility` cleared) so the content area excludes the nav/gesture inset and weighted rows fill the screen; leaving Basic restores fullscreen immersive. **Basic numpad** is **5×8** in portrait (Prt Sc / Scr Lk / Pause / Home / End …) with row height ratio **1:1:2:2:3:3:3:3**, **two-row** `+` and **Enter**, and a **two-column** `0`; **00** sends two `NUMPAD_0` taps. **Landscape** uses `layout-land/fragment_basic_numpad.xml`: an **8×5** grid (nav cluster lower-left, digit block right) with tall `+`, `Enter`, and `00`, and wide top-row `Del` and bottom-row `0`. Because **MainActivity** declares `configChanges` for orientation, **`BasicNumPadFragment`** re-inflates `fragment_basic_numpad` in **`onConfigurationChanged`** so portrait keeps the **5×8** layout and landscape gets the **8×5** layout after rotation. **Basic IME** adds **Clear**, **Redo clear**, and **Send** / **Stop** with the same **ASCII-only** send gate as Pro IME sub-compose (`ImeComposeSendGate`).
- **Keyboard & Mouse (Basic) full keyboard**: `BasicKeyboardFragment` applies **navigation bar** window insets to `BasicPhysicalKeyboardView` padding using `basic_keyboard_content_inset` (start/bottom) and `basic_keyboard_content_inset_end` (end); landscape uses **14dp** start and **10dp** end plus nav insets so the right edge sits slightly closer to the nav strip (display cutout is not merged into horizontal padding). **Long-press repeat**: character and function keys (not sticky modifiers / Caps) fire on key-down and **auto-repeat** after ~400 ms at ~50 ms via `BasicKeyFeedback.repeatableKeyTouchListener` (e.g. hold Backspace or a letter). **Tap preview**: on press, a non-touchable floating bubble (`BasicKeyPreview`) shows the effective label or character (shift/caps-aware) above the key, or **below** when the top row would clip; `BasicKeyFeedback` gains optional preview suppliers, and `bind()` dismisses any showing popup when the layout rebuilds.
- **Keyboard & Mouse Pro**: unchanged composite experience (`CompositeFragment` + full `CustomKeyboardView`).

## [0.9] — 2026-05-04

### Release summary (pull request and GitHub release)

Openterface KeyMod **0.9** (`versionCode` **9**) includes the **gamepad-ux** workstream: a more capable **virtual gamepad** (square touchpad with long-press size, bundled touchpad mouse buttons, **Preset**-based layouts with tap/long-press, Material toolbar, stick cardinal and haptics fixes, optional **rightStickMouseGain** for right-stick mouse), a reworked **Shortcut Hub** with a visual **strip catalog**, **Symbols** / **Math** Rows 2–3 profiles, **canonical slot IDs**, a **full-screen strip key editor**, **fixed strip page 3** profile and strip quick toggles, **Presentation mode** strings in the localization set, and **CI** tweaks. The **keyboard** gains a correctness fix for **fixed strip page 2 (punctuation)**: **local Fn** top-right corner hints now follow the **same-column latch swap** (shared `PAGE2_ROW*` caps with the catalog), not HID overlay pairings. See **Upgrade notes** for gamepad migration.

### Highlights

- **Gamepad**: **touchpad** defaults to a **square** footprint with a long-press **size** dialog; **new touchpads** bundle three **mouse button** modules (left / middle / right); **right-stick mouse** uses a slightly tighter dead zone, a gentler response curve, and optional layout field **`rightStickMouseGain`** (also mirrored to preferences when a preset applies). *(Later schema v6 removed the optional third thumb slot `stick_key_extra` / `stick_aux_*`.)*
- **Gamepad**: the separate **1 Button / 2 Buttons** toggle is removed; **one-button** and **two-button** layouts are **built-in presets** (`preset_default` and `preset_two_buttons`). Use **short tap** on **Preset** to cycle the active layout, **long-press** for the full preset list (import, add module, export). Upgrades from the legacy two-button preference activate the two-button preset automatically once.
- **Gamepad UI**: Material toolbar for **Edit** / **Preset** / **Done**, active **preset name** beside Preset, **cardinal key highlights** fixed for dynamic stick bounds (`stick_left` / `stick_right`), light **haptic tick** when a stick cardinal newly engages and **haptics only for `button_*` face keys** (not mouse clicks), **empty-area long-press** for background and **add module** only while **Editing**, with the same add actions as the preset menu.
- **Shortcut Hub** rework: clearer navigation between Row 1 app shortcuts and Rows 2–3 fixed-strip behavior, a visual strip catalog, and stronger profile and preset workflows.
- **Rows 2–3 strip profiles**: built-in **Symbols** and **Math** themes, canonical slot IDs for imports and tooling, and a dedicated full-screen editor for each strip key.
- **Keyboard strip page 3**: six quick slots for Row 1 profiles and six for strip profiles (seventh column on row 2 stays empty; row 3 keeps **FN**).
- **Presentation mode** strings are now part of the app’s localization set.

### Shortcut Hub and profiles

- Refined hub layout and flows; **strip presets** and **profile sharing** are easier to discover and use.
- Toolbar **Export** removed; sharing is handled via the profile row control.
- **Favorites**: remove from favorites, better sync with the strip, and fixes for category/catalog edge cases.
- **Default profile** can be **reset to factory** shortcuts from the hub.
- **Tap a shortcut row** to edit; **reorder categories**; **edit** affordance and **tap-to-run** with a short themed highlight on the row.
- **Edit Shortcut** experience aligned with the **New shortcut** bottom sheet for consistency.

### Fixed strip and Rows 2–3 strip profiles

- **Strip catalog** in the hub: browse fixed-strip pages and slots with clearer labels (including Row 1 vs Rows 2–3 scope).
- **Strip catalog grid** and underlying **Rows 2–3 strip profile** model: multiple named strip profiles, import/export style workflows, and unit tests for builtins and slot maps.
- **Built-in strip profiles**: six themed presets only (**Symbols**, **Math**, **Box & Lines**, **Latin Extended**, **Arrows**, **Currency**); the old factory **Default** strip built-in (`strip_default`) is removed on upgrade (active and quick-toggle prefs migrate; legacy keyboard-strip data becomes a deletable **Migrated strip** profile when the one-time v1 migration still applies).
- **Canonical slot keys** (for example `b-p0r2c1` … `f-p…`) used consistently for maps, docs, and sharing.
- **Rows 2–3 slot editor**: replaces the old small sheet with a **full-screen, single-key** editor; UI patterns match the create-shortcut flow.
- After hub edits, the keyboard **reloads strip-related preferences**; slot rows show **id badges** where helpful; strip profiles support **Reset** where applicable.
- **Icon picker** for Rows 2–3 uses **theme-aware** selection styling.
- **Correctness**: fixes for page-0 **local Fn** overlays, page-2 **paren / grave** behavior with **Fn latch**, and **Unicode** entry for strip shortcuts where applicable.
- **Fixed strip page 2 (punctuation):** local **Fn** top-right corner hints use **same-column latch swap** (shared `PAGE2_ROW*` caps with the strip catalog), not HID overlay pairings—so **`[`**↔**`'`**, **`:`**↔**`%`**, **`@`**↔**`|`** among others stay consistent when the latch toggles.

### Keyboard (page 3 quick toggles)

- On **Keyboard and Mouse** mode, **fixed strip page 3** now exposes **six Row 1 profile** quick toggles and **six Rows 2–3 strip profile** quick toggles (defaults include Fusion 360, VS Code, Photoshop for new profile slots; strip quick-toggle defaults are **Symbols**, **Math**, **Box & Lines**, **Latin Extended**, **Arrows**, **Currency**). Column 7 on row 2 remains intentionally blank; column 7 on row 3 remains **FN**.

### Localization

- **Presentation mode**: UI and control strings are internationalized like the rest of the app.

### Build and CI

- **Pull request** builds use **assembleDebug** so CI does not require release signing secrets.
- **Release** builds on `main` still produce a signed **release APK** and upload artifacts as before.
- **Gradle setup** action updated to remove deprecated/invalid cache inputs compatible with `gradle/actions/setup-gradle@v4`.

### Upgrade notes

- **Gamepad**: after update, use **Preset** (tap to cycle, long-press for the list). The old **1 Button / 2 Buttons** control is gone; your previous two-button preference selects the **Two buttons** built-in preset on first launch after upgrade.
- **Gamepad QA** (manual): add a touchpad and confirm bundled mouse buttons fire correct clicks; resize touchpad and reload preset; add **Arrow stick**, remap keys, confirm combined keyboard report with left/right key sticks; exercise **right-stick mouse** feel and, if set in shared JSON, **`rightStickMouseGain`** in `[0.25, 4]`.
- If you use **shared strip maps** or automation, prefer **canonical slot ids** (`b-p{page}r{row}c{col}` / `f-…`) over any legacy key forms.
- After upgrading, open **Shortcut Hub** once if strip or profile labels look stale; the app refreshes prefs-driven UI on relevant changes.

---

## [0.7] — earlier

Internationalization work (locales, welcome panel, settings, connection UI, Shortcut Hub defaults, Traditional Chinese and related resources). See git history before tag `0.7` for full detail.
