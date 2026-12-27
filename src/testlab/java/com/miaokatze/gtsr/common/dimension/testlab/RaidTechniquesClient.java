// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.CenterGraphTcpFixture.require;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;

import com.miaokatze.gtsr.client.echo.CombatEffectsClient;
import com.miaokatze.gtsr.client.encounter.EncounterSignals;
import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtStasis;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.config.Config;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Keep both personal views for the first stasis, then capture the next cast from the side. */
@SideOnly(Side.CLIENT)
final class RaidTechniquesClient {

    private final Minecraft mc = Minecraft.getMinecraft();
    private EntityOtherPlayerMP eye;
    private EntityEncounterBase body;
    private int index = -1, first, last, held, originalView, controls;
    private boolean filming, originalGui;
    private int originalCap, originalParticles;
    private final boolean recovery = Boolean.getBoolean(RaidSync.KEY + "recovery");
    private int menuTicks;
    private double x, deck, z;
    private float minimum, originalFov;
    private RoyalTake shot;
    private String code;

    private boolean staged(int step, int ticks, boolean pilot, Map<String, Object> sample) {
        int next = step - RaidTechniques.PREPARE;
        if (index != next) {
            index = next;
            shot = TechniqueTakes.take(index);
            code = TechniqueTakes.code(index);
            body = null;
        }
        if (ticks < 12 || mc.thePlayer.dimension != Config.prosperityDimId || !mc.thePlayer.onGround) return false;
        // Joining a fresh pack grants books, a compass and the regional guide. Keep the loadout, select bare hands.
        if (mc.thePlayer.getHeldItem() != null) {
            for (int slot = 8; slot >= 0; slot--) {
                if (mc.thePlayer.inventory.getStackInSlot(slot) != null) continue;
                mc.thePlayer.inventory.currentItem = slot;
                return false; // Let vanilla send the held-item change before acknowledging the mark.
            }
            throw new IllegalStateException("No empty survival hotbar slot");
        }
        EntityPlayer actor = mc.theWorld.getPlayerEntityByName(RaidSync.PILOT);
        EntityPlayer watch = mc.theWorld.getPlayerEntityByName(RaidSync.WATCH);
        if (actor == null || watch == null || (pilot ? actor : watch) != mc.thePlayer) return false;
        SceneBossSignal s = EncounterSignals.scene();
        if (s == null || !s.valid
            || !s.sane()
            || !code.equals(s.code)
            || !s.player.equals(mc.thePlayer.getUniqueID())
            || !(mc.theWorld.getEntityByID(s.entity) instanceof EntityEncounterBase boss)
            || !s.site.equals(boss.getEncounterId())
            || !boss.isEntityAlive()
            || RaidArena.skill(boss) != 0) return false;
        int phase = boss instanceof EntitySilentKing king ? king.getCombatPhase()
            : ((EntityOldEcho) boss).getCombatPhase();
        if (phase != shot.phase) return false;
        body = boss;
        x = Math.floor(actor.posX - shot.x) + .5;
        z = Math.floor(actor.posZ - shot.z) + .5;
        deck = Math.rint(actor.boundingBox.minY);
        sample.put("recipient", s.player.toString());
        sample.put("emptySlot", mc.thePlayer.inventory.currentItem);
        identify(sample);
        return true;
    }

    private void identify(Map<String, Object> sample) {
        sample.put(
            "key",
            TechniqueTakes.row(index)
                .get("key")
                .getAsString());
        sample.put("code", code);
        sample.put("entity", body.getEntityId());
        sample.put(
            "uuid",
            body.getUniqueID()
                .toString());
        sample.put("site", body.getEncounterId());
        sample.put(
            "phase",
            body instanceof EntitySilentKing king ? king.getCombatPhase() : ((EntityOldEcho) body).getCombatPhase());
    }

