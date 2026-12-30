package me.arnavpmr.lvc;

import static me.arnavpmr.lvc.LvcIntegrationFixtures.player;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import me.arnavpmr.lvc.core.git.LvcBranchMergeConflictResolution;
import me.arnavpmr.lvc.core.git.LvcMergeAutoChange;
import me.arnavpmr.lvc.core.git.LvcMergeConflict;
import me.arnavpmr.lvc.core.git.LvcMergeConflictReport;
import me.arnavpmr.lvc.core.git.LvcMergeSides;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.litematica.merge.LvcMergeRow;
import me.arnavpmr.lvc.litematica.merge.LvcMergeScenes;
import me.arnavpmr.lvc.litematica.merge.LvcMergeSession;
import me.arnavpmr.lvc.litematica.world.LvcSemanticWorldApplier;
import me.arnavpmr.lvc.mc.git.LvcMinecraftBranchMerge;
import me.arnavpmr.lvc.mc.merge.LvcSplitStructures;

final class LvcMergeSessionIntegrationTest
{
    private static final String FEATURE = LvcMergeConflictListIntegrationTest.FEATURE;
    private static final LvcBranchMergeConflictResolution BASE = LvcBranchMergeConflictResolution.BASE;
    private static final LvcBranchMergeConflictResolution INCOMING = LvcBranchMergeConflictResolution.INCOMING;
    private static final LvcBranchMergeConflictResolution YOURS = LvcBranchMergeConflictResolution.YOURS;

