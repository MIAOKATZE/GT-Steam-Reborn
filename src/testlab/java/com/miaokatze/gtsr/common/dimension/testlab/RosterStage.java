// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.dimension.prosperity.architecture.RuinsArchitecture;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSpawn;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.WeaponController;
import com.miaokatze.gtsr.common.weapons.WeaponKind;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Server side of the integrated roster film. Only mature initial actors and their starting cooldowns are staged. */
@SideOnly(Side.CLIENT)
final class RosterStage {

    static final int X = 240, Y = 238, Z = 243;
    private final WorldServer world;
    private final EntityPlayerMP player;
    private EntityOldEcho lead, support;
    private int slot = -1, ammo = -1, reserve = -1, startShots;
    private boolean began, recovered, joined, mirror, broken, interrupted, healed, hurt, covered, concealed;
    private float previous;
    private int brood;
    private boolean retriedLanding;

    RosterStage(EntityPlayerMP actor, WorldServer court, Map<String, Object> report) {
        player = actor;
        world = court;
        // Four whole chunks above the terrain. No flattening, replaced structures or changes to the campaign.
        for (int cx = 14; cx <= 15; cx++) for (int cz = 14; cz <= 15; cz++) RaidServer.load(world, cx, cz);
        Block stone = RuinsArchitecture.get("slag_masonry");
        Block seam = RuinsArchitecture.get("mossroot_paving");
        Block rim = RuinsArchitecture.get("rust_riveted_plate");
        require(stone != null && rim != null && seam != null, "Missing roster deck materials");
        for (int x = 224; x < 256; x++) for (int z = 224; z < 256; z++)
            require(world.getHeightValue(x, z) < Y - 1 && world.isAirBlock(x, Y - 1, z), "Occupied airspace");
        for (int x = 224; x < 256; x++) for (int z = 224; z < 256; z++) {
            boolean edge = x == 224 || x == 255 || z == 224 || z == 255;
            int brick = (x + ((z & 2) << 1)) / 6 + z / 2;
            Block tile = edge ? rim : brick % 5 == 0 ? seam : stone;
            require(world.setBlock(x, Y - 1, z, tile, 0, 2), "Missing deck tile");
        }
        report.put("rosterPlatform", new int[] { X, Y, Z, 32, 32 });
        TestLabCommand.transfer(player, world, X - 11.5, Y + .5, Z + .5, -90, 0);
    }

    void prepare(RosterTake shot, int boost) {
        require(player.worldObj == world && player.isEntityAlive(), "Lost roster actor");
        began = recovered = joined = mirror = broken = interrupted = healed = hurt = concealed = false;
        brood = 0;
        if (shot.cover) screen(true);
        for (int index = 8; index >= 0; index--) if (player.inventory.getStackInSlot(index) == null) {
            slot = index;
            break;
        }
        require(slot >= 0, "Need a free hotbar slot");
        if (shot.fireAt >= 0) {
            for (int index = 9; index < 36; index++) {
                if (player.inventory.getStackInSlot(index) != null) continue;
                if (ammo < 0) ammo = index;
                else {
                    reserve = index;
                    break;
                }
            }
            require(reserve >= 0, "Need two free ammunition slots");
            RoyalTake kit = new RoyalTake();
            kit.gun = WeaponKind.T20;
            CourtFirearms.equip(player, kit, slot, ammo, reserve);
        } else if (shot.cutAt >= 0) {
            player.inventory.setInventorySlotContents(slot, new ItemStack(Items.iron_sword));
            player.inventoryContainer.detectAndSendChanges();
        }
        player.extinguish();
        player.removePotionEffect(Potion.weakness.id);
        player.removePotionEffect(Potion.moveSlowdown.id);
        player.addPotionEffect(new PotionEffect(Potion.field_76434_w.id, 36000, boost - 1, true));
        player.addPotionEffect(new PotionEffect(Potion.heal.id, 1, 8, true));
        retriedLanding = false;
        TestLabCommand.transfer(player, world, X + .5, Y + .5, Z + .5, 180, shot.pitch);
        startShots = RaidRange.serial(player);
    }

    int slot() {
        return slot;
    }

