# KM Pro 调用细节文档

## 1. 启动入口

### 从 LaunchPanelActivity 进入 KM Pro

```java
// LaunchPanelActivity 用户选择 KM Pro 模式
Intent intent = new Intent(context, MainActivity.class);
intent.putExtra("launch_mode", LaunchPanelActivity.MODE_KEYBOARD_MOUSE_PRO);
startActivity(intent);
```

### MainActivity 处理启动

```java
// MainActivity.java:484-528
protected void onCreate(Bundle savedInstanceState) {
    // ...
    String earlyLaunchMode = launchIntent.getStringExtra("launch_mode");

    // 根据 launch_mode 决定显示哪个 Fragment
    if (MODE_KEYBOARD_MOUSE_PRO.equals(launchMode)) {
        showCompositeFragment();  // 进入 KM Pro
    } else {
        showKeyboardMouseFragment();  // 进入 KM Basic
    }
}

// MainActivity.java:2194-2197
private void showCompositeFragment() {
    showPooledFragment(LaunchPanelActivity.MODE_KEYBOARD_MOUSE_PRO,
            () -> CompositeFragment.newInstance(port));
}
```

---

## 2. CompositeFragment 生命周期

### onCreate → onCreateView 初始化流程

```
CompositeFragment.newInstance(port)
    ↓
onCreateView()
    ├── bindService(BluetoothService)        // 绑定蓝牙服务
    ├── initTouchPadWashStyle()              // 初始化触摸板视觉样式
    ├── inflate(fragment_composite)          // 加载布局
    ├── loadPersistedSubmode()               // 读取保存的子模式
    ├── loadPersistedLandscapeLayout()       // 读取横屏布局设置
    ├── setupNormalViews(normalView)         // 初始化键盘和触摸板
    ├── applyOrientationLayout()             // 应用方向布局
    ├── applyDisplayMode()                   // 应用显示模式
    ├── syncMainActivityKmProTabs()          // 同步 MainActivity 头部 Tab
    └── applyKmProSubmodeRequestedOrientation()  // 锁定/解锁屏幕方向
```

### 关键代码

```java
// CompositeFragment.java:1381-1404
public View onCreateView(...) {
    // 绑定蓝牙服务
    Intent intent = new Intent(requireContext(), BluetoothService.class);
    proBluetoothServiceBindRequested =
            requireContext().bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE);

    initTouchPadWashStyle();

    // 创建容器
    contentContainer = new FrameLayout(requireContext());

    // 加载普通布局
    View normalView = inflater.inflate(R.layout.fragment_composite, contentContainer, false);
    contentContainer.addView(normalView);

    // 恢复状态
    currentSubmode = loadPersistedSubmode();
    displayMode = loadPersistedLandscapeLayout();

    // 初始化视图
    setupNormalViews(normalView);
    applyOrientationLayout();
    applyDisplayMode();
    syncMainActivityKmProTabs();
    applyKmProSubmodeRequestedOrientation();

    return contentContainer;
}
```

---

## 3. 子模式 (ProSubmode) 切换

### 三种子模式

| 模式 | 枚举值 | 说明 |
|------|--------|------|
| KEYBOARD | `ProSubmode.KEYBOARD` | 完整键盘 + 触摸板 |
| NUMPAD | `ProSubmode.NUMPAD` | 数字键盘条 + 触摸板 |
| COMPOSE | `ProSubmode.COMPOSE` | 组合输入区 |

### 切换流程

```
用户点击 Tab / MainActivity 头部切换
    ↓
MainActivity.applyKmProSubmodeFromHost(submodeKey)
    ↓
CompositeFragment.applyKmProSubmodeFromHost(submodeKey)  // CompositeFragment.java:1826
    ├── proSubmodeFromPrefKey(submodeKey)    // 转换为枚举
    ├── 如果相同 → syncMainActivityKmProTabs() 并返回
    ├── currentSubmode = next
    ├── KmProSubmodePrefs.setSubmode(...)    // 持久化
    ├── applyDisplayMode()                   // 应用新布局
    ├── syncMainActivityKmProTabs()          // 同步 UI
    └── applyKmProSubmodeRequestedOrientation()  // 调整屏幕方向
```

### 关键代码

