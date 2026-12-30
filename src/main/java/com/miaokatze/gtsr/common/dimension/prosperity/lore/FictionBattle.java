// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverCombat;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.ExpandedPlaza;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.travel.SpacetimeTravel;

/** One site owns the sky, confinement and spawn override until the final accepted death. */
final class FictionBattle {

    static final String BINDING = "gtsr.fictionBattle";
    final String site;
    final int x, y, z;
    private int minX, minY, minZ, maxX, maxY, maxZ;
    private boolean court, reactorScar;
    private final String battleId;
    private final java.util.Map<UUID, Long> landingRetry = new java.util.HashMap<>();
    private UUID body;
    private long courtAt = -1;
    private EntityOldEcho live;
    private NBTTagCompound checkpoint;
    private int missingTicks;

    FictionBattle(RemasterSite site, int x, int y, int z, boolean court) {
        this.site = site.id();
        battleId = UUID.randomUUID()
            .toString();
        this.x = x;
        this.y = y;
        this.z = z;
        this.court = court;
        minX = site.minX();
        minY = site.minY();
        minZ = site.minZ();
        maxX = site.maxX();
        maxY = site.maxY();
        maxZ = site.maxZ();
    }

    private FictionBattle(NBTTagCompound n) {
        site = n.getString("site");
        battleId = n.hasKey("battleId", 8) ? n.getString("battleId") : site;
        reactorScar = n.getBoolean("reactorScar");
        x = n.getInteger("x");
        y = n.getInteger("y");
        z = n.getInteger("z");
        minX = n.getInteger("minX");
        minY = n.getInteger("minY");
        minZ = n.getInteger("minZ");
        maxX = n.getInteger("maxX");
        maxY = n.getInteger("maxY");
        maxZ = n.getInteger("maxZ");
        court = n.getBoolean("court");
        courtAt = n.getLong("courtAt");
        if (n.hasKey("most")) body = new UUID(n.getLong("most"), n.getLong("least"));
        if (n.hasKey("checkpoint", 10)) checkpoint = n.getCompoundTag("checkpoint");
    }

    static FictionBattle load(NBTTagCompound n) {
        FictionBattle battle = new FictionBattle(n);
        if (battle.site.isEmpty() || !battle.contains(battle.x, battle.y, battle.z)
            || battle.y < 1
            || battle.y > 230
            || Math.abs((long) battle.x) > 29999000
            || Math.abs((long) battle.z) > 29999000) return null;
        return battle;
    }

    NBTTagCompound save() {
        NBTTagCompound n = new NBTTagCompound();
        n.setString("site", site);
        n.setString("battleId", battleId);
        n.setBoolean("reactorScar", reactorScar);
        n.setInteger("x", x);
        n.setInteger("y", y);
        n.setInteger("z", z);
        n.setInteger("minX", minX);
        n.setInteger("minY", minY);
        n.setInteger("minZ", minZ);
        n.setInteger("maxX", maxX);
        n.setInteger("maxY", maxY);
        n.setInteger("maxZ", maxZ);
        n.setBoolean("court", court);
        n.setLong("courtAt", courtAt);
        if (body != null) {
            n.setLong("most", body.getMostSignificantBits());
            n.setLong("least", body.getLeastSignificantBits());
        }
        // Chunk NBT is authoritative. Keep a fallback only for a lost body, never resume an invisible warning.
        if (live != null && live.isEntityAlive()) {
            checkpoint = new NBTTagCompound();
            live.writeToNBT(checkpoint);
        }
        if (checkpoint != null) n.setTag("checkpoint", checkpoint.copy());
        return n;
    }

    String encounter() {
        return (court ? ObserverCombat.COURT_PREFIX : ObserverCombat.PREFIX) + site;
    }

    boolean owns(EntityOldEcho echo) {
        return body != null && body.equals(echo.getUniqueID()) && encounter().equals(echo.getEncounterId());
    }

    /** Chunk copies share a UUID. Only the admitted instance can settle this fight or provoke retaliation. */
    boolean current(EntityOldEcho echo) {
        return echo == live && owns(echo);
    }

    boolean contains(double px, double py, double pz) {
        return px >= minX && px < maxX + 1 && py >= minY && py < maxY + 1 && pz >= minZ && pz < maxZ + 1;
    }

    ChunkCoordinates spawnPoint() {
        return new ChunkCoordinates(x, y, z + 12);
    }

