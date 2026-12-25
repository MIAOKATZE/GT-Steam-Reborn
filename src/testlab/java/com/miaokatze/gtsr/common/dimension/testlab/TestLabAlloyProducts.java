// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;

import com.mojang.authlib.GameProfile;

import gregtech.api.enums.Materials;
import tconstruct.library.TConstructRegistry;
import tconstruct.library.crafting.ModifyBuilder;
import tconstruct.library.crafting.ToolBuilder;
import tconstruct.library.tools.BowstringMaterial;
import tconstruct.library.tools.FletchingMaterial;
import tconstruct.library.weaponry.ArrowShaftMaterial;
import tconstruct.library.weaponry.IAmmo;
import tconstruct.tools.TinkerTools;
import tconstruct.tools.inventory.SlotTool;
import tconstruct.tools.logic.ToolStationLogic;
import tconstruct.weaponry.TinkerWeaponry;
import vexatos.tgregworks.TGregworks;
import vexatos.tgregworks.reference.Config;
import vexatos.tgregworks.reference.PartTypes;
import vexatos.tgregworks.util.TGregUtils;

/** Integrated TestLab only. Use copies and a detached station, never the player's tools or configuration. */
final class TestLabAlloyProducts {

    private final Materials alloy;
    private final int id;
    private final Map<String, Object> row = new LinkedHashMap<>();
    private final NBTTagCompound archive = new NBTTagCompound();

    private TestLabAlloyProducts(Materials alloy) {
        this.alloy = alloy;
        id = TGregworks.registry.matIDs.get(alloy);
    }

    static void verify(WorldServer world, Map<String, Object> report) throws Exception {
        TestLabAlloyTools.verify(report);
        var products = new LinkedHashMap<String, Object>();
        report.put("tgregworks.products", products);
        var ids = (Map<?, ?>) report.get("tgregworks.ids");
        var metals = new ArrayList<Materials>();
        for (var entry : ids.entrySet()) {
            Materials alloy = TGregworks.registry.materialIDMap.get(entry.getValue());
            require(
                alloy != null && alloy.getName()
                    .equals(entry.getKey()),
                "Material ID lookup " + entry);
            metals.add(alloy);
        }
        var actor = new FakePlayer(world, new GameProfile(TestLabFixtures.OWNER, "GTSR Alloy Lab"));
        boolean replacement = ModifyBuilder.instance.itemModifiers.stream()
            .anyMatch(
                mod -> mod.getClass()
                    .getName()
                    .equals("vexatos.tgregworks.integration.iguanatweakstconstruct.ModTGregPartReplacement"));
        for (int i = 0; i < metals.size(); i++) {
            var sample = new TestLabAlloyProducts(metals.get(i));
            products.put(sample.alloy.getName(), sample.row);
            sample.check(actor, metals.get((i + 1) % metals.size()), replacement);
        }
        // Same station parts and stock string as the GTSR samples. Missing pack references remain explicit.
        var references = new LinkedHashMap<String, Object>();
        report.put("tgregworks.references", references);
        for (String name : new String[] { "Titanium", "TungstenSteel", "Palladium", "NaquadahAlloy", "Neutronium",
            "HSSS", "Adamantium", "Infinity", "Ichorium" }) {
            Materials reference = Materials.get(name);
            if (reference == null || !TGregworks.registry.matIDs.containsKey(reference)) {
                references.put(name, "not registered");
                continue;
            }
            var sample = new TestLabAlloyProducts(reference);
            references.put(name, sample.row);
            sample.row.put("id", sample.id);
            sample.weapons();
        }
    }

    private void check(FakePlayer actor, Materials other, boolean replacement) throws IOException {
        var registry = TGregworks.registry;
        var material = TConstructRegistry.toolMaterials.get(id);
        // Capture the upstream values before applying any pack-wide Iguana percentage/level adjustments.
        int durability = (int) (alloy.mDurability * registry.getGlobalMultiplier(Config.Durability)
            * registry.getMultiplier(alloy, Config.Durability));
        int speed = (int) (alloy.mToolSpeed * 100F
            * registry.getGlobalMultiplier(Config.MiningSpeed)
            * registry.getMultiplier(alloy, Config.MiningSpeed));
        row.put("id", id);
        row.put("preIguanaDurability", durability);
        row.put("preIguanaSpeed", speed);
        row.put("preIguanaLevel", alloy.mToolQuality);
        row.put("finalDurability", material.durability);
        row.put("finalSpeed", material.miningspeed);
        row.put("finalLevel", material.harvestLevel);

        ItemStack head = saved("head", part(PartTypes.PickaxeHead));
        row.put(
            "partName",
            head.getTagCompound()
                .getString("material"));
        ItemStack pick = build(
            "pick",
            TinkerTools.pickaxe,
            head,
            part(PartTypes.ToolRod),
            part(PartTypes.Binding),
            null);
        row.put("pickHandle", tags(pick).getInteger("Handle"));
        row.put("pickAccessory", tags(pick).getInteger("Accessory"));
        weapons();
        ammunition(true);
        service(actor, pick, other, replacement);
        row.put(
            "stacksGzipBase64",
            Base64.getEncoder()
                .encodeToString(CompressedStreamTools.compress(archive)));
    }

