// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machinevisual;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.block.Block;
import net.minecraft.util.AxisAlignedBB;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.miaokatze.miaokatzecore.api.animation.AnimationV1;
import com.miaokatze.miaokatzecore.api.animation.Sampler;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;

/** Immutable packaged definitions. Resource packs cannot change the construction shapes. */
public final class MachineVisualDefinition {

    private static final Map<String, MachineVisualDefinition> DEFINITIONS = load();
    private static final int OBSERVER_DISTANCE = 64;
    public final String id;
    public final long revision;
    public final List<Group> groups;
    public final double minX, minY, minZ, maxX, maxY, maxZ;
    public final double maxRenderDistanceSquared;
    public final boolean extendsBeyondObserverRange;
    private final Map<ExtendedFacing, AxisAlignedBB> orientedBounds = new ConcurrentHashMap<>();
    private final String[][] shape;
    private final int[] offset;

    private MachineVisualDefinition(String id, long revision, List<Group> groups, String[][] shape, int[] offset,
        double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        this.id = id;
        this.revision = revision;
        this.groups = Collections.unmodifiableList(new ArrayList<>(groups));
        this.shape = shape;
        this.offset = offset;
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxY = maxY;
        this.maxZ = maxZ;
        // GT/Angelica use a strict sphere centred on the controller. Enclose every eligible observer.
        double x = Math.max(.5 - minX, maxX - .5);
        double y = Math.max(.5 - minY, maxY - .5);
        double z = Math.max(.5 - minZ, maxZ - .5);
        double reach = Math.sqrt(x * x + y * y + z * z);
        extendsBeyondObserverRange = reach > OBSERVER_DISTANCE;
        double radius = Math.floor(reach) + OBSERVER_DISTANCE + 1;
        maxRenderDistanceSquared = radius * radius;
    }

    private AxisAlignedBB localBounds(ExtendedFacing facing) {
        AxisAlignedBB cached = orientedBounds.get(facing);
        if (cached != null) return cached;
        // ExtendedFacing is a signed permutation. Opposite corners remain opposite after every flip/rotation.
        double[] a = MachineVisualSpace.transform(facing, minX - .5, minY - .5, minZ - .5);
        double[] b = MachineVisualSpace.transform(facing, maxX - .5, maxY - .5, maxZ - .5);
        AxisAlignedBB bounds = AxisAlignedBB.getBoundingBox(
            .5 + Math.min(a[0], b[0]),
            .5 + Math.min(a[1], b[1]),
            .5 + Math.min(a[2], b[2]),
            .5 + Math.max(a[0], b[0]),
            .5 + Math.max(a[1], b[1]),
            .5 + Math.max(a[2], b[2]));
        orientedBounds.put(facing, bounds);
        return bounds;
    }

    public AxisAlignedBB bounds(ExtendedFacing facing, int x, int y, int z) {
        return localBounds(facing).getOffsetBoundingBox(x, y, z);
    }

    /** Player position relative to the controller block origin, measured against this exact shape. */
    public boolean near(ExtendedFacing facing, double x, double y, double z) {
        AxisAlignedBB box = localBounds(facing);
        double dx = Math.max(0, Math.max(box.minX - x, x - box.maxX));
        double dy = Math.max(0, Math.max(box.minY - y, y - box.maxY));
        double dz = Math.max(0, Math.max(box.minZ - z, z - box.maxZ));
        return dx * dx + dy * dy + dz * dz <= OBSERVER_DISTANCE * OBSERVER_DISTANCE;
    }

    public static MachineVisualDefinition get(String id) {
        MachineVisualDefinition definition = DEFINITIONS.get(id);
        if (definition == null) throw new IllegalArgumentException("Unknown machine visual: " + id);
        return definition;
    }

    public static MachineVisualDefinition effects(String id, double minX, double minY, double minZ, double maxX,
        double maxY, double maxZ) {
        return new MachineVisualDefinition(
            id,
            1,
            Collections.emptyList(),
            new String[0][],
            new int[3],
            minX,
            minY,
            minZ,
            maxX,
            maxY,
            maxZ);
    }