```java
// CompositeFragment.java:1826-1840
public void applyKmProSubmodeFromHost(@NonNull String submodeKey) {
    if (!isAdded()) return;

    ProSubmode next = proSubmodeFromPrefKey(submodeKey);
    if (next == currentSubmode) {
        syncMainActivityKmProTabs();
        return;
    }

    currentSubmode = next;
    KmProSubmodePrefs.setSubmode(requireContext(), prefKeyFromProSubmode(currentSubmode));
    applyDisplayMode();
    syncMainActivityKmProTabs();
    applyKmProSubmodeRequestedOrientation();
}

// CompositeFragment.java:1789-1799
private void applyKmProSubmodeRequestedOrientation() {
    Activity activity = getActivity();
    if (activity == null) return;

    // NUMPAD 和 COMPOSE 强制竖屏
    if (currentSubmode == ProSubmode.NUMPAD || currentSubmode == ProSubmode.COMPOSE) {
        activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
    } else {
        // KEYBOARD 允许自动旋转
        activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
    }
}
```

---

## 4. 显示模式 (DisplayMode) 切换

### 四种显示模式

| 模式 | 枚举值 | 说明 | 适用场景 |
|------|--------|------|----------|
| BOTH | `DisplayMode.BOTH` | 键盘 + 触摸板 | 竖屏默认 |
| KEYBOARD | `DisplayMode.KEYBOARD` | 仅键盘 | 横屏默认 |
| TOUCHPAD | `DisplayMode.TOUCHPAD` | 仅触摸板 | - |
| SPLIT | `DisplayMode.SPLIT` | 分屏键盘 | 横屏可选 |

### applyDisplayMode() 核心逻辑

```java
// CompositeFragment.java:2023-2137
private void applyDisplayMode() {
    // 1. 非 KEYBOARD 模式隐藏 IME
    if (currentSubmode != ProSubmode.KEYBOARD) {
        hideKmProImeSurface();
    }

    boolean isLandscape = isLandscapeOrientation();

    // 2. NUMPAD 子模式处理
    if (currentSubmode == ProSubmode.NUMPAD) {
        hideKmProComposeSubUi();
        displayMode = DisplayMode.KEYBOARD;
        ensureNormalLayout();
        // 显示数字键盘样式
        keyboardView.setShortcutsStripOnly(false);
        keyboardView.setShowExtraPortraitKeys(true);
        keyboardView.reloadForCurrentOrientation();
        applyPortraitNumpadTouchpadChrome();
        return;
    }

    // 3. COMPOSE 子模式处理
    if (currentSubmode == ProSubmode.COMPOSE) {
        displayMode = DisplayMode.BOTH;
        ensureNormalLayout();
        touchpadSection.setVisibility(View.GONE);
        kmProKeyboardSlot.setVisibility(View.GONE);
        showKmProComposeSubUi();  // 嵌入 BasicComposeFragment
        return;
    }

    // 4. KEYBOARD 子模式 + 横屏
    if (isLandscape) {
        if (displayMode == DisplayMode.SPLIT) {
            hideKmProComposeSubUi();
            hideKmProImeSurface();
            ensureSplitLayout();  // 切换到分屏布局
            // 设置左右键盘
            keyboardViewLeft.setSplitPart(CustomKeyboardView.SPLIT_LEFT);
            keyboardViewRight.setSplitPart(CustomKeyboardView.SPLIT_RIGHT);
            return;
        }
        // 普通横屏键盘
        displayMode = DisplayMode.KEYBOARD;
    } else {
        // 竖屏
        displayMode = DisplayMode.BOTH;
    }

    // 5. 普通布局处理
    ensureNormalLayout();
    hideKmProComposeSubUi();

    // 控制触摸板和键盘可见性
    touchpadSection.setVisibility(showTouchpad ? View.VISIBLE : View.GONE);
    keyboardView.setVisibility(displayMode != DisplayMode.TOUCHPAD ? View.VISIBLE : View.GONE);

    applyPortraitKeyboardSurface();
}
```

---

## 5. 键盘事件处理链

### 按键按下 → HID 发送

