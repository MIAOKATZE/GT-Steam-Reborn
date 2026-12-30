// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.EntityInteractEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerUseItemEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.world.WorldEvent;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ArenaFlight;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.CourtSignal;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.CourtSignal.Subject;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionNetwork;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** One STOP snapshot. Never pause a world, the boss clock or an unrelated player's input. */
public final class CourtStasis {

    private static final Map<EntityPlayer, CourtStasis> HELD = new IdentityHashMap<>();
    private static final List<CourtStasis> ACTIVE = new ArrayList<>();
    public static Predicate<Entity> clientHeld;

    private final EntityOldEcho owner;
    private final World world;
    private final int serial, round;
    private final long deadline;
    private final Map<EntityPlayer, Hold> locked = new IdentityHashMap<>();
    private boolean ended;

    public static void register() {
        Hooks hooks = new Hooks();
        MinecraftForge.EVENT_BUS.register(hooks);
        FMLCommonHandler.instance()
            .bus()
            .register(hooks);
    }

    private CourtStasis(EntityOldEcho owner) {
        this.owner = owner;
        world = owner.worldObj;
        serial = owner.getSkillAnnouncementSerial();
        round = owner.battleRound();
        deadline = world.getTotalWorldTime() + CourtClock.RESUME - CourtClock.STOP + 2;
    }

    public static boolean held(EntityPlayer player) {
        if (player == null || player.worldObj == null) return false;
        if (player.worldObj.isRemote) return clientHeld != null && clientHeld.test(player);
        return !HELD.isEmpty() && HELD.containsKey(player);
    }

    /** Called only by GTSR projectile classes. Other arenas in this dimension continue to run. */
    public static boolean paused(Entity object) {
        if (object.worldObj.isRemote) return clientHeld != null && clientHeld.test(object);
        for (int i = 0; i < ACTIVE.size(); i++) {
            CourtStasis cast = ACTIVE.get(i);
            if (cast.world != object.worldObj || cast.locked.isEmpty()) continue;
            EntityOldEcho owner = cast.owner;
            if (CourtClock.inFlightVolume(
                object.posX - owner.battlefieldX(),
                object.posY - owner.battlefieldY(),
                object.posZ - owner.battlefieldZ(),
                owner.battlefieldRadius())) return true;
        }
        return false;
    }

    private static final class Hold {

        final EntityPlayer player;
        final Subject pose;
        final long life;
        final double vx, vy, vz;
        final float fall;

        Hold(EntityPlayer player) {
            this.player = player;
            pose = new Subject(player);
            life = CourtJudgement.life(player);
            vx = player.motionX;
            vy = player.motionY;
            vz = player.motionZ;
            fall = player.fallDistance;
            if (player.isUsingItem()) player.clearItemInUse();
        }

        void pin() {
            EntityPlayer p = player;
            double y = pose.feet() + p.yOffset;
            if (p.getDistanceSq(pose.x(), y, pose.z()) > .000001) p.setPosition(pose.x(), y, pose.z());
            p.rotationYawHead = p.rotationYaw = pose.yaw();
            p.rotationPitch = pose.pitch();
            p.moveForward = p.moveStrafing = p.fallDistance = 0;
            p.motionX = p.motionY = p.motionZ = 0;
            ArenaFlight.suspended(p);
        }

        void free() {
            player.motionX = vx;
            player.motionY = vy;
            player.motionZ = vz;
            player.fallDistance = fall;
            player.velocityChanged = true;
        }
    }

    static CourtStasis stop(EntityOldEcho owner) {
        CourtStasis cast = new CourtStasis(owner);
        List<Subject> subjects = new ArrayList<>();
        for (Object raw : cast.world.playerEntities) {
            EntityPlayer p = (EntityPlayer) raw;
            if (!CourtCombat.targetable(owner, p) || HELD.containsKey(p)) continue;
            Hold hold = new Hold(p);
            cast.locked.put(p, hold);
            HELD.put(p, cast);
            hold.pin();
            subjects.add(hold.pose);
        }
        if (!subjects.isEmpty()) {
            ACTIVE.add(cast);
            cast.send(CourtSignal.STOP, subjects);
        }
        return cast;
    }

    private void send(int stage, List<Subject> subjects) {
        if (!subjects.isEmpty()) FictionNetwork.stasis(owner, round, serial, stage, subjects);
    }

    private boolean current() {
        // Unloading a chunk leaves the old Java object alive. Its runtime ID may already have a new owner.
        return owner.isEntityAlive() && owner.worldObj == world
            && world.getEntityByID(owner.getEntityId()) == owner
            && owner.battleRound() == round
            && owner.getSkillAnnouncementSerial() == serial
            && owner.getSkillId() == CourtClock.STASIS;
    }

    static boolean listed(EntityPlayer player) {
        for (Object member : player.worldObj.playerEntities) if (member == player) return true;
        return false;
    }

    private boolean present(Hold hold) {
        EntityPlayer p = hold.player;
        return p.getEntityId() == hold.pose.entity() && p.getUniqueID()
            .equals(hold.pose.id())
            && CourtCombat.targetable(owner, p)
            && listed(p)
            && CourtJudgement.sameLife(p, hold.life)
            && (!(p instanceof EntityPlayerMP mp) || mp.playerNetServerHandler == null
                || mp.playerNetServerHandler.playerEntity == mp
                    && mp.playerNetServerHandler.netManager.isChannelOpen());
    }

