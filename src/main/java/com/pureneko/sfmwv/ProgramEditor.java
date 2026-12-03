package com.pureneko.sfmwv;

import static com.pureneko.sfmwv.Design.*;

import ca.teamdman.langs.SFMLLexer;
import ca.teamdman.langs.SFMLParser;
import ca.teamdman.sfml.ast.ASTBuilder;
import ca.teamdman.sfml.ast.ResourceIdentifier;

import net.minecraft.core.BlockPos;

import org.antlr.v4.runtime.*;

import java.util.*;

/** Source spans let a visual edit replace one timer without serializing unrelated SFML. */
public final class ProgramEditor {
    public record Span(int start, int end, String id) {}

    public record Archive(String program, Design design, Map<String, String> owners, int version) {
        public Archive(String program, Design design, Map<String, String> owners) {
            this(program, design, owners, 2);
        }
    }

    public record Output(
            String program,
            Map<String, Set<Long>> helpers,
            Map<String, String> owners,
            List<Route> pending) {}

    private record End(String label, String side, String type, Setting setting) {}

    private record Group(String side, Filter setting) {}

    private final String source;
    private final List<Span> slots = new ArrayList<>();
    private final Map<String, String> baseline = new HashMap<>();
    private final Map<String, String> previousOwners;
    private final Map<String, Set<Long>> diskLabels;
    private final Set<String> referenced = new HashSet<>();
    public final Design design;

    public ProgramEditor(String source, Map<String, Set<Long>> diskLabels, Archive archive) {
        this.source = source;
        this.diskLabels = diskLabels;
        previousOwners = archive == null ? Map.of() : archive.owners;
        Design parsed = new Design();
        diskLabels.forEach(
                (k, v) -> {
                    if (!previousOwners.containsKey(k))
                        parsed.labels.put(k, new LinkedHashSet<>(v));
                });
        var lexer = new SFMLLexer(CharStreams.fromString(source));
        var parser = new SFMLParser(new CommonTokenStream(lexer));
        lexer.removeErrorListeners();
        parser.removeErrorListeners();
        var tree = parser.program();
        if (parser.getNumberOfSyntaxErrors() == 0) {
            for (var t : tree.trigger()) {
                var ends = new ArrayList<End>();
                Trigger trigger = readTrigger(t, ends);
                if (trigger == null) continue;
                var proposed = new Design();
                boolean conflict = false;
                for (var end : ends)
                    for (long pos : diskLabels.getOrDefault(end.label, Set.of())) {
                        var existing = parsed.get(owner(end.label), pos, end.side, end.type);
                        var sameTimer = proposed.get(owner(end.label), pos, end.side, end.type);
                        if (differentRule(existing, end.setting)
                                || differentRule(sameTimer, end.setting)) conflict = true;
                        proposed.set(
                                owner(end.label),
                                pos,
                                end.side,
                                end.type,
                                sameTimer.merge(end.setting));
                    }
                if (conflict) continue;
                parsed.triggers.add(trigger);
                parsed.syncRoutes();
                for (End e : ends) {
                    parsed.labels.computeIfAbsent(owner(e.label), k -> new LinkedHashSet<>());
                    for (long pos : diskLabels.getOrDefault(e.label, Set.of()))
                        parsed.set(
                                owner(e.label),
                                pos,
                                e.side,
                                e.type,
                                parsed.get(owner(e.label), pos, e.side, e.type).merge(e.setting));
                }
                int start = source.offsetByCodePoints(0, t.start.getStartIndex());
                int stop = source.offsetByCodePoints(0, t.stop.getStopIndex() + 1);
                slots.add(new Span(start, stop, trigger.id));
            }
            collectLabels(tree);
            referenced.forEach(
                    k -> parsed.labels.computeIfAbsent(owner(k), unused -> new LinkedHashSet<>()));
        }
        if (archive != null && archive.version == 2 && archive.program.equals(source)) {
            Design restored = copy(archive.design);
            restored.migrateRoutes();
            restored.labels.replaceAll(
                    (k, v) -> new LinkedHashSet<>(diskLabels.getOrDefault(k, Set.of())));
            parsed.labels.forEach(restored.labels::put);
            restored.labelFaces.forEach(
                    (label, positions) ->
                            positions
                                    .keySet()
                                    .retainAll(restored.labels.getOrDefault(label, Set.of())));
            design = restored;
        } else {
            design = parsed;
            if (archive != null && archive.version == 2) restoreDrafts(archive);
        }
        var claimed = new HashSet<String>();
        for (int i = 0; i < slots.size(); i++) {
            Span span = slots.get(i);
            Trigger parsedTrigger = parsed.triggers.get(i);
            Trigger match =
                    design.triggers.stream()
                            .filter(t -> t.id.equals(span.id))
                            .findFirst()
                            .orElse(null);
            if (match == null) {
                String expected = canonical(parsedTrigger, parsed);
                match =
                        design.triggers.stream()
                                .filter(
                                        t ->
                                                !claimed.contains(t.id)
                                                        && canonical(t, design).equals(expected))
                                .filter(
                                        t ->
                                                !expected.isEmpty()
                                                        || t.steps.equals(parsedTrigger.steps))
                                .findFirst()
                                .orElse(null);
            }
            if (match == null) continue;
            slots.set(i, new Span(span.start, span.end, match.id));
            baseline.put(match.id, canonical(match, design));
            claimed.add(match.id);
        }
    }

