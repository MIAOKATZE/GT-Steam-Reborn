// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;

import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.critical.CriticalGeometry;
import com.miaokatze.gtsr.common.critical.CriticalLoomStructure;
import com.miaokatze.gtsr.common.critical.CriticalStructureAlignment;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;
import com.miaokatze.gtsr.common.machine.MTEIsotopeSource;
import com.miaokatze.gtsr.common.machine.MTEMegaSteamTurbineArray;
import com.miaokatze.gtsr.common.machine.MTESteamHubArray;
import com.miaokatze.gtsr.common.machine.MTEWaterHubArray;
import com.miaokatze.gtsr.common.machine.turbine.MegaSteamTurbineStructureDef;
import com.miaokatze.gtsr.common.structure.MachineShape;

import gregtech.api.enums.ItemList;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;

/** Reads the machine's live StructureLib definition, never a second copy of a machine shape. */
@SuppressWarnings({ "rawtypes", "unchecked" })
final class TestLabStructure {

    private final WorldServer world;
    private final MTEMultiBlockBase controller;
    private final IGregTechTileEntity tile;
    private final ItemStack trigger;
    private final List<Cell> cells = new ArrayList<>();
    private final Map<IStructureElement, List<Cell>> elementGroups = new IdentityHashMap<>();
    private final List<IStructureElement> elementOrder = new ArrayList<>();
    private int cursor;
    private int placed;
    private int failed;

    static boolean checkStructure(MTEMultiBlockBase machine, IGregTechTileEntity tile) {
        long timing = TestLabPerformance.begin();
        try {
            return machine.checkStructure(true, tile);
        } finally {
            TestLabPerformance.end("structure.canonicalCheck", timing);
        }
    }

    TestLabStructure(WorldServer world, MTEMultiBlockBase controller, ItemStack trigger) throws Exception {
        this(world, controller, trigger, Boolean.getBoolean("gtsr.testlab.motionShape"));
    }

    TestLabStructure(WorldServer world, MTEMultiBlockBase controller, ItemStack trigger, boolean motionShape)
        throws Exception {
        this.world = world;
        this.controller = controller;
        this.tile = controller.getBaseMetaTileEntity();
        this.trigger = trigger;
        if (controller instanceof com.miaokatze.gtsr.common.machine.MTEIsotopeSource source) {
            if (source.isProton()) piece("gtsr.isotope.proton", 4, 7, 0);
            else piece("gtsr.isotope.source", 4, 5, 0);
        } else if (controller instanceof com.miaokatze.gtsr.common.machine.MTEDecayWarehouse) {
            piece("gtsr.isotope.warehouse", 3, 3, 0);
        } else if (controller instanceof com.miaokatze.gtsr.common.machine.MTEFluidFuelReactor) {
            piece("gtsr.isotope.reactor", 27, 43, 15);
        } else if (controller instanceof MTECriticalMachine) {
            MTECriticalMachine critical = (MTECriticalMachine) controller;
            int top = 35;
            if (CriticalGeometry.isV2(critical.getCriticalState())) {
                top = 0;
                for (CriticalGeometry.Voxel voxel : CriticalLoomStructure.voxels(critical.getCriticalState()))
                    top = Math.max(top, voxel.y);
            }
            boolean v2 = CriticalGeometry.isV2(critical.getCriticalState());
            piece(
                CriticalLoomStructure.PIECE,
                v2 ? CriticalStructureAlignment.controllerA(critical.isKindSelector()) : 7,
                v2 ? top - critical.getCriticalState()
                    .getControllerY() : 35,
                v2 ? CriticalStructureAlignment.controllerC(critical.isKindSelector()) : 1);
        } else if (ControllerRevision.isNewMeta(tile.getMetaTileID())) {
            MachineShape shape = MachineShape.of(ControllerRevision.byMeta(tile.getMetaTileID()));
            String name = controller instanceof MTEMegaSteamTurbineArray
                ? shape.piece(MegaSteamTurbineStructureDef.constructExtraStacks(trigger) + 1)
                : "main";
            MachineShape.Offsets offsets = shape.offsets(name);
            piece(name, offsets.a(), offsets.b(), offsets.c());
        } else if (controller instanceof MTEMegaSteamTurbineArray) {
            piece(
                MegaSteamTurbineStructureDef.piece(MegaSteamTurbineStructureDef.constructExtraStacks(trigger)),
                MegaSteamTurbineStructureDef.HORIZONTAL_OFFSET,
                MegaSteamTurbineStructureDef.VERTICAL_OFFSET,
                MegaSteamTurbineStructureDef.DEPTH_OFFSET);
        } else if (motionShape && controller instanceof com.miaokatze.gtsr.common.machinevisual.MachineVisualHost visual
            && (visual.visualDefinition().id.equals("air_compressor")
                || visual.visualDefinition().id.equals("atmospheric_centrifuge"))) {
                    com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition definition = visual
                        .visualDefinition();
                    piece("motion", definition.offset(0), definition.offset(1), definition.offset(2));
                } else {
                    int a = readInt(controller, "HORIZONTAL_OFF_SET", "OFFSET_X");
                    int b = readInt(controller, "VERTICAL_OFF_SET", "OFFSET_Y");
                    int c = readInt(controller, "DEPTH_OFF_SET", "OFFSET_Z");
                    if (controller instanceof MTESteamHubArray) {
                        piece("cap", a, -1, c);
                        piece("base", a, b, c);
                        piece("stack", a, 1, c);
                    } else if (controller instanceof MTEWaterHubArray) {
                        piece("base", a, b, c);
                        piece("stack", a, 1, c);
                    } else piece("main", a, b, c);
                }
    }

