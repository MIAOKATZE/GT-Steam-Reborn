// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
package com.miaokatze.gtsr.loader.recipes;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtsr.ContractSupport;
import com.miaokatze.gtsr.Tags;
import com.miaokatze.gtsr.client.tooltip.GTSRTooltipCatalog;
import com.miaokatze.gtsr.common.dimension.prosperity.air.GTSRProsperityAirMaterials;
import com.miaokatze.gtsr.common.dimension.prosperity.fluid.ProsperityFluidContainers;
import com.miaokatze.gtsr.common.dimension.prosperity.industrial.IndustrialRecipeLedger;
import com.miaokatze.gtsr.common.dimension.prosperity.industrial.ProsperityIndustrialDusts;
import com.miaokatze.gtsr.common.dimension.prosperity.industrial.ProsperityIndustrialMaterials;
import com.miaokatze.gtsr.crossmod.bq.BqQuestInjector;
import com.miaokatze.gtsr.register.GTSRItemOrderCatalog;
import com.miaokatze.miaokatzecore.api.bq.QuestPackPreflight;

import betterquesting.api.questing.IQuest;
import betterquesting.api.storage.BQ_Settings;
import betterquesting.api.utils.BigItemStack;
import betterquesting.api.utils.JsonHelper;
import betterquesting.api.utils.NBTConverter;
import betterquesting.api2.utils.ParticipantInfo;
import betterquesting.questing.QuestInstance;
import betterquesting.questing.tasks.TaskRegistry;
import bq_standard.tasks.TaskRetrieval;
import bq_standard.tasks.factory.FactoryTaskRetrieval;
import cpw.mods.fml.common.DummyModContainer;
import cpw.mods.fml.common.LoadController;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.ModMetadata;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.objects.ItemData;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

/** Actual registered fluids, native IC2 cells, native GT recipe matching and native BQ NBT matching. */
public final class NativeFluidConsumerContracts {

    private NativeFluidConsumerContracts() {}

    public static void main(String[] args) throws Exception {
        if (!com.miaokatze.gtsr.ContractSupport.enterNativeBootstrap(NativeFluidConsumerContracts.class, args)) return;
        Class<?> registrations = Class
            .forName("com.miaokatze.gtsr.common.dimension.prosperity.fluid.NativeFluidRegistrationContracts");
        registrations.getMethod("bootstrapRegistrations")
            .invoke(null);
        try {
            bootstrapNativeCell();
            cellContracts();
            reactionContracts();
            questContracts();
            shippedQuestPack();
            presentationContracts();
            System.out.println(
                "PASS native fluid consumers checks=" + checks()
                    + " game_started=false original_world_io=false temporary_stamp_io=true");
        } finally {
            registrations.getMethod("cleanupFixture")
                .invoke(null);
        }
    }

    /** Calls the real IC2 constructor and uses its native capacity, fill, drain and NBT implementations. */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public static void bootstrapNativeCell() throws Exception {
        Field controller = com.miaokatze.gtsr.ContractSupport.field(Loader.class, "modController");
        Object instance = controller.get(Loader.instance());
        Field active = com.miaokatze.gtsr.ContractSupport.field(LoadController.class, "activeContainer");
        Object previous = active.get(instance);
        ModMetadata metadata = new ModMetadata();
        metadata.modId = "IC2";
        metadata.name = "Native IC2 cell contract";
        active.set(instance, new DummyModContainer(metadata));
        Item cell;
        try {
            Class<? extends Enum> names = (Class<? extends Enum>) Class.forName("ic2.core.init.InternalName");
            Object name = Enum.valueOf(names, "itemFluidCell");
            cell = (Item) Class.forName("ic2.core.item.ItemFluidCell")
                .getConstructor(names)
                .newInstance(name);
        } finally {
            active.set(instance, previous);
        }
        ItemStack empty = new ItemStack(cell);
        ItemList.Cell_Universal_Fluid.set(empty);
        Class.forName("ic2.core.Ic2Items")
            .getField("FluidCell")
            .set(null, empty.copy());
        new gregtech.common.items.ItemFluidDisplay();
        ItemList.Cell_Empty.set(new ItemStack(net.minecraft.init.Items.bucket, 1, 7));
        metadata = new ModMetadata();
        metadata.modId = "gtsr";
        metadata.name = "Material cells fixture";
        active.set(instance, new DummyModContainer(metadata));
        try {
            ProsperityFluidContainers.registerCells();
        } finally {
            active.set(instance, previous);
        }
    }

