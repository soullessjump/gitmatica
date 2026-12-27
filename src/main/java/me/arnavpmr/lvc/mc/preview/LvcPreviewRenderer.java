package me.arnavpmr.lvc.mc.preview;

import java.util.HashMap;
import java.util.Map;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.gui.GuiRenderState;

/**
 * The game keeps one renderer, and so one texture, for each kind of picture. Several previews on one screen would
 * overwrite each other, so every {@link LvcPreviewRenderState#view} gets a renderer of its own.
 */
public final class LvcPreviewRenderer extends PictureInPictureRenderer<LvcPreviewRenderState>
{
    private static final float MAX_BLOCK_PIXELS = 64.0F;

    private final Map<Integer, LvcPreviewView> views = new HashMap<>();

    public static float maxScale(int guiScale)
    {
        return MAX_BLOCK_PIXELS / guiScale;
    }

    @Override
    public void prepare(LvcPreviewRenderState state, GuiRenderState guiState, FeatureRenderDispatcher dispatcher, int guiScale)
    {
        this.views.computeIfAbsent(state.view(), ignored -> new LvcPreviewView()).prepare(state, guiState, dispatcher, guiScale);
    }

    @Override
    protected void renderToTexture(LvcPreviewRenderState state, PoseStack poseStack, SubmitNodeCollector collector)
    {
        throw new UnsupportedOperationException("Previews are drawn by their own view");
    }

    @Override
    public Class<LvcPreviewRenderState> getRenderStateClass()
    {
        return LvcPreviewRenderState.class;
    }

    @Override
    protected String getTextureLabel()
    {
        return "gitmatica change previews";
    }

    @Override
    public void close()
    {
        this.views.values().forEach(LvcPreviewView::close);
        this.views.clear();
        super.close();
    }
}