    void piece(String name, int a, int b, int c) throws Exception {
        long timing = TestLabPerformance.begin();
        try {
            pieceInternal(name, a, b, c);
        } finally {
            TestLabPerformance.end("structure.definitionScan", timing);
        }
    }

    private void pieceInternal(String name, int a, int b, int c) throws Exception {
        IStructureDefinition definition = (IStructureDefinition) controller.getClass()
            .getMethod("getStructureDefinition")
            .invoke(controller);
        definition.iterate(
            name,
            world,
            ((gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase) controller).getExtendedFacing(),
            tile.getXCoord(),
            tile.getYCoord(),
            tile.getZCoord(),
            a,
            b,
            c,
            (element, ignoredWorld, x, y, z, ignoredA, ignoredB, ignoredC) -> {
                if (x == tile.getXCoord() && y == tile.getYCoord() && z == tile.getZCoord()) return true;
                Cell cell = new Cell(element, name, x, y, z);
                cells.add(cell);
                if (!elementGroups.containsKey(element)) {
                    elementGroups.put(element, new ArrayList<>());
                    elementOrder.add(element);
                }
                elementGroups.get(element)
                    .add(cell);
                return true;
            });
    }

    /** A terminal needs a real energy hatch before it can accept an energy setting. */
    static Runnable gallerySource(WorldServer world, MTEIsotopeSource machine) throws Exception {
        TestLabFixtures.attach(world);
        TestLabStructure site = new TestLabStructure(world, machine, new ItemStack(Items.stick));
        List<Runnable> restore = new ArrayList<>();
        for (Cell c : site.cells) {
            if (world.getTileEntity(c.x, c.y, c.z) != null) throw new IllegalStateException("Occupied source site");
            Block block = world.getBlock(c.x, c.y, c.z);
            int meta = world.getBlockMetadata(c.x, c.y, c.z);
            restore.add(() -> {
                world.removeTileEntity(c.x, c.y, c.z);
                world.setBlock(c.x, c.y, c.z, block, meta, 3);
            });
        }
        Runnable cleanup = () -> restore.forEach(Runnable::run);
        try {
            for (int batch = 0; !site.buildTick(); batch++)
                if (batch > 10) throw new IllegalStateException(site.describe());
            for (ItemList port : java.util.Arrays.asList(
                ItemList.Hatch_Maintenance,
                ItemList.Hatch_Energy_IV,
                ItemList.Hatch_Input_Bus_IV,
                ItemList.Hatch_Output_Bus_IV,
                ItemList.Hatch_Input_IV,
                ItemList.Hatch_Output_IV)) {
                if (site.install(
                    port.get(1)
                        .getItemDamage())
                    == null) throw new IllegalStateException("Missing " + port);
            }
            if (!checkStructure(machine, site.tile) || machine.tuningLimit() == 0)
                throw new IllegalStateException(site.describe() + " " + site.diagnoseFailure());
            return cleanup;
        } catch (Exception e) {
            cleanup.run();
            throw e;
        }
    }