    private static void cellContracts() {
        FluidStack target = GTSRProsperityAirMaterials.WastesSigh.getGas(1000);
        ItemStack nativeCell = ProsperityFluidContainers.filledCell(target, 17);
        check(nativeCell.stackSize == 17 && target.amount == 1000, "fill copies quantity and does not consume source");
        check(
            GTUtility.getFluidForFilledItem(nativeCell, true)
                .isFluidEqual(target),
            "native full cell has named fluid");
        ItemStack empty = GTUtility.getContainerForFilledItem(nativeCell, true);
        check(
            empty.getItem() == nativeCell.getItem() && GTUtility.getFluidForFilledItem(empty, true) == null,
            "native shell is same universal cell and actually empty");
        ItemStack wrong = ProsperityFluidContainers.filledCell(GTSRProsperityAirMaterials.ThickGrease.getGas(1000));
        check(
            nativeCell.isItemEqual(wrong) && !ItemStack.areItemStackTagsEqual(nativeCell, wrong),
            "different fluids really share Item/Damage but have distinct native NBT");
    }

    private static void reactionContracts() {
        AbyssalObsessionRecipes.registerAbyssalReaction();
        check(
            RecipeMaps.chemicalReactorRecipes.getAllRecipes()
                .size() == 2,
            "one singleblock reaction per shell");
        check(
            RecipeMaps.multiblockChemicalReactorRecipes.getAllRecipes()
                .size() == 1,
            "one LCR reaction");
        FluidStack obsession = ProsperityIndustrialMaterials.get("planned:prosperity_obsession")
            .getFluid(1000);
        FluidStack steam = GTSRProsperityAirMaterials.SanzuResidualSteam.getGas(1000);
        ItemStack correct = ProsperityFluidContainers.filledCell(obsession);
        GTRecipe single = RecipeMaps.chemicalReactorRecipes.findRecipeQuery()
            .items(correct)
            .fluids(steam)
            .voltage(120)
            .find();
        GTRecipe standard = RecipeMaps.chemicalReactorRecipes.findRecipeQuery()
            .items(ProsperityFluidContainers.standardCell(obsession.getFluid(), 1))
            .fluids(steam)
            .voltage(120)
            .find();
        check(
            standard != null && standard != single
                && standard.mOutputs.length == 1
                && ItemList.Cell_Empty.isStackEqual(standard.mOutputs[0], false, false),
            "standard reaction returns its GT shell");
        GTRecipe large = RecipeMaps.multiblockChemicalReactorRecipes.getAllRecipes()
            .iterator()
            .next();
        check(
            single != null && single.isNBTSensitive
                && single.mInputs.length == 1
                && single.mOutputs.length == 1
                && ItemList.Cell_Universal_Fluid.isStackEqual(single.mOutputs[0], false, true),
            "singleblock explicitly requires NBT and returns one physical shell");
        check(
            large.mInputs.length == 0 && large.mOutputs.length == 0 && large.mFluidInputs.length == 2,
            "LCR takes two fluids and cannot manufacture empty cells");
        for (GTRecipe recipe : new GTRecipe[] { single, standard, large }) {
            check(
                recipe.mDuration == 200 && recipe.mEUt == 120
                    && recipe.mFluidOutputs.length == 1
                    && recipe.mFluidOutputs[0].amount == 2000,
                "reaction quantity/time/EU preserved");
        }
        for (ItemStack wrong : new ItemStack[] { ProsperityFluidContainers.emptyCell(1),
            ProsperityFluidContainers.filledCell(new FluidStack(FluidRegistry.WATER, 1000)),
            ProsperityFluidContainers.filledCell(GTSRProsperityAirMaterials.WastesSigh.getGas(1000)) }) {
            check(
                RecipeMaps.chemicalReactorRecipes.findRecipeQuery()
                    .items(wrong)
                    .fluids(steam)
                    .voltage(120)
                    .cachedRecipe(single)
                    .find() == null,
                "native GT cached lookup rejects wrong/empty fluid cell");
        }
    }

