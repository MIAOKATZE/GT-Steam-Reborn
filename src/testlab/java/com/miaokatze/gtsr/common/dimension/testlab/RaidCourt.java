// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.CenterGraphTcpFixture.require;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabCommand.transfer;

import java.util.ArrayList;
import java.util.Map;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoWorldEvents;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntityUnsealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.config.Config;

/** Dedicated scratch world only. Natural layout and guard ledger, assisted attacks and an independent camera player. */
final class RaidCourt {

    private WorldServer world;
    private int x, z, y, height, phaseStart;
    private String owner;
    private ForgottenLakeEncounterData data;
    private EntitySilentKing king;
    private EntityPlayerMP previousWatch;
    private ItemStack watchSlot;
    private final InventoryBasic collected = new InventoryBasic("Treasury", true, 9 * 54);
    private final int[] tiers = new int[9], stacks = new int[9];
    private int opened, collectedSlots;

    void begin(int step, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report) {
        phaseStart = -1;
        if (step == 70) {
            int dim = Config.prosperityDimId;
            if (DimensionManager.getWorld(dim) == null) DimensionManager.initDimension(dim);
            world = DimensionManager.getWorld(dim);
            int[] lake = new int[2];
            require(GTSRVoronoiRiverField.nearestActiveLakeCenter(world.getSeed(), 0, 0, lake), "No live lake");
            x = lake[0];
            z = lake[1];
            int[] dims = ForgottenLakeEncounterStructure.encounterDimensions(world, x, z);
            y = dims[0];
            height = dims[1];
            data = ForgottenLakeEncounterData.get(world);
            owner = ForgottenLakeEncounterStructure.encounterId(world, x, z);
            report.put("anchor", new int[] { x, y, z, height });
            report.put(
                "assist",
                RaidSync.TREE_FOCUS
                    ? "resistance, Watch night vision, staged views, king mission, accelerated hits, inventory transfer"
                    : "resistance, night vision, observer stations, accelerated player hits, inventory transfer");
            int start = (x - (RaidSync.TREE_FOCUS ? 12 : 102)) >> 4;
            int end = RaidSync.TREE_FOCUS ? x >> 4 : start;
            for (int cx = start - 1; cx <= end + 1; cx++)
                for (int b = -1; b <= 1; b++) RaidServer.load(world, cx, (z >> 4) + b);
            if (RaidSync.TREE_FOCUS) {
                transfer(pilot, world, x - 11.5, y + 21, z + .5, -90, -34);
                transfer(watch, world, x - 11.5, y + 21, z + 2.5, 94, 22);
            } else {
                transfer(pilot, world, x - 101.5, 68, z + .5, -90, -12);
                transfer(watch, world, x - 99.5, 68, z + 2.5, -86, -16);
            }
            for (EntityPlayerMP actor : new EntityPlayerMP[] { pilot, watch }) {
                actor.addPotionEffect(new PotionEffect(Potion.resistance.id, 30000, 4, true));
                if (!RaidSync.TREE_FOCUS || actor == watch)
                    actor.addPotionEffect(new PotionEffect(Potion.nightVision.id, 30000, 0, true));
            }
        } else if (step >= 73 && step <= 80) {
            int room = step - 73;
            if (room == 2 || room == 3 || room == 6 || room == 7) {
                // Sight down the aisle between the hoist posts and standards, clear of the player's side approach.
                int[] p = ForgottenLakeEncounterStructure.platform(x, z, y, height, room);
                double angle = room * Math.PI / 4;
                int offset = room == 7 ? 6 : 7;
                int px = p[0] - (int) Math.round(offset * Math.cos(angle));
                int pz = p[2] - (int) Math.round(offset * Math.sin(angle));
                transfer(watch, world, px + .5, p[1] + 1.1, pz + .5, -90 + room * 45, 3);
            } else {
                int[] p = ForgottenLakeEncounterStructure.platformEntrance(x, z, y, height, room);
                if (step == 73) p[2] -= 2;
                transfer(watch, world, p[0] + .5, p[1] + .1, p[2] + .5, -60 + room * 45, 4);
            }
        } else if (step == RaidSync.TREE_RETURN) {
            // Separate from the continuous ascent. Only the starting stations are staged here.
            transfer(pilot, world, x - 44.5, y + 6, z - 1.5, 180, 3);
            transfer(watch, world, x - 44.5, y + 6, z + 2.5, 0, 3);
        } else if (step == RaidSync.TREE_REJOIN) {
            previousWatch = watch;
        } else if (step == RaidSync.TREE_REVISIT) {
            // Resolve the current destination before transferring the respawned player from the overworld.
            int dim = Config.prosperityDimId;
            if (DimensionManager.getWorld(dim) == null) DimensionManager.initDimension(dim);
            world = DimensionManager.getWorld(dim);
            for (int cx = (x - 8) >> 4; cx <= (x + 34) >> 4; cx++)
                for (int cz = (z - 8) >> 4; cz <= (z + 8) >> 4; cz++) RaidServer.load(world, cx, cz);
            int pitch = RaidSync.TREE_FOCUS ? 5 : 12;
            transfer(pilot, world, x + 15.5, y + height + 4, z - 2.5, -78, pitch);
            transfer(watch, world, x + 15.5, y + height + 4, z + 3.5, -102, pitch);
        } else if (step == 81) {
            // Exercise the real night-spawn pass as the second player waits on the upper deck.
            DimensionManager.getWorld(0)
                .setWorldTime(13200);
            if (world.getWorldTime() != 13200) world.setWorldTime(13200);
            report.put("nightStart", world.getWorldTime());
            if (RaidSync.TREE_FOCUS) {
                // Unlock only the natural encounter. The walk from the west must trigger the awakening.
                for (Object actor : world.loadedEntityList)
                    if (actor instanceof EntitySilentKing k && k.isEntityAlive() && owner.equals(k.getEncounterId())) {
                        require(king == null, "Duplicate king at focus station");
                        king = k;
                    }
                require(
                    king != null && king.getEncounterState() == EntitySilentKing.DORMANT && !data.kingReady(owner),
                    "Expected the naturally generated dormant king");
                data.completeKingMission(owner);
                TileEntitySealedChest.refresh(world, owner);
                require(data.kingReady(owner) && data.remaining(owner) == 32, "Mission changed the guard ledger");
                report.put("missionBossReady", true);
                report.put("remaining", data.remaining(owner));
                transfer(pilot, world, x - 30.5, y + height + 3, z + .5, -90, -7);
            }
            transfer(watch, world, x - 43.5, y + height + 3, z + 2.5, -88, -8);
        } else if (step >= 82 && step <= 86) {
            // Recenter between spells so a knockback cannot push an actor into the next wave's spawn.
            // Keep the western approach in the main view. Check a flank in P2 and a column at the back in P4.
            int deck = y + height + 3;
            if (step == 83) transfer(watch, world, x - 4.5, deck, z - 21.5, -13, -9);
            else if (step == 85) transfer(watch, world, x - 9.5, deck, z + 28.5, -160, -7);
            else transfer(watch, world, x - 15.5, deck, z + 6.5, -110, -11);
            if (step == 83 || step == 85) {
                require(
                    world.getCollidingBoundingBoxes(watch, watch.boundingBox)
                        .isEmpty() && watch.canEntityBeSeen(king),
                    "Blocked lateral cast view");
                report.put("view", step == 83 ? "north" : "south-column");
            }
            if (step == 82) return;
            // One view through an unloaded T20 on the third cast. Restore the watcher's own stack before P4.
            if (step == 84) {
                watchSlot = watch.inventory.getStackInSlot(8);
                watch.inventory.setInventorySlotContents(8, new ItemStack(PortableWeapons.weapons[WeaponKind.T20.id]));
                watch.inventoryContainer.detectAndSendChanges();
            } else if (step == 85) {
                require(
                    PortableWeapons.kind(watch.inventory.getStackInSlot(8)) == WeaponKind.T20 && watch.getEntityData()
                        .getInteger("gtsr.weaponShotSerial") == 0,
                    "Weapon changed or fired during the court sight check");
                watch.inventory.setInventorySlotContents(8, watchSlot);
                watch.inventoryContainer.detectAndSendChanges();
                watchSlot = null;
            }
            transfer(pilot, world, x - 17.5, y + height + 3, z - 2.5, -80, -11);
            EntityPlayerMP striker = step % 2 == 0 ? watch : pilot;
            double yaw = Math.toRadians(king.getHomeYaw());
            double dot = -Math.sin(yaw) * (striker.posX - king.posX) + Math.cos(yaw) * (striker.posZ - king.posZ);
            report.put("striker", striker.getCommandSenderName());
            report.put("front", dot >= 0);
            require(dot >= 0 && king.canEntityBeSeen(striker), "Strike outside the king's front");
            if (step == 86) {
                require(!world.isAirBlock(x + 9, y + height + 3, z), "Vault open before king death");
                require(
                    !LoreRegistry.kingChapterUnlocked(pilot) && !LoreRegistry.kingChapterUnlocked(watch),
                    "Stale participation credit");
            }
            require(king.attackEntityFrom(DamageSource.causePlayerDamage(striker), 1000000), "Phase hit rejected");
            if (step == 86) {
                require(data.kingDead(owner) && !king.isEntityAlive(), "Second player did not kill king");
                require(
                    LoreRegistry.kingChapterUnlocked(pilot) && LoreRegistry.kingChapterUnlocked(watch),
                    "Missing participation credit");
                report.put("credited", 2);
            }
        }
    }