    boolean buildTick() {
        long timing = TestLabPerformance.begin();
        try {
            return buildTickInternal();
        } finally {
            TestLabPerformance.end("structure.placeBatch", timing);
        }
    }

    private boolean buildTickInternal() {
        for (int budget = 0; budget < 128 && cursor < cells.size(); budget++, cursor++) {
            Cell cell = cells.get(cursor);
            TestLabFixtures.track(world, cell.x, cell.y, cell.z);
            // Exclusive ports already hold the fixture's real hatches. Creative placement would first
            // install its own ME hatch, leaving a live node when the fixture replaces that MTE.
            if (controller instanceof com.miaokatze.gtsr.common.machine.MTEFluidFuelReactor
                && world.getTileEntity(cell.x, cell.y, cell.z) instanceof IGregTechTileEntity port
                && port.getMetaTileEntity() instanceof gregtech.api.metatileentity.implementations.MTEHatch) {
                placed++;
                continue;
            }
            if (cell.element.placeBlock(controller, world, cell.x, cell.y, cell.z, trigger)) placed++;
            else if (!cell.element.check(controller, world, cell.x, cell.y, cell.z)) failed++;
        }
        return cursor == cells.size();
    }

    /** Locate a real compatible port by asking the canonical element to attach the actual hatch. */
    IGregTechTileEntity install(int metaId) throws Exception {
        long timing = TestLabPerformance.begin();
        try {
            return installInternal(metaId);
        } finally {
            TestLabPerformance.end("structure.hatchInstall", timing);
        }
    }

    private IGregTechTileEntity installInternal(int metaId) throws Exception {
        for (IStructureElement element : elementOrder) {
            List<Cell> group = elementGroups.get(element);
            // All cells sharing this immutable element have the same port acceptance; skip air / existing tiles.
            Cell candidate = null;
            for (Cell cell : group)
                if (!world.isAirBlock(cell.x, cell.y, cell.z) && world.getTileEntity(cell.x, cell.y, cell.z) == null) {
                    candidate = cell;
                    break;
                }
            if (candidate == null) continue;
            Cell cell = candidate;
            Block previous = world.getBlock(cell.x, cell.y, cell.z);
            int previousMeta = world.getBlockMetadata(cell.x, cell.y, cell.z);
            IGregTechTileEntity hatch = TestLabFixtures.machine(world, cell.x, cell.y, cell.z, metaId);
            boolean accepted;
            if (hatch.getMetaTileEntity() instanceof com.miaokatze.gtsr.common.machine.base.MTEGTSRRedstoneHatch) {
                // Redstone binding is committed only after the complete structure succeeds.
                accepted = TestLabStructure.checkStructure(controller, tile)
                    && ((com.miaokatze.gtsr.common.machine.base.MTEGTSRRedstoneHatch) hatch.getMetaTileEntity())
                        .getController() == controller;
            } else {
                controller.clearHatches();
                accepted = cell.element.check(controller, world, cell.x, cell.y, cell.z)
                    && attached(controller, hatch.getMetaTileEntity());
            }
            if (accepted) return hatch;
            world.removeTileEntity(cell.x, cell.y, cell.z);
            world.setBlock(cell.x, cell.y, cell.z, previous, previousMeta, 2);
        }
        controller.clearHatches();
        return null;
    }

    private static boolean attached(MTEMultiBlockBase machine, IMetaTileEntity hatch) throws IllegalAccessException {
        if (machine instanceof com.miaokatze.gtsr.common.machine.base.IHubController
            && (hatch instanceof com.miaokatze.gtsr.common.machine.base.MTESteamStorageUnit
                || hatch instanceof com.miaokatze.gtsr.common.machine.base.IHubCacheNode))
            return true;
        for (Class<?> type = machine.getClass(); type != null; type = type.getSuperclass())
            for (Field field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                    || !Collection.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                Collection<?> values = (Collection<?>) field.get(machine);
                // Primitive fastutil collections cast contains(Object) to their boxed element type.
                if (values == null) continue;
                for (Object entry : values) if (entry == hatch || entry == hatch.getBaseMetaTileEntity()) return true;
            }
        return false;
    }

