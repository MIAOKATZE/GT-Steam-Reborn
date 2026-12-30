// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import java.util.List;

import com.google.common.collect.ImmutableList;

/** Fluid amounts for a live terminal example or a frozen pre-terminal reaction. */
public final class CompoundRecipe {

    public final String id;
    public final List<Component> components;
    public final CriticalChemicalBlends.Result example;
    /** Used only to settle legacy version 5 receipts. */
    public final int peakMultiplier;
    public final int selectorCircuit;

    CompoundRecipe(String id, int peakMultiplier, Component... components) {
        if (components.length < 2 || components.length > 9 || peakMultiplier < 1 || peakMultiplier > 100)
            throw new IllegalArgumentException("Invalid compound recipe");
        this.id = id;
        this.example = null;
        this.peakMultiplier = peakMultiplier;
        this.selectorCircuit = components.length;
        this.components = ImmutableList.copyOf(components);
    }

    CompoundRecipe(String id, CriticalChemicalBlends.Result example, Component... components) {
        this.id = id;
        this.example = example;
        this.peakMultiplier = 0;
        this.selectorCircuit = 0;
        this.components = ImmutableList.copyOf(components);
    }

    public static final class Component {

        public final CriticalGTRecipes.ChemicalFuel fuel;
        public final int ratio;

        Component(CriticalGTRecipes.ChemicalFuel fuel, int ratio) {
            if (fuel == null || ratio <= 0) throw new IllegalArgumentException("Invalid compound component");
            this.fuel = fuel;
            this.ratio = ratio;
        }
    }
}
