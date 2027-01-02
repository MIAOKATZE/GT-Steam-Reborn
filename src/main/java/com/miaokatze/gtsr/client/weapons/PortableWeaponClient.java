// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ArrayBlockingQueue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.client.event.FOVUpdateEvent;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

import com.miaokatze.gtsr.client.encounter.CourtStasisView;
import com.miaokatze.gtsr.client.weapons.outpost.GatlingFxProfile;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtStasis;
import com.miaokatze.gtsr.common.weapons.Effect;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponNetwork;
import com.miaokatze.miaokatzecore.api.firearm.AimResponse;
import com.miaokatze.miaokatzecore.api.firearm.RecoilCurve;
import com.miaokatze.miaokatzecore.api.firearm.RecoilImpulse;
import com.miaokatze.miaokatzecore.api.firearm.ShotTimeline;
import com.miaokatze.miaokatzecore.client.camera.WorldCameraHooks;
import com.miaokatze.miaokatzecore.client.camera.WorldCameras;
import com.miaokatze.miaokatzecore.client.firearm.CameraRecoil;
import com.miaokatze.miaokatzecore.client.firearm.FirearmHud;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Network callbacks only enqueue; all game and GL work runs on the client thread. */
public final class PortableWeaponClient implements WeaponNetwork.ClientSink {

    private static final ArrayBlockingQueue<Object> QUEUE = new ArrayBlockingQueue<>(256);
    private static final Map<Integer, State> STATES = new LinkedHashMap<>();
    private static final WeaponVisuals VISUALS = new WeaponVisuals();
    private static boolean registered;
    private final WeaponHud hud = new WeaponHud();
    private int actions;
    private final CameraRecoil camera = new CameraRecoil();
    private final Random recoilRandom = new Random();

    private enum Kick {

        LM12(.42, .12, .14),
        T20(2.7, .45, .29),
        QLZ04(2.2, .36, .24),
        SINGULARITY(3.2, .32, .42),
        CONTAINMENT(1.4, .21, .22);

        final RecoilCurve curve;
        final double seconds;

        Kick(double rise, double drift, double seconds) {
            this.seconds = seconds;
            curve = new RecoilCurve(rise, drift, seconds);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void keyboard(InputEvent.KeyInputEvent event) {
        accept(Keyboard.getEventKey(), Keyboard.getEventKeyState() && !Keyboard.isRepeatEvent());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void mouseInput(InputEvent.MouseInputEvent event) {
        // FML posts this after each vanilla scroll, even when the wheel returns to the original slot this tick.
        if (Mouse.getEventDWheel() != 0 && lastSlot >= 0 && !selected(Minecraft.getMinecraft())) buttons.interrupt();
        if (Mouse.getEventButton() >= 0) accept(Mouse.getEventButton() - 100, Mouse.getEventButtonState());
    }

    private void accept(int code, boolean down) {
        Minecraft mc = Minecraft.getMinecraft();
        if (WeaponKeys.current == null) return;
        boolean active = selected(mc) && canControl(mc);
        if (lastSlot >= 0 && (!active || down && usingEmplacement(mc, code))) buttons.interrupt();
        if (!down || !active || buttons.interrupted || !WorldCameraHooks.allowKey(code)) {
            // GTMD must still see its own reload binding when it owns the gun or emplacement.
            WeaponKeys.current.discard(code);
            return;
        }
        actions |= WeaponKeys.current.press(
            code,
            Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU),
            Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT));
    }

    private static Object world;
    private static EntityPlayer owner;
    private static long clock;
    private static long handTick;
    private static final long TICK_NANOS = 50_000_000L;
    private static final AimResponse AIM = new AimResponse(.40, .94, .12);
    private static float focus;
    private static float previousFocus;
    private static float renderPartialTicks;
    private static int lastSlot = -1;
    private static Buttons buttons = new Buttons();
    private static WeaponKind lastKind;

    private static boolean selected(Minecraft mc) {
        return lastSlot >= 0 && owner == mc.thePlayer
            && world == mc.theWorld
            && owner.inventory.currentItem == lastSlot
            && PortableWeapons.kind(owner.getHeldItem()) == lastKind;
    }

