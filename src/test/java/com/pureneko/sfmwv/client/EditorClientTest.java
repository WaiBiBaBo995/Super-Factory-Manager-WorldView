package com.pureneko.sfmwv.client;

import static com.pureneko.sfmwv.client.DisplayNames.ui;

import ca.teamdman.sfm.client.screen.ManagerScreen;
import ca.teamdman.sfm.common.blockentity.ManagerBlockEntity;
import ca.teamdman.sfm.common.containermenu.ManagerContainerMenu;
import ca.teamdman.sfm.common.item.DiskItem;
import ca.teamdman.sfm.common.label.LabelPositionHolder;
import ca.teamdman.sfm.common.registry.registration.*;

import com.pureneko.sfmwv.Design;

import net.minecraft.client.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

import java.nio.file.*;
import java.util.*;

/** Opt-in integrated-client check, isolated by Gradle in build/client-test. */
@EventBusSubscriber(modid = "sfmwv", value = Dist.CLIENT)
public final class EditorClientTest {
    private static final BlockPos MANAGER = new BlockPos(0, 75, 0);
    private static final BlockPos A = MANAGER.east().north(), B = MANAGER.east().south();
    private static int stage, age, diskChanges;
    private static ItemStack diskFixture;
    private static FilterScreen itemFilter;
    private static int visualStage, visualAge;
    private static double panX, panY;
    private static com.pureneko.sfmwv.Design.Setting originalFace;
    private static int filterStep, animationAge;
    private static volatile String serverResult = "";
    private static EditorScreen editor;
    private static WorldCanvas surfaces;
    private static int[] a, b;

