// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.crossmod.bq;

import static com.miaokatze.gtsr.crossmod.bq.BqCompat.MANAGED_QUEST_HIGH;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtsr.Tags;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.dimension.prosperity.fluid.ProsperityFluidContainers;
import com.miaokatze.gtsr.config.Config;
import com.miaokatze.gtsr.main.GTSteamReborn;
import com.miaokatze.miaokatzecore.api.bq.QuestDefinitionPreflight;
import com.miaokatze.miaokatzecore.api.bq.QuestPackPreflight;
import com.miaokatze.miaokatzecore.api.bq.QuestProgressRecovery;
import com.miaokatze.miaokatzecore.api.io.AtomicFilePublisher;

import betterquesting.api.properties.NativeProps;
import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.IQuestLine;
import betterquesting.api.storage.BQ_Settings;
import betterquesting.api.utils.NBTConverter;
import betterquesting.api2.utils.ParticipantInfo;
import betterquesting.handlers.SaveLoadHandler;
import betterquesting.questing.QuestDatabase;
import betterquesting.questing.QuestInstance;
import betterquesting.questing.QuestLine;
import betterquesting.questing.QuestLineDatabase;
import betterquesting.questing.QuestLineEntry;
import bq_standard.tasks.TaskRetrieval;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import gregtech.api.enums.Materials;
import gregtech.api.util.GTUtility;

/**
 * BetterQuesting 运行时任务注入器。
 * <p>
 * 本 mod 内全部 betterquesting 类型引用都收敛在这一个类中，
 * 且只在 {@link BqCompat#isBqLoaded()} 为 true 时才会被类加载
 * （BQ 缺席环境下本类永不加载，无需 @Optional 字节码剥离）。
 * <p>
 * 挂载点：CommonProxy.serverStarted（FMLServerStartedEvent，整波 ServerStarting
 * 结束、tick 与玩家登录前）。@Mod 声明 after:betterquesting 保证 BQ 的 default
 * load（clear 后从 config 重载）已同步完成，本注入器在其后做幂等追加，不会被清库。
 * 专用服根因：GTNH 2.9.0-beta-3 专用服上 dreamcraft 会在同波次更晚的
 * FMLServerStartingEvent 因 "Modpack has been updated" 整库重载默认任务库，
 * 同波次注入被覆盖，故迁移至 ServerStarted（BQ 3.8.84 全源码零
 * FMLServerStartedEvent 订阅，该阶段无 BQ 写库方，注入不被覆盖）。
 * <p>
 * 流程（照抄 BQ 官方装载路径 QuestCommandDefaults.load 的同构形状）：
 * <ol>
 * <li>读 assets/gtsr/bqquests/index.json 清单（规避 1.7.10 jar 目录枚举）</li>
 * <li>整包预检：逐文件解析、UUID/前置身份与清单一致性校验，再以脱离数据库的实例验证 BQ 定义解析；失败不写库</li>
 * <li>任务与任务线幂等 get-or-create 装载（get(id)==null 才 new + readFromNBT）</li>
 * <li>QuestLineEntry 挂线（未挂才 put）与 QuestLineDatabase.setOrderIndex</li>
 * <li>版本戳对账（世界目录 gtsr-injected.json vs Tags.VERSION 和定义修订号）：不一致时执行
 * 「定义刷新」——快照进度→重读定义→merge 回填，完成/领取状态保留，
 * 挂线坐标及章节文案同步更新；原生世界保存后读回定义与坐标，验证通过再写版本戳。
 * 由此实现「新任务覆盖老任务」：发新版只需替换 jar，玩家免手动迁移</li>
 * <li>剪枝（无条件执行）：仅摘除 GTSR 线上已删除的 GTSR 任务；未被任何其他线引用时才
 * 移出任务数据库。外部任务/任务线只做 get-or-create，不覆盖定义、坐标或排序</li>
 * <li>进度回填：仅对本次补建任务先重放 QuestProgress.json，再逐玩家 merge=true 重放目录记录
 * （对抗 default load 对"库内不存在任务"进度的静默丢弃；不覆盖已存任务的当前进度）</li>
 * <li>前排有序规则收尾（gtsr→gtswn→gtit 依存在线序位 setOrderIndex）</li>
 * <li>标记定义需要保存；远程玩家由 BQ 原生登录同步接收定义与进度</li>
 * </ol>
 */
public final class BqQuestInjector {

    /** jar 内任务清单资源路径（index 声明文件树，规避 1.7.10 jar 目录枚举坑） */
    private static final String ROOT = "assets/gtsr/bqquests/";
    private static final String INDEX_RESOURCE = ROOT + "index.json";

    /** 世界侧版本戳文件名（位于 BQ_Settings.curWorldDir 下），记录最近一次注入所用定义版本 */
    private static final String STAMP_FILE_NAME = "gtsr-injected.json";

    /** Refresh bundled definitions even when the Mod version matches. */
    private static final int DEFINITION_REVISION = 14;
    private static final long MAX_DATABASE_BYTES = 64L * 1024 * 1024;

    /**
     * 前排有序常量表（规范 §6 条款 10，2026-09-07 拍板 gtsr→gtswn→gtit）。
     * 值为任务线 UUID 高 32 位（ASCII 记忆 GTSR/GTWN/GTIT）；仅重排表内命中线，官方线零写入。
     */
    private static final long[] FRONT_ORDER_UUID_HIGH = { 0x47545352L, // gtsr
        0x4754574eL, // gtswn
        0x47544954L // gtit
    };

    private static PendingDefinitionCommit pendingCommit;
    private static boolean verifierRegistered;

