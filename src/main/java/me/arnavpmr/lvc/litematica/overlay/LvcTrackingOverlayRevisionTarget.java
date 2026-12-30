package me.arnavpmr.lvc.litematica.overlay;

import javax.annotation.Nullable;

public record LvcTrackingOverlayRevisionTarget(String headCommitId, @Nullable String sourceCommitId,
                                               boolean airSchematic)
{
}