    String describe() {
        return "elements=" + cells.size() + " placed=" + placed + " rejected=" + failed + " cursor=" + cursor;
    }

    /** Failure-only probe. Never scans terrain outside the already planned canonical structure. */
    String diagnoseFailure() {
        final int maxChecks = 8192, maxMismatches = 16;
        StringBuilder result = new StringBuilder("structureDiagnostic{checkBudget=").append(maxChecks)
            .append(" mismatchLimit=")
            .append(maxMismatches)
            .append(" nativeRechecks=1 plannedElements=")
            .append(cells.size())
            .append(" nativeErrors=")
            .append(nativeErrors())
            .append(" acceptedPortsAndTiers=")
            .append(portSummary());
        int checked = 0, mismatches = 0;
        try {
            // Native elements can attach a hatch while checking. Start with empty native lists, and always
            // restore the complete native check afterwards rather than leave diagnostic attachments behind.
            controller.clearHatches();
            for (Cell cell : cells) {
                if (checked >= maxChecks || mismatches >= maxMismatches) break;
                checked++;
                boolean matches;
                String exception = "";
                try {
                    matches = cell.element.check(controller, world, cell.x, cell.y, cell.z);
                } catch (RuntimeException | LinkageError failure) {
                    matches = false;
                    exception = " checkException=" + failure.getClass()
                        .getName() + ':' + failure.getMessage();
                }
                if (matches) continue;
                mismatches++;
                result.append(" mismatch{")
                    .append("piece=")
                    .append(cell.piece)
                    .append(" pos=")
                    .append(cell.x)
                    .append(',')
                    .append(cell.y)
                    .append(',')
                    .append(cell.z)
                    .append(" element=")
                    .append(
                        cell.element.getClass()
                            .getName())
                    .append(' ')
                    .append(actual(cell.x, cell.y, cell.z))
                    .append(exception)
                    .append('}');
            }
            result.append(" checked=")
                .append(checked)
                .append(" mismatchesReported=")
                .append(mismatches)
                .append(" classification=")
                .append(
                    mismatches > 0 ? "LOCAL_ELEMENT_MISMATCH"
                        : checked == cells.size() ? "GLOBAL_CONSTRAINTS_ALL_PLANNED_ELEMENTS_MATCH"
                            : "PARTIAL_NO_LOCAL_MISMATCH_WITHIN_BUDGET")
                .append(" truncated=")
                .append(checked < cells.size());
        } catch (RuntimeException | LinkageError failure) {
            result.append(" diagnosticException=")
                .append(
                    failure.getClass()
                        .getName())
                .append(':')
                .append(failure.getMessage());
        } finally {
            try {
                result.append(" restoredNativeFormation=")
                    .append(TestLabStructure.checkStructure(controller, tile));
            } catch (RuntimeException | LinkageError failure) {
                result.append(" nativeRestoreException=")
                    .append(
                        failure.getClass()
                            .getName())
                    .append(':')
                    .append(failure.getMessage());
            }
        }
        return result.append('}')
            .toString();
    }

    private String actual(int x, int y, int z) {
        Block block = world.getBlock(x, y, z);
        StringBuilder result = new StringBuilder("block=").append(Block.blockRegistry.getNameForObject(block))
            .append(" meta=")
            .append(world.getBlockMetadata(x, y, z));
        net.minecraft.tileentity.TileEntity found = world.getTileEntity(x, y, z);
        if (found instanceof IGregTechTileEntity) {
            IGregTechTileEntity gt = (IGregTechTileEntity) found;
            result.append(" gtMteId=")
                .append(gt.getMetaTileID())
                .append(" gtMteClass=")
                .append(
                    gt.getMetaTileEntity() == null ? "null"
                        : gt.getMetaTileEntity()
                            .getClass()
                            .getName());
        } else if (found != null) result.append(" tileClass=")
            .append(
                found.getClass()
                    .getName());
        return result.toString();
    }

