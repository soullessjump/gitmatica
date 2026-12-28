package me.arnavpmr.lvc.litematica.semantic;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.LitematicaSchematic.EntityInfo;
import fi.dy.masa.litematica.schematic.container.LitematicaBlockStateContainer;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.util.BlockUtils;
import fi.dy.masa.malilib.util.data.tag.CompoundData;
import fi.dy.masa.malilib.util.data.tag.converter.DataConverterNbt;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.capture.LvcCapturePlanner;
import me.arnavpmr.lvc.core.model.LvcBlockBox;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcChunkCoordinate;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.core.model.LvcTurn;
import me.arnavpmr.lvc.core.storage.LvcChunkCodec;
import me.arnavpmr.lvc.core.storage.LvcChunkStore;
import me.arnavpmr.lvc.mc.nbt.LvcBlockEntityTurns;
import me.arnavpmr.lvc.mc.nbt.LvcEntityNbt;
import me.arnavpmr.lvc.mc.world.LvcBlockTurns;
import me.arnavpmr.lvc.litematica.util.LvcLootTablePreview;

public final class LvcSemanticSchematicBuilder
{
    private LvcSemanticSchematicBuilder()
    {
    }

    public static LitematicaSchematic buildWorkingTreeSchematic(Path repositoryDirectory, LvcManifest manifest,
                                                         String siteId, LvcSitePlacement placement) throws IOException
    {
        return buildWorkingTreeSchematic(repositoryDirectory, manifest, siteId, placement, null);
    }

