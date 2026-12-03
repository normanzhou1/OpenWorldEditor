# OpenWorldEditor — NeoForge 主线

Minecraft **26.2** 工业机器可视化建造/复制模组。当前是编辑器的渲染与 UI 阶段：Axiom 风格全屏编辑器 + 独立虚拟相机视口 + 相机手势。

- **状态**：`main` @ `250e876`；视口/外壳/相机手势已实机验收；引擎内核（体素/蓝图/2PC/选区/网格/协议）尚未迁入。
- **交接与路线**：先读工作区 [`../HANDOVER.md`](../HANDOVER.md)，再看 [`../project-memory/STATE.md`](../project-memory/STATE.md)。
- **本工程约定**：[`AGENTS.md`](AGENTS.md)（加载器版本、LDLib2 适配层边界、构建/运行/调试）。
- **需求唯一来源**：[`../ai_agent_developer_guide_industrial_builder_mc26_2.md`](../ai_agent_developer_guide_industrial_builder_mc26_2.md)。

## 快速开始

```powershell
.\gradlew.bat build          # → build\libs\openworldeditor-1.0.0.jar
.\gradlew.bat runServer --console=plain
.\gradlew.bat runClient --console=plain   # 自动 quickPlay 127.0.0.1:25565
```

要求 JDK 25（`gradle.properties` 已固定 `org.gradle.java.home`）；LDLib2 `26.2.2.47` 作为必需前置 mod 从 `maven.firstdark.dev/snapshots` 拉取。

## 目录速览

- `src/main/java/com/norman/client/viewport/` — 二次世界渲染视口、呈现语义、相机输入。
- `src/main/java/com/norman/client/mixin/` — `GameRenderer` / `Camera` / `SkyRenderer` / `GuiGraphicsExtractor` 注入。
- `src/main/java/com/norman/client/ldlib/` — LDLib2 编辑器外壳与 Axiom 面板（唯一允许 import LDLib2 的地方）。
- `src/main/java/com/norman/openworldeditor/engine/core/camera/` — 纯 Java 相机数学。
- `run/` / `run-server/` — 开发客户端/服务端工作目录（creative + peaceful，Player450 op）。

## 许可

本工程代码 `All Rights Reserved`；LDLib2 为 LGPL-3.0 独立依赖，不并入本仓库源码。
