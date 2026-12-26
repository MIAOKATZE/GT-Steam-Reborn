// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.INetHandler;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.WorldEvent;

import com.miaokatze.gtsr.client.network.ClientRecipientIdentity;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtStasis;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.CourtSignal;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.CourtSignal.Subject;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionNetwork;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The recipient, world, cast and target life must still match when the render thread consumes a lock. */
@SideOnly(Side.CLIENT)
public final class CourtStasisView {

    private static final Map<Integer, Group> GROUPS = new HashMap<>();

    public static void register() {
        CourtStasisView view = new CourtStasisView();
        FictionNetwork.courtReceiver = CourtStasisView::receive;
        CourtStasis.clientHeld = CourtStasisView::paused;
        FMLCommonHandler.instance()
            .bus()
            .register(view);
        MinecraftForge.EVENT_BUS.register(view);
        MinecraftForge.EVENT_BUS.register(new CourtMarks());
    }

    /**
     * A stale STOP cannot start a hold. Once accepted, wait for the release edge.
     * The sparse watcher clock can predict tick 108 before a slow server reaches it.
     */
    static int heldAge(CourtSignal cast, UUID source, int serial, int skill, int predicted, boolean active) {
        if (!cast.source.equals(source) || cast.serial != serial
            || skill != CourtClock.STASIS
            || predicted < 0
            || !active && predicted >= CourtClock.RESUME) return -1;
        return Math.max(CourtClock.STOP, Math.min(CourtClock.RESUME - 1, predicted));
    }

    /** A position correction across the arena boundary must win over a delayed hold or cancel packet. */
    static boolean displaced(CourtSignal cast, Subject pose, double x, double y, double z) {
        double dx = x - pose.x(), dy = y - pose.feet(), dz = z - pose.z();
        if (dx * dx + dy * dy + dz * dz <= 4) return false;
        double height = y - cast.y;
        return cast.radius < 48 && (height < -1 || height > 5)
            || !CourtClock.inFlightVolume(x - cast.x, height, z - cast.z, cast.radius);
    }

    private static final class Group {

        final ClientRecipientIdentity.Audience audience;
        final Subject subject;
        final CourtSignal cast;
        final boolean local;
        EntityPlayer actor;
        boolean active;
        int tick = CourtClock.STOP, previous = CourtClock.STOP, stoppedAt, idle, after = -1, grace;
        float limbSwing, stride, swing, torso;

        Group(ClientRecipientIdentity.Audience audience, Subject subject, CourtSignal cast) {
            this.audience = audience;
            this.subject = subject;
            this.cast = cast;
            local = subject.id()
                .equals(audience.player());
        }

        boolean same(CourtSignal s) {
            return cast.entity == s.entity && cast.round == s.round
                && cast.serial == s.serial
                && cast.source.equals(s.source);
        }

        boolean bind(Minecraft mc) {
            Entity current = local ? mc.thePlayer : mc.theWorld.getEntityByID(subject.entity());
            if (current == null) return !local && actor == null;
            if (!(current instanceof EntityPlayer p) || p.getEntityId() != subject.entity()
                || !eligible(p)
                || !local && (p == mc.thePlayer || !p.getUniqueID()
                    .equals(subject.id())))
                return false;
            if (actor != null) return actor == current;
            actor = p;
            stoppedAt = p.ticksExisted;
            limbSwing = p.limbSwing;
            stride = p.limbSwingAmount;
            swing = p.swingProgress;
            torso = p.renderYawOffset;
            return true;
        }

        boolean eligible(EntityPlayer p) {
            return p.isEntityAlive() && (!local || !p.capabilities.isCreativeMode && !p.capabilities.disableDamage
                && !displaced(cast, subject, p.posX, p.posY - p.yOffset, p.posZ));
        }

        void pose() {
            EntityPlayer p = actor;
            if (p == null || after >= 0) return;
            double y = subject.feet() + p.yOffset;
            p.setPosition(subject.x(), y, subject.z());
            p.prevPosX = p.lastTickPosX = p.posX;
            p.prevPosY = p.lastTickPosY = p.posY;
            p.prevPosZ = p.lastTickPosZ = p.posZ;
            p.rotationYaw = p.prevRotationYaw = p.rotationYawHead = p.prevRotationYawHead = subject.yaw();
            p.rotationPitch = p.prevRotationPitch = subject.pitch();
            p.renderYawOffset = p.prevRenderYawOffset = torso;
            p.motionX = p.motionY = p.motionZ = 0;
            p.limbSwing = limbSwing;
            p.limbSwingAmount = p.prevLimbSwingAmount = stride;
            p.swingProgress = p.prevSwingProgress = swing;
            p.moveForward = p.moveStrafing = 0;
            p.setJumping(false);
            if (p instanceof EntityPlayerSP sp) {
                sp.movementInput.moveForward = sp.movementInput.moveStrafe = 0;
                sp.movementInput.jump = false;
                sp.renderArmYaw = sp.prevRenderArmYaw = subject.yaw();
                sp.renderArmPitch = sp.prevRenderArmPitch = subject.pitch();
            }
        }

