// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.monster.EntityGiantZombie;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.EnumConnectionState;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.NetworkManager;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ItemInWorldManager;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.ChunkEvent;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.architecture.RoyalArchitecture;
import com.miaokatze.gtsr.common.dimension.prosperity.architecture.RuinsArchitecture;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntityUnsealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.BranchBeeSpawner;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterBlocks;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.IslandMegaTree;
import com.miaokatze.gtsr.config.Config;
import com.miaokatze.gtsr.main.GTSteamReborn;
import com.miaokatze.miaokatzecore.testlab.runtime.ChunkTicketGuard;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.Loader;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;

/** Destructive, opt-in run on an empty disposable MiaoHost. Natural population and real server ticks own the fight. */
final class TestLabRoyalCourt implements TestLabTask {

    private final Map<String, Object> report = new LinkedHashMap<>();
    private final ArrayDeque<ChunkCoordIntPair> pending = new ArrayDeque<>();
    private final Set<ChunkCoordIntPair> owners = new LinkedHashSet<>();
    private final List<TileEntitySealedChest> chests = new ArrayList<>();
    private final List<EmbeddedChannel> channels = new ArrayList<>();
    private final List<EntityPlayerMP> players = new ArrayList<>();
    private ChunkTicketGuard<WorldServer, ForgeChunkManager.Ticket> tickets;
    private WorldServer world;
    private ForgottenLakeEncounterData data;
    private EntitySilentKing king;
    private String id;
    private List<int[]> tips;
    private int x, z, base, height, cage, wait, room, kills, phases, summons, opened, flank;
    private int present, courtTicks;

    public String id() {
        return "prosperity.royal_court";
    }

    public String displayName() {
        return "Native royal court on a disposable MiaoHost";
    }

    public int timeoutTicks() {
        return 3200;
    }

    public boolean requiresFixtureChunks() {
        return false;
    }

    public String debug(WorldServer lab) {
        return "pending=" + pending.size()
            + " cages="
            + cage
            + " kills="
            + kills
            + " phases="
            + phases
            + " courtTicks="
            + courtTicks
            + " present="
            + present
            + " flank="
            + flank
            + " summons="
            + summons
            + " opened="
            + opened
            + (king == null ? ""
                : " state=" + king.getEncounterState()
                    + " visualTicks="
                    + king.getVisualPhaseTicks()
                    + " phase="
                    + king.getCombatPhase()
                    + " hp="
                    + king.getHealth()
                    + " guards="
                    + king.getGuardCount()
                    + " age="
                    + king.ticksExisted);
    }

