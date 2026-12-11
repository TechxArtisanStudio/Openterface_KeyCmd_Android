# KM Pro 键盘布局字符级完整性测试清单

> 验收标准：**字符级完整覆盖**——每个布局声称能输出的字符，都必须通过逐键路径或 Unicode 输入路径正确送达目标主机。不是"字母区能打出正确字母"就算通过。

---

## 阶段 1：US QWERTY — 基准路径验证

### 1.1 逐键路径（Direct Keystroke Path）

**测试目标**：所有 ANSI 可见字符通过 HID Report 直接输出。

| 测试项 | 字符集 | 预期行为 | 验收标准 |
|--------|--------|----------|----------|
| 1.1.1 字母区 26 键 | `a-z` / `A-Z` | base=无修饰, shift=LEFT_SHIFT | 52 个字符全部 resolve 为单步 KeyStroke |
| 1.1.2 数字行 10 键 | `1-0` 基础层 + `!@#$%^&*()` Shift 层 | 20 个字符 | 每个数字键的 base 和 shift 各解析为单步 |
| 1.1.3 标点行 11 键 | `` `~-_=+[{]}\|;:'",<.>/? `` | 22 个字符 | 每个标点的 base/shift 都解析到正确的 HID |
| 1.1.4 空格键 | Space (0x2C) | 单步 KeyStroke | 无修饰，HID=0x2C |

**通过条件**：47 个 cellCount 全部覆盖，`duplicateCharacters()` 返回空列表。

### 1.2 Unicode 输入路径（OS Unicode Entry）

**测试目标**：当前布局无法直接产生的字符，通过目标操作系统的 Unicode 输入序列送达。

> 这不是剪贴板粘贴：手机不复制任何内容，目标机也不执行粘贴。手机作为 HID 键盘，
> 在目标机上敲出系统级的“输入码点”快捷键，由目标机输入法生成字符。
> 实现见 `UnicodeEntry`，触发顺序见 `KeyReportTranslator.appendCodePoint`。

| 目标 OS | 发送的序列 | 前置条件 | 可表达上限 |
|---------|------------|----------|------------|
| Linux | `Ctrl+Shift+U` → 4 位十六进制 → `Enter` | 无 | U+FFFF |
| macOS | 按住 `Option` 输入 4 位十六进制 | 目标机需添加 **Unicode Hex Input** 输入源 | U+FFFF |
| Windows | `Alt` + 小键盘 4 位十进制（Alt+0ddd） | 需支持 Alt 码输入 | **U+00FF** |

**测试项**：

| 测试项 | 字符 | 预期行为 | 验收标准 |
|--------|------|----------|----------|
| 1.2.1 欧元符号 | `€` (U+20AC) | resolve 返回 null → Unicode 输入 | macOS/Linux 出现 €；Windows 预期 skipped，超出 Alt 码上限 |
| 1.2.2 德语字符 | `ß` `ä` `ö` `ü` | resolve 返回 null | Unicode 输入后正确显示（均在 U+00FF 内，三个 OS 都可送达） |
| 1.2.3 法语字符 | `é` `è` `à` `ç` | resolve 返回 null | Unicode 输入后正确显示（均在 U+00FF 内） |
| 1.2.4 英镑符号 | `£` (U+00A3) | resolve 返回 null | Unicode 输入后正确显示 |

**通过条件**：`table.resolve('€')` == null；在满足前置条件的目标机上，Unicode 输入路径能正确送达；Windows 上 `€` 记为 `UNSUPPORTED_OS_SEQUENCE` 属于预期行为，不算失败。

**跳过原因对照**（`KeyPlan.SkipReason`）：
- `NO_MAPPING`：可打印 ASCII（≤ U+007E）布局无法产生，绝不猜键
- `UNICODE_DISABLED`：策略未允许 Unicode 输入
- `UNSUPPORTED_OS_SEQUENCE`：目标 OS 无法表达该码点（例如 Windows 送 €）

### 1.3 无 AltGr / 无死键验证

| 测试项 | 预期 |
|--------|------|
| `deadKeyAccents()` | 返回空集 |
| 每个 cell | `hasAltGrLayer()` 返回 false |

---

## 阶段 2：DE QWERTZ — AltGr 与死键完整覆盖

### 2.1 QWERTZ 位移验证

| 测试项 | 字符 → 预期 HID | 验收标准 |
|--------|-----------------|----------|
| 2.1.1 z/y 互换 | `z` → 0x1C (无 US 的 y 位置) | 单步 KeyStroke |
| 2.1.2 | `y` → 0x1D (无 US 的 z 位置) | 单步 KeyStroke |
| 2.1.3 | `Z` → Shift+0x1C | 大写正确 |

### 2.2 元音变音 Umlaut 直出

| 字符 | 预期 HID | 层级 |
|------|----------|------|
| `ä` / `Ä` | 0x34 base / shift | 直出，无死键 |
| `ö` / `Ö` | 0x33 base / shift | 直出 |
| `ü` / `Ü` | 0x2F base / shift | 直出 |
| `ß` | 0x2D base | 直出 |

### 2.3 AltGr 层完整覆盖（关键测试）

**这是 DE 布局最容易出错的地方**。用户在 US 键盘上直接打出的符号，在 DE 键盘上需要 AltGr。

| 字符 | 预期组合 | 目标主机验证 |
|------|----------|--------------|
| `@` | AltGr + 0x14 (q 位置) | 在 TextEdit 中输出 @ |
| `€` | AltGr + 0x08 (e 位置) | 输出 € |
| `µ` | AltGr + 0x10 (m 位置) | 输出 µ |
| `\` | AltGr + 0x2D (ß 位置) | 输出 \ |
| `\|` | AltGr + 0x64 (ISO 键) | 输出 \| |
| `[` | AltGr + 0x25 (8 位置) | 输出 [ |
| `]` | AltGr + 0x26 (9 位置) | 输出 ] |
| `{` | AltGr + 0x24 (7 位置) | 输出 { |
| `}` | AltGr + 0x27 (0 位置) | 输出 } |
| `~` | AltGr + 0x30 (+ 位置) | 输出 ~ |

**通过条件**：每个 AltGr 字符解析为 `KeyStroke(RIGHT_ALT, hid)`。

### 2.4 死键状态机验证

DE 布局有三个死键：`´` (acute), `` ` `` (grave), `^` (circumflex)。