        boolean advance(Minecraft mc) {
            if (!audience.current()) return false;
            Entity source = mc.theWorld.getEntityByID(cast.entity);
            // A pending edge is inert while waiting for the caster's spawn and watcher data.
            int age = source instanceof EntityOldEcho owner && owner.isEntityAlive() && owner.isCourtBattle() ? heldAge(
                cast,
                owner.getUniqueID(),
                owner.getSkillAnnouncementSerial(),
                owner.getSkillId(),
                owner.getSkillTicks(),
                active) : -1;
            if (age < 0) return !active && ++grace <= 4;
            if (after >= 0) return ++after < CourtClock.AFTER;
            if (!bind(mc)) return false;
            if (!active) {
                active = true;
                tick = age;
                if (local) {
                    flush(mc.gameSettings);
                    mc.thePlayer.clearItemInUse();
                }
            }
            previous = tick;
            tick = Math.max(tick, age);
            idle = tick == previous ? idle + 1 : 0;
            pose();
            return idle <= 65;
        }
    }

    private static void receive(CourtSignal s, INetHandler connection) {
        var audience = ClientRecipientIdentity.capture(connection, s.dimension, s.recipient);
        if (audience == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        mc.func_152344_a(() -> {
            if (!audience.current()) return;
            for (Subject subject : s.subjects) {
                Group old = GROUPS.get(subject.entity());
                if (old != null && !old.audience.current()) {
                    GROUPS.remove(subject.entity());
                    old = null;
                }
                if (s.stage != CourtSignal.STOP) {
                    if (old == null || !old.same(s)
                        || old.after >= 0
                        || !old.subject.id()
                            .equals(subject.id()))
                        continue;
                    if (old.local && old.active) flush(mc.gameSettings);
                    if (s.stage == CourtSignal.STRIKE && old.active && old.bind(mc)) {
                        old.after = 0;
                        if (old.local) BattleCamera.stasis(mc.thePlayer);
                    } else GROUPS.remove(subject.entity());
                    continue;
                }
                if (old != null && old.same(s)) continue;
                Group group = new Group(audience, subject, s);
                if (group.advance(mc) && (group.active || old == null || !old.active))
                    GROUPS.put(subject.entity(), group);
            }
        });
    }

    private static Group group(EntityPlayer p) {
        if (p == null || GROUPS.isEmpty()) return null;
        Group g = GROUPS.get(p.getEntityId());
        return g != null && g.active && g.after < 0 && g.actor == p && g.eligible(p) ? g : null;
    }

    /** Weapon effect packets may arrive before that player's first weapon snapshot. */
    public static boolean held(int entity) {
        if (GROUPS.isEmpty()) return false;
        Group g = GROUPS.get(entity);
        return g != null && group(g.actor) == g
            && g.audience.current()
            && Minecraft.getMinecraft().theWorld.getEntityByID(entity) == g.actor;
    }

    private static boolean paused(Entity object) {
        if (GROUPS.isEmpty()) return false;
        if (object instanceof EntityPlayer p) return group(p) != null;
        if (object.worldObj != Minecraft.getMinecraft().theWorld) return false;
        for (Group group : GROUPS.values()) {
            CourtSignal s = group.cast;
            if (!group.active || group.after >= 0) continue;
            if (CourtClock.inFlightVolume(object.posX - s.x, object.posY - s.y, object.posZ - s.z, s.radius))
                return true;
        }
        return false;
    }

    public static int sample(EntityPlayer p) {
        Group g = group(p);
        return g == null ? p.ticksExisted : g.stoppedAt;
    }

    public static boolean restrain(EntityPlayer p) {
        Group g = group(p);
        if (g == null) return false;
        g.pose();
        return true;
    }

    private static void release(KeyBinding binding) {
        KeyBinding.setKeyBindState(binding.getKeyCode(), false);
        while (binding.isPressed()) {
            // Consume every vanilla queued press without triggering the action.
        }
    }

    private static void flush(GameSettings keys) {
        release(keys.keyBindAttack);
        release(keys.keyBindUseItem);
        release(keys.keyBindPickBlock);
        release(keys.keyBindDrop);
        release(keys.keyBindJump);
        release(keys.keyBindSprint);
        for (KeyBinding key : keys.keyBindsHotbar) release(key);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void mouse(MouseEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen == null && group(mc.thePlayer) != null) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void tick(TickEvent.ClientTickEvent event) {
        if (GROUPS.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null) {
            GROUPS.clear();
            return;
        }
        if (group(mc.thePlayer) != null) flush(mc.gameSettings);
        if (event.phase == TickEvent.Phase.END && !mc.isGamePaused()) GROUPS.values()
            .removeIf(g -> !g.advance(mc));
    }

    @SubscribeEvent
    public void unload(WorldEvent.Unload event) {
        if (event.world.isRemote) GROUPS.clear();
    }

    @SubscribeEvent
    public void render(RenderWorldLastEvent event) {
        if (GROUPS.isEmpty() || com.miaokatze.gtsr.client.singularity.SingularityShaderCompat.isRenderingShadowPass())
            return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.renderViewEntity == null) return;
        for (Group g : GROUPS.values()) {
            if (!g.active || !g.audience.current()) continue;
            double t = g.after >= 0 ? CourtClock.RESUME + g.after + event.partialTicks
                : g.previous + (g.tick - g.previous) * event.partialTicks;
            double dist = mc.renderViewEntity.getDistanceSq(g.subject.x(), g.subject.feet(), g.subject.z());
            if (dist <= 100 * 100) CourtBlades.draw(
                g.subject,
                t,
                g.local && mc.gameSettings.thirdPersonView == 0 && mc.renderViewEntity == g.actor,
                dist);
        }
    }
}
