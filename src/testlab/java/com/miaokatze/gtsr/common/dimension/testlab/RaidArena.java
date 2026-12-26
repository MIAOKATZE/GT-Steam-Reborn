// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.CenterGraphTcpFixture.require;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabCommand.transfer;

import java.util.List;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.world.WorldServer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossReadout;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterProgress;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.BranchBeeSpawner;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.ExpandedPlaza;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterBlocks;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterPlanner;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterWorldgen;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.IslandMegaTree;

/** Visit naturally planned sites. Only the mission shortcut and the magnitude of one player hit are accelerated. */
final class RaidArena {

    static final int LAST = 64;

    enum Stage {

        DORMANT,
        REVIVING,
        CAST,
        SHIFT,
        EXIT;

        static Stage at(int step) {
            return values()[(step - 50) % 5];
        }
    }

    enum Arena {

        FOUNDRY(SceneBossSignal.FOUNDRY, "dc-02", BossVitality.FOUNDRY, "fallen_foundry"),
        HIVE(SceneBossSignal.HIVE, "dc-08", BossVitality.HIVE, "subsided_factory"),
        KING(SceneBossSignal.KING, "dc-10", BossVitality.KING, "forgotten_lake_court"),
        CAUSAL_OBSERVER(SceneBossSignal.CAUSAL_OBSERVER, "do-02", BossVitality.CAUSAL_OBSERVER,
            "fiction_expansion_project"),
        TRIBUNAL(SceneBossSignal.COURT, "do-01", BossVitality.COURT, "fiction_expansion_project");

        final int kind, max;
        final String code, prefab;

        Arena(int kind, String code, int max, String prefab) {
            this.kind = kind;
            this.code = code;
            this.max = max;
            this.prefab = prefab;
        }

        boolean archive() {
            return this == CAUSAL_OBSERVER || this == TRIBUNAL;
        }

        static Arena at(int step) {
            return values()[(step - 50) / 5];
        }
    }

    private WorldServer world;
    private Arena arena;
    private RemasterPlanner.NearestSearch search;
    private RemasterSite site;
    private String owner;
    private int x, y, z, loaded, entity;
    private boolean entered, observed;

    void begin(int step, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report) {
        arena = Arena.at(step);
        Stage stage = Stage.at(step);
        report.put("stage", arena.name() + "_" + stage.name());
        observed = false;
        switch (stage) {
            case DORMANT -> locate((WorldServer) pilot.worldObj, arena);
            case REVIVING -> report.put("mission", RemasterRuntime.completeBossMission(pilot));
            case SHIFT -> {
                EntityEncounterBase boss = (EntityEncounterBase) world.getEntityByID(entity);
                require(boss != null && boss.getHealth() == arena.max, "Missing full-health boss");
                require(
                    boss.attackEntityFrom(DamageSource.causePlayerDamage(pilot), 1_000_000F),
                    "Player hit rejected");
                require(boss.getHealth() == BossVitality.floor(1, arena.max), "Phase II floor missed");
                report.put("hitBy", pilot.getCommandSenderName());
            }
            case EXIT -> {
                // Stay in the same dimension so a world reset cannot mask a stale scene or skip the fade.
                int px = arena == Arena.KING ? x - 64 : x;
                RaidServer.pad(world, px, 250, z);
                transfer(pilot, world, px - .5, 251, z + .5, -90, 30);
                transfer(watch, world, px + 1.5, 251, z + .5, -90, 30);
            }
            default -> {}
        }
    }

    void locate(WorldServer level, Arena type) {
        world = level;
        arena = type;
        entered = false;
        loaded = 0;
        site = null;
        owner = null;
        entity = -1;
        if (arena == Arena.KING) {
            int[] lake = new int[2];
            require(GTSRVoronoiRiverField.nearestActiveLakeCenter(world.getSeed(), 0, 0, lake), "No live lake");
            x = lake[0];
            z = lake[1];
            int[] dims = ForgottenLakeEncounterStructure.encounterDimensions(world, x, z);
            y = ForgottenLakeEncounterStructure.throne(x, z, dims[0], dims[1])[1];
            owner = ForgottenLakeEncounterStructure.encounterId(world, x, z);
        } else search = RemasterPlanner.beginNearest(
            world.getSeed(),
            arena.prefab,
            0,
            0,
            16,
            candidate -> RemasterWorldgen.allowed(world, candidate));
    }

    String owner() {
        return owner;
    }

    RemasterSite project() {
        require(arena.archive() && site != null, "Missing project plaza");
        return site;
    }

    int[] anchor() {
        return new int[] { x, y, z };
    }

