// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.check;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPOutputStream;

/** Missing registrations are rejected by the production loader, independently of the geometry palette fixture. */
final class CenterBindingFixture {

    static void run() throws Exception {
        reject("missing_center_material:never_registered", 0, 0, 0, 0, 0, false, "Unregistered required block");
        reject("minecraft:stone", 16, 0, 0, 0, 0, false, "Invalid block metadata");
        reject("minecraft:stone", 0, 129, 0, 0, 0, false, "Invalid voxel");
        reject("minecraft:stone", 0, 0, -1, 0, 0, false, "Invalid voxel");
        reject("minecraft:stone", 0, 0, 0, 0, 1, false, "Invalid voxel");
        reject("minecraft:stone", 0, 0, 0, 0, 0, true, "Trailing layout data");
        boolean duplicate = false;
        try {
            CenterStructure.readShape("binding-fixture", data("minecraft:stone", 0, 0, 0, 0, 0, false, 2));
        } catch (IllegalStateException expected) {
            duplicate = expected.getMessage()
                .contains("Duplicate voxel");
        }
        check(duplicate, "production loader rejects duplicate sparse coordinates");
        // A failure did not publish an unresolved block to the shared successful-shape cache.
        CenterStructure.Shape valid = CenterStructure
            .readShape("binding-fixture", data("minecraft:stone", 0, 0, 0, 0, 0, false, 1));
        check(
            valid.block(0) != null && valid.lookup(0, 0, 0) == 0,
            "valid resource remains loadable after failed binding and format attempts");
        positionedWitness();
        creativeFailure();
    }

    private static void creativeFailure() throws Exception {
        for (boolean corrupt : new boolean[] { false, true }) {
            var world = CenterRecoveryContracts.world();
            var machine = CenterRecoveryContracts.center(world);
            var structure = new CenterStructure();
            if (corrupt) world.corruptAt = 1;
            else world.failAt = 1;
            check(
                !structure.construct(machine.getBaseMetaTileEntity(), 0, 1, false),
                "native creative build reports rejected or corrupt write instead of trusting best-effort return");
            world.failAt = world.corruptAt = 0;
            check(
                structure.construct(machine.getBaseMetaTileEntity(), 0, 1, false),
                "native creative retry repairs the failed cell and completes selected physical pieces");
        }
    }

    private static void positionedWitness() throws Exception {
        var world = CenterRecoveryContracts.world();
        var tile = CenterRecoveryContracts.tile(world, net.minecraftforge.common.util.ForgeDirection.EAST);
        CenterStructure structure = new CenterStructure();
        CenterStructure.Shape shape = CenterStructure.optionalShape("tower-0");
        CenterRecoveryContracts.set(structure, "towerTier", 0);
        var sample = com.miaokatze.gtsr.ContractSupport.method(
            CenterStructure.class,
            "sample",
            CenterStructure.Shape.class,
            int.class,
            CenterStructure.Frame.class,
            int.class,
            int.class,
            int.class,
            int.class,
            boolean.class);
        var frame = new CenterStructure.Frame(tile);
        check(
            sample.invoke(structure, shape, 0, frame, 0, 0, 0, 0, false)
                == com.miaokatze.gtsr.common.critical.CriticalStructureMonitor.Sample.BROKEN,
            "actual bad sample records a bounded error witness");
        ((com.miaokatze.gtsr.common.critical.CriticalStructureMonitor) CenterRecoveryContracts.get(structure, "tower"))
            .invalidate();
        int chunkReads = world.chunkChecks;
        java.util.List<gregtech.api.structure.error.StructureError> errors = new java.util.ArrayList<>();
        structure.appendStructureErrors(errors);
        check(
            errors.size() == 1 && errors.get(0) instanceof gregtech.api.structure.error.PositionedStructureError,
            "formal GT error uses the captured native positioned error");
        check(world.chunkChecks == chunkReads, "error presentation does not rescan the world");
        var bytes = io.netty.buffer.Unpooled.buffer();
        try {
            errors.get(0)
                .serialize(new net.minecraft.network.PacketBuffer(bytes));
            check(
                bytes.readInt() == frame.x(shape.x[0], shape.z[0] + 19) && bytes.readInt() == frame.y + shape.y[0] - 2
                    && bytes.readInt() == frame.z(shape.x[0], shape.z[0] + 19),
                "positioned error transmits the actual rotated broken voxel");
        } finally {
            bytes.release();
        }
    }

    private static void reject(String name, int meta, int x, int y, int z, int color, boolean trailing, String message)
        throws Exception {
        boolean rejected = false;
        try {
            CenterStructure.readShape("binding-fixture", data(name, meta, x, y, z, color, trailing, 1));
        } catch (IllegalStateException expected) {
            rejected = expected.getCause() != null && expected.getCause()
                .getMessage()
                .contains(message);
        }
        check(rejected, "production loader rejects " + message);
    }

    private static ByteArrayInputStream data(String name, int meta, int x, int y, int z, int color, boolean trailing,
        int count) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(new GZIPOutputStream(bytes))) {
            output.writeShort(1);
            output.writeInt(count);
            byte[] identifier = name.getBytes(StandardCharsets.UTF_8);
            output.writeByte(identifier.length);
            output.write(identifier);
            output.writeByte(meta);
            for (int i = 0; i < count; i++) {
                output.writeShort(x);
                output.writeByte(y);
                output.writeShort(z);
                output.writeByte(color);
            }
            if (trailing) output.writeByte(0);
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }
}