    private static void shippedQuestPack() throws Exception {
        betterquesting.core.BetterQuesting.logger = org.apache.logging.log4j.LogManager.getLogger("BQ-test");
        bq_standard.core.BQ_Standard.logger = betterquesting.core.BetterQuesting.logger;
        // Retrieval is already registered by upgradeContracts.
        TaskRegistry.INSTANCE.register(bq_standard.tasks.factory.FactoryTaskCheckbox.INSTANCE);
        TaskRegistry.INSTANCE.register(bq_standard.tasks.factory.FactoryTaskCrafting.INSTANCE);
        TaskRegistry.INSTANCE.register(bq_standard.tasks.factory.FactoryTaskLocation.INSTANCE);
        betterquesting.questing.rewards.RewardRegistry.INSTANCE
            .register(bq_standard.rewards.factory.FactoryRewardItem.INSTANCE);
        betterquesting.questing.rewards.RewardRegistry.INSTANCE
            .register(bq_standard.rewards.factory.FactoryRewardChoice.INSTANCE);
        Method read = BqQuestInjector.class.getDeclaredMethod("readNbtResource", String.class);
        read.setAccessible(true);
        try (InputStream stream = NativeFluidConsumerContracts.class
            .getResourceAsStream("/assets/gtsr/bqquests/index.json")) {
            JsonObject index = new JsonParser().parse(new InputStreamReader(stream, StandardCharsets.UTF_8))
                .getAsJsonObject();
            QuestPackPreflight.prepareResources(index.getAsJsonArray("questLines"), path -> {
                try {
                    return (NBTTagCompound) read.invoke(null, path);
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(path, e);
                }
            }, 0x4754535200000000L);
        }
    }