```
用户触摸按键
    ↓
CustomKeyboardView.onTouchEvent()
    ↓
handleKey(key)  // 处理按键逻辑
    ↓
sendHidKeyDataForKey(key)  // CompositeFragment.java:8119
    ├── resolveFnMapping(key)  // 解析 Fn 映射
    ├── 构建 modifierMask (Ctrl/Shift/Alt/Win)
    ├── 获取 effectiveKeyCode
    └── sendKeyData(modifierMask, keyCode)
            ↓
        KeyboardTransport.sendKey(modifierMask, keyCode)
            ↓
        KeyboardHidTransport.sendKeyReport(port, bluetoothService, modifiers, keyCode)
            ↓
        port.write(bytes)  // USB 发送
        或 bluetoothService.write(bytes)  // 蓝牙发送
```

### 关键代码

```java
// CustomKeyboardView.java:8119-8168
private void sendHidKeyDataForKey(Key key) {
    // 解析 Fn 映射
    FnMapping fnMapping = resolveFnMapping(key);
    int effectiveKeyCode = fnMapping != null ? fnMapping.keyCode : key.code;

    // 构建修饰键掩码
    int combinedValue = 0;
    combinedValue += isCtrlLeftLocked ? Modifier.LEFT_CTRL.mask : 0;
    combinedValue += isShiftLeftLocked ? Modifier.LEFT_SHIFT.mask : 0;
    combinedValue += isAltLeftLocked ? Modifier.LEFT_ALT.mask : 0;
    combinedValue += isWinLeftLocked ? Modifier.LEFT_GUI.mask : 0;
    // ... 右侧修饰键

    if (key.requiresShift) {
        combinedValue |= Modifier.LEFT_SHIFT.mask;
    }

    sendKeyData(combinedValue, effectiveKeyCode);
}

// KeyboardHidTransport.java:22-34
public static void sendKeyReport(
        UsbSerialPort port,
        BluetoothService bluetoothService,
        boolean bluetoothServiceBound,
        int modifiers,
        int keyCode) {
    // CH9329 协议数据包格式
    String sendKbData = String.format("57AB000208%02X00%02X0000000000",
            modifiers & 0xFF, keyCode & 0xFF);
    sendKbData += Ch9329PacketUtil.makeChecksum(sendKbData);
    byte[] bytes = Ch9329PacketUtil.hexStringToByteArray(sendKbData);

    if (port != null) {
        port.write(bytes, 20);  // USB 发送
    }
    if (bluetoothServiceBound && bluetoothService != null) {
        bluetoothService.writeHidKeyboard(bytes);  // 蓝牙发送
    }
}
```

---

## 6. 触摸板事件处理链

### 触摸手势 → 鼠标 HID

```
用户触摸触摸板
    ↓
TouchPadView.onTouchEvent()
    ↓
OnTouchPadListener 回调
    ├── onTouchMove(startX, startY, lastX, lastY)
    │       ↓
    │   sendHexRelData() / sendScrollData()
    │       ↓
    │   MouseRelHidTransport.sendRelMove()
    │
    ├── onTouchClick()
    │       ↓
    │   MouseRelHidTransport.sendLeftClick()
    │
    ├── onTouchDoubleClick()
    │       ↓
    │   MouseRelHidTransport.sendDoubleClick()
    │
    ├── onTouchRightClick()
    │       ↓
    │   MouseRelHidTransport.sendRightClick()
    │
    ├── onTouchLongPress()
    │       ↓
    │   setDragMode(true)  // 进入拖拽模式
    │
    └── onTouchRelease()
            ↓
        releaseAllMSData()  // 释放所有鼠标按键
```

### 关键代码

```java
// CompositeFragment.java:1666-1766
private void setupTouchPad(TouchPadView pad, TextView tips, View infoButton) {
    pad.setPadClickDragGesturesEnabled(
            !KmProTouchpadPrefs.isPadPlusMouseKeysNoTouchClickGestures(pad.getContext()));

    pad.setOnTouchPadListener(new TouchPadView.OnTouchPadListener() {
        @Override
        public void onTouchMove(float startX, float startY, float lastX, float lastY) {
            if (lastX == 0 && lastY == 0) {
                // 滚动
                notePointerPhase(TouchPadPointerPhase.SCROLL);
                sendScrollData((int) startX, (int) startY);
            } else {
                // 移动
                notePointerPhase(TouchPadPointerPhase.MOVE);
                sendHexRelData(startX, startY, lastX, lastY);
            }
        }

        @Override
        public void onTouchClick() {
            pulseTouchPadButtonVisual();
            pulseProMouseKeyHybrid(TouchpadMouseStripBinder.BTN_LEFT);
            TouchPadHaptics.onLeftClick(pad.getContext());
            MouseRelHidTransport.sendLeftClick(port, bluetoothService, isServiceBound);
        }

        @Override
        public void onTouchDoubleClick() {
            MouseRelHidTransport.sendDoubleClick(port, bluetoothService, isServiceBound);
        }

        @Override
        public void onTouchRightClick() {
            MouseRelHidTransport.sendRightClick(port, bluetoothService, isServiceBound);
        }

        @Override
        public void onTouchLongPress() {
            TouchPadHaptics.onDragToggle(pad.getContext());
            setDragMode(true);
        }
    });
}
```

