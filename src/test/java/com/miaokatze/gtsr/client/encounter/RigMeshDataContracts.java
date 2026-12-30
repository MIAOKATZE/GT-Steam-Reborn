// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.TechniqueSlots;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;

/** Standalone Java8 contracts. Expected model streams come from an independent source-OBJ oracle. */
public final class RigMeshDataContracts {

    private interface Action {

        void run() throws Exception;
    }

    private static void rejected(String name, Action action) throws Exception {
        try {
            action.run();
        } catch (IOException expected) {
            com.miaokatze.gtsr.ContractSupport.recordCheck();
            return;
        }
        throw new AssertionError("Accepted invalid input: " + name);
    }

    private static RigMeshData obj(String text) throws IOException {
        return RigMeshData.readObj(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    private static byte[] compiled(RigMeshData mesh) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        mesh.writeCompiled(out);
        return out.toByteArray();
    }

    private static RigMeshData binary(byte[] bytes) throws IOException {
        return RigMeshData.readCompiled(new ByteArrayInputStream(bytes));
    }

    private static String hex(byte[] data) {
        StringBuilder out = new StringBuilder();
        for (byte b : data) out.append(String.format("%02x", b & 255));
        return out.toString();
    }

    private static String resolvedDigest(RigMeshData mesh) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(buffer);
        double[] p = mesh.positions(), uv = mesh.texCoords();
        for (Map.Entry<String, int[]> group : mesh.groups()
            .entrySet()) {
            byte[] name = group.getKey()
                .getBytes(StandardCharsets.UTF_8);
            out.writeInt(name.length);
            out.write(name);
            out.writeInt(group.getValue().length / 2);
            int[] corners = group.getValue();
            for (int i = 0; i < corners.length; i += 2) {
                int vi = corners[i] * 3, ti = corners[i + 1] * 2;
                out.writeLong(Double.doubleToRawLongBits(p[vi]));
                out.writeLong(Double.doubleToRawLongBits(p[vi + 1]));
                out.writeLong(Double.doubleToRawLongBits(p[vi + 2]));
                out.writeLong(Double.doubleToRawLongBits(uv[ti]));
                out.writeLong(Double.doubleToRawLongBits(uv[ti + 1]));
            }
        }
        out.close();
        return hex(digest.digest(buffer.toByteArray()));
    }

    private static void exact(double[] actual, double[] expected, String name) {
        check(actual.length == expected.length, name + " length");
        for (int i = 0; i < actual.length; i++)
            check(Double.doubleToRawLongBits(actual[i]) == Double.doubleToRawLongBits(expected[i]), name + " bit " + i);
    }

    private static String fixture() {
        return "# Hand-authored unit square: no production parser provides these expectations\n"
            + "v -0.0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\n"
            + "vt 0 0\nvt 1 0\nvt 1 1\nvt 0 1\n"
            + "vn 0 0 1\nusemtl ignored\ng first\ng second\nf 1/1/9 2/2/9 3/3/9 4/4/9\n"
            + "g first\nf -4/-4 -2/-2 -1/-1 # Negative indices resolve at the face\n";
    }

