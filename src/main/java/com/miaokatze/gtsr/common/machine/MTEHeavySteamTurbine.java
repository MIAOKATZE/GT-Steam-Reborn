// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.annotation.Nonnull;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.google.common.collect.ImmutableList;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.gui.MTEHeavySteamTurbineGui;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRMultiBlockBase;
import com.miaokatze.gtsr.common.machine.base.MTEHatchPressureSteamInput;
import com.miaokatze.gtsr.common.machine.base.MTEHighPressureFluidCoolingHatch;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.common.machine.turbine.HeavySteamTurbineCycle;
import com.miaokatze.gtsr.common.machine.turbine.HeavySteamTurbineCycle.Settlement;
import com.miaokatze.gtsr.common.machine.turbine.HeavySteamTurbineStructureDef;
import com.miaokatze.gtsr.common.machine.turbine.SteamTurbineSteamTypes;
import com.miaokatze.gtsr.common.machine.turbine.SteamTurbineSteamTypes.SteamType;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;
import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.steam.SteamFuelAccount;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.OrdinarySteamMaterials;
import com.miaokatze.gtsr.common.structure.ReviewedStructure;
import com.miaokatze.gtsr.common.structure.ReviewedStructure.Offsets;

import gregtech.api.enums.Materials;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IHatchElement;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchDynamo;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.recipe.check.SimpleCheckRecipeResult;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTUtility;
import gregtech.api.util.IGTHatchAdder;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.api.util.shutdown.ShutDownReason;
import gregtech.api.util.shutdown.ShutDownReasonRegistry;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputME;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputSlave;
import tectech.thing.metaTileEntity.hatch.MTEHatchDynamoMulti;

