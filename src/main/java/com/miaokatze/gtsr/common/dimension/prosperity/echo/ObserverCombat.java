// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionCinematic;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode;

/** The same aperture handles the first confrontation and subsequent voluntary challenges. */
public final class ObserverCombat {

    public static final String PREFIX = "causal_observer:";
    public static final String COURT_PREFIX = CourtCombat.PREFIX;
    static final float WIDTH = 10F, HEIGHT = 12F, COUNTER_FRACTION = .05F;
    static final float RADIATION_MULTIPLIER = 1.5F;
    private static final int DRIFT_RADIUS = 6;
    // Active coatings share DO-02's flags. Bits 0..2 and 5 belong to the entity (scar, resistance and tremor).
    public static final int SKIPPING = 8, WHITE = 16, REVERSED = 64;
    private static final int COATINGS = SKIPPING | WHITE | REVERSED;
    private static final int[][] ROTATIONS = { { 1, 4, 2, 1, 4 }, { 3, 5, 1, 2, 4 }, { 6, 7, 3, 5, 1, 2, 4 },
        { 8, 9, 11, 10, 5, 6, 3, 7, 2, 4, 1 } };

    private final EntityOldEcho owner;
    private final CombatGeometry[] marks = new CombatGeometry[1];
    private final Set<UUID> swept = new HashSet<>();
    private int serial, cursor, lastPhase, delay = 15;
    private int skip, white, reverse, skipCooldown, reverseCooldown;
    private EntityPlayer focus, shooter;
    private boolean noReflection, returning, rotationCast;
    private float refund;

