// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.Arrays;
import java.util.IdentityHashMap;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode;

/** The same aperture handles the first confrontation and subsequent voluntary challenges. */
public final class ObserverCombat {

    public static final String PREFIX = "causal_observer:";
    public static final String COURT_PREFIX = CourtCombat.PREFIX;
    static final float WIDTH = 10F, HEIGHT = 12F, COUNTER_FRACTION = .05F;
    static final float RADIATION_MULTIPLIER = 1.5F;
    private static final int DRIFT_RADIUS = 6;
    private static final String[] SOUNDS = { "", "attack", "excision", "inversion", "bolt", "mirror", "gaze", "rewind",
        "paradox" };
    private static final int[][] ROTATIONS = { { 1, 2, 7, 4 }, { 5, 2, 7, 4, 1 }, { 3, 7, 6, 1, 5, 8, 2, 4 },
        { 8, 6, 4, 7, 3, 5, 2, 1 } };
    private static final int STEPS = 5;
    private final EntityOldEcho owner;
    private final CombatGeometry[] marks = new CombatGeometry[STEPS];
    private final int[] impacts = new int[STEPS];
    private final double[] aimX = new double[STEPS], aimZ = new double[STEPS];
    private final IdentityHashMap<EntityPlayer, Trail> trails = new IdentityHashMap<>();
    private final double[] path = new double[3 * STEPS];
    private double missX, missZ;
    private int frame, count, locked, serial, cursor, lastPhase, delay = 15;
    private EntityPlayer focus;
    private boolean dodged, noReflection;

    /** Feet are sampled together. Freeze the cast once, even if two players cross or swap places. */
    private static final class Trail {

        private static final int SIZE = (STEPS - 1) * ObserverClock.STEP + 1;
        private final double[] feet = new double[3 * SIZE];
        private int next, size, observed;

        void add(EntityPlayer player, int frame) {
            observed = frame;
            int i = next * 3;
            feet[i] = player.posX;
            feet[i + 1] = player.posY;
            feet[i + 2] = player.posZ;
            next = (next + 1) % SIZE;
            if (size < SIZE) size++;
        }

        void snapshot(double[] path) {
            for (int i = 0; i < STEPS; i++) {
                int age = Math.min(size - 1, i * ObserverClock.STEP);
                int sample = Math.floorMod(next - 1 - age, SIZE);
                System.arraycopy(feet, sample * 3, path, i * 3, 3);
            }
        }
    }

