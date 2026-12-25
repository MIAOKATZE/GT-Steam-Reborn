// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.commands;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.MathHelper;
import net.minecraft.util.StatCollector;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

import com.miaokatze.gtsr.common.dimension.framework.DimensionRegistrar;
import com.miaokatze.gtsr.common.dimension.framework.GTSRDimTeleporter;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.RuinSite;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.NavigatorNetwork;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterCatalog;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterPlanner;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRollout;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.MegaTreeAnchors;
import com.miaokatze.gtsr.config.Config;

/** Both commands use the same bounded lookup; teleport arrives above the world's build ceiling. */
public final class RuinLocateCommand {

    private static final int TELEPORT_Y = 260;
    private static final String[] CHINESE_NAMES = { "崩垣铸造战场", "巢识沉降工厂", "锅炉圣所", "织网工坊", "裂弦哨塔", "镜铠兵营", "共振钟站", "铁路扳道室",
        "河岸泵房", "幸存者工棚", "沿岸吊机", "熄火祭坛", "战壕急救站", "灰烬焚炭窑", "裂隙观测所", "旧道地磅", "阀门检修院", "根木档案亭", "根木采液架", "沼泽栈桥", "旧道朝圣拱",
        "断轨信号桥", "菌覆储藏窖", "锅炉礼拜堂", "断裂输水渠", "齿轮花园", "探路者驿营" };

    private RuinLocateCommand() {}

    public static boolean handles(String name) {
        return "locate".equalsIgnoreCase(name) || "tplocate".equalsIgnoreCase(name);
    }

    public static List<String> names() {
        List<String> result = new ArrayList<>();
        result.addAll(RemasterRollout.activeIds());
        return result;
    }

    public static int kindFor(String input) {
        String name = input.trim()
            .replace(' ', '_')
            .toLowerCase(Locale.ROOT);
        if (name.startsWith("echo_")) name = name.substring(5);
        if ("hanging_great_tree".equals(name) || "垂天巨树".equals(name) || "遗忘之湖".equals(name)) return 27;
        for (int kind = 0; kind < RuinSite.NAMES.length; kind++) {
            if (RuinSite.NAMES[kind].equals(name) || CHINESE_NAMES[kind].equals(name)
                || StatCollector.translateToLocal("lore.entry.structures." + RuinSite.NAMES[kind] + ".title")
                    .replace(' ', '_')
                    .equalsIgnoreCase(name))
                return kind;
        }
        return -1;
    }

    public static void execute(ICommandSender sender, String[] args) {
        if (args.length < 2 || "A".equalsIgnoreCase(args[1]) || "B".equalsIgnoreCase(args[1]))
            throw new WrongUsageException("gtsr.command.locate_usage", args[0]);
        StringBuilder requested = new StringBuilder(args[1]);
        for (int i = 2; i < args.length; i++) requested.append(' ')
            .append(args[i]);
        int kind = kindFor(requested.toString());
        String requestedId = kind >= 0 && kind < 27 ? RuinSite.NAMES[kind]
            : requested.toString()
                .trim()
                .replace(' ', '_')
                .toLowerCase(Locale.ROOT);
        if (kind < 0 && !RemasterCatalog.ids()
            .contains(requestedId)) throw new WrongUsageException("未知遗址：" + requested + "；请使用 Tab 选择名称");
        if (kind == 27) requestedId = "forgotten_lake_court";
        if (!RemasterRollout.isActive(requestedId)) {
            say(sender, "该结构已暂停开放；目前仅开放铸造战场、沉降工厂与垂天巨树三个标准场景。");
            return;
        }
        if ("forgotten_lake_court".equals(requestedId)) kind = 27;
        int dimension = Config.prosperityDimId;
        if (dimension < 0 || !Config.planDimension.prosperityDimension
            || DimensionRegistrar.defForDimension(dimension) == null) {
            say(sender, "繁荣蒸汽失落维度未启用，无法定位。");
            return;
        }
        EntityPlayerMP player = CommandBase.getCommandSenderAsPlayer(sender);
        if (player.worldObj.isRemote) return;
        WorldServer loaded = DimensionManager.getWorld(dimension);
        // All dimension worlds share the save's world seed. Query does not initialize a dimension.
        long seed = loaded == null ? MinecraftServer.getServer()
            .worldServerForDimension(0)
            .getSeed() : loaded.getSeed();
        int ox = MathHelper.floor_double(player.posX), oz = MathHelper.floor_double(player.posZ);
        final String id = requestedId;
        final WorldServer queryWorld = loaded;
        final boolean teleport = "tplocate".equalsIgnoreCase(args[0]);
        if (!NavigatorNetwork.submitLocate(player, beginNearest(seed, id, ox, oz, queryWorld), location -> {
            if (queryWorld != null && DimensionManager.getWorld(dimension) != queryWorld) {
                say(sender, "定位目标维度已卸载，请重新查询。");
                return;
            }
            finish(sender, player, id, teleport, dimension, queryWorld, ox, oz, location);
        })) say(sender, "定位查询繁忙，请稍后重试。");
    }