    boolean tick(int step, int ticks, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report) {
        if (step == RaidSync.TREE_REJOIN && watch == previousWatch) return false;
        require(!pilot.capabilities.isFlying && !watch.capabilities.isFlying, "Flight inside the tree");
        require(pilot.isEntityAlive() && watch.isEntityAlive(), "Actor died in assisted run");
        if (RaidSync.TREE_FOCUS) require(
            !pilot.isPotionActive(Potion.nightVision) && watch.isPotionActive(Potion.nightVision),
            "Expected only Watch to have night vision");
        if (step == 70) {
            report.put("layout", data.layoutVersion(owner));
            if (RaidSync.TREE_FOCUS && (!watch.onGround || !data.created(owner, "king"))) return false;
            return data.layoutVersion(owner) == 4 && data.remaining(owner) == 32 && pilot.onGround;
        }
        if (step < 73) return pilot.posX >= x + (step == 71 ? -44 : 91);
        if (step <= 80) {
            int room = step - 73;
            int[] p = ForgottenLakeEncounterStructure.platform(x, z, y, height, room);
            // The observer loads each room before the walker. Never clear a room from the approach bridge.
            double distance = Math.hypot(pilot.posX - p[0] - .5, pilot.posZ - p[2] - .5);
            if (distance > 10 || Math.abs(pilot.posY - p[1] - 1) > 2) return false;
            if (!report.containsKey("entryRadius")) {
                require(!data.platformCleared(owner, room), "Barracks cleared before entry");
                report.put("entryRadius", distance);
                report.put("arrivedAt", ticks);
            }
            if (!data.platformCleared(owner, room) && ticks % 10 == 0)
                for (Object a : new ArrayList<>(world.loadedEntityList))
                    if (a instanceof EntityResidualOathguard g && g.isEntityAlive()
                        && owner.equals(g.getEncounterId())
                        && g.getPlatformId() == room
                        && g.attackEntityFrom(DamageSource.causePlayerDamage(pilot), 100000F)) break;
            report.put("remaining", data.remaining(owner));
            report.put("cleared", data.platformCleared(owner, room));
            return data.platformCleared(owner, room);
        }
        if (step >= 82 && step <= 86 && ticks % 20 == 0) {
            require(
                EchoWorldEvents.nightEligible(true, world.isDaytime(), world.getWorldTime(), true),
                "Missed night coverage in royal court");
            require(!pilot.isBurning() && !watch.isBurning(), "Interference from an incendiary patrol");
            for (Object actor : world.loadedEntityList) {
                if (actor instanceof EntityOldEcho echo && echo.isNightSpawn() && echo.isEntityAlive()) {
                    require(
                        !ForgottenLakeEncounterData.excludesNightSpawn(
                            world,
                            (int) Math.floor(echo.posX),
                            (int) Math.floor(echo.posY),
                            (int) Math.floor(echo.posZ)),
                        "Night patrol on the royal deck");
                }
            }
            report.put("nightChecks", ticks / 20);
        }
        if (step == 81) {
            if (RaidSync.TREE_FOCUS) return king.isEntityAlive() && !king.awaitingChallenge()
                && pilot.posX < x
                && pilot.getDistanceSqToEntity(king) < 24 * 24
                && pilot.canEntityBeSeen(king);
            require(data.allGuardsDead(owner), "Uncleared barracks");
            for (Object a : world.loadedEntityList)
                if (a instanceof EntitySilentKing k && owner.equals(k.getEncounterId())) king = k;
            return king != null && pilot.posX < x && pilot.getDistanceSqToEntity(king) < 24 * 24;
        }
        if (step == 86) return treasury(ticks, pilot, watch, report);
        if (step == RaidSync.TREE_RETURN) {
            int[] target = ForgottenLakeEncounterStructure.platform(x, z, y, height, 7);
            if (!landed(pilot, target) || !landed(watch, target)) return false;
            require(!pilot.boundingBox.intersectsWith(watch.boundingBox), "Return arrivals overlap");
            require(data.remaining(owner) == 0 && data.kingDead(owner), "Lamp changed encounter state");
            report.put("room", 8);
            return true;
        }
        if (step == RaidSync.TREE_REJOIN) {
            require(
                previousWatch.getUniqueID()
                    .equals(watch.getUniqueID()),
                "Watch identity changed on rejoin");
            if (watch.worldObj != world || !landed(watch, ForgottenLakeEncounterStructure.platform(x, z, y, height, 7)))
                return false;
            checkSettlement(pilot, watch);
            report.put("rejoined", true);
            return true;
        }
        if (step == RaidSync.TREE_REVISIT) {
            if (ticks < 20 || !RaidSync.both()) return false;
            int feet = y + height + 4;
            if (!pilot.onGround || !watch.onGround
                || pilot.getDistanceSq(x + 15.5, feet, z - 2.5) > .25
                || watch.getDistanceSq(x + 15.5, feet, z + 3.5) > .25) return false;
            checkSettlement(pilot, watch);
            checkVault(pilot, watch, report);
            return true;
        }
        int phase = step - 81;
        if (king.getEncounterState() != 2 || king.getCombatPhase() != phase) return false;
        if (king.getGuardCount() > 0 && ticks % 10 == 0) {
            for (Object actor : new ArrayList<>(world.loadedEntityList)) {
                if (actor instanceof EntityResidualOathguard g && g.isKingSummon(king.getUniqueID())
                    && g.isEntityAlive()
                    && !g.isKingSummonDormant()
                    && g.attackEntityFrom(DamageSource.causePlayerDamage(pilot), 100000F)) break;
            }
        }
        if (king.getSkillId() > 0 && phaseStart < 0) {
            phaseStart = ticks;
            report.put("skill", king.getSkillId());
            report.put("phase", phase);
            report.put("layers", BossVitality.layers(king.getHealth(), BossVitality.LAYER));
            report.put("enraged", king.isEnraged());
        }
        return phaseStart >= 0 && ticks - phaseStart > 120 && !king.isEntityInvulnerable();
    }

