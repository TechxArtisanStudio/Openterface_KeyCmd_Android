# KM Pro 键盘数据对照账本总结（2026-11-17）

日期：2026-11-17
状态：Step 1a 完成，账本已锁定（109 条）；Step 1b 已完成：真实差异归零，账本剩余 43 条全部是豁免类（见 §九）
关联：`docs/KM_PRO_MULTILINGUAL_KEYBOARD_DESIGN.md` §2.4 / §2.5 / §7 Step 1a–1b
生成器：`app/src/test/java/com/openterface/keymod/keymap/BasicProParityTest.java`
逐条明细：`docs/KEYBOARD_PARITY.md`（由测试自动生成，勿手改）

---

## 一、一句话结论

`keylayout` 与 KM Basic 共有 **109 条字符差异**。扣掉「Pro 更对的死键语义」（20 条）与
「Pro 用专用键处理空格」（10 条）这两类假差异后，**真实待修 79 条**。

但这 79 条不是 79 个独立 bug——归因后只有 **4 类错误模式**，其中一类（比利时布局整行层互换，
20 条）就占了四分之一。修复应按模式批量进行，不按条修。

**最重要的结论：Pro 的表不是"按真实键盘核对"得到的，更像是"按 US 物理位置平移推导"出来的。**
这正是"AI 写的 116 个测试全绿、数据却大面积错位"的原因——测试与实现同源，自证。

---

## 二、账本怎么来的

| 项目 | 内容 |
|---|---|
| 真值基准 | KM Basic `BasicKeyboardLayout`（真机逐键验证过） |
| 被测对象 | `keylayout` 的 10 张 `LayoutTable` |
| 比较范围 | base / shift / altGr 三层（Basic 无第 4 层、无死键表达能力） |
| 比较单位 | 逐个 HID usage code（物理位置），不是数组下标 |
| 总数 | 109 条 |
| 锁定机制 | `EXPECTED_TOTAL` + 每类计数常量，**只许减不许增**；把真差异改标成豁免类也会让测试失败 |

分类定义：

- `PRO_MISSING` — Basic 有、Pro 没有这个字符（最危险：键帽会显示空/错）
- `BASIC_MISSING` — Pro 有、Basic 没有
- `MISMATCH` — 两边都有但字符不同
- `DEAD_KEY_SEMANTIC` — 字符相同，但 Pro 声明为死键（Basic 只能当普通字符）→ 豁免
- `SPACE_KEY` — Basic 用字符 `' '`，Pro 用专用空格键、不建字符单元 → 豁免

---

## 三、总量与分布

| 布局 | PRO_MISSING | BASIC_MISSING | MISMATCH | 死键豁免 | 空格豁免 | 小计 |
|---|---:|---:|---:|---:|---:|---:|
| US | 0 | 0 | 0 | 0 | 1 | **1** |
| UK | 2 | 3 | 0 | 0 | 1 | **6** |
| IT | 4 | 3 | 5 | 0 | 1 | **13** |
| ES_LATAM | 8 | 2 | 5 | 2 | 1 | **18** |
| ES_SPAIN | 4 | 0 | 0 | 4 | 1 | **9** |
| DE | 0 | 0 | 0 | 3 | 1 | **4** |
| FR | 2 | 2 | 0 | 4 | 1 | **9** |
| **BE** | 5 | 0 | **21** | 2 | 1 | **29** |
| JP | 3 | 2 | 6 | 0 | 1 | **12** |
| DK | 2 | 0 | 0 | 5 | 1 | **8** |
| **合计** | **30** | **12** | **37** | **20** | **10** | **109** |

分布特征很集中：**BE 一个布局 29 条，占了 27%**；US 完全干净（只有空格假差异），
说明 Pro 表是拿 US 当模板推导的。

---

## 四、归因：4 类错误模式（互斥，合计 79 条）

| 模式 | 条数 | 分布 | 性质 |
|---|---:|---|---|
| **A. 同位置 base/shift 互换** | 32 | BE 20、IT 4、JP 4、ES_LATAM 4 | 层写反 |
| **B. 相邻位置左移一格（0x31↔0x32）** | 16 | UK 4、IT 4、FR 4、JP 4 | 物理位置理解分歧 |
| **C. Pro 缺字符（含缺 AltGr）** | 26 | BE 7、ES_SPAIN 4、ES_LATAM 3、DK 2、IT 2、FR 2、JP 1 + 4 条反向 | 数据漏填 |
| **D. 其余单点不符** | 5 | IT 1、ES_LATAM 1、BE 1、JP 2 | 零散错误 |

