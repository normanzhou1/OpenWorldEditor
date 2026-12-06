# NeoForge 侧工程（OpenWorldEditor）— 主线

> 本文件只补充**本工程特有**的事实；通用约定看工作区入口 `..\AGENTS.md`，完整交接与协议/交互语义看 `..\HANDOVER.md`。
> 当前状态（2026-12-06）：`main` @ `f190ecd`+文档；核心功能基本完备，**179 单测 + 210/210 GameTest（含/不含 NTM NEXT）全绿**。

## 工程事实

- **加载器与构建**：NeoForge `26.2.0.95` + ModDevGradle `2.0.148`，MC 26.2，Gradle 9.2.1，**Groovy DSL**（`build.gradle`），JDK 25（`org.gradle.java.home` 已固定）。
- **语言与源集**：**纯 Java**，只有 `src\main` 与 `src\test`（无 split source sets）。
- **前置与可选运行时**：
  - 必需前置：**LDLib2 `26.2.2.47`**（beta，`maven.firstdark.dev/snapshots`）。所有 LDLib2 调用集中在 `com.norman.client.ldlib.*`；**严禁把 LDLib2 源码并入本工程**（LGPL-3.0）。
  - 可选运行时：`gradle.properties` 中 `enable_ntm_runtime=true` 默认在 `localRuntime` 加载 `ntm-next-neoforge:1.0.6+mc26.2` 与 `crankshaft-neoforge:1.7.2+mc26.2`，可用 `-Penable_ntm_runtime=false` 关闭做无模组退化验证。
- **Mixin 配置**：客户端二次相机注入在 `openworldeditor.mixins.json`（`com.norman.client.mixin`）；服务端 2PC 掉落/物理抑制在 `openworldeditor.world.mixins.json`（`com.norman.openworldeditor.mixin`）。
- **元数据**：`gradle.properties` 的 `mod_id=openworldeditor` / `mod_group_id=com.norman`；`src\main\templates\META-INF\neoforge.mods.toml` 由 `generateModMetadata` 展开——**改元数据改 properties 或模板，不要改生成物**。
- **测试与运行**：
  - `.\gradlew.bat test build --console=plain`（179 单测 + 打包）
  - `.\gradlew.bat runGameTestServer --console=plain`（含 NTM，210/210）与 `-Penable_ntm_runtime=false`（不含 NTM，210/210）
  - `.\gradlew.bat runServer --console=plain` / `runClient --console=plain`（`run-server\` creative + peaceful，Player450 op，自动 quickPlay `127.0.0.1:25565`）。

## 模块与边界

- **纯 Java 核心**：`com.norman.openworldeditor.engine.core.*` 严禁引入任何 MC / NeoForge 类，必须可在不起游戏时运行 JUnit 5。
- **网络协议 v10**：`com.norman.openworldeditor.network.*`（17 个 Payload）；所有回调经 `enqueueWork` 上主线程，`NeoForgeNetwork` 禁止直接 import 客户端类；增改字段必须递增 `EditorProtocol.VERSION`。
- **模组兼容**：`com.norman.openworldeditor.engine.world.compat.*` 采用零编译硬依赖的 `ModCompatBridge` SPI + `MethodHandle` 运行时桥接（`NtmNextCompatBridge`，`LOGGER` 必须声明在 `INSTANCE` 之前）。改 NTM 逻辑前先读 `..\archive\research\ntm-next\ntm-next` 源码。
- **渲染与 UI 约束**：`..\project-memory\INVARIANTS-EDITOR.md`；引擎与协议约束：`..\project-memory\INVARIANTS-ENGINE.md`；踩坑手册：`..\project-memory\PITFALLS.md`。

开工前仍要读：`..\HANDOVER.md` 与 `..\project-memory\STATE.md`。
