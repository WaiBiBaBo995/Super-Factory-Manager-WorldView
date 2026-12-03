package com.pureneko.sfmwv;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;

@Mod("sfmwv")
public final class WorldView {
    public WorldView() {
        MinecraftForge.EVENT_BUS.addListener(FactoryServer::close);
        Wire.register();
    }
}
