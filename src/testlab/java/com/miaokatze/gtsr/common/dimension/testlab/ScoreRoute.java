// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.RoyalFilmFixture.row;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabCommand.transfer;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.io.BufferedWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionCinematic;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterWorldgen;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode;
import com.miaokatze.gtsr.config.Config;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Server side of the private music route. Only the client can acknowledge elapsed mixer time. */
@SideOnly(Side.CLIENT)
final class ScoreRoute {

    enum Step {
        LOAD,
        ENTER,
        PLAY,
        MUTE,
        RESTORE,
        STAIRS,
        OUT,
        BACK,
        FADE,
        REENTER,
        DEFEAT,
        RELEASE,
        HOME,
        FINISH
    }

    private final Path save;
    private final BufferedWriter log;
    private final Map<String, Object> report;
    private final String[] route;
    private FilmStage scene;
    private WorldServer home, arena;
    private double homeX, homeY, homeZ;
    private int index, age, strikes, keyCount;
    private String plaza;
    private int[] stair;
    private Map<String, Object> visit;

    volatile Step step = Step.LOAD;
    volatile Step ready;
    volatile int keys;
    volatile String code;
    int startX;

    ScoreRoute(Path root, Path save, Map<String, Object> report, String[] route) throws Exception {
        this.save = save;
        this.report = report;
        this.route = route;
        code = route[0];
        log = Files.newBufferedWriter(root.resolve("score-server.tsv"), StandardOpenOption.CREATE_NEW);
        log.write(
            "wallMs\tcode\tstep\tage\tworld\towner\tinside\tconfined\tx\ty\tz\tground\tkeys\thp\tbossHP\tstrikes\tkeyCount\n");
    }

    private void next(Step action) throws Exception {
        log.flush();
        age = 0;
        ready = null;
        step = action;
        System.out.println("SCORE " + code + " " + action);
    }

    void close() throws Exception {
        log.close();
    }

    void tick(EntityPlayerMP actor) throws Exception {
        require(actor.isEntityAlive(), "Lost the sole listener");
        if (home == null) {
            home = (WorldServer) actor.worldObj;
            homeX = actor.posX;
            homeY = actor.posY;
            homeZ = actor.posZ;
            actor.addPotionEffect(new PotionEffect(Potion.resistance.id, 36000, 4, true));
        }
        if (step == Step.FINISH) return;
        if (step == Step.LOAD) {
            load(actor);
            return;
        }
        require(actor.worldObj == (step == Step.HOME ? home : arena), "Unexpected listener world");
        boolean present = actor.worldObj == arena && scene.site.inside(actor);
        boolean confined = actor.worldObj == arena && scene.arena.archive() && FictionTimeline.confined(arena);
        boolean live = scene.boss != null && scene.boss.isEntityAlive();
        log.write(
            row(
                System.currentTimeMillis(),
                code,
                step,
                ++age,
                actor.dimension,
                scene.site.owner(),
                present,
                confined,
                actor.posX,
                actor.posY,
                actor.posZ,
                actor.onGround,
                keys,
                actor.getHealth(),
                live ? scene.boss.getHealth() : -1,
                strikes,
                keyCount) + "\n");
        require(age < (step == Step.PLAY ? 5400 : step == Step.ENTER ? 1600 : 500), "Stalled at " + code + " " + step);
        if (live && step != Step.HOME) scene.idle();
        if (age % 100 == 0) log.flush();
        switch (step) {
            case ENTER -> {
                if (actor.capabilities.disableDamage || !present) return;
                if (scene.bind(arena, actor, visit)) {
                    if (scene.arena == RaidArena.Arena.KING) {
                        ForgottenLakeEncounterData.get(arena)
                            .completeKingMission(scene.site.owner());
                    }
                    next(Step.PLAY);
                }
            }
            case PLAY -> {
                if (ready == step) next(Step.MUTE);
            }
            case MUTE -> {
                if (ready == step) next(Step.RESTORE);
            }
            case RESTORE -> {
                if (ready != step) return;
                if (scene.arena.archive()) {
                    next(Step.DEFEAT);
                } else {
                    if (stairs(actor)) next(Step.STAIRS);
                    else {
                        visit.put("missingStairs", true);
                        leave(actor);
                    }
                }
            }
            case STAIRS, OUT, BACK, FADE, REENTER -> {
                if (ready != step && age < 210) return;
                if (age >= 210 || step == Step.REENTER) leave(actor);
                else next(switch (step) {
                    case STAIRS -> Step.OUT;
                    case OUT -> Step.BACK;
                    case BACK -> Step.FADE;
                    default -> Step.REENTER;
                });
            }
            case DEFEAT -> {
                if (!live && !confined) next(Step.RELEASE);
                else if (live) strike(actor, (EntityOldEcho) scene.boss);
            }
            case RELEASE -> {
                if (ready != step) return;
                if ("do-02".equals(code)) {
                    plaza = scene.site.owner();
                    advance();
                } else leave(actor);
            }
            case HOME -> {
                if (ready == step) advance();
            }
            default -> throw new IllegalStateException("Unexpected step " + step);
        }
    }