    private static boolean usingEmplacement(Minecraft mc, int code) {
        return code == mc.gameSettings.keyBindUseItem.getKeyCode() && mc.objectMouseOver != null
            && PortableWeapons.isEmplacement(mc.objectMouseOver.entityHit);
    }

    private static boolean handView(Minecraft mc) {
        return mc.thePlayer != null && mc.theWorld != null
            && mc.currentScreen == null
            && mc.renderViewEntity == mc.thePlayer
            && mc.thePlayer.isEntityAlive()
            && !mc.thePlayer.isPlayerSleeping()
            && !mc.gameSettings.debugCamEnable
            && !PortableWeapons.isEmplacement(mc.thePlayer.ridingEntity)
            && WorldCameras.currentOwnerId() == null
            && !WorldCameraHooks.hideHand();
    }

    private static boolean canControl(Minecraft mc) {
        return handView(mc) && !CourtStasis.held(mc.thePlayer)
            && mc.inGameHasFocus
            && Display.isActive()
            && mc.thePlayer.openContainer == mc.thePlayer.inventoryContainer
            && !WorldCameraHooks.pointerCaptured()
            && WorldCameraHooks.allowKey(-100)
            && WorldCameraHooks.allowKey(-99);
    }

    /** Only an accepted Forge press owns a button. Physical polling alone cannot start or discharge a gun. */
    static final class Buttons {

        private boolean interrupted, active, tap;
        private int held, owned;
        boolean firing, focusing, cancel;

        void interrupt() {
            interrupted = true;
            tap = false;
            owned = 0;
        }

        void mouse(int button, boolean down, boolean canceled) {
            int bit = 1 << button;
            if (down) {
                if (!canceled && !interrupted && (held & bit) == 0) owned |= bit;
                held |= bit;
            } else {
                if (canceled && (owned & bit) != 0) interrupt();
                // Keep one accepted sub-tick tap. A previously reported hold must release immediately.
                if (button == 0 && !firing && (owned & 1) != 0) tap = true;
                held &= ~bit;
                owned &= ~bit;
            }
        }

        boolean begin(boolean allowed, boolean right) {
            if (!allowed) interrupt();
            return right && (owned & 2) != 0;
        }