    private int rounds() {
        ItemStack gun = player.getHeldItem();
        if (ammo < 0 || PortableWeapons.kind(gun) != WeaponKind.T20 || !gun.hasTagCompound()) return -1;
        String belt = WeaponController.data(gun)
            .getString("loadedPack");
        if (belt.isEmpty()) return 0;
        // T20 draws directly from its linked belt. The magazine NBT is only used for chambered weapons.
        ItemStack pack = player.inventory.getStackInSlot(ammo);
        if (pack != null && pack.hasTagCompound()
            && belt.equals(
                WeaponController.data(pack)
                    .getString("id")))
            return WeaponController.remaining(pack);
        pack = player.inventory.getStackInSlot(reserve);
        return pack != null && pack.hasTagCompound()
            && belt.equals(
                WeaponController.data(pack)
                    .getString("id")) ? WeaponController.remaining(pack) : 0;
    }

    boolean ready(RosterTake shot) {
        // A delayed chunk packet can put the first listener just inside the new deck. Before
        // admitting any mob, allow one more landing. Ground contact still has to be reported.
        if (!retriedLanding && !player.onGround && player.boundingBox.minY < Y && !world.isAirBlock(X, Y - 1, Z)) {
            retriedLanding = true;
            TestLabCommand.transfer(player, world, X + .5, Y + .5, Z + .5, 180, shot.pitch);
            return false;
        }
        if (!player.onGround || player.capabilities.disableDamage
            || player.inventory.currentItem != slot
            || Math.abs(player.boundingBox.minY - Y) > .1
            || Math.abs(player.posX - X - .5) > .25
            || Math.abs(player.posZ - Z - .5) > .25) return false;
        ItemStack held = player.getHeldItem();
        if (shot.fireAt >= 0) return rounds() > 0;
        return shot.cutAt >= 0 ? held != null && held.getItem() == Items.iron_sword : held == null;
    }

    private EntityOldEcho admit(String station, String code, double dx, double dy, double dz, int delay,
        boolean wounded) {
        EntityOldEcho mob = new EntityOldEcho(world);
        EchoKind kind = EchoKind.byCode(code);
        mob.initializeEcho(kind, station, X + .5 + dx, Y + dy, Z + .5 + dz, false);
        mob.setHomeYaw((float) Math.toDegrees(Math.atan2(dx, -dz)));
        // The same path used to restore a mature guard. Do not set a target, skill, hit or warning.
        NBTTagCompound save = new NBTTagCompound();
        mob.writeEntityToNBT(save);
        save.setInteger("echoSpawnTicks", 120);
        mob.readEntityFromNBT(save);
        // Reload deliberately enforces a 40-tick grace period. Set the staged initial delay
        // afterwards, leaving target acquisition, attack selection and hit timing to the mob.
        try {
            TestLabReflect.set(mob, "cooldown", delay);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Missing initial cooldown for " + code, e);
        }
        // A waiting elite can regenerate two HP per tick before its first acquisition check.
        if (wounded) mob.setHealth(mob.getMaxHealth() * .26F);
        require(RemasterSpawn.safe(world, mob, !kind.flies()) && world.spawnEntityInWorld(mob), "Admission " + code);
        return mob;
    }

    void enter(RosterTake shot, int index) {
        String station = "roster:" + index + ":spawn:";
        // DI10's return requires 4..4.9 blocks. For that and a sword's three-block reach, omit the approach.
        int delay = shot.kind.equals("di-10") || shot.cutAt >= 0 ? 0 : shot.before;
        lead = admit(station + 0, shot.kind, 0, shot.lift, -shot.range, delay, shot.wounded);
        shot.leadId = lead.getEntityId();
        previous = lead.getHealth();
        if (shot.partner != null) {
            support = admit(station + 1, shot.partner, shot.ally[0], 0, shot.ally[1], shot.partnerDelay, false);
            shot.allyId = support.getEntityId();
        }
    }

    private int shots() {
        return RaidRange.serial(player) - startShots;
    }

    static String id(Entity entity) {
        if (entity == null) return "-";
        return (entity instanceof EntityOldEcho e ? e.getKind().code
            : entity.getClass()
                .getSimpleName())
            + "#"
            + entity.getEntityId();
    }

    private static String sample(EntityOldEcho e) {
        if (e == null) return "-\t-1\t-1\t-1\t0\t0\t0\t-\t-1\t0";
        return RoyalFilmFixture.row(
            id(e),
            e.getSkillId(),
            e.getSkillTicks(),
            e.getHealth(),
            e.posX,
            e.posY,
            e.posZ,
            id(e.getAttackTarget()),
            e.mirrorAge(),
            e.getVisualPhaseTicks());
    }

