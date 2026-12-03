# Super Factory Manager WorldView

**简体中文** · [English](README.en.md)

![WorldView 版本 1.0.0](https://img.shields.io/badge/WorldView-1.0.0-2962ff)
![Minecraft](https://img.shields.io/badge/Minecraft-1.20.1%20%7C%201.21.1%20%7C%2026.1.2-4c8c2b)
[![MPL-2.0](https://img.shields.io/badge/License-MPL--2.0-blue)](LICENSE)

Super Factory Manager WorldView（`sfmwv`）为 Super Factory Manager（SFM）添加了世界编辑器。在工厂管理器里查看线缆和设备、按面配置资源的提取与送入、预览运输过程，再把生成的 SFML 写入程序磁盘。

## 选择版本并安装

WorldView 三个版本均为 1.0.0。按 Minecraft 版本选择 WorldView 和官方 SFM 4.34.0，将两个 JAR 放入客户端与服务端各自的 `mods/` 目录。WorldView JAR 可按下文的构建步骤生成。

| Minecraft | 开发使用的加载器版本 | JDK | 源码分支 | 官方 SFM 下载 |
| --- | --- | --- | --- | --- |
| 1.21.1 | NeoForge 21.1.248 | 21 | [`main`](https://github.com/WaiBiBaBo995/Super-Factory-Manager-WorldView/tree/main) | [SFM 4.34.0](https://modrinth.com/mod/super-factory-manager/version/HWz24fIm) |
| 1.20.1 | Forge 47.4.28 | 17 | [`forge-1.20.1`](https://github.com/WaiBiBaBo995/Super-Factory-Manager-WorldView/tree/forge-1.20.1) | [SFM 4.34.0](https://modrinth.com/mod/super-factory-manager/version/qekx2X3I) |
| 26.1.2 | NeoForge 26.1.2.130 | 25 | [`neoforge-26.1.2`](https://github.com/WaiBiBaBo995/Super-Factory-Manager-WorldView/tree/neoforge-26.1.2) | [SFM 4.34.0](https://modrinth.com/mod/super-factory-manager/version/tAxE7U7F) |

JEI、Mekanism 和 Immersive Engineering 为可选联动，需选择与 Minecraft 和加载器匹配的版本。

- **1.20.1 Forge** 已验证这三项联动，以及未安装可选模组时的启动和编辑流程。
- **26.1.2 NeoForge** 已验证 JEI、原版物品与流体接口、能量接口和世界渲染。Mekanism 和 Immersive Engineering 联动仍待实机验证。

## 配置第一条线路

1. 在工厂管理器中插入程序磁盘，点击左侧的「世界编辑」。画布显示管理器、连通的 SFM 线缆，以及已加载区块内直接贴着线缆的方块。
2. 在顶部创建并选中标签，左键给设备打标。右键设备面，为当前资源循环设置输入（提取）、输出（送入）、双向或无。长按右键可编辑这个面的过滤规则。
3. 打开「配线」，新建定时或红石脉冲触发块，通过「从」「到」「类型」选好来源、目标和资源。某种资源只有一组候选来源和目标时会自动配对。
4. 在「保存预览」查看生成的 SFML 和未完成线路，点击「写入磁盘」提交。未完成的配置会随磁盘保存，下次打开可继续编辑。

## 世界编辑操作

| 操作 | 效果 |
| --- | --- |
| 双击左键 | 聚焦一个方块并淡化周围方块。中键旋转查看背面，双击其他位置退出聚焦 |
| Ctrl＋左键 | 标记连续贴线的同种方块，包括斜角相接的设备 |
| 长按左键并拖动 | 预览框内可见设备，松开后打标 |
| 按住 Shift 打标 | 移除当前标签及其在该方块上的专属面配置 |
| 在支持多种资源的面上滚动滚轮 | 循环切换资源类型。提示中的 ▶ 标出选中项，Shift＋滚轮可翻阅长提示 |
| Ctrl＋短按右键 | 将点击面切换后的模式应用到当前标签下支持该资源和朝向的成员，含其他 Y 层 |
| Ctrl＋长按右键 | 以点击面的规则为样板打开批量过滤器，确认可用、不同和跳过数量后应用 |
| 中键拖动 / Shift＋中键拖动 | 旋转 / 平移 |
| 空白处滚轮 / Ctrl＋滚轮 | 缩放 |
| 右侧 Y 层控件 | 切换全部层和单层视图。单层限制点选、扩选和框选范围 |

红色面标记表示提取，蓝色表示送入，紫色表示双向。双向面的提取与送入规则可分别配置。右侧「全部配置」会并列显示同一面上各标签的标记。悬停标记可查看标签和过滤摘要，悬停面上的空白处可查看配置列表。编辑和批量应用均以顶部选中的标签为准。

<details>
<summary>过滤器、流体与多方块设备</summary>

长按右键时，过滤器优先采用按下瞬间命中的面标记所代表的资源类型，否则使用滚轮选中的类型。批量过滤器同样遵循此规则，按提取和送入方向分别应用，同方向的双向成员也会纳入。关闭过滤器会舍弃尚未应用的草稿。

来源面和目标面的过滤同时生效。两端均可选择不过滤、白名单或黑名单。列表显示资源图标和注册 ID。物品栏中的水桶可在物品页添加水桶、在流体页添加水。JEI 可拖入资源标记，Mekanism 化学品等可映射资源使用 SFM 注册的资源类型。

画布显示水、熔岩与模组流体，包括流动液面和含水方块。液面可直接选中并打标，含水方块按宿主坐标编辑。可配置的资源类型由 SFM 在对应面检测到的能力决定。

联动设备中，IE 园艺玻璃罩沿用三段模型，贴线部件按实际坐标选面。Mekanism 数字型采矿机仅连接边界端口时也能显示完整机身，标签和面配置对应实际接线坐标。单层视图可查看机身截面与端口。

界面使用 SFM 和 Minecraft 的纹理，过滤器沿用原版容器样式。编辑过滤器时，后台保留冻结的世界画布。

</details>

## 配线与 SFML

定时触发块可按 tick 设置间隔，红石触发块响应脉冲。各触发块独立执行。点击「从」「到」「类型」可在单选列表中按名称或资源 ID 搜索，使用上下键和 Enter 选择。点击列表外或按 Esc 可关闭列表。线路可在触发块内排序，也可移到相邻触发块。`FORGET` 可清除当前触发块此前记录的全部来源，也可只清除所选标签。

打开磁盘时，能用线路和 `FORGET` 表达的定时和红石搬运段会还原为可视化配置。带有条件、限量、槽位、轮询等超出逐面配置表达范围的触发段，会原样保留在「磁盘代码 → 自定义代码」。若出现语法错误，可按 SFM 的诊断在管理器文本编辑器中修复，再重新打开世界编辑器。

同一标签下的设备如果共有一套面规则，生成的 SFML 会继续使用该标签。仅适用于部分成员的规则会为对应坐标生成辅助标签，例如 `"水+10 64 -2"`。同一条指令可引用多个辅助标签，重名时会添加 `_2` 等后缀。

## 模拟运输

两种模拟均运行「保存预览」所用的 SFML，包括保留的手写触发段。

- **流向模拟**显示空来源可能送往哪些目标，并检查两端的资源类型和过滤规则。依赖实际库存的条件会显示为分支。
- **库存模拟**在启动时读取物品、流体、FE 和可用的 Mekanism 化学品库存，在内存副本上执行数量、保留量、条件与轮询。停止后再次启动会重新采样。遇到无法可靠复制的设备接口或多面槽位映射时，会显示对应源码行和原因。

定时触发块按各自的 tick 间隔运行。「红石脉冲」模拟一次上升沿，暂停键可停住动画。彩色箭头标出运输方向，悬停运输图标可查看来源面、目标面与库存模拟中的数量。画布左上角显示最近执行的五行 SFML，单层视图可查看当前层的路径和跨层方向。

## 从源码构建

检出上表对应分支，在工程根目录使用对应 JDK 执行。Windows 使用 `gradlew.bat`，macOS 和 Linux 使用 `./gradlew`。

```powershell
.\gradlew.bat build
```

WorldView JAR 输出到 `build/libs/`。也可运行项目自带的服务端 GameTest 和客户端验证。

```powershell
.\gradlew.bat -PworldviewTests -PwithoutJei runGameTestServer
.\gradlew.bat -PworldviewClientTest runClient
```

GameTest 覆盖管理器搬运、双端过滤、手写代码回读、辅助标签、选择范围和运行间隔。客户端验证使用 `build/client-test/` 中的独立存档，覆盖点选设备面、编辑过滤器、保存并重开磁盘。1.20.1 Forge 可添加 `-PwithMekanism -PwithIE` 加载联动测试依赖。

## 许可证

WorldView 源码采用 Mozilla Public License 2.0（MPL-2.0）。[许可证全文](LICENSE)

Gradle Wrapper 沿用 Apache License 2.0。[许可证全文](https://www.apache.org/licenses/LICENSE-2.0)
