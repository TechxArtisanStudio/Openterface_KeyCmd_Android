# CustomKeyboardView.java 完整提交历史

**总计：191 次提交**（从 `e90ea19` 创建到 `bc99181` 最新）

---

## 阶段一：初始创建（1次）

| 提交 | 说明 |
|------|------|
| `e90ea19` | **feat: Add connection dialog layout and update UI components** — 文件创建 |

---

## 阶段二：基础键盘功能（10次）

| 提交 | 说明 |
|------|------|
| `a375db2` | feat: Add orientation-aware keyboard layouts (iOS parity) |
| `1090ad1` | feat: Enhance Launch Panel with new buttons and card selection UI |
| `dd9e25e` | Refactor Bluetooth and UI components for improved functionality |
| `61b61d0` | Refactor ShortcutHubFragment and CustomKeyboardView |
| `25d9446` | Refactor keyboard drawable resources and layouts |
| `4d9ccd9` | fix: Simplify condition for showing extra portrait keys |
| `8cf2faa` | **feat: Implement split keyboard mode with syncing capabilities** |
| `2ce16b9` | **feat: Implement target OS selection and update keyboard labels** |
| `d67dab9` | feat: Enhance connection UI with signal indicators |
| `d1a776f` | Improve keyboard tap reliability and alternate key handling |

---

## 阶段三：按键备选和弹出层（10次）

| 提交 | 说明 |
|------|------|
| `43ced9c` | Refine alternate key popup position and selection behavior |
| `8665fde` | Refine keyboard visuals and symbol-access ergonomics |
| `2be56a0` | Polish keyboard pressed states and alternate popup layering |
| `3eedfb8` | Enable long-press auto-repeat for direction keys |
| `d9fd0e8` | Revamp keyboard Fn/top layers with icon-first shortcuts |
| `aca7f45` | Add a second standard top shortcut page |
| `e464e6b` | Expand top shortcut pages to a 7x3 layout |
| `8b959aa` | Reorder Page 1 rows to prioritize navigation keys |
| `3c2ebf4` | **Consolidate Numpad into Keyboard & Mouse** and redesign extra-key grid |
| `54e6a3f` | Refine keyboard-only numpad sub-layout sizing |

---

## 阶段四：数字键盘和额外按键层（10次）

| 提交 | 说明 |
|------|------|
| `48e618c` | Polish keyboard-only numpad rows and rebalance heights |
| `f6e1bde` | **feat(keyboard): extra numpad Fn layer, layout, and icon keys** |
| `4873c8d` | fix(keyboard): extra numpad row height ratio 1:5 |
| `ffe1438` | ux(keyboard): extra numpad layout, row weights, BKSP repeat |
| `90e4b24` | Landscape K&M: split-only cycle, split keyboard fixes |
| `dbff40a` | Fix split KM layout, USB receivers, and help overlay |
| `f275cad` | Refine split top shortcut layout and touchpad hint |
| `f6e85e7` | Portrait numpad: touchpad above grid, chrome and Fn mapping |
| `7c9aab4` | **Add Compose mode with HID send, shortcut strip, and IME-safe layout** |
| `4db8e91` | Add top-mode shortcut prefs and compose action icons |

---

## 阶段五：长按备选键重构（10次）

| 提交 | 说明 |
|------|------|
| `975f7f0` | Launch panel bottom fade and CustomKeyboardView tweaks |
| `428da17` | Remove launch panel bottom fade drawable |
| `823559e` | Keep default alternate selected when long-press popup opens |
| `e3b36cb` | Enlarge landscape long-press alternate popup options |
| `cf26553` | Refine extra numpad operator row layout and Fn mappings |
| `70c91b8` | Update keyboard alternate parsing and layout behavior |
| `9847eff` | **Redesign alternate-key long press into directional slots** |
| `93963ef` | Add currency alternates and compact portrait hint row |
| `7ef1586` | Increase keycap and alternate text sizes for readability |
| `de0358e` | Update control-key icons and Fn-based Backspace behavior |

---

## 阶段六：全局头部快捷键（10次）

| 提交 | 说明 |
|------|------|
| `85fc9fe` | Move PH mode shortcuts to the global header |
| `045cee4` | Update keyboard Space key rendering to use the shared icon |
| `6b5172f` | Refine extra numpad backspace icon behavior |
| `03e0780` | Fix NUM state-B accent rendering on the extra numpad |
| `e304dbe` | Update top shortcut PH3 to toggle explicit action labels |
| `bf1471c` | Refine PH3 toggle UX by removing mode toasts |
| `668ad28` | Update top shortcut placement and preserve header controls |
| `339ab51` | **Add system IME capture mode for Keyboard & Mouse and split landscape** |
| `7ca332a` | Portrait IME sub-compose: layout weights, touchpad chrome |
| `88cdf02` | IME sub-compose toolbar: add Undo after Clear |

