// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.isAir;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static gregtech.api.casing.Casings.RadiationProofMachineCasing;
import static gregtech.api.enums.HatchElement.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;
import com.miaokatze.gtsr.common.isotope.DecayBalance;
import com.miaokatze.gtsr.common.isotope.IsotopeRecipes;
import com.miaokatze.gtsr.common.isotope.ReactorCasings;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRExtendedPowerMultiBlockBase;
import com.miaokatze.gtsr.common.machine.base.MTESingularityModeMachineBase;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.Textures;
import gregtech.api.enums.VoidingMode;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.ICasingTextureProvider;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.modularui2.GTGuiTextures;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.structure.error.StructureError;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipeConstants;
import gregtech.api.util.GTStructureUtility;
import gregtech.api.util.GTUtility;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputME;

@IMetaTileEntity.SkipGenerateDescription
public final class MTEDecayWarehouse extends MTEGTSRExtendedPowerMultiBlockBase<MTEDecayWarehouse>
    implements ISurvivalConstructable, ICasingTextureProvider, MachineVisualHost {

    public static final int CHARGE_TICKS = 1200;
    private static final int EU_PER_TICK = 4 * 2048;
    private static final MachineVisualDefinition VISUAL = MachineVisualDefinition
        .effects("decay_warehouse", -4, -1, -1, 4, 5, 7);
    private static IStructureDefinition<MTEDecayWarehouse> structure;
    private final MachineVisualState visuals = new MachineVisualState();
    private byte visual;

    public MTEDecayWarehouse(int id, String name, String localized) {
        super(id, name, localized);
    }

    private MTEDecayWarehouse(String name) {
        super(name);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity tile) {
        return new MTEDecayWarehouse(mName);
    }

    @Override
    public IStructureDefinition<MTEDecayWarehouse> getStructureDefinition() {
        if (structure == null) {
            structure = StructureDefinition.<MTEDecayWarehouse>builder()
                .addShape(
                    mName,
                    new String[][] { { "       ", "       ", " T   T ", " CC~CC ", " CCCCC " },
                        { "       ", "       ", "STCCCTS", "SCCCCCS", "CCCCCCC" },
                        { "       ", "SCAAACS", "SCAAACS", "SCAAACS", "CCCCCCC" },
                        { " S   S ", "SCAAACS", "SCAAACS", "SCAAACS", "CCCCCCC" },
                        { " S   S ", "SCAAACS", "SCAAACS", "SCAAACS", "CCCCCCC" },
                        { " SSSSS ", " CSSSC ", "SCCCCCS", "SCCCCCS", "CCCCCCC" },
                        { "       ", " CSSSC ", " CSSSC ", " CCCCC ", " CCCCC " } })
                .addElement('A', isAir())
                .addElement('T', ofBlock(GameRegistry.findBlock("chisel", "factoryblock"), 6))
                .addElement('S', ofBlock(ReactorCasings.block, 0))
                .addElement(
                    'C',
                    GTStructureUtility.buildHatchAdder(MTEDecayWarehouse.class)
                        .atLeast(InputBus, OutputBus, InputHatch, OutputHatch, Energy.or(ExoticEnergy))
                        .casingIndex(RadiationProofMachineCasing.textureId)
                        .hint(1)
                        .buildAndChain(RadiationProofMachineCasing.asElement()))
                .build();
        }
        return structure;
    }

    @Override
    public void checkMachine(IGregTechTileEntity tile, ItemStack stack, List<StructureError> errors) {
        if (!checkPiece(mName, 3, 3, 0, errors)) return;
        checkExoticAndNormalEnergyHatches(errors);
        checkHasInputBus(errors);
        checkHasInputHatch(errors);
        checkHasOutputBus(errors);
        checkHasOutputHatch(errors);
    }

    @Override
    public boolean getDefaultHasMaintenanceChecks() {
        return false;
    }

    @Override
    public void construct(ItemStack stack, boolean hints) {
        buildPiece(mName, stack, hints, 3, 3, 0);
    }

    @Override
    public int survivalConstruct(ItemStack stack, int budget, ISurvivalBuildEnvironment env) {
        return mMachine ? -1 : survivalBuildPiece(mName, stack, 3, 3, 0, budget, env, false, true);
    }

    @Override
    public ITexture getCasingTexture() {
        return RadiationProofMachineCasing.getCasingTexture();
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity tile, ForgeDirection side, ForgeDirection facing, int color,
        boolean active, boolean redstone) {
        return Textures.BlockIcons.createTextureWithCasing(
            this,
            side,
            facing,
            active,
            Textures.BlockIcons.DECAY_WAREHOUSE_BACKGROUND,
            Textures.BlockIcons.VOID,
            Textures.BlockIcons.DECAY_WAREHOUSE_BACKGROUND,
            Textures.BlockIcons.DECAY_WAREHOUSE_GLOW);
    }

    @Override
    public MachineVisualDefinition visualDefinition() {
        return VISUAL;
    }

    @Override
    public MachineVisualState visualState() {
        return visuals;
    }

    @Override
    public byte getUpdateData() {
        return visual;
    }

    @Override
    public void onValueUpdate(byte value) {
        visual = value;
    }

    @Override
    public void onPostTick(IGregTechTileEntity tile, long tick) {
        super.onPostTick(tile, tick);
        if (!tile.isServerSide()) return;
        byte next = (byte) (mMaxProgresstime <= 0 || !enabled() || !"running".equals(state) ? 0 : critical ? 2 : 1);
        if (visual != next) {
            visual = next;
            tile.issueTextureUpdate();
        }
    }

    @Override
    public RecipeMap<?> getRecipeMap() {
        return IsotopeRecipes.FLUID_DECAY;
    }

    @Override
    public Collection<RecipeMap<?>> getAvailableRecipeMaps() {
        return Arrays.asList(RecipeMaps.isotopeDecay, IsotopeRecipes.FLUID_DECAY);
    }

    // The native ejection helpers would otherwise treat a partial transfer as a full one.
    @Override
    public boolean protectsExcessItem() {
        return true;
    }

    @Override
    public boolean protectsExcessFluid() {
        return true;
    }

    @Override
    public VoidingMode getVoidingMode() {
        return VoidingMode.VOID_NONE;
    }

    @Override
    public boolean supportsMachineModeSwitch() {
        return true;
    }

    @Override
    public String getMachineModeKey() {
        return machineMode == 0 ? "GT5U.DECAY_WAREHOUSE.mode.normal" : "GT5U.DECAY_WAREHOUSE.mode.exporting";
    }

    @Override
    public void onScrewdriverRightClick(ForgeDirection side, EntityPlayer player, float x, float y, float z,
        ItemStack tool) {
        setMachineMode(nextMachineMode());
        GTUtility.sendChatTrans(player, "GT5U.MULTI_MACHINE_CHANGE", new ChatComponentTranslation(getMachineModeKey()));
    }

    @Override
    protected MTEMultiBlockBaseGui<?> getGui() {
        return super.getGui().withMachineModeIcons(
            GTGuiTextures.OVERLAY_BUTTON_MACHINEMODE_PACKAGER,
            GTGuiTextures.OVERLAY_BUTTON_MACHINEMODE_UNPACKAGER);
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        String casing = RadiationProofMachineCasing.getLocalizedName();
        return new MultiblockTooltipBuilder()
            .addMachineType(StatCollector.translateToLocal("gt.mbtt.machine_type.decay_warehouse"))
            .addInfo(StatCollector.translateToLocal("gtsr.decay.hint.storage"))
            .addInfo(StatCollector.translateToLocal("gtsr.decay.hint.speed"))
            .addInfo(StatCollector.translateToLocal("gtsr.decay.hint.supply"))
            .addInfo(StatCollector.translateToLocal("gtsr.decay.hint.terminal"))
            .beginStructureBlock(7, 5, 7, false)
            .addController(StatCollector.translateToLocal("gt.mbtt.structure.front_center_2nd_layer"))
            .addCasing("≤91", casing, false)
            .addCasing("44", StatCollector.translateToLocal("gtsr.isotope.casing.0.name"), false)
            .addCasing(
                "4",
                GameRegistry.findBlock("chisel", "factoryblock") != null
                    ? new ItemStack(GameRegistry.findBlock("chisel", "factoryblock"), 1, 6).getDisplayName()
                    : "Factory Block",
                false)
            .addEnergyHatch("1+", casing, 1)
            .addInputBus("1+", casing, 1)
            .addOutputBus("1+", casing, 1)
            .addInputHatch("1+", casing, 1)
            .addOutputHatch("1+", casing, 1)
            .toolTipFinisher();
    }

    @Desugar
    public record Row(ItemStack item, FluidStack fluid, ItemStack productItem, FluidStack productFluid, long stock,
        long output, double halfLife, int speed, double progress, boolean blocked) {}

    private static final class Bin {

        final ItemStack item, productItem;
        final FluidStack fluid, productFluid;
        final double seconds;
        final DecayBalance balance;

        Bin(GTRecipe recipe) {
            item = recipe.mInputs.length == 0 ? null : recipe.mInputs[0];
            fluid = recipe.mFluidInputs.length == 0 ? null : recipe.mFluidInputs[0];
            productItem = recipe.mOutputs.length == 0 ? null : recipe.mOutputs[0];
            productFluid = recipe.mFluidOutputs.length == 0 ? null : recipe.mFluidOutputs[0];
            seconds = recipe.getMetadataOrDefault(GTRecipeConstants.HALF_LIFE, 0d);
            balance = new DecayBalance(seconds, fluid != null, productFluid != null);
        }

        Row row(boolean critical) {
            return new Row(
                item,
                fluid,
                productItem,
                productFluid,
                balance.stock(),
                balance.output(),
                seconds,
                balance.speed(critical),
                balance.progress(),
                balance.available() && !balance.step(critical, false));
        }
    }

    // GT++ dusts carry ticking NBT, so key on item and damage like the native warehouse.
    private static final class Catalog {

        static final Map<GTUtility.ItemId, GTRecipe> ITEMS = new HashMap<>();
        static final Map<GTUtility.FluidId, GTRecipe> FLUIDS = new HashMap<>();
        static {
            for (GTRecipe r : RecipeMaps.isotopeDecay.getAllRecipes()) {
                if (r.mInputs.length == 1 && r.mInputs[0].stackSize == 1
                    && r.mOutputs.length == 1
                    && r.mOutputs[0].stackSize == 1
                    && r.getMetadataOrDefault(GTRecipeConstants.HALF_LIFE, 0d) > 0)
                    ITEMS.put(GTUtility.ItemId.createWithoutNBT(r.mInputs[0]), r);
            }
            for (GTRecipe r : IsotopeRecipes.FLUID_DECAY.getAllRecipes()) {
                FLUIDS.put(key(r.mFluidInputs[0]), r);
            }
        }

        static GTUtility.FluidId key(FluidStack stack) {
            return GTUtility.FluidId.createNoCopy(stack.getFluid(), null, stack.tag);
        }
    }

    private final Map<GTRecipe, Bin> bins = new LinkedHashMap<>();
    private final List<NBTTagCompound> unresolved = new ArrayList<>();
    private long regularFuel, criticalFuel;
    private int remainingTicks;
    private boolean critical;
    private String state = "empty";

    public List<Row> rows() {
        List<Row> rows = new ArrayList<>(bins.size());
        for (Bin bin : bins.values()) rows.add(bin.row(critical()));
        return rows;
    }

    public long fuel(boolean enhanced) {
        return enhanced ? criticalFuel : regularFuel;
    }

    public int remainingTicks() {
        return remainingTicks;
    }

    public boolean critical() {
        return remainingTicks > 0 ? critical : criticalFuel > 0;
    }

    private boolean enabled() {
        return mMachine && getBaseMetaTileEntity().isAllowedToWork()
            && !GtsrStructureRecovery.isUnknownStructurePause(this);
    }

    public String status() {
        return enabled() && machineMode == 0 ? state : "paused";
    }

    private void collect() {
        for (var bus : GTUtility.validMTEList(mInputBusses)) {
            if (bus instanceof MTEHatchCraftingInputME) continue;
            bus.mRecipeMap = getRecipeMap();
            for (int i = bus.getSizeInventory() - 1; i >= 0; i--) {
                ItemStack stack = bus.getStackInSlot(i);
                if (stack == null || stack.stackSize <= 0) continue;
                GTRecipe recipe = Catalog.ITEMS.get(GTUtility.ItemId.createWithoutNBT(stack));
                if (recipe == null) continue;
                var balance = bins.computeIfAbsent(recipe, Bin::new).balance;
                int requested = (int) Math.min(stack.stackSize, Long.MAX_VALUE - balance.stock());
                ItemStack paid = MTESingularityModeMachineBase.extractBusStack(bus, i, stack, requested);
                if (paid == null || paid.stackSize <= 0) continue;
                balance.deposit(paid.stackSize);
                markDirty();
            }
        }
        for (FluidStack stack : getStoredFluids()) {
            if (stack.amount <= 0) continue;
            GTRecipe recipe = Catalog.FLUIDS.get(Catalog.key(stack));
            if (recipe == null) continue;
            var balance = bins.computeIfAbsent(recipe, Bin::new).balance;
            int requested = (int) Math.min(stack.amount, Long.MAX_VALUE - balance.stock());
            if (requested == 0) continue;
            int paid = GTSRHatchFluidAccess.depleteFluidAcross(mInputHatches, new FluidStack(stack, requested));
            if (paid <= 0) continue;
            balance.deposit(paid);
            markDirty();
        }
        updateSlots();
    }

    private void eject(Bin bin, boolean product) {
        DecayBalance balance = bin.balance;
        int amount = (int) Math.min(Integer.MAX_VALUE, product ? balance.output() : balance.stock());
        if (amount == 0) return;
        ItemStack item = product ? bin.productItem : bin.item;
        int leftover;
        if (item != null) {
            ItemStack stack = GTUtility.copyAmountUnsafe(amount, item);
            addOutputPartial(stack);
            leftover = stack.stackSize;
        } else {
            FluidStack stack = new FluidStack(product ? bin.productFluid : bin.fluid, amount);
            addOutputPartial(stack);
            leftover = stack.amount;
        }
        if (amount > leftover) {
            balance.withdraw(amount - leftover, product);
            markDirty();
        }
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        state = "empty";
        if (!enabled()) return CheckRecipeResultRegistry.NO_RECIPE;
        for (Bin bin : bins.values()) {
            eject(bin, true);
            if (machineMode != 0) eject(bin, false);
        }
        ItemStack normal = null, enhanced = null;
        regularFuel = criticalFuel = 0;
        for (ItemStack stack : getStoredInputs()) {
            if (IsotopeRecipes.isSource(stack, true)) {
                enhanced = stack.copy();
                criticalFuel += stack.stackSize;
            } else if (IsotopeRecipes.isSource(stack, false)) {
                normal = stack.copy();
                regularFuel += stack.stackSize;
            }
        }
        if (machineMode == 0) collect();
        bins.values()
            .removeIf(bin -> bin.balance.stock() == 0 && bin.balance.output() == 0);
        if (machineMode != 0) return CheckRecipeResultRegistry.NO_RECIPE;
        boolean ready = false;
        for (Bin bin : bins.values()) {
            if (!bin.balance.available()) continue;
            if (bin.balance.step(critical(), false)) {
                ready = true;
                break;
            }
            state = "blocked";
        }
        if (!ready) return state.equals("blocked") ? CheckRecipeResultRegistry.ITEM_OUTPUT_FULL
            : CheckRecipeResultRegistry.NO_RECIPE;
        state = "power";
        if (getMaxInputEu() < EU_PER_TICK || getAverageInputVoltage() < 2048 || !hasPower())
            return CheckRecipeResultRegistry.insufficientPower(EU_PER_TICK);
        state = "unpowered";
        if (remainingTicks == 0) {
            ItemStack fuel = enhanced != null ? enhanced : normal;
            if (fuel == null || !MTESingularityModeMachineBase.consumeSingularity(mInputBusses, 1, fuel))
                return CheckRecipeResultRegistry.NO_FUEL_FOUND;
            critical = enhanced != null;
            if (critical) criticalFuel--;
            else regularFuel--;
            remainingTicks = CHARGE_TICKS;
            markDirty();
        }
        state = "running";
        mEfficiency = 10000;
        mMaxProgresstime = 20;
        lEUt = -EU_PER_TICK;
        return CheckRecipeResultRegistry.SUCCESSFUL;
    }

    private boolean hasPower() {
        long required = EU_PER_TICK;
        for (var hatch : getExoticAndNormalEnergyHatchList()) {
            required -= hatch.getBaseMetaTileEntity()
                .getStoredEU();
            if (required <= 0) return true;
        }
        return false;
    }

    @Override
    public boolean onRunningTick(ItemStack stack) {
        // A brownout pauses the partly paid second. Never drain a partial tick.
        if (!hasPower()) {
            state = "power";
            return false;
        }
        state = "running";
        return super.onRunningTick(stack);
    }

    @Override
    protected void runMachine(IGregTechTileEntity tile, long tick) {
        if (mMaxProgresstime > 0 && !enabled()) return;
        super.runMachine(tile, tick);
    }

    @Override
    protected void outputAfterRecipe() {
        if (remainingTicks < 20) return;
        boolean ran = false;
        for (var bin : bins.values()) ran |= bin.balance.step(critical, true);
        if (ran) remainingTicks -= 20;
        markDirty();
    }

    @Override
    public void setItemNBT(NBTTagCompound tag) {
        super.setItemNBT(tag);
        saveContents(tag);
    }

    @Override
    public void saveNBTData(NBTTagCompound tag) {
        super.saveNBTData(tag);
        saveContents(tag);
    }

    private void saveContents(NBTTagCompound tag) {
        NBTTagList list = new NBTTagList();
        for (Bin bin : bins.values()) {
            var balance = bin.balance;
            if (balance.stock() == 0 && balance.output() == 0) continue;
            NBTTagCompound row = new NBTTagCompound();
            if (bin.item != null) row.setTag("item", bin.item.writeToNBT(new NBTTagCompound()));
            else row.setTag("fluid", bin.fluid.writeToNBT(new NBTTagCompound()));
            row.setLong("stock", balance.stock());
            row.setLong("output", balance.output());
            row.setByteArray("credit", balance.credit());
            list.appendTag(row);
        }
        for (var row : unresolved) list.appendTag(row.copy());
        tag.setTag("decayInventory", list);
        tag.setInteger("decayTicks", remainingTicks);
        tag.setBoolean("decayCritical", critical);
    }

    @Override
    public void loadNBTData(NBTTagCompound tag) {
        super.loadNBTData(tag);
        bins.clear();
        unresolved.clear();
        int ticks = tag.getInteger("decayTicks");
        remainingTicks = ticks >= 0 && ticks <= CHARGE_TICKS && ticks % 20 == 0 ? ticks : 0;
        critical = tag.getBoolean("decayCritical");
        NBTTagList list = tag.getTagList("decayInventory", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound row = list.getCompoundTagAt(i);
            ItemStack item = row.hasKey("item") ? ItemStack.loadItemStackFromNBT(row.getCompoundTag("item")) : null;
            FluidStack fluid = FluidStack.loadFluidStackFromNBT(row.getCompoundTag("fluid"));
            GTRecipe recipe = item != null ? Catalog.ITEMS.get(GTUtility.ItemId.createWithoutNBT(item))
                : fluid != null ? Catalog.FLUIDS.get(Catalog.key(fluid)) : null;
            if (recipe == null || bins.containsKey(recipe)) {
                unresolved.add(row);
                continue;
            }
            Bin bin = new Bin(recipe);
            try {
                bin.balance.restore(row.getLong("stock"), row.getLong("output"), row.getByteArray("credit"));
                bins.put(recipe, bin);
            } catch (IllegalArgumentException corrupt) {
                unresolved.add(row);
            }
        }
        state = mMaxProgresstime > 0 ? "running" : "empty";
    }
}
