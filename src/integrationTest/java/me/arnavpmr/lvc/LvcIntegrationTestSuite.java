package me.arnavpmr.lvc;

import me.arnavpmr.lvc.diff.LvcSpatialDiffGroupsIntegrationTest;
import me.arnavpmr.lvc.core.git.auth.LvcGitHubAuthIntegrationTest;
import me.arnavpmr.lvc.integration.litematica.selection.LvcEditDraftGuardIntegrationTest;
import me.arnavpmr.lvc.integration.litematica.selection.LvcTransientSubRegionSelectionIntegrationTest;
import me.arnavpmr.lvc.integration.litematica.verifier.VerifierInventoryComponentIntegrationTest;
import fi.dy.masa.litematica.schematic.verifier.LvcVerifierHiddenMismatchIntegrationTest;

final class LvcIntegrationTestSuite
{
    private LvcIntegrationTestSuite()
    {
    }

    static void runAll() throws Exception
    {
        LvcSpatialDiffGroupsIntegrationTest.runAll();
        LvcTransientSubRegionSelectionIntegrationTest.runAll();
        LvcEditDraftGuardIntegrationTest.runAll();
        LvcVerifierHiddenMismatchIntegrationTest.runAll();
        LvcBlockInspectionIntegrationTest.runAll();
        LvcRepositoryIntegrationTest.runAll();
        LvcFriendlyErrorsIntegrationTest.runAll();
        LvcTaskRegistryIntegrationTest.runAll();
        LvcVerifierStartGuardIntegrationTest.runAll();
        LvcOperationRecoveryIntegrationTest.runAll();
        LvcSemanticStorageIntegrationTest.runAll();
        LvcCoreSemanticFlowIntegrationTest.runAll();
        LvcVersionExportIntegrationTest.runAll();
        LvcLitematicImportIntegrationTest.runAll();
        LvcGitHubAuthIntegrationTest.runAll();
        VerifierInventoryComponentIntegrationTest.runAll();
        LvcLayerBoundaryIntegrationTest.runAll();
    }
}
