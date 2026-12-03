package com.pureneko.sfmwv;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod("sfmwv")
public final class WorldView {
    public WorldView(IEventBus bus) {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(FactoryServer::close);
        bus.addListener(Wire::register);
    }
}