    private void open(boolean pilot, Map<String, Object> sample) {
        identify(sample);
        first = -1;
        held = last = controls = 0;
        minimum = mc.thePlayer.getHealth();
        originalView = mc.gameSettings.thirdPersonView;
        originalGui = mc.gameSettings.hideGUI;
        originalFov = mc.gameSettings.fovSetting;
        originalCap = mc.gameSettings.limitFramerate;
        originalParticles = mc.gameSettings.particleSetting;
        if (!RaidRecorder.CAPTURE) {
            // Paired render baseline without GPU readback or frame encoding. Settings stay in the disposable client.
            mc.gameSettings.limitFramerate = 260;
            mc.gameSettings.particleSetting = pilot ? 0 : 2;
        }
        sample.put("readback", RaidRecorder.CAPTURE);
        sample.put("shaderPack", SingularityShaderCompat.isShaderPackInUse(0));
        sample.put("fpsCap", mc.gameSettings.limitFramerate);
        sample.put("particles", mc.gameSettings.particleSetting);
        sample.put("viewport", new int[] { mc.displayWidth, mc.displayHeight });
        mc.gameSettings.thirdPersonView = 0;
        if (!pilot && (!stasis() || TechniqueTakes.reprise(index))) {
            double[] origin = shot.eye, target = shot.look;
            double dx = target[0] - origin[0], dz = target[2] - origin[2];
            eye = new EntityOtherPlayerMP(mc.theWorld, new GameProfile(UUID.randomUUID(), "RoyalView"));
            eye.setPosition(x + origin[0], deck + origin[1] + eye.yOffset - 1.62, z + origin[2]);
            eye.lastTickPosX = eye.prevPosX = eye.posX;
            eye.lastTickPosY = eye.prevPosY = eye.posY;
            eye.lastTickPosZ = eye.prevPosZ = eye.posZ;
            eye.prevRotationYaw = eye.rotationYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
            eye.prevRotationPitch = eye.rotationPitch = TechniqueTakes.spectatorPitch(shot, 0);
            mc.gameSettings.fovSetting = TechniqueTakes.spectatorFov(index);
        }
        sample.put("fov", mc.gameSettings.fovSetting);
        mc.gameSettings.hideGUI = eye != null;
        sample.put("camera", eye == null ? "self" : "other");
        sample.put("hp", minimum);
        filming = true;
    }

    private boolean stasis() {
        return shot.skill == CourtClock.STASIS && code.equals("do-01");
    }

    boolean tick(int step, int ticks, boolean pilot, Map<String, Object> sample, RaidRecorder recorder) {
        if (RaidTechniques.preparing(step)) return staged(step, ticks, pilot, sample);
        require(
            index == step - RaidTechniques.FILM && body != null
                && body.isEntityAlive()
                && mc.theWorld.getEntityByID(body.getEntityId()) == body,
            "Unstaged client cast");
        if (!filming) open(pilot, sample);
        recorder.technique(index, body);
        int skill = RaidArena.skill(body);
        if (skill != 0) {
            require(skill == shot.skill, "Unexpected skill " + skill + " in " + step);
            int clock = FilmStage.clientClock(body, skill);
            if (first < 0) {
                first = ticks - clock;
                sample.put("skill", skill);
                sample.put("castTick", first);
                sample.put("firstCast", clock);
                sample.put(
                    "serial",
                    body instanceof EntitySilentKing king ? king.getSkillAnnouncementSerial()
                        : ((EntityOldEcho) body).getSkillAnnouncementSerial());
            }
            last = Math.max(last, clock);
            if (pilot && recovery) exercise(sample);
            if (eye != null) {
                eye.prevRotationPitch = eye.rotationPitch;
                eye.rotationPitch = TechniqueTakes.spectatorPitch(shot, last);
            }
            if (pilot) TechniqueTakes.follow(shot, clock, mc.thePlayer);
            sample.put("lastCast", last);
        }
        if (pilot && !stasis()) {
            double shift = Math.hypot(mc.thePlayer.posX - x - shot.x, mc.thePlayer.posZ - z - shot.z);
            int keys = skill == 0 ? 0 : shot.keys(last, shift);
            if (keys != controls) RoyalFilmFixture.press(mc.gameSettings, controls = keys);
        }
        minimum = Math.min(minimum, mc.thePlayer.getHealth());
        if (stasis() && CourtStasis.held(mc.thePlayer)) {
            if (held == 0) sample.put("stop", last);
            sample.put("heldTicks", ++held);
        } else if (held > 0 && !sample.containsKey("resume")) sample.put("resume", last);
        if (first < 0 || skill != 0 || ticks < first + shot.end + RaidTechniques.TAIL) return false;
        require(!stasis() || held > 0 && sample.containsKey("resume"), "Missing local stasis");
        sample.put("minimumHp", minimum);
        return true;
    }

    /** Called outside the currentScreen gate. The dedicated server keeps advancing under the vanilla menu. */
    void menu() {
        if (menuTicks > 0 && --menuTicks == 0 && mc.currentScreen instanceof GuiIngameMenu) mc.displayGuiScreen(null);
    }

