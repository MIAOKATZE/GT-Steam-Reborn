// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.register;

import static com.miaokatze.gtsr.common.api.enums.GTSRItemList.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.dimension.prosperity.air.GTSRProsperityAirMaterials;
import com.miaokatze.gtsr.common.dimension.prosperity.fluid.ProsperityFluidContainers;
import com.miaokatze.gtsr.common.dimension.prosperity.industrial.IndustrialRecipeLedger;
import com.miaokatze.gtsr.common.dimension.prosperity.industrial.ProsperityIndustrialDusts;
import com.miaokatze.gtsr.common.dimension.prosperity.industrial.ProsperityIndustrialMaterials;
import com.miaokatze.gtsr.common.isotope.IsotopeMaterials;
import com.miaokatze.miaokatzecore.api.items.ItemOrderCatalog;

import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.objects.ItemData;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTUtility;

/**
 * GTSR 的唯一展示目录。创造入口保留原可见集合，NEI 另认领真实登记的自有粉末与流体展示。
 * 不扫描整个 GT ItemMachines，也不从枚举补入未展示的冻结控制器或世界内部方块。
 * Core 负责 NEI 比较器；本供应器只读原始注册快照，避免相互调用形成递归。
 */
public final class GTSRItemOrderCatalog {

    private static final String OWNER = "gtsr";

    /** 顺序也是创造页中的领域顺序；同族内普通、强化、超压按等级递进。 */
    private static final GTSRItemList[][] DOMAINS = {
        { LargeCokeOven, ReinforcedBrickBlastFurnace, SiemensMartinFurnace, LargeSteamFurnace,
            LargeSolarOverpressureArray, LargeGeothermalSteamBoiler, TcdsController, HeavySteamTurbine,
            MegaSteamTurbineArray, SteamFluidDrill, CrustSteamBorer, CrustMatterAggregator, VeinSteamPyrolyzer,
            AirCompressor, AtmosphericCentrifuge, KineticProcessingArray, AmmoniaPlant, GearSteamCompressor,
            SteamHubArray, WaterHubArray, SingularityDrillingHub, SteamSingularityEntangler, DenseStateManipulator,
            CriticalSingularityCompressor, SingularityNeutronSource, SingularityProtonSource, DecayWarehouse,
            SingularityFluidFuelReactor, CriticalLoom, CriticalSolar, CriticalTurbine, CriticalSun, CriticalBattery },
        { SteamInputHatchGeneric, PressureSteamHatch, HighPressureSteamHatch, SteamOutputHatchGeneric, SteamOutputHatch,
            PressureSteamOutputHatch, SteamCoolingHatch, PressureSteamCoolingHatch, HighPressureFluidCoolingHatch,
            DistilledWaterHatch, MegaAirInputHatch, OverpressureTurbineInputHatch, RedstoneHatch, SteamHubInputHatch,
            SteamHubOutputHatch, WaterHubInputHatch, WaterHubOutputHatch, HubStorageUnit, ReinforcedHubStorageUnit,
            AluminiumHubStorageUnit, StainlessSteelHubStorageUnit, TitaniumHubStorageUnit, OverpressureHubStorageUnit,
            SteamCacheNode, ReinforcedSteamCacheNode, OverpressureSteamCacheNode, WaterCacheNode,
            ReinforcedWaterCacheNode, OverpressureWaterCacheNode, SingularitySteamCompartment,
            SingularitySteamOutputCompartment, SingularityFluidInputCompartment, SingularityFluidOutputCompartment,
            SingularityMinerNode, SingularityDrillingNode, HubTerminal },
        { VeinPyrolyzerChipT1, VeinPyrolyzerChipT2, VeinPyrolyzerChipT3, GeothermalOverheatChip, TcdsBoostChip,
            HubSingularityChip, ReinforcedHubSingularityChip, SteamTurbineCycleOverlimitChip, RareGasSeparationChip,
            AmmoniaCatalystNickel, AmmoniaCatalystPlatinum, AmmoniaCatalystUranium, AmmoniaCatalystOsmium,
            AmmoniaCatalystFeCo, AmmoniaCatalystRuthenium, AmmoniaCatalystQuantum },
        { SteamEntangledSingularity, CriticalSteamEntangledSingularity, IrradiatedMoonDust, IrradiatedStoneDust },
        { SingularityTuningWand, PortableLM12, PortableT20, PortableQLZ04, PortableSingularity, PortableContainment,
            ContainmentAmmo, Ammo762Pack, MimicAmmo762Pack, Ammo20Pack, MimicAmmo20Pack, Ammo35Pack,
            MimicAmmo35Pack } };

