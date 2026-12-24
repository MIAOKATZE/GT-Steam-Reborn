// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import net.minecraft.item.ItemStack;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;

import bartworks.system.material.Werkstoff;
import gregtech.api.enums.Materials;
import gregtech.api.recipe.RecipeMaps;
import gregtech.common.items.IDMetaTool01;
import gregtech.common.items.MetaGeneratedTool01;
import tconstruct.library.TConstructRegistry;
import tconstruct.library.tools.DualMaterialToolPart;
import tconstruct.tools.TinkerTools;
import tconstruct.weaponry.TinkerWeaponry;
import vexatos.tgregworks.TGregworks;
import vexatos.tgregworks.reference.PartTypes;
import vexatos.tgregworks.util.TGregUtils;

/** Query the finished pack registries after all late material and recipe overrides. */
final class TestLabAlloyTools {

    private TestLabAlloyTools() {}

    static void verify(Map<String, Object> report) throws Exception {
        Map<String, Set<Integer>> rotors = new HashMap<>();
        Map<Integer, Integer> magazines = new LinkedHashMap<>();
        ItemStack ammo = GTSRItemList.ContainmentAmmo.get(1);
        for (var recipe : RecipeMaps.assemblerRecipes.getAllRecipes()) {
            if (!recipe.mEnabled || recipe.mOutputs.length == 0) continue;
            ItemStack output = recipe.mOutputs[0];
            if (output == null) continue;
            if (ammo.isItemEqual(output)) magazines.merge(output.stackSize, 1, Integer::sum);
            if (output.getItem() != MetaGeneratedTool01.INSTANCE || !output.hasTagCompound()) continue;
            var tool = output.getTagCompound()
                .getCompoundTag("GT.ToolStats");
            if (tool.getLong("MaxDamage") > 0)
                rotors.computeIfAbsent(tool.getString("PrimaryMaterial"), ignored -> new HashSet<>())
                    .add(output.getItemDamage());
        }
        require(
            magazines.getOrDefault(1, 0) == 12 && magazines.getOrDefault(2, 0) == 8
                && magazines.getOrDefault(4, 0) == 10,
            "1225 assembler yields " + magazines);
        report.put("1225.recipesByYield", magazines);

        Map<String, Integer> ids = new LinkedHashMap<>();
        int casts = 0;
        try (var reader = new InputStreamReader(
            TestLabAlloyTools.class.getResourceAsStream("/assets/gtsr/isotope/materials.json"),
            StandardCharsets.UTF_8)) {
            for (var element : new Gson().fromJson(reader, JsonObject.class)
                .getAsJsonArray("metals")) {
                JsonObject spec = element.getAsJsonObject();
                String name = spec.get("name")
                    .getAsString();
                Materials alloy = Werkstoff.werkstoffVarNameHashMap.get(name)
                    .getBridgeMaterial();
                Set<Integer> tools = rotors.get(name);
                for (var rotor : new IDMetaTool01[] { IDMetaTool01.TURBINE_SMALL, IDMetaTool01.TURBINE,
                    IDMetaTool01.TURBINE_LARGE, IDMetaTool01.TURBINE_HUGE })
                    require(tools != null && tools.contains(rotor.ID), "No assembled " + name + " " + rotor);
                Integer id = TGregworks.registry.matIDs.get(alloy);
                require(id != null && !ids.containsValue(id), "Missing or reused TGregworks ID " + name);
                ids.put(name, id);
                profile(alloy, id, spec.getAsJsonObject("tools"));
                casts += casting(alloy, id);
            }
        }
        require(ids.size() == 18 && casts == 504, "Alloy coverage " + ids.size() + "/" + casts);
        report.put("tgregworks.ids", ids);
        report.put("tgregworks.casts", casts);
        report.put("gt.rotors", ids.size() * 4);
    }

    private static void profile(Materials alloy, int id, JsonObject stats) {
        String name = alloy.getName();
        require(
            alloy.mDurability == stats.get("durability")
                .getAsInt() && alloy.mToolQuality
                    == stats.get("quality")
                        .getAsInt()
                && alloy.mToolSpeed == stats.get("speed")
                    .getAsFloat()
                && alloy.mSteamMultiplier == stats.get("steam")
                    .getAsFloat()
                && alloy.mGasMultiplier == stats.get("gas")
                    .getAsFloat()
                && alloy.mPlasmaMultiplier == stats.get("plasma")
                    .getAsFloat(),
            "GT tool profile " + name);
        var tool = TConstructRegistry.toolMaterials.get(id);
        var bow = TConstructRegistry.bowMaterials.get(id);
        var arrow = TConstructRegistry.arrowMaterials.get(id);
        require(
            tool != null && tool == TConstructRegistry.getMaterial(name)
                && tool.durability > 0
                && tool.attack == stats.get("attack")
                    .getAsInt()
                && tool.handleModifier == stats.get("handle")
                    .getAsFloat()
                && tool.reinforced == stats.get("reinforced")
                    .getAsInt()
                && tool.stonebound == stats.get("stonebound")
                    .getAsFloat()
                && bow != null
                && bow.drawspeed == stats.get("draw")
                    .getAsInt()
                && bow.flightSpeedMax == stats.get("flight")
                    .getAsFloat()
                && arrow != null
                && arrow.mass == stats.get("weight")
                    .getAsFloat()
                && arrow.breakChance == stats.get("fragility")
                    .getAsFloat(),
            "TConstruct tool profile " + name + " #" + id);
    }

    private static int casting(Materials alloy, int id) {
        var table = TConstructRegistry.getTableCasting();
        int count = 0;
        for (PartTypes part : PartTypes.VALUES) {
            if (part == PartTypes.Chunk) continue;
            ItemStack cast = part.getPatternItem();
            cast.stackSize = 1;
            int amount = 72 * part.getPrice();
            var recipe = table.getCastingRecipe(alloy.getMolten(amount), cast);
            require(
                recipe != null && recipe.castingMetal.amount == amount
                    && !recipe.consumeCast
                    && ItemStack.areItemStacksEqual(recipe.getResult(), TGregUtils.newItemStack(alloy, part, 1))
                    && TGregUtils.getMaterialID(recipe.getResult()) == id,
                "Casting " + alloy.getName() + " " + part);
            count++;
        }
        int wood = TinkerTools.MaterialID.Wood;
        var bolt = table.getCastingRecipe(alloy.getMolten(144), new ItemStack(TinkerTools.toolRod, 1, wood));
        require(
            bolt != null && bolt.castingMetal.amount == 144
                && bolt.consumeCast
                && ItemStack.areItemStacksEqual(
                    bolt.getResult(),
                    DualMaterialToolPart.createDualMaterial(TinkerWeaponry.partBolt, wood, id)),
            "Wood bolt core " + alloy.getName());
        return count + 1;
    }
}
