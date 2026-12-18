// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.turbine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.isAir;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlocksTiered;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.onElementPass;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.withChannel;
import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.SteamInputBus;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.withRedstoneHatch;
import static gregtech.api.enums.HatchElement.InputHatch;
import static gregtech.api.enums.HatchElement.OutputHatch;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

import org.apache.commons.lang3.tuple.Pair;

import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.miaokatze.gtsr.common.machine.MTEMegaSteamTurbineArray;
import com.miaokatze.gtsr.common.machine.base.MTEOverpressureTurbineInputHatch;
import com.miaokatze.gtsr.common.machine.base.MTESteamCoolingHatch;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.structure.MachineShape;
import com.miaokatze.gtsr.common.structure.RebuiltMachineGlass;
import com.miaokatze.gtsr.common.structure.RebuiltMachineMaterials;

import gregtech.api.GregTechAPI;
import gregtech.api.util.GTUtility;
import gregtech.common.blocks.ItemMachines;

/**
 * 巨型蒸汽轮机「结构定义与等级映射域」伴生类（O2-04/A01 段 2 自 MTEMegaSteamTurbineArray 外移）。
 *
 * <p>
 * 五份完整轴向 shape；标准机械壳与五档结构材料映射复用 RebuiltMachineMaterials。
 * 机器侧 checkMachine/construct/survivalConstruct 共用完整 piece 和固定控制器偏移。
 */
public final class MegaSteamTurbineStructureDef {

    private MegaSteamTurbineStructureDef() {}

