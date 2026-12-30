package me.arnavpmr.lvc.litematica.importer;

import me.arnavpmr.lvc.mc.nbt.LvcMinecraftTrackedInventoryReader;
import me.arnavpmr.lvc.core.storage.LvcTrackedInventoryReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import me.arnavpmr.lvc.core.capture.LvcCapturePlanner;
import me.arnavpmr.lvc.mc.capture.LvcMinecraftWorldReader;
import me.arnavpmr.lvc.core.capture.LvcWorldReader;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcChunkCoordinate;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.litematica.project.LvcProjectPositions;
import me.arnavpmr.lvc.mc.nbt.LvcCanonicalNbt;
import me.arnavpmr.lvc.mc.nbt.LvcEntityNbt;

import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.container.LitematicaBlockStateContainer;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.util.PositionUtils;
import fi.dy.masa.malilib.util.data.tag.CompoundData;
import fi.dy.masa.malilib.util.data.tag.converter.DataConverterNbt;

public final class LvcLitematicImportSource
{
    static final int PROBLEM_SAMPLE_LIMIT = 8;

    private final List<SourceRegion> regions;
    private final List<byte[]> entities;
    private final List<String> problems;

    private LvcLitematicImportSource(List<SourceRegion> regions, List<byte[]> entities, List<String> problems)
    {
        this.regions = List.copyOf(regions);
        this.entities = List.copyOf(entities);
        this.problems = List.copyOf(problems);
    }

    public static LvcLitematicImportSource read(LitematicaSchematic schematic) throws IOException
    {
        Objects.requireNonNull(schematic, "schematic");
        List<String> problems = new ArrayList<>();
        List<SourceRegion> regions = new ArrayList<>();

        for (Map.Entry<String, Box> entry : schematic.getAreas().entrySet())
        {
            SourceRegion region = readRegion(schematic, entry.getKey(), entry.getValue(), problems);

            if (region != null)
            {
                regions.add(region);
            }
        }

        if (regions.isEmpty() && problems.isEmpty())
        {
            problems.add("The schematic has no sub-regions");
        }

        regions.sort(Comparator.comparing(SourceRegion::name));
        findOverlapConflicts(regions, problems);
        List<byte[]> entities = readEntities(schematic, regions, problems);
        return new LvcLitematicImportSource(regions, entities, problems);
    }

    public List<String> problems()
    {
        return this.problems;
    }

    public List<LvcManifest.Region> manifestRegions()
    {
        return this.regions.stream()
                .map(region -> new LvcManifest.Region(
                        region.name(),
                        LvcProjectPositions.blockPosToList(region.min()),
                        LvcProjectPositions.blockPosToList(region.size())))
                .toList();
    }

    public LvcWorldReader reader(LvcIntPosition placementOrigin)
    {
        return new Reader(Objects.requireNonNull(placementOrigin, "placementOrigin"));
    }

    @Nullable
    private static SourceRegion readRegion(LitematicaSchematic schematic, @Nullable String name, Box box,
                                           List<String> problems) throws IOException
    {
        if (name == null || name.isBlank())
        {
            problems.add("A sub-region has no name");
            return null;
        }

        BlockPos pos1 = box.getPos1();
        BlockPos pos2 = box.getPos2();
        LitematicaBlockStateContainer container = schematic.getSubRegionContainer(name);

        if (pos1 == null || pos2 == null || container == null)
        {
            problems.add("Sub-region " + name + " has no readable block data");
            return null;
        }

        BlockPos min = PositionUtils.getMinCorner(pos1, pos2);
        BlockPos size = PositionUtils.getMaxCorner(pos1, pos2).subtract(min).offset(1, 1, 1);
        Vec3i containerSize = container.getSize();

        if (containerSize.getX() != size.getX() || containerSize.getY() != size.getY() ||
                containerSize.getZ() != size.getZ())
        {
            problems.add("Sub-region " + name + " has block data that does not match its size");
            return null;
        }

        Map<BlockPos, byte[]> blockEntities = new HashMap<>();
        Map<BlockPos, CompoundData> sourceBlockEntities = schematic.getBlockEntityMapForRegion(name);

        if (sourceBlockEntities != null)
        {
            for (Map.Entry<BlockPos, CompoundData> entry : sourceBlockEntities.entrySet())
            {
                BlockPos local = entry.getKey();
                BlockPos projectPos = min.offset(local);

                if (!entry.getValue().containsLenient("id"))
                {
                    problems.add("Block entity in sub-region " + name + " at " + describe(projectPos) + " has no type");
                    continue;
                }

                try
                {
                    blockEntities.put(local, LvcCanonicalNbt.encodeBlockEntity(DataConverterNbt.toVanillaCompound(entry.getValue())));
                }
                catch (IOException | RuntimeException e)
                {
                    problems.add("Block entity in sub-region " + name + " at " + describe(projectPos) +
                            " cannot be read: " + e.getMessage());
                }
            }
        }

        return new SourceRegion(name, min, size, schematic.getSubRegionPosition(name), container, blockEntities);
    }