    private void drop(EntityPlayer p) {
        Hold hold = locked.remove(p);
        if (hold == null) return;
        HELD.remove(p, this);
        // A teleport, respawn or an external removal already owns the player's new motion.
        if (present(hold)) hold.free();
        send(CourtSignal.CANCEL, java.util.Collections.singletonList(hold.pose));
        if (locked.isEmpty()) ACTIVE.remove(this);
    }

    void maintain() {
        if (ended) return;
        if (!current()) {
            release(null);
            return;
        }
        List<EntityPlayer> absent = null;
        for (Hold hold : locked.values()) {
            if (present(hold)) hold.pin();
            else {
                if (absent == null) absent = new ArrayList<>();
                absent.add(hold.player);
            }
        }
        if (absent != null) for (EntityPlayer p : absent) drop(p);
    }

    /** Release the entire snapshot before the first damage callback can kill a player or retire the encounter. */
    void release(CourtJudgement judgment) {
        if (ended) return;
        ended = true;
        ACTIVE.remove(this);
        List<Subject> gone = new ArrayList<>(), hit = new ArrayList<>();
        List<Hold> victims = new ArrayList<>();
        boolean strike = judgment != null && current() && owner.getSkillTicks() == CourtClock.RESUME;
        for (Hold hold : locked.values()) {
            EntityPlayer p = hold.player;
            HELD.remove(p, this);
            boolean eligible = present(hold);
            if (eligible) hold.free();
            if (strike && eligible) {
                victims.add(hold);
                hit.add(hold.pose);
            } else gone.add(hold.pose);
        }
        locked.clear();
        send(CourtSignal.CANCEL, gone);
        send(CourtSignal.STRIKE, hit);
        for (Hold hold : victims) {
            if (!current()) break;
            if (present(hold)) judgment.strike(owner, hold.player);
        }
    }

    void replay(EntityPlayerMP viewer) {
        if (ended || locked.isEmpty() || !current()) return;
        List<Subject> subjects = new ArrayList<>();
        for (Hold hold : locked.values()) if (present(hold)) subjects.add(hold.pose);
        FictionNetwork.replay(viewer, owner, round, serial, subjects);
    }

    /** Empty fast paths; no active site means no entity scans or status polling. */
    public static final class Hooks {

        private static void leave(EntityPlayer player) {
            if (player.worldObj.isRemote) return;
            CourtStatus.leave(player);
            if (HELD.isEmpty()) return;
            CourtStasis cast = HELD.get(player);
            if (cast != null) cast.drop(player);
        }

        @SubscribeEvent
        public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
            leave(event.player);
        }

        @SubscribeEvent
        public void transfer(PlayerEvent.PlayerChangedDimensionEvent event) {
            leave(event.player);
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void died(LivingDeathEvent event) {
            if (event.entityLiving instanceof EntityPlayer p) leave(p);
        }

        @SubscribeEvent
        public void clonePlayer(net.minecraftforge.event.entity.player.PlayerEvent.Clone event) {
            if (event.entityPlayer.worldObj.isRemote) return;
            leave(event.original);
            CourtJudgement.cloneLife(event.original, event.entityPlayer, event.wasDeath);
        }

        @SubscribeEvent
        public void tick(TickEvent.PlayerTickEvent event) {
            EntityPlayer p = event.player;
            if (p.worldObj.isRemote || HELD.isEmpty()) return;
            CourtStasis cast = HELD.get(p);
            if (cast == null) return;
            Hold hold = cast.locked.get(p);
            if (!cast.current()) cast.release(null);
            else if (!cast.present(hold)) cast.drop(p);
            else hold.pin();
        }

        @SubscribeEvent
        public void expired(TickEvent.WorldTickEvent event) {
            if (event.world.isRemote || event.phase != TickEvent.Phase.END) return;
            for (int i = ACTIVE.size() - 1; i >= 0; i--) {
                CourtStasis cast = ACTIVE.get(i);
                if (event.world == cast.world && (!cast.current() || event.world.getTotalWorldTime() > cast.deadline))
                    cast.release(null);
            }
        }

        @SubscribeEvent
        public void unload(WorldEvent.Unload event) {
            if (event.world.isRemote) return;
            for (Object member : event.world.playerEntities) CourtStatus.leave((EntityPlayer) member);
            for (int i = ACTIVE.size() - 1; i >= 0; i--) {
                CourtStasis cast = ACTIVE.get(i);
                if (event.world == cast.world) cast.release(null);
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void interact(PlayerInteractEvent event) {
            if (held(event.entityPlayer)) event.setCanceled(true);
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void entity(EntityInteractEvent event) {
            if (held(event.entityPlayer)) event.setCanceled(true);
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void attack(AttackEntityEvent event) {
            if (held(event.entityPlayer)) event.setCanceled(true);
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void start(PlayerUseItemEvent.Start event) {
            if (held(event.entityPlayer)) event.setCanceled(true);
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void mine(BlockEvent.BreakEvent event) {
            if (held(event.getPlayer())) event.setCanceled(true);
        }
    }
}
