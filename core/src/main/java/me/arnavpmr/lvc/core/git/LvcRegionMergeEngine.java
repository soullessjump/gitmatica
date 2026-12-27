package me.arnavpmr.lvc.core.git;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import javax.annotation.Nullable;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.capture.LvcCapturePlanner;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcChunkCoordinate;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.storage.LvcChunkCodec;
import me.arnavpmr.lvc.core.storage.LvcChunkStore;

final class LvcRegionMergeEngine
{
    private static final int CHUNK_SIZE = LvcChunk.DEFAULT_SIZE;
    private static final LvcMergeBlockPayload AIR_PAYLOAD =
            new LvcMergeBlockPayload("minecraft:air", null);

    private final LvcManifest.Site mergedSite;
    private final Map<LvcChunkCoordinate, BitSet> mergedMasks;
    private final Side base;
    private final Side current;
    private final Side source;
    private final LvcMergeDecisions decisions;
    private final LvcMergeNbtReaders nbtReaders;

    private LvcRegionMergeEngine(LvcManifest.Site mergedSite, Side base, Side current, Side source,
                                 LvcMergeDecisions decisions, LvcMergeNbtReaders nbtReaders)
    {
        this.mergedSite = mergedSite;
        this.mergedMasks = new TreeMap<>(LvcCapturePlanner.planSite(mergedSite));
        this.base = base;
        this.current = current;
        this.source = source;
        this.decisions = decisions;
        this.nbtReaders = nbtReaders;
    }

    /** Reports conflicts to {@code decisions}; returns null while a sub-region definition is undecided. */
    @Nullable
    static LvcRegionMergeEngine plan(Repository repository,
                                     RevCommit baseCommit, RevCommit currentCommit,
                                     RevCommit sourceCommit, LvcManifest.Site metadataSite,
                                     LvcManifest.Site baseSite, LvcManifest.Site currentSite,
                                     LvcManifest.Site sourceSite,
                                     LvcMergeDecisions decisions,
                                     LvcMergeNbtReaders nbtReaders)
            throws IOException
    {
        Side base = Side.read(repository, baseCommit, baseSite);
        Side current = Side.read(repository, currentCommit, currentSite);
        Side source = Side.read(repository, sourceCommit, sourceSite);
        List<LvcManifest.Region> mergedRegions = new ArrayList<>();
        boolean regionsDecided = mergeRegionDefinitions(
                metadataSite.id(), base, current, source, decisions, mergedRegions);
        LvcManifest.Site mergedSite = new LvcManifest.Site(
                metadataSite.id(),
                metadataSite.name(),
                metadataSite.dimension(),
                List.copyOf(mergedRegions),
                metadataSite.manualOrigin(),
                metadataSite.hashIndex(),
                Map.of(),
                Map.of()
        );
        LvcRegionMergeEngine engine = new LvcRegionMergeEngine(
                mergedSite, base, current, source, decisions, nbtReaders);
        engine.findContentConflicts(regionsDecided);
        return regionsDecided ? engine : null;
    }

    private static boolean mergeRegionDefinitions(
            String siteId, Side base, Side current, Side source,
            LvcMergeDecisions decisions, List<LvcManifest.Region> mergedRegions)
    {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        names.addAll(current.regions().keySet());
        names.addAll(source.regions().keySet());
        names.addAll(base.regions().keySet());
        boolean decided = true;

        for (String name : names)
        {
            LvcManifest.Region baseRegion = base.regions().get(name);
            LvcManifest.Region currentRegion = current.regions().get(name);
            LvcManifest.Region sourceRegion = source.regions().get(name);
            LvcManifest.Region selectedRegion;

            if (sameDefinition(currentRegion, sourceRegion))
            {
                selectedRegion = currentRegion;
            }
            else if (sameDefinition(currentRegion, baseRegion))
            {
                selectedRegion = sourceRegion;
            }
            else if (sameDefinition(sourceRegion, baseRegion))
            {
                selectedRegion = currentRegion;
            }
            else
            {
                LvcBranchMergeConflictResolution resolution = decisions.choose(new LvcMergeConflict.Region(
                        siteId, name, baseRegion, currentRegion, sourceRegion));

                if (resolution == null)
                {
                    decided = false;
                    continue;
                }

                selectedRegion = LvcMergeDecisions.pick(
                        resolution, baseRegion, currentRegion, sourceRegion);
            }

            if (selectedRegion != null)
            {
                mergedRegions.add(selectedRegion);
            }
        }

        return decided;
    }

