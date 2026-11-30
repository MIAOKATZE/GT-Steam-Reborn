// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.workeffects.FireboxEffects;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.common.items.IDMetaTool01;

/** Native test-only assertions using the tungstensteel KPA structure contract's owned world positions. */
final class TestLabSteamComponentProbe {

    private static final String GTSR = "gtsr";
    private static final String TUNGSTEN_GEARBOX = "TungstenSteelGearbox";
    private static final String[] COMPONENTS = { "AluminiumPipeCasing", "AluminiumGearbox", "AluminiumFirebox",
        "StainlessSteelPipeCasing", "StainlessSteelGearbox", "StainlessSteelFirebox" };
    private static final int EDGE_TIMEOUT = 140;
    private static final int REJECTED_META_WINDOW = 60;

    private final MTEMultiBlockBase machine;
    private final Block gearbox;
    private final int gearX, gearY, gearZ, probeX, probeY, probeZ;
    private final Map<String, Object> evidence;
    private final Map<String, Object> notifications = new LinkedHashMap<>();
    private final Map<String, Integer> edgeTicks = new LinkedHashMap<>();
    private int stageStarted, componentIndex, actionIndex;
    private boolean actionStarted, observedUpdate;
    private Stage stage = Stage.SETTLE;

    private enum Stage {
        SETTLE,
        GEAR_REMOVED,
        GEAR_RESTORED,
        COMPONENTS
    }

    private enum Action {

        PLACE(true, 0),
        REMOVE(false, 0),
        RESTORE(true, 0),
        CLEAR(false, 0),
        PLACE_WRONG_META(true, 1),
        REMOVE_WRONG_META(false, 1);

        final boolean place;
        final int meta;

        Action(boolean place, int meta) {
            this.place = place;
            this.meta = meta;
        }
    }

    TestLabSteamComponentProbe(MTEMultiBlockBase machine, Block gearbox, int gearX, int gearY, int gearZ, int probeX,
        int probeY, int probeZ, int tick, Map<String, Object> evidence) {
        this.machine = machine;
        this.gearbox = gearbox;
        this.gearX = gearX;
        this.gearY = gearY;
        this.gearZ = gearZ;
        this.probeX = probeX;
        this.probeY = probeY;
        this.probeZ = probeZ;
        this.evidence = evidence;
        this.stageStarted = tick;
        evidence.put("tungstenGearAt", gearX + "," + gearY + "," + gearZ);
        evidence.put("notificationProbeAt", probeX + "," + probeY + "," + probeZ);
        evidence.put("componentNativeNotifications", notifications);
    }

    static Block verifyRegistryAndRecipes(WorldServer world, Map<String, Object> evidence) {
        Map<String, String> names = new LinkedHashMap<>();
        ItemStack gearbox = registered(TUNGSTEN_GEARBOX, names);
        ItemStack[] components = new ItemStack[COMPONENTS.length];
        for (int i = 0; i < COMPONENTS.length; i++) components[i] = registered(COMPONENTS[i], names);
        ItemStack nativeGearbox = ItemList.Casing_Gearbox_TungstenSteel.get(1);
        require(
            nativeGearbox != null && nativeGearbox.getItem() == GameRegistry.findItem("gregtech", "gt.blockcasings2")
                && nativeGearbox.getItemDamage() == 5
                && nativeGearbox.getItem() != gearbox.getItem(),
            "Native tungstensteel identity must remain gregtech:gt.blockcasings2:5");
        String nativeName = nativeGearbox.getDisplayName();
        require(
            !nativeName.trim()
                .isEmpty() && !nativeName.equals(nativeGearbox.getUnlocalizedName() + ".name")
                && !nativeName.equals(gearbox.getDisplayName()),
            "Native tungstensteel display name must remain distinct");
        names.put("gregtech:gt.blockcasings2:5", nativeName);
        evidence.put("registryNamesAndMeta", names);
        verifyFireboxMaterials(components, evidence);

        ItemStack hammer = tool(IDMetaTool01.HARDHAMMER);
        ItemStack wrench = tool(IDMetaTool01.WRENCH);
        Map<String, String> recipes = new LinkedHashMap<>();
        verifyMaterialRecipes(world, Materials.Aluminium, components, 0, hammer, wrench, recipes);
        verifyMaterialRecipes(world, Materials.StainlessSteel, components, 3, hammer, wrench, recipes);
        ItemStack steelPlate = part(OrePrefixes.plate, Materials.Steel, 1);
        ItemStack tungstenGear = part(OrePrefixes.gearGt, Materials.TungstenSteel, 1);
        ItemStack tungstenFrame = part(OrePrefixes.frameGt, Materials.TungstenSteel, 1);
        verifyGearRecipe(world, gearbox, steelPlate, tungstenGear, tungstenFrame, hammer, wrench);
        requireCraft(world, gearbox, nativeGearbox.copy());
        requireCraft(
            world,
            nativeGearbox,
            steelPlate,
            hammer,
            steelPlate,
            ItemList.Robot_Arm_IV.get(1),
            tungstenFrame,
            ItemList.Robot_Arm_IV.get(1),
            steelPlate,
            wrench,
            steelPlate);
        ItemStack steelPlates = part(OrePrefixes.plate, Materials.Steel, 4);
        assertAssembler(gearbox, steelPlates, tungstenFrame, part(OrePrefixes.gearGt, Materials.TungstenSteel, 2));
        assertAssembler(nativeGearbox, steelPlates, tungstenFrame, ItemList.Robot_Arm_IV.get(2));
        recipes.put("gtsr:" + TUNGSTEN_GEARBOX, "workbench, LV assembler, native conversion, tool-negative checks");
        recipes.put("gregtech:gt.blockcasings2:5", "native workbench and LV assembler with IV robot arms");
        evidence.put("liveRecipes", recipes);
        return Block.getBlockFromItem(gearbox.getItem());
    }