    private String nativeErrors() {
        try {
            Field field = com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect
                .findField(MTEMultiBlockBase.class, "structureErrors");
            Collection<?> errors = (Collection<?>) field.get(controller);
            StringBuilder result = new StringBuilder("[");
            int count = 0;
            for (Object error : errors) {
                if (count++ == 16) {
                    result.append("truncated");
                    break;
                }
                result.append('{')
                    .append(
                        error.getClass()
                            .getName());
                try {
                    result.append(" id=")
                        .append(
                            error.getClass()
                                .getMethod("getId")
                                .invoke(error));
                } catch (ReflectiveOperationException ignored) {}
                Integer x = null, y = null, z = null;
                for (Class<?> type = error.getClass(); type != null; type = type.getSuperclass())
                    for (Field detail : type.getDeclaredFields()) {
                        String name = detail.getName();
                        if (!name.equals("x") && !name.equals("y")
                            && !name.equals("z")
                            && !name.equals("expectedBlocks")) continue;
                        detail.setAccessible(true);
                        Object value = detail.get(error);
                        result.append(' ')
                            .append(name)
                            .append('=')
                            .append(value);
                        if (value instanceof Integer) {
                            if (name.equals("x")) x = (Integer) value;
                            if (name.equals("y")) y = (Integer) value;
                            if (name.equals("z")) z = (Integer) value;
                        }
                    }
                if (x != null && y != null && z != null) result.append(' ')
                    .append(actual(x, y, z));
                result.append('}');
            }
            return result.append(']')
                .toString();
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return "unavailable:" + failure.getClass()
                .getName();
        }
    }

    private String portSummary() {
        StringBuilder result = new StringBuilder("[");
        int count = 0;
        for (Class<?> type = controller.getClass(); type != null; type = type.getSuperclass())
            for (Field field : type.getDeclaredFields()) {
                if (count >= 48) return result.append("truncated]")
                    .toString();
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                String name = field.getName()
                    .toLowerCase(java.util.Locale.ROOT);
                boolean ports = name.contains("hatch") || name.contains("bus")
                    || name.contains("steaminput")
                    || name.contains("steamoutput");
                boolean tierOrCount = name.contains("tier") || name.contains("casingcount")
                    || name.contains("casingamount")
                    || name.contains("unitcount");
                if (!ports && !tierOrCount) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(controller);
                    if (value instanceof Collection) {
                        Collection<?> entries = (Collection<?>) value;
                        java.util.Map<String, Integer> types = new java.util.TreeMap<>();
                        int sampled = 0;
                        for (Object entry : entries) {
                            if (sampled++ == 32) break;
                            if (entry instanceof IMetaTileEntity) types.merge(
                                entry.getClass()
                                    .getName(),
                                1,
                                Integer::sum);
                        }
                        result.append(field.getName())
                            .append('=')
                            .append(entries.size())
                            .append(types)
                            .append(entries.size() > 32 ? "(typesSampled32)" : "")
                            .append(';');
                        count++;
                    } else if (value instanceof Number) {
                        result.append(field.getName())
                            .append('=')
                            .append(value)
                            .append(';');
                        count++;
                    }
                } catch (IllegalAccessException | RuntimeException ignored) {}
            }
        return result.append(']')
            .toString();
    }

    static int invokeInt(Object target, String name) throws Exception {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) try {
            Method method = com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect.method(type, name);
            return ((Number) method.invoke(target)).intValue();
        } catch (NoSuchMethodException ignored) {}
        throw new NoSuchMethodException(
            target.getClass()
                .getName() + "."
                + name);
    }

    static int readInt(Object target, String... names) throws Exception {
        for (String name : names)
            for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) try {
                Field field = com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect.findField(type, name);
                return ((Number) field.get(target)).intValue();
            } catch (NoSuchFieldException ignored) {}
        throw new NoSuchFieldException(
            target.getClass()
                .getName() + ":"
                + java.util.Arrays.toString(names));
    }

    private static final class Cell {

        final IStructureElement element;
        final String piece;
        final int x, y, z;

        Cell(IStructureElement element, String piece, int x, int y, int z) {
            this.element = element;
            this.piece = piece;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }
}
