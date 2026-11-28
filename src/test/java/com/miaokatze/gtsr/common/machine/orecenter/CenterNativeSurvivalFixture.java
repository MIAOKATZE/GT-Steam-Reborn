// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.
package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.structurelib.CommonProxy;
import com.gtnewhorizon.structurelib.StructureLib;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.structure.AutoPlaceEnvironment;
import com.gtnewhorizon.structurelib.structure.IItemSource;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElement.PlaceResult;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureUtility;

import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Exercises StructureLib's actual public survival entry point, independently of production geometry and roles. */
public final class CenterNativeSurvivalFixture {

    private static final int[][] ABC = { { 2, 3, 1 }, { 4, 3, 1 }, { 1, 5, 1 }, { 35, 2, 4 }, { 36, 2, 4 } };
    private static final int BASE_A = 6, BASE_B = 7, BASE_C = 8;
    private static int errorHints;

    public static void main(String[] args) throws Exception {
        Class<?> bootstrap = Class.forName("com.miaokatze.gtsr.compat.gtnl.GtnlNativeBootstrap");
        Method enter = bootstrap.getDeclaredMethod("enter", String.class, String[].class);
        enter.setAccessible(true);
        if (!(Boolean) enter.invoke(null, CenterNativeSurvivalFixture.class.getName(), args)) return;
        java.lang.reflect.Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        unsafe = (sun.misc.Unsafe) unsafeField.get(null);
        Method setup = Class.forName("com.miaokatze.gtsr.loader.recipes.PortableWeaponRecipeContracts")
            .getDeclaredMethod("bootstrapGt");
        setup.setAccessible(true);
        setup.invoke(null);
        palette();
        run();
    }

