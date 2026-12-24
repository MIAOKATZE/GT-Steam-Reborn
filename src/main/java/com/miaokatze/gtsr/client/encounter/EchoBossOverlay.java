// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.entity.Entity;
import net.minecraft.entity.boss.BossStatus;
import net.minecraft.util.StatCollector;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.lore.FictionSky;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;

/** The upper track is a single life layer. The lower track shows all four phase boundaries. */
public final class EchoBossOverlay extends Gui {

    private static final String[] PHASE = { "", "I", "II", "III", "IV" };
    private static final int[] WARNING = { 0xFFF0CE, 0xFFDE84, 0xFFA058, 0xFF706A };

    private enum State {

        NORMAL("", 0),
        SHIFT("shift", 0x739CC2),
        SHIELD("shield", 0xBE8339),
        ARMOR("armor", 0x5887A1),
        ANCHORED("anchored", 0x477B91),
        SINGULARITY("singularity", 0x894BCB),
        FRACTURED("", 0xE49742),
        CONVULSION("convulsion", 0xB04384),
        RESISTANCE("resistance", 0x4077A4),
        SCAR("scar", 0x967C40),
        PROVOKED("provoked", 0xCC6233),
        TRACKING("tracking", 0xC53947);

        final String key;
        final int fill;

        State(String key, int fill) {
            this.key = key;
            this.fill = fill;
        }
    }

    public void drawScene(RenderGameOverlayEvent.Post event, SceneBossSignal scene) {
        Minecraft mc = Minecraft.getMinecraft();
        Entity subject = mc.theWorld == null ? null : mc.theWorld.getEntityByID(scene.entity);
        if (subject instanceof EntityOldEcho) {
            EntityOldEcho echo = (EntityOldEcho) subject;
            if (!scene.site.equals(echo.getEncounterId()) || !scene.code.equals(echo.getKind().code)) subject = null;
        } else if (!(subject instanceof EntitySilentKing) || scene.kind != 1
            || !scene.site.equals(((EntitySilentKing) subject).getEncounterId())) subject = null;
        float hp = scene.visibleHealth(event.partialTicks);
        String caption = null;
        if (scene.state == 0) {
            if (scene.kind == 1 && scene.remaining == 0) caption = local("throne");
            else caption = StatCollector.translateToLocalFormatted(
                "echo.bar." + (scene.kind == 1 ? "guard" : "steps"),
                scene.kind == 1 ? scene.remaining : scene.total - scene.remaining,
                scene.total);
        } else if (scene.state == 1) caption = local("reviving");
        else if (scene.state == 3) caption = local("cleared");
        else if (subject instanceof EntitySilentKing) {
            EntitySilentKing king = (EntitySilentKing) subject;
            hp = king.getHealth();
            if (king.getEncounterState() == EntitySilentKing.RECOVERING) caption = local("recovering");
        } else if (subject instanceof EntityOldEcho) hp = ((EntityOldEcho) subject).getHealth();
        render(event, scene.code, scene.state == 2 ? subject : null, hp, scene.maxHealth, true, caption);
    }