        boolean end(boolean allowed, boolean switched, boolean left, boolean right) {
            held = (left ? 1 : 0) | (right ? 2 : 0);
            // A missing release (e.g. the OS removed focus) is a cancellation, never a charged 1017 shot.
            if (!allowed || switched || (owned & ~held) != 0) interrupt();
            cancel = active && interrupted;
            active = !interrupted;
            interrupted = false;
            firing = tap || (owned & 1) != 0;
            tap = false;
            focusing = (owned & 2) != 0;
            return active;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void guiOpened(GuiOpenEvent event) {
        // A screen can open and close between the two client tick phases.
        hud.clear();
        if (event.gui != null) buttons.interrupt();
    }

    static final class State {

        final int entity;
        private long paused;
        private long heldAt = -1;
        Snapshot snapshot;
        long received;
        final RecoilImpulse impulse = new RecoilImpulse();
        final ShotTimeline shots = new ShotTimeline();
        int shotKind = -1;
        int serial = -1;
        float previousSpinAngle, spinAngle;
        float releasePower;
        long releaseStart;

        State(int entity) {
            this.entity = entity;
        }

        // A snapshot, recoil event and the regular update can all land on the same stopped tick.
        void hold(long now) {
            if (heldAt == now) return;
            heldAt = now;
            paused++;
        }

        long tick(long now) {
            return now - paused;
        }

        long frame(long now, float partial) {
            return tick(now) * TICK_NANOS + (heldAt == now ? 0 : (long) (partial * TICK_NANOS));
        }
    }

    public static void register() {
        if (registered) return;
        registered = true;
        PortableWeaponClient client = new PortableWeaponClient();
        VISUALS.register();
        MinecraftForge.EVENT_BUS.register(client);
        MinecraftForge.EVENT_BUS.register(VISUALS);
        FMLCommonHandler.instance()
            .bus()
            .register(client);
        WeaponNetwork.setClientSink(client);
    }

    @Override
    public void state(Snapshot snapshot) {
        QUEUE.offer(snapshot);
    }

    @Override
    public void effect(Effect effect) {
        QUEUE.offer(effect);
    }

    public static Snapshot snapshot(EntityPlayer player) {
        State state = player == null ? null : STATES.get(player.getEntityId());
        if (state == null || state.snapshot == null) return null;
        WeaponKind held = PortableWeapons.kind(player.getHeldItem());
        return held != null && held.id == state.snapshot.kind ? state.snapshot : null;
    }

    static float sample(EntityPlayer player, float partial) {
        return CourtStasis.held(player) ? 0 : partial;
    }

    static float modelTime(EntityPlayer player, float partial) {
        return CourtStasisView.sample(player) + sample(player, partial);
    }

    public static float reloadProgress(EntityPlayer player, float partial) {
        partial = sample(player, partial);
        State state = player == null ? null : STATES.get(player.getEntityId());
        Snapshot s = snapshot(player);
        if (state == null || s == null || s.reloadTicks <= 0) return 0;
        long elapsed = state.tick(clock) - state.received;
        return clamp(1 - (s.reloadTicks - elapsed - partial) / Math.max(1F, s.reloadDuration));
    }

    public static float shotAge(EntityPlayer player, float partial) {
        partial = sample(player, partial);
        State state = player == null ? null : STATES.get(player.getEntityId());
        Snapshot s = snapshot(player);
        if (state == null || s == null) return 1000;
        float latest = state.shotKind == s.kind ? state.shots.latestAge(state.frame(clock, partial)) * 20 : 1000;
        return Math.min(latest, s.shotAge + state.tick(clock) - state.received + partial);
    }

    static float heldRecoil(EntityPlayer player, float partial) {
        if (player == null) return 0;
        State state = STATES.get(player.getEntityId());
        WeaponKind kind = PortableWeapons.kind(player.getHeldItem());
        if (state == null || kind == null || state.shotKind != kind.id) return 0;
        float aim = player == owner ? focusProgress() : state.snapshot != null && state.snapshot.focusing ? 1 : 0;
        return (float) state.impulse.value(state.frame(clock, sample(player, partial))) * (1 - .35f * aim);
    }

    public static float focusProgress() {
        return previousFocus + (focus - previousFocus) * renderPartialTicks;
    }

    public static float renderPartialTicks() {
        return renderPartialTicks;
    }

    @SubscribeEvent
    public void renderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        renderPartialTicks = event.renderTickTime;
        VISUALS.firstFrame(owner);
        if (!buttons.active) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!selected(mc) || !canControl(mc)) {
            buttons.interrupt();
            camera.clear();
        } else {
            State local = STATES.get(owner.getEntityId());
            if (local != null) camera.apply(owner, local.frame(clock, renderPartialTicks));
        }
    }

    public static float spin(EntityPlayer player, float partial) {
        Snapshot s = snapshot(player);
        return s == null ? 0 : clamp(s.spin);
    }

    public static float spinAngle(EntityPlayer player, float partial) {
        partial = sample(player, partial);
        State state = player == null ? null : STATES.get(player.getEntityId());
        return state == null ? 0 : state.previousSpinAngle + (state.spinAngle - state.previousSpinAngle) * partial;
    }

