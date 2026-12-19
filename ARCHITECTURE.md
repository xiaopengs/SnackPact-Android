# SnackPact（夜宵契约）通用可复用 Android 应用架构设计方案

> 本方案遵循 **Google 官方 Android App Architecture 指南**（UI / Domain / Data 三层），结合 **单向数据流（UDF / MVI）** 与 **多模块组件化**。经 10 轮审查整改后，文档描述与代码实现保持一致；后续迭代新增账号体系、双人体重同步、趋势生成与拍照 OCR（详见 `docs/requirements/需求与方案.md`）。

## 1. 设计目标与原则

1. **关注点分离**：UI 只负责状态渲染与事件分发；Domain 封装纯 Kotlin 业务规则与仓储契约；Data 提供 Fake / Supabase 两套实现。
2. **依赖倒置**：`feature:*` 仅依赖 `core:domain`（仓储接口与用例）、`core:model`、`core:common`、`core:ui`、`core:designsystem`，不感知 `core:data` 与 Supabase SDK；`app` 通过 Hilt 完成实现装配。
3. **可测试性**：所有 ViewModel、用例、校验规则均可脱离模拟器在 JVM 上单元测试（当前 41 个单元测试）。
4. **原型优先，平滑切换后端**：默认 Fake 内存后端；填写 `SUPABASE_URL` / `SUPABASE_ANON_KEY` 并设置 `USE_FAKE_BACKEND=false` 后切换真实云端，客户端零代码改动。
5. **平台与资源约束**：单例 `SupabaseClient`（共享 Ktor 引擎 / Auth 会话 / Realtime 连接）；Release 开启 R8 混淆与资源裁剪。

## 2. 模块分层与依赖拓扑

```text
                         ┌───────────────┐
                         │     :app      │  Hilt 装配 / Navigation / WorkManager / 单测
                         └───────┬───────┘
         ┌───────────┬───────────┼───────────┬───────────┐
         ▼           ▼           ▼           ▼           ▼
  :feature:auth :feature:dash :feature:hist :feature:wt :feature:set
         │           │           │           │           │
         └───────────┴─────┬─────┴─────┬─────┴───────────┘
                           ▼           ▼
                    :core:domain   :core:ui / :core:designsystem
                  (接口+用例+规则)   (MviViewModel / 组件 / 主题)
                           │
              ┌────────────┼────────────┐
              ▼            ▼            ▼
        :core:model   :core:common      │
                                       └──(由 :app 注入实现)
                                                     │
                              ┌──────────────────────┴─────────┐
                              ▼                                ▼
                         :core:data                        :core:network
                   (Fake / Supabase 仓储实现)         (SupabaseClient 工厂 / DTO)
```

> **约束**：`:feature:*` 之间严禁互相依赖；`:core:common`、`:core:model`、`:core:domain` 为纯 Kotlin JVM 模块，不含 Android Framework 依赖。`:core:data` 内部依赖 `:core:network`（`implementation`，不向外暴露）。

## 3. 通用可复用框架层（`core:ui` & `core:designsystem`）

### 3.1 `MviViewModel<S, I, E>`
五个页面的 ViewModel 统一继承该基类，强制 UDF 闭环：

- **`state: StateFlow<S>`**：不可变 UI 状态快照，Compose 通过 `collectAsStateWithLifecycle()` 订阅。
- **`onIntent(intent: I)`**：唯一的事件入口。
- **`effect: SharedFlow<E>`**：一次性副作用（Snackbar / 导航）；`History/Weight/Settings` 共用 `UiEffect.ShowMessage`，`Auth` 使用带 `NavigateHome` 的 `AuthEffect`。
- **`setState {}` / `emitEffect()` / `currentState`**：受保护的受控修改入口。

### 3.2 `AppResult<T>` 与 `AppError`
- `core:common` 定义 `AppResult`（`Success` / `Failure`）与语义化 `AppError`（`Network` / `Unauthorized` / `Validation` / `NotFound` / `Conflict` / `Unknown`）。
- `core:data` 的 `runSupabase {}` 统一把 Supabase / Ktor 异常映射为上述错误语义，不向 UI 泄漏原始异常文本。

### 3.3 `UiState<T>` 与 `UiStateView`
通用四态容器（`Loading / Empty / Error / Content`），供需要显式加载骨架的页面接入；当前各页面通过 MVI State 内的空态字段与 Compose 条件渲染实现（原型阶段数据同步为流式订阅，无长时 Loading）。

## 4. 页面与导航架构

```text
        Bottom Navigation (Scaffold)
  ┌────────┬────────┬────────┬────────┐
  │ 首页    │ 记录    │ 体重    │ 设置    │
  └───┬────┴────────┴────────┴───┬────┘
      │ 查看全部 → 记录            │ 去绑定 / 切换账号
      │ 记体重   → 体重            ▼
      │ 支持模拟搭档打卡          auth（隐藏底部栏）
      └─────────────────────── 登录 OTP → 绑定邀请码 → 返回首页
```

- 跨 Tab 跳转统一使用 `popUpTo(graph.findStartDestination()) { saveState = true } + launchSingleTop + restoreState`，避免返回栈无限叠加并保留各 Tab 状态。
- `auth` 页隐藏底部栏；绑定步骤按系统返回键回到登录步骤（`BackHandler`）；完成 / 跳过后清理登录栈回到首页。

## 5. 数据层与 Supabase 方案

### 5.1 仓储契约（`core:domain/repository`）

