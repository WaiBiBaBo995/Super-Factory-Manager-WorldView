package com.pureneko.sfmwv;

import net.neoforged.fml.ModList;

final class ChemicalSnapshot {
    static boolean supportsIfLoaded(Object h) {
        return ModList.get().isLoaded("mekanism") && Adapter.supports(h);
    }

    static Object handler(SnapshotNetwork.Bank bank) {
        return new Adapter(bank);
    }

    static boolean valid(Object h, int slot, Object value) {
        return Adapter.valid(h, slot, value);
    }

    private record Adapter(SnapshotNetwork.Bank b)
            implements mekanism.api.chemical.IChemicalHandler {
        static boolean supports(Object h) {
            return h instanceof mekanism.api.chemical.IChemicalHandler;
        }

        static boolean valid(Object h, int i, Object v) {
            return ((mekanism.api.chemical.IChemicalHandler) h)
                    .isValid(i, (mekanism.api.chemical.ChemicalStack) v);
        }

        public int getChemicalTanks() {
            return b.slots.length;
        }

        public mekanism.api.chemical.ChemicalStack getChemicalInTank(int i) {
            return ((mekanism.api.chemical.ChemicalStack) b.slots[i].value).copy();
        }

        public void setChemicalInTank(int i, mekanism.api.chemical.ChemicalStack s) {
            throw new UnsupportedOperationException("不支持直接替换化学储罐");
        }

        public long getChemicalTankCapacity(int i) {
            return b.slots[i].capacity;
        }

        public boolean isValid(int i, mekanism.api.chemical.ChemicalStack s) {
            return b.limit(i, s) != 0;
        }

        public mekanism.api.chemical.ChemicalStack insertChemical(
                int i, mekanism.api.chemical.ChemicalStack s, mekanism.api.Action a) {
            return (mekanism.api.chemical.ChemicalStack) b.put(i, s, a.simulate());
        }

        public mekanism.api.chemical.ChemicalStack extractChemical(
                int i, long n, mekanism.api.Action a) {
            return (mekanism.api.chemical.ChemicalStack) b.take(i, n, a.simulate());
        }
    }
}