    private void advance() throws Exception {
        if (++index == route.length) {
            next(Step.FINISH);
            return;
        }
        scene = null;
        code = route[index];
        next(Step.LOAD);
    }

    private void load(EntityPlayerMP actor) throws Exception {
        if (scene == null) {
            int id = Config.prosperityDimId;
            if (DimensionManager.getWorld(id) == null) DimensionManager.initDimension(id);
            arena = DimensionManager.getWorld(id);
            require(
                arena != null && arena.getSaveHandler()
                    .getWorldDirectory()
                    .toPath()
                    .toRealPath()
                    .equals(save),
                "Arena outside owned save");
            scene = new FilmStage(code);
            scene.site.locate(arena, scene.arena);
            visit = new LinkedHashMap<>();
            report.put(code, visit);
            strikes = keyCount = 0;
        }
        if (!scene.site.prepare(visit)) return;
        visit.put("site", scene.site.owner());
        if (scene.tribunal()) {
            require(
                scene.site.owner()
                    .equals(plaza) && actor.worldObj == arena,
                "Lost the same plaza");
            invite(actor);
        }
        int[] a = scene.site.anchor();
        double x = a[0] + (scene.arena == RaidArena.Arena.KING ? -16.5 : .5);
        double z = a[2] + switch (scene.arena) {
            case KING -> .5;
            case HIVE -> 22.5;
            case FOUNDRY -> -19.5;
            default -> 12.5;
        };
        float yaw = scene.arena == RaidArena.Arena.KING ? -90 : scene.arena == RaidArena.Arena.FOUNDRY ? 0 : 180;
        if (actor.worldObj != arena) transfer(actor, arena, x + 10, a[1] + 1, z, yaw, -14);
        transfer(actor, arena, x, a[1] + 1, z, yaw, -14);
        next(Step.ENTER);
    }

    private void leave(EntityPlayerMP actor) throws Exception {
        transfer(actor, home, homeX, homeY, homeZ, 0, 0);
        if (stair != null) {
            for (int i = -4; i <= 12; i++) for (int k = -1; k <= 1; k++) {
                int x = startX + i, y = stair[1] + rise(i), z = stair[2] + k;
                if (arena.getBlock(x, y, z) == (ramp(i) ? Blocks.stone_brick_stairs : Blocks.stonebrick))
                    arena.setBlockToAir(x, y, z);
            }
            stair = null;
        }
        next(Step.HOME);
    }

