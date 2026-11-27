# NeoForge 侧工程（OpenWorldEditor）

> 本文件只补充**本工程特有**的事实；通用约定看工作区入口 `D:\modworkspace\AGENTS.md`。

- 加载器：NeoForge 26.2.0.95 + ModDevGradle 2.0.148，MC 26.2，Gradle 9.2.1，**Groovy DSL**（`build.gradle`）。
- 语言：**纯 Java**，只有 `src\main`（无 split source sets）。
- mod 元数据：`gradle.properties` 的 `mod_id=openworldeditor` / `mod_group_id=com.norman` / `mod_name=OpenWorldEditor`；`src\main\templates\META-INF\neoforge.mods.toml` 由 `generateModMetadata` 展开——**改元数据改 properties 或模板，不要改生成物**。
- 主类 `com.norman.OpenWorldEditor`（`@Mod`），客户端 `OpenWorldEditorClient`，配置 `Config`。
- 构建：`.\gradlew.bat build` → `build\libs\openworldeditor-1.0.0.jar`；自动化验证首选 `runGameTestServer`（跑完自行退出）。
- 第三方适配器发现：注解 `@IndustrialCompat(modId = ...)` + `FMLCommonSetupEvent` 里 `ModList.get().getAllScanData()` 扫描——签名待 [ADR-0002](../../project-memory/decisions/0002-package-naming.md) 定。

开工前仍要读：`D:\modworkspace\project-memory\STATE.md`。

> **2026-11-25 重置**：本工程已回到初始提交（阶段一代码见 `D:\modworkspace\archive\stage1-editor-skeleton`）；重开前先读 `project-memory\archive\sessions\HANDOVER-0002-stage1-wrap.md` 与 `spec\viewport-impl.md`，渲染方案 = ImmPtl 虚拟相机视口。
