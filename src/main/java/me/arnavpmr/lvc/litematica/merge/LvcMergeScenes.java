package me.arnavpmr.lvc.litematica.merge;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import me.arnavpmr.lvc.core.git.LvcBranchMergeConflictResolution;
import me.arnavpmr.lvc.core.git.LvcMergeBlockPayload;
import me.arnavpmr.lvc.core.git.LvcMergeBlockSides;
import me.arnavpmr.lvc.core.git.LvcMergeConflict;
import me.arnavpmr.lvc.core.git.LvcMergeConflictException;
import me.arnavpmr.lvc.core.git.LvcMergeConflictReport;
import me.arnavpmr.lvc.core.git.LvcMergeSides;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.litematica.world.LvcSemanticWorldApplier;
import me.arnavpmr.lvc.mc.merge.LvcSplitStructures;
import me.arnavpmr.lvc.mc.preview.LvcPreviewHighlights;
import me.arnavpmr.lvc.mc.preview.LvcPreviewScene;
import me.arnavpmr.lvc.mc.preview.LvcPreviewStop;
import me.arnavpmr.lvc.mc.preview.LvcSceneMesh;
import me.arnavpmr.lvc.mc.preview.LvcSceneSnapshot;

/** The same place in the three merged versions and in what the merge makes of them. */
public record LvcMergeScenes(LvcPreviewScene yours, LvcPreviewScene base, LvcPreviewScene incoming, LvcPreviewScene result)
{
    public List<LvcPreviewScene> all()
    {
        return List.of(this.yours, this.base, this.incoming, this.result);
    }

    public boolean isOutdated()
    {
        return this.result.mesh().isOutdated();
    }

    /** Reads the commits and builds what is drawn, all in the background. The world is not looked at. */
    public static CompletableFuture<LvcMergeScenes> read(Lookup blocks, String siteId, LvcPreviewStop stop,
                                                         Map<BlockPos, Integer> colors)
    {
        LvcSceneSnapshot.TintSource tints = tints();
        return CompletableFuture.supplyAsync(() ->
        {
            LvcPreviewHighlights highlights = new LvcPreviewHighlights(stop.min(), colors);
            List<LvcPreviewScene> scenes = new ArrayList<>();

            for (Function<BlockPos, BlockState> side : List.of(blocks.side(siteId, LvcBranchMergeConflictResolution.YOURS),
                    blocks.side(siteId, LvcBranchMergeConflictResolution.BASE),
                    blocks.side(siteId, LvcBranchMergeConflictResolution.INCOMING), blocks.result(siteId)))
            {
                scenes.add(new LvcPreviewScene(new LvcSceneMesh(new LvcSceneSnapshot(stop.min(), pos ->
                {
                    BlockState state = side.apply(pos);
                    return state != null ? state : Blocks.AIR.defaultBlockState();
                }, tints)), highlights));
            }

            return new LvcMergeScenes(scenes.get(0), scenes.get(1), scenes.get(2), scenes.get(3));
        }, Util.backgroundExecutor());
    }

    /** Doors, beds and the like that the choices made so far would cut in two, by site. */
    public static CompletableFuture<List<BlockPos>> findSplitStructures(Lookup blocks, Collection<LvcMergeConflict> conflicts)
    {
        Map<String, List<BlockPos>> chosen = new HashMap<>();

        for (LvcMergeConflict conflict : conflicts)
        {
            if (conflict instanceof LvcMergeConflict.Block block && blocks.choices().containsKey(block.key()))
            {
                chosen.computeIfAbsent(block.siteId(), ignored -> new ArrayList<>()).add(LvcMergeSession.blockPos(block.position()));
            }
        }

        return CompletableFuture.supplyAsync(() ->
        {
            List<BlockPos> split = new ArrayList<>();
            chosen.forEach((siteId, positions) -> split.addAll(LvcSplitStructures.find(positions, blocks.decided(siteId),
                    List.of(blocks.side(siteId, LvcBranchMergeConflictResolution.YOURS),
                            blocks.side(siteId, LvcBranchMergeConflictResolution.BASE),
                            blocks.side(siteId, LvcBranchMergeConflictResolution.INCOMING)))));
            return List.copyOf(split);
        }, Util.backgroundExecutor());
    }

    // The versions have no biomes of their own, so grass and leaves get the colors of where the player is.
    private static LvcSceneSnapshot.TintSource tints()
    {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;

        if (level == null || minecraft.player == null)
        {
            return (pos, color) -> 0xFFFFFFFF;
        }

        BlockPos viewer = minecraft.player.blockPosition();
        return (pos, color) -> level.getBlockTint(viewer, color);
    }

    /** Looks blocks up in the merged versions; null where a version does not track the position. */
    public record Lookup(LvcMergeSides sides, LvcMergeConflictReport report,
                          Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices)
    {
        public Function<BlockPos, BlockState> side(String siteId, LvcBranchMergeConflictResolution side)
        {
            return pos -> state(this.block(siteId, pos).side(side));
        }

        public Function<BlockPos, BlockState> result(String siteId)
        {
            return pos -> this.merged(siteId, pos, false);
        }

        private Function<BlockPos, BlockState> decided(String siteId)
        {
            return pos -> this.merged(siteId, pos, true);
        }

        @Nullable
        private BlockState merged(String siteId, BlockPos pos, boolean hideOpen)
        {
            LvcIntPosition position = new LvcIntPosition(pos.getX(), pos.getY(), pos.getZ());

            if (!this.report.mayTrack(siteId, position))
            {
                return null;
            }

            LvcMergeBlockSides block = this.block(siteId, pos);
            LvcMergeBlockSides.Outcome outcome = block.outcome();
            LvcBranchMergeConflictResolution choice = outcome != LvcMergeBlockSides.Outcome.CONFLICT ? null :
                    this.choices.get(new LvcMergeConflict.Key(LvcMergeConflictException.Reason.BLOCK_PAYLOAD, siteId, null, position, null));
            // A container merged by slot is the same block on all sides; only its items differ.
            return hideOpen && outcome == LvcMergeBlockSides.Outcome.CONFLICT && choice == null ? null :
                    state(block.merged(outcome, choice == LvcBranchMergeConflictResolution.SLOTS ?
                            LvcBranchMergeConflictResolution.YOURS : choice));
        }

        private LvcMergeBlockSides block(String siteId, BlockPos pos)
        {
            try
            {
                return this.sides.block(siteId, new LvcIntPosition(pos.getX(), pos.getY(), pos.getZ()));
            }
            catch (IOException e)
            {
                throw new UncheckedIOException(e);
            }
        }

        @Nullable
        private static BlockState state(@Nullable LvcMergeBlockPayload payload)
        {
            try
            {
                return payload == null ? null : LvcSemanticWorldApplier.parseRestoreBlockState(payload.blockState());
            }
            catch (IOException e)
            {
                throw new UncheckedIOException(e);
            }
        }
    }
}
