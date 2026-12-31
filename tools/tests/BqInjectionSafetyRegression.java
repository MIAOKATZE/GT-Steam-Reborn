package com.miaokatze.gtsr.crossmod.bq;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import com.google.gson.*;
import com.miaokatze.gtsr.config.Config;
import com.miaokatze.miaokatzecore.api.bq.QuestChapterOrder;
import betterquesting.api.properties.NativeProps;
import betterquesting.api.storage.BQ_Settings;
import betterquesting.api.utils.NBTConverter;
import betterquesting.questing.*;

/** Public inject-path contract, using native BetterQuesting databases, definitions and NBT conversion. */
public final class BqInjectionSafetyRegression {
    private static final long HIGH = 0x4754535200000000L;
    private static final UUID LINE = new UUID(HIGH, 1), QUEST = new UUID(HIGH, 1);
    private static final UUID FOREIGN = new UUID(0x0102030405060708L, 7), PLAYER = new UUID(123, 456);
    private static Path resources;
    private static int checks, failures;
    private static QuestInstance live;
    private static QuestLine line;

    public static void main(String[] args) throws Exception {
        try {
            run(args);
        } finally {
            betterquesting.api2.utils.BQThreadedIO.INSTANCE.shutdown();
            betterquesting.api2.utils.BQThreadedIO.DISK_IO.shutdown();
        }
    }

