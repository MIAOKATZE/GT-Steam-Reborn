// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.recovery;

import static com.miaokatze.gtsr.ContractSupport.require;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.chunk.IChunkProvider;

import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizon.structurelib.structure.StructureUtility;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.machine.MTELargeCokeOven;
import com.miaokatze.gtsr.common.machine.MTESteamHubArray;
import com.miaokatze.gtsr.common.machine.MTESteamSingularityEntangler;
import com.miaokatze.gtsr.common.machine.base.MTESingularityMachineBase;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.util.shutdown.ShutDownReasonRegistry;

/** Runs actual transformed GT methods with an isolated tile boundary, not merely state predicates. */
public final class RecoveryMixinRuntimeFixture {

    public static void main(String[] args) throws Exception {
        if (!com.miaokatze.gtsr.ContractSupport.enterNativeBootstrap(RecoveryMixinRuntimeFixture.class, args)) return;
        Method setup = Class.forName("com.miaokatze.gtsr.loader.recipes.PortableWeaponRecipeContracts")
            .getDeclaredMethod("bootstrapGt");
        setup.setAccessible(true);
        setup.invoke(null);
        MTESteamHubArray machine = new MTESteamHubArray("transformed_recovery_contract");
        if (!(machine instanceof IGtsrStructureRecovery)) throw new AssertionError("Actual GT mixin bridge absent");
        boolean[] flags = { true, true };
        IGregTechTileEntity tile = (IGregTechTileEntity) Proxy.newProxyInstance(
            RecoveryMixinRuntimeFixture.class.getClassLoader(),
            new Class<?>[] { IGregTechTileEntity.class },
            (proxy, method, values) -> {
                switch (method.getName()) {
                    case "getMetaTileEntity":
                        return machine;
                    case "isServerSide":
                        return true;
                    case "isAllowedToWork":
                        return flags[0];
                    case "disableWorking":
                        flags[0] = false;
                        return null;
                    case "isActive":
                        return flags[1];
                    case "setActive":
                        flags[1] = (Boolean) values[0];
                        return null;
                }
                Class<?> type = method.getReturnType();
                if (type == boolean.class) return false;
                if (type == int.class) return 0;
                if (type == short.class) return (short) 0;
                if (type == byte.class) return (byte) 0;
                if (type == long.class) return 0L;
                if (type == float.class) return 0F;
                if (type == double.class) return 0D;
                return null;
            });
        machine.setBaseMetaTileEntity(tile);
        GtsrStructureRecovery.State state = GtsrStructureRecovery.state(machine);
        require(state != null, "Hub array lost its deferred validation state");
        state.active = false;
        state.phase = GtsrStructureRecovery.State.EXPIRED;
        state.unknown = true;
        machine.mMachine = false;
        machine.mStartUpCheck = -1;
        machine.mUpdate = 20;
        machine.mProgresstime = 37;
        machine.mMaxProgresstime = 100;
        machine.mEfficiency = 9000;
        ItemStack[] paid = { new ItemStack(Items.iron_ingot, 3) };
        machine.mOutputItems = paid;
        machine.stopMachine(ShutDownReasonRegistry.STRUCTURE_INCOMPLETE);
        require(
            machine.mProgresstime == 37 && machine.mMaxProgresstime == 100 && machine.mOutputItems == paid,
            "Expired unknown stop destroyed paid work");
        require(flags[0] && !flags[1], "Unknown stop disabled working or remained active");
        require(machine.mEfficiency == 0, "Expired recovery incorrectly kept native efficiency warm");
        machine.onPostTick(tile, 11);
        require(
            machine.mProgresstime == 37 && machine.mMaxProgresstime == 100 && machine.mOutputItems == paid,
            "Native postTick destroyed paused paid work");
        require(flags[0] && !flags[1], "Native activity mirror was not suppressed for unknown pause");
        state.phase = GtsrStructureRecovery.State.DAMAGED;
        state.unknown = false;
        if (!ShutDownReasonRegistry.isRegistered(ShutDownReasonRegistry.STRUCTURE_INCOMPLETE.getID()))
            ShutDownReasonRegistry.register(ShutDownReasonRegistry.STRUCTURE_INCOMPLETE);
        machine.stopMachine(ShutDownReasonRegistry.STRUCTURE_INCOMPLETE);
        require(
            machine.mProgresstime == 0 && machine.mMaxProgresstime == 0 && machine.mOutputItems == null,
            "Confirmed damage bypassed the real GT stop");
        require(!flags[0], "Confirmed damage bypassed native working-switch shutdown");
        MTELargeCokeOven ordinary = new MTELargeCokeOven("transformed_ordinary_contract");
        require(GtsrStructureRecovery.state(ordinary) == null, "Ordinary GT machine received a recovery state");
        ordinary.mProgresstime = 37;
        ordinary.mMaxProgresstime = 100;
        ordinary.mOutputItems = paid;
        ordinary.stopMachine(ShutDownReasonRegistry.STRUCTURE_INCOMPLETE);
        require(
            ordinary.mProgresstime == 0 && ordinary.mMaxProgresstime == 0 && ordinary.mOutputItems == null,
            "Ordinary structural shutdown no longer follows GT");
        structureCheckerReloads();
        chunkEventReload();
        thermalReloads();
        System.out.println("PASS transformed GT ordinary and deferred shutdown with isolated tile");
    }