    void recordLight(int step, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report) {
        if (step != 70 && step != 81 && step != RaidSync.TREE_REVISIT) return;
        int light = Math.min(footLight(pilot), footLight(watch));
        report.put("blockLight", light);
        report.put("skylightSubtracted", world.skylightSubtracted);
        report.put("worldTime", world.getWorldTime());
        if (step == RaidSync.TREE_REVISIT) require(light >= 9, "Dark treasury landing " + light);
    }

    private int footLight(EntityPlayerMP actor) {
        int px = (int) Math.floor(actor.posX), py = (int) Math.floor(actor.boundingBox.minY + 1e-4),
            pz = (int) Math.floor(actor.posZ);
        require(actor.worldObj == world && world.blockExists(px, py, pz), "Unloaded light sample");
        return world.getSavedLightValue(EnumSkyBlock.Block, px, py, pz);
    }

    private static boolean landed(EntityPlayerMP player, int[] p) {
        return player.onGround && Math.abs(player.posX - p[0] - .5) <= 2.01
            && Math.abs(player.posZ - p[2] - .5) <= 2.01
            && Math.abs(player.posY - p[1] - 1) < .01;
    }

    private void checkSettlement(EntityPlayerMP pilot, EntityPlayerMP watch) {
        require(pilot.worldObj == world && watch.worldObj == world, "Actors outside the royal court dimension");
        data = ForgottenLakeEncounterData.get(world);
        require(
            data.layoutVersion(owner) == 4
                && (RaidSync.TREE_FOCUS ? data.remaining(owner) == 32 : data.allGuardsDead(owner))
                && data.created(owner, "king")
                && data.kingDead(owner)
                && !data.kingReady(owner),
            "Court progress rolled back");
        require(
            LoreRegistry.kingChapterUnlocked(pilot) && LoreRegistry.kingChapterUnlocked(watch),
            "Lost participation credit");
    }

