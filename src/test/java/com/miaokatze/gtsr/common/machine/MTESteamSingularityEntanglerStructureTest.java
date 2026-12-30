// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.structure.MachineShape;

class MTESteamSingularityEntanglerStructureTest {

    @Test
    void pipesAndFramesUseNativeElementsInsteadOfDecoration() {
        MachineShape shape = MachineShape.of(ControllerRevision.STEAM_SINGULARITY_ENTANGLER);
        assertEquals(1270, shape.count("main", "port:A"));
        assertEquals(48, shape.count("main", "native:B"));
        assertEquals(92, shape.count("main", "native:C"));
        assertEquals(939, shape.count("main", "glass"));
    }
}
