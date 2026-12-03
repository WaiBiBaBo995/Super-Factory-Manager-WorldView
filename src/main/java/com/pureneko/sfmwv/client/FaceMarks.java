package com.pureneko.sfmwv.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;

import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

import java.io.IOException;

@EventBusSubscriber(modid = "sfmwv", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class FaceMarks {
    private static ShaderInstance shader;

    static ShaderInstance shader() {
        return shader;
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(
                new ShaderInstance(
                        event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath("sfmwv", "face_marks"),
                        DefaultVertexFormat.POSITION_TEX_COLOR),
                s -> shader = s);
    }

    static int glyph(String type) {
        return switch (type) {
            case "sfm:item" -> 1;
            case "sfm:fluid" -> 2;
            case "sfm:chemical" -> 3;
            case "sfm:forge_energy", "sfm:mekanism_energy" -> 4;
            case "sfm:redstone" -> 5;
            case "sfm:gas" -> 6;
            case "sfm:infusion" -> 7;
            case "sfm:pigment" -> 8;
            case "sfm:slurry" -> 9;
            default -> 10;
        };
    }
}