---

## 阶段七：IME 组合输入（10次）

| 提交 | 说明 |
|------|------|
| `5348ff5` | IME sub-compose UI: shortcut-style toolbar, bottom-align expand |
| `55a3728` | Fix IME vs portrait numpad toggle and dual-keyboard races |
| `8537935` | Align IME compose toolbar row with top strip layout |
| `68b326f` | Portrait IME: Compose vs Direct HID, toolbar swap |
| `1938e1c` | Remove standalone Compose mode; keep IME sub-compose |
| `6d29711` | Stabilize portrait IME compose toolbar height |
| `23a3ef7` | Add one-command phone install and remote control workflow |
| `a7faecd` | Improve connection dialogs in landscape |
| `4e06e04` | Hide IME while drawer is open |
| `ddac487` | Allow IME compose send button to stay tappable when blocked |

---

## 阶段八：快捷键条和 Shortcut Hub（20次）

| 提交 | 说明 |
|------|------|
| `18713b4` | Simplify compose success toast and hide top-header signal bars |
| `4d2b65b` | Refine top-panel modifier keys and align connected tint |
| `890f5ca` | Refactor top shortcut paging to keep rows 2-3 fixed |
| `3456585` | Normalize shortcut modifiers for macOS |
| `04bcc65` | **Add fixed-top local Fn layer** and restore directional slot behavior |
| `9c86a67` | Refine top fixed-row paging and update default shortcut ordering |
| `e38a888` | Update fixed shortcut row mappings and Fn lock state visuals |
| `d1df519` | Refine top modifier lock interactions and visual states |
| `14cf448` | Fixed-top Fn: keep ESC and Alt keys unmapped on Fn layer |
| `66ebe75` | Top strip: page 0 layout, Fn digit row, DISPLAY toggle fix |
| `c224d1e` | Add Shortcut Hub profile slots on fixed strip page 2 row 3 |
| `7afd7bf` | Improve shortcut hub sync and top-strip My Shortcuts assignment |
| `8fcc61b` | Polish top-strip favorite picker UI and top panel page 2 layout |
| `8c05769` | Refine fixed top-panel layout, DISPLAY/FN behavior |
| `19463d9` | Fix long-press on blank My Shortcuts strip cells |
| `e06593b` | Style Shortcut Hub row-1 strip distinct from fixed rows |
| `3730b9b` | Add My Shortcuts reorder bottom sheet and compact favorite rows |
| `4c1fca5` | UX: profile hub slot keycaps and shortcuts reorder help |
| `0d276ac` | Copy: My favorites → Favorites; profile hub slot autosize text |
| `1f85c80` | CustomKeyboardView: center profile hub slot label vertically |

---

## 阶段九：Shortcut Hub 完善（15次）

| 提交 | 说明 |
|------|------|
| `0075d33` | Add custom shortcut creation flow and parser/test support |
| `57ea8e6` | Keyboard: Linux Super label, Fn overlays for fixed top strip |
| `510c742` | Shortcut strip Phase 2: Page 1 Fn grid, Hub DISPLAY/Fn row |
| `7f387ce` | Improve fixed-strip modifier hinting for rapid taps |
| `c04b5c2` | Update fixed strip Page1/Page2 Fn layouts |
| `bb97034` | Fix fixed-strip delete key icons on local Fn layer |
| `eb5f331` | Improve alternate popup geometry and compact hub grid layout |
| `439dcea` | Improve alternate-swipe tolerance and popup visibility |
| `c380c88` | Redesign Shortcut Hub strip Page 2 layout and punctuation rows |
| `c5ff328` | Invert Page 0 strip local Fn: latch shows F-keys, clear shows digits |
| `23473c1` | Polish shortcut strip Fn UX and favorite label toggles |
| `8f14f8b` | Add diagonal currency alternates on D key |
| `16ca5be` | feat(keyboard): improve long-press alternate popup for cardinal slots |
| `3dbd126` | Add Fn+slash toggle for key alternates hints and gaming hold mode |
| `4d9bed0` | Move DISPLAY toggle to favorites row and add three strip modes |

---

## 阶段十：更多快捷键条功能（15次）