    private BqQuestInjector() {}

    /** BQ's NORMAL overworld save handler waits for its writes before LOWEST runs. */
    public static final class CommitVerifier {

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void saved(WorldEvent.Save event) {
            if (!event.world.isRemote && event.world.provider.dimensionId == 0) verifyDefinitionCommit();
        }
    }

    static void verifyDefinitionCommit() {
        PendingDefinitionCommit pending = pendingCommit;
        if (pending == null || !pending.world.equals(BQ_Settings.curWorldDir)) return;
        Path database = pending.world.toPath()
            .resolve("QuestDatabase.json");
        try {
            if (Files.size(database) > MAX_DATABASE_BYTES) throw new IOException("Oversized BQ database");
            try (Reader reader = Files.newBufferedReader(database, StandardCharsets.UTF_8)) {
                NBTTagCompound disk = NBTConverter.JSONtoNBT_Object(
                    new JsonParser().parse(reader)
                        .getAsJsonObject(),
                    new NBTTagCompound(),
                    true);
                if (!disk.hasKey("questDatabase", 9) || !disk.hasKey("questLines", 9)
                    || !pending.expected.equals(snapshot(disk))) {
                    throw new IOException("Saved BQ database does not contain the pending GTSR definitions");
                }
            }
            writeStamp(Tags.VERSION);
            pendingCommit = null;
        } catch (IOException | RuntimeException failure) {
            // BQ clears dirty after a save attempt even when the disk write did not complete.
            SaveLoadHandler.INSTANCE.markDirty();
            GTSteamReborn.LOG.warn("[BQ] GTSR definition stamp pending; retry on world save or restart", failure);
        }
    }

    private static NBTTagCompound snapshot(NBTTagCompound database) {
        NBTTagCompound snapshot = new NBTTagCompound();
        snapshot.setTag("questDatabase", ownedRecords(database.getTagList("questDatabase", 10)));
        NBTTagCompound chapters = new NBTTagCompound();
        NBTTagList lines = database.getTagList("questLines", 10);
        for (int i = 0; i < lines.tagCount(); i++) {
            NBTTagCompound line = lines.getCompoundTagAt(i);
            if (line.getLong("questLineIDHigh") != MANAGED_QUEST_HIGH) continue;
            NBTTagCompound props = line.getCompoundTag("properties")
                .getCompoundTag("betterquesting");
            NBTTagCompound chapter = new NBTTagCompound();
            chapter.setString("name", props.getString("name"));
            chapter.setString("desc", props.getString("desc"));
            chapter.setInteger("order", line.getInteger("order"));
            chapter.setTag("quests", ownedRecords(line.getTagList("quests", 10)));
            chapters.setTag(new UUID(MANAGED_QUEST_HIGH, line.getLong("questLineIDLow")).toString(), chapter);
        }
        snapshot.setTag("questLines", chapters);
        return snapshot;
    }

    private static NBTTagCompound ownedRecords(NBTTagList records) {
        NBTTagCompound owned = new NBTTagCompound();
        for (int i = 0; i < records.tagCount(); i++) {
            NBTTagCompound record = records.getCompoundTagAt(i);
            if (record.getLong("questIDHigh") == MANAGED_QUEST_HIGH) {
                owned.setTag(new UUID(MANAGED_QUEST_HIGH, record.getLong("questIDLow")).toString(), record.copy());
            }
        }
        return owned;
    }

    private static final class PendingDefinitionCommit {

        private final File world;
        private final NBTTagCompound expected;

        private PendingDefinitionCommit(File world, NBTTagCompound expected) {
            this.world = world;
            this.expected = expected;
        }
    }

