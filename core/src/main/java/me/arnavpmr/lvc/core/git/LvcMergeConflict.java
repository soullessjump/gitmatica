package me.arnavpmr.lvc.core.git;

import java.util.List;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcChunkCoordinate;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;

/** One thing both branches changed differently. A null side does not have it. */
public sealed interface LvcMergeConflict
{
    Key key();

    /** Structural choices decide which blocks and entities are merged at all. */
    default boolean structural()
    {
        return !(this instanceof Block) && !(this instanceof Slot) && !(this instanceof Entities);
    }

    record Key(LvcMergeConflictException.Reason reason, @Nullable String siteId, @Nullable String regionName,
               @Nullable LvcIntPosition position, @Nullable LvcChunkCoordinate chunk, @Nullable Integer slot)
    {
        public Key(LvcMergeConflictException.Reason reason, @Nullable String siteId, @Nullable String regionName,
                   @Nullable LvcIntPosition position, @Nullable LvcChunkCoordinate chunk)
        {
            this(reason, siteId, regionName, position, chunk, null);
        }
    }

    record Metadata(LvcManifest base, LvcManifest current, LvcManifest source) implements LvcMergeConflict
    {
        @Override
        public Key key()
        {
            return new Key(LvcMergeConflictException.Reason.MANIFEST_METADATA, null, null, null, null);
        }
    }

    record Site(LvcMergeConflictException.Reason reason, String siteId, @Nullable LvcManifest.Site base,
                @Nullable LvcManifest.Site current, @Nullable LvcManifest.Site source) implements LvcMergeConflict
    {
        @Override
        public Key key()
        {
            return new Key(this.reason, this.siteId, null, null, null);
        }
    }

    record ManualOrigin(String siteId, List<Integer> base, List<Integer> current,
                        List<Integer> source) implements LvcMergeConflict
    {
        @Override
        public Key key()
        {
            return new Key(LvcMergeConflictException.Reason.MANUAL_ORIGIN, this.siteId, null, null, null);
        }
    }

    record Region(String siteId, String name, @Nullable LvcManifest.Region base,
                  @Nullable LvcManifest.Region current, @Nullable LvcManifest.Region source) implements LvcMergeConflict
    {
        @Override
        public Key key()
        {
            return new Key(LvcMergeConflictException.Reason.SUBREGION, this.siteId, this.name, null, null);
        }
    }

    /** {@code container} is there when the block can be merged slot by slot. */
    record Block(String siteId, LvcIntPosition position, @Nullable LvcMergeBlockPayload base,
                 @Nullable LvcMergeBlockPayload current, @Nullable LvcMergeBlockPayload source,
                 @Nullable LvcMergeContainer container) implements LvcMergeConflict
    {
        /** What is left to choose when this block is merged slot by slot. */
        public List<Slot> slots()
        {
            return this.container == null ? List.of() :
                    this.container.conflictingSlots().stream().map(slot -> new Slot(this, slot)).toList();
        }

        @Override
        public Key key()
        {
            return new Key(LvcMergeConflictException.Reason.BLOCK_PAYLOAD, this.siteId, null, this.position, null);
        }
    }

    /** A slot of a container that is merged slot by slot, or {@link LvcMergeContainer#OTHER_DATA}. */
    record Slot(Block block, int slot) implements LvcMergeConflict
    {
        @Override
        public Key key()
        {
            return new Key(LvcMergeConflictException.Reason.CONTAINER_SLOT, this.block.siteId(), null,
                    this.block.position(), null, this.slot);
        }
    }

    record Entities(String siteId, LvcChunkCoordinate chunk, List<LvcChunk.EntityRecord> base,
                    List<LvcChunk.EntityRecord> current, List<LvcChunk.EntityRecord> source) implements LvcMergeConflict
    {
        @Override
        public Key key()
        {
            return new Key(LvcMergeConflictException.Reason.ENTITY_PAYLOAD, this.siteId, null, null, this.chunk);
        }
    }
}