    private static float clamp(float value) {
        return Math.max(0, Math.min(1, value));
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (event.phase == TickEvent.Phase.START) {
            if (CourtStasis.held(mc.thePlayer)) {
                buttons.interrupt();
                actions = 0;
                return;
            }
            // Vanilla checks heldStack == itemInUse. Inventory NBT sync replaces that stack object.
            // Rebind before the entity tick, retaining remaining time; focus is independent of Use/acks.
            if (mc.thePlayer != null) {
                EntityPlayer p = mc.thePlayer;
                boolean using = lastSlot >= 0 && buttons.begin(selected(mc) && canControl(mc), Mouse.isButtonDown(1));
                if (using && p.getItemInUse() != p.getHeldItem()) {
                    int remaining = p.isUsingItem() ? Math.max(1, p.getItemInUseCount()) : 72000;
                    p.setItemInUse(p.getHeldItem(), remaining);
                } else if (!using && PortableWeapons.kind(p.getItemInUse()) != null) p.stopUsingItem();
            }
            return;
        }
        if (event.phase != TickEvent.Phase.END) return;
        clock++;
        if (world != mc.theWorld || owner != mc.thePlayer) {
            world = mc.theWorld;
            owner = mc.thePlayer;
            QUEUE.clear();
            STATES.clear();
            camera.clear();
            VISUALS.clear();
            actions = 0;
            lastSlot = -1;
            lastKind = null;
            buttons = new Buttons();
            focus = previousFocus = 0;
            AIM.clear();
            hud.clear();
        }
        if (mc.theWorld == null || mc.thePlayer == null) {
            VISUALS.clear();
            return;
        }
        VISUALS.beginTick();
        int budget = 64;
        Object message;
        while (budget-- > 0 && (message = QUEUE.poll()) != null) {
            if (message instanceof Snapshot) {
                Snapshot s = (Snapshot) message;
                if (s.dimension != mc.theWorld.provider.dimensionId || WeaponKind.fromId(s.kind) == null
                    || mc.theWorld.getEntityByID(s.entityId) == null) continue;
                State state = getState(s.entityId);
                Snapshot prior = state.snapshot;
                if (s.kind == WeaponKind.SINGULARITY.id && prior != null
                    && prior.kind == s.kind
                    && prior.mode == s.mode
                    && prior.ammoType == s.ammoType
                    && prior.chargeTicks > 0
                    && prior.chargeDuration > 0
                    && s.chargeTicks == 0) {
                    state.releasePower = prior.shotSerial == s.shotSerial && prior.mode == WeaponMode.ALTERNATE
                        ? clamp(prior.chargeTicks / (float) prior.chargeDuration)
                        : 0;
                    state.releaseStart = state.tick(clock);
                } else if (prior == null || s.kind != prior.kind
                    || s.mode != prior.mode
                    || s.ammoType != prior.ammoType
                    || s.chargeTicks > 0
                    || s.inFlight
                    || s.remoteTicks > 0) state.releasePower = 0;
                state.snapshot = s;
                state.received = state.tick(clock);
                VISUALS.state(s, prior);
            } else {
                Effect e = (Effect) message;
                WeaponKind kind = WeaponKind.fromId(e.kind);
                if (e.dimension != mc.theWorld.provider.dimensionId || kind == null
                    || mc.thePlayer.getDistanceSq(e.x, e.y, e.z) > 96 * 96
                        && !(kind == WeaponKind.CONTAINMENT && e.type == 0
                            && mc.thePlayer.getDistanceSq(e.ejectX, e.ejectY, e.ejectZ) <= 96 * 96))
                    continue;
                if (e.type == 0) {
                    State state = getState(e.entityId);
                    if (e.shotSerial <= state.serial) continue;
                    state.serial = e.shotSerial;
                    if (state.shotKind != kind.id) {
                        state.shots.clear();
                        state.impulse.clear();
                    }
                    state.shotKind = kind.id;
                    long now = state.frame(clock, 0);
                    state.shots.add(now, 0, false);
                    if (kind != WeaponKind.CONTAINMENT || e.mode != WeaponMode.ALTERNATE) {
                        Kick kick = Kick.valueOf(kind.name());
                        state.impulse.play(now, kick.seconds);
                        if (e.entityId == mc.thePlayer.getEntityId() && selected(mc)
                            && lastKind == kind
                            && !buttons.interrupted
                            && canControl(mc)) {
                            double scale = RecoilCurve.aimScale(2, focus, false, 1);
                            camera.play(owner, now, kick.curve.start(recoilRandom, scale, scale));
                        }
                    }
                }
                VISUALS.effect(e, kind);
            }
        }
        Iterator<State> states = STATES.values()
            .iterator();
        while (states.hasNext()) {
            State state = states.next();
            if (CourtStasisView.held(state.entity)) {
                state.hold(clock);
                state.previousSpinAngle = state.spinAngle;
                continue;
            }
            if (state.tick(clock) - state.received > 100 && state.shots.latestAge(state.frame(clock, 0)) > 5) {
                states.remove();
                continue;
            }
            state.previousSpinAngle = state.spinAngle;
            if (state.snapshot != null && state.snapshot.kind == WeaponKind.LM12.id)
                state.spinAngle += clamp(state.snapshot.spin) * GatlingFxProfile.MOTOR_OMEGA_MAX;
            if (state.spinAngle >= 360) {
                state.spinAngle -= 360;
                state.previousSpinAngle -= 360;
            }
        }
        EntityPlayer player = mc.thePlayer;
        WeaponKind kind = PortableWeapons.kind(player.getHeldItem());
        if (CourtStasis.held(player)) {
            // Lose input ownership, not the pose. A fresh physical press is required after release.
            buttons.interrupt();
            buttons.active = false;
            actions = 0;
            previousFocus = focus;
            VISUALS.controls(player, false, false, kind);
            VISUALS.tick();
            return;
        }
        handTick++;
        int slot = player.inventory.currentItem;
        boolean switched = lastSlot >= 0 && (slot != lastSlot || kind != lastKind);
        boolean active = buttons.end(
            kind != null && canControl(mc),
            switched,
            kind != null && Mouse.isButtonDown(0),
            kind != null && Mouse.isButtonDown(1));
        boolean firing = buttons.firing, focusing = buttons.focusing;
        int pressed = actions;
        actions = 0;
        if (buttons.cancel) WeaponNetwork
            .sendControls(lastSlot, false, false, false, false, false, true, player.rotationYaw, player.rotationPitch);
        if (switched) {
            hud.clear();
            AIM.clear();
            focus = previousFocus = 0;
            State local = STATES.get(player.getEntityId());
            if (local != null) {
                local.shots.clear();
                local.impulse.clear();
                local.snapshot = null;
            }
        }
        if (!active || switched) camera.clear();
        else {
            State local = STATES.get(player.getEntityId());
            if (local != null) camera.apply(player, local.frame(clock, 0));
        }
        // Each active tick carries the current aim, including continuous fire and recoil.
        if (active) WeaponNetwork.sendControls(
            slot,
            firing,
            focusing,
            (pressed & WeaponKeys.RELOAD) != 0,
            (pressed & WeaponKeys.AMMO) != 0,
            (pressed & WeaponKeys.MODE) != 0,
            player.rotationYaw,
            player.rotationPitch);
        lastSlot = kind == null ? -1 : slot;
        lastKind = kind;
        previousFocus = focus;
        if (active) focus = clamp(AIM.sample(handTick * TICK_NANOS, focus, focusing ? 1 : 0));
        else {
            AIM.clear();
            focus = previousFocus = 0;
        }
        if (!focusing && PortableWeapons.kind(player.getItemInUse()) != null) player.stopUsingItem();
        if (kind != null && handView(mc) && FirearmHud.visible(mc))
            hud.update(player, kind, snapshot(player), handTick);
        else hud.clear();
        VISUALS.controls(player, active, firing, kind);
        VISUALS.tick();
    }

