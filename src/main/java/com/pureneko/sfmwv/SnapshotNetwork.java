package com.pureneko.sfmwv;

import static com.pureneko.sfmwv.SimulationFrame.*;

import ca.teamdman.sfm.common.block_network.*;
import ca.teamdman.sfm.common.blockentity.ManagerBlockEntity;
import ca.teamdman.sfm.common.capability.*;
import ca.teamdman.sfm.common.logging.TranslatableLogger;
import ca.teamdman.sfm.common.registry.registration.SFMResourceTypes;
import ca.teamdman.sfm.common.resourcetype.ResourceType;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;

import java.util.*;

/** The interpreter can only discover in-memory handlers through this network. */
@SuppressWarnings({"rawtypes", "unchecked"})
final class SnapshotNetwork extends CableNetwork {
    private record Key(SFMBlockCapabilityKind<?> kind, long pos, Direction face) {}

    private record Address(long pos, SFMBlockCapabilityKind<?> kind, int slot, int layout) {}

    private final Map<Key, Bank> banks = new HashMap<>();
    private final Set<Long> buffers = new HashSet<>();
    private final Map<Key, Object> handlers = new HashMap<>();
    private final Map<Key, Integer> slotCounts = new HashMap<>();
    private final Set<Key> available = new HashSet<>();
    private final Map<Key, Component> errors = new HashMap<>();
    final List<Move> moves = new ArrayList<>();
    final Set<Port> full = new LinkedHashSet<>();
    private Port extracted;
    String sourceLabel, targetLabel;
    private final Map<Address, Cell> cells = new HashMap<>();
    private final IdentityHashMap<Object, Integer> layouts = new IdentityHashMap<>();

    private record Device(long pos, SFMBlockCapabilityKind<?> type) {}

    private final Map<Device, Integer> accessedLayouts = new HashMap<>();
    private int work;

    static final class Cell {
        Object value;
        final long capacity;

        Cell(Object value, long capacity) {
            this.value = value;
            this.capacity = capacity;
        }
    }

    private record Probe(Key key, Object handler, Bank bank, Object owner) {}

    SnapshotNetwork(ManagerBlockEntity manager, Set<Long> positions, boolean inventory) {
        super(manager.getLevel(), CableNetwork::cableMemberFilterMapper);
        var live =
                CableNetworkManager.getOrRegisterNetworkFromManagerPosition(manager).orElseThrow();
        var probes = new ArrayList<Probe>();
        Map<ResourceType, List<Object>> samples = new HashMap<>();
        for (long p : positions) {
            BlockPos pos = BlockPos.of(p);
            if (!manager.getLevel().hasChunkAt(pos)) continue;
            var owner = manager.getLevel().getBlockEntity(pos);
            var buffer =
                    owner instanceof ca.teamdman.sfm.common.blockentity.BufferBlockEntity be
                            ? be.getContents()
                            : null;
            if (buffer != null) buffers.add(p);
            boolean unopened =
                    owner instanceof RandomizableContainerBlockEntity loot
                            && loot.saveWithoutMetadata().contains("LootTable");
            if (owner instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest) {
                var state = chest.getBlockState();
                if (state.getValue(net.minecraft.world.level.block.ChestBlock.TYPE)
                        != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
                    var neighbour =
                            pos.relative(
                                    net.minecraft.world.level.block.ChestBlock
                                            .getConnectedDirection(state));
                    unopened |=
                            manager.getLevel().getBlockEntity(neighbour)
                                            instanceof RandomizableContainerBlockEntity partner
                                    && partner.saveWithoutMetadata().contains("LootTable");
                }
            }
            for (var type : SFMResourceTypes.registry()) {
                for (int i = -1; i < 6; i++) {
                    Direction side = i < 0 ? null : Direction.values()[i];
                    Key key = new Key(type.capabilityKind(), p, side);
                    if (available.contains(key)) continue;
                    var found =
                            live.getCapability(type.capabilityKind(), pos, side, manager.logger);
                    Object handler = found.isPresent() ? found.unwrap() : null;
                    if (handler == null
                            && buffer != null
                            && Set.of(
                                            "sfm:item",
                                            "sfm:fluid",
                                            "sfm:forge_energy",
                                            "sfm:gas",
                                            "sfm:infusion",
                                            "sfm:pigment",
                                            "sfm:slurry")
                                    .contains(type.displayAsCode())) {
                        // An occupied SFM buffer exposes more capabilities once emptied in the
                        // preview.
                        handler =
                                type.createHandlerForBufferBlock(
                                        new ca.teamdman.sfm.common.blockentity
                                                .BufferBlockEntityContents(buffer.tier));
                    }
                    if (handler == null) continue;
                    available.add(key);
                    if (!inventory) {
                        slotCounts.put(key, ((ResourceType) type).getSlots(handler));
                        continue;
                    }
                    if (unopened) {
                        errors.put(key, EditorError.message("loot_container"));
                        continue;
                    }
                    try {
                        if (!(handler instanceof IItemHandler
                                || handler instanceof IEnergyStorage
                                || handler instanceof IFluidHandler
                                || ChemicalSnapshot.supportsIfLoaded(handler)))
                            throw new EditorError("inventory_interface", type.displayAsCode());
                        Bank bank = new Bank(type, key, handler, owner);
                        probes.add(new Probe(key, handler, bank, owner));
                        var variants = samples.computeIfAbsent(type, k -> new ArrayList<>());
                        for (Cell c : bank.slots)
                            if (!bank.empty(c.value)
                                    && variants.stream().noneMatch(v -> bank.same(v, c.value)))
                                variants.add(bank.count(c.value, 1));
                    } catch (IllegalArgumentException ex) {
                        errors.put(key, EditorError.describe(ex, "simulation_failed"));
                    }
                }
            }
        }
        for (Probe probe : probes) {
            Bank b = probe.bank;
            b.capture(probe.handler, samples.get(b.type), probe.owner);
            Object copy;
            if (probe.handler instanceof IItemHandler) copy = new Items(b);
            else if (probe.handler instanceof IEnergyStorage) copy = new Energy(b);
            else if (probe.handler instanceof IFluidHandler) copy = new Fluids(b);
            else copy = ChemicalSnapshot.handler(b);
            handlers.put(probe.key, copy);
            banks.put(probe.key, b);
        }
    }

