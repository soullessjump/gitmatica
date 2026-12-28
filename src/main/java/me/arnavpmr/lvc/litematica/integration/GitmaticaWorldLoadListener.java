package me.arnavpmr.lvc.litematica.integration;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

import fi.dy.masa.malilib.interfaces.IWorldLoadListener;
import me.arnavpmr.lvc.litematica.compare.LvcVersionCompare;
import me.arnavpmr.lvc.litematica.gui.LvcInterruptedOperationPrompts;
import me.arnavpmr.lvc.litematica.integration.placement.LvcPlacementLockGuard;
import me.arnavpmr.lvc.litematica.integration.selection.LvcSubRegionEditSession;
import me.arnavpmr.lvc.litematica.overlay.LvcPersistedStructuralDiffRestorer;
import me.arnavpmr.lvc.litematica.overlay.LvcManualOriginMarkerRegistry;
import me.arnavpmr.lvc.litematica.overlay.LvcSubRegionStructuralDiffRegistry;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import me.arnavpmr.lvc.litematica.task.LvcTaskWorldFence;

final class GitmaticaWorldLoadListener implements IWorldLoadListener
{
    @Override
    public void onWorldLoadPre(
            @Nullable ClientLevel worldBefore,
            @Nullable ClientLevel worldAfter,
            Minecraft minecraft)
    {
        if (worldBefore != null)
        {
            LvcVersionCompare.onWorldUnload();
            LvcPlacementLockGuard.lockAll();
            LvcSubRegionEditSession.clear();
            LvcPersistedStructuralDiffRestorer.clear();
            LvcManualOriginMarkerRegistry.clear();
            LvcSubRegionStructuralDiffRegistry.clear();
            LvcTaskWorldFence.abortActiveOperationForWorldUnload();
        }
    }

    @Override
    public void onWorldLoadPost(
            @Nullable ClientLevel worldBefore,
            @Nullable ClientLevel worldAfter,
            Minecraft minecraft)
    {
        if (worldAfter != null)
        {
            LvcManualOriginMarkerRegistry.refreshAllLoaded();
            LvcInterruptedOperationPrompts.cancelInterruptedNonWorldOperationsOnWorldJoin(minecraft);
        }
    }
}