    ObserverCombat(EntityOldEcho owner) {
        this.owner = owner;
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

    public static boolean challenge(EntityPlayer player, TileRemasterNode tile) {
        if (!"core-story-reading".equals(tile.nodeId) || !RemasterRuntime.valid(player, tile)) return false;
        FictionTimeline timeline = FictionTimeline.get(player.worldObj);
        if (timeline.fighting()) return message(player, "active");
        RemasterData data = RemasterData.get(player.worldObj);
        // Sneaking at another unfinished ring must still go through its own fifteen pedestals.
        if (!timeline.completedAt(data, tile.siteId)) return false;
        if (!player.isSneaking() || player.getHeldItem() != null || player.capabilities.isCreativeMode)
            return message(player, "summon");
        return FictionCinematic.begin(player, data.site(tile.siteId), false);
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

    static boolean unlocked(int phase, int slot) {
        int first = ObserverClock.phase(slot);
        return first > 0 && first <= phase && phase <= 4;
    }

    boolean skipping() {
        return skip > 0;
    }

    private boolean ready(int slot) {
        return switch (slot) {
            case ObserverClock.SKIP -> skipCooldown == 0;
            case ObserverClock.NEGATIVE -> reverse == 0 && white == 0;
            case ObserverClock.REVERSE -> reverseCooldown == 0 && white == 0;
            default -> true;
        };
    }

    void write(NBTTagCompound n) {
        n.setInteger("observerCursor", cursor);
        n.setInteger("observerPhase", lastPhase);
        n.setInteger("observerSkip", skip);
        n.setInteger("observerSkipCooldown", skipCooldown);
        n.setInteger("observerWhite", white);
        n.setInteger("observerReverse", reverse);
        n.setInteger("observerReverseCooldown", reverseCooldown);
    }

    private static int timer(NBTTagCompound n, String key, int max) {
        return Math.max(0, Math.min(max, n.getInteger(key)));
    }

    void read(NBTTagCompound n) {
        serial = owner.getSkillAnnouncementSerial() % 1000000;
        lastPhase = n.getInteger("observerPhase");
        cursor = Math.max(0, n.getInteger("observerCursor"));
        skip = timer(n, "observerSkip", ObserverClock.lifetime(ObserverClock.SKIP));
        skipCooldown = Math.max(skip, timer(n, "observerSkipCooldown", ObserverClock.cooldown(ObserverClock.SKIP)));
        reverse = timer(n, "observerReverse", ObserverClock.lifetime(ObserverClock.REVERSE));
        reverseCooldown = Math
            .max(reverse, timer(n, "observerReverseCooldown", ObserverClock.cooldown(ObserverClock.REVERSE)));
        white = reverse > 0 ? 0 : timer(n, "observerWhite", ObserverClock.lifetime(ObserverClock.NEGATIVE));
        publish();
    }

    private void publish() {
        int old = owner.getDataWatcher()
            .getWatchableObjectInt(16);
        int next = (old & ~COATINGS) | (skip > 0 ? SKIPPING : 0)
            | (white > 0 ? WHITE : 0)
            | (reverse > 0 ? REVERSED : 0);
        if (reverse == 0) next &= 255;
        if (old != next) owner.getDataWatcher()
            .updateObject(16, next);
    }

    /** Called before the cast clock. A coating applied on tick t lasts through t + lifetime - 1. */
    void tickStatus() {
        if (skipCooldown > 0) skipCooldown--;
        if (reverseCooldown > 0) reverseCooldown--;
        boolean changed = skip > 0 && --skip == 0;
        changed |= white > 0 && --white == 0;
        changed |= reverse > 0 && --reverse == 0;
        if (changed) publish();
    }

    private void coat(int slot) {
        int life = ObserverClock.lifetime(slot);
        if (slot == ObserverClock.SKIP) {
            skip = life;
            skipCooldown = ObserverClock.cooldown(slot);
            owner.updateResistance();
        } else if (slot == ObserverClock.NEGATIVE) white = life;
        else {
            reverse = life;
            reverseCooldown = ObserverClock.cooldown(slot);
        }
        publish();
    }

    /**
     * This is the health write after Forge, armour, absorption and the shared per-shot cap. Direct script writes,
     * cancelled hits and attacks with no loss do not consume the negative. Phase ceilings are applied by setHealth.
     */
    float resolve(DamageSource source, float before, float health) {
        if (source == null || !(health < before)) return health;
        if (returning) return before;
        if (skip == 0 && white == 0 && reverse == 0) return health;
        float damage = (float) ((before - health) * (skip > 0 ? .6 : 1));
        if (!(source.getEntity() instanceof EntityPlayer player) || !owner.inBattlefield(player))
            return before - damage;
        if (white > 0) {
            white = 0;
            publish();
            shooter = player;
            refund = damage;
            return before;
        }
        if (reverse > 0) {
            // Coalesce pellets in the existing watcher. The final bearing remains visible even at the phase cap.
            double x = player.posX - owner.posX, z = player.posZ - owner.posZ;
            double y = player.posY + player.getEyeHeight() - owner.posY - owner.height * .5;
            int flags = owner.getDataWatcher()
                .getWatchableObjectInt(16);
            int stamp = ((flags >>> 24) + 1) & 127;
            int bearing = (int) Math.round(Math.atan2(x, z) * 128 / Math.PI) & 255;
            int elevation = (int) Math.round(Math.atan2(y, Math.hypot(x, z)) * 128 / Math.PI) & 255;
            owner.getDataWatcher()
                .updateObject(16, flags & 255 | bearing << 8 | elevation << 16 | stamp << 24);
            return before + damage;
        }
        return before - damage;
    }

    /** Dispatch after the owner's health write. Clear before calling Forge: a thorn or an event may re-enter. */
    void reflect() {
        if (shooter == null) return;
        EntityPlayer player = shooter;
        shooter = null;
        owner.hurtResistantTime = 0;
        if (!owner.inBattlefield(player)) return;
        if (player instanceof EntityPlayerMP mp) CombatEffects
            .sendTo(mp, owner, serial * 32 + 1, 1, ObserverClock.AFTER, 3, point(player), ObserverClock.NEGATIVE, 2);
        returning = true;
        try {
            BossCombatEffects.pulse(owner, player, BossCombatEffects.indirectMagic(owner), refund);
        } finally {
            returning = false;
        }
    }

    private static CombatGeometry point(EntityPlayer actor) {
        return new CombatGeometry(CombatGeometry.POINT, actor.posX, actor.posY, actor.posZ, 0, 0, .5, 0);
    }

    private CombatGeometry plane(int skill) {
        if (ObserverClock.causal(skill)) return point(focus);
        boolean local = skill == ObserverClock.EXPOSURE || skill == ObserverClock.VOLLEY;
        double x = local ? focus.posX : owner.posX, z = local ? focus.posZ : owner.posZ;
        double dx = focus.posX - owner.posX, dz = focus.posZ - owner.posZ;
        double len = Math.hypot(dx, dz);
        if (len < .001) {
            dx = 0;
            dz = len = 1;
        }
        double y = owner.hasBattlefield() && !local ? owner.battlefieldY()
            : CombatGeometry.groundY(owner.worldObj, x, focus.posY, z);
        double radius = switch (skill) {
            case ObserverClock.EXPOSURE -> ObserverPattern.ringOuter(skill, 2);
            case ObserverClock.VOLLEY -> Math.hypot(
                ObserverPattern.column(1, ObserverPattern.COLUMNS - 1) + ObserverPattern.HALF_WIDTH,
                ObserverPattern.HALF_LENGTH);
            case ObserverClock.GAZE -> ObserverPattern.GAZE_MAX;
            case ObserverClock.ECLIPSE -> ObserverPattern.outer(0);
            default -> 3;
        };
        return new CombatGeometry(CombatGeometry.LINE, x, y, z, x + dx / len, z + dz / len, radius, 0);
    }

    private void signal(EntityPlayerMP viewer, int stage, int left) {
        int skill = owner.getSkillId();
        EntityPlayer victim = ObserverClock.causal(skill) && !noReflection && stage != 2 ? focus : null;
        int direction = noReflection ? 1 : 0;
        if (viewer == null) CombatEffects.send(owner, serial * 32, stage, left, 3, marks[0], skill, direction, victim);
        else CombatEffects.sendTo(viewer, owner, serial * 32, stage, left, 3, marks[0], skill, direction, victim);
    }

    void onStartTracking(EntityPlayerMP viewer) {
        int skill = owner.getSkillId(), age = owner.getSkillTicks();
        if (skill == 0 || marks[0] == null) return;
        int contact = ObserverClock.contact(skill, 0);
        boolean live = age >= contact;
        int left = (live ? ObserverClock.end(skill) : contact) - age;
        if (left > 0) signal(viewer, live ? 1 : 0, left);
    }

    /** Missing the reflection is permanent for this one cast, even if the tremor ends before the wound. */
    void disrupt() {
        int skill = owner.getSkillId();
        if (ObserverClock.causal(skill) && !noReflection
            && owner.getCombatPhase() < 4
            && !skipping()
            && owner.getSkillTicks() < ObserverClock.contact(skill, 0)) {
            loseTarget();
        }
    }

    private void loseTarget() {
        noReflection = true;
        signal(null, 0, ObserverClock.contact(owner.getSkillId(), 0) - owner.getSkillTicks());
    }

    boolean begin(int slot, EntityPlayer actor) {
        int phase = owner.getCombatPhase();
        if (!unlocked(phase, slot) || !ready(slot)
            || owner.getSkillId() != 0
            || owner.getPhaseLockTicks() > 0
            || !attacker(owner, actor)) return false;
        rotationCast = false;
        focus = actor;
        noReflection = ObserverClock.causal(slot) && phase < 4 && !skipping() && owner.isConvulsing();
        marks[0] = plane(slot);
        owner.skill(slot, 0);
        owner.announceSkill(slot);
        serial = owner.getSkillAnnouncementSerial() % 1000000;
        look(slot, 0);
        signal(null, 0, ObserverClock.contact(slot, 0));
        return true;
    }

    private void choose() {
        int phase = owner.getCombatPhase();
        if (phase != lastPhase) {
            cursor = 0;
            lastPhase = phase;
        }
        int[] order = ROTATIONS[phase - 1];
        for (int i = 0; i < order.length; i++) {
            int next = order[cursor % order.length];
            cursor = (cursor % order.length + 1) % order.length;
            if (begin(next, focus)) {
                rotationCast = true;
                return;
            }
        }
        delay = 10;
    }

    private boolean coatingFollows() {
        if (!rotationCast || lastPhase != owner.getCombatPhase()) return false;
        // Peek once at recovery. Only choose() may advance past an unavailable coating.
        int[] order = ROTATIONS[lastPhase - 1];
        int next = order[cursor % order.length];
        return ObserverClock.amount(next, 0) == 0 && ready(next);
    }

    private void look(int skill, int age) {
        CombatGeometry mark = marks[0];
        double dx = mark.x - owner.posX, dz = mark.z - owner.posZ;
        if (ObserverClock.causal(skill) && age < ObserverClock.contact(skill, 0) && !noReflection) {
            dx = focus.posX - owner.posX;
            dz = focus.posZ - owner.posZ;
        } else if (skill == ObserverClock.GAZE || skill == ObserverClock.ECLIPSE || dx * dx + dz * dz < .001) {
            double theta = Math.atan2(mark.tx - mark.x, mark.tz - mark.z);
            if (skill == ObserverClock.GAZE) theta += Math.toRadians(ObserverPattern.sweep(age));
            dx = Math.sin(theta) * 17;
            dz = Math.cos(theta) * 17;
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        owner.rotationYawHead += MathHelper.wrapAngleTo180_float(yaw - owner.rotationYawHead);
        double dy = owner.posY + owner.height * .5 - mark.y - (ObserverClock.causal(skill) ? 1.15 : 0);
        owner.rotationPitch = (float) Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
    }

    private void strike(int skill, int beat, int age) {
        CombatGeometry mark = marks[0];
        boolean continuous = ObserverClock.through(skill, beat) > ObserverClock.contact(skill, beat);
        // A returning gaze can catch the same player again. One continuous pass still hits at most once.
        if (continuous && age == ObserverClock.contact(skill, beat)) swept.clear();
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer player = (EntityPlayer) raw;
            if (continuous && swept.contains(player.getUniqueID())
                || !ObserverPattern.covers(mark, skill, age, player.posX, player.posY, player.posZ)
                || !attacker(owner, player)
                || !mark.sharesFloor(owner.worldObj, player.posX, player.posY, player.posZ)) continue;
            if (continuous) swept.add(player.getUniqueID());
            float amount = ObserverClock.amount(skill, beat);
            if (skill == ObserverClock.ECLIPSE) BossCombatEffects.hitEclipse(owner, player, amount);
            else BossCombatEffects.hitFinal(owner, player, BossCombatEffects.indirectMagic(owner), amount);
            if (owner.getSkillId() != skill || !owner.isEntityAlive()) return;
        }
    }

    private void wound(int skill) {
        int total = ObserverClock.amount(skill, 0);
        DamageSource magic = BossCombatEffects.indirectMagic(owner);
        if (skill == ObserverClock.IMPLOSION) {
            DamageSource explosion = BossCombatEffects.physical(owner)
                .setExplosion();
            BossCombatEffects.hitFinal(owner, focus, magic, total - 40, explosion, 40, 0);
        } else {
            int fire = skill == ObserverClock.CINDER ? 14 : skill == ObserverClock.LANCE ? 12 : 0;
            BossCombatEffects.hitFinal(owner, focus, magic, total, fire);
        }
    }

    private void drift() {
        if (focus == null || !owner.inBattlefield(focus)) {
            owner.towardsCenter(.18);
            return;
        }
        double dx = focus.posX - owner.posX, dz = focus.posZ - owner.posZ;
        double speed = ((serial & 1) == 0 ? -.21 : .21) / Math.max(.5, Math.hypot(dx, dz));
        if (!owner.arenaStep(-dz * speed, dx * speed, DRIFT_RADIUS)) owner.towardsCenter(.18);
        owner.faceEntity(focus, 18, 18);
    }

    private boolean sameLife() {
        if (!owner.inBattlefield(focus)) return false;
        // Entity.equals uses the network id, which a replacement body can inherit.
        for (Object raw : owner.worldObj.playerEntities) if (raw == focus) return true;
        return false;
    }

    void tick() {
        int id = owner.getSkillId();
        if (id == 0) {
            if (delay > 0) {
                drift();
                delay--;
                return;
            }
            focus = target();
            if (focus == null) delay = 19;
            else choose();
            return;
        }
        int age = owner.getSkillTicks() + 1, at = ObserverClock.contact(id, 0);
        boolean causal = ObserverClock.causal(id);
        // Never bind to a replacement player after death, disconnect or a dimension change.
        if (causal && !noReflection && age <= at && !sameLife()) loseTarget();
        owner.skill(id, age);
        if (age == at) {
            if (causal && !noReflection) marks[0] = point(focus);
            signal(null, 1, ObserverClock.end(id) - at);
        }
        look(id, age);
        if (causal) {
            if (age == at && !noReflection) wound(id);
        } else if (ObserverClock.amount(id, 0) == 0) {
            if (age == at) coat(id);
        } else if (age >= at && age <= ObserverClock.last(id)) {
            for (int i = 0; i < ObserverClock.count(id, 4); i++) {
                if (age < ObserverClock.contact(id, i) || age > ObserverClock.through(id, i)) continue;
                strike(id, i, age);
                break;
            }
        }
        if (owner.getSkillId() == id && age >= ObserverClock.end(id)) {
            finish();
            // Keep the full cast, omitting only the drift immediately before or after a coating.
            if (ObserverClock.amount(id, 0) == 0 || coatingFollows()) delay = 0;
        }
    }

    private void finish() {
        swept.clear();
        marks[0] = null;
        delay = 24 - owner.getCombatPhase() * 4;
        owner.expose(false);
        owner.skill(0, 0);
    }

    void cancel() {
        if (owner.getSkillId() > 0 && marks[0] != null) signal(null, 2, 0);
        focus = null;
        finish();
    }
}