    static void run() throws Exception {
        errorHints = 0;
        Object originalProxy = field(StructureLib.class, "proxy").get(null);
        field(StructureLib.class, "proxy").set(null, unsafe.allocateInstance(CaptureProxy.class));
        int checksBefore = checks;
        try {
            for (int[] delta : new int[][] { { 0, 0, 0 }, { 3, 0, 0 }, { 0, 3, 0 }, { 4, 2, 0 }, { 2, 3, 5 } }) {
                IStructureElement<?> nativeStep = StructureUtility.step(delta[0], delta[1], delta[2]);
                CenterNativeSurvival.Navigation reusable = new CenterNativeSurvival.Navigation();
                reusable.set(delta[0], delta[1], delta[2]);
                check(
                    nativeStep.isNavigating() == reusable.isNavigating() && nativeStep.getStepA() == reusable.getStepA()
                        && nativeStep.getStepB() == reusable.getStepB()
                        && nativeStep.getStepC() == reusable.getStepC()
                        && nativeStep.resetA() == reusable.resetA()
                        && nativeStep.resetB() == reusable.resetB()
                        && nativeStep.resetC() == reusable.resetC(),
                    "reusable navigation equals public native step");
            }
            for (ForgeDirection direction : new ForgeDirection[] { ForgeDirection.NORTH, ForgeDirection.EAST,
                ForgeDirection.SOUTH, ForgeDirection.WEST }) {
                Trace trace = new Trace(direction);
                check(trace.build(0, 5, 10, false) == -1, "native all-SKIP result");
                check(trace.seen.equals(Arrays.asList(0, 1, 2, 3, 4)), "native CBA full traversal");
                check(trace.elementChecks == 0, "false check flag avoids side effects");
                trace.seen.clear();
                check(trace.build(1, 3, 10, false) == -1, "partial window may also return native -1");
                check(trace.seen.equals(Arrays.asList(1, 2, 3)), "nonzero cursor spans B and C resets");
            }
            for (PlaceResult result : PlaceResult.values()) {
                Trace trace = new Trace(ForgeDirection.NORTH);
                trace.results[1] = result;
                int built = trace.build(0, 5, 10, false);
                boolean stop = result == PlaceResult.REJECT || result == PlaceResult.STOP
                    || result == PlaceResult.ACCEPT_STOP;
                check(trace.seen.size() == (stop ? 2 : 5), "native visit count " + result);
                check(
                    built == (result == PlaceResult.ACCEPT || result == PlaceResult.ACCEPT_STOP ? 1
                        : result == PlaceResult.REJECT || result == PlaceResult.STOP ? 0 : -1),
                    "native built result " + result);
            }
            check(errorHints == 1, "native REJECT alone marks error hint");
            Trace budget = new Trace(ForgeDirection.NORTH);
            Arrays.fill(budget.results, PlaceResult.ACCEPT);
            check(
                budget.build(0, 5, 2, false) == 2 && budget.seen.size() == 2,
                "native budget stops after accepted element");
            Trace zeroBudget = new Trace(ForgeDirection.NORTH);
            Arrays.fill(zeroBudget.results, PlaceResult.ACCEPT);
            check(
                zeroBudget.build(0, 5, 0, false) == 1 && zeroBudget.seen.size() == 1,
                "caller must guard zero budget: native still accepts one");
            Trace checked = new Trace(ForgeDirection.NORTH);
            checked.results[0] = PlaceResult.ACCEPT;
            checked.results[1] = PlaceResult.ACCEPT_STOP;
            check(
                checked.build(0, 5, 10, true) == 2 && checked.elementChecks == 2,
                "native checks only ACCEPT and ACCEPT_STOP when enabled");
            Trace unloaded = new Trace(ForgeDirection.NORTH);
            unloaded.world.missing.add(chunk(0, -4));
            check(unloaded.build(0, 5, 10, false) == -1, "native unloaded after SKIP may report -1");
            check(unloaded.seen.equals(Arrays.asList(0, 1, 2)), "native stops at first unloaded element");
            check(unloaded.world.unloadedReads == 0, "native does not read missing chunk blocks");
            Trace firstUnloaded = new Trace(ForgeDirection.NORTH);
            firstUnloaded.world.missing.add(chunk(2, -4));
            check(
                firstUnloaded.build(0, 5, 10, false) == -1 && firstUnloaded.seen.isEmpty(),
                "native unloaded first element has no observer callback");
            productionCursor();
            System.out.println(
                "PASS native survival public API checks=" + (checks - checksBefore)
                    + "; V2 occupancy, source recovery, four facings, CBA windows, six PlaceResults, budget and unloaded boundaries");
        } finally {
            field(StructureLib.class, "proxy").set(null, originalProxy);
        }
    }

