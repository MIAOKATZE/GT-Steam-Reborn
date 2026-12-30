// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
package com.miaokatze.gtsr.client.tooltip;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.google.common.collect.ImmutableSet;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends;
import com.miaokatze.gtsr.common.critical.CriticalStellarPolicy;
import com.miaokatze.gtsr.common.critical.CriticalTooltips;
import com.miaokatze.miaokatzecore.api.tooltip.component.NativeTooltipBlocks;
import com.miaokatze.miaokatzecore.api.tooltip.component.NativeTooltipPage;
import com.miaokatze.miaokatzecore.api.tooltip.component.TooltipChart;
import com.miaokatze.miaokatzecore.api.tooltip.component.TooltipInput;

/** Exercises the shipped catalog, the production curve builder, Core block constructors and conservative ownership. */
public final class ReviewedTooltipCatalogContract {

    private static final Pattern CJK_CHARACTER = Pattern
        .compile("[\\u3000-\\u303f\\u3040-\\u30ff\\u3400-\\u4dbf\\u4e00-\\u9fff\\uf900-\\ufaff\\uff00-\\uffef]");

    private static final Set<String> STEAM_UPDATE_MACHINES = ImmutableSet.of(
        "LargeSteamFurnace",
        "LargeCokeOven",
        "AirCompressor",
        "AtmosphericCentrifuge",
        "SteamFluidDrill",
        "CrustSteamBorer",
        "VeinSteamPyrolyzer",
        "LargeGeothermalSteamBoiler",
        "HeavySteamTurbine",
        "SteamHubArray",
        "WaterHubArray",
        "OreIntegrationCenter",
        "KineticProcessingArray",
        "HighPressureSteamHatch",
        "HighPressureFluidCoolingHatch",
        "PressureSteamHatch",
        "AluminiumHubStorageUnit",
        "StainlessSteelHubStorageUnit",
        "TitaniumHubStorageUnit");

