package com.pureneko.sfmwv.client;

import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.vertex.*;

import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

@EventBusSubscriber(modid = "sfmwv", value = Dist.CLIENT)
public final class FaceMarks {
    private static final RenderPipeline PIPELINE =
            RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
                    .withLocation(Identifier.fromNamespaceAndPath("sfmwv", "pipeline/face_marks"))
                    .withVertexShader(Identifier.fromNamespaceAndPath("sfmwv", "core/face_marks"))
                    .withFragmentShader(Identifier.fromNamespaceAndPath("sfmwv", "core/face_marks"))
                    .withVertexFormat(
                            DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS)
                    .withCull(false)
                    .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                    .withDepthStencilState(
                            new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false))
                    .build();
    static final RenderType TYPE =
            RenderType.create(
                    "sfmwv_face_marks", RenderSetup.builder(PIPELINE).createRenderSetup());

    @SubscribeEvent
    public static void register(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(PIPELINE);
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