    boolean has(
            ResourceType type,
            long pos,
            Direction side,
            ca.teamdman.sfml.ast.NumberRangeSet slots) {
        Key key = new Key(type.capabilityKind(), pos, side);
        if (!available.contains(key)) return false;
        Integer n = slotCounts.get(key);
        return n == null
                || Arrays.stream(slots.ranges())
                        .anyMatch(range -> n > 0 && range.start() < n && range.end() >= 0);
    }

    @Override
    public <C> SFMBlockCapabilityResult<C> getCapability(
            SFMBlockCapabilityKind<C> kind,
            BlockPos pos,
            Direction face,
            TranslatableLogger logger) {
        Key key = new Key(kind, pos.asLong(), face);
        var error = errors.get(key);
        if (error != null)
            throw new EditorError(EditorError.message("at_position", error, pos.toShortString()));
        Bank view = banks.get(key);
        if (view != null && view.layout != 0) {
            Integer used = accessedLayouts.putIfAbsent(new Device(key.pos, key.kind), view.layout);
            if (used != null && used != view.layout)
                throw new EditorError("face_mapping", pos.toShortString());
        }
        if (buffers.contains(key.pos)) {
            for (var e : cells.entrySet())
                if (e.getKey().pos == key.pos && !e.getKey().kind.equals(kind)) {
                    var other = e.getKey().kind.getResourceType();
                    if (other != null && !((ResourceType) other).isEmpty(e.getValue().value))
                        return SFMBlockCapabilityResult.empty();
                }
        }
        return SFMBlockCapabilityResult.of((C) handlers.get(key));
    }

    boolean isFull(
            ResourceType<?, ?, ?> type,
            long pos,
            Direction face,
            ca.teamdman.sfml.ast.NumberRangeSet range) {
        Bank b = banks.get(new Key(type.capabilityKind(), pos, face));
        if (b == null) return false;
        boolean any = false;
        for (int i = 0; i < b.slots.length; i++)
            if (range.contains(i)) {
                var c = b.slots[i];
                any = true;
                if (b.empty(c.value) || b.amount(c.value) < b.capacity(c, c.value)) return false;
            }
        return any;
    }

    void resetOutput() {
        moves.clear();
        full.clear();
        extracted = null;
    }

    final class Bank {
        final ResourceType type;
        final Key key;
        final Port port;
        final Cell[] slots;
        final List<Map<Object, Long>> insert = new ArrayList<>();
        final long[] extract;
        final int[] physical;
        final int layout;
        final List<Map<Object, Boolean>> sidedExtraction = new ArrayList<>();

