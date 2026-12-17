// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static gregtech.api.enums.HatchElement.Energy;
import static gregtech.api.enums.HatchElement.ExoticEnergy;
import static gregtech.api.enums.Textures.BlockIcons.*;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.LongSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts;
import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.Debit;
import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.FluidAmount;
import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.Input;
import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.OutputPlan;
import com.miaokatze.gtsr.common.critical.CriticalEnergyRuntime;
import com.miaokatze.gtsr.common.gui.IsotopeMachineGui;
import com.miaokatze.gtsr.common.isotope.ReactorCasings;
import com.miaokatze.gtsr.common.isotope.ReactorRecipes;
import com.miaokatze.gtsr.common.isotope.ReactorRecipes.Cycle;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRExtendedPowerMultiBlockBase;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.casing.Casings;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.ICasingTextureProvider;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.structure.error.StructureError;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTStructureUtility;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;

@IMetaTileEntity.SkipGenerateDescription
public final class MTEFluidFuelReactor extends MTEGTSRExtendedPowerMultiBlockBase<MTEFluidFuelReactor>
    implements ISurvivalConstructable, ICasingTextureProvider, MachineVisualHost {

    private static final MachineVisualDefinition VISUAL = MachineVisualDefinition
        .decorative("/assets/gtsr/isotope/motion.json");
    private final MachineVisualState visuals = new MachineVisualState();

    @Override
    public MachineVisualDefinition visualDefinition() {
        return VISUAL;
    }

    @Override
    public MachineVisualState visualState() {
        return visuals;
    }

    @Override
    public void onPostTick(IGregTechTileEntity tile, long tick) {
        super.onPostTick(tile, tick);
        visuals.observe(this, tick, mMachine, mProgresstime, Math.max(1, mMaxProgresstime), true);
    }

    private static IStructureDefinition<MTEFluidFuelReactor> structure;
    private final List<MTEHatchOutput> steam = new ArrayList<>(), spent = new ArrayList<>(),
        returned = new ArrayList<>();
    private final List<MTEHatchInput> salts = new ArrayList<>(), water = new ArrayList<>(), cold = new ArrayList<>();
    private int selection, mode, cooling, elapsed;
    private String running = "";
    private final long[] paid = new long[5];
    private boolean uncertain;

    public MTEFluidFuelReactor(int id, String name, String localized) {
        super(id, name, localized);
    }

    private MTEFluidFuelReactor(String name) {
        super(name);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity tile) {
        return new MTEFluidFuelReactor(mName);
    }

    private static String[][] shape() {
        String[][] layers = new String[56][45];
        try (var in = new BufferedReader(
            new InputStreamReader(
                MTEFluidFuelReactor.class.getResourceAsStream("/assets/gtsr/isotope/reactor.shape"),
                StandardCharsets.US_ASCII))) {
            for (String[] slice : layers) {
                for (int row = 0; row < slice.length; row++) {
                    String line = in.readLine();
                    if (line == null || line.length() != 56) throw new IllegalStateException("Invalid reactor row");
                    slice[row] = line.replace('.', ' ');
                }
            }
            if (in.readLine() != null || layers[15][43].charAt(27) != '~')
                throw new IllegalStateException("Reactor origin");
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Reactor structure", e);
        }
        return layers;
    }

    private static IStructureElement<MTEFluidFuelReactor> port(char role, int hint) {
        boolean input = role == 'I' || role == 'W' || role == 'L';
        return GTStructureUtility.buildHatchAdder(MTEFluidFuelReactor.class)
            .hatchClass(input ? MTEHatchInput.class : MTEHatchOutput.class)
            .adder((m, tile, texture) -> {
                if (input && tile.getMetaTileEntity() instanceof MTEHatchInput hatch
                    && m.addInputHatchToMachineList(tile, texture)) {
                    (role == 'I' ? m.salts : role == 'W' ? m.water : m.cold).add(hatch);
                    return true;
                }
                if (!input && tile.getMetaTileEntity() instanceof MTEHatchOutput hatch
                    && m.addOutputHatchToMachineList(tile, texture)) {
                    (role == 'V' ? m.steam : role == 'O' ? m.spent : m.returned).add(hatch);
                    return true;
                }
                return false;
            })
            .casingIndex(Casings.StableTitaniumMachineCasing.textureId)
            .hint(hint)
            .exclusive()
            .build();
    }

    @Override
    public IStructureDefinition<MTEFluidFuelReactor> getStructureDefinition() {
        if (structure == null) {
            var b = StructureDefinition.<MTEFluidFuelReactor>builder()
                .addShape(mName, shape())
                .addElement('T', ofBlock(GameRegistry.findBlock("chisel", "tyrian"), 14))
                .addElement('G', ofBlock(GameRegistry.findBlock("bartworks", "BW_TieredGlass"), 2))
                .addElement('C', Casings.StableTitaniumMachineCasing.asElement())
                .addElement('D', Casings.TitaniumPipeCasing.asElement())
                .addElement('F', GTStructureUtility.ofFrame(Materials.Titanium))
                .addElement('S', ofBlock(ReactorCasings.block, 0))
                .addElement('K', ofBlock(ReactorCasings.block, 1))
                .addElement('A', ofBlock(ReactorCasings.block, 2))
                .addElement(
                    'E',
                    GTStructureUtility.buildHatchAdder(MTEFluidFuelReactor.class)
                        .atLeast(Energy.or(ExoticEnergy))
                        .casingIndex(Casings.StableTitaniumMachineCasing.textureId)
                        .hint(1)
                        .exclusive()
                        .build());
            String ports = "IWLORV";
            for (int i = 0; i < ports.length(); i++) b.addElement(ports.charAt(i), port(ports.charAt(i), i + 2));
            structure = b.build();
        }
        return structure;
    }

    @Override
    public void checkMachine(IGregTechTileEntity tile, ItemStack stack, List<StructureError> errors) {
        salts.clear();
        water.clear();
        cold.clear();
        steam.clear();
        returned.clear();
        spent.clear();
        if (!checkPiece(mName, 27, 43, 15, errors)) return;
        checkExoticAndNormalEnergyHatches(errors);
        checkHasInputHatch(errors);
        checkHasOutputHatch(errors);
    }

    @Override
    public boolean getDefaultHasMaintenanceChecks() {
        return false;
    }

    @Override
    public void construct(ItemStack stack, boolean hints) {
        buildPiece(mName, stack, hints, 27, 43, 15);
    }

    @Override
    public int survivalConstruct(ItemStack stack, int budget, ISurvivalBuildEnvironment env) {
        return mMachine ? -1 : survivalBuildPiece(mName, stack, 27, 43, 15, budget, env, false, true);
    }

    @Override
    public ITexture getCasingTexture() {
        return Casings.StableTitaniumMachineCasing.getCasingTexture();
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity tile, ForgeDirection side, ForgeDirection facing, int color,
        boolean active, boolean redstone) {
        return Textures.BlockIcons.createTextureWithCasing(
            this,
            side,
            facing,
            active,
            OVERLAY_FRONT_ASSEMBLY_LINE,
            OVERLAY_FRONT_ASSEMBLY_LINE_GLOW,
            OVERLAY_FRONT_ASSEMBLY_LINE_ACTIVE,
            OVERLAY_FRONT_ASSEMBLY_LINE_ACTIVE_GLOW);
    }

    @Override
    public RecipeMap<?> getRecipeMap() {
        return ReactorRecipes.MAP;
    }

    private static List<Input> snapshot(List<MTEHatchInput> ports) {
        return CriticalEnergyPorts.snapshot(ports, Collections.emptyList());
    }

    private static boolean enough(List<Input> inventory, FluidStack fluid, long units) {
        return CriticalEnergyPorts.total(inventory, fluid)
            .compareTo(BigInteger.valueOf(units)) >= 0;
    }

    public int steamSelection() {
        return selection;
    }

    public void selectSteam(long value) {
        if (value < 0 || value >= 12 || selection == value) return;
        selection = (int) value;
        markDirty();
    }

    public int currentSteam() {
        Cycle cycle = ReactorRecipes.CYCLES.get(running);
        return cycle == null ? -1 : mode + (cycle.boosted ? 6 : 0);
    }

    public long steamRate() {
        Cycle cycle = ReactorRecipes.CYCLES.get(running);
        return cycle == null || mMaxProgresstime == 0 ? 0L : cycle.rate(mode, cooling);
    }

    public int currentCoolant() {
        return running.isEmpty() ? -1 : cooling;
    }

    private Cycle select() {
        List<Input> fuel = snapshot(salts);
        if (fuel.isEmpty()) return null;
        List<Input> media = snapshot(cold);
        if (media.isEmpty()) return null;
        for (Cycle c : ReactorRecipes.CYCLES.values()) {
            if (c.boosted != (selection >= 6) || getMaxInputEu() < c.recipe.mEUt) continue;
            if (!Arrays.stream(c.recipe.mFluidInputs)
                .allMatch(f -> enough(fuel, f, f.amount))) continue;
            mode = selection % 6;
            for (int i = 4; i >= 0; i--) {
                if (!enough(
                    media,
                    ReactorRecipes.coolant(i)
                        .cold(),
                    Math.max(1, c.portion(c.cooling(mode, i), 0)))) continue;
                cooling = i;
                return c;
            }
        }
        return null;
    }

    private static OutputPlan output(List<MTEHatchOutput> hatches, FluidStack fluid, long volume) {
        return CriticalEnergyPorts
            .fluidOutputs(hatches, Collections.singletonList(new FluidAmount(fluid, BigInteger.valueOf(volume))));
    }

    private boolean charge(List<Debit> charges, List<Input> inputs, FluidStack fluid, long amount, int index) {
        long due = amount - paid[index];
        if (due < 0 || !enough(inputs, fluid, due)) return false;
        if (due > 0) charges.addAll(CriticalEnergyPorts.take(inputs, fluid, BigInteger.valueOf(due)));
        return true;
    }

    // Funding, output-space checks, confirmed extraction and commit are synchronous on the server thread.
    // A partial input payment remains attached to this tick across a shortage or save/reload.
    private boolean step(Cycle cycle) {
        var recipe = cycle.recipe;
        long usage = cycle.portion(cycle.cooling(mode, cooling), elapsed);
        long distilled = cycle.portion(cycle.water(mode, cooling), elapsed);
        var medium = ReactorRecipes.coolant(cooling);
        var debits = new ArrayList<Debit>();
        if (elapsed == 0) {
            var inputs = snapshot(salts);
            for (int i = 0; i < recipe.mFluidInputs.length; i++) {
                var need = recipe.mFluidInputs[i];
                if (!charge(debits, inputs, need, need.amount, i)) return false;
            }
        }
        if (!charge(debits, snapshot(water), GTModHandler.getDistilledWater(1), distilled, 3)
            || !charge(debits, snapshot(cold), medium.cold(), usage, 4)) return false;

        boolean last = elapsed + 1 == recipe.mDuration;
        OutputPlan waste = null;
        if (elapsed == 0 || last) {
            List<FluidAmount> outputs = new ArrayList<>();
            for (FluidStack f : recipe.mFluidOutputs) outputs.add(new FluidAmount(f, BigInteger.valueOf(f.amount)));
            waste = CriticalEnergyPorts.fluidOutputs(spent, outputs);
            if (waste == null) return false;
        }
        OutputPlan back = output(returned, medium.warm(), usage);
        if (back == null) return false;
        OutputPlan vapor = output(steam, CriticalEnergyRuntime.steam(mode), cycle.rate(mode, cooling));
        if (vapor == null || !CriticalEnergyPorts.canDebit(debits) || !drainEnergyInput(recipe.mEUt)) return false;
        running = cycle.id;
        var result = CriticalEnergyPorts.debitConfirmed(debits, (debit, amount) -> {
            if (water.contains(debit.source.hatch)) paid[3] += amount;
            else if (cold.contains(debit.source.hatch)) paid[4] += amount;
            else {
                for (int i = 0; i < recipe.mFluidInputs.length; i++) {
                    if (debit.source.fluid.isFluidEqual(recipe.mFluidInputs[i])) {
                        paid[i] += amount;
                        return;
                    }
                }
                throw new IllegalStateException(cycle.id);
            }
        });
        uncertain = result.uncertain;
        markDirty();
        if (!result.complete) return false;
        uncertain = true;
        vapor.commit();
        back.commit();
        if (last) waste.commit();
        Arrays.fill(paid, 0L);
        if (last) {
            elapsed = 0;
            running = "";
        } else elapsed++;
        uncertain = false;
        return true;
    }

    @Override
    protected void runMachine(IGregTechTileEntity tile, long tick) {
        if (mMaxProgresstime == 0 && tick % 20 != 0) return;
        Cycle cycle = null;
        if (!uncertain && tile.isAllowedToWork()) {
            cycle = running.isEmpty() ? select() : ReactorRecipes.CYCLES.get(running);
        }
        if (cycle == null || elapsed >= cycle.recipe.mDuration || getMaxInputEu() < cycle.recipe.mEUt || !step(cycle)) {
            mMaxProgresstime = 0;
            lEUt = 0;
            return;
        }
        mEfficiency = 10000;
        visuals.advanced(tick);
        lEUt = -cycle.recipe.mEUt;
        mMaxProgresstime = cycle.recipe.mDuration;
        mProgresstime = elapsed;
    }

    @Override
    public void saveNBTData(NBTTagCompound tag) {
        super.saveNBTData(tag);
        tag.setInteger("reactorSelection", selection);
        tag.setInteger("steamType", mode);
        tag.setInteger("coolingType", cooling);
        tag.setString("fuelCycle", running);
        tag.setInteger("fuelElapsed", elapsed);
        tag.setBoolean("uncertainDebit", uncertain);
        for (int i = 0; i < paid.length; i++) tag.setLong("paid" + i, paid[i]);
    }

    @Override
    public void loadNBTData(NBTTagCompound tag) {
        super.loadNBTData(tag);
        selection = Math.floorMod(tag.getInteger("reactorSelection"), 12);
        mode = tag.getInteger("steamType");
        cooling = tag.getInteger("coolingType");
        running = tag.getString("fuelCycle");
        elapsed = tag.getInteger("fuelElapsed");
        uncertain = tag.getBoolean("uncertainDebit") || mode < 0
            || mode >= 6
            || cooling < 0
            || cooling >= 5
            || elapsed < 0
            || (elapsed != 0 && running.isEmpty());
        for (int i = 0; i < paid.length; i++) paid[i] = tag.getLong("paid" + i);
    }

    @Override
    protected MTEMultiBlockBaseGui<?> getGui() {
        return new IsotopeMachineGui<MTEFluidFuelReactor>(this) {

            @Override
            protected Flow settings(PanelSyncManager sync) {
                var list = Flow.row();
                var modeValue = new IntSyncValue(() -> multiblock.selection);
                sync.syncValue("steamChoice", modeValue);
                list.child(
                    new TextFieldWidget().setNumbersLong(() -> 0L, () -> 11L)
                        .value(new LongSyncValue(multiblock::steamSelection, multiblock::selectSteam).allowC2S())
                        .size(38, 14)
                        .setDefaultNumber(0));
                list.child(
                    label(
                        IKey.dynamic(
                            () -> CriticalEnergyRuntime.steam(modeValue.getIntValue() % 6)
                                .getLocalizedName() + (modeValue.getIntValue() >= 6 ? " ×5" : " ×1"))));
                return list;
            }
        };
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        return new MultiblockTooltipBuilder()
            .addMachineType(StatCollector.translateToLocal("gtsr.recipe.fluid_reactor"))
            .addInfo(StatCollector.translateToLocal("gtsr.reactor.mode"))
            .addInfo(StatCollector.translateToLocal("gtsr.reactor.media"))
            .beginStructureBlock(56, 45, 56, false)
            .addEnergyHatch("1", "", 1)
            .addInputHatch("1", StatCollector.translateToLocal("gtsr.reactor.feed"), 2)
            .addInputHatch("1", StatCollector.translateToLocal("gtsr.reactor.water"), 3)
            .addInputHatch("1", StatCollector.translateToLocal("gtsr.reactor.cold"), 4)
            .addOutputHatch("1", StatCollector.translateToLocal("gtsr.reactor.spent"), 5)
            .addOutputHatch("1", StatCollector.translateToLocal("gtsr.reactor.warm"), 6)
            .addOutputHatch("32", StatCollector.translateToLocal("gtsr.reactor.steam"), 7)
            .toolTipFinisher();
    }
}