    private static boolean sameDefinition(@Nullable LvcManifest.Region left,
                                          @Nullable LvcManifest.Region right)
    {
        if (left == null || right == null)
        {
            return left == right;
        }

        return Objects.equals(left.min(), right.min()) &&
                Objects.equals(left.size(), right.size());
    }

    LvcRegionMergeResult write(Path repositoryDirectory) throws IOException
    {
        TreeMap<String, String> fullHashes = new TreeMap<>();
        TreeMap<String, String> trackedHashes = new TreeMap<>();

        for (Map.Entry<LvcChunkCoordinate, BitSet> entry : this.mergedMasks.entrySet())
        {
            ChunkSides chunk = this.chunkSides(entry.getKey());
            String chunkKey = entry.getKey().key();
            BitSet mask = entry.getValue();
            List<String> states = new ArrayList<>(mask.cardinality());
            List<LvcChunk.BlockEntityRecord> blockEntities = new ArrayList<>();

            for (int maskIndex = mask.nextSetBit(0);
                 maskIndex >= 0;
                 maskIndex = mask.nextSetBit(maskIndex + 1))
            {
                LvcMergeBlockPayload payload = materialize(this.choosePayload(chunk, maskIndex));
                states.add(payload.blockState());

                if (payload.blockEntityNbt() != null)
                {
                    blockEntities.add(
                            new LvcChunk.BlockEntityRecord(maskIndex, payload.blockEntityNbt()));
                }
            }

            LvcChunk mergedChunk = LvcChunk.fromTrackedContent(
                    CHUNK_SIZE,
                    CHUNK_SIZE,
                    CHUNK_SIZE,
                    mask,
                    states,
                    blockEntities,
                    this.chooseEntityPayload(chunk)
            );
            byte[] hashContentBytes = LvcChunkCodec.encodeHashContent(mergedChunk);
            String fullHash = LvcChunkStore.objectId(hashContentBytes);
            String trackedHash = LvcChunkStore.objectId(
                    LvcChunkCodec.encodeTrackedContent(mergedChunk, this.nbtReaders.trackedInventory()));
            LvcChunkStore.writeObjectIfMissing(
                    repositoryDirectory,
                    fullHash,
                    LvcChunkCodec.encodeStorageBytes(hashContentBytes)
            );
            fullHashes.put(chunkKey, fullHash);
            trackedHashes.put(chunkKey, trackedHash);
        }

        LvcDiagnostics.debug(
                "LvcRegionMergeEngine: merged definitions then payloads site='{}' regions={} chunks={}",
                this.mergedSite.id(), this.mergedSite.regions().size(), this.mergedMasks.size());
        return new LvcRegionMergeResult(
                this.mergedSite.withHashRefs(Map.copyOf(fullHashes), Map.copyOf(trackedHashes)),
                this.mergedMasks.size()
        );
    }

    // Blocks in already decided sub-regions are merged whatever the open ones become. Entities are
    // compared per chunk across all sub-regions, so they have to wait for every definition.
    private void findContentConflicts(boolean includeEntities) throws IOException
    {
        for (Map.Entry<LvcChunkCoordinate, BitSet> entry : this.mergedMasks.entrySet())
        {
            ChunkSides chunk = this.chunkSides(entry.getKey());
            BitSet mask = entry.getValue();

            for (int maskIndex = mask.nextSetBit(0);
                 maskIndex >= 0;
                 maskIndex = mask.nextSetBit(maskIndex + 1))
            {
                this.choosePayload(chunk, maskIndex);
            }

            if (includeEntities)
            {
                this.chooseEntityPayload(chunk);
            }
        }
    }

    private ChunkSides chunkSides(LvcChunkCoordinate coordinate) throws IOException
    {
        String chunkKey = coordinate.key();
        return new ChunkSides(coordinate, this.base.chunkContent(chunkKey),
                this.current.chunkContent(chunkKey), this.source.chunkContent(chunkKey));
    }

