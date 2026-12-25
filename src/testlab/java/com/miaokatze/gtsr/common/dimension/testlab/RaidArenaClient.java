// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.CenterGraphTcpFixture.require;

import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;

import com.miaokatze.gtsr.client.encounter.EncounterSignals;
import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.common.dimension.testlab.RaidArena.Arena;
import com.miaokatze.gtsr.common.dimension.testlab.RaidArena.Stage;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Bind to the actual HUD recipient and body before accepting a cast, phase change or same-world departure. */
@SideOnly(Side.CLIENT)
final class RaidArenaClient {

    private WorldClient world;
    private String site;
    private int entity;

    boolean tick(int step, boolean pilot, Map<String, Object> report) {
        Minecraft mc = Minecraft.getMinecraft();
        Arena arena = Arena.at(step);
        Stage stage = Stage.at(step);
        report.put("stage", arena.name() + "_" + stage.name());
        if (!(mc.theWorld.provider instanceof WorldProviderProsperityRuins)) return false;
        SceneBossSignal s = EncounterSignals.scene();
        if (stage != Stage.DORMANT) require(world == mc.theWorld, "Arena world changed before departure");
        if (stage == Stage.EXIT) {
            if (s != null || !RaidClient.silent() || mc.thePlayer.posY < 250) return false;
            RaidArena.departed(report, entity);
            report.put("music", false);
            return true;
        }
        if (s == null || s.kind != arena.kind || !arena.code.equals(s.code) || s.entity < 0) return false;
        require(
            s.valid && s.sane()
                && s.dimension == mc.thePlayer.dimension
                && s.maxHealth == arena.max
                && RaidSync.uuid(pilot ? RaidSync.PILOT : RaidSync.WATCH)
                    .equals(s.player),
            "Invalid recipient or HUD");
        if (stage != Stage.DORMANT) require(entity == s.entity && site.equals(s.site), "HUD owner changed");
        if (!(mc.theWorld.getEntityByID(s.entity) instanceof EntityEncounterBase body)
            || !s.site.equals(body.getEncounterId())
            || !body.isEntityAlive()) return false;
        report.put("recipient", s.player.toString());
        report.put("visibleLayers", s.layers(0));
        if (!RaidArena.read(
            report,
            arena,
            stage,
            body,
            s.state,
            s.remaining,
            s.revivalTicks,
            s.health,
            s.layers(),
            s.condition,
            s.skill)) return false;
        if (stage == Stage.DORMANT) {
            if (s.score() != 0 || !RaidClient.silent()) return false;
            world = mc.theWorld;
            site = s.site;
            entity = s.entity;
        } else if (s.score() != arena.kind || !RaidClient.playing(arena.kind)) return false;
        report.put("music", stage != Stage.DORMANT);
        return true;
    }
}
