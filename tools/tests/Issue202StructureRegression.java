import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElementChain;
import cpw.mods.fml.relauncher.FMLRelaunchLog;
import cpw.mods.fml.relauncher.Side;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import com.miaokatze.gtsr.common.machine.base.MTEHubArrayBase;
import com.miaokatze.gtsr.common.machine.base.HubMaterial;
import com.miaokatze.gtsr.common.structure.OrdinarySteamMaterials;
import com.miaokatze.gtsr.common.structure.RebuiltMachineMaterials;
import org.apache.commons.lang3.tuple.Pair;
import java.util.ArrayList;
import java.util.List;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.VoltageIndex;
import gregtech.api.structure.StructureChecker;
import gregtech.api.structure.error.PositionedStructureError;
import gregtech.api.structure.error.StructureError;
import gregtech.api.util.CasingTier;
import gregtech.api.util.GlassTier;
import gregtech.common.GTMockWorld;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.init.Items;
import cpw.mods.fml.common.registry.GameData;
import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.blocks.BlockSteamComponent;

public final class Issue202StructureRegression {
    public static void main(String[] args) throws Exception {
        Issue37RegistrationRegression.launch(Issue202StructureRegression.class.getName(), "5.09.54.279");
    }

    public static void run(String version) throws Exception {
        Issue37Runtime.set(null, FMLRelaunchLog.class, "side", Side.SERVER);
        var unsafe = Issue37Runtime.bootstrap(version);
        // The isolated runtime skips StructureLib preInit. GT hatch adders require the hint block.
        Issue37Runtime.set(null, com.gtnewhorizon.structurelib.StructureLib.class, "blockHint",
            new com.gtnewhorizon.structurelib.block.BlockHint());
        for (int i = 1; i <= 4; i++) register("gregtech:gt.blockcasings" + (i == 1 ? "" : i),
            (Block) GregTechAPI.class.getField("sBlockCasings" + i).get(null));
        register("gregtech:gt.blockframes", GregTechAPI.sBlockFrames);
        register("gregtech:gt.blockcasingsNH", GregTechAPI.sBlockCasingsNH);
        for (int i = 1; i <= 12; i++) CasingTier.addCasing(i <= 9 ? GregTechAPI.sBlockCasings1 :
            GregTechAPI.sBlockCasingsNH, i, i + 1);
        for (String name : List.of("AluminiumPipeCasing", "StainlessSteelPipeCasing", "AluminiumGearbox",
                "StainlessSteelGearbox", "TungstenSteelGearbox", "AluminiumFirebox", "StainlessSteelFirebox")) {
            Block block = (Block) unsafe.allocateInstance(BlockSteamComponent.class);
            BlocksGTSR.class.getField(Character.toLowerCase(name.charAt(0)) + name.substring(1)).set(null, block);
            register("gtsr:" + name, block);
        }
        nextId = 3501;
        raw(GameData.getItemRegistry(), "IC2:blockAlloyGlass", new ItemBlock(GregTechAPI.sBlockGlass1));
        nextId = 3550;
        registerGlass();
        var world = new GTMockWorld();
        var receipt = List.of("SteamFluidDrill", "CrustSteamBorer", "SteamHubArray", "WaterHubArray", "KineticProcessingArray");
        var machines = new ArrayList<>(receipt);
        machines.addAll(List.of("AirCompressor", "AtmosphericCentrifuge", "GearSteamCompressor", "HeavySteamTurbine",
            "LargeCokeOven", "LargeGeothermalSteamBoiler", "LargeSolarOverpressureArray", "LargeSteamFurnace", "VeinSteamPyrolyzer"));
        for (String type : machines) {
            System.out.println("PROBE " + type);
            Class<?> machine = Class.forName("com.miaokatze.gtsr.common.machine.MTE" + type);
            Object controller = machine.getConstructor(String.class).newInstance(ControllerRevision.newName(type));
            var structure = (StructureDefinition<Object>) machine.getMethod("getStructureDefinition").invoke(controller);
            String piece = controller instanceof MTEHubArrayBase ? "main-1" : "main";
            var elements = structure.getStructureFor(piece);
            if (!receipt.contains(type)) {
                System.out.println("RESULT INIT " + type);
                continue;
            }
            if (type.equals("KineticProcessingArray")) {
                completeGlassRegistration(structure);
                var rules = structure.getElements();
                for (char symbol : new char[] { 'U', 'C', 'G' }) {
                    if (!java.util.Arrays.asList(elements).contains(rules.get(symbol)))
                        throw new AssertionError("KPA missing " + symbol + " in main");
                }
                for (int i = 1; i <= 12; i++) {
                    var trigger = new ItemStack(Items.stick, 6);
                    int metal = i % 5 + 1, window = 13 - i;
                    ChannelDataAccessor.setChannelData(trigger, "casing", i);
                    ChannelDataAccessor.setChannelData(trigger, "material", metal);
                    ChannelDataAccessor.setChannelData(trigger, "glass", window);
                    var shell = RebuiltMachineMaterials.shellChoices().get(metal - 1);
                    Issue37Runtime.set(controller, machine, "mMaterialTier", RebuiltMachineMaterials.shellTier(shell.getLeft(), shell.getRight()));
                    Issue37Runtime.set(controller, machine, "mCasingTier", -1);
                    Issue37Runtime.set(controller, machine, "mGlassTier", -1);
                    verify(type, controller, world, rules.get('U'), trigger, "casing", i, RebuiltMachineMaterials.voltageChoices());
                    verify(type, controller, world, rules.get('C'), trigger, "material", metal, RebuiltMachineMaterials.pipeChoices());
                    verifyGlass(type, controller, world, rules.get('G'), trigger, window);
                    if (!field(controller, "mCasingTier").equals(i)) throw new AssertionError("KPA voltage setter");
                }
            } else {
                var choices = type.equals("CrustSteamBorer")
                    ? OrdinarySteamMaterials.fireboxChoices() : OrdinarySteamMaterials.pipeChoices();
                for (int grade = 1; grade <= 6; grade++) {
                    var trigger = new ItemStack(Items.stick, 7 - grade);
                    ChannelDataAccessor.setChannelData(trigger, "casing", grade);
                    if (controller instanceof MTEHubArrayBase) {
                        Issue37Runtime.set(controller, MTEHubArrayBase.class, "mCasingTier",
                            HubMaterial.fromConstructionLevel(grade).channel());
                    } else Issue37Runtime.set(controller, machine, "mSetTier", grade);
                    var expected = choices.get(grade - 1);
                    world.setBlock(2, 5, 3, expected.getLeft(), expected.getRight(), 3);
                    var matches = java.util.Arrays.stream(elements).distinct()
                        .filter(e -> !e.isNavigating() && !(e instanceof IStructureElementChain<?>))
                        .filter(e -> e.couldBeValid(controller, world, 2, 5, 3, trigger))
                        .collect(java.util.stream.Collectors.toList());
                    if (matches.isEmpty()) throw new AssertionError(type + " missing component at grade " + grade);
                    for (var element : matches) verify(type, controller, world, element, trigger, "casing", grade, choices);
                }
            }
            System.out.println("RESULT PASS " + type);
        }
        for (String type : List.of("KineticProcessingArray", "MegaSteamTurbineArray")) {
            Class<?> machine = Class.forName("com.miaokatze.gtsr.common.machine.MTE" + type);
            for (String name : List.of(type, ControllerRevision.newName(type))) {
                Object controller = machine.getConstructor(String.class).newInstance(name);
                var structure = (StructureDefinition<Object>) machine.getMethod("getStructureDefinition").invoke(controller);
                verifyGlassChannel(name, controller, structure, world);
                System.out.println("RESULT PASS #215 " + name);
            }
        }
    }

