package me.arnavpmr.lvc.litematica.capture;

import me.arnavpmr.lvc.mc.nbt.LvcMinecraftTrackedInventoryReader;
import me.arnavpmr.lvc.core.storage.LvcTrackedInventoryReader;
import me.arnavpmr.lvc.core.capture.LvcCapturePlanner;
import me.arnavpmr.lvc.core.capture.LvcWorldReader;
import me.arnavpmr.lvc.mc.capture.LvcBlockStateOnlyWorldReader;
import me.arnavpmr.lvc.mc.capture.LvcEntitySearchBox;
import me.arnavpmr.lvc.mc.capture.LvcServuxBulkEntityCache;
import me.arnavpmr.lvc.mc.capture.LvcWorldColumns;
import java.io.IOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import fi.dy.masa.litematica.data.EntityDataManager;
import fi.dy.masa.litematica.util.EntityUtils;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.model.LvcBlockBox;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcChunkCoordinate;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.core.model.LvcTurn;
import me.arnavpmr.lvc.mc.nbt.LvcBlockEntityTurns;
import me.arnavpmr.lvc.mc.nbt.LvcCanonicalNbt;
import me.arnavpmr.lvc.mc.nbt.LvcEntityNbt;

public final class LvcServuxWorldReader implements LvcWorldReader
{
    private final LvcBlockStateOnlyWorldReader blockStateReader;
    private final Level world;
    private final boolean requireFreshBulkReply;
    private final LvcTurn turn;

    public LvcServuxWorldReader(Level world)
    {
        this(world, false);
    }

    public LvcServuxWorldReader(Level world, boolean requireFreshBulkReply)
    {
        this(world, requireFreshBulkReply, LvcTurn.NONE);
    }

    private LvcServuxWorldReader(Level world, boolean requireFreshBulkReply, LvcTurn turn)
    {
        this.world = Objects.requireNonNull(world, "world");
        this.blockStateReader = new LvcBlockStateOnlyWorldReader(world).facing(turn);
        this.requireFreshBulkReply = requireFreshBulkReply;
        this.turn = turn;
    }

    @Override
    public LvcServuxWorldReader facing(LvcTurn turn)
    {
        return new LvcServuxWorldReader(this.world, this.requireFreshBulkReply, turn);
    }

    @Override
    public LvcTrackedInventoryReader trackedInventoryReader()
    {
        return LvcMinecraftTrackedInventoryReader.INSTANCE;
    }

    @Override
    public boolean canReadAt(LvcIntPosition worldPos)
    {
        if (!this.blockStateReader.canReadAt(worldPos))
        {
            return false;
        }

        return !this.requireFreshBulkReply || LvcServuxBulkEntityCache.hasReply(new ChunkPos(
                SectionPos.blockToSectionCoord(worldPos.x()),
                SectionPos.blockToSectionCoord(worldPos.z())));
    }

    @Override
    public String blockStateAt(LvcIntPosition worldPos) throws IOException
    {
        return this.blockStateReader.blockStateAt(worldPos);
    }

    @Override
    @Nullable
    public byte[] blockEntityNbtAt(LvcIntPosition worldPos) throws IOException
    {
        BlockPos pos = new BlockPos(worldPos.x(), worldPos.y(), worldPos.z());
        ChunkPos chunkPos = new ChunkPos(SectionPos.blockToSectionCoord(worldPos.x()),
                SectionPos.blockToSectionCoord(worldPos.z()));

        if (LvcServuxBulkEntityCache.hasReply(chunkPos))
        {
            CompoundTag fresh = LvcServuxBulkEntityCache.blockEntityAt(chunkPos, pos);
            return fresh != null && !fresh.isEmpty() ? LvcCanonicalNbt.encodeBlockEntity(LvcBlockEntityTurns.toProject(fresh, this.turn)) : null;
        }

        if (this.world.getBlockEntity(pos) == null)
        {
            return null;
        }

        CompoundTag cached = EntityDataManager.getInstance().getCache().getBlockEntityNbtFromCache(pos);

        if (cached != null && !cached.isEmpty())
        {
            return LvcCanonicalNbt.encodeBlockEntity(LvcBlockEntityTurns.toProject(cached, this.turn));
        }

        return null;
    }