    SceneBossSignal snapshot(EntityPlayerMP player) {
        if (live == null || !live.isEntityAlive()
            || !owns(live)
            || !contains(player.posX, player.posY, player.posZ)
            || player.worldObj.getEntityByID(live.getEntityId()) != live) return null;
        SceneBossSignal signal = new SceneBossSignal();
        signal.kind = court ? SceneBossSignal.COURT : SceneBossSignal.CAUSAL_OBSERVER;
        signal.site = encounter();
        signal.code = live.getKind().code;
        signal.state = live.awakening() ? 1 : 2;
        signal.entity = live.getEntityId();
        signal.health = live.getHealth();
        signal.maxHealth = live.getMaxHealth();
        return signal;
    }

    int sky() {
        return court ? 3 : 2;
    }

    int hits(EntityPlayer player) {
        return live == null ? 0 : live.courtSentences(player);
    }

    boolean scarred() {
        return reactorScar;
    }

    void recordStrike(EntityOldEcho echo) {
        if (!court && !reactorScar && current(echo)) {
            reactorScar = true;
            FictionTimeline.get(echo.worldObj)
                .markDirty();
        }
    }

    boolean duplicate(EntityOldEcho echo) {
        return live != null && live != echo
            && live.isEntityAlive()
            && echo.worldObj.getEntityByID(live.getEntityId()) == live;
    }

    void adopt(EntityOldEcho echo) {
        echo.setBattlefield(x + .5, y, z + .5, expanded(echo.worldObj));
        live = echo;
        body = echo.getUniqueID();
        missingTicks = 0;
        if (echo.hasReactorScar()) recordStrike(echo);
        if (reactorScar && echo.isObserverBattle()) echo.restoreReactorScar();
    }

    /** Only the completed, validated floor permits the larger duel. Confinement still uses the whole site. */
    private boolean expanded(World world) {
        return RemasterData.get(world)
            .flag(site, ExpandedPlaza.FLAG);
    }

    private double spawnY(World world) {
        return y + (expanded(world) ? court ? 28 : 6.25 : court ? 6 : 4);
    }

    boolean spawn(World world) {
        // No duplicate entity at a chunk seam. Only the small central platform participates.
        int cx = court ? x : x + 5;
        int half = court ? 14 : 11;
        for (int i = (cx - half) >> 4; i <= (cx + half) >> 4; i++)
            for (int j = (z - half) >> 4; j <= (z + half) >> 4; j++) if (!world.getChunkProvider()
                .chunkExists(i, j)) return false;
        EntityOldEcho echo = new EntityOldEcho(world);
        if (checkpoint != null && encounter().equals(checkpoint.getString("encounter"))) {
            echo.readFromNBT((NBTTagCompound) checkpoint.copy());
        } else {
            echo.initializeEcho(
                court ? EchoKind.DO01 : EchoKind.DO02,
                encounter(),
                cx + .5,
                spawnY(world),
                z + .5,
                false);
        }
        echo.setBattlefield(x + .5, y, z + .5, expanded(world));
        if (!clear(world, echo)) {
            // The first challenge is voluntary. Retaliation and recovery cannot leave a sealed,
            // empty arena just because somebody built across the primary spawn.
            if (!court && body == null && checkpoint == null) return false;
            if (!relocate(world, echo, cx)) return false;
        }
        UUID previous = body;
        body = echo.getUniqueID();
        if (!world.spawnEntityInWorld(echo)) {
            body = previous;
            return false;
        }
        adopt(echo);
        courtAt = -1;
        return true;
    }

    private static boolean clear(World world, EntityOldEcho echo) {
        return world.getCollidingBoundingBoxes(echo, echo.boundingBox)
            .isEmpty() && world.checkNoEntityCollision(echo.boundingBox)
            && !world.isAnyLiquid(echo.boundingBox);
    }

    private boolean relocate(World world, EntityOldEcho echo, int cx) {
        final int[] shifts = { 0, -10, 10 };
        double baseY = spawnY(world);
        for (int height = 0; height <= 4; height += 2) {
            for (int dx : shifts) for (int dz : shifts) {
                double px = cx + dx + .5, py = baseY + height, pz = z + dz + .5;
                if (py + echo.height >= Math.min(maxY + 1, world.getActualHeight())) continue;
                echo.initialize(encounter(), echo.getPlatformId(), px, py, pz);
                if (clear(world, echo)) return true;
            }
        }
        return false;
    }

