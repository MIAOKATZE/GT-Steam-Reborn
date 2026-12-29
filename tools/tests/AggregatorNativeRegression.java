import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.apache.commons.lang3.tuple.Pair;

import com.google.common.io.CharSource;
import com.gtnewhorizon.structurelib.structure.IChannelDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.machine.MTECrustMatterAggregator;
import com.miaokatze.gtsr.common.terminal.AggregatorTerminalData;
import com.miaokatze.gtsr.loader.MachineLoader;

import bartworks.common.configs.Configuration;
import bartworks.system.material.WerkstoffLoader;
import bwcrossmod.galacticgreg.VoidMinerUtility;
import cpw.mods.fml.common.asm.transformers.AccessTransformer;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.FMLRelaunchLog;
import cpw.mods.fml.relauncher.Side;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.VoidingMode;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchMultiInput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.util.GTUtility;
import gregtech.common.GTMockWorld;
import gtneioreplugin.plugin.block.BlockDimensionDisplay;
import gtneioreplugin.plugin.item.ItemDimensionDisplay;

/** GT .277 with real controllers, NBT, input hatches and a deterministic one-ore pool. */
public final class AggregatorNativeRegression {

    private static final String STEAM = "steam";
    private static final String DENSE = "densesteam";
    private static final String DENSE_HOT = "densesuperheatedsteam";
    private static final String DENSE_CRITICAL = "densesupercriticalsteam";
    private static final String UU = "ic2uumatter";
    private static final int[] SLOTS = { 1, 2, 3, 4, 25 };
    private static final int[] COSTS = { 1, 2, 4, 7, 301 };
    private static final int[] TIER_DRAWS = { 1, 2, 4, 8, 16 };
    private static final int[] TIER_COSTS = { 1, 4, 16, 64, 128 };

    private static Method nativeTick;
    private static GTMockWorld world;
    private static ItemStack overworld;
    private static ItemStack nether;
    private static ItemStack end;

    public static void main(String[] args) throws Exception {
        Issue37RegistrationRegression.launch(AggregatorNativeRegression.class.getName(), "5.09.54.279");
    }

    public static void run(String version) throws Exception {
        Issue37Runtime.set(null, FMLRelaunchLog.class, "side", Side.SERVER);
        Launch.classLoader.registerTransformer(GtNbtAccess.class.getName());
        Issue37Runtime.bootstrap(version);
        registerAggregator();
        Configuration.multiblocks.voidMinerBlacklist = new String[0];
        for (var gas : List.of(WerkstoffLoader.Neon, WerkstoffLoader.Krypton, WerkstoffLoader.Xenon, WerkstoffLoader.Oganesson)) {
            var fluid = new Fluid("aggregator_fixture_gas_" + gas.getmID());
            FluidRegistry.registerFluid(fluid);
            WerkstoffLoader.fluids.put(gas, fluid);
        }
        installPool("Overworld", Items.coal, 6.25F);
        installPool("Nether", Items.iron_ingot, 6.25F);
        installPool("The End", Items.diamond, 1F / 128F);
        overworld = registerDimension("Ow");
        nether = registerDimension("Ne");
        end = registerDimension("ED");
        FluidRegistry.registerFluid(new Fluid(UU));
        GameRegistry.registerTileEntity(DetachedTile.class, "aggregator_fixture_tile");
        ItemList.Display_Fluid.set(Items.bucket);
        world = new GTMockWorld();
        nativeTick = MTEMultiBlockBase.class.getDeclaredMethod("runMachine", IGregTechTileEntity.class, long.class);
        nativeTick.setAccessible(true);
        System.out.println("RESULT controller-source " + MTECrustMatterAggregator.class.getProtectionDomain()
            .getCodeSource().getLocation());

        List<String> failures = new ArrayList<>();
        ControllerRevision revision = ControllerRevision.SINGULARITY_CRUST_STEAM_BORER;
        require(GregTechAPI.METATILEENTITIES[revision.oldId()] == null, "retired controller ID remains vacant");
        short id = (short) revision.newId();
        require(id == 14812, "default aggregator ID");
        scenario(failures, id + " tiered material channel", () -> materials(id));
        scenario(failures, id + " required module and single tick recovery", () -> fallback(id));
        for (int i = 0; i < SLOTS.length; i++) {
            int slots = SLOTS[i];
            int cost = COSTS[i];
            for (String steam : List.of(STEAM, DENSE)) {
                for (boolean directional : new boolean[] { false, true }) {
                    scenario(failures, id + " " + steam + " slots=" + slots + " directional=" + directional,
                        () -> exactCycle(id, slots, cost, steam, directional, 1));
                }
            }
        }
        for (int level = 2; level <= 5; level++) {
            int tier = level;
            for (boolean directional : new boolean[] { false, true }) {
                scenario(failures, id + " tier=" + tier + " directional=" + directional,
                    () -> exactCycle(id, 4, 7, DENSE, directional, tier));
            }
        }
        scenario(failures, id + " busy slot edits and native NBT reload", () -> reloadActive(id));
        scenario(failures, id + " restored balances and pending output", () -> restoredBalances(id));
        scenario(failures, id + " full bus and paid ore balance", () -> fullBus(id));
        scenario(failures, id + " output admission receipt and reload", () -> outputRace(id));
        scenario(failures, id + " insufficient supply on first and final ticks", () -> refuseBeforeDebit(id));
        scenario(failures, id + " short real steam or UU receipt", () -> refuseReceipt(id));
        scenario(failures, id + " decimal UU remainder over full cycle", () -> decimalUU(id));
        scenario(failures, id + " native fluid integer boundary", () -> oversizedBill(id));
        scenario(failures, id + " cross-dimension weighted ore and exclusions", () -> weightedDraws(id));
        if (!failures.isEmpty()) throw new AssertionError("Failed scenarios: " + failures);
    }