    /**
     * 任务注入入口（serverStarted，整波 ServerStarting 结束后、tick 与玩家登录前）。
     * <p>
     * 双哨兵加固：BqCompat 探测标志 + Loader.isModLoaded 二次确认；
     * {@code BQ_Settings.curWorldDir != null} 表示 BQ 已完成世界装载流程，
     * 任何一项不满足即静默返回（BQ 缺席环境零副作用）。
     * 整体 try-catch 兜底：注入失败不影响 GTSR 主功能。
     */
    public static void inject() {
        if (!BqCompat.isBqLoaded() || !Loader.isModLoaded("betterquesting")) {
            return;
        }
        if (BQ_Settings.curWorldDir == null) {
            GTSteamReborn.LOG.warn("[BQ] curWorldDir 未就绪（BQ 世界装载未完成），跳过本次任务注入");
            return;
        }
        if (pendingCommit != null && !pendingCommit.world.equals(BQ_Settings.curWorldDir)) pendingCommit = null;
        try {
            JsonObject index = readJsonResource(INDEX_RESOURCE);
            if (index == null) {
                GTSteamReborn.LOG.warn("[BQ] 未找到任务清单 {}，跳过任务注入", INDEX_RESOURCE);
                return;
            }
            JsonArray lines = index.getAsJsonArray("questLines");
            if (lines == null) {
                GTSteamReborn.LOG.warn("[BQ] 任务清单缺少 questLines 数组，跳过任务注入");
                return;
            }
            // A missing/corrupt asset is not an intentional deletion. Resolve and validate the
            // entire pack before changing live definitions, pruning entries, or stamping success.
            Map<String, NBTTagCompound> resources = readDefinitions(lines);
            Map<UUID, Integer> chapterOrder = new HashMap<>();
            Set<UUID> pruneCandidates = new HashSet<>();
            Set<UUID> progressTargets = new HashSet<>();
            int questCount = 0;
            int refreshedCount = 0;
            int prunedCount = 0;
            int lineCreatedCount = 0;
            int skippedCount = 0;
            // 版本戳对账：版本变化（含老世界无戳）→ 刷新 GTSR 自有任务的定义与挂线坐标
            boolean refresh = isDefinitionRefreshNeeded();
            for (int i = 0; i < lines.size(); i++) {
                int[] r = loadQuestLine(
                    lines.get(i)
                        .getAsJsonObject(),
                    refresh,
                    resources,
                    chapterOrder,
                    pruneCandidates,
                    progressTargets);
                questCount += r[0];
                refreshedCount += r[1];
                prunedCount += r[2];
                lineCreatedCount += r[3];
                skippedCount += r[4];
            }
            // Loading all lines first also preserves quests moved between lines in this update.
            for (UUID id : pruneCandidates) {
                boolean referenced = QuestLineDatabase.INSTANCE.values()
                    .stream()
                    .anyMatch(line -> line.get(id) != null);
                if (!referenced) QuestDatabase.INSTANCE.remove(id);
            }
            restoreProgress(progressTargets);
            // Keep native task types during recovery. Reinstall the transient matcher even on a stamped restart.
            for (NBTTagCompound definition : resources.values()) {
                if (definition.getLong("questIDHigh") != MANAGED_QUEST_HIGH || !definition.hasKey("tasks", 9)) continue;
                UUID id = new UUID(MANAGED_QUEST_HIGH, definition.getLong("questIDLow"));
                installCellDetections(QuestDatabase.INSTANCE.get(id), definition);
            }
            int frontOrdered = applyFrontOrder(chapterOrder);
            if (refresh) {
                NBTTagCompound live = new NBTTagCompound();
                live.setTag("questDatabase", QuestDatabase.INSTANCE.writeToNBT(new NBTTagList(), null));
                live.setTag("questLines", QuestLineDatabase.INSTANCE.writeToNBT(new NBTTagList(), null));
                if (!verifierRegistered) {
                    MinecraftForge.EVENT_BUS.register(new CommitVerifier());
                    verifierRegistered = true;
                }
                pendingCommit = new PendingDefinitionCommit(BQ_Settings.curWorldDir, snapshot(live));
            }
            // 启动时不排队广播：迟到的全书定义包会清空单机共享任务库的进度。
            // 本机直接共享数据库，远程玩家由 BQ 原生登录同步接收定义与进度。
            SaveLoadHandler.INSTANCE.markDirty();
            GTSteamReborn.LOG.info(
                "[BQ] 任务注入完成（serverStarted）：任务线总数 {}（线新建 {}），任务新建 {}，跳过 {}，删除 {}，定义刷新 {}{}，"
                    + "前排任务线 {}；新建>0 即疑似被第三方整库重载覆盖后重建",
                lines.size(),
                lineCreatedCount,
                questCount,
                skippedCount,
                prunedCount,
                refreshedCount,
                refresh ? "（对齐版本 " + Tags.VERSION + "）" : "",
                frontOrdered);
        } catch (Throwable t) {
            GTSteamReborn.LOG.error("[BQ] 任务注入失败（不影响 GTSR 主功能）", t);
        }
    }