    private static void run(String[] args) throws Exception {
        resources = Paths.get(args[0]);
        net.minecraft.init.Bootstrap.func_151354_b();
        Config.metaIdOffset = 37;
        cpw.mods.fml.common.Loader.activateFixture();
        BqCompat.detect();
        betterquesting.questing.rewards.RewardRegistry.INSTANCE.register(
            bq_standard.rewards.factory.FactoryRewardQuestCompletion.INSTANCE);
        invalid("missing quest file", i -> remove("quest.json"));
        invalid("missing entry file", i -> remove("entry.json"));
        invalid("missing line file even for existing line", i -> remove("line.json"));
        invalid("missing UUID low", i -> edit("quest.json", q -> q.remove("questIDLow:4")));
        invalid("wrong UUID type", i -> edit("quest.json", q -> {q.remove("questIDLow:4");q.addProperty("questIDLow:8", "1");}));
        invalid("fractional UUID", i -> edit("quest.json", q -> q.addProperty("questIDLow:4", 1.75)));
        invalid("overflow UUID", i -> edit("quest.json", q -> q.add("questIDLow:4", new JsonParser().parse("18446744073709551617"))));
        invalid("shadow UUID type", i -> edit("quest.json", q -> q.addProperty("questIDLow:3", 2)));
        invalid("line manifest mismatch", i -> edit("line.json", q -> q.addProperty("questLineIDLow:4", 9)));
        invalid("entry mismatch", i -> edit("entry.json", q -> q.addProperty("questIDLow:4", 9)));
        invalid("fractional manifest", i -> spec(i).addProperty("idLow", 1.75));
        invalid("overflow order", i -> spec(i).addProperty("orderIndex", Long.MAX_VALUE));
        invalid("duplicate line", i -> i.getAsJsonArray("questLines").add(new JsonParser().parse(spec(i).toString())));
        invalid("duplicate quest entry", i -> spec(i).getAsJsonArray("entries").add(new JsonParser().parse(spec(i).getAsJsonArray("entries").get(0).toString())));
        invalid("late missing second line", i -> {JsonObject second=new JsonParser().parse(spec(i).toString()).getAsJsonObject();second.addProperty("idLow", 2);second.addProperty("lineFile", "missing.json");i.getAsJsonArray("questLines").add(second);});
        invalid("incomplete native prerequisite identity", i -> edit("quest.json", q -> {
            JsonObject requirement = new JsonObject(); requirement.addProperty("questIDHigh:4", HIGH);
            JsonObject requirements = new JsonObject(); requirements.add("0:10", requirement);
            q.add("preRequisites:9", requirements);
        }));
        invalid("empty native prerequisite identity", i -> edit("quest.json", q -> {
            JsonObject requirements = new JsonObject(); requirements.add("0:10", new JsonObject());
            q.add("preRequisites:9", requirements);
        }));
        invalid("wrong native prerequisite element type", i -> edit("quest.json", q -> {
            JsonObject requirements = new JsonObject(); requirements.addProperty("0:8", QUEST.toString());
            q.add("preRequisites:9", requirements);
        }));
        invalid("native registered reward parser", i -> edit("quest.json", q -> completionReward(q, "invalid-native-quest-reference-uuid")));
        definitionStampRegression();
        controllerTargetOffsetRegression();
        reset();
        injectAndSave();
        check("valid pack stamps", stamp());
        check("owned refresh preserves completed/claimed", live.isComplete(PLAYER) && claimed(live));
        check("owned definition refreshed", "replacement".equals(live.getProperty(NativeProps.NAME)));
        check("idempotent rerun", QuestDatabase.INSTANCE.size()==1 && line.size()==1);
        BqQuestInjector.inject();
        check("idempotent native database", QuestDatabase.INSTANCE.get(QUEST)==live && line.size()==1);

        JsonObject chapters = index();
        for (int low = 2; low <= 4; low++) {
            String file = "line" + low + ".json";
            JsonObject chapter = read("line.json");
            chapter.addProperty("questLineIDLow:4", low);
            write(file, chapter);
            JsonObject declaration = new JsonObject();
            declaration.addProperty("idHigh", HIGH);
            declaration.addProperty("idLow", low);
            declaration.addProperty("lineFile", file);
            declaration.addProperty("orderIndex", 905 - low);
            declaration.add("entries", new JsonArray());
            chapters.getAsJsonArray("questLines").add(declaration);
        }
        writeIndex(chapters);
        UUID[] ordered = { LINE, new UUID(HIGH, 4), new UUID(HIGH, 3), new UUID(HIGH, 2),
            new UUID(0x4754574E00000000L, 1), new UUID(0x4754495400000000L, 2),
            new UUID(0x4754495400000000L, 1), new UUID(0x47544D4200000000L, 1) };
        for (int i = ordered.length - 1; i > 0; --i) {
            QuestLineDatabase.INSTANCE.put(ordered[i], new QuestLine());
            QuestLineDatabase.INSTANCE.setOrderIndex(ordered[i], 0);
        }
        // Legacy GTSR order and GTMB ahead of GTSWN. Keep GTIT in its own non-UUID order.
        for (int low = 1; low <= 4; low++)
            QuestLineDatabase.INSTANCE.setOrderIndex(new UUID(HIGH, low), low - 1);
        QuestLineDatabase.INSTANCE.setOrderIndex(ordered[7], 4);
        for (int pass = 0; pass < 2; ++pass) {
            BqQuestInjector.inject();
            check("reordering retains completion and claim " + pass, current() == live && live.isComplete(PLAYER)
                && claimed(live));
            NBTTagList savedLines = QuestLineDatabase.INSTANCE.writeToNBT(new NBTTagList(), null);
            QuestLineDatabase.INSTANCE.readFromNBT(savedLines, false);
            for (int i = 0; i < ordered.length; ++i)
                check("chapter slot " + i + " on pass " + pass, QuestLineDatabase.INSTANCE.getOrderIndex(ordered[i]) == i);
        }

        // The other packs can be registered after GTSR's pending snapshot but before the first world save.
        reset();
        writeIndex(chapters);
        BqQuestInjector.inject();
        check("four-chapter stamp pending", !stamp());
        for (int first : new int[] { 7, 5, 4 }) {
            long owner = ordered[first].getMostSignificantBits();
            JsonArray manifest = new JsonArray();
            for (int i = first; i < ordered.length && ordered[i].getMostSignificantBits() == owner; i++) {
                QuestLineDatabase.INSTANCE.put(ordered[i], new QuestLine());
                JsonObject spec = new JsonObject();
                spec.addProperty("idHigh", owner);
                spec.addProperty("idLow", ordered[i].getLeastSignificantBits());
                spec.addProperty("orderIndex", i - first);
                manifest.add(spec);
            }
            QuestChapterOrder.apply(owner, manifest);
        }
        saveNativeDefinitions();
        BqQuestInjector.verifyDefinitionCommit();
        check("later packs preserve the four-chapter stamp and claim", stamp() && live.isComplete(PLAYER) && claimed(live));
        for (int i = 0; i < ordered.length; ++i)
            check("chapter slot after later packs " + i, QuestLineDatabase.INSTANCE.getOrderIndex(ordered[i]) == i);

        reset(); QuestInstance foreign=seed(FOREIGN, line); JsonObject empty=index();spec(empty).add("entries",new JsonArray());writeIndex(empty);BqQuestInjector.inject();
        check("explicit empty removes stale owned quest", QuestDatabase.INSTANCE.get(QUEST)==null && line.get(QUEST)==null);
        check("explicit empty preserves foreign quest and entry", QuestDatabase.INSTANCE.get(FOREIGN)==foreign && line.get(FOREIGN)!=null);

        reset(); QuestLine shared=new QuestLine();QuestLineDatabase.INSTANCE.put(FOREIGN,shared);shared.put(QUEST,new QuestLineEntry(new NBTTagCompound()));empty=index();spec(empty).add("entries",new JsonArray());writeIndex(empty);BqQuestInjector.inject();
        check("shared quest survives global deletion", QuestDatabase.INSTANCE.get(QUEST)==live && shared.get(QUEST)!=null && line.get(QUEST)==null);

        reset(); foreign=seed(FOREIGN,line);NBTTagCompound before=foreign.writeToNBT(new NBTTagCompound());NBTTagCompound progress=foreign.writeProgressToNBT(new NBTTagCompound(),null);
        edit("quest.json",q->{q.addProperty("questIDHigh:4",FOREIGN.getMostSignificantBits());q.addProperty("questIDLow:4",FOREIGN.getLeastSignificantBits());});edit("entry.json",q->{q.addProperty("questIDHigh:4",FOREIGN.getMostSignificantBits());q.addProperty("questIDLow:4",FOREIGN.getLeastSignificantBits());});BqQuestInjector.inject();
        check("existing foreign definition unchanged",before.equals(foreign.writeToNBT(new NBTTagCompound())));
        check("existing foreign progress unchanged",progress.equals(foreign.writeProgressToNBT(new NBTTagCompound(),null)));

        reset(); QuestDatabase.INSTANCE.clear();QuestLineDatabase.INSTANCE.clear();JsonObject custom=index();spec(custom).addProperty("idHigh",FOREIGN.getMostSignificantBits());spec(custom).addProperty("idLow",7);writeIndex(custom);edit("line.json",q->{q.addProperty("questLineIDHigh:4",FOREIGN.getMostSignificantBits());q.addProperty("questLineIDLow:4",7);});edit("quest.json",q->{q.addProperty("questIDHigh:4",FOREIGN.getMostSignificantBits());q.addProperty("questIDLow:4",7);});edit("entry.json",q->{q.addProperty("questIDHigh:4",FOREIGN.getMostSignificantBits());q.addProperty("questIDLow:4",7);});injectAndSave();
        check("custom valid UUID pack get-or-create",QuestDatabase.INSTANCE.get(FOREIGN)!=null && QuestLineDatabase.INSTANCE.get(FOREIGN).get(FOREIGN)!=null && stamp());
        QuestLine customLine=(QuestLine)QuestLineDatabase.INSTANCE.get(FOREIGN);QuestInstance customQuest=(QuestInstance)QuestDatabase.INSTANCE.get(FOREIGN);
        seed(QUEST,customLine);customQuest.setProperty(NativeProps.NAME,"custom-live");
        QuestLineDatabase.INSTANCE.put(new UUID(42,42),new QuestLine());QuestLineDatabase.INSTANCE.setOrderIndex(new UUID(42,42),0);QuestLineDatabase.INSTANCE.setOrderIndex(FOREIGN,1);
        custom= index();spec(custom).addProperty("orderIndex",0);spec(custom).add("entries",new JsonArray());writeIndex(custom);BqQuestInjector.inject();
        check("existing custom line keeps order and entries",QuestLineDatabase.INSTANCE.getOrderIndex(FOREIGN)==1 && customLine.size()==2 && QuestDatabase.INSTANCE.get(QUEST)!=null);

        reset();JsonObject moved=index();JsonObject old=spec(moved);JsonObject destination=new JsonParser().parse(old.toString()).getAsJsonObject();destination.addProperty("idLow",2);destination.addProperty("lineFile","line2.json");JsonObject l2=read("line.json");l2.addProperty("questLineIDLow:4",2);write("line2.json",l2);old.add("entries",new JsonArray());moved.getAsJsonArray("questLines").add(destination);writeIndex(moved);BqQuestInjector.inject();
        check("moving quest to later line retains progress",QuestDatabase.INSTANCE.get(QUEST)==live && live.isComplete(PLAYER) && claimed(live) && line.get(QUEST)==null && QuestLineDatabase.INSTANCE.get(new UUID(HIGH,2)).get(QUEST)!=null);

        reset();QuestLineDatabase.INSTANCE.put(new UUID(0x4754574e00000000L,1),new QuestLine());QuestLineDatabase.INSTANCE.put(new UUID(0x4754495400000000L,1),new QuestLine());BqQuestInjector.inject();
        check("front order GTSR GTSWN GTIT",QuestLineDatabase.INSTANCE.getOrderIndex(LINE)==0 && QuestLineDatabase.INSTANCE.getOrderIndex(new UUID(0x4754574e00000000L,1))==1 && QuestLineDatabase.INSTANCE.getOrderIndex(new UUID(0x4754495400000000L,1))==2);

        reset();JsonObject noLines=new JsonObject();noLines.add("questLines",new JsonArray());writeIndex(noLines);injectAndSave();
        check("empty index keeps prior no-op semantics",QuestDatabase.INSTANCE.get(QUEST)==live && line.get(QUEST)!=null && stamp());
        reset();
        NBTTagCompound saved = savedProgress(QUEST, true);
        QuestDatabase.INSTANCE.remove(QUEST); // The definition was absent after BQ's default reload.
        writeProgressFile("QuestProgress.json", saved);
        BqQuestInjector.inject();
        check("legacy progress restored with no per-player directory", current().isComplete(PLAYER) && claimed(current()));

        reset();
        writeProgressFile("QuestProgress.json", savedProgress(QUEST, false));
        writeProgressFile("QuestProgress/" + PLAYER + ".json", savedProgress(QUEST, true));
        QuestDatabase.INSTANCE.remove(QUEST);
        BqQuestInjector.inject();
        check("per-player progress supersedes legacy file", current().isComplete(PLAYER) && claimed(current()));

        reset();
        QuestInstance untouched = seed(FOREIGN, line);
        writeProgressFile("QuestProgress/" + PLAYER + ".json", savedProgress(FOREIGN, false));
        BqQuestInjector.inject();
        check("progress replay does not overwrite foreign live claimed state", claimed(untouched));

        reset();
        JsonObject malformed = NBTConverter.NBTtoJSON_Compound(savedProgress(QUEST, false), new JsonObject(), true);
        malformed.getAsJsonObject("questProgress:9").getAsJsonObject("0:10").addProperty("questIDLow:4", 1.75);
        writeWorld("QuestProgress/" + PLAYER + ".json", malformed);
        BqQuestInjector.inject();
        check("fractional progress UUID cannot overwrite claimed state", claimed(live));

        reset();
        saved = savedProgress(QUEST, false);
        saved.getTagList("questProgress", 10).getCompoundTagAt(0).setInteger("questIDLow", 1);
        writeProgressFile("QuestProgress/" + PLAYER + ".json", saved);
        BqQuestInjector.inject();
        check("wrong-typed progress UUID cannot overwrite claimed state", claimed(live));

        reset();
        saved = savedProgress(QUEST, true);
        QuestDatabase.INSTANCE.remove(QUEST);
        writeWorld("QuestProgress/broken.json", new JsonObject());
        writeProgressFile("QuestProgress/" + PLAYER + ".json", saved);
        BqQuestInjector.inject();
        check("valid progress restored despite malformed sibling file", claimed(current()));

        reset();
        QuestInstance unlisted = seed(new UUID(HIGH, 99), new QuestLine());
        writeProgressFile("QuestProgress/" + PLAYER + ".json", savedProgress(new UUID(HIGH, 99), false));
        BqQuestInjector.inject();
        check("unlisted owned-namespace progress is not replayed", claimed(unlisted));

        reset();
        saved = savedProgress(QUEST, false);
        NBTTagCompound later = saved.getTagList("questProgress", 10).getCompoundTagAt(0);
        later = (NBTTagCompound) later.copy(); later.removeTag("questIDLow");
        saved.getTagList("questProgress", 10).appendTag(later);
        writeProgressFile("QuestProgress/" + PLAYER + ".json", saved);
        BqQuestInjector.inject();
        check("late malformed progress identity prevents earlier record replay", claimed(live));

        reset();
        writeProgressFile("QuestProgress/" + PLAYER + ".json", savedProgress(QUEST, false));
        BqQuestInjector.inject();
        check("owned live claimed state is not revoked by older disk progress", claimed(live));

        reset();
        writeProgressFile("QuestProgress/" + PLAYER + ".json", savedProgress(QUEST, true));
        live.resetUser(PLAYER, true);
        BqQuestInjector.inject();
        check("owned live reset is not undone by older disk progress", !live.isComplete(PLAYER));

        reset();
        QuestDatabase.INSTANCE.remove(QUEST);
        malformed = NBTConverter.NBTtoJSON_Compound(savedProgress(QUEST, true), new JsonObject(), true);
        malformed.getAsJsonObject("questProgress:9").getAsJsonObject("0:10").addProperty("questIDLow:4", 1.75);
        writeWorld("QuestProgress/" + PLAYER + ".json", malformed);
        BqQuestInjector.inject();
        check("new quest rejects fractional progress UUID before replay", !current().isComplete(PLAYER));

        reset();
        QuestDatabase.INSTANCE.remove(QUEST);
        saved = savedProgress(QUEST, true);
        saved.getTagList("questProgress", 10).getCompoundTagAt(0).setInteger("questIDLow", 1);
        writeProgressFile("QuestProgress/" + PLAYER + ".json", saved);
        BqQuestInjector.inject();
        check("new quest rejects wrong-typed progress UUID before replay", !current().isComplete(PLAYER));

        reset();
        QuestDatabase.INSTANCE.remove(QUEST);
        saved = savedProgress(QUEST, true);
        later = (NBTTagCompound) saved.getTagList("questProgress", 10).getCompoundTagAt(0).copy();
        later.removeTag("questIDLow"); saved.getTagList("questProgress", 10).appendTag(later);
        writeProgressFile("QuestProgress/" + PLAYER + ".json", saved);
        BqQuestInjector.inject();
        check("new quest rejects whole progress file with late malformed identity", !current().isComplete(PLAYER));

        reset();
        edit("quest.json", q -> completionReward(q, QUEST.toString()));
        injectAndSave();
        check("valid registered native reward survives preflight and refresh", stamp()
            && live.getRewards().getValue(0) instanceof bq_standard.rewards.RewardQuestCompletion
            && claimed(live));

        reset();
        QuestDatabase.INSTANCE.clear(); QuestLineDatabase.INSTANCE.clear();
        edit("quest.json", q -> completionReward(q, "invalid-native-quest-reference-uuid"));
        BqQuestInjector.inject();
        check("native reward failure does not leave a newly created line", QuestLineDatabase.INSTANCE.size() == 0
            && QuestDatabase.INSTANCE.size() == 0 && !stamp());

        reset();
        JsonObject laterPack = index();
        JsonObject laterLine = new JsonParser().parse(spec(laterPack).toString()).getAsJsonObject();
        laterLine.addProperty("idLow", 2); laterLine.addProperty("lineFile", "line2.json");
        JsonObject laterLineTag = read("line.json"); laterLineTag.addProperty("questLineIDLow:4", 2);
        write("line2.json", laterLineTag);
        JsonObject laterQuest = read("quest.json"); laterQuest.addProperty("questIDLow:4", 2);
        completionReward(laterQuest, "invalid-native-quest-reference-uuid"); write("quest2.json", laterQuest);
        JsonObject laterEntry = read("entry.json"); laterEntry.addProperty("questIDLow:4", 2); write("entry2.json", laterEntry);
        JsonObject laterSpec = laterLine.getAsJsonArray("entries").get(0).getAsJsonObject();
        laterSpec.addProperty("questFile", "quest2.json"); laterSpec.addProperty("entryFile", "entry2.json");
        laterPack.getAsJsonArray("questLines").add(laterLine); writeIndex(laterPack);
        before = live.writeToNBT(new NBTTagCompound()); progress = live.writeProgressToNBT(new NBTTagCompound(), null);
        BqQuestInjector.inject();
        check("late native reward failure preserves earlier live definition and progress", before.equals(live.writeToNBT(new NBTTagCompound()))
            && progress.equals(live.writeProgressToNBT(new NBTTagCompound(), null)));
        check("late native reward failure preserves line database and stamp", QuestLineDatabase.INSTANCE.size() == 1
            && QuestDatabase.INSTANCE.size() == 1 && !stamp());

        reset();
        writeProgressFile("QuestProgress/" + PLAYER + ".json", savedProgress(QUEST, false));
        nativeDefaultReload(true);
        BqQuestInjector.inject();
        check("native default reload retained quest keeps its restored live claim", claimed(current()));

        reset();
        writeProgressFile("QuestProgress/" + PLAYER + ".json", savedProgress(QUEST, true));
        nativeDefaultReload(false);
        BqQuestInjector.inject();
        check("native default reload missing quest recovers disk progress", claimed(current()));

        reset();
        NBTTagCompound definition = NBTConverter.JSONtoNBT_Object(read("quest.json"), new NBTTagCompound(), true);
        NBTTagCompound requirement = new NBTTagCompound();
        NBTConverter.UuidValueType.QUEST.writeId(FOREIGN, requirement);
        NBTTagList requirements = new NBTTagList(); requirements.appendTag(requirement);
        definition.setTag("preRequisites", requirements);
        write("quest.json", NBTConverter.NBTtoJSON_Compound(definition, new JsonObject(), true));
        injectAndSave();
        check("valid external UUID prerequisite remains accepted", stamp() && live.getRequirements().contains(FOREIGN));

        reset();
        NBTTagCompound legacyDefinition = NBTConverter.JSONtoNBT_Object(read("quest.json"), new NBTTagCompound(), true);
        legacyDefinition.setIntArray("preRequisites", new int[] { 42 });
        write("quest.json", NBTConverter.NBTtoJSON_Compound(legacyDefinition, new JsonObject(), true));
        injectAndSave();
        check("native legacy integer prerequisite format remains accepted", stamp()
            && live.getRequirements().contains(betterquesting.api.utils.UuidConverter.convertLegacyId(42)));

        checkNativeParserFamilies();
        replacementRetrievalProgress();
        cellProgressRegression();
        migrationPersistence(null);
        for (String family : new String[] { "checkbox", "retrieval", "crafting", "location" }) migrationPersistence(family);

        archiveContracts();
        check("server-start injection never broadcasts, including skip, refresh and prune passes",
            betterquesting.network.handlers.NetSettingSync.sends == 0
                && betterquesting.network.handlers.NetQuestSync.sends == 0
                && betterquesting.network.handlers.NetChapterSync.sends == 0);

        System.out.println("BQ native checks="+checks+" failures="+failures);
        if(failures!=0)throw new AssertionError(failures+" BQ safety regressions");
    }