| 测试项 | 操作序列 | 预期输出 |
|--------|----------|----------|
| 2.4.1 死键 + 元音 | 按 ´ (0x2E) → 按 e | `é` |
| 2.4.2 死键 + 元音 | 按 \` (Shift+0x2E) → 按 a | `à` |
| 2.4.3 死键 + 元音 | 按 ^ (0x35) → 按 o | `ô` |
| 2.4.4 死键独立输出 | 按 ^ → 按 Space | `^` (提交孤立重音) |
| 2.4.5 大写组合 | 按 ^ → 按 Shift+A | `Â` |

**关键陷阱**：死键必须先发送 dead key 键击，再发送字母键击——两步序列，不是单步。

### 2.5 手机框架折叠候选验证

手机框架没有数字行，数字必须折叠到字母键的长按候选中。

| 键位 | 预期候选 | 验收标准 |
|------|----------|----------|
| q (0x14) | `1`, `!` | 长按出现 1 |
| w (0x1A) | `2`, `"`, `²` | 长按出现 2 |
| e (0x08) | `3`, `§`, `³` | 长按出现 3 |
| o (0x12) | `9`, `)`, `]`, `ö`, `Ö` | 长按出现 ö |
| u (0x18) | `7`, `/`, `{`, `ü`, `Ü` | 长按出现 ü |
| a (0x04) | `ä`, `Ä` | 长按出现 ä（不是 ü！） |
| s (0x16) | `ß`, `?` | 长按出现 ß |
| d (0x07) | `´`, `` ` `` | 长按出现两个死键符号 |

**通过条件**：
1. 每个候选字符 `resolve()` 不为 null
2. 框架可见范围内（27 个键位）无重复候选
3. 所有 26 个字母在手机框架中可达

### 2.6 DE 完整字符矩阵

```
必须 resolve 成功的字符集（共 ~85 个）：
ßäöüÄÖÜ€@\\{}[]~|^°§µ
!"#$%&'()*+,-./0123456789:;<=>?`
abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ
```

---

## 阶段 3：FR AZERTY — 特殊位置覆盖

### 3.1 AZERTY 字母位移验证

AZERTY 相比 QWERTY 有三组字母位置互换：

| US 位置 | FR 输出 | FR HID | 说明 |
|---------|---------|--------|------|
| 0x14 (Q) | `a` / `A` | base/shift | A 与 Q 互换 |
| 0x04 (A) | `q` / `Q` | base/shift | |
| 0x1A (W) | `z` / `Z` | base/shift | Z 与 W 互换 |
| 0x1D (Z) | `w` / `W` | base/shift | |
| 0x33 (;) | `m` / `M` | base/shift | M 从字母区移到标点位置 |
| 0x10 (M) | `,` / `?` | base/shift | 逗号移到 M 位置 |

### 3.2 数字行反转

FR 布局的数字行与 US **完全相反**：基础层是符号，Shift 层是数字。

| HID | 基础层 | Shift 层 | AltGr 层 |
|-----|--------|----------|----------|
| 0x1E | `&` | `1` | - |
| 0x1F | `é` | `2` | `~` (死键) |
| 0x20 | `"` | `3` | `#` |
| 0x21 | `'` | `4` | `{` |
| 0x22 | `(` | `5` | `[` |
| 0x23 | `-` | `6` | `\|` |
| 0x24 | `` ` `` | `7` | `\\` (死键) |
| 0x25 | `_` | `8` | `^` (已在 0x2F) |
| 0x26 | `£` | `9` | `@` |
| 0x27 | `à` | `0` | `@` |

**测试**：输入 `1` 必须发送 `Shift+0x1E`，不是 `0x1E`。

### 3.3 AltGr 符号层

| 字符 | 预期组合 |
|------|----------|
| `@` | AltGr + 0x27 (à/0 位置) |
| `#` | AltGr + 0x20 |
| `{` | AltGr + 0x21 |
| `}` | AltGr + 0x2E |
| `[` | AltGr + 0x22 |
| `]` | AltGr + 0x2D |
| `\|` | AltGr + 0x23 |
| `\` | AltGr + 0x25 |
| `€` | AltGr + 0x08 (e 位置) |

### 3.4 四个死键完整验证

FR 布局有 **四个** 死键（比 DE 多一个）：

| 死键 | HID 位置 | 层级 | 组合目标 |
|------|----------|------|----------|
| `^` (circumflex) | 0x2F base | LEVEL_BASE | â ê î ô û |
| `¨` (diaeresis) | 0x2F shift | LEVEL_SHIFT | ä ë ï ö ü |
| `~` (tilde) | 0x1F altGr | LEVEL_ALTGR | ã ñ õ |
| `` ` `` (grave) | 0x24 altGr | LEVEL_ALTGR | à è ù |

