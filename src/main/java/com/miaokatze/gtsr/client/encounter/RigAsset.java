// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.ResourceLocation;

import org.joml.Matrix4d;
import org.lwjgl.opengl.EXTBlendColor;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtsr.client.render.ClientDisplayList;

/**
 * 完整资源读取器。发行包使用无损编译网格，资源包仍可用OBJ覆盖；rig和PNG保持原路径。
 * 坐标和UV使用共享double数组，三角形只保存索引；不按每个角点展开八个double。
 * 世界单位为格，绝不可再乘1/16；parent delta先于子轨道，pivot是静止绝对坐标。
 */
public final class RigAsset {

    /** Only lesser echoes and hive guards use fill light. Boss bodies inherit the RenderManager lightmap. */
    static void fillLight(int packed, boolean guard) {
        int sky = packed >>> 16;
        int ambient = (guard ? 12 : 8) * 16 - (sky * 3 >> 2);
        if (guard) ambient = Math.max(160, ambient);
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, Math.max(ambient, packed & 65535), sky);
    }

    interface Opener {

        InputStream open(ResourceLocation path) throws IOException;
    }

    final JsonObject rig;
    final Map<String, JsonObject> groups = new LinkedHashMap<String, JsonObject>();
    private final RigMeshData mesh;
    private final byte[] occlusion;
    private final boolean filterAtlas;
    private final JsonArray levels;
    public final ResourceLocation texture;
    public final String code;
    public final int triangles;
    private final Map<String, Integer> lists = new HashMap<String, Integer>();
    private final Map<String, Map<String, BoneTracks>> clips = new HashMap<>();
    private final Set<String> emissive = new HashSet<>();
    private final Set<String> translucent = new HashSet<>();
    final String[][] guardRuns;
    final FoundryArm.Shell[] tools;

    /** Index once on load. Keep transform order within each bone and the last authored visibility track. */
    private static final class BoneTracks {

        private final JsonArray transforms = new JsonArray();
        private JsonArray visibility;
    }

    public void release() {
        for (int list : lists.values()) GL11.glDeleteLists(list, 1);
        lists.clear();
    }

    /**
     * resources根为assets/<modid>/liminal/<code>/。优先使用资源包中的models/<code>.obj，
     * 仅在该路径不存在时读取发行包models/<code>.rigmesh；格式错误不能静默退回默认模型。
     * models/rig_animation.json及textures/model/<code>.png继续由资源管理器独立覆盖。
     */
    public RigAsset(String modid, String code) throws IOException {
        this(modid, code, RigAsset::open);
    }

    RigAsset(String modid, String code, Opener resources) throws IOException {
        if (!code.matches("[a-z0-9_-]+")) throw new IOException("Invalid code " + code);
        this.code = code;
        String root = "liminal/" + code + "/";
        texture = new ResourceLocation(modid, root + "textures/model/" + code + ".png");
        try (Reader reader = new InputStreamReader(
            resources.open(new ResourceLocation(modid, root + "models/rig_animation.json")),
            "UTF-8")) {
            rig = new JsonParser().parse(reader)
                .getAsJsonObject();
        }
        for (JsonElement e : rig.getAsJsonArray("groups")) {
            JsonObject g = e.getAsJsonObject();
            String name = text(g, "name", "");
            if (g.has("translucent") && g.get("translucent")
                .getAsBoolean()) translucent.add(name);
            if (groups.put(name, g) != null) throw new IOException("Duplicate group " + name);
        }
        for (String name : groups.keySet()) validateChain(name, new HashSet<String>());
        // An explicit empty list retires emissive passes without renaming bones used by existing clips.
        JsonArray lights = rig.getAsJsonArray("emissive_groups");
        if (lights == null || lights.size() > 0) {
            for (String name : groups.keySet()) if (name.endsWith("__glow")) emissive.add(name);
            if (lights != null) for (JsonElement light : lights) emissive.add(light.getAsString());
        }
        for (Map.Entry<String, JsonElement> clip : rig.getAsJsonObject("animations")
            .entrySet()) {
            Map<String, BoneTracks> bones = new HashMap<>();
            clips.put(clip.getKey(), bones);
            JsonArray tracks = clip.getValue()
                .getAsJsonObject()
                .getAsJsonArray("tracks");
            if (tracks == null) continue;
            for (JsonElement element : tracks) {
                JsonObject track = element.getAsJsonObject();
                BoneTracks bone = bones.computeIfAbsent(text(track, "group", ""), key -> new BoneTracks());
                String channel = text(track, "channel", "");
                if (channel.equals("visible") || channel.equals("visibility"))
                    bone.visibility = track.getAsJsonArray("keys");
                else bone.transforms.add(track);
            }
        }
        // A silent oathguard uses the actual single-knee, lowered visor, sword and raised shield tracks.
        // Keep the visor and shield lights on their sockets instead of retracting them as on death.
        if ("dr-09".equals(code) && clips.containsKey("death")) {
            Map<String, BoneTracks> kneel = new HashMap<>(clips.get("death"));
            kneel.keySet()
                .removeIf(key -> key.startsWith("visor_light") || key.startsWith("shield_glint"));
            clips.put("kneel", kneel);
        }
        mesh = loadMesh(resources, modid, root, code);
        tools = "dc-02".equals(code) ? FoundryArm.shells(mesh) : null;
        for (String group : mesh.groups()
            .keySet()) if (!groups.containsKey(group)) throw new IOException("Missing rig group " + group);
        triangles = mesh.triangles();
        levels = rig.getAsJsonArray("emissive_levels");
        if (levels != null && levels.size() == 0) throw new IOException("Empty light levels for " + code);
        filterAtlas = switch (code) {
            case "dc-02", "dc-08", "do-01", "do-02" -> true;
            default -> false;
        };
        occlusion = filterAtlas || levels != null ? BossSurface.read(resources, texture, mesh) : null;
        guardRuns = "dr-09".equals(code) && levels != null && translucent.isEmpty() ? guardRuns() : null;
    }

    /** Keep authored draw order (including fades). Only adjacent parts with the same lighting share a scope. */
    private String[][] guardRuns() {
        String[] order = mesh.groups()
            .keySet()
            .toArray(new String[0]);
        ArrayList<String[]> runs = new ArrayList<>();
        for (int start = 0; start < order.length;) {
            boolean glow = isEmissive(order[start]);
            int end = start + 1;
            while (end < order.length && isEmissive(order[end]) == glow) end++;
            runs.add(Arrays.copyOfRange(order, start, end));
            start = end;
        }
        return runs.toArray(new String[0][]);
    }

    private static RigMeshData loadMesh(Opener resources, String modid, String root, String code) throws IOException {
        InputStream obj;
        try {
            obj = resources.open(new ResourceLocation(modid, root + "models/" + code + ".obj"));
        } catch (FileNotFoundException missingObj) {
            try (InputStream compiled = resources
                .open(new ResourceLocation(modid, root + "models/" + code + ".rigmesh"))) {
                return RigMeshData.readCompiled(compiled);
            }
        }
        try (InputStream source = obj) {
            return RigMeshData.readObj(source);
        }
    }

    private static InputStream open(ResourceLocation path) throws IOException {
        return Minecraft.getMinecraft()
            .getResourceManager()
            .getResource(path)
            .getInputStream();
    }

    private void validateChain(String name, Set<String> seen) throws IOException {
        if (!groups.containsKey(name) || !seen.add(name)) throw new IOException("Invalid rig parent " + name);
        String p = text(groups.get(name), "parent", "");
        if (!p.isEmpty()) validateChain(p, seen);
    }

    static String text(JsonObject o, String k, String d) {
        return o.has(k) && !o.get(k)
            .isJsonNull() ? o.get(k)
                .getAsString() : d;
    }

    static double number(JsonObject o, String k, double d) {
        return o.has(k) ? o.get(k)
            .getAsDouble() : d;
    }

    static double sample(JsonArray keys, double t, boolean step) {
        if (keys == null || keys.size() == 0) return 0;
        JsonArray prev = keys.get(0)
            .getAsJsonArray();
        if (t <= prev.get(0)
            .getAsDouble())
            return prev.get(1)
                .getAsDouble();
        for (int i = 1; i < keys.size(); i++) {
            JsonArray next = keys.get(i)
                .getAsJsonArray();
            double end = next.get(0)
                .getAsDouble();
            if (t < end) return step ? prev.get(1)
                .getAsDouble()
                : prev.get(1)
                    .getAsDouble()
                    + (next.get(1)
                        .getAsDouble()
                        - prev.get(1)
                            .getAsDouble())
                        * (t - prev.get(0)
                            .getAsDouble())
                        / (end - prev.get(0)
                            .getAsDouble());
            prev = next;
        }
        return prev.get(1)
            .getAsDouble();
    }

    /** 显式检查命名clip，调用者不能用首个动画隐式代替idle或walk。 */
    public boolean hasClip(String name) {
        return rig.getAsJsonObject("animations")
            .has(name);
    }

    double frames(String name) {
        JsonObject clip = rig.getAsJsonObject("animations")
            .getAsJsonObject(name);
        return clip == null ? 0 : number(clip, "frames", 1);
    }

    public double clipTime(String name, double gameTick) {
        if ("kneel".equals(name)) return Math.max(0, Math.min(36, gameTick));
        JsonObject c = rig.getAsJsonObject("animations")
            .getAsJsonObject(name);
        if (c == null) return 0;
        double f = number(c, "frames", 1), t = Math.max(0, gameTick * number(c, "speed", 1));
        return c.has("loop") && c.get("loop")
            .getAsBoolean() ? t % f : Math.min(f, t);
    }

    private Map<String, BoneTracks> layer(String clip) {
        return clips.getOrDefault(clip, Collections.emptyMap());
    }

    boolean visible(String name, String clip, double t, double formTick) {
        JsonObject g = groups.get(name);
        String p = text(g, "parent", "");
        if (!p.isEmpty() && !visible(p, clip, t, formTick)) return false;
        BoneTracks form = formTick < 0 ? null : layer("combat_forms").get(name);
        BoneTracks action = layer(clip).get(name);
        if (form != null && form.visibility != null) {
            if (sample(form.visibility, formTick, true) != 1) return false;
            return action == null || action.visibility == null || sample(action.visibility, t, true) == 1;
        }
        if (action != null && action.visibility != null) return sample(action.visibility, t, true) == 1;
        return number(g, "visible", number(g, "visibility", 1)) != 0;
    }

    /** 父骨先变形再执行动作，子骨在这个局部坐标系中继续叠加，绝对 pivot 只应用一次。 */
    private void chain(String name, String clip, double t, double formTick) {
        JsonObject g = groups.get(name);
        String p = text(g, "parent", "");
        if (!p.isEmpty()) chain(p, clip, t, formTick);
        if (formTick >= 0) apply(g, layer("combat_forms").get(name), formTick, null);
        apply(g, layer(clip).get(name), t, null);
    }

    void transform(Matrix4d target, String bone, String clip, double t) {
        apply(groups.get(bone), layer(clip).get(bone), t, target);
    }

    private static void apply(JsonObject g, BoneTracks tracks, double t, Matrix4d target) {
        if (tracks == null) return;
        for (JsonElement e : tracks.transforms) {
            JsonObject tr = e.getAsJsonObject();
            String ch = text(tr, "channel", "");
            String axis = text(tr, "axis", text(g, "axis", "+Y"));
            int a = "XYZ".indexOf(axis.charAt(axis.length() - 1));
            double sign = axis.startsWith("-") ? -1 : 1, v = sample(tr.getAsJsonArray("keys"), t, false);
            double x = a == 0 ? sign : 0, y = a == 1 ? sign : 0, z = a == 2 ? sign : 0;
            // BossPose brackets the complete ordered transform with the same absolute pivot.
            if (target != null) {
                if (ch.equals("translate")) target.translate(x * v, y * v, z * v);
                else if (ch.equals("rotate")) target.rotate(Math.toRadians(v), x, y, z);
            } else if (ch.equals("translate")) GL11.glTranslated(x * v, y * v, z * v);
            else if (ch.equals("rotate")) {
                JsonArray pivot = g.getAsJsonArray("pivot");
                double px = pivot.get(0)
                    .getAsDouble(),
                    py = pivot.get(1)
                        .getAsDouble(),
                    pz = pivot.get(2)
                        .getAsDouble();
                GL11.glTranslated(px, py, pz);
                GL11.glRotated(v, x, y, z);
                GL11.glTranslated(-px, -py, -pz);
            }
        }
    }

    boolean hasCornerShading() {
        return occlusion != null;
    }

    private int lightState(String name, double t) {
        JsonObject frames = rig.getAsJsonObject("emissive_frames");
        return frames != null && frames.has(name) ? (int) sample(frames.getAsJsonArray(name), t, true) : 0;
    }

    // One indexed lamp swatch follows the contact keys, without crossing a chart border.
    float radiance(String name, double t) {
        if (levels == null) return 1;
        int step = Math.max(0, Math.min(lightState(name, t), levels.size() - 1));
        return Math.max(
            0,
            Math.min(
                1,
                levels.get(step)
                    .getAsFloat()));
    }

    private void offsetUv(String name, String group, double t) {
        JsonObject offsets = rig.getAsJsonObject("emissive_uv_offsets");
        if (offsets == null || offsets.entrySet()
            .isEmpty()) return;
        int state = lightState(name, t);
        String key = text(groups.get(group), "emissive_uv_key", group);
        JsonArray values = offsets.has(key) ? offsets.getAsJsonArray(key)
            : offsets.has(group) ? offsets.getAsJsonArray(group)
                : offsets.entrySet()
                    .iterator()
                    .next()
                    .getValue()
                    .getAsJsonArray();
        JsonArray v = values.get(Math.max(0, Math.min(state, values.size() - 1)))
            .getAsJsonArray();
        GL11.glTranslated(
            v.get(0)
                .getAsDouble(),
            -v.get(1)
                .getAsDouble(),
            0);
    }

    /** Caller supplies position/yaw. Lightmap and every matrix restored even if a group fails. */
    public void render(String name, double gameTick) {
        render(name, gameTick, 1F);
    }

    boolean isEmissive(String group) {
        return emissive.contains(group);
    }

    /** Alpha belongs to the model draw, including emissive parts and cached geometry. */
    public void render(String name, double gameTick, float alpha) {
        render(name, gameTick, alpha, -1, texture);
    }

    void render(String name, double gameTick, float alpha, double formTick, ResourceLocation skin) {
        render(name, gameTick, alpha, formTick, skin, null);
    }

    void render(String name, double gameTick, float alpha, double formTick, ResourceLocation skin, BossPose pose) {
        alpha = Math.max(0, Math.min(1, alpha));
        if (alpha <= 0) return;
        double t = clipTime(name, gameTick);
        float lamp = "kneel".equals(name) ? (float) (.23 + .77 * BossRigMotion.smooth(1 - t / 36)) : radiance(name, t);
        try (GlScope scope = new GlScope()) {
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            Minecraft.getMinecraft()
                .getTextureManager()
                .bindTexture(skin);
            GL11.glTexParameteri(
                GL11.GL_TEXTURE_2D,
                GL11.GL_TEXTURE_MIN_FILTER,
                filterAtlas && occlusion != null ? GL11.GL_LINEAR : GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            if (alpha < 1) {
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                GL11.glDisable(GL11.GL_ALPHA_TEST);
                GL11.glDepthMask(false);
            } else GL11.glDisable(GL11.GL_BLEND);
            GL11.glColor4f(1, 1, 1, alpha);
            if (occlusion != null) BossSurface.apply(alpha);
            // The kneeling and fallen formations have no moving joints.
            if ("dr-09".equals(code) && ("kneel".equals(name) && t >= 36 || "death".equals(name) && t >= 48)
                && translucent.isEmpty()) {
                rank(name, t, false);
                lamps(lamp, alpha);
                rank(name, t, true);
                return;
            }
            if (guardRuns != null && pose == null && formTick < 0) {
                movingGuard(name, t, lamp, alpha);
                return;
            }
            if (pose != null) pose.prepareOpacity(this, t, formTick);
            int nextCorner = 32;
            for (Map.Entry<String, int[]> part : mesh.groups()
                .entrySet()) {
                int first = nextCorner;
                nextCorner += part.getValue().length / 2;
                String group = part.getKey();
                if (!visible(group, name, t, formTick)
                    && !(pose != null && pose.foundry != null && pose.foundry.petals(group))) continue;
                boolean glow = isEmissive(group);
                try (GlScope groupScope = new GlScope()) {
                    if (pose == null) chain(group, name, t, formTick);
                    else GL11.glMultMatrix(pose.matrix(this, group, t, formTick));
                    float coverage = pose == null ? 1 : pose.opacity(group);
                    if (coverage <= 0) continue;
                    // Thin, two-sided surfaces are authored after the opaque groups. Their atlas carries alpha.
                    if (translucent.contains(group)) {
                        GL11.glEnable(GL11.GL_BLEND);
                        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                        GL11.glDisable(GL11.GL_CULL_FACE);
                        GL11.glDepthMask(false);
                    }
                    if (glow) {
                        lamps(pose != null ? pose.radiance(code, group) : lamp, alpha);
                        if (levels == null) {
                            GL11.glMatrixMode(GL11.GL_TEXTURE);
                            offsetUv(name, group, t);
                            GL11.glMatrixMode(GL11.GL_MODELVIEW);
                        }
                    }
                    if (coverage < 1) {
                        // Display lists carry opaque AO colors. A blend constant survives their color arrays and
                        // shader packs, and the group's scope restores it without unbinding the lightmap.
                        GL11.glEnable(GL11.GL_BLEND);
                        GL14.glBlendColor(1, 1, 1, coverage * alpha);
                        GL11.glBlendFunc(
                            EXTBlendColor.GL_CONSTANT_ALPHA_EXT,
                            EXTBlendColor.GL_ONE_MINUS_CONSTANT_ALPHA_EXT);
                        GL11.glDepthMask(false);
                    }
                    drawGroup(group, part.getValue(), glow ? -1 : first);
                }
            }
            if (pose != null) BossRegalia.draw(code, pose, alpha);
        }
    }

    private static void lamps(float gain, float alpha) {
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glColor4f(gain, gain, gain, alpha);
        // Keep the lightmap bound. Switching shader passes mid-pop can exhaust Angelica's viewport stack
        // on the hive's 33 luminous joints. GlScope restores the previous packed light for the next bone.
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
    }

    /** Ordinary joints change only the model matrix. Restore the caller's actual lightmap after each lamp run. */
    private void movingGuard(String clip, double time, float lamp, float alpha) {
        int first = 32;
        for (String[] run : guardRuns) {
            boolean glow = isEmissive(run[0]);
            try (GlScope lights = glow ? new GlScope() : null) {
                if (glow) lamps(lamp, alpha);
                for (String group : run) {
                    int[] indices = mesh.groups()
                        .get(group);
                    if (visible(group, clip, time, -1)) {
                        GL11.glPushMatrix();
                        try {
                            chain(group, clip, time, -1);
                            drawGroup(group, indices, glow ? -1 : first);
                        } finally {
                            GL11.glPopMatrix();
                        }
                    }
                    first += indices.length / 2;
                }
            }
        }
    }

    private void drawGroup(String group, int[] indices, int first) {
        Integer list = lists.get(group);
        if (list == null) {
            list = ClientDisplayList.compile(() -> {
                Tessellator tess = Tessellator.instance;
                tess.startDrawing(GL11.GL_TRIANGLES);
                drawMesh(tess, indices, first);
                tess.draw();
            });
            lists.put(group, list);
        }
        GL11.glCallList(list);
    }

    /** Matrix-only assembly. These lists are released with the same rig when the atlas reloads. */
    private void rank(String clip, double time, boolean glow) {
        String key = clip.equals("kneel") ? (glow ? "$kneel.glow" : "$kneel") : (glow ? "$fallen.glow" : "$fallen");
        Integer list = lists.get(key);
        if (list == null) {
            list = ClientDisplayList.compile(() -> {
                int next = 32;
                for (Map.Entry<String, int[]> entry : mesh.groups()
                    .entrySet()) {
                    int first = next;
                    next += entry.getValue().length / 2;
                    String group = entry.getKey();
                    if (isEmissive(group) != glow || !visible(group, clip, time, -1)) continue;
                    GL11.glPushMatrix();
                    try {
                        chain(group, clip, time, -1);
                        Tessellator tess = Tessellator.instance;
                        tess.startDrawing(GL11.GL_TRIANGLES);
                        drawMesh(tess, entry.getValue(), glow ? -1 : first);
                        tess.draw();
                    } finally {
                        GL11.glPopMatrix();
                    }
                }
            });
            lists.put(key, list);
        }
        GL11.glCallList(list);
    }

    /**
     * 与旧OBJ扇形三角化后的角点顺序及法线运算顺序一致。只在编译display list时执行，
     * 后续动画仍通过原有分组矩阵和缓存列表绘制，不每帧展开网格或创建角点数组。
     */
    private void drawMesh(Tessellator tess, int[] indices, int first) {
        double[] positions = mesh.positions(), texCoords = mesh.texCoords();
        for (int i = 0; i < indices.length; i += 6) {
            int p0 = indices[i] * 3, p1 = indices[i + 2] * 3, p2 = indices[i + 4] * 3;
            double ax = positions[p1] - positions[p0], ay = positions[p1 + 1] - positions[p0 + 1],
                az = positions[p1 + 2] - positions[p0 + 2], bx = positions[p2] - positions[p0],
                by = positions[p2 + 1] - positions[p0 + 1], bz = positions[p2 + 2] - positions[p0 + 2];
            double nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx,
                n = Math.sqrt(nx * nx + ny * ny + nz * nz);
            for (int corner = 0; corner < 6; corner += 2) {
                int p = indices[i + corner] * 3, uv = indices[i + corner + 1] * 2;
                if (occlusion != null && first >= 0) {
                    int shade = 255 - (occlusion[first++] & 255) / 3;
                    tess.setColorOpaque(shade, shade, shade);
                }
                tess.setNormal((float) (nx / n), (float) (ny / n), (float) (nz / n));
                tess.addVertexWithUV(
                    positions[p],
                    positions[p + 1],
                    positions[p + 2],
                    texCoords[uv],
                    texCoords[uv + 1]);
            }
        }
    }
}
