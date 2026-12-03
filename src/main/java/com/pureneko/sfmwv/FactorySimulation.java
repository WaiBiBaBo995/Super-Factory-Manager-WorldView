package com.pureneko.sfmwv;

import static com.pureneko.sfmwv.SimulationFrame.*;

import ca.teamdman.langs.*;
import ca.teamdman.sfm.common.block_network.CableNetwork;
import ca.teamdman.sfm.common.blockentity.ManagerBlockEntity;
import ca.teamdman.sfm.common.label.LabelPositionHolder;
import ca.teamdman.sfm.common.logging.TranslatableLogger;
import ca.teamdman.sfm.common.program.*;
import ca.teamdman.sfm.common.resourcetype.ResourceType;
import ca.teamdman.sfml.ast.*;

import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fluids.FluidStack;

import org.antlr.v4.runtime.*;

import java.util.*;

final class FactorySimulation {
    private record Clock(
            SFMLParser.TriggerContext source, SFMLParser.BlockContext body, Interval interval) {}

    private record Source(
            String label, Port port, ResourceLimits limits, ResourceType<?, ?, ?> type) {}

    private record Path(List<Source> inputs, Map<String, Boolean> conditions) {
        boolean hypothetical() {
            return !conditions.isEmpty();
        }

        Path assume(String key, boolean value) {
            var copy = new HashMap<>(conditions);
            copy.put(key, value);
            return new Path(inputs, Map.copyOf(copy));
        }
    }

    private static final TranslatableLogger LOGGER = new TranslatableLogger("sfmwv_preview");
    final String id;
    private final ManagerBlockEntity manager;
    private final Map<Long, Design.Node> blocks;
    private final boolean inventory;
    private final SnapshotNetwork network;
    private final Program program;
    private final ASTBuilder ast = new ASTBuilder();
    private final Map<ParserRuleContext, ASTNode> nodes = new IdentityHashMap<>();
    private final LabelPositionHolder labels = LabelPositionHolder.empty();
    private final List<Clock> clocks = new ArrayList<>();
    private final String[] sourceLines;
    private final List<Line> trace = new ArrayList<>();
    private final long worldStart;
    private final int signal;
    private int line, work;
    private long time;
    private boolean pulse, stopped;

    private final Map<String, String> owners;

    private String owner(String name) {
        return owners.getOrDefault(name, name);
    }

    FactorySimulation(
            String id,
            ManagerBlockEntity manager,
            String source,
            Map<String, Set<Long>> assignments,
            Map<Long, Design.Node> blocks,
            boolean inventory) {
        this(id, manager, source, assignments, blocks, inventory, Map.of());
    }

    FactorySimulation(
            String id,
            ManagerBlockEntity manager,
            String source,
            Map<String, Set<Long>> assignments,
            Map<Long, Design.Node> blocks,
            boolean inventory,
            Map<String, String> owners) {
        this.owners = owners;
        this.id = id;
        this.manager = manager;
        this.inventory = inventory;
        this.blocks = blocks;
        worldStart = manager.getLevel().getGameTime();
        signal = manager.getLevel().getBestNeighborSignal(manager.getBlockPos());
        sourceLines = source.split("\\R", -1);
        var parser =
                new SFMLParser(
                        new CommonTokenStream(new SFMLLexer(CharStreams.fromString(source))));
        var tree = parser.program();
        if (parser.getNumberOfSyntaxErrors() != 0) throw new EditorError("sfml_syntax");
        program = ast.visitProgram(tree);
        for (var t : tree.trigger()) {
            if (t instanceof SFMLParser.TimerTriggerContext timer)
                clocks.add(new Clock(t, timer.block(), (Interval) ast.visit(timer.interval())));
            else clocks.add(new Clock(t, ((SFMLParser.PulseTriggerContext) t).block(), null));
        }
        Set<Long> positions = new LinkedHashSet<>();
        assignments.forEach(
                (name, set) -> {
                    labels.addReferencedLabel(name);
                    for (long p : set) {
                        if (!blocks.containsKey(p)) continue;
                        labels.add(name, BlockPos.of(p));
                        positions.add(p);
                    }
                });
        network = new SnapshotNetwork(manager, positions, inventory);
    }

