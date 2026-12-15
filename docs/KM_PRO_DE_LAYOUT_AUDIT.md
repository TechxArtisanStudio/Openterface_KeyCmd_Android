# KM Pro 德语布局（DE）审查报告

- 日期：2026-11-19
- 适用版本：App 0.38（keyboard-base 分支 `1989a3c` + 当时未提交的 DE/FR 改动）
- 范围：KM Pro 的德语（de-DE，QWERTZ）电容层与长按候选。Basic 侧、KM Pro 其他布局不在范围内。
- 结论：**数据层（物理位置）基本正确，问题集中在“帧折叠 + 候选通道 + 可达性测试”**。已按本报告修复，详见“修复”一节。

## 1. 方法

### 1.1 可达平面

KM Pro 在全部入口都设置了 `showGuiHidKey="false"`（`fragment_composite.xml`、`fragment_composite_split.xml`、`fragment_terminal.xml`、`fragment_keyboard.xml` 等），因此实际使用 no-GUI 帧：

| 方向 | 帧文件 | 字符键 HID |
| --- | --- | --- |
| 竖屏 | `keyboard_lower_portrait_no_gui.xml` | 0x04–0x1D、0x38 |
| 横屏（PC） | `keyboard_lower_landscape_no_gui_pc.xml` | 同上 |
| 横屏（mac） | `keyboard_lower_landscape_no_gui_mac.xml` | 同上 |

帧上**没有**数字行（0x1E–0x27）、**没有** `,`（0x36）与 `.`（0x37）专用键，也没有 ISO 键 0x64。表中声明在这些位置上的字符，必须折到上述 27 个键的候选里，否则触摸用户永远打不出。

### 1.2 一条候选的完整路径

1. `LayoutTable`：HID → 四层字符（base / Shift / AltGr / AltGr+Shift）+ 死键声明 + 候选声明。
2. `KeyCapModel.deriveCandidates`：declared → AltGr → AltGr+Shift → Shift → 表内预组合变体 → 死键组合 → 本键死键组合。
3. `KeyCapModel.forHid`：取 label / shift / corner / candidates。
4. `CustomKeyboardView.applyKmProKeyCaps`：写回键帽。
5. `CustomKeyboardView.alternatesFor`：丢弃与键面本字同字的候选，截断到 `MAX_CAP_CANDIDATES = 6`。
6. `resolveFromActiveLayout` → `LayoutTable.resolve(char)`：候选按下时转成真实 HID 笔画（死键两击也算）。

因此“能在候选里看到”与“能发出去”是两道独立的门槛，审查必须同时检查。

## 2. 修复前的逐键矩阵

下表是 0.38 上**实际可见**的候选（已按第 1.2 节第 5 步过滤）。

| 帧键 | HID | 可见候选 | 问题 |
| --- | --- | --- | --- |
| q | 14 | `1 ! @` | — |
| w | 1A | `2 "` | 缺 `²` |
| e | 08 | `3 § ³ € é è` | `ê` 被 6 格挤出 |
| r | 15 | `4 $` | — |
| t | 17 | `5 %` | — |
| z | 1C | `6 &` | — |
| u | 18 | `7 / { ü ú ù` | `ü` 位置尚可，但 `Ü` 缺失；`ù` 已被挤出 |
| i | 0C | `8 ( [ í ì î` | — |
| o | 12 | `9 ) ] ö ó ò` | `Ö` 缺失；`ò` 已被挤出 |
| p | 13 | `0 = }` | — |
| a | 04 | `ü Ü ä á à â` | 元音键挂错变音（`a` 挂 `ü`） |
| s | 16 | `ö Ö` | `s` 挂 `ö`，`ß` 反而在 `y` |
| d | 07 | `ä Ä` | `d` 挂 `ä`，与 `a` 的 `ä` 重复 |
| f | 09 | `+` | — |
| g | 0A | `*` | — |
| h | 0B | `#` | — |
| j | 0D | `'` | — |
| k | 0E | `^` | — |
| l | 0F | `°` | — |
| y | 1D | `ß ? ý` | `ß` 不在 `s`，直觉相反 |
| x | 1B | `\` | — |
| c | 06 | `<` | — |
| v | 19 | `>` | — |
| b | 05 | `\|` | — |
| n | 11 | `~` | — |
| m | 10 | `µ` | — |
| `-` | 38 | `_` | 帧上唯一的标点键只给了 `_` |

## 3. 问题清单

### P0 —— 字符完全打不出

1. **`,` `;` `.` `:` 不可达。** 四个字符只声明在 0x36/0x37，帧上没有这两个位置；同时 `alternates` 是逗号分隔字符串，`CustomKeyboardView.alternatesFor` 还会显式丢弃裸逗号，所以逗号连“作为候选”都进不来。US 布局 `o` 键的 `","` 候选同样因此丢失。
2. **`²` 不可达。** 只存在于 0x1F 的 AltGr 层；`w` 只折叠了 `2` 与 `"`，而同类位置的 `e` 却带了 `§` 与 `³`，不对称。