    private String canonical(Trigger t, Design d) {
        return renderTrigger(t, d, new LinkedHashMap<>(), new LinkedHashMap<>(), new ArrayList<>());
    }

    private static Design copy(Design d) {
        return JSON.fromJson(JSON.toJson(d), Design.class);
    }

    private static boolean differentRule(Setting prior, Setting next) {
        return prior.flow().includes(next.flow())
                && !prior.filter(next.flow()).equals(next.filter(next.flow()));
    }

    private void collectLabels(org.antlr.v4.runtime.tree.ParseTree node) {
        if (node instanceof SFMLParser.LabelContext label) referenced.add(unquote(label.getText()));
        for (int i = 0; i < node.getChildCount(); i++) collectLabels(node.getChild(i));
    }

    private void restoreDrafts(Archive archive) {
        var old = archive.design;
        design.dismissedSuggestions.addAll(old.dismissedSuggestions);
        // Discard executable settings from the previous revision. Only restore unused work.
        var live =
                old.routes.stream()
                        .filter(r -> !render(r, old, new HashMap<>(), new HashMap<>()).isEmpty())
                        .toList();
        old.labelFaces.forEach(
                (label, positions) ->
                        positions.forEach(
                                (pos, sides) -> {
                                    if (!design.labels.getOrDefault(label, Set.of()).contains(pos))
                                        return;
                                    sides.forEach(
                                            (side, types) ->
                                                    types.forEach(
                                                            (type, saved) -> {
                                                                var current =
                                                                        design.get(
                                                                                label, pos, side,
                                                                                type);
                                                                for (var dir :
                                                                        List.of(
                                                                                Flow.INPUT,
                                                                                Flow.OUTPUT)) {
                                                                    boolean wasLive =
                                                                            saved.flow()
                                                                                            .includes(
                                                                                                    dir)
                                                                                    && saved.filter(
                                                                                                    dir)
                                                                                            .active()
                                                                                    && live.stream()
                                                                                            .anyMatch(
                                                                                                    r ->
                                                                                                            r.type()
                                                                                                                            .equals(
                                                                                                                                    type)
                                                                                                                    && (dir
                                                                                                                                            == Flow
                                                                                                                                                    .INPUT
                                                                                                                                    ? r
                                                                                                                                            .from()
                                                                                                                                    : r
                                                                                                                                            .to())
                                                                                                                            .equals(
                                                                                                                                    label));
                                                                    if (!wasLive
                                                                            && !current.flow()
                                                                                    .includes(
                                                                                            dir)) {
                                                                        if (saved.flow()
                                                                                .includes(dir))
                                                                            current =
                                                                                    current.merge(
                                                                                            saved
                                                                                                    .withFlow(
                                                                                                            dir));
                                                                        else
                                                                            current =
                                                                                    current
                                                                                            .withFilter(
                                                                                                    dir,
                                                                                                    saved
                                                                                                            .filter(
                                                                                                                    dir));
                                                                    }
                                                                }
                                                                design.set(
                                                                        label, pos, side, type,
                                                                        current);
                                                            }));
                                }));
        for (Route r : old.routes)
            if (!live.contains(r) && !design.routes.contains(r)) design.addTrigger(r);
        old.labels.keySet().forEach(k -> design.labels.putIfAbsent(k, new LinkedHashSet<>()));
    }

