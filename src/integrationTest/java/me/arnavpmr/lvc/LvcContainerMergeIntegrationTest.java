package me.arnavpmr.lvc;

import static me.arnavpmr.lvc.LvcIntegrationFixtures.placementAt;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.player;
import static me.arnavpmr.lvc.LvcIntegrationFixtures.singleLineSite;
import static me.arnavpmr.lvc.LvcRepositoryTestSupport.commitCurrent;
import static me.arnavpmr.lvc.LvcRepositoryTestSupport.readOnlyChunk;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import me.arnavpmr.lvc.core.git.LvcBranchMergeConflictResolution;
import me.arnavpmr.lvc.core.git.LvcGitBranchOps;
import me.arnavpmr.lvc.core.git.LvcMergeConflict;
import me.arnavpmr.lvc.core.git.LvcMergeConflictException;
import me.arnavpmr.lvc.core.git.LvcMergeConflictReport;
import me.arnavpmr.lvc.core.git.LvcMergeContainer;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcChunkCoordinate;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.storage.LvcRepository;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;
import me.arnavpmr.lvc.litematica.merge.LvcMergeRow;
import me.arnavpmr.lvc.litematica.merge.LvcMergeSession;
import me.arnavpmr.lvc.mc.git.LvcMinecraftBranchMerge;
import me.arnavpmr.lvc.mc.nbt.LvcCanonicalNbt;

final class LvcContainerMergeIntegrationTest
{
    private static final String FEATURE = "feature/containers";
    private static final LvcIntPosition CHEST = new LvcIntPosition(0, 0, 0);
    private static final LvcMergeConflict.Key CHEST_KEY = LvcMergeConflictListIntegrationTest.block(0);
    private static final LvcBranchMergeConflictResolution BASE = LvcBranchMergeConflictResolution.BASE;
    private static final LvcBranchMergeConflictResolution INCOMING = LvcBranchMergeConflictResolution.INCOMING;
    private static final LvcBranchMergeConflictResolution YOURS = LvcBranchMergeConflictResolution.YOURS;
    private static final LvcBranchMergeConflictResolution SLOTS = LvcBranchMergeConflictResolution.SLOTS;