### A. 同位置 base/shift 互换（32 条，最严重）

最典型的是**比利时数字行整行颠倒**：

```
BE  0x1E  base  Basic '&'  /  Pro '1'
BE  0x1E  shift Basic '1'  /  Pro '&'
... 0x1F 到 0x27 全部同理，共 10 个位置 × 2 层 = 20 条
```

真实比利时 AZERTY 的数字行是「**符号在上（无 Shift）、数字在下（Shift）**」：
`& é " ' ( § è ! ç à` 直接出，`1 2 3 4 5 6 7 8 9 0` 要按 Shift。
Pro 写成了普通 US 的「数字在上、符号在下」。Basic 是对的。

同类：

- **IT** `0x33` base/shift（`ò ç` vs `à °`）、`0x34` base/shift（`à °` vs `ù §`）→ Pro 与 Basic 错位一格且层错
- **JP** `0x33`（`+ ;` vs `; +`）、`0x34`（`* :` vs `: *`）→ 纯层互换
- **ES_LATAM** `0x2E`（`¡ ¿` vs `¿ ¡`）、`0x34`（`[ {` vs `{ [`）→ 纯层互换

### B. 相邻位置左移一格（16 条）

四个布局都在 `0x31` / `0x32` 上出现「Basic 有的 Pro 没有、Pro 有的 Basic 没有」的成对条目：

| 布局 | 字符 | Basic 位置 | Pro 位置 |
|---|---|---|---|
| UK | `#` `~` | 0x32 | 0x31 |
| IT | `ò` `ç` `@` | 0x32 | 0x31 |
| FR | `*` `µ` | 0x32 | 0x31 |
| JP | `]` `}` | 0x32 | 0x31 |

`0x31` = US 的 `\ |` 位置，`0x32` = 「Non-US `#` / `~`」位置，ISO 键盘上这两个键的归属
各家 keymap 有分歧。**这一类不默认 Basic 对**，修复前必须用 XKB / 微软官方 keymap 仲裁
（Basic 自身历史上也修过 DE `#` 落错层）。

### C. Pro 缺字符（26 条）

主要是 AltGr 层的货币与符号：

