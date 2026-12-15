# KM Pro 多语言键盘：重构设计（评审稿 v1）

状态：评审中，未落地代码
来源：`stash@{0}`（2026-11-13 的试验性开发）评审结论
关联：`docs/KEYBOARD_LAYOUTS.md`（该 stash 自带的设计说明，结论仍有参考价值）

---

## 0. 一句话方针

不重写，收口。把已经写对的 `keylayout` 内核提升为 **KM Pro 侧唯一的位置数据源**，
让 KM Pro 键盘、Compose/语音/Agent 文本发送、KM Pro IME 直发都从它读，
然后把接入层的重复逻辑删掉。

**KM Basic 本轮零改动**（`keyboard/`、`basic/` 两个包不进不出）。
Basic 与 Pro 各自持有布局数据，靠一个 CI 一致性断言把「漂移」从隐性变成显性，
等 Pro 侧稳定后再议合并。理由见 §2.1–§2.4。

---

## 1. 目标与非目标

### 目标

1. 一份位置数据（键位 → 字符层 / 假名提示 / 死键）服务 **KM Pro 的全部输入路径**。
   KM Basic 保持现状，不进本轮范围（见 §2.4）。
2. 一个修饰键词表、一个修饰键→HID 字节的转换点。
3. "键帽上看到的字符，一定能发出去"——这条不变量由构造期和测试共同保证。
4. 10 种语言 × 3 个目标 OS × 3 种界面形态（竖屏 / 横屏 / 无 GUI）可验证。
5. 宿主发不了的字符**明确告知**用户，绝不猜一个 US 键位糊过去。

### 非目标（本轮明确不做）

- 不做输入法：不合成假名、不实现 CJK 候选。JP 只发 JIS 位置，转换交给宿主 IME。
- 不做云布局同步、不做用户自定义布局编辑器。
- 不改 KM Pro 的视觉设计（本次只换数据来源）。
- 不引入剪贴板注入（见 §8 开放问题 Q4）。

---

## 2. 现状盘点：同一件事的三套实现

| # | 实现 | 位置 | 状态 |
|---|---|---|---|
| 1 | `BasicKeyboardLayout`（`KeyBinding`/`KeyAction`/`KeyCapInfo`/`Modifier`） | `app/src/main/java/com/openterface/keymod/keyboard/` | **在维护，本轮不动**（2 个 commit 前刚重构）。10 语言 × base/shift/AltGr + kana |
| 2 | `LayoutTable` + `LayoutId` + `TargetOs` | `stash@{0}` 的 `keylayout/` 包 | 未提交。10 语言 × 4 层 + 死键 + 反向索引 + 候选派生 |
| 3 | `res/xml/keyboard_lower_*.xml` 里的 `custom:keyAlternates` / `keySymbolLabel` | `app/src/main/res/xml/` | 已被 #2 的 overlay 覆盖成惰性数据；4 个 `*_symbols.xml` 全仓 0 引用，属死文件 |

三套已经**互相矛盾**（这是必须收口的直接理由，不是洁癖）：

