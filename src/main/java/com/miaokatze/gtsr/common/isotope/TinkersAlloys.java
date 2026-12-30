// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.isotope;

import net.minecraft.item.ItemStack;

import gregtech.api.enums.Materials;
import tconstruct.TConstruct;
import tconstruct.library.TConstructRegistry;
import tconstruct.library.tools.ArrowMaterial;
import tconstruct.library.tools.BowMaterial;
import tconstruct.library.tools.DualMaterialToolPart;
import tconstruct.library.tools.ToolMaterial;
import tconstruct.smeltery.TinkerSmeltery;
import tconstruct.tools.TinkerTools;
import tconstruct.weaponry.TinkerWeaponry;
import vexatos.tgregworks.TGregworks;
import vexatos.tgregworks.reference.PartTypes;
import vexatos.tgregworks.util.TGregUtils;

/** Called after the BartWorks injector, before TGregworks recipes and Iguana material overrides. */
final class TinkersAlloys {

    private TinkersAlloys() {}

    static int castingCount() {
        return TConstructRegistry.getTableCasting()
            .getCastingRecipes()
            .size();
    }

    static boolean configure(Materials alloy, AlloyTools stats) {
        Integer id = TGregworks.registry.matIDs.get(alloy);
        if (id == null) return false; // Respect disabled materials and the pack's saved ID assignments.
        updateMaterial(id, alloy.getName(), stats);
        if (TinkerSmeltery.metalPattern != null) registerCasting(alloy, id);
        return true;
    }

    static void updateMaterial(int id, String name, AlloyTools stats) {
        ToolMaterial material = TConstructRegistry.toolMaterials.get(id);
        if (material == null || !name.equals(material.name())
            || TConstructRegistry.getMaterial(material.name()) != material)
            throw new IllegalStateException("Inconsistent TGregworks material: " + name);

        // TConstruct materials are immutable. Keep both lookup tables in sync, as Iguana Tweaks does.
        ToolMaterial updated = new ToolMaterial(
            material.name(),
            material.localizationString,
            material.harvestLevel,
            material.durability,
            material.miningspeed,
            stats.attack,
            stats.handle,
            stats.reinforced,
            stats.stonebound,
            material.tipStyle,
            material.primaryColor);
        TConstructRegistry.toolMaterials.put(id, updated);
        TConstructRegistry.toolMaterialStrings.put(updated.name(), updated);
        TConstructRegistry.bowMaterials.put(id, new BowMaterial(stats.draw, stats.flight));
        TConstructRegistry.arrowMaterials.put(id, new ArrowMaterial(stats.weight, stats.fragility));
    }

    /** Extrusion time scales with GT durability. Cast the same parts at the native half-ingot prices. */
    private static void registerCasting(Materials alloy, int id) {
        var table = TConstructRegistry.getTableCasting();
        for (PartTypes part : PartTypes.VALUES) {
            if (part.getCounterpart() == null) continue;
            ItemStack cast = part.getPatternItem();
            if (cast == null || cast.getItem() == null) continue;
            cast.stackSize = 1;
            table.addCastingRecipe(
                TGregUtils.newItemStack(alloy, part, 1),
                alloy.getMolten(TConstruct.chunkLiquidValue * part.getPrice()),
                cast,
                50);
        }
        // TGregworks normally coats rods in the solidifier. Allow a basic wood core on the casting table as well.
        if (TinkerWeaponry.partBolt != null) table.addCastingRecipe(
            DualMaterialToolPart.createDualMaterial(TinkerWeaponry.partBolt, TinkerTools.MaterialID.Wood, id),
            alloy.getMolten(TConstruct.ingotLiquidValue),
            new ItemStack(TinkerTools.toolRod, 1, TinkerTools.MaterialID.Wood),
            true,
            150);
    }
}
