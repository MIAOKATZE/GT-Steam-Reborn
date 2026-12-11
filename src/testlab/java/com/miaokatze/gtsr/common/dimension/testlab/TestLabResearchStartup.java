// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import net.minecraft.item.ItemStack;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.critical.recipe.CriticalShellCatalog;
import com.miaokatze.gtsr.common.items.CenterModuleItems;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;
import com.miaokatze.miaokatzecore.api.recipe.RecipeRegistration;

import cpw.mods.fml.common.Loader;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.AssemblyLineUtils;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipe.RecipeAssemblyLine;
import gregtech.api.util.GTUtility;
import tectech.recipe.TecTechRecipeMaps;
import tectech.recipe.TecTechRecipeMaps.TTResearchStationALRecipe;

/** One opt-in serverStarting snapshot, before the first Core registration tick. */
final class TestLabResearchStartup {

    private static final String ENABLED = "gtsr.test.nativeResearchColdStart";
    private static List<Map<String, Object>> rows;
    private static List<String> failures;
    private static boolean beforeFirstTick;
    private static boolean tstLoaded;

    private TestLabResearchStartup() {}

    static void capture() {
        if (!Boolean.getBoolean(ENABLED)) return;
        rows = new ArrayList<>();
        failures = new ArrayList<>();
        beforeFirstTick = !RecipeRegistration.isComplete();
        tstLoaded = Loader.isModLoaded("TwistSpaceTechnology");
        Collection<GTRecipe> tst = tstLoaded ? tstRecipes() : Collections.emptyList();
        if (MTEMineralIntegrationCenter.REGISTRATION_ENABLED) {
            for (CenterModule module : CenterModule.values()) {
                capture(
                    module.name(),
                    CenterModuleItems.stack(module, 3),
                    CenterModuleItems.stack(module, 2),
                    false,
                    tst);
            }
        }
        capture("LOOM", GTSRItemList.CriticalLoom.get(1), shell("loom_controller"), true, tst);
        capture("SOLAR", GTSRItemList.CriticalSolar.get(1), shell("thermal_confinement_coil"), true, tst);
        capture("TURBINE", GTSRItemList.CriticalTurbine.get(1), shell("superconducting_contact"), true, tst);
        capture("BATTERY", GTSRItemList.CriticalBattery.get(1), shell("violet_phase_glass"), true, tst);
        capture("SUN", GTSRItemList.CriticalSun.get(1), shell("stellar_plasma_skin"), true, tst);
    }

    private static ItemStack shell(String id) {
        return CriticalShellCatalog.shell("v2_" + id, 1);
    }

    private static void capture(String name, ItemStack output, ItemStack research, boolean computation,
        Collection<GTRecipe> tst) {
        List<RecipeAssemblyLine> live = RecipeAssemblyLine.sAssemblylineRecipes.stream()
            .filter(recipe -> same(recipe.mOutput, output))
            .collect(Collectors.toList());
        Collection<RecipeAssemblyLine> index = AssemblyLineUtils.findALRecipeByOutput(output);
        long scanner = RecipeMaps.scannerFakeRecipes.getAllRecipes()
            .stream()
            .filter(
                recipe -> recipe.mInputs.length == 1 && recipe.mOutputs.length == 1
                    && same(recipe.mInputs[0], research)
                    && same(recipe.mOutputs[0], output))
            .count();
        List<TTResearchStationALRecipe> tt = TecTechRecipeMaps.researchableALRecipeList.stream()
            .filter(recipe -> same(recipe.mOutput, output))
            .collect(Collectors.toList());
        int hash = live.size() == 1 ? live.get(0)
            .getPersistentHash() : 0;
        boolean researchMatches = computation ? tt.size() == 1 && tt.get(0)
            .getPersistentHash() == hash
            && same(tt.get(0).mResearchItem, research)
            && tt.get(0).mComputation == 48000
            && tt.get(0).mComputationRequiredPerSec == 64
            && tt.get(0).mAmperage == 1
            && scanner == 0
            : live.size() == 1 && same(live.get(0).mResearchItem, research) && scanner == 1 && tt.isEmpty();
        long tstMatches = tst.stream()
            .filter(recipe -> recipe.mOutputs.length > 0 && same(recipe.mOutputs[0], output))
            .count();
        if (hash == 0 || index.size() != 1
            || !index.containsAll(live)
            || !researchMatches
            || tstLoaded && tstMatches != 1) {
            failures.add(name);
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("output", name);
        row.put("gtManufacturingRecords", live.size());
        row.put("gtIndexedRecords", index.size());
        row.put("gtPersistentHash", hash);
        row.put("scannerResearchRecords", scanner);
        row.put("tectechResearchRecords", tt.size());
        row.put("nativeResearchMatches", researchMatches);
        if (tstLoaded) row.put("tstManufacturingRecords", tstMatches);
        rows.add(row);
    }

    private static Collection<GTRecipe> tstRecipes() {
        try {
            Class<?> maps = Class.forName("com.Nxer.TwistSpaceTechnology.common.recipeMap.GTCMRecipe");
            RecipeMap<?> map = (RecipeMap<?>) maps.getField("AssemblyLineWithoutResearchRecipeMap")
                .get(null);
            return map.getAllRecipes();
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Cannot read the installed TST assembly matrix recipe map", ex);
        }
    }

    static Map<String, Object> verify() {
        if (rows == null) throw new IllegalStateException("Run with -D" + ENABLED + "=true");
        if (!beforeFirstTick)
            throw new IllegalStateException("The native index snapshot was taken after Core completion");
        if (rows.size() != 22 || !failures.isEmpty()) {
            throw new IllegalStateException(
                "Expected all 22 native research pairs before Core's first tick. rows=" + rows.size()
                    + ", invalid="
                    + failures);
        }
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("beforeCoreFirstTick", true);
        evidence.put("tstLoaded", tstLoaded);
        evidence.put("researchPairs", rows);
        return evidence;
    }

    static boolean same(ItemStack left, ItemStack right) {
        return GTUtility.areStacksEqual(left, right, false);
    }
}
