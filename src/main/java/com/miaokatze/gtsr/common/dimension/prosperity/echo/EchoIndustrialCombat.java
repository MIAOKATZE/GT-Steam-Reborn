// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;

/** Server lifecycle shared by DC-02 and DC-08. Each body owns only its own timers and active geometry. */
abstract class EchoIndustrialCombat {

    int exposed;

    /** Only two watcher changes per exposure. New trackers can recover the pose from the low 31 world-clock bits. */
    final void startExposure(EntityOldEcho owner, int ticks) {
        exposed = ticks;
        owner.getDataWatcher()
            .updateObject(16, stamp(owner.worldObj.getTotalWorldTime()));
    }

    final void advanceExposure(EntityOldEcho owner) {
        if (exposed > 0 && --exposed == 0) owner.getDataWatcher()
            .updateObject(16, 0);
    }

    static int stamp(long now) {
        return Integer.MIN_VALUE | (int) now;
    }

    static int remaining(int stamp, long now, int length) {
        if (stamp >= 0) return 0;
        // Sign-extend the modular difference. Slightly early client clocks should still see the opening pose.
        int age = ((int) now - stamp) << 1 >> 1;
        return Math.max(0, length - Math.max(0, age));
    }

    abstract void tick(EntityPlayer target);

    abstract void tickTimers();

    abstract void damaged(DamageSource source, boolean ranged);

    abstract void enteredPhase();

    abstract void cancel();

    abstract void write(NBTTagCompound tag);

    abstract void read(NBTTagCompound tag);

    abstract void onStartTracking(EntityPlayerMP viewer);

    abstract void begin(int slot, EntityPlayer target);

    abstract EchoIndustrialCombat nextRound();

    abstract CombatGeometry[] footprints();

    boolean brace() {
        return false;
    }

    boolean canInterruptBrood() {
        return false;
    }

    boolean hasHiveActivity() {
        return false;
    }

    boolean invulnerable() {
        return false;
    }

    static boolean unlocked(boolean hive, int phase, int slot) {
        return hive ? HiveCombat.unlocked(phase, slot) : FoundryCombat.unlocked(phase, slot);
    }

    static int amount(boolean hive, int slot, int beat, int phase) {
        return hive ? HiveCombat.amount(slot, beat, phase) : FoundryCombat.amount(slot, beat, phase);
    }
}
