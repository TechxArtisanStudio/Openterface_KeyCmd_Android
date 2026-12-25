# 回归测试补充总结

## 新增测试文件

### 1. MacroTimelineSchedulerBackPressureTest.java
**位置**: `app/src/test/java/com/openterface/keymod/MacroTimelineSchedulerBackPressureTest.java`

**测试覆盖**:
- BLE 背压机制（MIN_DOWN_EVENT_GAP_MS = 150ms）
- down 事件之间的最小间隔强制
- 背压延迟计算
- BLE 队列溢出防护
- 级联调整
- 修饰键支持

**测试用例** (9 个):
1. `enforceMinGap_fastSequence_spacedTo150ms` - 快速宏序列的间隔强制
2. `enforceMinGap_upEventsNotAdjusted` - up 事件不被调整
3. `enforceMinGap_bleQueueOverflow_prevented` - BLE 队列溢出防护（25 个按键）
4. `enforceMinGap_alreadySpacedCorrectly_noAdjustment` - 已正确间隔的事件不调整
5. `enforceMinGap_cascadingAdjustments` - 级联调整逻辑
6. `enforceMinGap_mixedEventsAtSameTimestamp` - 同一时间戳的混合事件
7. `enforceMinGap_explicitDownUp_respected` - 显式 down/up 事件处理
8. `minDownEventGap_constant_is150ms` - 验证最小间隔常量
9. `enforceMinGap_withModifiers_applied` - 修饰键支持

### 2. MacrosManagerCrashRecoveryTest.java
**位置**: `app/src/test/java/com/openterface/keymod/MacrosManagerCrashRecoveryTest.java`

**测试覆盖**:
- 崩溃恢复机制（recoverFromCrash）
- 陈旧的 isRecording/isPlaying 标志重置
- 损坏 JSON 的优雅处理
- 宏数据验证
- 保存/加载循环
- 清除所有宏

**测试用例** (14 个):
1. `recoverFromCrash_staleRecordingFlag_reset` - 录制中崩溃恢复
2. `recoverFromCrash_stalePlayingFlag_reset` - 播放中崩溃恢复
3. `recoverFromCrash_bothFlagsStale_reset` - 两个标志都陈旧
4. `recoverFromCrash_normalState_unchanged` - 正常状态不变
5. `loadMacros_corruptedJson_returnsEmptyList` - 损坏 JSON 处理
6. `loadMacros_nullJson_returnsEmptyList` - null JSON 处理
7. `loadMacros_gsonReturnsNull_returnsEmptyList` - Gson 返回 null
8. `loadMacros_invalidMacros_skipped` - 无效宏跳过
9. `migrateMacro_schemaVersion1_migratedTo2` - schema v1 → v2 迁移
10. `migrateMacro_schemaVersion2_notMigrated` - v2 不迁移
11. `migrateMacro_overlapFields_defaultToZero` - 重叠字段默认值
12. `saveMacros_andLoad_success` - 保存/加载循环
13. `clearAllMacros_emptiesList` - 清除所有宏
14. `recoverFromCrash_multipleTimes_noIssue` - 多次崩溃恢复

## 测试结果

```
MacroTimelineSchedulerBackPressureTest: 9 tests PASSED
MacrosManagerCrashRecoveryTest: 14 tests PASSED
Total: 23 tests PASSED
```

## 覆盖的关键修复

### 1. BLE 背压机制（commit b95add6e）
- **问题**: BLE 写入队列最大 24 个报告，连接间隔 15-30ms，快速宏播放会填满队列导致报告丢失
- **解决方案**: MIN_DOWN_EVENT_GAP_MS = 150ms，确保 down 事件之间至少有 150ms 间隔
- **测试验证**: ✅ 9 个测试覆盖各种场景

### 2. 崩溃恢复（commit b741052c）
- **问题**: 应用在录制/播放过程中被杀死后，SharedPreferences 中的标志陈旧
- **解决方案**: recoverFromCrash() 在启动时重置陈旧的 isRecording/isPlaying 标志
- **测试验证**: ✅ 14 个测试覆盖恢复、迁移、错误处理

### 3. 最小安全间隔（commit 46fc67aa）
- **问题**: 用户可能设置过小的间隔导致 BLE 不可靠
- **解决方案**: MIN_SAFE_INTERVAL_MS = 150ms 作为配置下限
- **测试验证**: ✅ 通过背压测试间接覆盖

## 仍然缺失的测试

### 高优先级
1. **真机集成测试** - 在实际 BLE 连接上运行快速宏
2. **运行时背压测试** - 测试 MacroTimelineScheduler.execute() 的实际背压行为（需要 mock Handler 和 ConnectionManager）

### 中优先级
3. **宏迁移完整测试** - schema v0 → v2 的完整迁移（需要更复杂的 JSON 模拟）
4. **并发测试** - 多个宏同时播放的场景

### 低优先级
5. **边界条件测试** - 空宏、单个按键、超长按键等
6. **性能测试** - 大量宏的加载/保存性能

## 建议

1. **立即**: 在真机上运行基本的宏播放测试，验证背压机制在实际 BLE 连接上的效果
2. **短期**: 添加运行时背压测试（需要 mock Handler.postDelayed）
3. **长期**: 添加真机自动化测试（使用 AndroidX Test 的 UiAutomator）

## 运行测试

```bash
# 运行所有新增测试
./gradlew app:testDebugUnitTest --tests "com.openterface.keymod.MacroTimelineSchedulerBackPressureTest" --tests "com.openterface.keymod.MacrosManagerCrashRecoveryTest"

# 只运行背压测试
./gradlew app:testDebugUnitTest --tests "com.openterface.keymod.MacroTimelineSchedulerBackPressureTest"

# 只运行崩溃恢复测试
./gradlew app:testDebugUnitTest --tests "com.openterface.keymod.MacrosManagerCrashRecoveryTest"
```