    boolean prepare(Map<String, Object> report) {
        if (owner == null) {
            long start = System.nanoTime();
            while (!search.done() && System.nanoTime() - start < 4_000_000L) search.step();
            if (!search.done()) return false;
            site = search.result();
            require(site != null, "No planned " + arena.prefab);
            Iterable<? extends JsonElement> nodes = arena.archive() ? RemasterRuntime.nodes(site)
                : RemasterRuntime.array(site.plan().metadata, "spawns");
            for (JsonElement element : nodes) {
                JsonObject spawn = element.getAsJsonObject();
                boolean match = arena.archive() ? "core-story-reading".equals(RemasterRuntime.string(spawn, "id", ""))
                    : "boss".equals(RemasterRuntime.string(spawn, "role", ""))
                        && arena.code.equals(RemasterRuntime.string(spawn, "code", ""));
                if (!match) continue;
                int[] pos = RemasterRuntime.nodePosition(world, site, spawn);
                x = pos[0];
                y = pos[1];
                z = pos[2];
                owner = site.id();
                break;
            }
            require(owner != null, "No authored spawn for " + arena.code);
        }
        // One chunk per tick. Loading neighbours lets vanilla population create the native court and its ledger.
        boolean wide = arena.archive() && site.planRevision == 2;
        int span = wide ? 7 : 5;
        if (loaded < span * span) {
            int cx = ((wide ? site.x + 78 : x) >> 4) + loaded % span - span / 2;
            int cz = ((wide ? site.z + 78 : z) >> 4) + loaded / span - span / 2;
            RaidServer.load(world, cx, cz);
            if (site != null) RemasterWorldgen.placeChunk(world, site, cx, cz);
            report.put("chunks", ++loaded);
            return false;
        }
        if (wide) {
            if (!ExpandedPlaza.verify(world, site)) {
                String detail = ExpandedPlaza.diagnose(world, site);
                report.put("expandedPlazaFailure", detail);
                throw new IllegalStateException("Incomplete expanded archive " + detail);
            }
            report.put("expandedPlaza", true);
        }
        if (site != null && !arena.archive()) RemasterWorldgen.completeBossChunk(world, site, x >> 4, z >> 4);
        report.put("anchor", anchor());
        return true;
    }

    private void enter(EntityPlayerMP player, int side) {
        player.addPotionEffect(new PotionEffect(Potion.resistance.id, 12000, 4, true));
        player.addPotionEffect(new PotionEffect(Potion.nightVision.id, 12000, 0, true));
        switch (arena) {
            case FOUNDRY -> transfer(player, world, x + .5 + side, y, z - 19.5, 3 * side, -14);
            case HIVE -> transfer(player, world, x + .5 + side, y, z + 22.5, 180 - 2.5F * side, -15);
            case KING -> transfer(player, world, x - 16.5, y + 1, z + .5 + side, -90 - 3 * side, -14);
        }
    }

    boolean inside(EntityPlayerMP p) {
        return site == null ? owner.equals(EncounterProgress.encounterAt(p))
            : RemasterRuntime.withinGeneratedSite(p, site);
    }

    boolean ready(int step, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report) {
        require(pilot.isEntityAlive() && watch.isEntityAlive(), "Lost a raid member");
        if (observed) return true;
        Stage stage = Stage.at(step);
        if (!entered) {
            if (!prepare(report)) return false;
            enter(pilot, -2);
            enter(watch, 2);
            entered = true;
            return false;
        }
        if (stage == Stage.EXIT) {
            if (inside(pilot) || inside(watch)) return false;
            if (arena == Arena.KING) inspectBranchCages(report);
            departed(report, entity);
            return observed = true;
        }
        if (!inside(pilot) || !inside(watch)) return false;
        int id, state, remaining, ticks;
        float health, max;
        if (site == null) {
            SceneBossSignal s = EncounterProgress.nativeScene(world, owner);
            id = s.entity;
            state = s.state;
            remaining = s.remaining;
            ticks = s.revivalTicks;
            health = s.health;
            max = s.maxHealth;
        } else {
            RemasterRuntime.BossStatus s = RemasterRuntime.bossStatus(world, owner);
            require(s != null && arena.code.equals(s.bossCode), "Missing site status");
            id = s.entityId;
            state = s.state;
            remaining = s.remainingSteps;
            ticks = s.revivalTicks;
            health = s.health;
            max = s.maxHealth;
        }
        if (entity < 0) entity = id;
        require(id >= 0 && entity == id && max == arena.max, "Lost arena owner " + owner);
        EntityEncounterBase boss = (EntityEncounterBase) world.getEntityByID(id);
        require(boss != null && owner.equals(boss.getEncounterId()), "Wrong arena body");
        return observed = read(
            report,
            arena,
            stage,
            boss,
            state,
            remaining,
            ticks,
            health,
            BossVitality.layers(health, BossVitality.LAYER),
            BossReadout.state(boss),
            skill(boss));
    }

