// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.entity.Entity;
import net.minecraft.entity.boss.BossStatus;
import net.minecraft.util.StatCollector;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.lore.FictionSky;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtStasis;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossReadout;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterDamage;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal.State;

/**
 * Before awakening, show the remaining garrison or the completed industrial steps. In combat the tracks show a life
 * layer and phase boundaries.
 */
public final class EchoBossOverlay extends Gui {

    private static final String[] PHASE = { "", "I", "II", "III", "IV" };
    private static final int[] WARNING = { 0xFFF0CE, 0xFFDE84, 0xFFA058, 0xFF706A };

    public void drawScene(RenderGameOverlayEvent.Post event, SceneBossSignal scene) {
        Minecraft mc = Minecraft.getMinecraft();
        if (scene.state == 3) {
            if (EncounterSignals.showVictory()) {
                int width = event.resolution.getScaledWidth();
                try (GlScope scope = new GlScope()) {
                    GL11.glDisable(GL11.GL_LIGHTING);
                    centered(
                        mc,
                        EchoBossStyle.name(scene.code, true) + "  ·  " + local("cleared"),
                        width / 2,
                        BossStatus.statusBarTime > 0 ? 45 : 20,
                        Math.min(width - 14, 234),
                        0xFFE9A9,
                        true);
                }
            }
            return;
        }
        Entity subject = mc.theWorld == null ? null
            : BossReadout.tracked(scene, mc.theWorld.getEntityByID(scene.entity));
        float hp = scene.visibleHealth(event.partialTicks);
        String caption = null;
        if (scene.state == 0) {
            if (scene.kind == 1 && scene.remaining == 0) caption = local("throne");
            else if (scene.targetY >= 0) caption = local(
                (scene.kind == SceneBossSignal.HIVE ? "hive." : "foundry.") + (scene.total - scene.remaining));
            else caption = StatCollector.translateToLocalFormatted(
                "echo.bar." + (scene.kind == 1 ? "guard" : "steps"),
                scene.kind == 1 ? scene.remaining : scene.total - scene.remaining,
                scene.total);
        } else if (scene.state == 1) caption = local("reviving");
        else if (subject instanceof EntitySilentKing king && !king.awaitingChallenge()) hp = king.getHealth();
        else if (subject instanceof EntityOldEcho) hp = ((EntityOldEcho) subject).getHealth();
        render(event, scene.code, scene.state == 2 ? subject : null, hp, scene.maxHealth, true, caption, scene);
    }

    /** A tracked boss can arrive before the first site packet. */
    public void drawKing(RenderGameOverlayEvent.Post event, EntitySilentKing king) {
        int state = king.getEncounterState();
        // Only the site snapshot knows the number of remaining sentries.
        if (king.awaitingChallenge() || state == EntitySilentKing.DEFEATED) return;
        String caption = state == EntitySilentKing.AWAKENING ? local("reviving") : null;
        render(event, "dc-10", king, king.getHealth(), king.getMaxHealth(), true, caption, null);
    }

    public static EntityOldEcho nearest(Minecraft mc) {
        return BossSkillVisuals.nearest(mc);
    }

    public void draw(RenderGameOverlayEvent.Post event, EntityOldEcho echo) {
        render(
            event,
            echo.getKind().code,
            echo,
            echo.getHealth(),
            echo.getMaxHealth(),
            echo.isMajorBoss(),
            echo.isFinalBattle() && echo.awakening() ? local("reviving") : null,
            null);
    }

    private static String local(String key) {
        return StatCollector.translateToLocal("echo.bar." + key);
    }

    static String courtWeaknessKey(int phase) {
        return switch (EncounterDamage.courtWeakness(phase)) {
            case NONE -> "court.any";
            case DART -> "court.dart";
            case BOW -> "court.bow";
            case BOLT -> "court.bolt";
        };
    }

    /** Reserve four pixels of padding on each side of the label, plus a gap from the frame and screen edge. */
    static int weaknessCenter(int barX, int labelWidth) {
        int half = (Math.min(110, labelWidth) + 1) / 2;
        return barX >= 2 * half + 16 ? barX + 264 + half : barX + 128;
    }

    /** Only urgency goes below the bar. Both the skill title and state remain visible during a cast. */
    private static int danger(Entity subject, int phase, int hits, SceneBossSignal scene) {
        if (hits >= EntityOldEcho.COURT_SENTENCE - 1) return 3;
        int skill = 0;
        if (subject == null && scene != null) {
            if (scene.secondary > 0) return 3;
            skill = scene.skill;
        }
        if (subject instanceof EntitySilentKing) {
            EntitySilentKing king = (EntitySilentKing) subject;
            if (king.getMeteorTicks() >= 0) return 3;
            skill = king.getSkillId();
        } else if (subject instanceof EntityOldEcho) skill = ((EntityOldEcho) subject).getSkillId();
        if (skill > 0) return phase == 4 || skill >= 8 ? 3 : 2;
        if (phase == 0) return 0;
        return phase == 4 ? 2 : 1;
    }