| 提交 | 说明 |
|------|------|
| `1464b02` | Fix fixed strip Page 0 F layout and restore Page 1 navigation |
| `6be4b15` | Align strip Text mode label size; rename IME toggle short label |
| `175bcb1` | Fix macOS shortcut strip chord labels (Cmd vs Ctrl) |
| `083ec2a` | Hide fixed-strip page 1 top-right Fn corner hints |
| `cf0ee64` | Shortcut Hub polish, naming, and strip create icon |
| `363a087` | Fix fixed-strip Fn corner hints using bind page index |
| `c3f86f9` | i18n: toasts, Shortcut Hub, favorites reorder; zh-HK locale |
| `9a48875` | Shortcut Hub UX, strip presets, and profile share |
| `f48ba70` | Shortcut Hub: strip catalog grid and Rows23 strip profiles |
| `8cf65ed` | Fix page-0 strip local Fn overlay and Rows 2–3 strip UX |
| `9fb9a3e` | Use canonical strip slot ids (b-p0r2c1…c7) |
| `e1ca772` | Fix page 2 strip row 2 paren/grave layer, labels, and Fn toggle |
| `f8f2226` | Fix page-2 strip row-2 caps for Math/Symbols and Fn latch |
| `51dc693` | Strip hub: page-2 Fn layer for Math/Symbols and Unicode strip send |
| `395b09c` | Expand page 3 fixed strip with six profile and strip slots |

---

## 阶段十一：键盘/手柄管道重构（10次）

| 提交 | 说明 |
|------|------|
| `86a6de4` | keyboard/gamepad: pipe via 0x31+Shift, retro visuals, strip tests |
| `cf1a75c` | fix: page 2 fixed strip local Fn corner hints use factory pairings |
| `68d82c2` | Rows 2–3 strip: HID-first built-ins, Mine profile, page-3 defaults |
| `e304420` | KM Basic: portrait touchpad strip and mouse row; IME compose gate |
| `c459993` | **feat: add Keyboard & Mouse (Basic) mode and HID transport helpers** |
| `e0f021e` | Remove unreliable d-key currency alternates |
| `21340d4` | Rename app to Openterface KM and add Openterface wordmark |
| `90042a0` | chore(branding): restore app display name and artifacts to KeyMod |
| `3b5477f` | feat(gamepad): optional primary left thumb; shorten D-Pad/Stick hint |
| `42b0ea9` | feat: built-in gamepad presets and CH9329 host lock LED sync |

---

## 阶段十二：KM Pro 修饰键和游戏模式（10次）

| 提交 | 说明 |
|------|------|
| `b0aa2e9` | feat(keyboard): macOS Caps tap for IME, long-press for Caps Lock |
| `41fb26e` | refactor(km-pro): move strip/hub setup out of Shortcut Hub overlay |
| `b95b7d8` | Add showGuiHidKey to optionally hide HID GUI key on keyboard |
| `717a0e5` | Fix KM Pro strip: always show Win/Cmd/Super on page 1 row 2 |
| `6ac4f7c` | KM Pro: align lower keyboard with layout CSV |
| `35acb36` | keyboard: KM Pro no-GUI alternates and Fn+comma hints toggle |
| `13ccd80` | Simplify KM Pro settings: display mode and hub profile picker |
| `d07b71a` | Remove fixed-strip page 3 (hub profile/strip toggles) |
| `e96b846` | Fix keyAlternates parsing when comma or period is the Up slot |
| `d3e277d` | Pro layout: toggle alternate hints with Fn+main Shift |

---

## 阶段十三：KM Pro 按键预览和游戏重复（10次）

| 提交 | 说明 |
|------|------|
| `0078a77` | Add alternate hints toggle to Keyboard & Mouse Pro setup |
| `2d0ecca` | KM Pro QWERTY: bottom row layout, Keys display, and compact labels |
| `6a70e2b` | **KM Pro: gaming hold vs repeat**; Space icon in Keys display Icons |
| `c889949` | Gaming repeat: emit tap+release for discrete HID presses |
| `cd093d8` | KM Pro: hold-repeat for Space, Bksp, and strip DEL |
| `8057120` | Basic keyboard: modifier sticky/chord modes and chord sustain HID |
| `4bd7704` | KM Pro IME compose: hide redundant touchpad; reorder Clear before Undo |
| `e2c512b` | KM Pro: landscape IME compose text-first rail and adaptive rail width |
| `2e83cde` | Compose send: add warning-first flow for risky text |
| `a3a8cb5` | Refine compose warning UX and add preview-driven send safeguards |

---

## 阶段十四：多指和弦和 UI 主题（10次）

| 提交 | 说明 |
|------|------|
| `f9ec020` | Improve multi-finger chord sustain handling across KM Basic and Pro |
| `58adbb2` | Align KM Basic/Pro UI colors with app theme tokens |
| `458bebf` | Refine KM Basic compose/touchpad visuals and accent behavior |
| `9a45262` | KM Pro/Basic: layout, IME strip, compose orientation, NumPad wordmark |
| `a6882c4` | Standardize Linux and Windows modifier key labels |
| `003d126` | KM Pro IME: reorder Saved Texts action and open library as full-screen overlay |
| `088a0c4` | Align KM Pro portrait shortcut panel height |
| `9533bad` | KM Pro: header input modes, smoother header taps, and related UX |
| `697f747` | Remove KM Pro system IME modes; keep built-in HID QWERTY only |
| `623719b` | **Redesign KM Pro submode UX and add direct IME send support** |