    private static void finish(ICommandSender sender, EntityPlayerMP player, String requestedId, boolean teleport,
        int dimension, WorldServer destinationWorld, int ox, int oz, Location location) {
        if (location == null) {
            say(sender, "搜索范围内未找到该结构，请换一个探索位置后重试。");
            return;
        }
        int x = location.x, z = location.z;
        String display = displayName(requestedId);
        say(
            sender,
            "搜索范围内最近的" + display
                + "：入口 X="
                + x
                + "，Z="
                + z
                + "，距离约 "
                + Math.round(Math.hypot(x - (double) ox, z - (double) oz))
                + " 格。");
        if (!teleport) return;
        if (destinationWorld == null) {
            DimensionManager.initDimension(dimension);
            destinationWorld = DimensionManager.getWorld(dimension);
        }
        if (destinationWorld == null) {
            say(sender, "维度初始化失败，未移动玩家。");
            return;
        }
        final int tx = x, ty = TELEPORT_Y, tz = z;
        final WorldServer destination = destinationWorld;
        if (player.dimension != dimension) {
            player.mcServer.getConfigurationManager()
                .transferPlayerToDimension(player, dimension, new GTSRDimTeleporter(destination) {

                    @Override
                    public void placeInPortal(Entity entity, double a, double b, double c, float yaw) {
                        entity.setLocationAndAngles(tx + .5, ty, tz + .5, yaw, 0F);
                        entity.motionX = entity.motionY = entity.motionZ = 0;
                    }
                });
        }
        player.playerNetServerHandler.setPlayerLocation(tx + .5, ty, tz + .5, player.rotationYaw, 0F);
        player.motionX = player.motionY = player.motionZ = 0;
        player.fallDistance = 0;
        say(sender, "已传送至" + display + "定位坐标上空（" + tx + "，" + ty + "，" + tz + "）。");
    }

    /** Shared read-only bounded lookup. Never loads or generates a dimension. */
    public static Location nearest(long seed, String id, int ox, int oz, WorldServer loaded) {
        Lookup lookup = beginNearest(seed, id, ox, oz, loaded);
        while (!lookup.done()) lookup.step();
        return lookup.result();
    }

    public static Lookup beginNearest(long seed, String id, int ox, int oz, WorldServer loaded) {
        return new Lookup(seed, id, ox, oz, loaded);
    }

    /** Read-only world predicates and save-anchor resolution run only on the caller's server thread. */
    public static final class Lookup {

        private final long seed;
        private final String id;
        private final int ox, oz;
        private final WorldServer loaded;
        private final RemasterPlanner.NearestSearch search;
        private final GTSRVoronoiRiverField.ArrivalSearch river;
        private boolean done;
        private Location result;

        private Lookup(long seed, String id, int ox, int oz, WorldServer loaded) {
            this.seed = seed;
            this.id = id;
            this.ox = ox;
            this.oz = oz;
            this.loaded = loaded;
            done = !names().contains(id);
            river = !done && "forgotten_lake_court".equals(id)
                ? GTSRVoronoiRiverField.beginNearestArrival(seed, ox, oz, this::courtFits)
                : null;
            search = done || river != null ? null
                : RemasterPlanner.beginNearest(
                    seed,
                    id,
                    ox,
                    oz,
                    12,
                    s -> loaded == null
                        || com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterWorldgen.allowed(loaded, s));
        }

        public boolean done() {
            return done;
        }

        public Location result() {
            return result;
        }

        /** New courts need the whole approach and rooms. Recorded older courts keep their dry shore. */
        private boolean courtFits(int ax, int az) {
            return GTSRVoronoiRiverField.ArrivalSearch.fitsWorld(ax, az, MegaTreeAnchors.CANOPY_RADIUS)
                || legacyCourt(ax, az);
        }

        private boolean legacyCourt(int ax, int az) {
            return loaded != null && ForgottenLakeEncounterData.get(loaded)
                .layoutVersion(ForgottenLakeEncounterStructure.encounterId(loaded, ax, az)) != 4;
        }

        /** A compass can point at the planned pier without loading it. Commands keep the safe dry shore. */
        public Location compassResult() {
            if (river == null || result == null || loaded == null) return result;
            int[] center = river.center();
            if (legacyCourt(center[0], center[1])) return result;
            return new Location(center[0] + ForgottenLakeEncounterData.WEST_LANDING_X, center[1]);
        }

        public void step() {
            if (done) return;
            if (river != null) {
                if (!river.done()) {
                    river.step();
                    return;
                }
                int[] target = river.result();
                result = target == null ? null : new Location(target[0], target[1]);
            } else {
                if (!search.done()) {
                    search.step();
                    return;
                }
                RemasterSite site = search.result();
                if (loaded != null) {
                    RemasterData data = RemasterData.get(loaded);
                    if (site != null) {
                        RemasterSite saved = data.site(site.id());
                        if (saved != null) site = saved;
                    }
                    RemasterSite saved = data.nearestExisting(seed, id, ox, oz);
                    if (RemasterRollout.allowsGeneration(saved)
                        && (site == null || distance(saved, ox, oz) < distance(site, ox, oz))) site = saved;
                }
                result = site == null ? null : new Location(site.entryX(), site.entryZ());
            }
            done = true;
        }
    }

    public static String displayName(String id) {
        String key = "forgotten_lake_court".equals(id) ? "lore.chapter.hanging_great_tree.title"
            : "lore.entry.structures." + id + ".title";
        return StatCollector.translateToLocal(key);
    }

    public static final class Location {

        public final int x, z;

        public Location(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    private static double distance(RemasterSite s, int x, int z) {
        double dx = s.entryX() - (double) x, dz = s.entryZ() - (double) z;
        return dx * dx + dz * dz;
    }

    private static void say(ICommandSender sender, String message) {
        sender.addChatMessage(new ChatComponentText(message));
    }
}