    private LvcMergeSessionIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("merge conflicts are chosen by group and one by one", LvcMergeSessionIntegrationTest::choosesByGroupAndSingly);
        IntegrationTestSupport.run("merge choices survive closing the screen", LvcMergeSessionIntegrationTest::choicesSurviveClosing);
        IntegrationTestSupport.run("structural merge choices ask for a new list", LvcMergeSessionIntegrationTest::structuralChoicesNeedListing);
        IntegrationTestSupport.run("merge preview shows what the merge commits", LvcMergeSessionIntegrationTest::previewMatchesTheMergeCommit);
        IntegrationTestSupport.run("merge preview keeps open conflicts at the base", LvcMergeSessionIntegrationTest::openConflictsShowTheBase);
        IntegrationTestSupport.run("merge choices that split two-block structures are found", LvcMergeSessionIntegrationTest::splitStructuresAreFound);
    }

    private static void choosesByGroupAndSingly() throws Exception
    {
        LvcMergeSession.forgetChoices();
        LvcMergeConflictListIntegrationTest.LineRepo repo = LvcMergeConflictListIntegrationTest.conflictingLine();
        LvcMergeSession session = session(repo);
        List<LvcMergeRow> groups = rows(session, LvcMergeRow.Type.GROUP);

        IntegrationTestSupport.assertEquals(List.of(1, 2), groups.stream().map(row -> row.conflicts().size()).sorted().toList(), "group sizes");
        IntegrationTestSupport.assertEquals(List.of(new LvcMergeAutoChange("main", new LvcIntPosition(5, 0, 0), INCOMING)),
                session.report().automatic(), "one-sided change is listed as merged by itself");
        LvcMergeRow pair = groups.stream().filter(row -> row.conflicts().size() == 2).findFirst().orElseThrow();
        IntegrationTestSupport.assertTrue(!session.isExpanded(pair), "groups start closed");
        session.toggleExpanded(pair);
        List<LvcMergeRow> single = rows(session, LvcMergeRow.Type.GROUP_CONFLICT);
        IntegrationTestSupport.assertEquals(2, single.size(), "an open group shows its conflicts");

        session.choose(pair.conflicts(), YOURS);
        IntegrationTestSupport.assertEquals(YOURS, session.commonChoice(pair.conflicts()), "group choice");
        IntegrationTestSupport.assertTrue(!session.canMerge(), "the other group is still open");
        session.choose(single.getFirst().conflicts(), INCOMING);
        IntegrationTestSupport.assertEquals(null, session.commonChoice(pair.conflicts()), "a differing single choice makes the group mixed");
        IntegrationTestSupport.assertEquals(0, session.openConflicts(pair.conflicts()), "mixed is not open");
        session.choose(groups.stream().filter(row -> row != pair).findFirst().orElseThrow().conflicts(), BASE);
        IntegrationTestSupport.assertTrue(session.canMerge(), "everything is chosen");
        LvcMergeSession.forgetChoices();
    }

    private static void choicesSurviveClosing() throws Exception
    {
        LvcMergeSession.forgetChoices();
        LvcMergeConflictListIntegrationTest.LineRepo repo = LvcMergeConflictListIntegrationTest.conflictingLine();
        LvcMergeSession first = session(repo);
        first.choose(first.report().conflicts(), INCOMING);

        IntegrationTestSupport.assertTrue(session(repo).canMerge(), "the same merge goes on with its choices");
        IntegrationTestSupport.assertEquals(Map.of(), session(LvcMergeConflictListIntegrationTest.conflictingLine()).choices(),
                "another merge starts empty");
        LvcMergeSession.forgetChoices();
        IntegrationTestSupport.assertEquals(Map.of(), session(repo).choices(), "a finished merge leaves no choices");
    }

    private static void structuralChoicesNeedListing() throws Exception
    {
        LvcMergeSession.forgetChoices();
        var repoDir = LvcMergeConflictListIntegrationTest.originConflictRepo();
        LvcMergeSession session = new LvcMergeSession(repoDir);
        session.update(LvcMinecraftBranchMerge.findConflicts(repoDir, FEATURE, Map.of()), Map.of());
        session.choose(session.report().conflicts(), YOURS);
        IntegrationTestSupport.assertTrue(session.needsListing() && !session.canMerge(), "a structural choice may change the list");
        var choices = session.choices();
        session.update(LvcMinecraftBranchMerge.findConflicts(repoDir, FEATURE, choices), choices);
        IntegrationTestSupport.assertTrue(session.canMerge(), "the new list has nothing left to choose");
        LvcMergeSession.forgetChoices();
    }

    private static void previewMatchesTheMergeCommit() throws Exception
    {
        LvcMergeConflictListIntegrationTest.LineRepo repo = LvcMergeConflictListIntegrationTest.conflictingLine();
        LvcMergeConflictReport report = LvcMinecraftBranchMerge.findConflicts(repo.path(), FEATURE, Map.of());
        Map<LvcMergeConflict.Key, LvcBranchMergeConflictResolution> choices = Map.of(
                LvcMergeConflictListIntegrationTest.block(0), INCOMING,
                LvcMergeConflictListIntegrationTest.block(17), YOURS,
                LvcMergeConflictListIntegrationTest.block(18), BASE);
        Function<BlockPos, BlockState> preview =
                new LvcMergeScenes.Lookup(new LvcMergeSides(repo.path(), report), report, choices).result("main");
        Map<Integer, BlockState> shown = new HashMap<>();

        for (int x = 0; x < 20; x++)
        {
            shown.put(x, preview.apply(new BlockPos(x, 0, 0)));
        }

        IntegrationTestSupport.assertEquals(null, preview.apply(new BlockPos(0, 1, 0)), "untracked positions are unknown");
        LvcMinecraftBranchMerge.mergeBranch(repo.path(), report, player("PreviewMerger"), choices);

        for (int x = 0; x < 20; x++)
        {
            IntegrationTestSupport.assertEquals(LvcSemanticWorldApplier.parseRestoreBlockState(
                    LvcMergeConflictListIntegrationTest.stateAt(repo.path(), x)), shown.get(x), "block at x=" + x);
        }
    }

    private static void openConflictsShowTheBase() throws Exception
    {
        LvcMergeConflictListIntegrationTest.LineRepo repo = LvcMergeConflictListIntegrationTest.conflictingLine();
        LvcMergeConflictReport report = LvcMinecraftBranchMerge.findConflicts(repo.path(), FEATURE, Map.of());
        LvcMergeScenes.Lookup lookup = new LvcMergeScenes.Lookup(new LvcMergeSides(repo.path(), report), report, Map.of());
        BlockPos conflict = new BlockPos(17, 0, 0);
        IntegrationTestSupport.assertTrue(lookup.result("main").apply(conflict).is(Blocks.STONE), "result of an open conflict");
        IntegrationTestSupport.assertTrue(lookup.side("main", YOURS).apply(conflict).is(Blocks.DIRT), "yours");
        IntegrationTestSupport.assertTrue(lookup.side("main", INCOMING).apply(conflict).is(Blocks.GOLD_BLOCK), "incoming");
    }

    private static void splitStructuresAreFound()
    {
        BlockPos lower = new BlockPos(0, 0, 0);
        BlockState lowerDoor = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState upperDoor = lowerDoor.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        Function<BlockPos, BlockState> door = blocks(Map.of(lower, lowerDoor, lower.above(), upperDoor));
        Function<BlockPos, BlockState> stone = blocks(Map.of(lower, Blocks.STONE.defaultBlockState(), lower.above(), Blocks.STONE.defaultBlockState()));
        Function<BlockPos, BlockState> half = blocks(Map.of(lower, lowerDoor, lower.above(), Blocks.STONE.defaultBlockState()));

        IntegrationTestSupport.assertEquals(List.of(lower), LvcSplitStructures.find(List.of(lower.above()), half, List.of(door, stone)),
                "half a door next to a conflict");
        IntegrationTestSupport.assertEquals(List.of(), LvcSplitStructures.find(List.of(lower), door, List.of(door, stone)), "a whole door");
        IntegrationTestSupport.assertEquals(List.of(), LvcSplitStructures.find(List.of(lower), half, List.of(half, stone)),
                "a door one side already had cut");
        IntegrationTestSupport.assertEquals(List.of(), LvcSplitStructures.find(List.of(lower),
                pos -> pos.equals(lower) ? lowerDoor : null, List.of(stone)), "an unknown neighbor is no reason to warn");

        BlockState piston = Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.EXTENDED, true)
                .setValue(BlockStateProperties.FACING, Direction.UP);
        IntegrationTestSupport.assertEquals(List.of(lower), LvcSplitStructures.find(List.of(lower), blocks(Map.of(lower, piston)), List.of(stone)),
                "an extended piston without its head");

        BlockState left = Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.CHEST_TYPE, ChestType.LEFT);
        BlockPos other = lower.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(left));
        Function<BlockPos, BlockState> chest = blocks(Map.of(lower, left, other, left.setValue(BlockStateProperties.CHEST_TYPE, ChestType.RIGHT)));
        IntegrationTestSupport.assertEquals(List.of(), LvcSplitStructures.find(List.of(lower), chest, List.of(stone)), "a whole double chest");
        IntegrationTestSupport.assertEquals(List.of(lower), LvcSplitStructures.find(List.of(lower), blocks(Map.of(lower, left)), List.of(stone)),
                "half a double chest");
    }

    private static Function<BlockPos, BlockState> blocks(Map<BlockPos, BlockState> blocks)
    {
        return pos -> blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
    }

    private static LvcMergeSession session(LvcMergeConflictListIntegrationTest.LineRepo repo) throws Exception
    {
        LvcMergeSession session = new LvcMergeSession(repo.path());
        session.update(LvcMinecraftBranchMerge.findConflicts(repo.path(), FEATURE, Map.of()), Map.of());
        return session;
    }

    private static List<LvcMergeRow> rows(LvcMergeSession session, LvcMergeRow.Type type)
    {
        return session.visibleRows().stream().filter(row -> row.type() == type).toList();
    }
}