    // 这些可见物品原先只在 GT 页注册，纳入完整目录而不遍历共享机器物品的全部 metadata。
    private static final GTSRItemList[] ADDITIONAL_VISIBLE_ITEMS = { PortableLM12, Ammo762Pack, MimicAmmo762Pack,
        PortableT20, Ammo20Pack, MimicAmmo20Pack, PortableQLZ04, Ammo35Pack, MimicAmmo35Pack, PortableSingularity,
        PortableContainment, ContainmentAmmo };

    /** 维界入口按功能排列；其后的自然方块、建筑、遗物保持各注册族内的原始顺序。 */
    private static final GTSRItemList[] DIMENSION_ENTRIES = { SpacetimeCalibration, SpacetimeAnchorBeacon,
        AbyssalObsessionBucket };

    // 位于 common.blocks 而非 dimension 包的真实维度注册身份。
    private static final Set<String> DIMENSION_PATHS = new HashSet<>(
        Arrays.asList(
            "prosperitysilicasand",
            "prosperitycoarsesand",
            "prosperityrivergravel",
            "prosperitystone",
            "spacetimealtarcore",
            "ruinmechanism",
            "sealedchest",
            "unsealedchest"));

    private GTSRItemOrderCatalog() {}

    /** NEI 权威原始目录（领域顺序）；完成材料绑定后通过 postInit invalidate 纳入。 */
    public static List<ItemStack> rawItems() {
        List<ItemStack> registered = rawCreativeItems();
        List<ItemStack> ordinary = new ArrayList<>();
        List<ItemStack> dimension = new ArrayList<>();
        for (ItemStack stack : registered) {
            if (isInternal(stack)) continue;
            appendUnique(isDimensionItem(stack) ? dimension : ordinary, stack);
        }
        List<ItemStack> result = new ArrayList<>();
        for (GTSRItemList[] domain : DOMAINS) appendEntries(result, ordinary, domain);
        appendRegistryPath(result, ordinary, "TungstenSteelGearbox");
        appendRegistryPath(result, ordinary, "AluminiumPipeCasing");
        appendRegistryPath(result, ordinary, "AluminiumGearbox");
        appendRegistryPath(result, ordinary, "AluminiumFirebox");
        appendRegistryPath(result, ordinary, "StainlessSteelPipeCasing");
        appendRegistryPath(result, ordinary, "StainlessSteelGearbox");
        appendRegistryPath(result, ordinary, "StainlessSteelFirebox");
        // Current singularities retain metadata 1/2/3; the retired metadata zero is not exposed.
        appendRegistryPath(result, ordinary, "RunawaySingularity");
        appendRegistryPath(result, ordinary, "SpacetimeSingularity");
        result.addAll(ordinary);
        appendEntries(result, dimension, DIMENSION_ENTRIES);
        result.addAll(dimension);
        for (ItemStack generated : generatedDimensionItems()) {
            // Core .31 owns Item/Damage, not NBT. IC2 owns the shared cell item; its native
            // subitems supply fluid variants without claiming every fluid cell for GTSR.
            if (!isNativeCell(generated)) appendUnique(result, generated);
        }
        return result;
    }

    /** 创造页候选集合：原有显式入口加原先只在 GT 页可见的十件武器，不补 GT 自动材料。 */
    public static List<ItemStack> rawCreativeItems() {
        List<ItemStack> result = CreativeTabManager.getRegisteredItems();
        for (GTSRItemList entry : ADDITIONAL_VISIBLE_ITEMS) {
            if (entry.hasBeenSet()) appendUnique(result, entry.get(1));
        }
        return result;
    }

    /** Keep saved items resolvable while hiding their exact NEI display stacks. */
    public static void retiredDisplays(java.util.function.Consumer<ItemStack> hide) {
        IsotopeMaterials.retiredDisplays(hide);
        for (IndustrialRecipeLedger.MaterialDefinition def : IndustrialRecipeLedger.get().materials) {
            if (!def.retired) continue;
            Materials material = ProsperityIndustrialMaterials.get(def.id);
            FluidStack stack = "gas".equals(def.phase) ? material.getGas(1) : material.getFluid(1);
            // Only the GT display is specific to this fluid. Universal cells share the same item and damage.
            if (stack != null) hide.accept(GTUtility.getFluidDisplayStack(stack.getFluid()));
        }
    }