| 冲突点 | #1 KM Basic | #2 LayoutTable |
|---|---|---|
| 比利时死键 | `^` `¨` `´`(0x34 AltGr) `` ` ``(0x31 AltGr)，4 条 | 只有 `^` `¨`，2 条 |
| 日语 | 每键带假名提示（ぬ ふ あ …） | 明确拒绝声明假名 |
| 修饰键表示 | `Modifier.RIGHT_ALT`（mask `0x40`、usage `0xE6`） | `KeyStroke.MOD_ALTGR = 0x40`（只有 mask，无 usage） |
| 布局身份 | `BasicKeyboardLayout` 枚举 | `LayoutId` 枚举 + `KmProKeyboardLayoutPrefs` 里 10 个重复字符串常量 |

### 2.1 为什么不是 Basic 作主数据源

两者**查询方向相反**，不是同一件事：

| | `BasicKeyboardLayout` | `LayoutTable` |
|---|---|---|
| **主键** | 数组下标（= 屏幕第几个格子） | HID usage code（= 物理位置） |
| **方向** | 位置 → 字符 | 字符 → 位置（**可反查**） |
| **层** | 3（BASE/SHIFT/ALTGR）+ kana 提示 | 4（含 Shift+AltGr） |
| **死键** | 无 | NFD 推导 + `composeWith` 反验 |
| **OS 维度** | 无 | `TargetOs` |
| **消费方式** | 数据决定几何：`for(i) inflateKey(bindings[i])` | XML 定几何，数据只填字 |

Basic 的消费点把**数组下标当位置**用（`BasicPhysicalKeyboardView#addRowNumbers`：
`KeyBinding[] bindings = layout.getNumberRowMappings(); for (i) inflateKey(cap...)`），
因为 Basic 的界面本来就是由这张数组生成的。
而 Pro 的格子由 `res/xml/keyboard_lower_*.xml` 决定，XML 里只有 `hid`，没有「第 7 个键」。

**「位置」在 Basic 里是隐式的（下标），在 Pro 里必须是显式的（HID）。**

### 2.2 Basic 缺的四项是结构性的，不是漏写

1. **没有第 4 层**：`Layer` 只有 `BASE/SHIFT/ALTGR/KANA`；`kbShiftAltGr(...)` 只是 `kb(...)` 的别名，
   名字暗示有 Shift+AltGr，实际不创建该 action，第 4 层数据无处安放。
2. **没有死键**：`KeyAction` 注释里写了 `output == "^": dead key producing combining character`，
   但全仓没有任何「accent 击 + 基字符击」的组合机制——**那是注释，不是代码**。
3. **没有反向索引**：`grep findBinding|byChar|resolveChar|lookupChar` 全仓 **0 命中**。
4. **没有 OS 维度**：`KeyAction` 只有 `hidCode + modifiers + output`。

后两条恰好是文本发送管线的全部前提：`send("café")` 需要「字符 → 按键序列」，
`é` 在 FR 上是死键两击、在 macOS 上是 `Option+E, E`，Basic 一个都给不出。

### 2.3 补齐这四项 = 重做成 LayoutTable

要支持 Pro，Basic 必须长出：`Layer.ALTGR_SHIFT`、`KeyBinding` 的死键声明、
**按 HID（而非数组下标）建的反向索引**、`TargetOs`。四条全做完，得到的就是 `LayoutTable`。
所以真正的选择不是「用哪套模型」，而是「这套模型以谁为主键」。

另一条现实理由：Basic 的数据是**为渲染写的**，标签写错只是显示错；
Pro 的数据是**为发送写的**，错一个字就是发错字符。容错等级不同，必须分成两份。

### 2.4 决策：Basic 长期保留，并作为 Pro 的字符真值基准

Basic 当前能跑，动它收益小、回归面大（`BasicPhysicalKeyboardView` 1802 行依赖它的行切分），
且它的数据经过真机逐键验证。因此：

- **Basic 侧**：零改动，且**长期保留**（不是过渡态）。`keyboard/`、`basic/` 两个包不进不出。
- **Pro 侧**：`LayoutTable` 为唯一数据源；字符数据**以 Basic 为参考**修正，方向是「Pro 抄 Basic」，
  不是「Basic 迁就 Pro」。
- **节奏**：Pro 的差异**分批修**，不追求本轮一次对齐。差异账本由 `BasicProParityTest` 维护
  （见 §2.5 与 §7 Step 1a/1b）。

**明确接受的代价**：

