package audit;

import static audit.Mui2ClientQa.call;
import static audit.Mui2ClientQa.field;
import static audit.Mui2ClientQa.type;

import com.google.gson.JsonObject;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Read the actual terminal and its client sync manager. Navigation must never apply a setting. */
final class UiQaGalleryCritical {
    private UiQaGalleryCritical() {}

    static boolean ready(Mui2ClientQa q, Object panel, Object psm, String kind) throws Exception {
        if (!"gtsr_critical_terminal".equals(call(panel, "getName"))) return false;
        Object value = call(psm, "findSyncHandler", "critical.businessSnapshot");
        if (value == null || !Boolean.TRUE.equals(call(call(value, "getValue"), "hasSample"))) return false;
        if (q.find(panel, "critical_content") == null) return false;
        if ("CRITICAL_LOOM".equals(kind)) return q.find(panel, "materials") != null;
        if ("CRITICAL_BATTERY".equals(kind)) return q.find(panel, "library") != null;
        return q.find(panel, "critical_action_power") != null;
    }

    static boolean localControl(String kind, String id) {
        switch (kind) {
            case "CRITICAL_LOOM": return "materials".equals(id) || "material_type".equals(id);
            case "CRITICAL_SUN": return "limit_minus".equals(id) || "limit_reset".equals(id);
            case "CRITICAL_BATTERY": return id.matches("(preset|category)[0-2]|special_row|back_library|fuel0_plus|undo");
            default: return false;
        }
    }

    static void navigate(Mui2ClientQa q, String kind, String id) throws Exception {
        if (!localControl(kind, id) || !"gtsr_critical_terminal".equals(call(q.panel, "getName")))
            throw new IllegalArgumentException("Not a local critical control: " + id);
        Object target = q.find(q.panel, id);
        // The special fluid picker is a plain ButtonWidget. The other actions use Core's MiaoButton.
        if (target == null || !("special_row".equals(id) ? Boolean.TRUE.equals(call(target, "isEnabled")) : available(target)))
            throw new AssertionError("Unavailable navigation: " + id);
        UiGalleryBatch.reveal(q, target);
        int[] point = q.screenPoint(target);
        Object context = call(q.screen, "getContext");
        call(context, "updateState", point[0], point[1], 0f);
        call(q.screen, "onFrameUpdate");
        boolean hit = false;
        for (Object located : (List<?>) field(context, "hovered"))
            if (call(located, "getElement") == target) hit = true;
        q.check("critical.hit." + kind + "." + id, hit, "MUI2 hovered target at " + point[0] + "," + point[1]);
        q.click(target);
    }

    static int playerSlots(Mui2ClientQa q) throws Exception {
        Object player = field(q.mc, "thePlayer|field_71439_g");
        Object inventory = field(player, "inventory|field_71071_by");
        Object container = call(q.screen, "getContainer");
        Class<?> wrapper = type("com.cleanroommc.modularui.utils.item.SlotItemHandler");
        Class<?> slot = type("com.cleanroommc.modularui.widgets.slot.ModularSlot");
        int count = 0;
        for (Object candidate : (List<?>) field(container, "inventorySlots|field_75151_b")) {
            // SlotItemHandler deliberately exposes a dummy vanilla inventory.
            boolean owned = wrapper.isInstance(candidate)
                ? slot.getMethod("getPlayerSlotPlayer", wrapper).invoke(null, candidate) == player
                : field(candidate, "inventory|field_75224_c") == inventory;
            if (owned) count++;
        }
        return count;
    }

    private static boolean available(Object button) throws Exception {
        return Boolean.TRUE.equals(call(field(button, "availability"), "isAvailable"))
            && Boolean.TRUE.equals(call(button, "isEnabled"));
    }

    private static void widget(Mui2ClientQa q, String id, boolean expected) throws Exception {
        if ((q.find(q.panel, id) != null) != expected)
            throw new AssertionError(id + (expected ? " missing" : " leaked into this view"));
    }

