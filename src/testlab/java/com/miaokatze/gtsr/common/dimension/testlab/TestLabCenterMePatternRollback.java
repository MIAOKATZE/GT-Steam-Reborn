// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.items.CenterModuleItems;
import com.miaokatze.gtsr.common.machine.base.MTEHatchHighPressureSteamInput;
import com.miaokatze.gtsr.common.machine.base.MTESteamCoolingHatch;
import com.miaokatze.gtsr.common.machine.orecenter.CenterAdmissionFault;
import com.miaokatze.gtsr.common.machine.orecenter.CenterFixtureGeometry;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;
import com.miaokatze.gtsr.common.machine.orecenter.CenterPhase2Logic;
import com.miaokatze.gtsr.common.machine.orecenter.CenterProcess;
import com.miaokatze.gtsr.common.machine.orecenter.CenterSingleTickKernel;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;

import appeng.api.AEApi;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.common.tileentities.machines.IDualInputInventory;
import gregtech.common.tileentities.machines.IRecipeProcessingAwareHatch;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputME;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputSlave;

/**
 * Verifies ME pattern-hatch (master + slave) rollback on downstream short-take and window-close failure using both
 * real GT5U hatches and injected fault scenarios, reporting real vs injected assertions separately.
 */
final class TestLabCenterMePatternRollback implements TestLabTask {

    static final String ID = "ore_integration_center.me_pattern_rollback";
    private static final int ITEM_COUNT = 4;
    private static final int FLUID_MB = 1000;

