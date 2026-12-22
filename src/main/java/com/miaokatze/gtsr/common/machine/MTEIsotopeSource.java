// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static gregtech.api.enums.HatchElement.*;
import static gregtech.api.enums.Textures.BlockIcons.*;

import java.util.EnumMap;
import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.miaokatze.gtsr.common.gui.IsotopeMachineGui;
import com.miaokatze.gtsr.common.isotope.Beam;
import com.miaokatze.gtsr.common.isotope.IsotopeRecipes;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRExtendedPowerMultiBlockBase;
import com.miaokatze.gtsr.common.machine.base.MTESingularityModeMachineBase;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.casing.Casings;
import gregtech.api.enums.HeatingCoilLevel;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.ICasingTextureProvider;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.logic.ProcessingLogic;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.structure.error.StructureError;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTStructureUtility;
import gregtech.api.util.GTUtility;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.api.util.OverclockCalculator;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;

@IMetaTileEntity.SkipGenerateDescription
public final class MTEIsotopeSource extends MTEGTSRExtendedPowerMultiBlockBase<MTEIsotopeSource>
    implements ISurvivalConstructable, ICasingTextureProvider, MachineVisualHost {

    private static final MachineVisualDefinition VISUAL = MachineVisualDefinition
        .effects("isotope_source", -5, -1, -1, 5, 8, 9);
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
        if (!tile.isServerSide()) return;
        byte next = (byte) (!mMachine || expires <= now() ? 0 : critical ? 2 : 1);
        if (next != sourceVisual) {
            sourceVisual = next;
            tile.issueTextureUpdate();
        }
    }

    private byte sourceVisual;

    @Override
    public byte getUpdateData() {
        return sourceVisual;
    }

    @Override
    public void onValueUpdate(byte value) {
        sourceVisual = value;
    }

    private static final EnumMap<Beam, IStructureDefinition<MTEIsotopeSource>> STRUCTURES = new EnumMap<>(Beam.class);
    private final Beam beam;
    private HeatingCoilLevel coil;
    private int selected, hatchTier, batchEnergy;
    private int batchSupply, consumedSupply;
    private long expires;
    private boolean critical, waitingForSupply;

    public MTEIsotopeSource(int id, String name, String localized) {
        this(id, name, localized, false);
    }

    public MTEIsotopeSource(int id, String name, String localized, boolean proton) {
        super(id, name, localized);
        beam = proton ? Beam.PROTON : Beam.NEUTRON;
        selected = proton ? 20 : 100;
    }

    private MTEIsotopeSource(String name, Beam beam) {
        super(name);
        this.beam = beam;
        selected = isProton() ? 20 : 100;
    }

    public boolean isProton() {
        return beam == Beam.PROTON;
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity tile) {
        return new MTEIsotopeSource(mName, beam);
    }

    // South-facing workbench cells in StructureLib ABC order, front to back.
    private static final String[][] NEUTRON_SHAPE = {
        { "         ", "         ", "         ", "         ", "         ", "   C~C   ", "   CCC   " },
        { "         ", "         ", "         ", "         ", " HHC CHH ", " CCCCCCC ", " CCCCCCC " },
        { " C     C ", " F     F ", " F     F ", " FC   CF ", " CC   CC ", " CCCCCCC ", " CCCCCCC " },
        { " CC   CC ", "CFC   CFC", "CF     FC", "CFC   CFC", "CCC C CCC", "CCCWWWCCC", "CCCCCCCCC" },
        { "CCCC CCCC", "WWC   CWW", "WW     WW", "WW     WW", "CCCCCCCCC", "CCCWWWCCC", "CCCCCCCCC" },
        { " CCC CCC ", "CFC   CFC", "CF     FC", "CFC   CFC", "CCC C CCC", "CCCWWWCCC", "CCCCCCCCC" },
        { " C     C ", " FC   CF ", " F     F ", " FC   CF ", " CC   CC ", " CCCCCCC ", " CCCCCCC " },
        { "         ", "  CCCCC  ", "  F   F  ", "  F   F  ", " CCCCCCC ", " CCCCCCC ", " CCCCCCC " },
        { "         ", "         ", "         ", "   FFF   ", "   CCC   ", "   CCC   ", "   CCC   " } };

    private static final String[][] PROTON_SHAPE = {
        { "         ", "         ", "         ", "         ", "         ", " C     C ", " HH   HH ", " CCC~CCC ",
            "TTCCCCCTT" },
        { "    T    ", " C  TCCC ", " CC   CC ", " C    FC ", " C    FC ", "CC    FCC", "CCC   CCC", "CCCCCCCCC",
            "TTCCCCCTT" },
        { "  C CCC  ", " CCCTCC  ", " CWWWWWC ", " F       ", " F       ", " F       ", "CCWWWWWC ", "CCCCCCCCC",
            "CCCCCCCCC" },
        { "  CCCC   ", " CC   C  ", "  W   W  ", "         ", "         ", "         ", "  W   W  ", "CCCCCCCCC",
            "CCCCCCCCC" },
        { " TCC CCT ", " TT   TT ", "  W   W  ", "         ", "         ", "         ", "  W   W  ", "CCCCCCCCC",
            "CCCCCCCCC" },
        { "   CCCC  ", "  C   CC ", "  W   W  ", "         ", "         ", "         ", "  W   W  ", "CCCCCCCCC",
            "CCCCCCCCC" },
        { "  CCC C  ", "  CCTCCC ", " CWWWWWC ", "       F ", "       F ", "       F ", " CWWWWWCC", "CCCCCCCCC",
            "CCCCCCCCC" },
        { "    T    ", " CCCT  C ", " CC   CC ", " CF    C ", " CF    C ", "CCF    CC", "CCC   CCC", "CCCCCCCCC",
            "TTCCCCCTT" },
        { "         ", "         ", "         ", "         ", "         ", " C     C ", " CC    C ", " CCCCCCC ",
            "TTCCCCCTT" } };

    private int top() {
        return isProton() ? 7 : 5;
    }

    private Casings casing() {
        return isProton() ? Casings.StableTitaniumMachineCasing : Casings.CleanStainlessSteelMachineCasing;
    }

    @Override
    public IStructureDefinition<MTEIsotopeSource> getStructureDefinition() {
        return STRUCTURES.computeIfAbsent(beam, ignored -> {
            var casing = casing();
            var builder = StructureDefinition.<MTEIsotopeSource>builder()
                .addShape(mName, isProton() ? PROTON_SHAPE : NEUTRON_SHAPE)
                .addElement('H', ofBlock(GameRegistry.findBlock("chisel", "factoryblock"), 6))
                .addElement('F', GTStructureUtility.ofFrame(isProton() ? Materials.Titanium : Materials.StainlessSteel))
                .addElement('W', GTStructureUtility.ofCoil((m, l) -> { m.coil = l; }, m -> m.coil))
                .addElement(
                    'C',
                    GTStructureUtility.buildHatchAdder(MTEIsotopeSource.class)
                        .atLeast(InputBus, OutputBus, InputHatch, OutputHatch, Energy.or(ExoticEnergy), Maintenance)
                        .casingIndex(casing.textureId)
                        .hint(1)
                        .buildAndChain(casing.asElement()));
            if (isProton()) builder.addElement('T', ofBlock(GameRegistry.findBlock("chisel", "tyrian"), 14));
            return builder.build();
        });
    }

    @Override
    public void checkMachine(IGregTechTileEntity tile, ItemStack stack, List<StructureError> errors) {
        coil = null;
        hatchTier = 0;
        if (!checkPiece(mName, 4, top(), 0, errors)) return;
        checkHasMaintenanceHatch(errors);
        checkExoticAndNormalEnergyHatches(errors);
        checkHasInputBus(errors);
        checkHasInputHatch(errors);
        checkHasOutputBus(errors);
        checkHasOutputHatch(errors);
        for (var hatch : getExoticAndNormalEnergyHatchList()) {
            hatchTier = Math.max(
                hatchTier,
                GTUtility.getTier(
                    hatch.getBaseMetaTileEntity()
                        .getInputVoltage()));
        }
    }

    @Override
    public boolean getDefaultHasMaintenanceChecks() {
        return true;
    }

    @Override
    public void construct(ItemStack stack, boolean hints) {
        buildPiece(mName, stack, hints, 4, top(), 0);
    }

    @Override
    public int survivalConstruct(ItemStack stack, int budget, ISurvivalBuildEnvironment env) {
        return mMachine ? -1 : survivalBuildPiece(mName, stack, 4, top(), 0, budget, env, false, true);
    }

    @Override
    public ITexture getCasingTexture() {
        return casing().getCasingTexture();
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
        return isProton() ? IsotopeRecipes.PROTON : IsotopeRecipes.ACTIVATION;
    }

    public int level() {
        return coil == null ? 1 : Math.min(14, Math.max(1, coil.getTier() + 1));
    }

    private long now() {
        return getBaseMetaTileEntity().getWorld()
            .getTotalWorldTime();
    }

    private int ceiling(boolean enhanced) {
        return beam.ceiling(hatchTier, enhanced);
    }

    public int limit() {
        return ceiling(critical && expires > now());
    }

    public int sourceSeconds() {
        return (int) Math.max(0, (expires - now() + 19) / 20);
    }

    public boolean criticalSource() {
        return critical && expires > now();
    }

    public boolean waitingForSupply() {
        return waitingForSupply && mMaxProgresstime > 0;
    }

    public int selectedEnergy() {
        return selected;
    }

    public void selectEnergy(long value) {
        if (value < beam.minimum || value > beam.maximum() || selected == value) return;
        selected = (int) value;
        markDirty();
    }

    private int processingLimit;

    public int tuningLimit() {
        return !mMachine ? 0 : expires > now() ? limit() : ceiling(true);
    }

    public int workingEnergy() {
        return mMaxProgresstime > 0 ? batchEnergy : selected;
    }

    private boolean canSupply() {
        return mMachine && getBaseMetaTileEntity().isAllowedToWork()
            && !GtsrStructureRecovery.isUnknownStructurePause(this);
    }

    private ItemStack candidate(int energy, boolean enhanced) {
        if (energy > ceiling(enhanced)) return null;
        for (var bus : GTUtility.validMTEList(mInputBusses)) {
            for (int slot = 0; slot < bus.getSizeInventory(); slot++) {
                ItemStack stack = bus.getStackInSlot(slot);
                if (IsotopeRecipes.isSource(stack, enhanced)) return stack.copy();
            }
        }
        return null;
    }

    private boolean ignite(ItemStack stack) {
        if (stack == null || !MTESingularityModeMachineBase.consumeSingularity(mInputBusses, 1, stack)) return false;
        critical = IsotopeRecipes.isSource(stack, true);
        expires = now() + 4000;
        markDirty();
        return true;
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        if (!canSupply()) return CheckRecipeResultRegistry.NO_RECIPE;
        ItemStack pending = null;
        processingLimit = limit();
        if (expires <= now()) {
            pending = candidate(selected, true);
            if (pending == null) pending = candidate(selected, false);
            if (pending == null) return CheckRecipeResultRegistry.NO_RECIPE;
            processingLimit = ceiling(IsotopeRecipes.isSource(pending, true));
        }
        if (selected > processingLimit) return CheckRecipeResultRegistry.NO_RECIPE;
        // Machine-wide supply rate (mB/s) does not scale with parallel count.
        // Require at least 1 second of supply before starting so an empty hatch never commits a batch.
        int minSupply = beam.ratePerSecond(selected);
        var medium = beam.supply(selected, minSupply);
        long available = 0;
        for (var fluid : getStoredFluids()) {
            if (medium.isFluidEqual(fluid)) available += fluid.amount;
        }
        if (available < minSupply) return CheckRecipeResultRegistry.NO_RECIPE;
        CheckRecipeResult result = super.checkProcessing();
        if (result.wasSuccessful()) {
            batchEnergy = selected;
            batchSupply = beam.batchVolume(selected, mMaxProgresstime);
            consumedSupply = 0;
            waitingForSupply = false;
            // GT owns the committed inputs and rolled outputs. If AE declined, runMachine holds them until paid.
            if (pending != null) ignite(pending);
        }
        return result;
    }

    @Override
    protected void runMachine(IGregTechTileEntity tile, long tick) {
        // Hold an already paid batch in place. Never reroll its chance outputs on renewal.
        if (mMaxProgresstime > 0 && !canSupply()) return;
        if (waitingForSupply() && tick % 20 != 0) return;
        if (mMaxProgresstime > 0 && (expires <= now() || batchEnergy > limit())) {
            if (expires > now() || tick % 20 != 0) return;
            int remaining = batchSupply - consumedSupply;
            if (remaining > 0 && !depleteInput(beam.supply(batchEnergy, remaining), true)) {
                waitingForSupply = true;
                return;
            }
            startRecipeProcessing();
            try {
                if (!ignite(candidate(batchEnergy, critical)) && !ignite(candidate(batchEnergy, !critical))) return;
            } finally {
                endRecipeProcessing();
            }
        }
        super.runMachine(tile, tick);
    }

    @Override
    public boolean onRunningTick(ItemStack stack) {
        // The real hatch drain can fall short (including an ME network going offline).
        // Record even a partial payment, and resume the same rolled batch on refill.
        int due = Beam.due(batchSupply, mProgresstime + 1, mMaxProgresstime);
        if (due > consumedSupply) {
            int taken = depleteInputQuantity(beam.supply(batchEnergy, due - consumedSupply), false);
            if (taken > 0) {
                consumedSupply += taken;
                markDirty();
            }
            if (consumedSupply < due) {
                waitingForSupply = true;
                return false;
            }
        }
        waitingForSupply = false;
        return super.onRunningTick(stack);
    }

    @Override
    protected ProcessingLogic createProcessingLogic() {
        // GT invokes this from its constructor, before this instance has a beam.
        return activationLogic(() -> beam, () -> selected, this::level, () -> processingLimit);
    }

    static ProcessingLogic activationLogic(Supplier<Beam> beam, IntSupplier energy, IntSupplier coil, IntSupplier cap) {
        return new ProcessingLogic() {

            @Override
            protected CheckRecipeResult validateRecipe(GTRecipe recipe) {
                int range = IsotopeRecipes.range(recipe);
                int selected = energy.getAsInt();
                if (selected < range % 10000 || selected > range / 10000) return CheckRecipeResultRegistry.NO_RECIPE;
                int lane = beam.get()
                    .power(selected, cap.getAsInt(), coil.getAsInt());
                // GT rounds up again after multiplying the ratio by base EU/t and parallel count.
                euModifier = Math.nextDown((double) lane / recipe.mEUt);
                return CheckRecipeResultRegistry.SUCCESSFUL;
            }

            @Override
            protected OverclockCalculator createOverclockCalculator(GTRecipe recipe) {
                return super.createOverclockCalculator(recipe).setNoOverclock(true);
            }
        }.noRecipeCaching()
            .setMaxParallelSupplier(() -> coil.getAsInt() * 8)
            .setSpeedBonusSupplier(() -> (21 - coil.getAsInt()) / 20d);
    }

    @Override
    protected void setProcessingLogicPower(ProcessingLogic logic) {
        logic.setAvailableVoltage(getMaxInputEu())
            .setAvailableAmperage(1)
            .setAmperageOC(false);
    }

    @Override
    public boolean supportsVoidProtection() {
        return true;
    }

    @Override
    protected MTEMultiBlockBaseGui<?> getGui() {
        return new IsotopeMachineGui<MTEIsotopeSource>(this) {

            @Override
            protected Flow settings(PanelSyncManager sync) {
                var list = Flow.row();
                var upper = new IntSyncValue(multiblock::limit);
                var seconds = new IntSyncValue(multiblock::sourceSeconds);
                sync.syncValue("limit", upper);
                sync.syncValue("sourceTime", seconds);
                var energy = new IntSyncValue(multiblock::workingEnergy);
                sync.syncValue("energy", energy);
                list.child(
                    label(
                        IKey.dynamic(
                            () -> energy.getIntValue() + " MeV   "
                                + (upper.getIntValue() < beam.minimum ? "—" : beam.minimum + "–" + upper.getIntValue())
                                + "   •   "
                                + seconds.getIntValue()
                                + " s")));
                return list;
            }
        };
    }

    @Override
    public void saveNBTData(NBTTagCompound tag) {
        super.saveNBTData(tag);
        tag.setInteger("sourceMeV", selected);
        tag.setInteger("batchMeV", batchEnergy);
        tag.setInteger("batchSupply", batchSupply);
        tag.setInteger("consumedSupply", consumedSupply);
        tag.setBoolean("sourceCritical", critical);
        tag.setLong("sourceExpiry", expires);
    }

    @Override
    public void loadNBTData(NBTTagCompound tag) {
        super.loadNBTData(tag);
        if (tag.hasKey("sourceMeV"))
            selected = Math.max(beam.minimum, Math.min(beam.maximum(), tag.getInteger("sourceMeV")));
        batchEnergy = tag.getInteger("batchMeV");
        // Pre-supply worlds have already paid the full old recipe cost.
        batchSupply = tag.getInteger("batchSupply");
        consumedSupply = tag.getInteger("consumedSupply");
        critical = tag.getBoolean("sourceCritical");
        expires = tag.getLong("sourceExpiry");
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        String casing = casing().getLocalizedName();
        return new MultiblockTooltipBuilder()
            .addMachineType(
                StatCollector.translateToLocal(isProton() ? "gtsr.recipe.protonsource" : "gtsr.recipe.activation"))
            .addInfo(StatCollector.translateToLocal("gtsr.source.supply"))
            .addInfo(StatCollector.translateToLocal("gtsr.source.coil"))
            .addInfo(StatCollector.translateToLocal("gtsr.source.medium"))
            .beginStructureBlock(9, top() + 2, 9, false)
            .addCasing(
                isProton() ? "238" : "210",
                StatCollector.translateToLocalFormatted("gtsr.source.casing_slots", casing),
                false)
            .addMaintenanceHatch("1+", casing, 1)
            .addEnergyHatch("1+", casing, 1)
            .addInputBus("1+", casing, 1)
            .addInputHatch("1+", casing, 1)
            .addOutputBus("1+", casing, 1)
            .addOutputHatch("1+", casing, 1)
            .toolTipFinisher();
    }
}
