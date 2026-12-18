# SnackPact-Android（夜宵契约）

基于 **Kotlin + Jetpack Compose (Material 3) + Hilt + Supabase (`supabase-kt`)** 的多模块 Android 应用原型与通用可复用架构模板。

## 目录结构
- `ARCHITECTURE.md`：完整架构设计、模块依赖拓扑与通用框架说明。
- `supabase/schema.sql`：可直接粘贴到 Supabase SQL Editor 执行的建表、RLS、RPC 与 Realtime 脚本。
- `core/`：通用可复用底层（`common`、`model`、`domain`、`network`、`data`、`designsystem`、`ui`）。
- `feature/`：五大业务模块（`auth`、`dashboard`、`history`、`weight`、`settings`）。
- `app/`：宿主应用（DI 装配、Navigation、WorkManager 夜间提醒、JVM 单元测试）。

## 快速运行（Android Studio）
1. 使用 **Android Studio Ladybug (2024.2+)** 打开 `SnackPact-Android/` 目录。
2. 等待 Gradle Sync 完成（确保已配置 JDK 17）。
3. **默认原型模式（无需后端）**：`app/src/main/kotlin/com/snackpact/app/di/AppModule.kt` 中 `USE_FAKE_BACKEND = true`，可直接点击 Run 在模拟器或真机上体验完整四大页面、三态配额预警、模拟搭档打卡与体重曲线。
4. **接入真实 Supabase**：
   - 在 Supabase 控制台执行 `supabase/schema.sql`。
   - 复制 `local.properties.example` 为 `local.properties`，填入 `SUPABASE_URL` 和 `SUPABASE_ANON_KEY`。
   - 将 `USE_FAKE_BACKEND` 改为 `false` 即可切换为真实云端实时同步。

## 运行单元测试
```bash
./gradlew :app:testDebugUnitTest
```