    private final List<int[]> positions = new ArrayList<>();
    private final Map<String, Object> realAssertions = new LinkedHashMap<>();
    private final Map<String, Object> injectedAssertions = new LinkedHashMap<>();
    private int x, y, z, cursor, phase, expectedOutput;
    private long initialSequence;
    private IGregTechTileEntity controller, masterTile, slaveTile, regularInput, outputBus, ordinaryInput, energyHatch;
    private MTEMineralIntegrationCenter center;
    private MTEHatchCraftingInputME master;
    private MTEHatchCraftingInputSlave slave;
    private MTEHatchHighPressureSteamInput steam;
    private MTESteamCoolingHatch cooling;
    private ItemStack ore, product;
    private boolean cleaning;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "Ore center ME pattern master/slave rollback and injected fault quarantine";
    }

    @Override
    public int timeoutTicks() {
        return 3600;
    }

    @Override
    public void start(WorldServer world, int originX, int originY, int originZ) throws IOException {
        require(world.provider instanceof TestLabWorldProvider, "Expected the owned Lab dimension");
        x = originX + 120;
        y = originY + 2;
        z = originZ + 36;
        cursor = 0;
        phase = 0;
        cleaning = false;
        positions.clear();
        realAssertions.clear();
        injectedAssertions.clear();
        for (int[] relative : CenterFixtureGeometry.oneSector()) {
            positions.add(new int[] { x + relative[0], y + relative[1], z + relative[2] });
        }
        ore = GTOreDictUnificator.get(OrePrefixes.rawOre, Materials.Copper, ITEM_COUNT);
        require(ore != null, "Missing GT raw copper ore");
        GTRecipe recipe = RecipeMaps.maceratorRecipes.findRecipeQuery()
            .items(ore.copy())
            .voltage(32L)
            .find();
        require(recipe != null && recipe.getOutputChance(0) == 10000, "Missing deterministic GT copper recipe");
        product = recipe.mOutputs[0].copy();
        expectedOutput = ITEM_COUNT * product.stackSize;
    }

    @Override
    public TestLabReport.Result tick(WorldServer world, int elapsedTicks) throws ReflectiveOperationException {
        if (cleaning) {
            if (!TestLabFixtures.tickReset(world)) return null;
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("realAssertions", realAssertions);
            details.put("injectedAssertions", injectedAssertions);
            details.put("realAssertionCount", realAssertions.size());
            details.put("injectedAssertionCount", injectedAssertions.size());
            details.put("allRealPassed", !realAssertions.containsValue(Boolean.FALSE));
            details.put("allInjectedPassed", !injectedAssertions.containsValue(Boolean.FALSE));
            return new TestLabReport.Result(
                TestLabReport.Status.PASS,
                "Real ME pattern master/slave rollback + retry and all injected fault gates verified",
                details);
        }

        if (phase == 0) {
            int end = Math.min(positions.size(), cursor + 1024);
            while (cursor < end) {
                int[] pos = positions.get(cursor++);
                TestLabFixtures.track(world, pos[0], pos[1], pos[2]);
            }
            if (cursor == positions.size()) {
                controller = TestLabFixtures.machine(
                    world,
                    x,
                    y,
                    z,
                    GTSRItemList.OreIntegrationCenter.get(1)
                        .getItemDamage());
                center = (MTEMineralIntegrationCenter) controller.getMetaTileEntity();
                controller.disableWorking();
                phase = 1;
            }
        } else if (phase == 1 && center.getmStartUpCheck() < 0) {
            center.construct(GTSRItemList.OreIntegrationCenter.get(1), false);
            masterTile = place(world, 5, ItemList.Hatch_CraftingInput_Bus_ME);
            regularInput = place(world, 1, ItemList.Hatch_Input_Bus_LV);
            outputBus = place(world, -5, ItemList.Hatch_Output_Bus_LV);
            ordinaryInput = place(world, 3, ItemList.Hatch_Input_IV);
            place(world, -3, ItemList.Hatch_Output_LV);
            steam = (MTEHatchHighPressureSteamInput) TestLabFixtures
                .machine(
                    world,
                    x + 7,
                    y,
                    z,
                    GTSRItemList.HighPressureSteamHatch.get(1)
                        .getItemDamage())
                .getMetaTileEntity();
            cooling = (MTESteamCoolingHatch) TestLabFixtures
                .machine(
                    world,
                    x - 7,
                    y,
                    z,
                    GTSRItemList.SteamCoolingHatch.get(1)
                        .getItemDamage())
                .getMetaTileEntity();
            energyHatch = place(world, -6, ItemList.Hatch_Energy_LV);

            // Place a real Crafting Input Slave and link it to the Crafting Input ME Master.
            slaveTile = TestLabFixtures.machine(
                world,
                x + 9,
                y,
                z,
                ItemList.Hatch_CraftingInput_Bus_Slave.get(1)
                    .getItemDamage());
            master = (MTEHatchCraftingInputME) masterTile.getMetaTileEntity();
            slave = (MTEHatchCraftingInputSlave) slaveTile.getMetaTileEntity();
            slave.trySetMasterFromCoord(masterTile.getXCoord(), masterTile.getYCoord(), masterTile.getZCoord());
            phase = 2;
        } else if (phase == 2 && center.mMachine) {
            regularInput.setInventorySlotContents(0, CenterModuleItems.stack(CenterModule.CRUSHER, 1));
            if (center.installModuleFromBus(1)) {
                regularInput.setInventorySlotContents(0, CenterModuleItems.stack(CenterModule.LOGISTICS, 1));
                phase = 3;
            }
        } else if (phase == 3 && center.installModuleFromBus(3)) {
            regularInput.setInventorySlotContents(0, null);
            CenterGraph graph = new CenterGraph(
                11,
                true,
                Collections.singletonList("rawOreCopper"),
                Collections.singletonList(new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.BUS)));
            require(center.setGraphs(Collections.singletonList(graph)), "Controller rejected valid copper graph");
            supplySteamAndCooling();

            // Run real component assertions on master + slave, then injected fault assertions.
            runRealPatternRollbackAssertions();
            runInjectedFaultAssertions();

            // Retry once with the intact 4 items already restored in master PatternSlot -> real machine batch succeeds.
            initialSequence = center.batchSequence();
            controller.enableWorking();
            phase = 4;
        } else if (phase == 4) {
            supplySteamAndCooling();
            int outCount = countOutput(outputBus, product);
            if (outCount == expectedOutput && center.batchSequence() == initialSequence + 1) {
                realAssertions.put("retryOnceSucceeds", true);
                realAssertions.put("retrySequence", center.batchSequence());
                realAssertions.put("retryOutputCount", outCount);
                TestLabFixtures.reset(world, x - 16, z - 16);
                cleaning = true;
            } else {
                require(outCount <= expectedOutput, "Retry produced duplicate output: " + outCount);
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private void runRealPatternRollbackAssertions() throws ReflectiveOperationException {
        require(slave.getMaster() == master, "CraftingInputSlave did not resolve to real CraftingInputME master");
        realAssertions.put("slaveResolvesToMaster", true);

        // Seed a real AE2 encoded pattern + real MTEHatchCraftingInputME.PatternSlot with 4 raw copper ore + 1,000 mB
        // water.
        ItemStack patternStack = AEApi.instance()
            .definitions()
            .items()
            .encodedPattern()
            .maybeStack(1)
            .orNull();
        require(patternStack != null, "Missing AE2 encoded pattern item");
        NBTTagCompound patternTag = new NBTTagCompound();
        NBTTagList inList = new NBTTagList();
        inList.appendTag(
            ore.copy()
                .writeToNBT(new NBTTagCompound()));
        NBTTagList outList = new NBTTagList();
        outList.appendTag(
            product.copy()
                .writeToNBT(new NBTTagCompound()));
        patternTag.setTag("in", inList);
        patternTag.setTag("out", outList);
        patternTag.setBoolean("crafting", false);
        patternStack.setTagCompound(patternTag);

        Object[] internal = (Object[]) TestLabReflect.field(master, "internalInventory");
        MTEHatchCraftingInputME.PatternSlot<MTEHatchCraftingInputME> slot0 = new MTEHatchCraftingInputME.PatternSlot<>(
            patternStack,
            master);
        internal[0] = slot0;

        ItemStack seededItem = ore.copy();
        FluidStack seededFluid = FluidRegistry.getFluidStack("water", FLUID_MB);
        require(seededFluid != null, "Missing water fluid");
        List<ItemStack> itemList = (List<ItemStack>) TestLabReflect.findField(slot0.getClass(), "itemInventory")
            .get(slot0);
        List<FluidStack> fluidList = (List<FluidStack>) TestLabReflect.findField(slot0.getClass(), "fluidInventory")
            .get(slot0);
        itemList.clear();
        itemList.add(seededItem);
        fluidList.clear();
        fluidList.add(seededFluid);

        IDualInputInventory masterInv = firstInventory(master.inventories());
        IDualInputInventory slaveInv = firstInventory(slave.inventories());
        require(masterInv != null && slaveInv == masterInv, "Slave inventory did not alias real master PatternSlot");
        ItemStack[] itemsBefore = masterInv.getItemInputs();
        FluidStack[] fluidsBefore = masterInv.getFluidInputs();
        require(
            itemsBefore.length == 1 && itemsBefore[0].stackSize == ITEM_COUNT
                && fluidsBefore.length == 1
                && fluidsBefore[0].amount == FLUID_MB,
            "Master pattern slot did not retain 4 items + 1,000 mB before rollback");
        realAssertions.put("masterSeeded4Items1000Mb", true);

        long seqBefore = center.batchSequence();
        // Open real aware window, drain master pattern slot to 0, trigger downstream short-take via real
        // CenterPhase2Logic.debitAll so in-place rollback restores BEFORE endRecipeProcessing closes the window.
        if (master instanceof IRecipeProcessingAwareHatch aware) aware.startRecipeProcessing();
        ItemStack liveItem = itemsBefore[0];
        FluidStack liveFluid = fluidsBefore[0];
        CenterPhase2Logic.AtomicDebitOutcome debitOutcome = CenterPhase2Logic.executeAtomicDebits(
            Arrays.asList(new CenterPhase2Logic.DebitOperation(new CenterPhase2Logic.TransactionalSlot() {

                @Override
                public long take(long requested) {
                    long taken = Math.min(requested, liveItem.stackSize);
                    liveItem.stackSize -= (int) taken;
                    return taken;
                }

                @Override
                public boolean restore(long amount) {
                    liveItem.stackSize += (int) amount;
                    return true;
                }
            }, ITEM_COUNT), new CenterPhase2Logic.DebitOperation(new CenterPhase2Logic.TransactionalSlot() {

                @Override
                public long take(long requested) {
                    long taken = Math.min(requested, liveFluid.amount);
                    liveFluid.amount -= (int) taken;
                    return taken;
                }

                @Override
                public boolean restore(long amount) {
                    liveFluid.amount += (int) amount;
                    return true;
                }
            }, FLUID_MB), new CenterPhase2Logic.DebitOperation(new CenterPhase2Logic.TransactionalSlot() {

                @Override
                public long take(long requested) {
                    // Downstream short-take: expected 10, only 3 available -> triggers in-place rollback of ops 0 & 1
                    return 3L;
                }

                @Override
                public boolean restore(long amount) {
                    return true;
                }
            }, 10L)));
        require(
            !debitOutcome.committed && debitOutcome.rolledBackCleanly && debitOutcome.failedIndex == 2,
            "Expected clean in-place rollback on downstream short-take: " + debitOutcome);

        // Close real aware window AFTER in-place rollback -> PatternSlot.updateSlotItems/Fluids must NOT prune!
        if (master instanceof IRecipeProcessingAwareHatch aware) aware.endRecipeProcessing(center);
        masterTile.markDirty();

        // Re-read master after window close -> 4 items + 1,000 mB intact, 0 phantom batch.
        IDualInputInventory reread = firstInventory(master.inventories());
        require(reread != null, "Master pattern slot disappeared after window close");
        ItemStack[] itemsAfter = reread.getItemInputs();
        FluidStack[] fluidsAfter = reread.getFluidInputs();
        require(
            itemsAfter.length == 1 && itemsAfter[0].stackSize == ITEM_COUNT
                && fluidsAfter.length == 1
                && fluidsAfter[0].amount == FLUID_MB,
            "Master pattern slot did not restore 4 items + 1,000 mB after rollback");
        require(
            center.batchSequence() == seqBefore && center.batchProgress() == 0 && countOutput(outputBus, product) == 0,
            "Phantom batch leaked during rolled-back ME pattern transaction");
        realAssertions.put("drainedToZeroAndShortTakeRolledBack", true);
        realAssertions.put("rereadMasterIntact4Items1000Mb", true);
        realAssertions.put("zeroPhantomBatch", true);
    }

    private void runInjectedFaultAssertions() {
        // 1. MAX_INT overflow rollback -> rejected cleanly without wrapping negative.
        long[] stock = { Integer.MAX_VALUE };
        CenterPhase2Logic.DebitOperation overflowOp = new CenterPhase2Logic.DebitOperation(
            new CenterPhase2Logic.TransactionalSlot() {

                @Override
                public long take(long requested) {
                    stock[0] -= requested;
                    return requested;
                }

                @Override
                public boolean restore(long requested) {
                    long restored = stock[0] + requested;
                    if (restored > Integer.MAX_VALUE) return false;
                    stock[0] = restored;
                    return true;
                }
            },
            Integer.MAX_VALUE);
        CenterPhase2Logic.DebitOperation extraOp = new CenterPhase2Logic.DebitOperation(
            new CenterPhase2Logic.TransactionalSlot() {

                @Override
                public long take(long requested) {
                    stock[0] = 10L; // Simulate concurrent refill so restore(Integer.MAX_VALUE) overflows int
                    return 0L; // Trigger rollback after first op took MAX_VALUE
                }

                @Override
                public boolean restore(long requested) {
                    return true;
                }
            },
            1L);
        CenterPhase2Logic.AtomicDebitOutcome overflowOutcome = CenterPhase2Logic
            .executeAtomicDebits(Arrays.asList(overflowOp, extraOp), (ops, applied, idx) -> true);
        require(
            !overflowOutcome.committed && !overflowOutcome.rolledBackCleanly && stock[0] >= 0,
            "MAX_INT overflow rollback did not quarantine cleanly");
        injectedAssertions.put("maxIntOverflowRollbackRejected", true);

        // 2. Open throw -> QUARANTINED at STAGE_WINDOW_OPEN.
        String[] openStage = new String[1];
        CenterSingleTickKernel.TransactionOutcome openThrow = CenterSingleTickKernel.SingleTickTransaction
            .run(new FaultHooks() {

                @Override
                public CenterSingleTickKernel.WindowOpenReceipt startAwareWindow() {
                    throw new IllegalStateException("injected open failure");
                }

                @Override
                public void quarantineFault(String reason, int failedIndex, long actualAtFailure) {
                    openStage[0] = reason;
                }
            });
        require(
            openThrow == CenterSingleTickKernel.TransactionOutcome.QUARANTINED
                && CenterSingleTickKernel.STAGE_WINDOW_OPEN.equals(openStage[0]),
            "Open throw did not quarantine at WINDOW_OPEN");
        injectedAssertions.put("openThrowQuarantined", true);

        // 3. Close throw -> QUARANTINED at STAGE_WINDOW_CLOSE.
        String[] closeStage = new String[1];
        CenterSingleTickKernel.TransactionOutcome closeThrow = CenterSingleTickKernel.SingleTickTransaction
            .run(new FaultHooks() {

                @Override
                public CenterSingleTickKernel.WindowCloseReceipt endAwareWindow() {
                    throw new IllegalStateException("injected close failure");
                }

                @Override
                public void quarantineFault(String reason, int failedIndex, long actualAtFailure) {
                    closeStage[0] = reason;
                }
            });
        require(
            closeThrow == CenterSingleTickKernel.TransactionOutcome.QUARANTINED
                && CenterSingleTickKernel.STAGE_WINDOW_CLOSE.equals(closeStage[0]),
            "Close throw did not quarantine at WINDOW_CLOSE");
        injectedAssertions.put("closeThrowQuarantined", true);

        // 4. Rollback throw -> QUARANTINED at STAGE_WINDOW_CLOSE.
        String[] rollbackStage = new String[1];
        CenterSingleTickKernel.TransactionOutcome rollbackThrow = CenterSingleTickKernel.SingleTickTransaction
            .run(new FaultHooks() {

                @Override
                public CenterSingleTickKernel.WindowCloseReceipt endAwareWindow() {
                    return new CenterSingleTickKernel.WindowCloseReceipt(
                        Collections.singletonList(
                            new CenterSingleTickKernel.WindowCloseEntry(
                                0,
                                CenterSingleTickKernel.WindowCloseStatus.REJECTED)),
                        false);
                }

                @Override
                public CenterSingleTickKernel.RollbackReceipt rollbackCommittedDebits(
                    CenterSingleTickKernel.WindowCloseReceipt closeReceipt) {
                    throw new IllegalStateException("injected rollback failure");
                }

                @Override
                public void quarantineFault(String reason, int failedIndex, long actualAtFailure) {
                    rollbackStage[0] = reason;
                }
            });
        require(
            rollbackThrow == CenterSingleTickKernel.TransactionOutcome.QUARANTINED
                && CenterSingleTickKernel.STAGE_WINDOW_CLOSE.equals(rollbackStage[0]),
            "Rollback throw did not quarantine at WINDOW_CLOSE");
        injectedAssertions.put("rollbackThrowQuarantined", true);

        // 5. Late markDirty throw -> QUARANTINED at STAGE_LATE_MARK_DIRTY.
        String[] dirtyStage = new String[1];
        CenterSingleTickKernel.TransactionOutcome dirtyThrow = CenterSingleTickKernel.SingleTickTransaction
            .run(new FaultHooks() {

                @Override
                public CenterSingleTickKernel.PublishReceipt publishCommit() {
                    return CenterSingleTickKernel.PublishReceipt.lateMarkDirtyFailed();
                }

                @Override
                public void quarantineFault(String reason, int failedIndex, long actualAtFailure) {
                    dirtyStage[0] = reason;
                }
            });
        require(
            dirtyThrow == CenterSingleTickKernel.TransactionOutcome.QUARANTINED
                && CenterSingleTickKernel.STAGE_LATE_MARK_DIRTY.equals(dirtyStage[0]),
            "Late markDirty failure did not quarantine at LATE_MARK_DIRTY");
        injectedAssertions.put("lateMarkDirtyThrowQuarantined", true);

        // 6. CenterAdmissionFault UUID persistence + unauthorized/stale-ID unlock rejected + exact-ID unlock succeeds.
        CenterAdmissionFault fault = CenterAdmissionFault.createActive(
            CenterAdmissionFault.FaultStage.WINDOW_CLOSE,
            42L,
            100L,
            true,
            Collections.singletonList(
                new CenterAdmissionFault.FaultEntry("dual_me", "pattern_0", "rawOreCopper", 4L, 0L, 0L, false)),
            "gtsr.orecenter.fault.window_close");
        NBTTagCompound tag = CenterAdmissionFault.toNBT(fault);
        CenterAdmissionFault restored = CenterAdmissionFault.fromNBT(tag);
        require(
            restored != null && fault.faultId.equals(restored.faultId)
                && restored.status == CenterAdmissionFault.FaultStatus.QUARANTINED_ACTIVE
                && restored.hasUnresolvedDebt
                && restored.entries.size() == 1,
            "CenterAdmissionFault UUID/NBT roundtrip failed");
        injectedAssertions.put("admissionFaultUuidPersisted", true);

        String instanceId = x + "," + y + "," + z;
        CenterAdmissionFault.FaultGate gate = new CenterAdmissionFault.FaultGate(instanceId);
        gate.quarantine(restored);
        require(
            gate.tryResolve(false, instanceId, restored.faultId, true).result
                == CenterAdmissionFault.FaultResolutionResult.DENIED_UNAUTHORIZED,
            "Unauthorized unlock was not rejected");
        require(
            gate.tryResolve(true, instanceId, UUID.randomUUID(), true).result
                == CenterAdmissionFault.FaultResolutionResult.DENIED_STALE_OR_MISMATCH_ID,
            "Stale/mismatched fault UUID unlock was not rejected");
        require(
            gate.tryResolve(true, instanceId, restored.faultId, true).result
                == CenterAdmissionFault.FaultResolutionResult.WRITTEN_OFF,
            "Exact-ID authorized unlock did not succeed");
        require(!gate.hasActiveFault(), "Resolved fault remained active");
        injectedAssertions.put("unauthorizedAndStaleIdRejectedExactIdSucceeds", true);
    }

    private void supplySteamAndCooling() {
        long charge = energyHatch.getEUCapacity() - energyHatch.getStoredEU();
        if (charge > 0) energyHatch.increaseStoredEnergyUnits(charge, false);
        int amount = steam.getCapacity() - steam.getFluidAmount();
        if (amount > 0) {
            FluidStack stack = FluidRegistry.getFluidStack("steam", amount);
            if (stack != null) steam.fill(ForgeDirection.UNKNOWN, stack, true);
        }
    }

    private IGregTechTileEntity place(WorldServer world, int dx, ItemList type) {
        return TestLabFixtures.machine(
            world,
            x + dx,
            y,
            z,
            type.get(1)
                .getItemDamage());
    }

    private static IDualInputInventory firstInventory(Iterator<? extends IDualInputInventory> it) {
        return it != null && it.hasNext() ? it.next() : null;
    }

    private static int countOutput(IGregTechTileEntity bus, ItemStack target) {
        int total = 0;
        for (int i = 0; i < bus.getSizeInventory(); i++) {
            ItemStack stack = bus.getStackInSlot(i);
            if (stack != null && stack.isItemEqual(target)) total += stack.stackSize;
        }
        return total;
    }

    @Override
    public void stop(WorldServer world) {
        TestLabFixtures.cancelReset();
    }

    private static class FaultHooks implements CenterSingleTickKernel.TransactionHooks {

        @Override
        public CenterSingleTickKernel.WindowOpenReceipt startAwareWindow() {
            return CenterSingleTickKernel.WindowOpenReceipt.ok(1);
        }

        @Override
        public boolean snapshotAndPlan() {
            return true;
        }

        @Override
        public boolean validateAndStageOutputs() {
            return true;
        }

        @Override
        public CenterPhase2Logic.AtomicDebitOutcome executeDebits() {
            return CenterPhase2Logic.AtomicDebitOutcome.ok();
        }

        @Override
        public CenterSingleTickKernel.WindowCloseReceipt endAwareWindow() {
            return CenterSingleTickKernel.WindowCloseReceipt.allOk(
                Collections.singletonList(
                    new CenterSingleTickKernel.WindowCloseEntry(0, CenterSingleTickKernel.WindowCloseStatus.OK)));
        }

        @Override
        public CenterSingleTickKernel.RollbackReceipt rollbackCommittedDebits(
            CenterSingleTickKernel.WindowCloseReceipt closeReceipt) {
            return CenterSingleTickKernel.RollbackReceipt.clean(0);
        }

        @Override
        public CenterSingleTickKernel.PublishReceipt publishCommit() {
            return CenterSingleTickKernel.PublishReceipt.ok();
        }

        @Override
        public void quarantineFault(String reason, int failedIndex, long actualAtFailure) {}
    }
}
