// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.construct;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.invoke;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.nested;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.taggedFluid;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.taggedStr;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChunkCoordinates;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.mojang.authlib.GameProfile;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.util.GTUtility.FluidId;
import gregtech.api.util.GTUtility.ItemId;

/** Single-tick CenterHatchIO atomic debit, physical-before-ME ordering, rollback and fault-isolation contracts. */
final class CenterAdmissionStagingFixture {

    static void run() throws Exception {
        snapshotDiscoveryAndDefaultRoute();
        physicalBeforeMeAndNativePayment();
        liveDepletionAndAtomicRollbackZeroLeak();
        shortagesNeverPay();
        faultIsolationAndReloadRetainsFault();
        result.put(
            "singleTickAtomicAdmission",
            "CenterHatchIO single-tick snapshot & buildAtomicDebits: physical-before-ME debit ordering, exact native "
                + "item/fluid payment and remainders, 100% zero-leak rollback on item/fluid depletion or explicit "
                + "rollback, shortage rejection, admissionFault quarantine/clear and reload fault retention");
    }

    @SuppressWarnings("unchecked")
    private static void snapshotDiscoveryAndDefaultRoute() throws Exception {
        try (Fixture f = new Fixture()) {
            List<MTEHatchInputBus> buses = (List<MTEHatchInputBus>) CenterContractHelpers
                .field(MTEMultiBlockBase.class, "mInputBusses")
                .get(f.machine);
            List<MTEHatchInput> tanks = (List<MTEHatchInput>) CenterContractHelpers
                .field(MTEMultiBlockBase.class, "mInputHatches")
                .get(f.machine);
            buses.add(f.bus);
            tanks.add(f.first);
            tanks.add(f.second);
            for (int i = 0; i < 8; i++) {
                var port = new MTEHatchInputBus("discovery_" + i, 2, new String[0], null);
                bind(port, f.world);
                buses.add(port);
            }
            check(
                !CenterHatchIO.canSkipEmptyAdmission(buses, tanks, Collections.emptyList(), null, null),
                "non-empty physical buses cannot skip single-tick admission");
            CenterHatchIO.InputSnapshot snapshot = CenterHatchIO
                .captureSnapshot(buses, tanks, Collections.emptyList(), null, null);
            check(
                !snapshot.isEmpty() && snapshot.items().length == 2 && snapshot.fluids().length == 2,
                "single-tick captureSnapshot yields real ordered native item and fluid stocks");
            f.unchanged("single-tick snapshot capture never debits physical sources");

            List<MTEHatchInputBus> emptyBuses = Collections.singletonList(buses.get(1));
            check(
                CenterHatchIO
                    .canSkipEmptyAdmission(emptyBuses, Collections.emptyList(), Collections.emptyList(), null, null),
                "empty physical-only buses can skip admission");

            int[] grades = new int[CenterModule.values().length];
            grades[CenterModule.CRUSHER.ordinal()] = 1;
            var dry = f.machine.defaultGraphs(grades);
            check(
                dry == f.machine.defaultGraphs(grades.clone()),
                "unchanged default routing reuses the compiled graph");
            grades[CenterModule.WASHER.ordinal()] = 1;
            var wet = f.machine.defaultGraphs(grades);
            check(
                wet != dry && wet.get(0).nodes.size() == 2,
                "a new routing capability builds a different default graph");
            grades[CenterModule.CRUSHER.ordinal()] = 0;
            check(
                f.machine.defaultGraphs(grades)
                    .isEmpty(),
                "absent crushing capability does not reuse a live default");
        }
    }

