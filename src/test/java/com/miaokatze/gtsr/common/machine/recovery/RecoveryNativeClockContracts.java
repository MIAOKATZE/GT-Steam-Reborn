// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.recovery;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;

import java.lang.reflect.Method;
import java.util.ArrayList;

import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtsr.common.machine.MTEHeavySteamTurbine;
import com.miaokatze.gtsr.common.machine.MTELargeCokeOven;
import com.miaokatze.gtsr.common.machine.MTEMegaSteamTurbineArray;
import com.miaokatze.gtsr.common.machine.MTESteamHubArray;

/** Persistence and owner-scope contract; native transformed tick behavior is covered by the runtime fixtures. */
public final class RecoveryNativeClockContracts {

    public static void main(String[] args) throws Exception {
        if (!com.miaokatze.gtsr.ContractSupport.enterNativeBootstrap(RecoveryNativeClockContracts.class, args)) return;
        Method setup = Class.forName("com.miaokatze.gtsr.loader.recipes.PortableWeaponRecipeContracts")
            .getDeclaredMethod("bootstrapGt");
        setup.setAccessible(true);
        setup.invoke(null);
        MTELargeCokeOven ordinary = new MTELargeCokeOven("ordinary_native_contract");
        check(GtsrStructureRecovery.createState(ordinary) == null, "ordinary machines retain GT lifecycle");
        check(GtsrStructureRecovery.createState(new Heavy()) == null, "heavy turbine owns its reload guard");
        int startup = ordinary.mStartUpCheck, update = ordinary.mUpdate;
        GtsrStructureRecovery.markUnknown(ordinary);
        GtsrStructureRecovery.confirmedDamage(ordinary);
        check(ordinary.mStartUpCheck == startup && ordinary.mUpdate == update, "GT clocks remain untouched");
        Machine machine = new Machine();
        check(GtsrStructureRecovery.graceTicks(machine) == 200, "hub budget");
        check(GtsrStructureRecovery.graceTicks(new Mega()) == 2400, "mega ancestor budget");
        GtsrStructureRecovery.State state = machine.gtsr$getStructureRecovery();
        state.load(machine, new NBTTagCompound());
        check(
            machine.mStartUpCheck == 200 && machine.mUpdate == 1,
            "fresh reload uses native startup and event clocks");
        check(GtsrStructureRecovery.isRecovering(machine), "pending reload is protected");
        machine.mStartUpCheck = 37;
        machine.mUpdate = 17;
        NBTTagCompound saved = new NBTTagCompound();
        state.save(machine, saved);
        state.load(machine, saved);
        check(machine.mStartUpCheck == 37, "save and load never renew a pending budget");
        check(
            machine.mUpdate == 17,
            "short sessions preserve the native event phase rather than skipping startup forever");
        state.save(machine, saved);
        state.load(machine, saved);
        check(machine.mStartUpCheck == 37, "repeated save and load retain the same remaining native clock");
        machine.mStartUpCheck = -1;
        state.save(machine, saved);
        state.load(machine, saved);
        check(!GtsrStructureRecovery.isRecovering(machine), "exhaustion cannot be renewed by reopening the world");
        check(state.phase == GtsrStructureRecovery.State.EXPIRED, "exhaustion is explicit in NBT");
        state.phase = GtsrStructureRecovery.State.VERIFIED;
        state.active = false;
        state.save(machine, saved);
        state.load(machine, saved);
        check(machine.mStartUpCheck == 200, "a successfully verified machine gets a new reload budget");
        GtsrStructureRecovery.confirmedDamage(machine);
        check(
            !GtsrStructureRecovery.isRecovering(machine) && machine.mStartUpCheck < 0,
            "positive damage revokes protection immediately");
        state.save(machine, saved);
        state.load(machine, saved);
        check(
            state.phase == GtsrStructureRecovery.State.DAMAGED && !state.active,
            "damage cannot be hidden by reopening the world");
        GtsrStructureRecovery.markUnknown(machine);
        check(
            !state.active && state.phase == GtsrStructureRecovery.State.DAMAGED,
            "damage cannot open another unknown window");
        state.phase = GtsrStructureRecovery.State.EXPIRED;
        GtsrStructureRecovery.markUnknown(machine);
        check(
            !state.active && state.phase == GtsrStructureRecovery.State.EXPIRED,
            "expired recovery cannot renew on another unknown sample");
        check(
            GtsrStructureRecovery.isUnknownStructurePause(machine) && !GtsrStructureRecovery.isRecovering(machine),
            "unknown paid work remains paused after the independent heat protection expires");
        GtsrStructureRecovery.confirmedDamage(machine);
        check(
            !GtsrStructureRecovery.isUnknownStructurePause(machine),
            "confirmed damage cannot suppress native structural shutdown");
        state.phase = GtsrStructureRecovery.State.VERIFIED;
        state.active = false;
        machine.mStartUpCheck = -10;
        machine.mMachine = false;
        state.unknown = false;
        state.checkErrors = new ArrayList<>();
        state.unknownPiece(machine, null);
        state.unknownPiece(machine, new ArrayList<>());
        check(
            !state.unknown && !state.active && machine.mStartUpCheck == -10,
            "a discarded auxiliary error list cannot pause a verified machine");
        state.unknownPiece(machine, state.checkErrors);
        check(state.unknown && state.active, "the formal piece opens recovery from a verified verdict");
        check(
            machine.mStartUpCheck == 200 && !machine.mMachine,
            "runtime recovery uses native startup without granting structure validity");
        machine.mStartUpCheck = 91;
        GtsrStructureRecovery.markUnknown(machine);
        check(machine.mStartUpCheck == 91, "repeated unknown samples cannot renew a runtime window");
        state.save(machine, saved);
        state.load(machine, saved);
        check(machine.mStartUpCheck == 91, "a runtime recovery window survives save and load without renewal");
        state.unknownPiece(machine, null);
        check(!state.unknown, "a direct probe outside a GT transaction cannot pause the machine");
        System.out.println("PASS native recovery persistence checks=" + checks());
    }

    public static final class Machine extends MTESteamHubArray implements IGtsrStructureRecovery {

        private final GtsrStructureRecovery.State recovery = GtsrStructureRecovery.createState(this);

        public Machine() {
            super("recovery_native_contract");
        }

        @Override
        public GtsrStructureRecovery.State gtsr$getStructureRecovery() {
            return recovery;
        }
    }

    private static final class Heavy extends MTEHeavySteamTurbine {

        private Heavy() {
            super("recovery_heavy_contract");
        }
    }

    private static final class Mega extends MTEMegaSteamTurbineArray {

        private Mega() {
            super("recovery_mega_contract");
        }
    }
}