- `€`（U+20AC）：IT `0x22`、DK `0x08`、ES_SPAIN `0x22` 都缺
- `µ`（U+00B5）：DK `0x10` 缺
- ES_LATAM：`0x31` 整段缺（`] } ¨`）、`0x35` 整段缺（`| ° ¬`）、`0x2D` 缺 `\`、`0x30` 缺 `~`
- ES_SPAIN：`0x23` 缺 `¬`、`0x31` 缺 `}`、`0x34` 缺 `{`
- BE：`0x23` 缺 `^`、`0x31` 缺 `µ £ `` ` ``、`0x34` 缺 `´`
- FR：`0x32` 缺 `* µ`
- JP：`0x27` shift 缺 `~`

这一类是纯粹的"没填"，风险低于 A：缺字符通常表现为键帽少一个候选，不会发错字符。

### D. 其余单点不符（5 条）

| 布局 | HID / 层 | Basic | Pro | 说明 |
|---|---|---|---|---|
| IT | 0x33 altGr | `@` | `#` | 与 A 类的错位同源 |
| ES_LATAM | 0x34 altGr | `^` | `}` | 该位置真实键位待确认 |
| BE | 0x30 shift | `*` | `£` | `£` 的位置待确认 |
| JP | 0x2E shift | `¯` | `~` | |
| JP | 0x2F shift | `.` | `` ` `` | |

---

## 五、两类假差异（30 条，不需修）

- **死键语义 20 条**：`BE 0x2F`、`DE 0x2E/0x35`、`FR 0x1F/0x24/0x2F`、`DK 0x2E/0x30`、
  `ES_SPAIN 0x2F/0x34`、`ES_LATAM 0x2F`。两边字符相同，但 **Pro 知道它们是死键、Basic 不知道**。
  这不是缺陷，是 Pro 相对 Basic 的**优势**，永远豁免。
- **空格 10 条**：Pro 的 10 张表都没有 `0x2C` 的字符单元，空格由专用键处理。假差异，豁免。

---

## 六、修复顺序建议（Step 1b）

| 批次 | 内容 | 条数 | 判据 |
|---|---|---:|---|
| 1 | BE 数字行层互换 | 20 | 真实键盘事实清楚，可直接改 |
| 2 | ES_LATAM `0x31` / `0x35` 整段缺失 | 6 | Basic 有完整数据，直接抄 |
| 3 | IT / JP 层互换 | 8 | 可直接改 |
| 4 | AltGr 货币符号（€ £ µ） | 约 8 | 可直接抄 |
| 5 | `0x31↔0x32` 四布局仲裁 | 16 | **必须先查 XKB，不能默认 Basic 对** |
| 6 | 剩余单点（D 类） | 5 | 逐条查证 |

每完成一批：把 `BasicProParityTest` 里对应的 `EXPECTED_*` 常量改小 → 跑测试 → 绿即证明
"只减不增"。**不允许跳过常量更新**，否则账本会失真。

---

## 七、怎么自己验证

```powershell
.\gradlew :app:testDebugUnitTest --tests "com.openterface.keymod.keylayout.BasicProParityTest"
```

- 测试报告：`app/build/reports/tests/testDebugUnitTest/index.html`
- 生成的账本：`app/build/reports/keyboard-parity.md`（与 `docs/KEYBOARD_PARITY.md` 同源）
- 失败即意味着：新增了差异，或有人把真差异改标成了豁免类

`git status --short -- app/src/main/java/com/openterface/keymod/keyboard app/src/main/java/com/openterface/keymod/basic`
必须无输出——Basic 侧一行都不能动。

---

## 八、这次对照暴露的方法论问题

1. **AI 生成的 golden test 不能作为数据正确性的证据**。116 个测试全绿的同时，
   79 条字符差异静静躺着——因为 golden 值抄自实现。
2. **"一个 frame 服务 10 语言"的前提在字符层不成立**。frame 只管几何，字符正确性完全取决于表，
   而表本身没有经过真人核对。
3. **差异高度集中在"非 US 布局的符号行/数字行"**，恰好是 US 用户永远测不到的区域。
   这也解释了为什么问题能存活到 stash 里。

---

## 九、Step 1b 收尾状态（最新）

账本从 109 条降到 **43 条**，其中 `PRO_MISSING` / `BASIC_MISSING` / `MISMATCH` 全部归零，
剩余条目没有一条是"Pro 还需要补的字符"：

| 分类 | 条数 | 含义 |
|---|---:|---|
| `DEAD_KEY_SEMANTIC` | 21 | 字符相同，Pro 额外声明为死键（Pro 的优势） |
| `SPACE_KEY` | 10 | Pro 的空格由专用键处理，不建字符单元 |
| `ALTGR_ALIAS` | 5 | 同一字符在宿主上有多个扫描码，Pro 只保留一个发送位置 |
| `BASIC_BUG` | 7 | Basic 该位置与参考布局不符，Pro 已正确 |
| **合计** | **43** | |

### 最后一批：ES_LATAM（依据 XKB `latam(basic)`）

| 位置 | 修改 |
|---|---|
| 0x2D altGr | 补 `\` |
| 0x30 altGr | 补 `~` |
| 0x31 base/shift | 补 `}` `]` |
| 0x34 altGr | 由 `}` 改为 `^`，并声明为死键（`âm` 类组合因此可达） |
| 0x35 base/shift/altGr | 补 `|` `°` `¬` |
| 0x1E altGr | 不补 `|`：XKB 有此别名，但 0x35 base 已承载 `|`，Pro 一字符一个发送位置 |

### 新增机制：`BASIC_BUG`

`BasicProParityTest` 增加白名单类 `BASIC_BUG`，条目带双向校验：

- 必须仍然描述"Basic 与 Pro 两个确切字符不同"，否则退回普通差异；
- 每条必须在一次运行中被命中，Basic 修好后会因"未命中"而让测试变红，强制删条目。

当前 7 条全部在 ES_LATAM：0x2E base/shift、0x34 base/shift、0x31 base/shift（base/Shift 写反），
0x08 altGr（Basic 缺 `€`）。清单同步输出在 `docs/KEYBOARD_PARITY.md` 的「Basic 待修」小节。

### 下一步

Step 1b 至此结束。Pro 数据层已可作为"宿主能发什么"的唯一依据，接下来进 Step 2（修饰键归一）：
`KeyStroke` 改用 `Modifier`，删掉 `CustomKeyboardView.MOD_ALTGR` 与 `parseHex("AltR")` 两条旁路。
