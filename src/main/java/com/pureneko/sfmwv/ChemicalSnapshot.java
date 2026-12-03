package com.pureneko.sfmwv;

import ca.teamdman.sfm.common.registry.registration.SFMResourceTypes;
import ca.teamdman.sfm.common.resourcetype.ResourceType;

import net.neoforged.fml.ModList;

import java.lang.reflect.*;
import java.util.Set;

/** Optional chemical handlers are resolved from SFM's registered capability interface. */
final class ChemicalSnapshot {
    private static final Set<String> TYPES =
            Set.of("sfm:chemical", "sfm:gas", "sfm:infusion", "sfm:pigment", "sfm:slurry");

    @SuppressWarnings({"unchecked", "rawtypes"})
    static boolean supportsIfLoaded(Object h) {
        if (!ModList.get().isLoaded("mekanism")) return false;
        for (ResourceType type : SFMResourceTypes.registry())
            if (TYPES.contains(type.displayAsCode()) && type.matchesCapabilityHandler(h))
                return true;
        return false;
    }

    static boolean valid(Object h, int slot, Object value) {
        for (var method : h.getClass().getMethods()) {
            if (method.getName().equals("isValid")
                    && method.getParameterCount() == 2
                    && method.getParameterTypes()[0] == int.class
                    && method.getParameterTypes()[1].isInstance(value)) {
                try {
                    return (boolean) method.invoke(h, slot, value);
                } catch (ReflectiveOperationException e) {
                    var error = new EditorError("chemical_read");
                    error.initCause(e);
                    throw error;
                }
            }
        }
        throw new EditorError("chemical_filter");
    }

    static Object handler(SnapshotNetwork.Bank b) {
        var api = b.type.capabilityKind().capabilityKind().typeClass();
        return Proxy.newProxyInstance(
                api.getClassLoader(),
                new Class<?>[] {api},
                (proxy, method, args) ->
                        switch (method.getName()) {
                            case "getChemicalTanks", "getTanks" -> b.slots.length;
                            case "getChemicalInTank" -> b.type.copy(b.slots[(int) args[0]].value);
                            case "getChemicalTankCapacity", "getTankCapacity" ->
                                    b.slots[(int) args[0]].capacity;
                            case "getEmptyStack" -> b.type.getEmptyStack();
                            case "setChemicalInTank" ->
                                    throw new EditorError("chemical_replace");
                            case "isValid" -> b.limit((int) args[0], args[1]) != 0;
                            case "insertChemical" ->
                                    args.length == 3
                                            ? b.put((int) args[0], args[1], simulate(args[2]))
                                            : InvocationHandler.invokeDefault(proxy, method, args);
                            case "extractChemical" ->
                                    args.length == 3
                                            ? b.take(
                                                    (int) args[0],
                                                    ((Number) args[1]).longValue(),
                                                    simulate(args[2]))
                                            : InvocationHandler.invokeDefault(proxy, method, args);
                            case "equals" -> proxy == args[0];
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "toString" -> "WorldView chemical snapshot";
                            default -> {
                                if (method.isDefault())
                                    yield InvocationHandler.invokeDefault(proxy, method, args);
                                throw new UnsupportedOperationException(method.toString());
                            }
                        });
    }

    private static boolean simulate(Object action) throws ReflectiveOperationException {
        return (boolean) action.getClass().getMethod("simulate").invoke(action);
    }
}
