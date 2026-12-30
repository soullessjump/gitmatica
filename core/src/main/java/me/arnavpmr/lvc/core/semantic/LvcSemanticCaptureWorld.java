package me.arnavpmr.lvc.core.semantic;

import me.arnavpmr.lvc.core.capture.LvcWorldReader;
import me.arnavpmr.lvc.core.storage.LvcTrackedInventoryReader;

public interface LvcSemanticCaptureWorld
{
    String dimensionId();

    LvcTrackedInventoryReader trackedInventoryReader();

    <T> T capture(CaptureAction<T> action) throws Exception;

    @FunctionalInterface
    interface CaptureAction<T>
    {
        T run(LvcWorldReader reader, boolean capturesBlockEntities) throws Exception;
    }
}