---

## 阶段十五：KM Pro 横屏分屏（15次）

| 提交 | 说明 |
|------|------|
| `cf45a9d` | KM Pro: scrollable header submode tabs and touchpad prefs |
| `9f77667` | KM Pro: tighten QWERTY wordmark footer and reorder bottom row |
| `b979691` | KM Pro no-GUI: move Tab to letter row and align keycap sizing |
| `6fef0f5` | KM Pro landscape no-GUI: OS-specific layouts and right modifier locks |
| `d76ed89` | KM Pro landscape: weight strip vs letters; Del key and row layout |
| `44e5a8b` | KM Pro: portrait-lock NumPad tab; fix landscape strip weight ratio |
| `4d3f3a5` | KM Pro landscape split: align strip vs keyboard weights with full keyboard |
| `3b8575f` | KM Pro: Openterface wordmark on landscape full Space key |
| `12f59e3` | Improve KM Pro built-in QWER tap reliability |
| `99fdd4d` | KM Pro: landscape split touchpad wordmark; resolve @string in keyboard XML |
| `b3ac74a` | KM Pro: align / key portrait–landscape; fix @string alternates resolution |
| `6184075` | Rebrand product UI from KeyMod to KeyCmd |
| `4626dc0` | Compose: Basic KM submode tab strip in keyboard and layouts |
| `512a1d8` | KM Pro: lighten alternate cardinal wash; put £ on left for key a |
| `8111cc8` | **Add KM Pro key tap preview with setup toggle and default on** |

---

## 阶段十六：KM Pro 快速点击和 Fn 修复（10次）

| 提交 | 说明 |
|------|------|
| `50ae12f` | Improve keyboard tap release and alternates touch handling |
| `2621309` | **KM Pro: fix rapid-tap HID, coalesce release, add KmProTouch logs** |
| `fcf964a` | fix(km-pro): route Page 1 Fn strip modifier cells through HID send path |
| `b51725f` | Fix key preview flicker and redundant Basic popup updates |
| `652d4ec` | feat: Show "Sw" text on FN toggle key when latched instead of swap icon |
| `2c6c4bf` | feat: bidirectional modifier highlight sync between strip and main keyboard |
| `1ab5a67` | chore: reduce log verbosity by changing Log.d to Log.v |
| `03a8c35` | **feat(keyboard): add KeyboardTransport abstraction layer** |
| `bc2367b` | **refactor(keyboard): replace KeyboardHidTransport calls with transport interface** |
| `d69bc5b` | feat(terminal): integrate custom keyboard in terminal mode |

---

## 阶段十七：终端模式集成（5次）

| 提交 | 说明 |
|------|------|
| `a803fe2` | feat(terminal): enhance modifier key support in terminal mode |
| `04a5d3c` | feat(terminal): landscape horizontal keyboard with split/fullscreen toggle |
| `f7d0e7d` | fix(android5): wrap setForeground calls with API 23+ check |
| `a815a0a` | fix(android5): wrap LayerDrawable overlay in API 23+ check |
| `8a16dff` | fix(android5): use compound drawables for icon overlay on API <23 |

---

## 阶段十八：最近修复（5次）

| 提交 | 说明 |
|------|------|
| `6928e81` | fix(pro numpad): switch CustomKeyboardView to **androidx GridLayout for API 21** |
| `4e8085b` | fix(km-pro): fix Alt+Tab / Win+Tab flashing on Windows |
| `b5fd8f1` | refactor: code cleanup — extract shared utils, fix bugs, improve performance |
| `d076b65` | feat(multimedia): add Consumer Control media key support |
| `bc99181` | fix: KM Basic submode persistence + Fragment pool optimization + code review fixes |

---

## 演变总结

```
e90ea19  创建文件
   ↓
基础键盘渲染 + 触摸处理
   ↓
分屏键盘 + 目标 OS 适配
   ↓
长按备选键 + Fn 层
   ↓
数字键盘整合 + 额外按键层
   ↓
IME 组合输入集成
   ↓
快捷键条 + Shortcut Hub
   ↓
KM Pro 子模式 + 游戏模式
   ↓
KeyboardTransport 抽象层（解耦 HID/Terminal）
   ↓
终端模式集成
   ↓
Android 5 兼容修复
   ↓
多媒体键支持 + 最新优化
```