    private static void require(Mui2ClientQa q, String... ids) throws Exception {
        for (String id : ids) widget(q, id, true);
    }

    /** Verify both the page's visible controls and the server-guarded command bound by the real session. */
    private static void action(Mui2ClientQa q, Object psm, String key, boolean shown, boolean enabled) throws Exception {
        String id = "critical_action_" + key;
        widget(q, id, shown);
        if (!shown) return;
        Object handler = call(psm, "findSyncHandler", "critical.action." + key);
        Map<?, ?> bound = (Map<?, ?>) field(field(q.panel, "link"), "commands");
        if (handler == null || handler != bound.get(key) || available(q.find(q.panel, id)) != enabled)
            throw new AssertionError(id + " command or availability (expected " + enabled + ")");
    }

    static JsonObject inspect(Mui2ClientQa q, String kind, String view, String name) throws Exception {
        Object psm = call(call(q.screen, "getSyncManager"), "getMainPSM");
        q.check("critical.session." + name, Boolean.TRUE.equals(call(psm, "isInitialised"))
            && ready(q, q.panel, psm, kind), "Initialized MUI2 session with a real business snapshot");
        Object link = field(q.panel, "link");
        Object sample = call(call(psm, "findSyncHandler", "critical.businessSnapshot"), "getValue");
        Object construction = field(sample, "construction");
        boolean permitted = (Boolean) call(call(psm, "findSyncHandler", "critical.permitted"), "getValue");
        boolean loom = "CRITICAL_LOOM".equals(kind);
        String actual = String.valueOf(field(call(sample, "configuration"), "kind"));
        int status = q.number(call(construction, "status"));
        q.check("critical.route." + name, sample == call(link, "sample") && loom == (Boolean) call(link, "loom")
            && (loom || kind.equals("CRITICAL_" + actual)) && field(link, "settings") == call(psm, "findSyncHandler", "critical.settings"),
            "Expected " + kind + ", synchronized project " + actual + ", state " + status);
        q.check("critical.permission." + name, permitted && permitted == (Boolean) call(link, "permitted"),
            "Owned controller with server-granted access");
        q.checkBounds(q.panel);
        int slots = playerSlots(q);
        q.check("critical.no-terminal-transfer." + name, slots == 0, "Player slots in configuration terminal: " + slots);
        JsonObject event = new JsonObject();
        event.addProperty("criticalView", view);
        event.addProperty("kind", kind);
        event.addProperty("status", status);
        event.addProperty("permitted", permitted);
        event.addProperty("playerSlots", slots);
        if (loom) {
            checkLoom(q, psm, sample, status, view, event);
        } else {
            for (String id : Arrays.asList("materials", "critical_construction_preview", "critical_materials",
                    "critical_action_kind", "critical_action_build", "critical_action_repair", "critical_action_dismantle"))
                widget(q, id, false);
            checkMachine(q, psm, sample, status, kind, view, event);
        }
        return event;
    }

