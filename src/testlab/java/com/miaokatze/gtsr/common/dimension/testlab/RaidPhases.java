// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabCommand.transfer;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverCombat;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreSources;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.ProsperityAchievements;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;

/** One uninterrupted round. Only the magnitude of player hits and the party's healing are accelerated. */
final class RaidPhases {

    private final FilmStage scene;
    private final EntityEncounterBase boss;
    private final WorldServer world;
    private final EntityPlayerMP pilot, watch;
    private final double[] first, second;
    private final int round;
    private final long start;
    private final Map<String, Object> journey = new LinkedHashMap<>();
    private final List<Map<String, Object>> phases = new ArrayList<>();
    private Map<String, Object> row;
    private int phase, skill, serial, kills;
    private long castAt, finishAt, hitAt = -1;

    RaidPhases(FilmStage scene, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report)
        throws Exception {
        this.scene = scene;
        this.pilot = pilot;
        this.watch = watch;
        boss = scene.boss;
        world = (WorldServer) boss.worldObj;
        first = new double[] { pilot.posX, pilot.posY, pilot.posZ };
        second = new double[] { watch.posX, watch.posY, watch.posZ };
        round = boss.battleRound();
        start = world.getTotalWorldTime();
        report.put("journey", journey);
        journey.put(
            "uuid",
            boss.getUniqueID()
                .toString());
        journey.put("entity", boss.getEntityId());
        journey.put("round", round);
        journey.put("maxHealth", scene.arena.max);
        journey.put("start", start);
        journey.put("phases", phases);
        require(
            scene.phase() == 1 && scene.skill() == 0
                && boss.getHealth() == scene.arena.max
                && boss.inBattlefield(pilot)
                && boss.inBattlefield(watch),
            "Expected the reset owner and two eligible survivors");
        if (scene.observer()) require(!((EntityOldEcho) boss).hasReactorScar(), "Nuclear retaliation still armed");
        if (boss instanceof EntitySilentKing king && king.awaitingChallenge()) {
            // The staged portrait never completed the generated court's mission. Use the ordinary mission shortcut.
            journey.put("mission", RemasterRuntime.completeBossMission(pilot));
            require(!king.awaitingChallenge(), "Court did not awaken: " + journey.get("mission"));
        }
        serial = announcement();
        next(start);
    }

    private void next(long now) {
        row = new LinkedHashMap<>();
        phases.add(row);
        row.put("phase", ++phase);
        row.put("start", now);
        skill = 0;
        finishAt = hitAt = -1;
    }

    private int announcement() {
        return boss instanceof EntitySilentKing k ? k.getSkillAnnouncementSerial()
            : ((EntityOldEcho) boss).getSkillAnnouncementSerial();
    }

    private int lock() {
        return boss instanceof EntitySilentKing k ? k.getLockTicks() : ((EntityOldEcho) boss).getPhaseLockTicks();
    }

    private void sustain(EntityPlayerMP p, double[] mark) {
        require(p.worldObj == world && p.isEntityAlive(), "Lost participant " + p.getCommandSenderName());
        if (p.getHealth() < p.getMaxHealth()) p.addPotionEffect(new PotionEffect(Potion.heal.id, 1, 8, true));
        if (!boss.inBattlefield(p) || scene.skill() == 0 && p.getDistanceSq(mark[0], mark[1], mark[2]) > 1)
            transfer(p, world, mark[0], mark[1], mark[2], p.rotationYaw, p.rotationPitch);
    }