    static final String HEADER = "take\tcast\twallMs\tworldTick\tx\ty\tz\thp\tground\tkeys\tshots\tmagazine"
        + "\tlead\tskill\tclock\tleadHP\tleadX\tleadY\tleadZ\tleadTarget\tmirrorAge\tphaseTicks"
        + "\tally\tallySkill\tallyClock\tallyHP\tallyX\tallyY\tallyZ\tallyTarget\tallyMirror\tallyPhase"
        + "\tbrood\tcovered\tallyCovered";

    String record(RosterTake shot, int index, int cast, int inputs) {
        if (lead.getSkillId() == shot.skill) began = true;
        if (began && lead.getSkillId() == 0 && !lead.eliteInterrupted()) recovered = true;
        if (support != null && support.getSkillId() > 0) joined = true;
        if (lead.mirrorAge() >= EntityOldEcho.MIRROR_WINDUP) mirror = true;
        if (lead.mirrorBroken()) broken = true;
        if (lead.eliteInterrupted()) interrupted = true;
        if (lead.getHealth() < previous) hurt = true;
        if (hurt && lead.getHealth() > previous
            && support != null
            && support.getKind() == EchoKind.DR11
            && support.getSkillId() > 0
            && support.getSkillTicks() == 24) healed = true;
        previous = lead.getHealth();
        if (lead.getKind() == EchoKind.DI07 && lead.getSkillTicks() == 24 && brood == 0) {
            AxisAlignedBB zone = lead.boundingBox.expand(7, 4, 7);
            for (Object entity : world.getEntitiesWithinAABB(EntityOldEcho.class, zone))
                if (entity instanceof EntityOldEcho child && child.isSummonedEcho()) brood++;
        }
        int rounds = rounds();
        boolean hidden = covered && support != null && !support.canEntityBeSeen(player);
        concealed |= joined && hidden;
        return RoyalFilmFixture.row(
            index,
            cast,
            System.currentTimeMillis(),
            world.getTotalWorldTime(),
            player.posX,
            player.posY,
            player.posZ,
            player.getHealth(),
            player.onGround,
            inputs,
            shots(),
            rounds,
            sample(lead),
            sample(support),
            brood,
            covered && !lead.canEntityBeSeen(player),
            hidden);
    }

    void finish(RosterTake shot, int index, Map<String, Object> report) {
        report.put(
            "roster" + index,
            RoyalFilmFixture.row(
                shot.kind,
                shot.partner,
                began,
                recovered,
                joined,
                shots(),
                hurt,
                mirror,
                broken,
                interrupted,
                healed,
                brood));
        require(began, "Missing " + shot.kind + " skill " + shot.skill);
        require(recovered || interrupted, "Missing release or interruption");
        require(shot.partner == null || joined, "No support action " + shot.partner);
        require(!shot.cover || concealed, "Sniper still has line of sight");
        require(shot.fireAt < 0 || shots() > 0 && hurt, "No accepted gunshot");
        require(shot.burst < 12 || shots() > 1, "Missing follow-up round");
        require(shot.cutAt < 0 && !shot.wounded || interrupted, "No live interrupt");
        if (lead.getKind() == EchoKind.DI10) {
            require(shot.fireAt < 0 || mirror, "No mirror return");
            require(shot.cutAt < 0 || broken, "No mirror break");
        }
        if (lead.getKind() == EchoKind.DI07 && shot.cutAt < 0) require(brood > 0, "No living brood");
        if ("dr-11".equals(shot.partner)) require(healed, "No heal on the wounded guard");
    }

    void clear() {
        // Offspring and airborne shots use the normal owner-present check on the next tick.
        if (lead != null) lead.setDead();
        if (support != null) support.setDead();
        lead = support = null;
        if (slot >= 0) player.inventory.setInventorySlotContents(slot, null);
        if (ammo >= 0) player.inventory.setInventorySlotContents(ammo, null);
        if (reserve >= 0) player.inventory.setInventorySlotContents(reserve, null);
        player.inventoryContainer.detectAndSendChanges();
        slot = ammo = reserve = -1;
        if (covered) screen(false);
    }

    private void screen(boolean place) {
        covered = place;
        for (int i = 3; i <= 6; i++) for (int h = 0; h < 4; h++) {
            if (place) {
                require(world.isAirBlock(X + i, Y + h, Z - 2), "Occupied firing lane");
                world.setBlock(X + i, Y + h, Z - 2, RuinsArchitecture.get("rust_riveted_plate"), 0, 2);
            } else if (world.getBlock(X + i, Y + h, Z - 2) == RuinsArchitecture.get("rust_riveted_plate")) {
                world.setBlockToAir(X + i, Y + h, Z - 2);
            }
        }
    }
}
