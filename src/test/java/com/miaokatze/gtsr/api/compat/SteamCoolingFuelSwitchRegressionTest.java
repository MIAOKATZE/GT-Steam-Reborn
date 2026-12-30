// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.api.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.steam.SteamFuelAccount;

/**
 * Pure-Java regression tests for Stage 2A steam cooling fuel-switch guard (D1),
 * {@link SteamFuelAccount#takeCoolant(int)} clamping, incompatible-hatch deadlock prevention,
 * and conditional {@code markDirty()} in {@code SteamMultiMachineBaseGTNLMixin}.
 */
class SteamCoolingFuelSwitchRegressionTest {

    private static final class StubCoolingHatch implements ICoolingHatch {

        boolean valid = true;
        int capacity;
        int receivedWater;

        StubCoolingHatch(boolean valid, int capacity) {
            this.valid = valid;
            this.capacity = capacity;
        }

        @Override
        public boolean isValid() {
            return valid;
        }

        @Override
        public void updateTexture(int aCasingIndex) {}

        @Override
        public int pushCoolingWater(int waterAmount) {
            int accepted = Math.min(Math.max(0, waterAmount), capacity - receivedWater);
            receivedWater += accepted;
            return accepted;
        }
    }

    private static final class StubPressureHatch implements IPressureSteamCoolingHatch {

        boolean valid = true;
        int capacity;
        int receivedSteam;

        StubPressureHatch(boolean valid, int capacity) {
            this.valid = valid;
            this.capacity = capacity;
        }

        @Override
        public boolean isValid() {
            return valid;
        }

        @Override
        public void updateTexture(int aCasingIndex) {}

        @Override
        public int pushCoolingWater(int waterAmount) {
            return 0;
        }

        @Override
        public int pushCoolingSteam(int superheatedSteamConsumed) {
            int accepted = Math.min(Math.max(0, superheatedSteamConsumed), capacity - receivedSteam);
            receivedSteam += accepted;
            return accepted;
        }
    }

    private static final class StubHolder implements ICoolingHatchHolder {

        final ArrayList<ICoolingHatch> coolingHatches = new ArrayList<>();
        final ArrayList<IPressureSteamCoolingHatch> pressureHatches = new ArrayList<>();
        long accumulatedSteam;
        long pendingSuperheatedSteam;

        @Override
        public ArrayList<? extends ICoolingHatch> gtsr$getCoolingHatches() {
            return coolingHatches;
        }

        @Override
        public ArrayList<? extends IPressureSteamCoolingHatch> gtsr$getPressureHatches() {
            return pressureHatches;
        }

        @Override
        public long gtsr$getAccumulatedSteam() {
            return accumulatedSteam;
        }

        @Override
        public void gtsr$setAccumulatedSteam(long value) {
            accumulatedSteam = value;
        }

        @Override
        public long gtsr$getPendingSuperheatedSteam() {
            return pendingSuperheatedSteam;
        }

        @Override
        public void gtsr$setPendingSuperheatedSteam(long value) {
            pendingSuperheatedSteam = value;
        }
    }

    private static SteamFuelAccount accountWithPending(SteamFuel fuel, long units) {
        SteamFuelAccount account = new SteamFuelAccount();
        long creditAmount = fuel.condenses() ? units * SteamFuelAccount.STEAM_PER_WATER : units;
        account.credit(fuel, creditAmount, 1);
        assertTrue(account.spend(fuel, creditAmount, 1, true));
        assertTrue(account.pendingCoolant() > 0);
        return account;
    }

    @Test
    void takeCoolantIgnoresNonPositiveAndClampsAtZero() {
        SteamFuelAccount account = accountWithPending(SteamFuel.SUPERHEATED, 25);
        assertEquals(25L, account.pendingCoolant());

        account.takeCoolant(0);
        assertEquals(25L, account.pendingCoolant());

        account.takeCoolant(-100);
        assertEquals(25L, account.pendingCoolant());

        account.takeCoolant(10);
        assertEquals(15L, account.pendingCoolant());

        account.takeCoolant(Integer.MAX_VALUE);
        assertEquals(0L, account.pendingCoolant());
    }

    @Test
    void prepareFuelSwitchFlushesSameAndDifferentFuelAndProceedsWhenDrained() {
        SteamFuelAccount account = accountWithPending(SteamFuel.STEAM, 5);
        StubHolder holder = new StubHolder();
        StubCoolingHatch hatch = new StubCoolingHatch(true, 100);
        holder.coolingHatches.add(hatch);

        assertTrue(SteamCoolingSupport.prepareFuelSwitch(holder, account, SteamFuel.SUPERHEATED, true));
        assertEquals(0L, account.pendingCoolant());
        assertEquals(5, hatch.receivedWater);

        SteamFuelAccount superheated = accountWithPending(SteamFuel.SUPERHEATED, 12);
        StubHolder pressureHolder = new StubHolder();
        StubPressureHatch pressureHatch = new StubPressureHatch(true, 100);
        pressureHolder.pressureHatches.add(pressureHatch);

        assertTrue(SteamCoolingSupport.prepareFuelSwitch(pressureHolder, superheated, SteamFuel.STEAM, true));
        assertEquals(0L, superheated.pendingCoolant());
        assertEquals(12, pressureHatch.receivedSteam);
    }