    private static ThermalWorld sparseWorld() throws Exception {
        ThermalWorld world = com.miaokatze.gtsr.ContractSupport.allocate(ThermalWorld.class);
        ((ThermalWorld) world).chunks = (IChunkProvider) Proxy.newProxyInstance(
            RecoveryMixinRuntimeFixture.class.getClassLoader(),
            new Class<?>[] { IChunkProvider.class },
            (proxy, method, values) -> {
                if (method.getName()
                    .equals("chunkExists")) return world.loaded;
                throw new AssertionError("Unexpected thermal chunk IO: " + method.getName());
            });
        Field provider = com.miaokatze.gtsr.ContractSupport.field(World.class, "provider");
        provider.set(world, new net.minecraft.world.WorldProviderSurface());
        return world;
    }

    private static IGregTechTileEntity pieceTile(MTEMultiBlockBase machine, ThermalWorld world, int meta) {
        IGregTechTileEntity tile = (IGregTechTileEntity) Proxy.newProxyInstance(
            RecoveryMixinRuntimeFixture.class.getClassLoader(),
            new Class<?>[] { IGregTechTileEntity.class },
            (proxy, method, values) -> {
                if (method.getName()
                    .equals("getWorld")) return world;
                if (method.getName()
                    .equals("getMetaTileEntity")) return machine;
                if (method.getName()
                    .equals("getFrontFacing")) return net.minecraftforge.common.util.ForgeDirection.NORTH;
                if (method.getName()
                    .equals("getMetaTileID")) return meta;
                if (method.getName()
                    .equals("getYCoord")) return (short) 64;
                if (method.getName()
                    .equals("setActive")) world.active = (Boolean) values[0];
                if (method.getName()
                    .equals("isAllowedToWork")) return true;
                Class<?> type = method.getReturnType();
                if (type == boolean.class) return method.getName()
                    .equals("isServerSide");
                if (type == int.class) return 0;
                if (type == long.class) return 0L;
                if (type == byte.class) return (byte) 0;
                if (type == short.class) return (short) 0;
                return null;
            });
        machine.setBaseMetaTileEntity(tile);
        return tile;
    }

    private static void chunkEventReload() throws Exception {
        ThermalWorld world = sparseWorld();
        var machine = new MTESteamSingularityEntangler(ControllerRevision.newName("reload")) {

            @Override
            public IStructureDefinition<MTESingularityMachineBase> getStructureDefinition() {
                return StructureDefinition.<MTESingularityMachineBase>builder()
                    .addShape("main", new String[][] { { "A" } })
                    .addElement('A', StructureUtility.ofBlock(Blocks.stone, 0))
                    .build();
            }
        };
        IGregTechTileEntity tile = pieceTile(machine, world, ControllerRevision.STEAM_SINGULARITY_ENTANGLER.newId());
        machine.mProgresstime = 37;
        machine.mMaxProgresstime = 100;
        machine.mEfficiency = 5000;
        machine.mStartUpCheck = 1;
        for (int tick = 1; tick <= 160; tick++) {
            machine.onPostTick(tile, tick);
            require(
                GtsrStructureRecovery.isUnknownStructurePause(machine) && GtsrStructureRecovery.isRecovering(machine),
                "Missing chunk did not pause ordinary work");
            require(
                !world.active && !machine.mMachine
                    && machine.mProgresstime == 37
                    && machine.mMaxProgresstime == 100
                    && machine.mEfficiency == 5000,
                "Paid work changed while waiting for a chunk");
        }
        require(
            world.reads == 0 && world.tileReads == 0 && machine.mUpdate <= 0,
            "Forced read or polling while paused");
        world.loaded = true;
        machine.onMachineBlockUpdate();
        for (int tick = 161; tick <= 210; tick++) machine.onPostTick(tile, tick);
        require(
            world.reads > 0 && !GtsrStructureRecovery.isUnknownStructurePause(machine) && machine.mMaxProgresstime == 0,
            "A loaded mismatch failed to terminate paused work on the GT event clock");
        System.out.println("PASS ordinary chunk pause, unforced read and confirmed damage after GT notification");
    }