    /** Decorative groups for a structure whose block layout is defined separately. */
    public static MachineVisualDefinition decorative(String resource) {
        try (InputStream stream = MachineVisualDefinition.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalStateException("Missing machine motion " + resource);
            byte[] bytes = com.google.common.io.ByteStreams.toByteArray(stream);
            JsonObject data = new JsonParser().parse(new String(bytes, StandardCharsets.UTF_8))
                .getAsJsonObject();
            if (data.get("schema")
                .getAsInt() != 1) throw new IllegalArgumentException("Machine motion schema");
            List<Group> groups = new ArrayList<>();
            List<java.util.Set<String>> materials = new ArrayList<>();
            if (data.has("materials")) for (JsonElement row : data.getAsJsonArray("materials")) {
                java.util.Set<String> choices = new java.util.HashSet<>();
                for (JsonElement value : row.getAsJsonArray()) choices.add(value.getAsString());
                materials.add(Collections.unmodifiableSet(choices));
            }
            for (JsonElement group : data.getAsJsonArray("groups"))
                groups.add(new Group(group.getAsJsonObject(), materials));
            if (groups.size() > 8) throw new IllegalArgumentException("Machine group limit");
            JsonArray bounds = data.getAsJsonArray("bounds");
            long revision = java.nio.ByteBuffer.wrap(
                MessageDigest.getInstance("SHA-256")
                    .digest(bytes))
                .getLong();
            return new MachineVisualDefinition(
                data.get("id")
                    .getAsString(),
                revision,
                groups,
                new String[0][],
                new int[3],
                bounds.get(0)
                    .getAsDouble(),
                bounds.get(1)
                    .getAsDouble(),
                bounds.get(2)
                    .getAsDouble(),
                bounds.get(3)
                    .getAsDouble(),
                bounds.get(4)
                    .getAsDouble(),
                bounds.get(5)
                    .getAsDouble());
        } catch (java.io.IOException | java.security.NoSuchAlgorithmException error) {
            throw new IllegalStateException("Unable to load machine motion " + resource, error);
        }
    }

    private static final class Reviewed {

        private static final String DIRECTORY = "/assets/gtsr/machinevisual/reviewed/";
        private static final java.util.Set<String> NAMES = new java.util.HashSet<>();
        private static final Map<String, MachineVisualDefinition> MOTIONS = new java.util.concurrent.ConcurrentHashMap<>();

        static {
            try (InputStream stream = MachineVisualDefinition.class.getResourceAsStream(DIRECTORY + "index.json");
                InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                for (JsonElement element : new JsonParser().parse(reader)
                    .getAsJsonArray()) {
                    String name = element.getAsString();
                    NAMES.add(name);
                }
            } catch (java.io.IOException error) {
                throw new IllegalStateException("Unable to read reviewed motion index", error);
            }
        }
    }

    public MachineVisualDefinition reviewed() {
        return Reviewed.NAMES.contains(id)
            ? Reviewed.MOTIONS.computeIfAbsent(id, name -> decorative(Reviewed.DIRECTORY + name + ".json"))
            : this;
    }

    public String[][] shapeLayers() {
        String[][] copy = new String[shape.length][];
        for (int i = 0; i < shape.length; i++) copy[i] = shape[i].clone();
        return copy;
    }

    public int offset(int axis) {
        return offset[axis];
    }

    public int countToken(char token) {
        int count = 0;
        for (String[] layer : shape)
            for (String row : layer) for (int i = 0; i < row.length(); i++) if (row.charAt(i) == token) count++;
        return count;
    }

    public int size(int axis) {
        return axis == 0 ? shape[0][0].length() : axis == 1 ? shape.length : shape[0].length;
    }

    public static final class Cell {

        public final int x, y, z;
        public final String material;

        private final java.util.Set<String> accepted;

        Cell(int x, int y, int z, String material, java.util.Set<String> choices) {
            accepted = choices;
            this.x = x;
            this.y = y;
            this.z = z;
            this.material = material;
        }

        public boolean matches(Block block, int meta) {
            return switch (material) {
                case "reviewed" -> accepted.contains(Block.blockRegistry.getNameForObject(block) + "@" + meta);
                case "gear" -> (block == GregTechAPI.sBlockCasings2 && meta == 2)
                    || com.miaokatze.gtsr.common.structure.RebuiltMachineMaterials.gearTier(block, meta) != null;
                case "pipe" -> block == GregTechAPI.sBlockCasings2 && (meta == 12 || meta == 13);
                case "shell" -> (block == GregTechAPI.sBlockCasings1 && meta == 10)
                    || (block == GregTechAPI.sBlockCasings2 && meta == 0)
                    || (block == GregTechAPI.sBlockCasings4 && (meta == 0 || meta == 2));
                case "shaft" -> block == GregTechAPI.sBlockCasings2 && meta >= 12 && meta <= 15;
                case "frame" -> block == GregTechAPI.sBlockFrames
                    && (meta == Materials.Bronze.mMetaItemSubID || meta == Materials.Steel.mMetaItemSubID
                        || meta == Materials.Titanium.mMetaItemSubID
                        || meta == Materials.TungstenSteel.mMetaItemSubID);
                default -> false;
            };
        }
    }

