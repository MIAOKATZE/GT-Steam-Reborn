// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.List;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.AxisAlignedBB;

/** A real echo throughout emergence, incubation and combat. Only the mother owns the recruitment ledger. */
public final class HiveBrood {

    private static final int MEMBER = 1, EGG = 2, MOVING = 4, CHOIR = 8, GIFT = 16;
    private static final int CLOCK = 0xffffff;
    static final String EGG_NAME = "(旧日虚影)硬卵", GUARD_NAME = "(旧日虚影)覆甲巢卫";
    // Shared watcher 12 carries press state on DC02. Only queens' minor children put a runtime owner id here.
    private static final int SOURCE = 12;
    private static final AttributeModifier SONG = new AttributeModifier(
        UUID.fromString("fe5df1e4-9fdd-4d00-ad06-dcaf8c07312c"),
        "Hive resonance",
        .2,
        2).setSaved(false);

    private final EntityOldEcho body;
    private HiveChoir roster;
    private CombatGeometry route;
    private long start;
    private int delay, life, orphan, lane;
    private int ownerChunkX, ownerChunkZ;
    private double base, destination;

    private HiveBrood(EntityOldEcho body) {
        this.body = body;
        ownerChunkX = (int) Math.floor(body.battlefieldX()) >> 4;
        ownerChunkZ = (int) Math.floor(body.battlefieldZ()) >> 4;
    }

    /** Only loaded chunks in this particular arena. A displaced mother can occupy a neighboring chunk. */
    static List<EntityOldEcho> nearby(EntityOldEcho entity) {
        double x = entity.battlefieldX(), y = entity.battlefieldY(), z = entity.battlefieldZ();
        double r = entity.battlefieldRadius() + 6;
        return entity.worldObj.getEntitiesWithinAABB(
            EntityOldEcho.class,
            AxisAlignedBB.getBoundingBox(x - r, y - 10, z - r, x + r, y + 32, z + r));
    }

    void detached(EntityOldEcho queen) {
        roster = null;
        orphan = 0;
        ownerChunkX = (int) Math.floor(queen.posX) >> 4;
        ownerChunkZ = (int) Math.floor(queen.posZ) >> 4;
    }

    private boolean ownerChunkLoaded() {
        return body.worldObj.getChunkProvider()
            .chunkExists(ownerChunkX, ownerChunkZ);
    }

    EntityOldEcho findOwner() {
        // A reloaded queen also initiates one reverse lookup. Sleeping children never scan every world tick.
        if (orphan < 0 ? !ownerChunkLoaded() : orphan != 0 && orphan != 20 && orphan != 39) return null;
        for (EntityOldEcho actor : nearby(body)) {
            if (actor.getKind() == EchoKind.DC08 && actor.isEntityAlive() && body.isSummonedBy(actor)) return actor;
        }
        return null;
    }

    public static boolean member(EntityOldEcho actor) {
        return actor.getKind()
            .isMinor() && (actor.broodState() & MEMBER) != 0;
    }

    public static boolean egg(EntityOldEcho actor) {
        return actor.getKind() == EchoKind.DR04 && (actor.broodState() & EGG) != 0;
    }

    public static boolean rooted(EntityOldEcho actor) {
        return actor.getKind()
            .isMinor() && (actor.broodState() & (EGG | MOVING)) != 0;
    }

    public static boolean enhanced(EntityOldEcho actor) {
        return member(actor) && (actor.broodState() & CHOIR) != 0;
    }

    public static boolean blessed(EntityOldEcho actor) {
        return member(actor) && (actor.broodState() & GIFT) != 0;
    }

    static void bind(EntityOldEcho unit, EntityOldEcho queen) {
        unit.getDataWatcher()
            .updateObject(SOURCE, queen.getEntityId());
    }

