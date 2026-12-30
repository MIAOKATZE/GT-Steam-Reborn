// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.client.render;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;

import com.gtnewhorizon.gtnhlib.client.renderer.vao.IVertexArrayObject;
import com.gtnewhorizon.gtnhlib.client.renderer.vbo.IVertexBuffer;
import com.miaokatze.miaokatzecore.client.miaomodel.MiaoStructureAnimation;
import com.miaokatze.miaokatzecore.client.miaomodel.StructureMesh;

/** Driver-level sharing, failure and release contracts; no OpenGL context required. */
public final class ClientMeshContracts {

    private static final class Vao implements IVertexArrayObject {

        int draws, deletes, binds, unbinds;
        boolean failDraw, failDelete;

        public void bind() {
            binds++;
        }

        public void unbind() {
            unbinds++;
        }

        public void draw() {
            check(deletes == 0, "a released VAO is never submitted");
            draws++;
            if (failDraw) throw new IllegalStateException("draw failed");
        }

        public void draw(int first, int count) {
            draw();
        }

        public void draw(int mode, int first, int count) {
            draw();
        }

        public void delete() {
            check(++deletes == 1, "VAO deleted exactly once");
            if (failDelete) throw new IllegalStateException("delete failed");
        }

        public IVertexBuffer getVBO() {
            return null;
        }
    }

    private static StructureMesh mesh(Vao vao) {
        try {
            var constructor = StructureMesh.class.getDeclaredConstructor(IVertexArrayObject.class);
            constructor.setAccessible(true);
            return constructor.newInstance(vao);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    public static void main(String[] args) {
        var cache = new MiaoStructureAnimation.Models<String, StructureMesh>(2, StructureMesh::close);
        Vao vao = new Vao();
        var first = cache.acquire("model:material:pass", () -> mesh(vao));
        var second = cache
            .acquire("model:material:pass", () -> { throw new AssertionError("same model was uploaded twice"); });
        check(cache.contains("model:material:pass"), "shared model is indexed by local identity");
        first.resource()
            .draw();
        second.resource()
            .draw();
        first.close();
        first.close();
        check(vao.deletes == 0, "retiring one scene retains another scene's shared mesh");
        second.resource()
            .draw();
        second.close();
        check(vao.deletes == 0 && cache.contains("model:material:pass"), "idle models stay warm within capacity");
        cache.clear();
        check(vao.deletes == 1 && !cache.contains("model:material:pass"), "reload releases the idle model once");

        Vao old = new Vao(), replacement = new Vao();
        var stale = cache.acquire("reload", () -> mesh(old));
        cache.clear();
        var current = cache.acquire("reload", () -> mesh(replacement));
        check(!stale.valid() && old.deletes == 1, "atlas reload invalidates live leases");
        stale.close();
        current.resource()
            .draw();
        check(old.draws == 0 && replacement.deletes == 0, "old generation cannot draw or delete replacement");
        current.close();

        try {
            cache.acquire("failed", () -> { throw new IllegalArgumentException("upload"); });
            throw new AssertionError("failed allocation published");
        } catch (IllegalArgumentException expected) {
            check(!cache.contains("failed"), "failed capture never enters the shared index");
        }
        Vao broken = new Vao();
        broken.failDraw = true;
        StructureMesh mesh = mesh(broken);
        try {
            mesh.draw();
            throw new AssertionError("draw failure swallowed");
        } catch (IllegalStateException expected) {
            check(broken.binds == broken.unbinds, "failed draw restores VAO binding");
        }
        mesh.close();
        Vao failedDelete = new Vao(), other = new Vao();
        failedDelete.failDelete = true;
        cache.getOrLoad("a", key -> mesh(failedDelete));
        cache.getOrLoad("b", key -> mesh(other));
        check(replacement.deletes == 1, "idle entries evicted when full");
        try {
            cache.clear();
            throw new AssertionError("delete failure swallowed");
        } catch (IllegalStateException expected) {
            check(
                other.deletes == 1 && !cache.contains("a") && !cache.contains("b"),
                "cleanup removes ownership then attempts every buffer");
        }
        cache.clear();
        System.out.println("PASS shared VBO contracts: " + checks());
    }
}