    public static final class Group {

        public final String id, kind, axis;
        public final double travel, pivotX, pivotY, pivotZ;
        public final long periodMs;
        public final int rotationSign;
        public final String mesh;
        public final int[] meshPalette;
        public final List<Cell> members;
        private final AnimationV1.Document curve;

        Group(JsonObject json) {
            this(json, Collections.emptyList());
        }

        Group(JsonObject json, List<java.util.Set<String>> materials) {
            rotationSign = json.has("rotationSign") ? json.get("rotationSign")
                .getAsInt() : 1;
            mesh = json.has("mesh") ? json.get("mesh")
                .getAsString() : null;
            JsonArray palette = json.getAsJsonArray("palette");
            meshPalette = new int[palette == null ? 0 : palette.size()];
            for (int i = 0; i < meshPalette.length; i++) meshPalette[i] = palette.get(i)
                .getAsInt();
            id = json.get("id")
                .getAsString();
            kind = json.get("kind")
                .getAsString();
            axis = json.get("axis")
                .getAsString();
            if (!(kind.equals("translate") || kind.equals("rotate_y") || kind.equals("rotate_z"))
                || !(axis.equals("x") || axis.equals("y") || axis.equals("z")))
                throw new IllegalArgumentException("Unsupported machine motion " + id);
            travel = json.get("travel")
                .getAsDouble();
            periodMs = json.get("periodMs")
                .getAsLong();
            if (!Double.isFinite(travel) || Math.abs(travel) > 1 || periodMs < 2 || periodMs > 60000)
                throw new IllegalArgumentException("Machine motion range " + id);
            JsonArray pivot = json.getAsJsonArray("pivot");
            pivotX = pivot.get(0)
                .getAsDouble();
            pivotY = pivot.get(1)
                .getAsDouble();
            pivotZ = pivot.get(2)
                .getAsDouble();
            if (!Double.isFinite(pivotX) || !Double.isFinite(pivotY) || !Double.isFinite(pivotZ))
                throw new IllegalArgumentException("Machine pivot " + id);
            List<Cell> cells = new ArrayList<>();
            java.util.Set<String> unique = new java.util.HashSet<>();
            for (JsonElement value : json.getAsJsonArray("members")) {
                JsonObject cell = value.getAsJsonObject();
                Cell c = new Cell(
                    cell.get("x")
                        .getAsInt(),
                    cell.get("y")
                        .getAsInt(),
                    cell.get("z")
                        .getAsInt(),
                    cell.get("material")
                        .getAsString(),
                    cell.has("accepted") ? materials.get(
                        cell.get("accepted")
                            .getAsInt())
                        : Collections.emptySet());
                if (Math.abs(c.x) > 128 || Math.abs(c.y) > 128
                    || Math.abs(c.z) > 128
                    || !Arrays.asList("gear", "pipe", "frame", "shell", "shaft", "reviewed")
                        .contains(c.material)
                    || !unique.add(c.x + ":" + c.y + ":" + c.z))
                    throw new IllegalArgumentException("Machine member " + id);
                cells.add(c);
            }
            if (cells.isEmpty() || cells.size() > 2048)
                throw new IllegalArgumentException("Machine member count " + id);
            members = Collections.unmodifiableList(cells);
            boolean rotate = kind.startsWith("rotate_");
            List<AnimationV1.Key> keys = rotate
                ? Arrays.asList(
                    new AnimationV1.Key(0, 0, AnimationV1.Interpolation.LINEAR),
                    new AnimationV1.Key(periodMs, 360, AnimationV1.Interpolation.LINEAR))
                : Arrays.asList(
                    new AnimationV1.Key(0, 0, AnimationV1.Interpolation.SMOOTHSTEP),
                    new AnimationV1.Key(periodMs / 2, travel, AnimationV1.Interpolation.SMOOTHSTEP),
                    new AnimationV1.Key(periodMs, 0, AnimationV1.Interpolation.LINEAR));
            if (json.has("keyframes")) {
                if (rotate) throw new IllegalArgumentException("Rotation cannot override linear wrap " + id);
                keys = new ArrayList<>();
                long previous = -1;
                for (JsonElement element : json.getAsJsonArray("keyframes")) {
                    JsonArray pair = element.getAsJsonArray();
                    long time = pair.get(0)
                        .getAsLong();
                    double value = pair.get(1)
                        .getAsDouble();
                    if (time <= previous || time < 0
                        || time > periodMs
                        || !Double.isFinite(value)
                        || value < Math.min(0, travel)
                        || value > Math.max(0, travel)) throw new IllegalArgumentException("Machine keyframe " + id);
                    keys.add(new AnimationV1.Key(time, value, AnimationV1.Interpolation.SMOOTHSTEP));
                    previous = time;
                }
                if (keys.size() < 2 || previous != periodMs
                    || json.getAsJsonArray("keyframes")
                        .get(0)
                        .getAsJsonArray()
                        .get(0)
                        .getAsLong() != 0)
                    throw new IllegalArgumentException("Machine keyframe period " + id);
            }
            curve = new AnimationV1.Document(
                "gtsr:" + id,
                0,
                periodMs,
                0,
                Collections.singletonList(
                    new AnimationV1.Track(
                        "motion",
                        id,
                        rotate ? AnimationV1.Property.ROTATION_DEGREES
                            : axis.equals("x") ? AnimationV1.Property.X
                                : axis.equals("y") ? AnimationV1.Property.Y : AnimationV1.Property.Z,
                        keys)),
                Collections.emptyList(),
                Collections.emptySet());
        }

