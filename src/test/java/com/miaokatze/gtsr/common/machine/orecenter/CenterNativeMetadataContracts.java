// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Set;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import org.joml.Vector3f;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.alignment.enumerable.Flip;
import com.gtnewhorizon.structurelib.alignment.enumerable.Rotation;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure.Shape;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.SoundResource;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.client.GTSoundLoop;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Native base/alignment bridge and public geometry/stream consumers in the detached center bootstrap. */
final class CenterNativeMetadataContracts {

    private static final ForgeDirection[] DIRECTIONS = { ForgeDirection.NORTH, ForgeDirection.EAST,
        ForgeDirection.SOUTH, ForgeDirection.WEST };

    static void run() throws Exception {
        Set<Class<?>> dummyWorlds = (Set<Class<?>>) field(GregTechAPI.class, "dummyWorlds").get(null);
        boolean alreadyDummy = dummyWorlds.contains(SparseWorld.class);
        GregTechAPI.addDummyWorld(SparseWorld.class);
        try {
            directions();
            metadata();
        } finally {
            if (!alreadyDummy) dummyWorlds.remove(SparseWorld.class);
        }
        result.put("nativeFacingAndMetadata", "PASS");
    }

    private static MTEMineralIntegrationCenter machine(CountingBase base) throws Exception {
        Constructor<MTEMineralIntegrationCenter> constructor = MTEMineralIntegrationCenter.class
            .getDeclaredConstructor(String.class);
        constructor.setAccessible(true);
        MTEMineralIntegrationCenter machine = constructor.newInstance("center_native_metadata");
        if (base != null) machine.setBaseMetaTileEntity(base);
        return machine;
    }

    private static CountingBase base(SparseWorld world) throws Exception {
        set(world, "chunkProvider", world.chunks);
        set(world, "worldAccesses", new ArrayList<>());
        set(world, "playerEntities", new ArrayList<>());
        CountingBase base = new CountingBase();
        base.setWorldObj(world);
        base.xCoord = 37;
        base.yCoord = 32;
        base.zCoord = -45;
        return base;
    }

    private static void directions() throws Exception {
        MTEMineralIntegrationCenter unbound = machine(null);
        unbound.setExtendedFacing(ExtendedFacing.of(ForgeDirection.EAST, Rotation.NORMAL, Flip.NONE));
        unbound.setExtendedFacing(null);
        check(unbound.getExtendedFacing() == ExtendedFacing.DEFAULT, "unbound alignment safely retains native default");
        for (ForgeDirection direction : DIRECTIONS) {
            CountingBase base = base(world());
            MTEMineralIntegrationCenter machine = machine(base);
            // Native ExtendedFacing starts NORTH while an actual fresh GT base starts DOWN.
            check(base.getFrontFacing() == ForgeDirection.DOWN, "native base starts DOWN");
            ExtendedFacing target = ExtendedFacing.of(direction, Rotation.NORMAL, Flip.NONE);
            machine.setExtendedFacing(target);
            check(
                base.getFrontFacing() == direction && machine.getExtendedFacing() == target,
                "fresh alignment joins native base " + direction);
            check(base.facingWrites == 1, "recursive facing callback writes base once " + direction);
            machine.setExtendedFacing(target);
            check(base.facingWrites == 1, "repeated alignment skips native base write " + direction);
            for (ExtendedFacing invalid : new ExtendedFacing[] { null,
                ExtendedFacing.of(ForgeDirection.UP, Rotation.NORMAL, Flip.NONE),
                ExtendedFacing.of(direction, Rotation.CLOCKWISE, Flip.NONE),
                ExtendedFacing.of(direction, Rotation.NORMAL, Flip.HORIZONTAL) }) {
                machine.setExtendedFacing(invalid);
                check(
                    base.getFrontFacing() == direction && machine.getExtendedFacing() == target
                        && base.facingWrites == 1,
                    "illegal alignment preserves native direction");
            }
            for (ForgeDirection next : DIRECTIONS) {
                machine.setExtendedFacing(ExtendedFacing.of(next, Rotation.NORMAL, Flip.NONE));
                check(
                    base.getFrontFacing() == next && machine.getExtendedFacing()
                        .getDirection() == next,
                    "continuous alignment switching stays joined");
            }
            NBTTagCompound tag = new NBTTagCompound();
            machine.saveNBTData(tag);
            CountingBase restoredBase = base(world());
            MTEMineralIntegrationCenter restored = machine(restoredBase);
            restoredBase.setFrontFacing(base.getFrontFacing());
            restored.loadNBTData(tag);
            check(restored.getExtendedFacing() == machine.getExtendedFacing(), "native NBT restores alignment");
        }
    }