    private static void fixtures() throws Exception {
        RigMeshData mesh = obj(fixture());
        for (RigMeshData value : new RigMeshData[] { mesh, binary(compiled(mesh)) }) {
            exact(value.positions(), new double[] { -0.0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0 }, "literal positions");
            exact(value.texCoords(), new double[] { 0, 1, 1, 1, 1, 0, 0, 0 }, "literal flipped UV");
            check(
                value.groups()
                    .keySet()
                    .toString()
                    .equals("[second, first]"),
                "First face order, not declaration order");
            check(
                Arrays.equals(
                    value.groups()
                        .get("second"),
                    new int[] { 0, 0, 1, 1, 2, 2, 0, 0, 2, 2, 3, 3 }),
                "Literal quad fan");
            check(
                Arrays.equals(
                    value.groups()
                        .get("first"),
                    new int[] { 0, 0, 2, 2, 3, 3 }),
                "Literal negative-index triangle");
            check(value.triangles() == 3, "Literal triangle count");
            check(
                value.retainedPrimitiveBytes() == 8L * 20 + 4L * 18 + 4L * 2 + 32,
                "Exact retained primitive payload");
        }
        check(Arrays.equals(compiled(mesh), compiled(binary(compiled(mesh)))), "Deterministic re-encode");
        byte[] digest = mesh.sourceSha256();
        digest[0] ^= 1;
        check(!Arrays.equals(digest, mesh.sourceSha256()), "Provenance digest is defensive");
        check(mesh.groups() == mesh.groups(), "Cached group view avoids per-frame map allocation");
        try {
            mesh.groups()
                .clear();
            throw new AssertionError("Mutable group view");
        } catch (UnsupportedOperationException expected) {
            com.miaokatze.gtsr.ContractSupport.recordCheck();
        }
        for (String ending : new String[] { "\r", "\r\n" }) check(
            resolvedDigest(obj(fixture().replace("\n", ending))).equals(resolvedDigest(mesh)),
            "OBJ line ending " + ending.length());
        String[] bad = { "", "v 0 0 0\n", fixture().replace("-0.0", "NaN"), fixture().replace("-0.0", "Infinity"),
            fixture().replace("-0.0", "1000000001"), fixture().replace("vt 0 0", "vt 1000001 0"),
            fixture().replace("vt 0 0", "vt 0 NaN"), fixture().replace("1/1/9", "0/1/9"),
            fixture().replace("1/1/9", "9/1/9"), fixture().replace("1/1/9", "-9/1/9"),
            fixture().replace("1/1/9", "1/0/9"), fixture().replace("1/1/9", "1/9/9"),
            fixture().replace("1/1/9", "1//9"), fixture().replace("f 1/1/9 2/2/9 3/3/9 4/4/9", "f 1/1 2/2"),
            fixture().replace("v 1 1 0", "v 2 0 0"), fixture().replace("g second", "g"),
            fixture().replace("g second", "g " + repeat('x', 1025)) };
        for (int i = 0; i < bad.length; i++) {
            final String text = bad[i];
            rejected("OBJ fixture " + i, () -> obj(text));
        }
        rejected("Invalid UTF8", () -> RigMeshData.readObj(new ByteArrayInputStream(new byte[] { (byte) 0xc3, 0x28 })));
        rejected("Line limit", () -> obj("#" + repeat('x', RigMeshData.MAX_LINE_CHARS + 1)));
        rejected("Input byte limit", () -> RigMeshData.readObj(new InputStream() {

            private long left = RigMeshData.MAX_INPUT_BYTES + 1L;
            private int column;

            public int read() {
                if (left-- <= 0) return -1;
                return column++ % 64 == 63 ? '\n' : '#';
            }
        }));
    }

    private static String repeat(char c, int count) {
        char[] text = new char[count];
        Arrays.fill(text, c);
        return new String(text);
    }

    private static void varint(DataOutputStream out, int value) throws IOException {
        do {
            int next = value & 127;
            value >>>= 7;
            out.writeByte(next | (value == 0 ? 0 : 128));
        } while (value != 0);
    }

    /** Literal unit triangle, raw scalars 0 and 1. Independent of the production writer. */
    private static void header(DataOutputStream out, int version) throws IOException {
        out.writeInt(0x4753524d);
        out.writeByte(version);
        out.write(new byte[32]);
        varint(out, 2);
        out.writeLong(0);
        out.writeLong(0x3ff0000000000000L);
        varint(out, 3);
        for (int n : new int[] { 0, 0, 0, 1, 0, 0, 0, 1, 0 }) varint(out, n);
        varint(out, 3);
        for (int n : new int[] { 0, 1, 1, 1, 0, 0 }) varint(out, n);
    }