    private long next(Clock clock) {
        if (clock.interval == null) return Long.MAX_VALUE;
        var interval = clock.interval;
        int period = interval.ticks();
        if (period <= 0) throw new EditorError("trigger_period");
        long phase = interval.alignment() == Interval.IntervalAlignment.GLOBAL ? worldStart : 0;
        return time + 1 + Math.floorMod(interval.offset() - (phase + time + 1), period);
    }

    private long next() {
        return clocks.stream().mapToLong(this::next).min().orElse(Long.MAX_VALUE);
    }

    SimulationFrame ready() {
        return new SimulationFrame(id, time, next(), List.of(), "");
    }

    SimulationFrame advance(long tick, boolean pulse) {
        if (stopped || tick <= time || tick > next() || (!pulse && tick != next()))
            throw new EditorError("simulation_clock");
        trace.clear();
        work = 0;
        this.pulse = pulse;
        var due =
                clocks.stream().filter(c -> c.interval == null ? pulse : next(c) == tick).toList();
        time = tick;
        try {
            for (var c : due) {
                emit(c.source, List.of(), List.of(), "");
                var context =
                        new ProgramContext(program, manager, new ExecuteProgramBehaviour()) {
                            @Override
                            public CableNetwork getNetwork() {
                                return network;
                            }

                            @Override
                            public LabelPositionHolder getLabelPositionHolder() {
                                return labels;
                            }

                            @Override
                            public TranslatableLogger getLogger() {
                                return LOGGER;
                            }

                            @Override
                            public int getRedstonePulses() {
                                return pulse ? 1 : 0;
                            }
                        };
                try {
                    block(c.body, List.of(new Path(List.of(), Map.of())), context);
                } finally {
                    context.free();
                }
            }
            return new SimulationFrame(id, time, next(), List.copyOf(trace), "");
        } catch (RuntimeException ex) {
            stopped = true;
            var reason = EditorError.describe(ex, "simulation_failed");
            if (trace.isEmpty() || trace.get(trace.size() - 1).number() != line)
                trace.add(new Line(line, sourceLines[line - 1], List.of(), List.of(), ""));
            return new SimulationFrame(
                    id,
                    time,
                    Long.MAX_VALUE,
                    List.copyOf(trace),
                    EditorError.encode(EditorError.message("at_line", line, reason)));
        }
    }

    private void budget() {
        if (++work > 200000) throw new EditorError("step_budget");
    }

    private ASTNode node(ParserRuleContext ctx) {
        return nodes.computeIfAbsent(ctx, k -> (ASTNode) ast.visit(k));
    }

    private void emit(ParserRuleContext ctx, List<Move> moves, List<Port> marks, String note) {
        line = ctx.start.getLine();
        if (trace.size() >= 2048) throw new EditorError("step_lines");
        trace.add(new Line(line, sourceLines[line - 1].strip(), moves, marks, note));
    }

