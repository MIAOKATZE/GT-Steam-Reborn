// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.common.machine.orecenter;

import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import com.gtnewhorizon.structurelib.structure.AutoPlaceEnvironment;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElement.PlaceResult;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** A bounded operation view; StructureLib still owns placement, item consumption and its rollback protocol. */
final class CenterNativeSurvival implements IStructureDefinition<MTEMineralIntegrationCenter> {

    static final int MAX_VISITS = 1024;

    enum StopReason {
        FINISHED,
        WINDOW_LIMIT,
        BUDGET,
        REJECT,
        REJECT_CONTINUE,
        STOP,
        ACCEPT_STOP,
        UNLOADED
    }

    static final class Result {

        final int nextOrdinal, placed, visited;
        final boolean finished, retry;
        final StopReason reason;

        Result(int nextOrdinal, int placed, int visited, boolean finished, boolean retry, StopReason reason) {
            this.nextOrdinal = nextOrdinal;
            this.placed = placed;
            this.visited = visited;
            this.finished = finished;
            this.retry = retry;
            this.reason = reason;
        }
    }

    private final Slot[] slots = new Slot[MAX_VISITS];
    private final Navigation[] navigation = new Navigation[MAX_VISITS];
    private IStructureElement<MTEMineralIntegrationCenter>[] elements;
    private CenterNativeStructure.Piece piece;
    private int next, firstRetry, visited;
    private PlaceResult lastResult;
    private boolean active;

    Result build(MTEMineralIntegrationCenter machine, ItemStack trigger, CenterNativeStructure.Piece target, int start,
        int maxVisits, int budget, ISurvivalBuildEnvironment environment) {
        if (active) throw new IllegalStateException("Reentrant center survival operation");
        if (start < 0 || start > target.count()) throw new IllegalArgumentException("Invalid survival cursor");
        if (start == target.count()) return new Result(start, 0, 0, true, false, StopReason.FINISHED);
        if (budget <= 0) return new Result(start, 0, 0, false, false, StopReason.BUDGET);
        if (maxVisits <= 0) return new Result(start, 0, 0, false, false, StopReason.WINDOW_LIMIT);
        int count = Math.min(Math.min(MAX_VISITS, maxVisits), target.count() - start);
        prepare(target, start, count);
        next = start;
        firstRetry = -1;
        visited = 0;
        lastResult = null;
        IGregTechTileEntity tile = machine.getBaseMetaTileEntity();
        active = true;
        try {
            int built = survivalBuild(
                machine,
                trigger,
                target.name,
                tile.getWorld(),
                machine.getExtendedFacing(),
                tile.getXCoord(),
                tile.getYCoord(),
                tile.getZCoord(),
                target.baseA,
                target.baseB,
                target.baseC,
                budget,
                environment,
                false);
            int cursor = firstRetry < 0 ? next : Math.min(next, firstRetry);
            boolean finished = cursor == target.count();
            boolean retry = firstRetry >= 0 || lastResult == PlaceResult.REJECT
                || lastResult == PlaceResult.STOP
                || visited < count && lastResult != PlaceResult.ACCEPT_STOP && Math.max(0, built) < budget;
            StopReason reason = lastResult == PlaceResult.ACCEPT_STOP ? StopReason.ACCEPT_STOP
                : finished ? StopReason.FINISHED
                    : firstRetry >= 0 ? StopReason.REJECT_CONTINUE
                        : lastResult == PlaceResult.REJECT ? StopReason.REJECT
                            : lastResult == PlaceResult.STOP ? StopReason.STOP
                                : Math.max(0, built) >= budget ? StopReason.BUDGET
                                    : visited < count ? StopReason.UNLOADED : StopReason.WINDOW_LIMIT;
            return new Result(cursor, Math.max(0, built), visited, finished, retry, reason);
        } finally {
            active = false;
            piece = null;
        }
    }