    private static void verifyFireboxMaterials(ItemStack[] components, Map<String, Object> evidence) {
        ItemStack[] fireboxes = { ItemList.Casing_Firebox_Bronze.get(1), ItemList.Casing_Firebox_Steel.get(1),
            ItemList.Casing_Firebox_Titanium.get(1), ItemList.Casing_Firebox_TungstenSteel.get(1), components[2],
            components[5] };
        for (int i = 0; i < fireboxes.length; i++) {
            ItemStack firebox = fireboxes[i];
            Block block = Block.getBlockFromItem(firebox.getItem());
            require(FireboxEffects.material(block, firebox.getItemDamage()) == i, "Wrong firebox material: " + firebox);
        }
        require(FireboxEffects.material(GregTechAPI.sBlockCasings4, 15) == -1, "Refractory bricks are not fireboxes");
        for (ItemStack stack : components) {
            require(
                FireboxEffects.material(Block.getBlockFromItem(stack.getItem()), 1) == -1,
                "Component matches firebox effect with incorrect meta: " + stack);
        }
        evidence.put(
            "fireboxMaterialIdentities",
            "four native Fireboxes, two GTSR Fireboxes, wrong meta/refractory rejected");
    }

    private static ItemStack registered(String name, Map<String, String> names) {
        String key = GTSR + ":" + name;
        Block block = GameRegistry.findBlock(GTSR, name);
        Item item = GameRegistry.findItem(GTSR, name);
        require(
            block != null && item != null
                && item.getClass() == ItemBlock.class
                && item == Item.getItemFromBlock(block)
                && key.equals(Block.blockRegistry.getNameForObject(block)),
            "Missing or mismatched Forge block/ItemBlock " + key);
        ItemStack stack = new ItemStack(block);
        ItemStack roundTrip = ItemStack.loadItemStackFromNBT(stack.writeToNBT(new NBTTagCompound()));
        require(sameStack(stack, roundTrip) && roundTrip.getItemDamage() == 0, "ItemStack meta 0 round trip: " + key);
        require(GregTechAPI.isMachineBlock(block, 0) && !GregTechAPI.isMachineBlock(block, 1), "GT meta mask: " + key);
        require("wrench".equals(block.getHarvestTool(0)) && block.getHarvestLevel(0) == 2, "Harvest contract: " + key);
        String displayName = stack.getDisplayName();
        require(
            !displayName.trim()
                .isEmpty() && !displayName.equals(stack.getUnlocalizedName() + ".name"),
            "Missing name: " + key);
        names.put(key + ":0", displayName);
        return stack;
    }

