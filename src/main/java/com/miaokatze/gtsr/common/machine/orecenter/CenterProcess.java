// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;

/**
 * Processing modes hosted by the 12 processing modules (<= 2 processes per module).
 * Pure-Java safe: GT5u {@link RecipeMaps} references are resolved lazily inside {@link #recipes()}.
 */
public enum CenterProcess {

    // Pure Ore (5 modules)
    CRUSHER(CenterModule.CRUSHER, "gt.recipe.macerator", true),
    HAMMER(CenterModule.CRUSHER, "gt.recipe.forgehammer", true),
    WASHER(CenterModule.WASHER, "gt.recipe.orewasher", true),
    SIMPLE_WASHER(CenterModule.WASHER, "gt.recipe.simplewasher", true),
    SIFTER(CenterModule.SIFTER, "gt.recipe.sifter", true),
    CENTRIFUGE(CenterModule.CENTRIFUGE, "gt.recipe.multicentrifuge", true),
    SEPARATION(CenterModule.CENTRIFUGE, "gt.recipe.multicentrifuge", false),
    SMELTING(CenterModule.SMELTING, "gt.recipe.furnace", false),
    RECYCLER(CenterModule.SMELTING, "ic.recipe.recycler", false),

    // Mid-Tier (3 modules)
    THERMAL_CENTRIFUGE(CenterModule.THERMAL_CENTRIFUGE, "gt.recipe.thermalcentrifuge", true),
    PYROLYSE(CenterModule.THERMAL_CENTRIFUGE, "gt.recipe.pyrolyse", false),
    FLUID_EXTRACTOR(CenterModule.EXTRACTOR, "gt.recipe.fluidextractor", false),
    CHEMICAL_BATH(CenterModule.EXTRACTOR, "gt.recipe.chemicalbath", true),
    SEPARATOR(CenterModule.SEPARATOR, "gt.recipe.electromagneticseparator", true),
    AUTOCLAVE(CenterModule.SEPARATOR, "gt.recipe.autoclave", false),

    // Core-Tier (4 modules)
    ELECTROLYZER(CenterModule.ELECTROLYZER, "gt.recipe.multielectro", false),
    MIXER(CenterModule.ELECTROLYZER, "gt.recipe.multimixer", false),
    REACTOR(CenterModule.REACTOR, "gt.recipe.largechemicalreactor", false),
    CRACKING(CenterModule.REACTOR, "gt.recipe.cracking", false),
    FURNACE(CenterModule.FURNACE, "gt.recipe.blastfurnace", false),
    VACUUM_FREEZER(CenterModule.FURNACE, "gt.recipe.vacuumfreezer", false),
    DRYER(CenterModule.DRYER, "gt.recipe.multidehydrator", false),
    DISTILLATION_TOWER(CenterModule.DRYER, "gt.recipe.distillationtower", false);

    public final CenterModule module;
    public final String recipeMap;
    final boolean mineralYield;

    CenterProcess(CenterModule module, String recipeMap, boolean mineralYield) {
        this.module = module;
        this.recipeMap = recipeMap;
        this.mineralYield = mineralYield;
    }

    /** Lazily resolves the live GT5u RecipeMap (never invoked during pure-Java unit tests). */
    public RecipeMap<?> recipes() {
        return switch (this) {
            case HAMMER -> RecipeMaps.hammerRecipes;
            case RECYCLER -> RecipeMaps.recyclerRecipes;
            case PYROLYSE -> RecipeMaps.pyrolyseRecipes;
            case CHEMICAL_BATH -> RecipeMaps.chemicalBathRecipes;
            case AUTOCLAVE -> RecipeMaps.autoclaveRecipes;
            case MIXER -> RecipeMaps.mixerNonCellRecipes;
            case CRACKING -> RecipeMaps.crackingRecipes;
            case VACUUM_FREEZER -> RecipeMaps.vacuumFreezerRecipes;
            case DISTILLATION_TOWER -> RecipeMaps.distillationTowerRecipes;
            default -> RecipeMap.ALL_RECIPE_MAPS.get(recipeMap);
        };
    }

    /** Parses a serialized process name, migrating legacy solid {@code EXTRACTOR} to {@link #FLUID_EXTRACTOR}. */
    public static CenterProcess fromName(String name) {
        if (name == null || name.isEmpty()) throw new IllegalArgumentException("Empty process name");
        if ("EXTRACTOR".equals(name)) return FLUID_EXTRACTOR;
        return valueOf(name);
    }

    /** Returns the processes hosted by the given module (at most 2 for any processing module). */
    public static List<CenterProcess> forModule(CenterModule module) {
        if (module == null) return Collections.emptyList();
        List<CenterProcess> list = new ArrayList<>(2);
        for (CenterProcess process : values()) {
            if (process.module == module) list.add(process);
        }
        return Collections.unmodifiableList(list);
    }

    public boolean installed(int[] grades) {
        return grades != null && module.ordinal() < grades.length && grades[module.ordinal()] > 0;
    }

    public boolean installed(int[][] gradeCounts) {
        return gradeCounts != null && module.ordinal() < gradeCounts.length
            && module.bayCount(gradeCounts[module.ordinal()]) > 0;
    }

    public boolean mineralYield() {
        return mineralYield;
    }

    /** Supports integrated circuit configurations 0..24 for all processes except SMELTING and RECYCLER. */
    public boolean supportsCircuit() {
        return this != SMELTING && this != RECYCLER;
    }

    /** Alias for {@link #supportsCircuit()} preserved for caller readability. */
    public boolean hasCircuitSlot() {
        return supportsCircuit();
    }

    /**
     * Returns {@code true} ONLY for the 6 non-electric ore-processing processes that can run without an energy hatch.
     * Note: {@link #RECYCLER} is {@code false} and requires an energy hatch.
     */
    public boolean isLvEnergyExempt() {
        return switch (this) {
            case CRUSHER, HAMMER, WASHER, SIMPLE_WASHER, CENTRIFUGE, SMELTING -> true;
            default -> false;
        };
    }

    /** Suggested auxiliary whitelist capacity for UI editors (legacy callers). */
    public int auxiliarySlots() {
        return switch (this) {
            case REACTOR, MIXER -> 3;
            case FURNACE, PYROLYSE, CRACKING, AUTOCLAVE, CHEMICAL_BATH -> 2;
            default -> 0;
        };
    }

    /** Linear chain model uses a single unified output channel per step. */
    public int outletCount() {
        return 1;
    }
}