    private static final String PACK = "assets/gtsr/bqquests/";
    private static final String CHAPTER = PACK + "QuestLines/sample/QuestLine.json";
    private static final String NODE = PACK + "QuestLines/sample/entry.json";
    private static final String TASK = PACK + "Quests/sample/quest.json";

    private static void packedManifest() {
        JsonObject index = index(), lineSpec = spec(index);
        lineSpec.addProperty("lineFile", CHAPTER);
        JsonObject entry = lineSpec.getAsJsonArray("entries").get(0).getAsJsonObject();
        entry.addProperty("entryFile", NODE);
        entry.addProperty("questFile", TASK);
        writeIndex(index);
    }

    private static void archive(boolean includeNode, boolean corrupt) throws Exception {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int last;
        try (ZipOutputStream zip = new ZipOutputStream(data)) {
            // Deliberately not the manifest traversal order.
            for (String name : new String[] { TASK, NODE, CHAPTER }) {
                if (!includeNode && NODE.equals(name)) continue;
                String source = TASK.equals(name) ? "quest.json" : NODE.equals(name) ? "entry.json" : "line.json";
                byte[] bytes = (read(source).toString() + " ").getBytes(StandardCharsets.UTF_8);
                CRC32 checksum = new CRC32();
                checksum.update(bytes);
                ZipEntry record = new ZipEntry(name);
                record.setMethod(ZipEntry.STORED);
                record.setSize(bytes.length);
                record.setCrc(checksum.getValue());
                zip.putNextEntry(record);
                zip.write(bytes);
                zip.closeEntry();
            }
            last = data.size() - 1;
        }
        byte[] bytes = data.toByteArray();
        if (corrupt) bytes[last] = 9; // Still valid JSON, only CRC distinguishes this edit.
        Files.write(resources.resolve(PACK + "leaves.zip"), bytes);
    }

