# KM Pro 架构图

## 模块关系图

```mermaid
graph TB
    subgraph "LaunchPanelActivity"
        LP[启动面板]
    end

    subgraph "MainActivity"
        MA[MainActivity]
        CM[ConnectionManager]
        BS[BluetoothService]
    end

    subgraph "KM Basic 模式"
        KMF[KeyboardMouseFragment]
        BK[BasicKeyboardFragment]
        BN[BasicNumPadFragment]
        BT[BasicTouchpadFragment]
        BC[BasicComposeFragment]
        GP[GamepadFragment]
    end

    subgraph "KM Pro 模式"
        CF[CompositeFragment]
        KS[KmProSettingsFragment]
        SH[ShortcutHubFragment]
    end

    subgraph "KM Pro 子模式"
        KB[键盘模式<br/>KEYBOARD]
        NP[数字键盘模式<br/>NUMPAD]
        CP[组合输入模式<br/>COMPOSE]
    end

    subgraph "KM Pro 显示模式"
        BOTH[BOTH<br/>键盘+触摸板]
        KBD[KEYBOARD<br/>仅键盘]
        TP[TOUCHPAD<br/>仅触摸板]
        SPLIT[SPLIT<br/>分屏模式]
    end

    subgraph "偏好设置"
        SP1[KmProSubmodePrefs<br/>子模式设置]
        SP2[KmProTouchpadPrefs<br/>触摸板设置]
        SP3[KmProKeyboardLayoutPrefs<br/>键盘布局设置]
        SP4[KmProKeyTapPreviewPrefs<br/>按键预览设置]
    end

    subgraph "AI Agent"
        AF[AgentFragment]
        LLM[LlmHttpClient]
        PA[ProviderAdapter]
    end

    LP -->|选择模式| MA
    MA -->|基础模式| KMF
    MA -->|Pro模式| CF
    MA -->|设置| KS
    MA -->|快捷键| SH
    MA -->|AI Agent| AF

    KMF --> BK
    KMF --> BN
    KMF --> BT
    KMF --> BC
    KMF --> GP

    CF -->|子模式切换| KB
    CF -->|子模式切换| NP
    CF -->|子模式切换| CP

    CF -->|显示模式| BOTH
    CF -->|显示模式| KBD
    CF -->|显示模式| TP
    CF -->|显示模式| SPLIT

    KS --> SP1
    KS --> SP2
    KS --> SP3
    KS --> SP4

    CF -.->|读取/保存| SP1
    CF -.->|读取/保存| SP2

    AF --> LLM
    LLM --> PA

    MA --> CM
    CM --> BS

    style CF fill:#4CAF50,color:#fff
    style KS fill:#4CAF50,color:#fff
    style SH fill:#4CAF50,color:#fff
    style KMF fill:#2196F3,color:#fff
    style AF fill:#9C27B0,color:#fff
```

## KM Pro 核心流程

```mermaid
flowchart TD
    A[用户打开应用] --> B{选择模式}
    B -->|KM Basic| C[KeyboardMouseFragment]
    B -->|KM Pro| D[CompositeFragment]

    D --> E[初始化界面]
    E --> F[加载偏好设置]
    F --> G{当前子模式?}

    G -->|KEYBOARD| H[显示完整键盘]
    G -->|NUMPAD| I[显示数字键盘条]
    G -->|COMPOSE| J[显示组合输入区]

    H --> K{显示模式?}
    I --> K
    J --> K

    K -->|BOTH| L[键盘 + 触摸板]
    K -->|KEYBOARD| M[仅键盘]
    K -->|TOUCHPAD| N[仅触摸板]
    K -->|SPLIT| O[分屏布局]

    L --> P[用户操作]
    M --> P
    N --> P
    O --> P

    P -->|按键| Q[CustomKeyboardView<br/>处理按键事件]
    P -->|触摸| R[TouchPadView<br/>处理触摸事件]
    P -->|组合输入| S[BasicComposeFragment<br/>处理文本输入]

    Q --> T[发送到主机<br/>USB/BLE HID]
    R --> T
    S --> T

    T --> U[更新UI状态]
    U --> P

    style D fill:#4CAF50,color:#fff
    style T fill:#FF9800,color:#fff
```

## KM Pro 设置流程

```mermaid
flowchart LR
    A[打开设置] --> B[KmProSettingsFragment]

    B --> C[快捷键显示模式]
    B --> D[按键备选提示]
    B --> E[按键点击预览]
    B --> F[触摸板模式]
    B --> G[修饰键行为]
    B --> H[键盘布局]
    B --> I[活动配置文件]

    C -->|全尺寸/紧凑| C1[KmProSubmodePrefs]
    D -->|开/关| D1[KeyboardAlternatesHintsPrefs]
    E -->|开/关| E1[KmProKeyTapPreviewPrefs]
    F -->|鼠标/触控| F1[KmProTouchpadPrefs]
    G -->|锁定/保持| G1[ModifierPrefs]
    H -->|US/UK/DE/FR...| H1[KmProKeyboardLayoutPrefs]
    I -->|切换| I1[ShortcutProfileManager]

    style B fill:#4CAF50,color:#fff
```

## 组件说明

| 组件 | 职责 |
|------|------|
| **CompositeFragment** | KM Pro 主界面，整合键盘、触摸板、组合输入 |
| **KmProSettingsFragment** | KM Pro 设置界面 |
| **ShortcutHubFragment** | 快捷键管理中心 |
| **CustomKeyboardView** | 自定义键盘视图，处理按键渲染和事件 |
| **TouchPadView** | 触摸板视图，处理手势和鼠标移动 |
| **BasicComposeFragment** | 组合输入/文本编辑区域 |
| **KmProSubmodePrefs** | 存储子模式状态 (KEYBOARD/NUMPAD/COMPOSE) |
| **KmProTouchpadPrefs** | 存储触摸板偏好设置 |