- BE 的 `´` `` ` `` 在 Basic 侧仍然是「普通字符」而不是死键（Basic 结构上表达不了死键），
  于是同一个键在 Basic 里点一下直接发 `´`，在 Pro 里却进入死键等待。这是**永久**差异。
- `BasicProParityTest` 只能比字符，比不出「死键 vs 普通字符」的语义差异。
  死键是否补对，只能靠 §7 Step 6 的手工验证矩阵。
- 两套数据长期并存，不做合并：parity test 只能防漂移，不能消除重复。
- JP 假名会在 Step 1b 从 Basic 抄进 Pro，那之后两边一致，不属于长期差异。

### 2.5 真值分层：测试绿 ≠ 数据对

必须记录一个前提：`keylayout` 的 116 个用例是 AI 与实现同源产出的。
golden 值直接抄自 `LayoutTable` 本身，属于**自证式测试**——它能防回归，
不能证明「这张表的数据是对的」。一个错字符会同时出现在实现与 golden 里，测试照样全绿。

因此真值分三层，优先级从高到低：

| 层级 | 来源 | 能证明什么 |
|---|---|---|
| 1 | KM Basic 的 `BasicKeyboardLayout`（真机逐键验证过） | 10 语言的 base/shift/altGr 字符正确 |
| 2 | 参考布局（宿主机系统布局、XKB / 微软官方 keymap） | Basic 未覆盖的位置：死键、第 4 层、ISO 键 0x64 |
| 3 | `keylayout` 自带 golden | 仅证明「没退步」 |

推论：

- Pro 的字符数据以第 1 层为准；第 1 层覆盖不到的地方（死键、第 4 层、ISO 键 0x64）才看第 2 层。
- **Basic 本身也可能错**（历史上修过 DE `#` 落错层、Space 输出成 `"Space"`、IT `e` 大小写）。
  发现 Basic 错时记进「Basic 待修」清单，**不跟着照抄**——为了绿测试把 Pro 改错是更坏的结果。
- 任何「把 Pro 改成和 Basic 一样」的改动，都必须能在 parity test 的失败信息里看出
  「哪个布局、哪个 HID、Basic 是 X、Pro 是 Y」，否则等于用来源不明的数据覆盖。

---

## 3. 目标架构

```
com.openterface.keymod.layout            ← 新包名，替换 keylayout
├── LayoutId / TargetOs                  布局身份、目标 OS（纯枚举，含旧值别名）
├── LayoutCell                           一个物理位置：4 层字符 + kana + 声明候选
├── LayoutTable                          构造期校验 + 反向索引 + 死键 + 组合派生
├── LayoutRegistry                       LayoutId → LayoutTable（US 兜底，但可查询"是否真表"）
├── tables/LayoutTableUS|UK|IT|ES|ESLatAm|DE|FR|BE|DK|JP
├── KeyStroke                            一次按键：modifierMask(=Modifier.mask 的或) + hid
├── KeyPlan                              一串动作（STROKE/DELAY/RELEASE_ALL）+ 跳过清单
├── KeyReportTranslator                  文本 + 表 + OS → KeyPlan（纯函数）
├── UnicodePolicy                        哪些字符允许走 OS Unicode 序列（可注入，便于测试）
├── KeyCapModel                          键帽显示模型：label / symbol / altGrHint / kana / corner / candidates
└── send/
    ├── KeySink / TransportKeySink
    ├── ReportPlayer                     唯一懂时序的地方
    └── PlanExecutor                     线程 + 取消 + 进度（从 HidTextKeystrokeSender 抽出）
```

依赖规则（评审时重点看这条）：

```
View / Fragment / Service      可以依赖下面任何一层
        ↓
   PlanExecutor / ReportPlayer
        ↓
   KeyReportTranslator  ←→  LayoutTable（只读）
        ↓
   KeyStroke / KeyPlan          纯数据，零 Android 依赖
```

- `layout` 包**禁止以 `android.` 开头的 import**（`androidx.annotation` 除外），也禁止读 `SharedPreferences`。
- 只有 `LayoutSettings`（新，替代 `KmProLayoutManager` 的静态缓存）持有 `Context`。
- `CustomKeyboardView` 只允许做三件事：把 `KeyCapModel` 刷到键帽、把点击翻译成"字符或位置"、把字符交给管线。

---

## 4. 数据模型规格

### 4.1 LayoutCell