    private static void installPool(String name, Item item, float weight) {
        var pool = new VoidMinerUtility.DropMap();
        pool.addDrop(new ItemStack(item), weight);
        VoidMinerUtility.dropMapsByDimName.put(name, pool);
    }

    private static ItemStack registerDimension(String abbr) {
        var block = new BlockDimensionDisplay(abbr);
        GameRegistry.registerBlock(block, ItemDimensionDisplay.class, "fixture_" + abbr.toLowerCase(java.util.Locale.ROOT));
        var stack = new ItemStack(block);
        require(abbr.equals(ItemDimensionDisplay.getDimension(stack)), "native dimension item " + abbr);
        return stack;
    }

    @SuppressWarnings("unchecked")
    private static void materials(short id) throws Exception {
        var factory = MTECrustMatterAggregator.class.getDeclaredMethod("material", List.class);
        factory.setAccessible(true);
        var choices = new ArrayList<Pair<net.minecraft.block.Block, Integer>>();
        for (int i = 0; i <= 5; i++) choices.add(Pair.of(Blocks.wool, i));
        var first = (IStructureElement<MTECrustMatterAggregator>) factory.invoke(null, choices);
        var other = (IStructureElement<MTECrustMatterAggregator>) factory.invoke(null, choices);
        var channel = MTECrustMatterAggregator.class.getDeclaredField("MATERIAL");
        channel.setAccessible(true);
        var definition = StructureDefinition.<MTECrustMatterAggregator>builder()
            .addChannel((IChannelDefinition) channel.get(null))
            .addShape("main", new String[][] { { "~AB" } })
            .addElement('A', first)
            .addElement('B', other)
            .build();
        require(definition.getExplicitChannelDefinitions().stream().anyMatch(c -> "material".equals(c.getChannel())
            && c.getMinimumValue() == 1 && c.getMaximumValue() == 5),
            "projector uses the steel-first material channel");
        var machine = new Rig(id, null).machine;
        for (int i = 1; i <= 5; i++) {
            machine.mTier = -1;
            world.setBlock(2, 12, 3, Blocks.wool, i, 2);
            require(first.check(machine, world, 2, 12, 3) && machine.mTier == i, "first component sets grade " + i);
            machine.onValueUpdate(machine.getUpdateData());
            require(machine.mTier == i, "grade survives client sync");
            for (int j = 0; j <= 5; j++) {
                world.setBlock(2, 12, 3, Blocks.wool, j, 2);
                require(other.check(machine, world, 2, 12, 3) == (i == j), "reject bronze and mismatched material");
            }
        }
    }