    @Nullable
    private LvcMergeBlockPayload choosePayload(ChunkSides chunk, int maskIndex)
    {
        LvcMergeBlockPayload base = chunk.base().payloads().get(maskIndex);
        LvcMergeBlockPayload current = chunk.current().payloads().get(maskIndex);
        LvcMergeBlockPayload source = chunk.source().payloads().get(maskIndex);

        if (trackedPayloadEquals(current, source))
        {
            return chooseEquivalentPayload(base, current, source);
        }

        if (trackedPayloadEquals(current, base))
        {
            return source;
        }

        if (trackedPayloadEquals(source, base))
        {
            return current;
        }

        LvcBranchMergeConflictResolution resolution = this.decisions.choose(new LvcMergeConflict.Block(
                this.mergedSite.id(),
                LvcCapturePlanner.projectPosition(chunk.coordinate(), maskIndex, CHUNK_SIZE, CHUNK_SIZE, CHUNK_SIZE),
                base, current, source));
        return resolution == null ? null : LvcMergeDecisions.pick(resolution, base, current, source);
    }

    @Nullable
    private static LvcMergeBlockPayload chooseEquivalentPayload(
            @Nullable LvcMergeBlockPayload base,
            @Nullable LvcMergeBlockPayload current,
            @Nullable LvcMergeBlockPayload source)
    {
        if (current == null || source == null || fullPayloadEquals(current, source))
        {
            return current;
        }

        if (base != null && fullPayloadEquals(current, base))
        {
            return source;
        }

        return current;
    }

    private static LvcMergeBlockPayload materialize(@Nullable LvcMergeBlockPayload payload)
    {
        return payload != null ? payload : AIR_PAYLOAD;
    }

    private static boolean trackedPayloadEquals(
            @Nullable LvcMergeBlockPayload left,
            @Nullable LvcMergeBlockPayload right)
    {
        if (left == null || right == null)
        {
            return left == right;
        }

        return Objects.equals(canonicalState(left), canonicalState(right)) &&
                Arrays.equals(left.blockEntityNbt(), right.blockEntityNbt());
    }

    private static boolean fullPayloadEquals(
            LvcMergeBlockPayload left, LvcMergeBlockPayload right)
    {
        return Objects.equals(left.blockState(), right.blockState()) &&
                Arrays.equals(left.blockEntityNbt(), right.blockEntityNbt());
    }

    @Nullable
    private static String canonicalState(@Nullable LvcMergeBlockPayload payload)
    {
        return payload == null ? null :
                LvcChunkCodec.canonicalTrackedBlockState(payload.blockState());
    }

    private List<LvcChunk.EntityRecord> chooseEntityPayload(ChunkSides chunk) throws IOException
    {
        List<LvcManifest.Region> regions = this.mergedSite.regions();
        List<LvcChunk.EntityRecord> base = entitiesWithinRegions(
                chunk.base().entities(), regions, this.nbtReaders);
        List<LvcChunk.EntityRecord> current = entitiesWithinRegions(
                chunk.current().entities(), regions, this.nbtReaders);
        List<LvcChunk.EntityRecord> source = entitiesWithinRegions(
                chunk.source().entities(), regions, this.nbtReaders);

        if (entityPayloadEquals(current, source))
        {
            return current;
        }

        if (entityPayloadEquals(current, base))
        {
            return source;
        }

        if (entityPayloadEquals(source, base))
        {
            return current;
        }

        LvcBranchMergeConflictResolution resolution = this.decisions.choose(new LvcMergeConflict.Entities(
                this.mergedSite.id(), chunk.coordinate(), base, current, source));
        return resolution == null ? current : LvcMergeDecisions.pick(resolution, base, current, source);
    }

    private static List<LvcChunk.EntityRecord> entitiesWithinRegions(
            List<LvcChunk.EntityRecord> entities,
            List<LvcManifest.Region> regions,
            LvcMergeNbtReaders nbtReaders) throws IOException
    {
        List<LvcChunk.EntityRecord> filtered = new ArrayList<>();

        for (LvcChunk.EntityRecord entity : entities)
        {
            LvcEntityPositionReader.Position position = nbtReaders.entityPositions().position(entity.canonicalNbt());

            if (regions.stream().anyMatch(region -> contains(region, position)))
            {
                filtered.add(entity);
            }
        }

        return List.copyOf(filtered);
    }

