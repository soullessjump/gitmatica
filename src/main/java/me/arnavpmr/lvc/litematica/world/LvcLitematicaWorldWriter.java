package me.arnavpmr.lvc.litematica.world;

import java.io.IOException;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.core.model.LvcTurn;
import me.arnavpmr.lvc.core.world.LvcWorldWriter;
import me.arnavpmr.lvc.mc.world.LvcBlockPositions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

public final class LvcLitematicaWorldWriter implements LvcWorldWriter
{
    private final Level world;
    private final LvcTurn turn;

    public LvcLitematicaWorldWriter(Level world, LvcTurn turn)
    {
        this.world = Objects.requireNonNull(world, "world");
        this.turn = Objects.requireNonNull(turn, "turn");
    }

    @Override
    public boolean clearBlock(LvcIntPosition worldPos) throws IOException
    {
        return LvcSemanticWorldApplier.clearBlock(this.world, LvcBlockPositions.of(worldPos));
    }

    @Override
    public void restoreBlock(LvcIntPosition worldPos, String blockState, @Nullable byte[] canonicalBlockEntityNbt)
            throws IOException
    {
        BlockPos pos = LvcBlockPositions.of(worldPos);
        LvcSemanticWorldApplier.restoreBlock(this.world, pos, LvcSemanticWorldApplier.worldState(blockState, this.turn),
                LvcSemanticWorldApplier.decodeBlockEntity(canonicalBlockEntityNbt, pos, this.turn), canonicalBlockEntityNbt != null,
                true);
    }

    @Override
    public int clearLiveEntities(LvcManifest.Site site, LvcPlacementFrame frame, MutationCallback beforeFirstMutation)
            throws IOException
    {
        return LvcSemanticWorldApplier.clearLiveEntitiesInTrackedArea(site, frame, this.world,
                beforeFirstMutation::beforeFirstMutation);
    }

    @Override
    public int spawnStoredEntities(LvcPlacementFrame frame, LvcChunk chunk, Set<UUID> restoredEntityUuids)
            throws IOException
    {
        return LvcSemanticWorldApplier.spawnStoredEntitiesForChunk(this.world, frame, chunk, restoredEntityUuids);
    }
}
