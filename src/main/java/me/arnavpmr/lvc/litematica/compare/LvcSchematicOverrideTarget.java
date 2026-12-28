package me.arnavpmr.lvc.litematica.compare;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import me.arnavpmr.lvc.core.compare.LvcComparePlan;
import me.arnavpmr.lvc.core.git.LvcGitTreeReader;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.core.storage.LvcChunkStore;
import me.arnavpmr.lvc.litematica.project.LvcProjectPositions;
import me.arnavpmr.lvc.litematica.semantic.LvcSemanticSchematicBuilder;
import me.arnavpmr.lvc.mc.world.LvcBlockPositions;
import me.arnavpmr.lvc.mc.world.LvcClientWorldOverride;

import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.container.LitematicaBlockStateContainer;
import fi.dy.masa.malilib.util.data.tag.CompoundData;
import fi.dy.masa.malilib.util.data.tag.converter.DataConverterNbt;

public final class LvcSchematicOverrideTarget implements LvcClientWorldOverride.Target
{
    private final List<Region> regions = new ArrayList<>();
    private final Set<Long> chunks = new HashSet<>();

    private LvcSchematicOverrideTarget(LitematicaSchematic schematic, BlockPos origin)
    {
        for (String name : schematic.getAreas().keySet())
        {
            LitematicaBlockStateContainer container = schematic.getSubRegionContainer(name);
            Map<BlockPos, CompoundData> blockEntities = schematic.getBlockEntityMapForRegion(name);
            BlockPos position = schematic.getSubRegionPosition(name);

            if (container == null || position == null)
            {
                continue;
            }

            Region region = new Region(origin.offset(position), container, blockEntities != null ? blockEntities : Map.of());
            this.regions.add(region);

            for (int x = region.min().getX() >> 4; x <= region.max().getX() >> 4; x++)
            {
                for (int z = region.min().getZ() >> 4; z <= region.max().getZ() >> 4; z++)
                {
                    this.chunks.add(ChunkPos.pack(x, z));
                }
            }
        }
    }

    public static LvcSchematicOverrideTarget build(Path repositoryDirectory, LvcComparePlan.Side side, LvcPlacementFrame frame)
            throws IOException
    {
        try (Git git = Git.open(repositoryDirectory.toFile());
             RevWalk walk = new RevWalk(git.getRepository()))
        {
            RevCommit commit = LvcGitTreeReader.resolveCommit(git.getRepository(), walk, side.commitId());
            BlockPos origin = LvcBlockPositions.of(frame.origin());
            LvcSitePlacement placement = new LvcSitePlacement(side.manifest().site(side.siteId()).dimension(),
                    LvcProjectPositions.blockPosToList(origin), frame.turn());
            LitematicaSchematic schematic = LvcSemanticSchematicBuilder.buildWorldAlignedSchematic(side.manifest(), side.siteId(), placement,
                    objectId ->
                    {
                        byte[] bytes = LvcGitTreeReader.readCommitFile(git.getRepository(), commit,
                                LvcChunkStore.objectRepositoryPath(objectId));

                        if (bytes == null)
                        {
                            throw new IOException("Commit " + commit.getName() + " is missing LVC object: " + objectId);
                        }

                        return bytes;
                    });
            return new LvcSchematicOverrideTarget(schematic, origin);
        }
    }

    @Override
    public Set<Long> chunks()
    {
        return this.chunks;
    }

    @Override
    public boolean contains(BlockPos pos)
    {
        return this.regionAt(pos) != null;
    }

    @Override
    public BlockState state(BlockPos pos)
    {
        Region region = this.regionAt(pos);

        if (region == null)
        {
            return Blocks.AIR.defaultBlockState();
        }

        BlockState state = region.container().get(pos.getX() - region.min().getX(), pos.getY() - region.min().getY(),
                pos.getZ() - region.min().getZ());
        return state.is(Blocks.STRUCTURE_VOID) ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override
    @Nullable
    public CompoundTag blockEntity(BlockPos pos)
    {
        Region region = this.regionAt(pos);
        CompoundData data = region != null ? region.blockEntities().get(pos.subtract(region.min())) : null;
        return data != null ? DataConverterNbt.toVanillaCompound(data) : null;
    }

    @Override
    public void forEachIn(ChunkPos chunk, Consumer<BlockPos> consumer)
    {
        int chunkMinX = chunk.x() << 4;
        int chunkMinZ = chunk.z() << 4;

        for (Region region : this.regions)
        {
            BlockPos from = new BlockPos(Math.max(region.min().getX(), chunkMinX), region.min().getY(),
                    Math.max(region.min().getZ(), chunkMinZ));
            BlockPos to = new BlockPos(Math.min(region.max().getX(), chunkMinX + 15), region.max().getY(),
                    Math.min(region.max().getZ(), chunkMinZ + 15));

            if (from.getX() <= to.getX() && from.getZ() <= to.getZ())
            {
                BlockPos.betweenClosed(from, to).forEach(consumer);
            }
        }
    }

    @Nullable
    private Region regionAt(BlockPos pos)
    {
        for (Region region : this.regions)
        {
            if (pos.getX() >= region.min().getX() && pos.getX() <= region.max().getX() &&
                    pos.getY() >= region.min().getY() && pos.getY() <= region.max().getY() &&
                    pos.getZ() >= region.min().getZ() && pos.getZ() <= region.max().getZ())
            {
                return region;
            }
        }

        return null;
    }

    private record Region(BlockPos min, BlockPos max, LitematicaBlockStateContainer container,
                          Map<BlockPos, CompoundData> blockEntities)
    {
        private Region(BlockPos min, LitematicaBlockStateContainer container, Map<BlockPos, CompoundData> blockEntities)
        {
            this(min, min.offset(lastIndex(container.getSize())), container, blockEntities);
        }

        private static Vec3i lastIndex(Vec3i size)
        {
            return new Vec3i(size.getX() - 1, size.getY() - 1, size.getZ() - 1);
        }
    }
}
