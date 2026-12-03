# Super Factory Manager WorldView

[简体中文](README.md) · **English**

This branch targets Minecraft 26.1.2 NeoForge. WorldView 1.0.0 uses mod ID `sfmwv` and package `com.pureneko.sfmwv`. Install the matching WorldView and official SFM 4.34.0 JARs on both the client and server. The development environment uses NeoForge 26.1.2.130 and JDK 25. [Official SFM download](https://modrinth.com/mod/super-factory-manager/version/tAxE7U7F)

The optional integration dependencies used in development are JEI 29.54.0.123 and MezzConfig 0.7.1.

This branch has been tested with JEI, vanilla items and fluids, energy interfaces, and world rendering. Mekanism and Immersive Engineering still need in-game verification on this version. The 1.20.1 Forge branch has been tested with all three integrations and with the optional mods absent.

## Interface

World Editor, Wiring, Forget Labels, Disk Code, and Save Preview use the SFM Factory Manager’s light-gray panels and buttons. The world canvas has a dark-gray background and an inset border. Single-device and batch filters use vanilla container panels, inset lists, and inventory slots. Selected factory labels, direction tabs, wiring entries, and code tabs use dark inset backgrounds and light text. The panels use SFM and Minecraft textures directly.

## Open a factory

Insert a program disk into the Factory Manager to reveal the **World Editor** button on the left. Removing the disk hides the button. The canvas shows the manager, connected SFM cables, and blocks in loaded chunks that touch the network. Enter a name at the top to create a label, then select it to start editing.

| Control | Effect |
| --- | --- |
| Left-click | Assign the current label to a device |
| Double left-click | Focus a block and dim the surroundings. Rotate with the middle mouse button to configure the back face. Double-click elsewhere to clear focus |
| Ctrl + left-click | Label a connected group of matching blocks next to cables, including diagonal neighbors |
| Hold left-click and drag | Preview visible devices within the selection box. Release to label them |
| Hold Shift while labeling | Remove the current label and its face settings from the block |
| Right-click a device face | Cycle the current resource through Input (extract), Output (insert), Input/Output, and None |
| Scroll over a face with multiple resource types | Scroll up or down to select the previous or next resource. The list wraps |
| Ctrl + tap right-click | Apply the clicked face’s new mode to all devices under the current label that support the resource on the same side, including devices on other Y layers |
| Ctrl + hold right-click | Open the batch filter editor using the clicked face as a template. Check the eligible, different, and skipped counts, then click **Apply to N Blocks (应用到 N 个方块)** |
| Hold right-click | Edit the filters for the current resource type on that face |
| Middle-drag / Shift + middle-drag | Rotate / pan |
| Scroll over empty space / Ctrl + scroll | Zoom |
| Y-layer controls on the right | Show all layers or one layer. A single layer limits picking, expanded selection, and box selection |

Once a label is selected, face markers rotate with the view. Red indicates extraction, blue indicates insertion, and purple indicates both. Hold right-click on a bidirectional face to edit its two sets of filters. The canvas shows markers for the current label by default. **All Configurations (全部配置)** shows markers for each label side by side on the same face. Hover over a marker for its label and filter summary, or over an unmarked part of the face for the configuration list. Edits apply to the label selected at the top.

Hover over a face of a labeled device to see candidate resources and their modes. ▶ marks the resource selected with the scroll wheel. Use Shift + scroll to read longer tooltips. Immersive Engineering’s Garden Cloche uses its three-part model. You can pick faces at the actual positions of the parts connected to cables. Mekanism’s Digital Miner displays its full body even when only a port on its boundary is connected. Labels and resource settings use the coordinates of the cable connection. Inspect a single Y layer to see the machine’s cross-section and ports.

The canvas shows water, lava, and modded fluids within the scan range, including flowing surfaces and waterlogged blocks. You can select and label fluid surfaces directly. For a waterlogged block, edit the host block at its position. Available input and output resource types depend on the capabilities SFM detects on each face.

When you hold right-click over a marker, the filter editor uses the resource type under the cursor at the start of the click. Ctrl + hold right-click follows the same rule. With no marker under the cursor, the filter uses the resource selected with the scroll wheel. A right-click tap always cycles the mode of that scroll-selected resource. In **All Configurations (全部配置)**, markers for other labels provide the resource type for the editor. Both the edit target and batch scope still follow the selected label. Add that label to a device before editing it.

While a filter is open, the world canvas remains visible as a still background. The batch editor applies input and output filters separately and includes bidirectional devices for the matching direction. Closing the editor discards unapplied changes. You can preview applied edits in World Editor and write them to the disk.

Filters offer no filter, an allowlist, or a denylist. The list displays resource icons and registry IDs, with names and full IDs on hover. Selecting a water bucket from the inventory adds the bucket on the item tab and water on the fluid tab. Dragging from JEI copies the resource entry. Mekanism chemicals and other mappable resources use SFM’s registered resource types. Both source and destination filters apply to a transfer.

## Wiring and the program disk

In **Wiring (配线)**, add a timed trigger group with a tick interval or a redstone-pulse group. The **From (从)**, **To (到)**, and **Type (类型)** buttons open single-choice lists with search by name or resource ID, independent scrolling, and arrow-key navigation. Enter confirms the selected option. The current option has a dark highlight. Selecting an option, clicking outside the list, or pressing Esc closes the list.

Each trigger group runs independently. Select a source, a destination, and a resource type to add a route. Move routes up or down within the group, or send them to the previous or next group. `FORGET` clears all sources already recorded within the current group. Select specific labels to clear only their sources. If a resource type has exactly one candidate source and one candidate destination, WorldView pairs them automatically. **Save Preview (保存预览)** shows the pending SFML and unfinished routes. Click **Write to Disk (写入磁盘)** to save. Unfinished configurations are saved with the disk for later editing.

Opening a disk reads its current SFML. Timed and redstone transfer sections that can be expressed in routes and `FORGET` statements become editable configurations. Sections with conditions, limits, slot rules, round-robin routing, or other rules beyond face settings are preserved verbatim under **Disk Code (磁盘代码) → Custom Code (自定义代码)**. If SFM reports a syntax error, fix it in the Factory Manager’s text editor and reopen World Editor.

If devices with the same label share a face rule, the generated SFML uses the original label. Rules that apply to a subset use coordinate-based labels such as `"water+10 64 -2"`. One instruction can list multiple coordinate labels. Duplicate names receive suffixes such as `_2`.

## Simulate transfers

**Flow Simulation (流向模拟)** and **Inventory Simulation (库存模拟)** both execute the SFML shown in Save Preview, including handwritten trigger sections on the disk. Flow mode shows where empty sources could send resources and checks the resource types and filters at both ends. Inventory mode takes a snapshot of items, fluids, FE, and installed Mekanism chemicals. It then evaluates SFM’s quantity, retained amount, and condition rules on an in-memory copy. Click **Stop (停止)** to resume editing. Starting again takes a fresh snapshot.

Timed triggers use their own tick intervals. **Redstone Pulse (红石脉冲)** simulates one rising edge. Pause freezes the animation. The upper-left corner shows the five most recently executed lines and highlights the current line in bright green. Transfer icons move at a steady speed along colored lines with directional arrows. Colors distinguish the source label and face, destination label and face, and resource type. Routes that share a cable segment are offset for readability. All batches from the same output statement depart together. Execution advances when the last batch arrives. Hover over a transfer icon to see its source face, destination face, and quantity in inventory mode. Single-layer view shows routes on the selected layer and directions to other layers.

If an inventory interface or slot mapping across faces cannot be copied reliably, inventory mode reports the source line and reason. In flow mode, conditions that need actual inventory appear as branches. Use inventory mode to verify the round-robin cursor.

## Build and verify

From this branch’s project root, run the following with JDK 25. Use `gradlew.bat` on Windows or `./gradlew` on macOS and Linux.

```powershell
.\gradlew.bat build
.\gradlew.bat -PworldviewTests -PwithoutJei runGameTestServer
.\gradlew.bat -PworldviewClientTest runClient
```

The built JAR is written to `build/libs/`. Server GameTests and the client test cover labels, face filters, loading handwritten code, simulation, and disk saves. The client test uses a separate world under `build/client-test/`.

## License

WorldView source code is licensed under the Mozilla Public License 2.0 (MPL-2.0). [Full license text](LICENSE)

The Gradle Wrapper is distributed under the Apache License 2.0. [Full license text](https://www.apache.org/licenses/LICENSE-2.0)