    private static void fallback(short id) throws Exception {
        Rig rig = new Rig(id, null);
        int oneTick = 12 * TIER_COSTS[1];
        rig.addFluid(DENSE, oneTick);
        require(!rig.machine.checkProcessing().wasSuccessful() && rig.amount(DENSE) == oneTick, "no free default dimension");
        rig.machine.mTier = 2;
        rig.slots(1, overworld);
        rig.start(100);
        rig.tick(1);
        require(rig.amount(DENSE) == 0, "debit only one tick under supply pressure");
        Rig restored = new Rig(id, rig.save());
        restored.machine.mTier = 5;
        restored.addFluid(DENSE, oneTick);
        restored.tick(1);
        require(restored.machine.mProgresstime == 2 && restored.amount(DENSE) == 0
            && restored.machine.getProductionTier() == 2, "reload preserves unpaid ticks and original material");
        restored.tick(1);
        require(restored.machine.mMaxProgresstime == 0, "no free progress after reload");
    }

    private static void exactCycle(short id, int slots, int cost, String steam, boolean directional, int tier) throws Exception {
        Rig rig = new Rig(id, null);
        rig.machine.mTier = tier;
        int draws = slots * TIER_DRAWS[tier - 1];
        int bill = cost * TIER_COSTS[tier - 1];
        rig.slots(slots, overworld);
        if (directional) rig.aim(Items.coal);
        if (slots == 0) rig.machine.setInventorySlotContents(1, new ItemStack(Items.stick));
        double uuRate = directional ? 5 * bill : 0;
        int steamMultiplier = bill * (directional ? 15 : 1);
        boolean dense = steam.equals(DENSE);
        int duration = dense ? 100 : 400;
        int perTick = (dense ? 12 : 1200) * steamMultiplier;
        int uuTotal = (int) uuRate * duration / 20;
        rig.addFluid(steam, (long) perTick * duration + perTick);
        rig.addFluid(UU, uuTotal + 100);
        if (dense) rig.addFluid("supercriticalsteam", 10_000);
        rig.start(duration);
        require(rig.machine.getActiveDense() == dense, "selected steam kind");
        require(rig.machine.getDimensionOutputMultiplier() == draws, "occupied slots determine output multiplier");
        require(rig.machine.getDimensionIncreasePercent() == (cost - 1) * 100, "dimension cost percent");
        require(rig.machine.getSteamMultiplier() == steamMultiplier && rig.machine.getUUMultiplier() == uuRate,
            "server steam and UU display rates");
        require(rig.machine.getOreEntries().size() == 1, "one mineral entry even with repeated dimension items");
        var snapshot = AggregatorTerminalData.readSnapshot(AggregatorTerminalData.assembleSnapshot(rig.machine));
        require(snapshot != null && snapshot.tier == tier && snapshot.moduleCost == cost
            && snapshot.steamMult == steamMultiplier && snapshot.uuMult == uuRate, "terminal matches server bill");
        long initialSteam = rig.amount(steam);
        require(rig.machine.mProgresstime == 0, "no progress at admission");
        rig.tick(1);
        require(rig.machine.mProgresstime == 1 && initialSteam - rig.amount(steam) == 20L * perTick,
            "first running tick prepays one second");
        rig.tick(duration - 2);
        require(rig.output.count(Items.coal) == 0, "no ore before final tick");
        long beforeLast = rig.amount(steam);
        rig.tick(1);
        require(beforeLast == rig.amount(steam) && initialSteam - rig.amount(steam) == (long) duration * perTick,
            "last running tick and full cycle charged exactly");
        require(rig.amount(UU) == 100, "exact UU debit; ordinary mode leaves UU untouched");
        require(!dense || rig.amount("supercriticalsteam") == 10_000, "supplied ordinary steam left untouched");
        int oreCount = (int) (2.5 * draws);
        require(rig.output.count(Items.coal) == oreCount && rig.output.deliveries == oreCount, "one native delivery per draw");
        require(rig.save().getDouble("oreAccumulator") == 2.5 * draws - oreCount, "fractional ore balance");
    }