    private void exercise(Map<String, Object> sample) {
        if (body instanceof EntitySilentKing && shot.skill == EntitySilentKing.SKILL_VERDICT) {
            if (last >= 154 && !sample.containsKey("reload")) {
                require(CombatEffectsClient.sceneDraws() > 0, "No scene to reload");
                ((CombatEffectsClient) CombatEffects.receiver).onResourceManagerReload(mc.getResourceManager());
                sample.put("reload", last);
            }
            if (last >= 170 && last < 216 && CombatEffectsClient.sceneDraws() > 0) sample.putIfAbsent("restored", last);
        }
        if (!stasis() || TechniqueTakes.reprise(index) || !CourtStasis.held(mc.thePlayer)) return;
        if (last >= 55 && !sample.containsKey("menu")) {
            menuTicks = 7;
            sample.put("menu", last);
            mc.displayGuiScreen(new GuiIngameMenu());
            return;
        }
        if (last < 65 || last > 95) return;
        KeyBinding attack = mc.gameSettings.keyBindAttack;
        int presses = (int) sample.getOrDefault("attackPresses", 0);
        if (presses > 0) require(!attack.getIsKeyPressed() && !attack.isPressed(), "Attack leaked from stasis");
        // Vanilla queues then dispatches the key in the same tick, before consuming drop/hotbar.
        // Waiting until the next client tick would miss this entire input window.
        if (presses == 2 || presses == 4) {
            boolean drop = presses == 2;
            KeyBinding key = drop ? mc.gameSettings.keyBindDrop : mc.gameSettings.keyBindsHotbar[1];
            int code = key.getKeyCode();
            KeyBinding.setKeyBindState(code, true);
            KeyBinding.onTick(code);
            require(key.getIsKeyPressed(), "Stasis input probe is unbound");
            FMLCommonHandler.instance()
                .fireKeyInput();
            require(!key.getIsKeyPressed() && !key.isPressed(), "Stasis leaked a keyboard action before vanilla");
            sample.put(drop ? "dropBlocked" : "hotbarBlocked", last);
        }
        KeyBinding.setKeyBindState(attack.getKeyCode(), true);
        KeyBinding.onTick(attack.getKeyCode());
        sample.put("attackPresses", presses + 1);
    }

    void view(boolean before) {
        if (eye == null) return;
        mc.renderViewEntity = before ? eye : mc.thePlayer;
        mc.gameSettings.thirdPersonView = before ? 1 : 0;
    }

    /** Once the film has been acknowledged, the server may run a fresh, uninterrupted four-phase battle. */
    void phaseFrame(Map<String, Object> sample) throws Exception {
        if (body == null || !body.isEntityAlive() || mc.theWorld != body.worldObj || mc.currentScreen != null) return;
        int skill = RaidArena.skill(body);
        if (skill <= 0) return;
        int phase = body instanceof EntitySilentKing king ? king.getCombatPhase()
            : ((EntityOldEcho) body).getCombatPhase();
        String stage = "phase" + phase;
        if (sample.containsKey(stage)) return;
        int age = FilmStage.clientClock(body, skill);
        if (age < 12) {
            // The native selector can move the chassis away from the previous take's scripted axis.
            RaidClient.faceBoss(mc, body);
            return;
        }
        int serial = body instanceof EntitySilentKing king ? king.getSkillAnnouncementSerial()
            : ((EntityOldEcho) body).getSkillAnnouncementSerial();
        Map<String, Object> seen = new LinkedHashMap<>();
        seen.put("entity", body.getEntityId());
        seen.put(
            "uuid",
            body.getUniqueID()
                .toString());
        seen.put("skill", skill);
        seen.put("serial", serial);
        seen.put("age", age);
        seen.put("hp", body.getHealth());
        RaidClient.frame(code + "-" + stage);
        sample.put(stage, seen);
    }

    void release() {
        if (!filming) return;
        view(false);
        eye = null;
        mc.gameSettings.hideGUI = originalGui;
        mc.gameSettings.fovSetting = originalFov;
        mc.gameSettings.limitFramerate = originalCap;
        mc.gameSettings.particleSetting = originalParticles;
        mc.gameSettings.thirdPersonView = originalView;
        if (controls != 0) RoyalFilmFixture.press(mc.gameSettings, 0);
        filming = false;
    }
}
