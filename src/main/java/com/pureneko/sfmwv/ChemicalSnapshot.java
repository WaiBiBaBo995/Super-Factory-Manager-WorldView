package com.pureneko.sfmwv;

import net.minecraftforge.fml.ModList;

import java.lang.reflect.*;

final class ChemicalSnapshot {
    static boolean supportsIfLoaded(Object handler) {
        return ModList.get().isLoaded("mekanism") && Adapter.supports(handler);
    }

    static Object handler(SnapshotNetwork.Bank bank) {
        return Adapter.create(bank);
    }

    static boolean valid(Object handler, int slot, Object value) {
        return Adapter.valid(handler, slot, value);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static final class Adapter {
        static boolean supports(Object handler) {
            return handler instanceof mekanism.api.chemical.IChemicalHandler;
        }

        static boolean valid(Object handler, int slot, Object value) {
            return ((mekanism.api.chemical.IChemicalHandler) handler)
                    .isValid(slot, (mekanism.api.chemical.ChemicalStack) value);
        }

        static Object create(SnapshotNetwork.Bank b) {
            Class<?> api =
                    switch (b.type.displayAsCode()) {
                        case "sfm:gas" -> mekanism.api.chemical.gas.IGasHandler.class;
                        case "sfm:infusion" -> mekanism.api.chemical.infuse.IInfusionHandler.class;
                        case "sfm:pigment" -> mekanism.api.chemical.pigment.IPigmentHandler.class;
                        case "sfm:slurry" -> mekanism.api.chemical.slurry.ISlurryHandler.class;
                        default ->
                                throw new IllegalArgumentException(
                                        "未支持的化学品 " + b.type.displayAsCode());
                    };
            return Proxy.newProxyInstance(
                    api.getClassLoader(),
                    new Class<?>[] {api},
                    (proxy, method, args) -> {
                        return switch (method.getName()) {
                            case "getTanks" -> b.slots.length;
                            case "getChemicalInTank" ->
                                    ((mekanism.api.chemical.ChemicalStack)
                                                    b.slots[(int) args[0]].value)
                                            .copy();
                            case "getTankCapacity" -> b.slots[(int) args[0]].capacity;
                            case "getEmptyStack" -> b.type.getEmptyStack();
                            case "setChemicalInTank" ->
                                    throw new UnsupportedOperationException("不支持直接替换化学储罐");
                            case "isValid" -> b.limit((int) args[0], args[1]) != 0;
                            case "insertChemical" -> {
                                if (args.length != 3)
                                    yield InvocationHandler.invokeDefault(proxy, method, args);
                                yield b.put(
                                        (int) args[0],
                                        args[1],
                                        ((mekanism.api.Action) args[2]).simulate());
                            }
                            case "extractChemical" -> {
                                if (args.length != 3)
                                    yield InvocationHandler.invokeDefault(proxy, method, args);
                                yield b.take(
                                        (int) args[0],
                                        (long) args[1],
                                        ((mekanism.api.Action) args[2]).simulate());
                            }
                            case "equals" -> proxy == args[0];
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "toString" -> "WorldView chemical snapshot";
                            default -> {
                                if (method.isDefault())
                                    yield InvocationHandler.invokeDefault(proxy, method, args);
                                throw new UnsupportedOperationException(method.toString());
                            }
                        };
                    });
        }
    }
}