    private static void checkLoom(Mui2ClientQa q, Object psm, Object sample, int status, String view, JsonObject event)
        throws Exception {
        boolean materials = "parts".equals(view) || "equipment".equals(view);
        if (!materials && !"project".equals(view) && !"back".equals(view)) throw new AssertionError(view);
        Object console = field(q.panel, "loom");
        if ((Boolean) field(console, "materials") != materials) throw new AssertionError("Expected loom " + view);
        require(q, "materials");
        widget(q, "material_type", materials);
        widget(q, "critical_construction_preview", !materials);
        boolean teardown = (Boolean) call(sample, "dismantleRequested");
        action(q, psm, "kind", !materials && status == 0, true);
        action(q, psm, "build", !materials && status == 0, (Boolean) call(sample, "loomValid"));
        action(q, psm, "power", !materials && status != 0 && status != 2, true);
        action(q, psm, "repair", !materials && status == 2, !teardown);
        action(q, psm, "highlight_damage", !materials && status == 2, true);
        action(q, psm, "dismantle", !materials && status != 0, status != 3 && !teardown);
        for (String id : Arrays.asList("critical_action_steam_mode", "previousHeat", "nextHeat", "apply_limit", "apply_mix"))
            widget(q, id, false);
        int rows = 0;
        if (materials) {
            boolean equipment = "equipment".equals(view);
            if ((Boolean) field(console, "equipment") != equipment) throw new AssertionError("Expected " + view);
            int count = q.number(call(sample, "identityCount"));
            for (int i = 0; i < count; i++) {
                if (equipment != "equipment".equals(call(sample, "identity", i, 0))) continue;
                String amount = String.valueOf(call(sample, "identity", i, 3));
                if (!amount.isEmpty() && !"0".equals(amount)) rows++;
            }
        }
        widget(q, "critical_materials", rows > 0);
        if (rows > 0) {
            Object list = q.find(q.panel, "critical_materials");
            if (!"MiaoScrollList".equals(list.getClass().getSimpleName())
                || ((List<?>) call(list, "getChildren")).size() != rows)
                throw new AssertionError("Expected " + rows + " whole-project rows for " + view);
        }
        event.addProperty("materialRows", rows);
    }

    private static void checkMachine(Mui2ClientQa q, Object psm, Object sample, int status, String kind, String view,
        JsonObject event) throws Exception {
        boolean sun = "CRITICAL_SUN".equals(kind), blend = "CRITICAL_BATTERY".equals(kind);
        action(q, psm, "power", true, blend || status == 2);
        action(q, psm, "ui.sun.production_pause", sun, status == 2);
        action(q, psm, "ui.sun.extinguish", sun, sun && q.number(call(sample, "integer", "sun.phase")) != 0);
        if (sun) {
            require(q, "limit", "limit_minus", "limit_plus", "limit_field", "limit_reset", "apply_limit", "capSlider",
                "discount", "discount_probe");
            int saved = q.number(call(sample, "integer", "sun.limit"));
            int draft = q.number(field(field(q.panel, "power"), "limit"));
            int expected = "limit-draft".equals(view) ? saved - 1 : saved;
            if (saved != 65536 || draft != expected || available(q.find(q.panel, "apply_limit")) != (draft != saved))
                throw new AssertionError("Parallel cap changed outside its local draft: " + draft + " / " + saved);
            event.addProperty("savedLimit", saved);
            event.addProperty("draftLimit", draft);
        } else if ("CRITICAL_SOLAR".equals(kind)) {
            require(q, "product", "previousHeat", "nextHeat");
            if (q.number(call(sample, "integer", "solar.product")) != 7) require(q, "yield", "yield_probe");
        } else if ("CRITICAL_TURBINE".equals(kind)) {
            Object chart = field(field(q.panel, "power"), "turbine");
            if (chart == null || !"DualAxisHistoryChart".equals(chart.getClass().getSimpleName())
                || !((List<?>) call(q.find(q.panel, "critical_content"), "getChildren")).contains(chart))
                throw new AssertionError("Steam history is not attached to the live terminal");
        } else if (blend) {
            boolean specials = "special".equals(view);
            require(q, "help", "preset0", "preset1", "preset2", "search", "library", "basket", "oxygen_chart",
                "oxygen_chart_probe", "promoter_chart", "undo", "apply_mix", "pick0", "special_row",
                "fuel0_minus", "fuel0_plus", "fuel0_field", "fuel0_reset", "oxidizer_field", "promoter_field");
            for (int i = 0; i < 3; i++) widget(q, "category" + i, !specials);
            widget(q, "back_library", specials);
            Object console = field(q.panel, "blend");
            Object presets = call(field(q.panel, "link"), "presets");
            int saved = q.number(field(presets, "active")), slot = q.number(field(console, "slot"));
            int category = q.number(field(console, "tab"));
            int expectedSlot = "preset-b".equals(view) ? 1 : "preset-c".equals(view) ? 2 : 0;
            int expectedTab = specials ? 3 : "gas".equals(view) ? 1 : "oxidizer".equals(view) ? 2 : 0;
            if (presets != field(console, "stored") || saved != 0 || slot != expectedSlot || category != expectedTab)
                throw new AssertionError("Unexpected blend navigation: saved=" + saved + ", slot=" + slot + ", tab=" + category);
            Object recipe = ((Object[]) field(presets, "recipes"))[slot];
            boolean edited = "fuel-draft".equals(view);
            Object draft = call(console, "draft"), result = field(console, "result");
            Map<?, ?> parts = (Map<?, ?>) field(draft, "parts");
            String first = ((String[]) field(recipe, "fuels"))[0];
            int value = ((int[]) field(recipe, "parts"))[0];
            if (result == null || q.number(parts.get(first)) != value + (edited ? 1 : 0)
                || (Boolean) call(draft, "matches", recipe) == edited
                || available(q.find(q.panel, "undo")) != edited
                || available(q.find(q.panel, "apply_mix")) != (edited || slot != saved))
                throw new AssertionError("Local draft, undo or save guard differs from the synchronized recipe");
            if (((List<?>) call(q.find(q.panel, "basket"), "getChildren")).size() != parts.size())
                throw new AssertionError("Unexpected fuel row count");
            widget(q, "special_field", !"".equals(field(recipe, "special")));
            checkPromoter(q, result);
            event.addProperty("firstFuelParts", q.number(parts.get(first)));
            event.addProperty("score", (Number) field(result, "score"));
            event.addProperty("savedPreset", saved);
            event.addProperty("draftPreset", slot);
            event.addProperty("category", category);
        }
    }