    private static void registerGlass() throws Exception {
        Block glass = bartworks.API.BorosilicateGlass.getGlassBlock();
        register("bartworks:BW_GlasBlocks", glass);
        for (int i = 0; i < GlassTier.getMaxTierIndex(); i++)
            GlassTier.addCustomGlass(glass, i, VoltageIndex.HV + i, 0);
        GlassTier.addCustomGlass(Blocks.glass, 0, VoltageIndex.HV, 1);
        GlassTier.addCustomGlass(GregTechAPI.sBlockGlass1, 0, VoltageIndex.EV, 1);
        GlassTier.addCustomGlass(GregTechAPI.sBlockGlass1, 10, VoltageIndex.EV, 2);
        Method keys = GlassTier.RegisterGlassTiers.class.getDeclaredMethod("registerGlassLangKeys");
        keys.setAccessible(true);
        keys.invoke(null);
    }

    private static void completeGlassRegistration(StructureDefinition<Object> structure) throws Exception {
        // Early structure queries must not freeze the list before the remaining mods register their variants.
        var channel = structure.getChannelDefinition("glass");
        if (channel == null || channel.getMaximumValue() != GlassTier.getMaxTierIndex())
            throw new AssertionError("KPA missing primary glass range during init");
        Block addon = new Block(net.minecraft.block.material.Material.glass) {};
        register("fixture:addonGlass", addon);
        GlassTier.addCustomGlass(addon, 0, VoltageIndex.HV, 2); // Shifts the reinforced glass index.
        GlassTier.addCustomGlass(Blocks.stained_glass, 0, VoltageIndex.UHV, 1);
        GlassTier.addCustomGlass(addon, 7, VoltageIndex.MAX, 2); // GTNL MAX glass.
        GregTechAPI.sPostloadStarted = true;
        if (channel.getMaximumValue() != GlassTier.getGlassList().size()
            || GlassTier.getGlassChannelValue(Blocks.stained_glass, 0) <= 12
            || GlassTier.getGlassChannelValue(addon, 7) <= 12)
            throw new AssertionError("KPA lost late UHV or MAX glass registrations");
    }

