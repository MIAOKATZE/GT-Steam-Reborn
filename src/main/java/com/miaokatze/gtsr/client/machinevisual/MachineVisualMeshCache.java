// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.
package com.miaokatze.gtsr.client.machinevisual;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.world.IBlockAccess;

import com.miaokatze.gtsr.client.render.ClientMesh;

/** Reuse native GT geometry until its binding, AO setting or sampled local light changes. */
final class MachineVisualMeshCache {

    enum Result {
        HIT,
        BUILT,
        DEFERRED,
        EMPTY
    }

    interface Driver {

        boolean tryBuild();

        Object compile(Runnable commands);

        void draw(Object list);

        void delete(Object list);
    }

    private static final Driver NATIVE = new Driver() {

        public boolean tryBuild() {
            return com.miaokatze.gtsr.client.render.ClientRenderFrame.tryBuild();
        }

        public Object compile(Runnable commands) {
            ClientMesh mesh = ClientMesh.capture(commands);
            return mesh.empty() ? null : mesh;
        }

        public void draw(Object list) {
            ((ClientMesh) list).draw();
        }

        public void delete(Object list) {
            ((ClientMesh) list).close();
        }
    };

    private final Driver driver;
    private final Map<Long, Mesh> groups = new HashMap<>();
    private final int[] dirtyLight = new int[2];
    private int pass, ambientOcclusion = Integer.MIN_VALUE;

    private static final class Mesh {

        final Object list;
        final long revision;
        final MachineVisualRenderAccess light;
        boolean relight;

        Mesh(Object list, long revision, MachineVisualRenderAccess light) {
            this.list = list;
            this.revision = revision;
            this.light = light;
        }
    }

    MachineVisualMeshCache() {
        this(NATIVE);
    }

    MachineVisualMeshCache(Driver driver) {
        this.driver = driver;
    }

    void begin(int nextPass, int nextAmbientOcclusion) {
        if (ambientOcclusion != nextAmbientOcclusion) clear();
        pass = nextPass;
        ambientOcclusion = nextAmbientOcclusion;
    }

    private static long key(int pass, int group) {
        return ((long) pass << 32) | (group & 0xffffffffL);
    }

    boolean ready(int layer, int group, long revision) {
        Mesh mesh = groups.get(key(layer, group));
        return mesh != null && mesh.revision == revision;
    }

    boolean complete(int group, long revision, int layers, int ao) {
        return ambientOcclusion == ao && layers != 0
            && ((layers & 1) == 0 || ready(0, group, revision))
            && ((layers & 2) == 0 || ready(1, group, revision));
    }

    void lightChanged(int bit) {
        dirtyLight[0] |= bit;
        dirtyLight[1] |= bit;
    }

    boolean needsCapture(int group, long revision) {
        Mesh mesh = groups.get(key(pass, group));
        return mesh == null || mesh.revision != revision || mesh.relight || (dirtyLight[pass] & 1 << group) != 0;
    }

    Result prepare(int group, long revision, IBlockAccess world, Consumer<MachineVisualRenderAccess> commands) {
        long key = key(pass, group);
        Mesh mesh = groups.get(key);
        int bit = 1 << group;
        if (mesh != null && mesh.revision != revision) {
            groups.remove(key);
            driver.delete(mesh.list);
            mesh = null;
        }
        if (mesh != null && (dirtyLight[pass] & bit) != 0) mesh.relight = mesh.light.changed(world);
        dirtyLight[pass] &= ~bit;
        if (mesh != null && !mesh.relight) return Result.HIT;
        // A light-only refresh may be deferred without dropping the last usable geometry.
        if (!driver.tryBuild()) return Result.DEFERRED;
        MachineVisualRenderAccess light = new MachineVisualRenderAccess();
        light.begin(world);
        Object list;
        try {
            list = driver.compile(() -> commands.accept(light));
        } finally {
            light.end();
        }
        if (list == null) return Result.EMPTY;
        groups.put(key, new Mesh(list, revision, light));
        if (mesh != null) driver.delete(mesh.list);
        return Result.BUILT;
    }

    boolean replay(int group, long revision) {
        Mesh mesh = groups.get(key(pass, group));
        if (mesh == null || mesh.revision != revision) return false;
        driver.draw(mesh.list);
        return true;
    }

    void invalidate(int group) {
        java.util.List<Object> owned = new java.util.ArrayList<>();
        java.util.Iterator<Map.Entry<Long, Mesh>> iterator = groups.entrySet()
            .iterator();
        while (iterator.hasNext()) {
            Map.Entry<Long, Mesh> item = iterator.next();
            if ((int) (long) item.getKey() != group) continue;
            Object list = item.getValue().list;
            iterator.remove();
            owned.add(list);
        }
        RuntimeException primary = null;
        for (Object list : owned) try {
            driver.delete(list);
        } catch (RuntimeException failure) {
            if (primary == null) primary = failure;
            else primary.addSuppressed(failure);
        }
        if (primary != null) throw primary;
    }

    void clear() {
        // Remove ownership before deletion: a failed driver deletion must never replay a stale list.
        Mesh[] owned = groups.values()
            .toArray(new Mesh[0]);
        groups.clear();
        RuntimeException primary = null;
        for (Mesh mesh : owned) try {
            driver.delete(mesh.list);
        } catch (RuntimeException failure) {
            if (primary == null) primary = failure;
            else primary.addSuppressed(failure);
        }
        if (primary != null) throw primary;
    }
}
