# SnackPact-Android（夜宵契约）

基于 **Kotlin + Jetpack Compose (Material 3) + Hilt + Supabase (`supabase-kt`)** 的多模块 Android 应用原型与通用可复用架构模板。
两位搭档共享每月夜宵额度：打卡扣减额度、短时误触可撤回、三态超限预警、实时同步、体重追踪与 21:30 防破戒提醒。

> **在线原型（GitHub Pages）**：https://xiaopengs.github.io/SnackPact-Android/ —— 包含可交互原型（9 个画面 + 场景切换）、页面规格、设计规范与导航架构，全部与 Compose 源码一一对应，源码位于 [`docs/`](docs/)。
>
> 工程结构、导航与数据层的完整审查结论与 10 轮整改记录见 [`docs/mobile-review/移动应用审查报告.md`](docs/mobile-review/移动应用审查报告.md)；
> 分层设计与模块依赖规则见 [`ARCHITECTURE.md`](ARCHITECTURE.md)。

## 原型设计页面（GitHub Pages）

| 路径 | 内容 |
| --- | --- |
| `docs/index.html` | 原型展示主页：可交互手机原型、演示场景控制、页面总览、页面规格表、设计令牌、导航流程图、原型与源码对应关系 |
| `docs/prototype/index.html` | 独立可交互原型（纯静态 HTML/CSS/JS，按 `SnackColors` 与 Compose 页面 1:1 还原，数据保存在页面内存中，默认模拟 Fake 内存后端） |
| `docs/assets/site.css` / `site.js` | 展示页样式与原型状态桥接（场景切换、页面直达、实时状态回传） |
| `docs/.nojekyll` | 关闭 Jekyll 处理，原样发布静态资源 |

更新原型后推送到 `main` 分支即可自动重新发布（Pages 源：`main` 分支 `/docs` 目录）。本地预览：`cd docs && python3 -m http.server 8000`，打开 `http://localhost:8000/`。

## 工程结构

| 模块 | 职责 |
| --- | --- |
| `app` | 宿主应用：Hilt 装配、Navigation、WorkManager 夜间提醒、JVM 单元测试 |
| `core:common` | 纯 Kotlin 通用层：`AppResult` / `AppError` / `UiState` / `DispatcherProvider` |
| `core:model` | 纯 Kotlin 领域模型：`SharedQuota`、`SnackLog`、`WeightLog` 等 |
| `core:domain` | 纯 Kotlin 业务规则与用例：配额状态评估、连续自律天数、体重/配额校验、仓储接口、`ReminderScheduler` 抽象 |
| `core:data` | 仓储实现：Fake 内存后端与 Supabase 后端（Auth/Postgrest/Realtime） |
| `core:network` | Supabase 客户端工厂、配置模型与 DTO |
| `core:designsystem` | Material 3 主题、配色与通用组件（配额环、预警条、记录行） |
| `core:ui` | `MviViewModel` 基类、`UiEffect`、`UiStateView`、`SnackConfirmDialog` |
| `feature:auth` / `dashboard` / `history` / `weight` / `settings` | 五个业务页面（Screen + MVI ViewModel） |

模块依赖规则：`feature:*` 只依赖 `core:domain`、`core:model`、`core:common`、`core:ui`、`core:designsystem`，彼此不互相依赖，也不直接依赖 `core:data` / `core:network`；跨页面跳转统一由 `app` 层的 `SnackPactNavHost` 编排。

## 快速运行

1. 用 **Android Studio Ladybug (2024.2+) 或更新版本** 打开 `SnackPact-Android/` 目录，使用 JDK 17。
2. 复制 `local.properties.example` 为 `local.properties`，至少填写 `sdk.dir`。
3. **默认原型模式（零配置）**：不配置 Supabase 时自动使用本地 `FakeSnackPactStore` 内存后端，可直接运行并体验完整交互（双人实时同步、三态额度预警、模拟搭档打卡、体重曲线、徽章、提醒开关）。
4. **接入真实 Supabase**：
   - 在 Supabase 控制台的 SQL Editor 执行 [`supabase/schema.sql`](supabase/schema.sql)（脚本幂等，可重复执行）。
   - 在 `local.properties` 中填写 `SUPABASE_URL`、`SUPABASE_ANON_KEY`、`USE_FAKE_BACKEND=false`（`app/build.gradle.kts` 会读取并写入 `BuildConfig`）。
   - 在 Supabase Auth 中开启 Phone 登录提供方并配置短信服务后，使用「获取验证码 → 登录」流程即可。
   - 密钥只存在本地 `local.properties`（已被 `.gitignore` 忽略），不会进入版本库。

## 测试与验证

```bash
./gradlew :app:testDebugUnitTest   # 24 个 JVM 单元测试（领域规则 / 校验 / Fake 仓储 / 5 个 ViewModel）
./gradlew :app:lintDebug           # Android Lint（当前 0 error）
./gradlew :app:assembleDebug       # 构建调试包
./gradlew :app:assembleRelease     # R8 混淆 + 资源裁剪（未签名）
```

CI 见 [`.github/workflows/android.yml`](.github/workflows/android.yml)。

## 已知边界（原型定位）

- 离线能力目前依赖内存 Fake 后端；真实后端模式尚未接入 Room 离线队列（演进项见 `ARCHITECTURE.md` §6）。
- 仅提供浅色主题与中文文案；未做多语言与深色模式适配。
- Supabase 真实模式已按 schema/RPC/DTO 对齐并通过编译，但未在真实云端项目上做端到端联调（需自备 Supabase 项目验证）。
- 涉及健康数据（体重）与通知权限：已关闭备份并排除数据提取，权限申请遵循最小化原则；上线前请按《个人信息保护法》与各应用商店审核指南复核（以最新审核指南为准）。