    private static void rejectedPack(String kind) {
        NBTTagCompound before = live.writeToNBT(new NBTTagCompound());
        NBTTagCompound progress = live.writeProgressToNBT(new NBTTagCompound(), null);
        BqQuestInjector.inject();
        check(kind, QuestDatabase.INSTANCE.size() == 1 && QuestDatabase.INSTANCE.get(QUEST) == live
            && line.get(QUEST) != null && !stamp() && before.equals(live.writeToNBT(new NBTTagCompound()))
            && progress.equals(live.writeProgressToNBT(new NBTTagCompound(), null)));
    }

    private static void archiveContracts() throws Exception {
        reset();
        packedManifest();
        archive(false, false);
        rejectedPack("missing archived node aborts before mutation");
        archive(true, true);
        rejectedPack("corrupt stored leaf aborts before mutation");
        edit("entry.json", q -> q.addProperty("questIDLow:4", 2));
        archive(true, false);
        rejectedPack("archived node still requires matching quest identity");
        edit("entry.json", q -> q.addProperty("questIDLow:4", 1));
        archive(true, false);
        injectAndSave();
        check("fresh archive refreshes, preserves claims and stamps after save",
            stamp() && claimed(live) && "replacement".equals(live.getProperty(NativeProps.NAME)));

        reset();
        packedManifest();
        write(CHAPTER, read("line.json"));
        write(TASK, read("quest.json"));
        rejectedPack("partial loose tree cannot take a node from an older archive");
        write(NODE, read("entry.json"));
        archive(true, true);
        injectAndSave();
        check("complete loose tree takes precedence over archive", stamp() && claimed(live));
    }

    private static void definitionStampRegression() throws Exception {
        reset();
        var world = BQ_Settings.curWorldDir.toPath();
        Path stampFile = world.resolve("gtsr-injected.json");
        String previousStamp = "{\"version\":\"test-new\",\"definitionRevision\":13,\"metaIdOffset\":37}";
        Files.writeString(stampFile, previousStamp);
        line.setProperty(NativeProps.NAME, "old chapter");
        line.setProperty(NativeProps.DESC, "old description");
        line.setProperty(NativeProps.BG_SIZE, 512);
        QuestInstance foreign = seed(FOREIGN, line);
        NBTTagCompound oldDisk = liveDefinitionDatabase();
        QuestLine delivered = new QuestLine();
        delivered.setProperty(NativeProps.NAME, "new chapter");
        delivered.setProperty(NativeProps.DESC, "new description");
        delivered.setProperty(NativeProps.BG_SIZE, 64);
        delivered.setProperty(NativeProps.ICON, new betterquesting.api.utils.BigItemStack(net.minecraft.init.Items.apple, 1));
        NBTTagCompound chapter = delivered.writeToNBT(new NBTTagCompound());
        NBTConverter.UuidValueType.QUEST_LINE.writeId(LINE, chapter);
        write("line.json", NBTConverter.NBTtoJSON_Compound(chapter, new JsonObject(), true));
        var subscribe = BqQuestInjector.CommitVerifier.class.getMethod("saved",
            net.minecraftforge.event.world.WorldEvent.Save.class).getAnnotation(cpw.mods.fml.common.eventhandler.SubscribeEvent.class);
        check("definition attestation waits for LOWEST world save", subscribe != null
            && subscribe.priority() == cpw.mods.fml.common.eventhandler.EventPriority.LOWEST);
        BqQuestInjector.inject();
        check("chapter icon refreshed", line.getProperty(NativeProps.ICON).getBaseStack().getItem() == net.minecraft.init.Items.apple);
        check("same-version revision bump refreshes chapter text and preserves its existing nodes",
            QuestLineDatabase.INSTANCE.get(LINE) == line && "new chapter".equals(line.getProperty(NativeProps.NAME))
                && "new description".equals(line.getProperty(NativeProps.DESC)) && line.getProperty(NativeProps.BG_SIZE) == 512
                && line.get(FOREIGN) != null && QuestDatabase.INSTANCE.get(FOREIGN) == foreign && line.get(QUEST).getPosX() == 12);
        check("injection leaves the original valid stamp untouched", Files.readString(stampFile).equals(previousStamp));
        BqQuestInjector.verifyDefinitionCommit();
        check("missing disk cannot publish the new stamp", Files.readString(stampFile).equals(previousStamp));
        writeProgressFile("QuestDatabase.json", oldDisk);
        BqQuestInjector.verifyDefinitionCommit();
        check("a stale native disk snapshot cannot publish the new stamp", Files.readString(stampFile).equals(previousStamp));
        Files.writeString(world.resolve("QuestDatabase.json"), "{broken");
        BqQuestInjector.verifyDefinitionCommit();
        check("a corrupt native disk snapshot cannot publish the new stamp", Files.readString(stampFile).equals(previousStamp));
        var staleCoordinates = liveDefinitionDatabase();
        var savedEntries = staleCoordinates.getTagList("questLines", 10).getCompoundTagAt(0).getTagList("quests", 10);
        for (int i = 0; i < savedEntries.tagCount(); i++) {
            var entry = savedEntries.getCompoundTagAt(i);
            if (QUEST.equals(NBTConverter.UuidValueType.QUEST.readId(entry))) entry.setInteger("x", 777);
        }
        writeProgressFile("QuestDatabase.json", staleCoordinates);
        BqQuestInjector.verifyDefinitionCommit();
        check("different saved coordinates cannot publish the new stamp", Files.readString(stampFile).equals(previousStamp));
        var staleOrder = liveDefinitionDatabase();
        staleOrder.getTagList("questLines", 10).getCompoundTagAt(0).setInteger("order", 3);
        writeProgressFile("QuestDatabase.json", staleOrder);
        BqQuestInjector.verifyDefinitionCommit();
        check("different saved order cannot publish the new stamp", Files.readString(stampFile).equals(previousStamp));
        saveNativeDefinitions();
        var previousWorld = BQ_Settings.curWorldDir;
        BQ_Settings.curWorldDir = world.resolve("other-world").toFile();
        try {
            BqQuestInjector.verifyDefinitionCommit();
            check("pending refresh cannot stamp a different world", !stamp());
        } finally {
            BQ_Settings.curWorldDir = previousWorld;
        }
        Files.delete(stampFile);
        Files.createDirectory(stampFile);
        var isDirty = betterquesting.handlers.SaveLoadHandler.class.getDeclaredField("isDirty");
        isDirty.setAccessible(true);
        isDirty.setBoolean(betterquesting.handlers.SaveLoadHandler.INSTANCE, false);
        BqQuestInjector.verifyDefinitionCommit();
        check("atomic publication failure leaves the destination and re-arms the native save", Files.isDirectory(stampFile)
            && isDirty.getBoolean(betterquesting.handlers.SaveLoadHandler.INSTANCE));
        Files.delete(stampFile);
        Files.writeString(stampFile, previousStamp);
        BqQuestInjector.verifyDefinitionCommit();
        JsonObject published = new JsonParser().parse(Files.readString(stampFile)).getAsJsonObject();
        check("exact native database readback publishes version, definition revision and controller offset",
            published.get("definitionRevision").getAsInt() == 14 && "test-new".equals(published.get("version").getAsString())
                && published.get("metaIdOffset").getAsInt() == 37);
        Files.delete(stampFile);
        BqQuestInjector.verifyDefinitionCommit();
        check("successful attestation clears same-world pending state", !stamp());
        Files.writeString(stampFile, published.toString());
        line.setProperty(NativeProps.NAME, "local chapter");
        live.setProperty(NativeProps.NAME, "local quest");
        BqQuestInjector.inject();
        check("same revision preserves existing chapter and quest edits", "local chapter".equals(line.getProperty(NativeProps.NAME))
            && "local quest".equals(live.getProperty(NativeProps.NAME)) && live.isComplete(PLAYER) && claimed(live));
    }

