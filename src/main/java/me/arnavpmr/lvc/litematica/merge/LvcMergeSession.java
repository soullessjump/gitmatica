package me.arnavpmr.lvc.litematica.merge;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.core.git.LvcBranchMergeConflictResolution;
import me.arnavpmr.lvc.core.git.LvcMergeAutoChange;
import me.arnavpmr.lvc.core.git.LvcMergeBlockPayload;
import me.arnavpmr.lvc.core.git.LvcMergeConflict;
import me.arnavpmr.lvc.core.git.LvcMergeConflictReport;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.litematica.diff.LvcSpatialDiffGroups;

/** What has been chosen so far for one merge, and the list the player chooses from. */
public final class LvcMergeSession
{
    // Survives closing the screen, so that a cancelled or refused merge can go on where it was.
    @Nullable private static Remembered remembered;

    private final Path repositoryDirectory;
    private final Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices = new HashMap<>();
    private final Set<String> toggled = new HashSet<>();
    private Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> listedWith = Map.of();
    private List<LvcMergeRow> sections = List.of();
    private Map<String, List<LvcMergeRow>> children = Map.of();
    @Nullable private LvcMergeConflictReport report;

    public LvcMergeSession(Path repositoryDirectory)
    {
        this.repositoryDirectory = repositoryDirectory;
    }

    public static BlockPos blockPos(LvcIntPosition position)
    {
        return new BlockPos(position.x(), position.y(), position.z());
    }

    /** Takes a new list, made with {@code usedChoices}. */
    public void update(LvcMergeConflictReport report, Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> usedChoices)
    {
        boolean first = this.report == null;
        this.report = report;
        this.listedWith = Map.copyOf(usedChoices);

        if (first && remembered != null && remembered.matches(this.repositoryDirectory, report))
        {
            this.choices.putAll(remembered.choices());
        }

        this.buildRows();
    }

    @Nullable
    public LvcMergeConflictReport report()
    {
        return this.report;
    }

    public Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices()
    {
        return Map.copyOf(this.choices);
    }

    @Nullable
    public LvcBranchMergeConflictResolution choice(LvcMergeConflict conflict)
    {
        return this.choices.get(conflict.key());
    }

    /** The side every one of them takes, or null when they differ or some are open. */
    @Nullable
    public LvcBranchMergeConflictResolution commonChoice(Collection<LvcMergeConflict> conflicts)
    {
        LvcBranchMergeConflictResolution common = null;

        for (LvcMergeConflict conflict : conflicts)
        {
            LvcBranchMergeConflictResolution choice = this.choice(conflict);

            if (choice == null || common != null && choice != common)
            {
                return null;
            }

            common = choice;
        }

        return common;
    }

    public void choose(Collection<LvcMergeConflict> conflicts, LvcBranchMergeConflictResolution resolution)
    {
        conflicts.stream().filter(conflict -> resolution != LvcBranchMergeConflictResolution.SLOTS || canMergeBySlot(conflict))
                .forEach(conflict -> this.choices.put(conflict.key(), resolution));

        if (this.report != null)
        {
            remembered = new Remembered(this.repositoryDirectory, this.report.currentCommitId(),
                    this.report.sourceCommitId(), this.choices());
        }
    }

    public static boolean canMergeBySlot(LvcMergeConflict conflict)
    {
        return conflict instanceof LvcMergeConflict.Block block && block.container() != null;
    }

    public int openConflicts(Collection<LvcMergeConflict> conflicts)
    {
        return (int) this.withSlots(conflicts).filter(conflict -> this.choice(conflict) == null).count();
    }

    /** How many choices there are to make, the slots of containers merged by slot included. */
    public int choiceCount(Collection<LvcMergeConflict> conflicts)
    {
        return (int) this.withSlots(conflicts).count();
    }

    private Stream<LvcMergeConflict> withSlots(Collection<LvcMergeConflict> conflicts)
    {
        return conflicts.stream().flatMap(conflict -> Stream.concat(Stream.of(conflict), this.slotsToChoose(conflict).stream()));
    }

    private List<LvcMergeConflict.Slot> slotsToChoose(LvcMergeConflict conflict)
    {
        return this.choice(conflict) == LvcBranchMergeConflictResolution.SLOTS ? ((LvcMergeConflict.Block) conflict).slots() : List.of();
    }

    /** What a container merged by slot will hold; an open slot is still at its base. */
    public LvcMergeBlockPayload mergedContainer(LvcMergeConflict.Block block) throws IOException
    {
        return block.container().merge(slot -> this.choice(new LvcMergeConflict.Slot(block, slot)));
    }

    /** True when a structural choice changed since the list was made, so blocks may have come or gone. */
    public boolean needsListing()
    {
        return this.report == null || this.report.conflicts().stream().filter(LvcMergeConflict::structural)
                .anyMatch(conflict -> this.choice(conflict) != this.listedWith.get(conflict.key()));
    }

    public boolean canMerge()
    {
        return !this.needsListing() && this.report.complete() && this.openConflicts(this.report.conflicts()) == 0;
    }

    public static void forgetChoices()
    {
        remembered = null;
    }

    public boolean isExpanded(LvcMergeRow row)
    {
        boolean openAtFirst = switch (row.type())
        {
            case STRUCTURE, BLOCKS, ENTITIES, CONTAINER -> true;
            case AUTOMATIC -> this.report.conflicts().isEmpty();
            default -> false;
        };
        return row.type().expandable() && openAtFirst != this.toggled.contains(row.id());
    }

    public void toggleExpanded(LvcMergeRow row)
    {
        if (!this.toggled.remove(row.id()))
        {
            this.toggled.add(row.id());
        }
    }

