package com.pureneko.sfmwv.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;

@EventBusSubscriber(modid = "sfmwv", value = Dist.CLIENT)
public final class WorldPreviewRenderer
        extends PictureInPictureRenderer<WorldPreviewRenderer.State> {
    public record State(int x0, int y0, int x1, int y1, WorldCanvas.Frame frame)
            implements PictureInPictureRenderState {
        public float scale() {
            return 1;
        }

        public ScreenRectangle scissorArea() {
            return bounds();
        }

        public ScreenRectangle bounds() {
            return new ScreenRectangle(x0, y0, x1 - x0, y1 - y0);
        }
    }

    public WorldPreviewRenderer(MultiBufferSource.BufferSource buffers) {
        super(buffers);
    }

    @SubscribeEvent
    public static void register(RegisterPictureInPictureRenderersEvent event) {
        event.register(State.class, WorldPreviewRenderer::new);
    }

    public Class<State> getRenderStateClass() {
        return State.class;
    }

    protected float getTranslateY(int height, int guiScale) {
        return height / 2f;
    }

    protected String getTextureLabel() {
        return "sfmwv world";
    }

    protected void renderToTexture(State state, PoseStack pose) {
        state.frame().draw(pose, bufferSource);
    }
}
