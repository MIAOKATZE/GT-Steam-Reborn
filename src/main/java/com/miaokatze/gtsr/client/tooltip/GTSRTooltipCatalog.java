// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.tooltip;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.block.BlockFalling;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.blocks.BlockSteamComponent;
import com.miaokatze.gtsr.common.critical.CriticalMaterialCatalog;
import com.miaokatze.gtsr.common.critical.CriticalMaterials;
import com.miaokatze.gtsr.common.dimension.prosperity.air.GTSRProsperityAirMaterials;
import com.miaokatze.gtsr.common.dimension.prosperity.fluid.MaterialCell;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.ItemOathFragment;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.ItemProsperityJournal;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.ItemProsperityRelic;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.NavigatorNetwork;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.FictionPedestalBlock;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterBlock;
import com.miaokatze.gtsr.common.isotope.IsotopeMaterials;
import com.miaokatze.gtsr.register.GTSRItemOrderCatalog;

import codechicken.nei.item.ItemFluidDisplay;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.objects.ItemData;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTUtility;

/** Additive descriptions. Registration identities, never names or ore aliases, establish ownership. */
public final class GTSRTooltipCatalog {

    private static final String PREFIX = "gtsr.tooltip.catalog.";
    private static final Map<Item, Map<Integer, String>> DUSTS = new IdentityHashMap<>();
    private static final Map<Fluid, String> FLUIDS = new IdentityHashMap<>();
    private static final Map<Item, Set<Integer>> MACHINES = new IdentityHashMap<>();

    private GTSRTooltipCatalog() {}

    /** Called after Forge item registration and GT ore binding. The NEI catalog supplies exact registered stacks. */
    public static void initialize() {
        DUSTS.clear();
        FLUIDS.clear();
        MACHINES.clear();
        for (GTSRItemList entry : GTSRItemList.values()) {
            if (!entry.hasBeenSet() || entry.getItem() == null) continue;
            Set<Integer> metas = MACHINES.computeIfAbsent(entry.getItem(), item -> new java.util.HashSet<>());
            metas.add(entry.getMeta());
            ControllerRevision revision = ControllerRevision.byMeta(entry.getMeta());
            if (revision != null && entry == revision.activeItem()) metas.add(revision.oldId());
        }
        for (ItemStack stack : GTSRItemOrderCatalog.generatedDimensionItems()) {
            if (ItemList.Display_Fluid.hasBeenSet() && stack.getItem() == ItemList.Display_Fluid.getItem()) {
                FluidStack decoded = GTUtility.getFluidFromDisplayStack(stack);
                if (decoded != null) FLUIDS.put(decoded.getFluid(), fluidPurpose(decoded.getFluid()));
            } else if (GTSRItemOrderCatalog.isOwnedIndustrialDust(stack)) {
                ItemData data = GTOreDictUnificator.getItemData(stack);
                if (data == null || data.mMaterial == null) continue;
                DUSTS.computeIfAbsent(stack.getItem(), item -> new HashMap<>())
                    .put(stack.getItemDamage(), materialPurpose(data.mMaterial.mMaterial));
            }
        }
        IsotopeMaterials.forEachActiveFluid((key, fluid) -> FLUIDS.put(fluid, switch (key) {
            case "heavywater" -> "neutron_supply";
            case "high_purity_hydrogen" -> "proton_supply";
            case "msr_high_pressure_liquid_hydrogen" -> "reactor_coolant";
            default -> "isotope_material";
        }));
    }

    private static Materials[] airMaterials() {
        return new Materials[] { GTSRProsperityAirMaterials.WastesSigh, GTSRProsperityAirMaterials.ThickGrease,
            GTSRProsperityAirMaterials.MetalGrit, GTSRProsperityAirMaterials.UmbralMire,
            GTSRProsperityAirMaterials.SanzuResidualSteam, GTSRProsperityAirMaterials.WitheredBreath };
    }

    private static String materialPurpose(Materials material) {
        if (material == null) return "industrial_material";
        if (material == GTSRProsperityAirMaterials.AbyssalObsession) return "abyssal_material";
        if (material == GTSRProsperityAirMaterials.WastesSigh) return "air.wastes";
        if (material == GTSRProsperityAirMaterials.ThickGrease) return "air.grease";
        if (material == GTSRProsperityAirMaterials.MetalGrit) return "air.grit";
        if (material == GTSRProsperityAirMaterials.UmbralMire) return "air.mire";
        if (material == GTSRProsperityAirMaterials.SanzuResidualSteam) return "air.sanzu";
        if (material == GTSRProsperityAirMaterials.WitheredBreath) return "air.withered";
        return "industrial_material";
    }

    private static String fluidPurpose(Fluid fluid) {
        Materials abyssal = GTSRProsperityAirMaterials.AbyssalObsession;
        if (abyssal != null && sameFluid(abyssal.getFluid(1), fluid)) return "abyssal_material";
        for (Materials air : airMaterials())
            if (air != null && sameFluid(air.getGas(1), fluid)) return materialPurpose(air);
        return "industrial_material";
    }

    private static boolean sameFluid(FluidStack stack, Fluid fluid) {
        return stack != null && stack.getFluid() == fluid;
    }

    /** ItemMachines subclasses share GT's meta lookup. Only the actual registered item/meta belongs to GTSR. */
    static boolean ownsMachine(ItemStack stack) {
        Set<Integer> metas = stack == null ? null : MACHINES.get(stack.getItem());
        return metas != null && metas.contains(stack.getItemDamage());
    }

