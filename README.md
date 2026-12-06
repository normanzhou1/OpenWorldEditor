# OpenWorldEditor (Minecraft 26.2 / NeoForge)

> [!WARNING]
> **重要声明 / Disclaimer (Please Read Before Using or Opening Issues)**
>
> - **本项目是 100% AI Slop**：代码、架构与文档几乎全部由 AI 编码代理生成与迭代。
> - **作者大概率不会维护本仓库**：不保证响应 Issue、PR、兼容性更新或错误修复。
> - **发现 Bug 请自行 Fork 修改**：如果你在使用过程中遇到任何问题或需要定制功能，**强烈建议直接 Fork 本仓库自行修改与构建**。
>
> ---
>
> - **This project is 100% AI slop**: virtually all code, architecture, and documentation were generated and iterated by AI coding agents.
> - **The author will very likely NOT maintain this repository**: no support, bug fixes, or future updates are promised.
> - **Found a bug? Please fork and fix it yourself.**

---

## 简介 / Overview

Minecraft **26.2**（NeoForge `26.2.0.95`）工业建造与可视化编辑模组（Factory CAD 风格）：

- **自研轻量级 UI 引擎（无 LDLib2 依赖）**：`com.norman.client.ui.{core,widget,editor,mc26}` 构成四层零遮挡三栏 + 底栏编辑器外框（右 `Shift` 开关），含可拖动/缩放方块选取器（54 槽位快捷栏 + 36 格实时大背包）与中文 IME 桥接。
- **离屏二次世界渲染视口**：在 `GameRenderer.extract` 阶段使用独立虚拟相机与离屏 `TextureTarget` 渲染进中央视口（Blaze3D 安全，兼容 26.2 Vulkan 后端）；支持 `WIDEN` / `LETTERBOX` / `NATIVE`（`P` 键切换）与右上角视图立方体。
- **8 大编辑器工具**：
  1. **相机移动（`1`）**：左键画布平移、中键自由视角、右键 CAD 转盘、滚轮缩放、`WASD`/`Space`/`Shift` 移动。
  2. **盒选（`2`）**：两点框选、8 角自由拖拽、3D 三轴箭头/旋转绿环、`Esc` 取消选区、`Del` 清空选区方块。
  3. **基准地基（`3`）**：DSP 风格 3 级 LOD 绿网（存档维度全局 `SavedData`）、一键平整绿网/选区（普通方块极速底层写入 + 高危方块二次确认）。
  4. **放置工具（`4`）**：单方块画笔、蓝图放置、NTM 多方块机器自动合成蓝图、密铺拖拽/回拖擦除、`Ctrl+右键` 整机擦除与 `左Shift+Ctrl+右键` 连锁擦除。
  5. **铺线工具（`5`）**：正交折线实时预览、`R` 切拐向、`G` / `Ctrl+G` 交换轴优先级（计入历史）、逐节点 `Ctrl+Z` 回退。
  6. **单方块/机器选择（`6`）**：左键在视口内直接打开内嵌透明机器操作浮窗（支持拖移窗体、并发操作编辑器工具、JEI 屏蔽与 AE2 兼容），`Alt+左键` 选中单方块或整台多方块机器。
  7. **框选工具（`7`）**：需先开启基准平面；左键拖出 2D 框，沿视口射线生成截至基准平面的 3D 视锥穿墙选中机器/方块实体/管道/电线并自动展开多方块，支持 `Ctrl` 加选 / `Alt` 减选。
  8. **魔法选择（`8`）**：左键点击触发同种方块洪水填充（忽略空气），支持对角相邻开关（6/26 邻接）与水平/垂直半径、最大格数限制，支持 `Ctrl` 加选 / `Alt` 减选。
- **不规则选区与服务端 2PC 事务**：独立不规则选区（与盒选互斥）与矩形选区统一走服务端分片 2PC 事务（`EditTaskScheduler`）及原子 Undo/Redo。
- **多格式蓝图与可选模组兼容**：支持 `.indbp` / Litematica `.litematic` / 原版结构 `.nbt` 双向读写，以及零硬编译依赖的 NTM NEXT 运行时桥接。

---

## 构建与运行 / Build & Run

需要 **JDK 25**。`gradle.properties` 中默认固定了本机 `org.gradle.java.home` 路径，**在其他机器或 CI 上构建前请修改或注释 `gradle.properties` 中的 `org.gradle.java.home` 行**。

```powershell
# 运行单元测试并打包 JAR（输出至 build\libs\openworldeditor-1.0.0.jar）
.\gradlew.bat test build --console=plain

# 运行服务端 GameTest（默认加载 localRuntime NTM NEXT）
.\gradlew.bat runGameTestServer --console=plain

# 不含 NTM NEXT 的原版退化 GameTest 验证
.\gradlew.bat -Penable_ntm_runtime=false runGameTestServer --console=plain

# 启动本地开发服务端 / 客户端
.\gradlew.bat runServer --console=plain
.\gradlew.bat runClient --console=plain
```

Linux / macOS 使用 `./gradlew` 即可。

---

## 仓库目录速览 / Repository Layout

- `src/main/java/com/norman/client/ui/` — 自研轻量级 UI 引擎（`core` / `widget` / `editor` / `mc26`）
- `src/main/java/com/norman/client/tool/` — 8 大工具状态机、不规则选区、调色板与两段式蓝图预览
- `src/main/java/com/norman/client/viewport/` — 离屏二次世界渲染视口、`viewRay` 拾取、16³ 网格烘焙与 Gizmos 渲染
- `src/main/java/com/norman/client/history/` — 客户端统一历史栈
- `src/main/java/com/norman/client/mixin/` & `src/main/java/com/norman/openworldeditor/mixin/` — 渲染注入、机器浮窗兼容与世界物理抑制 Mixin
- `src/main/java/com/norman/openworldeditor/engine/core/` — 纯 Java 核心（体素、变换、蓝图编解码、选区与规划算法）
- `src/main/java/com/norman/openworldeditor/engine/world/` — 服务端 2PC 事务、`EditTaskScheduler`、`ServerClipboardStore`、`NbtSanitizer` 与 `compat/`
- `src/main/java/com/norman/openworldeditor/network/` — 网络协议 v13（25 个 Payload）与 `NeoForgeNetwork`
- `src/main/java/com/norman/openworldeditor/gametest/` — `WorldEditGameTests`

---

## 许可 / License

`All Rights Reserved`（见 `gradle.properties`）。