### P1 —— 能打出，但设计错误或入口缺失

3. **元音变音挂错键且重复。** `a` 声明 `ü/Ü`、`s` 声明 `ö/Ö`、`d` 声明 `ä/Ä`；与此同时 `KeyCapModel.addDirectVariants` 会从 `u/o/a` 自动派生 `ü/ö/ä`。结果是：
   - `ü` 同时出现在 `a` 与 `u`；
   - `ö` 同时出现在 `s` 与 `o`；
   - `ä` 同时出现在 `d` 与 `a`；
   - `a/s/d` 的角标分别印着 `ü/ö/ä`，与德语直觉相反；
   - 与 `LayoutTableDE` 类注释“同一字符不在两个键上”直接矛盾。
4. **死键 `´` 与 `` ` `` 没有入口。** 它们只作为 0x2E 的 base/Shift 存在，帧上没有该键；`resolve` 虽然能发送（dead + Space），但 UI 上选不到。
5. **`ê ù û ò ô` 被 6 格上限挤出。** `e` 有 7 个候选、`u`/`o` 各 7 个，第 7 个永远不显示。德语的 `ê` 极罕见，可接受为已知限制；但必须在文档里写清楚，否则会被当成 Bug。
6. **跨 OS 差异未建模。** 表是 Windows/Linux 的 AltGr 语义（`@`=AltGr+Q、`[`=AltGr+8、`{`=AltGr+7、`|`=AltGr+<、`\`=AltGr+ß、`~`=AltGr++）；macOS 的德语输入源用 Option 组合，位置不同。`LayoutTable.resolve(char)` 不带 OS 参数，`TargetOs` 只影响 Unicode 回退，因此目标为 macOS 时会打错。本轮只记录，不引入 per-OS 表。

### P2 —— 测试、文档与共用代码的次生问题

7. **`^`/`°` 的宿主键容易被误读。** `^` 与 `°` 的真实位置是 0x35，帧上没有该键，因此它们靠 `k`/`l` 的声明折出来；这不是重复，但审查时容易把 `k` 的 `^` 误当成“键面本字”。
8. **裸键会残留 ANSI 候选/角标。** `applyKmProKeyCaps` 只在 `alternatesFor` 返回非 null、`cap.cornerHint` 非 null 时覆盖；表里没有候选的键会继续显示帧 XML 的 ANSI 值（本轮 `l` 变空后就会踩到）。
9. **角标回退会印出 Shift。** `KeyCapModel.forHid` 在 `cornerHint == null` 时取 `candidates[0]`，而候选第一位通常是 Shift 层；对没有声明候选的键，角标会重复键帽上已有的大写字母。
10. **清单过时。** `build/tmp/km-pro-checklist.md` 的 §8.5/Q1 仍写着“`w` 与 `x` 都有 `\`”，实际 `\` 的重复入口在上一轮已经去掉；§8.1 的“GUI 帧选项”在当前构建里也没有入口。
11. **测试辅助函数把 0x36/0x37 当成帧上可见。** `LayoutGoldenSupport.FRAME_PUNCTUATION` 与 `LayoutTableFRGoldenTest` 的可见键集合包含 0x36/0x37，会掩盖“字母只落在帧外位置”的问题。本轮不改，记录在案。

## 4. 修复

### 4.1 候选通道（共用代码）

候选不再编码成逗号分隔字符串，避免“分隔符不能当数据”的结构性缺陷：

- `LayoutCell.alternates`：`String` → `List<String>`，`LayoutCell.parseAlternates` 负责解析旧的紧凑写法；`LayoutTable.Builder` 新增 `String[]` 重载。
- `CustomKeyboardView.Key.alternates`：`String` → `List<String>`；XML 解析仍走 `splitAlternatesTokens`，GUI 帧的 `",9"` 等旧简写语义不变。
- `alternatesFor` 删除“丢弃逗号”的特判，保留“跳过键面本字”和 6 格上限。
- `applyKmProKeyCaps` 对表内存在的每个键**无条件**接管 `alternates` 与 `cornerHint`，空就是空，不再让 ANSI 值漏进来。
- `KeyCapModel.forHid` 的角标回退跳过 base 与 Shift：键帽已经印了它们，角标只广告“多出来的东西”。

US 的 `o` 候选 `","` 也随通道修复恢复。

### 4.2 DE 表重排

| 帧键 | HID | 候选（角标为第一项） | 说明 |
| --- | --- | --- | --- |
| q | 14 | `1 ! @` | 不变 |
| w | 1A | `2 " ²` | 补 `²` |
| e | 08 | `3 § ³ € é è` | 不变；`ê` 留作两击死键 |
| r | 15 | `4 $` | 不变 |
| t | 17 | `5 %` | 不变 |
| z | 1C | `6 &` | 不变 |
| u | 18 | `7 / { ü Ü ú` | `ü/Ü` 归位 |
| i | 0C | `8 ( [ í ì î` | 不变 |
| o | 12 | `9 ) ] ö Ö ó` | `ö/Ö` 归位 |
| p | 13 | `0 = }` | 不变 |
| a | 04 | `ä Ä á à â` | `ä/Ä` 归位 |
| s | 16 | `ß ?` | `ß ?` 从 `y` 移来 |
| d | 07 | `` ´ ` `` | 死键入口 |
| f | 09 | `+` | 不变 |
| g | 0A | `*` | 不变 |
| h | 0B | `#` | 不变 |
| j | 0D | `'` | 不变 |
| k | 0E | `^` | 不变 |
| l | 0F | `°` | 不变 |
| y | 1D | `ý` | 由 `´`/`` ` ``/`^` 组合派生 |
| x | 1B | `\` | 不变 |
| c | 06 | `<` | 不变 |
| v | 19 | `>` | 不变 |
| b | 05 | `\|` | 不变 |
| n | 11 | `~` | 不变 |
| m | 10 | `µ` | 不变 |
| `-` | 38 | `. , _ : ;` | 帧上唯一能承接标点的键 |

结果：

- `ü/ö/ä/ß/´/`` ` ``/°/²` 各只有一处入口；
- `, . ; : ²` 首次在帧上可达；
- 每个字母键至少保留一个候选，不会退化成“长按重复字母”。

## 5. 验收

新增/更新的测试：

- `LayoutTableDEGoldenTest.umlautsLiveOnTheirVowels`：`a` 首候选 `ä` 且不含 `ü`；`u` 含 `ü` 不含 `ö`；`o` 含 `ö`；`s` 含 `ß`；`d` 含 `´` 与 `` ` ``。
- `LayoutTableDEGoldenTest.phoneFrameCandidatesAreUniqueAndSendable`：27 个帧键、按 view 的 6 格规则取候选，断言无重复且每个都能 `resolve`。
- `LayoutTableDEGoldenTest.thePhoneFrameTypesCommaPeriodSemicolonColonAndSquared`：`, . ; : ²` 出现在候选并集。
- `KeyCapModelTest.cornerHintFallsBackToTheFirstCandidateThatIsNotAlreadyPrinted`：角标不得重复键帽已有字符。
- 既有 `LayoutTableInvariantTest`、FR/BE golden、`KeyCapModelTest` 全部通过。

运行命令：

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests "*LayoutTableDE*" --tests "*KeyCapModelTest*" `
  --tests "*LayoutTableInvariantTest*" --tests "*LayoutTableFR*" --tests "*LayoutTableBE*"
```

## 6. 已知限制（不在本轮修）

| 限制 | 影响 | 处理建议 |
| --- | --- | --- |
| `ê ù û ò ô ẞ` 点不到 | 6 格上限、`ẞ` 非标准键位 | 接受；稀有字符走死键两击或 Unicode 回退 |
| macOS 德语 AltGr 与 Windows 不同 | mac 目标上 `@ [ ] { } \| \ ~` 会打错 | 需要 per-OS 覆盖表；先真机实测确认差异 |
| `LayoutGoldenSupport.FRAME_PUNCTUATION` 含 0x36/0x37 | 测试可能误判字母可达 | 后续把帧可见集合收敛为 0x04–0x1D + 0x38 |
| 候选仍按“一符一键”摊在字母上 | 物理键同组字符（`^ °`、`´ `` ` ``、`+ * ~`、`# '`）被拆散 | 若追求“按物理键分组”，需整体重排并同步更新清单 |