    public static void main(String[] args) throws Exception {
        Set<String> ids = new HashSet<>(), owners = new HashSet<>(), state = new HashSet<>();
        Map<String, JsonObject> zhItems = new HashMap<>();
        Set<Integer> centerPackMetas = new HashSet<>();
        int machines = 0, routes = 0, curves = 0, matrices = 0;
        try (var reader = new InputStreamReader(
            ReviewedTooltipCatalogContract.class.getResourceAsStream("/assets/gtsr/tooltip/zh_CN.json"),
            StandardCharsets.UTF_8)) {
            for (JsonElement raw : new JsonParser().parse(reader)
                .getAsJsonObject()
                .getAsJsonArray("items")) {
                JsonObject item = raw.getAsJsonObject(), owner = item.getAsJsonObject("owner");
                String id = item.get("id")
                    .getAsString();
                check(ids.add(id) && owners.add(owner.toString()), "Duplicate binding: " + id);
                zhItems.put(id, item);
                if (owner.has("machine")) {
                    check(
                        GTSRItemList.valueOf(
                            owner.get("machine")
                                .getAsString())
                            .name()
                            .equals(id.substring(8)),
                        id);
                    machines++;
                } else {
                    check(
                        owner.get("item")
                            .getAsString()
                            .startsWith("gtsr:"),
                        id);
                    check(owner.has("meta") || id.startsWith("ammo.") || id.equals("item.SpacetimeAnchorBeacon"), id);
                    if (id.startsWith("centerPack.")) {
                        check(
                            owner.get("item")
                                .getAsString()
                                .equals("gtsr:ore_integration_module"),
                            id);
                        check(
                            centerPackMetas.add(
                                owner.get("meta")
                                    .getAsInt()),
                            id);
                    }
                }
                JsonObject tiers = item.getAsJsonObject("tiers");
                boolean route = tiers.getAsJsonArray("common")
                    .get(0)
                    .toString()
                    .contains("[item:gtsr:HubTerminal@0|");
                verifyIsotopePage(id, tiers, route);
                if (id.equals("machine.SpacetimeCalibration")) check(route, id + " mode and output terminal");
                verifyCriticalPage(id, tiers, route);
                for (var tier : tiers.entrySet()) {
                    NativeTooltipPage page = NativeTooltipPage.forItem(null);
                    boolean terminal = false;
                    int slot = 0;
                    for (JsonElement e : tier.getValue()
                        .getAsJsonArray()) {
                        JsonObject b = e.getAsJsonObject();
                        String type = b.get("type")
                            .getAsString();
                        if (b.has("text")) {
                            String s = b.get("text")
                                .getAsString();
                            if (s.contains("[item:gtsr:HubTerminal@0|") && slot == 0) terminal = true;
                            String plain = TooltipInput.of(s)
                                .plain();
                            check(
                                !plain.contains("[item:") && !plain.contains("[fluid:") && !plain.contains("[right:"),
                                id);
                        }
                        if ("curve".equals(type)) {
                            TooltipChart c = GTSRReviewedCurve.chart(b);
                            if (id.equals("machine.TcdsController")) {
                                check(c.value(0, c.probeIndex) == 500 && c.x(c.probeIndex) == 1000, id);
                                for (int j = 0; j < c.points(); j++) {
                                    double x = c.x(j);
                                    double expected = x < 500 ? x : x <= 1000 ? 500 : 500 * Math.pow(x / 1000, .5693);
                                    check(Math.abs(c.value(0, j) - expected) < .0000001, id + " TCDS knee");
                                }
                            } else if (id.equals("machine.SteamSingularityEntangler") && c.legends.size() == 3) {
                                check(
                                    c.x(c.probeIndex) == 200000
                                        && c.readouts.equals(Arrays.asList("0.625", "1.25", "2.5")),
                                    id);
                            } else
                                if (id.equals("machine.CriticalSingularityCompressor") && c.legends.contains("致密超临界")) {
                                    check(
                                        c.x(c.probeIndex) == 5000 && c.readouts.equals(Arrays.asList("2.5", "1.25")),
                                        id);
                                }
                            page.block(c);
                            curves++;
                        } else if ("dynamic".equals(type)) {
                            check(
                                Arrays
                                    .asList(
                                        "solar.warning",
                                        "solar.curve",
                                        "solar.heat",
                                        "solar.example",
                                        "solar.pulse",
                                        "turbine.effects",
                                        "turbine.fuels",
                                        "turbine.chart",
                                        "weapon.stats",
                                        "credit")
                                    .contains(
                                        b.get("binding")
                                            .getAsString()),
                                id);
                        } else if (Arrays.asList("profiles", "anchor", "binding", "charge", "damage", "ammo")
                            .contains(type)) {
                                state.add(type);
                            } else {
                                check(NativeTooltipBlocks.append(page, b), id + " unknown block " + type);
                                if ("heat".equals(type)) matrices++;
                            }
                        slot++;
                    }
                    check(terminal == route, id + " terminal route missing or moved in " + tier.getKey());
                }
                if (route) routes++;
            }
        }
        check(
            ids.size() == 233 && machines == 79 && routes == 35 && curves == 32 && matrices == 2 && state.size() == 6,
            "Coverage: " + ids.size() + "/" + machines + "/" + routes + "/" + curves + "/" + matrices + "/" + state);
        check(
            ids.contains("machine.OreIntegrationCenter") && centerPackMetas.size() == 54
                && java.util.stream.IntStream.range(0, 54)
                    .allMatch(centerPackMetas::contains),
            "Center registration coverage");
        check(
            ids.containsAll(
                Arrays.asList(
                    "machine.SingularityNeutronSource",
                    "machine.SingularityProtonSource",
                    "machine.DecayWarehouse")),
            "Missing isotope terminal page");
        verifySteamUpdatePages("zh_CN");
        verifySteamUpdatePages("en_US");
        verifyFullEnglishCatalogParity(zhItems);
        check(
            ids.contains("machine.SteamSingularityEntangler") && ids.contains("machine.CriticalSingularityCompressor"),
            "Missing entanglement machine component page");
        var stack = new net.minecraft.item.ItemStack(new net.minecraft.item.Item());
        check(
            GTSRReviewedState.binding(stack, null) == null && !stack.hasTagCompound(),
            "unbound cache must not create tags");
        var tag = new net.minecraft.nbt.NBTTagCompound();
        var hub = new net.minecraft.nbt.NBTTagCompound();
        hub.setInteger("x", -74);
        hub.setInteger("y", 19);
        hub.setInteger("z", 231);
        hub.setString("type", "fixture-hub");
        tag.setTag("gtsr.hubPos", hub);
        stack.setTagCompound(tag);
        for (boolean serializedOutput : new boolean[] { false, true }) {
            hub.setBoolean("output", serializedOutput);
            var before = tag.copy();
            String label = GTSRReviewedState.binding(stack, null);
            check(
                label.contains("fixture-hub @ -74, 19, 231") && label.contains(
                    net.minecraft.util.StatCollector
                        .translateToLocal(serializedOutput ? "gtsr.binding.debug_input" : "gtsr.binding.debug_output")),
                "reversed NBT direction");
            check(before.equals(tag), "hover mutated a binding");
        }
        System.out.println(
            "PASS 233 reviewed registrations, 54 center module metas, bilingual steam pages and entangler registration");
    }