    private static void advance() {
        stage++;
        age = 0;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) throws Exception {
        if (event.phase != TickEvent.Phase.END) return;
        if (!Boolean.getBoolean("sfmwv.clientTest") || stage < 0) return;
        var mc = Minecraft.getInstance();
        try {
            if (++age > 3600)
                throw new IllegalStateException("Timeout at " + stage + " screen=" + mc.screen);
            switch (stage) {
                case 0 -> {
                    if (mc.screen instanceof AccessibilityOnboardingScreen
                            && mc.getOverlay() == null) {
                        mc.setScreen(new TitleScreen());
                    }
                    if (!(mc.screen instanceof TitleScreen) || mc.getOverlay() != null) return;
                    advance();
                    var settings =
                            new LevelSettings(
                                    "WorldView QA",
                                    GameType.CREATIVE,
                                    false,
                                    Difficulty.PEACEFUL,
                                    true,
                                    new GameRules(),
                                    WorldDataConfiguration.DEFAULT);
                    mc.createWorldOpenFlows()
                            .createFreshLevel(
                                    "sfmwv-test-" + System.currentTimeMillis(),
                                    settings,
                                    new WorldOptions(7, false, false),
                                    r ->
                                            r.registryOrThrow(Registries.WORLD_PRESET)
                                                    .getHolderOrThrow(WorldPresets.FLAT)
                                                    .value()
                                                    .createWorldDimensions());
                }
                case 1 -> {
                    if (mc.player == null
                            || mc.level == null
                            || mc.screen != null
                            || mc.getSingleplayerServer() == null) return;
                    advance();
                    var server = mc.getSingleplayerServer();
                    server.execute(
                            () -> {
                                var player = server.getPlayerList().getPlayers().get(0);
                                var level = player.serverLevel();
                                level.setBlockAndUpdate(
                                        MANAGER.below(), Blocks.STONE.defaultBlockState());
                                level.setBlockAndUpdate(
                                        MANAGER.west().below(), Blocks.STONE.defaultBlockState());
                                player.teleportTo(-.5, 75, .5);
                                player.getInventory().setItem(9, new ItemStack(Items.IRON_INGOT));
                                player.getInventory()
                                        .setItem(10, new ItemStack(Items.WATER_BUCKET));
                                level.setBlockAndUpdate(
                                        MANAGER, SFMBlocks.MANAGER.get().defaultBlockState());
                                level.setBlockAndUpdate(
                                        MANAGER.east(), SFMBlocks.CABLE.get().defaultBlockState());
                                level.setBlockAndUpdate(
                                        MANAGER.east(2),
                                        SFMBlocks.BUFFER_BLOCK.get().defaultBlockState());
                                level.setBlockAndUpdate(A, Blocks.BARREL.defaultBlockState());
                                level.setBlockAndUpdate(B, Blocks.BARREL.defaultBlockState());
                                SurfaceClientTest.place(level, player);
                                if (ClocheClientTest.installed())
                                    ClocheClientTest.place(level, player, MANAGER.east(6));
                                var disk = new ItemStack(SFMItems.DISK.get());
                                LabelPositionHolder.empty()
                                        .addReferencedLabel("原料")
                                        .addReferencedLabel("仓库")
                                        .save(disk);
                                var manager = (ManagerBlockEntity) level.getBlockEntity(MANAGER);
                                diskFixture = disk;
                                net.minecraftforge.network.NetworkHooks.openScreen(
                                        player,
                                        manager,
                                        buf -> ManagerContainerMenu.encode(manager, buf));
                            });
                }
                case 2 -> {
                    if (mc.screen instanceof ManagerScreen manager) {
                        if (age < 6) return;
                        var opener =
                                manager.children().stream()
                                        .filter(
                                                w ->
                                                        w instanceof Button b
                                                                && b.getMessage()
                                                                        .getString()
                                                                        .equals(
                                                                                Component
                                                                                        .translatable(
                                                                                                "sfmwv.open")
                                                                                        .getString()))
                                        .map(w -> (Button) w)
                                        .findFirst()
                                        .orElseThrow();
                        boolean expect = diskChanges % 2 == 1;
                        if (opener.visible != expect || opener.active != expect) {
                            if (age > 120)
                                throw new AssertionError(
                                        "disk button visibility at " + diskChanges);
                            return;
                        }
                        if (diskChanges < 3) {
                            diskChanges++;
                            age = 0;
                            var stack = expect ? ItemStack.EMPTY : diskFixture;
                            var server = mc.getSingleplayerServer();
                            server.execute(
                                    () ->
                                            ((ManagerBlockEntity)
                                                            server.overworld()
                                                                    .getBlockEntity(MANAGER))
                                                    .setItem(0, stack));
                        } else {
                            opener.onPress();
                            advance();
                        }
                    }
                }
                case 3 -> {
                    if (!(mc.screen instanceof EditorScreen s) || age < 4) return;
                    editor = s;
                    s.mouseScrolled(10, 52, 0, 3);
                    a = point(s, A);
                    b = point(s, B);
                    var entry =
                            s.children().stream()
                                    .filter(
                                            net.minecraft.client.gui.components.EditBox.class
                                                    ::isInstance)
                                    .map(net.minecraft.client.gui.components.EditBox.class::cast)
                                    .findFirst()
                                    .orElseThrow();
                    entry.setValue("标记");
                    button(s, ui("label.add"));
                    chooseLabel("标记");
                    chooseLabel("仓库");
                    chooseLabel("原料");
                    if (s.children().stream()
                            .anyMatch(
                                    w ->
                                            w instanceof Button b
                                                    && b.getMessage().getString().equals("›")))
                        throw new AssertionError("navigation on short tag row");
                    int[] tank = point(s, MANAGER.east(2));
                    String side = "top";
                    var available =
                            s.scene.blocks().get(MANAGER.east(2).asLong()).types().get(side);
                    var firstType = available.get(0);
                    click(s, tank, 0);
                    s.mouseScrolled(tank[0], tank[1], 0, 1);
                    var wheelFace = new WorldCanvas.Hit(MANAGER.east(2).asLong(), side);
                    if (!s.candidateLines(wheelFace)
                            .get(s.candidateLines(wheelFace).size() - 1)
                            .getString()
                            .startsWith("▶ "))
                        throw new AssertionError("wheel up must wrap from first to last");
                    s.mouseScrolled(tank[0], tank[1], 0, -1);
                    if (!s.candidateLines(wheelFace).get(0).getString().startsWith("▶ "))
                        throw new AssertionError("wheel down must wrap from last to first");
                    s.mouseScrolled(tank[0], tank[1], 0, -1);
                    click(s, tank, 1);
                    if (s.design.get("原料", MANAGER.east(2).asLong(), side, available.get(1)).flow()
                                    != com.pureneko.sfmwv.Design.Flow.INPUT
                            || s.design.get("原料", MANAGER.east(2).asLong(), side, firstType).flow()
                                    != com.pureneko.sfmwv.Design.Flow.NONE)
                        throw new AssertionError("wheel before first right-click");
                    var candidates =
                            s.candidateLines(new WorldCanvas.Hit(MANAGER.east(2).asLong(), side));
                    if (candidates.size() != available.size()
                            || !candidates.get(1).getString().startsWith("▶ ")
                            || !candidates
                                    .get(0)
                                    .getString()
                                    .endsWith(EditorScreen.flowText(Design.Flow.NONE)))
                        throw new AssertionError("missing or stale tooltip choices: " + candidates);
                    chooseLabel("标记");
                    click(s, tank, 0);
                    int fluidIndex = available.indexOf("sfm:fluid");
                    for (int i = 1; i < fluidIndex; i++) s.mouseScrolled(tank[0], tank[1], 0, -1);
                    click(s, tank, 1);
                    click(s, tank, 1); // fluid output
                    int energyIndex = available.indexOf("sfm:forge_energy");
                    for (int i = fluidIndex; i < energyIndex; i++)
                        s.mouseScrolled(tank[0], tank[1], 0, -1);
                    click(s, tank, 1); // energy input
                    chooseLabel("原料");
                    click(s, a, 0);
                    click(s, a, 1);
                    chooseLabel("仓库");
                    click(s, b, 0);
                    click(s, b, 1);
                    click(s, b, 1);
                    chooseLabel("原料");
                    s.mouseClicked(a[0], a[1], 1);
                    advance();
                }
                case 4 -> {
                    if (!(mc.screen instanceof FilterScreen f)) return;
                    if (filterStep > 0) {
                        if (age < 4) return;
                        if (filterStep == 1) {
                            Screenshot.grab(
                                    mc.gameDirectory,
                                    "worldview-resource-filter.png",
                                    mc.getMainRenderTarget(),
                                    msg -> {});
                            mc.setScreen(itemFilter);
                            filterStep++;
                            age = 0;
                            return;
                        }
                        Screenshot.grab(
                                mc.gameDirectory,
                                "worldview-item-filter.png",
                                mc.getMainRenderTarget(),
                                msg -> {});
                        f.onClose();
                        chooseLabel("标记");
                        mc.getToasts().clear();
                        org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 12, 12);
                        advance();
                        return;
                    }
                    itemFilter = f;
                    int x = f.left() + (f.panelWidth() - 162) / 2 + 5,
                            y = f.top() + f.panelHeight() - 77 + 5;
                    f.mouseClicked(x, y, 0);
                    if (editor.design.sides("原料", A.asLong()).values().stream()
                            .flatMap(m -> m.values().stream())
                            .noneMatch(v -> v.input().ids().contains("minecraft:iron_ingot")))
                        throw new AssertionError(
                                "inventory ghost filter did not reach the selected face");
                    if (net.minecraftforge.fml.ModList.get().isLoaded("jei"))
                        FilterJeiTest.exercise(editor, f, MANAGER.east(2).asLong());
                    filterStep = net.minecraftforge.fml.ModList.get().isLoaded("jei") ? 1 : 2;
                    age = 0;
                }
                case 5 -> {
                    if (age < 5) return;
                    Screenshot.grab(
                            mc.gameDirectory,
                            "worldview-1.1.0.png",
                            mc.getMainRenderTarget(),
                            c -> {});
                    button(editor, ui("editor.save_preview"));
                    advance();
                }
                case 6 -> {
                    if (mc.screen instanceof ReviewScreen r) {
                        button(r, ui("review.write_disk"));
                        advance();
                    }
                }
                case 7 -> {
                    if (!(mc.screen instanceof ManagerScreen)) return;
                    advance();
                    var server = mc.getSingleplayerServer();
                    server.execute(
                            () -> {
                                var manager =
                                        (ManagerBlockEntity)
                                                server.overworld().getBlockEntity(MANAGER);
                                SurfaceClientTest.scan(server.overworld());
                                String code = DiskItem.getProgramString(manager.getDisk());
                                serverResult =
                                        manager.getProgram() != null
                                                        && code.contains("minecraft:iron_ingot")
                                                        && code.contains("仓库")
                                                ? "ok"
                                                : "disk failed: " + code;
                            });
                }
                case 8 -> {
                    if (serverResult.isEmpty()) return;
                    if (!serverResult.equals("ok")) throw new AssertionError(serverResult);
                    button(mc.screen, Component.translatable("sfmwv.open").getString());
                    advance();
                }
                case 9 -> {
                    if (!(mc.screen instanceof EditorScreen s)) return;
                    if (s.design.routes.stream()
                                    .noneMatch(
                                            r ->
                                                    r.from().equals("原料")
                                                            && r.to().equals("仓库")
                                                            && r.type().equals("sfm:item"))
                            || !s.design.labels.get("原料").contains(A.asLong()))
                        throw new AssertionError("disk reload");
                    editor = s;
                    if (!checkVisualEdits(s)) return;
                    button(s, ui("editor.wiring"));
                    var routes = (RoutesScreen) mc.screen;
                    int itemGroup =
                            java.util.stream.IntStream.range(0, s.design.triggers.size())
                                    .filter(
                                            i ->
                                                    s.design.triggers.get(i).steps.stream()
                                                            .anyMatch(
                                                                    row ->
                                                                            row.route() != null
                                                                                    && row.route()
                                                                                            .type()
                                                                                            .equals(
                                                                                                    "sfm:item")))
                                    .findFirst()
                                    .orElseThrow();
                    for (int i = 0; i < itemGroup; i++) button(routes, "›");
                    button(routes, ui("routes.timer"));
                    // A second source label shares the same physical barrel and target.
                    var design = s.design;
                    design.labels.get("标记").add(A.asLong());
                    design.set(
                            "标记",
                            A.asLong(),
                            "top",
                            "sfm:item",
                            design.get("原料", A.asLong(), "top", "sfm:item"));
                    design.triggers
                            .get(itemGroup)
                            .steps
                            .add(
                                    com.pureneko.sfmwv.Design.Step.line(
                                            new com.pureneko.sfmwv.Design.Route(
                                                    "标记", "仓库", "sfm:item", 20)));
                    design.syncRoutes();
                    button(routes, "＋ FORGET");
                    button(routes, ui("common.back"));
                    button(s, ui("simulation.flow"));
                    button(s, ui("simulation.pulse"));
                    advance();
                }
                case 10 -> {
                    var sim = simulation();
                    if (sim.stopped) throw new AssertionError(sim.status());
                    if (sim.history.isEmpty()
                            || sim.history.getLast().moves().stream()
                                            .map(
                                                    com.pureneko.sfmwv.SimulationFrame.Move
                                                            ::sourceLabel)
                                            .distinct()
                                            .count()
                                    < 2) return;
                    if (++animationAge < 6) return;
                    button(editor, "| |");
                    if (!sim.paused) throw new AssertionError("pause");
                    Screenshot.grab(
                            mc.gameDirectory,
                            "worldview-1.3.0-simulation.png",
                            mc.getMainRenderTarget(),
                            msg -> {});
                    button(editor, "▶");
                    button(editor, ui("simulation.stop"));
                    button(editor, ui("simulation.inventory"));
                    button(editor, ui("simulation.pulse"));
                    advance();
                }
                case 11 -> {
                    var sim = simulation();
                    if (sim.stopped) throw new AssertionError(sim.status());
                    if (sim.history.stream().noneMatch(l -> l.text().contains("FORGET"))) return;
                    if (sim.history.stream().noneMatch(l -> l.text().contains("OUTPUT")))
                        throw new AssertionError("missing execution trace");
                    button(editor, ui("simulation.stop"));
                    checkBatch(editor);
                    if (ClocheClientTest.installed())
                        ClocheClientTest.show(mc, editor, MANAGER.east(6));
                    advance();
                }
                case 12 -> {
                    if (age < 8) return;
                    if (ClocheClientTest.installed())
                        Screenshot.grab(
                                mc.gameDirectory,
                                "worldview-1.4.0-cloche.png",
                                mc.getMainRenderTarget(),
                                msg -> {});
                    surfaces = SurfaceClientTest.show(mc, editor);
                    advance();
                }
                case 13 -> {
                    if (age < 6) return;
                    Screenshot.grab(
                            mc.gameDirectory,
                            "worldview-1.4.1-surfaces.png",
                            mc.getMainRenderTarget(),
                            msg -> {});
                    surfaces.layer(76);
                    advance();
                }
                case 14 -> {
                    if (age < 6) return;
                    if (SurfaceClientTest.withMiner())
                        Screenshot.grab(
                                mc.gameDirectory,
                                "worldview-1.4.1-miner-layer.png",
                                mc.getMainRenderTarget(),
                                msg -> {});
                    mc.setScreen(editor);
                    org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 12, 12);
                    advance();
                }
                case 15 -> {
                    if (age < 6) return;
                    capture("editor");
                    button(editor, ui("editor.wiring"));
                    for (var child : mc.screen.children())
                        if (child instanceof Button b
                                && b.active
                                && b.getMessage().getString().startsWith("1.")) {
                            b.onPress();
                            break;
                        }
                    advance();
                }
                case 16 -> {
                    if (age < 6) return;
                    capture("routes");
                    button(mc.screen, "＋ FORGET");
                    button(mc.screen, ui("routes.choose_forget_labels"));
                    advance();
                }
                case 17 -> {
                    if (age < 6) return;
                    capture("forget");
                    button(mc.screen, ui("common.apply"));
                    button(mc.screen, ui("common.back"));
                    button(editor, ui("editor.disk_code"));
                    advance();
                }
                case 18 -> {
                    if (age < 6) return;
                    capture("code");
                    button(mc.screen, ui("common.back"));
                    button(editor, ui("editor.save_preview"));
                    advance();
                }
                case 19 -> {
                    if (age < 6) return;
                    capture("preview");
                    button(mc.screen, ui("common.back"));
                    mc.setScreen(
                            new FilterScreen(
                                    editor, A.asLong(), "top", List.of("sfm:item"), "sfm:item"));
                    advance();
                }
                case 20 -> {
                    if (age < 6) return;
                    capture("filter");
                    mc.screen.onClose();
                    mc.setScreen(
                            new FilterScreen(
                                    editor,
                                    A.asLong(),
                                    "top",
                                    List.of("sfm:item"),
                                    "sfm:item",
                                    true));
                    advance();
                }
                case 21 -> {
                    if (age < 6) return;
                    if (age == 6) capture("bulk-filter");
                    if (!ChoiceClientTest.exercise(editor, MANAGER.east(2))) return;
                    Files.writeString(
                            mc.gameDirectory.toPath().resolve("worldview-result.txt"),
                            "PASS edit / save / reopen / pulse / flow / inventory / trace / pause /"
                                + " stop / focus / label icon picking / bidirectional filters /"
                                + " shared routes / candidate list / bulk mode and filter"
                                + " commit-cancel / wheel direction / liquid surfaces and picking /"
                                + " UI capture / route dropdown search-scroll-dismiss /"
                                + " icon-priority filters"
                                    + (SurfaceClientTest.withMiner()
                                            ? " / miner proxy and slices"
                                            : ""));
                    stage = -1;
                    mc.stop();
                }
            }
        } catch (Throwable e) {
            Files.writeString(
                    mc.gameDirectory.toPath().resolve("worldview-result.txt"),
                    "FAIL stage " + stage + ": " + e);
            stage = -1;
            mc.stop();
            throw e;
        }
    }

    private static void capture(String name) {
        var mc = Minecraft.getInstance();
        Screenshot.grab(
                mc.gameDirectory,
                "worldview-1.5.1-" + name + ".png",
                mc.getMainRenderTarget(),
                msg -> {});
    }

    private static void checkBatch(EditorScreen s) throws Exception {
        String label = "原料", side = "top", type = "sfm:item";
        chooseLabel(label);
        var d = s.design;
        long first = A.asLong(), second = B.asLong(), missing = A.above(7).asLong();
        var members = d.labels.get(label);
        members.clear();
        members.addAll(List.of(first, second, missing, MANAGER.asLong()));
        var iron = new Design.Filter(Design.Mode.ALLOW, List.of("minecraft:iron_ingot"));
        var gold = new Design.Filter(Design.Mode.DENY, List.of("minecraft:gold_ingot"));
        d.set(label, first, side, type, new Design.Setting(Design.Flow.OUTPUT, iron, gold));
        d.set(label, second, side, type, new Design.Setting(Design.Flow.NONE, gold, iron));
        var other = d.get("仓库", second, side, type);
        var canvasField = EditorScreen.class.getDeclaredField("canvas");
        canvasField.setAccessible(true);
        var canvas = (WorldCanvas) canvasField.get(s);
        canvas.layer(A.getY());
        int[] pt = point(s, A);
        var ctrl = EditorScreen.class.getDeclaredField("batch");
        ctrl.setAccessible(true);
        s.mouseClicked(pt[0], pt[1], 1);
        ctrl.setBoolean(s, true);
        s.mouseReleased(pt[0], pt[1], 1);
        if (!d.get(label, second, side, type)
                        .equals(new Design.Setting(Design.Flow.BOTH, gold, iron))
                || !d.get(label, first, side, type)
                        .equals(new Design.Setting(Design.Flow.BOTH, iron, gold))
                || !d.get(label, missing, side, type).equals(Design.Setting.NONE))
            throw new AssertionError(
                    "batch mode must follow anchor and preserve each target's filters");
        s.mouseClicked(pt[0], pt[1], 1);
        ctrl.setBoolean(s, true);
        var timer = EditorScreen.class.getDeclaredField("pressedAt");
        timer.setAccessible(true);
        timer.setLong(s, net.minecraft.Util.getMillis() - 500);
        s.tick();
        var bulk = (FilterScreen) Minecraft.getInstance().screen;
        bulk.mouseReleased(pt[0], pt[1], 1);
        button(bulk, ui("filter.apply_count", 1));
        button(bulk, ui("filter.insertion"));
        bulk.addGhost(new ItemStack(Items.DIAMOND));
        bulk.onClose();
        if (!other.equals(d.get("仓库", second, side, type))
                || !d.get(label, second, side, type)
                        .equals(new Design.Setting(Design.Flow.BOTH, iron, iron))
                || !d.get(label, first, side, type)
                        .equals(new Design.Setting(Design.Flow.BOTH, iron, gold)))
            throw new AssertionError("bulk direction, commit or cancel");
    }

    private static boolean checkVisualEdits(EditorScreen s) throws Exception {
        var field = EditorScreen.class.getDeclaredField("canvas");
        field.setAccessible(true);
        var canvas = (WorldCanvas) field.get(s);
        var hit = new WorldCanvas.Hit(A.asLong(), "top");
        var d = s.design;
        if (visualStage == 0) {
            int[] pt = point(s, A);
            chooseLabel("标记");
            click(s, pt, 1);
            if (!d.get("标记", A.asLong(), "top", "sfm:item")
                    .equals(com.pureneko.sfmwv.Design.Setting.NONE))
                throw new AssertionError("unassigned right click");
            click(s, pt, 0);
            click(s, pt, 0);
            if (!Objects.equals(canvas.focus, A.asLong())
                    || d.labels.get("标记").contains(A.asLong()))
                throw new AssertionError("double click assigned a label");
            visualStage++;
            return false;
        }
        if (++visualAge < 4) return false;
        visualAge = 0;
        if (visualStage == 1) {
            Screenshot.grab(
                    Minecraft.getInstance().gameDirectory,
                    "worldview-1.3.0-focus.png",
                    Minecraft.getInstance().getMainRenderTarget(),
                    msg -> {});
            int[] blank = {7, 50};
            click(s, blank, 0);
            click(s, blank, 0);
            if (canvas.focus != null)
                throw new AssertionError("double click background did not cancel");
            int[] pt = point(s, A);
            click(s, pt, 0);
            click(s, pt, 1);
            click(s, pt, 1);
            chooseLabel("原料");
            originalFace = d.get("原料", A.asLong(), "top", "sfm:item");
            click(s, pt, 1);
            button(s, ui("editor.all_configs"));
            canvas.updateMarkers(d, "原料", true);
            var marks = canvas.marks(hit);
            if (marks.size() != 2
                    || marks.stream()
                            .anyMatch(
                                    m ->
                                            m.setting().flow()
                                                    != com.pureneko.sfmwv.Design.Flow.OUTPUT))
                throw new AssertionError("two output icons: " + marks);
            canvas.updateMarkers(d, "原料", false);
            if (canvas.marks(hit).size() != 1) throw new AssertionError("selected label leaked");
            canvas.updateMarkers(d, "原料", true);
            canvas.zoom(5);
            var center = canvas.screen(net.minecraft.world.phys.Vec3.atCenterOf(A).add(0, .5, 0));
            panX = (s.width - 70) * .5 - center.x();
            panY = (s.height + 12) * .5 - center.y();
            canvas.drag(panX, panY, true);
            visualStage++;
            return false;
        }
        Set<String> picked = new HashSet<>();
        for (int y = 48; y < s.height - 36; y++)
            for (int x = 5; x < s.width - 72; x++)
                if (hit.equals(canvas.hit(x, y))) {
                    var icon = canvas.iconAt(hit, x, y);
                    if (icon != null) picked.add(icon.label());
                }

        Screenshot.grab(
                Minecraft.getInstance().gameDirectory,
                "worldview-1.3.0-labels.png",
                Minecraft.getInstance().getMainRenderTarget(),
                msg -> {});
        if (!picked.equals(Set.of("原料", "标记")))
            throw new AssertionError("individual icon picking " + picked);
        int[] pt = point(s, A);
        click(s, pt, 1);
        var setting = d.get("原料", A.asLong(), "top", "sfm:item");
        if (setting.flow() != com.pureneko.sfmwv.Design.Flow.BOTH)
            throw new AssertionError("both mode");
        var filter = new FilterScreen(s, A.asLong(), "top", List.of("sfm:item"), "sfm:item");
        Minecraft.getInstance().setScreen(filter);
        button(filter, ui("filter.insertion"));
        filter.addGhost(new ItemStack(Items.GOLD_INGOT));
        filter.onClose();
        var edited = d.get("原料", A.asLong(), "top", "sfm:item");
        if (!edited.input().equals(originalFace.input())
                || !edited.output().ids().contains("minecraft:gold_ingot"))
            throw new AssertionError("two independent filters");
        d.set("原料", A.asLong(), "top", "sfm:item", originalFace);
        d.unassign("标记", A.asLong());
        canvas.drag(-panX, -panY, true);
        canvas.zoom(-5);
        button(s, ui("editor.all_configs_active"));
        return true;
    }

    private static SimulationOverlay simulation() throws ReflectiveOperationException {
        var field = EditorScreen.class.getDeclaredField("simulation");
        field.setAccessible(true);
        return (SimulationOverlay) field.get(editor);
    }

    private static void chooseLabel(String name) {
        for (var w : editor.children())
            if (w instanceof Button b && b.getMessage().getString().equals(name)) {
                if (b.active) b.onPress();
                return;
            }
        throw new AssertionError(name);
    }

    private static void button(Screen s, String text) {
        for (var w : s.children())
            if (w instanceof Button b && b.active && b.getMessage().getString().equals(text)) {
                b.onPress();
                return;
            }
        throw new AssertionError("missing button: " + text);
    }

    private static int[] point(EditorScreen s, BlockPos pos) throws Exception {
        var field = EditorScreen.class.getDeclaredField("canvas");
        field.setAccessible(true);
        var canvas = (WorldCanvas) field.get(s);
        for (int y = 48; y < s.height - 36; y++)
            for (int x = 5; x < s.width - 72; x++) {
                var h = canvas.hit(x, y);
                if (h != null && h.pos() == pos.asLong() && h.side().equals("top"))
                    return new int[] {x, y};
            }
        throw new AssertionError("target is invisible " + pos);
    }

    private static void click(Screen s, int[] pt, int button) {
        s.mouseClicked(pt[0], pt[1], button);
        s.mouseReleased(pt[0], pt[1], button);
    }
}
