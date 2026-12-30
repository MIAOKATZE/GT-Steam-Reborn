// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

public class OathguardRigTest {

    private JsonObject override;

    private InputStream open(String path) throws IOException {
        if (override != null && path.endsWith("rig_animation.json")) return new ByteArrayInputStream(
            override.toString()
                .getBytes(StandardCharsets.UTF_8));
        InputStream input = getClass().getResourceAsStream("/assets/gtsr/" + path);
        if (input == null) throw new FileNotFoundException(path);
        return input;
    }

    @Test
    public void lampsKeepMeshOrderAndCornerShading() throws IOException {
        RigAsset guard = new RigAsset("gtsr", "dr-09", path -> open(path.getResourcePath()));
        assertTrue(guard.hasCornerShading());
        ArrayList<String> order = new ArrayList<>();
        int scopes = 0;
        for (String[] run : guard.guardRuns) {
            boolean glow = guard.isEmissive(run[0]);
            if (glow) scopes++;
            for (String group : run) {
                assertEquals(glow, guard.isEmissive(group));
                order.add(group);
            }
        }
        assertEquals(2, scopes);
        try (InputStream input = open("liminal/dr-09/models/dr-09.rigmesh")) {
            assertEquals(
                new ArrayList<>(
                    RigMeshData.readCompiled(input)
                        .groups()
                        .keySet()),
                order);
        }
    }

    @Test
    public void reloadRebuildsRunsAndRespectsResourcePackMaterials() {
        RigAsset.Opener resources = path -> open(path.getResourcePath());
        RigRepository repository = new RigRepository(code -> new RigAsset("gtsr", code, resources));
        RigAsset original = repository.get("dr-09");
        assertNotNull(original.guardRuns);
        override = original.rig;
        override.add("emissive_groups", new JsonArray());
        repository.onResourceManagerReload(null);
        RigAsset unlit = repository.get("dr-09");
        assertNotSame(original, unlit);
        assertEquals(1, unlit.guardRuns.length);
        override.getAsJsonArray("groups")
            .get(1)
            .getAsJsonObject()
            .addProperty("translucent", true);
        repository.onResourceManagerReload(null);
        assertNull(repository.get("dr-09").guardRuns);
        override = unlit.rig;
        override.remove("emissive_levels");
        repository.onResourceManagerReload(null);
        assertNull(repository.get("dr-09").guardRuns);
        override = null;
        repository.onResourceManagerReload(null);
        assertEquals(original.guardRuns.length, repository.get("dr-09").guardRuns.length);
    }
}