    @SuppressWarnings("unchecked")
    private static void physicalBeforeMeAndNativePayment() throws Exception {
        try (Fixture f = new Fixture()) {
            CenterHatchIO.InputSnapshot snapshot = f.capture();
            CenterPlanner.Batch bill = bill(
                Arrays.asList(tagged(6, "ore")),
                Arrays.asList(water(70, "process"), water(10, "process")));
            List<CenterPhase2Logic.DebitOperation> ops = snapshot.buildAtomicDebits(bill);
            check(
                ops != null && ops.size() == 4,
                "single-tick buildAtomicDebits combines native item slots and repeated fluid demands");
            f.unchanged("building atomic debits leaves all physical sources untouched before execution");

            // Verify Phase 1 (physical item -> physical fluid) strictly precedes Phase 2 (ME item -> ME fluid).
            CenterHatchIO.InputSnapshot mixed = f.capture();
            Class<?> meItemClass = nested(CenterHatchIO.class, "MeItemSlot");
            Class<?> meFluidClass = nested(CenterHatchIO.class, "MeFluidSlot");
            Class<?> itemStockClass = nested(CenterHatchIO.class, "ItemSlotStock");
            Class<?> fluidStockClass = nested(CenterHatchIO.class, "FluidSlotStock");
            Object meItem = unsafe.allocateInstance(meItemClass);
            Object meFluid = unsafe.allocateInstance(meFluidClass);
            ItemStack meOre = tagged(12, "ore");
            FluidStack meWater = water(50, "process");
            Map<ItemId, List<Object>> itemStock = (Map<ItemId, List<Object>>) get(mixed, "itemStock");
            Map<Object, ItemStack> itemIdentity = (Map<Object, ItemStack>) get(mixed, "itemIdentity");
            Map<FluidId, List<Object>> fluidStock = (Map<FluidId, List<Object>>) get(mixed, "fluidStock");
            Map<Object, FluidStack> fluidIdentity = (Map<Object, FluidStack>) get(mixed, "fluidIdentity");
            itemStock.get(CenterPlanner.itemKey(meOre))
                .add(
                    construct(
                        itemStockClass,
                        new Class<?>[] { nested(CenterHatchIO.class, "ItemSlot"), int.class },
                        meItem,
                        12));
            itemIdentity.put(meItem, meOre);
            fluidStock.get(FluidId.create(meWater))
                .add(
                    construct(
                        fluidStockClass,
                        new Class<?>[] { nested(CenterHatchIO.class, "FluidSlot"), FluidStack.class, long.class },
                        meFluid,
                        meWater,
                        50L));
            fluidIdentity.put(meFluid, meWater);

            CenterPlanner.Batch mixedBill = bill(
                Collections.singletonList(tagged(12, "ore")),
                Collections.singletonList(water(125, "process")));
            List<CenterPhase2Logic.DebitOperation> mixedOps = mixed.buildAtomicDebits(mixedBill);
            check(
                mixedOps != null && mixedOps.size() == 6
                    && mixedOps.get(0).requested == 3L
                    && mixedOps.get(1).requested == 5L
                    && mixedOps.get(2).requested == 30L
                    && mixedOps.get(3).requested == 70L
                    && mixedOps.get(4).requested == 4L
                    && mixedOps.get(5).requested == 25L,
                "buildAtomicDebits orders physical items and fluids (Phase 1) strictly before ME items and fluids (Phase 2)");

            // Execute native physical debits and verify exact consumption and remainders.
            CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(ops);
            check(
                outcome.committed && outcome.rolledBackCleanly,
                "executeAtomicDebits commits valid physical item and fluid operations cleanly");
            check(
                f.bus.getStackInSlot(0) == null && f.bus.getStackInSlot(1).stackSize == 2
                    && f.first.getFluid() == null
                    && f.second.getFluid().amount == 20,
                "native payment empties exact sources and preserves remainders");

            // Depleted stock can no longer build the same bill.
            check(
                f.capture()
                    .buildAtomicDebits(bill) == null,
                "a paid allocation cannot build debits against already-depleted stock");

            // Explicit rollbackOperations restores all physical debits losslessly.
            check(
                CenterHatchIO.InputSnapshot.rollbackOperations(ops),
                "rollbackOperations succeeds for committed physical debits");
            f.unchanged("explicit rollbackOperations restores exact original item/fluid counts and NBT");
        }
    }

