package me.arnavpmr.lvc.core.storage;

import java.io.IOException;
import javax.annotation.Nullable;

@FunctionalInterface
public interface LvcTrackedInventoryReader
{
    // Part of every tracked chunk hash: the returned bytes must stay identical across versions.
    @Nullable
    byte[] trackedContent(byte[] canonicalBlockEntityNbt) throws IOException;
}
