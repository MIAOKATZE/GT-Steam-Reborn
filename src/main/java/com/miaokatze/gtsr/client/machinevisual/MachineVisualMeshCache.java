// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.client.machinevisual;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import org.joml.Matrix4f;

import com.miaokatze.miaokatzecore.client.miaomodel.StructureMesh;

/** A single takeover protocol for native captures and preauthored triangle groups. */
final class MachineVisualMeshCache {

    enum Result {
        HIT,
        BUILT,
        DEFERRED,
        EMPTY
    }

    interface Mesh {

        boolean valid();

        StructureMesh resource();

        void close();
    }

    // MachineVisualDefinition limits each installation to 8 groups and Forge has two terrain passes.
    private final Mesh[][] groups = new Mesh[2][8];
    private final long[][] revisions = new long[2][8];
    final Matrix4f pose = new Matrix4f();

    Mesh get(int pass, int group, long revision) {
        Mesh mesh = groups[pass][group];
        return mesh != null && revisions[pass][group] == revision && mesh.valid() ? mesh : null;
    }

    boolean complete(int group, long revision, int layers) {
        return layers != 0 && ((layers & 1) == 0 || get(0, group, revision) != null)
            && ((layers & 2) == 0 || get(1, group, revision) != null);
    }

    Result prepare(int pass, int group, long revision, boolean shared, BooleanSupplier budget, Supplier<Mesh> capture) {
        if (get(pass, group, revision) != null) return Result.HIT;
        Mesh old = groups[pass][group];
        if (old != null) {
            groups[pass][group] = null;
            old.close();
        }
        if (!shared && !budget.getAsBoolean()) return Result.DEFERRED;
        Mesh next = capture.get();
        if (next == null) return Result.EMPTY;
        groups[pass][group] = next;
        revisions[pass][group] = revision;
        return shared ? Result.HIT : Result.BUILT;
    }

    void invalidate(int group) {
        release(group, group + 1);
    }

    void clear() {
        release(0, groups[0].length);
    }

    private void release(int from, int to) {
        RuntimeException primary = null;
        for (Mesh[] layer : groups) for (int i = from; i < to; i++) {
            Mesh owned = layer[i];
            if (owned == null) continue;
            layer[i] = null;
            try {
                owned.close();
            } catch (RuntimeException failure) {
                if (primary == null) primary = failure;
                else primary.addSuppressed(failure);
            }
        }
        if (primary != null) throw primary;
    }
}