```java
LayoutCell(
    int hid,              // HID usage，物理位置，不是字母
    char base,            // level 0：无修饰
    char shift,           // level 1：Shift
    char altGr,           // level 2：AltGr / Option
    char altGrShift,      // level 3：Shift + AltGr
    String kana,          // 新增：假名提示（仅 JP 使用，纯展示，不参与发送）
    String alternates,    // 声明式候选（折叠数字行、便利符号）
    String cornerHint)    // 键帽角标
```

- `0` 表示该层无输出。
- **删除** `LayoutCell` 里对"层级修饰键"的硬编码，改为引用 `Modifier`：
  `modifiersForLevel(level)` 返回 `Modifier.LEFT_SHIFT.mask` / `Modifier.RIGHT_ALT.mask` / 两者或。

### 4.2 修饰键：全仓唯一词表

沿用已在 HEAD 的 `keyboard.Modifier`（`hidUsageCode` + `mask`），删除：

- `KeyStroke.MOD_CTRL/SHIFT/ALT/GUI/ALTGR` 常量 → 改为 `Modifier.*.mask`
- `CustomKeyboardView.MOD_ALTGR = 16` 及其 `|= 0x40` 转换 → 直接 `Modifier.RIGHT_ALT.mask`
- `CH9329MSKBMap.KBShortCutKey().get("AltR")` 这条并行换算路径

验收：全仓 `grep "0x40"` 只允许出现在 `Modifier.RIGHT_ALT` 的定义处。

### 4.3 死键

保留 stash 的做法，这是整个方案最好的部分：

```java
b.dead(0x2F, LEVEL_BASE, '^')      // 位置 + 层 + 该层的 spacing accent
```

约束（构造期抛异常）：

1. 声明位置必须已有 cell；
2. 该层的字符必须等于声明的 accent（保证"键帽 = 宿主输出"）；
3. 同一 accent 只能声明一次。

运行时推导：`NFD(目标字符)` → 必须是"基字符 + 单个非间距标记" → 查 spacing accent → 查表得死键 →
输出 `[死键击, 基字符击]`。单独的 accent（`~`、`¨`）→ `死键 + Space` 提交。

**BE 表的死键缺口需独立核实，不以 Basic 数据为准**。
`BasicKeyboardLayout.BE_AZERTY` 在 0x34 / 0x31 的 AltGr 层写了 `´` 和 `` ` ``，
但 Basic 模型没有「这个字符是死键」的表达能力，它的 AltGr 字符只是普通输出。
真实 BE 布局应声明 4 条（`^` `¨` `´` `` ` ``），具体 HID 位置按参考布局逐一确认，
并写进 §7 Step 6 的手工验证矩阵。

### 4.4 反向索引与"可见即可发送"

保留：`LayoutTable.build()` 时生成 `char → KeyStroke[]`，死键层不进入直接索引
（否则 `^` 会被当成普通字符发出去，留下宿主 pending 状态）。

`KeyCapModel` 的候选派生规则固定为（顺序即优先级，写死在一处，不由表数据决定）：

1. 表声明的候选（折叠数字行、便利符号）
2. AltGr 层字符 → Shift+AltGr → Shift
3. 基字母在本表中已存在的预组合变体（`é è ê` on `e`）
4. 该位置任一层的死键能组合出的字符（小写先占位，大写补空位）

**规则修正（相对于 stash）**：候选不再要求 `resolve()` 非空，而是要求
"`resolve()` 非空 **或** `UnicodePolicy` 允许该字符"。这样 US 布局的 `€ ¥ £` 能回到长按面板，
不再是 stash 评审里发现的回归。

### 4.5 候选数量与面板

**待定，需拍板（Q1）**。两个方案：

| 方案 | 说明 | 优点 | 缺点 |
|---|---|---|---|
| A. 回归 9 格 | `SLOT_COUNT = 9`，多余候选进"更多"二级面板（点击选择） | 单手势可选，命中率高；几何类恢复自洽 | 要多做一层面板 UI |
| B. 保留 20 槽 | 3×3 滑动 + 其余靠逐格命中测试 | 一次长按能看到全部 | 两套选择机制、类注释与实现不符、误触率高 |