    private String owner(String key) {
        return previousOwners.getOrDefault(key, key);
    }

    private static String unquote(String text) {
        return text.startsWith("\"")
                ? text.substring(1, text.length() - 1).replace("\\\"", "\"")
                : text;
    }

    private Trigger readTrigger(SFMLParser.TriggerContext ctx, List<End> ends) {
        Trigger trigger = new Trigger();
        trigger.id = "disk-" + ctx.start.getStartIndex();
        SFMLParser.BlockContext body;
        if (ctx instanceof SFMLParser.TimerTriggerContext timer) {
            String interval = timer.interval().getText().toLowerCase(Locale.ROOT);
            if (!interval.matches("[0-9]{0,9}(?:ticks?|seconds?)")) return null;
            String number = interval.replaceAll("[^0-9]", "");
            long ticks =
                    (number.isEmpty() ? 1 : Long.parseLong(number))
                            * (interval.contains("second") ? 20L : 1L);
            if (ticks < 1 || ticks > Integer.MAX_VALUE) return null;
            trigger.ticks = (int) ticks;
            body = timer.block();
        } else {
            trigger.pulse = true;
            body = ((SFMLParser.PulseTriggerContext) ctx).block();
        }
        var pair = new ArrayList<SFMLParser.StatementContext>();
        boolean output = false;
        for (var stmt : body.statement()) {
            if (stmt.forgetStatement() != null || (output && stmt.inputStatement() != null)) {
                if (!flushPair(trigger, pair, ends)) return null;
                output = false;
            }
            if (stmt.forgetStatement() != null) {
                var names =
                        stmt.forgetStatement().label().stream()
                                .map(n -> owner(unquote(n.getText())))
                                .distinct()
                                .toList();
                trigger.steps.add(Step.forget(names));
            } else {
                pair.add(stmt);
                output |= stmt.outputStatement() != null;
            }
        }
        return flushPair(trigger, pair, ends) && !trigger.steps.isEmpty() ? trigger : null;
    }

    private boolean flushPair(
            Trigger trigger, List<SFMLParser.StatementContext> pair, List<End> ends) {
        if (pair.isEmpty()) return true;
        Route route = readPair(pair, trigger.ticks, ends);
        if (route == null) return false;
        trigger.steps.add(Step.line(route));
        pair.clear();
        return true;
    }

    private Route readPair(List<SFMLParser.StatementContext> pair, int ticks, List<End> ends) {
        String from = null, to = null, type = null;
        for (var stmt : pair) {
            var in = stmt.inputStatement();
            var out = stmt.outputStatement();
            if (in == null && out == null
                    || in != null && (to != null || in.EACH() != null)
                    || out != null
                            && (from == null || out.EACH() != null || out.emptyslots() != null))
                return null;
            var access = in != null ? in.labelAccess() : out.labelAccess();
            if (access.label().isEmpty()
                    || access.roundrobin() != null
                    || access.slotqualifier() != null) return null;
            List<String> names =
                    access.label().stream().map(node -> unquote(node.getText())).toList();
            String label = owner(names.getFirst());
            if (names.stream().anyMatch(name -> !owner(name).equals(label))) return null;
            if (in != null) {
                if (from != null && !from.equals(label)) return null;
                from = label;
            } else {
                if (to != null && !to.equals(label)) return null;
                to = label;
            }
            List<String> sides = new ArrayList<>();
            if (access.sidequalifier() == null) sides.add("default");
            else if (access.sidequalifier() instanceof SFMLParser.ListedSidesContext listed) {
                for (var side : listed.side()) {
                    String s = side.getText().toLowerCase(Locale.ROOT);
                    if (!Set.of("top", "bottom", "north", "east", "south", "west", "null")
                            .contains(s)) return null;
                    sides.add(s.equals("null") ? "default" : s);
                }
            } else return null;
            var limits =
                    in != null
                            ? (in.inputResourceLimits() == null
                                    ? null
                                    : in.inputResourceLimits().resourceLimitList())
                            : (out.outputResourceLimits() == null
                                    ? null
                                    : out.outputResourceLimits().resourceLimitList());
            var exclusion = in != null ? in.resourceExclusion() : out.resourceExclusion();
            List<ResourceIdentifier<?, ?, ?>> resources = new ArrayList<>(),
                    excluded = new ArrayList<>();
            ASTBuilder ast = new ASTBuilder();
            if (limits != null)
                for (var limit : limits.resourceLimit()) {
                    if (limit.limit() != null
                            || limit.with() != null
                            || limit.resourceIdDisjunction() == null) return null;
                    for (var id : limit.resourceIdDisjunction().resourceId())
                        resources.add((ResourceIdentifier<?, ?, ?>) ast.visit(id));
                }
            if (exclusion != null)
                for (var id : exclusion.resourceIdList().resourceId())
                    excluded.add((ResourceIdentifier<?, ?, ?>) ast.visit(id));
            String kind =
                    resources.isEmpty()
                            ? ITEM
                            : resources.getFirst().getResourceTypeId().toString();
            if (type != null && !type.equals(kind)) return null;
            type = kind;
            boolean all =
                    resources.isEmpty()
                            || resources.size() == 1
                                    && resources.getFirst().resourceNamespace.equals(".*")
                                    && resources.getFirst().resourceName.equals(".*");
            if (!all && !excluded.isEmpty()) return null;
            List<String> ids = new ArrayList<>();
            for (var id : all ? excluded : resources) {
                String pattern = id.resourceNamespace + ":" + id.resourceName;
                String literal = pattern.replace("\\.", ".");
                if (!id.getResourceTypeId().toString().equals(kind)
                        || !validId(literal)
                        || !literal.replace(".", "\\.").equals(pattern)) return null;
                ids.add(literal);
            }
            var setting =
                    new Setting(
                            in != null ? Flow.INPUT : Flow.OUTPUT,
                            all ? (excluded.isEmpty() ? Mode.ALL : Mode.DENY) : Mode.ALLOW,
                            List.copyOf(ids));
            for (String name : names)
                for (String side : sides) ends.add(new End(name, side, type, setting));
        }
        if (from == null || to == null) return null;
        return new Route(from, to, type, ticks);
    }