        /** Translation is in blocks; rotation is explicitly converted from Core degrees to radians. */
        public double sample(long decorativeMs) {
            double scalar = Sampler.sampleTrack(curve, 0, Math.floorMod(decorativeMs, periodMs));
            return kind.startsWith("rotate_") ? rotationSign * Math.toRadians(scalar) : scalar;
        }
    }

    private static Map<String, MachineVisualDefinition> load() {
        try (InputStream stream = MachineVisualDefinition.class
            .getResourceAsStream("/assets/gtsr/machinevisual/motions.json")) {
            if (stream == null) throw new IllegalStateException("Missing packaged machine motions");
            byte[] bytes = com.google.common.io.ByteStreams.toByteArray(stream);
            JsonObject root = new JsonParser()
                .parse(new InputStreamReader(new java.io.ByteArrayInputStream(bytes), StandardCharsets.UTF_8))
                .getAsJsonObject();
            if (root.get("schema")
                .getAsInt() != 1) throw new IllegalArgumentException("Machine motion schema");
            Map<String, MachineVisualDefinition> result = new LinkedHashMap<>();
            for (JsonElement item : root.getAsJsonArray("definitions")) {
                JsonObject json = item.getAsJsonObject();
                long revision = java.nio.ByteBuffer.wrap(
                    MessageDigest.getInstance("SHA-256")
                        .digest(
                            json.toString()
                                .getBytes(StandardCharsets.UTF_8)))
                    .getLong();
                String id = json.get("id")
                    .getAsString();
                JsonArray layers = json.getAsJsonArray("shapeLayers"), offsets = json.getAsJsonArray("offset");
                String[][] shape = new String[layers.size()][];
                int[] offset = { offsets.get(0)
                    .getAsInt(),
                    offsets.get(1)
                        .getAsInt(),
                    offsets.get(2)
                        .getAsInt() };
                int width = -1, depth = -1;
                for (int y = 0; y < shape.length; y++) {
                    JsonArray rows = layers.get(y)
                        .getAsJsonArray();
                    if (depth < 0) depth = rows.size();
                    if (depth != rows.size()) throw new IllegalArgumentException("Machine shape depth " + id);
                    shape[y] = new String[depth];
                    for (int z = 0; z < depth; z++) {
                        shape[y][z] = rows.get(z)
                            .getAsString();
                        if (width < 0) width = shape[y][z].length();
                        if (width != shape[y][z].length())
                            throw new IllegalArgumentException("Machine shape width " + id);
                    }
                }
                List<Group> groups = new ArrayList<>();
                for (JsonElement group : json.getAsJsonArray("groups")) groups.add(new Group(group.getAsJsonObject()));
                if (groups.size() > 8 || result.containsKey(id))
                    throw new IllegalArgumentException("Machine groups " + id);
                result.put(
                    id,
                    new MachineVisualDefinition(
                        id,
                        revision,
                        groups,
                        shape,
                        offset,
                        -offset[0],
                        offset[1] - shape.length + 1,
                        -offset[2],
                        width - offset[0],
                        offset[1] + 2,
                        depth - offset[2]));
            }
            return Collections.unmodifiableMap(result);
        } catch (java.io.IOException | java.security.NoSuchAlgorithmException error) {
            throw new IllegalStateException("Unable to read packaged machine motions", error);
        }
    }
}