    private static void verifyMaterialRecipes(WorldServer world, Materials material, ItemStack[] outputs, int offset,
        ItemStack hammer, ItemStack wrench, Map<String, String> recipes) {
        ItemStack plate = part(OrePrefixes.plate, material, 1);
        ItemStack frame = part(OrePrefixes.frameGt, material, 1);
        ItemStack pipe = part(OrePrefixes.pipeMedium, material, 1);
        ItemStack gear = part(OrePrefixes.gearGt, material, 1);
        ItemStack rod = part(OrePrefixes.stick, material, 1);
        requireCraft(world, outputs[offset], plate, pipe, plate, pipe, frame, pipe, plate, pipe, plate);
        verifyGearRecipe(world, outputs[offset + 1], plate, gear, frame, hammer, wrench);
        requireCraft(world, outputs[offset + 2], plate, rod, plate, rod, frame, rod, plate, rod, plate);
        for (int i = offset; i < offset + 3; i++) recipes.put(GTSR + ":" + COMPONENTS[i], "unique workbench output");
    }

    private static void verifyGearRecipe(WorldServer world, ItemStack output, ItemStack plate, ItemStack gear,
        ItemStack frame, ItemStack hammer, ItemStack wrench) {
        requireCraft(world, output, plate, hammer, plate, gear, frame, gear, plate, wrench, plate);
        require(
            matchingCrafts(world, plate, null, plate, gear, frame, gear, plate, wrench, plate).stream()
                .noneMatch(candidate -> sameStack(candidate, output)),
            "Gearbox accepts missing GT hard hammer: " + output);
        require(
            matchingCrafts(world, plate, hammer, plate, gear, frame, gear, plate, null, plate).stream()
                .noneMatch(candidate -> sameStack(candidate, output)),
            "Gearbox accepts missing GT wrench: " + output);
    }

    private static ItemStack part(OrePrefixes prefix, Materials material, int count) {
        ItemStack stack = GTOreDictUnificator.get(prefix, material, count);
        require(stack != null && stack.getItem() != null, "Missing native ore input: " + prefix + material);
        return stack;
    }

    private static ItemStack tool(IDMetaTool01 tool) {
        Item nativeTools = GameRegistry.findItem("gregtech", "gt.metatool.01");
        require(nativeTools != null, "Missing registered GT tool item");
        // The live GT tool also implements Forestry APIs outside the Testlab compile classpath.
        try {
            return (ItemStack) nativeTools.getClass()
                .getMethod("getToolWithStats", int.class, int.class, Materials.class, Materials.class, long[].class)
                .invoke(nativeTools, tool.ID, 1, Materials.Steel, Materials.Wood, null);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot construct native GT crafting tool " + tool, failure);
        }
    }

    private static void requireCraft(WorldServer world, ItemStack expected, ItemStack... ingredients) {
        List<ItemStack> outputs = matchingCrafts(world, ingredients);
        require(
            outputs.size() == 1 && sameStack(expected, outputs.get(0)),
            "Expected one live crafting match for " + expected + ", got " + outputs);
    }

    private static List<ItemStack> matchingCrafts(WorldServer world, ItemStack... ingredients) {
        InventoryCrafting grid = new InventoryCrafting(new Container() {

            @Override
            public boolean canInteractWith(EntityPlayer player) {
                return false;
            }
        }, 3, 3);
        for (int i = 0; i < ingredients.length; i++) {
            ItemStack input = ingredients[i];
            if (input != null) grid.setInventorySlotContents(i, input.copy());
        }
        List<ItemStack> outputs = new ArrayList<>();
        for (Object recipe : CraftingManager.getInstance()
            .getRecipeList()) {
            if (recipe instanceof IRecipe craft && craft.matches(grid, world))
                outputs.add(craft.getCraftingResult(grid));
        }
        return outputs;
    }

    private static void assertAssembler(ItemStack output, ItemStack plate, ItemStack frame, ItemStack gear) {
        List<GTRecipe> recipes = RecipeMaps.assemblerRecipes.findRecipeQuery()
            .items(plate, frame, gear, GTUtility.getIntegratedCircuit(3))
            .voltage(TierEU.RECIPE_LV)
            .findAll()
            .collect(Collectors.toList());
        require(
            recipes.size() == 1 && recipes.get(0).mDuration == 200
                && recipes.get(0).mEUt == TierEU.RECIPE_LV
                && recipes.get(0).mOutputs.length == 1
                && sameStack(output, recipes.get(0).mOutputs[0]),
            "Wrong or ambiguous LV assembler recipe: " + output + " matches=" + recipes.size());
    }

