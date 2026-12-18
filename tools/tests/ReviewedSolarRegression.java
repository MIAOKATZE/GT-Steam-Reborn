import java.lang.reflect.Method;
import java.util.ArrayList;
import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import com.gtnewhorizon.structurelib.util.Vec3Impl;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.machine.MTELargeSolarOverpressureArray;
import gregtech.api.util.GTStructureUtility;
import com.miaokatze.gtsr.common.structure.MachineShape;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import cpw.mods.fml.common.registry.GameData;
import cpw.mods.fml.relauncher.FMLRelaunchLog;
import cpw.mods.fml.relauncher.Side;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.structure.error.StructureError;
import gregtech.api.util.GlassTier;
import gregtech.common.GTMockWorld;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;

public final class ReviewedSolarRegression {
    public static void main(String[] args) throws Exception {
        Issue37RegistrationRegression.launch(ReviewedSolarRegression.class.getName(), "5.09.54.279");
    }

    public static void run(String version) throws Exception {
        Issue37Runtime.set(null, FMLRelaunchLog.class, "side", Side.SERVER);
        Issue37Runtime.bootstrap(version);
        // The isolated runtime skips StructureLib preInit. GT hatch adders require the hint block.
        Issue37Runtime.set(null, com.gtnewhorizon.structurelib.StructureLib.class, "blockHint",
            new com.gtnewhorizon.structurelib.block.BlockHint());
        // This fixture skips GT material registration. Supply the same frame metadata as the workbench.
        Materials.Bronze.mMetaItemSubID = 300;
        Materials.Steel.mMetaItemSubID = 305;
        register("gregtech:gt.blockcasings", GregTechAPI.sBlockCasings1);
        register("gregtech:gt.blockcasings2", GregTechAPI.sBlockCasings2);
        register("gregtech:gt.blockframes", GregTechAPI.sBlockFrames);
        register("gregtech:gt.blockmetal5", GregTechAPI.sBlockMetal5 = dummy());
        register("gregtech:gt.blockmetal6", GregTechAPI.sBlockMetal6 = dummy());
        register("chisel:technical4", dummy());
        register("chisel:tyrian", dummy());
        register("gregtech:gt.blockglass1", GregTechAPI.sBlockGlass1 = dummy());
        GlassTier.addCustomGlass(Blocks.glass, 0, 3, 1);
        GlassTier.addCustomGlass(GregTechAPI.sBlockGlass1, 10, 4, 2);
        for (int tier = 1; tier <= 3; tier++) exercise(tier);
    }

    static void exercise(int tier) throws Exception {
        var world = new GTMockWorld() {
            @Override public boolean blockExists(int x, int y, int z) { return true; }
        };
        var machine = new MTELargeSolarOverpressureArray(ControllerRevision.newName("solar"));
        var tile = attach(machine, world);
        var structure = machine.getStructureDefinition();
        if (!(structure instanceof StructureDefinition<?>)) throw new AssertionError("Non-native solar definition");
        var shape = MachineShape.of(ControllerRevision.LARGE_SOLAR_OVERPRESSURE_ARRAY);
        var trigger = new ItemStack(Items.stick, tier);
        int shell = Math.min(tier, 2);
        ChannelDataAccessor.setChannelData(trigger, "casing", shell);
        ChannelDataAccessor.setChannelData(trigger, "material", tier);
        ChannelDataAccessor.setChannelData(trigger, "glass", shell);
        var offsets = shape.offsets("main");
        var facing = machine.getExtendedFacing();
        boolean built = structure.build(machine, trigger, "main", world, facing, 0, 64, 0, offsets.a(), offsets.b(), offsets.c());
        if (!built) throw new AssertionError("build T" + tier);
        var basin = positions(shape, machine, "native:E");
        if (basin.size() != 120) throw new AssertionError("water positions " + basin.size());
        for (var p : basin) world.setBlockToAir(p.get0(), p.get1(), p.get2());
        var input = new MTEHatchInput("solar.test.input", 1, new String[0], null);
        var output = new MTEHatchOutput("solar.test.output", 1, new String[0], null);
        attach(input, world);
        attach(output, world);
        machine.mInputHatches.add(input);
        machine.mOutputHatches.add(output);
        var errors = new ArrayList<StructureError>();
        machine.checkMachine(tile, trigger, errors);
        if (!errors.isEmpty() || machine.getTier() != tier) throw new AssertionError("empty T" + tier + errors);
        if (!GTStructureUtility.fillStructureWithWater(
            tile, facing, shape.layers("main"), offsets.a(), offsets.b(), offsets.c(), 'E')) {
            throw new AssertionError("water T" + tier);
        }
        for (var p : basin) {
            if (world.getBlock(p.get0(), p.get1(), p.get2()) != Blocks.water) throw new AssertionError("dry " + p);
        }
        machine.checkMachine(tile, trigger, errors);
        if (!errors.isEmpty() || machine.getTier() != tier) throw new AssertionError("filled T" + tier + errors);
        var gear = positions(shape, machine, "native:B").get(0);
        world.setBlock(gear.get0(), gear.get1(), gear.get2(), GregTechAPI.sBlockCasings2, shell == 1 ? 3 : 2, 3);
        machine.checkMachine(tile, trigger, errors);
        if (errors.isEmpty() || machine.getTier() > 0) throw new AssertionError("mixed gears T" + tier);
        System.out.println("RESULT solar T" + tier + " PASS water=120 mixedGearRejected=true");
    }

    private static ArrayList<Vec3Impl> positions(MachineShape shape, MTELargeSolarOverpressureArray machine, String role) {
        var result = new ArrayList<Vec3Impl>();
        for (var offset : shape.coordinates("main", role)) {
            var p = machine.getExtendedFacing().getWorldOffset(new Vec3Impl(offset.a(), offset.b(), offset.c()));
            result.add(new Vec3Impl(p.get0(), 64 + p.get1(), p.get2()));
        }
        return result;
    }

    private static BaseMetaTileEntity attach(MetaTileEntity meta, GTMockWorld world) {
        BaseMetaTileEntity tile = new BaseMetaTileEntity() {
            public void markDirty() {}
        };
        tile.setWorldObj(world);
        tile.yCoord = 64;
        tile.setMetaTileEntity(meta);
        meta.setBaseMetaTileEntity(tile);
        return tile;
    }

    private static Block dummy() { return new Block(Material.iron) {}; }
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

}