    public List<LvcMergeRow> visibleRows()
    {
        List<LvcMergeRow> rows = new ArrayList<>();
        this.addVisible(this.sections, rows);
        return rows;
    }

    private void addVisible(List<LvcMergeRow> from, List<LvcMergeRow> rows)
    {
        for (LvcMergeRow row : from)
        {
            rows.add(row);

            if (this.isExpanded(row))
            {
                this.addVisible(this.childrenOf(row), rows);
            }
        }
    }

    private List<LvcMergeRow> childrenOf(LvcMergeRow row)
    {
        // The rows below a group can be many, so they are only made while it is open.
        return switch (row.type())
        {
            case GROUP -> row.conflicts().stream().map(conflict -> conflictRow(this.slotsToChoose(conflict).isEmpty() ?
                    LvcMergeRow.Type.GROUP_CONFLICT : LvcMergeRow.Type.CONTAINER, conflict)).toList();
            case CONTAINER -> conflictRows(LvcMergeRow.Type.SLOT, this.slotsToChoose(row.conflicts().getFirst()));
            default -> this.children.getOrDefault(row.id(), List.of());
        };
    }

    private void buildRows()
    {
        List<LvcMergeConflict> structural = this.report.conflicts().stream().filter(LvcMergeConflict::structural).toList();
        List<LvcMergeConflict> blocks = this.report.conflicts().stream().filter(LvcMergeConflict.Block.class::isInstance).toList();
        List<LvcMergeConflict> entities = this.report.conflicts().stream().filter(LvcMergeConflict.Entities.class::isInstance).toList();
        this.sections = new ArrayList<>();
        this.children = new HashMap<>();
        this.addSection(LvcMergeRow.Type.STRUCTURE, structural, conflictRows(LvcMergeRow.Type.CONFLICT, structural));
        this.addSection(LvcMergeRow.Type.BLOCKS, blocks, this.conflictGroups(blocks));
        this.addSection(LvcMergeRow.Type.ENTITIES, entities, conflictRows(LvcMergeRow.Type.CONFLICT, entities));
        this.addSection(LvcMergeRow.Type.AUTOMATIC, List.of(), this.automaticGroups());
    }

    private void addSection(LvcMergeRow.Type type, List<LvcMergeConflict> conflicts, List<LvcMergeRow> children)
    {
        if (!children.isEmpty())
        {
            boolean automatic = type == LvcMergeRow.Type.AUTOMATIC;
            this.sections.add(new LvcMergeRow(type, type.name(), 0, conflicts, automatic ? this.report.automatic() : List.of(),
                    automatic ? this.report.automaticEntities() : List.of()));
            this.children.put(type.name(), children);
        }
    }

    private static List<LvcMergeRow> conflictRows(LvcMergeRow.Type type, List<? extends LvcMergeConflict> conflicts)
    {
        return conflicts.stream().map(conflict -> conflictRow(type, conflict)).toList();
    }

    private static LvcMergeRow conflictRow(LvcMergeRow.Type type, LvcMergeConflict conflict)
    {
        return new LvcMergeRow(type, "conflict " + conflict.key(), 0, List.of(conflict), List.of(), List.of());
    }

    private List<LvcMergeRow> conflictGroups(List<LvcMergeConflict> conflicts)
    {
        Map<String, Map<BlockPos, LvcMergeConflict>> bySite = new TreeMap<>();

        for (LvcMergeConflict conflict : conflicts)
        {
            LvcMergeConflict.Block block = (LvcMergeConflict.Block) conflict;
            bySite.computeIfAbsent(block.siteId(), ignored -> new HashMap<>()).put(blockPos(block.position()), block);
        }

        List<LvcMergeRow> rows = new ArrayList<>();
        bySite.forEach((site, blocks) -> LvcSpatialDiffGroups.nearbyComponents(blocks.keySet()).forEach(group ->
                rows.add(new LvcMergeRow(LvcMergeRow.Type.GROUP, "group " + site + " " + group.getFirst().toShortString(),
                        rows.size() + 1, group.stream().map(blocks::get).toList(), List.of(), List.of()))));
        return rows;
    }

    private List<LvcMergeRow> automaticGroups()
    {
        Map<String, Map<BlockPos, LvcMergeAutoChange>> bySite = new TreeMap<>();
        this.report.automatic().forEach(change ->
                bySite.computeIfAbsent(change.siteId(), ignored -> new HashMap<>()).put(blockPos(change.position()), change));
        List<LvcMergeRow> rows = new ArrayList<>();
        bySite.forEach((site, blocks) -> LvcSpatialDiffGroups.nearbyComponents(blocks.keySet()).forEach(group ->
                rows.add(new LvcMergeRow(LvcMergeRow.Type.AUTOMATIC_GROUP, "automatic " + site + " " + group.getFirst().toShortString(),
                        rows.size() + 1, List.of(), group.stream().map(blocks::get).toList(), List.of()))));
        this.report.automaticEntities().forEach(change -> rows.add(new LvcMergeRow(LvcMergeRow.Type.AUTOMATIC_ENTITIES,
                "automatic " + change.sides().key(), 0, List.of(), List.of(), List.of(change))));
        return rows;
    }

    private record Remembered(Path repositoryDirectory, String currentCommitId, String sourceCommitId,
                              Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices)
    {
        private boolean matches(Path directory, LvcMergeConflictReport report)
        {
            return this.repositoryDirectory.equals(directory) && this.currentCommitId.equals(report.currentCommitId()) &&
                    this.sourceCommitId.equals(report.sourceCommitId());
        }
    }
}