    private static void liveDepletionAndAtomicRollbackZeroLeak() throws Exception {
        // 1. Live item shortage on second slot rolls back first slot with 0 leak.
        try (Fixture f = new Fixture()) {
            CenterHatchIO.InputSnapshot snapshot = f.capture();
            List<CenterPhase2Logic.DebitOperation> ops = snapshot.buildAtomicDebits(
                bill(Collections.singletonList(tagged(6, "ore")), Collections.singletonList(water(80, "process"))));
            check(ops != null && ops.size() == 4, "item-rollback bill builds 4 atomic operations");
            f.bus.setInventorySlotContents(1, tagged(2, "ore"));
            CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(ops);
            check(
                !outcome.committed && outcome.rolledBackCleanly
                    && outcome.failedIndex == 1
                    && outcome.actualAtFailure == 2L,
                "second item slot shortage aborts atomically and rolls back cleanly");
            check(
                ItemStack.areItemStacksEqual(f.bus.getStackInSlot(0), tagged(3, "ore"))
                    && ItemStack.areItemStacksEqual(f.bus.getStackInSlot(1), tagged(2, "ore"))
                    && f.first.getFluid().amount == 30
                    && f.second.getFluid().amount == 70,
                "item depletion rollback leaves 0 item or fluid leak");
        }

        // 2. Live fluid shortage on second tank rolls back both item slots AND first fluid tank with 0 leak.
        try (Fixture f = new Fixture()) {
            CenterHatchIO.InputSnapshot snapshot = f.capture();
            List<CenterPhase2Logic.DebitOperation> ops = snapshot.buildAtomicDebits(
                bill(Collections.singletonList(tagged(6, "ore")), Collections.singletonList(water(80, "process"))));
            check(ops != null && ops.size() == 4, "fluid-rollback bill builds 4 atomic operations");
            f.second.setFillableStack(water(25, "process"));
            CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(ops);
            check(
                !outcome.committed && outcome.rolledBackCleanly
                    && outcome.failedIndex == 3
                    && outcome.actualAtFailure == 25L,
                "second fluid tank shortage aborts atomically and rolls back all prior debits cleanly");
            check(
                ItemStack.areItemStacksEqual(f.bus.getStackInSlot(0), tagged(3, "ore"))
                    && ItemStack.areItemStacksEqual(f.bus.getStackInSlot(1), tagged(5, "ore"))
                    && f.first.getFluid() != null
                    && f.first.getFluid().amount == 30
                    && f.first.getFluid()
                        .isFluidEqual(water(30, "process"))
                    && f.second.getFluid() != null
                    && f.second.getFluid().amount == 25
                    && f.second.getFluid()
                        .isFluidEqual(water(25, "process")),
                "fluid depletion rollback restores both item slots and both fluid tanks with 0 leak");
        }

        // 3. Invalidated tile before capture is excluded and cannot be debited.
        try (Fixture f = new Fixture()) {
            ((BaseMetaTileEntity) f.first.getBaseMetaTileEntity()).invalidate();
            CenterHatchIO.InputSnapshot snapshot = f.capture();
            check(
                snapshot.buildAtomicDebits(
                    bill(Collections.singletonList(tagged(6, "ore")), Collections.singletonList(water(80, "process"))))
                    == null,
                "invalidated native fluid tile is excluded from single-tick snapshot");
        }

        // 4. Owner replacement on tile fails rollback cleanly without corrupting the new owner.
        try (Fixture f = new Fixture()) {
            CenterHatchIO.InputSnapshot snapshot = f.capture();
            List<CenterPhase2Logic.DebitOperation> ops = snapshot
                .buildAtomicDebits(bill(Collections.singletonList(tagged(6, "ore")), Collections.emptyList()));
            check(ops != null && ops.size() == 2, "owner-replacement bill builds 2 item operations");
            IGregTechTileEntity sameTile = f.bus.getBaseMetaTileEntity();
            MTEHatchInputBus replacement = new MTEHatchInputBus("admission_replacement", 1, new String[0], null);
            replacement.setBaseMetaTileEntity(sameTile);
            replacement.setInventorySlotContents(0, tagged(3, "ore"));
            replacement.setInventorySlotContents(1, tagged(1, "ore"));
            check(
                replacement.isValid() && sameTile.getMetaTileEntity() == replacement,
                "replacement fixture retains a live native tile with a new valid inventory owner");
            CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(ops);
            check(
                !outcome.committed && !outcome.rolledBackCleanly,
                "owner replacement reports dirty rollback so controller quarantines admissionFault");
        }
    }