    private static void structureCheckerReloads() throws Exception {
        ThermalWorld world = sparseWorld();
        PieceMachine machine = new PieceMachine();
        pieceTile(machine, world, 0);
        GtsrStructureRecovery.State state = GtsrStructureRecovery.state(machine);
        state.active = true;
        state.phase = GtsrStructureRecovery.State.PENDING;
        machine.mStartUpCheck = 200;
        java.util.List<gregtech.api.structure.error.StructureError> formal = new java.util.ArrayList<>();
        state.checkErrors = formal;
        require(!machine.formal(formal) && state.unknown, "Formal checkPiece did not reject/propagate a missing chunk");
        require(world.reads == 0 && world.tileReads == 0, "Formal checkPiece forced a missing block/tile read");
        require(
            formal.contains(gregtech.api.structure.error.StructureErrorRegistry.BLOCK_NOT_LOADED),
            "Missing structure chunk lost its native availability error");
        require(
            formal.stream()
                .noneMatch(e -> e instanceof gregtech.api.structure.error.PositionedStructureError),
            "Unavailable position became physical damage");
        state.unknown = false;
        require(
            !machine.formal(new java.util.ArrayList<>()) && !state.unknown,
            "Auxiliary piece polluted formal recovery or matched missing chunks");
        require(world.reads == 0 && world.tileReads == 0, "Auxiliary checkPiece forced a missing block/tile read");
        world.loaded = true;
        formal.clear();
        require(!machine.formal(formal), "Loaded mismatch bypassed native validation");
        require(
            !state.unknown && formal.stream()
                .anyMatch(e -> e instanceof gregtech.api.structure.error.PositionedStructureError),
            "Loaded mismatch did not retain native damage evidence");
        world.loaded = false;
        int reads = world.reads;
        var direct = new gregtech.api.structure.StructureChecker<>(machine, true, formal);
        require(
            direct.blockNotLoaded(StructureUtility.isAir(), world, 0, 10, 0, 0, 0, 0) && !state.unknown
                && world.reads > reads,
            "A standalone GT checker was intercepted outside checkPiece");
        reads = world.reads;
        int tiles = world.tileReads;
        var foreign = new gregtech.api.structure.StructureChecker<>(new Object(), true, new java.util.ArrayList<>());
        require(
            foreign.blockNotLoaded(StructureUtility.isAir(), world, 0, 10, 0, 0, 0, 0),
            "Non-GTSR native forced checker changed");
        require(
            world.reads > reads && world.tileReads == tiles,
            "Native forced checks must run without a redstone tile lookup in absent chunks");
        System.out.println("PASS deferred checkPiece plus native direct and foreign checkers");
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    public static final class PieceMachine extends MTESteamHubArray {

        private final IStructureDefinition<MTESteamHubArray> definition = StructureDefinition
            .<MTESteamHubArray>builder()
            .addShape("fixture", new String[][] { { "A" } })
            .addElement('A', StructureUtility.ofBlock(Blocks.stone, 0))
            .build();

        PieceMachine() {
            super("piece_reload_contract");
        }

        @Override
        public IStructureDefinition getStructureDefinition() {
            return definition;
        }

        boolean formal(java.util.List<gregtech.api.structure.error.StructureError> errors) {
            return checkPiece("fixture", 0, 0, 0, errors);
        }
    }

    private static void thermalReloads() throws Exception {
        ThermalWorld world = sparseWorld();
        String root = "com.miaokatze.gtsr.common.machine.";
        for (String name : new String[] { root + "MTESteamSingularityEntangler",
            root + "MTECriticalSingularityCompressor", root + "tcds.MTEThermoChemicalDenseSteamGenerator",
            root + "MTELargeGeothermalSteamBoiler" }) {
            for (int max : new int[] { 0, 20 }) {
                Constructor<?> ctor = Class.forName(name)
                    .getDeclaredConstructor(String.class);
                ctor.setAccessible(true);
                MTEMultiBlockBase machine = (MTEMultiBlockBase) ctor.newInstance("thermal_reload_contract");
                IGregTechTileEntity tile = (IGregTechTileEntity) Proxy.newProxyInstance(
                    RecoveryMixinRuntimeFixture.class.getClassLoader(),
                    new Class<?>[] { IGregTechTileEntity.class },
                    (proxy, method, values) -> {
                        if (method.getName()
                            .equals("getWorld")) return world;
                        if (method.getName()
                            .equals("getFrontFacing")) return net.minecraftforge.common.util.ForgeDirection.NORTH;
                        if (method.getName()
                            .equals("getMetaTileEntity")) return machine;
                        if (method.getName()
                            .equals("isServerSide")
                            || method.getName()
                                .equals("isAllowedToWork"))
                            return true;
                        Class<?> type = method.getReturnType();
                        if (type == boolean.class) return false;
                        if (type == int.class) return 0;
                        if (type == short.class) return (short) 0;
                        if (type == byte.class) return (byte) 0;
                        if (type == long.class) return 0L;
                        if (type == float.class) return 0F;
                        if (type == double.class) return 0D;
                        return null;
                    });
                machine.setBaseMetaTileEntity(tile);
                NBTTagCompound nbt = new NBTTagCompound();
                double heat = name.contains("tcds.") ? 50D : 1D;
                nbt.setDouble("mHeat", heat);
                nbt.setInteger("mMaxProgresstime", max);
                machine.loadNBTData(nbt);
                // Structure matching is deliberately deferred in this detached thermal boundary.
                // Actual world matching and two-JVM persistence are covered by the explicit restart cases.
                machine.mUpdate = 1000;
                for (int tick = 1; tick <= 99; tick++) machine.onPostTick(tile, tick);
                NBTTagCompound after = new NBTTagCompound();
                machine.saveNBTData(after);
                require(after.getDouble("mHeat") == heat, "Reload changed protected heat: " + name + " max=" + max);
                require(
                    machine.mProgresstime == 0 && machine.mMaxProgresstime == max,
                    "Recovery progressed or discarded a paid cycle: " + name);
                require(
                    machine.mStartUpCheck == 1 && GtsrStructureRecovery.state(machine) == null
                        && !after.hasKey("GtsrStructureRecovery"),
                    "Thermal machine must use only the 100-tick GT startup clock: " + name);
                machine.mStartUpCheck = -1;
                machine.mMachine = false;
                machine.onPostTick(tile, 100);
                NBTTagCompound stopped = new NBTTagCompound();
                machine.saveNBTData(stopped);
                require(stopped.getDouble("mHeat") <= heat, "Incomplete structure heated without work: " + name);
                require(machine.mMaxProgresstime == 0, "Native shutdown retained a paid cycle: " + name);
                require(world.reads == 0, "Stopped visual touched unloaded blocks: " + name);
                if (machine instanceof com.miaokatze.gtsr.common.machine.base.MTESingularityModeMachineBase) {
                    Method consume = com.miaokatze.gtsr.common.machine.base.MTESingularityModeMachineBase.class
                        .getDeclaredMethod("canConsumeSingularity");
                    consume.setAccessible(true);
                    require(
                        !(Boolean) consume.invoke(machine),
                        "Incomplete structure permits singularity payment: " + name);
                }
                System.out.println("PASS native startup and shutdown cooling/payment gate " + name + " max=" + max);
            }
        }
    }

    /** No chunk storage or IO: only the detached singularity visual cleanup reads this world. */
    public static final class ThermalWorld extends World {

        IChunkProvider chunks;
        int reads, tileReads;
        boolean loaded, active;

        @Override
        public boolean blockExists(int x, int y, int z) {
            return loaded && y >= 0 && y < 256;
        }

        private ThermalWorld() {
            super(null, "unused", (net.minecraft.world.WorldProvider) null, null, null);
        }

        @Override
        public Block getBlock(int x, int y, int z) {
            reads++;
            return Blocks.air;
        }

        @Override
        public IChunkProvider getChunkProvider() {
            return chunks;
        }

        @Override
        public net.minecraft.tileentity.TileEntity getTileEntity(int x, int y, int z) {
            tileReads++;
            return null;
        }

        @Override
        public int getBlockMetadata(int x, int y, int z) {
            return 0;
        }

        @Override
        public long getTotalWorldTime() {
            return 0;
        }

        @Override
        protected IChunkProvider createChunkProvider() {
            return null;
        }

        @Override
        protected int func_152379_p() {
            return 0;
        }

        @Override
        public Entity getEntityByID(int id) {
            return null;
        }
    }
}