    private static NBTTagCompound liveDefinitionDatabase() {
        var database = new NBTTagCompound();
        database.setTag("questDatabase", QuestDatabase.INSTANCE.writeToNBT(new NBTTagList(), null));
        database.setTag("questLines", QuestLineDatabase.INSTANCE.writeToNBT(new NBTTagList(), null));
        return database;
    }

    private static void controllerTargetOffsetRegression() throws Exception {
        JsonObject root = new JsonObject();
        root.add("icon:10", new JsonParser().parse(
            "{\"id:8\":\"gregtech:gt.blockmachines\",\"Damage:2\":14814,\"Count:3\":1}"));
        root.add("other:10", new JsonParser().parse(
            "{\"id:8\":\"gregtech:gt.blockmachines\",\"Damage:2\":14904,\"Count:3\":2}"));
        root.add("foreign:10", new JsonParser().parse(
            "{\"id:8\":\"anothermod:machine\",\"Damage:2\":14814,\"Count:3\":1}"));
        var resolve = BqQuestInjector.class.getDeclaredMethod("resolveRuntimeTargets", JsonElement.class);
        resolve.setAccessible(true);
        resolve.invoke(null, root);
        NBTTagCompound definition = NBTConverter.JSONtoNBT_Object(root, new NBTTagCompound(), true);
        check("bundled controller resolves to the new meta ID plus the installation offset",
            definition.getCompoundTag("icon").getInteger("Damage") == 14851
                && definition.getCompoundTag("icon").getInteger("Count") == 1);
        check("unrelated stacks keep their literal meta IDs and counts",
            definition.getCompoundTag("other").getInteger("Damage") == 14904
                && definition.getCompoundTag("other").getInteger("Count") == 2
                && definition.getCompoundTag("foreign").getInteger("Damage") == 14814);
    }

    private static void saveNativeDefinitions() throws Exception {
        var handler = betterquesting.handlers.SaveLoadHandler.INSTANCE;
        var location = handler.getClass().getDeclaredField("fileDatabase");
        location.setAccessible(true);
        location.set(handler, new java.io.File(BQ_Settings.curWorldDir, "QuestDatabase.json"));
        var saveConfig = handler.getClass().getDeclaredMethod("saveConfig");
        saveConfig.setAccessible(true);
        ((java.util.concurrent.Future<?>) saveConfig.invoke(handler)).get(10, java.util.concurrent.TimeUnit.SECONDS);
    }

    private static void injectAndSave() throws Exception {
        BqQuestInjector.inject();
        saveNativeDefinitions();
        BqQuestInjector.verifyDefinitionCommit();
    }

    /** #64 used to check a controller first. That count cannot carry over to the singularity alone. */
    private static void replacementRetrievalProgress() throws Exception {
        reset();
        UUID partialPlayer = new UUID(123, 789);
        var old = new bq_standard.tasks.TaskRetrieval();
        old.requiredItems.add(new betterquesting.api.utils.BigItemStack(net.minecraft.init.Items.apple, 1));
        old.requiredItems.add(new betterquesting.api.utils.BigItemStack(net.minecraft.init.Items.carrot, 1));
        live.getTasks().add(0, old);
        NBTTagCompound user = new NBTTagCompound();
        user.setString("uuid", partialPlayer.toString());
        user.setIntArray("data", new int[] { 1, 0 });
        NBTTagList users = new NBTTagList();
        users.appendTag(user);
        NBTTagCompound progress = new NBTTagCompound();
        progress.setTag("userProgress", users);
        old.readProgressFromNBT(progress, false);
        check("old first target was present", old.getUsersProgress(partialPlayer)[0] == 1);
        NBTTagCompound saved = new NBTTagCompound();
        saved.setTag("questProgress", QuestDatabase.INSTANCE.writeProgressToNBT(new NBTTagList(), null));
        QuestInstance revised = new QuestInstance();
        var replacement = new bq_standard.tasks.TaskRetrieval();
        replacement.requiredItems.add(old.requiredItems.get(1));
        revised.getTasks().add(1, replacement);
        NBTTagCompound definition = revised.writeToNBT(new NBTTagCompound());
        NBTConverter.UuidValueType.QUEST.writeId(QUEST, definition);
        write("quest.json", NBTConverter.NBTtoJSON_Compound(definition, new JsonObject(), true));
        writeProgressFile("QuestProgress/" + partialPlayer + ".json", saved);
        for (boolean reload : new boolean[] { false, true }) {
            if (reload) QuestDatabase.INSTANCE.remove(QUEST);
            BqQuestInjector.inject();
            var current = current();
            check("replaced target ignores old first slot on reload=" + reload,
                current.getTasks().getValue(0) == null
                    && current.getTasks().getValue(1) instanceof bq_standard.tasks.TaskRetrieval detected
                    && detected.getUsersProgress(partialPlayer)[0] == 0 && !current.isComplete(partialPlayer));
            check("replacing target preserves completion and claim on reload=" + reload,
                current.isComplete(PLAYER) && claimed(current));
        }
    }