    private void weapons() {
        var material = TConstructRegistry.getMaterial(id);
        row.put("bladeAttack", material.attack);
        row.put("limbFlight", TConstructRegistry.getBowMaterial(id).flightSpeedMax);
        ItemStack sword = build(
            "sword",
            TinkerTools.broadsword,
            part(PartTypes.SwordBlade),
            part(PartTypes.ToolRod),
            part(PartTypes.LargeGuard),
            null);
        // The stock broadsword contributes four points independently of the blade.
        attack("sword", sword, material.attack + 4);
        require(
            tags(sword).getInteger("Handle") == id && tags(sword).getInteger("Accessory") == id,
            alloy.getName() + " sword assembly");
        launcher(false);
        launcher(true);
        ammunition(false);
    }

    private ItemStack part(PartTypes type) {
        return TGregUtils.newItemStack(alloy, type, 1);
    }

    private ItemStack saved(String key, ItemStack original) {
        NBTTagCompound nbt = original.writeToNBT(new NBTTagCompound());
        archive.setTag(key, nbt);
        ItemStack copy = ItemStack.loadItemStackFromNBT(nbt);
        require(ItemStack.areItemStacksEqual(original, copy), alloy.getName() + " NBT " + key);
        return copy;
    }

    private ItemStack build(String key, Object expected, ItemStack head, ItemStack handle, ItemStack accessory,
        ItemStack extra) {
        ItemStack item = ToolBuilder.instance.buildTool(head, handle, accessory, extra, "");
        require(item != null && item.getItem() == expected, alloy.getName() + " construction " + key);
        ItemStack tool = saved(key, item);
        int stored = tags(tool).getInteger("Head");
        require(
            stored == id && TGregworks.registry.materialIDMap.get(stored) == alloy,
            alloy.getName() + " head " + key);
        row.put(key + "Head", stored);
        return tool;
    }

    private static NBTTagCompound tags(ItemStack item) {
        return item.getTagCompound()
            .getCompoundTag("InfiTool");
    }

    private void attack(String key, ItemStack stack, int expected) {
        var tool = tags(stack);
        require(tool.getInteger("BaseAttack") == expected, alloy.getName() + " attack " + key);
        row.put(key + "BaseAttack", tool.getInteger("BaseAttack"));
        row.put(key + "Attack", tool.getInteger("Attack"));
    }

    private void launcher(boolean crossbow) {
        String key = crossbow ? "crossbow" : "bow";
        ItemStack string = new ItemStack(TinkerWeaponry.bowstring, 1, 0);
        ItemStack weapon = crossbow
            ? build(
                key,
                TinkerWeaponry.crossbow,
                part(PartTypes.CrossbowLimb),
                part(PartTypes.CrossbowBody),
                string,
                part(PartTypes.ToughBind))
            : build(key, TinkerWeaponry.shortbow, part(PartTypes.BowLimb), string, part(PartTypes.BowLimb), null);
        var tool = tags(weapon);
        require(
            tool.getInteger(crossbow ? "Handle" : "Accessory") == id && (!crossbow || tool.getInteger("Extra") == id)
                && tool.getInteger(crossbow ? "Accessory" : "Handle") == 0,
            alloy.getName() + " parts " + key);
        var limb = TConstructRegistry.getBowMaterial(id);
        var cord = (BowstringMaterial) TConstructRegistry.getCustomMaterial(0, BowstringMaterial.class);
        int draw = (int) (limb.drawspeed * cord.drawspeedModifier);
        float flight = limb.flightSpeedMax * cord.flightSpeedModifier;
        // Weaponry truncates each draw-time step separately.
        if (crossbow) {
            draw *= 2.5F;
            draw -= draw * .25F;
            flight *= 1.5F;
        } else draw *= .9;
        require(
            tool.getInteger("BaseDrawSpeed") == draw && tool.getFloat("FlightSpeed") == flight,
            alloy.getName() + " launch " + key);
        row.put(key + "Draw", tool.getInteger("DrawSpeed"));
        row.put(key + "Flight", tool.getFloat("FlightSpeed"));
    }