    private void checkVault(EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report) {
        require(opened == tiers.length, "Treasury not collected before revisit");
        for (int dz = -2; dz <= 2; dz++) for (int dy = 3; dy <= 7; dy++) require(
            world.blockExists(x + 9, y + height + dy, z + dz) && world.isAirBlock(x + 9, y + height + dy, z + dz),
            "Vault gate missing or resealed");
        for (int i = 0; i < tiers.length; i++) {
            int[] c = ForgottenLakeEncounterStructure.throneChestPosition(x, z, y, height, i);
            var tile = world.getTileEntity(c[0], c[1], c[2]);
            require(
                data.created(owner, "throneChest" + i)
                    && world.getBlock(c[0], c[1], c[2]) == ForgottenLakeEncounterRegistry.unsealedChest
                    && tile instanceof TileEntityUnsealedChest box
                    && !box.isInvalid()
                    && box.getRewardTier() == tiers[i]
                    && !box.canBeginReward(),
                "Treasury claim reset " + i);
            TileEntityUnsealedChest chest = (TileEntityUnsealedChest) tile;
            for (int slot = 0; slot < chest.getSizeInventory(); slot++)
                require(chest.getStackInSlot(slot) == null, "Refilled treasury chest " + i);
        }
        // The original drop can be on the throne floor or in either survivor's retained inventory.
        var crown = LoreRegistry.kingCrown()
            .getItem();
        int crowns = 0;
        for (Object actor : world.loadedEntityList) {
            if (actor instanceof EntitySilentKing boss) require(!boss.isEntityAlive(), "King respawned");
            if (actor instanceof EntityItem drop && !drop.isDead
                && drop.getEntityItem()
                    .getItem() == crown)
                crowns += drop.getEntityItem().stackSize;
        }
        for (EntityPlayerMP actor : new EntityPlayerMP[] { pilot, watch }) {
            for (int slot = 0; slot < actor.inventory.getSizeInventory(); slot++) {
                ItemStack stack = actor.inventory.getStackInSlot(slot);
                if (stack != null && stack.getItem() == crown) crowns += stack.stackSize;
            }
        }
        require(crowns == 1, "Expected one crown after respawn, found " + crowns);
        report.put("crowns", crowns);
        report.put("emptyVault", tiers.length);
        report.put("credited", 2);
    }

