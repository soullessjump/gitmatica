package me.arnavpmr.lvc;

final class LvcSemanticStorageIntegrationTest
{
    private LvcSemanticStorageIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        LvcSemanticChunkStorageIntegrationTest.runAll();
        LvcCoreNbtInterfaceIntegrationTest.runAll();
        LvcSemanticManifestIntegrationTest.runAll();
        LvcSemanticCaptureScanIntegrationTest.runAll();
        LvcSemanticRepositoryLifecycleIntegrationTest.runAll();
        LvcSemanticOverlayCacheIntegrationTest.runAll();
        LvcSemanticSchematicIntegrationTest.runAll();
        LvcRemoteSparsePlannerIntegrationTest.runAll();
        LvcRetiredCoverageIntegrationTest.runAll();
        LvcSubRegionStructuralDiffIntegrationTest.runAll();
    }
}
