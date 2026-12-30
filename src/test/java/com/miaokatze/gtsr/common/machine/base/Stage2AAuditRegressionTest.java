// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.biome.ProsperityBiomeRepairPolicy;
import com.miaokatze.gtsr.common.machine.MTESingularityDrillingHub;

/**
 * Pure-Java Stage 2A regression tests covering audit defects D2, D3, D4, D8 and P2 fixes:
 * <ul>
 * <li>D2 / P2: {@code MTECriticalMachine.resetInstanceValidationCaches()} clears validation and residual snapshot
 * fields on {@code loadNBTData}, {@code onRemoval}, and {@code onUnload}.</li>
 * <li>D3 / P2: {@code MTEHubArrayBase} resets auto-output backoff on {@code clearHatches()} and invalidates bound
 * cache nodes on re-registration; {@code MTESingularityDrillingHub} invalidates bound drill node cache and cost
 * cache on re-registration at the same address.</li>
 * <li>D4: {@code MTEGTSRRedstoneHatch} rejects unformed multiblock controllers and resets {@code nextUpdateTick}
 * on config/controller/NBT updates.</li>
 * <li>D8: {@code ProsperityBiomeChunkRepair} and {@code GTSRBiomeAuthority.preferredIdOf} use narrowed confirmed
 * conflict repair lookup rather than broad foreign overwrite.</li>
 * </ul>
 */
class Stage2AAuditRegressionTest {

    private static String readSource(String relativePath) throws IOException {
        return new String(Files.readAllBytes(Paths.get(relativePath)), StandardCharsets.UTF_8);
    }

    @Test
    void hubBoundCacheNodeInvalidateCacheClearsAllLookupFields() {
        MTEHubArrayBase.BoundCacheNode node = new MTEHubArrayBase.BoundCacheNode(10, 64, -20, 0, true, true);
        node.lastLookupTick = 1234L;
        node.nextLookupTick = 5678L;
        node.lastLookupLoaded = true;

        node.invalidateCache();

        assertNull(node.cachedTile);
        assertEquals(0L, node.lastLookupTick);
        assertEquals(0L, node.nextLookupTick);
        assertFalse(node.lastLookupLoaded);
    }

    @Test
    void hubAutoOutputBackoffResetAllRestoresImmediateTickAttempt() {
        MTEHubArrayBase.AutoOutputBackoff backoff = new MTEHubArrayBase.AutoOutputBackoff();
        backoff.prepareForTick(2);

        assertTrue(backoff.shouldAttempt(0));
        backoff.recordIdle(0);
        backoff.recordIdle(0);
        assertTrue(backoff.currentCooldown(0) > 0);
        assertFalse(backoff.shouldAttempt(0));

        backoff.resetAll();
        assertEquals(MTEHubArrayBase.AutoOutputBackoff.ACTIVE_INTERVAL, backoff.currentInterval(0));
        assertEquals(0, backoff.currentCooldown(0));
        assertTrue(backoff.shouldAttempt(0), "resetAll() must allow immediate attempt after clearHatches()");
    }

    @Test
    void drillingHubCostCacheMarkDirtyForcesImmediateRecompute() {
        MTESingularityDrillingHub.CostCache cache = new MTESingularityDrillingHub.CostCache();
        cache.update(12_000, true);
        assertFalse(cache.isDirty());
        assertFalse(cache.shouldRefresh(105L));

        cache.markDirty();
        assertTrue(cache.isDirty());
        assertTrue(cache.shouldRefresh(105L), "markDirty() must force immediate refresh on non-boundary ticks");
    }

    @Test
    void hubArrayAndDrillingHubInvalidateCacheOnSameAddressReregistration() throws IOException {
        String hubBase = readSource("src/main/java/com/miaokatze/gtsr/common/machine/base/MTEHubArrayBase.java");
        assertTrue(hubBase.contains("mAutoOutputBackoff.resetAll();"), "clearHatches must reset auto-output backoff");
        assertTrue(
            hubBase.contains("existing.isOutputMode = isOutputMode;\n            existing.invalidateCache();")
                || hubBase.contains("existing.isOutputMode = isOutputMode;\r\n            existing.invalidateCache();"),
            "MTEHubArrayBase.registerCacheNode must invalidate existing cache on re-registration");

        String drillingHub = readSource(
            "src/main/java/com/miaokatze/gtsr/common/machine/MTESingularityDrillingHub.java");
        assertTrue(drillingHub.contains("void invalidateCache()"), "BoundDrillNode must define invalidateCache()");
        assertTrue(
            drillingHub.contains(
                "if (existing != null) {\n            existing.invalidateCache();\n            mCostCache.markDirty();")
                || drillingHub.contains(
                    "if (existing != null) {\r\n            existing.invalidateCache();\r\n            mCostCache.markDirty();"),
            "MTESingularityDrillingHub.registerCacheNode must invalidate cache and dirty cost cache on same-address re-registration");
    }