**逐组合测试**：

| 测试 | 按键序列 | 预期输出 |
|------|----------|----------|
| 3.4.1 | ^ → a | `â` |
| 3.4.2 | ^ → Shift+A | `Â` |
| 3.4.3 | ¨ → u | `ü` |
| 3.4.4 | ~ → n | `ñ` |
| 3.4.5 | \` → e | `è` |
| 3.4.6 | ^ → Space | `^` (孤立重音提交) |
| 3.4.7 | ¨ → Space | `¨` (孤立分音符提交) |

### 3.5 特殊 u i o k l m 位置

用户提到的"FR 特殊位置"，是指这些字母在 AZERTY 中的候选折叠：

| 字母 | FR 实际 HID | 手机框架处理 |
|------|-------------|--------------|
| `u` | 0x18 (与 US 相同) | 直出 |
| `i` | 0x0C (与 US 相同) | 直出 |
| `o` | 0x12 (与 US 相同) | 直出 |
| `k` | 0x0E (与 US 相同) | 直出 |
| `l` | 0x0F (与 US 相同) | 直出 |
| `m` | **0x33** (不在字母区！) | **必须折叠**到手机框架可见键位 |

**关键测试**：`m` 在 FR 中位于 0x33（US 的分号位置），手机框架没有这个键位，所以必须通过候选折叠到某个可见字母键。测试 `m` 和 `M` 的 resolve：

```
m → KeyStroke(0, 0x33)  // 单步，但 HID 不在框架字母区
M → KeyStroke(LEFT_SHIFT, 0x33)
```

### 3.6 FR 完整字符矩阵

```
必须 resolve 成功的字符集（共 ~90 个）：
éèàçùâêîôûëïü
€@#{}[]|\\~¨
&"'()-_+/*!§²¤<>=,;:.?
0123456789
abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ
```

**已知限制**：`œ` (ligature) 不在表中，需要走 Unicode 输入路径。

---

## 阶段 4：JP JIS — 日式标点行与 JIS 专用码

### 4.1 字母区保持 ANSI

| 测试项 | 预期 |
|--------|------|
| `a` → 0x04 | 与 US 相同 |
| `m` → 0x10 | 与 US 相同 |
| `A` → Shift+0x04 | 与 US 相同 |

### 4.2 JIS 标点行重排

这是 JIS 与 US 的核心差异：

| HID | JIS 基础 | JIS Shift | US 对应 |
|-----|----------|-----------|---------|
| 0x2D | `-` | `=` | `-` / `_` |
| 0x2E | `^` | `~` | `=` / `+` |
| 0x2F | `@` | `` ` `` | `[` / `{` |
| 0x30 | `[` | `{` | `]` / `}` |
| 0x32 | `]` | `}` | (无对应，JIS 独有位置) |
| 0x33 | `;` | `+` | `;` / `:` |
| 0x34 | `:` | `*` | `'` / `"` |

