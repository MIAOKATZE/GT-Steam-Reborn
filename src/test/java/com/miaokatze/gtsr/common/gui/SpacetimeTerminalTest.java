// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import static com.miaokatze.gtsr.common.machine.SpacetimeProduction.PRODUCTION;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SpacetimeTerminalTest {

    @Test
    void liveReadoutsDoNotRebaseTheDraftButConcurrentEditsDoConflict() {
        var plan = new SpacetimeTerminal.Draft();
        long saved = PRODUCTION | 1, edit = PRODUCTION | 3;
        assertTrue(plan.receive(saved, 5));
        plan.value = edit;
        assertFalse(plan.receive(saved, 5));
        assertEquals(5, plan.version);
        assertTrue(plan.dirty());
        assertFalse(plan.conflict);

        // A second player may have switched modes and switched back between two snapshots.
        assertTrue(plan.receive(saved, 7));
        assertTrue(plan.conflict);
        assertEquals(edit, plan.value);
        assertTrue(plan.receive(1, 8));
        assertTrue(plan.conflict);
        assertEquals(edit, plan.value);
        plan.revert();
        assertFalse(plan.dirty());
        assertFalse(plan.conflict);
        assertEquals(1, plan.value);
        assertEquals(8, plan.version);
    }

    @Test
    void confirmedSelectionAndUntouchedViewTrackTheServer() {
        var plan = new SpacetimeTerminal.Draft();
        plan.receive(0, 0);
        plan.receive(PRODUCTION | 1, 1);
        assertEquals(PRODUCTION | 1, plan.value);
        plan.value = PRODUCTION | 6;
        plan.receive(PRODUCTION | 6, 2);
        assertFalse(plan.dirty());
        assertFalse(plan.conflict);
        assertEquals(2, plan.version);
    }
}
