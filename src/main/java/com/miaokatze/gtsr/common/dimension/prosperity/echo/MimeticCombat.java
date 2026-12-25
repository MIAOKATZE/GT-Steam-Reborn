// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.DamageSource;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode;

/** The same aperture handles the first confrontation and subsequent voluntary challenges. */
public final class MimeticCombat {

    public static final String PREFIX = "mimetic:";
    public static final String COURT_PREFIX = CourtCombat.PREFIX;
    static final float WIDTH = 10F, HEIGHT = 12F, COUNTER_FRACTION = .05F;
    private static final int DRIFT_RADIUS = 6;
    private static final String[] SOUNDS = { "", "attack", "excision", "inversion", "bolt", "mirror", "gaze", "rewind",
        "paradox" };
    private static final int[][] ROTATIONS = { { 1, 2, 7 }, { 5, 2, 7, 4, 1 }, { 3, 7, 6, 1, 5, 8, 2 },
        { 8, 6, 4, 7, 3, 5, 2, 1 } };
    private final EntityOldEcho owner;
    private final CombatGeometry[] marks = new CombatGeometry[12];
    private final int[] impacts = new int[marks.length];
    private final double[] trailX = new double[48], trailZ = new double[48];
    private EntityPlayer tracked;
    private int samples;
    private double missX, missZ;
    private int count, serial, cursor, lastPhase, delay = 15;
    private EntityPlayer focus;
    private boolean dodged;

    MimeticCombat(EntityOldEcho owner) {
        this.owner = owner;
        serial = owner.getSkillAnnouncementSerial() % 1000000;
    }

    static boolean resistant(int phase, int clock) {
        if (phase >= 4) return true;
        // The same short blackout repeats more frequently in later phases.
        int period = phase == 1 ? 240 : phase == 2 ? 120 : 60;
        return Math.floorMod(clock, period) >= period - 32;
    }

    /**
     * IC2 2.2.828 starts a reactor at 10 and the pack caps its power at 100.
     * The fivefold radiation modifier is applied once by the encounter after this conversion.
     */
    static float reactorDamage(float power, float nativeDamage, float maximum) {
        if (power < 25) return nativeDamage;
        float fraction = power >= 60 ? .25F : .10F + (power - 25) * .003F;
        return Math.max(nativeDamage, maximum * fraction / 5);
    }

    void write(NBTTagCompound n) {
        n.setInteger("mimeticCursor", cursor);
        n.setInteger("mimeticPhase", lastPhase);
    }

    void read(NBTTagCompound n) {
        lastPhase = n.getInteger("mimeticPhase");
        cursor = Math.max(0, n.getInteger("mimeticCursor"));
    }

    /** Invalidate old telegraphs before the first inaccurate prediction. Further hits only renew the timer. */
    void disrupt() {
        cancel();
        delay = 6;
    }

    public static boolean challenge(EntityPlayer player, TileRemasterNode tile) {
        if (!"core-story-reading".equals(tile.nodeId) || !RemasterRuntime.valid(player, tile)) return false;
        FictionTimeline timeline = FictionTimeline.get(player.worldObj);
        if (timeline.fighting()) return message(player, "active");
        if (!timeline.worldCompleted()) return false;
        if (!player.isSneaking() || player.getHeldItem() != null || player.capabilities.isCreativeMode)
            return message(player, "summon");
        return com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionCinematic.begin(
            player,
            com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData.get(player.worldObj)
                .site(tile.siteId),
            false);
    }

    private static boolean message(EntityPlayer player, String key) {
        player.addChatMessage(new ChatComponentTranslation("gtsr.mimetic." + key));
        return true;
    }