    @SuppressWarnings("unchecked")
    private void prepare(CenterNativeStructure.Piece target, int start, int count) {
        piece = target;
        if (elements == null || elements.length != count * 2) elements = new IStructureElement[count * 2];
        int previousA = 0, previousB = 0, previousC = 0;
        for (int slotIndex = 0; slotIndex < count; slotIndex++) {
            int ordinal = start + slotIndex;
            int a = target.a(ordinal), b = target.b(ordinal), c = target.c(ordinal);
            Navigation step = navigation[slotIndex];
            if (step == null) navigation[slotIndex] = step = new Navigation();
            if (slotIndex == 0) step.set(a, b, c);
            else if (c > previousC) step.set(a, b, c - previousC);
            else if (b > previousB) step.set(a, b - previousB, 0);
            else step.set(a - previousA, 0, 0);
            elements[slotIndex * 2] = step;
            Slot slot = slots[slotIndex];
            if (slot == null) slots[slotIndex] = slot = new Slot();
            slot.ordinal = ordinal;
            elements[slotIndex * 2 + 1] = slot;
            previousA = a + 1;
            previousB = b;
            previousC = c;
        }
    }

    @Override
    public IStructureElement<MTEMineralIntegrationCenter>[] getStructureFor(String name) {
        if (piece == null || !piece.name.equals(name)) throw new IllegalStateException("Inactive survival window");
        return elements;
    }

    @Override
    public boolean isContainedInStructure(String name, int a, int b, int c) {
        return CenterNativeStructure.INSTANCE.isContainedInStructure(name, a, b, c);
    }

    /** Public navigation flags, equivalent to StructureUtility.step without its global per-offset cache. */
    static final class Navigation implements IStructureElement<MTEMineralIntegrationCenter> {

        private int a, b, c;

        void set(int a, int b, int c) {
            if (a < 0 || b < 0 || c < 0) throw new IllegalArgumentException("Non-monotonic center piece");
            this.a = a;
            this.b = b;
            this.c = c;
        }

        @Override
        public boolean isNavigating() {
            return true;
        }

        @Override
        public int getStepA() {
            return a;
        }

        @Override
        public int getStepB() {
            return b;
        }

        @Override
        public int getStepC() {
            return c;
        }

        @Override
        public boolean resetA() {
            return b > 0 || c > 0;
        }

        @Override
        public boolean resetB() {
            return c > 0;
        }

        @Override
        public boolean check(MTEMineralIntegrationCenter machine, World world, int x, int y, int z) {
            throw new IllegalStateException("Navigation is not a physical element");
        }

        @Override
        public boolean spawnHint(MTEMineralIntegrationCenter machine, World world, int x, int y, int z,
            ItemStack trigger) {
            throw new IllegalStateException("Navigation is not a physical element");
        }

        @Override
        public boolean placeBlock(MTEMineralIntegrationCenter machine, World world, int x, int y, int z,
            ItemStack trigger) {
            throw new IllegalStateException("Navigation is not a physical element");
        }
    }

    private final class Slot implements IStructureElement<MTEMineralIntegrationCenter> {

        int ordinal;

        @Override
        public boolean check(MTEMineralIntegrationCenter machine, World world, int x, int y, int z) {
            return piece.element(ordinal)
                .check(machine, world, x, y, z);
        }

        @Override
        public boolean spawnHint(MTEMineralIntegrationCenter machine, World world, int x, int y, int z,
            ItemStack trigger) {
            return piece.element(ordinal)
                .spawnHint(machine, world, x, y, z, trigger);
        }

        @Override
        public boolean placeBlock(MTEMineralIntegrationCenter machine, World world, int x, int y, int z,
            ItemStack trigger) {
            return piece.element(ordinal)
                .placeBlock(machine, world, x, y, z, trigger);
        }

        @Override
        public PlaceResult survivalPlaceBlock(MTEMineralIntegrationCenter machine, World world, int x, int y, int z,
            ItemStack trigger, AutoPlaceEnvironment environment) {
            PlaceResult result = piece.element(ordinal)
                .survivalPlaceBlock(machine, world, x, y, z, trigger, environment);
            visited++;
            lastResult = result;
            switch (result) {
                case SKIP:
                case ACCEPT:
                case ACCEPT_STOP:
                    next = ordinal + 1;
                    break;
                case REJECT_CONTINUE:
                    if (firstRetry < 0) firstRetry = ordinal;
                    next = ordinal + 1;
                    break;
                case REJECT:
                case STOP:
                    next = ordinal;
                    break;
                default:
                    throw new IllegalStateException("Unknown native placement result");
            }
            return result;
        }
    }
}