    /** Current industrial dusts, GT fluid displays and the matching filled universal cells. */
    public static List<ItemStack> generatedDimensionItems() {
        List<ItemStack> result = new ArrayList<>();
        for (Materials material : new Materials[] { GTSRProsperityAirMaterials.WastesSigh,
            GTSRProsperityAirMaterials.ThickGrease, GTSRProsperityAirMaterials.MetalGrit,
            GTSRProsperityAirMaterials.UmbralMire, GTSRProsperityAirMaterials.SanzuResidualSteam,
            GTSRProsperityAirMaterials.AbyssalObsession, GTSRProsperityAirMaterials.WitheredBreath }) {
            if (material == null) continue;
            appendFluidForms(result, material.getGas(1));
            appendFluidForms(result, material.getFluid(1));
        }
        for (IndustrialRecipeLedger.MaterialDefinition definition : IndustrialRecipeLedger.get().materials) {
            if (definition.retired) continue;
            Materials material;
            try {
                material = ProsperityIndustrialMaterials.get(definition.id);
            } catch (IllegalStateException notRegisteredYet) {
                continue;
            }
            if (!definition.name.equals(material.mName)) continue;
            if ("dust".equals(definition.phase)) {
                appendIndustrialDust(result, definition.id);
            } else {
                appendFluidForms(result, "gas".equals(definition.phase) ? material.getGas(1) : material.getFluid(1));
            }
        }
        return result;
    }

    /** Build once at NEI registration. Shared universal cells cannot be identified by item and damage. */
    public static Map<String, List<ItemStack>> materialGroups() {
        Map<String, List<ItemStack>> groups = new LinkedHashMap<>();
        for (ItemStack stack : generatedDimensionItems()) {
            if (isNativeCell(stack)) continue;
            String group = ItemList.Display_Fluid.hasBeenSet() && stack.getItem() == ItemList.Display_Fluid.getItem()
                ? "prosperity_fluids"
                : "prosperity_dusts";
            groups.computeIfAbsent(group, ignored -> new ArrayList<>())
                .add(stack);
        }
        IsotopeMaterials.forEachDisplayItem(
            (group, stack) -> groups.computeIfAbsent(group, ignored -> new ArrayList<>())
                .add(stack));
        return groups;
    }

    private static void appendFluidForms(List<ItemStack> items, FluidStack fluid) {
        if (fluid == null || FluidRegistry.getFluid(
            fluid.getFluid()
                .getName())
            != fluid.getFluid()) return;
        appendFluidDisplay(items, fluid);
        if (!ItemList.Cell_Universal_Fluid.hasBeenSet() || ItemList.Cell_Universal_Fluid.getItem() == null) return;
        FluidStack contents = fluid.copy();
        contents.amount = 1000;
        appendUnique(items, ProsperityFluidContainers.filledCell(contents));
    }

    private static boolean isNativeCell(ItemStack stack) {
        return ItemList.Cell_Universal_Fluid.hasBeenSet() && stack.getItem() == ItemList.Cell_Universal_Fluid.getItem();
    }

    private static void appendIndustrialDust(List<ItemStack> items, String id) {
        ItemStack stack;
        try {
            stack = ProsperityIndustrialDusts.get(id, 1);
        } catch (IllegalArgumentException notRegisteredYet) {
            return;
        }
        if (isOwnedIndustrialDust(stack)) appendUnique(items, stack);
    }

    /** Exact Forge registration and native GT ore binding; no material slot or ore substitute establishes ownership. */
    public static boolean isOwnedIndustrialDust(ItemStack stack) {
        if (stack == null || stack.getItem() == null || stack.getItemDamage() != 0) return false;
        String id = ProsperityIndustrialDusts.ledgerId(stack.getItem());
        if (id == null) return false;
        ItemData data = GTOreDictUnificator.getItemData(stack);
        if (data == null || data.mMaterial == null || data.mPrefix != OrePrefixes.dust) return false;
        Materials material;
        try {
            material = ProsperityIndustrialMaterials.get(id);
        } catch (IllegalStateException notRegisteredYet) {
            return false;
        }
        ItemStack owned = ProsperityIndustrialDusts.get(id, 1);
        ItemStack unified = GTOreDictUnificator.get(data.mPrefix, material, 1L);
        String name = ProsperityIndustrialDusts.registryName(id);
        return owned != null && owned.isItemEqual(stack)
            && data.mMaterial.mMaterial == material
            && data.mMaterial.mAmount == data.mPrefix.getMaterialAmount()
            && unified != null
            && unified.isItemEqual(owned)
            && name.equals(Item.itemRegistry.getNameForObject(stack.getItem()))
            && Item.itemRegistry.getObject(name) == stack.getItem();
    }