    static boolean attacker(EntityOldEcho boss, Entity entity) {
        if (!(entity instanceof EntityPlayer) || entity instanceof FakePlayer) return false;
        EntityPlayer player = (EntityPlayer) entity;
        if (boss.isCourtBattle()) return CourtCombat.targetable(boss, player) && boss.canEntityBeSeen(player);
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
        int id = rotation[cursor % rotation.length];
        cursor = (cursor + 1) % rotation.length;
        owner.faceEntity(focus, 180, 45);
        serial = (serial + 1) % 1000000;
        owner.skill(id, 0);
        owner.announceSkill(id);
        owner.playSound("gtsr:entity.do-02." + SOUNDS[id], 1.4F, 1);
        missX = missZ = 0;
        if (owner.isConvulsing()) {
            double miss = owner.getRNG()
                .nextDouble() * Math.PI
                * 2;
            missX = Math.cos(miss) * 26;
            missZ = Math.sin(miss) * 26;
        }
        double x = focus.posX + missX, z = focus.posZ + missZ;
        double y = CombatGeometry.groundY(owner.worldObj, x, focus.posY, z);
        double dx = x - owner.posX, dz = z - owner.posZ;
        dodged = true;
        switch (id) {
            case 7:
                // Walk the stored path backwards. Each previous footprint becomes a separate future impact.
                for (int i = 0; i < 5; i++) {
                    int sample = Math.floorMod(samples - 1 - Math.min(samples - 1, i * 10), trailX.length);
                    double px = trailX[sample] + missX, pz = trailZ[sample] + missZ;
                    mark(
                        29 + i * 12,
                        new CombatGeometry(
                            CombatGeometry.POINT,
                            px,
                            CombatGeometry.groundY(owner.worldObj, px, y + 2, pz),
                            pz,
                            0,
                            0,
                            4.4 + phase * .48,
                            0));
                }
                break;
            case 8:
                // Forecast from the last second, strike where the player will be, then erase the original path.
                int past = Math.floorMod(samples - Math.min(samples, 21), trailX.length);
                double oldX = trailX[past] + missX, oldZ = trailZ[past] + missZ;
                double scale = Math.min(1.8, 18 / Math.max(.1, Math.hypot(x - oldX, z - oldZ)));
                double fx = x + (x - oldX) * scale, fz = z + (z - oldZ) * scale;
                mark(29, new CombatGeometry(CombatGeometry.POINT, fx, y, fz, 0, 0, 8, 0));
                mark(45, new CombatGeometry(CombatGeometry.POINT, oldX, y, oldZ, 0, 0, 8, 0));
                mark(61, axis(x, y, z, x - oldX, z - oldZ, 4));
                mark(78, new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, 25, 8));
                mark(98, new CombatGeometry(CombatGeometry.CIRCLE, x, y, z, 0, 0, 8.5, 0));
                break;
            case 1:
                mark(30, new CombatGeometry(CombatGeometry.POINT, x, y, z, 0, 0, 6.5, 0));
                if (phase >= 3) mark(53, new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, 17, 6.5));
                break;
            case 2:
                mark(32, axis(owner.posX, y, owner.posZ, dx, dz, 3));
                mark(46, axis(x, y, z, dx - dz, dz + dx, 2.5));
                if (phase >= 3) mark(62, axis(x, y, z, dz, -dx, 3));
                break;
            case 3:
                // A narrow inner refuge, followed by an inversion. Both footprints are fixed before impact.
                mark(43, new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, 24, 6));
                mark(66, new CombatGeometry(CombatGeometry.CIRCLE, x, y, z, 0, 0, 7, 0));
                if (phase == 4) mark(88, new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, 26, 8));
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
        owner.boundarySound(zone);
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
                (skill == 6 ? 20 : skill == 8 ? 24 : skill == 2 ? 18 : 12) + owner.getCombatPhase() * 2);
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

    private void record(EntityPlayer player) {
        if (player == null) return;
        if (tracked != player) {
            tracked = player;
            samples = 0;
        }
        trailX[samples % trailX.length] = player.posX;
        trailZ[samples % trailZ.length] = player.posZ;
        if (++samples >= 2 * trailX.length) samples -= trailX.length;
    }

    void tick() {
        record(focus);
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
            if (tracked != focus) record(focus);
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
        delay = 24 - owner.getCombatPhase() * 4;
        owner.expose(false);
        owner.skill(0, 0);
    }
}