    /** A locked target has no dodge window. An empty key removes a spent warning during recovery. */
    private static String cue(String code, Entity subject, SceneBossSignal scene, int marks) {
        if ("dc-10".equals(code)) {
            String key = royalWarning(subject, scene);
            return key == null || key.isEmpty() ? key : "king." + key;
        }
        EntityOldEcho boss = subject instanceof EntityOldEcho e ? e : null;
        int id = boss != null ? boss.getSkillId() : scene == null ? 0 : scene.skill;
        int tick = boss == null ? -1 : boss.getSkillTicks();
        if ("do-01".equals(code)) {
            if (id == CourtClock.STASIS) {
                if (CourtStasis.held(Minecraft.getMinecraft().thePlayer)) return "still";
                if (tick < CourtClock.STOP) return "incoming";
                return marks == CourtClock.LIMIT - 1 ? "last" : "";
            }
            if (id == CourtClock.RIFT) {
                if (tick < CourtClock.contact(id, 0)) return "rim";
                return tick <= CourtClock.through(id, 2) ? "rift" : "";
            }
            if (id == CourtClock.FOLD) return tick <= CourtClock.FOLD_LAST ? "ridge" : "";
            if (marks == CourtClock.LIMIT - 1 && id == 0) return "last";
        }
        if ("do-02".equals(code)) {
            if (id == ObserverClock.ECLIPSE) {
                if (tick <= ObserverClock.through(id, 0)) return "blades";
                if (tick < ObserverClock.contact(id, 1)) return "slam";
                return tick < ObserverClock.last(id) ? "rim" : "";
            }
            if (id == ObserverClock.VOLLEY) return tick < ObserverClock.last(id) ? "shards" : "";
            if (id == ObserverClock.EXPOSURE) {
                if (tick < ObserverClock.contact(id, 0)) return "aperture";
                return tick < ObserverClock.last(id) ? "rim" : "";
            }
            if (id == ObserverClock.GAZE) {
                if (tick > ObserverClock.last(id)) return "";
                if (tick >= ObserverClock.lock(id, 1) && tick < ObserverClock.contact(id, 1)) return "gaze_turn";
            }
            if (ObserverClock.causal(id)) {
                if (tick >= ObserverClock.contact(id, 0)) return "";
                return boss != null && (CausalBlade.lost(boss) || boss.isConvulsing()) ? "missing" : "fate";
            }
            if (id == ObserverClock.SKIP || id == ObserverClock.NEGATIVE || id == ObserverClock.REVERSE) return "";
        }
        if ("dc-02".equals(code)) {
            if (id == FoundryClock.BRACE) return "";
            if (id == FoundryClock.VENT) return tick < FoundryClock.through(id) ? "vent" : "";
            if (id == FoundryClock.TOW) {
                if (tick < FoundryClock.LAND) return "landing";
                return tick <= FoundryClock.through(id) ? "cable" : "";
            }
            if (id == 1) return tick < FoundryClock.contact(id, 0) ? "fist" : "";
            if (id == 2) return tick < FoundryClock.contact(id, 0) + FoundryClock.CHARGE_STEPS ? "shoulder" : "";
            if (id == FoundryClock.SUNDER) return tick < FoundryClock.contact(id, 0) ? "beam" : "";
        }
        if ("dc-08".equals(code) && (id == 1 || id == 5 || id == 7 || id == 8 || id >= 10 && id <= 12)) return "";
        if ("dc-08".equals(code) && id == HiveClock.SPORE) {
            if (tick < HiveClock.contact(id, 0)) return "sac";
            return tick < HiveClock.contact(id, 1) ? "split" : "";
        }
        return null;
    }