    public static EntityOldEcho source(EntityOldEcho actor) {
        if (!member(actor)) return null;
        Entity entity = actor.worldObj.getEntityByID(
            actor.getDataWatcher()
                .getWatchableObjectInt(SOURCE));
        return entity instanceof EntityOldEcho echo && echo.getKind() == EchoKind.DC08
            && echo.isEntityAlive()
            && echo.getDistanceSqToEntity(actor) < 48 * 48 ? echo : null;
    }

    /** A modulo start time allows a tracker arriving midway through a shell's life to see the correct cracks. */
    public static int age(EntityOldEcho actor) {
        int age = ((int) actor.worldObj.getTotalWorldTime() - (actor.broodState() >>> 8)) & CLOCK;
        return age > CLOCK / 2 ? 0 : age;
    }

    private void publish(int state, int age) {
        int origin = (int) body.worldObj.getTotalWorldTime() - age;
        body.setBroodState(origin << 8 | (state & 255) | MEMBER);
    }

    private void name() {
        EchoKind kind = body.getKind();
        String previous = body.getCustomNameTag();
        if (!previous.equals(kind.taggedName) && !previous.equals(EGG_NAME) && !previous.equals(GUARD_NAME)) return;
        body.setCustomNameTag(egg(body) ? EGG_NAME : kind == EchoKind.DR09 ? GUARD_NAME : kind.taggedName);
    }

    static boolean spawn(EntityOldEcho hive, EntityPlayer player, int skill, CombatGeometry site, int index,
        boolean assembled) {
        HiveChoir choir = ((HiveCombat) hive.industrial()).choir;
        EchoKind kind = HiveFormation.kind(skill);
        if (site == null || !choir.available(kind) || !hive.isEntityAlive()) return false;
        double floor = HiveFormation.floor(hive, kind, site.x, site.z);
        if (!(Math.abs(floor - site.y) < .1)) return false;
        EntityOldEcho child = new EntityOldEcho(hive.worldObj);
        child.initializeEcho(kind, "", site.x, floor, site.z, false);
        child.markSummoned(hive, 1200);
        bind(child, hive);
        child.setAttackTarget(player);
        HiveBrood brood = new HiveBrood(child);
        child.brood = brood;
        brood.roster = choir;
        brood.start = choir.time;
        brood.life = kind == EchoKind.DR04 || kind == EchoKind.DR14 ? 1200 : -1;
        if (skill == 7) {
            brood.delay = HiveClock.INCUBATION;
            brood.publish(EGG, 0);
            brood.shell();
        } else if (!assembled) {
            brood.delay = skill == 11 ? HiveClock.MARCH : skill == 8 ? 14 : 29 + index % 6;
            brood.lane = index % 12;
            brood.route = site;
            int row = HiveFormation.row(skill, index);
            brood.base = skill == 11 ? hive.posY
                : skill == 8 ? floor : hive.posY + (row == 0 ? 11.65 : row == 1 ? 8.35 : 5.44);
            brood.destination = floor + (skill == 11 ? 0 : skill == 8 ? 1.24 : 1.44 + (index % 3) * .31);
            brood.publish(MOVING, 0);
            brood.move(0);
        } else {
            brood.publish(0, 0);
            child.setPosition(site.x, floor + (kind.flies() ? 1.4 : 0), site.z);
        }
        brood.name();
        if (!hive.worldObj.spawnEntityInWorld(child)) return false;
        choir.register(child);
        return true;
    }

    private void shell() {
        body.getEntityAttribute(SharedMonsterAttributes.maxHealth)
            .setBaseValue(1);
        body.setHealth(1);
        body.setAttackTarget(null);
    }

    void hatch() {
        if (!egg(body) || !body.isEntityAlive()) return;
        delay = 0;
        body.getEntityAttribute(SharedMonsterAttributes.maxHealth)
            .setBaseValue(EchoKind.DR04.maxHealth);
        body.setHealth(EchoKind.DR04.maxHealth);
        publish(0, 0);
        name();
        roster.hatch(body);
    }