    private static void findOverlapConflicts(List<SourceRegion> regions, List<String> problems)
    {
        for (int i = 0; i < regions.size(); i++)
        {
            for (int j = i + 1; j < regions.size(); j++)
            {
                findOverlapConflicts(regions.get(i), regions.get(j), problems);
            }
        }
    }

    private static void findOverlapConflicts(SourceRegion first, SourceRegion second, List<String> problems)
    {
        BlockPos min = new BlockPos(
                Math.max(first.min().getX(), second.min().getX()),
                Math.max(first.min().getY(), second.min().getY()),
                Math.max(first.min().getZ(), second.min().getZ()));
        BlockPos max = new BlockPos(
                Math.min(first.max().getX(), second.max().getX()),
                Math.min(first.max().getY(), second.max().getY()),
                Math.min(first.max().getZ(), second.max().getZ()));
        int conflicts = 0;

        for (int y = min.getY(); y <= max.getY(); y++)
        {
            for (int z = min.getZ(); z <= max.getZ(); z++)
            {
                for (int x = min.getX(); x <= max.getX(); x++)
                {
                    BlockPos pos = new BlockPos(x, y, z);

                    if (first.blockStateAt(pos).equals(second.blockStateAt(pos)) &&
                            Arrays.equals(first.blockEntityAt(pos), second.blockEntityAt(pos)))
                    {
                        continue;
                    }

                    if (conflicts < PROBLEM_SAMPLE_LIMIT)
                    {
                        problems.add("Overlapping sub-regions " + first.name() + " and " + second.name() +
                                " hold different blocks at " + describe(pos));
                    }

                    conflicts++;
                }
            }
        }

        if (conflicts > PROBLEM_SAMPLE_LIMIT)
        {
            problems.add("Overlapping sub-regions " + first.name() + " and " + second.name() + " disagree at " +
                    (conflicts - PROBLEM_SAMPLE_LIMIT) + " more positions");
        }
    }

    private static List<byte[]> readEntities(LitematicaSchematic schematic, List<SourceRegion> regions,
                                             List<String> problems)
    {
        List<byte[]> entities = new ArrayList<>();
        Map<String, byte[]> byIdentity = new HashMap<>();

        for (SourceRegion region : regions)
        {
            List<LitematicaSchematic.EntityInfo> sourceEntities = schematic.getEntityListForRegion(region.name());

            if (sourceEntities == null)
            {
                continue;
            }

            for (LitematicaSchematic.EntityInfo info : sourceEntities)
            {
                CompoundTag tag = DataConverterNbt.toVanillaCompound(info.nbt());
                String type = tag.getStringOr("id", "");
                byte[] canonical;

                try
                {
                    canonical = LvcEntityNbt.canonicalFromSchematicRegion(tag, toPosition(region.position()));
                }
                catch (IOException | RuntimeException e)
                {
                    problems.add("Entity " + type + " in sub-region " + region.name() + " cannot be read: " +
                            e.getMessage());
                    continue;
                }

                if (canonical == null)
                {
                    problems.add("Entity in sub-region " + region.name() + " has no type or position");
                    continue;
                }

                String identity = tag.getIntArray("UUID")
                        .map(Arrays::toString)
                        .orElse(Arrays.toString(canonical));
                byte[] previous = byIdentity.putIfAbsent(identity, canonical);

                if (previous == null)
                {
                    entities.add(canonical);
                }
                else if (!Arrays.equals(previous, canonical))
                {
                    problems.add("Overlapping sub-regions hold different copies of entity " + type);
                }
            }
        }

        return entities;
    }

