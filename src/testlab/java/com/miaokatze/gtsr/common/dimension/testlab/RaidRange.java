// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.monster.EntityIronGolem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.WeaponController;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;

/** Dedicated-server range. Only the connected pilot can operate the weapons. */
final class RaidRange {

    enum Stage {

        LM12_LOAD(WeaponKind.LM12, 0),
        LM12_FIRE(WeaponKind.LM12, 2),
        T20_LOAD(WeaponKind.T20, 0),
        T20_FIRE(WeaponKind.T20, 1),
        QLZ04_LOAD(WeaponKind.QLZ04, 0),
        QLZ04_FIRE(WeaponKind.QLZ04, 1),
        QLZ04_SCATTER(WeaponKind.QLZ04, 0),
        QLZ04_DRUM(WeaponKind.QLZ04, 0),
        QLZ04_DRUM_FIRE(WeaponKind.QLZ04, 2),
        QLZ04_STANDARD(WeaponKind.QLZ04, 0),
        P1017_LOAD(WeaponKind.SINGULARITY, 0),
        P1017_FIRE(WeaponKind.SINGULARITY, 1),
        P1225_EQUIP(WeaponKind.CONTAINMENT, 0),
        P1225_FIELD(WeaponKind.CONTAINMENT, 1),
        P1225_SWITCH(WeaponKind.CONTAINMENT, 0),
        P1225_BEAM(WeaponKind.CONTAINMENT, 33),
        P1225_EXPIRED(WeaponKind.CONTAINMENT, 0);

        final WeaponKind kind;
        final int minimumShots;

        Stage(WeaponKind kind, int minimumShots) {
            this.kind = kind;
            this.minimumShots = minimumShots;
        }

        static Stage at(int step) {
            return values()[step - 100];
        }

        boolean switching() {
            return this == QLZ04_SCATTER || this == QLZ04_DRUM || this == QLZ04_STANDARD || this == P1225_SWITCH;
        }

        boolean equip() {
            return minimumShots == 0 && !switching() && this != P1225_EXPIRED;
        }

        int mode() {
            if (this == QLZ04_DRUM || this == QLZ04_DRUM_FIRE) return WeaponMode.DRUM;
            if (this == QLZ04_SCATTER || this == P1225_SWITCH || this == P1225_BEAM || this == P1225_EXPIRED)
                return WeaponMode.ALTERNATE;
            return WeaponMode.STANDARD;
        }

        int magazine(int shots) {
            switch (kind) {
                case SINGULARITY:
                    return 1; // Wait for the real automatic reload as well.
                case CONTAINMENT:
                    return 0;
                case QLZ04:
                    return (mode() == WeaponMode.DRUM ? 8 : 12) - shots;
                default:
                    return kind.capacity - shots;
            }
        }

        int reserve(int shots, int qlzSpent) {
            switch (kind) {
                case SINGULARITY:
                    return 1 - shots;
                case CONTAINMENT:
                    return this == P1225_EQUIP ? 4 : this == P1225_FIELD || this == P1225_SWITCH ? 3 : 1;
                case QLZ04:
                    // Same gun and 60-round box through all three modes. Only shots may change their sum.
                    return 60 - qlzSpent - magazine(shots);
                default:
                    return kind.capacity - shots;
            }
        }
    }

    // Late GregTech ore generation can replace stone under the targets after the initial read-back.
    static final Block FLOOR = Blocks.iron_block;
    static final int LAST = 100 + Stage.values().length - 1;
    private static final int AMMO = 16;
    private int baseline, pulses, qlzStart;
    private long start, renewal;
    private EntityIronGolem target;
    private float initialHealth;

    static boolean supported(World world) {
        return world.getBlock(0, 170, 0) == FLOOR && world.getBlock(5, 170, 5) == FLOOR
            && world.getBlock(0, 170, 10) == FLOOR
            && world.getBlock(0, 170, 20) == FLOOR
            && world.getBlock(0, 170, 37) == FLOOR;
    }

    static int stock(EntityPlayer pilot, WeaponKind kind) {
        ItemStack pack = pilot.inventory.getStackInSlot(AMMO);
        if (pack == null) return 0;
        if (!PortableWeapons.matches(pack, kind, 0)) throw new IllegalStateException("Wrong ammo for " + kind);
        return kind == WeaponKind.SINGULARITY ? pack.stackSize : WeaponController.remaining(pack);
    }

    private static int serial(EntityPlayerMP pilot) {
        return pilot.getEntityData()
            .getInteger("gtsr.weaponShotSerial");
    }

