// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.structure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

class ReviewedBoilerTest {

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