    private static LvcIntPosition toPosition(BlockPos pos)
    {
        return new LvcIntPosition(pos.getX(), pos.getY(), pos.getZ());
    }

    private static String describe(BlockPos pos)
    {
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    private record SourceRegion(String name, BlockPos min, BlockPos size, BlockPos position,
                                LitematicaBlockStateContainer container, Map<BlockPos, byte[]> blockEntities)
    {
        BlockPos max()
        {
            return this.min.offset(this.size.getX() - 1, this.size.getY() - 1, this.size.getZ() - 1);
        }

        boolean contains(BlockPos pos)
        {
            BlockPos max = this.max();
            return pos.getX() >= this.min.getX() && pos.getX() <= max.getX() &&
                    pos.getY() >= this.min.getY() && pos.getY() <= max.getY() &&
                    pos.getZ() >= this.min.getZ() && pos.getZ() <= max.getZ();
        }

        String blockStateAt(BlockPos pos)
        {
            BlockPos local = pos.subtract(this.min);
            return LvcMinecraftWorldReader.blockStateString(
                    this.container.get(local.getX(), local.getY(), local.getZ()));
        }

        @Nullable
        byte[] blockEntityAt(BlockPos pos)
        {
            return this.blockEntities.get(pos.subtract(this.min));
        }
    }

    private final class Reader implements LvcWorldReader
    {
        private final LvcIntPosition origin;

        private Reader(LvcIntPosition origin)
        {
            this.origin = origin;
        }

        @Override
        public LvcTrackedInventoryReader trackedInventoryReader()
        {
            return LvcMinecraftTrackedInventoryReader.INSTANCE;
        }

        @Override
        public String blockStateAt(LvcIntPosition worldPos)
        {
            BlockPos pos = this.projectPos(worldPos);
            SourceRegion region = this.regionAt(pos);
            return region == null ? "minecraft:air" : region.blockStateAt(pos);
        }

        @Override
        @Nullable
        public byte[] blockEntityNbtAt(LvcIntPosition worldPos)
        {
            BlockPos pos = this.projectPos(worldPos);
            SourceRegion region = this.regionAt(pos);
            return region == null ? null : region.blockEntityAt(pos);
        }

        @Override
        public List<LvcChunk.EntityRecord> entityRecordsInChunk(LvcChunkCoordinate coordinate, LvcPlacementFrame frame,
                                                                BitSet mask, int sizeX, int sizeY, int sizeZ)
                throws IOException
        {
            List<LvcChunk.EntityRecord> records = new ArrayList<>();

            for (byte[] entity : LvcLitematicImportSource.this.entities)
            {
                Vec3 pos = LvcEntityNbt.position(entity);
                int localX = (int) Math.floor(pos.x) - coordinate.x() * sizeX;
                int localY = (int) Math.floor(pos.y) - coordinate.y() * sizeY;
                int localZ = (int) Math.floor(pos.z) - coordinate.z() * sizeZ;

                if (localX < 0 || localX >= sizeX || localY < 0 || localY >= sizeY || localZ < 0 || localZ >= sizeZ ||
                        !mask.get(LvcCapturePlanner.index(localX, localY, localZ, sizeX, sizeY)))
                {
                    continue;
                }

                records.add(new LvcChunk.EntityRecord(entity));
            }

            return records;
        }

        private BlockPos projectPos(LvcIntPosition worldPos)
        {
            return new BlockPos(worldPos.x() - this.origin.x(), worldPos.y() - this.origin.y(),
                    worldPos.z() - this.origin.z());
        }

        @Nullable
        private SourceRegion regionAt(BlockPos pos)
        {
            for (SourceRegion region : LvcLitematicImportSource.this.regions)
            {
                if (region.contains(pos))
                {
                    return region;
                }
            }

            return null;
        }
    }
}