    ObserverCombat(EntityOldEcho owner) {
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
     * The reactor floor is a final percentage. Undo the radiation factor applied at the encounter entrance.
     */
    static float reactorDamage(float power, float nativeDamage, float maximum) {
        if (power < 25) return nativeDamage;
        float fraction = power >= 60 ? .25F : .10F + (power - 25) * .003F;
        return Math.max(nativeDamage, maximum * fraction / RADIATION_MULTIPLIER);
    }

    void write(NBTTagCompound n) {
        n.setInteger("observerCursor", cursor);
        n.setInteger("observerPhase", lastPhase);
    }

    void read(NBTTagCompound n) {
        lastPhase = n.getInteger("observerPhase");
        cursor = Math.max(0, n.getInteger("observerCursor"));
    }

    /** Losing the reflection before the wound is permanent for this cast. Never retarget a team-mate. */
    void disrupt() {
        missX = missZ = 0;
        if (owner.getSkillId() == 0) delay = Math.min(delay, 6);
        if (owner.getSkillId() == ObserverClock.BLADE && !noReflection
            && locked > 0
            && owner.getSkillTicks() < ObserverClock.WOUND) {
            noReflection = true;
            signal(0, 0, ObserverClock.WOUND - owner.getSkillTicks());
        }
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
        player.addChatMessage(new ChatComponentTranslation("gtsr.causal_observer." + key));
        return true;
    }

    static boolean attacker(EntityOldEcho boss, Entity entity) {
        if (!(entity instanceof EntityPlayer) || entity instanceof FakePlayer) return false;
        EntityPlayer player = (EntityPlayer) entity;
        if (boss.isCourtBattle()) return CourtCombat.targetable(boss, player) && boss.canEntityBeSeen(player);
        if (boss.hasBattlefield()) return boss.inBattlefield(player) && boss.canEntityBeSeen(player);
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
        serial = (serial + 1) % 1000000;
        owner.skill(id, 0);
        owner.announceSkill(id);
        if (id != ObserverClock.BLADE) owner.playSound("gtsr:entity.do-02." + SOUNDS[id], 1.4F, 1);
        if (!trails.containsKey(focus)) record(focus);
        trails.get(focus)
            .snapshot(path);
        missX = missZ = 0;
        dodged = true;
        noReflection = id == ObserverClock.BLADE && owner.isConvulsing();
        count = ObserverClock.count(id, phase);
        for (int i = 0; i < count; i++) impacts[i] = ObserverClock.contact(id, i);
        lock(id, 0);
        lookAt(0);
    }

    private void lock(int id, int i) {
        boolean inaccurate = owner.isConvulsing();
        if (inaccurate && missX == 0 && missZ == 0) {
            double angle = owner.getRNG()
                .nextDouble() * Math.PI
                * 2;
            missX = Math.cos(angle) * 26;
            missZ = Math.sin(angle) * 26;
        }
        marks[i] = geometry(id, i, inaccurate ? missX : 0, inaccurate ? missZ : 0);
        locked++;
        signal(i, 0, impacts[i] - ObserverClock.lock(id, i));
    }

    private void signal(int i, int stage, int duration) {
        if (owner.getSkillId() == ObserverClock.BLADE) {
            CombatEffects.send(
                owner,
                serial * 32,
                stage,
                duration,
                3,
                marks[0],
                ObserverClock.BLADE,
                noReflection ? 1 : 0,
                noReflection || stage == 2 ? null : focus);
            return;
        }
        CombatEffects.send(owner, serial * 32 + i, stage, duration, 3, marks[i], owner.getSkillId(), i);
    }

    void onStartTracking(EntityPlayerMP viewer) {
        if (owner.getSkillId() != ObserverClock.BLADE || locked == 0 || focus == null) return;
        int age = owner.getSkillTicks();
        boolean cut = age >= ObserverClock.WOUND;
        int left = (cut ? ObserverClock.end(ObserverClock.BLADE) : ObserverClock.WOUND) - age;
        if (left > 0) CombatEffects.sendTo(
            viewer,
            owner,
            serial * 32,
            cut ? 1 : 0,
            left,
            3,
            marks[0],
            ObserverClock.BLADE,
            noReflection ? 1 : 0,
            noReflection ? null : focus);
    }

    private CombatGeometry geometry(int id, int i, double offsetX, double offsetZ) {
        int sample = id == 7 ? 3 * i : id == 8 && i == 1 ? 6 : 0;
        double x = path[sample] + offsetX, z = path[sample + 2] + offsetZ;
        double dx = x - owner.posX, dz = z - owner.posZ;
        if (id == 5) {
            double side = (i == 0 ? 5 : i == 1 ? -5 : 0) / Math.max(.1, Math.hypot(dx, dz));
            x -= dz * side;
            z += dx * side;
        } else if (id == 8 && i == 0) {
            // Project one second of travel, capped to eighteen blocks. A reversal can cancel the forecast.
            double vx = path[0] - path[6], vz = path[2] - path[8];
            double scale = Math.min(1.8, 18 / Math.max(.1, Math.hypot(vx, vz)));
            x += vx * scale;
            z += vz * scale;
        } else if ((id == 2 || id == 6) && dx * dx + dz * dz < .01) {
            dx = 1;
            x = owner.posX + dx;
        }
        aimX[i] = x;
        aimZ[i] = z;
        double y = CombatGeometry.groundY(owner.worldObj, x, path[sample + 1], z);
        switch (id) {
            case 1:
                return i == 0 ? new CombatGeometry(CombatGeometry.POINT, x, y, z, 0, 0, 6.5, 0)
                    : new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, 17, 6.5);
            case 2:
                if (i == 0) return axis(owner.posX, y, owner.posZ, dx, dz, 3);
                return i == 1 ? axis(x, y, z, dx - dz, dz + dx, 2.5) : axis(x, y, z, dz, -dx, 3);
            case 3:
                if (i == 1) return new CombatGeometry(CombatGeometry.CIRCLE, x, y, z, 0, 0, 7, 0);
                return new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, i == 0 ? 24 : 26, i == 0 ? 6 : 8);
            case ObserverClock.BLADE:
                return new CombatGeometry(CombatGeometry.POINT, x, y, z, 0, 0, .5, 0);
            case 5:
                return new CombatGeometry(CombatGeometry.POINT, x, y, z, 0, 0, i == 2 ? 6.25 : 5.25, 0);
            case 6:
                return new CombatGeometry(CombatGeometry.CONE, owner.posX, y, owner.posZ, x, z, 44, 0);
            case 7:
                return new CombatGeometry(CombatGeometry.POINT, x, y, z, 0, 0, 4.4 + owner.getCombatPhase() * .48, 0);
            case 8:
                if (i < 2) return new CombatGeometry(CombatGeometry.POINT, x, y, z, 0, 0, 8, 0);
                if (i == 2) return axis(x, y, z, path[0] - path[6], path[2] - path[8], 4);
                return i == 3 ? new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, 25, 8)
                    : new CombatGeometry(CombatGeometry.CIRCLE, x, y, z, 0, 0, 8.5, 0);
            default:
                throw new IllegalArgumentException("Unknown projection " + id);
        }
    }

    private void lookAt(int i) {
        double dx = aimX[i] - owner.posX, dz = aimZ[i] - owner.posZ;
        double distance = Math.hypot(dx, dz);
        if (distance > .01) {
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            owner.rotationYawHead += MathHelper.wrapAngleTo180_float(yaw - owner.rotationYawHead);
        }
        double dy = owner.posY + owner.height * .5 - marks[i].y;
        owner.rotationPitch = (float) Math.toDegrees(Math.atan2(dy, distance));
    }

    // The eye leaves a short shutter click on a miss, and a lower note on the return stroke.
    private void sound(int skill, int i, boolean connected) {
        String event;
        float pitch;
        switch (skill) {
            case 1:
                event = i == 0 ? "impact" : "erase";
                pitch = i == 0 ? 1.04F : .82F;
                break;
            case 2:
                event = i == 0 ? "erase" : i == 1 ? "key" : "impact";
                pitch = 1.23F - .16F * i;
                break;
            case 3:
                event = i == 0 ? "key" : i == 1 ? "impact" : "erase";
                pitch = i == 0 ? .78F : i == 1 ? .82F : .69F;
                break;
            case 5:
                event = i == 1 ? "key" : "erase";
                pitch = i == 1 ? .89F : 1.22F - .16F * i;
                break;
            case 6:
                event = connected ? "impact" : "key";
                pitch = connected ? .84F : 1.29F;
                break;
            case 7:
                event = "key";
                pitch = .91F + .045F * i;
                break;
            default:
                event = "erase";
                pitch = i == 0 ? 1.12F : i == 1 ? .89F : 1F;
        }
        float volume = skill == 7 ? 1.5F + .075F * i : 1.5F;
        owner.worldObj.playSoundEffect(aimX[i], marks[i].y + .25, aimZ[i], "gtsr:entity.do-02." + event, volume, pitch);
    }

    private void strike(int index) {
        CombatGeometry zone = marks[index];
        int skill = owner.getSkillId();
        if (skill == ObserverClock.BLADE) {
            // The second edge carries only the wound snapshot. Drawing twelve ticks later has no hitbox.
            if (!noReflection) {
                marks[0] = new CombatGeometry(CombatGeometry.POINT, focus.posX, focus.posY, focus.posZ, 0, 0, .5, 0);
            }
            signal(0, 1, ObserverClock.end(skill) - ObserverClock.WOUND);
            if (!noReflection) BossCombatEffects
                .hitFinal(owner, focus, BossCombatEffects.indirectMagic(owner), ObserverClock.BLADE_DAMAGE);
            return;
        }
        boolean connected = false;
        signal(index, 1, ObserverClock.AFTER);
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer player = (EntityPlayer) raw;
            if (!zone.contains(player.posX, player.posY, player.posZ) || !attacker(owner, player)
                || !zone.sharesFloor(owner.worldObj, player.posX, player.posY, player.posZ)) continue;
            if (skill == 6
                && !ObserverClock.facing(owner.posX - player.posX, owner.posZ - player.posZ, player.rotationYaw))
                continue;
            if (player == focus) dodged = false;
            boolean accepted = BossCombatEffects.hit(
                owner,
                player,
                DamageSource.causeIndirectMagicDamage(owner, owner),
                (skill == 6 ? 20 : skill == 8 ? 24 : skill == 2 ? 18 : 12) + owner.getCombatPhase() * 2);
            if (owner.getSkillId() != skill || !owner.isEntityAlive()) return;
            if (!accepted) continue;
            connected = true;
            if (skill == 3) {
                player.addVelocity(0, index == 0 ? .65 : -.65, 0);
                if (index == 0 && owner.hasBattlefield()) {
                    // Vanilla knockback is already in motionY. A .65 launch rises < 5 times its
                    // initial speed under normal gravity. Keep even a jumping target inside the floor band.
                    double headroom = Math.max(0, owner.battlefieldY() + 5 - player.posY);
                    player.motionY = Math.min(player.motionY, Math.min(.65, headroom / 5));
                }
                player.velocityChanged = true;
            }
        }
        sound(skill, index, connected);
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
        trails.computeIfAbsent(player, p -> new Trail())
            .add(player, frame);
    }

    private boolean nearby(EntityPlayer p) {
        if (owner.hasBattlefield()) return owner.inBattlefield(p);
        return !(p instanceof FakePlayer) && p.worldObj == owner.worldObj
            && p.isEntityAlive()
            && !p.capabilities.isCreativeMode
            && !p.capabilities.disableDamage
            && owner.getDistanceSqToEntity(p) <= 48 * 48;
    }

    void observe() {
        frame++;
        int seen = 0;
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) raw;
            if (nearby(p)) {
                record(p);
                seen++;
            }
        }
        if (seen != trails.size()) trails.values()
            .removeIf(t -> t.observed != frame);
    }

    void tick() {
        observe();
        int id = owner.getSkillId();
        if (id == 0) {
            if (delay > 0) {
                if (!trails.containsKey(focus)) focus = null;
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
        if (!trails.containsKey(focus)) {
            cancel();
            return;
        }
        int ticks = owner.getSkillTicks() + 1;
        owner.skill(id, ticks);
        if (id == ObserverClock.BLADE && !noReflection && ticks <= ObserverClock.WOUND) {
            aimX[0] = focus.posX;
            aimZ[0] = focus.posZ;
        }
        if (locked < count && ticks == ObserverClock.lock(id, locked)) lock(id, locked);
        int next = 0;
        while (next + 1 < locked && ticks > impacts[next]) next++;
        lookAt(next);
        if (ticks == impacts[next]) strike(next);
        if (owner.getSkillId() == 0 || !owner.isEntityAlive()) return;
        if (ticks >= owner.observerDuration()) finish();
    }

    private void finish() {
        Arrays.fill(marks, null);
        count = locked = 0;
        delay = 24 - owner.getCombatPhase() * 4;
        owner.expose(false);
        owner.skill(0, 0);
    }

    void cancel() {
        for (int i = 0; i < locked; i++)
            if (owner.getSkillId() == ObserverClock.BLADE || owner.getSkillTicks() < impacts[i] + ObserverClock.AFTER)
                signal(i, 2, 0);
        trails.clear();
        focus = null;
        finish();
    }
}