    private static int verifyGlass(String name, Object controller, GTMockWorld world, IStructureElement<Object> element,
        ItemStack trigger, int index) throws Exception {
        verify(name, controller, world, element, trigger, "glass", index, GlassTier.getGlassList());
        int tier = GlassTier.getGlassBlockTier(world.getBlock(2, 5, 3), world.getBlockMetadata(2, 5, 3));
        if (!field(controller, "mGlassTier").equals(tier))
            throw new AssertionError(name + " glass=" + index + " should set voltage tier " + tier);
        return tier;
    }

    private static void verifyGlassChannel(String name, Object controller, StructureDefinition<Object> structure,
        GTMockWorld world) throws Exception {
        var channel = structure.getChannelDefinition("glass");
        var glass = structure.getElements().get('G');
        var choices = GlassTier.getGlassList();
        if (channel == null || !structure.getExplicitChannelDefinitions().contains(channel)
            || channel.getMaximumValue() != choices.size())
            throw new AssertionError(name + " glass channel does not match GT's catalog");
        Class<?> machine = controller.getClass();
        for (int index = 1; index <= choices.size(); index++) {
            var trigger = new ItemStack(Items.stick, 32);
            ChannelDataAccessor.setChannelData(trigger, "glass", index);
            Issue37Runtime.set(controller, machine, "mGlassTier", -1);
            int tier = verifyGlass(name, controller, world, glass, trigger, index);
            if (index == GlassTier.getGlassChannelValue(GregTechAPI.sBlockGlass1, 10)
                && ControllerRevision.originalName(name).equals("KineticProcessingArray"))
                verifyReinforcedVoltage(controller);

            // A second pane may use any material at the same voltage, in either order.
            for (var other : choices) {
                world.setBlock(2, 5, 3, other.getLeft(), other.getRight(), 3);
                boolean same = GlassTier.getGlassBlockTier(other.getLeft(), other.getRight()) == tier;
                if (glass.check(controller, world, 2, 5, 3) != same
                    || glass.couldBeValid(controller, world, 2, 5, 3, trigger) != same)
                    throw new AssertionError(name + " mixed panes at glass=" + index + " with " + other);
            }
            var errors = new ArrayList<StructureError>();
            var checker = new StructureChecker<>(controller, true, errors);
            world.setBlockToAir(2, 5, 3);
            String key = tier == VoltageIndex.MAX ? "GT5U.structure.tiered_glass" : GlassTier.getTierLangKeys().get(tier);
            if (checker.visit(glass, world, 2, 5, 3, 0, 0, 0)
                || !errors.equals(List.of(new PositionedStructureError(2, 5, 3, List.of(key)))))
                throw new AssertionError(name + " missing pane description at tier " + tier);
        }
        Issue37Runtime.set(controller, machine, "mGlassTier", -1);
        world.setBlock(2, 5, 3, Blocks.stone, 0, 3);
        if (glass.check(controller, world, 2, 5, 3)) throw new AssertionError(name + " accepted stone");
        // Without an explicit glass channel GT caps the master count at the last primary glass.
        verifyGlass(name, controller, world, glass, new ItemStack(Items.stick, 32), GlassTier.getMaxTierIndex());
    }

