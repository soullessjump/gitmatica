package me.arnavpmr.lvc.core.git;

import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

public class LvcMergeConflictException extends IOException
{
    public enum Reason
    {
        UNKNOWN,
        NO_MERGE_BASE,
        MANIFEST_METADATA,
        MANUAL_ORIGIN,
        SUBREGION,
        SITE_ADD,
        SITE_DELETE,
        CHUNK_ADD,
        CHUNK_DELETE,
        CHUNK_SHAPE,
        BLOCK_PAYLOAD,
        CONTAINER_SLOT,
        ENTITY_PAYLOAD
    }

    private final Reason reason;
    private final transient List<LvcMergeConflict> conflicts;

    public LvcMergeConflictException(String message)
    {
        this(Reason.UNKNOWN, message);
    }

    public LvcMergeConflictException(Reason reason, String message)
    {
        this(reason, message, List.of());
    }

    private LvcMergeConflictException(Reason reason, String message, List<LvcMergeConflict> conflicts)
    {
        super(message);
        this.reason = reason;
        this.conflicts = conflicts;
    }

    static LvcMergeConflictException unresolved(List<LvcMergeConflict> conflicts)
    {
        LvcMergeConflict first = conflicts.getFirst();
        String message = switch (first)
        {
            case LvcMergeConflict.Metadata ignored -> "LVC manifest metadata changed on both branches";
            case LvcMergeConflict.Site site -> site.reason() == Reason.SITE_ADD ?
                    "LVC site was added differently on both branches: " + site.siteId() :
                    "LVC site was deleted on one branch and changed on another: " + site.siteId();
            case LvcMergeConflict.ManualOrigin origin ->
                    "LVC manual origin changed differently on both branches: " + origin.siteId();
            case LvcMergeConflict.Region ignored -> "LVC sub-region definition conflicts: " + conflicts.stream()
                    .filter(LvcMergeConflict.Region.class::isInstance)
                    .map(conflict -> ((LvcMergeConflict.Region) conflict).name())
                    .collect(Collectors.joining(", "));
            case LvcMergeConflict.Block block -> "LVC block conflict at " + block.position();
            case LvcMergeConflict.Slot slot -> "LVC container conflict at " + slot.block().position() + " slot " + slot.slot();
            case LvcMergeConflict.Entities entities -> "LVC entity conflict in chunk " + entities.chunk().key();
        };
        return new LvcMergeConflictException(first.key().reason(),
                message + " (" + conflicts.size() + " unresolved)", conflicts);
    }

    public Reason reason()
    {
        return this.reason;
    }

    public List<LvcMergeConflict> conflicts()
    {
        return this.conflicts;
    }
}