### 4.3 括号位置左移

| 字符 | HID | 说明 |
|------|-----|------|
| `(` | Shift+0x25 | US 在 Shift+0x26 (9) |
| `)` | Shift+0x26 | US 在 Shift+0x27 (0) |
| `0` | 0x27 base | 无 Shift 符号 |

### 4.4 JIS 专用码位

| 字符 | HID | 说明 |
|------|-----|------|
| `¥` | 0x89 | International3 (US 的 `\|`) |
| `\|` | Shift+0x89 | |
| `\` | 0x87 | International1 |
| `_` | Shift+0x87 | |

### 4.5 假名标点归属 IME

以下字符**不应**被 JIS 表 resolve，它们属于 IME：

```
、 。 ・ 〜 「 」 ＋ ＊ （ ）
```

测试：`table.resolve('、')` == null

---

## 阶段 5：跨布局通用不变量

以下测试对**每个布局**都必须通过：

### 5.1 无重复声明

```java
assertEquals(Collections.emptyList(), table.duplicateCharacters());
```

**意义**：如果一个字符出现在两个键位，用户长按会看到重复候选，且可能导致第一次声明"覆盖"第二次。

### 5.2 候选可达性

```java
// 每个长按候选都必须能 resolve
for (LayoutCell cell : table.cells()) {
    for (String token : cell.alternates) {
        assertNotNull(table.resolve(token.charAt(0)));
    }
}
```

**意义**：如果候选列表里有个 typo（如 `§` 写成 `5`），用户在长按时看到它，但点击后无输出。

### 5.3 字母全覆盖

```java
// 26 个字母必须在手机框架可见范围内
for (char letter = 'a'; letter <= 'z'; letter++) {
    assertTrue(isOnAVisibleCell(letter) || isOnAVisibleCell(toUpperCase(letter)));
}
```

**意义**：AZERTY 的 `m` 位于 0x33，不在字母区 0x04-0x1D，如果不折叠就不可达。

### 5.4 死键提交完整性

每个死键必须有两条路径：
1. **组合路径**：dead key + letter → accented character
2. **孤立提交路径**：dead key + Space → accent character itself

### 5.5 逐键 + Unicode 输入双路径一致性

| 场景 | 路径 | 预期 |
|------|------|------|
| 字符在表中 | 逐键 | 正确 HID Report |
| 字符不在表中 | Unicode 输入 | 正确 Unicode |
| 字符在表中但需死键 | 逐键 (两步) | 正确组合字符 |
| 字符在表中但需 AltGr | 逐键 (修饰+键) | 正确符号 |

---

## 测试执行顺序总结

```
1. US QWERTY
   ├─ 1.1 字母 52 字符 (a-z, A-Z)
   ├─ 1.2 数字行 20 字符 (1-0, !-))
   ├─ 1.3 标点行 22 字符
   ├─ 1.4 Unicode 输入路径 (€, ß, é, £)
   └─ 1.5 不变量 (无死键, 无 AltGr, 无重复)