    private void move(int age) {
        double u = HiveClock.smooth((double) age / delay);
        boolean water = body.getKind() == EchoKind.DR14;
        double x = water ? route.x : route.tx + (route.x - route.tx) * u;
        double z = water ? route.z : route.tz + (route.z - route.tz) * u;
        double y = base + (destination - base) * u;
        if (body.getKind() == EchoKind.DR18) y += Math.sin(Math.PI * u) * (.7 + (lane % 3) * .55);
        if (!water) {
            float angle = (float) Math.toDegrees(Math.atan2(route.tx - route.x, route.z - route.tz));
            body.rotationYaw = body.rotationYawHead = body.renderYawOffset = angle;
        }
        if (EchoCombatProjectile.loaded(body.worldObj, body.posX, body.posZ, x, z)) body.setPosition(x, y, z);
    }

    /** During assembly there is no navigation, collision damage, regeneration or wake-up attack. */
    boolean tick(EntityOldEcho parent) {
        if (parent == null || !(parent.industrial() instanceof HiveCombat combat)) {
            freeze();
            if (body.expiredBrood()) body.setDead();
            else if (!ownerChunkLoaded()) orphan = -1;
            else {
                orphan = Math.max(0, orphan) + 1;
                if (orphan >= 40) body.setDead();
            }
            return true;
        }
        orphan = 0;
        if (roster != combat.choir) {
            roster = combat.choir;
            if (!roster.attach(body)) {
                body.setDead();
                return true;
            }
            if (delay > 0) publish(body.broodState(), (int) Math.min(delay, Math.max(0, roster.time - start)));
        }
        if (life > 0 && !enhanced(body) && --life == 0) {
            body.setDead();
            return true;
        }
        if (blessed(body) && !body.isPotionActive(Potion.damageBoost)) body.setBroodState(body.broodState() & ~GIFT);
        if (delay <= 0) return false;
        freeze();
        int age = (int) Math.max(0, Math.min(delay, roster.time - start));
        if (egg(body)) {
            if (age == delay) hatch();
        } else {
            move(age);
            if (age == delay) {
                route = null;
                delay = 0;
                publish(body.broodState() & ~MOVING, 0);
            }
        }
        return true;
    }

    private void freeze() {
        body.motionX = body.motionY = body.motionZ = body.fallDistance = 0;
        body.getNavigator()
            .clearPathEntity();
    }

    /** The queen can still tick after a displaced child's own surroundings have stopped ticking. */
    void recall(EntityOldEcho queen) {
        if (delay > 0 || !body.hasBattlefield()) return;
        // Flying attacks track a point up to 1.5 blocks above a legal player's feet.
        double y = body.posY;
        if (body.getKind()
            .flies() && y > body.battlefieldY()) y = Math.max(y - 1.5, body.battlefieldY());
        if (body.battlefieldContains(body.posX, y, body.posZ)) return;
        double x = body.arenaX(), z = body.arenaZ();
        double floor = HiveFormation.floor(queen, body.getKind(), x, z);
        if (!Double.isFinite(floor)) return;
        body.squad.cancel();
        body.skill(0, 0);
        freeze();
        body.setPositionAndUpdate(
            x,
            floor + (body.getKind()
                .flies() ? 1.4 : 0),
            z);
    }

    void sync(boolean singing, int blessing) {
        if (egg(body)) return;
        int flags = body.broodState() & ~(GIFT | CHOIR);
        IAttributeInstance speed = body.getEntityAttribute(SharedMonsterAttributes.movementSpeed);
        if (singing) {
            flags |= CHOIR;
            if (speed.getModifier(SONG.getID()) == null) speed.applyModifier(SONG);
        } else if (speed.getModifier(SONG.getID()) != null) speed.removeModifier(SONG);
        if (blessing > 0 || blessed(body)) {
            if (blessing > 0) flags |= GIFT;
            gift(Potion.resistance, 1, blessing);
            gift(Potion.regeneration, 1, blessing);
            gift(Potion.damageBoost, 0, blessing);
        }
        body.setBroodState(flags);
    }