**推荐 A**。理由：现在 `GRID_TO_SLOT` 仍是 3×3、`pickSlot()` 永远返回 ≤8，
9–19 只能靠 `updateAlternateSelection()` 的命中测试——两套机制迟早各自漂移。
无论选哪个，都必须**只保留一套选择路径**。

---

## 5. Unicode 回退策略（重做）

| 目标 OS | 机制 | 默认 | 前提 | 期限 |
|---|---|---|---|---|
| Linux | `Ctrl+Shift+U` + hex + Enter | 开 | 无（GTK/Qt 通用） | 无 |
| Windows | Alt + 十进制码（numpad） | **关** | 仅 ≤ `0xFF`，且依赖活动代码页 | 无 |
| macOS | Option + 4 位 hex | **关** | 宿主当前输入源必须是 **Unicode Hex Input** | 无 |

关键判断（这是 stash 里最需要纠的地方）：

- macOS 这条序列**与"模拟法语 AZERTY 布局"互斥**：用 Unicode Hex Input 时，Option+键 不再产生布局字符。
  因此它不能作为默认回退，只能作为"用户明确知道自己在干什么"的可选项，且 UI 必须说明前提。
- Windows 上 `0xFF` 以上一律 `SKIP`，并在发送结果里汇总："`œ`、`中` 共 2 个字符未能发送"。

`UnicodePolicy` 作为可注入对象，让翻译层保持纯函数：

```java
interface UnicodePolicy {
    boolean allows(int codePoint);
    boolean userConfirmed();   // Compose 的警告弹窗结果
}
```

统一策略：**所有调用点**（Compose、语音、Agent 终端、快捷键、IME 直发）用同一份策略。
stash 里 `KmProImeDirectSendController` 直接把 `allowUnicode` 从 `false` 翻成 `true` 且无提示，
属于必须修掉的不一致。

---

## 6. 谁写谁读（布局偏好）

现状：KM Basic 走 `BasicKeyboardLayoutManager`（探测 + 手动选择），
KM Pro 走 `KmProKeyboardLayoutPrefs`（设置页下拉），`target_os` 走 `AppPrefs` 裸 key，
另外 stash 还往通用设置里塞了一个**没有任何 Java 接线的空 spinner**。

目标：

1. **一个** `LayoutSettings`（包 `prefs`），字段：`layoutId`、`targetOs`、`lastProbeTime`。
2. 写入者只有两处：设置页下拉、探测确认。探测结果只作为**建议**，由用户确认后落盘。
3. 读取者：`LayoutSettings.resolve()`，内部用 `OnSharedPreferenceChangeListener` 失效缓存，
   不再每次读 `SharedPreferences` 比对字符串，也不再是进程级可变静态缓存。
4. 删除 `KmProKeyboardLayoutPrefs` 里 10 个 `LAYOUT_*` 字符串常量（`LayoutId.prefId()` 是唯一真相）。
5. `fragment_settings_general.xml` 里的 `target_keyboard_layout_spinner`：**接线到第 1 条，或删除**。
   不允许留空控件。

---

## 7. 迁移步骤（每步都能独立验证、独立回滚）

### Step 0 — 落地内核，不接 UI

- 从 `stash@{0}` 取出 `keylayout` 包（含 18 个测试），rebase 到当前 HEAD。
  已核对的兼容点：`BasicKeyboardLayoutManager.getCurrentLayout()`、`isEmbeddedInKmPro()` 在 HEAD 仍存在
  （**仅只读调用**，不改 `keyboard/` 包任何文件）。
- 编译 + 跑 `:app:testDebugUnitTest --tests "com.openterface.keymod.keylayout.*"`。
- **不合并** stash 的 UI 改动（`CustomKeyboardView`、settings spinner、`AlternatePopupGeometry`）。

