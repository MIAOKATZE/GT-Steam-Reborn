// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterAdmissionContracts;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterCatalog;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode;

/** Replay the captured V4 seed through native chunk completion. Only interactive tiles occupy the sparse world. */
public final class RoyalAdmissionContracts extends RemasterAdmissionContracts {

    private enum Pass {
        REJECT,
        FLOOD,
        RISE,
        REVISIT
    }

    private Pass pass;
    private int cx, cz, blocks, actors;
    private long seed;
    private List<Entity> proposals;
    private ForgottenLakeEncounterData ledger;
    private String owner;

    public static void verifyCourt() throws Exception {
        String previous = (String) EntityList.classToStringMapping.put(EntityOldEcho.class, "gtsr.OldEcho");
        try {
            JsonObject sample = RemasterCatalog.get("forgotten_lake_court", 0).metadata;
            allocate(RoyalAdmissionContracts.class).replay(sample);
        } finally {
            if (previous == null) EntityList.classToStringMapping.remove(EntityOldEcho.class);
            else EntityList.classToStringMapping.put(EntityOldEcho.class, previous);
        }
    }

    private void replay(JsonObject sample) throws Exception {
        seed = sample.get("worldSeed")
            .getAsLong();
        initWorld();
        proposals = new ArrayList<>();
        int ax = number(sample, "ax"), az = number(sample, "az"), height = number(sample, "trunkH");
        int base = number(sample.getAsJsonObject("captureProof"), "worldBaseY"), dy = base - number(sample, "y0");
        ledger = ForgottenLakeEncounterData.get(this);
        owner = ForgottenLakeEncounterStructure.encounterId(this, ax, az);
        int rooms = 0;
        for (JsonElement room : sample.getAsJsonArray("rooms")) {
            JsonObject r = room.getAsJsonObject();
            int index = number(r, "roomIndex");
            int[] p = ForgottenLakeEncounterStructure.platform(ax, az, base, height, index);
            check(
                p[0] == number(r, "x") + number(r, "w") / 2 && p[1] == number(r, "y") + dy
                    && p[2] == number(r, "z") + number(r, "d") / 2,
                "Court room center " + index);
            rooms |= 1 << index;
        }
        check(
            rooms == 255 && sample.getAsJsonArray("nodes")
                .size() == 84,
            "Incomplete native court sample");
        Map<TileEntitySealedChest, Integer> gates = new LinkedHashMap<>();
        for (Pass stage : Pass.values()) {
            pass = stage;
            blocks = actors = 0;
            loadedEntityList.clear();
            for (cx = (ax - 160) >> 4; cx <= (ax + 160) >> 4; cx++)
                for (cz = (az - 160) >> 4; cz <= (az + 160) >> 4; cz++)
                    ForgottenLakeEncounterStructure.initializeChunk(this, ax, az, base, height, cx, cz);
            reloadLedger();
            check(ledger.layoutVersion(owner) == 4, "Native court layout");
            for (JsonElement entry : sample.getAsJsonArray("nodes")) {
                JsonObject n = entry.getAsJsonObject();
                String key = n.get("id")
                    .getAsString();
                check(ledger.created(owner, key) == (pass != Pass.REJECT), pass + " " + key);
                if (pass == Pass.FLOOD) binding(n, key, dy, gates);
            }
            boolean bees = pass == Pass.RISE || pass == Pass.REVISIT;
            for (int i = 0; i < 50; i++)
                check(ledger.created(owner, "wildBee82:" + i) == bees, pass + " wildBee82:" + i);
            switch (stage) {
                case REJECT -> check(blocks == 51 && actors == 83 && proposals.size() == 50, "Court rejected writes");
                case FLOOD -> check(blocks == 51 && actors == 33 && gates.size() == 43, "Court blocked wildlife");
                case RISE -> {
                    check(blocks == 0 && actors == 50, "Court wildlife retry");
                    for (Entity bee : proposals) actorAt(bee.posX, bee.posY + 40, bee.posZ);
                }
                case REVISIT -> check(blocks == 0 && actors == 0, "Court repeated admission after ledger reload");
            }
        }
        // A distant cleared room opens its own seals without advancing the return route across a gap.
        clicks(gates, -2);
        for (int room : new int[] { 7, 0, 1, 2, 3, 4, 5, 6 }) {
            int guards = ledger.guardCount(owner, room);
            for (int i = 0; i < guards; i++) {
                ledger.guardDied(owner, ledger.guardIndex(owner, room, i));
                TileEntitySealedChest.refresh(this, owner);
                for (TileEntitySealedChest chest : gates.keySet()) if (chest.getPlatformId() == room) {
                    check(chest.remainingTargets() == guards - i - 1, "Stale guard count " + room);
                    check(chest.isSealReady() == (i == guards - 1), "Guard seal " + room);
                }
            }
            reloadLedger();
            check(ledger.lastClearedRoom(owner) == (room == 7 ? -1 : room == 6 ? 7 : room), "Return gap " + room);
            clicks(gates, room);
        }
        ledger.kingDied(owner);
        TileEntitySealedChest.refresh(this, owner);
        reloadLedger();
        clicks(gates, -1);
        System.out.println("COURT ADMISSION rooms=8 guards=32 king=1 boxes=43 cages=8 wild=50");
    }