    private static void checkPromoter(Mui2ClientQa q, Object result) throws Exception {
        Object plot = q.find(q.panel, "promoter_chart");
        Object area = call(plot, "getArea");
        if (q.number(field(area, "width")) < 52 || q.number(field(area, "height")) < 34)
            throw new AssertionError("Promoter chart too small to draw");
        for (String key : new String[] { "promoter", "idealPromoter" }) {
            double[] x = (double[]) field(result, key + "X"), y = (double[]) field(result, key);
            if (x.length != 41 || y.length != 41 || x[0] != x[40] || y[0] != y[40]
                || x[0] <= x[20] || y[0] <= y[20])
                throw new AssertionError("Expected a closed rising ellipse: " + key);
            for (int i = 0; i < 41; i++) {
                if (!(x[i] > 0 && x[i] < 100 && y[i] > 0 && y[i] < 100))
                    throw new AssertionError("Promoter vertex outside the 0–100 plot");
            }
        }
        if (plot.getClass().getName().endsWith("CriticalPromoterWidget$Legacy")) {
            if (((Supplier<?>) field(plot, "values")).get() != result)
                throw new AssertionError("Legacy plot is not bound to the current draft");
            return;
        }
        if (!"MiaoPathChart".equals(plot.getClass().getSimpleName()))
            throw new AssertionError("Unsupported promoter component: " + plot.getClass());
        // A clipped narrow viewport may defer painting. Check the data actually supplied to Core.
        Object chart = ((Supplier<?>) field(plot, "source")).get();
        if (chart == null || !Boolean.TRUE.equals(call(chart, "hasIndependentAxes"))
            || q.number(field(chart, "xMax")) != 100 || q.number(field(chart, "yMax")) != 100)
            throw new AssertionError("The new Core did not receive the two XY paths");
        for (int row = 0; row < 2; row++) {
            String key = row == 0 ? "idealPromoter" : "promoter";
            double[] x = (double[]) field(result, key + "X"), y = (double[]) field(result, key);
            if (q.number(call(chart, "points", row)) != x.length) throw new AssertionError("Incomplete " + key);
            for (int j = 0; j <= 40; j += 10) {
                if ((Double) call(chart, "x", row, j) != x[j] || (Double) call(chart, "value", row, j) != y[j])
                    throw new AssertionError("Stale promoter plot for " + key + " at " + j);
            }
        }
    }
}