    public static float chargeProgress(EntityPlayer player, float partial) {
        partial = sample(player, partial);
        State state = player == null ? null : STATES.get(player.getEntityId());
        Snapshot s = snapshot(player);
        if (state == null || s == null
            || s.chargeTicks <= 0
            || s.chargeDuration <= 0
            || s.mode == WeaponMode.ALTERNATE && player == Minecraft.getMinecraft().thePlayer && !buttons.firing)
            return 0;
        return clamp((s.chargeTicks + state.tick(clock) - state.received + partial) / s.chargeDuration);
    }

    static float corePower(EntityPlayer p, float partial) {
        partial = sample(p, partial);
        Snapshot s = snapshot(p);
        if (s == null || s.kind != WeaponKind.SINGULARITY.id || s.inFlight || s.remoteTicks > 0) return 0;
        State state = STATES.get(p.getEntityId());
        float draw = clamp((s.drawTicks + partial) / WeaponMode.DRAW_TICKS);
        float decay = Math.max(0, state.releasePower - (state.tick(clock) - state.releaseStart + partial) / 12F);
        if (s.drawTicks <= 0) return decay;
        float charge = s.mode == WeaponMode.ALTERNATE && s.chargeTicks > 0
            ? clamp((s.chargeTicks + state.tick(clock) - state.received + partial) / WeaponMode.UNSTABLE_TICKS)
            : 0;
        float ready = draw * (.42F + .25F * (float) Math.sin(Math.PI * draw));
        return ready + (1 - ready) * Math.max(charge, decay);
    }