    /** Null means foreign: the event must leave every original line untouched. Empty means brand only. */
    public static List<String> descriptionKeys(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return null;
        if (stack.getItem() instanceof MaterialCell cell) {
            FluidStack contents = cell.contents(stack);
            return contents == null ? null
                : fluidKeys(contents, contents.amount == 144 ? "molten_cell" : "standard_cell");
        }
        if (isNativeCell(stack)) {
            FluidStack contents = GTUtility.getFluidForFilledItem(stack.copy(), true);
            return contents == null || contents.amount <= 0 ? null : fluidKeys(contents, "cell");
        }
        if (stack.getItem() == ItemFluidDisplay.INSTANCE)
            return displayKeys(stack, ItemFluidDisplay.INSTANCE.getFluid(stack));
        if (ItemList.Display_Fluid.hasBeenSet() && stack.getItem() == ItemList.Display_Fluid.getItem())
            return displayKeys(stack, GTUtility.getFluidFromDisplayStack(stack));
        Map<Integer, String> dusts = DUSTS.get(stack.getItem());
        if (dusts != null) {
            String purpose = dusts.get(stack.getItemDamage());
            return purpose != null && GTSRItemOrderCatalog.isOwnedIndustrialDust(stack) ? keys(purpose, "dust") : null;
        }
        GameRegistry.UniqueIdentifier id = GameRegistry.findUniqueIdentifierFor(stack.getItem());
        if (id == null || !"gtsr".equals(id.modId)) {
            Set<Integer> metas = MACHINES.get(stack.getItem());
            return metas != null && metas.contains(stack.getItemDamage()) ? Collections.emptyList() : null;
        }
        Block block = Block.getBlockFromItem(stack.getItem());
        if (block != null && block != net.minecraft.init.Blocks.air) return blockKeys(block, id.name);
        if (stack.getItem() instanceof ItemProsperityJournal) return keys("journal");
        if (stack.getItem() instanceof ItemOathFragment) return keys("oath_fragment");
        if (stack.getItem() instanceof ItemProsperityRelic) {
            return keys(stack.getItem() == LoreRegistry.RELICS.get(NavigatorNetwork.RELIC_ID) ? "navigator" : "relic");
        }
        return switch (id.name) {
            case "IrradiatedMoonDust" -> keys("irradiated_moon", "irradiated_unused");
            case "IrradiatedStoneDust" -> keys("irradiated_stone", "irradiated_unused");
            case "SingularityTuningWand" -> keys("debug_permission");
            case "AbyssalObsessionBucket" -> keys("abyssal_bucket", "abyssal_material");
            // Existing chip, catalyst, beacon, terminal and weapon classes retain their actual use/NBT text.
            default -> Collections.emptyList();
        };
    }

    private static boolean isNativeCell(ItemStack stack) {
        return ItemList.Cell_Universal_Fluid.hasBeenSet() && stack.getItem() == ItemList.Cell_Universal_Fluid.getItem();
    }

    private static List<String> displayKeys(ItemStack stack, FluidStack contents) {
        if (contents == null || contents.getFluid() == null
            || contents.getFluid()
                .getID() != stack.getItemDamage())
            return null;
        return fluidKeys(contents, "fluid_display");
    }

    private static List<String> fluidKeys(FluidStack contents, String form) {
        String key = FLUIDS.get(contents.getFluid());
        if (key == null) return null;
        if (key.startsWith("air.")) return keys(key + ".source", key + ".use", form);
        return keys(key, form);
    }

    private static List<String> blockKeys(Block block, String name) {
        List<String> result;
        if (block instanceof CriticalMaterials.MaterialBlock material) {
            CriticalMaterialCatalog.Usage usage = CriticalMaterialCatalog.current()
                .usage(material.materialId);
            result = keys(
                "critical." + usage.name()
                    .toLowerCase(java.util.Locale.ROOT));
        } else if ("critical_render_anchor".equals(name)) {
            result = keys("internal_anchor");
        } else if (block instanceof FictionPedestalBlock) {
            result = keys("story_node");
        } else if (block instanceof RemasterBlock remaster) {
            result = keys(remaster.isInteractive() ? "story_node" : "decoration");
        } else if (block instanceof BlockSteamComponent) {
            result = new ArrayList<>();
        } else {
            result = switch (name) {
                // Existing ItemBlocks own all four runaway variants and the separate spacetime identity.
                case "RunawaySingularity", "SpacetimeSingularity" -> new ArrayList<>();
                case "AbyssalFluid" -> keys("abyssal_block", "abyssal_material");
                case "SealedChest" -> keys("sealed_chest");
                case "UnsealedChest" -> keys("unsealed_chest");
                case "RuinMechanism" -> keys("ruin_mechanism");
                case "SpacetimeAltarCore" -> keys("altar", "altar_vis", "altar_travel");
                case "RuinedCasing" -> keys("ruined_casing");
                case "RuinDebris" -> keys("ruin_debris");
                case "Royal_hanging_vine", "Royal_oath_flower", "Royal_crown_fern", "Ruins_mire_reeds" -> keys(
                    "decoration_flora");
                default -> keys(name.startsWith("Ruins_") || name.startsWith("Royal_") ? "decoration" : "terrain");
            };
        }
        if (block instanceof BlockFalling) result.add(PREFIX + "falling");
        if (block.getLightValue() > 0) result.add(PREFIX + "light");
        return result;
    }

    private static List<String> keys(String... names) {
        List<String> result = new ArrayList<>(names.length);
        for (String name : names) result.add(PREFIX + name);
        return result;
    }
}