    /** Sample at departure and again at the client barrier. Never request canopy chunks or wait for them. */
    void inspectBranchCages(Map<String, Object> report) {
        int[] dims = ForgottenLakeEncounterStructure.encounterDimensions(world, x, z);
        List<int[]> tips = IslandMegaTree.courtTips(
            world.getSeed(),
            x,
            z,
            dims[0],
            dims[1],
            ForgottenLakeEncounterData.get(world)
                .layoutVersion(owner) >= 4);
        ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(world);
        int inspected = (int) report.getOrDefault("branchBeeCageMask", 0);
        for (int i = 0; i < BranchBeeSpawner.COUNT; i++) {
            int[] tip = tips.get(i);
            int bx = tip[0] + 2, by = tip[1], bz = tip[2];
            if (!world.blockExists(bx, by, bz) || !world.getChunkFromBlockCoords(bx, bz).isTerrainPopulated) continue;
            require(
                data.created(owner, BranchBeeSpawner.NODE + i)
                    && world.getBlock(bx, by, bz) == RemasterBlocks.get(BranchBeeSpawner.BLOCK)
                    && world.getTileEntity(bx, by, bz) instanceof TileRemasterNode tile
                    && tile.isBeeSpawner(),
                "Missing branch bee cage " + i);
            inspected |= 1 << i;
        }
        report.putIfAbsent("branchBeeCagesAtExit", Integer.bitCount(inspected));
        report.put("branchBeeCageMask", inspected);
        report.put("branchBeeCagesInspected", Integer.bitCount(inspected));
    }

    static int skill(EntityEncounterBase boss) {
        return boss instanceof EntitySilentKing king ? king.getSkillId() : ((EntityOldEcho) boss).getSkillId();
    }

    static void departed(Map<String, Object> report, int entity) {
        report.put("departedEntity", entity);
        report.put("kind", "");
        report.put("kindId", 0);
        report.put("entity", -1);
        report.put("layers", 0);
        report.put("scene", false);
    }

    /** Compare each process's own authoritative or received reading to its independently tracked entity. */
    static boolean read(Map<String, Object> report, Arena arena, Stage stage, EntityEncounterBase boss, int state,
        int remaining, int ticks, float health, int layers, SceneBossSignal.State condition, int skill) {
        boolean king = boss instanceof EntitySilentKing;
        EntityOldEcho echo = king ? null : (EntityOldEcho) boss;
        if (king != (arena == Arena.KING) || !king && !arena.code.equals(echo.getKind().code)) return false;
        int phase = king ? ((EntitySilentKing) boss).getCombatPhase() : echo.getCombatPhase();
        report.put("kindId", arena.kind);
        report.put("kind", king ? arena.code : echo.getKind().code);
        report.put("site", boss.getEncounterId());
        report.put("entity", boss.getEntityId());
        report.put(
            "uuid",
            boss.getUniqueID()
                .toString());
        report.put("hp", health);
        report.put("max", boss.getMaxHealth());
        report.put("state", state);
        report.put("layers", layers);
        report.put("phase", state == 2 ? phase : 0);
        report.put("condition", condition.name());
        report.put("skill", skill);
        report.put("remaining", remaining);
        report.put("revivalTicks", ticks);
        if (boss.getMaxHealth() != arena.max
            || (king ? boss.getEncounterState() : echo.getIndustrialBossStage()) != state) return false;
        if (stage == Stage.DORMANT) return state == 0 && remaining > 0
            && health == 0
            && layers == 0
            && (arena != Arena.FOUNDRY || sealedVault(boss, report));
        if (stage == Stage.REVIVING) return state == 1 && ticks > 0 && health > 0 && health < arena.max && layers > 0;
        // The king's mission permits awakening while preserving the actual number of surviving platform guards.
        if (state != 2 || health != boss.getHealth()
            || !king && remaining != 0
            || condition != BossReadout.state(boss)
            || skill != skill(boss)
            || layers != BossVitality.layers(health, BossVitality.LAYER)) return false;
        if (stage == Stage.CAST) return phase == 1 && health == arena.max && skill > 0;
        return phase == 2 && health == BossVitality.floor(1, arena.max)
            && condition == SceneBossSignal.State.SHIFT
            && skill == 0;
    }

    private static boolean sealedVault(EntityEncounterBase boss, Map<String, Object> report) {
        // Authored foundry-core-reward, relative to the dormant body on both sides.
        int x = MathHelper.floor_double(boss.posX) - 4, y = (int) Math.round(boss.posY) + 1,
            z = MathHelper.floor_double(boss.posZ) - 31;
        if (!(boss.worldObj.getTileEntity(x, y, z) instanceof TileEntitySealedChest chest)) return false;
        report.put("vault", new int[] { x, y, z });
        report.put("sealKind", chest.getSealKind());
        report.put("sealReady", chest.isSealReady());
        report.put("tier", chest.getTier());
        return "boss".equals(chest.getSealKind()) && !chest.isSealReady() && chest.getTier() >= 4;
    }
}