        Bank(ResourceType type, Key key, Object handler, Object owner) {
            this.type = type;
            this.key = key;
            port = new Port(key.pos, key.face == null ? "default" : FactoryServer.side(key.face));
            int n = type.getSlots(handler);
            if (n < 0 || n > 4096 || work + n > 200000)
                throw new EditorError("snapshot_slots");
            work += n;
            slots = new Cell[n];
            extract = new long[n];
            physical = new int[n];
            boolean knownContainer =
                    handler instanceof net.minecraftforge.items.wrapper.InvWrapper
                            || handler instanceof net.minecraftforge.items.wrapper.SidedInvWrapper;
            layout =
                    knownContainer || buffers.contains(key.pos)
                            ? 0
                            : layouts.computeIfAbsent(handler, k -> layouts.size() + 1);
            int[] sided =
                    handler instanceof net.minecraftforge.items.wrapper.SidedInvWrapper
                                    && owner instanceof WorldlyContainer wc
                                    && key.face != null
                            ? wc.getSlotsForFace(key.face)
                            : null;
            for (int i = 0; i < n; i++) {
                physical[i] = sided != null && sided.length == n ? sided[i] : i;
                Object v = type.copy(type.getStackInSlot(handler, i));
                long cap =
                        handler instanceof IEnergyStorage energy
                                ? energy.getMaxEnergyStored()
                                : type.getMaxStackSizeForSlot(handler, i);
                long storage = layout == 0 ? key.pos : 0;
                if (n == 54
                        && owner
                                instanceof
                                net.minecraft.world.level.block.entity.ChestBlockEntity chest) {
                    var state = chest.getBlockState();
                    var kind = state.getValue(net.minecraft.world.level.block.ChestBlock.TYPE);
                    if (kind != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
                        boolean here =
                                (kind
                                                == net.minecraft.world.level.block.state.properties
                                                        .ChestType.RIGHT)
                                        == (i < 27);
                        storage =
                                here
                                        ? key.pos
                                        : chest.getBlockPos()
                                                .relative(
                                                        net.minecraft.world.level.block.ChestBlock
                                                                .getConnectedDirection(state))
                                                .asLong();
                        physical[i] = i % 27;
                    }
                }
                var address = new Address(storage, key.kind, physical[i], layout);
                Cell c = cells.computeIfAbsent(address, k -> new Cell(v, cap));
                if (c.capacity != cap
                        || amount(c.value) != amount(v)
                        || !empty(v) && !same(c.value, v))
                    throw new EditorError("slot_mapping");
                slots[i] = c;
            }
        }

        void capture(Object h, List<Object> variants, Object owner) {
            for (int i = 0; i < slots.length; i++) {
                Cell c = slots[i];
                Object original = c.value;
                if (work + variants.size() > 2000000)
                    throw new EditorError("snapshot_variants");
                work += variants.size();
                boolean plain =
                        owner instanceof net.minecraft.world.Container
                                && layout == 0
                                && h instanceof IItemHandler;
                Map<Object, Boolean> takeRules = new LinkedHashMap<>();
                sidedExtraction.add(takeRules);
                if (plain && owner instanceof WorldlyContainer wc && key.face != null) {
                    for (Object v : variants)
                        takeRules.put(
                                v, wc.canTakeItemThroughFace(physical[i], (ItemStack) v, key.face));
                }
                if (buffers.contains(key.pos)) {
                    // SFM buffer permission probes update its world icon, even under SIMULATE.
                    extract[i] = Long.MAX_VALUE;
                    var limits = new LinkedHashMap<Object, Long>();
                    for (Object v : variants) limits.put(v, capacity(c, v));
                    insert.add(limits);
                    continue;
                }
                extract[i] =
                        type.canExtract(h, i)
                                ? (empty(original)
                                        ? (plain ? Long.MAX_VALUE : -1)
                                        : amount(type.extract(h, i, amount(original), true)))
                                : 0;
                if (!empty(original) && extract[i] == amount(original)) extract[i] = Long.MAX_VALUE;
                var limits = new LinkedHashMap<Object, Long>();
                insert.add(limits);
                for (Object v : variants) {
                    long max = capacity(c, v);
                    boolean valid = type.canInsert(h, i);
                    if (h instanceof IItemHandler item) valid &= item.isItemValid(i, (ItemStack) v);
                    else if (h instanceof IFluidHandler fluid)
                        valid &= fluid.isFluidValid(i, (FluidStack) v);
                    else if (!(h instanceof IEnergyStorage))
                        valid &= ChemicalSnapshot.valid(h, i, v);
                    long limit = 0;
                    if (valid && max > 0) {
                        if (!empty(original) && (!same(original, v) || amount(original) >= max))
                            limit = plain ? max : -1;
                        else {
                            Object offer = count(v, max);
                            long accepted = amount(offer) - amount(type.insert(h, i, offer, true));
                            limit =
                                    accepted >= max - amount(original)
                                            ? max
                                            : Math.max(0, accepted);
                        }
                    }
                    limits.put(v, limit);
                }
            }
        }

        long capacity(Cell c, Object v) {
            return c.capacity > 99 ? c.capacity : Math.min(c.capacity, type.getMaxStackSize(v));
        }

        boolean empty(Object v) {
            return type.isEmpty(v);
        }

        long amount(Object v) {
            return type.getAmount(v);
        }

        Object count(Object v, long n) {
            return n <= 0 ? type.getEmptyStack() : type.withCount(v, n);
        }