    private boolean treasury(int ticks, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report) {
        if (ticks < 40) return false;
        if (ticks == 40) {
            int crowns = 0;
            for (Object o : world.loadedEntityList) if (o instanceof EntityItem item && !item.isDead
                && item.getEntityItem()
                    .getItem()
                    == LoreRegistry.kingCrown()
                        .getItem())
                crowns += item.getEntityItem().stackSize;
            require(crowns == 1, "Expected one crown, found " + crowns);
            report.put("crowns", crowns);
            for (int dz = -2; dz <= 2; dz++) for (int dy = 3; dy <= 7; dy++)
                require(world.isAirBlock(x + 9, y + height + dy, z + dz), "Vault gate obstructed");
            report.put("gate", true);
            for (int i = 0; i < tiers.length; i++) {
                int[] c = ForgottenLakeEncounterStructure.throneChestPosition(x, z, y, height, i);
                var tile = world.getTileEntity(c[0], c[1], c[2]);
                require(
                    tile instanceof TileEntitySealedChest box && box.isSealReady() && box.getOpeningTicks() < 0,
                    "Missing intact treasury seal " + i);
                tiers[i] = ((TileEntitySealedChest) tile).getTier();
            }
            report.put("tiers", tiers);
            visit(watch);
        }
        if (opened < tiers.length) {
            int[] c = ForgottenLakeEncounterStructure.throneChestPosition(x, z, y, height, opened);
            if (!(world.getTileEntity(c[0], c[1], c[2]) instanceof TileEntityUnsealedChest chest)) return false;
            require(chest.isUseableByPlayer(watch) && chest.getRewardTier() == tiers[opened], "Wrong treasury reward");
            // Extract through IInventory after the client's normal right click and the full opening animation.
            for (int i = 0; i < chest.getSizeInventory(); i++) {
                ItemStack stack = chest.decrStackSize(i, Integer.MAX_VALUE);
                if (stack == null) continue;
                require(stack.stackSize > 0 && chest.getStackInSlot(i) == null, "Invalid treasury stack");
                collected.setInventorySlotContents(collectedSlots++, stack);
                stacks[opened]++;
            }
            require(stacks[opened] > 0 && !chest.canBeginReward(), "Empty or repeatable reward " + opened);
            report.put("stacks", stacks);
            report.put("unsealed", ++opened);
            if (opened < tiers.length) visit(watch);
        }
        return opened == tiers.length && pilot.posX > x + 11;
    }

    private void visit(EntityPlayerMP watch) {
        int[] c = ForgottenLakeEncounterStructure.throneChestPosition(x, z, y, height, opened);
        transfer(watch, world, c[0] - 2.5, c[1], c[2] + .5, -90, 24);
    }
}
