// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.HistoryProgress;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.IndustrialAwakening;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.MegaTreeAnchors;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Server authority for progress and structure membership. */
public final class EncounterProgress {

    private final WeakHashMap<EntityPlayerMP, Visit> visits = new WeakHashMap<>();

    public static final class FastPath {

        private FastPath() {}

        public static boolean shouldSendScenePacket(boolean activeNow, boolean wasActive) {
            return activeNow || wasActive;
        }
    }

    public static String encounterAt(EntityPlayer player) {
        if (!(player.worldObj.provider instanceof WorldProviderProsperityRuins)) return null;
        double[] anchor = new double[MegaTreeAnchors.ANCHOR_OUT_LEN];
        if (!MegaTreeAnchors.anchorAt(
            player.worldObj.getSeed(),
            MathHelper.floor_double(player.posX),
            MathHelper.floor_double(player.posZ),
            anchor)) return null;
        String id = ForgottenLakeEncounterStructure.encounterId(player.worldObj, (int) anchor[0], (int) anchor[1]);
        ForgottenLakeEncounterData d = ForgottenLakeEncounterData.get(player.worldObj);
        if (!d.known(id)) return null;
        ForgottenLakeEncounterStructure.ensureBounds(player.worldObj, (int) anchor[0], (int) anchor[1]);
        return d.contains(id, player.posX, player.posY, player.posZ) ? id : null;
    }

    private static final class Visit {

        private String court;
        private RemasterSite site;
        private IndustrialAwakening awakening;
        private boolean grounded;
        private SceneBossSignal sent;
        private int x = Integer.MIN_VALUE, y, z;

        void update(EntityPlayerMP player) {
            int px = MathHelper.floor_double(player.posX), py = MathHelper.floor_double(player.posY),
                pz = MathHelper.floor_double(player.posZ);
            if (x != px || y != py || z != pz || player.ticksExisted % 10 == 0) {
                x = px;
                y = py;
                z = pz;
                court = encounterAt(player);
                RemasterSite next = null;
                if (court == null) for (RemasterSite candidate : RemasterData.get(player.worldObj)
                    .inChunk(x >> 4, z >> 4)) {
                        if ((RemasterRuntime.industrialBossSite(candidate)
                            || "fiction_expansion_project".equals(candidate.prefab))
                            && candidate.seed == player.worldObj.getSeed()
                            && RemasterRuntime.withinGeneratedSite(player, candidate)) {
                            next = candidate;
                            break;
                        }
                    }
                if (next == null || site == null
                    || !next.id()
                        .equals(site.id())) {
                    site = next;
                    awakening = RemasterRuntime.industrialBossSite(site) ? new IndustrialAwakening(site) : null;
                }
            }
            boolean lock = (court != null || site != null) && !player.capabilities.isCreativeMode;
            if (lock != grounded) ArenaFlight.change(player, grounded = lock);
            if (grounded) ArenaFlight.ground(player.capabilities);
            if (awakening != null) awakening.tick(player);
        }

        SceneBossSignal snapshot(EntityPlayerMP player) {
            SceneBossSignal ending = com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline
                .get(player.worldObj)
                .finalScene(player);
            if (ending != null) return ending;
            if (court != null) {
                HistoryProgress.sceneEntered(player, court, "forgotten_lake_court");
                return nativeScene(player.worldObj, court);
            }
            if (awakening == null) return null;
            RemasterRuntime.BossStatus boss = RemasterRuntime.bossStatus(player.worldObj, site.id());
            if (boss == null) return null;
            SceneBossSignal signal = new SceneBossSignal();
            signal.kind = "subsided_factory".equals(site.prefab) ? 2 : 3;
            signal.site = site.id();
            signal.code = boss.bossCode;
            signal.remaining = boss.remainingSteps;
            signal.total = boss.totalSteps;
            signal.state = boss.state;
            signal.entity = boss.entityId;
            signal.revivalTicks = boss.revivalTicks;
            signal.health = boss.health;
            signal.maxHealth = boss.maxHealth;
            return signal;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void tick(TickEvent.PlayerTickEvent event) {
        if (event.player.worldObj.isRemote) {
            ArenaFlight.clientTick(event.player);
            return;
        }
        if (!(event.player instanceof EntityPlayerMP) || event.player instanceof FakePlayer) return;
        EntityPlayerMP player = (EntityPlayerMP) event.player;
        Visit visit = visits.get(player);
        if (!player.isEntityAlive() || !(player.worldObj.provider instanceof WorldProviderProsperityRuins)) {
            if (visit == null) return;
            visits.remove(player);
            if (visit.grounded) ArenaFlight.change(player, false);
            if (visit.sent != null) EncounterNetwork.scene(player, new SceneBossSignal());
            return;
        }
        if (event.phase == TickEvent.Phase.START) {
            if (visit != null && visit.grounded) ArenaFlight.ground(player.capabilities);
            return;
        }
        if (visit == null) visits.put(player, visit = new Visit());
        visit.update(player);
        if (player.ticksExisted % 5 != 0) return;
        SceneBossSignal signal = visit.snapshot(player);
        if (!FastPath.shouldSendScenePacket(signal != null, visit.sent != null)) return;
        if (signal != null) {
            if (signal.entity >= 0) BossReadout.capture(signal, player.worldObj.getEntityByID(signal.entity));
            if (signal.sameReading(visit.sent) && player.ticksExisted % 40 != 0) return;
        }
        visit.sent = signal;
        EncounterNetwork.scene(player, signal != null ? signal : new SceneBossSignal());
    }

    /** Snapshot the native authority without changing its guard/proximity activation rules. */
    public static SceneBossSignal nativeScene(World world, String id) {
        SceneBossSignal signal = new SceneBossSignal();
        ForgottenLakeEncounterData d = ForgottenLakeEncounterData.get(world);
        signal.kind = 1;
        signal.site = id;
        signal.code = "dc-10";
        int v = d.layoutVersion(id);
        signal.total = v == 1 ? 12 : v == 2 ? 16 : 32;
        signal.remaining = d.remaining(id);
        signal.maxHealth = EntitySilentKing.MAX_HEALTH;
        signal.state = d.kingDead(id) ? 3 : 0;
        for (Object object : world.loadedEntityList) if (object instanceof EntitySilentKing) {
            EntitySilentKing king = (EntitySilentKing) object;
            if (!id.equals(king.getEncounterId()) || king.isDead) continue;
            int state = king.getEncounterState();
            signal.state = d.kingDead(id) || state == EntitySilentKing.DEFEATED ? 3
                : king.awaitingChallenge() ? 0 : state == EntitySilentKing.AWAKENING ? 1 : 2;
            signal.entity = king.getEntityId();
            signal.maxHealth = king.getMaxHealth();
            signal.health = signal.state == 0 || signal.state == 3 ? 0 : king.getHealth();
            signal.revivalTicks = signal.state == 1 ? Math.min(208, king.getVisualPhaseTicks()) : 0;
            break;
        }
        return signal;
    }

}