    private static void verifyReinforcedVoltage(Object controller) throws Exception {
        Class<?> machine = controller.getClass();
        Issue37Runtime.set(controller, machine, "internalMachineStack", new ItemStack(Items.stick));
        Issue37Runtime.set(controller, machine, "mMachineTier", VoltageIndex.IV);
        Method voltage = machine.getDeclaredMethod("getMaxRecipeVoltage");
        voltage.setAccessible(true);
        for (int casing = VoltageIndex.MV; casing <= VoltageIndex.IV; casing++) {
            Issue37Runtime.set(controller, machine, "mCasingTier", casing);
            long expected = casing <= VoltageIndex.EV ? GTValues.V[casing] : 0L;
            if (!voltage.invoke(controller).equals(expected))
                throw new AssertionError("KPA reinforced glass should allow " + expected + "V with casing " + casing);
        }
    }

    private static void verify(String type, Object controller, GTMockWorld world, IStructureElement<Object> element,
        ItemStack trigger, String channel, int grade, List<Pair<Block, Integer>> choices) {
        var expected = choices.get(grade - 1);
        var candidates = element.getBlocksToPlace(controller, world, 2, 5, 3, trigger, null);
        var stack = candidates.getStacks().iterator().next();
        String detail = type + " " + channel + "=" + grade + " " + Block.blockRegistry.getNameForObject(Block.getBlockFromItem(stack.getItem())) + ":" + stack.getItemDamage();
        System.out.println("PREVIEW " + detail);
        if (Block.getBlockFromItem(stack.getItem()) != expected.getLeft() || stack.getItemDamage() != expected.getRight())
            throw new AssertionError("preview " + detail);
        world.setBlockToAir(2, 5, 3);
        element.placeBlock(controller, world, 2, 5, 3, trigger);
        if (world.getBlock(2, 5, 3) != expected.getLeft() || world.getBlockMetadata(2, 5, 3) != expected.getRight()
            || !element.check(controller, world, 2, 5, 3)) throw new AssertionError("placement or grade " + detail);
    }

    private static int nextId = 3502;

    private static void register(String key, Block block) throws Exception {
        raw(GameData.getBlockRegistry(), key, block);
        raw(GameData.getItemRegistry(), key, new ItemBlock(block));
        nextId++;
    }

    private static void raw(Object registry, String key, Object object) throws Exception {
        Method method = registry.getClass().getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        method.setAccessible(true);
        method.invoke(registry, nextId, key, object);
    }

    private static Object field(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
}