    private static void questContracts() throws Exception {
        Method resolve = BqQuestInjector.class
            .getDeclaredMethod("resolveRuntimeTargets", com.google.gson.JsonElement.class);
        resolve.setAccessible(true);
        String[] gases = { "wastesigh", "thickgrease", "metalgrit", "umbralmire", "sanzu_residual_steam",
            "withered_breath" };
        String[] files = { "WasteSighFeedsto-R1RTUgAAAAAAAAAAAAAARw==", "ThickGreaseFeeds-R1RTUgAAAAAAAAAAAAAASA==",
            "MetalGritFeedsto-R1RTUgAAAAAAAAAAAAAASQ==", "UmbralMireFeedst-R1RTUgAAAAAAAAAAAAAASg==",
            "SanzuResidualSte-R1RTUgAAAAAAAAAAAAAASw==", "WitheredBreathFe-R1RTUgAAAAAAAAAAAAAATA==" };
        UUID player = UUID.fromString("47545352-0000-0000-0000-000000000175");
        for (int i = 0; i < gases.length; i++) {
            String gas = gases[i];
            JsonObject quest;
            String resource = "/assets/gtsr/bqquests/Quests/GTSteamReborn-R1RTUgAAAAAAAAAAAAAAAQ==/" + files[i]
                + ".json";
            try (InputStream stream = NativeFluidConsumerContracts.class.getResourceAsStream(resource)) {
                check(stream != null, "bundled gas quest exists");
                quest = new JsonParser().parse(new InputStreamReader(stream, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            }
            JsonObject task = quest.getAsJsonObject("tasks:9")
                .getAsJsonObject("0:10");
            check(
                task.get("ignoreNBT:1")
                    .getAsInt() == 0
                    && task.get("partialMatch:1")
                        .getAsInt() == 1,
                "bundled gas target checks Fluid NBT and allows unrelated extra tags");
            // A definition still carrying the old permissive flags must also be repaired at resolution.
            task.addProperty("ignoreNBT:1", 1);
            task.addProperty("partialMatch:1", 0);
            JsonObject reward = quest.getAsJsonObject("rewards:9")
                .getAsJsonObject("0:10")
                .getAsJsonObject("rewards:9")
                .getAsJsonObject("0:10");
            // A literal IC2 target uses the exact same conversion as a dynamic gas, even above byte range.
            JsonObject literal = new JsonParser().parse(task.toString())
                .getAsJsonObject();
            JsonObject stack = new JsonParser().parse(reward.toString())
                .getAsJsonObject();
            stack.addProperty("Count:3", 130);
            literal.getAsJsonObject("requiredItems:9")
                .add("0:10", stack);
            resolve.invoke(null, literal);
            resolve.invoke(null, quest);
            check(
                quest.get("questIDHigh:4")
                    .getAsLong() == 5139824686389002240L
                    && quest.get("questIDLow:4")
                        .getAsLong() == 71 + i
                    && task.get("index:3")
                        .getAsInt() == 0,
                "target replacement preserves existing quest and task progress identities");
            NBTTagCompound nbt = NBTConverter.JSONtoNBT_Object(task, new NBTTagCompound(), true);
            TaskRetrieval retrieval = new TaskRetrieval();
            retrieval.readFromNBT(nbt);
            check(
                !retrieval.ignoreNBT && retrieval.partialMatch
                    && !retrieval.requiredItems.get(0)
                        .hasOreDict(),
                "only targeted retrieval uses exact NBT without ore fallback: " + gas);
            ItemStack required = retrieval.requiredItems.get(0)
                .getBaseStack();
            FluidStack contents = GTUtility.getFluidForFilledItem(required, true);
            check(
                contents != null && contents.amount == 1000
                    && gas.equals(
                        contents.getFluid()
                            .getName()),
                "BQ stores actual native fluid cell: " + gas);
            check(
                required.isItemEqual(ProsperityFluidContainers.standardCell(contents.getFluid(), 1)),
                "BQ previews the dedicated cell: " + gas);
            JsonObject icon = quest.getAsJsonObject("properties:10")
                .getAsJsonObject("betterquesting:10")
                .getAsJsonObject("icon:10");
            check(
                literal.get("gtsrCellDetection:1")
                    .getAsInt() == 1 && displaysCell(stack, required, 130)
                    && displaysCell(icon, required, 1)
                    && displaysCell(reward, required, 32),
                "IC2 targets, rewards and icons use the same dedicated cell with unchanged counts: " + gas);
            if (i == 0) upgradeContracts(quest, player);
            QuestInstance detection = new QuestInstance();
            detection.getTasks()
                .add(0, retrieval);
            NBTTagCompound definition = NBTConverter.JSONtoNBT_Object(quest, new NBTTagCompound(), true);
            TaskRetrieval actual = installDetection(detection, definition);
            ItemStack universal = ProsperityFluidContainers.filledCell(contents);
            check(
                !actual.consume && !actual.autoConsume
                    && !actual.canAcceptItem(player, null, universal)
                    && !actual.canAcceptItem(player, null, required),
                "BQ never submits detected cells");
            ItemStack named = universal.copy();
            NBTTagCompound display = new NBTTagCompound();
            display.setString("Name", "Named correct native fluid cell");
            named.getTagCompound()
                .setTag("display", display);
            named.getTagCompound()
                .setString("gtsr_contract_extra", "preserved");
            ItemStack wrongAmount = universal.copy();
            wrongAmount.getTagCompound()
                .getCompoundTag("Fluid")
                .setInteger("Amount", 999);
            ItemStack wrongName = universal.copy();
            wrongName.getTagCompound()
                .getCompoundTag("Fluid")
                .setString("FluidName", "water");
            FluidStack other = Materials.get(gas.equals("wastesigh") ? "thickgrease" : "wastesigh")
                .getGas(1000);
            ParticipantInfo party = detectorParty(player);
            Map.Entry<UUID, IQuest> entry = new java.util.AbstractMap.SimpleImmutableEntry<>(
                new UUID(5139824686389002240L, 71 + i),
                detection);
            actual.retrieveItems(
                party,
                entry,
                new ItemStack[] { wrongAmount, wrongName, ProsperityFluidContainers.emptyCell(1),
                    ProsperityFluidContainers.filledCell(other), ProsperityFluidContainers.preferredCell(other, 1) });
            check(
                !actual.isComplete(player) && actual.getUsersProgress(player)[0] == 0,
                "empty, wrong fluid and 999 mB rejected: " + gas);
            actual.requiredItems.get(0).stackSize = 2;
            actual.retrieveItems(party, entry, new ItemStack[] { named });
            check(
                !actual.isComplete(player) && actual.getUsersProgress(player)[0] == 1,
                "observation station counts a single named IC2 cell once");
            ItemStack standard = required.copy();
            party.PLAYER.inventory.mainInventory[0] = standard;
            actual.detect(party, entry);
            check(
                !actual.isComplete(player) && actual.getUsersProgress(player)[0] == 1,
                "repeated detection never accumulates the same cell");
            party.PLAYER.inventory.mainInventory[1] = named;
            actual.detect(party, entry);
            check(
                actual.isComplete(player) && actual.getUsersProgress(player)[0] == 2
                    && standard.stackSize == 1
                    && named.stackSize == 1
                    && "preserved".equals(
                        named.getTagCompound()
                            .getString("gtsr_contract_extra")),
                "mixed full cells count together without consumption or NBT writes: " + gas);
        }
        JsonObject foreign = new JsonParser()
            .parse(
                "{\"taskID:8\":\"bq_standard:retrieval\",\"ignoreNBT:1\":1,"
                    + "\"partialMatch:1\":1,\"requiredItems:9\":{\"0:10\":{\"OreDict:8\":\"cellHydrogen\"}}}")
            .getAsJsonObject();
        String before = foreign.toString();
        resolve.invoke(null, foreign);
        check(before.equals(foreign.toString()), "unrelated retrieval task remains byte-equivalent JSON");
    }

    private static boolean displaysCell(JsonObject json, ItemStack expected, int count) {
        BigItemStack stack = JsonHelper
            .JsonToItemStack(NBTConverter.JSONtoNBT_Object(json, new NBTTagCompound(), true));
        return stack.stackSize == count && expected.isItemEqual(stack.getBaseStack())
            && ItemStack.areItemStackTagsEqual(expected, stack.getBaseStack());
    }

    /** The BQ inventory/observation detector runs unchanged. No live cache or connected client. */
    private static final class DetectionParty extends ParticipantInfo {

        private DetectionParty() {
            super(null);
        }

        @Override
        public void markDirtyParty(UUID id) {}
    }

    private static ParticipantInfo detectorParty(UUID id) throws Exception {
        EntityPlayerMP actor = ContractSupport.allocate(EntityPlayerMP.class);
        actor.inventory = new InventoryPlayer(actor);
        ParticipantInfo party = ContractSupport.allocate(DetectionParty.class);
        ContractSupport.set(party, "PLAYER", actor);
        ContractSupport.set(party, "UUID", id);
        ContractSupport.set(party, "ALL_UUIDS", java.util.Collections.singletonList(id));
        ContractSupport.set(party, "ACTIVE_PLAYERS", java.util.Collections.singletonList(actor));
        return party;
    }

    private static TaskRetrieval installDetection(QuestInstance quest, NBTTagCompound def) throws Exception {
        Method install = BqQuestInjector.class
            .getDeclaredMethod("installCellDetections", IQuest.class, NBTTagCompound.class);
        install.setAccessible(true);
        NBTTagCompound before = quest.writeToNBT(new NBTTagCompound());
        install.invoke(null, quest, def);
        TaskRetrieval task = (TaskRetrieval) quest.getTasks()
            .getValue(0);
        install.invoke(null, quest, def);
        check(
            task.getClass() != TaskRetrieval.class && task == quest.getTasks()
                .getValue(0) && before.equals(quest.writeToNBT(new NBTTagCompound())),
            "the transient detector preserves native IDs, definitions and task indices on repeated installation");
        return task;
    }

    private static void upgradeContracts(JsonObject definition, UUID player) throws Exception {
        TaskRegistry.INSTANCE.register(FactoryTaskRetrieval.INSTANCE);
        NBTTagCompound def = NBTConverter.JSONtoNBT_Object(definition, new NBTTagCompound(), true);
        // Reward parsing is unrelated to the container definition/unchanged progress path.
        def.removeTag("rewards");
        QuestInstance existing = new QuestInstance();
        existing.readFromNBT(def);
        TaskRetrieval old = (TaskRetrieval) existing.getTasks()
            .getValue(0);
        old.requiredItems.set(
            0,
            new BigItemStack(
                ProsperityFluidContainers.filledCell(
                    Materials.get("wastesigh")
                        .getGas(1000))));
        old.ignoreNBT = true;
        old.partialMatch = false;
        existing.setComplete(player, 123);
        existing.setClaimed(player, 124);
        UUID partial = UUID.fromString("47545352-0000-0000-0000-000000000176");
        NBTTagCompound user = new NBTTagCompound();
        user.setString("uuid", partial.toString());
        user.setIntArray("data", new int[] { 1 });
        NBTTagList users = new NBTTagList();
        users.appendTag(user);
        NBTTagCompound progress = new NBTTagCompound();
        progress.setTag("userProgress", users);
        old.readProgressFromNBT(progress, true);

        Method needsRefresh = BqQuestInjector.class.getDeclaredMethod("isDefinitionRefreshNeeded");
        Method refresh = BqQuestInjector.class
            .getDeclaredMethod("refreshDefinition", betterquesting.api.questing.IQuest.class, NBTTagCompound.class);
        Method writeStamp = BqQuestInjector.class.getDeclaredMethod("writeStamp", String.class);
        needsRefresh.setAccessible(true);
        refresh.setAccessible(true);
        writeStamp.setAccessible(true);
        java.io.File previous = BQ_Settings.curWorldDir;
        Path directory = Files.createTempDirectory("gtsr-bq-native-cell-stamp-");
        Path stamp = directory.resolve("gtsr-injected.json");
        try {
            BQ_Settings.curWorldDir = directory.toFile();
            JsonObject oldStamp = new JsonObject();
            oldStamp.addProperty("version", Tags.VERSION);
            Files.write(
                stamp,
                oldStamp.toString()
                    .getBytes(StandardCharsets.UTF_8));
            check((Boolean) needsRefresh.invoke(null), "same-version old stamp refreshes permissive cell definitions");
            refresh.invoke(null, existing, def);
            TaskRetrieval updated = installDetection(existing, def);
            check(
                !updated.ignoreNBT && updated.partialMatch
                    && updated.requiredItems.get(0)
                        .getOreDict()
                        .isEmpty(),
                "existing definition receives exact native fluid target");
            check(
                updated.getUsersProgress(partial)[0] == 1 && !existing.isComplete(partial),
                "definition refresh retains submitted count and incomplete status by original task index");
            check(
                existing.isComplete(player) && existing.getCompletionInfo(player)
                    .getBoolean("claimed"),
                "definition refresh retains completed and claimed state");
            writeStamp.invoke(null, Tags.VERSION);
            check(!(Boolean) needsRefresh.invoke(null), "new definition revision makes repeat startup idempotent");
            BQ_Settings.curWorldDir = directory.resolve("cold/betterquesting")
                .toFile();
            writeStamp.invoke(null, Tags.VERSION);
            check(
                Files.isRegularFile(directory.resolve("cold/betterquesting/gtsr-injected.json")),
                "first startup creates the missing BQ directory before publishing its stamp");
            check(
                !(Boolean) needsRefresh.invoke(null),
                "cold-start stamp reads back without a repeated definition refresh");
        } finally {
            BQ_Settings.curWorldDir = previous;
            Files.deleteIfExists(directory.resolve("cold/betterquesting/gtsr-injected.json"));
            Files.deleteIfExists(directory.resolve("cold/betterquesting"));
            Files.deleteIfExists(directory.resolve("cold"));
            Files.deleteIfExists(stamp);
            Files.delete(directory);
        }
    }

    private static void presentationContracts() throws Exception {
        List<ItemStack> generated = GTSRItemOrderCatalog.generatedDimensionItems();
        int cells = 0, displays = 0, dusts = 0;
        for (ItemStack stack : generated) {
            if (stack.getItem() == ItemList.Cell_Universal_Fluid.getItem()) cells++;
            if (stack.getItem() == ItemList.Display_Fluid.getItem()) displays++;
            if (GTSRItemOrderCatalog.isOwnedIndustrialDust(stack)) dusts++;
        }
        check(cells == 49 && displays == 49, "all 49 native NBT variants and real GT displays are available");
        check(dusts == 40 && generated.size() == 138, "exact 40 Forge dust items plus 49 cells and 49 displays");
        var groups = GTSRItemOrderCatalog.materialGroups();
        check(
            groups.get("prosperity_dusts")
                .size() == 40
                && groups.get("prosperity_fluids")
                    .size() == 49,
            "all prosperity materials collapse separately");
        for (ItemStack stack : generated) {
            boolean cellVariant = stack.getItem() == ItemList.Cell_Universal_Fluid.getItem();
            String group = GTSRItemOrderCatalog.isOwnedIndustrialDust(stack) ? "prosperity_dusts" : "prosperity_fluids";
            check(
                groups.get(group)
                    .stream()
                    .anyMatch(stack::isItemEqual) != cellVariant,
                "only exact dust and GT display entries collapse");
        }
        List<ItemStack> ordered = GTSRItemOrderCatalog.rawItems();
        Set<String> dustNames = new HashSet<>();
        for (IndustrialRecipeLedger.MaterialDefinition definition : IndustrialRecipeLedger.get().materials) {
            if (!"dust".equals(definition.phase)) continue;
            Materials material = ProsperityIndustrialMaterials.get(definition.id);
            OrePrefixes form = OrePrefixes.dust;
            ItemStack owned = ProsperityIndustrialDusts.get(definition.id, 1);
            String name = ProsperityIndustrialDusts.registryName(definition.id);
            ItemData data = GTOreDictUnificator.getItemData(owned);
            check(
                name.startsWith("gtsr:") && dustNames.add(name)
                    && name.equals(Item.itemRegistry.getNameForObject(owned.getItem()))
                    && Item.itemRegistry.getObject(name) == owned.getItem()
                    && owned.getItemDamage() == 0,
                "unique stable Forge dust registry name and reverse lookup");
            check(
                data != null && data.mPrefix == form
                    && data.mMaterial != null
                    && data.mMaterial.mMaterial == material
                    && data.mMaterial.mAmount == form.getMaterialAmount(),
                "native GT ItemData retains exact powder form, amount and facade");
            check(
                GTSRItemOrderCatalog.isOwnedIndustrialDust(owned) && GTSRItemOrderCatalog.isDimensionItem(owned)
                    && generated.stream()
                        .anyMatch(owned::isItemEqual)
                    && ordered.stream()
                        .anyMatch(owned::isItemEqual),
                "all true registered powders reach both presentation catalogs");
            ItemStack invalidMeta = new ItemStack(owned.getItem(), 1, 1);
            check(
                !GTSRItemOrderCatalog.isOwnedIndustrialDust(invalidMeta)
                    && !GTSRItemOrderCatalog.isDimensionItem(invalidMeta),
                "unregistered dust metadata is excluded");
        }
        check(dustNames.size() == 40, "one registered name per full dust");
        for (ItemStack stack : GTSRItemOrderCatalog.rawItems()) check(
            stack.getItem() != ItemList.Cell_Universal_Fluid.getItem(),
            "Core catalog never claims shared IC2 cell Item/Damage");
        List<ItemStack> nativeSubitems = new ArrayList<>();
        Item cell = ItemList.Cell_Universal_Fluid.getItem();
        cell.getSubItems(cell, null, nativeSubitems);
        for (ItemStack stack : generated) if (stack.getItem() == cell) {
            check(
                nativeSubitems.stream()
                    .anyMatch(
                        nativeStack -> nativeStack.isItemEqual(stack)
                            && ItemStack.areItemStackTagsEqual(nativeStack, stack)),
                "IC2 native subitems include real registered fluid NBT");
        }
        GTSRTooltipCatalog.initialize();
        for (ItemStack stack : generated)
            check(GTSRTooltipCatalog.descriptionKeys(stack) != null, "catalog form receives content-specific tooltip");
        ItemStack owned = ProsperityIndustrialDusts.get("planned:prosperity_dust", 1);
        check(
            GTSRTooltipCatalog.descriptionKeys(new ItemStack(owned.getItem(), 1, 1)) == null,
            "tooltip does not claim unregistered metadata of a true GTSR dust item");
        Method itemFactory = com.miaokatze.gtsr.ContractSupport
            .method(PortableWeaponRecipeContracts.class, "item", String.class);
        ItemStack oreLookalike = new ItemStack((Item) itemFactory.invoke(null, "gtsr_native_contract:foreign_dust"));
        GTOreDictUnificator.addItemData(
            oreLookalike,
            new ItemData(OrePrefixes.dust, ProsperityIndustrialMaterials.get("planned:prosperity_dust")));
        check(
            GTOreDictUnificator.getItemData(oreLookalike) != null
                && !GTSRItemOrderCatalog.isOwnedIndustrialDust(oreLookalike)
                && !GTSRItemOrderCatalog.isDimensionItem(oreLookalike)
                && GTSRTooltipCatalog.descriptionKeys(oreLookalike) == null,
            "foreign item with the same real GT ItemData cannot impersonate the registered GTSR powder");
        check(
            GTSRTooltipCatalog.descriptionKeys(ProsperityFluidContainers.emptyCell(1)) == null,
            "empty IC2 cell remains outside GTSR tooltip ownership");
        check(
            GTSRTooltipCatalog.descriptionKeys(
                ProsperityFluidContainers.filledCell(new FluidStack(FluidRegistry.WATER, 1000))) == null,
            "native water cell retains its original tooltip");
    }

}
