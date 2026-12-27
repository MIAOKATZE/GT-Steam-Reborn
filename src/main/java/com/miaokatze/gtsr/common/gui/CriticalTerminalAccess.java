// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui;

import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.Recipe;
import com.miaokatze.gtsr.common.critical.CriticalMachineKind;

interface CriticalTerminalAccess {

    CriticalBusinessSnapshot sample();

    boolean loom();

    boolean permitted();

    void press(String action);

    void configure(CriticalMachineKind kind, int value);

    Presets presets();

    void save(int slot, long revision, Recipe recipe);

    final class Presets {

        final long revision;
        final int active;
        final Recipe[] recipes;

        Presets(long revision, int active, Recipe[] recipes) {
            this.revision = revision;
            this.active = active;
            this.recipes = recipes;
        }
    }
}