    private static void verifyCriticalPage(String id, JsonObject tiers, boolean route)
        throws ReflectiveOperationException {
        if (!Arrays
            .asList(
                "machine.CriticalLoom",
                "machine.CriticalSolar",
                "machine.CriticalTurbine",
                "machine.CriticalSun",
                "machine.CriticalBattery")
            .contains(id)) return;
        check(route && tierKeys(tiers).equals(ImmutableSet.of("common", "detail", "quick")), id + " terminal pages");
        boolean fusion = id.equals("machine.CriticalSun");
        if (!fusion && !id.equals("machine.CriticalBattery")) return;
        for (var tier : tiers.entrySet()) {
            int curves = 0, examples = 0;
            for (JsonElement block : tier.getValue()
                .getAsJsonArray()) {
                JsonObject b = block.getAsJsonObject();
                String type = b.get("type")
                    .getAsString();
                if (!fusion && "table".equals(type)) {
                    for (JsonElement entry : b.getAsJsonArray("rows")) {
                        var row = entry.getAsJsonArray();
                        int benzene = row.get(0)
                            .getAsInt();
                        CriticalChemicalBlends.Result result = CriticalTooltips.blendExample(benzene);
                        check(benzene == 5 - examples++, "Blend example order");
                        check(
                            row.get(1)
                                .getAsString()
                                .equals(String.format(Locale.ROOT, "%.1f%%", 100 * result.dev))
                                && row.get(2)
                                    .getAsString()
                                    .equals(String.format(Locale.ROOT, "%.1f%%", 100 * result.promoterDev))
                                && row.get(3)
                                    .getAsString()
                                    .contains(String.format(Locale.ROOT, "%.1f×", result.score)),
                            "Blend example for " + benzene + " parts benzene");
                    }
                }
                if (!"curve".equals(type)) continue;
                TooltipChart chart = GTSRReviewedCurve.chart(b);
                if (fusion) {
                    check(
                        chart.x(chart.probeIndex) == 8192 && chart.value(0, chart.probeIndex) == 25
                            && "25%".equals(chart.readouts.get(0)),
                        "Fusion midpoint");
                    check(chart.x(chart.points() - 1) == CriticalStellarPolicy.MAX_PARALLEL, "Fusion limit");
                    for (int j = 0; j < chart.points(); j++) {
                        check(chart.value(0, j) == 100 * CriticalStellarPolicy.saving(chart.x(j)), "Fusion savings");
                    }
                } else {
                    CriticalChemicalBlends.Result a = CriticalTooltips.blendExample(5);
                    check(Arrays.equals(a.ratio, new int[] { 10, 3, 12, 5, 13, 3 }), "Per-additive rounding");
                    check(
                        b.get("variant")
                            .getAsInt() == curves,
                        "Blend tabs");
                    if (curves == 0) {
                        check(chart.points() == a.values.length, "Oxidation samples");
                        for (int j = 0; j < chart.points(); j++) {
                            check(
                                chart.x(j) == j * 2.5 && chart.value(0, j) == a.values[j]
                                    && chart.value(1, j) == a.target[j],
                                "Oxidation sample " + j);
                        }
                    } else verifyPromoter(chart, a);
                }
                curves++;
            }
            check(curves == ("quick".equals(tier.getKey()) ? 0 : fusion ? 1 : 2), id + " curve count");
            check(examples == (!fusion && "detail".equals(tier.getKey()) ? 4 : 0), id + " blend table");
        }
    }