    private static void appendFluidDisplay(List<ItemStack> items, FluidStack fluid) {
        if (fluid == null || FluidRegistry.getFluid(
            fluid.getFluid()
                .getName())
            != fluid.getFluid() || !ItemList.Display_Fluid.hasBeenSet() || ItemList.Display_Fluid.getItem() == null)
            return;
        ItemStack display = GTUtility.getFluidDisplayStack(fluid, false);
        if (display == null || display.getItem() != ItemList.Display_Fluid.getItem()
            || display.getItemDamage() != fluid.getFluid()
                .getID())
            return;
        FluidStack decoded = GTUtility.getFluidFromDisplayStack(display);
        if (decoded != null && decoded.getFluid() == fluid.getFluid()) appendUnique(items, display);
    }

    public static List<ItemStack> orderedItems() {
        return ItemOrderCatalog.orderedItems(OWNER);
    }

    /** 供覆盖核验读取；识别物品类和实际方块类，兼容通用 ItemBlock 包装。 */
    public static boolean isDimensionItem(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return false;
        if (ProsperityIndustrialDusts.ledgerId(stack.getItem()) != null) return isOwnedIndustrialDust(stack);
        if ((ItemList.Display_Fluid.hasBeenSet() && stack.getItem() == ItemList.Display_Fluid.getItem())
            || (ItemList.Cell_Universal_Fluid.hasBeenSet()
                && stack.getItem() == ItemList.Cell_Universal_Fluid.getItem())) {
            for (ItemStack generated : generatedDimensionItems()) {
                if (generated.getItem() == stack.getItem() && generated.getItemDamage() == stack.getItemDamage()
                    && ItemStack.areItemStackTagsEqual(generated, stack)) return true;
            }
        }
        for (GTSRItemList entry : DIMENSION_ENTRIES) {
            if (matches(entry, stack)) return true;
        }
        if (dimensionClass(
            stack.getItem()
                .getClass()))
            return true;
        Block block = Block.getBlockFromItem(stack.getItem());
        if (block != null && dimensionClass(block.getClass())) return true;
        String path = registryPath(stack).toLowerCase(Locale.ROOT);
        return DIMENSION_PATHS.contains(path) || path.startsWith("prosperity")
            || path.startsWith("ruins_")
            || path.startsWith("royal_")
            || path.startsWith("remaster_");
    }

    private static boolean dimensionClass(Class<?> type) {
        return type.getName()
            .startsWith("com.miaokatze.gtsr.common.dimension.");
    }

    private static boolean isInternal(ItemStack stack) {
        return stack == null || stack.getItem() == null
            || "critical_render_anchor".equals(registryPath(stack))
            || "itemDustGtsrNuclidePutarget".equals(registryPath(stack));
    }

    private static String registryPath(ItemStack stack) {
        String name = Item.itemRegistry.getNameForObject(stack.getItem());
        if (name == null) return "";
        return name.substring(name.indexOf(':') + 1);
    }

    private static void appendEntries(List<ItemStack> result, List<ItemStack> remaining, GTSRItemList[] entries) {
        for (GTSRItemList entry : entries) {
            for (int i = 0; i < remaining.size(); i++) {
                if (matches(entry, remaining.get(i))) {
                    result.add(remaining.remove(i));
                    break;
                }
            }
        }
    }

    private static boolean matches(GTSRItemList entry, ItemStack stack) {
        return entry.hasBeenSet() && entry.getItem() == stack.getItem() && entry.getMeta() == stack.getItemDamage();
    }

    private static void appendRegistryPath(List<ItemStack> result, List<ItemStack> remaining, String path) {
        List<ItemStack> variants = new ArrayList<>();
        for (int i = remaining.size() - 1; i >= 0; i--) {
            if (path.equals(registryPath(remaining.get(i)))) variants.add(remaining.remove(i));
        }
        variants.sort((left, right) -> Integer.compare(left.getItemDamage(), right.getItemDamage()));
        result.addAll(variants);
    }

    private static void appendUnique(List<ItemStack> items, ItemStack stack) {
        if (stack == null || stack.getItem() == null) return;
        for (ItemStack item : items) {
            if (item.getItem() == stack.getItem() && item.getItemDamage() == stack.getItemDamage()
                && ItemStack.areItemStackTagsEqual(item, stack)) return;
        }
        items.add(stack.copy());
    }
}