    private static final UUID PARTIAL = new UUID(123, 789);

    /** Real BQ envelopes with stand-in item stacks. Only the game test boots the GT fluid registry. */
    private static NBTTagCompound cells(UUID questId, int index, int... counts) {
        QuestInstance quest = new QuestInstance();
        var task = new bq_standard.tasks.TaskRetrieval();
        for (int count : counts) task.requiredItems.add(new betterquesting.api.utils.BigItemStack(net.minecraft.init.Items.apple, count));
        quest.getTasks().add(index, task);
        NBTTagCompound definition = quest.writeToNBT(new NBTTagCompound());
        definition.getTagList("tasks", 10).getCompoundTagAt(0).setBoolean("gtsrCellDetection", true);
        NBTConverter.UuidValueType.QUEST.writeId(questId, definition);
        return definition;
    }

    private static QuestInstance withFluid(int index, int... amounts) {
        QuestInstance old = new QuestInstance();
        old.setComplete(PLAYER, 123);
        old.setClaimed(PLAYER, 124);
        var task = new bq_standard.tasks.TaskFluid();
        task.consume = false;
        for (int ignored : amounts) task.requiredFluids.add(null); // BQ sizes its native progress array from this list.
        old.getTasks().add(index, task);
        task.setComplete(PLAYER);
        NBTTagCompound user = new NBTTagCompound();
        user.setString("uuid", PARTIAL.toString());
        user.setIntArray("data", amounts);
        NBTTagList users = new NBTTagList();
        users.appendTag(user);
        NBTTagCompound progress = new NBTTagCompound();
        progress.setTag("userProgress", users);
        task.readProgressFromNBT(progress, true);
        return old;
    }

    private static int[] counts(QuestInstance quest, int index) {
        return ((bq_standard.tasks.TaskRetrieval) quest.getTasks().getValue(index)).getUsersProgress(PARTIAL);
    }

    private static void cellProgressRegression() throws Exception {
        reset();
        UUID lava = new UUID(HIGH, 30);
        NBTTagCompound definition = cells(lava, 0, 4);
        for (int amount : new int[] { -1, 0, 999, 1000, 2500, 3999, 4000, Integer.MAX_VALUE }) {
            QuestInstance quest = withFluid(0, amount);
            var old = (bq_standard.tasks.TaskFluid) quest.getTasks().getValue(0);
            BqQuestInjector.refreshDefinition(quest, definition);
            BqQuestInjector.refreshDefinition(quest, definition);
            check("cell migration floors once and caps " + amount, counts(quest, 0)[0] == Math.max(0, Math.min(4, amount / 1000))
                && old.getUsersProgress(PARTIAL)[0] == amount && !quest.isComplete(PARTIAL)
                && quest.getTasks().getValue(0).isComplete(PLAYER) && claimed(quest));
        }
        QuestInstance pair = withFluid(0, 999, 1000);
        BqQuestInjector.refreshDefinition(pair, cells(new UUID(HIGH, 32), 0, 1, 1));
        check("cell migration keeps two fluid counters independent", Arrays.equals(counts(pair, 0), new int[] {0, 1}));
        for (UUID id : List.of(new UUID(HIGH, 4), new UUID(123, 30), new UUID(HIGH, 30 + (1L << 32)))) {
            QuestInstance quest = withFluid(0, 4000);
            BqQuestInjector.refreshDefinition(quest, cells(id, 0, 4));
            check("cell migration rejects unrelated identity " + id, counts(quest, 0)[0] == 0);
        }
        QuestInstance moved = withFluid(0, 1000);
        BqQuestInjector.refreshDefinition(moved, cells(new UUID(HIGH, 58), 2, 1));
        check("cell migration rejects a different task index", counts(moved, 2)[0] == 0);
        for (int low : new int[] { 13, 14, 28, 30, 32, 58, 63, 96, 98, 402, 403, 404, 428, 477 }) {
            int first = low == 58 ? 2 : 0;
            int slots = low == 428 ? 6 : low == 63 || low == 477 ? 3 : 1;
            for (int index = first; index < first + slots; index++) {
                QuestInstance quest = withFluid(index, 1000);
                BqQuestInjector.refreshDefinition(quest, cells(new UUID(HIGH, low), index, 1));
                check("cell migration carries original slot " + low + "/" + index,
                    counts(quest, index)[0] == 1 && quest.getTasks().getValue(index).isComplete(PLAYER));
            }
        }
        for (String format : List.of("aggregate", "typed", "named", "compact", "mixed")) {
            reset();
            QuestDatabase.INSTANCE.clear();
            QuestDatabase.INSTANCE.put(lava, withFluid(0, 2999));
            QuestDatabase.INSTANCE.put(QUEST, withFluid(0, 999));
            UUID untouched = new UUID(HIGH, 13);
            QuestDatabase.INSTANCE.put(untouched, withFluid(0, 1000));
            var handler = nativeHandler();
            if (format.equals("mixed") || format.equals("compact")) {
                for (UUID player : List.of(PLAYER, PARTIAL)) handler.savePlayerProgress(player).get();
                // Older aggregate data must not win over newer compact counters.
                QuestDatabase.INSTANCE.put(lava, withFluid(0, 1000));
            }
            NBTTagCompound root = new NBTTagCompound();
            root.setTag("questProgress", QuestDatabase.INSTANCE.writeProgressToNBT(new NBTTagList(), null));
            if (format.equals("typed")) writeProgressFile("QuestProgress/" + PLAYER + ".json", root);
            else if (format.equals("named")) writeProgressFile("QuestProgress/legacy.json", root);
            else if (!format.equals("compact")) writeProgressFile("QuestProgress.json", root);
            QuestDatabase.INSTANCE.clear();
            handler = nativeHandler();
            handler.ensurePlayerProgressLoaded(PARTIAL);
            handler.ensurePlayerProgressLoaded(PLAYER);
            QuestInstance resetByAdmin = new QuestInstance();
            QuestDatabase.INSTANCE.put(untouched, resetByAdmin);
            QuestInstance rebuilt = new BqQuestInjector.CellProgressQuest(definition);
            rebuilt.readFromNBT(definition);
            QuestDatabase.INSTANCE.put(lava, rebuilt);
            QuestInstance other = new QuestInstance();
            QuestDatabase.INSTANCE.put(QUEST, other);
            BqQuestInjector.restoreProgress(Set.of(lava, QUEST));
            check("cell migration recovers rebuilt quest " + format, counts(rebuilt, 0)[0] == 2
                && !rebuilt.isComplete(PARTIAL) && rebuilt.getTasks().getValue(0).isComplete(PLAYER) && claimed(rebuilt));
            check("cell migration recovers other missing quests " + format, claimed(other));
            check("cell migration never replays a retained quest " + format, !resetByAdmin.isComplete(PLAYER));
            var save = handler.getClass().getDeclaredMethod("saveProgress");
            save.setAccessible(true);
            for (Object f : (List<?>) save.invoke(handler)) ((java.util.concurrent.Future<?>) f).get();
            QuestDatabase.INSTANCE.clear();
            QuestInstance next = new QuestInstance();
            next.readFromNBT(definition);
            QuestDatabase.INSTANCE.put(lava, next);
            handler = nativeHandler();
            handler.ensurePlayerProgressLoaded(PARTIAL);
            handler.ensurePlayerProgressLoaded(PLAYER);
            check("cell migration persists offline task and claim " + format, counts(next, 0)[0] == 2
                && !next.isComplete(PARTIAL) && next.getTasks().getValue(0).isComplete(PLAYER) && claimed(next));
        }
        reset();
        nativeHandler().ensurePlayerProgressLoaded(PLAYER);
        for (String bad : List.of("questIDLow:3", "questIDLow:4", "questIDLow")) {
            JsonObject malformed = NBTConverter.NBTtoJSON_Compound(savedProgress(lava, true), new JsonObject(), true);
            JsonObject entry = malformed.getAsJsonObject("questProgress:9").getAsJsonObject("0:10");
            entry.remove("questIDLow:4");
            entry.addProperty(bad, bad.equals("questIDLow:4") ? 30.1 : 30);
            writeWorld("QuestProgress/" + PLAYER + ".json", malformed);
            QuestInstance empty = new QuestInstance();
            QuestDatabase.INSTANCE.put(lava, empty);
            BqQuestInjector.restoreProgress(Set.of(lava));
            check("cell migration rejects malformed typed identity " + bad, !empty.isComplete(PLAYER));
        }
    }