    @SuppressWarnings("unchecked")
    private static void productionCursor() throws Exception {
        Trace trace = new Trace(ForgeDirection.NORTH);
        MTEMineralIntegrationCenter machine = center(trace.world);
        BaseMetaTileEntity tile = (BaseMetaTileEntity) machine.getBaseMetaTileEntity();
        tile.xCoord = 37;
        tile.zCoord = -45;
        // Scripted rules are installed only on this detached piece, never in the shared definition cache.
        CenterNativeStructure.Piece full = CenterNativeStructure.INSTANCE.piece("tower-0");
        CenterNativeStructure.Piece detached = new CenterNativeStructure.Piece(full.name, full.shape);
        IStructureElement<MTEMineralIntegrationCenter>[] rules = (IStructureElement<MTEMineralIntegrationCenter>[]) get(
            detached,
            "rules");
        Probe probe = new Probe(full);
        Arrays.fill(rules, probe);
        CenterNativeSurvival adapter = new CenterNativeSurvival();
        ISurvivalBuildEnvironment environment = ISurvivalBuildEnvironment.create(trace.source, trace.actor);
        probe.reset(0, PlaceResult.SKIP, PlaceResult.SKIP, PlaceResult.SKIP);
        CenterNativeSurvival.Result partial = adapter.build(machine, null, detached, 0, 3, 10, environment);
        check(
            partial.nextOrdinal == 3 && partial.visited == 3
                && partial.placed == 0
                && !partial.finished
                && !partial.retry
                && partial.reason == CenterNativeSurvival.StopReason.WINDOW_LIMIT,
            "production partial native -1 is an unfinished window");
        probe.reset(3, PlaceResult.SKIP, PlaceResult.REJECT_CONTINUE, PlaceResult.ACCEPT);
        CenterNativeSurvival.Result deferred = adapter.build(machine, null, detached, 3, 3, 10, environment);
        check(
            deferred.nextOrdinal == 4 && deferred.visited == 3
                && deferred.placed == 1
                && !deferred.finished
                && deferred.retry,
            "production remembers first REJECT_CONTINUE while native visits later elements");
        probe.reset(4, PlaceResult.ACCEPT_STOP);
        CenterNativeSurvival.Result acceptedStop = adapter.build(machine, null, detached, 4, 3, 10, environment);
        check(
            acceptedStop.nextOrdinal == 5 && acceptedStop.placed == 1
                && !acceptedStop.retry
                && acceptedStop.reason == CenterNativeSurvival.StopReason.ACCEPT_STOP,
            "production ACCEPT_STOP advances exactly one position");
        for (PlaceResult result : new PlaceResult[] { PlaceResult.REJECT, PlaceResult.STOP }) {
            probe.reset(5, result);
            CenterNativeSurvival.Result stopped = adapter.build(machine, null, detached, 5, 3, 10, environment);
            check(
                stopped.nextOrdinal == 5 && stopped.placed == 0 && stopped.retry,
                "production retains rejected/stopped current position " + result);
        }
        probe.reset(5, PlaceResult.ACCEPT, PlaceResult.ACCEPT, PlaceResult.ACCEPT);
        CenterNativeSurvival.Result limited = adapter.build(machine, null, detached, 5, 3, 2, environment);
        check(
            limited.nextOrdinal == 7 && limited.placed == 2 && limited.visited == 2 && !limited.retry,
            "production budget resumes after last accepted cell");
        probe.reset(7, PlaceResult.ACCEPT);
        CenterNativeSurvival.Result zero = adapter.build(machine, null, detached, 7, 3, 0, environment);
        check(
            zero.nextOrdinal == 7 && zero.placed == 0 && probe.seen == 0,
            "production zero budget never calls native element");
        Arrays.fill(rules, StructureUtility.<MTEMineralIntegrationCenter>ofBlock(net.minecraft.init.Blocks.stone, 0));
        CenterNativeSurvival.Result noMaterial = adapter.build(machine, null, detached, 7, 3, 10, environment);
        check(
            noMaterial.nextOrdinal == 7 && noMaterial.placed == 0
                && noMaterial.visited == 1
                && noMaterial.retry
                && noMaterial.reason == CenterNativeSurvival.StopReason.REJECT
                && trace.world.writes == 0,
            "production native ofBlock missing inventory retains cursor without writes");
        Arrays.fill(rules, probe);
        probe.reset(full.count() - 1, PlaceResult.SKIP);
        CenterNativeSurvival.Result finished = adapter
            .build(machine, null, detached, full.count() - 1, 3, 10, environment);
        check(
            finished.finished && finished.nextOrdinal == full.count() && !finished.retry,
            "production completion requires real final element");
        probe.reset(full.count() - 1, PlaceResult.ACCEPT_STOP);
        CenterNativeSurvival.Result finalStop = adapter
            .build(machine, null, detached, full.count() - 1, 3, 10, environment);
        check(
            finalStop.finished && finalStop.placed == 1
                && !finalStop.retry
                && finalStop.reason == CenterNativeSurvival.StopReason.ACCEPT_STOP,
            "production final ACCEPT_STOP preserves stop signal for following pieces");
        int firstIndex = full.order[0];
        int firstX = 37 + full.shape.x[firstIndex], firstZ = -45 + full.shape.z[firstIndex] + 19;
        trace.world.missing.add(chunk(firstX >> 4, firstZ >> 4));
        probe.reset(0, PlaceResult.SKIP);
        CenterNativeSurvival.Result missing = adapter.build(machine, null, detached, 0, 3, 10, environment);
        check(
            missing.nextOrdinal == 0 && missing.visited == 0
                && missing.retry
                && !missing.finished
                && missing.reason == CenterNativeSurvival.StopReason.UNLOADED,
            "production unloaded first element cannot be mistaken for native -1 completion");
        check(get(adapter, "piece") == null, "production window releases active piece after each call");
    }