    private void ammunition(boolean bolt) {
        String key = bolt ? "bolt" : "arrow";
        ItemStack feather = new ItemStack(TinkerWeaponry.fletching, 1, 0);
        ItemStack item;
        var tip = TConstructRegistry.getArrowMaterial(id);
        var tail = (FletchingMaterial) TConstructRegistry.getCustomMaterial(0, FletchingMaterial.class);
        float mass, fragility, accuracy;
        if (bolt) {
            int wood = TinkerTools.MaterialID.Wood;
            var recipe = TConstructRegistry.getTableCasting()
                .getCastingRecipe(alloy.getMolten(144), new ItemStack(TinkerTools.toolRod, 1, wood));
            ItemStack core = saved(
                "core",
                recipe.getResult()
                    .copy());
            int outer = core.getTagCompound()
                .getCompoundTag("DualMat")
                .getInteger("Material2");
            require(outer == id && core.getItemDamage() == wood, alloy.getName() + " coated wood core");
            row.put("coreCoating", outer);
            item = build(key, TinkerWeaponry.boltAmmo, core, feather, null, null);
            var shaft = TConstructRegistry.getArrowMaterial(wood);
            mass = tip.mass + shaft.mass * 1.5F;
            fragility = (tail.breakChance * 2 + .15F * shaft.breakChance) * tip.breakChance / 2;
            accuracy = (100 + tail.accuracy) / 2;
        } else {
            item = build(
                key,
                TinkerWeaponry.arrowAmmo,
                part(PartTypes.ArrowHead),
                new ItemStack(TinkerWeaponry.partArrowShaft, 1, 0),
                feather,
                null);
            var shaft = (ArrowShaftMaterial) TConstructRegistry.getCustomMaterial(0, ArrowShaftMaterial.class);
            mass = tip.mass + shaft.weight;
            fragility = shaft.fragility * tip.breakChance + tail.breakChance;
            accuracy = tail.accuracy;
        }
        attack(key, item, TConstructRegistry.getMaterial(id).attack);
        var tool = tags(item);
        require(
            tool.getInteger("Handle") == (bolt ? TinkerTools.MaterialID.Wood : 0) && tool.getInteger("Accessory") == 0
                && tool.getFloat("Mass") == mass
                && tool.getFloat("BreakChance") == fragility
                && tool.getFloat("Accuracy") == accuracy
                && tool.getInteger("Ammo") > 0
                && tool.getInteger("Ammo") == ((IAmmo) item.getItem()).getMaxAmmo(item),
            alloy.getName() + " ammunition " + key);
        row.put(key + "Mass", tool.getFloat("Mass"));
        row.put(key + "Break", tool.getFloat("BreakChance"));
        row.put(key + "Ammo", tool.getInteger("Ammo"));
    }

    private void service(FakePlayer actor, ItemStack pick, Materials other, boolean replacement) {
        if (TGregworks.recipes.addShardRepair) {
            ItemStack worn = pick.copy();
            tags(worn).setInteger("Damage", 1);
            var station = new ToolStationLogic();
            station.setInventorySlotContents(1, worn);
            station.setInventorySlotContents(2, TGregUtils.newItemStack(other, PartTypes.Chunk, 1));
            require(station.getStackInSlot(0) == null, alloy.getName() + " accepts foreign shard");
            ItemStack fixed = take(actor, worn, part(PartTypes.Chunk));
            require(
                tags(fixed).getInteger("Damage") == 0 && tags(fixed).getInteger("Head") == id,
                alloy.getName() + " shard repair");
            row.put("repairCount", tags(fixed).getInteger("RepairCount"));
        }
        if (replacement) {
            ItemStack changed = take(actor, pick, TGregUtils.newItemStack(other, PartTypes.PickaxeHead, 1));
            var tool = tags(changed);
            int next = TGregworks.registry.matIDs.get(other);
            require(
                tool.getInteger("Head") == next && tool.getInteger("RenderHead") == next
                    && tool.getInteger("Handle") == id
                    && tool.getInteger("Accessory") == id
                    && tool.getInteger("MiningSpeed") == TConstructRegistry.getMaterial(next).miningspeed,
                alloy.getName() + " head replacement");
            row.put("replacementHead", next);
        }
        row.put("replacementEnabled", replacement);
        row.put("repairEnabled", TGregworks.recipes.addShardRepair);
    }

    private ItemStack take(FakePlayer actor, ItemStack pick, ItemStack part) {
        var station = new ToolStationLogic();
        station.setInventorySlotContents(1, pick.copy());
        station.setInventorySlotContents(2, part);
        ItemStack result = station.getStackInSlot(0);
        require(result != null && result.getItem() == TinkerTools.pickaxe, alloy.getName() + " station " + part);
        station.setInventorySlotContents(0, null);
        new SlotTool(actor, station, 0, 0, 0).onPickupFromSlot(actor, result);
        require(
            station.getStackInSlot(1) == null && station.getStackInSlot(2) == null,
            alloy.getName() + " station consumption");
        return result;
    }
}