    private static void reloadActive(short id) throws Exception {
        Rig rig = new Rig(id, null);
        rig.slots(2, overworld);
        rig.aim(Items.coal, Items.iron_ingot);
        rig.addFluid(DENSE_HOT, 36_000);
        rig.addFluid(UU, 500);
        rig.start(100);
        rig.tick(37);
        require(rig.amount(DENSE_HOT) == 36_000 - 40 * 360 && rig.amount(UU) == 480, "40 paid ticks before reload");
        rig.slots(4, nether);
        rig.machine.forceRefreshPool();
        rig.addFluid(DENSE_CRITICAL, 126_000);
        require(rig.machine.getDimensionOutputMultiplier() == 2, "forced refresh keeps original active count");
        NBTTagCompound nbt = rig.save();
        NBTTagCompound cycle = nbt.getCompoundTag("aggregationCycle");
        require(cycle.getInteger("plugins") == 2 && cycle.getInteger("grade") == 1 && cycle.getBoolean("dense")
            && cycle.getString("dimensions").equals("Ow") && nbt.getDouble("uuRemainder") == 0.0,
            "native NBT snapshot locked pool, dense grade and fractional UU");
        Rig restored = new Rig(id, nbt);
        restored.addFluid(DENSE_HOT, rig.amount(DENSE_HOT));
        restored.addFluid(DENSE_CRITICAL, rig.amount(DENSE_CRITICAL));
        restored.addFluid(UU, rig.amount(UU));
        require(restored.machine.mProgresstime == 37 && restored.machine.getDimensionOutputMultiplier() == 2,
            "reload retains old batch progress and multiplier");
        require(ItemDimensionDisplay.getDimension(restored.tile.getStackInSlot(1)).equals("Ne")
            && ItemDimensionDisplay.getDimension(restored.machine.getPluginSlotInventory().getStackInSlot(1)).equals("Ne"),
            "live controller and plugin slot contents also restored");
        restored.tick(1);
        require(restored.amount(UU) == 480, "reload does not double charge prepaid ticks");
        restored.tick(62);
        require(restored.amount(DENSE_HOT) == 0 && restored.amount(DENSE_CRITICAL) == 126_000,
            "saved batch bills its original grade through the final tick");
        require(restored.amount(UU) == 450 && restored.output.count(Items.coal) == 10
            && restored.output.count(Items.iron_ingot) == 0, "saved pool completes with original ore and UU count");
        require(restored.machine.getDimensionOutputMultiplier() == 4, "native auto-start picked up four live plugins");
        restored.tick(1);
        require(restored.amount(DENSE_CRITICAL) == 126_000 - 20 * 1260, "next cycle bills the newly selected steam grade and count");
        restored.machine.setInventorySlotContents(1, null);
        restored.tick(99);
        require(restored.amount(DENSE_CRITICAL) == 0 && restored.output.count(Items.iron_ingot) == 40
            && restored.amount(UU) == 275, "removing a repeated dimension mid-cycle changes no active payment or output");
        restored.addFluid(DENSE, 72_000);
        restored.start(100);
        require(restored.machine.getDimensionOutputMultiplier() == 3 && restored.machine.getDimensionIncreasePercent() == 300,
            "3 remaining repeated slots update next cycle without changing pool entries");
        restored.tick(100);
        require(restored.amount(DENSE) == 0 && restored.amount(UU) == 175 && restored.output.count(Items.iron_ingot) == 47,
            "three remaining plugins take their new full-cycle bill and output");
    }

    private static void restoredBalances(short id) throws Exception {
        Rig rig = new Rig(id, null);
        rig.slots(3, overworld);
        rig.aim(Items.coal);
        rig.machine.setOreFiltered(oreId(Items.iron_ingot), true);
        Issue37Runtime.set(rig.machine, MTECrustMatterAggregator.class, "mOreAccumulator", 5.5D);
        Issue37Runtime.set(rig.machine, MTECrustMatterAggregator.class, "mPendingOreOutput", new ItemStack(Items.iron_ingot, 130));
        rig = new Rig(id, rig.save());
        require(rig.machine.getDirectionalMode() && rig.machine.isOreAimed(oreId(Items.coal))
            && rig.machine.isOreFiltered(oreId(Items.iron_ingot)), "saved mode and both sets retained");
        require(ItemDimensionDisplay.getDimension(rig.tile.getStackInSlot(1)).equals("Ow")
            && ItemDimensionDisplay.getDimension(rig.machine.getPluginSlotInventory().getStackInSlot(0)).equals("Ow"),
            "saved controller slot and plugin inventory retained");
        NBTTagCompound checkpoint = rig.save();
        require(checkpoint.getDouble("oreAccumulator") == 5.5
            && checkpoint.getCompoundTag("pendingOreOutput").getInteger("gtsrCount") == 130, "saved ore balances are exact");
        rig.output.block();
        rig.addFluid(DENSE, 72_000);
        rig.addFluid(UU, 100);
        require(rig.machine.checkProcessing() == CheckRecipeResultRegistry.ITEM_OUTPUT_FULL && rig.amount(DENSE) == 72_000,
            "full output retains old pending ore before accepting resource payment");
        rig.output.clear();
        rig.start(100);
        require(rig.output.count(Items.iron_ingot) == 130 && !rig.save().hasKey("pendingOreOutput"), "old paid output flushed exactly once");
        require(rig.machine.getDimensionOutputMultiplier() == 3 && rig.amount(DENSE) == 72_000, "fresh batch uses modern price only while running");
        rig.tick(100);
        require(rig.amount(DENSE) == 0 && rig.amount(UU) == 0 && rig.output.count(Items.coal) == 13
            && rig.output.count(Items.iron_ingot) == 130, "new ore multiplier applies to newly earned output only");
    }

