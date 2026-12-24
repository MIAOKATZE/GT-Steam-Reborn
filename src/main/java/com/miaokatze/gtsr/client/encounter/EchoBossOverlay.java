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

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;

/** The upper track is a single life layer. The lower track shows all four phase boundaries. */
public final class EchoBossOverlay extends Gui {

    private static final String[] PHASE = { "", "I", "II", "III", "IV" };
    private float lastHealth = -1, lastMax = -1;
    private String readout;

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
                "echo.bar." + (scene.kind == 1 ? "guard" : "cage"),
                scene.remaining,
                scene.total);
        } else if (scene.state == 1) caption = local("reviving");
        else if (scene.state == 3) caption = local("cleared");
        else if (subject instanceof EntitySilentKing) hp = ((EntitySilentKing) subject).getHealth();
        else if (subject instanceof EntityOldEcho) hp = ((EntityOldEcho) subject).getHealth();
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
        EntityOldEcho nearest = null;
        double distance = 64 * 64;
        for (Object object : mc.theWorld.loadedEntityList) {
            if (!(object instanceof EntityOldEcho)) continue;
            EntityOldEcho echo = (EntityOldEcho) object;
            if (!echo.getKind()
                .hasBossBar() || !echo.isEntityAlive()
                || echo.getEncounterState() != EntityOldEcho.COMBAT
                || echo.isApparition()) continue;
            double d = mc.thePlayer.getDistanceSqToEntity(echo);
            if (d < distance) {
                distance = d;
                nearest = echo;
            }
        }
        return nearest;
    }

    public void draw(RenderGameOverlayEvent.Post event, EntityOldEcho echo) {
        render(
            event,
            echo.getKind().code,
            echo,
            echo.getHealth(),
            echo.getMaxHealth(),
            echo.isMajorBoss(),
            echo.isMimeticBattle() && echo.awakening() ? local("reviving") : null);
    }

    private static String local(String key) {
        return StatCollector.translateToLocal("echo.bar." + key);
    }

    /** Read the same watched state as the rig. A vulnerability overrides the normal phase advice. */
    private static String guidance(String code, Entity subject, int phase) {
        int skill = 0;
        if (subject instanceof EntitySilentKing) {
            EntitySilentKing king = (EntitySilentKing) subject;
            if (king.getEncounterState() == EntitySilentKing.RECOVERING) return local("recovering");
            if (king.getLockTicks() > 0) return local("shift");
            if (king.getGuardCount() > 0)
                return StatCollector.translateToLocalFormatted("echo.bar.shield", king.getGuardCount());
            if (king.isExposed()) return local(code + ".open");
            if (king.getMeteorTicks() >= 0) return local("dc-10.cast.3");
            skill = king.getSkillId();
        } else if (subject instanceof EntityOldEcho) {
            EntityOldEcho echo = (EntityOldEcho) subject;
            if (echo.getPhaseLockTicks() > 0) return local("shift");
            if (echo.isExposed()) return local(code + ".open");
            if (echo.hasReinforcedBones()) return local("armor");
            skill = echo.getSkillId();
            if (echo.getKind() == EchoKind.DC08 && (skill == 1 || skill == 5)) {
                if (echo.canInterruptBrood()) return local("interrupt");
                skill = 0;
            }
        }
        return local(code + (skill > 0 && skill <= 7 ? ".cast." + skill : ".phase." + phase));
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
        if (major && caption == null) caption = guidance(code, subject, phase);
        if (!major && subject instanceof EntityOldEcho) {
            EntityOldEcho echo = (EntityOldEcho) subject;
            int skill = echo.getSkillId();
            if (skill > 0) caption = StatCollector.translateToLocal(
                "echo.warning." + code + (echo.getKind() == EchoKind.DI11 && skill == 2 ? ".ring" : ""));
        }
        try (GlScope scope = new GlScope()) {
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            drawRect(x + 30, y + 11, x + 226, y + 24, 0xFF18151A);
            drawRect(x + 33, y + 12, edge, y + 23, 0xFF000000 | color);
            drawRect(x + 33, y + 12, edge, y + 14, 0x77FFFFFF);
            drawRect(x + 33, y + 21, edge, y + 23, 0x4D150B13);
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
            String name = StatCollector.translateToLocal("echo.name." + code);
            if (!major) name = "(" + StatCollector.translateToLocal("echo.name.prefix") + ") " + name;
            centered(
                mc,
                BossSkillVisuals.title(subject, code, name),
                x + 128,
                y - 11,
                Math.min(width - 14, 234),
                accent,
                true);
            if (health != lastHealth || maximum != lastMax) {
                readout = BossHealthReadout.format(health, maximum);
                lastHealth = health;
                lastMax = maximum;
            }
            centered(mc, readout, x + 128, y + 14, 126, 0xFFFFFF, false);
            if (phase > 0) mc.fontRenderer.drawStringWithShadow(PHASE[phase], x + 39, y + 14, 0xFFFBED);
            String count = "×" + layers;
            mc.fontRenderer
                .drawStringWithShadow(count, x + 217 - mc.fontRenderer.getStringWidth(count), y + 14, 0xFFFFFF);
            if (caption != null) centered(mc, caption, x + 128, y + 35, Math.min(width - 14, 314), 0xFFF0CE, true);
        }
    }

    private static int brighten(int color) {
        return 0x7F7F7F + ((color & 0xFEFEFE) >> 1);
    }

    private static void centered(Minecraft mc, String text, int cx, int y, int available, int color, boolean backing) {
        int width = mc.fontRenderer.getStringWidth(text);
        float scale = Math.min(1, (float) available / Math.max(1, width));
        int half = (int) Math.ceil(width * scale / 2);
        if (backing) drawRect(cx - half - 4, y - 2, cx + half + 4, y + 11, 0xC9121016);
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
