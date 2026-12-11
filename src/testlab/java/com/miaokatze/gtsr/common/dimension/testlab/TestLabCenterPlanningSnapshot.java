// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import com.miaokatze.gtsr.common.machine.orecenter.CenterPlanner;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Read-only testlab cursor witness. No recipe call, resource simulation or mutation is performed here. */
final class TestLabCenterPlanningSnapshot {

    private static final String[] NAMES = { "preparePhase", "prepareCursor", "inputIndex", "deferredIndex",
        "graphIndex", "nodeIndex", "executions", "rootPaid", "prepared", "boostConfigured", "finished" };
    private final Field[] cursors = new Field[NAMES.length];
    private Field planning;
    private String status = "available";

    TestLabCenterPlanningSnapshot() {
        try {
            planning = MTEMineralIntegrationCenter.class.getDeclaredField("planning");
            planning.setAccessible(true);
            for (int i = 0; i < NAMES.length; i++) {
                cursors[i] = CenterPlanner.Session.class.getDeclaredField(NAMES[i]);
                cursors[i].setAccessible(true);
            }
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            status = unavailable.getClass()
                .getSimpleName() + ": "
                + unavailable.getMessage();
            planning = null;
        }
    }

    int[] buffer() {
        return new int[NAMES.length + 1];
    }

    void read(IGregTechTileEntity tile, int[] target) {
        Arrays.fill(target, -1);
        if (planning == null || tile == null || !(tile.getMetaTileEntity() instanceof MTEMineralIntegrationCenter))
            return;
        try {
            Object session = planning.get(tile.getMetaTileEntity());
            target[0] = session == null ? 0 : System.identityHashCode(session);
            if (session == null) return;
            for (int i = 0; i < cursors.length; i++)
                target[i + 1] = cursors[i].getType() == boolean.class ? (cursors[i].getBoolean(session) ? 1 : 0)
                    : cursors[i].getInt(session);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            status = unavailable.getClass()
                .getSimpleName() + ": "
                + unavailable.getMessage();
            planning = null;
            Arrays.fill(target, -1);
        }
    }

    String status() {
        return status;
    }

    static Map<String, Object> fields(int[] values) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sessionIdentity", values[0]);
        for (int i = 0; i < NAMES.length; i++) result.put(NAMES[i], values[i + 1]);
        return result;
    }
}