    public static final int HORIZONTAL_OFFSET = 25;
    public static final int VERTICAL_OFFSET = 22;
    public static final int DEPTH_OFFSET = 1;
    public static final int STACK_PITCH = 12;
    public static final int SOLID_STEEL_CASING_INDEX = GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings2, 0);
    private static IStructureDefinition<MTEMegaSteamTurbineArray> legacyDefinition;
    private static IStructureDefinition<MTEMegaSteamTurbineArray> currentDefinition;

    public static String piece(int extraStacks) {
        return "axial_" + extraStacks;
    }

    public static int constructExtraStacks(ItemStack trigger) {
        int selection = 1;
        if (trigger != null) {
            if (ChannelDataAccessor.hasSubChannel(trigger, "length")) {
                selection = ChannelDataAccessor.getChannelData(trigger, "length");
            } else if (ChannelDataAccessor.hasSubChannel(trigger, "lenght")) {
                selection = ChannelDataAccessor.getChannelData(trigger, "lenght");
            } else {
                selection = trigger.stackSize;
            }
        }
        return (int) Math.max(0L, Math.min(MTEMegaSteamTurbineArray.MAX_EXTRA_STACKS, (long) selection - 1L));
    }

    public static boolean supportsConstruction(ItemStack trigger) {
        return trigger == null
            || MegaSteamTurbinePolicy.supportsCasing(ChannelDataAccessor.getChannelData(trigger, "casing"));
    }

    public static MachineVisualDefinition visual(int extraStacks) {
        return MachineVisualDefinition.get("mega_steam_turbine_" + extraStacks);
    }

    /** Restrict actual matching and the projection/survival choices to LV through UHV. */
    public static Integer casingTier(Block block, int meta) {
        Integer tier = RebuiltMachineMaterials.voltageTier(block, meta);
        return tier != null && MegaSteamTurbinePolicy.supportsCasing(tier) ? tier : null;
    }

    public static List<Pair<Block, Integer>> casingChoices() {
        List<Pair<Block, Integer>> choices = new ArrayList<>();
        for (Pair<Block, Integer> choice : RebuiltMachineMaterials.voltageChoices())
            if (casingTier(choice.getLeft(), choice.getRight()) != null) choices.add(choice);
        return choices;
    }

    public static IStructureDefinition<MTEMegaSteamTurbineArray> definition(MachineShape shape) {
        if (shape == null) {
            if (legacyDefinition == null) legacyDefinition = buildDefinition(null);
            return legacyDefinition;
        }
        if (currentDefinition == null) currentDefinition = buildDefinition(shape);
        return currentDefinition;
    }

    private static IStructureDefinition<MTEMegaSteamTurbineArray> buildDefinition(MachineShape shape) {
        StructureDefinition.Builder<MTEMegaSteamTurbineArray> builder = StructureDefinition
            .<MTEMegaSteamTurbineArray>builder()
            .addChannel("length", 1, MTEMegaSteamTurbineArray.MAX_EXTRA_STACKS + 1)
            .addChannel("casing", 1, MegaSteamTurbinePolicy.MAX_CASING_TIER)
            .addChannel(
                "material",
                1,
                RebuiltMachineMaterials.shellChoices()
                    .size())
            .addChannel(
                "glass",
                1,
                RebuiltMachineGlass.choices()
                    .size());
        if (shape == null) {
            for (int count = 0; count <= MTEMegaSteamTurbineArray.MAX_EXTRA_STACKS; count++) {
                builder.addShape(piece(count), transpose(visual(count).shapeLayers()));
            }
        } else {
            shape.addTo(builder);
        }
        return builder.addElement(
            'U',
            withRedstoneHatch(
                ofChain(
                    buildHatchAdder(MTEMegaSteamTurbineArray.class)
                        .atLeast(MTEMegaSteamTurbineArray.MegaSteamTurbineArrayHatchElement.PressureSteamInput)
                        .casingIndex(SOLID_STEEL_CASING_INDEX)
                        .hint(1)
                        .build(),
                    buildHatchAdder(MTEMegaSteamTurbineArray.class)
                        .atLeast(MTEMegaSteamTurbineArray.MegaSteamTurbineArrayHatchElement.OverpressureInput)
                        .casingIndex(SOLID_STEEL_CASING_INDEX)
                        .hint(1)
                        .build(),
                    buildHatchAdder(MTEMegaSteamTurbineArray.class)
                        .atLeast(MTEMegaSteamTurbineArray.MegaSteamTurbineArrayHatchElement.CoolingHatch)
                        .casingIndex(SOLID_STEEL_CASING_INDEX)
                        .hint(1)
                        .build(),
                    buildHatchAdder(MTEMegaSteamTurbineArray.class).atLeast(InputHatch, OutputHatch)
                        .hatchItemFilterAnd(t -> stack -> {
                            var hatch = ItemMachines.getMetaTileEntity(stack);
                            return !(hatch instanceof MTEOverpressureTurbineInputHatch)
                                && !(hatch instanceof MTESteamCoolingHatch);
                        })
                        .casingIndex(SOLID_STEEL_CASING_INDEX)
                        .hint(1)
                        .build(),
                    buildHatchAdder(MTEMegaSteamTurbineArray.class).atLeast(SteamInputBus)
                        .casingIndex(SOLID_STEEL_CASING_INDEX)
                        .hint(1)
                        .build(),
                    buildHatchAdder(MTEMegaSteamTurbineArray.class)
                        .atLeast(MTEMegaSteamTurbineArray.MegaSteamTurbineArrayHatchElement.DynamoOutput)
                        .casingIndex(SOLID_STEEL_CASING_INDEX)
                        .hint(1)
                        .build(),
                    onElementPass(
                        MTEMegaSteamTurbineArray::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MegaSteamTurbineStructureDef::casingTier,
                                casingChoices(),
                                -1,
                                (t, tier) -> t.mCasingTier = tier,
                                t -> t.mCasingTier))))))
            .addElement(
                'H',
                withChannel(
                    "material",
                    ofBlocksTiered(
                        RebuiltMachineMaterials::shellTier,
                        RebuiltMachineMaterials.shellChoices(),
                        -1,
                        (t, tier) -> t.setMaterialTier(tier),
                        t -> t.mMaterialTier)))
            .addElement(
                'R',
                withChannel(
                    "material",
                    ofBlocksTiered(
                        RebuiltMachineMaterials::shellTier,
                        RebuiltMachineMaterials.shellChoices(),
                        -1,
                        (t, tier) -> t.setMaterialTier(tier),
                        t -> t.mMaterialTier)))
            .addElement(
                'S',
                withChannel(
                    "material",
                    ofBlocksTiered(
                        RebuiltMachineMaterials::pipeTier,
                        RebuiltMachineMaterials.pipeChoices(),
                        -1,
                        (t, tier) -> t.setMaterialTier(tier),
                        t -> t.mMaterialTier)))
            .addElement('A', isAir())
            .addElement(
                'B',
                withChannel(
                    "material",
                    ofBlocksTiered(
                        RebuiltMachineMaterials::shellTier,
                        RebuiltMachineMaterials.shellChoices(),
                        -1,
                        (t, tier) -> t.setMaterialTier(tier),
                        t -> t.mMaterialTier)))
            .addElement(
                'G',
                withChannel(
                    "glass",
                    ofBlocksTiered(
                        RebuiltMachineGlass::tier,
                        RebuiltMachineGlass.choices(),
                        -1,
                        (t, tier) -> t.mGlassTier = tier,
                        t -> t.mGlassTier)))
            .addElement(
                'C',
                withChannel(
                    "material",
                    ofBlocksTiered(
                        RebuiltMachineMaterials::pipeTier,
                        RebuiltMachineMaterials.pipeChoices(),
                        -1,
                        (t, tier) -> t.setMaterialTier(tier),
                        t -> t.mMaterialTier)))
            .addElement(
                'D',
                withChannel(
                    "material",
                    ofBlocksTiered(
                        RebuiltMachineMaterials::gearTier,
                        RebuiltMachineMaterials.gearChoices(),
                        -1,
                        (t, tier) -> t.setMaterialTier(tier),
                        t -> t.mMaterialTier)))
            .addElement(
                'E',
                withChannel(
                    "material",
                    ofBlocksTiered(
                        RebuiltMachineMaterials::frameTier,
                        RebuiltMachineMaterials.frameChoices(),
                        -1,
                        (t, tier) -> t.setMaterialTier(tier),
                        t -> t.mMaterialTier)))
            .build();
    }
}