    private static void verifyPromoter(TooltipChart chart, CriticalChemicalBlends.Result blend)
        throws ReflectiveOperationException {
        double[][] xs = { blend.promoterX, blend.idealPromoterX };
        double[][] ys = { blend.promoter, blend.idealPromoter };
        check(chart.xMax == 100 && chart.yMax == 100, "Promoter axes");
        int[] colors = { 0xff51c2c4, 0xffefb74d };
        if (chart.legends.size() == 2) {
            check(chart.probeIndex == -1 && chart.colors.equals(Arrays.asList(colors[0], colors[1])), "XY colors");
            var x = TooltipChart.class.getMethod("x", int.class, int.class);
            for (int row = 0; row < 2; row++) {
                for (int j = 0; j < xs[row].length; j++) {
                    check(
                        (double) x.invoke(chart, row, j) == xs[row][j] && chart.value(row, j) == ys[row][j],
                        "Promoter path " + row + " vertex " + j);
                }
            }
            // Also check the older Core representation on a modern development classpath.
            chart = GTSRReviewedCurve
                .legacyPromoter(chart.title, chart.xAxis, chart.yAxis, chart.legends, colors, xs, ys);
        }
        check(new HashSet<>(chart.legends).size() == 4, "Four identifiable arc readings");
        for (int i = 0; i < 4; i++) {
            String label = chart.legends.get(i);
            check(label.length() > 1 && label.endsWith(i % 2 == 0 ? "↑" : "↓"), "Arc identity and direction");
            check(
                chart.readouts.get(i)
                    .equals(String.format(Locale.ROOT, "%.1f", chart.value(i, chart.probeIndex))),
                "Promoter probe " + i);
        }
        check(chart.colors.equals(Arrays.asList(colors[0], colors[0], colors[1], colors[1])), "Paired arc colors");
        for (int row = 0; row < 2; row++) {
            int end = xs[row].length - 1, mid = end / 2, vertices = 0;
            check(xs[row][0] == xs[row][end] && ys[row][0] == ys[row][end], "Closed promoter ellipse");
            check(ys[row][0] > ys[row][mid] && xs[row][0] > xs[row][mid], "Promoter rises to the right");
            for (int i = 0; i < chart.points(); i++) {
                double x = chart.x(i), upper = chart.value(2 * row, i), lower = chart.value(2 * row + 1, i);
                if (x < xs[row][mid] || x > xs[row][0]) {
                    check(Double.isNaN(upper) && Double.isNaN(lower), "No extensions beyond the ellipse");
                    continue;
                }
                boolean tip = x == xs[row][mid] || x == xs[row][0];
                check(lower > 0 && upper < 100 && (tip ? upper == lower : upper > lower), "Joined, floating arcs");
                int j = mid - vertices;
                if (x == xs[row][j]) {
                    check(upper == ys[row][j] && lower == ys[row][end - j], "Promoter arc " + row + " vertex " + j);
                    vertices++;
                }
            }
            check(vertices == mid + 1, "Both arcs retain the original vertices");
        }
    }

