// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.structure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Regression tests for {@link ReviewedStructureClaims#syncController} skipping {@code MTECriticalMachine} before
 * calling {@code getStructureDefinition()}, and for the water trough role in
 * {@code large-geothermal-steam-boiler-new.json.gz}.
 */
class ReviewedStructureClaimsAndBoilerTest {

    @Test
    void syncControllerFiltersCriticalMachineBeforeGetStructureDefinition() throws Exception {
        String target = "com/miaokatze/gtsr/common/structure/ReviewedStructureClaims.class";
        AtomicInteger step = new AtomicInteger();
        AtomicInteger criticalInstanceOfStep = new AtomicInteger(-1);
        AtomicInteger getStructureDefStep = new AtomicInteger(-1);
        AtomicInteger untrackBetweenStep = new AtomicInteger(-1);

        try (InputStream in = getClass().getClassLoader()
            .getResourceAsStream(target)) {
            assertNotNull(in, "Missing compiled class: " + target);
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM5) {

                @Override
                public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                    if (!"syncController".equals(name)) return null;
                    return new MethodVisitor(Opcodes.ASM5) {

                        @Override
                        public void visitTypeInsn(int opcode, String type) {
                            int idx = step.incrementAndGet();
                            if (opcode == Opcodes.INSTANCEOF
                                && "com/miaokatze/gtsr/common/machine/MTECriticalMachine".equals(type)
                                && criticalInstanceOfStep.get() < 0) {
                                criticalInstanceOfStep.set(idx);
                            }
                        }

                        @Override
                        public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean itf) {
                            int idx = step.incrementAndGet();
                            if ("getStructureDefinition".equals(mName) && getStructureDefStep.get() < 0) {
                                getStructureDefStep.set(idx);
                            }
                            if ("untrack".equals(mName) && criticalInstanceOfStep.get() > 0
                                && getStructureDefStep.get() < 0
                                && untrackBetweenStep.get() < 0) {
                                untrackBetweenStep.set(idx);
                            }
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }

        assertTrue(criticalInstanceOfStep.get() > 0, "syncController must check instanceof MTECriticalMachine");
        assertTrue(
            getStructureDefStep.get() > 0,
            "syncController must invoke getStructureDefinition for reviewed multiblocks");
        assertTrue(
            criticalInstanceOfStep.get() < getStructureDefStep.get(),
            "instanceof MTECriticalMachine must occur strictly before getStructureDefinition()");
        assertTrue(
            untrackBetweenStep.get() > criticalInstanceOfStep.get()
                && untrackBetweenStep.get() < getStructureDefStep.get(),
            "MTECriticalMachine branch must untrack before getStructureDefinition()");
    }

    @Test
    void largeGeothermalSteamBoilerWaterTroughUsesNativeRoleF() throws Exception {
        String resource = "assets/gtsr/structures/reviewed/large-geothermal-steam-boiler-new.json.gz";
        try (InputStream in = getClass().getClassLoader()
            .getResourceAsStream(resource)) {
            assertNotNull(in, "Missing reviewed structure resource: " + resource);
            try (GZIPInputStream gz = new GZIPInputStream(in);
                InputStreamReader reader = new InputStreamReader(gz, StandardCharsets.UTF_8)) {
                JsonObject root = new JsonParser().parse(reader)
                    .getAsJsonObject();
                JsonArray rules = root.getAsJsonArray("rules");
                assertNotNull(rules, "rules array must exist");

                int waterRuleIndex = -1;
                int waterRuleCount = 0;
                for (int i = 0; i < rules.size(); i++) {
                    JsonObject rule = rules.get(i)
                        .getAsJsonObject();
                    if (!rule.has("block") || rule.get("block")
                        .isJsonNull()) continue;
                    JsonObject block = rule.getAsJsonObject("block");
                    if ("minecraft:water".equals(
                        block.get("registry")
                            .getAsString())
                        && block.get("meta")
                            .getAsInt() == 0) {
                        assertEquals(
                            "native:F",
                            rule.get("role")
                                .getAsString(),
                            "Water trough rule must map to native:F");
                        waterRuleIndex = i;
                        waterRuleCount++;
                    }
                }
                assertEquals(1, waterRuleCount, "Expected exactly one minecraft:water@0 rule");

                int waterBlocks = 0;
                for (JsonElement pieceEl : root.getAsJsonArray("pieces")) {
                    for (JsonElement runEl : pieceEl.getAsJsonObject()
                        .getAsJsonArray("runs")) {
                        JsonArray run = runEl.getAsJsonArray();
                        if (run.get(2)
                            .getAsInt() == waterRuleIndex) {
                            waterBlocks += run.get(1)
                                .getAsInt();
                        }
                    }
                }
                assertEquals(18, waterBlocks, "Expected 18 water trough blocks in large geothermal steam boiler");
            }
        }
    }
}