    private static final class Probe implements IStructureElement<MTEMineralIntegrationCenter> {

        final CenterNativeStructure.Piece full;
        PlaceResult[] script;
        int start, seen;

        Probe(CenterNativeStructure.Piece full) {
            this.full = full;
        }

        void reset(int start, PlaceResult... script) {
            this.start = start;
            this.script = script;
            seen = 0;
        }

        @Override
        public boolean check(MTEMineralIntegrationCenter machine, World world, int x, int y, int z) {
            throw new AssertionError("production survival must not execute check side effects");
        }

        @Override
        public boolean spawnHint(MTEMineralIntegrationCenter machine, World world, int x, int y, int z,
            ItemStack trigger) {
            throw new AssertionError("unexpected hint");
        }

        @Override
        public boolean placeBlock(MTEMineralIntegrationCenter machine, World world, int x, int y, int z,
            ItemStack trigger) {
            throw new AssertionError("unexpected creative placement");
        }

        @Override
        public PlaceResult survivalPlaceBlock(MTEMineralIntegrationCenter machine, World world, int x, int y, int z,
            ItemStack trigger, AutoPlaceEnvironment environment) {
            int ordinal = start + seen, index = full.order[ordinal];
            CenterRecoveryContracts.check(
                x == 37 + full.shape.x[index] && y == 80 + full.shape.y[index] - 2
                    && z == -45 + full.shape.z[index] + 19,
                "production observer follows raw shape coordinates");
            int outside = full.count() - 1;
            CenterRecoveryContracts.check(
                environment.getAPILevel() == AutoPlaceEnvironment.APILevel.V2 && environment.isContainedInPiece(
                    full.a(outside) - full.a(ordinal),
                    full.b(outside) - full.b(ordinal),
                    full.c(outside) - full.c(ordinal)),
                "production window exposes full real piece occupancy");
            return script[seen++];
        }
    }

    private static final class CaptureProxy extends CommonProxy {

        @Override
        public boolean markHintParticleError(EntityPlayer player, World world, int x, int y, int z) {
            errorHints++;
            return true;
        }
    }

    private static final class Trace {

        final SparseWorld world;
        final EntityPlayer actor;
        final ExtendedFacing facing;
        final IItemSource source = (predicate, simulate, count) -> Collections.emptyMap();
        final PlaceResult[] results = new PlaceResult[ABC.length];
        final List<Integer> seen = new ArrayList<>();
        int elementChecks;

        Trace(ForgeDirection direction) throws Exception {
            world = world();
            set(world, "chunkProvider", world.chunks);
            actor = (Actor) unsafe.allocateInstance(Actor.class);
            actor.worldObj = world;
            facing = ExtendedFacing.of(direction);
            Arrays.fill(results, PlaceResult.SKIP);
        }

        int build(int start, int count, int budget, boolean checkAfterPlace) {
            return new View(start, count).survivalBuild(
                this,
                null,
                "real-piece",
                world,
                facing,
                37,
                80,
                -45,
                BASE_A,
                BASE_B,
                BASE_C,
                budget,
                ISurvivalBuildEnvironment.create(source, actor),
                checkAfterPlace);
        }

        private final class View implements IStructureDefinition<Trace> {

            final IStructureElement<Trace>[] elements;

            @SuppressWarnings("unchecked")
            View(int start, int count) {
                elements = new IStructureElement[count * 2];
                int previousA = 0, previousB = 0, previousC = 0;
                for (int i = 0; i < count; i++) {
                    int ordinal = start + i;
                    int[] position = ABC[ordinal];
                    int a = position[0], b = position[1], c = position[2];
                    elements[i * 2] = i == 0 ? StructureUtility.step(a, b, c)
                        : c > previousC ? StructureUtility.step(a, b, c - previousC)
                            : b > previousB ? StructureUtility.step(a, b - previousB, 0)
                                : StructureUtility.step(a - previousA, 0, 0);
                    elements[i * 2 + 1] = new Element(ordinal);
                    previousA = a + 1;
                    previousB = b;
                    previousC = c;
                }
            }