    private static void verifyIsotopePage(String id, JsonObject tiers, boolean route) {
        boolean proton = id.equals("machine.SingularityProtonSource");
        if (!proton && !id.equals("machine.SingularityNeutronSource")) {
            if (id.equals("machine.DecayWarehouse")) check(route, id + " stock terminal");
            return;
        }
        check(route, id + " energy terminal");
        String prefix = proton ? "proton" : "activation";
        for (String tier : Arrays.asList("common", "detail")) {
            Set<String> models = new HashSet<>();
            for (JsonElement block : tiers.getAsJsonArray(tier)) {
                JsonObject b = block.getAsJsonObject();
                if (!"curve".equals(
                    b.get("type")
                        .getAsString()))
                    continue;
                check(
                    b.get("xMin")
                        .getAsInt() == (proton ? 2 : 30)
                        && b.get("xMax")
                            .getAsInt() == (proton ? 300 : 600),
                    id + " energy range");
                check(
                    models.add(
                        b.getAsJsonArray("series")
                            .get(0)
                            .getAsJsonObject()
                            .get("model")
                            .getAsString()),
                    id + " duplicate curve");
            }
            check(
                models.equals(new HashSet<>(Arrays.asList(prefix + "Factor", prefix + "Lane", prefix + "Full"))),
                id + " " + tier + " beam curves");
        }
    }

    private static void verifySteamUpdatePages(String locale) throws Exception {
        Set<String> verified = new HashSet<>();
        try (var reader = new InputStreamReader(
            ReviewedTooltipCatalogContract.class.getResourceAsStream("/assets/gtsr/tooltip/" + locale + ".json"),
            StandardCharsets.UTF_8)) {
            for (JsonElement entry : new JsonParser().parse(reader)
                .getAsJsonObject()
                .getAsJsonArray("items")) {
                JsonObject item = entry.getAsJsonObject(), owner = item.getAsJsonObject("owner");
                if (!owner.has("machine")) continue;
                String name = owner.get("machine")
                    .getAsString();
                if (!STEAM_UPDATE_MACHINES.contains(name)) continue;
                check(verified.add(name), locale + " duplicate " + name);
                JsonObject tiers = item.getAsJsonObject("tiers");
                check(tiers.has("common"), locale + " missing common " + name);
                for (var tier : tiers.entrySet()) {
                    NativeTooltipPage page = NativeTooltipPage.forItem(null);
                    for (JsonElement block : tier.getValue()
                        .getAsJsonArray()) {
                        JsonObject value = block.getAsJsonObject();
                        if ("curve".equals(
                            value.get("type")
                                .getAsString()))
                            GTSRReviewedCurve.chart(value);
                        else check(NativeTooltipBlocks.append(page, value), locale + " invalid steam block " + name);
                    }
                }
                if ("SteamFluidDrill".equals(name)) {
                    String drill = tiers.toString();
                    check(
                        drill.contains(locale.equals("zh_CN") ? "每轮 5 tick" : "5 ticks per cycle")
                            && !drill.contains("16 倍")
                            && !drill.contains("16×"),
                        locale + " drill speed is specific to superheated steam");
                }
                if (!"OreIntegrationCenter".equals(name)) continue;
                check(
                    tiers.entrySet()
                        .size() == 3
                        && tiers.getAsJsonArray("quick")
                            .size() == 5
                        && tiers.getAsJsonArray("common")
                            .size() <= 13
                        && tiers.getAsJsonArray("detail")
                            .size() >= 20
                        && tiers.getAsJsonArray("detail")
                            .size() <= 24,
                    locale + " center tier lengths");
                String center = tiers.toString()
                    .toLowerCase(java.util.Locale.ROOT);
                check(
                    !center.contains("\u5b50\u4fe1\u9053") && !center.contains("subchannel")
                        && !center.contains("\u5f00\u6279")
                        && !center.contains("蒸馏水")
                        && !center.contains("distilled water"),
                    locale + " center contains retired or structure-only wording");
                check(
                    center.contains("§6") && center.contains("§b") && center.contains("§d"),
                    locale + " center grades, fuel and costs have visual cues");
                check(
                    center.contains("20%") && center.contains("50%")
                        && !center.contains("×16")
                        && !center.contains("耗汽减半"),
                    locale + " center uses its own steam speed and density discount");
            }
        }
        check(verified.equals(STEAM_UPDATE_MACHINES), locale + " incomplete steam update coverage " + verified);
    }