验收：18 个测试全绿；`git diff` 中没有任何 View/Fragment 改动。

### Step 1a — 建差异账本（只读，不改任何数据）

- 新增 `BasicProParityTest`（只读两个模型，两边都不改）：
  对 10 个 `LayoutId` × 每个 HID，比对 `LayoutTable` 与 `BasicKeyboardLayout` 的
  base/shift/altGr 字符。
- 差异**不做断言失败**，而是全部落入 `PARITY_GAPS` 豁免清单，并用
  `assertEquals(N, PARITY_GAPS.size())` 锁定长度：CI 保持绿，但任何**新增**差异立刻红。
- 每条豁免必须带：`LayoutId` + HID + Basic 值 + Pro 值 + 原因分类
  （`PRO_MISSING` / `BASIC_MISSING` / `DEAD_KEY_SEMANTIC` / `ISO_ONLY` / `BASIC_BUG`）。
- 产出：一份按布局分组的待修清单（测试输出的失败信息 + `docs/KEYBOARD_PARITY.md`）。

验收：测试绿；`KEYBOARD_PARITY.md` 条目数 = `PARITY_GAPS` 长度；
`git status` 中 `.../keyboard/`、`.../basic/` 零改动。

### Step 1b — 按账本分批修 Pro（Basic 一行不动）

- 修的顺序按原因分类：`PRO_MISSING`（Pro 少字符，最危险）→ `DEAD_KEY_SEMANTIC` → 其余。
- 每修一批：从 `PARITY_GAPS` 删掉对应条目、同步改 `N`，**只许缩短**。
- 同期补三件事：`LayoutCell` 增加 `kana`（JP 假名从 `BasicKeyboardLayout.JP_JIS` **抄**）；
  BE 死键声明（按 §4.3，位置以参考布局确认，**不以 Basic 为准**）；
  删除 `KmProKeyboardLayoutPrefs` 里 10 个 `LAYOUT_*` 重复常量。

验收：

- 10 个 Pro golden test + `BasicProParityTest` 全绿。
- `PARITY_GAPS` 长度相比 Step 1a **单调下降**（每批都更短）。
- `git diff --stat` 中 `app/src/main/java/com/openterface/keymod/keyboard/` 与 `.../basic/` **零改动**。

> `BASIC_BUG` 类不修 Pro，也不改 Basic（本轮硬约束）：记进 `docs/KEYBOARD_PARITY.md`
> 的「Basic 待修」小节，等 Basic 解冻时处理。

### Step 2 — 修饰键归一

- `KeyStroke` 改用 `Modifier`；删除 `CustomKeyboardView.MOD_ALTGR` 与 `|= 0x40`、`parseHex("AltR")` 两条旁路。
- `KeyReportTranslator` 的 `<CTRL>/<SHIFT>/<ALT>/<CMD>` 标签改为产出 `Modifier.mask`。

验收：`grep 0x40` 只命中 `Modifier.RIGHT_ALT`；translator 测试全绿。

### Step 3 — 展示归一

- `LayoutOverlay` 升级为 `KeyCapModel`，含 `kana`、`cornerHint`、`candidates`。
- `CustomKeyboardView.applyLayoutOverlay()` 只做"模型 → 键帽"的赋值，不再自带映射逻辑。
- 清掉 frame XML 里残留的字符属性（`keyAlternates` / `keySymbolLabel` / `keyRequiresShift`），
  XML 只留几何、宽度、角色。
- 删除 4 个 `*_symbols.xml`（已确认 0 引用）。

验收：10 语言 × 竖屏/横屏，截图比对键帽；`LayoutOverlayTest` 全表属性测试全绿。

### Step 4 — 文本管线归一

- `HidTextKeystrokeSender` 只保留门面：`send(text, ctx, layoutId, policy, cancel, progress)`。
- 所有调用点显式传 `layoutId`（Compose / 语音 / Agent 终端 / 快捷键 / IME 直发）。
- `allowUnicode` 收敛到 `UnicodePolicy`，禁止调用点各写一个布尔。