    private void binding(JsonObject n, String key, int dy, Map<TileEntitySealedChest, Integer> gates) throws Exception {
        int x = number(n, "x"), y = number(n, "y") + dy, z = number(n, "z");
        int room = n.has("roomIndex") ? number(n, "roomIndex") : -1;
        TileEntity tile = getTileEntity(x, y, z);
        switch (n.get("role")
            .getAsString()) {
            case "spawner" -> check(tile instanceof TileRemasterNode cage && cage.isBeeSpawner(), key);
            case "chest" -> {
                TileEntitySealedChest chest = (TileEntitySealedChest) tile;
                boolean direct = "direct".equals(
                    n.get("unlockMode")
                        .getAsString());
                check(
                    chest != null && owner.equals(chest.getEncounterId())
                        && chest.getPlatformId() == (direct ? -1 : room)
                        && getBlockMetadata(x, y, z) == number(n, "facing"),
                    key);
                check(gates.put(chest, direct ? -2 : room) == null, "Shared court chest " + key);
            }
            case "guard", "boss" -> {
                EntityEncounterBase actor = (EntityEncounterBase) actorAt(x + .5, y, z + .5);
                check(
                    owner.equals(actor.getEncounterId()) && actor.getPlatformId() == room
                        && Math.abs(
                            actor.getHomeYaw() - n.get("yaw")
                                .getAsFloat())
                            < .001,
                    key);
                if (room < 0) check(actor instanceof EntitySilentKing, key);
                else {
                    check(
                        actor instanceof EntityResidualOathguard && (int) get(actor, "ordinal") == number(n, "ordinal"),
                        key);
                    double[] anchor = ledger.nearestLivingAnchor(owner, actor.posX, y, actor.posZ);
                    check(anchor != null && anchor[0] == actor.posX && anchor[1] == y && anchor[2] == actor.posZ, key);
                }
            }
            default -> throw new AssertionError(key);
        }
    }

    private void clicks(Map<TileEntitySealedChest, Integer> gates, int unlocked) {
        for (Map.Entry<TileEntitySealedChest, Integer> entry : gates.entrySet()) {
            TileEntitySealedChest chest = entry.getKey();
            if (chest.getOpeningTicks() >= 0) continue;
            chest.updateEntity();
            check(chest.getOpeningTicks() < 0, "Court auto-opening");
            check(chest.isSealReady() == (entry.getValue() == unlocked), "Court seal state " + chest.xCoord);
            EntityPlayer player = (EntityPlayer) playerEntities.get(0);
            chest.tryUnlockByClick(player);
            check((chest.getOpeningTicks() == 0) == (entry.getValue() == unlocked), "Court seal " + chest.xCoord);
            if (chest.getOpeningTicks() == 0) {
                chest.updateEntity();
                chest.tryUnlockByClick(player);
                check(chest.getOpeningTicks() == 1, "Court seal opening reset");
                chest.onChunkUnload();
            }
        }
    }

    private void reloadLedger() {
        NBTTagCompound tag = new NBTTagCompound();
        ledger.writeToNBT(tag);
        ledger.readFromNBT((NBTTagCompound) tag.copy());
    }

    private Entity actorAt(double x, double y, double z) {
        for (Object item : loadedEntityList)
            if (item instanceof Entity e && e.posX == x && e.posY == y && e.posZ == z) return e;
        throw new AssertionError("Missing court actor at " + x + ", " + y + ", " + z);
    }

    private static int number(JsonObject o, String name) {
        return o.get(name)
            .getAsInt();
    }

    @Override
    public long getSeed() {
        return seed;
    }

    @Override
    public Block getBlock(int x, int y, int z) {
        return getTileEntity(x, y, z) == null ? Blocks.air : super.getBlock(x, y, z);
    }

    @Override
    public boolean setBlock(int x, int y, int z, Block block, int meta, int flags) {
        check(x >> 4 == cx && z >> 4 == cz, "Wrong court block owner");
        blocks++;
        return pass != Pass.REJECT && super.setBlock(x, y, z, block, meta, flags);
    }

    @Override
    public boolean spawnEntityInWorld(Entity e) {
        check((int) Math.floor(e.posX) >> 4 == cx && (int) Math.floor(e.posZ) >> 4 == cz, "Wrong court spawn owner");
        actors++;
        if (e instanceof EntityOldEcho bee) {
            check(
                bee.getKind() == EchoKind.DR18 && bee.getEncounterId()
                    .isEmpty(),
                "Bound court wildlife");
            if (pass == Pass.REJECT) {
                for (Entity prior : proposals)
                    check(bee.posX != prior.posX || bee.posZ != prior.posZ, "Duplicate wild bee proposal");
                proposals.add(bee);
            }
        } else {
            check(pass == Pass.REJECT || pass == Pass.FLOOD, "Unbound court actor");
        }
        return pass != Pass.REJECT && loadedEntityList.add(e);
    }

    @Override
    public boolean isAnyLiquid(AxisAlignedBB box) {
        if (pass == Pass.FLOOD) return true;
        if (pass == Pass.RISE) for (Entity bee : proposals) {
            if (bee.posX > box.minX && bee.posX < box.maxX && bee.posZ > box.minZ && bee.posZ < box.maxZ)
                return box.minY < bee.boundingBox.minY + 39;
        }
        return false;
    }
}