    private static void shortagesNeverPay() throws Exception {
        for (boolean fluidShortage : new boolean[] { false, true }) {
            try (Fixture f = new Fixture()) {
                CenterHatchIO.InputSnapshot snapshot = f.capture();
                CenterPlanner.Batch bill = bill(
                    Collections.singletonList(tagged(fluidShortage ? 6 : 9, "ore")),
                    Collections.singletonList(water(fluidShortage ? 101 : 80, "process")));
                check(
                    snapshot.buildAtomicDebits(bill) == null,
                    "insufficient " + (fluidShortage ? "fluid" : "item") + " stock rejects debit allocation");
                f.unchanged("shortage rejection leaves every original source untouched");
            }
        }
    }

    private static void faultIsolationAndReloadRetainsFault() throws Exception {
        try (Fixture f = new Fixture()) {
            IGregTechTileEntity te = f.machine.getBaseMetaTileEntity();
            ((BaseMetaTileEntity) te).mTickTimer = 10L;
            te.setOwnerName("owner");
            te.setOwnerUuid(UUID.randomUUID());
            f.world.tiles.put(key(te.getXCoord(), te.getYCoord(), te.getZCoord()), (TileEntity) te);

            // Quarantine sets structured CenterAdmissionFault, deactivates controller, and surfaces fault status.
            invoke(
                f.machine,
                "quarantineSingleTickFault",
                new Class<?>[] { IGregTechTileEntity.class, CenterAdmissionFault.FaultStage.class, long.class,
                    String.class, List.class, boolean.class },
                te,
                CenterAdmissionFault.FaultStage.DEBIT_ROLLBACK,
                2L,
                "gtsr.orecenter.fault.rollback_failed",
                Collections.emptyList(),
                true);
            CenterAdmissionFault quarantined = (CenterAdmissionFault) get(f.machine, "admissionFault");
            check(
                quarantined != null && quarantined.stage == CenterAdmissionFault.FaultStage.DEBIT_ROLLBACK
                    && quarantined.hasUnresolvedDebt
                    && !te.isActive(),
                "quarantineSingleTickFault isolates failure into CenterAdmissionFault and deactivates controller");
            NBTTagCompound faultStatus = f.machine.operationStatus();
            check(
                faultStatus.getBoolean("PaymentFault") && !faultStatus.getBoolean("Active")
                    && "DEBIT_ROLLBACK".equals(faultStatus.getString("FaultStage"))
                    && quarantined.faultId.toString()
                        .equals(faultStatus.getString("FaultId"))
                    && faultStatus.getBoolean("FaultHasDebt"),
                "operationStatus exposes structured FaultStage, FaultId, and FaultHasDebt when admissionFault is active");

            EntityPlayer unauthorized = testPlayer(
                f.world,
                "intruder",
                UUID.randomUUID(),
                false,
                te.getXCoord() + 0.5,
                te.getYCoord() + 0.5,
                te.getZCoord() + 0.5);
            EntityPlayer op = testPlayer(
                f.world,
                "operator",
                UUID.randomUUID(),
                true,
                te.getXCoord() + 0.5,
                te.getYCoord() + 0.5,
                te.getZCoord() + 0.5);
            check(
                f.machine.clearAdmissionFault(unauthorized, quarantined.faultId)
                    == CenterAdmissionFault.FaultResolutionResult.DENIED_UNAUTHORIZED,
                "unauthorized player cannot clear admissionFault");
            check(
                f.machine.writeOffAdmissionFault(op, UUID.randomUUID())
                    == CenterAdmissionFault.FaultResolutionResult.DENIED_STALE_OR_MISMATCH_ID,
                "mismatched faultId is rejected");
            check(
                f.machine.clearAdmissionFault(op, quarantined.faultId)
                    == CenterAdmissionFault.FaultResolutionResult.DENIED_DEBT_REQUIRES_WRITEOFF,
                "unresolved debt rejects plain clearAdmissionFault and requires writeOffAdmissionFault");
            check(
                f.machine.writeOffAdmissionFault(op, quarantined.faultId)
                    == CenterAdmissionFault.FaultResolutionResult.WRITTEN_OFF
                    && get(f.machine, "admissionFault") == null
                    && !f.machine.operationStatus()
                        .getBoolean("PaymentFault"),
                "writeOffAdmissionFault clears quarantined debt fault with matching faultId");
            check(
                f.machine.writeOffAdmissionFault(op, quarantined.faultId)
                    == CenterAdmissionFault.FaultResolutionResult.DENIED_NO_ACTIVE_FAULT,
                "fault resolution is single-use and rejects replay");

            // Non-debt fault can be cleared via clearAdmissionFault.
            invoke(
                f.machine,
                "quarantineSingleTickFault",
                new Class<?>[] { IGregTechTileEntity.class, CenterAdmissionFault.FaultStage.class, long.class,
                    String.class, List.class, boolean.class },
                te,
                CenterAdmissionFault.FaultStage.WINDOW_CLOSE,
                0L,
                "gtsr.orecenter.fault.window_close",
                Collections.emptyList(),
                false);
            CenterAdmissionFault noDebt = (CenterAdmissionFault) get(f.machine, "admissionFault");
            check(
                noDebt != null && !noDebt.hasUnresolvedDebt
                    && f.machine.clearAdmissionFault(op, noDebt.faultId)
                        == CenterAdmissionFault.FaultResolutionResult.CLEARED
                    && get(f.machine, "admissionFault") == null,
                "clearAdmissionFault clears quarantined non-debt fault");

            // Reload clears transient state with no partial-commit residue.
            NBTTagCompound saved = new NBTTagCompound();
            f.machine.saveNBTData(saved);
            f.machine.loadNBTData(saved);
            check(
                get(f.machine, "paidOutput") == null && f.machine.mOutputItems == null,
                "same-controller reload leaves no transient unpaid output residue");
            MTEMineralIntegrationCenter loaded = center(f.world);
            loaded.loadNBTData(saved);
            check(
                get(loaded, "paidOutput") == null && loaded.mOutputItems == null,
                "fresh-controller reload cannot restore or publish an unpaid bill");
            f.unchanged("reloading idle controller cannot debit fixture sources");

            // Legacy v1 partial-payment fault migrates on load, survives save/load, does not alias caller NBT, and
            // blocks tickBatch.
            NBTTagCompound legacyFault = new NBTTagCompound();
            legacyFault.setString("Reason", "item");
            legacyFault.setInteger("ActualAtFailure", 2);
            legacyFault.setLong("Sequence", 7);
            NBTTagList receipts = new NBTTagList();
            NBTTagCompound receipt = tagged(3, "ore").writeToNBT(new NBTTagCompound());
            receipt.setInteger("Requested", 3);
            receipt.setInteger("Paid", 2);
            receipts.appendTag(receipt);
            legacyFault.setTag("Items", receipts);
            NBTTagCompound withFault = new NBTTagCompound();
            loaded.saveNBTData(withFault);
            withFault.setTag("CenterAdmissionFault", legacyFault.copy());

            MTEMineralIntegrationCenter recovered = center(f.world);
            recovered.loadNBTData(withFault);
            CenterAdmissionFault migrated = (CenterAdmissionFault) get(recovered, "admissionFault");
            check(
                migrated != null && migrated.stage == CenterAdmissionFault.FaultStage.LEGACY
                    && migrated.faultId != null
                    && migrated.hasUnresolvedDebt,
                "legacy v1 admission fault migrates into structured CenterAdmissionFault on load");
            withFault.getCompoundTag("CenterAdmissionFault")
                .setString("Reason", "caller-mutated");
            check(migrated.equals(get(recovered, "admissionFault")), "loaded fault does not alias caller-owned NBT");
            invoke(
                recovered,
                "tickBatch",
                new Class<?>[] { IGregTechTileEntity.class, long.class },
                recovered.getBaseMetaTileEntity(),
                1L);
            check(
                migrated.equals(get(recovered, "admissionFault")) && recovered.mOutputItems == null,
                "natural batch entry preserves the fault and cannot publish unpaid outputs");
            NBTTagCompound resaved = new NBTTagCompound();
            recovered.saveNBTData(resaved);
            CenterAdmissionFault reloaded = CenterAdmissionFault
                .fromNBT(resaved.getCompoundTag("CenterAdmissionFault"));
            check(migrated.equals(reloaded), "migrated fault remains cleanly serializable after automatic batch entry");
            f.unchanged("a restored payment fault cannot replay physical debits");
        }
    }