    private void gift(Potion effect, int level, int left) {
        // A child can unload while its mother keeps fighting. Vanilla's merge keeps the longer saved timer.
        PotionEffect current = body.getActivePotionEffect(effect);
        if (blessed(body) && current != null
            && current.getAmplifier() == level
            && current.getDuration() <= HiveClock.BLESSING
            && current.getDuration() > left) body.removePotionEffect(effect.id);
        if (left > 0) body.addPotionEffect(new PotionEffect(effect.id, left, level));
    }

    boolean blocks(Entity attacker) {
        if (attacker == null || rooted(body)) return false;
        double bearing = Math.toRadians(body.renderYawOffset);
        return (attacker.posZ - body.posZ) * Math.cos(bearing) > (attacker.posX - body.posX) * Math.sin(bearing);
    }

    void died() {
        orphan = 0; // A fresh death can precede both the child's and its reloaded mother's first tick.
        EntityOldEcho parent = body.battleOwner();
        if (parent != null && parent.industrial() instanceof HiveCombat c) c.choir.died(body);
        else body.reportBroodLoss();
    }

    void write(NBTTagCompound n) {
        n.setInteger("broodDimension", body.worldObj.provider.dimensionId);
        EntityOldEcho queen = roster == null ? null : roster.hive;
        n.setInteger("broodChunkX", queen == null ? ownerChunkX : (int) Math.floor(queen.posX) >> 4);
        n.setInteger("broodChunkZ", queen == null ? ownerChunkZ : (int) Math.floor(queen.posZ) >> 4);
        n.setInteger("broodLife", life);
        n.setLong("broodStart", start);
        n.setInteger("broodDelay", delay);
        if (blessed(body)) n.setBoolean("broodGift", true);
        if (route == null) return;
        n.setInteger("broodLane", lane);
        n.setDouble("broodFromX", route.tx);
        n.setDouble("broodFromY", base);
        n.setDouble("broodFromZ", route.tz);
        n.setDouble("broodToX", route.x);
        n.setDouble("broodToY", destination);
        n.setDouble("broodToZ", route.z);
    }

    static HiveBrood read(EntityOldEcho child, NBTTagCompound n) {
        if (!n.hasKey("broodLife") || !child.isEntityAlive()) return null;
        HiveBrood saved = new HiveBrood(child);
        if (n.hasKey("broodChunkX") && n.hasKey("broodChunkZ")) {
            saved.ownerChunkX = n.getInteger("broodChunkX");
            saved.ownerChunkZ = n.getInteger("broodChunkZ");
        }
        saved.life = Math.max(-1, Math.min(1200, n.getInteger("broodLife")));
        saved.start = Math.max(0, n.getLong("broodStart"));
        boolean egg = child.getKind() == EchoKind.DR04;
        saved.delay = Math.max(0, Math.min(egg ? HiveClock.INCUBATION : HiveClock.MARCH, n.getInteger("broodDelay")));
        int state = saved.delay == 0 ? 0 : egg ? EGG : MOVING;
        if (n.getBoolean("broodGift") && state != EGG) state |= GIFT;
        saved.publish(state, saved.delay == 0 ? 15 : 0);
        saved.name();
        if (saved.delay == 0) return saved;
        if (egg) saved.shell();
        else {
            saved.lane = Math.max(0, Math.min(11, n.getInteger("broodLane")));
            saved.base = n.getDouble("broodFromY");
            saved.destination = n.getDouble("broodToY");
            saved.route = new CombatGeometry(
                CombatGeometry.POINT,
                n.getDouble("broodToX"),
                saved.destination,
                n.getDouble("broodToZ"),
                n.getDouble("broodFromX"),
                n.getDouble("broodFromZ"),
                1,
                0);
        }
        return saved;
    }
}
