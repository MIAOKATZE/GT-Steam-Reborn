// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;

/** Server-only production UI probes, deliberately independent of machine structure construction. */
public final class TestLabUiProbes {

    private TestLabUiProbes() {}

    public static List<TestLabTask> tasks() {
        List<TestLabTask> tasks = new ArrayList<>();
        for (MetaTileEntityID id : MetaTileEntityID.values()) {
            if (id == MetaTileEntityID.ORE_INTEGRATION_CENTER && !MTEMineralIntegrationCenter.REGISTRATION_ENABLED)
                continue;
            tasks.add(new TestLabUiTask(id, false));
            if (!ControllerRevision.isNewMeta(id.ID) && id.name()
                .startsWith("CRITICAL_") && id != MetaTileEntityID.CRITICAL_SINGULARITY_COMPRESSOR) {
                tasks.add(new TestLabUiTask(id, true));
            }
        }
        TestLabUiTerminalCatalog.addTasks(tasks);
        return Collections.unmodifiableList(tasks);
    }
}