    private static void metadata() throws Exception {
        for (ForgeDirection direction : DIRECTIONS)
            for (int tier = 0; tier < 4; tier++) for (int mask : new int[] { 1, 0b010101, 63 }) {
                SparseWorld world = world();
                CountingBase base = base(world);
                MTEMineralIntegrationCenter machine = machine(base);
                machine.setExtendedFacing(ExtendedFacing.of(direction, Rotation.NORMAL, Flip.NONE));
                set(machine, "structure", ready(base));
                CenterStructure structure = (CenterStructure) get(machine, "structure");
                set(structure, "towerTier", tier);
                set(structure, "formedSectors", mask);
                double[] expected = expectedBounds(base, direction, tier, mask);
                int chunkChecks = world.chunkChecks;
                Vector3f center = machine.getCenter();
                check(
                    center.x == expected[0] && center.y == expected[1] && center.z == expected[2],
                    "geometry center uses actual physical pieces " + direction + "/" + tier + "/" + mask);
                check(machine.getApproximateRadius() == (int) expected[3], "geometry radius encloses physical bounds");
                CenterStructure.Geometry cached = structure.geometry(base);
                check(
                    cached == structure.geometry(base) && world.chunkChecks == chunkChecks && world.writes == 0,
                    "stable geometry reuses its cache without querying world chunks or writing blocks");
                roundTrip(machine, direction, center, machine.getApproximateRadius());
            }
        CountingBase base = base(world());
        MTEMineralIntegrationCenter unformed = machine(base);
        unformed.setExtendedFacing(ExtendedFacing.of(ForgeDirection.NORTH, Rotation.NORMAL, Flip.NONE));
        check(
            sameCenter(unformed.getCenter(), new Vector3f(37.5f, 32.5f, -44.5f))
                && unformed.getApproximateRadius() == 0,
            "unformed geometry stays at controller with zero radius");
        roundTrip(unformed, ForgeDirection.NORTH, unformed.getCenter(), 0);
        geometryRevocation();
    }

    private static void geometryRevocation() throws Exception {
        CountingBase base = base(world());
        MTEMineralIntegrationCenter machine = machine(base);
        machine.setExtendedFacing(ExtendedFacing.of(ForgeDirection.NORTH, Rotation.NORMAL, Flip.NONE));
        set(machine, "structure", ready(base));
        set(machine, "mMachine", true);
        machine.onStructureCheckFinished(base);
        check(machine.getApproximateRadius() > 0, "successful check publishes physical geometry");
        int updates = base.tileUpdates;
        set(machine, "mMachine", false);
        set(machine, "structure", new CenterStructure());
        machine.onStructureCheckFinished(base);
        check(
            base.tileUpdates == updates + 1 && machine.getApproximateRadius() == 0,
            "formation revocation requests native stream for changed conservative range");
        machine.onStructureCheckFinished(base);
        check(base.tileUpdates == updates + 1, "unchanged failed geometry does not repeat native stream requests");
    }

