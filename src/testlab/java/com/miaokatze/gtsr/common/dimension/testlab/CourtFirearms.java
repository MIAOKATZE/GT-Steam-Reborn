// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.lang.reflect.Field;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.WeaponController;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponNetwork;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Player controls in the owned single-player film only. No desktop input, weapon tick or synthetic shot. */
@SideOnly(Side.CLIENT)
public final class CourtFirearms {

    private static final int LEFT = 1, RIGHT = 4;
    private final Minecraft mc;
    private final Field buttons, display;
    private final int perspective;
    private final boolean use, hidden;
    private boolean saved, focus, displayFocus;
    private int savedMouse, last, wanted;
    private Exception failure;

    static void equip(EntityPlayerMP player, RoyalTake shot, int slot, int a, int b) {
        WeaponKind kind = shot.gun;
        ItemStack gun = new ItemStack(PortableWeapons.weapons[kind.id]);
        WeaponController.data(gun)
            .setInteger("mode", shot.mode);
        boolean singularity = kind == WeaponKind.SINGULARITY;
        ItemStack main = singularity ? GTSRItemList.SteamEntangledSingularity.get(4)
            : new ItemStack(PortableWeapons.ammo[kind.id], kind == WeaponKind.CONTAINMENT ? 4 : 1);
        ItemStack extra = singularity ? GTSRItemList.CriticalSteamEntangledSingularity.get(4)
            : kind == WeaponKind.CONTAINMENT ? null : new ItemStack(PortableWeapons.mimicAmmo[kind.id]);
        player.inventory.setInventorySlotContents(a, main);
        player.inventory.setInventorySlotContents(b, extra);
        player.inventory.setInventorySlotContents(slot, gun);
        player.inventoryContainer.detectAndSendChanges();
    }

    CourtFirearms(Minecraft client, boolean third) throws ReflectiveOperationException {
        mc = client;
        require(mc.isIntegratedServerRunning() && mc.thePlayer != null, "Integrated player required");
        buttons = TestLabReflect.findField(Class.forName("org.lwjglx.input.Mouse"), "sdlMouseButtonFlags");
        display = TestLabReflect.findField(Class.forName("org.lwjglx.opengl.Display"), "displayFocused");
        perspective = mc.gameSettings.thirdPersonView;
        use = mc.gameSettings.keyBindUseItem.getIsKeyPressed();
        hidden = mc.gameSettings.hideGUI;
        if (third) mc.gameSettings.hideGUI = true;
        mc.gameSettings.thirdPersonView = third ? 1 : 0;
        FMLCommonHandler.instance()
            .bus()
            .register(this);
    }

    void input(int mask) throws Exception {
        if (failure != null) throw failure;
        int commands = RoyalTake.LOAD | RoyalTake.CYCLE | RoyalTake.AMMO;
        int press = mask & ~wanted & commands;
        if (press != 0) {
            var p = mc.thePlayer;
            WeaponNetwork.sendControls(
                p.inventory.currentItem,
                (mask & RoyalTake.FIRE) != 0,
                (mask & RoyalTake.AIM) != 0,
                (press & RoyalTake.LOAD) != 0,
                (press & RoyalTake.AMMO) != 0,
                (press & RoyalTake.CYCLE) != 0,
                p.rotationYaw,
                p.rotationPitch);
        }
        wanted = mask;
    }

    private void enter(boolean start) {
        if (failure != null || mc.thePlayer == null
            || mc.currentScreen != null
            || !mc.isIntegratedServerRunning()
            || PortableWeapons.kind(mc.thePlayer.getHeldItem()) == null) return;
        try {
            savedMouse = buttons.getInt(null);
            displayFocus = display.getBoolean(null);
            focus = mc.inGameHasFocus;
            saved = true;
            display.setBoolean(null, true);
            mc.inGameHasFocus = true;
            int held = ((wanted & RoyalTake.FIRE) != 0 ? LEFT : 0) | ((wanted & RoyalTake.AIM) != 0 ? RIGHT : 0);
            buttons.setInt(null, (savedMouse & ~(LEFT | RIGHT)) | held);
            if (!start || held == last) return;
            for (int i = 0; i < 2; i++) {
                int bit = i == 0 ? LEFT : RIGHT;
                if (((last ^ held) & bit) != 0)
                    MinecraftForge.EVENT_BUS.post(RaidCourtAim.buttonEvent(buttons, i, (held & bit) != 0));
            }
            last = held;
        } catch (Exception ex) {
            failure = ex;
            restore();
        }
    }

    private void restore() {
        if (!saved) return;
        saved = false;
        mc.inGameHasFocus = focus;
        try {
            display.setBoolean(null, displayFocus);
            buttons.setInt(null, savedMouse);
        } catch (IllegalAccessException ex) {
            failure = ex;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void before(TickEvent.ClientTickEvent event) {
        enter(event.phase == TickEvent.Phase.START);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void after(TickEvent.ClientTickEvent event) {
        restore();
        KeyBinding.setKeyBindState(
            mc.gameSettings.keyBindUseItem.getKeyCode(),
            event.phase == TickEvent.Phase.START && (last & RIGHT) != 0 || use);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void beforeRender(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) enter(false);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void afterRender(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) restore();
    }

    void close() {
        restore();
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), use);
        mc.gameSettings.thirdPersonView = perspective;
        mc.gameSettings.hideGUI = hidden;
    }
}