    private List<Path> block(SFMLParser.BlockContext b, List<Path> paths, ProgramContext context) {
        for (var s : b.statement()) {
            List<Path> next = new ArrayList<>();
            for (Path path : paths) {
                budget();
                line = s.start.getLine();
                if (s.ifStatement() != null) {
                    next.addAll(branch(s.ifStatement(), 0, path, context));
                    continue;
                }
                List<Source> inputs = new ArrayList<>(path.inputs);
                List<Port> marks = new ArrayList<>();
                List<Move> moves = List.of();
                String note = path.hypothetical() ? "simulation.conditional" : "";
                if (s.inputStatement() != null) {
                    var in = (InputStatement) node(s.inputStatement());
                    if (inventory) in.tick(context);
                    for (var entry : endpoints(in.labelAccess(), in.resourceLimits(), !inventory)) {
                        inputs.add(entry);
                        if (!marks.contains(entry.port)) marks.add(entry.port);
                    }
                } else if (s.forgetStatement() != null) {
                    var f = (ForgetStatement) node(s.forgetStatement());
                    if (inventory) f.tick(context);
                    Set<String> forgotten = new HashSet<>();
                    f.labelToForget().forEach(l -> forgotten.add(l.name()));
                    inputs.removeIf(e -> forgotten.contains(e.label));
                } else {
                    var out = (OutputStatement) node(s.outputStatement());
                    if (inventory) {
                        network.resetOutput();
                        transfer(out, context);
                        moves = List.copyOf(network.moves);
                        if (moves.isEmpty()) {
                            for (var e :
                                    endpoints(out.labelAccess(), out.resourceLimits(), false)) {
                                String f = e.port.side();
                                Direction side =
                                        switch (f) {
                                            case "default" -> null;
                                            case "top" -> Direction.UP;
                                            case "bottom" -> Direction.DOWN;
                                            default -> Direction.byName(f);
                                        };
                                if (network.isFull(
                                        e.type, e.port.pos(), side, out.labelAccess().slots()))
                                    network.full.add(e.port);
                            }
                        }
                        if (moves.isEmpty() && !network.full.isEmpty()) {
                            marks.addAll(network.full);
                            note = Line.DESTINATION_FULL;
                        }
                    } else {
                        var possible = new LinkedHashSet<Move>();
                        for (var to : endpoints(out.labelAccess(), out.resourceLimits(), true))
                            for (var from : inputs) {
                                budget();
                                if (from.type != to.type) continue;
                                Optional<String> match = intersection(from, to);
                                if (match.isPresent())
                                    possible.add(
                                            new Move(
                                                    from.port,
                                                    to.port,
                                                    to.type.displayAsCode(),
                                                    match.get(),
                                                    -1,
                                                    owner(from.label),
                                                    owner(to.label)));
                                if (possible.size() > 4096)
                                    throw new EditorError("path_limit");
                            }
                        moves = List.copyOf(possible);
                    }
                }
                emit(s, moves, marks, note);
                next.add(new Path(inputs, path.conditions));
            }
            if (next.size() > 64) throw new EditorError("branch_limit");
            paths = next;
        }
        return paths;
    }