    void begin(int step, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report) {
        Stage stage = Stage.at(step);
        report.put("stage", stage.name());
        if (target != null) target.setDead();
        target = null;
        baseline = serial(pilot);
        if (stage == Stage.QLZ04_LOAD) qlzStart = baseline;
        pulses = 0;
        report.put("serialBefore", baseline);
        if (stage.equip()) {
            ItemStack ammo = stage.kind == WeaponKind.SINGULARITY ? GTSRItemList.SteamEntangledSingularity.get(2)
                : new ItemStack(PortableWeapons.ammo[stage.kind.id], stage.kind == WeaponKind.CONTAINMENT ? 4 : 1);
            pilot.inventory.setInventorySlotContents(AMMO, ammo);
            pilot.inventory.setInventorySlotContents(
                pilot.inventory.currentItem,
                new ItemStack(PortableWeapons.weapons[stage.kind.id]));
            pilot.inventoryContainer.detectAndSendChanges();
        }
        report.put("reserveBefore", stock(pilot, stage.kind));
        if (stage.minimumShots == 0) return;
        // The 24-block field must clear both the observer and the next, much closer beam target.
        int distance = stage == Stage.P1225_FIELD ? 37
            : stage == Stage.P1225_BEAM || stage == Stage.P1017_FIRE ? 10 : 20;
        if (pilot.worldObj.getBlock(0, 170, distance) != FLOOR)
            throw new IllegalStateException("Unsupported target position at z=" + distance);
        target = new EntityIronGolem(pilot.worldObj);
        target.setPlayerCreated(true);
        target.setPosition(pilot.posX, pilot.posY, pilot.posZ + distance);
        target.getEntityAttribute(SharedMonsterAttributes.movementSpeed)
            .setBaseValue(0);
        target.getEntityAttribute(SharedMonsterAttributes.maxHealth)
            .setBaseValue(1000);
        target.setHealth(target.getMaxHealth());
        if (!pilot.worldObj.spawnEntityInWorld(target)) throw new IllegalStateException("Range target rejected");
        initialHealth = target.getHealth();
        report.put("target", target.getEntityId());
        report.put("hpBefore", initialHealth);
    }

    boolean ready(int step, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report) {
        Stage stage = Stage.at(step);
        ItemStack gun = pilot.getHeldItem();
        if (PortableWeapons.kind(gun) != stage.kind || !pilot.isEntityAlive() || !watch.isEntityAlive())
            throw new IllegalStateException("Range players or held gun changed during " + stage);
        int shots = serial(pilot) - baseline;
        int reserve = stock(pilot, stage.kind);
        report.put("serial", serial(pilot));
        report.put("shots", shots);
        report.put("reserve", reserve);
        ItemStack pack = pilot.inventory.getStackInSlot(AMMO);
        if (pack != null && pack.isItemStackDamageable()) report.put("packDamage", pack.getItemDamage());
        if (!gun.hasTagCompound()) return false;
        NBTTagCompound data = gun.getTagCompound()
            .getCompoundTag("gtsr.weapon");
        long now = pilot.worldObj.getTotalWorldTime();
        int mode = WeaponController.mode(gun, stage.kind);
        report.put("mode", mode);
        if (stage.switching() && stage.kind == WeaponKind.QLZ04
            && mode == stage.mode()
            && data.getInteger("magazine") == 0) report.put("refunded", reserve);
        boolean settled = now - data.getLong("lastShot") >= 10;
        if (target != null) {
            report.put("hpAfter", target.getHealth());
            report.put("targetY", target.posY);
            if (target.posY < 170 || target.isDead && target.getHealth() >= initialHealth)
                throw new IllegalStateException("Lost target during " + stage + " at y=" + target.posY);
            // Keep the target for the whole burst, unless the next radiation pulse would kill it.
            if (shots > 0 && target.getHealth() < initialHealth && (settled || stage.kind == WeaponKind.CONTAINMENT)) {
                target.setDead();
                target = null;
            }
        }
        if (stage == Stage.QLZ04_DRUM_FIRE && shots != pulses) {
            long fired = data.getLong("lastShot");
            if (pulses == 0) start = fired;
            if (shots != pulses + 1 || fired - start != 4L * pulses)
                throw new IllegalStateException("Skipped QLZ04 drum shot " + shots);
            pulses = shots;
            report.put("drumTicks", fired - start);
        }
        if (stage == Stage.P1225_BEAM && shots > 0) {
            if (shots != pulses) {
                long fired = data.getLong("lastShot");
                if (pulses == 0) {
                    start = fired;
                    report.put("firstWindowReserve", reserve);
                }
                if (shots != pulses + 1 || fired - start != 4L * pulses)
                    throw new IllegalStateException("Skipped beam pulse " + shots + " at " + (fired - start));
                pulses = shots;
                if (shots == 31) {
                    renewal = fired;
                    report.put("renewalTick", renewal);
                    report.put("renewalReserve", reserve);
                }
                report.put("beamStartTick", start);
                report.put("beamDurationTicks", fired - start);
            }
            if (reserve != (shots <= 30 ? 2 : 1) || data.getLong("beamStart") != (shots <= 30 ? start : renewal))
                throw new IllegalStateException("Wrong 1225 payment at pulse " + shots);
        }
        if (shots < stage.minimumShots || target != null || mode != stage.mode()) return false;
        if (stage.minimumShots == 0 && shots != 0) throw new IllegalStateException("Uncommanded fire during " + stage);
        if (stage == Stage.P1225_EXPIRED && WeaponController.beamRemaining(gun, now) != 0) return false;
        if (stage == Stage.P1225_SWITCH && now < data.getLong("nextShot")) return false;
        if (shots > 0 && !settled) return false;
        int magazine = data.getInteger("magazine");
        if (stage.kind == WeaponKind.LM12 || stage.kind == WeaponKind.T20) magazine = data.getString("loadedPack")
            .isEmpty() ? 0 : reserve;
        report.put("magazine", magazine);
        return reserve == stage.reserve(shots, serial(pilot) - qlzStart) && magazine == stage.magazine(shots);
    }
}