    private String statements(
            Route r,
            Design d,
            Flow flow,
            Map<String, Set<Long>> helpers,
            Map<String, String> owners) {
        String label = flow == Flow.INPUT ? r.from() : r.to();
        Set<Long> positions = d.labels.getOrDefault(label, Set.of());
        Map<Group, Set<Long>> groups = new LinkedHashMap<>();
        for (long p : new TreeSet<>(positions))
            for (var side : new TreeMap<>(d.sides(label, p)).entrySet()) {
                var setting = side.getValue().getOrDefault(r.type(), Setting.NONE);
                if (setting.flow().includes(flow) && setting.filter(flow).active())
                    groups.computeIfAbsent(
                                    new Group(side.getKey(), setting.filter(flow)),
                                    k -> new TreeSet<>())
                            .add(p);
            }
        StringBuilder text = new StringBuilder();
        groups.forEach(
                (g, members) -> {
                    String targets = quote(label);
                    if (!members.equals(positions)) {
                        var names = new ArrayList<String>();
                        for (long member : members) {
                            var pos = BlockPos.of(member);
                            String base =
                                    label + "+" + pos.getX() + " " + pos.getY() + " " + pos.getZ();
                            String target = base;
                            int suffix = 2;
                            while (d.labels.containsKey(target)
                                    || (diskLabels.containsKey(target)
                                            && !(label.equals(previousOwners.get(target))
                                                    && diskLabels
                                                            .get(target)
                                                            .equals(Set.of(member))))) {
                                target = base + "_" + suffix++;
                            }
                            helpers.put(target, Set.of(member));
                            owners.put(target, label);
                            names.add(quote(target));
                        }
                        targets = String.join(", ", names);
                    }
                    var ids =
                            g.setting.ids().stream()
                                    .map(id -> quote(r.type() + ":" + id.replace(".", "\\.")))
                                    .toList();
                    String mask = quote(r.type() + ":.*:.*");
                    if (g.setting.mode() == Mode.ALLOW) mask = String.join(", ", ids);
                    if (g.setting.mode() == Mode.DENY && !ids.isEmpty())
                        mask += " EXCEPT " + String.join(", ", ids);
                    text.append("    ")
                            .append(flow)
                            .append(" ")
                            .append(mask)
                            .append(flow == Flow.INPUT ? " FROM " : " TO ")
                            .append(targets);
                    if (!g.side.equals("default"))
                        text.append(" ").append(g.side.toUpperCase(Locale.ROOT)).append(" SIDE");
                    text.append("\n");
                });
        return text.toString();
    }