| 接口 | 关键方法 |
| --- | --- |
| `AuthRepository` | `currentUser: Flow<UserProfile?>`、`sendOtp`、`loginWithPhone`、`bindPartner`、`unbindPartner`、`updateNickname`、`deleteAccount`、`logout` |
| `QuotaRepository` | `observeQuota(pairKey, monthKey)`、`updateQuotaConfig(...)`、`setNightReminder(...)` |
| `SnackLogRepository` | `observeSnackLogs(pairKey, monthKey)`、`checkInSnack(...)`、`undoSnackLog(logId)` |
| `WeightLogRepository` | `observeWeightLogs()`（本人 + 搭档，Realtime 同步）、`recordWeight(entry)`（可记给本人或搭档） |

`pairKey` 与 `monthKey` 由 ViewModel 基于当前用户档案与 `YearMonth.now()` 动态传入，不再硬编码。

### 5.1.1 新增领域用例与 OCR 模块

- `BuildWeightTrendUseCase`：按 owner + 时间窗口（7 天 / 30 天 / 全部）生成 `WeightSeries`（同日去重、变化量、方向、极值），供体重页双人趋势图使用。
- `ParseWeightFromOcrUseCase`：OCR 文本 → 体重解析（全角/形近字母归一化、kg/公斤/斤、候选打分、20~250 校验）。
- `core:ocr`：`WeightOcrEngine` 接口 + `TesseractWeightOcrEngine`（Tesseract4Android 4.9.0，Apache-2.0；仅打包 `tessdata_fast/eng.traineddata`；EXIF 纠正、下采样、灰度对比度增强、数字白名单、Mutex 串行识别）；`feature:weight` 依赖 `core:ocr` 接口，由 `app` 的 Hilt 注入实现。Release 仅保留 `arm64-v8a` 原生库控制体积。

### 5.2 Supabase 后端与实时同步

- **SDK**：`io.github.jan-tennert.supabase:bom:3.0.3`（`auth-kt`、`postgrest-kt`、`realtime-kt`）+ `io.ktor:ktor-client-android`。
- **单例客户端**：`SupabaseClientHolder` 保证全 App 只有一个 `SupabaseClient`；Fake 模式或未配置时不会创建。
- **真实登录**：`SupabaseAuthRepository` 使用 Phone OTP（`signInWith(OTP)` → `verifyPhoneOtp`），首次登录经 `ensure_user_profile` RPC 自动建档并生成唯一邀请码；`sessionStatus` 变化时刷新 `currentUser`。
- **表结构**（见 `supabase/schema.sql`）：`users`、`quotas`（含 `night_reminder_enabled`）、`snack_logs`、`weight_logs`；均启用 RLS。
- **原子性与安全**：
  - 所有写操作经 `security definer` RPC：`ensure_user_profile`、`bind_partner`、`unbind_partner`、`set_quota_config`、`check_in_snack`、`undo_snack_log`（已 `revoke from public` 并仅 `grant to authenticated`）。
  - `check_in_snack` 校验调用者 `pair_key` 归属，服务端取昵称，客户端无法伪造作者或写入他人配额。
  - `undo_snack_log` 仅允许本人、10 分钟内（与客户端 `SnackLog.isUndoable()` 一致）且未撤回的记录，并原子恢复额度。
  - `weight_logs` 的 RLS 允许本人与已绑定搭档读取/新增，修改删除仅限本人；`source` 记录手动或拍照 OCR 来源；表已加入 Realtime publication。
  - `delete_my_account` 注销账号：解除搭档绑定、清理共享配额并删除 `auth.users`（级联删除档案、打卡与体重记录）。
  - `users` 表的 `partner_id / pair_key / invite_code` 受触发器保护，普通登录角色不能直接改写，避免越权读取他人配额。
  - Realtime 订阅在 Flow 取消时 `unsubscribe + removeChannel`，避免 channel 泄漏；列表查询显式排序（打卡按 `created_at desc`，体重按 `recorded_date asc`）。
- **字段类型**：体重日期统一 ISO `yyyy-MM-dd`（UI 输入 `MM-DD` 由 `ValidateWeightUseCase` 严格校验并补全年份，拒绝 `02-30` 等非法日期）；打卡 `created_at` 解析为本地 epochDay 与毫秒时间戳，保证连续自律天数与撤回窗口在真实后端下正确工作。

## 6. 夜间提醒（WorkManager）

- `NightReminderScheduler.sync(enabled)` 将开关持久化到 `SharedPreferences`，关闭时 `cancelUniqueWork`，开启时按「距下一个 21:30 的初始延迟」入队 24h 周期任务（`ExistingPeriodicWorkPolicy.UPDATE`）。
- `NightReminderWorker` 执行前检查开关与 `POST_NOTIFICATIONS` 权限（Android 13+），通知带点击跳转 `MainActivity`；设置页在开启开关时按需申请通知权限。
- `SettingsViewModel` 在云端/本地配额开关更新成功后调用 `ReminderScheduler`（Domain 接口，由 `app` 用 WorkManager 实现），保持 UI 与后台任务一致。

## 7. 后续演进清单

1. 接入 Room 实现离线队列（无网时先写本地，恢复网络后由 `WorkManager` 补交 Supabase）与本地缓存首屏。
2. 为 `feature:*` 补充 Compose UI Instrumented Test 与 Screenshot Test；在真实 Supabase 项目上做端到端联调。
3. 接入 FCM / 华为推送，实现搭档打卡与超限的后台远程推送。
4. 多语言（strings.xml 抽离硬编码中文）与深色主题（Theme 语义色统一替换 `SnackColors` 直引）。
5. 添加 `BuildConfig` 多环境（`dev` / `staging` / `prod`）风味配置与正式签名配置。
