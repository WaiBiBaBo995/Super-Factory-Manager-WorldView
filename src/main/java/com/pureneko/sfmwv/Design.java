package com.pureneko.sfmwv;

import com.google.gson.Gson;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

public final class Design {
    public static final Gson JSON = new Gson();
    public static final String ITEM = "sfm:item";
    public transient long faceRevision;
    public Map<String, Set<Long>> labels = new LinkedHashMap<>();
    public Map<String, Map<Long, Map<String, Map<String, Setting>>>> labelFaces =
            new LinkedHashMap<>();
    public List<Route> routes = new ArrayList<>();
    public List<Trigger> triggers = new ArrayList<>();

    public static final class Trigger {
        public String id = UUID.randomUUID().toString();
        public int ticks = 20;
        public boolean pulse;
        public List<Step> steps = new ArrayList<>();
    }

    public record Step(Route route, List<String> forget) {
        public static Step line(Route route) {
            return new Step(route, List.of());
        }

        public static Step forget(List<String> names) {
            return new Step(null, List.copyOf(names));
        }
    }

    public void addTrigger(Route route) {
        Trigger t = new Trigger();
        t.ticks = route.ticks;
        t.steps.add(Step.line(route));
        triggers.add(t);
        routes.add(route);
    }

    void migrateRoutes() {
        if (triggers.isEmpty() && !routes.isEmpty()) {
            List<Route> old = List.copyOf(routes);
            routes.clear();
            old.forEach(this::addTrigger);
        }
    }

    public void syncRoutes() {
        routes.clear();
        for (var t : triggers)
            for (var step : t.steps) if (step.route != null) routes.add(step.route);
    }

    public Set<Route> dismissedSuggestions = new LinkedHashSet<>();

    public enum Flow {
        NONE,
        INPUT,
        OUTPUT,
        BOTH;

        public boolean includes(Flow direction) {
            return this == direction || this == BOTH;
        }
    }

    public enum Mode {
        ALL,
        ALLOW,
        DENY
    }

    public record Filter(Mode mode, List<String> ids) {
        public static final Filter ALL = new Filter(Mode.ALL, List.of());

        public boolean active() {
            return mode != Mode.ALLOW || !ids.isEmpty();
        }
    }

    public record Setting(Flow flow, Filter input, Filter output) {
        public static final Setting NONE = new Setting(Flow.NONE, Filter.ALL, Filter.ALL);

        public Setting(Flow flow, Mode mode, List<String> ids) {
            this(
                    flow,
                    flow == Flow.INPUT ? new Filter(mode, List.copyOf(ids)) : Filter.ALL,
                    flow == Flow.OUTPUT ? new Filter(mode, List.copyOf(ids)) : Filter.ALL);
        }

        public Filter filter(Flow direction) {
            return direction == Flow.OUTPUT ? output : input;
        }

        public Setting withFlow(Flow next) {
            return new Setting(next, input, output);
        }

        public Setting withFilter(Flow direction, Filter f) {
            return direction == Flow.OUTPUT
                    ? new Setting(flow, input, f)
                    : new Setting(flow, f, output);
        }

        public Setting merge(Setting one) {
            Flow direction = one.flow;
            return withFilter(direction, one.filter(direction))
                    .withFlow(flow == Flow.NONE || flow == direction ? direction : Flow.BOTH);
        }
    }

    public record Route(String from, String to, String type, int ticks) {}

    public record Node(int state, boolean editable, Map<String, List<String>> types) {}

    public record Scene(
            long manager,
            Map<Long, Node> blocks,
            int interval,
            int energyInterval,
            String program,
            String errors,
            Design design,
            Map<String, String> owners,
            String token,
            int menu) {
        public boolean supports(long pos, String side, String type) {
            var node = blocks.get(pos);
            return node != null
                    && node.editable()
                    && node.types().getOrDefault(side, List.of()).contains(type);
        }

        public int intervalFor(String type) {
            return energyType(type) ? energyInterval : interval;
        }

        private static boolean energyType(String type) {
            return "sfm:forge_energy".equals(type) || "sfm:mekanism_energy".equals(type);
        }

        public int minimumTicks(Trigger trigger) {
            return trigger.steps.stream()
                            .map(Step::route)
                            .filter(Objects::nonNull)
                            .allMatch(r -> energyType(r.type()))
                    ? energyInterval
                    : interval;
        }
    }

