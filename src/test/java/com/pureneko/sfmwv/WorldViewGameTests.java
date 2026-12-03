package com.pureneko.sfmwv;

import static com.pureneko.sfmwv.Design.*;

import ca.teamdman.sfm.common.blockentity.ManagerBlockEntity;
import ca.teamdman.sfm.common.item.DiskItem;
import ca.teamdman.sfm.common.label.LabelPositionHolder;
import ca.teamdman.sfm.common.registry.registration.SFMBlocks;
import ca.teamdman.sfm.common.registry.registration.SFMItems;
import ca.teamdman.sfml.program_builder.ProgramBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.*;

@net.neoforged.fml.common.EventBusSubscriber(modid = "sfmwv")
public final class WorldViewGameTests {
    @net.neoforged.bus.api.SubscribeEvent
    public static void functions(net.neoforged.neoforge.registries.RegisterEvent event) {
        event.register(
                net.minecraft.core.registries.Registries.TEST_FUNCTION,
                registry -> {
                    registry.register(
                            net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                    "sfmwv", "overlappinglabelsandbothdirections"),
                            WorldViewGameTests::overlappingLabelsAndBothDirections);
                    registry.register(
                            net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                    "sfmwv", "groupedtriggers"),
                            WorldViewGameTests::groupedTriggers);
                    registry.register(
                            net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                    "sfmwv", "simulateinventoryandflow"),
                            WorldViewGameTests::simulateInventoryAndFlow);
                    registry.register(
                            net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                    "sfmwv", "simulateresourcebuffers"),
                            WorldViewGameTests::simulateResourceBuffers);
                    registry.register(
                            net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                    "sfmwv", "transferwithbothfacefilters"),
                            WorldViewGameTests::transferWithBothFaceFilters);
                    registry.register(
                            net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                    "sfmwv", "importandpreserve"),
                            WorldViewGameTests::importAndPreserve);
                    registry.register(
                            net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                    "sfmwv", "independentfaces"),
                            WorldViewGameTests::independentFaces);
                    registry.register(
                            net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                    "sfmwv", "layersandintervals"),
                            WorldViewGameTests::layersAndIntervals);
                    registry.register(
                            net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                    "sfmwv", "coordinategroups"),
                            WorldViewGameTests::coordinateGroups);
                });
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void instances(net.neoforged.neoforge.event.RegisterGameTestsEvent event) {
        var env =
                event.registerEnvironment(
                        net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                "sfmwv", "empty_environment"));
        for (String name :
                java.util.List.of(
                        "overlappinglabelsandbothdirections",
                        "groupedtriggers",
                        "simulateinventoryandflow",
                        "simulateresourcebuffers",
                        "transferwithbothfacefilters",
                        "importandpreserve",
                        "independentfaces",
                        "layersandintervals",
                        "coordinategroups")) {
            var id = net.minecraft.resources.Identifier.fromNamespaceAndPath("sfmwv", name);
            var data =
                    new net.minecraft.gametest.framework.TestData<>(
                            env,
                            net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                    "sfmwv", "empty"),
                            100,
                            0,
                            true);
            event.registerTest(
                    id,
                    new net.minecraft.gametest.framework.FunctionGameTestInstance(
                            net.minecraft.resources.ResourceKey.create(
                                    net.minecraft.core.registries.Registries.TEST_FUNCTION, id),
                            data));
        }
    }

    private static net.minecraft.world.level.block.entity.BlockEntity blockEntity(
            GameTestHelper test, BlockPos pos) {
        return test.getLevel().getBlockEntity(test.absolutePos(pos));
    }

    public static void overlappingLabelsAndBothDirections(GameTestHelper test) {
        String source =
                """
                every redstone pulse do
                    input minecraft:iron_ingot from machine north side
                    output to dst
                    forget
                    input from src
                    output minecraft:iron_ore to machine north side
                    forget
                    input from src
                    output minecraft:coal to alias north side
                end\
                """;
        var assignments =
                Map.of(
                        "machine",
                        Set.of(1L),
                        "alias",
                        Set.of(1L),
                        "src",
                        Set.of(2L),
                        "dst",
                        Set.of(3L));
        var editor = new ProgramEditor(source, assignments, null);
        var d = editor.design;
        var both = d.get("machine", 1, "north", ITEM);
        check(
                both.flow() == Flow.BOTH
                        && both.input().ids().equals(List.of("minecraft:iron_ingot"))
                        && both.output().ids().equals(List.of("minecraft:iron_ore")),
                "independent directions " + both + " " + editor.customCode());
        check(
                d.get("alias", 1, "north", ITEM).output().ids().equals(List.of("minecraft:coal")),
                "independent overlapping label");
        check(editor.compile(d).program().equals(source), "handwritten dual directions preserved");
        d.set(
                "machine",
                1,
                "north",
                ITEM,
                both.withFilter(
                        Flow.OUTPUT, new Filter(Mode.ALLOW, List.of("minecraft:gold_ore"))));
        var out = editor.compile(d);
        check(new ProgramBuilder(out.program()).build().isBuildSuccessful(), out.program());
        var imported = new ProgramEditor(out.program(), assignments, null).design;
        check(
                imported.get("machine", 1, "north", ITEM).flow() == Flow.BOTH
                        && imported.get("machine", 1, "north", ITEM)
                                .output()
                                .ids()
                                .equals(List.of("minecraft:gold_ore")),
                "roundtrip both");
        d.unassign("alias", 1);
        check(
                !d.labelFaces.containsKey("alias")
                        && d.get("machine", 1, "north", ITEM).input().equals(both.input()),
                "unassign only this label");
        test.succeed();
    }

    public static void groupedTriggers(GameTestHelper test) {
        String text =
                "every redstone pulse do\n"
                        + "input from src\n"
                        + "output to dst\n"
                        + "forget src\n"
                        + "input from src\n"
                        + "output to dst\n"
                        + "end\n"
                        + "every 30 ticks do\n"
                        + "input from src\n"
                        + "output to dst\n"
                        + "end";
        var editor = new ProgramEditor(text, Map.of("src", Set.of(1L), "dst", Set.of(2L)), null);
        var d = editor.design;
        check(
                d.triggers.size() == 2
                        && d.triggers.getFirst().pulse
                        && d.triggers.getFirst().steps.size() == 3,
                "independent trigger blocks");
        check(editor.compile(d).program().equals(text), "preserve untouched pulse and timer");
        d.triggers.get(1).ticks = 37;
        String changed = editor.compile(d).program();
        check(
                changed.contains("EVERY 37 TICKS DO") && changed.contains("forget src"),
                "edit only selected trigger");
        check(new ProgramBuilder(changed).build().isBuildSuccessful(), changed);
        test.succeed();
    }

    public static void simulateInventoryAndFlow(GameTestHelper test) {
        BlockPos controller = new BlockPos(1, 2, 1),
                cable = controller.east(),
                a = cable.north(),
                b = cable.south();
        test.setBlock(controller, SFMBlocks.MANAGER.get());
        test.setBlock(cable, SFMBlocks.CABLE.get());
        test.setBlock(a, Blocks.BARREL);
        test.setBlock(b, Blocks.BARREL);
        var manager = (ManagerBlockEntity) blockEntity(test, controller);
        manager.setItem(0, new ItemStack(SFMItems.DISK.get()));
        var from = (Container) blockEntity(test, a);
        var to = (Container) blockEntity(test, b);
        from.setItem(0, new ItemStack(Items.IRON_INGOT, 7));
        var labels =
                Map.of(
                        "src",
                        Set.of(test.absolutePos(a).asLong()),
                        "dst",
                        Set.of(test.absolutePos(b).asLong()));
        var scene = FactoryServer.scan(manager);
        String code =
                "every redstone pulse do\n"
                        + " if src has gt 0 iron_ingot then\n"
                        + " input 4 iron_ingot from src top side\n"
                        + " output to dst north side\n"
                        + " forget src\n"
                        + " output to dst\n"
                        + " else\n"
                        + " input dirt from src\n"
                        + " output dirt to dst\n"
                        + " end\n"
                        + "end";
        var run = new FactorySimulation("test", manager, code, labels, scene, true);
        long[] expected = {4, 3, 0};
        for (int i = 0; i < 3; i++) {
            var frame = run.advance(i + 1, true);
            check(frame.error().isEmpty(), frame.error());
            var moves = frame.lines().stream().flatMap(l -> l.moves().stream()).toList();
            check(
                    moves.stream().mapToLong(SimulationFrame.Move::amount).sum() == expected[i],
                    "virtual inventory quantity at pulse " + i + " " + frame);
            if (i < 2)
                check(
                        frame.lines().stream().noneMatch(l -> l.number() == 8 || l.number() == 9),
                        "skip unexecuted branch");
            check(
                    frame.lines().stream().noneMatch(l -> l.number() == 6 && !l.moves().isEmpty()),
                    "forget clears previous input");
        }
        check(
                from.countItem(Items.IRON_INGOT) == 7 && to.isEmpty(),
                "simulation changed real inventory");
        var aliases = new LinkedHashMap<>(labels);
        aliases.put("helper", labels.get("src"));
        aliases.put("alias", labels.get("src"));
        String shared =
                "every redstone pulse do\n"
                        + "input 1 iron_ingot from helper\n"
                        + "input 1 iron_ingot from alias\n"
                        + "output to dst\n"
                        + "end";
        for (boolean inventory : List.of(false, true)) {
            var batch =
                    new FactorySimulation(
                                    "labels",
                                    manager,
                                    shared,
                                    aliases,
                                    scene,
                                    inventory,
                                    Map.of("helper", "src"))
                            .advance(1, true);
            check(batch.error().isEmpty(), batch.error());
            var records = batch.lines().getLast().moves();
            check(
                    records.stream().allMatch(m -> m.targetLabel().equals("dst"))
                            && records.stream()
                                    .map(SimulationFrame.Move::sourceLabel)
                                    .collect(java.util.stream.Collectors.toSet())
                                    .equals(Set.of("alias", "src")),
                    "same physical route has both logical identities " + batch);
        }
        String flow =
                "every 20 ticks do\n"
                        + "input dirt from dst\n"
                        + "output dirt to src\n"
                        + "output iron_ingot to src\n"
                        + "end";
        var symbolic = new FactorySimulation("flow", manager, flow, labels, scene, false);
        check(symbolic.ready().nextTick() == 20, "timer virtual clock");
        var frame = symbolic.advance(20, false);
        check(frame.error().isEmpty(), frame.error());
        check(
                frame.lines().get(2).moves().size() == 1
                        && frame.lines()
                                .get(2)
                                .moves()
                                .getFirst()
                                .resource()
                                .equals("minecraft:dirt"),
                "empty source has a filtered route " + frame);
        check(frame.lines().get(3).moves().isEmpty(), "disjoint filters");
        var invalidSlot =
                new FactorySimulation(
                                "slot",
                                manager,
                                flow.replace("from dst", "from dst slot 800"),
                                labels,
                                scene,
                                false)
                        .advance(20, false);
        check(
                invalidSlot.error().isEmpty()
                        && invalidSlot.lines().stream().allMatch(l -> l.moves().isEmpty()),
                "flow respects inaccessible slot ranges");
        String branches =
                "every redstone pulse do\n"
                        + "if src has gt 0 dirt then\n"
                        + " input dirt from src\n"
                        + "end\n"
                        + "if not src has gt 0 dirt then\n"
                        + " output dirt to dst\n"
                        + "end\n"
                        + "end";
        var branchRun =
                new FactorySimulation("branches", manager, branches, labels, scene, false)
                        .advance(1, true);
        check(
                branchRun.error().isEmpty()
                        && branchRun.lines().stream().allMatch(l -> l.moves().isEmpty()),
                "mutually exclusive paths " + branchRun);
        for (int i = 0; i < to.getContainerSize(); i++)
            to.setItem(i, new ItemStack(Items.IRON_INGOT, 64));
        var full =
                new FactorySimulation(
                                "full",
                                manager,
                                "every redstone pulse do\ninput from src\noutput to dst\nend",
                                labels,
                                scene,
                                true)
                        .advance(1, true);
        check(
                full.error().isEmpty()
                        && full.lines().getLast().moves().isEmpty()
                        && full.lines().getLast().note().equals(SimulationFrame.Line.DESTINATION_FULL),
                "full target " + full);
        test.succeed();
    }

    public static void simulateResourceBuffers(GameTestHelper test) {
        BlockPos controller = new BlockPos(1, 2, 1),
                cable = controller.east(),
                a = cable.north(),
                b = cable.south();
        test.setBlock(controller, SFMBlocks.MANAGER.get());
        test.setBlock(cable, SFMBlocks.CABLE.get());
        var manager = (ManagerBlockEntity) blockEntity(test, controller);
        manager.setItem(0, new ItemStack(SFMItems.DISK.get()));
        var labels =
                Map.of(
                        "src",
                        Set.of(test.absolutePos(a).asLong()),
                        "dst",
                        Set.of(test.absolutePos(b).asLong()));
        var types = new ArrayList<>(List.of("sfm:fluid", "sfm:forge_energy"));
        if (net.neoforged.fml.ModList.get().isLoaded("mekanism")) types.add("sfm:chemical");
        for (String name : types) {
            test.setBlock(a, Blocks.AIR);
            test.setBlock(b, Blocks.AIR);
            test.setBlock(a, SFMBlocks.BUFFER_BLOCK.get());
            test.setBlock(b, SFMBlocks.BUFFER_BLOCK.get());
            var from =
                    ((ca.teamdman.sfm.common.blockentity.BufferBlockEntity) blockEntity(test, a))
                            .getContents();
            var to =
                    ((ca.teamdman.sfm.common.blockentity.BufferBlockEntity) blockEntity(test, b))
                            .getContents();
            var scene = FactoryServer.scan(manager);
            ca.teamdman.sfm.common.resourcetype.ResourceType type =
                    ca.teamdman.sfm.common.registry.registration.SFMResourceTypes.registry()
                            .stream()
                            .filter(t -> t.displayAsCode().equals(name))
                            .findFirst()
                            .orElseThrow();
            Object value =
                    switch (name) {
                        case "sfm:fluid" ->
                                new net.neoforged.neoforge.fluids.FluidStack(
                                        net.minecraft.world.level.material.Fluids.WATER, 800);
                        case "sfm:forge_energy" -> 800;
                        default -> ChemicalFixture.sample();
                    };
            Object cap = from.getCapability(type).unwrap();
            type.insert(cap, 0, value, false);
            var icon = to.lastUsedResource;
            String mask = "\"" + name + ":.*:.*\"";
            String code =
                    "every redstone pulse do\ninput 300 "
                            + mask
                            + " from src\noutput "
                            + mask
                            + " to dst\nend";
            var run = new FactorySimulation(name, manager, code, labels, scene, true);
            var frame = run.advance(1, true);
            check(frame.error().isEmpty(), frame.error());
            check(
                    frame.lines().getLast().moves().stream()
                                    .mapToLong(SimulationFrame.Move::amount)
                                    .sum()
                            == 300,
                    name + " transfer " + frame);
            check(
                    type.getAmount(type.getStackInSlot(cap, 0)) == 800
                            && to.isEmpty()
                            && to.lastUsedResource == icon,
                    name + " mutated real buffers");
        }
        test.succeed();
    }

    private static class ChemicalFixture {
        static Object sample() {
            var type =
                    ca.teamdman.sfm.common.registry.registration.SFMResourceTypes.registry()
                            .stream()
                            .filter(t -> t.displayAsCode().equals("sfm:chemical"))
                            .findFirst()
                            .orElseThrow();
            var chemical =
                    type.getItemFromRegistryKey(
                            net.minecraft.resources.Identifier.parse("mekanism:oxygen"));
            for (var constructor : type.getEmptyStack().getClass().getConstructors()) {
                var params = constructor.getParameterTypes();
                if (params.length == 2
                        && params[0].isInstance(chemical)
                        && params[1] == long.class) {
                    try {
                        return constructor.newInstance(chemical, 800L);
                    } catch (ReflectiveOperationException e) {
                        throw new AssertionError(e);
                    }
                }
            }
            throw new AssertionError("No chemical stack constructor");
        }
    }

    public static void transferWithBothFaceFilters(GameTestHelper test) {
        BlockPos controller = new BlockPos(1, 2, 1),
                cable = controller.east(),
                source = cable.north(),
                target = cable.south();
        test.setBlock(controller, SFMBlocks.MANAGER.get());
        test.setBlock(cable, SFMBlocks.CABLE.get());
        test.setBlock(source, Blocks.BARREL);
        test.setBlock(target, Blocks.BARREL);
        var manager = (ManagerBlockEntity) blockEntity(test, controller);
        long a = test.absolutePos(source).asLong(), b = test.absolutePos(target).asLong();
        var scene = FactoryServer.scan(manager);
        check(
                scene.get(a).editable() && scene.get(a).types().get("top").contains(ITEM),
                "barrel capability");
        check(!scene.get(test.absolutePos(cable).asLong()).editable(), "cable layout");
        var editor = new ProgramEditor("", Map.of(), null);
        var design = editor.design;
        design.labels.put("来源", Set.of(a));
        design.labels.put("仓库", Set.of(b));
        design.set(
                "来源",
                a,
                "top",
                ITEM,
                new Setting(
                        Flow.INPUT,
                        Mode.ALLOW,
                        List.of("minecraft:iron_ingot", "minecraft:gold_ingot")));
        design.set(
                "仓库",
                b,
                "north",
                ITEM,
                new Setting(Flow.OUTPUT, Mode.DENY, List.of("minecraft:gold_ingot")));
        design.autoPair(type -> 20);
        var out = editor.compile(design);
        check(new ProgramBuilder(out.program()).build().isBuildSuccessful(), out.program());
        var disk = new ItemStack(SFMItems.DISK.get());
        DiskItem.setProgram(disk, out.program());
        var labels = LabelPositionHolder.empty();
        design.labels.forEach(
                (name, points) -> points.forEach(p -> labels.add(name, BlockPos.of(p))));
        labels.save(disk);
        var input = (Container) blockEntity(test, source);
        var output = (Container) blockEntity(test, target);
        input.setItem(0, new ItemStack(Items.IRON_INGOT, 4));
        input.setItem(1, new ItemStack(Items.GOLD_INGOT));
        input.setItem(2, new ItemStack(Items.DIRT));
        manager.setItem(0, disk);
        test.succeedWhen(
                () -> {
                    test.assertTrue(output.countItem(Items.IRON_INGOT) == 4, "iron arrives");
                    test.assertTrue(
                            input.countItem(Items.GOLD_INGOT) == 1
                                    && input.countItem(Items.DIRT) == 1,
                            "both filters enforced");
                });
    }

    public static void importAndPreserve(GameTestHelper test) {
        String custom =
                "every redstone pulse do\n"
                        + "    if a has gt 0 iron_ingot then\n"
                        + "        input 1 from a\n"
                        + "        output to b\n"
                        + "    end\n"
                        + "end";
        String simple =
                "every 20 ticks do\n    -- hand annotation\n    input from a\n    output to b\nend";
        var labels = Map.of("a", Set.of(1L), "b", Set.of(2L), "c", Set.of(3L));
        String original = "name \"交换 🧱\"\r\n" + custom + "\r\n" + simple + "\r\n";
        var first = new ProgramEditor(original, labels, null);
        check(first.design.routes.size() == 1, "one editable timer");
        check(
                first.compile(first.design).program().equals(original),
                "unchanged source is byte-exact");
        var archive = new ProgramEditor.Archive(original, first.design, Map.of());
        String hand = original.replace("output to b\nend", "output to c\nend");
        var changed = new ProgramEditor(hand, labels, archive);
        check(changed.design.routes.getFirst().to().equals("c"), "read handwritten destination");
        check(
                changed.compile(changed.design).program().equals(hand),
                "custom conditional preserved");
        changed.design.set("a", 1L, "default", ITEM, Setting.NONE);
        changed.design.set("a", 1L, "west", ITEM, new Setting(Flow.INPUT, Mode.ALLOW, List.of()));
        var draft = changed.compile(changed.design);
        check(
                draft.pending().size() == 1 && draft.program().contains(custom),
                "empty whitelist is a draft");
        test.succeed();
    }

    public static void independentFaces(GameTestHelper test) {
        var editor = new ProgramEditor("", Map.of(), null);
        var d = editor.design;
        d.labels.put("sources", Set.of(1L, 2L));
        d.labels.put("target", Set.of(3L));
        d.set("sources", 1, "north", ITEM, new Setting(Flow.INPUT, Mode.ALL, List.of()));
        d.set("sources", 2, "south", ITEM, new Setting(Flow.INPUT, Mode.ALL, List.of()));
        d.set("target", 3, "top", ITEM, new Setting(Flow.OUTPUT, Mode.ALL, List.of()));
        d.autoPair(type -> 20);
        var out = editor.compile(d);
        check(out.helpers().size() == 2, "split source labels");
        var trigger = d.triggers.getFirst();
        trigger.steps.add(Step.forget(List.of("sources")));
        String forget =
                editor.compile(d)
                        .program()
                        .lines()
                        .filter(l -> l.contains("FORGET"))
                        .findFirst()
                        .orElseThrow();
        check(
                out.helpers().keySet().stream().allMatch(forget::contains),
                "scoped forget includes coordinate labels");
        trigger.steps.removeLast();
        var actual = new LinkedHashMap<>(d.labels);
        actual.putAll(out.helpers());
        var imported =
                new ProgramEditor(
                        out.program().replace("NORTH SIDE", "WEST SIDE"),
                        actual,
                        new ProgramEditor.Archive(out.program(), d, out.owners()));
        check(
                imported.design.get("sources", 1, "west", ITEM).flow() == Flow.INPUT
                        && imported.design.get("sources", 1, "north", ITEM).flow() == Flow.NONE,
                "edited generated side wins");
        check(
                imported.design.routes.size() == 1 && imported.design.labels.size() == 2,
                "helper ownership round trip");
        test.succeed();
    }

    public static void layersAndIntervals(GameTestHelper test) {
        var origin = new BlockPos(0, 70, 0);
        long a = origin.asLong(),
                b = origin.offset(1, 0, 1).asLong(),
                c = origin.above().asLong(),
                far = origin.east(8).asLong();
        var barrel =
                new Node(
                        net.minecraft.world.level.block.Block.getId(
                                Blocks.BARREL.defaultBlockState()),
                        true,
                        Map.of());
        var d = new Design();
        var scene =
                new Scene(
                        a,
                        Map.of(a, barrel, b, barrel, c, barrel, far, barrel),
                        40,
                        80,
                        "",
                        "",
                        d,
                        Map.of(),
                        "test",
                        1);
        check(contiguous(scene, a, null).equals(Set.of(a, b, c)), "diagonal continuous barrels");
        check(contiguous(scene, a, 70).equals(Set.of(a, b)), "one Y layer");
        d.labels.put("source", Set.of(a));
        d.labels.put("target", Set.of(b));
        for (String type : List.of(ITEM, "sfm:forge_energy")) {
            d.set("source", a, "north", type, new Setting(Flow.INPUT, Mode.ALL, List.of()));
            d.set("target", b, "south", type, new Setting(Flow.OUTPUT, Mode.ALL, List.of()));
        }
        d.autoPair(scene::intervalFor);
        check(d.routes.contains(new Route("source", "target", ITEM, 40)), "server item interval");
        check(
                d.routes.contains(new Route("source", "target", "sfm:forge_energy", 80)),
                "server energy interval");
        test.succeed();
    }

    public static void coordinateGroups(GameTestHelper test) {
        var editor = new ProgramEditor("", Map.of(), null);
        var d = editor.design;
        long a = new BlockPos(10, 64, -2).asLong(),
                b = new BlockPos(11, 64, -2).asLong(),
                c = new BlockPos(12, 64, -2).asLong();
        d.labels.put("水", Set.of(a, b, c));
        d.labels.put("目的地", Set.of(100L));
        d.labels.put("水+11 64 -2", Set.of(101L));
        var take = new Setting(Flow.INPUT, Mode.ALL, List.of());
        for (long p : List.of(a, b, c)) d.set("水", p, "top", ITEM, take);
        for (long p : List.of(a, b)) d.set("水", p, "west", ITEM, take);
        d.set("目的地", 100, "north", ITEM, new Setting(Flow.OUTPUT, Mode.ALL, List.of()));
        d.autoPair(t -> 20);
        var out = editor.compile(d);
        check(out.program().contains("FROM \"水\" TOP SIDE"), "shared rule uses original label");
        check(
                out.program().contains("FROM \"水+10 64 -2\", \"水+11 64 -2_2\" WEST SIDE"),
                "subset uses quoted coordinate labels, preserving user name");
        check(
                out.helpers().equals(Map.of("水+10 64 -2", Set.of(a), "水+11 64 -2_2", Set.of(b))),
                "helper membership");
        check(
                new ProgramBuilder(out.program()).build().isBuildSuccessful(),
                "SFM accepts multi-label code");
        var labels = new LinkedHashMap<>(d.labels);
        labels.putAll(out.helpers());
        String changed = out.program().replace("WEST SIDE", "EAST SIDE");
        var restored =
                new ProgramEditor(
                        changed, labels, new ProgramEditor.Archive(out.program(), d, out.owners()));
        check(
                restored.design.routes.size() == 1
                        && restored.design.get("水", b, "east", ITEM).equals(take)
                        && restored.design.get("水", c, "east", ITEM).equals(Setting.NONE),
                "multi-label manual edit imported");
        check(restored.compile(restored.design).program().equals(changed), "stable round trip");
        test.succeed();
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