验收：全仓 `HidTextKeystrokeSender.send(` 调用点数量 = 门面重载数量；
`KeyReportTranslatorTest` + `ReportPlayerTest` 全绿。

### Step 5 — 交互收口

- 候选面板按 §4.5 的选定方案统一为一套选择路径。
- 删除 `AlternateOption.deadKeyNeedsShift`（已走管线，字段被遗留且值取错）。
- 修复/删除 settings 空 spinner。
- 布局名 10 条字符串补齐到 `values-zh-rCN` 等现有翻译目录。

验收：长按交互手工回归；`grep target_keyboard_layout_spinner` 有 Java 接线或 0 命中。

### Step 6 — 验收矩阵

10 语言 × 3 OS × 3 界面形态。每格检查：字母、数字行 + Shift、AltGr 符号、一个死键组合、
一个必须被跳过的字符。表格式见 `docs/KEYBOARD_LAYOUTS.md` §10。

---

## 8. 待拍板问题

| # | 问题 | 选项 | 建议 |
|---|---|---|---|
| Q1 | 候选面板槽位 | A. 回归 9 格 + 更多面板 / B. 保留 20 槽 | **A** |
| Q2 | JP 假名 | A. 只做提示不做发送 / B. 不做 JP | **A** |
| Q3 | Windows 回退 | A. 只支持 ≤0xFF 并明确跳过 / B. 引入剪贴板注入 | **A**（B 另立项目） |
| Q4 | 探测角色 | A. 唯一写入者（统一 prefs） / B. 只是建议 | **B + 统一 prefs key** |
| Q5 | 拆分提交粒度 | A. 按 Step 提交 6 次 / B. 合成 2–3 次 | **A** |

已定案（本轮不再讨论）：

- **KM Basic 零改动**：`keyboard/`、`basic/` 两个包不进不出；两边数据靠 `BasicProParityTest` 对齐。
- **Basic 数据长期保留，且是 Pro 的字符真值基准**：Pro 以 Basic 为参考逐批修正；
  Basic 自身的 bug 单独记账（`BASIC_BUG`），不照抄、也不回头改。
- **Pro 数据源 = `LayoutTable`**：理由见 §2.1–§2.3。
- **不做 Basic 与 Pro 的数据合并**：两套长期并存，parity test 只负责防漂移。

---

## 9. 性能预算与测量

`LayoutTable.build()` 在类初始化时对"死键数 × 字符数"做 NFC 归一，10 张表累计上万次；
`KeyCapModel` 派生对每个键遍历整张字符表。这两处都可能造成首次开键盘的卡顿。

- 预算：首次构表 + 全部键帽派生 ≤ 30 ms（中端机）。
- 测量：`Debug.startMethodTracing` 采样一次竖屏构建，把数字写回本文档。
- 若超标：候选派生结果缓存在 `LayoutTable`（表构建后不变），或把表的构建移出主线程。

---

## 10. 验收标准（Definition of Done）

1. `layout` 包零 `android.*` 依赖（`androidx.annotation` 除外），
   可用 `grep -rn "^import android" app/src/main/java/com/openterface/keymod/layout` 校验（应无输出）。
2. 10 语言 golden test、不变量测试、全表属性测试、player 测试、`BasicProParityTest` 全绿。
3. 全仓只有一处把 `Modifier` 映射成 HID 字节。
4. 全仓只有一套候选选择路径、一套 Unicode 策略、一个布局偏好写入点。
5. 无空控件、无死字段、无重复常量。
6. `docs/KEYBOARD_LAYOUTS.md` 与实现一致（能力矩阵、known limits 更新）。
7. `app/src/main/java/com/openterface/keymod/keyboard/` 与 `.../basic/` 零改动（本轮硬约束）。
8. `BasicProParityTest` 的 `PARITY_GAPS` **只减不增**，每条豁免都带原因分类；
   `docs/KEYBOARD_PARITY.md` 与该清单逐条一致。