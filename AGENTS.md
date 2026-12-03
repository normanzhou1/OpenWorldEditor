# NeoForge 侧工程（OpenWorldEditor）— 主线

> 本文件只补充**本工程特有**的事实；通用约定看工作区入口 `..\AGENTS.md` 与交接文档 `..\HANDOVER.md`。
> 当前状态（2026-12-03）：`main` @ `250e876`，工作树干净；视口 + 编辑器外壳 + 相机手势已实机验收。

## 事实

- 加载器：NeoForge `26.2.0.95` + ModDevGradle `2.0.148`，MC 26.2，Gradle 9.2.1，**Groovy DSL**（`build.gradle`）。
- 语言：**纯 Java**，只有 `src\main`（无 split source sets）。
- 前置 mod：**LDLib2 `26.2.2.47`**（beta，Maven `maven.firstdark.dev/snapshots`）。所有 LDLib2 调用集中在 `src\main\java\com\norman\client\ldlib\`；**不要把 LDLib2 源码并进本工程**（LGPL-3.0）。
- mod 元数据：`gradle.properties` 的 `mod_id=openworldeditor` / `mod_group_id=com.norman` / `mod_name=OpenWorldEditor`；`src\main\templates\META-INF\neoforge.mods.toml` 由 `generateModMetadata` 展开——**改元数据改 properties 或模板，不要改生成物**。
- 主类 `com.norman.OpenWorldEditor`（`@Mod`），客户端 `OpenWorldEditorClient`，配置 `Config`。
- 构建：`.\gradlew.bat build` → `build\libs\openworldeditor-1.0.0.jar`；自动化验证首选 `runGameTestServer`（跑完自行退出）。
- 服务端：`run-server\`，creative + peaceful、`online-mode=false`、Player450 op；客户端 `runClient` 自动 quickPlay `127.0.0.1:25565`。

## 现状与下一步

- 已有：`client\viewport\*`（二次世界渲染视口）、`client\mixin\*`（GameRenderer/Camera/SkyRenderer/GuiGraphicsExtractor）、`client\ldlib\*`（LDLib2 外壳 + Axiom 面板）、`engine\core\camera\*`。
- **缺失**：`engine\core\{volume,blueprint,session,selection,mesh,ui}` 与 `network\protocol` 还在 `..\archive\stage1-editor-skeleton`；迁移是下一步第一优先级。
- 渲染配方与硬约束：`..\project-memory\INVARIANTS-EDITOR.md`；坑：`..\project-memory\PITFALLS.md`。
- 引擎内核约束：`..\project-memory\INVARIANTS-ENGINE.md`；路线：`..\project-memory\ROADMAP.md`。

## 第三方适配器（阶段三）

- 发现机制：注解 `@IndustrialCompat(modId = ...)` + `FMLCommonSetupEvent` 里 `ModList.get().getAllScanData()` 扫描（ADR-0002）。
- 写 NTM 适配器前先读 `..\archive\research\ntm-next\ntm-next` 源码并记录 `文件:行`。

开工前仍要读：`..\project-memory\STATE.md`。