    /** Keep SFM's evaluated slot labels with each move, including overlapping assignments. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void transfer(OutputStatement out, ProgramContext context) {
        var sources = new ArrayDeque<LimitedInputSlot>();
        for (var input : context.getInputs()) input.gatherSlots(context, sources::add);
        if (sources.isEmpty()) return;
        var targets = new ArrayDeque<LimitedOutputSlot>();
        try {
            out.gatherSlots(context, targets::add);
            for (var source : sources) {
                if (source.isDone()) continue;
                for (var it = targets.iterator(); it.hasNext(); ) {
                    var target = it.next();
                    if (target.isDone()) {
                        it.remove();
                        LimitedOutputSlotObjectPool.release(target);
                        continue;
                    }
                    network.sourceLabel = owner(source.label.name());
                    network.targetLabel = owner(target.label.name());
                    OutputStatement.moveTo(context, source, target);
                    if (source.isDone()) break;
                }
                if (targets.isEmpty()) break;
            }
        } finally {
            LimitedOutputSlotObjectPool.release(targets);
        }
    }

    private List<Path> branch(
            SFMLParser.IfStatementContext stmt, int i, Path path, ProgramContext ctx) {
        if (i >= stmt.boolexpr().size())
            return i < stmt.block().size()
                    ? block(stmt.block(i), List.of(path), ctx)
                    : List.of(path);
        var expr = stmt.boolexpr(i);
        line = expr.start.getLine();
        var unknowns = new ArrayList<String>();
        Boolean value = condition(expr, ctx, path, unknowns);
        emit(expr, List.of(), List.of(), value == null ? "simulation.inventory_branch" : "");
        return choose(stmt, i, path, ctx, value, unknowns);
    }

    private List<Path> choose(
            SFMLParser.IfStatementContext stmt,
            int i,
            Path path,
            ProgramContext ctx,
            Boolean value,
            List<String> unknowns) {
        if (value != null)
            return value
                    ? block(stmt.block(i), List.of(path), ctx)
                    : branch(stmt, i + 1, path, ctx);
        if (path.conditions.size() >= 12) throw new EditorError("unknown_conditions");
        List<Path> paths = new ArrayList<>();
        for (boolean truth : new boolean[] {true, false}) {
            budget();
            var fork = path.assume(unknowns.get(0), truth);
            var rest = new ArrayList<String>();
            Boolean evaluated = condition(stmt.boolexpr(i), ctx, fork, rest);
            paths.addAll(choose(stmt, i, fork, ctx, evaluated, rest));
            if (paths.size() > 64) throw new EditorError("branch_limit");
        }
        return paths;
    }

    private Boolean condition(
            SFMLParser.BoolexprContext expr, ProgramContext ctx, Path path, List<String> unknowns) {
        if (expr instanceof SFMLParser.BooleanHasContext) {
            if (inventory) return ((BoolExpr) node(expr)).test(ctx);
            String key = node(expr).toString();
            Boolean known = path.conditions.get(key);
            if (known == null) unknowns.add(key);
            return known;
        }
        if (expr instanceof SFMLParser.BooleanRedstoneContext) {
            var red = (BoolRedstone) node(expr);
            return red.operator().test((long) (pulse ? 15 : signal), red.number());
        }
        if (expr instanceof SFMLParser.BooleanParenContext p)
            return condition(p.boolexpr(), ctx, path, unknowns);
        if (expr instanceof SFMLParser.BooleanNegationContext n) {
            Boolean v = condition(n.boolexpr(), ctx, path, unknowns);
            return v == null ? null : !v;
        }
        boolean and = expr instanceof SFMLParser.BooleanConjunctionContext;
        if (and || expr instanceof SFMLParser.BooleanDisjunctionContext) {
            var parts = expr.getRuleContexts(SFMLParser.BoolexprContext.class);
            Boolean a = condition(parts.get(0), ctx, path, unknowns);
            if (a != null && a != and) return a;
            Boolean b = condition(parts.get(1), ctx, path, unknowns);
            if (b != null && b != and) return b;
            return a == null || b == null ? null : Boolean.valueOf(and);
        }
        return expr instanceof SFMLParser.BooleanTrueContext;
    }

    private List<Source> endpoints(LabelAccess access, ResourceLimits limits, boolean symbolic) {
        if (symbolic && access.roundRobin().isEnabled())
            throw new EditorError("round_robin");
        List<Source> result = new ArrayList<>();
        // Reading highlight coordinates must never advance the interpreter's round-robin cursor.
        for (var l : access.labels())
            if (labels.labels().containsKey(l.name()))
                for (long p : labels.labels().get(l.name())) {
                    var block = blocks.get(p);
                    if (block == null) continue;
                    for (var face : access.sides().resolve(Block.stateById(block.state())))
                        for (var type : limits.getReferencedResourceTypes()) {
                            budget();
                            if (type == null) throw new EditorError("unknown_type");
                            if (network.has(type, p, face, access.slots()))
                                result.add(
                                        new Source(
                                                l.name(),
                                                new Port(
                                                        p,
                                                        face == null
                                                                ? "default"
                                                                : FactoryServer.side(face)),
                                                limits,
                                                type));
                        }
                }
        return result;
    }

    private record Masks(ResourceLimits a, ResourceLimits b, ResourceType<?, ?, ?> type) {}

    private final Map<Masks, Optional<String>> intersections = new HashMap<>();

    private Optional<String> intersection(Source a, Source b) {
        var key = new Masks(a.limits, b.limits, a.type);
        return intersections.computeIfAbsent(
                key,
                k -> {
                    String only = null;
                    for (var id : a.type.getRegistryKeys()) {
                        budget();
                        if (!accept(a, id) || !accept(b, id)) continue;
                        if (only != null) return Optional.of("");
                        only = id.toString();
                    }
                    return Optional.ofNullable(only);
                });
    }

    private boolean accept(Source source, ResourceLocation id) {
        var type = source.type;
        var limits = source.limits;
        if (limits.exclusions().stream()
                .anyMatch(r -> r.getResourceType() == type && r.matchesResourceLocation(id)))
            return false;
        for (var rule : limits.resourceLimitList()) {
            if (rule.limit().quantity().number().value() == 0
                    || rule.resourceIds().stream()
                            .noneMatch(
                                    r ->
                                            r.getResourceType() == type
                                                    && r.matchesResourceLocation(id))) continue;
            if (rule.with().equals(With.ALWAYS_TRUE)) return true;
            Object v = type.getItemFromRegistryKey(id);
            Object sample;
            if (v instanceof net.minecraft.world.item.Item item)
                sample = new net.minecraft.world.item.ItemStack(item);
            else if (v instanceof net.minecraft.world.level.material.Fluid fluid)
                sample = new FluidStack(fluid, 1);
            else throw new EditorError("tag_sample");
            if (rule.matchesStack(sample)) return true;
        }
        return false;
    }
}