/** Independent, non-stacking turbine. All conversion arithmetic lives in HeavySteamTurbineCycle. */
@IMetaTileEntity.SkipGenerateDescription
public class MTEHeavySteamTurbine extends MTEGTSRMultiBlockBase<MTEHeavySteamTurbine>
    implements IConstructable, ISurvivalConstructable, MachineVisualHost {

    public static final int HORIZONTAL_OFF_SET = 2;
    public static final int VERTICAL_OFF_SET = 7;
    public static final int DEPTH_OFF_SET = 1;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);
    private static ReviewedStructure<MTEHeavySteamTurbine> REVIEWED_DEFINITION;
    public int mMaterialTier = -1;
    private final List<MTEHatchDynamoMulti> multiDynamos = new ArrayList<>();
    private final List<MTEHatchPressureSteamInput> pressureInputs = new ArrayList<>();
    private final SteamFuelAccount steamAccount = new SteamFuelAccount();
    private final MachineVisualState machineVisualState = new MachineVisualState();
    private final HeavySteamTurbineCycle.ReloadGuard reloadGuard = new HeavySteamTurbineCycle.ReloadGuard();
    private int energyCredit, paidSteam, excessWater, pendingWater;
    private int pendingSteam, turbineEfficiency, workingTicks, idleTicks, fullFlowTicks;
    private int actualOutput, actualSteam, effectiveEfficiency;
    private boolean superheated, workedThisTick, fullFlowThisTick;
    private final List<MTEHatch> fuelSourcesScratch = new ArrayList<>();
    private final List<FluidStack> storedFluidsScratch = new ArrayList<>();
    private final List<FluidStack> steamInputsScratch = new ArrayList<>();
    private FluidStack steamProbeScratch;
    private FluidStack coolantProbeScratch;
    private long storedFluidsTick = Long.MIN_VALUE;
    private SteamFuel lastSelectedFuel;
    private Settlement lastSelectedPlan;
    private boolean dirtyPending;

    /**
     * Pure-Java adaptive batch planner (up to 20 ticks per settlement) preserving exact per-tick
     * EU generation, steam consumption, coolant output, and rotor warm-up boundaries.
     */
    public static final class BatchPlanner {

        public static final int MAX_BATCH_TICKS = HeavySteamTurbineCycle.TICKS_PER_SECOND;

        private BatchPlanner() {}

        public static int maxTicksBeforeEfficiencyChange(int turbineEfficiency, int efficiencyLimit, int workingTicks,
            int fullFlowTicks, boolean fullFlow) {
            if (turbineEfficiency < 100) {
                return Math.max(1, MAX_BATCH_TICKS - Math.max(0, workingTicks));
            }
            if (fullFlow && turbineEfficiency < efficiencyLimit) {
                return Math.max(1, MAX_BATCH_TICKS - Math.max(0, fullFlowTicks));
            }
            return MAX_BATCH_TICKS;
        }

        public static int computeBatchTicks(int maxBatchTicks, int steamPerTick, int energyCreditBefore,
            int energyCreditAfter, int availableSteam, int coolantSteamRoom) {
            if (maxBatchTicks <= 1 || steamPerTick <= 0 || energyCreditBefore != 0 || energyCreditAfter != 0) {
                return 1;
            }
            int bySteam = availableSteam / steamPerTick;
            int byCoolant = coolantSteamRoom / steamPerTick;
            int affordable = Math.min(bySteam, byCoolant);
            return Math.max(1, Math.min(maxBatchTicks, affordable));
        }
    }

    private static final CheckRecipeResult ENERGY_OUTPUT_FULL = SimpleCheckRecipeResult
        .ofFailure("gtsr.heavy_turbine.energy_output_full");
    private static final CheckRecipeResult STEAM_OUTPUT_FULL = SimpleCheckRecipeResult
        .ofFailure("gtsr.heavy_turbine.steam_output_full");
    private static final CheckRecipeResult WATER_OUTPUT_FULL = SimpleCheckRecipeResult
        .ofFailure("gtsr.heavy_turbine.water_output_full");

    public enum DynamoElement implements IHatchElement<MTEHeavySteamTurbine> {

        OUTPUT,
        FUEL;

        @Override
        public List<? extends Class<? extends IMetaTileEntity>> mteClasses() {
            return this == OUTPUT ? ImmutableList.of(MTEHatchDynamo.class, MTEHatchDynamoMulti.class)
                : ImmutableList.of(
                    MTEHatchInput.class,
                    MTEHatchCraftingInputME.class,
                    MTEHatchCraftingInputSlave.class,
                    MTEHatchPressureSteamInput.class,
                    com.miaokatze.gtsr.common.machine.base.MTEHatchHighPressureSteamInput.class);
        }

        @Override
        public IGTHatchAdder<? super MTEHeavySteamTurbine> adder() {
            return this == OUTPUT ? MTEHeavySteamTurbine::addDynamoToMachineList : MTEHeavySteamTurbine::addFuelHatch;
        }

        @Override
        public String getDisplayName() {
            return StatCollector.translateToLocal(getDescriptionLangKey());
        }

        @Override
        public String getDescriptionLangKey() {
            return this == OUTPUT ? "GT5U.MBTT.DynamoHatch" : "GT5U.MBTT.InputHatch";
        }

        @Override
        public long count(MTEHeavySteamTurbine machine) {
            return this == OUTPUT ? machine.mDynamoHatches.size() + machine.multiDynamos.size()
                : machine.mInputHatches.size() + machine.mDualInputHatches.size() + machine.pressureInputs.size();
        }
    }

    public MTEHeavySteamTurbine(int id, String name, String regionalName) {
        super(id, name, regionalName);
        efficiencyDecrease = 0;
        registerProgressEntries();
    }

    public MTEHeavySteamTurbine(String name) {
        super(name);
        efficiencyDecrease = 0;
        registerProgressEntries();
    }

    private void registerProgressEntries() {
        registerEntry(
            "rated_output",
            "gtsr.gui.heavy_turbine.rated_output",
            "%.0f EU/t",
            EnumChatFormatting.AQUA,
            () -> HeavySteamTurbineCycle.output(mMaterialTier));
        registerEntry(
            GTSRProgressEntry
                .of(
                    "steam_efficiency",
                    "gtsr.gui.heavy_turbine.efficiency",
                    "%.0f%%",
                    EnumChatFormatting.GOLD,
                    () -> effectiveEfficiency)
                .showZero());
        registerEntry(
            GTSRProgressEntry
                .of(
                    "rotor_efficiency",
                    "gtsr.gui.heavy_turbine.rotor_efficiency",
                    "%.0f%%",
                    EnumChatFormatting.GOLD,
                    () -> turbineEfficiency)
                .showZero());
        registerEntry(
            "max_efficiency",
            "gtsr.gui.heavy_turbine.max_efficiency",
            "%.0f%%",
            EnumChatFormatting.GOLD,
            () -> HeavySteamTurbineCycle.efficiencyLimit(mMaterialTier, currentFuel()));
        registerEntry(
            GTSRProgressEntry
                .of(
                    "actual_output",
                    "gtsr.gui.heavy_turbine.actual_output",
                    "%.0f EU/t",
                    EnumChatFormatting.AQUA,
                    () -> actualOutput)
                .showZero());
        registerEntry(
            GTSRProgressEntry
                .of(
                    "steam_rate",
                    "gtsr.gui.heavy_turbine.steam_rate",
                    "%.0f L/t",
                    EnumChatFormatting.WHITE,
                    () -> actualSteam)
                .showZero());
        registerEntry(
            "rated_steam",
            "gtsr.gui.heavy_turbine.rated_steam",
            "%.3f L/t",
            EnumChatFormatting.WHITE,
            () -> (double) HeavySteamTurbineCycle.ratedSteam(mMaterialTier, currentFuel()) / currentFuel().density());
        registerEntry(
            GTSRProgressEntry
                .ofCustom(
                    "steam_type",
                    "gtsr.gui.steam_type",
                    EnumChatFormatting.WHITE,
                    () -> currentFuel().ordinal(),
                    value -> StatCollector.translateToLocal(fuelName(SteamFuel.values()[(int) value])))
                .showZero());
    }

    @Override
    protected @Nonnull MTEMultiBlockBaseGui<?> getGui() {
        return new MTEHeavySteamTurbineGui(this);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity tile) {
        return new MTEHeavySteamTurbine(mName);
    }

    @Override
    public IStructureDefinition<MTEHeavySteamTurbine> getStructureDefinition() {
        IStructureDefinition<MTEHeavySteamTurbine> legacy = HeavySteamTurbineStructureDef.definition();
        if (!ControllerRevision.isNew(mName)) return legacy;
        if (REVIEWED_DEFINITION == null) {
            REVIEWED_DEFINITION = ReviewedStructure.create(
                ControllerRevision.HEAVY_STEAM_TURBINE.designId(),
                legacy,
                Collections.emptyMap(),
                turbine -> turbine.mMaterialTier);
        }
        return REVIEWED_DEFINITION;
    }

    private Offsets mainOffsets() {
        return getStructureDefinition() instanceof ReviewedStructure<?>reviewed ? reviewed.offsets("main")
            : LEGACY_OFFSETS;
    }

    @Override
    public void construct(ItemStack stack, boolean hintsOnly) {
        Offsets offsets = mainOffsets();
        buildPiece("main", stack, hintsOnly, offsets.a(), offsets.b(), offsets.c());
    }

    @Override
    public int survivalConstruct(ItemStack stack, int budget, ISurvivalBuildEnvironment environment) {
        if (mMachine) return -1;
        Offsets offsets = mainOffsets();
        return survivalBuildPiece(
            "main",
            stack,
            offsets.a(),
            offsets.b(),
            offsets.c(),
            budget,
            environment,
            false,
            true);
    }

    @Override
    public void checkMachine(IGregTechTileEntity tile, ItemStack stack, List<StructureError> errors) {
        mMaterialTier = -1;
        multiDynamos.clear();
        pressureInputs.clear();
        Offsets offsets = mainOffsets();
        if (!checkPiece("main", offsets.a(), offsets.b(), offsets.c(), errors)) return;
        if (mMaterialTier < 1
            || (pressureInputs.isEmpty() && mInputHatches.isEmpty()
                && !GTSRHatchFluidAccess.hasWorkingFluidDualInput(mDualInputHatches))
            || mOutputHatches.isEmpty()
            || (mDynamoHatches.isEmpty() && multiDynamos.isEmpty())) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }
        for (MTEHatch hatch : mDynamoHatches) {
            if (hatch != null && hatch.isValid()) hatch.updateTexture(casingIndex());
        }
        for (MTEHatch hatch : multiDynamos) {
            if (hatch != null && hatch.isValid()) hatch.updateTexture(casingIndex());
        }
        for (MTEHatch hatch : mInputHatches) hatch.updateTexture(casingIndex());
        for (MTEHatch hatch : pressureInputs) hatch.updateTexture(casingIndex());
        for (var hatch : mDualInputHatches) hatch.updateTexture(casingIndex());
        for (MTEHatch hatch : mOutputHatches) hatch.updateTexture(casingIndex());
        // Dynamo capacity changes do not emit recipe events; reuse GT's idle recheck schedule.
        doPeriodicChecks = true;
    }

    @Override
    public boolean addDynamoToMachineList(IGregTechTileEntity tile, int texture) {
        if (tile == null) return false;
        if (tile.getMetaTileEntity() instanceof MTEHatchDynamoMulti hatch) {
            hatch.updateTexture(texture);
            return multiDynamos.add(hatch);
        }
        return super.addDynamoToMachineList(tile, texture);
    }

    private boolean addFuelHatch(IGregTechTileEntity tile, int texture) {
        if (tile == null) return false;
        if (tile.getMetaTileEntity() instanceof MTEHatchPressureSteamInput hatch) {
            hatch.updateTexture(texture);
            return pressureInputs.add(hatch);
        }
        return addInputHatchToMachineList(tile, texture);
    }

    private SteamFuel currentFuel() {
        SteamFuel fuel = steamAccount.fuel();
        return fuel != null ? fuel : superheated ? SteamFuel.SUPERHEATED : SteamFuel.STEAM;
    }

    private static String fuelName(SteamFuel fuel) {
        for (SteamType type : SteamTurbineSteamTypes.PRIORITY) {
            if (fuel == type.fuel()) return type.nameKey;
        }
        return SteamType.STEAM.nameKey;
    }

    private long availableOutput(MTEHatch hatch) {
        return HeavySteamTurbineCycle.usableDynamoCapacity(
            hatch.maxEUOutput(),
            hatch.maxAmperesOut(),
            hatch.maxEUStore(),
            hatch.getBaseMetaTileEntity()
                .getStoredEU());
    }

    private long outputRoom() {
        long room = 0;
        long needed = (long) HeavySteamTurbineCycle.output(mMaterialTier) * 325 / 100
            + energyCredit / HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU
            + 1;
        for (int i = 0, n = mDynamoHatches.size(); i < n; i++) {
            MTEHatch hatch = mDynamoHatches.get(i);
            if (hatch == null || !hatch.isValid()) continue;
            room += Math.min(needed - room, availableOutput(hatch));
            if (room == needed) return room;
        }
        for (int i = 0, n = multiDynamos.size(); i < n; i++) {
            MTEHatch hatch = multiDynamos.get(i);
            if (hatch == null || !hatch.isValid()) continue;
            room += Math.min(needed - room, availableOutput(hatch));
            if (room == needed) return room;
        }
        return room;
    }

    private long pushEnergyToHatches(List<? extends MTEHatch> hatches, long remaining) {
        for (int i = 0, n = hatches.size(); i < n && remaining > 0; i++) {
            MTEHatch hatch = hatches.get(i);
            if (hatch == null || !hatch.isValid()) continue;
            long amount = Math.min(remaining, availableOutput(hatch));
            if (amount > 0 && hatch.getBaseMetaTileEntity()
                .increaseStoredEnergyUnits(amount, false)) {
                remaining -= amount;
            }
        }
        return remaining;
    }

    private FluidStack reuseSteamProbe(FluidStack template, int amount) {
        if (steamProbeScratch != null && steamProbeScratch.isFluidEqual(template)) {
            steamProbeScratch.amount = amount;
            return steamProbeScratch;
        }
        steamProbeScratch = new FluidStack(template, amount);
        return steamProbeScratch;
    }

    private FluidStack reuseCoolantProbe(Fluid fluid, int amount) {
        if (coolantProbeScratch != null && coolantProbeScratch.getFluid() == fluid && coolantProbeScratch.tag == null) {
            coolantProbeScratch.amount = amount;
            return coolantProbeScratch;
        }
        coolantProbeScratch = new FluidStack(fluid, amount);
        return coolantProbeScratch;
    }

    private List<FluidStack> collectStoredFluids() {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        long now = base != null ? base.getTimer() : Long.MIN_VALUE;
        if (now != Long.MIN_VALUE && storedFluidsTick == now) {
            return storedFluidsScratch;
        }
        storedFluidsScratch.clear();
        for (int i = 0, n = mInputHatches.size(); i < n; i++) {
            MTEHatchInput hatch = mInputHatches.get(i);
            if (hatch == null || !hatch.isValid()) continue;
            if (hatch instanceof gregtech.api.metatileentity.implementations.MTEHatchMultiInput multi) {
                for (FluidStack f : multi.getStoredFluid()) {
                    if (f != null && f.amount > 0) storedFluidsScratch.add(f);
                }
            } else {
                FluidStack f = hatch.getFillableStack();
                if (f != null && f.amount > 0) storedFluidsScratch.add(f);
            }
        }
        if (!mDualInputHatches.isEmpty()) {
            storedFluidsScratch.addAll(GTSRHatchFluidAccess.getDualFluidIdentities(mDualInputHatches));
        }
        for (int i = 0, n = pressureInputs.size(); i < n; i++) {
            MTEHatchPressureSteamInput hatch = pressureInputs.get(i);
            if (hatch != null && hatch.isValid() && hatch.getFluid() != null && hatch.getFluid().amount > 0) {
                storedFluidsScratch.add(hatch.getFluid());
            }
        }
        storedFluidsTick = now;
        return storedFluidsScratch;
    }

    private List<FluidStack> steamInputs(SteamFuel fuel) {
        steamInputsScratch.clear();
        List<FluidStack> stored = collectStoredFluids();
        for (int i = 0, n = stored.size(); i < n; i++) {
            FluidStack fluid = stored.get(i);
            if (SteamFuel.of(fluid) != fuel) continue;
            boolean exists = false;
            for (int j = 0, m = steamInputsScratch.size(); j < m; j++) {
                if (steamInputsScratch.get(j)
                    .isFluidEqual(fluid)) {
                    exists = true;
                    break;
                }
            }
            if (!exists) steamInputsScratch.add(fluid);
        }
        return steamInputsScratch;
    }

    private List<MTEHatch> fuelSources() {
        fuelSourcesScratch.clear();
        fuelSourcesScratch.addAll(mInputHatches);
        fuelSourcesScratch.addAll(pressureInputs);
        return fuelSourcesScratch;
    }

    private int availableSteam(SteamFuel fuel, int limit) {
        if (fuel == null) return 0;
        int rawLimit = (int) steamAccount.required(fuel, limit, fuel.density());
        int available = fuel == SteamFuel.STEAM ? Math.min(rawLimit, paidSteam) : 0;
        List<FluidStack> inputs = steamInputs(fuel);
        if (!inputs.isEmpty() && available < rawLimit) {
            List<MTEHatch> sources = fuelSources();
            for (int i = 0, n = inputs.size(); i < n; i++) {
                if (available >= rawLimit) break;
                available += GTSRHatchFluidAccess.probeWorkingFluid(
                    sources,
                    mDualInputHatches,
                    reuseSteamProbe(inputs.get(i), rawLimit - available));
            }
        }
        return (int) Math.min(limit, steamAccount.available(fuel) + (long) available * fuel.density());
    }

    private SteamFuel selectSteam(long outputRoom, SteamFuel blockedCooling) {
        lastSelectedFuel = null;
        lastSelectedPlan = null;
        return HeavySteamTurbineCycle.selectFuel(mMaterialTier, paidSteam, fuel -> {
            int available = availableSteam(fuel, HeavySteamTurbineCycle.ratedSteam(mMaterialTier, fuel));
            if (available == 0) return null;
            int coolingRoom = fuel == blockedCooling ? 0 : coolantSteamRoom(fuel);
            Settlement settled = HeavySteamTurbineCycle
                .settle(mMaterialTier, fuel, turbineEfficiency, energyCredit, available, outputRoom, coolingRoom);
            if (settled != null && (settled.steam() > 0 || settled.output() > 0)) {
                lastSelectedFuel = fuel;
                lastSelectedPlan = settled;
            }
            return settled;
        });
    }

    private void consumeSteam(SteamFuel fuel, int required) {
        int remaining = required;
        if (fuel == SteamFuel.STEAM && paidSteam > 0) {
            int paid = Math.min(remaining, paidSteam);
            recordSteam(fuel, paid);
            paidSteam -= paid;
            remaining -= paid;
        }
        List<MTEHatch> sources = fuelSources();
        List<FluidStack> inputs = steamInputs(fuel);
        for (int i = 0, n = inputs.size(); i < n; i++) {
            if (remaining <= 0) break;
            long previous = steamAccount.available(fuel);
            GTSRHatchFluidAccess.payWorkingFluid(
                sources,
                mDualInputHatches,
                reuseSteamProbe(inputs.get(i), remaining),
                paid -> recordSteam(fuel, paid));
            remaining -= (int) ((steamAccount.available(fuel) - previous) / fuel.density());
        }
        storedFluidsTick = Long.MIN_VALUE;
    }

    private void recordSteam(SteamFuel fuel, int paid) {
        SteamFuel previous = steamAccount.fuel();
        if (steamAccount.credit(fuel, paid, fuel.density())) {
            if (previous == null) steamAccount.importLegacyCooling(
                (long) pendingWater * HeavySteamTurbineCycle.STEAM_PER_WATER + excessWater,
                pendingSteam);
            pendingWater = 0;
            pendingSteam = 0;
            excessWater = 0;
        }
        dirtyPending = true;
    }

    private boolean flushCoolant(SteamFuel fuel) {
        SteamFuel previous = steamAccount.fuel();
        if (previous == null && (pendingWater > 0 || pendingSteam > 0 || excessWater > 0)) {
            previous = superheated ? SteamFuel.SUPERHEATED : SteamFuel.STEAM;
        }
        if (fuel != null && previous != null && previous != fuel) return true;
        if (pendingWater == 0 && pendingSteam == 0 && steamAccount.pendingCoolant() == 0) return true;
        int waterBefore = pendingWater;
        int steamBefore = pendingSteam;
        long coolantBefore = steamAccount.pendingCoolant();
        Fluid coolant = fuel == null ? null : fuel.coolant();
        for (int i = 0, n = mOutputHatches.size(); i < n; i++) {
            MTEHatchOutput hatch = mOutputHatches.get(i);
            if (hatch == null || !hatch.isValid()) continue;
            if (pendingWater > 0)
                pendingWater -= fillCoolant(hatch, GTModHandler.getDistilledWater(pendingWater), true);
            if (pendingSteam > 0) pendingSteam -= fillCoolant(hatch, Materials.Steam.getGas(pendingSteam), true);
            if (coolant != null && steamAccount.pendingCoolant() > 0) {
                int amount = (int) Math.min(Integer.MAX_VALUE, steamAccount.pendingCoolant());
                steamAccount.takeCoolant(fillCoolant(hatch, reuseCoolantProbe(coolant, amount), true));
            }
            if (pendingWater == 0 && pendingSteam == 0 && steamAccount.pendingCoolant() == 0) break;
        }
        if (waterBefore != pendingWater || steamBefore != pendingSteam
            || coolantBefore != steamAccount.pendingCoolant()) {
            dirtyPending = true;
        }
        return pendingWater == 0 && pendingSteam == 0 && steamAccount.pendingCoolant() == 0;
    }

    private SteamFuel flushPendingBeforePayment() {
        if (pendingWater == 0 && pendingSteam == 0 && steamAccount.pendingCoolant() == 0) return null;
        SteamFuel previous = currentFuel();
        return flushCoolant(previous) ? null : previous;
    }

    private int fillCoolant(MTEHatchOutput hatch, FluidStack fluid, boolean doFill) {
        if (hatch instanceof MTEHighPressureFluidCoolingHatch high) return high.acceptCoolingFluid(fluid, doFill);
        return hatch.canStoreFluid(fluid) ? hatch.fill(ForgeDirection.UNKNOWN, fluid, doFill) : 0;
    }

    private int coolantSteamRoom(SteamFuel fuel) {
        return coolantSteamRoom(fuel, HeavySteamTurbineCycle.ratedSteam(mMaterialTier, fuel));
    }

    private int coolantSteamRoom(SteamFuel fuel, int maxSteam) {
        if (fuel == null || maxSteam <= 0) return 0;
        Fluid coolant = fuel.coolant();
        if (coolant == null) return 0;
        int required = steamAccount.predictedCoolant(fuel, maxSteam, fuel.density());
        int room = 0;
        for (int i = 0, n = mOutputHatches.size(); i < n; i++) {
            MTEHatchOutput hatch = mOutputHatches.get(i);
            if (hatch == null || !hatch.isValid()) continue;
            int remaining = required - room;
            if (remaining == 0) break;
            room += fillCoolant(hatch, reuseCoolantProbe(coolant, remaining), false);
        }
        return steamAccount.coolantWorkLimit(fuel, room, fuel.density(), maxSteam);
    }

    private Settlement settlement(SteamFuel fuel, int steam, long room) {
        return HeavySteamTurbineCycle
            .settle(mMaterialTier, fuel, turbineEfficiency, energyCredit, steam, room, coolantSteamRoom(fuel));
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        if (mMaterialTier < 1) return CheckRecipeResultRegistry.NO_FUEL_FOUND;
        // GT checks the next cycle in the very tick that just emptied a bounded input hatch.
        // Keep a successfully fueled tick continuous; the next running tick still charges real fuel.
        if (workedThisTick) {
            mEfficiencyIncrease = 0;
            mMaxProgresstime = HeavySteamTurbineCycle.TICKS_PER_SECOND;
            return CheckRecipeResultRegistry.GENERATING;
        }
        long outputRoom = outputRoom();
        if (outputRoom == 0) return ENERGY_OUTPUT_FULL;
        SteamFuel blockedCooling = flushPendingBeforePayment();
        SteamFuel type = selectSteam(outputRoom, blockedCooling);
        if (blockedCooling != null && (type == null || type == blockedCooling))
            return blockedCooling.condenses() ? WATER_OUTPUT_FULL : STEAM_OUTPUT_FULL;
        if (type == null && energyCredit < HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU)
            return CheckRecipeResultRegistry.NO_FUEL_FOUND;
        Settlement plan;
        int availableSteam;
        if (type != null && type == lastSelectedFuel && lastSelectedPlan != null) {
            plan = lastSelectedPlan;
            availableSteam = plan.steam();
        } else {
            int rated = HeavySteamTurbineCycle.ratedSteam(mMaterialTier, type);
            availableSteam = availableSteam(type, rated);
            plan = settlement(type, availableSteam, outputRoom);
        }
        if (plan.steam() == 0 && plan.output() == 0)
            return availableSteam == 0 ? CheckRecipeResultRegistry.NO_FUEL_FOUND
                : type != null && !type.condenses() ? STEAM_OUTPUT_FULL : WATER_OUTPUT_FULL;
        mEfficiencyIncrease = 0;
        mMaxProgresstime = HeavySteamTurbineCycle.TICKS_PER_SECOND;
        return CheckRecipeResultRegistry.GENERATING;
    }

    @Override
    public boolean onRunningTick(ItemStack stack) {
        if (!getBaseMetaTileEntity().isAllowedToWork()) return pauseCycle();
        long room = outputRoom();
        if (room == 0) return pauseCycle();
        SteamFuel blockedCooling = flushPendingBeforePayment();
        SteamFuel type = selectSteam(room, blockedCooling);
        if (blockedCooling != null && (type == null || type == blockedCooling)) return pauseCycle();
        Settlement plan;
        if (type != null && type == lastSelectedFuel && lastSelectedPlan != null) {
            plan = lastSelectedPlan;
        } else {
            int rated = HeavySteamTurbineCycle.ratedSteam(mMaterialTier, type);
            plan = settlement(type, availableSteam(type, rated), room);
        }
        int purchased = 0;
        if (type != null && plan.steam() > 0) {
            long before = steamAccount.available(type);
            consumeSteam(type, (int) steamAccount.required(type, plan.steam(), type.density()));
            long after = steamAccount.available(type);
            purchased = (int) ((after - before) / type.density());
            if (after < plan.steam()) {
                plan = settlement(type, (int) after, room);
            }
        }
        int consumed = plan.steam();
        if (consumed == 0 && plan.output() == 0) return pauseCycle();
        energyCredit = plan.credit();
        actualOutput = plan.output();
        actualSteam = purchased;
        effectiveEfficiency = plan.efficiency();
        mEUt = actualOutput;
        if (consumed > 0 && type != null) {
            steamAccount.spend(type, consumed, type.density());
            superheated = !type.condenses();
            workedThisTick = true;
            fullFlowThisTick = plan.fullFlow();
            flushCoolant(type);
        } else {
            flushCoolant(steamAccount.fuel());
        }

        long remaining = actualOutput;
        remaining = pushEnergyToHatches(mDynamoHatches, remaining);
        if (remaining > 0) remaining = pushEnergyToHatches(multiDynamos, remaining);
        // A refused insertion remains prepaid energy rather than disappearing.
        energyCredit += (int) remaining * HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU;
        actualOutput -= (int) remaining;
        mEUt = actualOutput;
        dirtyPending = true;
        return true;
    }

    private boolean pauseCycle() {
        mMaxProgresstime = 0;
        mProgresstime = 0;
        mEUt = 0;
        return false;
    }

    @Override
    public boolean getDefaultHasMaintenanceChecks() {
        return false;
    }

    @Override
    public int getMaxEfficiency(ItemStack stack) {
        return 20000;
    }

    @Override
    public boolean supportsPowerPanel() {
        return false;
    }

    @Override
    public String[] getInfoData() {
        return new String[] { StatCollector.translateToLocal(getLocalNameKey()),
            StatCollector.translateToLocal("gtsr.gui.heavy_turbine.actual_output") + actualOutput + " EU/t",
            StatCollector.translateToLocal("gtsr.gui.heavy_turbine.efficiency") + effectiveEfficiency + "%",
            StatCollector.translateToLocal("gtsr.gui.heavy_turbine.rotor_efficiency") + turbineEfficiency + "%" };
    }

    @Override
    public void getWailaNBTData(EntityPlayerMP player, TileEntity tile, NBTTagCompound tag, World world, int x, int y,
        int z) {
        super.getWailaNBTData(player, tile, tag, world, x, y, z);
        tag.setLong("energyUsage", -actualOutput);
    }

    private int casingIndex() {
        return OrdinarySteamMaterials.casingTexture(mMaterialTier);
    }

    @Override
    public byte getUpdateData() {
        return (byte) mMaterialTier;
    }

    @Override
    public void onValueUpdate(byte value) {
        mMaterialTier = value;
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity tile, ForgeDirection side, ForgeDirection facing, int color,
        boolean active, boolean redstone) {
        ITexture casing = Textures.BlockIcons.getCasingTextureForId(casingIndex());
        if (side != facing) return new ITexture[] { casing };
        return new ITexture[] { casing, TextureFactory.of(
            active ? Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL_ACTIVE : Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL),
            TextureFactory.builder()
                .addIcon(
                    active ? Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL_ACTIVE_GLOW
                        : Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL_GLOW)
                .extFacing()
                .glow()
                .build() };
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder()
            .addMachineType(StatCollector.translateToLocal("gt.blockmachines.gtsr.heavy.steam.turbine.new.name"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.description"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.rating"))
            .addInfo(
                StatCollector.translateToLocalFormatted(
                    "gtsr.tooltip.heavy_turbine.bronze",
                    HeavySteamTurbineCycle.BRONZE_OUTPUT_EUT))
            .addInfo(
                StatCollector.translateToLocalFormatted(
                    "gtsr.tooltip.heavy_turbine.steel",
                    HeavySteamTurbineCycle.STEEL_OUTPUT_EUT))
            .addSeparator()
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.warmup"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.startup"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.partial"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.pause"))
            .addSeparator()
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.generation"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.cooling"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.output"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.rounding"));
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.HEAVY_STEAM_TURBINE)) {
            tt.beginStructureBlock(12, 10, 8, false)
                .addStructureInfo(StatCollector.translateToLocal("gtsr.structurelib.heavy_steam_material_levels"))
                .addController(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.controller"))
                .addInputHatch(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.ports"), 1)
                .addOutputHatch(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.ports"), 1)
                .addDynamoHatch(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.ports"), 1)
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.structure_material"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.heavy_turbine.structure_required"));
        }
        return tt.toolTipFinisher();
    }

    private boolean stopAllRendering;

    @Override
    public boolean hasReviewedRotor() {
        return ControllerRevision.isNew(mName);
    }

    @Override
    public boolean rotorRenderingEnabled() {
        return !stopAllRendering;
    }

    @Override
    public void writeToStream(io.netty.buffer.ByteBuf buffer) {
        super.writeToStream(buffer);
        if (hasReviewedRotor()) buffer.writeBoolean(stopAllRendering);
    }

    @Override
    public void readFromStream(io.netty.buffer.ByteBuf buffer) {
        super.readFromStream(buffer);
        if (hasReviewedRotor()) stopAllRendering = buffer.readBoolean();
    }

    @Override
    public void onScrewdriverRightClick(ForgeDirection side, net.minecraft.entity.player.EntityPlayer aPlayer, float aX,
        float aY, float aZ, ItemStack aTool) {
        if (hasReviewedRotor() && aPlayer.isSneaking()) {
            if (!aPlayer.worldObj.isRemote) {
                stopAllRendering = !stopAllRendering;
                GTUtility
                    .sendChatTrans(aPlayer, stopAllRendering ? "GT5U.chat.rendering.off" : "GT5U.chat.rendering.on");
                getBaseMetaTileEntity().issueTileUpdate();
                getBaseMetaTileEntity().markDirty();
            }
            return;
        }
        super.onScrewdriverRightClick(side, aPlayer, aX, aY, aZ, aTool);
    }

    @Override
    public void saveNBTData(NBTTagCompound nbt) {
        super.saveNBTData(nbt);
        if (hasReviewedRotor()) nbt.setBoolean("stopAllRendering", stopAllRendering);
        nbt.setInteger("energyCredit", energyCredit);
        nbt.setTag("steamFuelAccount", steamAccount.save());
        nbt.setInteger("paidSteam", paidSteam);
        nbt.setInteger("excessWater", excessWater);
        nbt.setInteger("pendingWater", pendingWater);
        nbt.setInteger("materialTier", mMaterialTier);
        nbt.setInteger("pendingSteam", pendingSteam);
        nbt.setInteger("turbineEfficiency", turbineEfficiency);
        nbt.setInteger("workingTicks", workingTicks);
        nbt.setInteger("idleTicks", idleTicks);
        nbt.setInteger("fullFlowTicks", fullFlowTicks);
        nbt.setBoolean("superheated", superheated);
    }

    @Override
    public void loadNBTData(NBTTagCompound nbt) {
        super.loadNBTData(nbt);
        if (hasReviewedRotor()) stopAllRendering = nbt.getBoolean("stopAllRendering");
        energyCredit = nbt.getInteger("energyCredit");
        steamAccount.load(nbt.getCompoundTag("steamFuelAccount"));
        paidSteam = nbt.getInteger("paidSteam");
        excessWater = nbt.getInteger("excessWater");
        pendingWater = nbt.getInteger("pendingWater");
        mMaterialTier = nbt.getInteger("materialTier");
        pendingSteam = nbt.getInteger("pendingSteam");
        turbineEfficiency = nbt.hasKey("turbineEfficiency") ? nbt.getInteger("turbineEfficiency")
            : Math.min(100, nbt.getInteger("mEfficiency") / 100);
        workingTicks = nbt.getInteger("workingTicks");
        idleTicks = nbt.getInteger("idleTicks");
        fullFlowTicks = nbt.getInteger("fullFlowTicks");
        superheated = nbt.getBoolean("superheated");
        reloadGuard.onLoad(turbineEfficiency);
    }

    @Override
    public void stopMachine(ShutDownReason reason) {
        boolean structureIncomplete = reason == ShutDownReasonRegistry.STRUCTURE_INCOMPLETE;
        if (structureIncomplete
            && (GtsrStructureRecovery.isRecovering(this) || reloadGuard.shouldSuppressStructureStop(true))) {
            return;
        }
        reloadGuard.finish();
        super.stopMachine(reason);
    }

    @Override
    public MachineVisualState visualState() {
        return machineVisualState;
    }

    @Override
    public MachineVisualDefinition visualDefinition() {
        return MachineVisualDefinition.get("heavy_steam_turbine");
    }

    @Override
    public boolean needsClientTick() {
        return true;
    }

    @Override
    protected void incrementProgressTime() {
        super.incrementProgressTime();
        machineVisualState.advanced(getBaseMetaTileEntity().getTimer());
    }

    @Override
    public void onPostTick(IGregTechTileEntity tile, long tick) {
        workedThisTick = false;
        fullFlowThisTick = false;
        actualOutput = 0;
        actualSteam = 0;
        effectiveEfficiency = 0;
        if (tile.isServerSide() && reloadGuard.shouldRecheckStructure(mMachine, tile.isAllowedToWork(), tick)) {
            checkStructure(true, tile);
        }
        super.onPostTick(tile, tick);
        boolean recoveringStructure = tile.isServerSide() && GtsrStructureRecovery.isRecovering(this);
        if (tile.isServerSide() && !mMachine && reloadGuard.isGuarding()) {
            tile.setActive(false);
        }
        // GT has not run the loaded cycle while its existing startup structure check is pending.
        // Keep saved rotor heat and partial-second counters frozen through the check tick (zero).
        if (tile.isServerSide() && mStartUpCheck < 0) {
            int previousEfficiency = turbineEfficiency;
            if (workedThisTick) {
                idleTicks = 0;
                if (turbineEfficiency < 100) {
                    fullFlowTicks = 0;
                    if (++workingTicks == HeavySteamTurbineCycle.TICKS_PER_SECOND) {
                        turbineEfficiency = HeavySteamTurbineCycle.warmUp(
                            turbineEfficiency,
                            HeavySteamTurbineCycle.efficiencyLimit(mMaterialTier, currentFuel()),
                            false);
                        workingTicks = 0;
                    }
                } else {
                    workingTicks = 0;
                    fullFlowTicks = fullFlowThisTick ? fullFlowTicks + 1 : 0;
                    if (fullFlowTicks == HeavySteamTurbineCycle.TICKS_PER_SECOND) {
                        turbineEfficiency = HeavySteamTurbineCycle.warmUp(
                            turbineEfficiency,
                            HeavySteamTurbineCycle.efficiencyLimit(mMaterialTier, currentFuel()),
                            true);
                        fullFlowTicks = 0;
                    }
                }
            } else if (!recoveringStructure && !reloadGuard.shouldFreezeCounters(workedThisTick)) {
                fullFlowTicks = 0;
                if (turbineEfficiency > 0 && ++idleTicks == HeavySteamTurbineCycle.TICKS_PER_SECOND) {
                    turbineEfficiency = HeavySteamTurbineCycle.coolDown(turbineEfficiency);
                    idleTicks = 0;
                }
            }
            mEfficiency = effectiveEfficiency * 100;
            mEfficiencyIncrease = 0;
            if (turbineEfficiency != previousEfficiency || (dirtyPending && tick % 20 == 0)) {
                markDirty();
                dirtyPending = false;
            }
        }
        if (tile.isServerSide()) {
            reloadGuard.onTickEnd(tile.isAllowedToWork(), workedThisTick, recoveringStructure);
        }
        machineVisualState.observe(this, tick, mMachine, mProgresstime, mMaxProgresstime, true);
    }
}
