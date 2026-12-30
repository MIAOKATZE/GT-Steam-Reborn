// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import net.minecraft.tileentity.TileEntity;

import com.miaokatze.gtsr.common.critical.CriticalStructureMonitor;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure.Frame;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure.Shape;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;

/** Checks dependency evidence reuse against actual sparse-world reads, not only cache field contents. */
final class CenterReadinessEvidenceFixture {

    static void run() throws Exception {
        SparseWorld world = world();
        MTEMineralIntegrationCenter machine = center(world);
        IGregTechTileEntity te = machine.getBaseMetaTileEntity();
        world.tiles.put(key(te.getXCoord(), te.getYCoord(), te.getZCoord()), (TileEntity) te);
        CenterStructure structure = (CenterStructure) get(machine, "structure");
        set(structure, "formedSectors", 1);
        Frame frame = new Frame(te);
        Shape body = CenterStructure.optionalShape("tower-3");
        Shape wing = CenterStructure.optionalShape("sector-0");
        fill(world, frame, body);
        fill(world, frame, wing);
        int ports = 0;
        BaseMetaTileEntity first = null;
        for (int i = 0; i < body.count() && ports < 64; i++) if (CenterStructure.portCasing(body, i)) {
            BaseMetaTileEntity port = new BaseMetaTileEntity();
            port.setWorldObj(world);
            port.xCoord = frame.x(body.x[i], body.z[i] + 19);
            port.yCoord = frame.y + body.y[i] - 2;
            port.zCoord = frame.z(body.x[i], body.z[i] + 19);
            MTEHatchInputBus meta = new MTEHatchInputBus("readiness_evidence_" + ports, 1, new String[0], null);
            meta.setBaseMetaTileEntity(port);
            world.tiles.put(key(port.xCoord, port.yCoord, port.zCoord), port);
            world.cells.put(key(port.xCoord, port.yCoord, port.zCoord), new Cell(GregTechAPI.sBlockMachines, 0));
            if (first == null) first = port;
            ports++;
        }
        check(ports == 64, "evidence fixture exercises many real GT port identities");
        clean(structure, body, wing);
        CenterClaims.get(world)
            .track(frame, structure);
        structure.collectHatches(te, (hatch, texture) -> {});
        check(structure.isExecutionReady(te) && structure.isNewBatchReady(te), "ready dependencies establish evidence");
        world.blockReads = world.tileReads = world.chunkChecks = 0;
        for (int tick = 0; tick < 6500; tick++) {
            world.now++;
            check(!structure.hatchesNeedBinding(te), "unchanged known ports do not request rebinding");
            check(
                structure.isExecutionReady(te) && structure.isNewBatchReady(te) && structure.isExecutionReady(te),
                "stable execution and debit retain current monitor gates");
        }
        int probes = 6500 / CenterStructure.SLOW_PORT_POLL_TICKS;
        check(
            world.blockReads <= ports * probes && world.tileReads <= ports * probes,
            "6500 stable ticks read ports at most once per slow poll period, with no duplicate same-tick readiness walk");
        check(
            world.chunkChecks <= ports * probes,
            "stable footprint proof is reused instead of rechecking every tower/wing chunk each call");
        result.put("stableReadinessPortBlockReads", world.blockReads);
        result.put("stableReadinessPortTileReads", world.tileReads);

        // The detached harness has no production Mixin dispatch; send the actual GT lifecycle callback explicitly.
        set(first, "tileEntityInvalid", true);
        CenterClaims.tileChanged(world, first.xCoord, first.yCoord, first.zCoord);
        check(
            !structure.isExecutionReady(te) && !structure.isNewBatchReady(te),
            "same-tick TE invalidation immediately rejects previously positive evidence");
        clean(structure, body, wing);
        check(!structure.isExecutionReady(te), "an invalid native TE cannot authorize execution after geometry proof");
        set(first, "tileEntityInvalid", false);
        check(
            !structure.isNewBatchReady(te),
            "unknown port evidence cannot become valid without an availability event");
        CenterClaims.tileChanged(world, first.xCoord, first.yCoord, first.zCoord);
        clean(structure, body, wing);
        structure.collectHatches(te, (hatch, texture) -> {});
        check(structure.isNewBatchReady(te), "same TE validation event permits fresh port evidence");

        // Third-party changes with no callback remain bounded by the slow identity fallback.
        first.isDead = true;
        world.now += CenterStructure.SLOW_PORT_POLL_TICKS;
        check(
            structure.hatchesNeedBinding(te) && !structure.isNewBatchReady(te),
            "identity fallback includes native meta.isValid, even when TE/meta references stay identical");
        first.isDead = false;
        CenterClaims.tileChanged(world, first.xCoord, first.yCoord, first.zCoord);
        clean(structure, body, wing);
        structure.collectHatches(te, (hatch, texture) -> {});
        check(structure.isExecutionReady(te), "native validity restoration recovers after fresh evidence");

        long remote = chunk(
            frame.x(wing.x[wing.count() - 1], wing.z[wing.count() - 1] + 19) >> 4,
            frame.z(wing.x[wing.count() - 1], wing.z[wing.count() - 1] + 19) >> 4);
        world.missing.add(remote);
        CenterClaims.chunkChanged(world, (int) (remote >> 32), (int) remote);
        check(
            !structure.isExecutionReady(te) && !structure.isNewBatchReady(te),
            "same-tick chunk unload revokes execution and debit evidence");
        clean(structure, body, wing);
        check(!structure.isExecutionReady(te), "footprint proof records unavailable chunks without loading them");
        world.missing.clear();
        for (int tick = 0; tick < 6500; tick++) {
            world.now++;
            check(
                !structure.isExecutionReady(te) && !structure.isNewBatchReady(te),
                "unknown footprint does not silently pass when no chunk availability event was delivered");
        }
        CenterClaims.chunkChanged(world, (int) (remote >> 32), (int) remote);
        clean(structure, body, wing);
        check(structure.isNewBatchReady(te), "chunk availability event establishes fresh loaded-footprint proof");
        ((TileEntity) te).xCoord++;
        check(
            !structure.isExecutionReady(te) && !structure.isNewBatchReady(te),
            "controller frame identity change cannot reuse geometry or readiness from its previous position");
        structure.detach(te);
        check(
            get(structure, "portEvidenceWorld") == null && get(structure, "footprintEvidenceWorld") == null,
            "detach releases runtime world evidence and cannot retain an authorization");
        CenterClaims.unload(world);
        result.put("readinessEvidence", "PASS");
    }

    private static void clean(CenterStructure structure, Shape body, Shape wing) throws Exception {
        clean((CriticalStructureMonitor) get(structure, "tower"), body.count());
        clean(((CriticalStructureMonitor[]) get(structure, "sectors"))[0], wing.count());
    }

    private static void clean(CriticalStructureMonitor monitor, int count) {
        monitor.restoreValidation(count);
        while (monitor.isFastSweep()) monitor.tickSamples(count, index -> CriticalStructureMonitor.Sample.MATCH);
    }
}