    @SuppressWarnings("unchecked")
    private static void migrationPersistence(String family) throws Exception {
        reset();
        QuestInstance quest = new QuestInstance();
        boolean partial = family != null;
        betterquesting.api.questing.tasks.ITask task;
        if ("retrieval".equals(family)) {
            bq_standard.tasks.TaskRetrieval retrieval = new bq_standard.tasks.TaskRetrieval();
            retrieval.requiredItems.add(new betterquesting.api.utils.BigItemStack(net.minecraft.init.Items.apple, 2)); task = retrieval;
        } else if ("crafting".equals(family)) {
            bq_standard.tasks.TaskCrafting crafting = new bq_standard.tasks.TaskCrafting();
            crafting.requiredItems.add(new betterquesting.api.utils.BigItemStack(net.minecraft.init.Items.apple, 2)); task = crafting;
        } else if ("location".equals(family)) task = new bq_standard.tasks.TaskLocation();
        else task = new bq_standard.tasks.TaskCheckbox();
        quest.getTasks().add(0, task); quest.getTasks().add(1, new bq_standard.tasks.TaskCheckbox());
        NBTTagCompound definition = quest.writeToNBT(new NBTTagCompound());
        NBTConverter.UuidValueType.QUEST.writeId(QUEST, definition);
        write("quest.json", NBTConverter.NBTtoJSON_Compound(definition, new JsonObject(), true));
        if ("retrieval".equals(family) || "crafting".equals(family)) {
            NBTTagCompound user = new NBTTagCompound(); user.setString("uuid", PLAYER.toString()); user.setIntArray("data", new int[] { 1 });
            NBTTagList users = new NBTTagList(); users.appendTag(user);
            NBTTagCompound progress = new NBTTagCompound(); progress.setTag("userProgress", users); task.readProgressFromNBT(progress, false);
        } else task.setComplete(PLAYER);
        if (!partial) { quest.setComplete(PLAYER, 123); quest.setClaimed(PLAYER, 124); }
        QuestDatabase.INSTANCE.put(QUEST, quest);
        NBTTagCompound root = new NBTTagCompound(); root.setTag("questProgress", QuestDatabase.INSTANCE.writeProgressToNBT(new NBTTagList(), null));
        writeProgressFile("QuestProgress.json", root);
        QuestDatabase.INSTANCE.clear();
        betterquesting.handlers.SaveLoadHandler handler = nativeHandler();
        check("offline player starts readable", handler.ensurePlayerProgressLoaded(PLAYER));
        BqQuestInjector.inject();
        java.lang.reflect.Field dirty = handler.getClass().getDeclaredField("dirtyPlayers"); dirty.setAccessible(true);
        check("legacy " + family + " restored offline player is dirty", ((Set<UUID>) dirty.get(handler)).contains(PLAYER));
        java.lang.reflect.Method save = handler.getClass().getDeclaredMethod("saveProgress"); save.setAccessible(true);
        for (java.util.concurrent.Future<Void> f : (List<java.util.concurrent.Future<Void>>) save.invoke(handler)) f.get();
        check("legacy " + family + " native save creates per-player file", Files.isRegularFile(BQ_Settings.curWorldDir.toPath().resolve("QuestProgress/" + PLAYER + ".json")));
        QuestDatabase.INSTANCE.clear(); QuestInstance next = new QuestInstance(); next.readFromNBT(definition); QuestDatabase.INSTANCE.put(QUEST, next);
        handler = nativeHandler(); check("saved player reloads", handler.ensurePlayerProgressLoaded(PLAYER));
        check("legacy " + family + " next restart retains task and claim state", taskProgressMatches(next, family)
            && (partial ? !next.isComplete(PLAYER) : next.isComplete(PLAYER) && claimed(next)));
    }

    private static boolean taskProgressMatches(QuestInstance quest, String family) {
        betterquesting.api.questing.tasks.ITask task = quest.getTasks().getValue(0);
        if ("retrieval".equals(family)) return ((bq_standard.tasks.TaskRetrieval) task).getUsersProgress(PLAYER)[0] == 1;
        if ("crafting".equals(family)) return ((bq_standard.tasks.TaskCrafting) task).getUsersProgress(PLAYER)[0] == 1;
        return task.isComplete(PLAYER);
    }

    private static betterquesting.handlers.SaveLoadHandler nativeHandler() throws Exception {
        betterquesting.handlers.SaveLoadHandler handler = new betterquesting.handlers.SaveLoadHandler();
        betterquesting.handlers.SaveLoadHandler.INSTANCE = handler;
        java.lang.reflect.Field field = handler.getClass().getDeclaredField("dirProgress");
        field.setAccessible(true);
        field.set(handler, new java.io.File(BQ_Settings.curWorldDir, "QuestProgress"));
        return handler;
    }

    private static void completionReward(JsonObject quest, String target) {
        JsonObject reward = new JsonObject();
        reward.addProperty("rewardID:8", "bq_standard:questcompletion");
        reward.addProperty("index:3", 0);
        reward.addProperty("questID:8", target);
        JsonObject rewards = new JsonObject(); rewards.add("0:10", reward);
        quest.add("rewards:9", rewards);
    }

    /** The same native snapshot / definition reload / progress restore used by BQ's defaults command. */
    private static void nativeDefaultReload(boolean retainQuest) {
        NBTTagList definitions = retainQuest ? QuestDatabase.INSTANCE.writeToNBT(new NBTTagList(), null) : new NBTTagList();
        NBTTagList progress = QuestDatabase.INSTANCE.writeProgressToNBT(new NBTTagList(), null);
        QuestDatabase.INSTANCE.readFromNBT(definitions, false);
        QuestDatabase.INSTANCE.readProgressFromNBT(progress, false);
    }

