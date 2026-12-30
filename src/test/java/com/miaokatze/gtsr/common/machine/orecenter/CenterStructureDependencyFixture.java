// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import com.miaokatze.gtsr.common.critical.CriticalStructureMonitor;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure.Frame;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure.Shape;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Production index dispatch: unrelated edits, TE replacement, chunk IO and stable port binding. */
final class CenterStructureDependencyFixture {

    static void run() throws Exception {
        SparseWorld world = world();
        MTEMineralIntegrationCenter machine = center(world);
        IGregTechTileEntity te = machine.getBaseMetaTileEntity();
        world.tiles.put(key(te.getXCoord(), te.getYCoord(), te.getZCoord()), (net.minecraft.tileentity.TileEntity) te);
        CenterStructure structure = (CenterStructure) get(machine, "structure");
        Frame frame = new Frame(te);
        Shape body = CenterStructure.optionalShape("tower-3");
        fill(world, frame, body);
        CriticalStructureMonitor monitor = (CriticalStructureMonitor) get(structure, "tower");
        clean(monitor, body.count());
        CenterClaims.get(world)
            .track(frame, structure);
        CenterClaims.tileChanged(world, te.getXCoord(), 0, te.getZCoord());
        check(
            monitor.getStatus() == CriticalStructureMonitor.Status.VALID,
            "unrelated TE event in an indexed chunk does not invalidate real geometry");
        int x = frame.x(body.x[0], body.z[0] + 19);
        int y = frame.y + body.y[0] - 2;
        int z = frame.z(body.x[0], body.z[0] + 19);
        CenterClaims.tileChanged(world, x, y, z);
        check(
            monitor.isFastSweep() && monitor.getStatus() == CriticalStructureMonitor.Status.PENDING
                && !monitor.hasKnownDamage(),
            "TE identity event revokes evidence without inventing damage");
        clean(monitor, body.count());
        CenterClaims.chunkChanged(world, 10000, 10000);
        check(!monitor.isFastSweep(), "unrelated chunk transition leaves the controller stable");
        CenterClaims.chunkChanged(world, x >> 4, z >> 4);
        check(
            monitor.isFastSweep() && !monitor.hasKnownDamage(),
            "subscribed chunk transition schedules a fresh unknown validation");
        clean(monitor, body.count());
        structure.collectHatches(te, (hatch, texture) -> {});
        for (int tick = 0; tick < 6500; tick++) {
            world.now++;
            check(!structure.hatchesNeedBinding(te), "stable empty port identities never request repeated rebinding");
        }
        // This is a successful world write through the same production callback the Chunk mixin invokes.
        world.setBlock(x, y, z, net.minecraft.init.Blocks.air, 0, 2);
        CenterClaims.changed(world, x, y, z);
        check(monitor.hasKnownDamage(), "confirmed block mismatch is damage rather than an unknown TE event");
        CenterClaims.unload(world);
        result.put("indexedStructureDependencies", "PASS");
    }

    private static void clean(CriticalStructureMonitor monitor, int count) {
        monitor.restoreValidation(count);
        while (monitor.isFastSweep()) monitor.tickSamples(count, index -> CriticalStructureMonitor.Sample.MATCH);
    }
}