    private static boolean entityPayloadEquals(
            List<LvcChunk.EntityRecord> left,
            List<LvcChunk.EntityRecord> right)
    {
        if (left.size() != right.size())
        {
            return false;
        }

        for (int index = 0; index < left.size(); index++)
        {
            if (!Arrays.equals(
                    left.get(index).canonicalNbt(),
                    right.get(index).canonicalNbt()))
            {
                return false;
            }
        }

        return true;
    }

    private static boolean contains(LvcManifest.Region region, LvcEntityPositionReader.Position position)
    {
        LvcIntPosition min = LvcIntPosition.fromList(region.min());
        LvcIntPosition size = LvcIntPosition.fromList(region.size());
        return position.x() >= min.x() && position.x() < (long) min.x() + size.x() &&
                position.y() >= min.y() && position.y() < (long) min.y() + size.y() &&
                position.z() >= min.z() && position.z() < (long) min.z() + size.z();
    }

    private record Side(Repository repository, RevCommit commit, LvcManifest.Site site,
                        Map<String, LvcManifest.Region> regions,
                        Map<String, ChunkContent> chunkCache)
    {
        private static Side read(
                Repository repository, RevCommit commit, LvcManifest.Site site)
                throws IOException
        {
            Map<String, LvcManifest.Region> regions = new LinkedHashMap<>();

            for (LvcManifest.Region region : site.regions())
            {
                if (regions.put(region.name(), region) != null)
                {
                    throw new IOException(
                            "LVC sub-region names must be unique for merging: " +
                                    region.name());
                }
            }

            return new Side(
                    repository,
                    commit,
                    site,
                    Collections.unmodifiableMap(new LinkedHashMap<>(regions)),
                    new HashMap<>()
            );
        }

        private ChunkContent chunkContent(String chunkKey) throws IOException
        {
            ChunkContent cached = this.chunkCache.get(chunkKey);

            if (cached != null)
            {
                return cached;
            }

            String fullHash = this.site.fullHashes().get(chunkKey);

            if (fullHash == null)
            {
                this.chunkCache.put(chunkKey, ChunkContent.EMPTY);
                return ChunkContent.EMPTY;
            }

            LvcChunk chunk =
                    LvcMergeObjectResolver.readChunk(this.repository, this.commit, fullHash);

            if (chunk.sizeX() != CHUNK_SIZE ||
                    chunk.sizeY() != CHUNK_SIZE ||
                    chunk.sizeZ() != CHUNK_SIZE)
            {
                throw new IOException(
                        "Commit " + this.commit.getName() +
                                " has an unsupported LVC chunk shape at " + chunkKey);
            }

            ChunkContent content =
                    new ChunkContent(payloadsByMaskIndex(chunk), chunk.entities());
            this.chunkCache.put(chunkKey, content);
            return content;
        }
    }

    private record ChunkSides(LvcChunkCoordinate coordinate, ChunkContent base,
                              ChunkContent current, ChunkContent source)
    {
    }

    private record ChunkContent(Map<Integer, LvcMergeBlockPayload> payloads,
                                List<LvcChunk.EntityRecord> entities)
    {
        private static final ChunkContent EMPTY =
                new ChunkContent(Map.of(), List.of());
    }

    private static Map<Integer, LvcMergeBlockPayload> payloadsByMaskIndex(LvcChunk chunk)
    {
        Map<Integer, byte[]> blockEntities = new HashMap<>();
        Map<Integer, LvcMergeBlockPayload> payloads = new HashMap<>();
        BitSet mask = chunk.trackedMask();
        int ordinal = 0;

        for (LvcChunk.BlockEntityRecord record : chunk.blockEntities())
        {
            blockEntities.put(record.index(), record.canonicalNbt());
        }

        for (int maskIndex = mask.nextSetBit(0);
             maskIndex >= 0;
             maskIndex = mask.nextSetBit(maskIndex + 1))
        {
            payloads.put(maskIndex, new LvcMergeBlockPayload(
                    chunk.blockStateAtTrackedOrdinal(ordinal),
                    blockEntities.get(maskIndex)
            ));
            ordinal++;
        }

        return Map.copyOf(payloads);
    }
}

record LvcRegionMergeResult(LvcManifest.Site site, int mergedChunks)
{
}