    boolean tick() throws Exception {
        long now = world.getTotalWorldTime();
        if (now - start >= 2400)
            throw new IllegalStateException("Four-phase timeout " + scene.arena.code + " " + journey);
        require(scene.boss == boss && boss.battleRound() == round, "Owner replaced or round abandoned");
        if (hitAt >= 0 && phase == 4) {
            require(pilot.isEntityAlive() && watch.isEntityAlive(), "Lost a participant during the death sequence");
            if (!boss.isDead || world.getEntityByID(boss.getEntityId()) == boss) return false;
            require(now - hitAt >= boss.getDeathAnimationDuration(), "Shortened death animation");
            journey.put("end", now);
            journey.put("victory", true);
            return true;
        }
        require(world.getEntityByID(boss.getEntityId()) == boss && boss.isEntityAlive(), "Lost the live owner");
        sustain(pilot, first);
        sustain(watch, second);
        if (hitAt >= 0) {
            long elapsed = now - hitAt;
            require(
                scene.phase() == phase + 1 && lock() == BossVitality.SHIFT_TICKS - elapsed
                    && boss.getHealth() == BossVitality.floor(phase, scene.arena.max),
                "Broken transition at " + elapsed + " in " + scene.arena.code);
            if (lock() > 0) {
                require(scene.skill() == 0, "Attack during transition");
                return false;
            }
            row.put("shiftTicks", elapsed);
            next(now); // An unlocked king may already have started his next attack on this tick.
        }
        require(scene.phase() == phase && lock() == 0, "Unexpected phase edge");
        if (skill == 0) {
            if (scene.skill() == 0) return false;
            skill = scene.skill();
            require(announcement() > serial && scene.clock() == 0, "Missed the natural announcement");
            serial = announcement();
            row.put("skill", skill);
            row.put("serial", serial);
            row.put("castAt", castAt = now);
        }
        if (finishAt < 0) {
            if (scene.skill() != 0) {
                // A blocked shoulder charge advances straight into its normal recovery clip.
                boolean braking = scene.arena == RaidArena.Arena.FOUNDRY && skill == 2
                    && scene.clock() >= FoundryClock.through(2)
                    && scene.clock() > now - castAt;
                require(
                    scene.skill() == skill && announcement() == serial && (scene.clock() == now - castAt || braking),
                    "Discontinuous natural cast");
                return false;
            }
            require(now - castAt >= 18, "Short natural cast");
            row.put("finishAt", finishAt = now);
        }
        if (scene.hive() || boss instanceof EntitySilentKing && phase == 4) {
            if (!clearEscort(now)) return false;
        }
        if (scene.observer()) {
            int flags = ((EntityOldEcho) boss).broodState();
            // Never feed an amplified hit into the negative or the reverse film.
            if ((flags & (ObserverCombat.WHITE | ObserverCombat.REVERSED | ObserverCombat.SKIPPING)) != 0) return false;
        }
        if ((scene.arena.archive() || boss instanceof EntitySilentKing) && !boss.canEntityBeSeen(pilot)) return false;
        strike(now);
        return false;
    }

    /** Let the workers finish their own chorus. Only the current queen or king's living retinue is eligible. */
    private boolean clearEscort(long now) {
        EntitySilentKing king = boss instanceof EntitySilentKing k ? k : null;
        int remaining = king == null ? ((EntityOldEcho) boss).hiveVoiceMask() : king.getGuardCount();
        if (phase == 4 && !row.containsKey("shield")) {
            if (king == null && scene.skill() == HiveClock.CHORUS) row.putIfAbsent("chorusAt", now);
            if (remaining == 0) return false;
            require(
                king == null ? remaining >= HiveClock.THRESHOLD : remaining == RoyalTechniques.SEATS,
                "Thin shield");
            float before = boss.getHealth();
            require(
                !boss.attackEntityFrom(DamageSource.causePlayerDamage(pilot), 10) && boss.getHealth() == before,
                "Shield admitted a player hit");
            row.put("shield", remaining);
            row.put("shieldAt", now);
        }
        int count = 0;
        boolean pending = false;
        for (Object raw : new ArrayList<>(world.loadedEntityList)) {
            if (!(raw instanceof EntityEncounterBase mob) || mob == boss || !mob.isEntityAlive()) continue;
            if (king != null ? !(mob instanceof EntityResidualOathguard g && g.isKingSummon(king.getUniqueID()))
                : !(mob instanceof EntityOldEcho child && child.isSummonedEcho())) continue;
            if (mob.battleOwner() != boss) continue;
            if (count++ == 8) {
                pending = true;
                break;
            }
            if (phase == 4 && !row.containsKey("transferBlocked")
                && !(mob instanceof EntityResidualOathguard g && g.isKingSummonDormant())) {
                // Same call used by transfer items. The summon must remain targetable in this arena.
                double x = mob.posX, y = mob.posY, z = mob.posZ;
                mob.setLocationAndAngles(x + 2048, y, z, mob.rotationYaw, mob.rotationPitch);
                require(
                    mob.posX == x && mob.posY == y && mob.posZ == z && mob.battleOwner() == boss,
                    "Escaped shield bearer");
                row.put("transferBlocked", now);
            }
            mob.attackEntityFrom(DamageSource.causePlayerDamage(pilot), mob.getMaxHealth() * 8);
            if (!mob.isEntityAlive()) kills++;
            else pending = true;
        }
        journey.put("kills", kills);
        if (pending || phase < 4) return !pending;
        return king == null ? ((EntityOldEcho) boss).hiveVoiceMask() == 0 : king.getGuardCount() == 0;
    }