    private static String royalWarning(Entity subject, SceneBossSignal scene) {
        EntitySilentKing king = subject instanceof EntitySilentKing k ? k : null;
        if (king == null && (scene == null || scene.kind != SceneBossSignal.KING)) return null;
        int skill = king == null ? scene.skill : king.getSkillId();
        int tick = king == null ? -1 : king.getSkillTicks();
        if (skill <= 0) return null;
        if (tick > RoyalTechniques.end(skill, RoyalTechniques.count(skill) - 1)
            && skill != EntitySilentKing.SKILL_THRONE
            && skill != EntitySilentKing.SKILL_VERDICT) return "";
        return switch (skill) {
            case EntitySilentKing.SKILL_ECHO -> "crush";
            case EntitySilentKing.SKILL_PULSE -> "slope";
            case EntitySilentKing.SKILL_CROWN -> tick >= EntitySilentKing.METEOR_IMPACT_TICKS - 11 ? "impact" : "star";
            case EntitySilentKing.SKILL_SWEEP -> "stairs";
            case EntitySilentKing.SKILL_SHOCK -> "outward";
            case EntitySilentKing.SKILL_SEAL -> "nails";
            case EntitySilentKing.SKILL_ORBIT -> "orbit";
            case EntitySilentKing.SKILL_THRONE -> {
                int age = tick - RoyalGravity.FIRST;
                yield age < 0 ? "tilt"
                    : age < RoyalGravity.FALL ? "throne" : age < RoyalGravity.HOLD ? "fall" : "landed";
            }
            case EntitySilentKing.SKILL_EDICT -> "wake";
            case EntitySilentKing.SKILL_VERDICT -> tick >= RoyalGravity.GATHER ? "verdict" : "seals";
            case EntitySilentKing.SKILL_WELL -> "pull";
            default -> "";
        };
    }

    private void render(RenderGameOverlayEvent.Post event, String code, Entity subject, float hp, float maximum,
        boolean major, String caption, SceneBossSignal scene) {
        Minecraft mc = Minecraft.getMinecraft();
        int width = event.resolution.getScaledWidth();
        int x = (width - 256) / 2, y = BossStatus.statusBarTime > 0 ? 42 : 17;
        float health = Math.max(0, Math.min(maximum, hp));
        int size = major ? BossVitality.LAYER : 100;
        int layers = BossVitality.layers(health, size);
        int phase = major && caption == null ? BossVitality.phase(health, maximum) : 0;
        int color = EchoBossStyle.palette(code);
        boolean seal = scene != null && scene.state == 0;
        int start = x + (seal ? 49 : 33);
        float progress = seal ? scene.sealProgress() : BossVitality.segment(health, size);
        int edge = start + Math.round((x + 223 - start) * progress);
        int accent = brighten(color);
        boolean distant = subject == null && scene != null;
        State state = phase <= 0 ? State.NORMAL : distant ? scene.condition : BossReadout.state(subject);
        int fill = seal && scene.kind == SceneBossSignal.KING ? State.SHIELD.fill
            : state == State.NORMAL ? color : state.fill;
        String status = state.key.isEmpty() ? "" : local(state.key);
        boolean court = phase > 0 && "do-01".equals(code);
        int hits = court ? FictionSky.courtHits(mc.theWorld) : 0;
        int danger = caption == null ? danger(subject, phase, hits, scene) : 0;
        if (danger > 0) {
            String warning = state == State.SHIFT ? null : cue(code, subject, scene, hits);
            if (warning == null) caption = local("danger." + danger);
            else if (!warning.isEmpty()) caption = local(warning);
        }
        try (GlScope scope = new GlScope()) {
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            drawRect(x + 30, y + 11, x + 226, y + 24, 0xFF18151A);
            float trail = major && phase > 0 && scene != null ? BattleCamera.damageTrail(scene) : health;
            if (trail > health) {
                int end = BossVitality.layers(trail, size) > layers ? x + 223
                    : x + 33 + Math.round(190 * BossVitality.segment(trail, size));
                if (end > edge) drawRect(edge, y + 12, end, y + 23, 0xBA000000 | accent);
            }
            drawRect(start, y + 12, edge, y + 23, 0xFF000000 | fill);
            drawRect(start, y + 12, edge, y + 14, 0x77FFFFFF);
            drawRect(start, y + 21, edge, y + 23, 0x4D150B13);
            if (state != State.NORMAL) {
                // Mark the entire track, even on the very last sliver of a layer.
                int border = 0xFF000000 | brighten(fill);
                drawRect(x + 33, y + 12, x + 223, y + 13, border);
                drawRect(x + 33, y + 22, x + 223, y + 23, border);
                for (int i = 0; i < 3; i++) {
                    int u = 55 + i * 5;
                    int drop = state == State.FRACTURED ? 3 + i * 2 : 3;
                    drawRect(x + u, y + 13, x + u + 2, y + 13 + drop, border);
                    drawRect(x + 254 - u, y + 22 - drop, x + 256 - u, y + 22, border);
                }
            }
            if (seal) {
                boolean courtSeal = scene.kind == SceneBossSignal.KING;
                drawSeal(x + 41, y + 12, scene.remaining == 0, mc, event.partialTicks, courtSeal);
                if (!courtSeal && scene.total <= 8) {
                    for (int i = 1; i < scene.total; i++) {
                        int slot = start + Math.round(174F * i / scene.total);
                        drawRect(slot - 2, y + 12, slot + 2, y + 23, 0xFF18151A);
                        drawRect(slot, y + 14, slot + 1, y + 21, 0xFF000000 | accent);
                    }
                }
            } else if (major) {
                int total = Math.round(182 * health / Math.max(1, maximum));
                drawRect(x + 37, y + 25, x + 219, y + 28, 0xFF1C171D);
                int previous = Math.round(182 * trail / Math.max(1, maximum));
                if (previous > total) drawRect(x + 37 + total, y + 25, x + 37 + previous, y + 28, 0xFFBD743F);
                drawRect(x + 37, y + 25, x + 37 + total, y + 28, 0xFF000000 | accent);
                for (int i = 1; i < 4; i++) {
                    int gate = x + 37 + Math.round(182 * i / 4F);
                    drawRect(gate - 1, y + 24, gate + 1, y + 29, 0xFF261B23);
                }
            }
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glColor4f(1, 1, 1, 1);
            mc.getTextureManager()
                .bindTexture(EchoBossStyle.frame(code));
            func_152125_a(x, y, 0, 0, 256, 40, 256, 40, 256, 40);
            String name = EchoBossStyle.name(code, major);
            centered(
                mc,
                distant && phase > 0 ? BossSkillVisuals.heading(code, name, scene.skill, scene.secondary)
                    : BossSkillVisuals.title(subject, code, name),
                x + 128,
                y - 11,
                Math.min(width - 14, 234),
                accent,
                true);
            if (seal && scene.targetY >= 0) {
                String steps = StatCollector
                    .translateToLocalFormatted("echo.bar.steps", scene.total - scene.remaining, scene.total);
                if (scene.holdPercent > 0) steps += "   " + scene.holdPercent + "%";
                centered(mc, steps, x + 132, y + 14, 160, 0xFFFFFF, false);
                String target = "X " + scene.targetX + "   Y " + scene.targetY + "   Z " + scene.targetZ;
                centered(mc, target, x + 128, y + 49, Math.min(width - 14, 256), accent, true);
            } else if (!status.isEmpty()) centered(mc, status, x + 128, y + 14, 110, 0xFFFFFF, false);
            else if (court && health > 0) {
                String weakness = local(courtWeaknessKey(phase));
                int center = weaknessCenter(x, mc.fontRenderer.getStringWidth(weakness));
                centered(mc, weakness, center, y + 14, 110, 0xFFE9A9, center != x + 128);
            }
            if (phase > 0) mc.fontRenderer.drawStringWithShadow(PHASE[phase], x + 39, y + 14, 0xFFFBED);
            if (!seal && layers > 0) {
                String count = "×" + layers;
                mc.fontRenderer
                    .drawStringWithShadow(count, x + 217 - mc.fontRenderer.getStringWidth(count), y + 14, 0xFFFFFF);
            }
            if (caption != null)
                centered(mc, caption, x + 128, y + 35, Math.min(width - 14, 256), WARNING[danger], true);
        }
    }