    private static EntityPlayer testPlayer(SparseWorld world, String name, UUID id, boolean op, double x, double y,
        double z) throws Exception {
        TestPlayer player = (TestPlayer) unsafe.allocateInstance(TestPlayer.class);
        player.profile = new GameProfile(id, name);
        player.op = op;
        player.worldObj = world;
        player.posX = x;
        player.posY = y;
        player.posZ = z;
        return player;
    }

    private static final class TestPlayer extends com.miaokatze.gtsr.BaseFixturePlayer {

        GameProfile profile;
        boolean op;

        @Override
        public GameProfile getGameProfile() {
            return profile;
        }

        @Override
        public UUID getUniqueID() {
            return profile.getId();
        }

        @Override
        public String getCommandSenderName() {
            return profile.getName();
        }

        @Override
        public boolean canCommandSenderUseCommand(int permissionLevel, String commandName) {
            return op;
        }

        @Override
        public ChunkCoordinates getPlayerCoordinates() {
            return new ChunkCoordinates((int) posX, (int) posY, (int) posZ);
        }
    }

    private static CenterPlanner.Batch bill(List<ItemStack> items, List<FluidStack> fluids) throws Exception {
        CenterPlanner.Batch batch = (CenterPlanner.Batch) unsafe.allocateInstance(CenterPlanner.Batch.class);
        set(batch, "consumed", items);
        set(batch, "consumedFluids", fluids);
        set(batch, "outputs", Collections.singletonList(new ItemStack(Items.iron_ingot, 2)));
        return batch;
    }