    private static boolean sameStack(ItemStack a, ItemStack b) {
        return a != null && b != null
            && a.getItem() == b.getItem()
            && a.getItemDamage() == b.getItemDamage()
            && a.stackSize == b.stackSize;
    }

    boolean tick(WorldServer world, int tick) {
        int waited = tick - stageStarted;
        switch (stage) {
            case SETTLE -> {
                require(waited <= EDGE_TIMEOUT, "Tungstensteel KPA never reached stable natural formation");
                if (!machine.mMachine || machine.mStartUpCheck >= 0 || updatePending()) return false;
                require(
                    world.getBlock(gearX, gearY, gearZ) == gearbox && world.getBlockMetadata(gearX, gearY, gearZ) == 0,
                    "KPA gearbox identity changed before break");
                require(world.setBlockToAir(gearX, gearY, gearZ), "KPA gearbox break did not change the world");
                stage = Stage.GEAR_REMOVED;
            }
            case GEAR_REMOVED -> {
                require(waited <= EDGE_TIMEOUT, "KPA stayed formed after actual gearbox break");
                if (machine.mMachine || updatePending()) return false;
                evidence.put("tungstenNaturalBreakTicks", waited);
                require(
                    world.isAirBlock(gearX, gearY, gearZ) && world.setBlock(gearX, gearY, gearZ, gearbox, 0, 3),
                    "KPA gearbox could not be restored");
                stage = Stage.GEAR_RESTORED;
            }
            case GEAR_RESTORED -> {
                require(waited <= EDGE_TIMEOUT, "KPA did not naturally reform after actual gearbox placement");
                if (!machine.mMachine || updatePending()) return false;
                evidence.put("tungstenNaturalRestoreTicks", waited);
                stage = Stage.COMPONENTS;
            }
            case COMPONENTS -> {
                return tickComponents(world, tick);
            }
        }
        stageStarted = tick;
        return false;
    }

    private boolean tickComponents(WorldServer world, int tick) {
        String name = COMPONENTS[componentIndex];
        Block block = GameRegistry.findBlock(GTSR, name);
        Action action = Action.values()[actionIndex];
        require(machine.mMachine, "The external probe must leave KPA formed: " + name + " " + action);
        if (!actionStarted) {
            require(!updatePending(), "Unrelated GT update before " + name + " " + action);
            if (action.place) {
                require(
                    world.isAirBlock(probeX, probeY, probeZ)
                        && world.setBlock(probeX, probeY, probeZ, block, action.meta, 3)
                        && world.getBlock(probeX, probeY, probeZ) == block
                        && world.getBlockMetadata(probeX, probeY, probeZ) == action.meta,
                    "Native placement failed: " + name + " " + action);
            } else {
                require(
                    world.getBlock(probeX, probeY, probeZ) == block
                        && world.getBlockMetadata(probeX, probeY, probeZ) == action.meta
                        && world.setBlockToAir(probeX, probeY, probeZ),
                    "Native removal failed: " + name + " " + action);
            }
            stageStarted = tick;
            actionStarted = true;
            return false;
        }

        int waited = tick - stageStarted;
        boolean pending = updatePending();
        if (action.meta == 0) {
            require(waited <= EDGE_TIMEOUT, "No settled native GT notification: " + name + " " + action);
            if (pending && !observedUpdate) {
                edgeTicks.put(action.name(), waited);
                observedUpdate = true;
            }
            if (pending || !observedUpdate) return false;
        } else {
            require(!pending, "Native GT notification incorrectly accepted meta 1: " + name + " " + action);
            if (waited < REJECTED_META_WINDOW) return false;
            edgeTicks.put(action.name(), waited);
        }
        actionStarted = false;
        observedUpdate = false;
        actionIndex++;
        if (actionIndex < Action.values().length) return false;
        notifications.put(GTSR + ":" + name, new LinkedHashMap<>(edgeTicks));
        edgeTicks.clear();
        actionIndex = 0;
        return ++componentIndex == COMPONENTS.length;
    }

    private boolean updatePending() {
        return machine.mUpdated || machine.mUpdate > 0;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
