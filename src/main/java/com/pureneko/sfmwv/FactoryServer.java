package com.pureneko.sfmwv;

import static com.pureneko.sfmwv.Design.*;

import ca.teamdman.sfm.common.block_network.CableNetworkManager;
import ca.teamdman.sfm.common.blockentity.ManagerBlockEntity;
import ca.teamdman.sfm.common.config.SFMConfig;
import ca.teamdman.sfm.common.containermenu.ManagerContainerMenu;
import ca.teamdman.sfm.common.item.DiskItem;
import ca.teamdman.sfm.common.label.LabelPositionHolder;
import ca.teamdman.sfm.common.registry.registration.SFMResourceTypes;
import ca.teamdman.sfml.ast.Program;
import ca.teamdman.sfml.program_builder.ProgramBuilder;

import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;

import java.nio.charset.StandardCharsets;
import java.util.*;

public final class FactoryServer {
    public record View(Scene scene, Map<String, Set<Long>> diskLabels) {}

    public record Save(int menu, String token, Design design) {}

    private record Session(
            ItemStack disk,
            String source,
            String archive,
            Map<String, Set<Long>> labels,
            View view,
            ProgramEditor editor) {}

    private static final Map<ServerPlayer, Session> sessions = new WeakHashMap<>();
    private static final Map<ServerPlayer, FactorySimulation> simulations = new WeakHashMap<>();
    private static final String KEY = "sfmwv_design_v1";