    @SuppressWarnings("unchecked")
    private static void checkNativeParserFamilies() throws Exception {
        reset();
        NBTTagList definitions = QuestDatabase.INSTANCE.writeToNBT(new NBTTagList(), null);
        NBTTagList progress = QuestDatabase.INSTANCE.writeProgressToNBT(new NBTTagList(), null);
        NBTTagList lines = QuestLineDatabase.INSTANCE.writeToNBT(new NBTTagList(), null);
        for (String family : new String[] { "TaskBlockBreak", "TaskCheckbox", "TaskCrafting", "TaskFluid",
            "TaskHunt", "TaskInteractEntity", "TaskInteractItem", "TaskLocation", "TaskMeeting",
            "TaskOptionalRetrieval", "TaskRetrieval", "TaskScoreboard", "TaskXP", "RewardChoice",
            "RewardCommand", "RewardItem", "RewardQuestCompletion", "RewardScoreboard", "RewardXP" }) {
            QuestInstance definition = new QuestInstance();
            String group = family.startsWith("Task") ? "tasks" : "rewards";
            Object factory = Class.forName("bq_standard." + group + ".factory.Factory" + family).getField("INSTANCE").get(null);
            if (family.startsWith("Task")) {
                betterquesting.api2.registry.IFactoryData<betterquesting.api.questing.tasks.ITask, NBTTagCompound> taskFactory =
                    (betterquesting.api2.registry.IFactoryData<betterquesting.api.questing.tasks.ITask, NBTTagCompound>) factory;
                betterquesting.questing.tasks.TaskRegistry.INSTANCE.register(taskFactory);
                definition.getTasks().add(0, taskFactory.createNew());
            } else {
                betterquesting.api2.registry.IFactoryData<betterquesting.api.questing.rewards.IReward, NBTTagCompound> rewardFactory =
                    (betterquesting.api2.registry.IFactoryData<betterquesting.api.questing.rewards.IReward, NBTTagCompound>) factory;
                if (!family.equals("RewardQuestCompletion")) betterquesting.questing.rewards.RewardRegistry.INSTANCE.register(rewardFactory);
                definition.getRewards().add(0, rewardFactory.createNew());
            }
            NBTTagCompound tag = definition.writeToNBT(new NBTTagCompound());
            new QuestInstance().readFromNBT((NBTTagCompound) tag.copy());
            new QuestInstance().readFromNBT((NBTTagCompound) tag.copy());
            check("native detached parser has no quest database writes: " + family,
                definitions.equals(QuestDatabase.INSTANCE.writeToNBT(new NBTTagList(), null))
                    && progress.equals(QuestDatabase.INSTANCE.writeProgressToNBT(new NBTTagList(), null))
                    && lines.equals(QuestLineDatabase.INSTANCE.writeToNBT(new NBTTagList(), null)));
        }
    }

    private static QuestInstance current() {
        return (QuestInstance) QuestDatabase.INSTANCE.get(QUEST);
    }

    private static boolean claimed(QuestInstance quest) {
        NBTTagCompound completion = quest.getCompletionInfo(PLAYER);
        return completion != null && completion.getBoolean("claimed");
    }
    private static NBTTagCompound savedProgress(UUID questId, boolean claimed) {
        QuestInstance quest = new QuestInstance();
        quest.setComplete(PLAYER, 123);
        if (claimed) quest.setClaimed(PLAYER, 124);
        NBTTagCompound entry = quest.writeProgressToNBT(new NBTTagCompound(), null);
        NBTConverter.UuidValueType.QUEST.writeId(questId, entry);
        NBTTagList entries = new NBTTagList(); entries.appendTag(entry);
        NBTTagCompound root = new NBTTagCompound(); root.setTag("questProgress", entries); return root;
    }
    private static void writeProgressFile(String file, NBTTagCompound nbt) throws Exception {
        writeWorld(file, NBTConverter.NBTtoJSON_Compound(nbt, new JsonObject(), true));
    }
    private static void writeWorld(String file, JsonObject json) throws Exception {
        Path target = BQ_Settings.curWorldDir.toPath().resolve(file);
        Files.createDirectories(target.getParent()); Files.write(target, json.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void invalid(String name, Consumer<JsonObject> mutate) throws Exception {
        reset();JsonObject index=index();mutate.accept(index);writeIndex(index);
        NBTTagCompound before=live.writeToNBT(new NBTTagCompound());NBTTagCompound progress=live.writeProgressToNBT(new NBTTagCompound(),null);
        BqQuestInjector.inject();
        check(name+" preserves database and no stamp",QuestDatabase.INSTANCE.size()==1 && QuestDatabase.INSTANCE.get(QUEST)==live && line.get(QUEST)!=null && !stamp());
        check(name+" preserves definition/progress",before.equals(live.writeToNBT(new NBTTagCompound())) && progress.equals(live.writeProgressToNBT(new NBTTagCompound(),null)));
    }
    private static void reset() throws Exception {
        QuestDatabase.INSTANCE.clear();QuestLineDatabase.INSTANCE.clear();
        Path worlds = resources.resolve(".worlds"); Files.createDirectories(worlds);
        BQ_Settings.curWorldDir=Files.createTempDirectory(worlds, "gtsr-bq-world-").toFile();
        line=new QuestLine();QuestLineDatabase.INSTANCE.put(LINE,line);live=seed(QUEST,line);
        JsonObject l=new JsonObject();l.addProperty("questLineIDHigh:4",HIGH);l.addProperty("questLineIDLow:4",1);write("line.json",l);
        QuestInstance replacement=new QuestInstance();replacement.setProperty(NativeProps.NAME,"replacement");NBTTagCompound q=replacement.writeToNBT(new NBTTagCompound());NBTConverter.UuidValueType.QUEST.writeId(QUEST,q);write("quest.json",NBTConverter.NBTtoJSON_Compound(q,new JsonObject(),true));
        NBTTagCompound e=new NBTTagCompound();NBTConverter.UuidValueType.QUEST.writeId(QUEST,e);e.setInteger("x",12);e.setInteger("y",24);write("entry.json",NBTConverter.NBTtoJSON_Compound(e,new JsonObject(),true));
        JsonObject entry=new JsonObject();entry.addProperty("questFile","quest.json");entry.addProperty("entryFile","entry.json");JsonArray entries=new JsonArray();entries.add(entry);
        JsonObject spec=new JsonObject();spec.addProperty("idHigh",HIGH);spec.addProperty("idLow",1);spec.addProperty("orderIndex",900);spec.addProperty("lineFile","line.json");spec.add("entries",entries);JsonArray lines=new JsonArray();lines.add(spec);JsonObject index=new JsonObject();index.add("questLines",lines);writeIndex(index);
    }
    private static QuestInstance seed(UUID id,QuestLine target){QuestInstance q=new QuestInstance();q.setProperty(NativeProps.NAME,"original");q.setComplete(PLAYER,123);q.setClaimed(PLAYER,124);QuestDatabase.INSTANCE.put(id,q);target.put(id,new QuestLineEntry(new NBTTagCompound()));return q;}
    private static JsonObject index(){return read("assets/gtsr/bqquests/index.json");}
    private static JsonObject spec(JsonObject index){return index.getAsJsonArray("questLines").get(0).getAsJsonObject();}
    private static boolean stamp(){return new java.io.File(BQ_Settings.curWorldDir,"gtsr-injected.json").isFile();}
    private static void writeIndex(JsonObject index){write("assets/gtsr/bqquests/index.json",index);}
    private static JsonObject read(String path){try{return new JsonParser().parse(new String(Files.readAllBytes(resources.resolve(path)),StandardCharsets.UTF_8)).getAsJsonObject();}catch(Exception e){throw new RuntimeException(e);}}
    private static void edit(String path,Consumer<JsonObject> edit){JsonObject j=read(path);edit.accept(j);write(path,j);}
    private static void remove(String path){try{Files.delete(resources.resolve(path));}catch(Exception e){throw new RuntimeException(e);}}
    private static void write(String path,JsonObject json){try{Path target=resources.resolve(path);Files.createDirectories(target.getParent());Files.write(target,json.toString().getBytes(StandardCharsets.UTF_8));}catch(Exception e){throw new RuntimeException(e);}}
    private static void check(String name,boolean pass){checks++;if(!pass)failures++;System.out.println((pass?"PASS ":"FAIL ")+name);}
}