    /** One native pack per import. Never merge a partial loose override with a different archived revision. */
    private static Map<String, NBTTagCompound> readDefinitions(JsonArray lines) throws IOException {
        ClassLoader loader = BqQuestInjector.class.getClassLoader();
        boolean loose = loader.getResource(ROOT + "Quests/") != null
            || loader.getResource(ROOT + "QuestLines/") != null;
        InputStream archive = loose ? null : loader.getResourceAsStream(ROOT + "leaves.zip");
        if (archive == null) return prepareResources(lines, BqQuestInjector::readNbtResource);

        // Store only bytes until Core requests a path in manifest order. No world or pack cache survives preflight.
        Map<String, byte[]> leaves = new HashMap<>();
        int remaining = 32 * 1024 * 1024;
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(archive))) {
            DataInputStream input = new DataInputStream(zip);
            for (ZipEntry leaf; (leaf = zip.getNextEntry()) != null;) {
                String path = leaf.getName();
                long length = leaf.getSize();
                if (leaf.isDirectory() && length == 0) continue;
                if (leaf.getMethod() != ZipEntry.STORED || length <= 0
                    || length > remaining
                    || length > 4 * 1024 * 1024
                    || leaves.size() >= 8192
                    || !(path.startsWith(ROOT + "Quests/") || path.startsWith(ROOT + "QuestLines/"))
                    || !path.endsWith(".json")
                    || path.contains("/../")
                    || path.indexOf('\\') >= 0
                    || leaves.containsKey(path)) throw new IOException("Invalid BQ archive entry: " + path);
                byte[] bytes = new byte[(int) length];
                input.readFully(bytes);
                zip.closeEntry();
                leaves.put(path, bytes);
                remaining -= bytes.length;
            }
        }
        if (leaves.isEmpty()) throw new IOException("Empty BQ archive");
        return prepareResources(lines, path -> {
            byte[] bytes = leaves.get(path);
            if (bytes == null) throw new IllegalStateException("Missing BQ archive entry: " + path);
            return definition(readJsonResource(path, new ByteArrayInputStream(bytes)));
        });
    }

    /** Preflight custom packs as well as the bundled pack; an explicitly empty entries list is valid. */
    static Map<String, NBTTagCompound> prepareResources(JsonArray lines, Function<String, NBTTagCompound> reader) {
        return QuestPackPreflight.prepareResources(lines, reader);
    }

    /**
     * 装载单条任务线及其下所有任务（全幂等 + 版本化定义刷新）。
     * <p>
     * 装载规则：线 get(id)==null 才 new QuestLine + readFromNBT + put；
     * 任务 get(id)==null 才 new QuestInstance + readFromNBT + put；
     * 线内条目 line.get(questId)==null 才 put(new QuestLineEntry)。
     * <p>
     * 刷新规则（{@code refresh==true}，版本戳对账失败时）：已存在任务重读定义
     * （进度快照→readFromNBT→merge 回填，完成/领取保留），挂线坐标用
     * {@code line.put} 直接替换（UuidDatabase map 语义）。
     * <p>
     * 剪枝规则（无条件执行）：GTSR 线上存在、但清单中已不存在的 GTSR 任务摘线；
     * 全部线装载后确认没有其他线引用才从数据库移除。外部 UUID 的任务和线不剪枝。
     *
     * @param lineSpec index.json 中该线的声明对象
     * @param refresh  是否对已存在任务执行定义刷新
     * @return int[]{本次新建任务数, 本次刷新定义任务数, 本次剪枝删除任务数, 线新建(0/1), 本次跳过任务数}
     */
    private static int[] loadQuestLine(JsonObject lineSpec, boolean refresh, Map<String, NBTTagCompound> resources,
        Map<UUID, Integer> chapterOrder, Set<UUID> pruneCandidates, Set<UUID> progressTargets) {
        UUID lineId = new UUID(
            lineSpec.get("idHigh")
                .getAsLong(),
            lineSpec.get("idLow")
                .getAsLong());
        int orderIndex = lineSpec.get("orderIndex")
            .getAsInt();

        IQuestLine line = QuestLineDatabase.INSTANCE.get(lineId);
        boolean managedLine = lineId.getMostSignificantBits() == MANAGED_QUEST_HIGH;
        boolean lineCreated = false;
        if (line == null) {
            NBTTagCompound lineTag = resources.get(
                lineSpec.get("lineFile")
                    .getAsString());
            line = new QuestLine();
            line.readFromNBT(lineTag);
            QuestLineDatabase.INSTANCE.put(lineId, line);
            lineCreated = true;
        } else if (refresh && managedLine) {
            IQuestLine definition = new QuestLine();
            definition.readFromNBT(
                resources.get(
                    lineSpec.get("lineFile")
                        .getAsString()));
            line.setProperty(NativeProps.NAME, definition.getProperty(NativeProps.NAME));
            line.setProperty(NativeProps.ICON, definition.getProperty(NativeProps.ICON));
            line.setProperty(NativeProps.DESC, definition.getProperty(NativeProps.DESC));
        }
        // Existing foreign/custom lines are get-or-create only; do not reorder another pack.
        if (managedLine) chapterOrder.put(lineId, orderIndex);
        else if (lineCreated) QuestLineDatabase.INSTANCE.setOrderIndex(lineId, orderIndex);

        int created = 0;
        int refreshed = 0;
        int skipped = 0;
        Set<UUID> expected = new HashSet<>();
        JsonArray entries = lineSpec.getAsJsonArray("entries");
        for (int i = 0; i < entries.size(); i++) {
            JsonObject entry = entries.get(i)
                .getAsJsonObject();
            NBTTagCompound questTag = resources.get(
                entry.get("questFile")
                    .getAsString());
            // The entire pack has already passed Core's strict ID/type preflight.
            UUID questId = new UUID(questTag.getLong("questIDHigh"), questTag.getLong("questIDLow"));
            expected.add(questId);
            IQuest existing = QuestDatabase.INSTANCE.get(questId);
            if (existing == null) {
                // Only missing definitions lose their progress during BQ's default reload.
                // Existing quests already have authoritative in-memory progress (including
                // resets/claims made by earlier startup handlers). Never replay older disk
                // records over that state, even when the UUID belongs to this pack.
                if (questId.getMostSignificantBits() == MANAGED_QUEST_HIGH) progressTargets.add(questId);
                IQuest quest = hadFluidTasks(questId) ? new CellProgressQuest(questTag) : new QuestInstance();
                quest.readFromNBT(questTag);
                QuestDatabase.INSTANCE.put(questId, quest);
                created++;
            } else if (refresh && questId.getMostSignificantBits() == MANAGED_QUEST_HIGH) {
                // 版本升级：重读定义（名称/描述/前置/奖励/任务），玩家进度保留
                refreshDefinition(existing, questTag);
                refreshed++;
            } else {
                // 已存在且无需刷新：幂等跳过（用于对账日志判读库是否被第三方整库重载）
                skipped++;
            }
            // 任务必须挂线（/bq_admin purge_hidden_quests 会清未挂线任务）：未挂才 put；
            // 已挂线且刷新中则替换条目以同步编辑器坐标
            if (line.get(questId) == null
                || (refresh && managedLine && questId.getMostSignificantBits() == MANAGED_QUEST_HIGH)) {
                NBTTagCompound entryTag = resources.get(
                    entry.get("entryFile")
                        .getAsString());
                line.put(questId, new QuestLineEntry(entryTag));
            }
        }
        // Only remove owned stale entries. Foreign editor-added quests and quests shared with
        // another line must survive; global deletion waits until all declared lines are loaded.
        int pruned = 0;
        List<UUID> stale = line.orderedEntries()
            .map(Map.Entry::getKey)
            .filter(id -> managedLine && id.getMostSignificantBits() == MANAGED_QUEST_HIGH && !expected.contains(id))
            .collect(Collectors.toList());
        for (UUID id : stale) {
            line.remove(id);
            pruneCandidates.add(id);
            pruned++;
        }
        if (pruned > 0) {
            GTSteamReborn.LOG.info("[BQ] 任务线 {} 清理已删除任务 {} 个: {}", lineId, pruned, stale);
        }
        if (lineCreated || created > 0 || refreshed > 0) {
            GTSteamReborn.LOG.info("[BQ] 任务线 {} 装载：线新建={}，新任务={}，刷新定义={}", lineId, lineCreated, created, refreshed);
        }
        return new int[] { created, refreshed, pruned, lineCreated ? 1 : 0, skipped };
    }

    /**
     * 前排有序规则（注入收尾、保存定义之前执行一次）。
     * 按常量表序扫描 QuestLineDatabase.INSTANCE.keySet()，UUID 命名空间命中库内
     * 已存在线者依存在线序位 i（命中才递增，缺线无空洞）setOrderIndex(lineId, i)；
     * setOrderIndex 为 remove+clamp-insert（QuestLineDatabase.java:84-87），幂等收敛，
     * 最后执行者定最终序。禁用 setOrderedEntries（其首行整库 clear）。
     * 远程玩家的顺序由 BQ 原生登录同步携带的 order 列表镜像。
     *
     * @return 实际 setOrderIndex 的线数（计数日志用）
     */
    private static int applyFrontOrder(Map<UUID, Integer> chapterOrder) {
        int applied = 0;
        // UUIDs are permanent save identities. Prefer the manifest order, falling back to UUID for unlisted lines.
        Comparator<UUID> order = Comparator.<UUID>comparingInt(id -> chapterOrder.getOrDefault(id, Integer.MAX_VALUE))
            .thenComparing(Comparator.naturalOrder());
        for (long high : FRONT_ORDER_UUID_HIGH) {
            List<UUID> chapters = QuestLineDatabase.INSTANCE.keySet()
                .stream()
                .filter(id -> id.getMostSignificantBits() == (high << 32))
                .sorted(order)
                .collect(Collectors.toList());
            for (UUID chapter : chapters) {
                QuestLineDatabase.INSTANCE.setOrderIndex(chapter, applied++);
            }
        }
        return applied;
    }

    /**
     * 定义刷新（新任务覆盖老任务的核心步骤）：先快照进度，再重读定义，最后 merge 回填。
     * <p>
     * 完成状态与奖励领取标记整体保留在 completeUsers；子任务进度随快照回填，
     * 若新版定义的任务数量/顺序变化，超出部分的子任务细粒度进度被丢弃
     * （任务级完成与奖励领取不受影响）。
     */
    static void refreshDefinition(IQuest quest, NBTTagCompound defTag) {
        NBTTagCompound progress = quest.writeProgressToNBT(new NBTTagCompound(), null);
        if (hadFluidTasks(NBTConverter.UuidValueType.QUEST.readId(defTag))) {
            migrateCellProgress(progress, defTag.getTagList("tasks", 10));
        }
        quest.readFromNBT(defTag);
        quest.readProgressFromNBT(progress, true);
    }

    private static boolean hadFluidTasks(UUID id) {
        long low = id.getLeastSignificantBits();
        if (id.getMostSignificantBits() != MANAGED_QUEST_HIGH || low != (int) low) return false;
        return switch ((int) low) {
            case 13, 14, 28, 30, 32, 58, 63, 96, 98, 402, 403, 404, 428, 477 -> true;
            default -> false;
        };
    }

    /** BQ restores counters only for matching (index, factory). Both factories use the same int[] envelope. */
    private static void migrateCellProgress(NBTTagCompound progress, NBTTagList tasks) {
        NBTTagList saved = progress.getTagList("tasks", 10);
        for (int i = 0; i < saved.tagCount(); i++) {
            NBTTagCompound old = saved.getCompoundTagAt(i);
            if (!"bq_standard:fluid".equals(old.getString("taskID")) || !old.hasKey("index", 3)) continue;
            for (int j = 0; j < tasks.tagCount(); j++) {
                NBTTagCompound target = tasks.getCompoundTagAt(j);
                if (!target.getBoolean("gtsrCellDetection") || target.getBoolean("consume")
                    || target.getBoolean("autoConsume")
                    || !target.hasKey("index", 3)
                    || target.getInteger("index") != old.getInteger("index")) continue;
                NBTTagList items = target.getTagList("requiredItems", 10);
                NBTTagList users = old.getTagList("userProgress", 10);
                markTaskOwners(old);
                for (int u = 0; u < users.tagCount(); u++) {
                    NBTTagCompound user = users.getCompoundTagAt(u);
                    int[] amounts = user.getIntArray("data");
                    // A native snapshot may share its int[] with the old task. Never mutate that array.
                    int[] cells = new int[items.tagCount()];
                    for (int k = 0; k < Math.min(amounts.length, cells.length); k++) {
                        int count = items.getCompoundTagAt(k)
                            .getInteger("Count");
                        cells[k] = Math.max(0, Math.min(count, amounts[k] / 1000));
                    }
                    user.setIntArray("data", cells);
                }
                old.setString("taskID", "bq_standard:retrieval");
                break;
            }
        }
    }

    private static void markTaskOwners(NBTTagCompound task) {
        NBTTagList completed = task.getTagList("completeUsers", 8);
        for (int u = 0; u < completed.tagCount(); u++) markConverted(completed.getStringTagAt(u));
        markUsers(task.getTagList("userProgress", 10));
    }

    private static void markUsers(NBTTagList users) {
        for (int u = 0; u < users.tagCount(); u++) markConverted(
            users.getCompoundTagAt(u)
                .getString("uuid"));
    }

    private static void markConverted(String player) {
        try {
            SaveLoadHandler.INSTANCE.addDirtyPlayers(UUID.fromString(player));
        } catch (IllegalArgumentException ignored) {
            // As in BQ's TaskBase, one invalid player must not prevent other players loading.
        }
    }

    /** Only for recreated definitions. Both BQ and Core replay recovered tags through this method. */
    static final class CellProgressQuest extends QuestInstance {

        private final NBTTagList targets;

        CellProgressQuest(NBTTagCompound definition) {
            targets = definition.getTagList("tasks", 10);
        }

        @Override
        public void readProgressFromNBT(NBTTagCompound progress, boolean merge) {
            migrateCellProgress(progress, targets);
            super.readProgressFromNBT(progress, merge);
        }
    }

    /** Use BQ's native reader for both typed and compact player records when rebuilding cell quests. */
    static void restoreProgress(Set<UUID> rebuilt) {
        if (rebuilt.isEmpty()) return;
        if (rebuilt.stream()
            .anyMatch(BqQuestInjector::hadFluidTasks)) {
            try {
                Method read = Class.forName("betterquesting.storage.PlayerProgressJson")
                    .getMethod("readRecord", Reader.class, UUID.class);
                restorePlayerFiles(
                    rebuilt,
                    read,
                    read.getReturnType()
                        .getMethod("progress"));
                return;
            } catch (ClassNotFoundException legacy) {
                // GTNH 2.9.0–2.9.2 only support typed NBT.
            } catch (ReflectiveOperationException failure) {
                GTSteamReborn.LOG.warn("[BQ] Cannot load native player progress reader", failure);
            }
        }
        GTSteamReborn.LOG
            .info("[BQ] Progress recovery: {}", QuestProgressRecovery.restore(BQ_Settings.curWorldDir, rebuilt));
    }

    private static void restorePlayerFiles(Set<UUID> rebuilt, Method read, Method progress) {
        // Legacy aggregate first, then merge each player's newer record.
        File aggregate = new File(BQ_Settings.curWorldDir, "QuestProgress.json");
        List<File> sources = new ArrayList<>();
        if (aggregate.isFile()) sources.add(aggregate);
        File[] files = new File(BQ_Settings.curWorldDir, "QuestProgress").listFiles();
        if (files != null) for (File file : files) {
            if (file.isFile() && file.getName()
                .endsWith(".json")) sources.add(file);
        }
        for (File file : sources) {
            String name = file.getName();
            try {
                UUID owner = null;
                try {
                    owner = UUID.fromString(name.substring(0, name.length() - 5));
                } catch (IllegalArgumentException legacy) {
                    // Typed records carry their own UUIDs. Compact records require a valid filename.
                }
                String json = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
                if (json.contains("questProgress") || json.contains("questIDHigh")) {
                    JsonObject root = new JsonParser().parse(json)
                        .getAsJsonObject();
                    validateResourceIds(root);
                }
                NBTTagList entries = (NBTTagList) progress.invoke(read.invoke(null, new StringReader(json), owner));
                NBTTagList selected = new NBTTagList();
                for (int i = 0; i < entries.tagCount(); i++) {
                    NBTTagCompound entry = entries.getCompoundTagAt(i);
                    if (!entry.hasKey("questIDHigh", 4) || !entry.hasKey("questIDLow", 4))
                        throw new IOException("Invalid BQ progress identity");
                    UUID id = NBTConverter.UuidValueType.QUEST.readId(entry);
                    if (rebuilt.contains(id)) selected.appendTag(entry);
                }
                if (selected.tagCount() > 0) {
                    QuestDatabase.INSTANCE.readProgressFromNBT(selected, !file.equals(aggregate));
                    if (owner != null) SaveLoadHandler.INSTANCE.addDirtyPlayers(owner);
                    else for (int i = 0; i < selected.tagCount(); i++) {
                        NBTTagCompound record = selected.getCompoundTagAt(i);
                        markUsers(record.getTagList("completed", 10));
                        NBTTagList tasks = record.getTagList("tasks", 10);
                        for (int j = 0; j < tasks.tagCount(); j++) markTaskOwners(tasks.getCompoundTagAt(j));
                    }
                }
            } catch (IOException | ReflectiveOperationException | RuntimeException failure) {
                GTSteamReborn.LOG.warn("[BQ] Cannot recover player progress from {}", name, failure);
            }
        }
    }

    private static void installCellDetections(IQuest quest, NBTTagCompound definition) {
        if (quest == null) return;
        NBTTagList tasks = definition.getTagList("tasks", 10);
        for (int i = 0; i < tasks.tagCount(); i++) {
            NBTTagCompound task = tasks.getCompoundTagAt(i);
            if (!task.getBoolean("gtsrCellDetection") || !task.hasKey("index", 3)) continue;
            int index = task.getInteger("index");
            var storage = quest.getTasks();
            if (!(storage.getValue(index) instanceof TaskRetrieval original)
                || original.getClass() != TaskRetrieval.class
                || original.consume
                || original.autoConsume) continue;
            CellDetection replacement = new CellDetection(original);
            if (!replacement.valid()) continue;
            storage.removeID(index);
            storage.add(index, replacement);
        }
    }

    /**
     * Retain BQ's retrieval factory ID, integer cell counts and progress indices. TaskFluid changes the
     * unit to mB and 3.8.96's observation station path counts an extra container. Both detection paths
     * below pass only matched full cells to the native, non-consuming detector. No inventory writes.
     */
    private static final class CellDetection extends TaskRetrieval {

        private static final ItemStack[] NONE = new ItemStack[0];
        private final Item universal = ProsperityFluidContainers.emptyCell(1)
            .getItem();
        private final FluidStack[] fluids;

        CellDetection(TaskRetrieval original) {
            readFromNBT(original.writeToNBT(new NBTTagCompound()));
            readProgressFromNBT(original.writeProgressToNBT(new NBTTagCompound(), null), false);
            fluids = new FluidStack[requiredItems.size()];
            for (int i = 0; i < fluids.length; i++) fluids[i] = GTUtility.getFluidForFilledItem(
                requiredItems.get(i)
                    .getBaseStack(),
                true);
        }

        boolean valid() {
            for (FluidStack fluid : fluids) if (fluid == null || fluid.amount != 1000) return false;
            return fluids.length > 0;
        }

        private void collect(ItemStack input, List<ItemStack> matches) {
            if (input == null || input.stackSize <= 0) return;
            FluidStack contents = null;
            for (int i = 0; i < fluids.length; i++) {
                ItemStack target = requiredItems.get(i)
                    .getBaseStack();
                if (input.getItem() != universal && !input.isItemEqual(target)) continue;
                if (contents == null) {
                    contents = GTUtility.getFluidForFilledItem(input, true);
                    if (contents == null || contents.amount != 1000) return;
                }
                if (!contents.isFluidEqual(fluids[i])) continue;
                matches.add(GTUtility.copyAmountUnsafe(input.stackSize, target));
                return;
            }
        }

        @Override
        public void detect(ParticipantInfo party, Map.Entry<UUID, IQuest> quest) {
            if (consume || isComplete(party.UUID)) return;
            List<ItemStack> matches = new ArrayList<>();
            for (EntityPlayer player : party.ACTIVE_PLAYERS)
                for (int slot = 0; slot < player.inventory.getSizeInventory(); slot++)
                    collect(player.inventory.getStackInSlot(slot), matches);
            super.retrieveItems(party, quest, matches.toArray(NONE));
        }

        @Override
        public void retrieveItems(ParticipantInfo party, Map.Entry<UUID, IQuest> quest, ItemStack[] stacks) {
            if (consume || isComplete(party.UUID)) return;
            List<ItemStack> matches = new ArrayList<>();
            for (ItemStack stack : stacks) collect(stack, matches);
            super.retrieveItems(party, quest, matches.toArray(NONE));
        }
    }

    /**
     * 版本戳判定：缺文件、定义修订旧于当前容器合同，或版本号与当前构建
     * {@link Tags#VERSION} 不同时返回 true；旧任务由原有进度快照/merge 路径更新。
     */
    private static boolean isDefinitionRefreshNeeded() {
        String stamped = readStamp();
        return stamped == null || !stamped.equals(Tags.VERSION);
    }

    /**
     * 读取世界侧版本戳（{@value #STAMP_FILE_NAME}），缺失或解析失败返回 null。
     */
    private static String readStamp() {
        File f = new File(BQ_Settings.curWorldDir, STAMP_FILE_NAME);
        if (!f.isFile()) {
            return null;
        }
        try (BufferedReader br = new BufferedReader(
            new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8),
            1024)) {
            JsonObject o = new JsonParser().parse(br)
                .getAsJsonObject();
            if (!o.has("definitionRevision") || o.get("definitionRevision")
                .getAsInt() != DEFINITION_REVISION) return null;
            if (!o.has("metaIdOffset") || o.get("metaIdOffset")
                .getAsInt() != Config.metaIdOffset) return null;
            return o.has("version") && o.get("version")
                .isJsonPrimitive() ? o.get("version")
                    .getAsString() : null;
        } catch (Exception e) {
            GTSteamReborn.LOG.warn("[BQ] 版本戳读取失败，本次按需要刷新处理", e);
            return null;
        }
    }

    /** Only the verified save callback publishes this stamp in production. */
    private static void writeStamp(String version) throws IOException {
        Path target = BQ_Settings.curWorldDir.toPath()
            .resolve(STAMP_FILE_NAME);
        JsonObject stamp = new JsonObject();
        stamp.addProperty("version", version);
        stamp.addProperty("definitionRevision", DEFINITION_REVISION);
        stamp.addProperty("metaIdOffset", Config.metaIdOffset);
        Files.createDirectories(
            target.toAbsolutePath()
                .getParent());
        AtomicFilePublisher.publishAtomic(
            target,
            new Gson().toJson(stamp)
                .getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 从 classloader 资源读 JSON 并转为 NBTTagCompound。
     * <p>
     * 与 BQ 官方装载同构：{@code NBTConverter.JSONtoNBT_Object(json, tag, format=true)}
     * （"键:类型ID" 后缀在此剥离）。dev（classes 目录）与 prod（jar）行为一致。
     *
     * @param path 资源路径（相对 assets/gtsr/bqquests/ 的完整 classpath 路径）
     * @return NBT 化的定义，资源缺失或解析失败返回 null
     */
    private static NBTTagCompound readNbtResource(String path) {
        return definition(readJsonResource(path));
    }

    private static NBTTagCompound definition(JsonObject json) {
        if (json == null) {
            return null;
        }
        validateResourceIds(json);
        resolveRuntimeTargets(json);
        return NBTConverter.JSONtoNBT_Object(json, new NBTTagCompound(), true);
    }

    private static void validateResourceIds(JsonElement element) {
        QuestDefinitionPreflight.validateJsonIds(element);
    }

    /** Resolve GTSR's bundled fluid, dimension and new-controller targets before BQ reads the definition. */
    private static void resolveRuntimeTargets(JsonElement element) {
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) resolveRuntimeTargets(child);
        } else if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            if (object.has("id:8") && object.has("Damage:2")
                && "gregtech:gt.blockmachines".equals(
                    object.get("id:8")
                        .getAsString())) {
                int meta = object.get("Damage:2")
                    .getAsInt();
                int configuredMeta = ControllerRevision.configuredNewMeta(meta);
                if (meta != configuredMeta) object.addProperty("Damage:2", configuredMeta);
            }
            if (object.has("taskID:8") && "bq_standard:retrieval".equals(
                object.get("taskID:8")
                    .getAsString())
                && object.has("requiredItems:9")) {
                var requirements = object.getAsJsonObject("requiredItems:9")
                    .entrySet();
                if (!requirements.isEmpty() && requirements.stream()
                    .allMatch(
                        entry -> entry.getValue()
                            .isJsonObject()
                            && cellName(
                                entry.getValue()
                                    .getAsJsonObject())
                                != null)) {
                    // The marker stays in the detached definition only. Native BQ saves a normal retrieval task.
                    object.addProperty("gtsrCellDetection:1", 1);
                    object.addProperty("ignoreNBT:1", 0);
                    object.addProperty("partialMatch:1", 1);
                }
            }
            if (object.has("gtsrDimension:8") && "prosperity".equals(
                object.get("gtsrDimension:8")
                    .getAsString())) {
                if (!object.has("taskID:8") || !"bq_standard:location".equals(
                    object.get("taskID:8")
                        .getAsString())) {
                    throw new IllegalStateException("GTSR prosperity dimension marker requires a location task");
                }
                // A disabled/conflicting Prosperity dimension must not turn this into a Nether (-1) task.
                object.addProperty(
                    "dimension:3",
                    Config.prosperityDimId < 0 ? Integer.MAX_VALUE : Config.prosperityDimId);
            }
            String name = cellName(object);
            if (name != null) resolveCell(object, name);
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                resolveRuntimeTargets(entry.getValue());
            }
        }
    }

    private static String cellName(JsonObject object) {
        if (object.has("id:8") && "IC2:itemFluidCell".equals(
            object.get("id:8")
                .getAsString())
            && object.has("tag:10")) {
            JsonObject tag = object.getAsJsonObject("tag:10");
            if (tag.has("Fluid:10") && tag.entrySet()
                .size() == 1) {
                JsonObject fluid = tag.getAsJsonObject("Fluid:10");
                if (fluid.entrySet()
                    .size() == 2 && fluid.has("Amount:3")
                    && fluid.has("FluidName:8")
                    && fluid.get("Amount:3")
                        .getAsBigDecimal()
                        .intValueExact() == 1000)
                    return fluid.get("FluidName:8")
                        .getAsString();
            }
        }
        return rawGasTarget(object);
    }

    private static void resolveCell(JsonObject object, String name) {
        int count = object.get("Count:3")
            .getAsBigDecimal()
            .intValueExact();
        if (count <= 0) throw new IllegalStateException("Invalid quest cell count for " + name);
        boolean gas = rawGasTarget(object) != null;
        FluidStack contents = gas ? Materials.get(name)
            .getGas(1000) : FluidRegistry.getFluidStack(name, 1000);
        // An absent optional fluid must not invalidate the entire pack. Keep its original IC2 data.
        if (contents == null && !gas) return;
        ItemStack cell = ProsperityFluidContainers.preferredCell(contents, count);
        FluidStack actual = GTUtility.getFluidForFilledItem(cell, true);
        if (actual == null || actual.amount != 1000
            || !name.equals(
                actual.getFluid()
                    .getName())
            || cell.stackSize != count) throw new IllegalStateException("Invalid quest cell for " + name);
        JsonObject stack = NBTConverter
            .NBTtoJSON_Compound(cell.writeToNBT(new NBTTagCompound()), new JsonObject(), true);
        // Count:3 is a BigItemStack integer, not the signed byte from ItemStack.writeToNBT.
        object.addProperty("id:8", Item.itemRegistry.getNameForObject(cell.getItem()));
        object.add("Damage:2", stack.get("Damage:2"));
        object.remove("OreDict:8");
        object.remove("tag:10");
        if (stack.has("tag:10")) object.add("tag:10", stack.get("tag:10"));
    }

    private static String rawGasTarget(JsonObject object) {
        if (!object.has("OreDict:8")) return null;
        return switch (object.get("OreDict:8")
            .getAsString()) {
            case "cellwastesigh" -> "wastesigh";
            case "cellthickgrease" -> "thickgrease";
            case "cellmetalgrit" -> "metalgrit";
            case "cellumbralmire" -> "umbralmire";
            case "cellsanzu_residual_steam" -> "sanzu_residual_steam";
            case "cellwithered_breath" -> "withered_breath";
            default -> null;
        };
    }

    /**
     * 从 classloader 资源读 JsonObject（Gson 用 MC 1.7.10 自带 com.google.gson，
     * 与 BQ JsonHelper.ReadFromFile 的解析方式对齐：UTF-8 + 32KB 缓冲）。
     *
     * @param path 资源路径
     * @return 解析结果，资源缺失或解析失败返回 null
     */
    private static JsonObject readJsonResource(String path) {
        return readJsonResource(
            path,
            BqQuestInjector.class.getClassLoader()
                .getResourceAsStream(path));
    }

    private static JsonObject readJsonResource(String path, InputStream is) {
        if (is == null) {
            GTSteamReborn.LOG.warn("[BQ] 资源不存在: {}", path);
            return null;
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8), 32768)) {
            return new JsonParser().parse(br)
                .getAsJsonObject();
        } catch (Exception e) {
            GTSteamReborn.LOG.error("[BQ] 资源 JSON 解析失败: {}", path, e);
            return null;
        }
    }
}