    @Test
    void criticalMachineResetsValidationAndResidualSnapshotFieldsOnLifecycleTransitions() throws IOException {
        String critical = readSource("src/main/java/com/miaokatze/gtsr/common/machine/MTECriticalMachine.java");
        int methodIdx = critical.indexOf("private void resetInstanceValidationCaches()");
        assertTrue(methodIdx >= 0, "resetInstanceValidationCaches() must exist");
        int methodEnd = critical.indexOf("}", methodIdx);
        String body = critical.substring(methodIdx, methodEnd);

        String[] requiredResets = { "loomValidationTick = Long.MIN_VALUE;", "loomValidationPending = true;",
            "loomStructureValid = false;", "loomGeometryValid = false;", "previousJournalState = -1;",
            "previousCanonicalValidation = false;", "hatchesDirty = true;", "hatchDiscoveryTick = Long.MIN_VALUE;",
            "hatchDiscoveryOwner = null;", "hatchDiscoveryRevision = Long.MIN_VALUE;", "cachedResourcePorts = null;",
            "portSnapshot.clear();", "portProbeScratch.clear();", "meSnapshotTick = Long.MIN_VALUE;",
            "meItemsSnapshot = new ItemStack[0];", "meFluidsSnapshot = new FluidStack[0];",
            "lastDisplayResultKind = Integer.MIN_VALUE;", "lastDisplayResultEu = Long.MIN_VALUE;",
            "previewWorld = null;", "previewSelection = null;", "cachedPartner = null;" };
        for (String expected : requiredResets) {
            assertTrue(body.contains(expected), "resetInstanceValidationCaches() must contain: " + expected);
        }

        String afterMethod = critical.substring(methodEnd);
        int loadIdx = afterMethod.indexOf("public void loadNBTData");
        int removalIdx = afterMethod.indexOf("public void onRemoval");
        int unloadIdx = afterMethod.indexOf("public void onUnload");
        assertTrue(loadIdx >= 0 && removalIdx > loadIdx && unloadIdx > removalIdx);
        assertTrue(
            afterMethod.substring(loadIdx, removalIdx)
                .contains("resetInstanceValidationCaches();"));
        assertTrue(
            afterMethod.substring(removalIdx, unloadIdx)
                .contains("resetInstanceValidationCaches();"));
        assertTrue(
            afterMethod.substring(unloadIdx)
                .contains("resetInstanceValidationCaches();"));
    }

    @Test
    void redstoneHatchValidatesFormedMultiblockAndResetsUpdateTickOnMutations() throws IOException {
        String redstone = readSource("src/main/java/com/miaokatze/gtsr/common/machine/base/MTEGTSRRedstoneHatch.java");
        assertTrue(
            redstone.contains("controllerMeta instanceof MTEMultiBlockBase mb && !mb.mMachine"),
            "validateController() must detach unformed multiblock controllers");

        String[] resetCallers = { "public void loadNBTData(", "public void setController(", "public void setEntryKey(",
            "public void setThreshold(", "public void setInverted(", "public void setUpdateInterval(" };
        for (String sig : resetCallers) {
            int start = redstone.indexOf(sig);
            assertTrue(start >= 0, "Missing method: " + sig);
            int end = redstone.indexOf("\n    }", start);
            assertTrue(end > start, "Malformed method body for: " + sig);
            String methodBody = redstone.substring(start, end);
            assertTrue(
                methodBody.contains("nextUpdateTick = 0;"),
                sig + " must reset nextUpdateTick = 0 for immediate refresh");
        }
    }

    @Test
    void prosperityBiomeChunkRepairUsesNarrowedRepairableLookup() throws IOException {
        boolean[] validWith199 = ProsperityBiomeRepairPolicy
            .buildValidLookup(new int[] { 183, 194, 195, 197, 198, 199 });
        boolean[] emptyRepairable = ProsperityBiomeRepairPolicy.buildRepairableLookup(validWith199, 199, 199);
        assertEquals(0, emptyRepairable.length);

        String authority = readSource(
            "src/main/java/com/miaokatze/gtsr/common/dimension/framework/GTSRBiomeAuthority.java");
        assertTrue(
            authority.contains("public int preferredIdOf(BiomeId key)"),
            "GTSRBiomeAuthority must expose preferredIdOf");

        String chunkRepair = readSource(
            "src/main/java/com/miaokatze/gtsr/common/dimension/prosperity/biome/ProsperityBiomeChunkRepair.java");
        assertTrue(
            chunkRepair.contains("ProsperityBiomeRepairPolicy.buildRepairableLookup("),
            "ProsperityBiomeChunkRepair must build narrowed repairableLookup");
        assertTrue(
            chunkRepair.contains("ProsperityBiomeRepairPolicy.hasRepairableConflictBiome("),
            "ProsperityBiomeChunkRepair must fast-path check hasRepairableConflictBiome");
        assertTrue(
            chunkRepair.contains("ProsperityBiomeRepairPolicy.isRepairableConflictId("),
            "ProsperityBiomeChunkRepair must guard per-column repair with isRepairableConflictId");
    }
}
