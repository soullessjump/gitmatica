package me.arnavpmr.lvc.mc.preview;

import javax.annotation.Nullable;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;

public record LvcPreviewRenderState(int view, LvcPreviewScene scene, float yaw, float pitch, float scale, int x0, int y0, int x1, int y1,
                                    @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds)
        implements PictureInPictureRenderState
{
    public LvcPreviewRenderState(int view, LvcPreviewScene scene, float yaw, float pitch, float scale, int x0, int y0, int x1, int y1,
                                 @Nullable ScreenRectangle scissorArea)
    {
        this(view, scene, yaw, pitch, scale, x0, y0, x1, y1, scissorArea,
                PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissorArea));
    }
}
