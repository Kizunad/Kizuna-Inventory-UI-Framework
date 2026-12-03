# Kizuna's Inventory UI Framework

面向 Minecraft 模组开发者的公共库存、窗口工作台和 HUD 基础框架。

开发者通过公开 API 注册窗口、操作、HUD 和主题，并通过明确的数据与请求契约连接自己的服务端。框架提供公共交互与通信路由，具体玩法、数据模型扩展和服务端规则由接入方实现。

**当前状态：公共框架能力已迁入并解耦，可构建框架 JAR 和独立示例 JAR；尚未发布稳定版本。** 已支持窗口目录／固定／拖动／尺寸调整、跨窗库存拖放／旋转／分堆、装备与自定义落点、模型预览和状态组件、槽位 HUD 投影、窗口固定 HUD、SVG 资源、五套内置主题（默认墨玉）、本地背景缩略图及布局保存。Protobuf wire v2、模块协商与请求跟踪已通过本地 Fabric 服务端实机往返；生产业务事务仍由接入方验收。详见[框架边界](docs/wiki/Framework-Boundaries.md)。

## 演示

以下截图与动图录制于 **Windows Native / Minecraft 1.20.1 / Fabric / Java 17**。独立示例 JAR 提供模拟库存与状态数据，框架负责工作台、窗口交互、主题背景和动态槽位栏。

![工作台演示：灰绿主题与地形背景，示例库存、共享状态窗口及底部动态槽位栏](docs/media/workspace.png)

按住窗口标题栏即可拖动；窗口内容随外框一起移动，获得焦点的窗口置于最上层。下方 GIF 展示两个窗口依次拖动并回到原位。

![Windows Native 实机录制：依次拖动示例库存与共享状态窗口](docs/media/window-drag.gif)

使用 Java 25 运行 `./gradlew runDemo` 可体验同一示例；`./gradlew test build` 执行测试并构建。框架产物为 `build/libs/kizuna-inventory-ui-framework-0.1.0-SNAPSHOT.jar`，独立示例为同目录的 `-demo.jar`。运行时需要 Fabric API 和 owo-lib，详见[接入指南](docs/wiki/Getting-Started.md)。

## 目标

- 独立仓库、独立构建、版本化发布；客户端 UI 与服务端路由各自提供框架 JAR，供对应业务子 JAR 依赖。
- 工作台主屏、窗口管理、库存组件、通用显示模型、状态绑定和 HUD 布局作为基础设施。
- 功能入口、窗口、HUD、主题和背景通过注册接入，取消写死的业务 tab 编号和 HUD 枚举清单。
- 明确服务器输入、客户端输出、模块缺失、协议不兼容和请求失败的行为。
- 独立演示环境使用模拟数据验证框架，无需部署业务服务端。

首个游戏适配目标为 **Minecraft 26.2 / Fabric / Java 25 / owo-lib**。框架 JAR 仍有这些运行时依赖；独立仓库不代表脱离 Minecraft 运行，也不代表子 JAR 可以在运行中卸载。

## 建议的主屏交互

主屏作为窗口工作台，提供“功能目录”“HUD 布局”“外观”三个明确入口。

- **功能目录**：模块注册入口后自动出现，支持分类、搜索和用户固定。点击打开或聚焦窗口，不通过切换一个全局 tab 隐藏其他窗口。
- **窗口栏**：显示已打开、最小化和用户固定的功能入口。内容动态生成，不占用游戏快捷栏的槽位编号。
- **HUD 布局**：列出已注册的 HUD，控制显隐、位置、缩放和恢复默认；普通窗口可固定复用原组件树，工位窗口禁止固定。
- **外观**：分别选择主题和背景，点击立即应用；模块提供默认值，用户偏好决定最终选择。

顶部目录／HUD／外观入口、底部动态栏位、用户固定入口和偏好保存已实现。默认视觉采用墨玉主题：两段渐变、玉色强调、朱砂标题短线、细边高光、窗口动画与背景缩略图；另内置宣纸、玄黄及原灰绿深色、浅色主题，业务窗口及专属美术由模块提供。注册 API 与入口布局分离，接入方无需依赖侧栏或顶部按钮等具体表现形式。

## 接入方式

- **宿主应用**：使用框架的客户端模组，负责初始化、数据适配和服务端连接。
- **扩展模块**：通过框架 API 提供窗口、库存功能、HUD 或主题，可以与宿主一起发布，也可以打包为独立子 JAR。
- **服务端实现**：遵循协商后的消息契约，或由宿主提供已有协议的适配器。框架不要求特定服务端项目或实现语言。

公共 API、文档和示例使用通用库存与界面概念。接入方的包名、玩法标识和网络生成类型不进入框架 API。

专用服务器公共路由产物为 `server/build/libs/kizuna-inventory-ui-framework-server-0.1.0-SNAPSHOT.jar`，不含 UI 或 owo。多个业务服务端 JAR 通过统一入口注册，详见[服务端模块与路由](docs/wiki/Server-Modules.md)。

## 接入与扩展 Wiki

通信格式统一由 `src/main/proto/kizuna/inventoryui/v2/` 下的 `.proto` 定义。`./gradlew generateProto protocolZip` 生成 Java 消息类、描述符及可供服务端使用的协议源文件包；wire v2 与原 JSON v1 不兼容，生成、注册与迁移步骤见[服务器通信](docs/wiki/Server-Communication.md)。

[在线 Wiki](https://github.com/Kizunad/Kizuna-Inventory-UI-Framework/wiki) 提供接入准备、子模块与窗口扩展、库存状态、HUD 与槽位栏、主题背景、服务器通信、故障排查及版本兼容说明。

文档源维护在本仓库的 [docs/wiki/](docs/wiki/Home.md)，随公开 API 变更一起更新。各页标注已实现 API 和后续设计，已发布状态见[版本与兼容性](docs/wiki/Versioning-and-Compatibility.md)。

## 设计文档

| 文档 | 内容 |
|---|---|
| [架构与注册边界](docs/architecture.md) | 框架职责、主屏、动态栏位、HUD、主题与背景 |
| [通信与模块契约](docs/protocol.md) | 模块能力、消息路由、请求结果、错误和状态同步 |
| [实施顺序与验收](docs/roadmap.md) | 框架开发、独立示例、兼容验证与版本发布 |

## 构建与测试

不需要维护者用的 kz 脚本。装好 JDK 25，把 [Kizuna-Meridian-Mod-Framework](https://github.com/Kizunad/Kizuna-Meridian-Mod-Framework) 和本仓克隆到同一个目录，在本仓目录运行：

```sh
python3 ../Kizuna-Meridian-Mod-Framework/scripts/siblings.py
./gradlew test
```

`siblings.py` 克隆缺的兄弟仓，并编好编译时要读的别的仓 JAR。GameTest、客户端验收和提 PR 的约定见[参与开发](https://github.com/Kizunad/Kizuna-Meridian-Mod-Framework/blob/main/CONTRIBUTING.md)。

## 许可证

[MIT](LICENSE) · Copyright (c) 2026 Kizunad
