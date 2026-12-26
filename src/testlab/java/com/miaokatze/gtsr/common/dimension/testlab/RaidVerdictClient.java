// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.CenterGraphTcpFixture.require;

import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;

import com.miaokatze.gtsr.client.encounter.EncounterSignals;
import com.miaokatze.gtsr.client.lore.FictionSky;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtStasis;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.config.Config;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Observe the same local count that the health HUD reads. The barrier carries a step number only. */
@SideOnly(Side.CLIENT)
final class RaidVerdictClient {

    private final Minecraft mc = Minecraft.getMinecraft();
    private UUID owner;
    private EntityOldEcho firstView;
    private int entity, held, peak;
    private boolean sawCast;

    void death(int step, boolean pilot, Map<String, Object> sample) {
        require(pilot && step == RaidVerdict.RETURN - 1 && sawCast, "Unexpected death at " + step);
        peak = Math.max(peak, FictionSky.courtHits(mc.theWorld));
        sample.put("peakMarks", peak);
        sample.put("deathHp", mc.thePlayer.getHealth());
    }

    boolean tick(int step, int ticks, boolean pilot, Map<String, Object> sample, int respawns, Object corpse) {
        if (ticks == 1) {
            held = peak = 0;
            sawCast = false;
        }
        if (mc.thePlayer.dimension != Config.prosperityDimId) return false;
        int marks = FictionSky.courtHits(mc.theWorld);
        if (step == RaidVerdict.EXIT) {
            // Both actors have stepped out. The personal boss bar and sky lease may already be gone.
            if (!(mc.theWorld.getEntityByID(entity) instanceof EntityOldEcho body) || !body.isEntityAlive()
                || !owner.equals(body.getUniqueID())) return false;
            sample.put("entity", entity);
            sample.put("uuid", owner.toString());
            sample.put("phase", body.getCombatPhase());
            sample.put("marks", marks);
            sample.put("hp", mc.thePlayer.getHealth());
            return marks == 0 && body.getCombatPhase() == 1 && body.getHealth() == body.getMaxHealth();
        }
        if (!FictionSky.purple(mc.theWorld)) return false;
        SceneBossSignal s = EncounterSignals.scene();
        if (s == null || !s.valid
            || !s.sane()
            || s.kind != SceneBossSignal.COURT
            || !s.player.equals(mc.thePlayer.getUniqueID())
            || !(mc.theWorld.getEntityByID(s.entity) instanceof EntityOldEcho court)
            || !court.isEntityAlive()
            || !s.site.equals(court.getEncounterId())) return false;
        if (owner == null) {
            owner = court.getUniqueID();
            entity = s.entity;
        }
        require(s.entity == entity && owner.equals(court.getUniqueID()), "Court was replaced");
        if (!pilot && step == RaidVerdict.REJOIN && marks == 1 && court.getSkillId() == 0) sample.put("rejoined", true);
        if (!pilot && step == RaidVerdict.TRACK && court.getSkillId() == CourtClock.STASIS) {
            if (firstView == null) firstView = court;
            else if (court != firstView && CourtStasis.held(mc.thePlayer))
                sample.putIfAbsent("restoredAt", court.getSkillTicks());
        }
        sample.putIfAbsent("entity", s.entity);
        sample.putIfAbsent("uuid", owner.toString());
        sample.putIfAbsent("recipient", s.player.toString());
        sample.put("marks", marks);
        sample.put("hp", mc.thePlayer.getHealth());
        sample.put("phase", court.getCombatPhase());
        if (court.getCombatPhase() != 4) return false;
        if (RaidTechniques.preparing(step)) {
            sample.put(
                "key",
                TechniqueTakes.row(step - RaidTechniques.PREPARE)
                    .get("key")
                    .getAsString());
            sample.put("code", s.code);
            sample.put("site", s.site);
            return ticks >= 12 && marks == 0 && mc.thePlayer.onGround;
        }
        if (step == RaidVerdict.RETURN) {
            require(respawns == (pilot ? 1 : 0), "Wrong native respawn count");
            return ticks >= 10 && mc.thePlayer.onGround && marks == (pilot ? 0 : 9);
        }
        int index = step - RaidVerdict.FIRST + 1;
        sample.putIfAbsent("index", index);
        if (court.getSkillId() == CourtClock.STASIS) {
            if (!sawCast) {
                sample.put("serial", court.getSkillAnnouncementSerial());
                sample.put("firstCast", court.getSkillTicks());
                sample.put("marksBefore", marks);
            }
            sawCast = true;
            peak = Math.max(peak, marks);
        }
        if (CourtStasis.held(mc.thePlayer)) sample.put("heldTicks", ++held);
        if (!sawCast || court.getSkillId() != 0) return false;
        require((held > 0) == (pilot || index != RaidVerdict.MISS), "Wrong local hold at " + index);
        int expected = pilot ? index % CourtClock.LIMIT : index - (index >= RaidVerdict.MISS ? 1 : 0);
        if (index == CourtClock.LIMIT && pilot) {
            if (respawns != 1 || mc.thePlayer == corpse || !sample.containsKey("deathHp")) return false;
        } else require(respawns == 0, "Unexpected respawn");
        sample.put("heldTicks", held);
        sample.put("peakMarks", peak);
        return marks == expected && !CourtStasis.held(mc.thePlayer);
    }
}
