package me.arnavpmr.lvc;

import me.arnavpmr.lvc.litematica.gui.LvcNumberNudgeIntegrationTest;
import me.arnavpmr.lvc.litematica.diff.LvcSpatialDiffGroupsIntegrationTest;
import me.arnavpmr.lvc.mc.preview.LvcChangePreviewIntegrationTest;
import me.arnavpmr.lvc.core.git.auth.LvcGitHubAuthIntegrationTest;
import me.arnavpmr.lvc.litematica.integration.selection.LvcEditDraftGuardIntegrationTest;
import me.arnavpmr.lvc.litematica.integration.selection.LvcTransientSubRegionSelectionIntegrationTest;
import me.arnavpmr.lvc.litematica.integration.verifier.VerifierInventoryComponentIntegrationTest;
import fi.dy.masa.litematica.schematic.verifier.LvcVerifierHiddenMismatchIntegrationTest;

final class LvcIntegrationTestSuite
{
    private LvcIntegrationTestSuite()
    {
    }

    static void runAll() throws Exception
    {
        LvcIntegrationFixtures.bootstrapMinecraft();
        LvcSpatialDiffGroupsIntegrationTest.runAll();
        LvcChangePreviewIntegrationTest.runAll();
        LvcTransientSubRegionSelectionIntegrationTest.runAll();
        LvcEditDraftGuardIntegrationTest.runAll();
        LvcVerifierHiddenMismatchIntegrationTest.runAll();
        LvcBlockInspectionIntegrationTest.runAll();
        LvcRepositoryIntegrationTest.runAll();
        LvcPlacementMemoryIntegrationTest.runAll();
        LvcPlacementLocksIntegrationTest.runAll();
        LvcFriendlyErrorsIntegrationTest.runAll();
        LvcTaskRegistryIntegrationTest.runAll();
        LvcVerifierStartGuardIntegrationTest.runAll();
        LvcOperationRecoveryIntegrationTest.runAll();
        LvcSemanticStorageIntegrationTest.runAll();
        LvcCoreSemanticFlowIntegrationTest.runAll();
        LvcCoreUiRulesIntegrationTest.runAll();
        LvcPlacementTurnIntegrationTest.runAll();
        LvcTurnedProjectIntegrationTest.runAll();
        LvcNumberNudgeIntegrationTest.runAll();
        LvcVersionStepsIntegrationTest.runAll();
        LvcVersionExportIntegrationTest.runAll();
        LvcVersionCompareIntegrationTest.runAll();
        LvcLitematicImportIntegrationTest.runAll();
        LvcGitHubAuthIntegrationTest.runAll();
        VerifierInventoryComponentIntegrationTest.runAll();
        LvcLayerBoundaryIntegrationTest.runAll();
    }
}