    public void start(WorldServer lab, int ignoredX, int ignoredY, int ignoredZ) throws Exception {
        MinecraftServer server = MinecraftServer.getServer();
        require(TestLabDimension.ownsWorld(lab) && server.isDedicatedServer(), "Dedicated lab required");
        require(server.getConfigurationManager().playerEntityList.isEmpty(), "Empty server required");
        WorldServer earth = server.worldServerForDimension(0);
        Path save = earth.getSaveHandler()
            .getWorldDirectory()
            .toPath()
            .toRealPath();
        String name = save.getFileName()
            .toString();
        require(name.startsWith("MiaoHost-"), "Run only on an isolated MiaoHost");
        String run = name.substring("MiaoHost-".length());
        CenterGraphTcpFixture.verifyWorld(earth, save, run);
        int dim = Config.prosperityDimId;
        if (DimensionManager.getWorld(dim) == null) DimensionManager.initDimension(dim);
        world = DimensionManager.getWorld(dim);
        require(world != null && world.provider instanceof WorldProviderProsperityRuins, "Missing ruins");
        CenterGraphTcpFixture.verifyWorld(world, save, run);
        int[] lake = new int[2];
        require(GTSRVoronoiRiverField.nearestActiveLakeCenter(world.getSeed(), 0, 0, lake), "No live lake");
        x = lake[0];
        z = lake[1];
        id = ForgottenLakeEncounterStructure.encounterId(world, x, z);
        data = ForgottenLakeEncounterData.get(world);
        require(!data.known(id), "A fresh MiaoHost is required");
        int[] dims = ForgottenLakeEncounterStructure.encounterDimensions(world, x, z);
        base = dims[0];
        height = dims[1];
        report.put("anchor", new int[] { x, base, z });
        report.put("height", height);
        report.put("seed", world.getSeed());
        tips = IslandMegaTree.courtTips(world.getSeed(), x, z, base, height, true);
        for (int side = -4; side <= 4; side += 8) {
            owner(x - 45, z + side);
            owner(x - 43, z + side);
        }
        for (int[] p : tips) {
            owner(p[0], p[2]);
            owner(p[0] + 2, p[2]);
        }
        for (int i = 0; i < 8; i++) {
            int[] door = gate(i);
            for (int dx = -3; dx <= 3; dx += 6) for (int dz = -3; dz <= 3; dz += 6) owner(door[0] + dx, door[2] + dz);
            int[] p = ForgottenLakeEncounterStructure.platform(x, z, base, height, i);
            owner(
                p[0] + (int) Math.round(25 * Math.sin(i * Math.PI / 4)),
                p[2] - (int) Math.round(25 * Math.cos(i * Math.PI / 4)));
            for (int n = 0; n < data.guardCount(id, i); n++) {
                p = ForgottenLakeEncounterStructure.guardPosition(x, z, base, height, i, n);
                owner(p[0], p[2]);
            }
            for (int n = 0; n < ForgottenLakeEncounterStructure.ROOM_CHEST_COUNTS[i]; n++) {
                p = ForgottenLakeEncounterStructure.chestPosition(x, z, base, height, i, n);
                owner(p[0], p[2]);
            }
        }
        for (int i = 0; i < 9; i++) {
            int[] p = ForgottenLakeEncounterStructure.throneChestPosition(x, z, base, height, i);
            owner(p[0], p[2]);
        }
        for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) owner(x + 16 * i, z + 16 * j);
        Set<ChunkCoordIntPair> loads = new LinkedHashSet<>();
        for (ChunkCoordIntPair p : owners) for (int i = 0; i <= 1; i++)
            for (int j = 0; j <= 1; j++) loads.add(new ChunkCoordIntPair(p.chunkXPos + i, p.chunkZPos + j));
        pending.addAll(loads);
        report.put("chunks", pending.size());
        Object mod = Loader.instance()
            .getIndexedModList()
            .get(GTSteamReborn.MODID)
            .getMod();
        tickets = ChunkTicketGuard.forForge(mod, "gtsr-royal-court");
    }

    private void owner(int bx, int bz) {
        owners.add(new ChunkCoordIntPair(bx >> 4, bz >> 4));
    }

    @SuppressWarnings("unchecked")
    private void actor(String name) {
        MinecraftServer server = MinecraftServer.getServer();
        EntityPlayerMP player = new EntityPlayerMP(
            server,
            world,
            new GameProfile(UUID.randomUUID(), name),
            new ItemInWorldManager(world));
        NetworkManager manager = new NetworkManager(false);
        player.playerNetServerHandler = new NetHandlerPlayServer(server, manager, player);
        channels.add(new EmbeddedChannel(manager));
        manager.setConnectionState(EnumConnectionState.PLAY);
        player.addPotionEffect(new PotionEffect(Potion.resistance.id, timeoutTicks(), 4));
        int[] start = tips.get(0);
        player.setPosition(start[0] - 1.5, start[1], start[2] + .5 + players.size());
        players.add(player);
        world.playerEntities.add(player);
        // A non-respawnable world unloads every unforced chunk each tick while its local player manager is empty.
        world.getPlayerManager()
            .addPlayer(player);
    }

    private void checkNightPatrols() {
        int floor = base + height + 2;
        for (int[] marker : new int[][] { { -61, 0 }, { -20, 8 }, { 4, -14 }, { 9, 0 }, { 32, 8 }, { 40, 12 },
            { -8, 34 } }) {
            require(
                ForgottenLakeEncounterData.excludesNightSpawn(world, x + marker[0], floor + 1, z + marker[1]),
                "Missing night exclusion on the deck");
        }
        require(
            !ForgottenLakeEncounterData.excludesNightSpawn(world, x, floor - 1, z)
                && !ForgottenLakeEncounterData.excludesNightSpawn(world, x + 41, floor + 1, z)
                && !ForgottenLakeEncounterData.excludesNightSpawn(world, x - 62, floor + 1, z)
                && !ForgottenLakeEncounterData.excludesNightSpawn(world, x - 8, floor + 1, z + 35),
            "Night exclusion leaked outside the court");
        report.put(data.kingDead(id) ? "patrolsAfter" : "patrolsBefore", true);
    }

    private void inspect() {
        require(data.layoutVersion(id) == 4 && data.remaining(id) == 32 && !data.kingReady(id), "Wrong fresh ledger");
        checkNightPatrols();
        for (Object o : world.loadedEntityList) {
            if (o instanceof EntitySilentKing boss && id.equals(boss.getEncounterId())) {
                require(king == null, "Duplicate king");
                king = boss;
            }
        }
        require(king != null && king.getEncounterState() == EntitySilentKing.DORMANT, "Missing dormant king");
        int rooms = 0, free = 0, royal = 0;
        for (Object o : world.loadedTileEntityList) {
            if (!(o instanceof TileEntitySealedChest c) || c.isInvalid() || !id.equals(c.getEncounterId())) continue;
            c.getDescriptionPacket();
            chests.add(c);
            switch (c.getSealKind()) {
                case "guards" -> rooms++;
                case "click" -> free++;
                case "boss" -> royal++;
                default -> throw new IllegalStateException("Unexpected seal " + c.getSealKind());
            }
            require(c.isSealReady() == "click".equals(c.getSealKind()), "Premature unlock");
        }
        require(rooms == 12 && free == 22 && royal == 9, "Chests " + rooms + "/" + free + "/" + royal);
        for (int i = 0; i < 8; i++) require(data.created(id, "yardChest" + i), "Missing yard " + i);
        for (int i = 0; i < 14; i++) require(data.created(id, "branchChest" + i), "Missing cache " + i);
        report.put("chests", new int[] { rooms, 8, 14, royal });
        actor("RoyalProbeA");
        actor("RoyalProbeB");
    }

    private void move(double px, double py, double pz) {
        for (int i = 0; i < players.size(); i++) {
            EntityPlayerMP player = players.get(i);
            player.setPosition(px, py, pz + i);
            world.getPlayerManager()
                .updatePlayerPertinentChunks(player);
            if (player.addedToChunk) world.updateEntityWithOptionalForce(player, false);
            player.setHealth(player.getMaxHealth());
        }
    }

    private void bees() {
        int[] p = tips.get(cage);
        int bx = p[0] + 2, by = p[1], bz = p[2];
        require(
            data.created(id, BranchBeeSpawner.NODE + cage)
                && world.getBlock(bx, by, bz) == RemasterBlocks.get(BranchBeeSpawner.BLOCK)
                && world.getTileEntity(bx, by, bz) instanceof TileRemasterNode tile
                && tile.isBeeSpawner(),
            "Missing dedicated cage " + cage);
        move(bx - 3.5, by, bz + .5);
        require(++wait <= 100, "No worker emerged at cage " + cage);
        for (Object o : world.loadedEntityList) {
            if (!(o instanceof EntityOldEcho bee) || bee.getKind() != EchoKind.DR18
                || bee.getDistanceSq(bx, by, bz) > 100) continue;
            NBTTagCompound tag = new NBTTagCompound();
            bee.writeEntityToNBT(tag);
            if (tag.getDouble("ax") != bx + .5 || tag.getDouble("ay") != by + 1 || tag.getDouble("az") != bz + .5)
                continue;
            require(
                bee.getEncounterId()
                    .isEmpty() && data.remaining(id) == 32,
                "Worker took a guard slot");
            require(world.setBlockToAir(bx, by, bz), "Cage removal " + cage);
            ForgottenLakeEncounterStructure.initializeChunk(world, x, z, base, height, bx >> 4, bz >> 4);
            require(world.isAirBlock(bx, by, bz), "Broken cage respawned " + cage);
            report.put("cages", ++cage);
            wait = 0;
            return;
        }
    }

    private void clearRoom() {
        if (room == 0) returnLamp(-1);
        checkGate(false);
        int before = kills;
        for (Object o : world.loadedEntityList.toArray()) {
            if (!(o instanceof EntityResidualOathguard guard) || !id.equals(guard.getEncounterId())
                || guard.getPlatformId() != room
                || !guard.isEntityAlive()) continue;
            move(guard.posX - 2, guard.posY, guard.posZ);
            strike(guard, kills);
            kills++;
            require(!guard.isEntityAlive() && data.remaining(id) == 32 - kills, "Guard settlement " + kills);
        }
        require(kills - before == data.guardCount(id, room), "Wrong count in room " + room);
        checkGate(true);
        report.put("gates", room + 1);
        for (TileEntitySealedChest c : chests) {
            if ("guards".equals(c.getSealKind())) require(
                c.isSealReady() == (c.getPlatformId() <= room),
                "Room leaked " + room + "/" + c.getPlatformId());
            if ("boss".equals(c.getSealKind())) require(!c.isSealReady(), "Early treasury");
        }
        report.put("guards", kills);
        returnLamp(room);
        room++;
    }

    private int[] gate(int index) {
        int[] p = ForgottenLakeEncounterStructure.platform(x, z, base, height, index);
        double angle = index * Math.PI / 4;
        return new int[] { p[0] - (int) Math.round(10 * Math.cos(angle)), p[1] + 1,
            p[2] - (int) Math.round(10 * Math.sin(angle)) };
    }

    private void checkDoor(String material, int bx, int by, int bz, boolean open) {
        Block block = RoyalArchitecture.get(material);
        EntityPlayerMP player = players.get(0);
        require(!player.capabilities.isCreativeMode && player.getHeldItem() == null, "Survival hand required");
        if (!open) {
            require(
                world.getBlock(bx, by, bz) == block && world.getBlockMetadata(bx, by, bz) == 1
                    && block.getBlockHardness(world, bx, by, bz) < 0
                    && block.getPlayerRelativeBlockHardness(player, world, bx, by, bz) == 0
                    && !block.removedByPlayer(world, player, bx, by, bz, false)
                    && world.getBlock(bx, by, bz) == block,
                "Breakable door " + material + " at " + bx + "," + by + "," + bz);
            return;
        }
        // Check a plain replacement at the very same coordinate, only after the native settlement removed the door.
        require(world.isAirBlock(bx, by, bz) && world.setBlock(bx, by, bz, block, 0, 2), "Door still closed");
        try {
            require(
                block.getBlockHardness(world, bx, by, bz) >= 0
                    && block.getPlayerRelativeBlockHardness(player, world, bx, by, bz) > 0
                    && block.removedByPlayer(world, player, bx, by, bz, false)
                    && world.isAirBlock(bx, by, bz),
                "Protected an ordinary " + material);
        } finally {
            if (world.getBlock(bx, by, bz) == block) world.setBlockToAir(bx, by, bz);
        }
    }

    private void checkMosaic(int bx, int by, int bz, boolean lit) {
        if (!lit) {
            checkDoor("patina_mosaic", bx, by, bz, false);
            return;
        }
        Block lamp = RoyalArchitecture.get("amber_lattice");
        require(
            world.getBlock(bx, by, bz) == lamp && world.getBlockMetadata(bx, by, bz) == 0
                && lamp.getPlayerRelativeBlockHardness(players.get(0), world, bx, by, bz) > 0
                && lamp.removedByPlayer(world, players.get(0), bx, by, bz, false),
            "Missing or protected lamp at " + bx + "," + by + "," + bz);
        try {
            checkDoor("patina_mosaic", bx, by, bz, true);
        } finally {
            require(world.setBlock(bx, by, bz, lamp, 0, 2), "Cannot restore lamp");
        }
    }

    private void checkVault(boolean open) {
        int y = base + height + 3;
        checkDoor("crownwood", x + 9, y, z, open);
        checkDoor("oathwood", x + 9, y, z + 2, open);
        for (int dz = -3; dz <= 3; dz += 6) for (int h = 0; h < 5; h++) checkMosaic(x + 9, y + h, z + dz, open);
        if (open) for (int u = 8; u <= 10; u++) flankTile(u, 0);
        report.put(open ? "vaultPassage" : "vaultSealed", true);
    }

    private void checkGate(boolean open) {
        int[] p = gate(room);
        checkDoor("oath_fence", p[0], p[1], p[2], open);
        double angle = room * Math.PI / 4;
        int dx = (int) Math.round(-Math.sin(angle)), dz = (int) Math.round(Math.cos(angle));
        // Sweep a 0.60-wide player across the spaces between posts. Use block collisions only, ignoring corpses.
        double rx = dz == 0 ? .3 : 1, rz = dz == 0 ? 1 : .3;
        for (double t = -1.5; t <= 1.5; t += .5) {
            double px = p[0] + .5 + dx * t, pz = p[2] + .5 + dz * t;
            AxisAlignedBB path = AxisAlignedBB.getBoundingBox(px - rx, p[1], pz - rz, px + rx, p[1] + 1.8, pz + rz);
            require(
                world.func_147461_a(path)
                    .isEmpty() == open,
                "Gate collision in room " + room + " at " + t + " open=" + open);
        }
        int fx = p[0] + dx, fy = p[1] + 7, fz = p[2] + dz;
        if (!open) {
            require(
                world.getBlock(fx, fy, fz) == Blocks.wool && world.getBlockMetadata(fx, fy, fz) == 14,
                "Missing pennant " + room);
            return;
        }
        require(world.getBlock(fx, fy, fz) == Blocks.air, "Pennant still raised " + room);
        require(world.setBlock(fx, fy, fz, Blocks.wool, 14, 2), "Cannot replace pennant " + room);
        try {
            ChunkEvent.Load reload = new ChunkEvent.Load(world.getChunkFromBlockCoords(fx, fz));
            new ForgottenLakeEncounterRegistry.CourtReload().onLoad(reload);
            require(
                world.getBlock(fx, fy, fz) == Blocks.wool && world.getBlockMetadata(fx, fy, fz) == 14,
                "Reload removed replacement wool " + room);
        } finally {
            world.setBlock(fx, fy, fz, Blocks.air, 0, 2);
        }
    }

    /** Exercise the registered Forge listener, including the locked response and both banks of progress lights. */
    private void returnLamp(int cleared) {
        int lx = x - 45, ly = base + 7;
        for (int level = 0; level < 8; level++) {
            int start = lx + (level & 1);
            for (int j = 0; j < 2; j++) for (int dz = -4; dz <= 4; dz += 8) {
                int bx = start + j, by = ly + level + 1, bz = z + dz;
                if (level >= cleared) checkMosaic(bx, by, bz, level == cleared);
                else require(
                    world.getBlock(bx, by, bz) == RoyalArchitecture.get("amber_lattice"),
                    "Lamp progress disagrees at level " + level + " after " + cleared);
            }
        }
        EntityPlayerMP first = players.get(0), second = players.get(1);
        if (cleared == 7) blockedLamp(first, lx, ly);
        clickLamp(first, cleared, lx, ly, -1);
        double ax = first.posX, ay = first.posY, az = first.posZ;
        clickLamp(second, cleared, lx, ly, 1);
        require(first.posX == ax && first.posY == ay && first.posZ == az, "Second return displaced first player");
        require(
            (second.posX != ax || second.posZ != az) && !first.boundingBox.intersectsWith(second.boundingBox),
            "Overlapping return arrivals");
        if (cleared < 0) report.put("lampLocked", true);
        else report.put("lampReturns", cleared + 1);
    }

    /** The giant's 3.6-wide body overlaps every candidate player box. Index it for one click without spawning it. */
    private void blockedLamp(EntityPlayerMP player, int lx, int ly) {
        int[] p = ForgottenLakeEncounterStructure.platform(x, z, base, height, room);
        int y = p[1] + 1;
        Chunk chunk = world.getChunkFromBlockCoords(p[0], p[2]);
        boolean hadEntities = chunk.hasEntities;
        EntityGiantZombie blocker = new EntityGiantZombie(world);
        blocker.setPosition(p[0] + .5, y, p[2] + .5);
        try {
            chunk.addEntity(blocker);
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                double px = blocker.posX + dx, pz = blocker.posZ + dz;
                AxisAlignedBB box = AxisAlignedBB.getBoundingBox(px - .3, y, pz - .3, px + .3, y + 1.8, pz + .3);
                require(!world.checkNoEntityCollision(box), "Unblocked landing " + dx + "," + dz);
            }
            clickLamp(player, -1, lx, ly, -1);
        } finally {
            chunk.removeEntity(blocker);
            blocker.addedToChunk = false;
            chunk.hasEntities = hadEntities;
        }
        require(
            !world.getEntitiesWithinAABB(EntityGiantZombie.class, blocker.boundingBox)
                .contains(blocker),
            "Return blocker still indexed");
        report.put("lampBlocked", true);
    }

    private void clickLamp(EntityPlayerMP player, int destination, int lx, int ly, int side) {
        int lz = z + side * 4;
        require(
            world.getBlock(lx, ly, lz) == RuinsArchitecture.get("amber_lamp")
                && world.getBlockMetadata(lx, ly, lz) == 1,
            "Missing return lamp " + side);
        require(player.getHeldItem() == null, "Return lamp needs an empty hand");
        player.setPosition(lx + .5, ly - 1, z + .5 + 2 * side);
        world.updateEntityWithOptionalForce(player, false);
        PlayerInteractEvent event = ForgeEventFactory.onPlayerInteract(
            player,
            PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK,
            lx,
            ly,
            lz,
            side < 0 ? 3 : 2,
            world);
        require(event.isCanceled() && data.remaining(id) == 32 - kills, "Return lamp missed or changed guards");
        require(
            world.getEntitiesWithinAABB(EntityPlayer.class, player.boundingBox)
                .contains(player),
            "Arrival not published before second lamp click");
        world.getPlayerManager()
            .updatePlayerPertinentChunks(player);
        if (destination < 0) {
            require(
                player.posX == lx + .5 && player.posY == ly - 1 && player.posZ == z + .5 + 2 * side,
                "Travel without a valid landing");
            return;
        }
        int[] p = ForgottenLakeEncounterStructure.platform(x, z, base, height, destination);
        require(
            player.worldObj == world && Math.abs(player.posX - p[0] - .5) <= 2
                && Math.abs(player.posZ - p[2] - .5) <= 2
                && player.posY == p[1] + 1
                && world.getCollidingBoundingBoxes(player, player.boundingBox)
                    .isEmpty(),
            "Unsafe return to room " + destination);
    }

    private void strike(net.minecraft.entity.EntityLivingBase target, int turn) {
        require(
            target.attackEntityFrom(DamageSource.causePlayerDamage(players.get(turn % 2)), 1_000_000F),
            "Rejected strike on " + target.getClass()
                .getSimpleName());
    }

    private int rearTicks(NBTTagList saved, EntityPlayerMP player) {
        for (int i = 0; i < saved.tagCount(); i++) {
            NBTTagCompound n = saved.getCompoundTagAt(i);
            if (player.getUniqueID()
                .toString()
                .equals(n.getString("uuid"))) return n.getInteger("ticks");
        }
        return 0;
    }

    /** Both players spend 100 ticks behind, then switch twice. The front interval preserves each player's total. */
    private boolean checkFlank() {
        if (flank > 400) return true;
        if (flank == 0 || flank % 100 == 0 || flank == 299 || flank == 399) {
            NBTTagCompound n = new NBTTagCompound();
            king.writeEntityToNBT(n);
            NBTTagList rear = n.getTagList("rearTicks", 10);
            int a = rearTicks(rear, players.get(0)), b = rearTicks(rear, players.get(1));
            int expected = Math.min(100, flank) + Math.max(0, Math.min(100, flank - 200));
            require(a == expected && b == flank - expected, "Rear totals at " + flank + " = " + a + "/" + b);
            require(
                king.isCondemned(players.get(0)) == (a == 200) && king.isCondemned(players.get(1)) == (b == 200)
                    && king.isEnraged() == (flank >= 300),
                "Condemnation at " + flank);
            report.put("rear" + flank, new int[] { a, b, king.isEnraged() ? 1 : 0 });
        }
        return flank++ == 400;
    }

    /** A full tile of standing clearance, ignoring actors crossing the route. */
    private void flankTile(int dx, int dz) {
        int px = x + dx, py = base + height + 3, pz = z + dz;
        AxisAlignedBB lane = AxisAlignedBB.getBoundingBox(px, py, pz, px + 1, py + 1.8, pz + 1);
        require(
            World.doesBlockHaveSolidTopSurface(world, px, py - 1, pz) && world.func_147461_a(lane)
                .isEmpty(),
            "Broken court flank at " + dx + "," + dz);
    }

    private void station(int rear) {
        if (courtTicks == 1) {
            checkVault(false);
            // Both arcs reach the rear station by turning in front of the roots and the closed vault at x + 9.
            for (int side : new int[] { -1, 1 }) {
                for (int v = 0; v <= 8; v++) flankTile(-13, side * v);
                for (int u = -12; u <= 6; u++) flankTile(u, side * 8);
                for (int v = 7; v >= 5; v--) flankTile(6, side * v);
                for (int v = 5; v >= 0; v--) flankTile(7, side * v);
            }
            report.put("flankLanes", 2);
        }
        for (int i = 0; i < players.size(); i++) {
            EntityPlayerMP player = players.get(i);
            double px = i == rear ? x + 7.5 : x - 12.5;
            double py = base + height + 3, pz = z - .5 + i;
            require(player.isEntityAlive(), "Lost probe " + i + " at flank " + flank);
            player.setHealth(player.getMaxHealth());
            if (player.addedToChunk && player.posX == px && player.posY == py && player.posZ == pz) continue;
            player.setPosition(px, py, pz);
            if (i == rear && flank % 100 == 0) require(
                !world.isAirBlock(x + 9, base + height + 3, z) && !king.boundingBox.intersectsWith(player.boundingBox)
                    && king.canEntityBeSeen(player),
                "Rear probe must be visible to the king outside the closed vault");
            world.getPlayerManager()
                .updatePlayerPertinentChunks(player);
            // Refresh the vanilla spatial index without ticking the probe or registering a server session.
            world.updateEntityWithOptionalForce(player, false);
            require(player.addedToChunk, "Court station not loaded for probe " + i);
        }
        if (courtTicks == 1
            || flank <= 400 && flank % 100 == 0 && king.getEncounterState() == EntitySilentKing.ACTIVE) {
            List<?> nearby = world.getEntitiesWithinAABB(EntityPlayer.class, king.boundingBox.expand(55, 55, 55));
            present = nearby.size();
            require(present == 2 && nearby.containsAll(players), "Court spatial index has " + present + " probes");
            report.put("present", present);
        }
    }

    private void fight() {
        courtTicks++;
        boolean active = king.getEncounterState() == EntitySilentKing.ACTIVE;
        station(active && flank < 400 ? flank / 100 % 2 : -1);
        require(active || courtTicks <= EntitySilentKing.AWAKENING_TICKS + 20, "King failed to wake: " + debug(world));
        if (!active || !checkFlank()) return;
        for (Object o : world.loadedEntityList.toArray()) {
            if (!(o instanceof EntityResidualOathguard guard) || !guard.isKingSummon(king.getUniqueID())
                || !guard.isEntityAlive()
                || guard.isKingSummonDormant()) continue;
            strike(guard, summons++);
        }
        if (king.isEntityInvulnerable()) return;
        require(king.getCombatPhase() == phases + 1, "Phase skipped");
        strike(king, phases++);
        report.put("phases", phases);
        if (phases != 4) return;
        require(data.kingDead(id) && data.remaining(id) == 0 && summons > 0, "King or summon settlement");
        checkVault(true);
        for (EntityPlayerMP p : players) require(LoreRegistry.kingChapterUnlocked(p), "Missing participation credit");
        report.put("summons", summons);
        report.put("credited", players.size());
    }

    /** Drain the disposable world's rewards, then replay only their owning chunks and the throne. */
    private void replaySettlement() {
        Map<TileEntityUnsealedChest, Integer> claimed = new LinkedHashMap<>();
        Set<ChunkCoordIntPair> chunks = new LinkedHashSet<>();
        chunks.add(new ChunkCoordIntPair(x >> 4, z >> 4));
        for (TileEntitySealedChest c : chests) {
            TileEntity tile = world.getTileEntity(c.xCoord, c.yCoord, c.zCoord);
            require(
                tile instanceof TileEntityUnsealedChest loot && loot.getRewardTier() == c.getTier(),
                "Missing reward " + c.xCoord + "," + c.yCoord + "," + c.zCoord);
            TileEntityUnsealedChest chest = (TileEntityUnsealedChest) tile;
            int stacks = 0;
            for (int i = 0; i < chest.getSizeInventory(); i++)
                if (chest.decrStackSize(i, Integer.MAX_VALUE) != null) stacks++;
            require(stacks > 0 && !chest.canBeginReward(), "Empty or repeatable reward");
            claimed.put(chest, c.getTier());
            chunks.add(new ChunkCoordIntPair(c.xCoord >> 4, c.zCoord >> 4));
        }
        require(claimed.size() == 43, "Expected 43 distinct rewards");
        // writeToNBT borrows the live record compounds. Read a deep copy into a detached ledger.
        NBTTagCompound saved = new NBTTagCompound();
        data.writeToNBT(saved);
        ForgottenLakeEncounterData restored = new ForgottenLakeEncounterData();
        restored.readFromNBT((NBTTagCompound) saved.copy());
        require(
            restored.layoutVersion(id) == 4 && restored.allGuardsDead(id)
                && restored.created(id, "king")
                && restored.kingDead(id)
                && !restored.kingReady(id),
            "Lost court settlement on NBT round trip");
        for (int i = 0; i < tips.size(); i++) require(restored.created(id, "branchChest" + i), "Lost cache " + i);
        for (int i = 0; i < 8; i++) {
            require(restored.created(id, "yardChest" + i), "Lost yard " + i);
            for (int j = 0; j < ForgottenLakeEncounterStructure.ROOM_CHEST_COUNTS[i]; j++)
                require(restored.created(id, "platformChest" + i + (j == 0 ? "" : "_" + j)), "Lost room claim " + i);
        }
        for (int i = 0; i < 9; i++) require(restored.created(id, "throneChest" + i), "Lost treasury node " + i);
        for (ChunkCoordIntPair p : chunks) {
            require(world.blockExists(p.chunkXPos << 4, base, p.chunkZPos << 4), "Unloaded reward chunk");
            ForgottenLakeEncounterStructure.initializeChunk(world, x, z, base, height, p.chunkXPos, p.chunkZPos);
        }
        claimed.forEach((chest, tier) -> {
            require(
                world.getBlock(chest.xCoord, chest.yCoord, chest.zCoord) == ForgottenLakeEncounterRegistry.unsealedChest
                    && world.getTileEntity(chest.xCoord, chest.yCoord, chest.zCoord) == chest
                    && !chest.isInvalid()
                    && chest.getRewardTier() == tier
                    && !chest.canBeginReward(),
                "Replaced or reset claimed chest");
            for (int i = 0; i < chest.getSizeInventory(); i++)
                require(chest.getStackInSlot(i) == null, "Refilled chest");
            NBTTagCompound tag = new NBTTagCompound();
            chest.writeToNBT(tag);
            TileEntityUnsealedChest copy = new TileEntityUnsealedChest();
            copy.readFromNBT(tag);
            require(copy.getRewardTier() == tier && !copy.canBeginReward(), "Lost reward lock on NBT round trip");
        });
        require(data.kingDead(id) && !data.kingReady(id), "King reset on replay");
        checkNightPatrols();
        for (Object o : world.loadedEntityList)
            if (o instanceof EntitySilentKing boss && id.equals(boss.getEncounterId()))
                require(!boss.isEntityAlive(), "King respawned on replay");
        for (EntityPlayerMP p : players) require(LoreRegistry.kingChapterUnlocked(p), "Lost participation credit");
        report.put("replayedClaims", claimed.size());
    }

    public TestLabReport.Result tick(WorldServer lab, int elapsed) {
        require(
            MinecraftServer.getServer()
                .getConfigurationManager().playerEntityList.isEmpty(),
            "Server occupied");
        if (!pending.isEmpty()) {
            ChunkCoordIntPair p = pending.removeFirst();
            tickets.forceChunk(world, p.chunkXPos, p.chunkZPos);
            RaidServer.load(world, p.chunkXPos, p.chunkZPos);
        } else if (king == null) inspect();
        else if (cage < BranchBeeSpawner.COUNT) bees();
        else if (room < 8) clearRoom();
        else if (phases < 4) fight();
        else if (opened < chests.size()) {
            TileEntitySealedChest c = chests.get(opened++);
            require(c.isSealReady(), "Seal still locked");
            c.tryUnlockByClick(players.get(0));
            c.tryUnlockByClick(players.get(1));
            require(c.getOpeningTicks() == 0, "Opening rejected");
        } else if (++wait > 65) {
            replaySettlement();
            int crowns = 0;
            for (Object o : world.loadedEntityList) if (o instanceof EntityItem item && !item.isDead
                && item.getEntityItem()
                    .getItem()
                    == LoreRegistry.kingCrown()
                        .getItem())
                crowns += item.getEntityItem().stackSize;
            require(crowns == 1, "Expected one crown, found " + crowns);
            report.put("crowns", crowns);
            report.put("unsealed", opened);
            return new TestLabReport.Result(
                TestLabReport.Status.PASS,
                "Native royal court cleared by two in-process actors",
                report);
        }
        return null;
    }

    public void stop(WorldServer lab) {
        if (world != null) {
            for (EntityPlayerMP player : players) {
                world.getPlayerManager()
                    .removePlayer(player);
                if (!player.addedToChunk) continue;
                world.getChunkFromChunkCoords(player.chunkCoordX, player.chunkCoordZ)
                    .removeEntity(player);
                player.addedToChunk = false;
            }
            world.playerEntities.removeAll(players);
        }
        for (EmbeddedChannel channel : channels) {
            channel.close();
            Object packet;
            while ((packet = channel.readOutbound()) != null) ReferenceCountUtil.release(packet);
        }
        MinecraftServer server = MinecraftServer.getServer();
        if (tickets != null) tickets.onWorldUnload(false, server != null && server.isServerRunning());
    }
}