    @Override
    public List<LvcChunk.EntityRecord> entityRecordsInChunk(LvcChunkCoordinate coordinate, LvcPlacementFrame frame,
                                                            BitSet mask, int sizeX, int sizeY, int sizeZ) throws IOException
    {
        List<ChunkPos> columns = LvcWorldColumns.of(coordinate, frame, sizeX, sizeY, sizeZ);

        if (columns.stream().allMatch(LvcServuxBulkEntityCache::hasReply))
        {
            return this.entityRecordsFromServuxBulk(coordinate, frame, mask, sizeX, sizeY, sizeZ, columns);
        }

        return this.entityRecordsFromClientWorld(coordinate, frame, mask, sizeX, sizeY, sizeZ);
    }

    private List<LvcChunk.EntityRecord> entityRecordsFromServuxBulk(LvcChunkCoordinate coordinate, LvcPlacementFrame frame,
                                                                    BitSet mask, int sizeX, int sizeY, int sizeZ,
                                                                    List<ChunkPos> columns) throws IOException
    {
        LvcIntPosition chunkMinProject = new LvcIntPosition(coordinate.x() * sizeX, coordinate.y() * sizeY, coordinate.z() * sizeZ);
        List<LvcChunk.EntityRecord> records = new ArrayList<>();
        Set<Integer> capturedRuntimeIds = new HashSet<>();
        Set<UUID> passengerUuids = this.nestedPassengerUuids(columns);
        int skippedRuntimeDuplicates = 0;
        int skippedPassengerEntries = 0;

        for (ChunkPos column : columns)
        {
            for (LvcServuxBulkEntityCache.Entry entry : LvcServuxBulkEntityCache.entriesFor(column))
            {
                CompoundTag entityNbt = entry.nbt();
                int runtimeId = entityNbt.getIntOr("entityId", Integer.MIN_VALUE);
                UUID entityUuid = this.entityUuid(entityNbt);

                if (runtimeId != Integer.MIN_VALUE && !capturedRuntimeIds.add(runtimeId))
                {
                    skippedRuntimeDuplicates++;
                    continue;
                }

                if (entityUuid != null && passengerUuids.contains(entityUuid))
                {
                    skippedPassengerEntries++;
                    continue;
                }

                if (entityNbt.contains("RootVehicle") || !entityNbt.contains("Pos"))
                {
                    continue;
                }

                Vec3 projectPos = servuxProjectPosition(entityNbt, entry.chunkPos(), entry.minY(), frame);
                int localX = floor(projectPos.x) - chunkMinProject.x();
                int localY = floor(projectPos.y) - chunkMinProject.y();
                int localZ = floor(projectPos.z) - chunkMinProject.z();

                if (localX < 0 || localX >= sizeX || localY < 0 || localY >= sizeY || localZ < 0 || localZ >= sizeZ)
                {
                    continue;
                }

                int maskIndex = LvcCapturePlanner.index(localX, localY, localZ, sizeX, sizeY);

                if (!mask.get(maskIndex))
                {
                    continue;
                }

                byte[] canonicalNbt = LvcEntityNbt.captureServuxBulkProjectRelative(entityNbt, entry.chunkPos(), entry.minY(), frame);

                if (canonicalNbt != null)
                {
                    records.add(new LvcChunk.EntityRecord(canonicalNbt));
                }
            }
        }

        LvcDiagnostics.debug("LvcServuxWorldReader: captured Servux bulk entities chunk={} columns={} records={} skippedRuntimeDuplicates={} skippedPassengerEntries={}",
                coordinate.key(), columns.size(), records.size(), skippedRuntimeDuplicates, skippedPassengerEntries);
        return records;
    }

