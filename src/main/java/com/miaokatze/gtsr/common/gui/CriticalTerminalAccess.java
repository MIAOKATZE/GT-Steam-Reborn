// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
