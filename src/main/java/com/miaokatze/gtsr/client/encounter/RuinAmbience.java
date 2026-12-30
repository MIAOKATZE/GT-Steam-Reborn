// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.lang.ref.WeakReference;
import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.MovingSound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;

import com.miaokatze.gtsr.client.lore.FictionSky;
import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRollout;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode;

/** Vanilla display ticks nominate a real source. No area scans, repeating sources or idle tick handler. */
public final class RuinAmbience extends MovingSound {

    private static WeakReference<World> last = new WeakReference<>(null);
    private static long next;
    private final World origin;
    private final String site;

    public static void sample(World world, int x, int y, int z, Random rand, String block) {
        if (!(world.provider instanceof WorldProviderProsperityRuins)) return;
        long now = world.getTotalWorldTime();
        if (world == last.get() && now < next) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != world || mc.thePlayer == null
            || !mc.thePlayer.isEntityAlive()
            || mc.thePlayer.getDistanceSq(x + .5, y + .5, z + .5) > 135
            || FictionSky.purple(world)) return;
        SceneBossSignal scene = EncounterSignals.scene();
        String cue = sound(block, scene);
        if (cue == null) return;
        if (scene == null && (!(world.getTileEntity(x, y, z) instanceof TileRemasterNode node)
            || !RemasterRollout.allowsSavedId(node.siteId)
            || !node.siteId.contains(":fiction_expansion_project:"))) return;
        if (last.get() != world) last = new WeakReference<>(world);
        next = now + 150 + rand.nextInt(191);
        mc.getSoundHandler()
            .playSound(new RuinAmbience(world, x, y, z, scene == null ? null : scene.site, cue, rand));
    }

    static String sound(String block, SceneBossSignal scene) {
        if (scene == null) return switch (block) {
            case "gtsr:fiction_starter", "gtsr:fiction_witness_pedestal" -> "vault";
            default -> null;
        };
        if (scene.score() != 0) return null;
        return switch (scene.kind) {
            case SceneBossSignal.KING -> "crown".equals(block) ? "bough" : null;
            case SceneBossSignal.HIVE -> block.equals("gtsr:draft_condenser_fin")
                || block.equals("gtsr:draft5_nest_filament") ? "cistern" : null;
            case SceneBossSignal.FOUNDRY -> block.equals("gtsr:draft_vent_louver") ? "cinder" : null;
            default -> null;
        };
    }

    private RuinAmbience(World world, int x, int y, int z, String site, String cue, Random random) {
        super(new ResourceLocation("gtsr", "scene." + cue));
        origin = world;
        this.site = site;
        xPosF = x + .5F;
        yPosF = y + .5F;
        zPosF = z + .5F;
        field_147663_c = .92F + .17F * random.nextFloat();
        volume = .58F;
    }

    @Override
    public void update() {
        Minecraft mc = Minecraft.getMinecraft();
        SceneBossSignal scene = EncounterSignals.scene();
        if (mc.theWorld != origin || mc.thePlayer == null
            || !mc.thePlayer.isEntityAlive()
            || mc.thePlayer.getDistanceSq(xPosF, yPosF, zPosF) > 256
            || FictionSky.purple(origin)
            || (site == null ? scene != null : scene == null || !site.equals(scene.site) || scene.score() != 0)) {
            volume = Math.max(0, volume - .16F);
            if (volume == 0) donePlaying = true;
        }
    }
}
