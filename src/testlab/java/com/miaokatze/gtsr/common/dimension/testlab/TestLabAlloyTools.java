// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.isotope.IsotopeMaterials;

import bartworks.system.material.Werkstoff;
import bartworks.util.BWUtil;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.api.util.TurbineStatCalculator;
import gregtech.common.items.IDMetaTool01;
import gregtech.common.items.MetaGeneratedTool01;
import tconstruct.library.TConstructRegistry;
import tconstruct.library.crafting.ToolBuilder;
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
        Map<String, Map<Integer, GTRecipe>> rotors = new HashMap<>();
        Map<String, Object> rotorProfiles = new LinkedHashMap<>();
        Map<String, Object> profiles = new LinkedHashMap<>();
        Map<String, Integer> powders = new LinkedHashMap<>();
        Map<Integer, Integer> magazines = new LinkedHashMap<>();
        ItemStack ammo = GTSRItemList.ContainmentAmmo.get(1);
        for (var recipe : RecipeMaps.assemblerRecipes.getAllRecipes()) {
            if (!recipe.mEnabled || recipe.mOutputs.length == 0) continue;
            ItemStack output = recipe.mOutputs[0];
            if (output == null) continue;
            if (ammo.isItemEqual(output)) {
                powder(recipe, powders);
                magazines.merge(output.stackSize, 1, Integer::sum);
            }
            if (output.getItem() != MetaGeneratedTool01.INSTANCE || !output.hasTagCompound()) continue;
            var tool = output.getTagCompound()
                .getCompoundTag("GT.ToolStats");
            String name = tool.getString("PrimaryMaterial");
            if (!name.startsWith("Gtsr")) continue;
            for (var rotor : ROTORS) {
                if (rotor.ID == output.getItemDamage()) require(
                    rotors.computeIfAbsent(name, ignored -> new HashMap<>())
                        .put(rotor.ID, recipe) == null,
                    "Duplicate " + name + " " + rotor);
            }
        }
        require(
            magazines.getOrDefault(1, 0) == 12 && magazines.getOrDefault(2, 0) == 8
                && magazines.getOrDefault(4, 0) == 10
                && powders.size() == 30,
            "1225 assembler yields " + magazines);
        report.put("1225.recipesByYield", magazines);
        report.put("1225.powders", powders);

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
                Werkstoff metal = Werkstoff.werkstoffVarNameHashMap.get(name);
                short bw = spec.get("id")
                    .getAsShort();
                require(metal != null && Werkstoff.werkstoffHashMap.get(bw) == metal, "Werkstoff " + name + " #" + bw);
                Materials alloy = metal.getBridgeMaterial();
                require(rotors.containsKey(name), "Missing assembled rotors for " + name);
                for (int i = 0; i < ROTORS.length; i++) {
                    var recipe = rotors.get(name)
                        .get(ROTORS[i].ID);
                    require(recipe != null, "No assembled " + name + " " + ROTORS[i]);
                    rotorProfiles.put(name + "." + ROTORS[i], rotor(metal, i, recipe));
                }
                Integer id = TGregworks.registry.matIDs.get(alloy);
                require(
                    id != null && !ids.containsValue(id) && TGregworks.registry.materialIDMap.get(id) == alloy,
                    "Missing or reused TGregworks ID " + name);
                ids.put(name, id);
                profiles.put(name, profile(alloy, id, spec.getAsJsonObject("tools")));
                casts += casting(alloy, id);
            }
        }
        require(ids.size() == 18 && casts == 504, "Alloy coverage " + ids.size() + "/" + casts);
        report.put("tgregworks.ids", ids);
        report.put("tgregworks.profiles", profiles);
        report.put("tgregworks.casts", casts);
        report.put("gt.rotors", rotorProfiles.size());
        report.put("gt.rotorProfiles", rotorProfiles);
    }

    private static final IDMetaTool01[] ROTORS = { IDMetaTool01.TURBINE_SMALL, IDMetaTool01.TURBINE,
        IDMetaTool01.TURBINE_LARGE, IDMetaTool01.TURBINE_HUGE };

    private static Map<String, Number> rotor(Werkstoff metal, int i, GTRecipe recipe)
        throws ReflectiveOperationException {
        Materials alloy = metal.getBridgeMaterial();
        Materials shaft = new Materials[] { Materials.Magnalium, Materials.Titanium, Materials.TungstenSteel,
            Materials.Americium }[i];
        int scale = i + 1;
        ItemStack blades = metal.get(OrePrefixes.turbineBlade, 4 * scale);
        ItemStack rod = GTOreDictUnificator.get(OrePrefixes.stickLong, shaft, 1);
        String label = alloy.getName() + " " + ROTORS[i];
        require(
            recipe.mDuration == (160 << i) && recipe.mEUt == BWUtil.calculateRecipeEU(metal, 100 << (2 * i))
                && recipe.mInputs.length == 2
                && recipe.mOutputs.length == 1
                && recipe.mFluidInputs.length == 0
                && recipe.getOutputChance(0) == 10000
                && recipe.isRecipeInputEqual(true, new FluidStack[0], blades, rod)
                && blades.stackSize == 0
                && rod.stackSize == 0,
            "Rotor assembly " + label);
        ItemStack stack = roundTrip(recipe.mOutputs[0]);
        var turbine = new TurbineStatCalculator(MetaGeneratedTool01.INSTANCE, stack);
        // Optional Forestry and Railcraft interfaces on GT tools are available only inside the complete pack.
        var item = stack.getItem();
        var type = item.getClass();
        Object secondary = type.getMethod("getSecondaryMaterial", ItemStack.class)
            .invoke(null, stack);
        long wear = 100L * (long) (alloy.mDurability * (float) scale);
        float flow = scale * alloy.mToolSpeed * 50;
        float efficiency = 0.5F + (0.5F + 2.5F * i + alloy.mToolQuality) * 0.1F;
        require(
            stack.stackSize == 1 && turbine.tMaterial == alloy
                && secondary == shaft
                && turbine.getMaxDurability() == wear
                && turbine.getCurrentDurability() == wear
                && turbine.getBaseEfficiency() == efficiency
                && turbine.getOptimalSteamFlow() == flow * alloy.mSteamMultiplier
                && turbine.getOptimalGasFlow() == flow * alloy.mGasMultiplier
                && turbine.getOptimalPlasmaFlow() == flow * alloy.mPlasmaMultiplier * 42,
            "Rotor stats " + label);
        Map<String, Number> values = new LinkedHashMap<>();
        values.put("ticks", recipe.mDuration);
        values.put("euPerTick", recipe.mEUt);
        values.put("maxDamage", turbine.getMaxDurability());
        values.put("efficiency", turbine.getBaseEfficiency());
        values.put("steam", turbine.getOptimalSteamFlow());
        values.put("gas", turbine.getOptimalGasFlow());
        values.put("plasma", turbine.getOptimalPlasmaFlow());
        boolean damaged = (boolean) type.getMethod("doDamage", ItemStack.class, long.class)
            .invoke(item, stack, 1L);
        require(damaged && turbine.getCurrentDurability() == wear - 1, "Rotor wear " + label);
        return values;
    }

    private static ItemStack roundTrip(ItemStack stack) {
        ItemStack result = ItemStack.loadItemStackFromNBT(stack.writeToNBT(new NBTTagCompound()));
        require(ItemStack.areItemStacksEqual(stack, result), "Item NBT round trip " + stack);
        return result;
    }

    private static void powder(GTRecipe recipe, Map<String, Integer> powders) {
        int count = recipe.mOutputs[0].stackSize;
        String keys = switch (count) {
            case 1 -> "ca44 cu63 cu65 fe56 zn64 ag107 ag109 zn68 ga69 ge74 si28 ti48";
            case 2 -> "sc45 cd114 mo100 w182 sm150 dy158 ta181 re185";
            case 4 -> "ag110m_crit cd115m_crit in115m_crit ho166m_crit ta180m_crit ir192m2_crit "
                + "hf178m2_crit lu177m_crit tc99m_crit am242m_crit";
            default -> throw new IllegalStateException("1225 yield " + count);
        };
        require(
            recipe.mInputs.length == 3 && recipe.mOutputs.length == 1
                && recipe.mFluidInputs.length == 0
                && recipe.mDuration == 200
                && recipe.mEUt == TierEU.RECIPE_IV
                && recipe.getOutputChance(0) == 10000,
            "1225 assembler settings");
        for (String key : keys.split(" ")) {
            ItemStack powder = IsotopeMaterials.item("nuclide_" + key, 0, count == 1 ? 4 : 1);
            if (!powder.isItemEqual(recipe.mInputs[0]) && !powder.isItemEqual(recipe.mInputs[1])
                && !powder.isItemEqual(recipe.mInputs[2])) continue;
            ItemStack core = GTSRItemList.CriticalSteamEntangledSingularity.get(1);
            ItemStack selector = GTUtility.getIntegratedCircuit(24);
            selector.stackSize = 1;
            require(
                recipe.isRecipeInputEqual(true, new FluidStack[0], core, powder, selector) && core.stackSize == 0
                    && powder.stackSize == 0
                    && selector.stackSize == 1
                    && powders.put(key, count) == null,
                "1225 consumption or duplicate " + key);
            return;
        }
        throw new IllegalStateException("Unexpected 1225 powder for batch of " + count);
    }

    private static Map<String, Number> profile(Materials alloy, int id, JsonObject stats) {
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
                && tool.miningspeed > 0
                && tool.harvestLevel >= alloy.mToolQuality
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
        // Use the finished tool material, including any pack-wide Iguana scaling and level adjustment.
        ItemStack head = roundTrip(TGregUtils.newItemStack(alloy, PartTypes.PickaxeHead, 1));
        require(
            head.getItemDamage() == id && name.equals(
                head.getTagCompound()
                    .getString("material"))
                && TGregUtils.getMaterialID(head) == id,
            "Saved TGregworks head " + name);
        ItemStack stale = head.copy();
        stale.setItemDamage(TinkerTools.MaterialID.Wood);
        require(ToolBuilder.instance.getMaterialID(roundTrip(stale)) == id, "Stale named head " + name);
        ItemStack pick = ToolBuilder.instance.buildTool(
            head,
            TGregUtils.newItemStack(alloy, PartTypes.ToolRod, 1),
            TGregUtils.newItemStack(alloy, PartTypes.Binding, 1),
            "");
        require(pick != null && pick.getItem() == TinkerTools.pickaxe, "Cannot assemble " + name + " pickaxe");
        var tags = roundTrip(pick).getTagCompound()
            .getCompoundTag("InfiTool");
        int durability = ToolBuilder.clampDurability((long) (tool.durability * (double) tool.handleModifier));
        // Iguana's required pickaxe boost starts one level below the material until earned.
        boolean pendingBoost = tags.hasKey("HeadEXP") && tags.hasKey("HarvestLevelModified")
            && !tags.getBoolean("HarvestLevelModified");
        require(
            tags.getInteger("Head") == id && tags.getInteger("Handle") == id
                && tags.getInteger("Accessory") == id
                && tags.getInteger("BaseDurability") == durability
                && tags.getInteger("MiningSpeed") == tool.miningspeed
                && tags.getInteger("HarvestLevel") == tool.harvestLevel - (pendingBoost ? 1 : 0),
            "Saved pickaxe profile " + name);
        ItemStack shard = TGregUtils.newItemStack(alloy, PartTypes.Chunk, 1);
        boolean shardRepair = TGregworks.repair.repairMaterials.get(alloy)
            .stream()
            .anyMatch(material -> material.value == 1 && material.matches(shard));
        require(!TGregworks.recipes.addShardRepair || shardRepair, "Missing enabled shard repair " + name);
        Map<String, Number> values = new LinkedHashMap<>();
        values.put("durability", tool.durability);
        values.put("miningSpeed", tool.miningspeed);
        values.put("harvestLevel", tool.harvestLevel);
        values.put("attack", tool.attack);
        values.put("handle", tool.handleModifier);
        values.put("reinforced", tool.reinforced);
        values.put("stonebound", tool.stonebound);
        values.put("draw", bow.drawspeed);
        values.put("flight", bow.flightSpeedMax);
        values.put("weight", arrow.mass);
        values.put("fragility", arrow.breakChance);
        values.put("pickaxeDurability", tags.getInteger("BaseDurability"));
        values.put("pickaxeHarvestLevel", tags.getInteger("HarvestLevel"));
        values.put("shardRepair", shardRepair ? 1 : 0);
        return values;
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
                    && recipe.coolTime == 50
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
                && bolt.coolTime == 150
                && bolt.consumeCast
                && ItemStack.areItemStacksEqual(
                    roundTrip(bolt.getResult()),
                    DualMaterialToolPart.createDualMaterial(TinkerWeaponry.partBolt, wood, id)),
            "Wood bolt core " + alloy.getName());
        return count + 1;
    }
}
