# KeyCmd 0.40 (versionCode 41)

## What's New

### Keyboard & Mouse (Basic)

- Added 15 keyboard layouts: US, UK, German QWERTZ, French AZERTY, Spanish (Spain / Latin America), Japanese JIS, Italian, Belgian AZERTY, Danish QWERTY, Portuguese QWERTY, Australian QWERTY, Swiss QWERTZ, Nordic QWERTY and Canadian QWERTY
- Added a keyboard layout probe in Compose & Send that detects the host layout across all 15 layouts
- Layout selection now uses a spinner, and ISO/ANSI labels follow the physical keyboard family
- Improved Caps/AltGr/Shift handling, host Caps LED sync over BLE, layout-specific keycaps, long-press alternates, accented capitals and dead-key folds
- Added L-shaped Enter rendering and kana/AltGr hints; fixed JP JIS layer swaps and phantom keys, UK AltGr+E hint, CH AltGr number row, and PT/AU/CA/CH/NORDIC mappings

### Keyboard & Mouse Pro

- Unified keycap display and text sending on a single layout table for all 15 layouts, including new PT, AU, CH, NORDIC and CA tables
- Typeability check now runs the real translator for the selected layout and target OS; unsupported characters are highlighted before sending and listed in a skipped-characters dialog afterwards
- CP1252 characters are mapped to Windows Alt codes, and host Unicode results are shown in the typeability check
- Long-press candidates now include number-row pairs and folded variants, with a settings hint for the six visible alternates
- Added Unicode normalization caching for dead-key layouts, and manual keyboard reports are gated while text injection runs

### External Keyboard & Mouse

- Added forwarding for external keyboards: 6-key rollover, numpad, multimedia keys, modifier tracking and keyboard detection on resume
- Added forwarding for external mice: movement, left/middle/right buttons, scroll, sensitivity, scroll speed, acceleration and edge-hint options
- Added an External keyboard & mouse section in Settings (navigation drawer > Settings > General): toggle keyboard/mouse forwarding and adjust mouse sensitivity, scroll speed, acceleration and edge-hint level; changes apply immediately and touch input is unaffected

### Macros & Gamepad

- Added a frame-level macro timeline scheduler with overlap/hold/gap timing, modifier reference counting, 6-key HID limit validation and forced release on completion, cancel or error
- Added macro timing controls to the editor
- Added gamepad macro modules (up to 8 per layout) with Tap, Long-press and Combo triggers
- Macros with explicit key down/up events now preserve user-defined timing (key rolling)
- Simplified direction key tokens from `<DOWN:LEFT>` to `<LEFT>` / `</LEFT>`; macro chips now show token text instead of arrow symbols

### Bluetooth & Connection

- Preferred the shared 128-bit UUID family for discovery and GATT, with automatic fallback to legacy WCH `FFF0/FFF1/FFF2` for older firmware
- BLE scanning on Android 16 / MTK now runs system discovery and the BLE scan concurrently; scan list is filtered by service UUID, device name pattern or paired MAC, and look-alike `FFF0` advertisements are rejected
- Added BLE key queue back-pressure with `LINK_STALLED` reporting, 15 ms HIGH-priority mouse motion pacing, connect-setup pacing and shared-write serialization
- Pairing a new device now hints the default PIN `666666`

## Bug Fixes

### Keyboard & Input

- Fixed Caps/AltGr/Shift state handling, including true HID Caps reporting and host LED sync
- Fixed JP JIS layer swaps, phantom keys, bottom-row variants, and UK/DE/FR/ES/BE layout mappings
- Fixed layout probe: no longer auto-sends after probing, syncs the detected layout to KM Pro, and has NPE guards
- Fixed Compose draft/submode persistence and the settings gear crash
- Fixed Italian, Belgian, Danish, Japanese, Spanish and UK keyboard layouts

### Bluetooth & Connection

- Fixed renamed devices showing as "Unknown" after reconnect
- Fixed BLE rename success toast not receiving the device name
- Fixed BLE scanner registration exhaustion in the test suite
- Fixed Glide crash when the Activity is destroyed during the tutorial overlay

### Macros, Agent & Stability

- Fixed click misses during macro playback and preserved explicit key-rolling ordering
- Fixed concurrency and correctness issues in the Agent core layer and `PlanExecutionUseCase` timeouts
- Fixed KM Pro shortcut category re-deserialization and API-level-safe HTML parsing

### Build & CI

- Fixed the R8 release-build crash
- Restored missing resources after the main merge
- GitHub release is now created as a draft instead of being published immediately

## Tests & Docs

- Added around 70 new test files and updated 30, covering layout golden tests for all layouts, keymap translation/playback, skipped-character reporting, HID sending, input injection gating, macro scheduling and KM Pro preferences; all failing unit tests were resolved
- Added DE/FR keyboard test checklists, keyboard parity and layout test documentation, KM Pro multilingual design/audit docs, macro module testing guide, and KB article 1812 with macro config example and handoff diagrams

## Upgrade Notes

- `versionCode` 41 / `versionName` 0.40; `applicationId` unchanged (`com.openterface.keymod`), in-place upgrade supported
- Older firmware keeps working through the legacy `FFF0/FFF1/FFF2` BLE fallback; new firmware uses the shared 128-bit UUID
- BLE scan duration is now about 37.5 seconds, and unrelated devices are hidden by default unless they match the Openterface advertisement rules
- After using the layout probe, press Send manually to inject text; unsupported characters are reported in a dialog instead of being silently dropped
- Macros with explicit down/up events keep their authored timing; direction tokens use the new `<LEFT>` / `</LEFT>` form
- External keyboard/mouse forwarding is opt-in in Settings and only active while the app is in the foreground

## Contributors

TSTC123, John Doe, Kevin Peng, github-actions[bot]

Full Changelog: [v0.39...v0.40](https://github.com/TechxArtisanStudio/Openterface_KeyCmd_Android/compare/v0.39...v0.40)

完整更新日志：[v0.39...v0.40](https://github.com/TechxArtisanStudio/Openterface_KeyCmd_Android/compare/v0.39...v0.40)