        boolean same(Object a, Object b) {
            if (a instanceof ItemStack x && b instanceof ItemStack y)
                return ItemStack.isSameItemSameTags(x, y);
            if (a instanceof FluidStack x && b instanceof FluidStack y) return x.isFluidEqual(y);
            return !empty(a)
                    && !empty(b)
                    && Objects.equals(
                            type.getRegistryKeyForStack(a), type.getRegistryKeyForStack(b));
        }

        long limit(int i, Object v) {
            for (var e : insert.get(i).entrySet()) if (same(e.getKey(), v)) return e.getValue();
            return 0;
        }

        Object take(int i, long n, boolean simulate) {
            Cell c = slots[i];
            if (empty(c.value) || n <= 0) return type.getEmptyStack();
            for (var rule : sidedExtraction.get(i).entrySet())
                if (same(rule.getKey(), c.value) && !rule.getValue()) return type.getEmptyStack();
            long limit = extract[i];
            if (limit < 0) throw new EditorError("extract_rule");
            n = Math.min(limit, Math.min(n, amount(c.value)));
            Object v = count(c.value, n);
            if (!simulate && n > 0) {
                c.value = count(c.value, amount(c.value) - n);
                extracted = port;
            }
            return v;
        }

        Object put(int i, Object v, boolean simulate) {
            Cell c = slots[i];
            if (empty(v) || (!empty(c.value) && !same(c.value, v))) return v;
            long room = capacity(c, v) - amount(c.value);
            if (room <= 0) {
                full.add(port);
                return v;
            }
            long limit = limit(i, v);
            if (limit < 0) throw new EditorError("insert_rule");
            long n = Math.min(limit, Math.min(room, amount(v)));
            if (!simulate && n > 0) {
                c.value = count(v, amount(c.value) + n);
                if (extracted != null) {
                    if (moves.size() >= 4096) throw new EditorError("move_limit");
                    moves.add(
                            new Move(
                                    extracted,
                                    port,
                                    type.displayAsCode(),
                                    type.getRegistryKeyForStack(v).toString(),
                                    n,
                                    sourceLabel,
                                    targetLabel));
                }
            }
            return count(v, amount(v) - n);
        }
    }

    private record Items(Bank b) implements IItemHandler {
        public int getSlots() {
            return b.slots.length;
        }

        public int getSlotLimit(int i) {
            return (int) Math.min(Integer.MAX_VALUE, b.slots[i].capacity);
        }

        public ItemStack getStackInSlot(int i) {
            return ((ItemStack) b.slots[i].value).copy();
        }

        public boolean isItemValid(int i, ItemStack s) {
            return b.limit(i, s) != 0;
        }

        public ItemStack insertItem(int i, ItemStack s, boolean sim) {
            return (ItemStack) b.put(i, s, sim);
        }

        public ItemStack extractItem(int i, int n, boolean sim) {
            return (ItemStack) b.take(i, n, sim);
        }
    }

    private record Energy(Bank b) implements IEnergyStorage {
        public int getEnergyStored() {
            return (int) b.slots[0].value;
        }

        public int getMaxEnergyStored() {
            return (int) b.slots[0].capacity;
        }

        public boolean canReceive() {
            return b.limit(0, 1) != 0;
        }

        public boolean canExtract() {
            return b.extract[0] != 0;
        }

        public int receiveEnergy(int n, boolean sim) {
            return n - (int) b.put(0, n, sim);
        }

        public int extractEnergy(int n, boolean sim) {
            return (int) b.take(0, n, sim);
        }
    }

    private record Fluids(Bank b) implements IFluidHandler {
        public int getTanks() {
            return b.slots.length;
        }

        public FluidStack getFluidInTank(int i) {
            return ((FluidStack) b.slots[i].value).copy();
        }

        public int getTankCapacity(int i) {
            return (int) b.slots[i].capacity;
        }

        public boolean isFluidValid(int i, FluidStack v) {
            return b.limit(i, v) != 0;
        }

        public int fill(FluidStack v, FluidAction a) {
            var left = v;
            for (int i = 0; i < getTanks() && !left.isEmpty(); i++)
                left = (FluidStack) b.put(i, left, a.simulate());
            return v.getAmount() - left.getAmount();
        }

        public FluidStack drain(int n, FluidAction a) {
            for (int i = 0; i < getTanks(); i++)
                if (!getFluidInTank(i).isEmpty()) return (FluidStack) b.take(i, n, a.simulate());
            return FluidStack.EMPTY;
        }

        public FluidStack drain(FluidStack v, FluidAction a) {
            for (int i = 0; i < getTanks(); i++)
                if (b.same(v, b.slots[i].value))
                    return (FluidStack) b.take(i, v.getAmount(), a.simulate());
            return FluidStack.EMPTY;
        }
    }
}