    /** Load just the plaza before admitting a summon from a distant pedestal or recovering a body. */
    void loadPlaza(WorldServer world) {
        for (int i = (x - 24) >> 4; i <= (x + 26) >> 4; i++)
            for (int j = (z - 24) >> 4; j <= (z + 24) >> 4; j++) if (!world.getChunkProvider()
                .chunkExists(i, j)) world.theChunkProviderServer.loadChunk(i, j);
    }

    void retaliate(World world) {
        court = true;
        body = null;
        live = null;
        checkpoint = null;
        courtAt = world.getTotalWorldTime() + 240;
        for (Object raw : world.playerEntities) if (raw instanceof EntityPlayerMP)
            ((EntityPlayerMP) raw).addChatMessage(new ChatComponentTranslation("gtsr.court.retaliation"));
    }

    void gather(WorldServer world, boolean force) {
        for (Object raw : world.playerEntities) if (raw instanceof EntityPlayerMP && !(raw instanceof FakePlayer))
            confine(world, (EntityPlayerMP) raw, force);
    }

    static NBTTagCompound binding(EntityPlayer player) {
        return player.getEntityData()
            .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
    }

    boolean bound(NBTTagCompound tag) {
        return battleId.equals(tag.getString(BINDING));
    }

    boolean bind(EntityPlayerMP player) {
        NBTTagCompound tag = binding(player);
        if (bound(tag)) return false;
        tag.setString(BINDING, battleId);
        player.getEntityData()
            .setTag(EntityPlayer.PERSISTED_NBT_TAG, tag);
        return true;
    }

    void confine(WorldServer world, EntityPlayerMP player, boolean force) {
        if (!player.isEntityAlive() || player instanceof FakePlayer || player.playerNetServerHandler == null) return;
        boolean joined = bind(player);
        UUID id = player.getUniqueID();
        if (!force && !joined
            && player.worldObj == world
            && contains(player.posX, player.posY, player.posZ)
            && !landingRetry.containsKey(id)) return;
        if (world.getTotalWorldTime() < landingRetry.getOrDefault(id, 0L)) return;
        // Spread a raid around the marked plaza. A blocked arrival never clears the player's binding.
        int offset = Math.floorMod(
            player.getUniqueID()
                .hashCode(),
            8);
        long deadline = System.nanoTime() + 15000000L;
        for (int attempt = 0; attempt < 16 && System.nanoTime() < deadline; attempt++) {
            int radius = attempt < 8 ? 12 : 22;
            double a = (offset + attempt) * Math.PI * .25;
            if (SpacetimeTravel.returnToArena(
                player,
                world,
                x + (int) Math.round(Math.sin(a) * radius),
                y,
                z + (int) Math.round(Math.cos(a) * radius),
                deadline)) {
                landingRetry.remove(id);
                FictionNetwork.send(player, sky(), world.getTotalWorldTime());
                return;
            }
        }
        landingRetry.put(id, world.getTotalWorldTime() + 20);
    }

    void tick(WorldServer world, FictionTimeline timeline) {
        if (world.playerEntities.isEmpty()) return;
        gather(world, false);
        long now = world.getTotalWorldTime();
        if (live != null && live.isEntityAlive() && world.getEntityByID(live.getEntityId()) == live) {
            if (now % 100 == 0) timeline.markDirty();
            return;
        }
        if (courtAt >= 0 && now < courtAt) return;
        if (now % 20 != 0 && courtAt != now) return;
        // After a restart all chunks which could hold the drifting boss must be loaded before recovery.
        loadPlaza(world);
        for (Object raw : world.loadedEntityList) if (raw instanceof EntityOldEcho) {
            EntityOldEcho echo = (EntityOldEcho) raw;
            if (echo.isEntityAlive() && owns(echo)) {
                adopt(echo);
                return;
            }
        }
        if (courtAt < 0 && ++missingTicks < 3) return;
        if (spawn(world)) {
            timeline.markDirty();
            gather(world, true);
        } else if (now % 200 == 0) {
            for (Object raw : world.playerEntities) if (raw instanceof EntityPlayerMP) ((EntityPlayerMP) raw)
                .addChatMessage(new ChatComponentTranslation("gtsr.fiction.clear_plaza", x, (int) spawnY(world), z));
        }
    }
}
