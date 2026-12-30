// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.recovery;

import java.util.List;

import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtsr.common.machine.MTECriticalMachine;
import com.miaokatze.gtsr.common.machine.MTEMegaSteamTurbineArray;
import com.miaokatze.gtsr.common.machine.MTESpacetimeCalibration;
import com.miaokatze.gtsr.common.machine.base.MTEHubArrayBase;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;

import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.structure.error.StructureError;

/** Reload protection uses GT's startup clock; it never substitutes a cached structure verdict. */
public final class GtsrStructureRecovery {

    private static final String KEY = "GtsrStructureRecovery";

    private GtsrStructureRecovery() {}

    /** Only controllers with an explicit asynchronous structure or footprint check can defer a verdict. */
    public static int graceTicks(MTEMultiBlockBase machine) {
        if (machine instanceof MTECriticalMachine || machine instanceof MTEMineralIntegrationCenter
            || machine instanceof MTEMegaSteamTurbineArray) return 2400;
        if (machine instanceof MTESpacetimeCalibration) return 600;
        if (machine instanceof MTEHubArrayBase<?>) return 200;
        return 0;
    }

    public static State createState(MTEMultiBlockBase machine) {
        return graceTicks(machine) > 0 ? new State() : null;
    }

    public static State state(MTEMultiBlockBase machine) {
        return machine instanceof IGtsrStructureRecovery owner ? owner.gtsr$getStructureRecovery() : null;
    }

    public static boolean isRecovering(MTEMultiBlockBase machine) {
        if (machine instanceof IGtsrStructureRecovery owner && owner.gtsr$isWaitingForChunk()) return true;
        if (machine == null || machine.mStartUpCheck < 0) return false;
        State state = state(machine);
        return state != null ? state.active : !machine.mMachine;
    }

    /** Unknown chunk/interface availability suspends paid work even after the heat grace expires. */
    public static boolean isUnknownStructurePause(MTEMultiBlockBase machine) {
        if (machine instanceof IGtsrStructureRecovery owner && owner.gtsr$isWaitingForChunk()) return true;
        State state = state(machine);
        return state != null && state.unknown && state.phase != State.DAMAGED;
    }

    /** Custom structure/resource checks call this before returning an inconclusive result. */
    public static void markUnknown(MTEMultiBlockBase machine) {
        State state = state(machine);
        if (state == null) return;
        state.unknown = true;
        if (!state.active && state.phase == State.VERIFIED) {
            state.active = true;
            state.phase = State.PENDING;
            machine.mStartUpCheck = graceTicks(machine);
            if (machine.mUpdate <= 0) machine.mUpdate = 20;
        }
    }

    /** Only positive evidence of damage may terminate reload protection early. */
    public static void confirmedDamage(MTEMultiBlockBase machine) {
        State state = state(machine);
        if (state != null) {
            state.active = false;
            state.phase = State.DAMAGED;
            machine.mStartUpCheck = -1;
        }
    }

    public static final class State {

        public static final int PENDING = 1, VERIFIED = 2, EXPIRED = 3, DAMAGED = 4;
        public int phase;
        public boolean active;
        public boolean unknown;
        public List<StructureError> checkErrors;

        /** Only the error list owned by the current GT check can pause a complete machine. */
        public void unknownPiece(MTEMultiBlockBase machine, List<StructureError> errors) {
            if (errors != null && errors == checkErrors) markUnknown(machine);
        }

        public void load(MTEMultiBlockBase machine, NBTTagCompound nbt) {
            NBTTagCompound saved = nbt.getCompoundTag(KEY);
            int previous = saved.getInteger("Phase");
            phase = previous == EXPIRED || previous == DAMAGED ? previous : PENDING;
            active = phase == PENDING;
            machine.mStartUpCheck = !active ? -1
                : previous == PENDING || saved.getBoolean("Pending")
                    ? Math.max(0, Math.min(graceTicks(machine), saved.getInteger("Startup")))
                    : graceTicks(machine);
            machine.mUpdate = previous == PENDING && saved.hasKey("Update")
                ? Math.max(1, Math.min(20, saved.getInteger("Update")))
                : 1;
            unknown = false;
            checkErrors = null;
        }

        public void save(MTEMultiBlockBase machine, NBTTagCompound nbt) {
            NBTTagCompound saved = new NBTTagCompound();
            saved.setInteger("Phase", active && machine.mStartUpCheck < 0 ? EXPIRED : phase);
            saved.setInteger("Startup", Math.max(0, machine.mStartUpCheck));
            saved.setInteger("Update", Math.max(1, machine.mUpdate));
            nbt.setTag(KEY, saved);
        }
    }
}
