// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.critical;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.block.Block;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.internal.LazilyParsedNumber;

/** Immutable canonical voxel data; no Minecraft client or GL dependency. */
public final class CriticalGeometry {

    private static final Map<String, Model> MODELS = new HashMap<>();
    private static final Map<String, List<Voxel>> STRUCTURES = new HashMap<>();
    private static List<Voxel> supplyTerrace;
    private static List<Voxel> terraceSupplies, terraceWorkPorts;
    private static List<Voxel> supplyHull, hullSupplies, hullWorkPorts, legacySupplyFootprint;
    private static final Map<Long, Integer> SUPPLY_HULL_INDICES = new HashMap<>();
    private static final Map<Long, Voxel> LEGACY_SUPPLY_CELLS = new HashMap<>();
    private static final Map<Long, Integer> SUPPLY_TERRACE_INDICES = new HashMap<>();

    private CriticalGeometry() {}

    public static JsonElement decodeJsonElement(InputStream binary) throws java.io.IOException {
        GsonVisitor visitor = new GsonVisitor();
        CriticalJsonData.decode(binary, visitor);
        return visitor.root;
    }

    public static JsonObject readJson(String relative) {
        String path = "/assets/gtsr/critical/" + relative;
        try (InputStream stream = CriticalGeometry.class.getResourceAsStream(path)) {
            JsonObject parsed;
            if (stream != null) {
                parsed = new JsonParser().parse(new InputStreamReader(stream, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            } else if (relative.startsWith("models/") && relative.endsWith(".geometry.json")) {
                String compiled = path.substring(0, path.length() - ".json".length()) + ".gcjb";
                try (InputStream binary = CriticalGeometry.class.getResourceAsStream(compiled)) {
                    if (binary == null) throw new IllegalStateException("Missing critical asset " + path);
                    parsed = decodeJsonElement(binary).getAsJsonObject();
                }
            } else {
                throw new IllegalStateException("Missing critical asset " + path);
            }
            return "materials.json".equals(relative) ? CriticalMaterialDefinitions.expandLegacyPalette(parsed) : parsed;
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("Cannot read critical asset " + path, ex);
        }
    }

    public static synchronized Model getModel(String slug) {
        Model cached = MODELS.get(slug);
        if (cached != null) return cached;
        String jsonPath = "/assets/gtsr/critical/models/" + slug + ".geometry.json";
        Model model;
        try (InputStream jsonStream = CriticalGeometry.class.getResourceAsStream(jsonPath)) {
            if (jsonStream != null) {
                JsonObject json = new JsonParser().parse(new InputStreamReader(jsonStream, StandardCharsets.UTF_8))
                    .getAsJsonObject();
                model = buildModelFromJson(slug, json);
            } else {
                String compiled = "/assets/gtsr/critical/models/" + slug + ".geometry.gcjb";
                try (InputStream binary = CriticalGeometry.class.getResourceAsStream(compiled)) {
                    if (binary == null) throw new IllegalStateException("Missing critical asset " + jsonPath);
                    ModelVisitor visitor = new ModelVisitor();
                    CriticalJsonData.decode(binary, visitor);
                    model = visitor.build(slug);
                }
            }
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("Cannot read critical asset " + jsonPath, ex);
        }
        MODELS.put(slug, model);
        return model;
    }

    private static int voxelStage(String slug, int y) {
        if (!slug.startsWith("v2_"))
            return slug.equals("loom") ? 0 : slug.startsWith("base_") ? Math.min(3, y / 12 + 1) : 4;
        return slug.endsWith("loom") ? 0
            : slug.contains("base_") ? Math.min(3, y / 16 + 1) : slug.startsWith("v2_plugin_") ? 3 : 4;
    }

    private static Model buildModelFromJson(String slug, JsonObject json) {
        JsonObject animations = json.getAsJsonObject("animationGroups");
        JsonArray blocks = json.getAsJsonArray("blocks");
        List<Voxel> voxels = new ArrayList<>(blocks.size());
        for (JsonElement element : blocks) {
            JsonArray row = element.getAsJsonArray();
            int x = row.get(0)
                .getAsInt(),
                y = row.get(1)
                    .getAsInt(),
                z = row.get(2)
                    .getAsInt();
            String material = row.get(3)
                .getAsString(),
                group = row.get(4)
                    .getAsString();
            boolean dynamic = animations.has(group);
            voxels.add(
                new Voxel(
                    x,
                    y,
                    z,
                    CriticalMaterials.block(material, dynamic),
                    voxelStage(slug, y),
                    material,
                    group,
                    slug));
        }
        return new Model(Collections.unmodifiableList(voxels), animations, json.getAsJsonObject("meta"));
    }

    public static final class GsonVisitor implements CriticalJsonData.Visitor {

        private final Object[] containers = new Object[CriticalJsonData.MAX_DEPTH + 4];
        private final String[] keys = new String[CriticalJsonData.MAX_DEPTH + 4];
        private int depth;
        public JsonElement root;

        public GsonVisitor() {}

        private void emit(JsonElement element) {
            if (depth == 0) {
                root = element;
                return;
            }
            Object parent = containers[depth - 1];
            if (parent instanceof JsonArray) ((JsonArray) parent).add(element);
            else((JsonObject) parent).add(keys[depth - 1], element);
        }

        @Override
        public void visitNull() {
            emit(JsonNull.INSTANCE);
        }

        @Override
        public void visitBoolean(boolean value) {
            emit(new JsonPrimitive(value));
        }

        @Override
        public void visitInt(int value) {
            emit(new JsonPrimitive(value));
        }

        @Override
        public void visitNumber(String lexeme) {
            emit(new JsonPrimitive(new LazilyParsedNumber(lexeme)));
        }

        @Override
        public void visitString(String unescaped) {
            emit(new JsonPrimitive(unescaped));
        }

        @Override
        public void beginArray(int count) {
            JsonArray arr = new JsonArray();
            emit(arr);
            containers[depth++] = arr;
        }

        @Override
        public void endArray() {
            containers[--depth] = null;
        }

        @Override
        public void beginObject(int count) {
            JsonObject obj = new JsonObject();
            emit(obj);
            containers[depth++] = obj;
        }

        @Override
        public void visitKey(String unescaped) {
            keys[depth - 1] = unescaped;
        }

        @Override
        public void endObject() {
            keys[depth - 1] = null;
            containers[--depth] = null;
        }
    }

    public static final class ModelVisitor implements CriticalJsonData.Visitor {

        private static final int MODE_ROOT = 0, MODE_BLOCKS = 1, MODE_ANIMATIONS = 2, MODE_META = 3, MODE_SKIP = 4;
        private int mode = MODE_ROOT;
        private int rootDepth;
        private int subDepth;
        private GsonVisitor sub;
        private JsonObject animations, meta;
        private int blocksDepth, rowIdx, colIdx;
        private int[] xs, ys, zs;
        private String[] materials, groups;

        public ModelVisitor() {}

        public Model build(String slug) {
            int count = xs == null ? 0 : rowIdx;
            List<Voxel> voxels = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                String material = materials[i], group = groups[i];
                boolean dynamic = animations.has(group);
                voxels.add(
                    new Voxel(
                        xs[i],
                        ys[i],
                        zs[i],
                        CriticalMaterials.block(material, dynamic),
                        voxelStage(slug, ys[i]),
                        material,
                        group,
                        slug));
            }
            return new Model(Collections.unmodifiableList(voxels), animations, meta);
        }

        private void finishSubIfDone() {
            if (subDepth == 0) {
                if (mode == MODE_ANIMATIONS) animations = sub.root.getAsJsonObject();
                else if (mode == MODE_META) meta = sub.root.getAsJsonObject();
                sub = null;
                mode = MODE_ROOT;
            }
        }

        @Override
        public void visitNull() throws java.io.IOException {
            if (mode == MODE_ANIMATIONS || mode == MODE_META) {
                sub.visitNull();
                finishSubIfDone();
            } else if (mode == MODE_SKIP) {
                if (subDepth == 0) mode = MODE_ROOT;
            } else throw new java.io.IOException("Unexpected null in model");
        }

        @Override
        public void visitBoolean(boolean value) throws java.io.IOException {
            if (mode == MODE_ANIMATIONS || mode == MODE_META) {
                sub.visitBoolean(value);
                finishSubIfDone();
            } else if (mode == MODE_SKIP) {
                if (subDepth == 0) mode = MODE_ROOT;
            } else throw new java.io.IOException("Unexpected boolean in model");
        }

        @Override
        public void visitInt(int value) throws java.io.IOException {
            if (mode == MODE_BLOCKS && blocksDepth == 2) {
                if (colIdx == 0) xs[rowIdx] = value;
                else if (colIdx == 1) ys[rowIdx] = value;
                else if (colIdx == 2) zs[rowIdx] = value;
                else throw new java.io.IOException("Unexpected integer column in block row");
                colIdx++;
            } else if (mode == MODE_ANIMATIONS || mode == MODE_META) {
                sub.visitInt(value);
                finishSubIfDone();
            } else if (mode == MODE_SKIP) {
                if (subDepth == 0) mode = MODE_ROOT;
            } else throw new java.io.IOException("Unexpected int in model");
        }

        @Override
        public void visitNumber(String lexeme) throws java.io.IOException {
            if (mode == MODE_BLOCKS && blocksDepth == 2 && colIdx < 3) {
                visitInt(Integer.parseInt(lexeme));
            } else if (mode == MODE_ANIMATIONS || mode == MODE_META) {
                sub.visitNumber(lexeme);
                finishSubIfDone();
            } else if (mode == MODE_SKIP) {
                if (subDepth == 0) mode = MODE_ROOT;
            } else throw new java.io.IOException("Unexpected number in model");
        }

        @Override
        public void visitString(String unescaped) throws java.io.IOException {
            if (mode == MODE_BLOCKS && blocksDepth == 2) {
                if (colIdx == 3) materials[rowIdx] = unescaped;
                else if (colIdx == 4) groups[rowIdx] = unescaped;
                else throw new java.io.IOException("Unexpected string column in block row");
                colIdx++;
            } else if (mode == MODE_ANIMATIONS || mode == MODE_META) {
                sub.visitString(unescaped);
                finishSubIfDone();
            } else if (mode == MODE_SKIP) {
                if (subDepth == 0) mode = MODE_ROOT;
            } else throw new java.io.IOException("Unexpected string in model");
        }

        @Override
        public void beginArray(int count) throws java.io.IOException {
            if (mode == MODE_BLOCKS) {
                if (blocksDepth == 0) {
                    xs = new int[count];
                    ys = new int[count];
                    zs = new int[count];
                    materials = new String[count];
                    groups = new String[count];
                    rowIdx = 0;
                    blocksDepth = 1;
                } else if (blocksDepth == 1) {
                    if (count != 5) throw new java.io.IOException("Unexpected block row width: " + count);
                    colIdx = 0;
                    blocksDepth = 2;
                } else throw new java.io.IOException("Unexpected nested array in blocks");
            } else if (mode == MODE_ANIMATIONS || mode == MODE_META) {
                subDepth++;
                sub.beginArray(count);
            } else if (mode == MODE_SKIP) {
                subDepth++;
            } else throw new java.io.IOException("Unexpected array in model");
        }

        @Override
        public void endArray() throws java.io.IOException {
            if (mode == MODE_BLOCKS) {
                if (blocksDepth == 2) {
                    if (colIdx != 5) throw new java.io.IOException("Incomplete block row");
                    rowIdx++;
                    blocksDepth = 1;
                } else if (blocksDepth == 1) {
                    blocksDepth = 0;
                    mode = MODE_ROOT;
                } else throw new java.io.IOException("Unbalanced array in blocks");
            } else if (mode == MODE_ANIMATIONS || mode == MODE_META) {
                sub.endArray();
                subDepth--;
                finishSubIfDone();
            } else if (mode == MODE_SKIP) {
                if (--subDepth == 0) mode = MODE_ROOT;
            } else throw new java.io.IOException("Unexpected endArray in model");
        }

        @Override
        public void beginObject(int count) throws java.io.IOException {
            if (mode == MODE_ROOT && rootDepth == 0) {
                rootDepth = 1;
            } else if (mode == MODE_ANIMATIONS || mode == MODE_META) {
                subDepth++;
                sub.beginObject(count);
            } else if (mode == MODE_SKIP) {
                subDepth++;
            } else throw new java.io.IOException("Unexpected object in model");
        }

        @Override
        public void visitKey(String unescaped) throws java.io.IOException {
            if (mode == MODE_ROOT && rootDepth == 1) {
                if ("blocks".equals(unescaped)) {
                    mode = MODE_BLOCKS;
                    blocksDepth = 0;
                } else if ("animationGroups".equals(unescaped)) {
                    mode = MODE_ANIMATIONS;
                    sub = new GsonVisitor();
                    subDepth = 0;
                } else if ("meta".equals(unescaped)) {
                    mode = MODE_META;
                    sub = new GsonVisitor();
                    subDepth = 0;
                } else {
                    mode = MODE_SKIP;
                    subDepth = 0;
                }
            } else if (mode == MODE_ANIMATIONS || mode == MODE_META) {
                sub.visitKey(unescaped);
            } else if (mode == MODE_SKIP) {
                // Skip keys inside ignored subtrees.
            } else throw new java.io.IOException("Unexpected key in model");
        }

        @Override
        public void endObject() throws java.io.IOException {
            if (mode == MODE_ROOT && rootDepth == 1) {
                rootDepth = 0;
            } else if (mode == MODE_ANIMATIONS || mode == MODE_META) {
                sub.endObject();
                subDepth--;
                finishSubIfDone();
            } else if (mode == MODE_SKIP) {
                if (--subDepth == 0) mode = MODE_ROOT;
            } else throw new java.io.IOException("Unexpected endObject in model");
        }
    }

    public static List<Voxel> getLoom() {
        return getModel("loom").voxels;
    }

    /** Free compatibility decoration has its own stable indices, never paid journal indices. */
    static synchronized List<Voxel> supplyTerrace() {
        if (supplyTerrace == null) {
            List<Voxel> rows = new ArrayList<>();
            // Released V42 NBT uses these exact 1314 indices. Never read them from the mutable current base.
            for (Voxel v : getModel("v2_v32_base_t3").voxels) if ("supply_terrace".equals(v.group)) rows.add(v);
            rows.sort(
                java.util.Comparator.comparingInt((Voxel v) -> v.y)
                    .thenComparingInt(v -> v.x)
                    .thenComparingInt(v -> v.z));
            for (int i = 0; i < rows.size(); i++) SUPPLY_TERRACE_INDICES.put(
                rows.get(i)
                    .positionKey(),
                i);
            supplyTerrace = Collections.unmodifiableList(rows);
        }
        return supplyTerrace;
    }

    static Integer supplyTerraceIndex(long position) {
        supplyTerrace();
        return SUPPLY_TERRACE_INDICES.get(position);
    }

    static synchronized List<Voxel> terraceSupplies() {
        if (terraceSupplies == null) {
            List<Voxel> rows = new ArrayList<>();
            for (Voxel v : supplyTerrace()) if (CriticalLayoutDefinition.isTerraceSupply(v)) rows.add(v);
            terraceSupplies = Collections.unmodifiableList(rows);
        }
        return terraceSupplies;
    }

    static synchronized List<Voxel> terraceWorkPorts() {
        if (terraceWorkPorts == null) {
            List<Voxel> rows = new ArrayList<>();
            for (Voxel v : terraceSupplies()) rows.add(
                new Voxel(
                    v.x,
                    v.y + 1,
                    v.z,
                    CriticalMaterials.block("v2_service_hatch", false),
                    1,
                    "v2_service_hatch",
                    "optional_work_ports",
                    "v2_optional_terrace_work_port"));
            terraceWorkPorts = Collections.unmodifiableList(rows);
        }
        return terraceWorkPorts;
    }

    static synchronized List<Voxel> supplyHull() {
        if (supplyHull == null) {
            List<Voxel> rows = new ArrayList<>();
            for (Voxel v : getModel("v2_base_t3").voxels) if ("supply_hull_33".equals(v.group)) rows.add(v);
            rows.sort(
                java.util.Comparator.comparingInt((Voxel v) -> v.y)
                    .thenComparingInt(v -> v.x)
                    .thenComparingInt(v -> v.z));
            for (int i = 0; i < rows.size(); i++) SUPPLY_HULL_INDICES.put(
                rows.get(i)
                    .positionKey(),
                i);
            supplyHull = Collections.unmodifiableList(rows);
        }
        return supplyHull;
    }

    static Integer supplyHullIndex(long position) {
        supplyHull();
        return SUPPLY_HULL_INDICES.get(position);
    }

    static synchronized List<Voxel> hullSupplies() {
        if (hullSupplies == null) {
            List<Voxel> rows = new ArrayList<>();
            for (Voxel v : supplyHull()) if (CriticalLayoutDefinition.isSupplyHullSupply(v)) rows.add(v);
            hullSupplies = Collections.unmodifiableList(rows);
        }
        return hullSupplies;
    }

    static synchronized List<Voxel> hullWorkPorts() {
        if (hullWorkPorts == null) {
            List<Voxel> rows = new ArrayList<>();
            for (Voxel v : hullSupplies()) rows.add(
                new Voxel(
                    v.x,
                    v.y + 1,
                    v.z,
                    CriticalMaterials.block("v2_service_hatch", false),
                    1,
                    "v2_service_hatch",
                    "optional_work_ports",
                    "v2_optional_supply_hull_port"));
            hullWorkPorts = Collections.unmodifiableList(rows);
        }
        return hullWorkPorts;
    }

    static synchronized List<Voxel> legacySupplyFootprint() {
        if (legacySupplyFootprint == null) {
            List<Voxel> rows = new ArrayList<>();
            for (Voxel v : getModel("v2_v32_base_t3").voxels)
                if ("supply_terrace".equals(v.group) || "machine_service_ports".equals(v.group)
                    || "machine_service_support".equals(v.group)) rows.add(v);
            rows.sort(
                java.util.Comparator.comparingInt((Voxel v) -> v.y)
                    .thenComparingInt(v -> v.x)
                    .thenComparingInt(v -> v.z));
            for (Voxel v : rows) LEGACY_SUPPLY_CELLS.put(v.positionKey(), v);
            legacySupplyFootprint = Collections.unmodifiableList(rows);
        }
        return legacySupplyFootprint;
    }

    static boolean isLegacySupplyPosition(long position) {
        legacySupplyFootprint();
        return LEGACY_SUPPLY_CELLS.containsKey(position);
    }

    public static boolean isDynamic(String slug, String group) {
        if (slug.startsWith("v2_plugin_") && group.startsWith("decor_shell_")) return true;
        JsonObject animations = getModel(slug).animations;
        return animations.has(group) && !(animations.getAsJsonObject(group)
            .has("kind")
            && "static-material-zone".equals(
                animations.getAsJsonObject(group)
                    .get("kind")
                    .getAsString()));
    }

    /** Optional working chambers are not paid voxels and never enter the persistent placement indices. */
    public static List<Voxel> optionalWorkPorts(CriticalMachineState state) {
        return CriticalCompiledLayout.forState(state)
            .optionalWorkPorts();
    }

    static List<Voxel> compileOptionalWorkPorts(CriticalLayoutDefinition layout) {
        if (!layout.optionalWorkPorts) return Collections.emptyList();
        if (layout.family == CriticalLayoutDefinition.Family.CURRENT) return hullWorkPorts();
        List<Voxel> ports = new ArrayList<>();
        for (int x = 50; x <= 62; x++) ports.add(
            new Voxel(
                x,
                5,
                34,
                CriticalMaterials.block("v2_service_hatch", false),
                1,
                "v2_service_hatch",
                "optional_work_ports",
                "v2_optional_work_port"));
        if (layout.family == CriticalLayoutDefinition.Family.V32) ports.addAll(terraceWorkPorts());
        return Collections.unmodifiableList(ports);
    }

    public static boolean isV2(CriticalMachineState state) {
        return state.getGeometryVersion() == 2;
    }

    public static String visualLoomSlug(CriticalMachineState state) {
        return CriticalLayoutDefinition.forState(state).loomSlug;
    }

    public static String visualBaseSlug(CriticalMachineState state) {
        return CriticalLayoutDefinition.forState(state).baseSlug;
    }

    public static String visualMachineSlug(CriticalMachineState state) {
        return CriticalLayoutDefinition.forState(state).machineSlug;
    }

    public static List<Voxel> getLoom(CriticalMachineState state) {
        return getModel(visualLoomSlug(state)).voxels;
    }

    /** Exact inverse sampling used by the frozen design's integer-world addon exporter. */
    public static List<Voxel> physicalPlugins(CriticalConfiguration config) {
        return CriticalCompiledLayout
            .get(CriticalLayoutDefinition.select(2, 33, false, config.tier, config.kind), config)
            .plugins();
    }

    public static List<Voxel> physicalPlugins(CriticalMachineState state) {
        return CriticalCompiledLayout.forState(state)
            .plugins();
    }

    static List<Voxel> compilePhysicalPlugins(CriticalConfiguration config, CriticalLayoutDefinition layout) {
        String baseSlug = layout.baseSlug;
        boolean frozen = layout.frozenPlugins;
        List<Voxel> result = new ArrayList<>();
        JsonArray mounts = getModel(baseSlug).meta.getAsJsonObject("attachmentPlacement")
            .getAsJsonArray("mounts");
        int[] counts = { config.parallel, config.speed, config.economy };
        String[] kinds = { "parallel", "speed", "efficiency" };
        int slot = 0;
        for (int kind = 0; kind < 3; kind++) for (int n = 0; n < counts[kind]; n++, slot++) {
            String slug = layout.pluginSlug(kinds[kind]);
            Model model = getModel(slug);
            JsonObject mount = mounts.get(slot)
                .getAsJsonObject();
            JsonArray pos = mount.getAsJsonArray("position");
            int mx = pos.get(0)
                .getAsInt(),
                my = pos.get(1)
                    .getAsInt(),
                mz = pos.get(2)
                    .getAsInt();
            double angle = mount.get("yawRadians")
                .getAsDouble(), co = Math.cos(angle), si = Math.sin(angle);
            Map<Long, Voxel> cells = new HashMap<>();
            for (Voxel v : model.voxels) cells.put(v.positionKey(), v);
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE,
                minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            for (Voxel v : model.voxels) {
                minX = Math.min(minX, v.x);
                maxX = Math.max(maxX, v.x);
                minY = Math.min(minY, v.y);
                maxY = Math.max(maxY, v.y);
                minZ = Math.min(minZ, v.z);
                maxZ = Math.max(maxZ, v.z);
            }
            double lowX = Double.POSITIVE_INFINITY, highX = Double.NEGATIVE_INFINITY, lowZ = Double.POSITIVE_INFINITY,
                highZ = Double.NEGATIVE_INFINITY;
            for (double x : new double[] { minX - .5, maxX + .5 })
                for (double z : new double[] { minZ - .5, maxZ + .5 }) {
                    double dx = x * co + z * si, dz = -x * si + z * co;
                    lowX = Math.min(lowX, dx);
                    highX = Math.max(highX, dx);
                    lowZ = Math.min(lowZ, dz);
                    highZ = Math.max(highZ, dz);
                }
            for (int dx = (int) Math.ceil(lowX - 1e-8); dx < Math.ceil(highX - 1e-8); dx++)
                for (int dz = (int) Math.ceil(lowZ - 1e-8); dz < Math.ceil(highZ - 1e-8); dz++)
                    for (int dy = minY; dy <= maxY; dy++) {
                        int sx = (int) Math.floor(dx * co - dz * si + .5 + 1e-8);
                        int sz = (int) Math.floor(dx * si + dz * co + .5 + 1e-8);
                        Voxel source = cells.get(Voxel.positionKey(sx, dy, sz));
                        if (source != null) result.add(
                            new Voxel(
                                mx + dx,
                                my + dy,
                                mz + dz,
                                frozen ? source.block : CriticalMaterials.block(source.material, true),
                                3,
                                source.material,
                                frozen ? "static_plugin" : "decor_shell_" + slot,
                                slug));
                    }
        }
        return result;
    }

    public static synchronized List<Voxel> get(CriticalTier tier, CriticalMachineKind kind) {
        String base = "base_" + tier.name()
            .toLowerCase(Locale.ROOT);
        String machine = kind.name()
            .toLowerCase(Locale.ROOT);
        String key = base + ":" + machine;
        List<Voxel> cached = STRUCTURES.get(key);
        if (cached != null) return cached;
        List<Voxel> result = new ArrayList<>(getModel(base).voxels);
        result.addAll(getModel(machine).voxels);
        result.removeIf(v -> v.x == 40 && v.y == 0 && v.z == 32);
        result.sort(
            java.util.Comparator.comparingInt((Voxel v) -> v.stage)
                .thenComparingInt(v -> v.y)
                .thenComparingInt(v -> v.x)
                .thenComparingInt(v -> v.z));
        cached = Collections.unmodifiableList(result);
        STRUCTURES.put(key, cached);
        return cached;
    }

    public static final class Model {

        public final List<Voxel> voxels;
        public final JsonObject animations, meta;

        private Model(List<Voxel> voxels, JsonObject animations, JsonObject meta) {
            this.voxels = voxels;
            this.animations = animations;
            this.meta = meta;
        }
    }

    public static final class Voxel {

        public final int x, y, z, metadata = 0, stage;
        public final Block block;
        public final String material, group, model;

        private Voxel(int x, int y, int z, Block block, int stage, String material, String group, String model) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.block = block;
            this.stage = stage;
            this.material = material;
            this.group = group;
            this.model = model;
        }

        public long positionKey() {
            return positionKey(x, y, z);
        }

        public static long positionKey(int x, int y, int z) {
            return ((long) x & 0xfffff) << 40 | ((long) y & 0xfffff) << 20 | ((long) z & 0xfffff);
        }
    }
}