    private static byte[] literalBinary(int vertexIndex, boolean degenerate, boolean duplicateGroup)
        throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        header(out, 1);
        varint(out, duplicateGroup ? 2 : 1);
        for (int g = 0; g < (duplicateGroup ? 2 : 1); g++) {
            varint(out, 4);
            out.writeBytes("root");
            varint(out, 1);
            varint(out, 3);
            for (int n : new int[] { vertexIndex, 0, 1, 1, degenerate ? 1 : 2, 2 }) varint(out, n);
        }
        out.close();
        return bytes.toByteArray();
    }

    private static void splitPlanes() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        header(out, 2);
        varint(out, 2);
        varint(out, 4);
        out.writeBytes("root");
        for (int n : new int[] { 2, 3, 3 }) varint(out, n);
        varint(out, 4);
        out.writeBytes("leaf");
        for (int n : new int[] { 1, 3 }) varint(out, n);
        int start = bytes.size();
        // Position groups [0 1 2, 1 0 2] [0 2 1]. UV groups [2 1 0, 1 2 1] [0 1 2].
        out.write(new byte[] { 0, 2, 2, 1, 1, 4, 0, 4, 1 });
        out.write(new byte[] { 4, 1, 1, 2, 2, 1, 0, 2, 2 });
        byte[] good = bytes.toByteArray();
        RigMeshData model = binary(good);
        check(
            Arrays.equals(
                model.groups()
                    .get("root"),
                new int[] { 0, 2, 1, 1, 2, 0, 1, 1, 0, 2, 2, 1 }),
            "Deltas continue across polygon boundaries in both planes");
        check(
            Arrays.equals(
                model.groups()
                    .get("leaf"),
                new int[] { 0, 0, 2, 1, 1, 2 }),
            "Position and UV accumulators reset at each group");
        check(Arrays.equals(compiled(model), good), "Canonical independent v2 fixture");
        for (int i = 0; i < good.length; i++) {
            byte[] cut = Arrays.copyOf(good, i);
            rejected("V2 truncation " + i, () -> binary(cut));
        }
        rejected("V2 trailing data", () -> binary(Arrays.copyOf(good, good.length + 1)));
        for (int[] mutation : new int[][] { { 0, 1 }, { 3, 2 }, { 2, 0 }, { 9, 1 }, { 10, 2 }, { 15, 1 } }) {
            byte[] invalid = good.clone();
            invalid[start + mutation[0]] = (byte) mutation[1];
            rejected("Bad plane index or degenerate fan " + mutation[0], () -> binary(invalid));
        }
        byte[] noncanonical = good.clone();
        noncanonical[start] = (byte) 128;
        noncanonical[start + 1] = 0;
        rejected("V2 overlong zero", () -> binary(noncanonical));
    }

    private static void malformedBinary() throws Exception {
        byte[] good = literalBinary(0, false, false);
        RigMeshData mesh = binary(good);
        exact(mesh.positions(), new double[] { 0, 0, 0, 1, 0, 0, 0, 1, 0 }, "Independent binary position table");
        exact(mesh.texCoords(), new double[] { 0, 1, 1, 1, 0, 0 }, "Independent binary UV table");
        check(mesh.triangles() == 1, "Independent binary triangle");
        byte[] upgraded = compiled(mesh);
        check(upgraded[4] == 2 && resolvedDigest(binary(upgraded)).equals(resolvedDigest(mesh)), "V1 to V2");
        for (int i = 0; i < good.length; i++) {
            final byte[] cut = Arrays.copyOf(good, i);
            rejected("Truncation " + i, () -> binary(cut));
        }
        byte[] magic = good.clone();
        magic[0] = 0;
        rejected("Magic", () -> binary(magic));
        byte[] version = good.clone();
        version[4] = 3;
        rejected("Version", () -> binary(version));
        byte[] trailing = Arrays.copyOf(good, good.length + 1);
        rejected("Trailing byte", () -> binary(trailing));
        rejected("Vertex index bounds", () -> binary(literalBinary(3, false, false)));
        rejected("Degenerate triangle", () -> binary(literalBinary(0, true, false)));
        rejected("Duplicate groups", () -> binary(literalBinary(0, false, true)));
        byte[] nan = good.clone();
        Arrays.fill(nan, 38, 46, (byte) 0xff);
        rejected("Nonfinite scalar", () -> binary(nan));
        byte[] noncanonical = new byte[good.length + 1];
        System.arraycopy(good, 0, noncanonical, 0, 37);
        noncanonical[37] = (byte) 0x82;
        noncanonical[38] = 0;
        System.arraycopy(good, 38, noncanonical, 39, good.length - 38);
        rejected("Noncanonical varint", () -> binary(noncanonical));
        byte[] overflow = Arrays.copyOf(good, 43);
        Arrays.fill(overflow, 37, 43, (byte) 0xff);
        rejected("Overflow varint", () -> binary(overflow));
    }

    private static void resourceReload() throws Exception {
        String base = "gtsr:liminal/test/models/";
        String rig = "{\"groups\":[{\"name\":\"first\"},{\"name\":\"second\"}],"
            + "\"animations\":{\"idle\":{\"frames\":5}},\"emissive_groups\":[\"second\"]}";
        Map<String, byte[]> pack = new HashMap<>();
        pack.put(base + "rig_animation.json", rig.getBytes(StandardCharsets.UTF_8));
        pack.put(base + "test.rigmesh", compiled(obj(fixture())));
        int[] reads = { 0 };
        RigAsset.Opener resources = path -> {
            if (path.getResourcePath()
                .endsWith(".rigmesh")) reads[0]++;
            byte[] data = pack.get(path.toString());
            if (data == null) throw new FileNotFoundException(path.toString());
            return new ByteArrayInputStream(data);
        };
        RigRepository repository = new RigRepository(code -> new RigAsset("gtsr", code, resources));
        RigAsset original = repository.get("test");
        check(original.triangles == 3 && reads[0] == 1, "missing override uses compiled mesh");
        String texture = "gtsr:liminal/test/textures/model/test.png";
        pack.put(texture, new byte[] { 1 });
        repository.onResourceManagerReload(null);
        RigAsset skin = repository.get("test");
        check(texture.equals(skin.texture.toString()) && skin.triangles == 3, "skin stays with TextureManager");
        pack.put(
            base + "rig_animation.json",
            rig.replace("idle", "walk")
                .getBytes(StandardCharsets.UTF_8));
        repository.onResourceManagerReload(null);
        RigAsset animation = repository.get("test");
        check(
            animation.hasClip("walk") && !animation.hasClip("idle") && original.hasClip("idle"),
            "animation-only reload does not mutate previous rig");
        pack.put(
            base + "test.obj",
            fixture().replace(" 4/4/9", "")
                .getBytes(StandardCharsets.UTF_8));
        repository.onResourceManagerReload(null);
        RigAsset override = repository.get("test");
        check(override.triangles == 2 && reads[0] == 3, "source overrides binary");
        pack.put(base + "test.obj", new byte[] { 0 });
        repository.onResourceManagerReload(null);
        rejected("bad OBJ must fail", () -> new RigAsset("gtsr", "test", resources));
        check(repository.get("test") == override && reads[0] == 3, "bad OBJ keeps previous, never opens binary");
        pack.remove(base + "test.obj");
        pack.put(base + "rig_animation.json", rig.getBytes(StandardCharsets.UTF_8));
        check(repository.get("test") == override, "failed refresh does not retry each frame");
        repository.onResourceManagerReload(null);
        RigAsset restored = repository.get("test");
        check(restored.triangles == 3 && restored.hasClip("idle") && reads[0] == 4, "default restored");
        String bones = "{\"groups\":[{\"name\":\"first\"},{\"name\":\"second\"},{\"name\":\"eye__glow\"}],"
            + "\"animations\":{}";
        for (String lights : new String[] { null, "[]", "[\"second\"]" }) {
            String json = bones + (lights == null ? "" : ",\"emissive_groups\":" + lights) + "}";
            pack.put(base + "rig_animation.json", json.getBytes(StandardCharsets.UTF_8));
            repository.onResourceManagerReload(null);
            RigAsset reloaded = repository.get("test");
            check(reloaded.isEmissive("eye__glow") == !"[]".equals(lights), "An empty list clears legacy glow");
            check(reloaded.isEmissive("second") == "[\"second\"]".equals(lights), "Explicit emissive bone");
        }
    }

    private static void formClock() {
        int span = BossVitality.SHIFT_TICKS;
        for (int phase = 2; phase <= 4; phase++) {
            double start = BossRigMotion.formTick(phase - 1, 0, 0);
            for (int half = 0; half <= span * 2; half++) {
                double time = BossRigMotion.formTick(phase, span - half / 2, (half % 2) * .5F);
                check(time == start + half * .5, "Continuous form after tracking or rejoining");
            }
            check(BossRigMotion.formTick(phase, 0, .75F) == start + span, "Hold form between attacks");
        }
    }

    private static void animationContracts(String code, byte[] source, Path resources) throws IOException {
        RigAsset asset = new RigAsset(
            "gtsr",
            code,
            path -> path.getResourcePath()
                .endsWith(".obj")
                    ? new ByteArrayInputStream(source)
                    : Files.newInputStream(
                        resources.resolve(
                            path.getResourcePath()
                                .substring("liminal/".length()))));
        for (String clip : Arrays.asList("idle", "walk", "spawn", "attack", "death"))
            check(asset.hasClip(clip), code + " " + clip);
        boolean boss = Arrays.asList("dc-02", "dc-08", "dc-10", "do-02")
            .contains(code);
        check(asset.hasClip("combat_forms") == boss, code + " combat form binding");
        if (code.startsWith("dr-") || code.startsWith("di-")) {
            check(asset.hasCornerShading(), code + " AO provenance and shape");
            check(!asset.rig.has("emissive_uv_offsets"), code + " lamps stay inside the packed chart");
            check(asset.radiance("", 0) == .64F, code + " rest intensity");
            if (code.startsWith("di-")) check(asset.frames("stagger") == 12, code + " recoil");
            if (code.equals("di-10")) {
                check(asset.frames("mirror_return") == 11, "Shield return until recovery");
                check(asset.radiance("mirror_return", 8) == 1, "Counter flash reaches the bolt");
            }
        }
        for (Map.Entry<String, JsonElement> entry : asset.rig.getAsJsonObject("animations")
            .entrySet()) {
            String name = entry.getKey();
            JsonObject clip = entry.getValue()
                .getAsJsonObject();
            int frames = clip.get("frames")
                .getAsInt();
            boolean forms = name.equals("combat_forms");
            int span = BossVitality.SHIFT_TICKS;
            if (forms) check(
                frames == 3 * span && !clip.get("loop")
                    .getAsBoolean(),
                code + " finite morph timeline");
            Set<Integer> differentPairs = new LinkedHashSet<>();
            for (JsonElement element : clip.getAsJsonArray("tracks")) {
                JsonObject track = element.getAsJsonObject();
                String group = RigAsset.text(track, "group", "");
                check(asset.groups.containsKey(group), code + " " + name + " " + group);
                JsonArray keys = track.getAsJsonArray("keys");
                double previous = -1;
                for (JsonElement key : keys) {
                    double t = key.getAsJsonArray()
                        .get(0)
                        .getAsDouble();
                    check(t >= 0 && t <= frames && t > previous, code + " " + name + " key order " + group);
                    if (RigAsset.text(track, "channel", "")
                        .startsWith("vis")) {
                        double v = key.getAsJsonArray()
                            .get(1)
                            .getAsDouble();
                        check(v == 0 || v == 1, code + " binary visibility " + group);
                    }
                    previous = t;
                }
                if (!forms) continue;
                boolean step = RigAsset.text(track, "channel", "")
                    .startsWith("vis");
                for (int from = 0; from < 3; from++) {
                    for (int to = from + 1; to < 4; to++) {
                        if (RigAsset.sample(keys, from * span, step) != RigAsset.sample(keys, to * span, step))
                            differentPairs.add(from * 4 + to);
                    }
                }
            }
            if (forms) check(differentPairs.size() == 6, code + " four distinct forms");
        }
        if (boss) {
            check(asset.hasClip("exposed"), code + " vulnerable posture");
            Set<String> actions = new LinkedHashSet<>();
            int kind = switch (code) {
                case "dc-10" -> SceneBossSignal.KING;
                case "dc-08" -> SceneBossSignal.HIVE;
                case "dc-02" -> SceneBossSignal.FOUNDRY;
                default -> SceneBossSignal.CAUSAL_OBSERVER;
            };
            boolean hovering = kind == SceneBossSignal.CAUSAL_OBSERVER;
            // The motion layers distinguish gestures built on shared authored poses. Check every live binding.
            int gestures = 0;
            for (int id = 1; id <= TechniqueSlots.capacity(kind); id++) {
                if (!TechniqueSlots.playable(kind, id)) continue;
                String action = hovering ? ObserverClock.clip(id)
                    : code.equals("dc-10") ? BossRigMotion.kingClip(id)
                        : BossRigMotion.industrialClip(code.equals("dc-02"), id);
                check(asset.hasClip(action) && !"idle".equals(action), code + " missing skill " + id);
                check(asset.clipTime(action, 1.5) == 1.5, code + " synchronized skill " + id);
                check(TechniqueSlots.slot(kind, TechniqueSlots.book(kind, id)) == id, code + " alias " + id);
                actions.add(action);
                gestures++;
            }
            check(gestures == (kind == SceneBossSignal.HIVE ? 14 : 11), code + " gesture count");
            check(actions.size() == (hovering ? 8 : 7), code + " base poses " + actions);
            if (hovering) {
                String part = "aperture__glow";
                String death = "death_a";
                check(asset.clipTime("spawn", 300) == 120 && asset.clipTime(death, 300) == 240, code + " life cycle");
                check(!asset.visible(part, "spawn", 0, 0), code + " assembly starts hidden");
                check(asset.visible(part, "spawn", 120, 0), code + " assembly complete");
                check(!asset.visible(part, death, 240, 180), code + " assembly fully dispersed");
                for (int phase = 0; phase < 4; phase++) {
                    for (String action : actions) check(
                        asset.visible(part, action, 12, phase * BossVitality.SHIFT_TICKS),
                        code + " combat assembly " + phase + " " + action);
                }
            }
        }
        if (code.equals("do-01")) {
            // DO-01 blends the four authored gestures with independent rotation of the three open rings.
            check(asset.hasCornerShading() && asset.triangles == 15972, "Court corner map and original topology");
            check(asset.groups.size() == 32, "Court rest skeleton");
            check(asset.clipTime("spawn", 300) == 120 && asset.clipTime("death", 300) == 160, "Court life cycle");
            Set<String> gestures = new LinkedHashSet<>();
            for (int slot = 1; slot <= CourtClock.TIDE; ++slot) {
                String clip = CourtClock.clip(slot);
                check(asset.hasClip(clip) && asset.clipTime(clip, 1.5) == 1.5, "Court gesture " + slot);
                gestures.add(clip);
            }
            check(gestures.size() == 4, "Court authored layers");
            for (String ring : Arrays.asList("meridian", "horizon", "fold_axis")) {
                check("body".equals(RigAsset.text(asset.groups.get(ring), "parent", "")), "Free ring " + ring);
                for (int k = 0; k < 3; k++) {
                    String shard = ring + "_stratum_" + k, glow = shard + "__glow";
                    check(ring.equals(RigAsset.text(asset.groups.get(shard), "parent", "")), "Court shard " + shard);
                    check(
                        asset.isEmissive(glow) && shard.equals(RigAsset.text(asset.groups.get(glow), "parent", "")),
                        "Court attached light " + glow);
                    check(
                        !asset.visible(glow, "spawn", 0, -1) && asset.visible(glow, "spawn", 120, -1),
                        "Court assembly " + glow);
                    check(!asset.visible(glow, "death", 160, -1), "Court dispersal " + glow);
                    for (String clip : gestures) check(asset.visible(shard, clip, 20, -1), "Court action " + clip);
                }
            }
        }
        if (code.equals("dc-02")) {
            check(asset.hasClip("revival") && asset.clipTime("revival", 300) == 208, "Foundry awakening");
            for (String foot : Arrays.asList("foot_l", "foot_r")) check(
                "root".equals(RigAsset.text(asset.groups.get(foot), "parent", "")),
                "Foot independent of pelvic twist");
        }
        if (code.equals("dc-02") || code.equals("dc-08")) {
            String endPart = code.equals("dc-02") ? "ram_r__glow" : "royal_heart__glow";
            check(!asset.visible(endPart, "attack", 12, 120), code + " inherits closed parent");
            check(asset.visible(endPart, "attack", 12, 180), code + " terminal part survives skill change");
        }
        if (code.equals("dc-10")) {
            check(!asset.visible("astrolabe_0", "spawn", 0, 0), "Dormant throne");
            for (String bone : asset.groups.keySet())
                check(!asset.isEmissive(bone), "Throne uses world light: " + bone);
            for (String ring : Arrays.asList("vacuum_ring_0", "vacuum_ring_1")) {
                check(!asset.visible(ring, "idle", 0, 0), "Clear robe at rest");
                check(!asset.visible(ring, "royal_shock", 22, 0), "Clear robe during the palm strike");
                check(asset.visible(ring, "sound_vacuum", 31, 0), "Vacuum has its own pair of rings");
            }
        }
        if (code.equals("do-02")) {
            check(
                "aperture".equals(RigAsset.text(asset.groups.get("pupil"), "parent", ""))
                    && "pupil".equals(RigAsset.text(asset.groups.get("pupil__glow"), "parent", "")),
                "The moving pupil stays in the original iris and carries its own highlight");
            for (int i = 0; i < 8; i++) check(
                "aperture".equals(RigAsset.text(asset.groups.get("shutter_" + i), "parent", "")),
                "Shutter follows the iris " + i);
            for (String name : asset.groups.keySet()) {
                check(
                    name.matches(
                        "root|body|(aperture|pupil|shutter_[0-7])(__glow)?"
                            + "|cognition_[0-4](_(mass|membrane)_[0-3](__glow)?)?"),
                    "Eye details must follow the original segmented ring " + name);
            }
            check(asset.hasClip("projection"), "Independent story projection");
            check(!asset.visible("aperture__glow", "spawn", 0, -1), "Projection starts hidden");
            check(asset.visible("aperture__glow", "idle", 0, 120), "Third-form eye");
            check(Files.isRegularFile(resources.resolve("do-02/textures/model/do-02_alt.png")), "Counter window skin");
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3)
            throw new IllegalArgumentException("<assets/gtsr/liminal> <golden.tsv> <active-models.txt>");
        fixtures();
        malformedBinary();
        splitPlanes();
        resourceReload();
        formClock();
        Path root = Paths.get(args[0]);
        Set<String> active = new LinkedHashSet<>();
        for (String line : Files.readAllLines(Paths.get(args[2]), StandardCharsets.UTF_8)) {
            String code = line.trim();
            if (code.isEmpty() || code.startsWith("#")) continue;
            check(code.matches("(?:dr|di|dc|do)-[0-9]{2}"), "Manifest model code: " + code);
            check(active.add(code), "Manifest model is unique: " + code);
        }
        check(!active.isEmpty(), "Manifest has active models");
        Set<String> covered = new LinkedHashSet<>();
        long indexed = 0, oldPrimitive = 0, totalTriangles = 0;
        int models = 0;
        for (String line : Files.readAllLines(Paths.get(args[1]), StandardCharsets.UTF_8)) {
            if (line.trim()
                .isEmpty()) continue;
            String[] fields = line.split("\t");
            String code = fields[0];
            check(covered.add(code), code + " Independent golden is unique");
            byte[] source = Files.readAllBytes(root.resolve(code + "/models/" + code + ".obj"));
            if (active.contains(code)) animationContracts(
                code,
                source,
                Paths.get(args[2])
                    .getParent());
            check(
                hex(
                    MessageDigest.getInstance("SHA-256")
                        .digest(source)).equals(fields[1]),
                code + " Golden source identity");
            RigMeshData original = RigMeshData.readObj(new ByteArrayInputStream(source));
            RigMeshData loaded = binary(compiled(original));
            exact(loaded.positions(), original.positions(), code + " Complete position table");
            exact(loaded.texCoords(), original.texCoords(), code + " Complete UV table");
            for (Map.Entry<String, int[]> group : original.groups()
                .entrySet()) {
                check(
                    Arrays.equals(
                        group.getValue(),
                        loaded.groups()
                            .get(group.getKey())),
                    code + " Complete indices for " + group.getKey());
            }
            int faces = Integer.parseInt(fields[7]);
            for (RigMeshData value : new RigMeshData[] { original, loaded }) {
                check(resolvedDigest(value).equals(fields[2]), code + " Independent resolved xyz/UV bit/order digest");
                check(value.triangles() == Integer.parseInt(fields[3]), code + " Triangles");
                check(
                    value.groups()
                        .size() == Integer.parseInt(fields[4]),
                    code + " Group count");
                check(
                    value.positions().length == Integer.parseInt(fields[5]) * 3,
                    code + " Original vertex order retained");
                check(
                    value.texCoords().length == Integer.parseInt(fields[8]) * 2,
                    code + " Independent unique UV raw-bit pairs");
                check(hex(value.sourceSha256()).equals(fields[1]), code + " SHA provenance");
                long payload = 8L * (value.positions().length + value.texCoords().length) + 32 + faces * 4L;
                for (int[] corners : value.groups()
                    .values()) payload += corners.length * 4L;
                check(payload == value.retainedPrimitiveBytes(), code + " Primitive bytes independent arithmetic");
            }
            check(Arrays.equals(compiled(original), compiled(loaded)), code + " Stable binary roundtrip");
            indexed += loaded.retainedPrimitiveBytes();
            oldPrimitive += loaded.triangles() * 3L * 8 * 8;
            totalTriangles += loaded.triangles();
            models++;
            System.out.println(
                "MODEL " + code
                    + " triangles="
                    + loaded.triangles()
                    + " indexedPrimitiveBytes="
                    + loaded.retainedPrimitiveBytes());
        }
        check(covered.containsAll(active), "Every manifest model has an independent frozen source golden");
        check(models == 40, "All source models, including retired assets");
        check(indexed < oldPrimitive, "Retained primitive payload actually decreases");
        System.out.println(
            "PASS checks=" + checks()
                + " models="
                + models
                + " triangles="
                + totalTriangles
                + " indexedPrimitiveBytes="
                + indexed
                + " oldExpandedPrimitiveBytes="
                + oldPrimitive
                + " scope=primitive_payload_excludes_Java_headers_GL_driver_and_heap_peaks");
    }
}
