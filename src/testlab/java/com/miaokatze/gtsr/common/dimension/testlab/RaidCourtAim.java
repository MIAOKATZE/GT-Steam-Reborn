// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.lang.reflect.Field;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.input.Mouse;

import com.miaokatze.gtsr.client.encounter.EncounterSignals;
import com.miaokatze.gtsr.client.weapons.PortableWeaponClient;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Watch only. Simulate a Forge aim press without queuing an interaction with the world. */
@SideOnly(Side.CLIENT)
public final class RaidCourtAim {

    private static final int SLOT = 8, LEFT = 1, RIGHT = 4;
    private final Minecraft mc = Minecraft.getMinecraft();
    private EntityClientPlayerMP player;
    private Map<String, Object> report;
    private Field buttons, displayFocus;
    private int savedButtons, slot, particles;
    private boolean sampled, focused, displayActive, use, ready, pressed;
    private Exception failure;

    RaidCourtAim() {
        FMLCommonHandler.instance()
            .bus()
            .register(this);
    }

    void start(Map<String, Object> report) throws ReflectiveOperationException {
        if (!RaidSync.uuid(RaidSync.WATCH)
            .equals(mc.thePlayer.getUniqueID()) || mc.isIntegratedServerRunning())
            throw new IllegalStateException("Scope probe requires the private TCP observer");
        // lwjgl3ify 3.1.0 caches SDL's button mask here. Mouse.isButtonDown(1) reads SDL button 3.
        buttons = TestLabReflect.findField(Class.forName("org.lwjglx.input.Mouse"), "sdlMouseButtonFlags");
        displayFocus = TestLabReflect.findField(Class.forName("org.lwjglx.opengl.Display"), "displayFocused");
        this.report = report;
        player = mc.thePlayer;
        slot = player.inventory.currentItem;
        particles = mc.gameSettings.particleSetting;
        use = mc.gameSettings.keyBindUseItem.getIsKeyPressed();
        mc.gameSettings.particleSetting = 2;
        player.inventory.currentItem = SLOT;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void before(TickEvent.ClientTickEvent event) {
        sample(event.phase == TickEvent.Phase.START);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void beforeRender(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) sample(false);
    }

    private void sample(boolean start) {
        if (player == null || player != mc.thePlayer
            || failure != null
            || RaidSync.active != 84
            || mc.currentScreen != null
            || PortableWeapons.kind(player.getHeldItem()) != WeaponKind.T20) return;
        // Release once after equipping, then hold through both the local use and server control samples.
        try {
            savedButtons = buttons.getInt(null);
            focused = mc.inGameHasFocus;
            displayActive = displayFocus.getBoolean(null);
            sampled = true;
            displayFocus.setBoolean(null, true);
            mc.inGameHasFocus = true;
            buttons.setInt(null, (savedButtons & ~(LEFT | RIGHT)) | (ready ? RIGHT : 0));
            if (start && ready && !pressed) {
                aimPress();
                pressed = true;
                report.put("aimInput", "simulated-forge-press-and-lwjgl-focus");
            }
        } catch (ReflectiveOperationException e) {
            failure = e;
            restoreSample();
            return;
        }
        if (Mouse.isButtonDown(0) || Mouse.isButtonDown(1) != ready)
            failure = new IllegalStateException("Unexpected lwjgl3ify mouse mapping");
    }

    // Forge's immutable MouseEvent copies the current LWJGL event. Leave the native queue and its cursor untouched.
    private void aimPress() throws ReflectiveOperationException {
        if (MinecraftForge.EVENT_BUS.post(buttonEvent(buttons, 1, true)))
            failure = new IllegalStateException("Observer aim press canceled");
    }

    static MouseEvent buttonEvent(Field buttons, int button, boolean down) throws ReflectiveOperationException {
        Class<?> mouse = buttons.getDeclaringClass();
        int index = (int) TestLabReflect.field(TestLabReflect.field(mouse, "queue"), "readEventPos");
        int[] codes = (int[]) TestLabReflect.field(mouse, "buttonEvents");
        boolean[] states = (boolean[]) TestLabReflect.field(mouse, "buttonEventStates");
        int[] wheels = (int[]) TestLabReflect.field(mouse, "wheelEvents");
        int code = codes[index], wheel = wheels[index];
        boolean state = states[index];
        MouseEvent press;
        try {
            codes[index] = button;
            states[index] = down;
            wheels[index] = 0;
            press = new MouseEvent();
        } finally {
            codes[index] = code;
            states[index] = state;
            wheels[index] = wheel;
        }
        return press;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void after(TickEvent.ClientTickEvent event) {
        if (player == null) return;
        boolean active = sampled;
        restoreSample();
        if (event.phase == TickEvent.Phase.START) {
            // Vanilla stops an item between samples unless its use binding is held. Never enqueue a click.
            if (active && PortableWeapons.kind(player.getItemInUse()) == WeaponKind.T20)
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), true);
        } else {
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), use);
            ready = active;
            if (!active) pressed = false;
        }
    }

    private void restoreSample() {
        if (!sampled) return;
        sampled = false;
        mc.inGameHasFocus = focused;
        try {
            displayFocus.setBoolean(null, displayActive);
            buttons.setInt(null, savedButtons);
        } catch (IllegalAccessException e) {
            failure = e;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void render(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) restoreSample();
        if (event.phase != TickEvent.Phase.END || player == null
            || player != mc.thePlayer
            || failure != null
            || RaidSync.active != 84
            || mc.currentScreen != null) return;
        Snapshot state = PortableWeaponClient.snapshot(player);
        if (state == null || state.entityId != player.getEntityId() || state.kind != WeaponKind.T20.id) return;
        if (state.shotSerial != 0 || state.magazine != 0) {
            failure = new IllegalStateException("Observer fired or loaded the T20");
            return;
        }
        float focus = PortableWeaponClient.focusProgress();
        if (report.containsKey("aimSkill") || !state.focusing
            || !(focus >= .9F)
            || !player.isUsingItem()
            || mc.gameSettings.thirdPersonView != 0
            || mc.gameSettings.hideGUI
            || mc.gameSettings.particleSetting != 2) return;
        var signal = EncounterSignals.scene();
        if (signal == null || !Integer.valueOf(signal.skill)
            .equals(report.get("skill"))
            || !(mc.theWorld.getEntityByID(signal.entity) instanceof EntitySilentKing king)
            || king.getSkillId() != signal.skill) return;
        int tick = king.getSkillTicks();
        int impact = signal.skill == EntitySilentKing.SKILL_EDICT ? EntitySilentKing.royalImpact(signal.skill, 0)
            : EntitySilentKing.GRAVITY_WINDUP_TICKS;
        if (tick < 1 || tick >= impact) return;
        try {
            RaidClient.frame("aim-84");
            report.put("aimSkill", signal.skill);
            report.put("aimTick", tick);
            report.put("focusProgress", focus);
            report.put("focusing", state.focusing);
            report.put("weapon", WeaponKind.T20.name());
            report.put("shotSerial", state.shotSerial);
            report.put("particleSetting", mc.gameSettings.particleSetting);
        } catch (Exception e) {
            failure = e;
        }
    }

    boolean captured() throws Exception {
        if (failure != null) throw failure;
        return report.containsKey("aimSkill");
    }

    void stop() {
        if (player == null) return;
        restoreSample();
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), use);
        mc.gameSettings.particleSetting = particles;
        if (PortableWeapons.kind(player.getItemInUse()) == WeaponKind.T20) player.stopUsingItem();
        player.inventory.currentItem = slot;
        player = null;
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
    }
}