    public static LitematicaSchematic buildWorkingTreeSchematic(Path repositoryDirectory, LvcManifest manifest,
                                                         String siteId, LvcSitePlacement placement,
                                                         @javax.annotation.Nullable ServerLevel lootPreviewWorld) throws IOException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        return buildSchematic(manifest, siteId, placement,
                objectId -> LvcChunkStore.readObject(repositoryDirectory, objectId), lootPreviewWorld);
    }

    public static LitematicaSchematic buildSchematic(LvcManifest manifest, String siteId, LvcSitePlacement placement,
                                              ChunkObjectReader objectReader) throws IOException
    {
        return buildSchematic(manifest, siteId, placement, objectReader, null);
    }

    public static LitematicaSchematic buildSchematic(LvcManifest manifest, String siteId, LvcSitePlacement placement,
                                              ChunkObjectReader objectReader,
                                              @javax.annotation.Nullable ServerLevel lootPreviewWorld) throws IOException
    {
        return finish(beginSchematicBuild(manifest, siteId, placement, objectReader, lootPreviewWorld));
    }

    public static LitematicaSchematic buildWorldAlignedSchematic(LvcManifest manifest, String siteId, LvcSitePlacement placement,
                                                                 ChunkObjectReader objectReader) throws IOException
    {
        return finish(beginWorldAlignedBuild(manifest, siteId, placement, objectReader, null));
    }

    private static LitematicaSchematic finish(BuildSession session) throws IOException
    {
        while (!session.isComplete())
        {
            session.processNextChunk();
        }

        return session.result();
    }

    public static BuildSession beginSchematicBuild(LvcManifest manifest, String siteId, LvcSitePlacement placement,
                                                   ChunkObjectReader objectReader) throws IOException
    {
        return beginSchematicBuild(manifest, siteId, placement, objectReader, null);
    }

    public static BuildSession beginSchematicBuild(LvcManifest manifest, String siteId, LvcSitePlacement placement,
                                                   ChunkObjectReader objectReader,
                                                   @javax.annotation.Nullable ServerLevel lootPreviewWorld) throws IOException
    {
        return beginSchematicBuild(manifest, siteId, placement, objectReader, lootPreviewWorld, null);
    }

    public static BuildSession beginSchematicBuild(LvcManifest manifest, String siteId, LvcSitePlacement placement,
                                                   ChunkObjectReader objectReader,
                                                   @javax.annotation.Nullable ServerLevel lootPreviewWorld,
                                                   @javax.annotation.Nullable BlockInclusionPredicate blockInclusionPredicate) throws IOException
    {
        return beginSchematicBuild(manifest, siteId, placement, objectReader, lootPreviewWorld, blockInclusionPredicate,
                blockPosFromList(placement.origin()), LvcTurn.NONE);
    }

    /** The content is already turned, so the result goes into the world as an unturned placement at the origin. */
    public static BuildSession beginWorldAlignedBuild(LvcManifest manifest, String siteId, LvcSitePlacement placement,
                                                      ChunkObjectReader objectReader,
                                                      @javax.annotation.Nullable BlockInclusionPredicate blockInclusionPredicate) throws IOException
    {
        return beginSchematicBuild(manifest, siteId, placement, objectReader, null, blockInclusionPredicate,
                blockPosFromList(placement.origin()), placement.turn());
    }

    public static BuildSession beginExportBuild(LvcManifest manifest, String siteId, LvcSitePlacement placement,
                                                ChunkObjectReader objectReader,
                                                @javax.annotation.Nullable BlockPos schematicOrigin) throws IOException
    {
        return beginSchematicBuild(manifest, siteId, placement, objectReader, null, null, schematicOrigin, LvcTurn.NONE);
    }

    private static BuildSession beginSchematicBuild(LvcManifest manifest, String siteId, LvcSitePlacement placement,
                                                    ChunkObjectReader objectReader,
                                                    @javax.annotation.Nullable ServerLevel lootPreviewWorld,
                                                    @javax.annotation.Nullable BlockInclusionPredicate blockInclusionPredicate,
                                                    @javax.annotation.Nullable BlockPos schematicOrigin,
                                                    LvcTurn turn) throws IOException
    {
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(siteId, "siteId");
        Objects.requireNonNull(placement, "placement");
        Objects.requireNonNull(objectReader, "objectReader");

        LvcManifest.Site site = manifest.site(siteId);

        if (site.regions().isEmpty())
        {
            throw new IOException("LVC project has no sub-regions to load as a schematic");
        }

        List<RegionView> regions = createRegionViews(site, turn);
        AreaSelection selection = createSelection(manifest.name(), placement, regions);
        selection.setExplicitOrigin(schematicOrigin);
        LitematicaSchematic schematic = LitematicaSchematic.createEmptySchematic(selection, "LVC");

        if (schematic == null)
        {
            throw new IOException("Failed to create semantic LVC schematic");
        }

        return new BuildSession(manifest.name(), site, objectReader, schematic, regions, placement.frame(), turn, lootPreviewWorld,
                blockInclusionPredicate);
    }

    public static LitematicaSchematic buildAirSchematic(LvcManifest manifest, String siteId,
                                                        LvcSitePlacement placement) throws IOException
    {
        return buildAirSchematic(manifest, siteId, placement, LvcTurn.NONE);
    }

    public static LitematicaSchematic buildWorldAlignedAirSchematic(LvcManifest manifest, String siteId,
                                                                    LvcSitePlacement placement) throws IOException
    {
        return buildAirSchematic(manifest, siteId, placement, placement.turn());
    }

    private static LitematicaSchematic buildAirSchematic(LvcManifest manifest, String siteId,
                                                         LvcSitePlacement placement, LvcTurn turn) throws IOException
    {
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(siteId, "siteId");
        Objects.requireNonNull(placement, "placement");

        LvcManifest.Site site = manifest.site(siteId);

        if (site.regions().isEmpty())
        {
            throw new IOException("LVC project has no sub-regions to clear");
        }

        LitematicaSchematic schematic = LitematicaSchematic.createEmptySchematic(
                createSelection(manifest.name(), placement, createRegionViews(site, turn)), "LVC");

        if (schematic == null)
        {
            throw new IOException("Failed to create semantic LVC clear schematic");
        }

        schematic.getMetadata().setName(manifest.name());
        schematic.getMetadata().setTimeCreated(System.currentTimeMillis());
        schematic.getMetadata().setTimeModifiedToNow();
        return schematic;
    }

    public static final class BuildSession
    {
        private final String projectName;
        private final ChunkObjectReader objectReader;
        private final LitematicaSchematic schematic;
        private final List<RegionView> regions;
        private final List<Map.Entry<String, String>> chunkRefs;
        private final Map<String, LitematicaBlockStateContainer> containers;
        private final Map<String, Map<BlockPos, CompoundData>> blockEntityMaps;
        private final Map<String, List<EntityInfo>> entityLists;
        private final Map<LvcChunkCoordinate, List<RegionView>> regionsByChunk;
        private final Map<String, BlockState> blockStateCache = new HashMap<>();
        private final LvcPlacementFrame worldFrame;
        private final LvcTurn turn;
        @javax.annotation.Nullable private final ServerLevel lootPreviewWorld;
        private int nextChunkIndex;
        private int blockEntityCount;
        private int entityCount;
        private int promotedContainerComponents;
        private int materializedContainerLootTables;
        private int failedContainerLootTables;
        private int includedBlocks;
        private int structureVoidBlocks;
        @javax.annotation.Nullable private final BlockInclusionPredicate blockInclusionPredicate;

        private BuildSession(String projectName, LvcManifest.Site site, ChunkObjectReader objectReader,
                             LitematicaSchematic schematic, List<RegionView> regions, LvcPlacementFrame worldFrame, LvcTurn turn,
                             @javax.annotation.Nullable ServerLevel lootPreviewWorld,
                             @javax.annotation.Nullable BlockInclusionPredicate blockInclusionPredicate) throws IOException
        {
            this.projectName = Objects.requireNonNull(projectName, "projectName");
            this.objectReader = Objects.requireNonNull(objectReader, "objectReader");
            this.schematic = Objects.requireNonNull(schematic, "schematic");
            this.regions = List.copyOf(Objects.requireNonNull(regions, "regions"));
            this.chunkRefs = List.copyOf(site.fullHashes().entrySet());
            this.containers = createContainerMap(schematic, this.regions);
            this.blockEntityMaps = createBlockEntityMap(schematic, this.regions);
            this.entityLists = createEntityListMap(schematic, this.regions);
            this.regionsByChunk = createRegionsByChunk(this.regions);
            this.worldFrame = Objects.requireNonNull(worldFrame, "worldFrame");
            this.turn = Objects.requireNonNull(turn, "turn");
            this.lootPreviewWorld = lootPreviewWorld;
            this.blockInclusionPredicate = blockInclusionPredicate;
        }

        public boolean isComplete()
        {
            return this.nextChunkIndex >= this.chunkRefs.size();
        }

        public int processedChunks()
        {
            return this.nextChunkIndex;
        }

        public int totalChunks()
        {
            return this.chunkRefs.size();
        }

        public int includedBlocks()
        {
            return this.includedBlocks;
        }

        public int structureVoidBlocks()
        {
            return this.structureVoidBlocks;
        }

        public void processNextChunk() throws IOException
        {
            if (this.isComplete())
            {
                return;
            }

            Map.Entry<String, String> entry = this.chunkRefs.get(this.nextChunkIndex);
            LvcChunkCoordinate coordinate = LvcChunkCoordinate.parse(entry.getKey());
            LvcChunk chunk = LvcChunkCodec.decode(this.objectReader.readObject(entry.getValue()));
            List<RegionView> chunkRegions = this.regionsByChunk.getOrDefault(coordinate, List.of());
            BuildStats stats = populateSchematicChunk(chunkRegions, this.containers, this.blockEntityMaps, this.entityLists,
                    this.blockStateCache, this.worldFrame, this.turn, this.lootPreviewWorld, coordinate, ChunkView.from(chunk),
                    this.blockInclusionPredicate);
            this.blockEntityCount += stats.blockEntities();
            this.entityCount += stats.entities();
            this.promotedContainerComponents += stats.promotedContainerComponents();
            this.materializedContainerLootTables += stats.materializedContainerLootTables();
            this.failedContainerLootTables += stats.failedContainerLootTables();
            this.includedBlocks += stats.includedBlocks();
            this.structureVoidBlocks += stats.structureVoidBlocks();
            this.nextChunkIndex++;
        }

        public LitematicaSchematic result()
        {
            if (!this.isComplete())
            {
                throw new IllegalStateException("LVC schematic build session is not complete");
            }

            this.schematic.getMetadata().setName(this.projectName);
            this.schematic.getMetadata().setTimeCreated(System.currentTimeMillis());
            this.schematic.getMetadata().setTimeModifiedToNow();
            LvcDiagnostics.debug("LvcSemanticSchematicBuilder: built schematic project='{}' regions={} chunks={} cachedBlockStates={} includedBlocks={} structureVoidBlocks={} blockEntities={} entities={} promotedContainerComponents={} materializedContainerLootTables={} failedContainerLootTables={} lootPreviewWorld={} sparse={}",
                    this.projectName, this.regions.size(), this.chunkRefs.size(), this.blockStateCache.size(),
                    this.includedBlocks, this.structureVoidBlocks, this.blockEntityCount, this.entityCount,
                    this.promotedContainerComponents, this.materializedContainerLootTables,
                    this.failedContainerLootTables, this.lootPreviewWorld != null,
                    this.blockInclusionPredicate != null);
            return this.schematic;
        }
    }

    private static List<RegionView> createRegionViews(LvcManifest.Site site, LvcTurn turn)
    {
        List<RegionView> regions = new ArrayList<>(site.regions().size());
        Set<String> usedNames = new HashSet<>();

        for (LvcManifest.Region region : site.regions())
        {
            regions.add(new RegionView(
                    region,
                    uniqueRegionName(region, usedNames),
                    LvcIntPosition.fromList(region.min()),
                    LvcIntPosition.fromList(region.size()),
                    new LvcPlacementFrame(new LvcIntPosition(0, 0, 0), turn).toWorld(region)
            ));
        }

        return List.copyOf(regions);
    }

    private static Map<LvcChunkCoordinate, List<RegionView>> createRegionsByChunk(List<RegionView> regions)
    {
        Map<LvcChunkCoordinate, List<RegionView>> byChunk = new HashMap<>();
        int chunkSize = LvcChunk.DEFAULT_SIZE;

        for (RegionView region : regions)
        {
            int minChunkX = Math.floorDiv(region.min().x(), chunkSize);
            int minChunkY = Math.floorDiv(region.min().y(), chunkSize);
            int minChunkZ = Math.floorDiv(region.min().z(), chunkSize);
            int maxChunkX = Math.floorDiv(region.min().x() + region.size().x() - 1, chunkSize);
            int maxChunkY = Math.floorDiv(region.min().y() + region.size().y() - 1, chunkSize);
            int maxChunkZ = Math.floorDiv(region.min().z() + region.size().z() - 1, chunkSize);

            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++)
            {
                for (int chunkY = minChunkY; chunkY <= maxChunkY; chunkY++)
                {
                    for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++)
                    {
                        LvcChunkCoordinate coordinate = new LvcChunkCoordinate(chunkX, chunkY, chunkZ);
                        byChunk.computeIfAbsent(coordinate, ignored -> new ArrayList<>()).add(region);
                    }
                }
            }
        }

        Map<LvcChunkCoordinate, List<RegionView>> immutable = new HashMap<>();

        for (Map.Entry<LvcChunkCoordinate, List<RegionView>> entry : byChunk.entrySet())
        {
            immutable.put(entry.getKey(), List.copyOf(entry.getValue()));
        }

        return Map.copyOf(immutable);
    }

    private static String uniqueRegionName(LvcManifest.Region region, Set<String> usedNames)
    {
        String base = region.name().trim();
        String candidate = base;
        int suffix = 2;

        while (!usedNames.add(candidate))
        {
            candidate = base + " (" + suffix + ")";
            suffix++;
        }

        return candidate;
    }

    private static AreaSelection createSelection(String projectName, LvcSitePlacement placement, List<RegionView> regions)
    {
        BlockPos origin = blockPosFromList(placement.origin());
        JsonObject selection = new JsonObject();
        JsonArray boxes = new JsonArray();

        selection.add("name", new JsonPrimitive(projectName));
        selection.add("origin", blockPosToArray(origin));

        for (RegionView region : regions)
        {
            BlockPos min = origin.offset(blockPosFromIntPosition(region.schematicBox().min()));
            BlockPos max = origin.offset(blockPosFromIntPosition(region.schematicBox().max()));
            JsonObject box = new JsonObject();

            box.add("name", new JsonPrimitive(region.schematicName()));
            box.add("pos1", blockPosToArray(min));
            box.add("pos2", blockPosToArray(max));
            boxes.add(box);
        }

        if (!regions.isEmpty())
        {
            selection.add("current", new JsonPrimitive(regions.get(0).schematicName()));
        }

        selection.add("boxes", boxes);
        return AreaSelection.fromJson(selection);
    }

    private static Map<LvcChunkCoordinate, ChunkView> readChunks(LvcManifest.Site site, ChunkObjectReader objectReader) throws IOException
    {
        Map<LvcChunkCoordinate, ChunkView> chunks = new HashMap<>();

        for (Map.Entry<String, String> entry : site.fullHashes().entrySet())
        {
            LvcChunkCoordinate coordinate = LvcChunkCoordinate.parse(entry.getKey());
            LvcChunk chunk = LvcChunkCodec.decode(objectReader.readObject(entry.getValue()));
            chunks.put(coordinate, ChunkView.from(chunk));
        }

        return Map.copyOf(chunks);
    }

    @FunctionalInterface
    public interface ChunkObjectReader
    {
        byte[] readObject(String objectId) throws IOException;
    }

    @FunctionalInterface
    public interface BlockInclusionPredicate
    {
        boolean include(TargetBlock block, BlockState parsedState) throws IOException;
    }

    public record TargetBlock(LvcChunkCoordinate coordinate, int maskIndex, LvcIntPosition projectPos,
                              LvcIntPosition worldPos, BlockPos blockPos, String blockState,
                              @javax.annotation.Nullable byte[] blockEntityBytes)
    {
        @Override
        public byte[] blockEntityBytes()
        {
            return this.blockEntityBytes == null ? null : this.blockEntityBytes.clone();
        }
    }

    private static Map<String, LitematicaBlockStateContainer> createContainerMap(LitematicaSchematic schematic,
                                                                                 List<RegionView> regions) throws IOException
    {
        Map<String, LitematicaBlockStateContainer> containers = new HashMap<>();

        for (RegionView region : regions)
        {
            LitematicaBlockStateContainer container = schematic.getSubRegionContainer(region.schematicName());

            if (container == null)
            {
                throw new IOException("Missing Litematica container for LVC region: " + region.schematicName());
            }

            containers.put(region.schematicName(), container);
        }

        return Map.copyOf(containers);
    }

    private static Map<String, Map<BlockPos, CompoundData>> createBlockEntityMap(LitematicaSchematic schematic,
                                                                                List<RegionView> regions) throws IOException
    {
        Map<String, Map<BlockPos, CompoundData>> blockEntityMaps = new HashMap<>();

        for (RegionView region : regions)
        {
            Map<BlockPos, CompoundData> blockEntities = schematic.getBlockEntityMapForRegion(region.schematicName());

            if (blockEntities == null)
            {
                throw new IOException("Missing Litematica block entity map for LVC region: " + region.schematicName());
            }

            blockEntityMaps.put(region.schematicName(), blockEntities);
        }

        return Map.copyOf(blockEntityMaps);
    }

    private static Map<String, List<EntityInfo>> createEntityListMap(LitematicaSchematic schematic,
                                                                     List<RegionView> regions) throws IOException
    {
        Map<String, List<EntityInfo>> entityLists = new HashMap<>();

        for (RegionView region : regions)
        {
            List<EntityInfo> entities = schematic.getEntityListForRegion(region.schematicName());

            if (entities == null)
            {
                throw new IOException("Missing Litematica entity list for LVC region: " + region.schematicName());
            }

            entityLists.put(region.schematicName(), entities);
        }

        return Map.copyOf(entityLists);
    }

    private static BuildStats populateSchematicChunk(List<RegionView> regions,
                                               Map<String, LitematicaBlockStateContainer> containers,
                                               Map<String, Map<BlockPos, CompoundData>> blockEntityMaps,
                                               Map<String, List<EntityInfo>> entityLists,
                                               Map<String, BlockState> blockStateCache,
                                               LvcPlacementFrame worldFrame, LvcTurn turn,
                                               @javax.annotation.Nullable ServerLevel lootPreviewWorld,
                                               LvcChunkCoordinate coordinate, ChunkView chunk,
                                               @javax.annotation.Nullable BlockInclusionPredicate blockInclusionPredicate) throws IOException
    {
        int blockEntityCount = 0;
        int entityCount = 0;
        int promotedContainerComponents = 0;
        int materializedContainerLootTables = 0;
        int failedContainerLootTables = 0;
        int includedBlocks = 0;
        int structureVoidBlocks = 0;

        for (Map.Entry<Integer, String> entry : chunk.blockStatesByIndex().entrySet())
        {
            LvcIntPosition projectPos = LvcCapturePlanner.projectPosition(coordinate, entry.getKey(),
                    chunk.sizeX(), chunk.sizeY(), chunk.sizeZ());
            LvcIntPosition worldPos = worldFrame.toWorld(projectPos);
            LvcIntPosition schematicPos = turn.apply(projectPos);
            BlockPos blockPos = new BlockPos(worldPos.x(), worldPos.y(), worldPos.z());
            BlockState state = blockStateCache.computeIfAbsent(entry.getValue(), value ->
            {
                try
                {
                    return LvcBlockTurns.toWorld(parseBlockState(value), turn);
                }
                catch (IOException e)
                {
                    throw new IllegalArgumentException(e);
                }
            });
            byte[] blockEntityNbt = chunk.blockEntitiesByIndex().get(entry.getKey());
            TargetBlock targetBlock = new TargetBlock(coordinate, entry.getKey(), projectPos, worldPos, blockPos,
                    entry.getValue(), blockEntityNbt);
            boolean includeBlock = blockInclusionPredicate == null || blockInclusionPredicate.include(targetBlock, state);
            boolean matchedRegion = false;

            for (RegionView region : regions)
            {
                if (!region.contains(projectPos))
                {
                    continue;
                }

                int x = schematicPos.x() - region.schematicBox().min().x();
                int y = schematicPos.y() - region.schematicBox().min().y();
                int z = schematicPos.z() - region.schematicBox().min().z();
                matchedRegion = true;

                if (!includeBlock)
                {
                    containers.get(region.schematicName()).set(x, y, z, Blocks.STRUCTURE_VOID.defaultBlockState());
                    continue;
                }

                containers.get(region.schematicName()).set(x, y, z, state);

                if (blockEntityNbt != null)
                {
                    CompoundTag blockEntity = LvcBlockEntityTurns.toWorld(decodeBlockEntity(blockEntityNbt), turn);
                    promotedContainerComponents += promoteContainerComponentItems(blockEntity) ? 1 : 0;

                    if (lootPreviewWorld != null)
                    {
                        LvcLootTablePreview.Result previewResult = LvcLootTablePreview.materializeContainerLoot(
                                blockEntity, lootPreviewWorld, blockPos);

                        if (previewResult == LvcLootTablePreview.Result.MATERIALIZED)
                        {
                            materializedContainerLootTables++;
                        }
                        else if (previewResult == LvcLootTablePreview.Result.FAILED)
                        {
                            failedContainerLootTables++;
                        }
                    }

                    blockEntity.putInt("x", x);
                    blockEntity.putInt("y", y);
                    blockEntity.putInt("z", z);
                    blockEntityMaps.get(region.schematicName()).put(new BlockPos(x, y, z), DataConverterNbt.fromVanillaCompound(blockEntity));
                    blockEntityCount++;
                }
            }

            if (matchedRegion)
            {
                if (includeBlock)
                {
                    includedBlocks++;
                }
                else
                {
                    structureVoidBlocks++;
                }
            }
        }

        for (LvcChunk.EntityRecord entity : chunk.entities())
        {
            Vec3 projectPos = LvcEntityNbt.position(entity.canonicalNbt());

            for (RegionView region : regions)
            {
                if (!region.contains(projectPos))
                {
                    continue;
                }

                CompoundTag entityNbt = LvcEntityNbt.materializeForRegion(entity.canonicalNbt(), region.schematicBox().min(), turn);
                Vec3 regionPos = LvcEntityNbt.position(entityNbt);
                entityLists.get(region.schematicName()).add(new EntityInfo(regionPos, DataConverterNbt.fromVanillaCompound(entityNbt)));
                entityCount++;
                break;
            }
        }

        return new BuildStats(blockEntityCount, entityCount, promotedContainerComponents, materializedContainerLootTables,
                failedContainerLootTables, includedBlocks, structureVoidBlocks);
    }

    private static void populateSchematic(LitematicaSchematic schematic, List<RegionView> regions,
                                          Map<LvcChunkCoordinate, ChunkView> chunks) throws IOException
    {
        for (RegionView region : regions)
        {
            LitematicaBlockStateContainer container = schematic.getSubRegionContainer(region.schematicName());
            Map<BlockPos, CompoundData> blockEntities = schematic.getBlockEntityMapForRegion(region.schematicName());

            if (container == null || blockEntities == null)
            {
                throw new IOException("Missing Litematica container for LVC region: " + region.schematicName());
            }

            LvcIntPosition min = region.min();
            LvcIntPosition size = region.size();

            for (int y = 0; y < size.y(); y++)
            {
                for (int z = 0; z < size.z(); z++)
                {
                    for (int x = 0; x < size.x(); x++)
                    {
                        LvcIntPosition projectPos = new LvcIntPosition(min.x() + x, min.y() + y, min.z() + z);
                        ChunkBlock chunkBlock = resolveChunkBlock(projectPos, chunks);
                        BlockState state = parseBlockState(chunkBlock.blockState());

                        container.set(x, y, z, state);

                        if (chunkBlock.blockEntityNbt() != null)
                        {
                            BlockPos position = new BlockPos(x, y, z);
                            CompoundTag blockEntity = loadableBlockEntity(chunkBlock.blockEntityNbt(), position);
                            blockEntities.put(position, DataConverterNbt.fromVanillaCompound(blockEntity));
                        }
                    }
                }
            }
        }
    }

    private static ChunkBlock resolveChunkBlock(LvcIntPosition projectPos, Map<LvcChunkCoordinate, ChunkView> chunks) throws IOException
    {
        int chunkSize = LvcChunk.DEFAULT_SIZE;
        LvcChunkCoordinate coordinate = new LvcChunkCoordinate(
                Math.floorDiv(projectPos.x(), chunkSize),
                Math.floorDiv(projectPos.y(), chunkSize),
                Math.floorDiv(projectPos.z(), chunkSize)
        );
        ChunkView chunk = chunks.get(coordinate);

        if (chunk == null)
        {
            throw new IOException("LVC manifest is missing full hash for tracked subchunk " + coordinate.key());
        }

        int localX = Math.floorMod(projectPos.x(), chunk.sizeX());
        int localY = Math.floorMod(projectPos.y(), chunk.sizeY());
        int localZ = Math.floorMod(projectPos.z(), chunk.sizeZ());
        int localIndex = LvcCapturePlanner.index(localX, localY, localZ, chunk.sizeX(), chunk.sizeY());
        String blockState = chunk.blockStatesByIndex().get(localIndex);

        if (blockState == null)
        {
            throw new IOException("LVC chunk " + coordinate.key() + " does not contain tracked block " + projectPos);
        }

        return new ChunkBlock(blockState, chunk.blockEntitiesByIndex().get(localIndex));
    }

    private static BlockState parseBlockState(String blockState) throws IOException
    {
        return BlockUtils.getBlockStateFromString(blockState, LitematicaSchematic.MINECRAFT_DATA_VERSION)
                .orElseThrow(() -> new IOException("Invalid LVC block state: " + blockState));
    }

    public static CompoundTag loadableBlockEntity(byte[] canonicalNbt, BlockPos position) throws IOException
    {
        CompoundTag blockEntity = decodeBlockEntity(canonicalNbt);
        promoteContainerComponentItems(blockEntity);
        blockEntity.putInt("x", position.getX());
        blockEntity.putInt("y", position.getY());
        blockEntity.putInt("z", position.getZ());
        return blockEntity;
    }

    private static CompoundTag decodeBlockEntity(byte[] canonicalNbt) throws IOException
    {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(canonicalNbt)))
        {
            Tag tag = NbtIo.readAnyTag(input, NbtAccounter.unlimitedHeap());

            if (tag instanceof CompoundTag compoundTag)
            {
                return compoundTag;
            }

            throw new IOException("LVC block entity payload is not a compound tag");
        }
    }

    private static boolean promoteContainerComponentItems(CompoundTag blockEntity)
    {
        if (blockEntity.contains("Items") || !blockEntity.contains("components"))
        {
            return false;
        }

        CompoundTag components = blockEntity.getCompoundOrEmpty("components");
        Tag containerTag = components.get("minecraft:container");

        if (containerTag == null)
        {
            containerTag = components.get("container");
        }

        if (!(containerTag instanceof ListTag containerSlots) || containerSlots.isEmpty())
        {
            return false;
        }

        ListTag items = new ListTag();

        for (int i = 0; i < containerSlots.size(); i++)
        {
            CompoundTag componentSlot = containerSlots.getCompoundOrEmpty(i);
            int slot = componentSlot.getIntOr("slot", -1);
            CompoundTag item = itemStackFromContainerComponentSlot(componentSlot);

            if (slot < 0 || slot > 255 || item == null)
            {
                continue;
            }

            item.putByte("Slot", (byte) slot);
            items.add(item);
        }

        if (items.isEmpty())
        {
            return false;
        }

        blockEntity.put("Items", items);
        return true;
    }

    private static CompoundTag itemStackFromContainerComponentSlot(CompoundTag componentSlot)
    {
        Tag itemTag = componentSlot.get("item");

        if (itemTag instanceof CompoundTag itemCompound)
        {
            return itemCompound.copy();
        }

        String itemId = itemTag != null ? itemTag.asString().orElse("") : "";

        if (itemId.isBlank())
        {
            return null;
        }

        CompoundTag item = new CompoundTag();
        item.putString("id", itemId);
        return item;
    }

    private static JsonArray blockPosToArray(BlockPos pos)
    {
        JsonArray arr = new JsonArray();
        arr.add(pos.getX());
        arr.add(pos.getY());
        arr.add(pos.getZ());
        return arr;
    }

    private static BlockPos blockPosFromList(List<Integer> values)
    {
        if (values == null || values.size() != 3)
        {
            throw new IllegalArgumentException("LVC position must contain three coordinates");
        }

        return new BlockPos(values.get(0), values.get(1), values.get(2));
    }

    private static BlockPos blockPosFromIntPosition(LvcIntPosition position)
    {
        return new BlockPos(position.x(), position.y(), position.z());
    }

    private record RegionView(LvcManifest.Region region, String schematicName, LvcIntPosition min, LvcIntPosition size,
                              LvcBlockBox schematicBox)
    {
        private boolean contains(LvcIntPosition position)
        {
            return position.x() >= this.min.x() && position.x() < this.min.x() + this.size.x() &&
                    position.y() >= this.min.y() && position.y() < this.min.y() + this.size.y() &&
                    position.z() >= this.min.z() && position.z() < this.min.z() + this.size.z();
        }

        private boolean contains(Vec3 position)
        {
            return position.x >= this.min.x() && position.x < this.min.x() + this.size.x() &&
                    position.y >= this.min.y() && position.y < this.min.y() + this.size.y() &&
                    position.z >= this.min.z() && position.z < this.min.z() + this.size.z();
        }
    }

    private record ChunkBlock(String blockState, byte[] blockEntityNbt)
    {
    }

    private record BuildStats(int blockEntities, int entities, int promotedContainerComponents,
                              int materializedContainerLootTables, int failedContainerLootTables,
                              int includedBlocks, int structureVoidBlocks)
    {
    }

    private record ChunkView(int sizeX, int sizeY, int sizeZ, Map<Integer, String> blockStatesByIndex,
                             Map<Integer, byte[]> blockEntitiesByIndex, List<LvcChunk.EntityRecord> entities)
    {
        private static ChunkView from(LvcChunk chunk)
        {
            Map<Integer, String> blockStates = new HashMap<>();
            Map<Integer, byte[]> blockEntities = new HashMap<>();
            BitSet mask = chunk.trackedMask();
            int ordinal = 0;

            for (int index = mask.nextSetBit(0); index >= 0; index = mask.nextSetBit(index + 1))
            {
                blockStates.put(index, chunk.blockStateAtTrackedOrdinal(ordinal));
                ordinal++;
            }

            for (LvcChunk.BlockEntityRecord blockEntity : chunk.blockEntities())
            {
                blockEntities.put(blockEntity.index(), blockEntity.canonicalNbt());
            }

            return new ChunkView(chunk.sizeX(), chunk.sizeY(), chunk.sizeZ(), Map.copyOf(blockStates),
                    Map.copyOf(blockEntities), chunk.entities());
        }
    }
}
