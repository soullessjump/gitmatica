package me.arnavpmr.lvc.mc.preview;

import javax.annotation.Nullable;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Quaternionf;
import me.arnavpmr.lvc.core.LvcDiagnostics;

public final class LvcPreviewRenderer extends PictureInPictureRenderer<LvcPreviewRenderState>
{
    // A picture in picture is clipped 1000 pixels before and behind its center.
    private static final float FRONT_DEPTH = 950.0F;
    private static final float MAX_BLOCK_PIXELS = 64.0F;

    @Nullable private LvcPreviewRenderState drawn;
    private int guiScale = 1;
    private int redraws;
    private long redrawNanos;
    private long slowestRedrawNanos;

    public static float maxScale(int guiScale)
    {
        return MAX_BLOCK_PIXELS / guiScale;
    }

    @Override
    public void prepare(LvcPreviewRenderState state, GuiRenderState guiState, FeatureRenderDispatcher dispatcher, int guiScale)
    {
        LvcPreviewRenderState before = this.drawn;

        if (before != null && before.scene() != state.scene())
        {
            this.logRedraws();
        }

        this.guiScale = guiScale;
        long start = System.nanoTime();
        super.prepare(state, guiState, dispatcher, guiScale);

        if (this.drawn != before)
        {
            long nanos = System.nanoTime() - start;
            this.redraws++;
            this.redrawNanos += nanos;
            this.slowestRedrawNanos = Math.max(this.slowestRedrawNanos, nanos);
        }
    }

    @Override
    protected boolean textureIsReadyToBlit(LvcPreviewRenderState state)
    {
        return this.drawn != null && this.drawn.scene() == state.scene() && this.drawn.yaw() == state.yaw() &&
                this.drawn.pitch() == state.pitch() && this.drawn.scale() == state.scale();
    }

    @Override
    protected void renderToTexture(LvcPreviewRenderState state, PoseStack poseStack, SubmitNodeCollector collector)
    {
        this.drawn = state;
        float half = LvcSceneSnapshot.SIZE / 2.0F;
        Quaternionf rotation = new Quaternionf().rotationX((float) Math.toRadians(180.0F + state.pitch()))
                .rotateY((float) Math.toRadians(state.yaw()));
        LvcPreviewHighlights highlights = state.scene().highlights();

        poseStack.pushPose();
        poseStack.rotate(rotation);
        poseStack.translate(-half, -half, -half);
        state.scene().mesh().submit(poseStack, collector);
        collector.submitCustomGeometry(poseStack, RenderTypes.debugFilledBox(), highlights::writeFaces);
        poseStack.popPose();

        poseStack.pushPose();
        poseStack.translate(0.0F, 0.0F, -FRONT_DEPTH / (state.scale() * this.guiScale));
        collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads(),
                (pose, buffer) -> highlights.writeEdges(pose, buffer, rotation, 1.0F / state.scale()));
        poseStack.popPose();
    }

    @Override
    protected float getTranslateY(int height, int guiScale)
    {
        return height / 2.0F;
    }

    @Override
    public Class<LvcPreviewRenderState> getRenderStateClass()
    {
        return LvcPreviewRenderState.class;
    }

    @Override
    protected String getTextureLabel()
    {
        return "gitmatica change preview";
    }

    private void logRedraws()
    {
        LvcDiagnostics.debug("change preview redraws={} averageMicros={} slowestMicros={}", this.redraws,
                this.redrawNanos / 1000 / Math.max(1, this.redraws), this.slowestRedrawNanos / 1000);
        this.redraws = 0;
        this.redrawNanos = 0;
        this.slowestRedrawNanos = 0;
    }
}
