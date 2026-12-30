// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.tileentity.TileEntity;

import com.miaokatze.gtsr.common.critical.CriticalStructureMonitor;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure.Frame;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure.Shape;

import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;

/** Actual known-port reads: balanced slices, bounded identity latency and complete-round evidence. */
final class CenterPortPollingFixture {

    static void run() throws Exception {
        cadence(1);
        cadence(21);
        cadence(2343);
        result.put("slicedKnownPortIdentity", "PASS");
    }

    private static void cadence(int count) throws Exception {
        SparseWorld world = world();
        MTEMineralIntegrationCenter machine = center(world);
        var te = machine.getBaseMetaTileEntity();
        CenterStructure structure = (CenterStructure) get(machine, "structure");
        Frame frame = new Frame(te);
        Shape body = CenterStructure.optionalShape("tower-3");
        Shape wing = CenterStructure.optionalShape("sector-0");
        fill(world, frame, body);
        fill(world, frame, wing);
        set(structure, "formedSectors", 1);
        clean((CriticalStructureMonitor) get(structure, "tower"), body.count());
        clean(((CriticalStructureMonitor[]) get(structure, "sectors"))[0], wing.count());
        TrackingTiles tiles = new TrackingTiles(world);
        world.tiles = tiles;
        int ports = 0;
        for (int i = 0; i < body.count() && ports < count; i++) if (CenterStructure.portCasing(body, i)) {
            BaseMetaTileEntity port = new BaseMetaTileEntity();
            port.setWorldObj(world);
            port.xCoord = frame.x(body.x[i], body.z[i] + 19);
            port.yCoord = frame.y + body.y[i] - 2;
            port.zCoord = frame.z(body.x[i], body.z[i] + 19);
            new MTEHatchInputBus("port_polling_" + ports, 1, new String[0], null).setBaseMetaTileEntity(port);
            tiles.put(key(port.xCoord, port.yCoord, port.zCoord), port);
            world.cells.put(key(port.xCoord, port.yCoord, port.zCoord), new Cell(GregTechAPI.sBlockMachines, 0));
            ports++;
        }
        check(ports == count, "poll fixture has the requested number of native ports");
        structure.collectHatches(te, (hatch, texture) -> {});
        check(structure.isNewBatchReady(te), "first complete proof remains required and sufficient");
        tiles.tracking = true;
        for (String position : tiles.keySet()) tiles.last.put(position, world.now);
        // A negative verdict may only be renewed positively after every port has passed the new round.
        int period = CenterStructure.SLOW_PORT_POLL_TICKS;
        set(structure, "portsAvailable", false);
        Object proof = get(structure, "portEvidenceIdentity");
        for (int tick = 1; tick <= period * 5; tick++) {
            world.now++;
            int reads = world.tileReads;
            check(!structure.hatchesNeedBinding(te), "stable sliced ports do not request rebinding");
            int slicedReads = world.tileReads - reads;
            check(slicedReads <= (count + period - 1) / period, "one tick reads at most its balanced known-port slice");
            check(
                !structure.hatchesNeedBinding(te) && world.tileReads == reads + slicedReads,
                "repeated same-tick binding requests never duplicate a slice");
            if (tick < period) {
                check(
                    get(structure, "portEvidenceIdentity") == proof && !structure.isNewBatchReady(te),
                    "an incomplete identity round cannot mint positive readiness evidence");
            } else check(structure.isNewBatchReady(te), "complete unchanged round renews native readiness");
        }
        for (String position : tiles.keySet()) {
            check(
                tiles.visits.getOrDefault(position, 0) == 5,
                "each known port is checked exactly once per slow poll period");
            check(world.now - tiles.last.get(position) < period, "tail of each port schedule remains bounded");
        }
        result.put("slicedPortMaxChecksPerTick" + count, (count + period - 1) / period);

        tiles.tracking = false;
        String lastSlice = tiles.last.entrySet()
            .stream()
            .filter(entry -> entry.getValue() == world.now)
            .findFirst()
            .orElseThrow(() -> new AssertionError("the final tick must check at least one known port"))
            .getKey();
        BaseMetaTileEntity changed = (BaseMetaTileEntity) tiles.get(lastSlice);
        changed.isDead = true;
        for (int tick = 1; tick <= period; tick++) {
            world.now++;
            boolean binding = structure.hatchesNeedBinding(te);
            check(
                binding == (tick == period),
                "a just-checked port's silent validity change is found within exactly one slow poll period");
        }
        check(!structure.isNewBatchReady(te), "discovered silent identity change immediately blocks a fresh debit");
        changed.isDead = false;
        clean((CriticalStructureMonitor) get(structure, "tower"), body.count());
        structure.collectHatches(te, (hatch, texture) -> {});
        check(structure.isNewBatchReady(te), "rebinding after silent change requires a fresh complete proof");

        // A missed caller interval still retains the slow fallback's catch-up behavior.
        changed.isDead = true;
        world.now += period;
        check(
            structure.hatchesNeedBinding(te) && !structure.isNewBatchReady(te),
            "a full slow-poll caller gap checks all due identities and immediately revokes changed meta validity");
        changed.isDead = false;
        structure.dependencyChanged(
            (int) com.miaokatze.gtsr.common.critical.CriticalStructureAlignment
                .unrotateX(changed.xCoord - frame.x, changed.zCoord - frame.z, frame.facing),
            changed.yCoord - frame.y + 2,
            (int) com.miaokatze.gtsr.common.critical.CriticalStructureAlignment
                .unrotateZ(changed.xCoord - frame.x, changed.zCoord - frame.z, frame.facing) - 19);
        check(!structure.isNewBatchReady(te), "native dependency event remains an immediate gate before any slice");
        clean((CriticalStructureMonitor) get(structure, "tower"), body.count());
        structure.collectHatches(te, (hatch, texture) -> {});
        check(structure.isNewBatchReady(te), "native restoration retains its complete first-proof gate");
        structure.chunkChanged();
        check(!structure.isExecutionReady(te), "chunk transition revokes execution before the next sliced check");
        structure.detach(te);
    }

    private static void clean(CriticalStructureMonitor monitor, int count) {
        monitor.restoreValidation(count);
        while (monitor.isFastSweep()) monitor.tickSamples(count, index -> CriticalStructureMonitor.Sample.MATCH);
    }

    private static final class TrackingTiles extends HashMap<String, TileEntity> {

        private final SparseWorld world;
        final Map<String, Long> last = new HashMap<>();
        final Map<String, Integer> visits = new HashMap<>();
        boolean tracking;

        TrackingTiles(SparseWorld world) {
            this.world = world;
        }

        @Override
        public TileEntity get(Object position) {
            if (tracking && containsKey(position)) {
                String key = (String) position;
                Long previous = last.put(key, world.now);
                check(
                    previous == null || world.now - previous <= CenterStructure.SLOW_PORT_POLL_TICKS,
                    "each native port identity completes its next check within one slow poll period");
                visits.merge(key, 1, Integer::sum);
            }
            return super.get(position);
        }
    }
}
