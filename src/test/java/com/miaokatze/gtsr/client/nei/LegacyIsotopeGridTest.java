// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.nei;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

class LegacyIsotopeGridTest {

    @Test
    void everyOverflowRecipeFitsBeforeTheProgressBarAndFluidInputs() throws Exception {
        int checked = 0;
        try (var reader = new InputStreamReader(
            getClass().getResourceAsStream("/assets/gtsr/isotope/recipes.json"),
            StandardCharsets.UTF_8)) {
            for (JsonElement entry : new JsonParser().parse(reader)
                .getAsJsonArray()) {
                var recipe = entry.getAsJsonObject();
                String map = recipe.get("map")
                    .getAsString();
                boolean nano = map.equals("nanoForgeRecipes");
                if (!nano && !map.equals("alloyBlastSmelterRecipes") && !map.equals("mixerNonCellRecipes")) continue;
                int items = 0, fluids = 0;
                for (JsonElement part : recipe.getAsJsonArray("inputs")) {
                    var input = part.getAsJsonObject();
                    if (input.has("fluid") && input.get("fluid")
                        .getAsBoolean()) fluids++;
                    else items++;
                }
                if (items <= (nano ? 6 : 9)) continue;
                int limit = nano ? 2 * LegacyIsotopeGrid.COLUMNS : LegacyIsotopeGrid.firstFluidSlot(fluids);
                assertTrue(
                    items <= limit,
                    recipe.get("id")
                        .getAsString());
                assertTrue(nano ? fluids <= 3 : limit + fluids == 16);
                checked++;
            }
        }
        assertTrue(LegacyIsotopeGrid.COLUMNS * LegacyIsotopeGrid.SLOT <= 73);
        assertEquals(10, checked);
    }
}