    private Set<UUID> nestedPassengerUuids(List<ChunkPos> columns)
    {
        Set<UUID> uuids = new HashSet<>();

        for (ChunkPos column : columns)
        {
            for (LvcServuxBulkEntityCache.Entry entry : LvcServuxBulkEntityCache.entriesFor(column))
            {
                this.collectNestedPassengerUuids(entry.nbt(), uuids);
            }
        }

        return uuids;
    }

    private void collectNestedPassengerUuids(CompoundTag entityNbt, Set<UUID> uuids)
    {
        if (!entityNbt.contains("Passengers"))
        {
            return;
        }

        ListTag passengers = entityNbt.getListOrEmpty("Passengers");

        for (int i = 0; i < passengers.size(); i++)
        {
            CompoundTag passenger = passengers.getCompoundOrEmpty(i);
            UUID passengerUuid = this.entityUuid(passenger);

            if (passengerUuid != null)
            {
                uuids.add(passengerUuid);
            }

            this.collectNestedPassengerUuids(passenger, uuids);
        }
    }

    @Nullable
    private UUID entityUuid(CompoundTag entityNbt)
    {
        if (!entityNbt.contains("UUID"))
        {
            return null;
        }

        return entityNbt.read("UUID", UUIDUtil.AUTHLIB_CODEC,
                this.world.registryAccess().createSerializationContext(NbtOps.INSTANCE)).orElse(null);
    }

    private List<LvcChunk.EntityRecord> entityRecordsFromClientWorld(LvcChunkCoordinate coordinate, LvcPlacementFrame frame,
                                                                    BitSet mask, int sizeX, int sizeY, int sizeZ) throws IOException
    {
        LvcIntPosition chunkMinProject = new LvcIntPosition(coordinate.x() * sizeX, coordinate.y() * sizeY, coordinate.z() * sizeZ);
        AABB bounds = LvcEntitySearchBox.of(LvcBlockBox.ofSize(chunkMinProject, new LvcIntPosition(sizeX, sizeY, sizeZ)), frame);
        List<Entity> entities = this.world.getEntities((Entity) null, bounds, EntityUtils.NOT_PLAYER);
        List<LvcChunk.EntityRecord> records = new ArrayList<>();
        Set<UUID> captured = new HashSet<>();

        for (Entity entity : entities)
        {
            if (entity.isPassenger() || !captured.add(entity.getUUID()))
            {
                continue;
            }

            Vec3 projectPos = LvcEntityNbt.projectPosition(entity.position(), frame);
            int localX = floor(projectPos.x) - chunkMinProject.x();
            int localY = floor(projectPos.y) - chunkMinProject.y();
            int localZ = floor(projectPos.z) - chunkMinProject.z();

            if (localX < 0 || localX >= sizeX || localY < 0 || localY >= sizeY || localZ < 0 || localZ >= sizeZ)
            {
                continue;
            }

            int maskIndex = LvcCapturePlanner.index(localX, localY, localZ, sizeX, sizeY);

            if (!mask.get(maskIndex))
            {
                continue;
            }

            CompoundTag cached = EntityDataManager.getInstance().getCache().getEntityNbtFromCache(entity.getId());
            byte[] canonicalNbt = cached != null && !cached.isEmpty() ?
                    LvcEntityNbt.captureProjectRelative(cached, entity, this.world, frame) :
                    LvcEntityNbt.captureProjectRelative(entity, this.world, frame);

            if (canonicalNbt != null)
            {
                records.add(new LvcChunk.EntityRecord(canonicalNbt));
            }
        }

        return records;
    }

    private static Vec3 servuxProjectPosition(CompoundTag entityNbt, ChunkPos chunkPos, int minY, LvcPlacementFrame frame)
    {
        Vec3 requestRelativePos = fi.dy.masa.malilib.util.nbt.NbtUtils.getVec3dCodec(entityNbt, "Pos");
        return LvcEntityNbt.projectPosition(new Vec3(
                requestRelativePos.x + chunkPos.getMinBlockX(),
                requestRelativePos.y + minY,
                requestRelativePos.z + chunkPos.getMinBlockZ()), frame);
    }

    private static int floor(double value)
    {
        return (int) Math.floor(value);
    }
}