    private LvcContainerMergeIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("container changes in different slots can both be kept", LvcContainerMergeIntegrationTest::keepsChangesInDifferentSlots);
        IntegrationTestSupport.run("container slots changed on both branches are chosen one by one", LvcContainerMergeIntegrationTest::choosesSlotsChangedOnBothBranches);
        IntegrationTestSupport.run("container data outside the slots is chosen on its own", LvcContainerMergeIntegrationTest::choosesOtherData);
        IntegrationTestSupport.run("blocks that are no container cannot be merged by slot", LvcContainerMergeIntegrationTest::otherBlocksHaveNoSlots);
        IntegrationTestSupport.run("merge list shows the slots left to choose", LvcContainerMergeIntegrationTest::listShowsSlots);
        IntegrationTestSupport.run("branches can be compared without a three-way merge", LvcContainerMergeIntegrationTest::comparesWithoutMerging);
    }

    private static void keepsChangesInDifferentSlots() throws Exception
    {
        Path repo = chests(chest(null, 0, "apple"), chest(null, 0, "apple", 1, "bread"), chest(null, 2, "emerald"));
        LvcMergeConflictReport report = LvcMinecraftBranchMerge.findConflicts(repo, FEATURE, Map.of());
        IntegrationTestSupport.assertEquals(List.of(CHEST_KEY), keys(report.unresolved()), "a container is never merged by slot without asking");

        LvcMinecraftBranchMerge.mergeBranch(repo, report, player("SlotMerger"), Map.of(CHEST_KEY, SLOTS));
        IntegrationTestSupport.assertEquals(Map.of(1, "minecraft:bread", 2, "minecraft:emerald"), items(repo),
                "added items of both branches stay and the removed one is gone");
    }

    private static void choosesSlotsChangedOnBothBranches() throws Exception
    {
        Path repo = chests(chest(null, 0, "apple", 3, "stone"), chest(null, 0, "bread", 3, "dirt", 5, "gold_ingot"),
                chest(null, 0, "emerald", 7, "diamond"));
        LvcMergeConflictReport report = LvcMinecraftBranchMerge.findConflicts(repo, FEATURE, Map.of(CHEST_KEY, SLOTS));
        IntegrationTestSupport.assertEquals(List.of(slot(0), slot(3)), keys(report.unresolved()), "only slots changed on both sides are open");

        try
        {
            LvcMinecraftBranchMerge.mergeBranch(repo, report, player("SlotMerger"), Map.of(CHEST_KEY, SLOTS, slot(0), INCOMING));
            throw new AssertionError("an open slot should stop the merge");
        }
        catch (LvcMergeConflictException expected)
        {
            IntegrationTestSupport.assertEquals(List.of(slot(3)), keys(expected.conflicts()), "open slot");
        }

        LvcMinecraftBranchMerge.mergeBranch(repo, report, player("SlotMerger"),
                Map.of(CHEST_KEY, SLOTS, slot(0), INCOMING, slot(3), BASE));
        IntegrationTestSupport.assertEquals(Map.of(0, "minecraft:emerald", 3, "minecraft:stone", 5, "minecraft:gold_ingot", 7, "minecraft:diamond"),
                items(repo), "every slot takes its own side");
    }

    private static void choosesOtherData() throws Exception
    {
        Path repo = chests(chest("Old", 0, "apple"), chest("Mine", 0, "apple", 1, "bread"), chest("Theirs", 0, "apple", 2, "emerald"));
        LvcMergeConflict.Key data = slot(LvcMergeContainer.OTHER_DATA);
        LvcMergeConflictReport report = LvcMinecraftBranchMerge.findConflicts(repo, FEATURE, Map.of(CHEST_KEY, SLOTS));
        IntegrationTestSupport.assertEquals(List.of(data), keys(report.unresolved()), "a name changed on both sides is open");
        LvcMinecraftBranchMerge.mergeBranch(repo, report, player("NameMerger"), Map.of(CHEST_KEY, SLOTS, data, INCOMING));
        IntegrationTestSupport.assertEquals("Theirs", chestTag(repo).getStringOr("CustomName", ""), "chosen name");
        IntegrationTestSupport.assertEquals(Map.of(0, "minecraft:apple", 1, "minecraft:bread", 2, "minecraft:emerald"), items(repo), "items stay");
    }

    private static void otherBlocksHaveNoSlots() throws Exception
    {
        LvcMergeConflictListIntegrationTest.LineRepo repo = LvcMergeConflictListIntegrationTest.conflictingLine();
        Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices = new HashMap<>();
        LvcMergeConflictReport report = LvcMinecraftBranchMerge.findConflicts(repo.path(), LvcMergeConflictListIntegrationTest.FEATURE, choices);
        report.conflicts().forEach(conflict -> choices.put(conflict.key(), SLOTS));
        IntegrationTestSupport.assertEquals(report.conflicts().size(),
                LvcMinecraftBranchMerge.findConflicts(repo.path(), LvcMergeConflictListIntegrationTest.FEATURE, choices).unresolved().size(),
                "a plain block merged by slot is still open");
    }

    private static void listShowsSlots() throws Exception
    {
        LvcMergeSession.forgetChoices();
        Path repo = chests(chest(null, 0, "apple"), chest(null, 0, "bread", 1, "stick"), chest(null, 0, "emerald"));
        LvcMergeSession session = new LvcMergeSession(repo);
        session.update(LvcMinecraftBranchMerge.findConflicts(repo, FEATURE, Map.of()), Map.of());
        LvcMergeRow group = rows(session, LvcMergeRow.Type.GROUP).getFirst();
        session.toggleExpanded(group);
        session.choose(group.conflicts(), SLOTS);
        IntegrationTestSupport.assertTrue(!session.needsListing(), "slots need no new list");
        IntegrationTestSupport.assertEquals(1, session.openConflicts(group.conflicts()), "one slot is open");
        IntegrationTestSupport.assertTrue(!session.canMerge(), "an open slot blocks the merge");
        IntegrationTestSupport.assertEquals(1, rows(session, LvcMergeRow.Type.CONTAINER).size(), "the container opens up");

        LvcMergeRow slot = rows(session, LvcMergeRow.Type.SLOT).getFirst();
        session.choose(slot.conflicts(), YOURS);
        IntegrationTestSupport.assertTrue(session.canMerge(), "everything is chosen");
        CompoundTag shown = LvcCanonicalNbt.decodeUnnamedCompound(
                session.mergedContainer((LvcMergeConflict.Block) group.conflicts().getFirst()).blockEntityNbt());
        LvcMinecraftBranchMerge.mergeBranch(repo, session.report(), player("ListMerger"), session.choices());
        IntegrationTestSupport.assertEquals(shown, chestTag(repo), "the shown container is the merged one");

        session.choose(group.conflicts(), INCOMING);
        IntegrationTestSupport.assertEquals(0, rows(session, LvcMergeRow.Type.SLOT).size(), "a whole side has no slots to choose");
        LvcMergeSession.forgetChoices();
    }

    private static void comparesWithoutMerging() throws Exception
    {
        Path repo = Files.createTempDirectory("lvc-compare-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        LvcSemanticRepository.initProject(repo, "Compare", singleLineSite(4), placementAt(0, 0, 0), reader, player("CompareInitial"));
        LvcGitBranchOps.createAndCheckoutBranch(repo, FEATURE);
        reader.setBlock(CHEST, "minecraft:gold_block");
        reader.setEntities(new LvcChunkCoordinate(0, 0, 0), List.of(new LvcChunk.EntityRecord(
                LvcSemanticTestSupport.entityPayload("minecraft:item_frame", 0.5, 0.0, 0.5))));
        commitCurrent(repo, reader, "CompareFeature", "feature");

        assertOneSided(LvcMinecraftBranchMerge.compare(repo, LvcGitBranchOps.DEFAULT_BRANCH, Map.of()), YOURS);
        LvcGitBranchOps.checkoutBranchToWorkingTree(repo, LvcGitBranchOps.DEFAULT_BRANCH);
        String head = LvcRepository.resolveHead(repo).getName();
        assertOneSided(LvcMinecraftBranchMerge.compare(repo, FEATURE, Map.of()), INCOMING);
        IntegrationTestSupport.assertEquals(head, LvcRepository.resolveHead(repo).getName(), "comparing must not move HEAD");
        IntegrationTestSupport.assertTrue(!LvcGitBranchOps.hasUncommittedChanges(repo), "comparing must not write files");
    }

    private static void assertOneSided(LvcMergeConflictReport report, LvcBranchMergeConflictResolution side)
    {
        IntegrationTestSupport.assertTrue(report.conflicts().isEmpty() && report.baseCommitId() != null, "one-sided changes do not conflict");
        IntegrationTestSupport.assertEquals(List.of(side), report.automatic().stream().map(change -> change.from()).toList(), "changed block");
        IntegrationTestSupport.assertEquals(List.of(side), report.automaticEntities().stream().map(change -> change.from()).toList(), "changed entities");
    }

    private static Path chests(CompoundTag base, CompoundTag yours, CompoundTag incoming) throws Exception
    {
        Path repo = Files.createTempDirectory("lvc-container-merge-");
        FakeWorldReader reader = new FakeWorldReader("minecraft:stone");
        reader.setBlock(CHEST, "minecraft:chest[facing=north,type=single,waterlogged=false]");
        reader.setBlockEntity(CHEST, base);
        LvcSemanticRepository.initProject(repo, "Containers", singleLineSite(4), placementAt(0, 0, 0), reader, player("ContainerInitial"));
        LvcGitBranchOps.createAndCheckoutBranch(repo, FEATURE);
        reader.setBlockEntity(CHEST, incoming);
        commitCurrent(repo, reader, "ContainerFeature", "feature");
        LvcGitBranchOps.checkoutBranchToWorkingTree(repo, LvcGitBranchOps.DEFAULT_BRANCH);
        reader.setBlockEntity(CHEST, yours);
        commitCurrent(repo, reader, "ContainerMain", "main");
        return repo;
    }

    private static CompoundTag chest(@Nullable String name, Object... slotsAndItems)
    {
        CompoundTag chest = new CompoundTag();
        chest.putString("id", "minecraft:chest");
        ListTag items = new ListTag();

        for (int i = 0; i < slotsAndItems.length; i += 2)
        {
            CompoundTag item = new CompoundTag();
            item.putByte("Slot", ((Integer) slotsAndItems[i]).byteValue());
            item.putString("id", "minecraft:" + slotsAndItems[i + 1]);
            item.putInt("count", 1);
            items.add(item);
        }

        chest.put("Items", items);

        if (name != null)
        {
            chest.putString("CustomName", name);
        }

        return chest;
    }

    private static CompoundTag chestTag(Path repo) throws Exception
    {
        return LvcCanonicalNbt.decodeUnnamedCompound(readOnlyChunk(repo).blockEntities().getFirst().canonicalNbt());
    }

    private static Map<Integer, String> items(Path repo) throws Exception
    {
        Map<Integer, String> items = new TreeMap<>();
        ListTag tags = chestTag(repo).getListOrEmpty("Items");

        for (int i = 0; i < tags.size(); i++)
        {
            CompoundTag item = tags.getCompoundOrEmpty(i);
            items.put((int) item.getByteOr("Slot", (byte) -1), item.getStringOr("id", ""));
        }

        return items;
    }

    private static LvcMergeConflict.Key slot(int slot)
    {
        return new LvcMergeConflict.Key(LvcMergeConflictException.Reason.CONTAINER_SLOT, "main", null, CHEST, null, slot);
    }

    private static List<LvcMergeConflict.Key> keys(List<LvcMergeConflict> conflicts)
    {
        return conflicts.stream().map(LvcMergeConflict::key).toList();
    }

    private static List<LvcMergeRow> rows(LvcMergeSession session, LvcMergeRow.Type type)
    {
        return session.visibleRows().stream().filter(row -> row.type() == type).toList();
    }
}
