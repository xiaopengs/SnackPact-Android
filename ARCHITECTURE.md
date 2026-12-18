# SnackPact（夜宵契约）通用可复用 Android 应用架构设计方案

## 1. 设计目标与原则

本方案严格遵循 **Google 官方 Android App Architecture 指南**（UI Layer / Domain Layer / Data Layer），结合 **单向数据流（UDF / MVI）** 与 **多模块组件化**，构建一套可直接复用到其他中小型 Android 项目的通用 Kotlin + Jetpack Compose 架构底座。

核心原则：
1. **关注点分离**：UI 只负责状态渲染与事件分发；Domain 封装纯 Kotlin 业务规则；Data 统一数据来源（Supabase 远程 / 本地内存 Fake / 可扩展 Room 缓存）。
2. **通用可复用底座**：`core:common`、`core:network`、`core:designsystem`、`core:ui` 与具体业务解耦，新项目仅需替换 `core:model`、`core:domain` 和 `feature:*` 即可快速启动。
3. **依赖倒置与可测试性**：`feature:*` 仅依赖 `core:domain` / `core:model` / `core:common` / `core:ui` / `core:designsystem`，不直接感知 Supabase SDK；所有异步调度经由 `DispatcherProvider` 注入，核心用例可脱离模拟器在 JVM 上做单元测试。
4. **原型优先，平滑切换后端**：通过 DI 容器（Hilt）的 `AppModule` 统一绑定 Repository 实现，默认开启 `FakeRepositories` 保障原型开箱即用；填入 Supabase URL 与 Anon Key 即可零改动切换至真实云端。

---

## 2. 模块分层与依赖拓扑

```text
                         ┌───────────────┐
                         │     :app      │  (Hilt 装配、Navigation 宿主、WorkManager)
                         └───────┬───────┘
         ┌───────────┬───────────┼───────────┬───────────┐
         ▼           ▼           ▼           ▼           ▼
  :feature:auth :feature:dash :feature:hist :feature:wt :feature:set
         │           │           │           │           │
         └───────────┴─────┬─────┴─────┬─────┴───────────┘
                           ▼           ▼
                    :core:domain   :core:ui / :core:designsystem
                           │
                           ▼
                      :core:data   ◄── (Repository 接口 + Fake / Supabase 实现)
                      │        │
                      ▼        ▼
                :core:model  :core:network  (supabase-kt 3.0.3 + Ktor)
                      │
                      ▼
                 :core:common  (BaseMviViewModel, AppResult, AppError, UiState, Dispatchers)
```

> **约束**：任何 `:feature:*` 模块之间严禁直接相互依赖，跨页面跳转统一由 `:app` 层的 `SnackPactNavHost` 编排；`:core:common`、`:core:model`、`:core:domain` 为纯 Kotlin JVM 模块，不包含 Android Framework 依赖。

---

## 3. 通用可复用框架层设计（`core:common` & `core:ui`）

### 3.1 `BaseMviViewModel<State, Intent, Effect>`
所有业务页面的 ViewModel 统一继承该基类，强制实现 UDF 闭环：
- **`State`（`StateFlow<State>`）**：不可变 UI 状态快照，Compose 通过 `collectAsStateWithLifecycle()` 订阅。
- **`Intent`（`onIntent(intent)`）**：用户操作或生命周期触发的意图入口。
- **`Effect`（`SharedFlow<Effect>`）**：一次性副作用事件（弹出 Snackbar、跳转页面、触发震动或通知），避免屏幕旋转后重复消费。
- **`launchSafe` 封装**：统一捕获异常并映射为 `AppError` 语义类型（网络 / 鉴权 / 权限 / 校验 / 未知）。

### 3.2 `AppResult<T>` 与 `AppError`
Data 层与 Domain 层统一返回 `AppResult<T>`（`Success` / `Failure`），彻底消除跨层散落的 `try/catch` 和隐式异常。

### 3.3 `UiState<T>` 与 `UiStateView`
通用页面加载状态机：`Loading` / `Empty` / `Error(message, onRetry)` / `Content(data)`，搭配 Compose 组件 `UiStateView` 一行代码实现加载骨架、错误重试与空状态兜底。

---

## 4. Supabase 后端与实时同步方案

- **SDK 版本**：`io.github.jan-tennert.supabase:bom:3.0.3`（`auth-kt`、`postgrest-kt`、`realtime-kt`）+ `io.ktor:ktor-client-android`。（备注：官方 4.0.0 起 Maven Group 迁移至 `io.supabase`，本工程锁定稳定的 3.0.3 BOM。）
- **数据库表设计**（完整 DDL 见 `supabase/schema.sql`）：
  1. `users`：用户档案、昵称、专属邀请码、`partner_id` 双向关联。
  2. `quotas`：按月共享配额（`month_key`、`total_quota`、`used_count`、`warn_threshold`）。
  3. `snack_logs`：每次夜宵打卡记录（支持短时 `is_undone` / 删除撤回并原子恢复配额）。
  4. `weight_logs`：体重追踪日志（日期、体重 kg、备注）。
- **原子性与安全**：
  - 全部核心表启用 **RLS（Row Level Security）**，仅允许本人及绑定的 `partner_id` 读写。
  - 打卡与撤回通过 PostgreSQL **RPC 函数** `check_in_snack` / `undo_snack_log` 原子执行，避免双人同时打卡产生并发超写。
  - 客户端订阅 `snack_logs` 与 `quotas` 的 **Realtime** 变更流，通过 `callbackFlow` 转换为 `Flow<T>` 向上推送至 ViewModel。

---

## 5. 后续演进清单
1. 接入 Room 实现离线队列（无网时先写本地，恢复网络后由 `WorkManager` 补交 Supabase）。
2. 为 `feature:*` 补充 Compose UI Instrumented Test 与 Screenshot Test。
3. 接入 FCM / 华为推送，实现搭档打卡与超限的后台远程推送。
4. 添加 `BuildConfig` 多环境（`dev` / `staging` / `prod`）风味配置。
