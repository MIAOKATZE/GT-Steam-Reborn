// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode;

/** Voluntary challenge. The aperture drifts between predictions and locks its pose for each strike. */
public final class MimeticCombat {

    static final String PREFIX = "mimetic:";
    static final float WIDTH = 6.5F, COUNTER_FRACTION = .05F;
    private static final int DRIFT_RADIUS = 6;
    private static final String[] SOUNDS = { "", "attack", "excision", "inversion", "bolt", "mirror", "gaze" };
    private static final int[][] ROTATIONS = { { 1, 2 }, { 5, 2, 1 }, { 3, 5, 6, 1, 2 }, { 6, 4, 3, 5, 2, 1 } };
    private final EntityOldEcho owner;
    private final CombatGeometry[] marks = new CombatGeometry[4];
    private final int[] impacts = new int[4];
    private int count, serial, cursor, lastPhase, delay = 15;
    private EntityPlayer focus;
    private boolean dodged;

    MimeticCombat(EntityOldEcho owner) {
        this.owner = owner;
        serial = owner.getSkillAnnouncementSerial() % 1000000;
    }

    public static boolean challenge(EntityPlayer player, TileRemasterNode tile) {
        if (!"core-story-reading".equals(tile.nodeId) || !RemasterRuntime.valid(player, tile)
            || !FictionTimeline.get(player.worldObj)
                .worldCompleted())
            return false;
        if (!player.isSneaking() || player.getHeldItem() != null || player.capabilities.isCreativeMode)
            return message(player, "summon");
        World world = player.worldObj;
        String id = PREFIX + tile.siteId;
        // The arena and its fixed spawn are in already loaded chunks, even when the starter borders a chunk.
        int x = tile.xCoord + 5, y = tile.yCoord, z = tile.zCoord;
        // An earlier challenger can leave the entity at either edge of its drift, across a chunk seam.
        for (int cx = (x - DRIFT_RADIUS) >> 4; cx <= (x + DRIFT_RADIUS) >> 4; cx++)
            for (int cz = (z - DRIFT_RADIUS) >> 4; cz <= (z + DRIFT_RADIUS) >> 4; cz++) if (!world.getChunkProvider()
                .chunkExists(cx, cz)) return message(player, "blocked");
        for (Object raw : world.loadedEntityList) if (raw instanceof EntityOldEcho) {
            EntityOldEcho existing = (EntityOldEcho) raw;
            if (!existing.isDead && id.equals(existing.getEncounterId())) return message(player, "active");
        }
        EntityOldEcho boss = new EntityOldEcho(world);
        boss.initializeEcho(EchoKind.DO02, id, x + .5, y, z + .5, false);
        if (!world.getCollidingBoundingBoxes(boss, boss.boundingBox)
            .isEmpty() || !world.checkNoEntityCollision(boss.boundingBox)
            || world.isAnyLiquid(boss.boundingBox)
            || !world.spawnEntityInWorld(boss)) return message(player, "blocked");
        boss.playSound("gtsr:entity.do-02.birth", 1.7F, 1);
        return message(player, "started");
    }

    private static boolean message(EntityPlayer player, String key) {
        player.addChatMessage(new ChatComponentTranslation("gtsr.mimetic." + key));
        return true;
    }

    static boolean attacker(EntityOldEcho boss, Entity entity) {
        if (!(entity instanceof EntityPlayer) || entity instanceof FakePlayer) return false;
        EntityPlayer player = (EntityPlayer) entity;
        return player.worldObj == boss.worldObj && player.isEntityAlive()
            && !player.capabilities.isCreativeMode
            && !player.capabilities.disableDamage
            && boss.getDistanceSqToEntity(player) <= 44 * 44
            && boss.canEntityBeSeen(player);
    }