    private static ItemStack tagged(int amount, String origin) {
        return taggedStr(Items.iron_ingot, amount, "origin", origin);
    }

    private static FluidStack water(int amount, String origin) {
        return taggedFluid(FluidRegistry.WATER, amount, "origin", origin);
    }

    private static BaseMetaTileEntity bind(MetaTileEntity hatch, SparseWorld world) {
        BaseMetaTileEntity tile = new BaseMetaTileEntity();
        tile.setWorldObj(world);
        tile.yCoord = 80;
        hatch.setBaseMetaTileEntity(tile);
        check(hatch.isValid(), "admission fixture uses native inventory/fluid methods on a live base tile");
        return tile;
    }

    private static final class Fixture implements AutoCloseable {

        final SparseWorld world;
        final MTEMineralIntegrationCenter machine;
        final MTEHatchInputBus bus;
        final MTEHatchInput first, second;

        Fixture() throws Exception {
            world = world();
            machine = center(world);
            bus = new MTEHatchInputBus("admission_input", 1, new String[0], null);
            first = new MTEHatchInput("admission_fluid_a", 1, new String[0], null);
            second = new MTEHatchInput("admission_fluid_b", 1, new String[0], null);
            bind(bus, world);
            bind(first, world);
            bind(second, world);
            bus.setInventorySlotContents(0, tagged(3, "ore"));
            bus.setInventorySlotContents(1, tagged(5, "ore"));
            first.setFillableStack(water(30, "process"));
            second.setFillableStack(water(70, "process"));
        }

        CenterHatchIO.InputSnapshot capture() {
            return CenterHatchIO.captureSnapshot(
                Collections.singletonList(bus),
                Arrays.asList(first, second),
                Collections.emptyList(),
                null,
                null);
        }

        void unchanged(String label) {
            check(
                ItemStack.areItemStacksEqual(bus.getStackInSlot(0), tagged(3, "ore"))
                    && ItemStack.areItemStacksEqual(bus.getStackInSlot(1), tagged(5, "ore"))
                    && first.getFluid() != null
                    && first.getFluid().amount == 30
                    && first.getFluid()
                        .isFluidEqual(water(30, "process"))
                    && second.getFluid() != null
                    && second.getFluid().amount == 70
                    && second.getFluid()
                        .isFluidEqual(water(70, "process")),
                label);
        }

        @Override
        public void close() {
            CenterClaims.unload(world);
        }
    }
}
