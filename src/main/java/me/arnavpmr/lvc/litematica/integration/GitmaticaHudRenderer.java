package me.arnavpmr.lvc.litematica.integration;

import java.util.function.Supplier;

import net.minecraft.util.profiling.ProfilerFiller;

import fi.dy.masa.malilib.interfaces.IRenderer;
import fi.dy.masa.malilib.render.GuiContext;
import me.arnavpmr.lvc.core.LvcReference;
import me.arnavpmr.lvc.litematica.compare.LvcVersionCompareHud;
import me.arnavpmr.lvc.litematica.gui.LvcGuiMessages;
import me.arnavpmr.lvc.litematica.integration.placement.LvcPlacementLockGuard;

final class GitmaticaHudRenderer implements IRenderer
{
    @Override
    public void onExtractGuiOverlayPost(GuiContext context, float partialTicks, ProfilerFiller profiler)
    {
        LvcVersionCompareHud.render(context);
        LvcPlacementLockGuard.renderHud(context);
        LvcGuiMessages.renderInGameMessages(context);
    }

    @Override
    public Supplier<String> getProfilerSectionSupplier()
    {
        return () -> LvcReference.MOD_ID + "_render_handler";
    }
}
