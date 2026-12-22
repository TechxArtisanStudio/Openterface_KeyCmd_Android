# Basic vs Pro 字符对照账本

由 `BasicProParityTest` 自动生成，请勿手改。

分类：`PRO_MISSING` Pro 少字符（最危险）｜`BASIC_MISSING` Basic 少字符｜`MISMATCH` 两侧字符不同｜`DEAD_KEY_SEMANTIC` 字符相同但 Pro 声明为死键｜`SPACE_KEY` Pro 用专用键处理空格，不需要字符单元｜`ALTGR_ALIAS` 同一字符在宿主上有多个扫描码，Pro 只保留一个发送位置｜`BASIC_BUG` Basic 在该位置与参考布局不符，Pro 已正确（Basic 冻结期不修）。

## US

1 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x2C | base | ' ' | — | SPACE_KEY |

## UK

1 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x2C | base | ' ' | — | SPACE_KEY |

## IT

2 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x22 | altGr | U+20AC | — | ALTGR_ALIAS |
| 0x2C | base | ' ' | — | SPACE_KEY |

## ES_LATAM

12 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x08 | altGr | — | U+20AC | BASIC_BUG |
| 0x2C | base | ' ' | — | SPACE_KEY |
| 0x2E | base | U+00A1 | U+00BF | BASIC_BUG |
| 0x2E | shift | U+00BF | U+00A1 | BASIC_BUG |
| 0x2F | base | U+00B4 | U+00B4 | DEAD_KEY_SEMANTIC |
| 0x2F | shift | U+00A8 | U+00A8 | DEAD_KEY_SEMANTIC |
| 0x31 | base | ']' | '}' | BASIC_BUG |
| 0x31 | shift | '}' | ']' | BASIC_BUG |
| 0x31 | altGr | U+00A8 | — | ALTGR_ALIAS |
| 0x34 | base | '[' | '{' | BASIC_BUG |
| 0x34 | shift | '{' | '[' | BASIC_BUG |
| 0x34 | altGr | '^' | '^' | DEAD_KEY_SEMANTIC |

## ES_SPAIN

6 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x22 | altGr | U+20AC | — | ALTGR_ALIAS |
| 0x2C | base | ' ' | — | SPACE_KEY |
| 0x2F | base | '`' | '`' | DEAD_KEY_SEMANTIC |
| 0x2F | shift | '^' | '^' | DEAD_KEY_SEMANTIC |
| 0x34 | base | U+00B4 | U+00B4 | DEAD_KEY_SEMANTIC |
| 0x34 | shift | U+00A8 | U+00A8 | DEAD_KEY_SEMANTIC |

## DE

4 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x2C | base | ' ' | — | SPACE_KEY |
| 0x2E | base | U+00B4 | U+00B4 | DEAD_KEY_SEMANTIC |
| 0x2E | shift | '`' | '`' | DEAD_KEY_SEMANTIC |
| 0x35 | base | '^' | '^' | DEAD_KEY_SEMANTIC |

## FR

5 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x1F | altGr | '~' | '~' | DEAD_KEY_SEMANTIC |
| 0x24 | altGr | '`' | '`' | DEAD_KEY_SEMANTIC |
| 0x2C | base | ' ' | — | SPACE_KEY |
| 0x2F | base | '^' | '^' | DEAD_KEY_SEMANTIC |
| 0x2F | shift | U+00A8 | U+00A8 | DEAD_KEY_SEMANTIC |

## BE

4 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x23 | altGr | '^' | — | ALTGR_ALIAS |
| 0x2C | base | ' ' | — | SPACE_KEY |
| 0x2F | base | '^' | '^' | DEAD_KEY_SEMANTIC |
| 0x2F | shift | U+00A8 | U+00A8 | DEAD_KEY_SEMANTIC |

## JP

1 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x2C | base | ' ' | — | SPACE_KEY |

## DK

7 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x08 | altGr | U+20AC | — | ALTGR_ALIAS |
| 0x2C | base | ' ' | — | SPACE_KEY |
| 0x2E | base | U+00B4 | U+00B4 | DEAD_KEY_SEMANTIC |
| 0x2E | shift | '`' | '`' | DEAD_KEY_SEMANTIC |
| 0x30 | base | U+00A8 | U+00A8 | DEAD_KEY_SEMANTIC |
| 0x30 | shift | '^' | '^' | DEAD_KEY_SEMANTIC |
| 0x30 | altGr | '~' | '~' | DEAD_KEY_SEMANTIC |

## PT

8 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x22 | altGr | U+20AC | — | ALTGR_ALIAS |
| 0x2C | base | ' ' | — | SPACE_KEY |
| 0x2F | altGr | U+00A8 | U+00A8 | DEAD_KEY_SEMANTIC |
| 0x30 | base | U+00B4 | U+00B4 | DEAD_KEY_SEMANTIC |
| 0x30 | shift | '`' | '`' | DEAD_KEY_SEMANTIC |
| 0x30 | altGr | '^' | — | ALTGR_ALIAS |
| 0x31 | base | '~' | '~' | DEAD_KEY_SEMANTIC |
| 0x31 | shift | '^' | '^' | DEAD_KEY_SEMANTIC |

## AU

1 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x2C | base | ' ' | — | SPACE_KEY |

## CH

8 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x21 | altGr | U+00B0 | — | ALTGR_ALIAS |
| 0x22 | altGr | U+00A7 | — | ALTGR_ALIAS |
| 0x2C | base | ' ' | — | SPACE_KEY |
| 0x2D | altGr | U+00B4 | U+00B4 | DEAD_KEY_SEMANTIC |
| 0x2E | base | '^' | '^' | DEAD_KEY_SEMANTIC |
| 0x2E | shift | '`' | '`' | DEAD_KEY_SEMANTIC |
| 0x2E | altGr | '~' | '~' | DEAD_KEY_SEMANTIC |
| 0x30 | base | U+00A8 | U+00A8 | DEAD_KEY_SEMANTIC |

## NORDIC

6 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x2C | base | ' ' | — | SPACE_KEY |
| 0x2E | base | U+00B4 | U+00B4 | DEAD_KEY_SEMANTIC |
| 0x2E | shift | '`' | '`' | DEAD_KEY_SEMANTIC |
| 0x30 | base | U+00A8 | U+00A8 | DEAD_KEY_SEMANTIC |
| 0x30 | shift | '^' | '^' | DEAD_KEY_SEMANTIC |
| 0x30 | altGr | '~' | '~' | DEAD_KEY_SEMANTIC |

## CA

1 条差异

| HID | 层 | Basic | Pro | 分类 |
|---|---|---|---|---|
| 0x2C | base | ' ' | — | SPACE_KEY |

## Basic 待修（Basic 冻结期，Pro 不照抄）

下面这些位置 KM Basic 与参考布局（XKB `latam(basic)` / Windows es-419）不符，账本里标记为 `BASIC_BUG`。Pro 保留正确值，等 Basic 解冻后再单独修。

| 布局 | HID | 层 | Basic | Pro（正确） |
|---|---|---|---|---|
| ES_LATAM | 0x2E | base | U+00A1 | U+00BF |
| ES_LATAM | 0x2E | shift | U+00BF | U+00A1 |
| ES_LATAM | 0x34 | base | '[' | '{' |
| ES_LATAM | 0x34 | shift | '{' | '[' |
| ES_LATAM | 0x31 | base | ']' | '}' |
| ES_LATAM | 0x31 | shift | '}' | ']' |
| ES_LATAM | 0x08 | altGr | — | U+20AC |