    private static String quote(String s) {
        return "\"" + s.replace("\"", "\\\"") + "\"";
    }

    private String render(
            Route r, Design d, Map<String, Set<Long>> helpers, Map<String, String> owners) {
        var usedHelpers = new LinkedHashMap<String, Set<Long>>();
        var usedOwners = new LinkedHashMap<String, String>();
        String a = statements(r, d, Flow.INPUT, usedHelpers, usedOwners);
        if (a.isEmpty()) return "";
        String b = statements(r, d, Flow.OUTPUT, usedHelpers, usedOwners);
        if (b.isEmpty()) return "";
        helpers.putAll(usedHelpers);
        owners.putAll(usedOwners);
        return "EVERY " + r.ticks() + " TICKS DO\n" + a + b + "END";
    }

    private String renderTrigger(
            Trigger t,
            Design d,
            Map<String, Set<Long>> helpers,
            Map<String, String> owners,
            List<Route> pending) {
        var body = new StringBuilder();
        var localOwners = new LinkedHashMap<String, String>();
        for (Step step : t.steps) {
            Route r = step.route();
            if (r == null) {
                Set<String> names = new LinkedHashSet<>(step.forget());
                localOwners.forEach(
                        (child, parent) -> {
                            if (step.forget().contains(parent)) names.add(child);
                        });
                body.append("    FORGET");
                if (!names.isEmpty())
                    body.append(" ")
                            .append(
                                    String.join(
                                            ", ",
                                            names.stream().map(ProgramEditor::quote).toList()));
                body.append('\n');
            } else {
                String pair = render(r, d, helpers, localOwners);
                if (pair.isEmpty()) pending.add(r);
                else body.append(pair, pair.indexOf('\n') + 1, pair.length() - 3);
            }
        }
        owners.putAll(localOwners);
        if (body.isEmpty()) return "";
        return "EVERY "
                + (t.pulse ? "REDSTONE PULSE" : t.ticks + " TICKS")
                + " DO\n"
                + body
                + "END";
    }

    public Output compile(Design edited) {
        Map<String, Set<Long>> helpers = new LinkedHashMap<>();
        Map<String, String> owners = new LinkedHashMap<>();
        List<Route> pending = new ArrayList<>();
        List<String> blocks = new ArrayList<>();
        edited.migrateRoutes();
        Set<String> runnable = new HashSet<>();
        for (Trigger t : edited.triggers) {
            String block = renderTrigger(t, edited, helpers, owners, pending);
            var old = slots.stream().filter(span -> span.id.equals(t.id)).findFirst();
            if (old.isPresent() && block.equals(baseline.get(t.id)))
                block = source.substring(old.get().start, old.get().end);
            if (!block.isEmpty()) {
                blocks.add(block);
                runnable.add(t.id);
            }
        }
        int at = 0, i = 0;
        StringBuilder result = new StringBuilder();
        for (Span span : slots) {
            result.append(source, at, span.start);
            if (!baseline.containsKey(span.id)) result.append(source, span.start, span.end);
            else if (runnable.contains(span.id) && i < blocks.size())
                result.append(blocks.get(i++));
            at = span.end;
        }
        result.append(source.substring(at));
        if (i < blocks.size()) {
            if (!result.isEmpty() && result.charAt(result.length() - 1) != '\n')
                result.append('\n');
            result.append("-- WorldView\n")
                    .append(String.join("\n\n", blocks.subList(i, blocks.size())))
                    .append("\n-- /WorldView\n");
        }
        // A preserved source span (including a custom trigger) can still address old helper labels.
        for (var entry : previousOwners.entrySet())
            if (referenced.contains(entry.getKey()) && result.indexOf(entry.getKey()) >= 0) {
                helpers.putIfAbsent(
                        entry.getKey(), diskLabels.getOrDefault(entry.getKey(), Set.of()));
                owners.putIfAbsent(entry.getKey(), entry.getValue());
            }
        return new Output(result.toString(), helpers, owners, pending);
    }

    public String customCode() {
        StringBuilder custom = new StringBuilder();
        int at = 0;
        for (Span s : slots) {
            custom.append(source, at, s.start);
            at = s.end;
        }
        return custom.append(source.substring(at)).toString().strip();
    }
}