2. DE QWERTZ
   ├─ 2.1 z/y 互换
   ├─ 2.2 Umlaut 直出 (ä ö ü ß)
   ├─ 2.3 AltGr 10 字符 (@€µ\|[]{}~)
   ├─ 2.4 死键 3 个 (´ ` ^) × 组合 + 孤立提交
   ├─ 2.5 手机框架候选折叠
   └─ 2.6 完整矩阵 ~85 字符

3. FR AZERTY
   ├─ 3.1 字母位移 (a/q, z/w, m/,)
   ├─ 3.2 数字行反转 (基础=符号, Shift=数字)
   ├─ 3.3 AltGr 9 字符
   ├─ 3.4 死键 4 个 (^ ¨ ~ `) × 组合 + 孤立提交
   ├─ 3.5 特殊位置 m@0x33
   └─ 3.6 完整矩阵 ~90 字符

4. JP JIS
   ├─ 4.1 字母 ANSI 兼容
   ├─ 4.2 标点行重排
   ├─ 4.3 括号位置左移
   ├─ 4.4 JIS 专用码 (¥\_)
   └─ 4.5 IME 归属验证

5. 跨布局不变量
   ├─ 5.1 无重复
   ├─ 5.2 候选可达
   ├─ 5.3 字母全覆盖
   ├─ 5.4 死键双路径
   └─ 5.5 逐键/Unicode 输入一致性
```

---

## 附录：现有 Golden 测试对应关系

| 布局 | 测试文件 | 关键断言 |
|------|----------|----------|
| US | `LayoutTableUSGoldenTest` | 47 cells, no AltGr, no dead keys |
| DE | `LayoutTableDEGoldenTest` | z/y swap, AltGr, 3 dead keys, frame candidates |
| FR | `LayoutTableFRGoldenTest` | AZERTY positions, 4 dead keys, digit inversion, m@0x33 |
| JP | `LayoutTableJPGoldenTest` | ANSI letters, JIS punctuation, ¥\| usages |
| UK | `LayoutTableUKGoldenTest` | £ position, ISO key |
| IT | `LayoutTableITGoldenTest` | àèìòù, accents |
| ES | `LayoutTableESGoldenTest` | Ñ, ¡¿ |
| BE | `LayoutTableBEGoldenTest` | AZERTY + Belgian differences |
| DK | `LayoutTableDanishGoldenTest` | æøå, Nordic positions |

所有测试都继承自 `LayoutGoldenSupport` 的共享断言。
