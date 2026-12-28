package me.arnavpmr.lvc.core.world;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;

public interface LvcWorldWriter
{
    boolean clearBlock(LvcIntPosition worldPos) throws IOException;

    void restoreBlock(LvcIntPosition worldPos, String blockState, @Nullable byte[] canonicalBlockEntityNbt)
            throws IOException;

    int clearLiveEntities(LvcManifest.Site site, LvcPlacementFrame frame, MutationCallback beforeFirstMutation)
            throws IOException;

    int spawnStoredEntities(LvcPlacementFrame frame, LvcChunk chunk, Set<UUID> restoredEntityUuids) throws IOException;

    @FunctionalInterface
    interface MutationCallback
    {
        void beforeFirstMutation() throws IOException;
    }
}