    private static void fullBus(short id) throws Exception {
        Rig rig = new Rig(id, null);
        rig.slots(2, overworld);
        rig.output.block();
        rig.addFluid(DENSE, 2400);
        rig.start(100);
        rig.tick(100);
        NBTTagCompound nbt = rig.save();
        require(rig.output.count(Items.coal) == 0 && nbt.getDouble("oreAccumulator") == 5.0,
            "blocked bus retains the full paid cycle in ore balance");
        Rig restored = new Rig(id, nbt);
        restored.slots(3, overworld);
        restored.addFluid(DENSE, 4800);
        restored.start(100);
        restored.tick(100);
        require(restored.output.count(Items.coal) == 12 && restored.save().getDouble("oreAccumulator") == 0.5,
            "reopened bus delivers five carried draws plus seven newly earned draws");
    }

    private static void outputRace(short id) throws Exception {
        Rig rig = new Rig(id, null);
        rig.slots(2, overworld);
        rig.output.refuseCommits = true;
        rig.addFluid(DENSE, 2400);
        rig.start(100);
        rig.tick(100);
        NBTTagCompound nbt = rig.save();
        require(nbt.getCompoundTag("pendingOreOutput").getInteger("gtsrCount") == 1
            && nbt.getDouble("oreAccumulator") == 4, "zero insertion after positive probe persists exact already-selected group once");
        Rig restored = new Rig(id, nbt);
        require(!restored.machine.checkProcessing().wasSuccessful() && restored.output.count(Items.coal) == 1
            && !restored.save().hasKey("pendingOreOutput") && restored.save().getDouble("oreAccumulator") == 4,
            "paid output can flush after reload with no steam; no duplicated draw");
    }

    private static void refuseBeforeDebit(short id) throws Exception {
        for (int paidTicks : new int[] { 0, 99 }) {
            Rig rig = new Rig(id, null);
            rig.slots(3, overworld);
            rig.addFluid(DENSE, 48L * paidTicks + 47);
            rig.start(100);
            rig.tick(paidTicks);
            require(rig.machine.mProgresstime == paidTicks, "progress of each fully paid tick");
            rig.tick(1);
            require(rig.amount(DENSE) == 47 && rig.machine.mMaxProgresstime == 0 && rig.machine.mProgresstime == 0
                && rig.output.count(Items.coal) == 0 && rig.save().getDouble("oreAccumulator") == 0,
                "refusal before a complete physical steam debit cannot issue ore");
        }
        Rig direction = new Rig(id, null);
        direction.slots(3, overworld);
        direction.aim(Items.coal);
        direction.addFluid(DENSE, 72_000);
        direction.addFluid(UU, 99);
        direction.start(100);
        direction.tick(100);
        require(direction.amount(DENSE) == 720 && direction.amount(UU) == 0 && direction.machine.mProgresstime == 0
            && direction.machine.mMaxProgresstime == 0 && direction.output.count(Items.coal) == 0,
            "a visible UU shortfall on the last tick leaves its steam in the tank and issues no ore");
    }

    private static void refuseReceipt(short id) throws Exception {
        for (String shortage : List.of(DENSE, UU)) {
            Rig rig = new Rig(id, null);
            rig.slots(3, overworld);
            rig.aim(Items.coal);
            Input steam = rig.addFluid(DENSE, 72_000);
            Input uu = rig.addFluid(UU, 100);
            rig.start(100);
            rig.tick(80);
            if (shortage.equals(UU)) uu.commitLimit = 0;
            else steam.commitLimit = 14_399;
            rig.tick(1);
            require(rig.machine.mProgresstime == 0 && rig.machine.mMaxProgresstime == 0
                && rig.output.count(Items.coal) == 0 && rig.save().getDouble("oreAccumulator") == 0,
                "a positive stock probe with short actual " + shortage + " receipt cannot complete");
            require(rig.amount(DENSE) == (shortage.equals(UU) ? 0 : 1) && rig.amount(UU) == 20,
                "fixture observes the actual debit prefix before refusing " + shortage);
        }
    }

