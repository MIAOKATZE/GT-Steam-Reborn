// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.blocks;

import java.io.IOException;
import java.io.InputStream;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.util.Vec3Impl;

/** Native forms exported from the building review's effective v4 tile NBT. */
public enum SingularityPreset {

    COMPRESSOR_LOCK("compressor-lock", 0, -12, 18),
    ENTANGLER_CORONA("entangler-corona", 15, -11, 10),
    DENSE_DRIVER("dense-driver", -11, -10, 10),
    DENSE_ANVIL("dense-anvil", 11, -8, 10),
    AGGREGATE_INTAKE("aggregate-intake", 14, 1, 14),
    CALIBRATOR_PHASE("calibrator-phase", 0, -22, 6),
    ALTAR_LENS("altar-lens", 0, 0, 0),
    STABLE_WELL("stable-well", 0, 0, 0),
    NATURAL_WELL("natural-well", 0, 0, 0),
    RUNAWAY_PULSAR("runaway-pulsar", 0, 0, 0),
    STABLE_LENS("stable-lens", 0, 0, 0);

    private final String key;
    private final Vec3Impl localOffset;
    private NBTTagCompound data;

    SingularityPreset(String key, int a, int b, int c) {
        this.key = key;
        this.localOffset = new Vec3Impl(a, b, c);
    }

    public String key() {
        return key;
    }

    static SingularityPreset named(String key) {
        for (SingularityPreset preset : values()) if (preset.key.equals(key)) return preset;
        return null;
    }

    public Vec3Impl offset(ExtendedFacing facing) {
        return facing.getWorldOffset(localOffset);
    }

    public SingularityPreset transferPeer() {
        return this == DENSE_DRIVER ? DENSE_ANVIL : this == DENSE_ANVIL ? DENSE_DRIVER : null;
    }

    public synchronized NBTTagCompound visual() {
        if (data == null) {
            String resource = "/assets/gtsr/singularity/" + key + ".nbt";
            try (InputStream stream = SingularityPreset.class.getResourceAsStream(resource)) {
                if (stream == null) throw new IOException("Missing " + resource);
                data = CompressedStreamTools.readCompressed(stream)
                    .getCompoundTag("gtsrSingularity");
                if (data.getCompoundTag("visual")
                    .getInteger("version") != 4) throw new IOException("Expected v4 visual in " + resource);
            } catch (IOException failure) {
                throw new IllegalStateException("Cannot load the singularity profile " + key, failure);
            }
        }
        return (NBTTagCompound) data.getCompoundTag("visual")
            .copy();
    }
}