    public static float remoteProgress(EntityPlayer player, float partial) {
        partial = sample(player, partial);
        State state = player == null ? null : STATES.get(player.getEntityId());
        Snapshot s = snapshot(player);
        if (state == null || s == null || s.remoteTicks <= 0) return 0;
        return clamp(1 - (s.remoteTicks - (state.tick(clock) - state.received) - partial) / 50F);
    }

    private static State getState(int id) {
        State state = STATES.get(id);
        if (state == null) {
            if (STATES.size() >= 128) STATES.remove(
                STATES.keySet()
                    .iterator()
                    .next());
            state = new State(id);
            STATES.put(id, state);
        }
        if (CourtStasisView.held(id)) state.hold(clock);
        return state;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void mouse(MouseEvent event) {
        if (event.button < 0 || event.button > 1) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!selected(mc) || !canControl(mc)) {
            if (lastSlot >= 0) buttons.interrupt();
            return;
        }
        int code = event.button - 100;
        // Preserve the vanilla entity interaction, including a rebound Use button.
        if (usingEmplacement(mc, code) && event.buttonstate) {
            buttons.interrupt();
            return;
        }
        buttons.mouse(event.button, event.buttonstate, event.isCanceled());
        // Vanilla still owns the item's use duration and movement slowdown while aiming.
        if (event.isCanceled() || event.button == 1 && code == mc.gameSettings.keyBindUseItem.getKeyCode()) return;
        event.setCanceled(true);
        KeyBinding.setKeyBindState(code, false);
    }

    @SubscribeEvent
    public void fov(FOVUpdateEvent event) {
        float zoom = focusProgress();
        Minecraft mc = Minecraft.getMinecraft();
        if (zoom > 0 && event.entity == mc.thePlayer && selected(mc) && !buttons.interrupted && canControl(mc))
            event.newfov *= 1 - zoom * .22F;
    }

    private static boolean showingWeapon(Minecraft mc) {
        return selected(mc) && handView(mc);
    }

    @SubscribeEvent
    public void crosshair(RenderGameOverlayEvent.Pre event) {
        if (event.type != RenderGameOverlayEvent.ElementType.CROSSHAIRS) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (showingWeapon(mc) && FirearmHud.visible(mc)) event.setCanceled(true);
    }

    @SubscribeEvent
    public void overlay(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!showingWeapon(mc) || !FirearmHud.visible(mc)) return;
        // CROSSHAIRS can be suppressed by a HUD mod. Paint once in the same pass as the ammunition display.
        hud.center(
            event.resolution.getScaledWidth() / 2,
            event.resolution.getScaledHeight() / 2,
            snapshot(mc.thePlayer),
            focusProgress(),
            shotAge(mc.thePlayer, event.partialTicks),
            handTick,
            sample(mc.thePlayer, event.partialTicks));
        State state = STATES.get(mc.thePlayer.getEntityId());
        if (state == null || snapshot(mc.thePlayer) == null) return;
        float partial = sample(mc.thePlayer, event.partialTicks);
        hud.draw(
            mc,
            event.resolution.getScaledWidth(),
            event.resolution.getScaledHeight(),
            state.snapshot,
            state.tick(clock) - state.received + partial,
            partial);
    }
}