    static void close(net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player
                && event.getContainer() instanceof ManagerContainerMenu) {
            sessions.remove(player);
            simulations.remove(player);
        }
    }

    private static String archive(ItemStack disk) {
        return new String(
                disk.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                        .copyTag()
                        .getByteArray(KEY)
                        .orElse(new byte[0]),
                StandardCharsets.UTF_8);
    }

    private static Map<String, Set<Long>> labels(ItemStack disk) {
        Map<String, Set<Long>> labels = new TreeMap<>();
        LabelPositionHolder.from(disk)
                .labels()
                .forEach((label, set) -> labels.put(label, new TreeSet<>(set)));
        return labels;
    }

    public static String side(Direction d) {
        return switch (d) {
            case UP -> "top";
            case DOWN -> "bottom";
            default -> d.getName();
        };
    }

    static Map<Long, Node> scan(ManagerBlockEntity manager) {
        var world = Objects.requireNonNull(manager.getLevel());
        Map<Long, Node> nodes = new LinkedHashMap<>();
        var network = CableNetworkManager.getOrRegisterNetworkFromManagerPosition(manager);
        Set<Long> cables = new HashSet<>();
        network.ifPresent(n -> cables.addAll(n.getCablePositionsRaw()));
        cables.add(manager.getBlockPos().asLong());
        Set<Long> positions = new LinkedHashSet<>(cables);
        for (long cable : cables)
            for (Direction d : Direction.values())
                positions.add(BlockPos.of(cable).relative(d).asLong());
        for (long p : positions) {
            BlockPos pos = BlockPos.of(p);
            if (!world.hasChunkAt(pos)) continue;
            var state = world.getBlockState(pos);
            if (state.isAir()) continue;
            boolean editable = !cables.contains(p);
            Map<String, List<String>> sides = new TreeMap<>();
            if (editable && network.isPresent())
                for (Direction d : Direction.values()) {
                    List<String> available = new ArrayList<>();
                    for (var type : SFMResourceTypes.registry()) {
                        if (network.get()
                                .getCapability(type.capabilityKind(), pos, d, manager.logger)
                                .isPresent()) available.add(type.displayAsCode());
                    }
                    available.sort(
                            Comparator.comparing((String s) -> !ITEM.equals(s))
                                    .thenComparing(s -> s));
                    if (!available.isEmpty()) sides.put(side(d), available);
                }
            nodes.put(p, new Node(Block.getId(state), editable, sides));
        }
        return nodes;
    }

    private static Component diagnostics(String source) {
        if (source.isBlank()) return Component.empty();
        var build = new ProgramBuilder(source).build();
        var diagnostics = build.metadata().errors();
        var text = Component.empty();
        for (var diagnostic : diagnostics) {
            if (!text.getSiblings().isEmpty()) text.append("\n");
            text.append(MutableComponent.create(diagnostic));
        }
        return text;
    }

    static void handle(ServerPlayer player, String action, String json) {
        SimulationFrame.Command command = null;
        try {
            if (!(player.containerMenu instanceof ManagerContainerMenu menu)
                    || !menu.stillValid(player)
                    || player.isSpectator()
                    || !(player.level().getBlockEntity(menu.MANAGER_POSITION)
                            instanceof ManagerBlockEntity manager)
                    || manager != menu.CONTAINER
                    || !manager.stillValid(player))
                throw new EditorError("manager_closed");
            var disk = manager.getDisk();
            if (disk == null || !(disk.getItem() instanceof DiskItem))
                throw new EditorError("insert_disk");
            String source = manager.getProgramStringOrEmptyIfNull(), data = archive(disk);
            var assignments = labels(disk);
            if (action.equals("open")) {
                if (Integer.parseInt(json) != menu.containerId) return;
                var archive =
                        data.isEmpty() ? null : JSON.fromJson(data, ProgramEditor.Archive.class);
                var diagnostics = diagnostics(source);
                String errors = diagnostics.getSiblings().isEmpty() ? "" : EditorError.encode(diagnostics);
                var editor =
                        new ProgramEditor(errors.isEmpty() ? source : "", assignments, archive);
                var view =
                        new View(
                                new Scene(
                                        manager.getBlockPos().asLong(),
                                        scan(manager),
                                        Math.max(
                                                1,
                                                SFMConfig.SERVER_CONFIG
                                                        .timerTriggerMinimumIntervalInTicks.get()),
                                        Math.max(
                                                20,
                                                SFMConfig.SERVER_CONFIG
                                                        .timerTriggerMinimumIntervalInTicksWhenOnlyForgeEnergyIO
                                                        .get()),
                                        source,
                                        errors,
                                        editor.design,
                                        archive == null ? Map.of() : archive.owners(),
                                        UUID.randomUUID().toString(),
                                        menu.containerId),
                                assignments);
                simulations.remove(player);
                sessions.put(player, new Session(disk, source, data, assignments, view, editor));
                Wire.reply(player, "scene", JSON.toJson(view));
                return;
            }
            var s = sessions.get(player);
            boolean sim = !action.equals("save");
            command = sim ? JSON.fromJson(json, SimulationFrame.Command.class) : null;
            Save edit =
                    sim
                            ? new Save(command.menu(), command.token(), command.design())
                            : JSON.fromJson(json, Save.class);
            require(
                    s != null
                            && s.disk == disk
                            && edit.menu == menu.containerId
                            && s.view.scene.token().equals(edit.token)
                            && s.source.equals(source)
                            && s.archive.equals(data)
                            && s.labels.equals(assignments),
                    "disk_changed");
            require(s.view.scene.errors().isEmpty(), "fix_syntax");
            if (sim && (action.equals("advance") || action.equals("stop"))) {
                var run = simulations.get(player);
                if (run == null || !run.id.equals(command.id())) return;
                if (action.equals("stop")) simulations.remove(player);
                else {
                    var frame = run.advance(command.tick(), command.pulse());
                    if (!frame.error().isEmpty()) simulations.remove(player);
                    Wire.reply(player, "frame", JSON.toJson(frame));
                }
                return;
            }
            var current = scan(manager);
            validate(edit.design, s.view.scene, current);
            var output = s.editor.compile(edit.design);
            require(output.program().length() <= Program.MAX_PROGRAM_LENGTH, "program_too_long");
            var problem = diagnostics(output.program());
            if (!problem.getSiblings().isEmpty()) throw new EditorError(problem);
            if (sim) {
                require(
                        current.keySet().equals(s.view.scene.blocks().keySet())
                                && current.entrySet().stream()
                                        .allMatch(
                                                e ->
                                                        e.getValue().editable()
                                                                == s.view.scene
                                                                        .blocks()
                                                                        .get(e.getKey())
                                                                        .editable()),
                        "network_changed");
                require(command.id() != null && command.id().length() <= 64, "simulation_session");
                Map<String, Set<Long>> all = new LinkedHashMap<>(edit.design.labels);
                all.putAll(output.helpers());
                var run =
                        new FactorySimulation(
                                command.id(),
                                manager,
                                output.program(),
                                all,
                                current,
                                action.equals("inventory"),
                                output.owners());
                simulations.put(player, run);
                Wire.reply(player, "frame", JSON.toJson(run.ready()));
                return;
            }
            var next = disk.copy();
            var holder = LabelPositionHolder.empty();
            Map<String, Set<Long>> all = new LinkedHashMap<>(edit.design.labels);
            all.putAll(output.helpers());
            all.forEach(
                    (label, positions) -> {
                        holder.addReferencedLabel(label);
                        for (long p : positions) holder.add(label, BlockPos.of(p));
                    });
            holder.save(next);
            DiskItem.setProgram(next, output.program());
            byte[] saved =
                    JSON.toJson(
                                    new ProgramEditor.Archive(
                                            output.program(), edit.design, output.owners()))
                            .getBytes(StandardCharsets.UTF_8);
            require(saved.length < 1024 * 1024, "design_too_large");
            CustomData.update(DataComponents.CUSTOM_DATA, next, t -> t.putByteArray(KEY, saved));
            manager.setItem(0, next);
            menu.broadcastChanges();
            simulations.remove(player);
            sessions.remove(player);
            Wire.reply(player, "saved", edit.token);
        } catch (RuntimeException ex) {
            if (command != null) {
                simulations.remove(player);
                Wire.reply(
                        player,
                        "frame",
                        JSON.toJson(
                                new SimulationFrame(
                                        command.id(),
                                        0,
                                        Long.MAX_VALUE,
                                        List.of(),
                                        EditorError.encode(EditorError.describe(ex, "simulation_failed")))));
                return;
            }
            Wire.reply(player, "error", EditorError.encode(EditorError.describe(ex, "invalid_edit")));
        }
    }

    private static void require(boolean ok, String error) {
        if (!ok) throw new EditorError(error);
    }

    private static void validate(Design d, Scene original, Map<Long, Node> now) {
        require(d.labels.size() <= 4096 && d.routes.size() <= 2048, "label_route_limit");
        d.migrateRoutes();
        require(d.triggers.size() <= 2048, "trigger_limit");
        int rows = 0;
        Set<String> ids = new HashSet<>();
        for (var t : d.triggers) {
            require(t.id != null && t.id.length() <= 80 && ids.add(t.id), "duplicate_trigger");
            for (var row : t.steps) {
                require(++rows <= 4096, "route_limit");
                if (row.route() == null)
                    require(
                            row.forget() != null && d.labels.keySet().containsAll(row.forget()),
                            "forget_labels");
            }
            require(t.pulse || t.ticks >= original.minimumTicks(t), "trigger_minimum");
        }
        d.syncRoutes();
        Set<String> names = new HashSet<>(original.design().labels.keySet());
        names.addAll(d.labels.keySet());
        for (String label : names) {
            var old = original.design().labels.getOrDefault(label, Set.of());
            var next = d.labels.getOrDefault(label, Set.of());
            require(
                    original.design().labels.containsKey(label)
                            || validLabel(label) && !original.owners().containsKey(label),
                    "invalid_label");
            Set<Long> changed = new HashSet<>(old);
            changed.addAll(next);
            for (long p : changed)
                if (old.contains(p) != next.contains(p))
                    require(editable(p, original, now), "label_target");
        }
        for (var r : d.routes)
            require(
                    d.labels.containsKey(r.from())
                            && d.labels.containsKey(r.to())
                            && validId(r.type())
                            && r.ticks() > 0,
                    "invalid_route");
        var configured = new HashSet<>(d.labelFaces.keySet());
        configured.addAll(original.design().labelFaces.keySet());
        for (String label : configured) {
            var changes = d.labelFaces.getOrDefault(label, Map.of());
            var before = original.design().labelFaces.getOrDefault(label, Map.of());
            var positions = new HashSet<>(changes.keySet());
            positions.addAll(before.keySet());
            for (long p : positions) {
                var old = before.getOrDefault(p, Map.of());
                var sides = changes.getOrDefault(p, Map.of());
                require(
                        sides.isEmpty() || d.labels.getOrDefault(label, Set.of()).contains(p),
                        "unassigned_block");
                if (old.equals(sides)) continue;
                require(editable(p, original, now), "device_changed");
                for (var side : sides.entrySet())
                    for (var type : side.getValue().entrySet()) {
                        var rule = type.getValue();
                        if (original.design()
                                .get(label, p, side.getKey(), type.getKey())
                                .equals(rule)) continue;
                        require(
                                validId(type.getKey())
                                        && rule.flow() != null
                                        && java.util.stream.Stream.of(rule.input(), rule.output())
                                                .allMatch(
                                                        f ->
                                                                f != null
                                                                        && f.mode() != null
                                                                        && f.ids() != null
                                                                        && f.ids().size() <= 4096
                                                                        && f.ids().stream()
                                                                                .allMatch(
                                                                                        Design
                                                                                                ::validId)),
                                "invalid_filter");
                        require(
                                rule.flow() == Flow.NONE
                                        || now.get(p)
                                                .types()
                                                .getOrDefault(side.getKey(), List.of())
                                                .contains(type.getKey()),
                                "unsupported_face");
                    }
            }
        }
    }

    private static boolean editable(long p, Scene original, Map<Long, Node> now) {
        var a = original.blocks().get(p);
        var b = now.get(p);
        return a != null
                && b != null
                && a.editable()
                && b.editable()
                && Block.stateById(a.state()).getBlock() == Block.stateById(b.state()).getBlock();
    }
}