    private static void drawSeal(int x, int y, boolean open, Minecraft mc, float partial, boolean crown) {
        int gold = open ? 0xFFFFE9A9 : 0xFFE4BC78;
        int shackle = open ? x - 4 : x;
        drawRect(shackle - 3, y + 1, shackle - 1, y + (open ? 3 : 5), gold);
        drawRect(shackle - 2, y, shackle + 2, y + 1, gold);
        drawRect(shackle + 1, y + 1, shackle + 3, y + 5, gold);
        drawRect(x - 4, y + 4, x + 4, y + 10, gold);
        drawRect(x - 1, y + 5, x + 1, y + 8, 0xFF342332);
        if (open && crown) {
            // A breathing seam leads to the throne without implying that the king is already reviving.
            float ticks = mc.thePlayer == null ? 0 : mc.thePlayer.ticksExisted + partial;
            int span = 46 + (int) (32 * Math.sin(ticks * .11));
            drawRect(x + 8, y + 5, x + 182, y + 6, 0xFF705137);
            drawRect(x + 95 - span, y + 5, x + 95 + span, y + 6, gold);
        }
    }

    private static int brighten(int color) {
        return 0x7F7F7F + ((color & 0xFEFEFE) >> 1);
    }

    private static void centered(Minecraft mc, String text, int cx, int y, int available, int color, boolean backing) {
        int width = mc.fontRenderer.getStringWidth(text);
        float scale = Math.min(1, (float) available / Math.max(1, width));
        int half = (int) Math.ceil(width * scale / 2);
        drawRect(cx - half - 4, y - 2, cx + half + 4, y + (backing ? 11 : 9), backing ? 0xD9121016 : 0xA8111020);
        if (scale == 1) {
            mc.fontRenderer.drawStringWithShadow(text, cx - half, y, color);
            return;
        }
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(cx, y, 0);
            GL11.glScalef(scale, scale, 1);
            mc.fontRenderer.drawStringWithShadow(text, -width / 2, 0, color);
        } finally {
            GL11.glPopMatrix();
        }
    }
}