---

## 7. 设置持久化

### KmProSubmodePrefs

```java
// 存储子模式
public static final String SUBMODE_KEYBOARD = "keyboard";
public static final String SUBMODE_NUMPAD = "numpad";
public static final String SUBMODE_COMPOSE = "compose";

// 读取
public static String getSubmode(Context context) {
    return PreferenceManager.getDefaultSharedPreferences(context)
            .getString(KEY_SUBMODE, SUBMODE_KEYBOARD);
}

// 保存
public static void setSubmode(Context context, String submode) {
    PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putString(KEY_SUBMODE, submode)
            .apply();
}
```

### KmProTouchpadPrefs

```java
// 触摸板设置项
- showsMouseKeyStrip()           // 是否显示鼠标按键条
- isPadPlusMouseKeysNoTouchClickGestures()  // 触摸手势开关
- scrollStripSensitivity()       // 滚动条灵敏度
```

### KmProKeyboardLayoutPrefs

```java
// 键盘布局设置
- getLayout()                    // 当前布局 (US/UK/DE/FR...)
- setLayout(String layoutId)     // 保存布局选择
```

---

## 8. 屏幕旋转处理

```java
// CompositeFragment.java:2311-2328
@Override
public void onConfigurationChanged(@NonNull Configuration newConfig) {
    super.onConfigurationChanged(newConfig);

    if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        applyKmProLandscapeBuiltInKeyboardGuard();
    }

    applyDisplayMode();  // 重新应用显示模式

    // 分屏模式需要重新设置左右键盘
    if (displayMode == DisplayMode.SPLIT) {
        if (keyboardViewLeft != null) {
            keyboardViewLeft.reloadForCurrentOrientation();
            keyboardViewLeft.setSplitPart(CustomKeyboardView.SPLIT_LEFT);
        }
        if (keyboardViewRight != null) {
            keyboardViewRight.reloadForCurrentOrientation();
            keyboardViewRight.setSplitPart(CustomKeyboardView.SPLIT_RIGHT);
        }
    }
}
```

---

## 9. HID 数据格式 (CH9329 协议)

### 键盘报告

```
字节序: 57 AB 00 02 08 [modifiers] 00 [keyCode] 00 00 00 00 00 [checksum]

示例: 按下 Shift+A
57 AB 00 02 08 02 00 04 00 00 00 00 00 [checksum]
                 ^^      ^^
                 |       └── keyCode = 0x04 (A)
                 └── modifiers = 0x02 (Left Shift)
```

### 鼠标报告

```
字节序: 57 AB 00 05 05 [buttons] [deltaX] [deltaY] [scroll] [checksum]

示例: 鼠标左键按下，向右移动 10
57 AB 00 05 05 01 0A 00 00 [checksum]
                 ^^  ^^  ^^
                 |   |   └── scroll = 0
                 |   └── deltaY = 0
                 └── buttons = 0x01 (Left), deltaX = 10
```

---

## 10. 关键类关系图

```
MainActivity
    ├── CompositeFragment (KM Pro 主界面)
    │   ├── CustomKeyboardView (键盘视图)
    │   │   └── KeyboardTransport (接口)
    │   │       ├── HidKeyboardTransport (HID)
    │   │       └── TerminalKeyboardTransport (终端)
    │   │
    │   ├── TouchPadView (触摸板视图)
    │   │   └── MouseRelHidTransport (鼠标 HID)
    │   │
    │   ├── BasicComposeFragment (组合输入 - 子 Fragment)
    │   │
    │   └── KmProSubmodePrefs (子模式设置)
    │
    ├── KmProSettingsFragment (设置界面)
    │
    └── ShortcutHubFragment (快捷键中心)
```