    private void strike(long now) {
        Item relic = switch (scene.arena) {
            case KING -> LoreRegistry.kingCrown()
                .getItem();
            case TRIBUNAL -> LoreRegistry.heterogeneousCore;
            case CAUSAL_OBSERVER -> LoreRegistry.causalFragment;
            default -> LoreRegistry.RELICS.get(LoreSources.bossRelic(((EntityOldEcho) boss).getKind()));
        };
        int initial = phase == 4 ? items(relic) : 0;
        float before = boss.getHealth();
        require(boss.attackEntityFrom(DamageSource.causePlayerDamage(pilot), 1_000_000F), "Player hit rejected");
        row.put("hpBefore", before);
        row.put("hpAfter", boss.getHealth());
        row.put("hitAt", hitAt = now);
        require(
            boss.getHealth() == BossVitality.floor(phase, scene.arena.max) && before > boss.getHealth(),
            "Did not stop on phase floor: " + row);
        if (phase < 4) {
            require(lock() == BossVitality.SHIFT_TICKS && scene.phase() == phase + 1, "Missing phase lock");
            return;
        }
        row.put("shiftTicks", 0);
        require(
            !boss.isEntityAlive() && scene.skill() == 0
                && boss.getEncounterState()
                    == (boss instanceof EntitySilentKing ? EntitySilentKing.DEFEATED : EntityOldEcho.DYING),
            "Death was not accepted");
        int drops = items(relic) - initial;
        journey.put("kills", kills);
        journey.put("relic", Item.itemRegistry.getNameForObject(relic));
        journey.put("drops", drops);
        journey.put("deathTicks", boss.getDeathAnimationDuration());
        require(drops == 1, "Expected one native boss relic: " + journey);
        victory();
    }

    /** Include direct-to-inventory delivery, comparing only the synchronous death event. */
    private int items(Item relic) {
        int n = 0;
        for (Object raw : world.loadedEntityList) if (raw instanceof EntityItem e && !e.isDead
            && e.getEntityItem()
                .getItem() == relic)
            n += e.getEntityItem().stackSize;
        for (EntityPlayerMP p : new EntityPlayerMP[] { pilot, watch }) for (ItemStack stack : p.inventory.mainInventory)
            if (stack != null && stack.getItem() == relic) n += stack.stackSize;
        return n;
    }

    private void victory() {
        String site = scene.site.owner();
        if (boss instanceof EntitySilentKing) {
            require(
                ForgottenLakeEncounterData.get(world)
                    .kingDead(site) && LoreRegistry.kingChapterUnlocked(pilot),
                "King ledger or chapter missing");
        } else {
            RemasterData data = RemasterData.get(world);
            if (!scene.arena.archive()) {
                require(data.flag(site, "boss-dead:" + scene.arena.code), "Industrial site not cleared");
            } else {
                FictionTimeline timeline = FictionTimeline.get(world);
                NBTTagCompound record = timeline.sites.get(site);
                require(
                    !timeline.fighting() && timeline.worldCompleted()
                        && FictionTimeline.arenaSpawn(world) == null
                        && record != null
                        && record.getBoolean("complete")
                        && data.flag(site, "pedestalsReleased"),
                    "Archive still confined");
                for (EntityPlayerMP p : new EntityPlayerMP[] { pilot, watch }) require(
                    !p.getEntityData()
                        .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
                        .hasKey("gtsr.fictionBattle"),
                    "Archive participant still bound");
                if (scene.observer()) require(
                    record.getBoolean("normalVictory") && data.flag(site, RemasterData.OBSERVER_VICTORY)
                        && data.flag(site, "courtInvitation"),
                    "Ordinary observer victory missing");
            }
        }
        String achievement = "defeat." + scene.arena.code;
        require(
            pilot.func_147099_x()
                .hasAchievementUnlocked(ProsperityAchievements.ACHIEVEMENTS.get(achievement)),
            "Missing killer achievement " + achievement);
        journey.put("achievement", achievement);
        journey.put("ledger", true);
    }
}
