// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;
import static com.miaokatze.gtsr.ContractSupport.hex;
import static com.miaokatze.gtsr.ContractSupport.sha256Bytes;
import static com.miaokatze.gtsr.ContractSupport.unsafe;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;
import net.minecraftforge.client.model.AdvancedModelLoader;
import net.minecraftforge.client.model.IModelCustom;
import net.minecraftforge.client.model.IModelCustomLoader;
import net.minecraftforge.client.model.ModelFormatException;
import net.minecraftforge.client.model.obj.GroupObject;
import net.minecraftforge.client.model.obj.WavefrontObject;

import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponPose;
import com.miaokatze.gtsr.common.weapons.WeaponReload;
import com.miaokatze.miaokatzecore.client.miaomodel.ModelCache;

/** Runs with actual patched Minecraft/Forge classes, replacing only the Tessellator sink for event recording. */
public final class WeaponModelContracts {

    private interface Action {

        void run() throws Exception;
    }

    private WeaponModelContracts() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IOException("Usage: WeaponModelContracts <resources-root>");
        System.out.println("WEAPON CONTRACT java=" + System.getProperty("java.version"));
        for (Class<?> type : Arrays.asList(WavefrontObject.class, Vec3.class, MathHelper.class, Tessellator.class))
            System.out.println(
                "WEAPON ORACLE " + type.getName()
                    + "="
                    + type.getProtectionDomain()
                        .getCodeSource());
        RecordingTessellator recorder = new RecordingTessellator();
        Tessellator original = replaceTessellator(recorder);
        try {
            Path models = Paths.get(args[0])
                .resolve("assets/gtsr/models/weapons");
            List<Path> sources;
            try (Stream<Path> paths = Files.list(models)) {
                sources = paths.filter(
                    p -> p.toString()
                        .endsWith(".obj"))
                    .sorted()
                    .collect(Collectors.toList());
            }
            check(sources.size() == 11, "all eleven shipped weapon/heat/projectile/casing models");
            int comparisons = 0;
            check(
                ForgeWeaponModel.class.getMethod("renderAll")
                    .getDeclaringClass() == WavefrontObject.class,
                "renderAll remains inherited for existing Forge mixins");
            for (Path source : sources) {
                byte[] sourceBytes = Files.readAllBytes(source);
                WavefrontObject legacy = parse(sourceBytes);
                WeaponModelData data = ForgeWeaponModel.capture(legacy, sha256(sourceBytes));
                byte[] binary = encode(data);
                WeaponModelData decoded = WeaponModelData.readCompiled(new ByteArrayInputStream(binary));
                if (source.endsWith("lm12.obj")) {
                    assembly(
                        decoded,
                        WeaponKind.LM12,
                        "body",
                        "barrel",
                        "charging_handle",
                        "cover",
                        "magazine",
                        "belt");
                }
                if (source.endsWith("t20.obj")) {
                    assembly(
                        decoded,
                        WeaponKind.T20,
                        "body",
                        "barrel",
                        "charging_handle",
                        "cover",
                        "magazine",
                        "belt",
                        "sled");
                }
                if (source.endsWith("qlz04.obj")) {
                    assembly(
                        decoded,
                        WeaponKind.QLZ04,
                        "body",
                        "barrel",
                        "charging_handle",
                        "magazine",
                        "cradle",
                        "drum",
                        "sled");
                    drumSeat(decoded);
                }
                if (source.endsWith("bullet_he.obj")) {
                    double front = 1, back = 0;
                    for (float[] vertex : decoded.positions) {
                        double z = .13 - vertex[2] * WeaponMotion.ROUND_LENGTH_SCALE;
                        front = Math.min(z, front);
                        back = Math.max(z, back);
                        check(
                            Math.hypot(vertex[0], vertex[1] - WeaponMotion.ROUND_AXIS_Y)
                                * WeaponMotion.ROUND_RADIUS_SCALE < .044,
                            "HE shell clears the wheel bore");
                    }
                    check(front >= .008 && back > .252 && back < .26, "visible primer, fuze inside the rotor");
                }
                if (source.endsWith("containment.obj")) {
                    assembly(
                        decoded,
                        WeaponKind.CONTAINMENT,
                        "body",
                        "cell",
                        "core",
                        "rotor",
                        "wing0",
                        "wing1",
                        "wing2",
                        "wing3");
                }
                if (source.endsWith("singularity.obj")) {
                    assembly(
                        decoded,
                        WeaponKind.SINGULARITY,
                        "body",
                        "barrel",
                        "crown",
                        "keel",
                        "voidcore",
                        "horizon",
                        "critical");
                }
                check(Arrays.equals(binary, encode(decoded)), "deterministic codec " + source);
                check(Arrays.equals(sha256(sourceBytes), decoded.sourceSha256()), "source hash " + source);
                ForgeWeaponModel restored = new ForgeWeaponModel(decoded);
                check(
                    restored.vertices.size() == decoded.positions.length
                        && restored.textureCoordinates.size() == decoded.texCoords.length
                        && restored.vertexNormals.isEmpty()
                        && restored.groupObjects.size() == decoded.groupCount(),
                    "no public seed geometry remains " + source);
                if (source.endsWith("lm12.obj") || source.endsWith("t20.obj")) {
                    BeltFeed path = source.endsWith("t20.obj") ? BeltFeed.T20 : BeltFeed.LM12;
                    GroupObject round = path.cartridge(restored);
                    check(round != null && path.cartridge(legacy) != null, "complete belt cartridge " + source);
                    check(
                        Arrays
                            .equals(record(round::render, recorder), record(path.cartridge(legacy)::render, recorder)),
                        "compiled and source cartridge draw identically " + source);
                }
                int calls = compare(legacy, restored, recorder);
                comparisons += calls;
                System.out.println(
                    "WEAPON DRAW " + source.getFileName()
                        + " comparisons="
                        + calls
                        + " allSha256="
                        + hex(sha256(record(legacy::renderAll, recorder))));
            }
            // 11 renderAll, 2 batches of missing/duplicate names per model and 44 distinct part groups.
            check(comparisons == 11 + 3 * (22 + 44), "all shipped draw comparisons");
            animation();
            bulletLifecycle(models, recorder);
            fixtures(recorder);
            loading(recorder);
            defenses();
            System.out.println(
                "WEAPON CONTRACT PASS models=" + sources
                    .size() + " shippedDrawComparisons=" + comparisons + " checks=" + checks());
        } finally {
            replaceTessellator(original);
        }
    }

    private static void assembly(WeaponModelData model, WeaponKind kind, String... names) {
        List<String> parts = new ArrayList<>(Arrays.asList(names));
        for (WeaponModelData.Group group : model.groups)
            check(!group.faces.isEmpty() && parts.remove(group.name), "unique " + kind + " part " + group.name);
        check(parts.isEmpty(), "missing " + kind + " parts " + parts);
        if (kind == WeaponKind.LM12 || kind == WeaponKind.T20) coverClearance(model, kind);
        WeaponView view = new WeaponView(
            Vec3.createVectorHelper(0, 0, 0),
            Vec3.createVectorHelper(1, 0, 0),
            Vec3.createVectorHelper(0, 1, 0),
            Vec3.createVectorHelper(0, 0, -1),
            kind,
            0,
            0);
        Vec3 tip = view.muzzle(kind), grip = view.point(WeaponPose.localGrip());
        double height = 2 * Math.tan(Math.toRadians(35));
        check(
            tip.xCoord / -tip.zCoord > .04 * height && tip.yCoord / tip.zCoord > .04 * height,
            kind + " front clear of crosshair");
        check(
            tip.yCoord / tip.zCoord < .23 * height && grip.yCoord / grip.zCoord < .5 * height,
            kind + " muzzle and grip visible");
        // The front of the mesh must surround the point used by the projectile and beam.
        Vec3 muzzle = WeaponPose.localMuzzle(kind);
        float front = Float.POSITIVE_INFINITY;
        for (float[] position : model.positions) front = Math.min(front, position[2]);
        check(Math.abs(front - muzzle.zCoord) < 1E-6, kind + " muzzle plane");
        double x = 0, y = 0;
        int points = 0;
        for (float[] position : model.positions) {
            if (position[2] != front) continue;
            x += position[0];
            y += position[1];
            points++;
        }
        check(
            points > 0 && Math.abs(x / points - muzzle.xCoord) < 1E-6 && Math.abs(y / points - muzzle.yCoord) < 1E-6,
            kind + " axis");
    }

    private static void coverClearance(WeaponModelData model, WeaponKind kind) {
        double belt = Double.NEGATIVE_INFINITY, lip = Double.NEGATIVE_INFINITY;
        for (WeaponModelData.Group group : model.groups) {
            if (!group.name.equals("belt") && !group.name.equals("cover")) continue;
            for (WeaponModelData.Polygon face : group.faces) for (int index : face.positions) {
                double z = model.positions[index][2];
                if (group.name.equals("belt")) belt = Math.max(belt, z - .1);
                else lip = Math.max(lip, z);
            }
        }
        for (int frame = 0; frame <= kind.reloadTicks * 8; frame++) {
            FeedMotion m = new FeedMotion(kind, 0, false, kind.reloadTicks, frame / 8F);
            if (m.tick < 3 || m.tick > m.latch - 2 || m.tick > m.open && m.tick < m.seat + 4) continue;
            WeaponMotion.Arm arm = WeaponMotion.LEFT;
            double front = arm.end(m.hand()).zCoord
                - 2 * WeaponMotion.Arm.PIXEL * (Math.abs(arm.x.zCoord) + Math.abs(arm.z.zCoord));
            check(front > belt && front < lip, kind + " palm on rear lip, clear of cartridges");
        }
    }

    private static void animation() {
        for (WeaponKind kind : WeaponKind.values()) {
            Vec3 world = Vec3.createVectorHelper(.46, -.68, 1.3), view = Vec3.createVectorHelper(.18, -.2, 1);
            check(
                WeaponView.flight(world, world, view, kind, 0, 0)
                    .squareDistanceTo(view) < 1e-10,
                kind + " shot origin");
            check(WeaponView.flight(world, world, view, kind, 0, 4) == world, kind + " shot rejoins flight");
        }
        for (WeaponKind kind : new WeaponKind[] { WeaponKind.LM12, WeaponKind.T20, WeaponKind.QLZ04 }) {
            for (int mode = 0; mode < WeaponMode.count(kind); mode++) {
                feedExchange(kind, mode, false);
                if (kind == WeaponKind.QLZ04) feedExchange(kind, mode, true);
            }
        }
        for (int shots = 1; shots <= 8; shots++) {
            check(WeaponMotion.drum(8 - shots, 0) == WeaponMotion.drum(9 - shots, 3), "continuous indexing");
            check(WeaponMotion.drum(8 - shots, 3) == -45 * shots, "one chamber per shot");
        }
    }

    private static void feedExchange(WeaponKind kind, int mode, boolean swap) {
        int duration = WeaponReload.duration(kind, mode, 0, 60);
        for (int frame = 0; frame <= duration * 10; frame++) {
            FeedMotion motion = new FeedMotion(kind, mode, swap, duration, frame / 10F);
            Vec3 old = motion.outgoing(), next = motion.incoming();
            check(motion.fromWheel != motion.wheel == swap, "matching outgoing and incoming feed types");
            if (old != null && motion.tumble() == 0 && kind == WeaponKind.QLZ04)
                check(old.zCoord == 0, "withdraw between seats before turning");
            if (next != null && motion.tick >= motion.seat)
                check(next.lengthVector() < 1e-8 && motion.cant() == 0, "replacement seats on payment");
            if (old != null && next != null) check(old.squareDistanceTo(next) > .12, "independent magazine paths");
            if (motion.tick == duration) check(motion.cover() == 0 && motion.bolt() == 0, "latched after reload");
        }
    }

    private static void drumSeat(WeaponModelData model) {
        Vec3 muzzle = WeaponPose.localMuzzle(WeaponKind.QLZ04);
        double inner = 1, outer = 0, ceiling = 1, axle = 0, boxTop = -1;
        int bodySeats = 0, cradleSeats = 0, boxSeats = 0;
        for (WeaponModelData.Group group : model.groups) {
            boolean wheel = group.name.equals("drum"), carrier = group.name.equals("cradle");
            boolean box = group.name.equals("magazine");
            for (WeaponModelData.Polygon face : group.faces) {
                double minX = 2, maxX = -2, minY = 2, maxY = -2, minZ = 2, maxZ = -2, farthest = 0;
                for (int index : face.positions) {
                    float[] point = model.positions[index];
                    double x = point[0], y = point[1], z = point[2];
                    minX = Math.min(x, minX);
                    maxX = Math.max(x, maxX);
                    minY = Math.min(y, minY);
                    maxY = Math.max(y, maxY);
                    minZ = Math.min(z, minZ);
                    maxZ = Math.max(z, maxZ);
                    double r = Math.hypot(x - WeaponMotion.DRUM_X, y - WeaponMotion.DRUM_Y);
                    farthest = Math.max(farthest, r);
                    if (wheel) inner = Math.min(inner, r);
                    int end = z == 0 ? 1 : z == .26F ? 2 : 0;
                    if (r < .08) {
                        if (group.name.equals("body")) bodySeats |= end;
                        if (carrier) cradleSeats |= end;
                        if (box) boxSeats |= end;
                    }
                }
                if (wheel) {
                    check(minZ >= .008F && maxZ <= .252F, "rotor between bearing faces");
                    outer = Math.max(outer, farthest);
                } else if (carrier || box) {
                    check(minZ >= 0 && maxZ <= .26F, "feed inside split receiver");
                    if (box) boxTop = Math.max(boxTop, maxY);
                    else if (maxZ >= .008F && minZ <= .252F) axle = Math.max(axle, farthest);
                } else {
                    // Bounding every face lets us include all intermediate angles and the whole side slide.
                    if (maxZ > 0 && minZ < .26F) ceiling = Math.min(ceiling, minY);
                    if (minZ < .26F) {
                        double dx = Math.max(0, Math.max(minX - muzzle.xCoord, muzzle.xCoord - maxX));
                        double dy = Math.max(0, Math.max(minY - muzzle.yCoord, muzzle.yCoord - maxY));
                        check(Math.hypot(dx, dy) > .044, "clear sightline through the front housing");
                    }
                }
            }
        }
        check(bodySeats == 3 && cradleSeats == 3 && boxSeats == 3, "both feeds mate with both receiver seats");
        check(axle > .032 && inner * Math.cos(Math.PI / 16) - axle > .002, "pivot clears wheel bore");
        check(ceiling - Math.max(WeaponMotion.DRUM_Y + outer, boxTop) > .008, "full sweep and reload clearance");
        for (int step = 0; step < 8; step++) {
            double angle = Math.toRadians(WeaponMotion.drum(8 - step, 3));
            for (float plane : new float[] { .008F, .252F }) {
                double sumX = 0, sumY = 0;
                int count = 0;
                for (float[] p : model.positions) {
                    if (p[2] != plane) continue;
                    double x = p[0] - WeaponMotion.DRUM_X, y = p[1] - WeaponMotion.DRUM_Y;
                    double dx = x * Math.cos(angle) - y * Math.sin(angle) + WeaponMotion.DRUM_X - muzzle.xCoord;
                    double dy = x * Math.sin(angle) + y * Math.cos(angle) + WeaponMotion.DRUM_Y - muzzle.yCoord;
                    if (Math.hypot(dx, dy) > .02) continue;
                    sumX += dx;
                    sumY += dy;
                    count++;
                }
                check(count == 8 && Math.hypot(sumX, sumY) / count < 1E-6, "indexed marker on muzzle axis " + step);
            }
        }
    }

    private static void bulletLifecycle(Path models, RecordingTessellator recorder) throws Exception {
        ResourceLocation bullet = new ResourceLocation("gtsr:models/weapons/bullet.obj");
        byte[] expected = record(parse(Files.readAllBytes(models.resolve("bullet.obj")))::renderAll, recorder);
        List<IModelCustom> released = new ArrayList<>();
        ModelCache<ResourceLocation, IModelCustom> cache = new ModelCache<>(1, released::add);
        int[] reads = { 0 };
        WeaponModelLoader.Opener pack = path -> {
            if (path.equals(bullet)) throw new FileNotFoundException();
            reads[0]++;
            InputStream stream = WeaponModelContracts.class
                .getResourceAsStream("/assets/" + path.getResourceDomain() + "/" + path.getResourcePath());
            if (stream == null) throw new FileNotFoundException(path.toString());
            return stream;
        };
        for (int generation = 0; generation < 21; generation++) {
            IModelCustom shared = cache.getOrLoad(bullet, key -> WeaponModelLoader.load(key, pack));
            check(Arrays.equals(expected, record(shared::renderAll, recorder)), "compiled bullet draw after reload");
            for (int frame = 0; frame < 300; frame++) {
                check(cache.getOrLoad(bullet, key -> WeaponModelLoader.load(key, pack)) == shared, "shared bullet");
            }
            check(reads[0] == generation + 1 && released.size() == generation, "one decode per generation");
            cache.invalidateAll();
        }
        cache.clear();
        check(released.size() == 21 && cache.size() == 0, "all bullet generations released");
    }

    private static int compare(WavefrontObject legacy, WavefrontObject compiled, RecordingTessellator recorder)
        throws Exception {
        check(Arrays.equals(record(legacy::renderAll, recorder), record(compiled::renderAll, recorder)), "renderAll");
        int comparisons = 1;
        List<String[]> names = new ArrayList<>();
        names.add(new String[] { "missing" });
        names.add(new String[] { "body", "BARREL", "body" });
        for (GroupObject group : legacy.groupObjects) names.add(new String[] { group.name.toUpperCase(Locale.ROOT) });
        for (String[] selected : names) {
            check(
                Arrays.equals(
                    record(() -> legacy.renderOnly(selected), recorder),
                    record(() -> compiled.renderOnly(selected), recorder)),
                "renderOnly " + Arrays.toString(selected));
            check(
                Arrays.equals(
                    record(() -> legacy.renderPart(selected[0]), recorder),
                    record(() -> compiled.renderPart(selected[0]), recorder)),
                "renderPart " + selected[0]);
            check(
                Arrays.equals(
                    record(() -> legacy.renderAllExcept(selected), recorder),
                    record(() -> compiled.renderAllExcept(selected), recorder)),
                "renderAllExcept " + Arrays.toString(selected));
            comparisons += 3;
        }
        return comparisons;
    }

    private static void fixtures(RecordingTessellator recorder) throws Exception {
        String base = "v -0.0 0.00000001 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\n"
            + "vt 0.00000001 0.0 0.5\nvt 1.0 0.0 0.0\nvt 1.0 1.0 0.0\nvt 0.0 1.0 0.0\n"
            + "vn 0 1 0\ns 1\nmtllib ignored.mtl\nusemtl ignored\n";
        for (String faces : Arrays.asList(
            "o body\nf 1/1/1 2/2/1 3/3/1\ng body\nf 1//1 3//1 4//1\ng empty\n",
            "f 1 2 3 4\ng quads\nf 1/1 2/2 3/3 4/4\n",
            "g triangles\nf 1/1 2/2 3/3\ng quads\nf 1/1 2/2 3/3 4/4\n")) {
            byte[] source = (base + faces).getBytes(StandardCharsets.UTF_8);
            WavefrontObject legacy = parse(source);
            ForgeWeaponModel restored = new ForgeWeaponModel(
                WeaponModelData
                    .readCompiled(new ByteArrayInputStream(encode(ForgeWeaponModel.capture(legacy, sha256(source))))));
            compare(legacy, restored, recorder);
        }
    }

    private static void loading(RecordingTessellator recorder) throws Exception {
        ResourceLocation path = new ResourceLocation("gtsr", "models/weapons/fixture.obj");
        byte[] source = "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n".getBytes(StandardCharsets.US_ASCII);
        byte[] binary = encode(ForgeWeaponModel.capture(parse(source), sha256(source)));
        int[] opens = { 0 };
        IModelCustom override = WeaponModelLoader.load(path, location -> {
            opens[0]++;
            check(location.equals(path), "OBJ checked first");
            return new ByteArrayInputStream(source);
        });
        check(opens[0] == 1 && override.getClass() == WavefrontObject.class, "present OBJ uses original Forge parser");
        IModelCustom bundled = WeaponModelLoader.load(path, location -> {
            if (location.equals(path)) throw new FileNotFoundException();
            check(
                location.getResourcePath()
                    .equals("models/weapons/fixture.weaponmesh"),
                "compiled path");
            return new ByteArrayInputStream(binary);
        });
        check(bundled instanceof ForgeWeaponModel, "missing OBJ selects compiled model");
        Field sourceName = com.miaokatze.gtsr.ContractSupport.field(WavefrontObject.class, "fileName");
        check(
            sourceName.get(bundled)
                .equals(path.toString()),
            "compiled model retains original source identity");
        check(
            Arrays.equals(record(override::renderAll, recorder), record(bundled::renderAll, recorder)),
            "loader draw stream");
        opens[0] = 0;
        modelRejected("bad OBJ does not fall back", () -> WeaponModelLoader.load(path, location -> {
            opens[0]++;
            return new ByteArrayInputStream("v broken\n".getBytes(StandardCharsets.US_ASCII));
        }));
        check(opens[0] == 1, "bad override stops after OBJ");
        opens[0] = 0;
        modelRejected("OBJ IO error does not fall back", () -> WeaponModelLoader.load(path, location -> {
            opens[0]++;
            throw new IOException("resource pack failure");
        }));
        check(opens[0] == 1, "nonmissing IO stops after OBJ");
        registeredLoader(path, override);
        // No static model cache in the loader: a later resource generation gets its own Forge model.
        IModelCustom nextGeneration = WeaponModelLoader.load(path, location -> new ByteArrayInputStream(source));
        check(nextGeneration != override, "loader does not retain a stale resource generation");
    }

    @SuppressWarnings("unchecked")
    private static void registeredLoader(ResourceLocation path, IModelCustom expected) throws Exception {
        Field handlersField = com.miaokatze.gtsr.ContractSupport.field(AdvancedModelLoader.class, "instances");
        Map<String, IModelCustomLoader> handlers = (Map<String, IModelCustomLoader>) handlersField.get(null);
        IModelCustomLoader previous = handlers.get("obj");
        boolean[] closed = { false };
        ByteArrayInputStream probe = new ByteArrayInputStream(new byte[0]) {

            @Override
            public void close() throws IOException {
                closed[0] = true;
                super.close();
            }
        };
        try {
            AdvancedModelLoader.registerModelHandler(new IModelCustomLoader() {

                public String getType() {
                    return "contract";
                }

                public String[] getSuffixes() {
                    return new String[] { "obj" };
                }

                public IModelCustom loadInstance(ResourceLocation resource) {
                    check(resource.equals(path) && closed[0], "probe closes before registered OBJ handler");
                    return expected;
                }
            });
            check(
                WeaponModelLoader.load(path, resource -> probe, AdvancedModelLoader::loadModel) == expected,
                "raw OBJ delegates to the actual Forge handler registry");
            AdvancedModelLoader.registerModelHandler(new IModelCustomLoader() {

                public String getType() {
                    return "broken contract";
                }

                public String[] getSuffixes() {
                    return new String[] { "obj" };
                }

                public IModelCustom loadInstance(ResourceLocation resource) {
                    throw new ModelFormatException("registered handler failure");
                }
            });
            modelRejected(
                "registered handler failure does not fall back",
                () -> WeaponModelLoader
                    .load(path, resource -> new ByteArrayInputStream(new byte[0]), AdvancedModelLoader::loadModel));
        } finally {
            if (previous == null) handlers.remove("obj");
            else handlers.put("obj", previous);
        }
    }

    private static void defenses() throws Exception {
        byte[] source = "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n".getBytes(StandardCharsets.US_ASCII);
        byte[] binary = encode(ForgeWeaponModel.capture(parse(source), sha256(source)));
        rejected("truncated header", () -> decode(Arrays.copyOf(binary, 20)));
        rejected("truncated payload", () -> decode(Arrays.copyOf(binary, binary.length - 1)));
        rejected("trailing bytes", () -> decode(Arrays.copyOf(binary, binary.length + 1)));
        byte[] badMagic = binary.clone();
        badMagic[0] ^= 1;
        rejected("bad magic", () -> decode(badMagic));
        byte[] badVersion = binary.clone();
        badVersion[7]++;
        rejected("bad version", () -> decode(badVersion));
        byte[] badHash = binary.clone();
        badHash[8] ^= 1;
        rejected("source hash corruption", () -> decode(badHash));
        byte[] badPayload = binary.clone();
        badPayload[badPayload.length - 1] ^= 1;
        rejected("payload corruption", () -> decode(badPayload));
        byte[] oversized = binary.clone();
        Arrays.fill(oversized, 40, 44, (byte) 127);
        rejected("oversized payload", () -> decode(oversized));
        rejected("noncanonical varint", () -> decode(withPayload(new byte[] { (byte) 128, 0 })));
        rejected(
            "oversized table count",
            () -> decode(withPayload(new byte[] { (byte) 255, (byte) 255, (byte) 255, 127 })));
        rejected(
            "invalid varint",
            () -> decode(withPayload(new byte[] { (byte) 255, (byte) 255, (byte) 255, (byte) 255, 15 })));
        rejected("no groups", () -> decode(withPayload(new byte[] { 0, 0, 0, 0 })));
        byte[] invalidRef = Arrays.copyOfRange(binary, 76, binary.length);
        invalidRef[invalidRef.length - 1] = 127;
        rejected("face reference outside table", () -> decode(withPayload(invalidRef)));
    }

    private static byte[] withPayload(byte[] payload) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(buffer);
        byte[] source = new byte[32];
        out.writeInt(0x4754574D);
        out.writeInt(1);
        out.write(source);
        out.writeInt(payload.length);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(source);
        out.write(digest.digest(payload));
        out.write(payload);
        return buffer.toByteArray();
    }

    private static WeaponModelData decode(byte[] bytes) throws IOException {
        return WeaponModelData.readCompiled(new ByteArrayInputStream(bytes));
    }

    private static WavefrontObject parse(byte[] bytes) {
        return new WavefrontObject("weapon contract", new ByteArrayInputStream(bytes));
    }

    private static byte[] encode(WeaponModelData data) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        data.writeCompiled(output);
        return output.toByteArray();
    }

    private static byte[] record(Runnable render, RecordingTessellator recorder) {
        recorder.reset();
        render.run();
        return recorder.bytes.toByteArray();
    }

    private static void rejected(String message, Action action) throws Exception {
        try {
            action.run();
        } catch (IOException expected) {
            com.miaokatze.gtsr.ContractSupport.recordCheck();
            return;
        }
        throw new AssertionError("Accepted " + message);
    }

    private static void modelRejected(String message, Action action) throws Exception {
        try {
            action.run();
        } catch (ModelFormatException expected) {
            com.miaokatze.gtsr.ContractSupport.recordCheck();
            return;
        }
        throw new AssertionError("Accepted " + message);
    }

    private static byte[] sha256(byte[] bytes) throws Exception {
        return sha256Bytes(bytes);
    }

    private static Tessellator replaceTessellator(Tessellator replacement) throws Exception {
        // Test-only sink injection avoids an OpenGL context while executing unmodified Forge render APIs.
        sun.misc.Unsafe u = unsafe();
        Field field = Tessellator.class.getDeclaredField("instance");
        Tessellator old = Tessellator.instance;
        u.putObjectVolatile(u.staticFieldBase(field), u.staticFieldOffset(field), replacement);
        return old;
    }

    private static final class RecordingTessellator extends Tessellator {

        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final DataOutputStream out = new DataOutputStream(bytes);

        void reset() {
            bytes.reset();
        }

        @Override
        public void startDrawing(int mode) {
            event(1, mode);
        }

        @Override
        public int draw() {
            event(2);
            return 0;
        }

        @Override
        public void setNormal(float x, float y, float z) {
            event(3, Float.floatToRawIntBits(x), Float.floatToRawIntBits(y), Float.floatToRawIntBits(z));
        }

        @Override
        public void addVertex(double x, double y, double z) {
            event(4, Double.doubleToRawLongBits(x), Double.doubleToRawLongBits(y), Double.doubleToRawLongBits(z));
        }

        @Override
        public void addVertexWithUV(double x, double y, double z, double u, double v) {
            event(
                5,
                Double.doubleToRawLongBits(x),
                Double.doubleToRawLongBits(y),
                Double.doubleToRawLongBits(z),
                Double.doubleToRawLongBits(u),
                Double.doubleToRawLongBits(v));
        }

        private void event(long... values) {
            try {
                out.writeInt(values.length);
                for (long value : values) out.writeLong(value);
            } catch (IOException impossible) {
                throw new AssertionError(impossible);
            }
        }
    }
}
