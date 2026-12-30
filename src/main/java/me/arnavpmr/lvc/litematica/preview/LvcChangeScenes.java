package me.arnavpmr.lvc.litematica.preview;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.litematica.compare.LvcSchematicOverrideTarget;
import me.arnavpmr.lvc.litematica.overlay.LvcTrackingOverlayService;
import me.arnavpmr.lvc.mc.preview.LvcPreviewHighlights;
import me.arnavpmr.lvc.mc.preview.LvcPreviewScene;
import me.arnavpmr.lvc.mc.preview.LvcPreviewStop;
import me.arnavpmr.lvc.mc.preview.LvcSceneMesh;
import me.arnavpmr.lvc.mc.preview.LvcSceneSnapshot;

import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.placement.SubRegionPlacement.RequiredEnabled;
import fi.dy.masa.litematica.schematic.verifier.SchematicVerifier.BlockMismatch;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;

/** The same place as it is in the world and as the placement wants it. */
public record LvcChangeScenes(LvcPreviewScene world, LvcPreviewScene schematic, boolean incomplete)
{
    public boolean isOutdated()
    {
        return this.world.mesh().isOutdated();
    }

    /** Reads the blocks at once and builds what is drawn in the background. */
    public static CompletableFuture<LvcChangeScenes> read(ClientLevel level, SchematicPlacement placement,
                                                          @Nullable LvcSchematicOverrideTarget comparedBlocks,
                                                          LvcPreviewStop stop, Map<BlockPos, BlockMismatch> changes)
    {
        List<BoundingBox> boxes = placement.getSubRegionBoxes(RequiredEnabled.PLACEMENT_ENABLED).values().stream()
                .map(Box::toVanilla).toList();
        Reader reader = new Reader(level, SchematicWorldHandler.getSchematicWorld(), boxes, comparedBlocks, changes);
        LvcSceneSnapshot world = new LvcSceneSnapshot(stop.min(), reader::worldState, level::getBlockTint);
        LvcSceneSnapshot schematic = new LvcSceneSnapshot(stop.min(), reader::schematicState, level::getBlockTint);
        boolean incomplete = reader.incomplete;
        Map<BlockPos, Integer> colors = stop.changes().stream().collect(Collectors.toMap(pos -> pos, pos ->
                LvcTrackingOverlayService.semanticTrackingMismatchColor(changes.get(pos).mismatchType()).intValue));

        return CompletableFuture.supplyAsync(() ->
        {
            long start = System.nanoTime();
            LvcPreviewHighlights highlights = new LvcPreviewHighlights(stop.min(), colors);
            LvcSceneMesh worldMesh = new LvcSceneMesh(world);
            LvcSceneMesh schematicMesh = new LvcSceneMesh(schematic);
            LvcDiagnostics.debug("change preview built min={} worldQuads={} schematicQuads={} micros={}", stop.min(),
                    worldMesh.quads(), schematicMesh.quads(), (System.nanoTime() - start) / 1000);
            return new LvcChangeScenes(new LvcPreviewScene(worldMesh, highlights),
                    new LvcPreviewScene(schematicMesh, highlights), incomplete);
        }, Util.backgroundExecutor());
    }

    private static final class Reader
    {
        private final ClientLevel level;
        @Nullable private final WorldSchematic schematicWorld;
        private final List<BoundingBox> boxes;
        @Nullable private final LvcSchematicOverrideTarget comparedBlocks;
        private final Map<BlockPos, BlockMismatch> changes;
        private boolean incomplete;

        private Reader(ClientLevel level, @Nullable WorldSchematic schematicWorld, List<BoundingBox> boxes,
                       @Nullable LvcSchematicOverrideTarget comparedBlocks, Map<BlockPos, BlockMismatch> changes)
        {
            this.level = level;
            this.schematicWorld = schematicWorld;
            this.boxes = boxes;
            this.comparedBlocks = comparedBlocks;
            this.changes = changes;
        }

        private BlockState worldState(BlockPos pos)
        {
            // While versions are compared, the client's world may be showing the older one.
            if (this.comparedBlocks != null && this.comparedBlocks.contains(pos))
            {
                return this.comparedBlocks.state(pos);
            }

            // ClientLevel.hasChunk is always true.
            if (this.level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4))
            {
                return this.level.getBlockState(pos);
            }

            this.incomplete = true;
            BlockMismatch change = this.changes.get(pos);
            return change != null ? change.stateFound() : Blocks.AIR.defaultBlockState();
        }

        private BlockState schematicState(BlockPos pos)
        {
            if (this.boxes.stream().noneMatch(box -> box.isInside(pos)))
            {
                return this.worldState(pos);
            }

            if (this.schematicWorld != null && this.schematicWorld.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4))
            {
                BlockState state = this.schematicWorld.getBlockState(pos);
                return state.is(Blocks.STRUCTURE_VOID) ? this.worldState(pos) : state;
            }

            this.incomplete = true;
            BlockMismatch change = this.changes.get(pos);
            return change != null ? change.stateExpected() : this.worldState(pos);
        }
    }
}