    /** A tracked boss can arrive before the first site packet. */
    public void drawKing(RenderGameOverlayEvent.Post event, EntitySilentKing king) {
        int state = king.getEncounterState();
        String caption = state == EntitySilentKing.AWAKENING ? local("reviving")
            : state == EntitySilentKing.RECOVERING ? local("recovering") : null;
        render(event, "dc-10", king, king.getHealth(), king.getMaxHealth(), true, caption);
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
            echo.isFinalBattle() && echo.awakening() ? local("reviving") : null);
    }

    private static String local(String key) {
        return StatCollector.translateToLocal("echo.bar." + key);
    }

    private static State state(Entity subject) {
        if (subject instanceof EntitySilentKing) {
            EntitySilentKing king = (EntitySilentKing) subject;
            if (king.getLockTicks() > 0) return State.SHIFT;
            if (king.getGuardCount() > 0) return State.SHIELD;
            if (king.isSingularityExposed()) return State.SINGULARITY;
            if (king.isExposed()) return State.FRACTURED;
            if (king.isPullImmune()) return State.ANCHORED;
        } else if (subject instanceof EntityOldEcho) {
            EntityOldEcho echo = (EntityOldEcho) subject;
            if (echo.getPhaseLockTicks() > 0) return State.SHIFT;
            if (echo.isTrackingStrike()) return State.TRACKING;
            if (echo.isProvoked()) return State.PROVOKED;
            if (echo.isConvulsing()) return State.CONVULSION;
            if (echo.resistsConvulsion()) return State.RESISTANCE;
            if (echo.hasReinforcedBones()) return State.ARMOR;
            if (echo.isExposed()) return State.FRACTURED;
            if (echo.hasReactorScar()) return State.SCAR;
        }
        return State.NORMAL;
    }

    /** Only urgency goes below the bar. Both the skill title and state remain visible during a cast. */
    private static int danger(Entity subject, State state, int phase, int hits) {
        if (state == State.TRACKING || hits >= EntityOldEcho.COURT_SENTENCE - 1) return 3;
        int skill = 0;
        if (subject instanceof EntitySilentKing) {
            EntitySilentKing king = (EntitySilentKing) subject;
            if (king.getMeteorTicks() >= 0) return 3;
            skill = king.getSkillId();
        } else if (subject instanceof EntityOldEcho) skill = ((EntityOldEcho) subject).getSkillId();
        if (skill > 0) return phase == 4 || skill >= 8 ? 3 : 2;
        if (phase == 0) return 0;
        return state == State.PROVOKED || phase == 4 ? 2 : 1;
    }

    private void render(RenderGameOverlayEvent.Post event, String code, Entity subject, float hp, float maximum,
        boolean major, String caption) {
        Minecraft mc = Minecraft.getMinecraft();
        int width = event.resolution.getScaledWidth();
        int x = (width - 256) / 2, y = BossStatus.statusBarTime > 0 ? 42 : 17;
        float health = Math.max(0, Math.min(maximum, hp));
        int size = major ? BossVitality.LAYER : 100;
        int layers = BossVitality.layers(health, size);
        int phase = major && caption == null ? BossVitality.phase(health, maximum) : 0;
        int color = EchoBossStyle.palette(code);
        int edge = x + 33 + Math.round(190 * BossVitality.segment(health, size));
        int accent = brighten(color);
        State state = phase > 0 ? state(subject) : State.NORMAL;
        int fill = state == State.NORMAL ? color : state.fill;
        String status = state.key.isEmpty() ? "" : local(state.key);
        boolean court = phase > 0 && subject instanceof EntityOldEcho && ((EntityOldEcho) subject).isCourtBattle();
        int hits = court ? FictionSky.courtHits(mc.theWorld) : 0;
        if (court) {
            if (!status.isEmpty()) status += "  ";
            status += local("sentence") + " " + hits + "/" + EntityOldEcho.COURT_SENTENCE;
        }
        int danger = caption == null ? danger(subject, state, phase, hits) : 0;
        if (danger > 0) caption = local("danger." + danger);
        try (GlScope scope = new GlScope()) {
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            drawRect(x + 30, y + 11, x + 226, y + 24, 0xFF18151A);
            drawRect(x + 33, y + 12, edge, y + 23, 0xFF000000 | fill);
            drawRect(x + 33, y + 12, edge, y + 14, 0x77FFFFFF);
            drawRect(x + 33, y + 21, edge, y + 23, 0x4D150B13);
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
            if (major) {
                int total = Math.round(182 * health / Math.max(1, maximum));
                drawRect(x + 37, y + 25, x + 219, y + 28, 0xFF1C171D);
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
                BossSkillVisuals.title(subject, code, name),
                x + 128,
                y - 11,
                Math.min(width - 14, 234),
                accent,
                true);
            if (!status.isEmpty()) centered(mc, status, x + 128, y + 14, 110, 0xFFFFFF, false);
            if (phase > 0) mc.fontRenderer.drawStringWithShadow(PHASE[phase], x + 39, y + 14, 0xFFFBED);
            String count = "×" + layers;
            mc.fontRenderer
                .drawStringWithShadow(count, x + 217 - mc.fontRenderer.getStringWidth(count), y + 14, 0xFFFFFF);
            if (caption != null)
                centered(mc, caption, x + 128, y + 35, Math.min(width - 14, 256), WARNING[danger], true);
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
