# Super Factory Manager WorldView

[简体中文](README.md) · **English**

![WorldView version 1.0.0](https://img.shields.io/badge/WorldView-1.0.0-2962ff)
![Minecraft](https://img.shields.io/badge/Minecraft-1.20.1%20%7C%201.21.1%20%7C%2026.1.2-4c8c2b)
[![MPL-2.0](https://img.shields.io/badge/License-MPL--2.0-blue)](LICENSE)

Super Factory Manager WorldView (`sfmwv`) adds a world editor to Super Factory Manager (SFM). Open it from your Factory Manager to inspect cables and devices, configure extraction and insertion on individual faces, simulate transfers, and write the generated SFML to a program disk.

## Choose a version and install

WorldView is version 1.0.0 on all three platforms. Pick the WorldView and official SFM 4.34.0 builds for your Minecraft version and put both JARs in the `mods/` directory on the client and server. Follow the build instructions below to produce the WorldView JAR.

| Minecraft | Loader used for development | JDK | Source branch | Official SFM download |
| --- | --- | --- | --- | --- |
| 1.21.1 | NeoForge 21.1.248 | 21 | [`main`](https://github.com/WaiBiBaBo995/Super-Factory-Manager-WorldView/tree/main) | [SFM 4.34.0](https://modrinth.com/mod/super-factory-manager/version/HWz24fIm) |
| 1.20.1 | Forge 47.4.28 | 17 | [`forge-1.20.1`](https://github.com/WaiBiBaBo995/Super-Factory-Manager-WorldView/tree/forge-1.20.1) | [SFM 4.34.0](https://modrinth.com/mod/super-factory-manager/version/qekx2X3I) |
| 26.1.2 | NeoForge 26.1.2.130 | 25 | [`neoforge-26.1.2`](https://github.com/WaiBiBaBo995/Super-Factory-Manager-WorldView/tree/neoforge-26.1.2) | [SFM 4.34.0](https://modrinth.com/mod/super-factory-manager/version/tAxE7U7F) |

JEI, Mekanism, and Immersive Engineering are optional integrations. Use builds that match your Minecraft version and loader.

- **1.20.1 Forge** has been tested with all three integrations and with the optional mods absent.
- **26.1.2 NeoForge** has been tested with JEI, vanilla items and fluids, energy interfaces, and world rendering. The Mekanism and Immersive Engineering integrations still need in-game verification on this version.

## Set up your first route

1. Insert a program disk into the Factory Manager and click **World Editor** on the left. The canvas shows the manager, connected SFM cables, and blocks in loaded chunks that touch the network.
2. Create and select a label at the top, then left-click devices to assign it. Right-click a device face to cycle the selected resource through Input (extract), Output (insert), Input/Output, and None. Hold right-click to edit the filters for that face.
3. Open **Wiring (配线)** and add a timed or redstone-pulse trigger group. Use **From (从)**, **To (到)**, and **Type (类型)** to choose the source, destination, and resource. If a resource has exactly one candidate source and one candidate destination, WorldView pairs them automatically.
4. Use **Save Preview (保存预览)** to inspect the generated SFML and any unfinished routes. Click **Write to Disk (写入磁盘)** to save. Unfinished configurations are saved with the disk for later editing.

## World Editor controls

| Control | Effect |
| --- | --- |
| Double left-click | Focus a block and dim the surroundings. Rotate with the middle mouse button to inspect the back. Double-click elsewhere to clear focus |
| Ctrl + left-click | Label a connected group of matching blocks next to cables, including diagonal neighbors |
| Hold left-click and drag | Preview visible devices within the selection box. Release to label them |
| Hold Shift while labeling | Remove the current label and its face settings from the block |
| Scroll over a face with multiple resource types | Cycle through the resources. ▶ marks the selected resource. Shift + scroll reads longer tooltips |
| Ctrl + tap right-click | Apply the clicked face’s new mode to all devices under the current label that support that resource on the same side, including devices on other Y layers |
| Ctrl + hold right-click | Open the batch filter editor using the clicked face as a template. Check the eligible, different, and skipped counts before applying |
| Middle-drag / Shift + middle-drag | Rotate / pan |
| Scroll over empty space / Ctrl + scroll | Zoom |
| Y-layer controls on the right | Show all layers or one layer. A single layer limits picking, expanded selection, and box selection |

Red face markers indicate extraction, blue indicates insertion, and purple indicates both. Configure extraction and insertion filters separately on a bidirectional face. **All Configurations (全部配置)** shows markers for each label side by side on the same face. Hover over a marker for its label and filter summary, or over an unmarked part of the face for the configuration list. Edits and batch operations apply to the label selected at the top.

<details>
<summary>Filters, fluids, and multiblock devices</summary>

When you hold right-click over a face, the filter editor uses the resource type of the marker under the cursor at the start of the click. Otherwise, it uses the type selected with the scroll wheel. Batch filtering follows the same rule and applies extraction and insertion separately, including bidirectional devices for the matching direction. Closing the filter editor discards unapplied changes.

Both source and destination filters apply to a transfer. Each end offers no filter, an allowlist, or a denylist. The list shows resource icons and registry IDs. Selecting a water bucket from the inventory adds the bucket on the item tab and water on the fluid tab. You can drag in resource entries from JEI. Mekanism chemicals and other compatible resources use SFM’s registered resource types.

The canvas shows water, lava, and modded fluids, including flowing surfaces and waterlogged blocks. You can select and label fluid surfaces directly. For a waterlogged block, edit the host block at its position. The resources you can configure depend on the capabilities SFM detects on each face.

Immersive Engineering’s Garden Cloche uses its three-part model, and parts connected to cables can be configured at their actual positions. Mekanism’s Digital Miner displays its full body even when only a port on its boundary is connected. Labels and face settings use the coordinates of the cable connection. Inspect a single Y layer to see the machine’s cross-section and ports.

The interface uses SFM and Minecraft textures. The filters follow the vanilla container style. While a filter is open, the world canvas remains visible as a still background.

</details>

## Wiring and SFML

Set a tick interval for timed trigger groups or use a redstone pulse. Each group runs independently. The **From (从)**, **To (到)**, and **Type (类型)** pickers let you search by name or resource ID. Use the arrow keys and Enter to select an option. Click outside the list or press Esc to close it. You can reorder a route within its group or move it to an adjacent group. `FORGET` clears the sources already recorded within the current group, either for all labels or for the selected ones.

Opening a disk restores timed and redstone transfer sections that can be represented as routes and `FORGET` statements. Sections with conditions, limits, slot rules, round-robin routing, or other rules beyond face settings are preserved verbatim under **Disk Code (磁盘代码) → Custom Code (自定义代码)**. If SFM reports a syntax error, fix it in the Factory Manager’s text editor and reopen World Editor.

When devices under the same label share a face rule, the generated SFML keeps that label. Rules that apply to a subset of devices use coordinate-based labels such as `"water+10 64 -2"`. One instruction can reference multiple such labels. Duplicate names receive suffixes such as `_2`.

## Simulate transfers

Both simulation modes execute the same SFML shown in **Save Preview (保存预览)**, including preserved handwritten triggers.

- **Flow Simulation (流向模拟)** shows where an empty source could send resources and checks the resource types and filters at both ends. Conditions that need actual inventory appear as branches.
- **Inventory Simulation (库存模拟)** reads items, fluids, FE, and available Mekanism chemicals when it starts. It checks quantities, retained amounts, conditions, and round-robin behavior on an in-memory copy. Restarting takes a new snapshot. If a block interface or slot mapping across faces cannot be copied reliably, the simulation reports the source line and reason.

Timed triggers use their own tick intervals. **Redstone Pulse (红石脉冲)** simulates one rising edge. Pause freezes the animation. Colored arrows show transfer direction, and hovering over a transfer icon shows the source face, destination face, and quantity in inventory mode. The upper-left corner lists the five most recently executed SFML lines. Single-layer view shows routes on the current layer and directions to other layers.

## Build from source

Check out the branch from the table above and run the following from its root with the matching JDK. Use `gradlew.bat` on Windows or `./gradlew` on macOS and Linux.

```powershell
.\gradlew.bat build
```

The WorldView JAR is written to `build/libs/`. The project also includes server GameTests and a client test.

```powershell
.\gradlew.bat -PworldviewTests -PwithoutJei runGameTestServer
.\gradlew.bat -PworldviewClientTest runClient
```

GameTests cover Factory Manager transfers, filters at both ends, loading handwritten code, coordinate-based labels, selection scope, and trigger intervals. The client test uses a separate world under `build/client-test/` to check face selection, editing filters, saving, and reopening a disk. On 1.20.1 Forge, add `-PwithMekanism -PwithIE` to load the optional integrations for testing.

## License

WorldView source code is licensed under the Mozilla Public License 2.0 (MPL-2.0). [Full license text](LICENSE)

The Gradle Wrapper is distributed under the Apache License 2.0. [Full license text](https://www.apache.org/licenses/LICENSE-2.0)