            @Override
            public IStructureElement<Trace>[] getStructureFor(String name) {
                CenterRecoveryContracts.check("real-piece".equals(name), "V2 keeps original piece name");
                return elements;
            }

            @Override
            public boolean isContainedInStructure(String name, int a, int b, int c) {
                CenterRecoveryContracts.check("real-piece".equals(name), "occupancy receives original piece name");
                for (int[] position : ABC) if (a == position[0] && b == position[1] && c == position[2]) return true;
                return false;
            }
        }

        private final class Element implements IStructureElement<Trace> {

            final int ordinal;

            Element(int ordinal) {
                this.ordinal = ordinal;
            }

            @Override
            public boolean check(Trace object, World world, int x, int y, int z) {
                elementChecks++;
                return true;
            }

            @Override
            public boolean spawnHint(Trace object, World world, int x, int y, int z, ItemStack trigger) {
                throw new AssertionError("survival entry must not call hints");
            }

            @Override
            public boolean placeBlock(Trace object, World world, int x, int y, int z, ItemStack trigger) {
                throw new AssertionError("survival entry must call V2 survival element");
            }

            @Override
            public PlaceResult survivalPlaceBlock(Trace object, World world, int x, int y, int z, ItemStack trigger,
                AutoPlaceEnvironment environment) {
                int[] position = ABC[ordinal];
                int a = position[0] - BASE_A, b = position[1] - BASE_B, c = position[2] - BASE_C;
                ForgeDirection direction = facing.getDirection();
                int expectedX = 37 + (direction == ForgeDirection.NORTH ? -a
                    : direction == ForgeDirection.SOUTH ? a : direction == ForgeDirection.WEST ? c : -c);
                int expectedZ = -45 + (direction == ForgeDirection.NORTH ? c
                    : direction == ForgeDirection.SOUTH ? -c : direction == ForgeDirection.WEST ? a : -a);
                CenterRecoveryContracts.check(
                    x == expectedX && y == 80 - b && z == expectedZ,
                    "independent native coordinate " + direction + "/" + ordinal);
                CenterRecoveryContracts.check(
                    environment.getAPILevel() == AutoPlaceEnvironment.APILevel.V2,
                    "native window retains V2 environment");
                CenterRecoveryContracts.check(
                    environment.getFacing() == facing && environment.getActor() == actor,
                    "native environment facing and actor");
                CenterRecoveryContracts.check(environment.isContainedInPiece(0, 0, 0), "current position occupied");
                int[] outside = ABC[ABC.length - 1];
                CenterRecoveryContracts.check(
                    environment.isContainedInPiece(
                        outside[0] - position[0],
                        outside[1] - position[1],
                        outside[2] - position[2]),
                    "occupancy includes position outside window");
                CenterRecoveryContracts.check(!environment.isContainedInPiece(100, 100, 100), "sparse hole unoccupied");
                AutoPlaceEnvironment recovered = AutoPlaceEnvironment
                    .fromLegacy(environment.getSource(), environment.getActor(), environment.getChatter());
                CenterRecoveryContracts.check(
                    recovered.getAPILevel() == AutoPlaceEnvironment.APILevel.V2
                        && recovered.isContainedInPiece(0, 0, 0),
                    "legacy source wrapper preserves native V2 context");
                seen.add(ordinal);
                return results[ordinal];
            }
        }
    }

    private static final class Actor extends EntityPlayer {

        private Actor() {
            super(null, null);
        }

        @Override
        public void addChatMessage(IChatComponent message) {}

        @Override
        public boolean canCommandSenderUseCommand(int level, String command) {
            return false;
        }

        @Override
        public ChunkCoordinates getPlayerCoordinates() {
            return new ChunkCoordinates(37, 80, -45);
        }
    }
}