    private EntityPlayer target() {
        EntityPlayer best = null;
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer candidate = (EntityPlayer) raw;
            if (attacker(owner, candidate)
                && (best == null || owner.getDistanceSqToEntity(candidate) < owner.getDistanceSqToEntity(best)))
                best = candidate;
        }
        return best;
    }

    private void mark(int at, CombatGeometry geometry) {
        marks[count] = geometry;
        impacts[count] = at;
        CombatEffects.send(owner, serial * 32 + count, 0, at, 3, geometry, owner.getSkillId(), 0);
        count++;
    }

    static CombatGeometry axis(double x, double y, double z, double dx, double dz, double width) {
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < .01) {
            length = 1;
            dx = 1;
            dz = 0;
        }
        double a = dx / length * 45, b = dz / length * 45;
        return new CombatGeometry(CombatGeometry.LINE, x - a, y, z - b, x + a, z + b, width, 0);
    }

    private void begin() {
        int phase = owner.getCombatPhase();
        if (phase != lastPhase) {
            cursor = 0;
            lastPhase = phase;
        }
        int[] rotation = ROTATIONS[phase - 1];
        int id = rotation[cursor];
        cursor = (cursor + 1) % rotation.length;
        owner.faceEntity(focus, 180, 45);
        serial = (serial + 1) % 1000000;
        owner.skill(id, 0);
        owner.announceSkill(id);
        owner.playSound("gtsr:entity.do-02." + SOUNDS[id], 1.4F, 1);
        double x = focus.posX, z = focus.posZ, y = CombatGeometry.groundY(owner.worldObj, x, focus.posY, z);
        double dx = x - owner.posX, dz = z - owner.posZ;
        dodged = true;
        switch (id) {
            case 1:
                mark(40, new CombatGeometry(CombatGeometry.POINT, x, y, z, 0, 0, 5.5, 0));
                if (phase >= 3) mark(56, new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, 10, 6.5));
                break;
            case 2:
                mark(42, axis(owner.posX, y, owner.posZ, dx, dz, 1.6));
                if (phase >= 3) mark(62, axis(owner.posX, y, owner.posZ, dz, -dx, 1.6));
                break;
            case 3:
                // A narrow inner refuge, followed by an inversion. Both footprints are fixed before impact.
                mark(52, new CombatGeometry(CombatGeometry.RING, owner.posX, y, owner.posZ, 0, 0, 16, 7));
                mark(76, new CombatGeometry(CombatGeometry.CIRCLE, owner.posX, y, owner.posZ, 0, 0, 7, 0));
                break;
            case 5:
                // Mirror the first locked step across the player's approach line, then snap back to the original point.
                double length = Math.max(.1, Math.sqrt(dx * dx + dz * dz));
                for (int i = 0; i < 3; i++) {
                    double side = i == 0 ? 5 : i == 1 ? -5 : 0;
                    double mx = x - dz * side / length, mz = z + dx * side / length;
                    mark(
                        38 + i * 20,
                        new CombatGeometry(
                            CombatGeometry.POINT,
                            mx,
                            CombatGeometry.groundY(owner.worldObj, mx, y + 2, mz),
                            mz,
                            0,
                            0,
                            i == 2 ? 6.25 : 5.25,
                            0));
                }
                break;
            case 6:
                if (dx * dx + dz * dz < .01) dx = 1;
                mark(
                    54,
                    new CombatGeometry(
                        CombatGeometry.CONE,
                        owner.posX,
                        y,
                        owner.posZ,
                        owner.posX + dx,
                        owner.posZ + dz,
                        44,
                        0));
                mark(
                    78,
                    new CombatGeometry(
                        CombatGeometry.CONE,
                        owner.posX,
                        y,
                        owner.posZ,
                        owner.posX + dx,
                        owner.posZ + dz,
                        44,
                        0));
                break;
            default:
                for (int i = -1; i <= 1; i++) {
                    double angle = Math.atan2(dz, dx) + i * .48;
                    mark(52 + i * 12, axis(owner.posX, y, owner.posZ, Math.cos(angle), Math.sin(angle), 1.3));
                }
        }
    }

    /** The seal checks yaw, so looking down at one's feet alone cannot evade the gaze. */
    static boolean facing(double dx, double dz, float yaw) {
        double radians = Math.toRadians(yaw);
        return dz * Math.cos(radians) - dx * Math.sin(radians) > 0;
    }

    private void strike(int index) {
        CombatGeometry zone = marks[index];
        int skill = owner.getSkillId();
        CombatEffects.send(owner, serial * 32 + index, 1, 12, 3, zone, owner.getSkillId(), 0);
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer player = (EntityPlayer) raw;
            if (!zone.contains(player.posX, player.posY, player.posZ) || !attacker(owner, player)) continue;
            if (owner.getSkillId() == 6
                && !facing(owner.posX - player.posX, owner.posZ - player.posZ, player.rotationYaw)) continue;
            if (player == focus) dodged = false;
            boolean accepted = BossCombatEffects.hit(
                owner,
                player,
                DamageSource.causeIndirectMagicDamage(owner, owner),
                skill == 6 ? 14 : skill == 2 ? 12 : 7 + owner.getCombatPhase());
            if (owner.getSkillId() != skill || !owner.isEntityAlive()) return;
            if (!accepted) continue;
            if (owner.getSkillId() == 3) {
                player.addVelocity(0, index == 0 ? .65 : -.65, 0);
                player.velocityChanged = true;
            }
        }
        if (index == count - 1 && dodged && attacker(owner, focus)) {
            owner.expose(true);
            owner.playSound("gtsr:entity.do-02.exposed", 1.2F, 1);
        }
    }

    private void drift() {
        if (focus == null || !attacker(owner, focus)) {
            owner.towardsCenter(.18);
            return;
        }
        double dx = focus.posX - owner.posX, dz = focus.posZ - owner.posZ;
        double speed = ((serial & 1) == 0 ? -.21 : .21) / Math.max(.5, Math.sqrt(dx * dx + dz * dz));
        if (!owner.arenaStep(-dz * speed, dx * speed, DRIFT_RADIUS)) owner.towardsCenter(.18);
        owner.faceEntity(focus, 18, 18);
    }

    void tick() {
        if (owner.getSkillId() == 0) {
            if (delay > 0) {
                drift();
                delay--;
                return;
            }
            focus = target();
            if (focus == null) {
                delay = 19;
                return;
            }
            begin();
            return;
        }
        if (focus == null || !focus.isEntityAlive()
            || focus.capabilities.isCreativeMode
            || focus.capabilities.disableDamage
            || focus.worldObj != owner.worldObj
            || owner.getDistanceSqToEntity(focus) > 48 * 48) {
            cancel();
            return;
        }
        owner.getLookHelper()
            .setLookPositionWithEntity(focus, 24, 24);
        int ticks = owner.getSkillTicks() + 1;
        owner.skill(owner.getSkillId(), ticks);
        for (int i = 0; i < count; i++) if (ticks == impacts[i]) strike(i);
        if (owner.getSkillId() == 0 || !owner.isEntityAlive()) return;
        if (ticks >= owner.mimeticDuration()) {
            EntityPlayer previous = focus;
            cancel();
            focus = previous;
        }
    }

    void cancel() {
        for (int i = 0; i < count; i++) if (owner.getSkillTicks() < impacts[i])
            CombatEffects.send(owner, serial * 32 + i, 2, 0, 3, marks[i], owner.getSkillId(), 0);
        count = 0;
        focus = null;
        delay = 36 - owner.getCombatPhase() * 5;
        owner.expose(false);
        owner.skill(0, 0);
    }
}