    private static void decimalUU(short id) throws Exception {
        VoidMinerUtility.DropMap original = VoidMinerUtility.dropMapsByDimName.get("Overworld");
        try {
            installPool("Overworld", Items.coal, 25.0F);
            Rig rig = new Rig(id, null);
            rig.slots(1, overworld);
            rig.aim(Items.coal);
            rig.addFluid(DENSE, 7200);
            rig.addFluid(UU, 10);
            rig.start(100);
            rig.tick(100);
            require(rig.amount(UU) == 0 && rig.save().getDouble("uuRemainder") == 0
                && rig.output.count(Items.coal) == 2, "100 debits of 0.1 L settle the exact 10 L across the cycle");
        } finally {
            VoidMinerUtility.dropMapsByDimName.put("Overworld", original);
        }
    }

    private static void oversizedBill(short id) throws Exception {
        long due = 3_468_603_600L;
        Rig refused = new Rig(id, null);
        refused.slots(25, end);
        refused.aim(Items.diamond);
        refused.addFluid(STEAM, Integer.MAX_VALUE);
        refused.addFluid(UU, 60_000);
        refused.start(400);
        refused.tick(1);
        require(refused.machine.mMaxProgresstime == 0 && refused.amount(STEAM) == Integer.MAX_VALUE
            && refused.amount(UU) == 60_000, "single int-sized store cannot authorize the larger actual bill");

        Rig paid = new Rig(id, null);
        paid.slots(25, end);
        paid.aim(Items.diamond);
        Input first = paid.addFluid(STEAM, Integer.MAX_VALUE);
        Input second = paid.addFluid(STEAM, due - Integer.MAX_VALUE);
        paid.addFluid(UU, 60_000);
        paid.start(400);
        paid.tick(1);
        require(Math.max(first.largestRequest, second.largestRequest) == Integer.MAX_VALUE
            && Math.min(first.largestRequest, second.largestRequest) >= due - Integer.MAX_VALUE,
            "both native stores received positive int-sized requests irrespective of traversal order");
        require(paid.amount(STEAM) == 0 && paid.amount(UU) == 60_000 - 48_175 && paid.machine.mProgresstime == 1,
            "two native stores satisfy the exact >int steam bill and independent UU bill");
    }

    private static void weightedDraws(short id) throws Exception {
        VoidMinerUtility.DropMap originalOverworld = VoidMinerUtility.dropMapsByDimName.get("Overworld");
        VoidMinerUtility.DropMap originalNether = VoidMinerUtility.dropMapsByDimName.get("Nether");
        try {
            var overworldPool = new VoidMinerUtility.DropMap();
            overworldPool.addDrop(new ItemStack(Items.coal), 14);
            overworldPool.addDrop(new ItemStack(Items.iron_ingot), 10);
            VoidMinerUtility.dropMapsByDimName.put("Overworld", overworldPool);
            installPool("Nether", Items.coal, 16);

            Rig ordinary = weightedRig(id);
            Rig directional = weightedRig(id);
            directional.aim(Items.coal, Items.iron_ingot);
            for (Rig rig : List.of(ordinary, directional)) {
                rig.start(100);
                int coal = 0;
                for (int cycle = 0; cycle < 4; cycle++) {
                    rig.tick(100);
                    int cycleCoal = rig.output.count(Items.coal);
                    int cycleIron = rig.output.count(Items.iron_ingot);
                    require(cycleCoal + cycleIron == 250, "cycle " + (cycle + 1) + " issued " + cycleCoal + " coal and "
                        + cycleIron + " iron from 250 paid draws");
                    coal += cycleCoal;
                    rig.output.clear();
                }
                // Coal shares 30 out of 40 weight across the two dimensions. The wide band avoids
                // seed dependence and distinguishes one omitted coal entry or repeated Nether weighting.
                require(coal >= 680 && coal <= 820, "coal should account for about 75% of 1000 draws but received " + coal);
                System.out.println("RESULT draws " + id + " directional=" + rig.machine.getDirectionalMode()
                    + " coal=" + coal + " iron=" + (1000 - coal));
            }

            Rig filtered = weightedRig(id);
            filtered.machine.setOreFiltered(oreId(Items.coal), true);
            requireSingleOutput(filtered, Items.iron_ingot, Items.coal);

            Rig aimed = weightedRig(id);
            aimed.aim(Items.coal);
            requireSingleOutput(aimed, Items.coal, Items.iron_ingot);

            Rig both = weightedRig(id);
            both.aim(Items.coal, Items.iron_ingot);
            both.machine.setOreFiltered(oreId(Items.coal), true);
            requireSingleOutput(both, Items.iron_ingot, Items.coal);
        } finally {
            VoidMinerUtility.dropMapsByDimName.put("Overworld", originalOverworld);
            VoidMinerUtility.dropMapsByDimName.put("Nether", originalNether);
        }
    }

