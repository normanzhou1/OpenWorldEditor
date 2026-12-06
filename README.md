# OpenWorldEditor — NeoForge 主线

Minecraft **26.2** 工业机器可视化建造/复制模组（Factory CAD）：Axiom 风格零遮挡三栏编辑器、独立虚拟相机二次渲染视口、16³ 半透明幽灵预览、服务端六阶段 2PC 事务与统一 Undo/Redo、多格式蓝图互通（`.indbp` / `.litematic` / 原版 `.nbt`），以及 NTM NEXT 零硬依赖运行时兼容。

- **当前状态**：`main` @ `f190ecd`+文档；5 大编辑器工具（相机 / 盒选 / 基准地基 / 放置 / 铺线）与 NTM NEXT 兼容已基本完备；**179 单测 + 210/210 GameTest（含/不含 NTM NEXT）全绿**。
- **交接与协议/语义约定**：先读工作区 [`../HANDOVER.md`](../HANDOVER.md)，再看 [`../project-memory/STATE.md`](../project-memory/STATE.md)。
- **本工程约定**：[`AGENTS.md`](AGENTS.md)（加载器版本、Mixin/LDLib2 边界、NTM 运行时开关与调试）。
- **需求唯一来源**：[`../ai_agent_developer_guide_industrial_builder_mc26_2.md`](../ai_agent_developer_guide_industrial_builder_mc26_2.md)。

## 构建与测试

```powershell
.\gradlew.bat test build --console=plain                                 # 179 单测 + 编译打包 → build\libs\openworldeditor-1.0.0.jar
.\gradlew.bat runGameTestServer --console=plain                          # 服务端 GameTest（含 NTM NEXT，210/210）
.\gradlew.bat -Penable_ntm_runtime=false runGameTestServer --console=plain # 无 NTM NEXT 退化验证（210/210）
.\gradlew.bat runServer --console=plain                                  # 本地开发服务端
.\gradlew.bat runClient --console=plain                                  # 自动 quickPlay 127.0.0.1:25565（人眼验收用）
```

要求 JDK 25（`gradle.properties` 已固定 `org.gradle.java.home`）；LDLib2 `26.2.2.47` 作为必需前置 mod 从 `maven.firstdark.dev/snapshots` 拉取；`enable_ntm_runtime=true` 默认在 `localRuntime` 加载 NTM NEXT `1.0.6+mc26.2` 与 CrankShaft `1.7.2+mc26.2`。

## 目录速览

- `src/main/java/com/norman/client/tool/` — 5 大工具状态机、调色板与两段式蓝图预览（`PlacementTool` / `PipeRouteTool` / `BoxSelectTool` / `FoundationTool` / `CameraMoveTool`）。
- `src/main/java/com/norman/client/history/` — 客户端统一历史栈（方块 + 选区 + 视角 + 铺线锚点）。
- `src/main/java/com/norman/client/viewport/` — 二次世界渲染视口、呈现语义、`viewRay` 拾取、16³ 网格烘焙与 Blaze3D Gizmo 渲染。
- `src/main/java/com/norman/client/ldlib/` — LDLib2 编辑器外壳、中文 IME 桥接与 Axiom 面板（唯一允许 import LDLib2 的地方）。
- `src/main/java/com/norman/client/mixin/` & `openworldeditor/mixin/` — 二次相机渲染注入与世界掉落/物理抑制 Mixin。
- `src/main/java/com/norman/openworldeditor/engine/core/` — 纯 Java 核心（体素、$D_4$ 变换、`.indbp`/`.litematic`/`.nbt` 编解码、地形平整/放置/铺线规划、选区、会话、相机）。
- `src/main/java/com/norman/openworldeditor/engine/world/` — 服务端 2PC（`WorldEditJob`、`EditTaskScheduler`、`ServerHistoryStore`、`ServerClipboardStore`、`NbtSanitizer`）与 `compat/`（`ModCompatBridge` + `NtmNextCompatBridge`）。
- `src/main/java/com/norman/openworldeditor/network/` — 协议 v10（`EditorProtocol` + 17 个 Payload + `NeoForgeNetwork`）。
- `src/main/java/com/norman/openworldeditor/gametest/` — `WorldEditGameTests`（15 项服务端自动化用例）。

## 许可

本工程代码 `All Rights Reserved`；LDLib2 为 LGPL-3.0 独立依赖，不并入本仓库源码。