    @Test
    void prepareFuelSwitchBlocksOnFullOrInvalidCompatibleHatchOrUnformedStructure() {
        // Full valid compatible hatch blocks and preserves remaining coolant.
        SteamFuelAccount fullAccount = accountWithPending(SteamFuel.STEAM, 10);
        StubHolder fullHolder = new StubHolder();
        fullHolder.coolingHatches.add(new StubCoolingHatch(true, 4));
        assertFalse(SteamCoolingSupport.prepareFuelSwitch(fullHolder, fullAccount, SteamFuel.SUPERHEATED, true));
        assertEquals(6L, fullAccount.pendingCoolant());

        // Invalid/unloaded compatible hatch blocks even when structureFormed is true.
        SteamFuelAccount unloadedAccount = accountWithPending(SteamFuel.STEAM, 10);
        StubHolder unloadedHolder = new StubHolder();
        unloadedHolder.coolingHatches.add(new StubCoolingHatch(false, 100));
        assertFalse(
            SteamCoolingSupport.prepareFuelSwitch(unloadedHolder, unloadedAccount, SteamFuel.SUPERHEATED, true));
        assertEquals(10L, unloadedAccount.pendingCoolant());

        // Unformed structure blocks even when hatch lists are empty.
        SteamFuelAccount unformedAccount = accountWithPending(SteamFuel.SUPERHEATED, 10);
        StubHolder emptyHolder = new StubHolder();
        assertFalse(SteamCoolingSupport.prepareFuelSwitch(emptyHolder, unformedAccount, SteamFuel.STEAM, false));
        assertEquals(10L, unformedAccount.pendingCoolant());

        // Formed structure with confirmed zero cooling hatches permits proceeding.
        assertTrue(SteamCoolingSupport.prepareFuelSwitch(emptyHolder, unformedAccount, SteamFuel.STEAM, true));
    }

    @Test
    void prepareFuelSwitchDoesNotDeadlockWhenOnlyIncompatibleHatchesAreBound() {
        // SUPERHEATED pending coolant with only a water-only ICoolingHatch must not deadlock.
        SteamFuelAccount superheatedAccount = accountWithPending(SteamFuel.SUPERHEATED, 10);
        StubHolder waterOnlyHolder = new StubHolder();
        waterOnlyHolder.coolingHatches.add(new StubCoolingHatch(true, 100));
        assertTrue(SteamCoolingSupport.prepareFuelSwitch(waterOnlyHolder, superheatedAccount, SteamFuel.STEAM, true));
        assertEquals(10L, superheatedAccount.pendingCoolant());

        // STEAM pending coolant with only a non-HP IPressureSteamCoolingHatch must not deadlock.
        SteamFuelAccount steamAccount = accountWithPending(SteamFuel.STEAM, 10);
        StubHolder pressureOnlyHolder = new StubHolder();
        pressureOnlyHolder.pressureHatches.add(new StubPressureHatch(true, 100));
        assertTrue(
            SteamCoolingSupport.prepareFuelSwitch(pressureOnlyHolder, steamAccount, SteamFuel.SUPERHEATED, true));
        assertEquals(10L, steamAccount.pendingCoolant());

        // SUPERCRITICAL pending coolant with both water-only and basic pressure hatches must not deadlock.
        SteamFuelAccount supercriticalAccount = accountWithPending(SteamFuel.SUPERCRITICAL, 10);
        StubHolder incompatibleBoth = new StubHolder();
        incompatibleBoth.coolingHatches.add(new StubCoolingHatch(true, 100));
        incompatibleBoth.pressureHatches.add(new StubPressureHatch(true, 100));
        assertTrue(
            SteamCoolingSupport.prepareFuelSwitch(incompatibleBoth, supercriticalAccount, SteamFuel.STEAM, true));
        assertEquals(10L, supercriticalAccount.pendingCoolant());
    }

    @Test
    void gtnlAndSteamCallersUsePrepareFuelSwitchAndGuardMarkDirty() throws IOException {
        String gtnlMixin = new String(
            Files.readAllBytes(
                Paths.get("src/main/java/com/miaokatze/gtsr/mixin/gtnl/SteamMultiMachineBaseGTNLMixin.java")),
            StandardCharsets.UTF_8);
        assertTrue(
            gtnlMixin
                .contains("SteamCoolingSupport.prepareFuelSwitch(cooling, gtsr$steamAccount, fuel, self.mMachine)"),
            "GTNL mixin must guard GTSR fuel payment with prepareFuelSwitch");
        assertTrue(
            gtnlMixin
                .contains("SteamCoolingSupport.prepareFuelSwitch(cooling, gtsr$steamAccount, null, self.mMachine)"),
            "GTNL mixin must guard native compressed-steam fallback with prepareFuelSwitch");
        assertTrue(
            gtnlMixin.contains("if (gtsr$steamAccount.pendingCoolant() != pendingBefore)"),
            "GTNL mixin must only call markDirty() when pendingCoolant actually changed");

        String steamBaseMixin = new String(
            Files.readAllBytes(Paths.get("src/main/java/com/miaokatze/gtsr/mixin/MTESteamMultiBaseMixin.java")),
            StandardCharsets.UTF_8);
        assertTrue(
            steamBaseMixin.contains("SteamCoolingSupport.prepareFuelSwitch(this, gtsr$fuelAccount, fuel, mMachine)"),
            "MTESteamMultiBaseMixin must use prepareFuelSwitch");

        String fluidDrill = new String(
            Files.readAllBytes(Paths.get("src/main/java/com/miaokatze/gtsr/common/machine/MTESteamFluidDrill.java")),
            StandardCharsets.UTF_8);
        assertTrue(
            fluidDrill.contains("SteamCoolingSupport.prepareFuelSwitch(cooling, fuelAccount, candidate, mMachine)"),
            "MTESteamFluidDrill must use prepareFuelSwitch");
    }
}