    // Cross the actual upper bound instead of unloading the boss at the far edge of the structure.
    // Air only. Once placed at the foot, all four crossings use ordinary forward/back bindings.
    private boolean stairs(EntityPlayerMP actor) {
        int[] a = scene.site.anchor();
        int top = scene.arena == RaidArena.Arena.KING ? a[1] + 13
            : RemasterData.get(arena)
                .site(scene.site.owner())
                .maxY() + 2;
        if (top + 3 >= arena.getActualHeight()) return false;
        for (int dz = 0; dz <= 20; dz += 2) {
            for (int side : new int[] { -1, 1 }) for (int dx : new int[] { -6, -18, 3 }) {
                int x = a[0] + dx, z = a[2] + side * dz;
                if (!empty(x, top - 2, z)) continue;
                startX = x;
                stair = new int[] { x, top - 2, z };
                visit.put("stairs", stair);
                for (int i = -4; i <= 12; i++) for (int k = -1; k <= 1; k++) arena.setBlock(
                    x + i,
                    top - 2 + rise(i),
                    z + k,
                    ramp(i) ? Blocks.stone_brick_stairs : Blocks.stonebrick,
                    0,
                    2);
                transfer(actor, arena, x + .5, top - 1, z + .5, -90, 26);
                return true;
            }
        }
        return false;
    }

    private boolean empty(int x, int y, int z) {
        for (int i = -4; i <= 12; i++) for (int k = -1; k <= 1; k++) {
            for (int j = 0; j <= 3; j++) {
                int h = y + rise(i) + j;
                if (!arena.blockExists(x + i, h, z + k) || arena.getBlock(x + i, h, z + k) != Blocks.air) return false;
            }
        }
        return true;
    }

    private static boolean ramp(int i) {
        return i == 3 || i == 4;
    }

    private static int rise(int i) {
        return i <= 2 ? 0 : i == 3 ? 1 : 2;
    }

    private void strike(EntityPlayerMP actor, EntityOldEcho boss) {
        if (boss.awakening() || boss.getPhaseLockTicks() > 0 || boss.hurtResistantTime > 0) return;
        if (boss.getDistanceSqToEntity(actor) > 900 || !boss.canEntityBeSeen(actor)) {
            int[] c = scene.site.anchor();
            transfer(actor, arena, c[0] + .5, c[1] + 1, c[2] + 12.5, 180, -25);
        } else if (boss.attackEntityFrom(DamageSource.causePlayerDamage(actor), 8E7F)) strikes++;
    }

    private void invite(EntityPlayerMP actor) {
        RemasterSite site = scene.site.project();
        for (JsonObject node : RemasterRuntime.nodes(site)) {
            if (!"witness-0".equals(RemasterRuntime.string(node, "id", ""))) continue;
            int[] p = RemasterRuntime.nodePosition(arena, site, node);
            RaidServer.load(arena, p[0] >> 4, p[2] >> 4);
            RemasterWorldgen.placeChunk(arena, site, p[0] >> 4, p[2] >> 4);
            transfer(actor, arena, p[0] + .5, p[1] + 1, p[2] + .5, 0, 60);
            TileRemasterNode tile = (TileRemasterNode) arena.getTileEntity(p[0], p[1], p[2]);
            ItemStack key = new ItemStack(LoreRegistry.causalFragment);
            ItemStack old = actor.getHeldItem();
            try {
                actor.inventory.setInventorySlotContents(actor.inventory.currentItem, key);
                actor.inventoryContainer.detectAndSendChanges();
                require(
                    FictionCinematic.deposit(actor, tile, RemasterRuntime.node(tile)) && FictionTimeline.confined(arena)
                        && actor.getHeldItem() == key
                        && key.stackSize == 1,
                    "Plinth failed to begin the court or consumed the key");
                keyCount = key.stackSize;
            } finally {
                actor.inventory.setInventorySlotContents(actor.inventory.currentItem, old);
                actor.inventoryContainer.detectAndSendChanges();
            }
            return;
        }
        throw new IllegalStateException("No released plinth");
    }
}
