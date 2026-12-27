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
        return !(this instanceof Block) && !(this instanceof Entities);
    }

    record Key(LvcMergeConflictException.Reason reason, @Nullable String siteId, @Nullable String regionName,
               @Nullable LvcIntPosition position, @Nullable LvcChunkCoordinate chunk)
    {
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

    record Block(String siteId, LvcIntPosition position, @Nullable LvcMergeBlockPayload base,
                 @Nullable LvcMergeBlockPayload current, @Nullable LvcMergeBlockPayload source) implements LvcMergeConflict
    {
        @Override
        public Key key()
        {
            return new Key(LvcMergeConflictException.Reason.BLOCK_PAYLOAD, this.siteId, null, this.position, null);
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