    private static Rig weightedRig(short id) {
        Rig rig = new Rig(id, null);
        rig.slots(25, nether);
        rig.machine.setInventorySlotContents(1, overworld.copy());
        rig.addFluid(DENSE_CRITICAL, 20_000_000);
        rig.addFluid(UU, 100_000);
        return rig;
    }

    private static void requireSingleOutput(Rig rig, Item eligible, Item excluded) throws Exception {
        rig.start(100);
        rig.tick(100);
        require(rig.output.count(eligible) == 250 && rig.output.count(excluded) == 0,
            "all paid draws obey ore filters and directional targets in both dimensions");
    }

    private static GTUtility.ItemId oreId(Item item) {
        return GTUtility.ItemId.create(new ItemStack(item));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private interface Scenario {
        void run() throws Exception;
    }

    private static void scenario(List<String> failures, String name, Scenario test) {
        try {
            test.run();
            System.out.println("RESULT PASS " + name);
        } catch (Exception | AssertionError failure) {
            failures.add(name);
            System.out.println("RESULT FAIL " + name + " " + failure);
            failure.printStackTrace();
        }
    }

    private static final class Rig {

        final DetachedTile tile = new DetachedTile();
        final MTECrustMatterAggregator machine;
        final Output output = new Output();
        final List<Input> inputs = new ArrayList<>();
        long tick = 101;

        Rig(short id, NBTTagCompound checkpoint) {
            if (checkpoint == null) tile.setInitialValuesAsNBT(null, id);
            else tile.readFromNBT(checkpoint);
            machine = (MTECrustMatterAggregator) tile.getMetaTileEntity();
            require(tile.getMetaTileID() == id && machine.getClass() == MTECrustMatterAggregator.class
                && GregTechAPI.METATILEENTITIES[id].getClass() == machine.getClass()
                && ControllerRevision.isNew(machine.getMetaName()), "native controller identity " + id);
            machine.mMachine = true;
            machine.mWrench = machine.mScrewdriver = machine.mSoftMallet = machine.mHardHammer = true;
            machine.mSolderingTool = machine.mCrowbar = true;
            tile.enableWorking();
            attach(output);
            machine.mOutputBusses.add(output);
            machine.setVoidingMode(VoidingMode.VOID_NONE);
        }

        void slots(int count, ItemStack plugin) {
            machine.setInventorySlotContents(1, count > 0 ? plugin.copy() : null);
            for (int i = 0; i < 24; i++) {
                machine.getPluginSlotInventory().setInventorySlotContents(i, i + 1 < count ? plugin.copy() : null);
            }
        }

        void aim(Item... targets) {
            machine.toggleDirectionalMode(null);
            for (Item item : targets) machine.setOreAimed(oreId(item), true);
        }

        Input addFluid(String name, long quantity) {
            Input first = null;
            while (quantity > 0) {
                int stock = (int) Math.min(quantity, Integer.MAX_VALUE);
                var input = new Input(name, stock);
                attach(input);
                inputs.add(input);
                machine.mInputHatches.add(input);
                if (first == null) first = input;
                quantity -= stock;
            }
            return first;
        }

        long amount(String name) {
            return inputs.stream().filter(input -> input.name.equals(name)).mapToLong(Input::getFluidAmount).sum();
        }

        void start(int duration) {
            var result = machine.checkProcessing();
            require(result.wasSuccessful() && machine.mMaxProgresstime == duration, "native processing starts: " + result.getID());
        }

        void tick(int count) throws Exception {
            for (int i = 0; i < count; i++) nativeTick.invoke(machine, tile, tick++);
        }

        NBTTagCompound save() {
            NBTTagCompound nbt = new NBTTagCompound();
            tile.writeToNBT(nbt);
            return nbt;
        }
    }

    private static void attach(MetaTileEntity meta) {
        var tile = new DetachedTile();
        tile.setMetaTileEntity(meta);
        meta.setBaseMetaTileEntity(tile);
    }

    private static final class DetachedTile extends BaseMetaTileEntity {

        DetachedTile() {
            setWorldObj(world);
        }

        @Override
        public void markDirty() {
            // The native tile stores real inventory/NBT; the fixture has no owning chunk.
        }
    }

    private static final class Input extends MTEHatchMultiInput {

        final String name;
        int commitLimit = Integer.MAX_VALUE;
        int largestRequest;

        Input(String name, int amount) {
            super("fixture.aggregator.input", 1, 1, new String[0], null);
            this.name = name;
            setFluid(FluidRegistry.getFluidStack(name, amount), 0);
        }

        @Override
        public int getCapacityPerTank(int tier, int tanks) {
            return Integer.MAX_VALUE;
        }

        @Override
        public FluidStack drain(ForgeDirection side, FluidStack request, boolean commit) {
            if (!commit) return super.drain(side, request, false);
            require(request.amount > 0, "native fluid request is a positive signed int");
            largestRequest = Math.max(largestRequest, request.amount);
            if (commitLimit == 0) return null;
            FluidStack paid = super.drain(side, new FluidStack(request, Math.min(request.amount, commitLimit)), true);
            if (paid != null) commitLimit -= paid.amount;
            return paid;
        }
    }

    private static final class Output extends MTEHatchOutputBus {

        boolean refuseCommits;
        int deliveries;

        Output() {
            super("fixture.aggregator.output", 4, 16, new String[0], null);
        }

        @Override
        public boolean storePartial(ItemStack in, boolean simulate) {
            if (!simulate && refuseCommits) return false;
            int before = in.stackSize;
            boolean result = super.storePartial(in, simulate);
            if (!simulate && in.stackSize < before) deliveries++;
            return result;
        }

        int count(Item item) {
            int count = 0;
            for (int slot = 0; slot < getSizeInventory(); slot++) {
                ItemStack stack = getStackInSlot(slot);
                if (stack != null && stack.getItem() == item) count += stack.stackSize;
            }
            return count;
        }

        void block() {
            for (int slot = 0; slot < getSizeInventory(); slot++) setInventorySlotContents(slot, new ItemStack(Items.stick, 64));
        }

        void clear() {
            for (int slot = 0; slot < getSizeInventory(); slot++) setInventorySlotContents(slot, null);
        }
    }

    /** Register only this controller because other loaders require their runtime mixins. */
    private static void registerAggregator() throws Exception {
        Class<?> factory = Class.forName(MachineLoader.class.getName() + "$ControllerFactory");
        var register = MachineLoader.class.getDeclaredMethod("registerController", ControllerRevision.class,
            String.class, String.class, factory);
        register.setAccessible(true);
        Object constructor = Proxy.newProxyInstance(factory.getClassLoader(), new Class<?>[] { factory },
            (proxy, method, args) -> new MTECrustMatterAggregator((int) args[0], (String) args[1], (String) args[2]));
        register.invoke(null, ControllerRevision.SINGULARITY_CRUST_STEAM_BORER, "gtsr.crust.matter.aggregator",
            "Crust Matter Aggregator", constructor);
    }

    /** Apply GT's actual access rule for the development mappings on this classpath. */
    public static final class GtNbtAccess extends AccessTransformer {

        public GtNbtAccess() throws IOException {
            try (var input = getClass().getClassLoader().getResourceAsStream("META-INF/gregtech_at.cfg")) {
                if (input == null) throw new IOException("GT access-transformer rules missing");
                String config = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                String rule = config.lines()
                    .filter(line -> line.startsWith("public net.minecraft.nbt.NBTTagList field_74747_a"))
                    .findFirst()
                    .orElseThrow(() -> new IOException("GT NBTTagList rule missing"));
                processATFile(CharSource.wrap(rule.replace("field_74747_a", "tagList")));
            }
        }
    }
}