    private static void verifyFullEnglishCatalogParity(Map<String, JsonObject> zhItems) throws Exception {
        Set<String> zhIds = zhItems.keySet();
        Set<String> enIds = new HashSet<>(), enOwners = new HashSet<>();
        int enCurves = 0, enMatrices = 0;
        try (var reader = new InputStreamReader(
            ReviewedTooltipCatalogContract.class.getResourceAsStream("/assets/gtsr/tooltip/en_US.json"),
            StandardCharsets.UTF_8)) {
            for (JsonElement raw : new JsonParser().parse(reader)
                .getAsJsonObject()
                .getAsJsonArray("items")) {
                JsonObject item = raw.getAsJsonObject(), owner = item.getAsJsonObject("owner");
                String id = item.get("id")
                    .getAsString();
                check(enIds.add(id) && enOwners.add(owner.toString()), "en_US duplicate binding: " + id);
                JsonObject zhItem = zhItems.get(id);
                check(zhItem != null, "en_US extra id not in zh_CN: " + id);
                check(owner.equals(zhItem.getAsJsonObject("owner")), "en_US owner mismatch for " + id);
                JsonObject tiers = item.getAsJsonObject("tiers");
                JsonObject zhTiers = zhItem.getAsJsonObject("tiers");
                if (id.equals("machine.SteamSingularityEntangler")
                    || id.equals("machine.CriticalSingularityCompressor")) {
                    check(owner.has("machine"), id + " must bind to a registered controller");
                    verifyEntanglementTiers("zh_CN " + id, zhTiers);
                    verifyEntanglementTiers("en_US " + id, tiers);
                }
                Set<String> enTierKeys = tierKeys(tiers);
                Set<String> zhTierKeys = tierKeys(zhTiers);
                check(
                    enTierKeys.equals(zhTierKeys),
                    "en_US tier key mismatch for " + id + ": en=" + enTierKeys + " zh=" + zhTierKeys);
                assertNoCjkText(id, tiers);
                boolean route = tiers.getAsJsonArray("common")
                    .get(0)
                    .toString()
                    .contains("[item:gtsr:HubTerminal@0|");
                verifyIsotopePage(id, tiers, route);
                if (id.equals("machine.SpacetimeCalibration")) check(route, id + " mode and output terminal");
                verifyCriticalPage(id, tiers, route);
                for (var tier : tiers.entrySet()) {
                    NativeTooltipPage page = NativeTooltipPage.forItem(null);
                    boolean terminal = false;
                    int slot = 0;
                    int tierCurves = 0;
                    int tierMatrices = 0;
                    for (JsonElement e : tier.getValue()
                        .getAsJsonArray()) {
                        JsonObject b = e.getAsJsonObject();
                        String type = b.get("type")
                            .getAsString();
                        if (b.has("text")) {
                            String s = b.get("text")
                                .getAsString();
                            if (s.contains("[item:gtsr:HubTerminal@0|") && slot == 0) terminal = true;
                            String plain = TooltipInput.of(s)
                                .plain();
                            check(
                                !plain.contains("[item:") && !plain.contains("[fluid:") && !plain.contains("[right:"),
                                "en_US malformed tag in " + id);
                        }
                        if ("curve".equals(type)) {
                            page.block(GTSRReviewedCurve.chart(b));
                            tierCurves++;
                            enCurves++;
                        } else if ("dynamic".equals(type)) {
                            check(
                                Arrays
                                    .asList(
                                        "solar.warning",
                                        "solar.curve",
                                        "solar.heat",
                                        "solar.example",
                                        "solar.pulse",
                                        "turbine.effects",
                                        "turbine.fuels",
                                        "turbine.chart",
                                        "weapon.stats",
                                        "credit")
                                    .contains(
                                        b.get("binding")
                                            .getAsString()),
                                "en_US unknown dynamic binding in " + id);
                        } else if (!Arrays.asList("profiles", "anchor", "binding", "charge", "damage", "ammo")
                            .contains(type)) {
                                check(NativeTooltipBlocks.append(page, b), "en_US unknown block " + type + " in " + id);
                                if ("heat".equals(type)) {
                                    tierMatrices++;
                                    enMatrices++;
                                }
                            }
                        slot++;
                    }
                    int zhTierCurves = 0, zhTierMatrices = 0;
                    for (JsonElement ze : zhTiers.getAsJsonArray(tier.getKey())) {
                        String zt = ze.getAsJsonObject()
                            .get("type")
                            .getAsString();
                        if ("curve".equals(zt)) zhTierCurves++;
                        else if ("heat".equals(zt)) zhTierMatrices++;
                    }
                    check(
                        tierCurves == zhTierCurves,
                        "en_US curve count mismatch for " + id
                            + "."
                            + tier.getKey()
                            + ": en="
                            + tierCurves
                            + " zh="
                            + zhTierCurves);
                    check(
                        tierMatrices == zhTierMatrices,
                        "en_US heat matrix count mismatch for " + id
                            + "."
                            + tier.getKey()
                            + ": en="
                            + tierMatrices
                            + " zh="
                            + zhTierMatrices);
                    check(terminal == route, "en_US terminal route missing or moved in " + id + " " + tier.getKey());
                }
            }
        }
        Set<String> missingInEn = new HashSet<>(zhIds);
        missingInEn.removeAll(enIds);
        Set<String> extraInEn = new HashSet<>(enIds);
        extraInEn.removeAll(zhIds);
        check(
            enIds.equals(zhIds),
            "en_US/zh_CN catalog parity mismatch; missing=" + missingInEn + ", extra=" + extraInEn);
        check(enCurves == 32 && enMatrices == 2, "en_US total curve/matrix coverage: " + enCurves + "/" + enMatrices);
    }