    public Map<String, Map<String, Setting>> sides(String label, long pos) {
        return labelFaces.getOrDefault(label, Map.of()).getOrDefault(pos, Map.of());
    }

    public Setting get(String label, long pos, String face, String type) {
        return sides(label, pos).getOrDefault(face, Map.of()).getOrDefault(type, Setting.NONE);
    }

    public void set(String label, long pos, String face, String type, Setting setting) {
        faceRevision++;
        var positions = labelFaces.computeIfAbsent(label, k -> new LinkedHashMap<>());
        var sides = positions.computeIfAbsent(pos, k -> new TreeMap<>());
        var types = sides.computeIfAbsent(face, k -> new TreeMap<>());
        if (setting.equals(Setting.NONE)) types.remove(type);
        else types.put(type, setting);
        if (types.isEmpty()) sides.remove(face);
        if (sides.isEmpty()) positions.remove(pos);
        if (positions.isEmpty()) labelFaces.remove(label);
    }

    public void unassign(String label, long pos) {
        faceRevision++;
        labels.get(label).remove(pos);
        var positions = labelFaces.get(label);
        if (positions != null) {
            positions.remove(pos);
            if (positions.isEmpty()) labelFaces.remove(label);
        }
    }

    public static boolean validLabel(String name) {
        return name != null
                && !name.isBlank()
                && name.length() <= 120
                && name.chars().noneMatch(c -> c < 32 || c == '"' || c == '\\');
    }

    public static boolean validId(String id) {
        return id != null
                && id.length() <= 256
                && id.indexOf(':') > 0
                && ResourceLocation.tryParse(id) != null;
    }

    public List<String> types() {
        var types = new TreeSet<String>();
        types.add(ITEM);
        labelFaces
                .values()
                .forEach(
                        positions ->
                                positions
                                        .values()
                                        .forEach(
                                                s ->
                                                        s.values()
                                                                .forEach(
                                                                        f ->
                                                                                types.addAll(
                                                                                        f
                                                                                                .keySet()))));
        routes.forEach(r -> types.add(r.type));
        return List.copyOf(types);
    }

    public Set<String> endpoints(String type, Flow flow) {
        var result = new LinkedHashSet<String>();
        labels.forEach(
                (label, positions) -> {
                    if (positions.stream()
                            .anyMatch(
                                    p ->
                                            sides(label, p).values().stream()
                                                    .anyMatch(
                                                            f ->
                                                                    f.getOrDefault(
                                                                                    type,
                                                                                    Setting.NONE)
                                                                            .flow
                                                                            .includes(flow))))
                        result.add(label);
                });
        return result;
    }

    public void autoPair(java.util.function.ToIntFunction<String> intervalFor) {
        for (String type : types()) {
            var inputs = endpoints(type, Flow.INPUT);
            var outputs = endpoints(type, Flow.OUTPUT);
            if (inputs.size() == 1 && outputs.size() == 1) {
                var route =
                        new Route(
                                inputs.iterator().next(),
                                outputs.iterator().next(),
                                type,
                                intervalFor.applyAsInt(type));
                boolean exists =
                        routes.stream()
                                .anyMatch(
                                        r ->
                                                r.type.equals(type)
                                                        && r.from.equals(route.from)
                                                        && r.to.equals(route.to));
                if (!route.from.equals(route.to)
                        && !exists
                        && !dismissedSuggestions.contains(route)) addTrigger(route);
            }
        }
    }

    public static Set<Long> contiguous(Scene scene, long start, Integer layer) {
        var todo = new ArrayDeque<Long>();
        var found = new LinkedHashSet<Long>();
        todo.add(start);
        var block =
                net.minecraft.world.level.block.Block.stateById(scene.blocks.get(start).state)
                        .getBlock();
        while (!todo.isEmpty()) {
            long current = todo.removeFirst();
            if (!found.add(current)) continue;
            BlockPos p = BlockPos.of(current);
            for (int x = -1; x <= 1; x++)
                for (int y = -1; y <= 1; y++)
                    for (int z = -1; z <= 1; z++) {
                        if (layer != null && p.getY() + y != layer) continue;
                        long next = p.offset(x, y, z).asLong();
                        Node candidate = scene.blocks.get(next);
                        if (candidate != null
                                && candidate.editable
                                && !found.contains(next)
                                && net.minecraft.world.level.block.Block.stateById(candidate.state)
                                                .getBlock()
                                        == block) todo.add(next);
                    }
        }
        return found;
    }
}