    private static double[] expectedBounds(CountingBase base, ForgeDirection direction, int tier, int mask) {
        int[] bounds = { Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE,
            Integer.MIN_VALUE };
        include(bounds, CenterStructure.optionalShape("tower-" + tier), base, direction);
        for (int sector = 0; sector < 6; sector++) if ((mask & 1 << sector) != 0)
            include(bounds, CenterStructure.optionalShape("sector-" + sector), base, direction);
        double hx = (bounds[3] - bounds[0] + 1) / 2d;
        double hy = (bounds[4] - bounds[1] + 1) / 2d;
        double hz = (bounds[5] - bounds[2] + 1) / 2d;
        return new double[] { (bounds[0] + bounds[3]) / 2d + 0.5, (bounds[1] + bounds[4]) / 2d + 0.5,
            (bounds[2] + bounds[5]) / 2d + 0.5, Math.ceil(Math.sqrt(hx * hx + hy * hy + hz * hz)) };
    }

    private static void include(int[] bounds, Shape shape, CountingBase base, ForgeDirection direction) {
        for (int i = 0; i < shape.count(); i++) {
            int x = shape.x[i], z = shape.z[i] + 19;
            int wx, wz;
            switch (direction) {
                case EAST -> {
                    wx = -z;
                    wz = x;
                }
                case SOUTH -> {
                    wx = -x;
                    wz = -z;
                }
                case WEST -> {
                    wx = z;
                    wz = -x;
                }
                default -> {
                    wx = x;
                    wz = z;
                }
            }
            wx += base.xCoord;
            wz += base.zCoord;
            int wy = base.yCoord + shape.y[i] - 2;
            bounds[0] = Math.min(bounds[0], wx);
            bounds[1] = Math.min(bounds[1], wy);
            bounds[2] = Math.min(bounds[2], wz);
            bounds[3] = Math.max(bounds[3], wx);
            bounds[4] = Math.max(bounds[4], wy);
            bounds[5] = Math.max(bounds[5], wz);
        }
    }

    private static void roundTrip(MTEMineralIntegrationCenter server, ForgeDirection direction, Vector3f expected,
        int radius) throws Exception {
        SparseWorld clientWorld = world();
        set(clientWorld, "isRemote", true);
        CountingBase clientBase = base(clientWorld);
        MTEMineralIntegrationCenter client = machine(clientBase);
        ByteBuf baseBuffer = Unpooled.buffer();
        ByteBuf buffer = Unpooled.buffer();
        try {
            // The real description protocol sends native base texture/facing data before the MTE extension.
            ((BaseMetaTileEntity) server.getBaseMetaTileEntity()).tileWriteToStream(baseBuffer);
            clientBase.tileReadFromStream(baseBuffer);
            check(!baseBuffer.isReadable(), "native base stream consumes exactly its payload");
            server.writeToStream(buffer);
            client.readFromStream(buffer);
            check(!buffer.isReadable(), "geometry stream extension is symmetric after native payload");
            check(
                client.getExtendedFacing()
                    .getDirection() == direction && clientBase.getFrontFacing() == direction,
                "native stream retains joined base and extended facing");
            check(
                sameCenter(client.getCenter(), expected) && client.getApproximateRadius() == radius,
                "client consumes authoritative derived geometry");
            Method soundFactory = MTEMineralIntegrationCenter.class
                .getDeclaredMethod("createSoundLoop", SoundResource.class);
            soundFactory.setAccessible(true);
            GTSoundLoop sound = (GTSoundLoop) soundFactory.invoke(client, SoundResource.IC2_MACHINES_MACERATOR_OP);
            check(
                (Float) get(sound, "targetVolume") == Math.max(1f, radius / 16f * 4f),
                "native sound consumes derived radius rather than private walker radius");
        } finally {
            baseBuffer.release();
            buffer.release();
        }
    }

    private static boolean sameCenter(Vector3f actual, Vector3f expected) {
        return actual.x == expected.x && actual.y == expected.y && actual.z == expected.z;
    }

    private static final class CountingBase extends BaseMetaTileEntity {

        int facingWrites, tileUpdates;

        @Override
        public void setFrontFacing(ForgeDirection direction) {
            facingWrites++;
            super.setFrontFacing(direction);
        }

        @Override
        public void issueTileUpdate() {
            tileUpdates++;
            super.issueTileUpdate();
        }
    }
}