    private static void verifyEntanglementTiers(String id, JsonObject tiers) {
        check(tiers.has("quick") && tiers.has("common") && tiers.has("detail"), id + " missing tier");
        for (String tier : Arrays.asList("common", "detail")) {
            int curves = 0, tables = 0;
            for (JsonElement block : tiers.getAsJsonArray(tier)) {
                String type = block.getAsJsonObject()
                    .get("type")
                    .getAsString();
                if ("curve".equals(type)) curves++;
                if ("table".equals(type)) tables++;
            }
            boolean detail = "detail".equals(tier);
            check(
                curves >= (detail ? 2 : 1) && tables >= (detail ? 1 : 2),
                id + " missing charts or tables in " + tier);
        }
    }

    private static Set<String> tierKeys(JsonObject tiers) {
        Set<String> keys = new HashSet<>();
        for (var entry : tiers.entrySet()) {
            keys.add(entry.getKey());
        }
        return keys;
    }

    private static void assertNoCjkText(String id, JsonElement element) {
        if (element == null || element.isJsonNull()) return;
        if (element.isJsonPrimitive()) {
            JsonPrimitive primitive = element.getAsJsonPrimitive();
            if (primitive.isString()) {
                String value = primitive.getAsString();
                check(
                    !CJK_CHARACTER.matcher(value)
                        .find(),
                    "en_US contains CJK text in " + id + ": " + value);
            }
            return;
        }
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                assertNoCjkText(id, child);
            }
            return;
        }
        if (element.isJsonObject()) {
            for (var entry : element.getAsJsonObject()
                .entrySet()) {
                assertNoCjkText(id, entry.getValue());
            }
        }
    }

    private static void check(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
    }
}
