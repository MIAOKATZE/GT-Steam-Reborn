// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static gregtech.api.enums.HatchElement.*;
import static gregtech.api.enums.Textures.BlockIcons.*;

import java.util.List;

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
import com.miaokatze.gtsr.common.isotope.ActivationPower;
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
import gregtech.api.util.GTRecipeConstants;
import gregtech.api.util.GTStructureUtility;
import gregtech.api.util.GTUtility;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.api.util.OverclockCalculator;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;

@IMetaTileEntity.SkipGenerateDescription
public final class MTEIsotopeSource extends MTEGTSRExtendedPowerMultiBlockBase<MTEIsotopeSource>
    implements ISurvivalConstructable, ICasingTextureProvider, MachineVisualHost {

    private static final MachineVisualDefinition VISUAL = MachineVisualDefinition
        .effects("isotope_source", -5, -1, -1, 5, 7, 9);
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

    private static IStructureDefinition<MTEIsotopeSource> structure;
    private HeatingCoilLevel coil;
    private int selected = 100, hatchTier, batchEnergy;
    private long expires;
    private boolean critical;

    public MTEIsotopeSource(int id, String name, String localized) {
        super(id, name, localized);
    }

    private MTEIsotopeSource(String name) {
        super(name);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity tile) {
        return new MTEIsotopeSource(mName);
    }

    @Override
    public IStructureDefinition<MTEIsotopeSource> getStructureDefinition() {
        if (structure == null) {
            var casing = Casings.CleanStainlessSteelMachineCasing;
            structure = StructureDefinition.<MTEIsotopeSource>builder()
                .addShape(
                    mName,
                    new String[][] {
                        { "         ", "         ", "         ", "         ", "         ", "   C~C   ", "   TTT   " },
                        { "         ", "         ", "         ", "         ", "  CC CC  ", " CCCCCCC ", "  T T T  " },
                        { " T     T ", " F     F ", " F     F ", " F     F ", " T     T ", " CCCCCCC ", " TCCCCCT " },
                        { " CC   CC ", "CF     FC", "CF     FC", "CF     FC", " CC T CC ", "CCCWWWCCC", "T CCCCC T" },
                        { " CC   CC ", "WW     WW", "WW     WW", "WW     WW", "CCCTTTCCC", "CCCWWWCCC", "TTCCCCCTT" },
                        { " CC   CC ", "CF     FC", "CF     FC", "CF     FC", " CC T CC ", "CCCWWWCCC", "T CCCCC T" },
                        { " T     T ", " F     F ", " F     F ", " F     F ", " T     T ", " CCCCCCC ", " TCCCCCT " },
                        { "         ", "         ", "         ", "         ", "  CCCCC  ", " CCCCCCC ", "  T T T  " },
                        { "         ", "         ", "   CCC   ", "   CCC   ", "   CCC   ", "   CCC   ", "   TTT   " } })
                .addElement('T', ofBlock(GameRegistry.findBlock("chisel", "tyrian"), 14))
                .addElement('F', GTStructureUtility.ofFrame(Materials.StainlessSteel))
                .addElement('W', GTStructureUtility.ofCoil((m, l) -> { m.coil = l; }, m -> m.coil))
                .addElement(
                    'C',
                    GTStructureUtility.buildHatchAdder(MTEIsotopeSource.class)
                        .atLeast(InputBus, OutputBus, InputHatch, OutputHatch, Energy.or(ExoticEnergy))
                        .casingIndex(casing.textureId)
                        .hint(1)
                        .buildAndChain(casing.asElement()))
                .build();
        }
        return structure;
    }

    @Override
    public void checkMachine(IGregTechTileEntity tile, ItemStack stack, List<StructureError> errors) {
        coil = null;
        hatchTier = 0;
        if (!checkPiece(mName, 4, 5, 0, errors)) return;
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
        return false;
    }

    @Override
    public void construct(ItemStack stack, boolean hints) {
        buildPiece(mName, stack, hints, 4, 5, 0);
    }

    @Override
    public int survivalConstruct(ItemStack stack, int budget, ISurvivalBuildEnvironment env) {
        return mMachine ? -1 : survivalBuildPiece(mName, stack, 4, 5, 0, budget, env, false, true);
    }

    @Override
    public ITexture getCasingTexture() {
        return Casings.CleanStainlessSteelMachineCasing.getCasingTexture();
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
        return IsotopeRecipes.ACTIVATION;
    }

    public int level() {
        return coil == null ? 1 : Math.min(14, Math.max(1, coil.getTier() + 1));
    }

    private long now() {
        return getBaseMetaTileEntity().getWorld()
            .getTotalWorldTime();
    }

    private int ceiling(boolean enhanced) {
        return hatchTier < 3 ? 0 : Math.min(1200, (hatchTier - 2 + (enhanced ? 1 : 0)) * 200);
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

    public int selectedEnergy() {
        return selected;
    }

    public void selectEnergy(long value) {
        if (value < 30 || value > 1200 || selected == value) return;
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
        CheckRecipeResult result = super.checkProcessing();
        if (result.wasSuccessful()) {
            batchEnergy = selected;
            // GT owns the committed inputs and rolled outputs. If AE declined, runMachine holds them until paid.
            if (pending != null) ignite(pending);
        }
        return result;
    }

    @Override
    protected void runMachine(IGregTechTileEntity tile, long tick) {
        // Hold an already paid batch in place. Never reroll its chance outputs on renewal.
        if (mMaxProgresstime > 0 && !canSupply()) return;
        if (mMaxProgresstime > 0 && (expires <= now() || batchEnergy > limit())) {
            if (expires > now() || tick % 20 != 0) return;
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
    protected ProcessingLogic createProcessingLogic() {
        return activationLogic(() -> selected, this::level, () -> processingLimit);
    }

    static ProcessingLogic activationLogic(java.util.function.IntSupplier energy, java.util.function.IntSupplier coil,
        java.util.function.IntSupplier cap) {
        return new ProcessingLogic() {

            @Override
            protected CheckRecipeResult validateRecipe(GTRecipe recipe) {
                int range = recipe.getMetadataOrDefault(GTRecipeConstants.NKE_RANGE, 0);
                int selected = energy.getAsInt();
                if (selected < range % 10000 || selected > range / 10000) return CheckRecipeResultRegistry.NO_RECIPE;
                int lane = ActivationPower.power(selected, cap.getAsInt(), coil.getAsInt());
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
                                + (upper.getIntValue() < 30 ? "—" : "30–" + upper.getIntValue())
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
        tag.setBoolean("sourceCritical", critical);
        tag.setLong("sourceExpiry", expires);
    }

    @Override
    public void loadNBTData(NBTTagCompound tag) {
        super.loadNBTData(tag);
        if (tag.hasKey("sourceMeV")) selected = Math.max(30, Math.min(1200, tag.getInteger("sourceMeV")));
        batchEnergy = tag.getInteger("batchMeV");
        critical = tag.getBoolean("sourceCritical");
        expires = tag.getLong("sourceExpiry");
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        String casing = Casings.CleanStainlessSteelMachineCasing.getLocalizedName();
        return new MultiblockTooltipBuilder().addMachineType(StatCollector.translateToLocal("gtsr.recipe.activation"))
            .addInfo(StatCollector.translateToLocal("gtsr.source.supply"))
            .addInfo(StatCollector.translateToLocal("gtsr.source.coil"))
            .beginStructureBlock(9, 7, 9, false)
            .addCasing("≤127", casing, false)
            .addEnergyHatch("1+", casing, 1)
            .addInputBus("1+", casing, 1)
            .addInputHatch("1+", casing, 1)
            .addOutputBus("1+", casing, 1)
            .addOutputHatch("1+", casing, 1)
            .toolTipFinisher();
    }
}
