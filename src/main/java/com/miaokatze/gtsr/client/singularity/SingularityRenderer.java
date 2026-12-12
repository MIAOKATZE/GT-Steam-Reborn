// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.singularity;

import java.io.IOException;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.common.blocks.SingularityVisual;
import com.miaokatze.gtsr.common.blocks.SingularityVisual.Color;
import com.miaokatze.gtsr.common.blocks.SingularityVisual.Kind;
import com.miaokatze.gtsr.common.blocks.SingularityVisual.Module;
import com.miaokatze.gtsr.common.blocks.SingularityVisual.Path;
import com.miaokatze.gtsr.common.blocks.TileRunawaySingularity;
import com.miaokatze.gtsr.common.blocks.TileRunawaySingularity.SingularityType;
import com.miaokatze.gtsr.common.blocks.TileSpacetimeSingularity;
import com.miaokatze.gtsr.common.dimension.prosperity.altar.TileSpacetimeAltar;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Shared compatibility-profile renderer for native singularity tiles. */
public final class SingularityRenderer extends TileEntitySpecialRenderer implements IResourceManagerReloadListener {

    private static final int MAX_INSTANCES = 4096;
    private static final int MAX_FULL_FIELDS = 16;
    private static final int MAX_LENSES = 6;
    private static final double TAU = Math.PI * 2;
    private final FloatBuffer matrix = BufferUtils.createFloatBuffer(16);
    private final FloatBuffer vm = BufferUtils.createFloatBuffer(16);
    private final FloatBuffer pm = BufferUtils.createFloatBuffer(16);
    private final IntBuffer viewport = BufferUtils.createIntBuffer(16);
    private SingularityProgram field, stable, focus;
    private boolean attempted, frameReady, captured;
    private int vertices, opticalTexture, textureWidth, textureHeight, fullFields, lenses;
    private double eyeX, eyeY, eyeZ;
    private float rx, ry, rz, ux, uy, uz;
    private World frameWorld;

    public static void register() {
        SingularityRenderer renderer = new SingularityRenderer();
        ClientRegistry.bindTileEntitySpecialRenderer(TileRunawaySingularity.class, renderer);
        ClientRegistry.bindTileEntitySpecialRenderer(TileSpacetimeSingularity.class, renderer);
        ClientRegistry.bindTileEntitySpecialRenderer(TileSpacetimeAltar.class, renderer);
        MinecraftForge.EVENT_BUS.register(renderer);
        if (Minecraft.getMinecraft()
            .getResourceManager() instanceof IReloadableResourceManager reloadable)
            reloadable.registerReloadListener(renderer);
    }

    @SubscribeEvent
    public void endWorldFrame(RenderWorldLastEvent event) {
        frameReady = false;
        captured = false;
        fullFields = 0;
        lenses = 0;
    }

    @Override
    public void onResourceManagerReload(IResourceManager resources) {
        releaseGraphics();
        attempted = false;
        endWorldFrame(null);
    }

    private void releaseGraphics() {
        if (field != null) field.dispose();
        if (stable != null) stable.dispose();
        if (focus != null) focus.dispose();
        field = stable = focus = null;
        if (vertices != 0) GL15.glDeleteBuffers(vertices);
        if (opticalTexture != 0) GL11.glDeleteTextures(opticalTexture);
        vertices = opticalTexture = textureWidth = textureHeight = 0;
    }

    private boolean programs() {
        if (attempted) return field != null;
        attempted = true;
        if (!GLContext.getCapabilities().OpenGL21) return false;
        try {
            IResourceManager resources = Minecraft.getMinecraft()
                .getResourceManager();
            field = new SingularityProgram(resources, "field");
            stable = new SingularityProgram(resources, "stable");
            focus = new SingularityProgram(resources, "focus");
            vertices = GL15.glGenBuffers();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vertices);
            FloatBuffer corners = BufferUtils.createFloatBuffer(MAX_INSTANCES * 18);
            float[] quad = { -1, -1, 1, -1, 1, 1, -1, -1, 1, 1, -1, 1 };
            for (int instance = 0; instance < MAX_INSTANCES; instance++) {
                for (int i = 0; i < quad.length; i += 2) corners.put(quad[i])
                    .put(quad[i + 1])
                    .put(instance);
            }
            corners.flip();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, corners, GL15.GL_STATIC_DRAW);
            return true;
        } catch (IOException | RuntimeException failure) {
            releaseGraphics();
            GTSteamReborn.LOG.warn("Cannot load singularity shaders. Using the compatibility renderer.", failure);
            return false;
        }
    }

    private void frame(World world) {
        if (frameWorld != world) {
            frameWorld = world;
            endWorldFrame(null);
        }
        if (frameReady) return;
        frameReady = true;
        vm.clear();
        pm.clear();
        viewport.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, vm);
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, pm);
        GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
        for (int column = 0; column < 4; column++) for (int row = 0; row < 4; row++) {
            matrix.put(
                column * 4 + row,
                pm.get(row) * vm.get(column * 4) + pm.get(4 + row) * vm.get(column * 4 + 1)
                    + pm.get(8 + row) * vm.get(column * 4 + 2)
                    + pm.get(12 + row) * vm.get(column * 4 + 3));
        }
        rx = vm.get(0);
        ry = vm.get(4);
        rz = vm.get(8);
        ux = vm.get(1);
        uy = vm.get(5);
        uz = vm.get(9);
        float tx = vm.get(12), ty = vm.get(13), tz = vm.get(14);
        eyeX = -(rx * tx + ux * ty + vm.get(2) * tz);
        eyeY = -(ry * tx + uy * ty + vm.get(6) * tz);
        eyeZ = -(rz * tx + uz * ty + vm.get(10) * tz);
    }

    private void captureScene() {
        if (captured) return;
        int width = viewport.get(2), height = viewport.get(3);
        if (width <= 0 || height <= 0) return;
        if (opticalTexture == 0) opticalTexture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, opticalTexture);
        if (textureWidth != width || textureHeight != height) {
            textureWidth = width;
            textureHeight = height;
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexImage2D(
                GL11.GL_TEXTURE_2D,
                0,
                GL11.GL_RGBA8,
                width,
                height,
                0,
                GL11.GL_RGBA,
                GL11.GL_UNSIGNED_BYTE,
                (java.nio.ByteBuffer) null);
        }
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, viewport.get(0), viewport.get(1), width, height);
        captured = true;
    }

    @Override
    public void renderTileEntityAt(TileEntity tile, double x, double y, double z, float partialTick) {
        if (!(tile instanceof TileRunawaySingularity node) || node.usesLegacyVisual()) return;
        SingularityVisual visual = node.visual();
        boolean working = node.isVisualWorking();
        float seconds = working ? node.visualSeconds(partialTick) : 0;
        double active = working ? node.getActiveFactor() : 0;
        if (working && visual.warmup() > 0 && !(node instanceof TileSpacetimeAltar))
            active *= Math.min(1, seconds / visual.warmup());
        float level = (float) (visual.idle() + (1 - visual.idle()) * active);
        if (!node.isInfinite()) level = (float) active;
        if (level <= .003F) return;
        frame(tile.getWorldObj());
        double cx = x + .5, cy = y + .5, cz = z + node.getVisualZOffset();
        double distance = Math.sqrt(square(cx - eyeX) + square(cy - eyeY) + square(cz - eyeZ));
        if (distance > Math.max(48, visual.extent() * 2.65)) return;
        double pixels = visual.radius() * viewport.get(3) * Math.abs(pm.get(5)) / (2 * Math.max(.15, distance));
        if (pixels < .35) return;
        boolean detail = working && pixels >= 1.5 && fullFields < MAX_FULL_FIELDS;
        if (detail) fullFields++;
        ForgeDirection front = node.visualFacing();
        float localX = front.offsetZ, localZ = -front.offsetX;
        if (localX == 0 && localZ == 0) localX = 1;
        Module wire = visual.first(Kind.TRANSFER);
        Pressure pressure = detail && wire != null ? pressure(seconds, wire.period()) : Pressure.NONE;
        double gain = wire == null ? 1 : wire.emit() ? 1 - .29 * pressure.charge : 1 + .22 * pressure.received;
        float radius = (float) (Math.min(.72, visual.radius() * gain)
            * (working ? .85 + .15 * active : .58 + .42 * level));
        Site site = new Site(visual, cx, cy, cz, localX, localZ, radius, seconds, level, (float) pixels);
        boolean coreGL = GLContext.getCapabilities().OpenGL20;
        int program = coreGL ? GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) : 0;
        int buffer = coreGL ? GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING) : 0;
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_LIGHTING_BIT
                | GL11.GL_TEXTURE_BIT
                | GL11.GL_CURRENT_BIT
                | GL11.GL_POLYGON_BIT);
        GL11.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
        try {
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_BLEND);
            if (!programs()) {
                if (coreGL) GL20.glUseProgram(0);
                fallback(site, detail);
                return;
            }
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vertices);
            GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
            GL11.glVertexPointer(3, GL11.GL_FLOAT, 0, 0L);
            paint(site, detail);
            if (detail && wire != null && wire.emit() && pressure.travel > 0 && pressure.travel < 1)
                paintPressure(node, site, wire, pressure.travel);
        } finally {
            if (coreGL) {
                GL20.glUseProgram(program);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
            }
            GL11.glPopClientAttrib();
            GL11.glPopAttrib();
        }
    }

    private void paint(Site site, boolean detail) {
        SingularityVisual visual = site.visual;
        Module wave = visual.first(Kind.WAVE), focusModule = visual.first(Kind.FOCUS);
        double radius = site.radius;
        double waveRange = wave == null ? 0 : wave.reach() / radius;
        double lock = visual.type() == SingularityType.STABLE && focusModule != null && detail
            ? .5 + .5 * Math.cos(TAU * (site.seconds % focusModule.period() / focusModule.period() - .62))
            : 0;
        boolean lens = detail && visual.refraction() > 0 && lenses < MAX_LENSES && site.pixels >= 3;
        if (lens) captureScene();
        bindField(site, false, lock);
        if (lens && captured) {
            lenses++;
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, opticalTexture);
            field.integer("scene", 0);
            field.pair("screen", textureWidth, textureHeight);
            field.pair("screenOrigin", viewport.get(0), viewport.get(1));
            field.number("warpRadius", Math.max(SingularityVisual.opticalReach(visual.type()), waveRange + .45));
            field.number("wavePower", wave == null ? 0 : wave.strength());
            field.number("wavePeriod", wave == null ? 4 : wave.period());
            field.number("waveRange", waveRange);
            field.number("waveSeed", visual.seed() + (wave == null ? 0 : wave.seed()));
            blendAlpha();
            drawField(10, 1);
        }
        Module bed = visual.first(Kind.DISK);
        if (bed == null) bed = focusModule;
        if (bed == null) bed = visual.first(Kind.ORBITS);
        if (bed == null) bed = visual.first(Kind.CORONA);
        if (bed == null) bed = visual.first(Kind.POLES);
        if (detail) drawModules(site, 0, lock, bed);
        field.use();
        field.number("seed", visual.seed());
        blendAlpha();
        drawField(0, 1);
        if (detail) drawModules(site, 1, lock, bed);
        if (detail && wave != null && (!lens || !captured)) {
            additive();
            bindModule(site, wave);
            field.integer("steps", 40);
            field.integer("nearSide", 1);
            drawField(11, 40);
            field.integer("nearSide", 0);
            drawField(11, 40);
        }
        if (detail && focusModule != null && visual.type() != SingularityType.STABLE) drawFocusing(site, focusModule);
    }

    private void bindField(Site site, boolean packet, double lock) {
        SingularityVisual visual = site.visual;
        field.use();
        field.transform(matrix);
        field.point("center", site.x, site.y, site.z);
        field.point("camR", rx, ry, rz);
        field.point("camU", ux, uy, uz);
        field.point("localR", site.localX, 0, site.localZ);
        field.color("tint", visual.tint());
        field.color("accent", visual.accent());
        field.point("phase", 0, 0, Math.pow(lock, 12));
        field.number("radius", site.radius);
        field.number("seconds", site.seconds);
        field.number("spin", visual.spin());
        field.number("seed", visual.seed());
        field.number("level", site.level);
        field.number("activity", visual.activity());
        field.number("refraction", visual.refraction());
        field.number("horizonPower", visual.horizon());
        field.number("pixelWorld", Math.min(.19, visual.radius() / Math.max(.1, site.pixels)));
        field.integer(
            "form",
            visual.form()
                .ordinal());
        field.integer(
            "pattern",
            visual.pattern()
                .ordinal());
        field.integer("regime", switch (visual.type()) {
            case STABLE -> 0;
            case RUNAWAY -> 1;
            case NATURAL -> 2;
        });
        if (packet || site.seconds == 0 || visual.tremor() <= 0) {
            field.point("kick", 0, 0, 0);
        } else {
            double cycle = 3.85 + .9 * (.5 + .5 * Math.sin(visual.seed() * 1.64));
            double clock = site.seconds + visual.seed() * .173, burst = Math.floor(clock / cycle);
            double age = clock - burst * cycle;
            double power = age >= .78 ? 0
                : Math.min(1, age / .055) * Math.exp(-3.4 * age)
                    * Math.min(1, (.78 - age) / .18)
                    * radiusForTremor(site);
            double phase = visual.seed() * 2.19 + burst * 3.47;
            field.point(
                "kick",
                Math.sin(48 * age + phase) * power,
                .65 * Math.sin(64 * age - phase) * power,
                Math.sin(39 * age + 1.76 * phase) * power);
        }
    }

    private static double radiusForTremor(Site site) {
        return site.radius * .68 * site.visual.tremor();
    }

    private void drawModules(Site site, int near, double lock, Module bed) {
        SingularityVisual visual = site.visual;
        for (Module module : visual.modules()) {
            int stableForm = switch (module.kind()) {
                case FOCUS -> 0;
                case ORBITS -> 1;
                case CORONA -> 2;
                case POLES -> 3;
                case DISK -> 4;
                default -> -1;
            };
            if (visual.type() == SingularityType.STABLE && stableForm >= 0) {
                drawStable(site, module, stableForm, near, lock, module == bed && module.kind() != Kind.DISK);
                if (module.kind() != Kind.DISK) continue;
            }
            int pass = switch (module.kind()) {
                case DISK -> 1;
                case CORONA -> 2;
                case POLES -> 3;
                case INFALL -> 4;
                case VEIL -> 7;
                case EJECTA -> 8;
                case ORBITS -> 9;
                case ARCS -> 13;
                case RADIATION -> 14;
                default -> 0;
            };
            if (pass == 0) continue;
            field.use();
            additive();
            field.integer("nearSide", near);
            bindModule(site, module);
            if (module.kind() == Kind.RADIATION) {
                Module source = switch (module.trigger()) {
                    case FREE -> module;
                    case WAVE -> visual.first(Kind.WAVE);
                    case ARCS -> visual.first(Kind.ARCS);
                };
                if (source == null) continue;
                field.integer(
                    "pathMode",
                    module.path()
                        .ordinal());
                field.integer(
                    "triggerMode",
                    module.trigger()
                        .ordinal());
                field.number("flightTime", .40 / module.flightSpeed());
                field.integer("sourceCount", Math.min(source.count(), 6));
                field.number("sourceSeed", visual.seed() + source.seed());
                field.number("sourcePeriod", source.period());
            }
            if (visual.type() == SingularityType.NATURAL && (pass == 1 || pass == 7)) {
                double outer = Math.PI * ((site.seconds % (2 * module.period())) / module.period());
                double tide = TAU * (((visual.seed() + module.seed()) * .0618033989) % 1);
                field.point("flowPhase", current(2 * outer, tide), current(outer, tide + 1.17), tide);
            }
            boolean coarse = site.pixels < 15;
            boolean coil = module.path() == Path.SPIRAL || module.path() == Path.MIXED;
            int steps = switch (pass) {
                case 14 -> coarse ? (coil ? 24 : 12) : (coil ? 60 : 28);
                case 13 -> coarse ? 18 : 36;
                case 1, 7, 9 -> coarse ? 24 : 72;
                case 2 -> coarse ? 8 : 24;
                default -> coarse ? 12 : 40;
            };
            int count = switch (pass) {
                case 1 -> steps * 4;
                case 2 -> steps * module.count();
                case 3 -> steps * 2;
                case 13 -> steps * 2 * Math.min(module.count(), 6);
                case 14 -> steps * 2 * Math.min(module.count(), 32);
                case 7 -> steps * Math.min(module.count(), 4);
                case 9 -> steps * Math.min(module.count(), 3);
                default -> module.count();
            };
            field.integer("steps", steps);
            drawField(pass, count);
            if (pass == 8) drawField(11, steps);
            if (near == 1 && pass == 1 && visual.form() == SingularityVisual.Form.WELL) drawField(6, 96);
        }
    }

    private void bindModule(Site site, Module module) {
        field.number("strength", module.strength());
        field.number("period", module.period());
        field.number("reach", module.reach());
        field.number("tilt", tilt(site, module));
        field.number("seed", site.visual.seed() + module.seed());
    }

    private void drawStable(Site site, Module module, int form, int near, double lock, boolean bed) {
        stable.use();
        GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        stable.transform(matrix);
        stable.point("center", site.x, site.y, site.z);
        stable.point("eye", eyeX, eyeY, eyeZ);
        stable.point("camR", rx, ry, rz);
        stable.point("camU", ux, uy, uz);
        stable.point("boreR", site.localX, 0, site.localZ);
        stable.color("tint", site.visual.tint());
        stable.color("accent", site.visual.accent());
        stable.number("radius", site.radius);
        stable.number("seconds", site.seconds);
        stable.number("period", module.period());
        stable.number("reach", module.reach());
        stable.number("mount", module.mount());
        stable.number("tilt", tilt(site, module));
        stable.number("seed", site.visual.seed() + module.seed());
        stable.number("stableLock", lock);
        stable.number("strength", module.strength());
        stable.number("level", site.level);
        stable.integer("fieldForm", form);
        stable.integer("nearHalf", near);
        stable.integer("lanes", Math.min(3, module.count()));
        stable.integer("dustBed", bed ? 1 : 0);
        stable.number("viewHeight", viewport.get(3));
        if (bed) stable.number("fogAngle", Math.PI * (site.seconds % (2 * module.period())) / module.period());
        double grains = 24 + 48 * smooth(2, 10, site.pixels) + 152 * smooth(9, 32, site.pixels);
        grains *= switch (module.kind()) {
            case ORBITS -> .30 + .10 * Math.min(3, module.count());
            case CORONA -> .30 + .70 * Math.sqrt(Math.min(96, module.count()) / 96.0);
            case POLES -> .42;
            default -> 1;
        };
        stable.number("grainBudget", grains);
        int count = (int) Math.ceil(grains);
        draw(count + 2 * (count / 5) + Math.min(count % 5, 2) + (bed ? 1 : 0));
    }

    private void drawFocusing(Site site, Module module) {
        focus.use();
        additive();
        focus.transform(matrix);
        focus.point("center", site.x, site.y, site.z);
        focus.point("camRight", rx, ry, rz);
        focus.point("camUp", ux, uy, uz);
        focus.point("boreRight", site.localX, 0, site.localZ);
        focus.color("nodeTint", site.visual.tint());
        double t = site.seconds % module.period() / module.period();
        focus.point(
            "phase",
            smooth(0, .12, t) * (1 - smooth(.80, 1, t)) * module.strength() * site.level,
            smooth(.05, .62, t) * (1 - smooth(.79, 1, t)),
            smooth(.55, .62, t) * (1 - smooth(.65, .78, t)));
        focus.number("aperture", module.mount() / 13);
        focus.number("extension", Math.max(0, module.reach() / module.mount() - 1));
        focus.integer("drawCore", 0);
        draw(642);
    }

    private void paintPressure(TileRunawaySingularity node, Site site, Module wire, double progress) {
        TileRunawaySingularity peer = node.visualPeer();
        if (peer == null || !peer.isVisualWorking()) return;
        Module receiver = peer.visual()
            .first(Kind.TRANSFER);
        if (receiver == null || receiver.emit()
            || wire.bus()
                .isEmpty()
            || !wire.bus()
                .equals(receiver.bus()))
            return;
        Site packet = new Site(
            site.visual,
            site.x + (peer.xCoord - node.xCoord) * progress,
            site.y + (peer.yCoord - node.yCoord) * progress,
            site.z + (peer.zCoord - node.zCoord) * progress,
            site.localX,
            site.localZ,
            .077F,
            site.seconds,
            1,
            site.pixels);
        bindField(packet, true, 0);
        blendAlpha();
        drawField(5, 1);
    }

    private void fallback(Site site, boolean working) {
        blendAlpha();
        Color dye = site.visual.tint(), rim = site.visual.accent();
        float radius = site.radius;
        GL11.glBegin(GL11.GL_TRIANGLE_FAN);
        float light = site.visual.form() == SingularityVisual.Form.STAR ? .72F : .17F;
        GL11.glColor4f(dye.red() * light, dye.green() * light, dye.blue() * light, site.level);
        GL11.glVertex3d(site.x, site.y, site.z);
        GL11.glColor4f(rim.red() * .8F, rim.green() * .8F, rim.blue() * .8F, site.level);
        for (int i = 0; i <= 24; i++) {
            double angle = i * TAU / 24;
            double a = radius * Math.cos(angle), b = radius * Math.sin(angle);
            GL11.glVertex3d(site.x + a * rx + b * ux, site.y + a * ry + b * uy, site.z + a * rz + b * uz);
        }
        GL11.glEnd();
        if (!working) return;
        Module orbital = site.visual.first(Kind.DISK);
        if (orbital == null) orbital = site.visual.first(Kind.ORBITS);
        if (orbital == null) orbital = site.visual.first(Kind.FOCUS);
        if (orbital == null) orbital = site.visual.first(Kind.WAVE);
        if (orbital == null) return;
        additive();
        GL11.glColor4f(rim.red(), rim.green(), rim.blue(), .32F * site.level);
        GL11.glBegin(GL11.GL_LINE_LOOP);
        double reach = orbital.reach() * .75;
        for (int i = 0; i < 40; i++) {
            double angle = i * TAU / 40, a = Math.cos(angle) * reach, b = Math.sin(angle) * reach;
            double lift = tilt(site, orbital);
            GL11.glVertex3d(
                site.x + a * site.localX - b * Math.cos(lift) * site.localZ,
                site.y + b * Math.sin(lift),
                site.z + a * site.localZ + b * Math.cos(lift) * site.localX);
        }
        GL11.glEnd();
    }

    private void drawField(int pass, int count) {
        field.integer("pass", pass);
        draw(count);
    }

    private static void draw(int count) {
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, Math.min(count, MAX_INSTANCES) * 6);
    }

    private static void blendAlpha() {
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }

    private static void additive() {
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
    }

    private static double tilt(Site site, Module module) {
        return module.tilt() + (module.kind() == Kind.DISK && site.visual.vertical() ? Math.PI / 2 : 0);
    }

    private static double current(double angle, double offset) {
        return angle + .23 * (Math.sin(angle + offset) - Math.sin(offset));
    }

    private static double square(double x) {
        return x * x;
    }

    private static double smooth(double from, double to, double value) {
        double t = Math.max(0, Math.min(1, (value - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }

    @Desugar
    private record Site(SingularityVisual visual, double x, double y, double z, float localX, float localZ,
        float radius, float seconds, float level, float pixels) {}

    @Desugar
    private record Pressure(double charge, double travel, double received) {

        private static final Pressure NONE = new Pressure(0, 0, 0);
    }

    private static Pressure pressure(float seconds, float period) {
        double t = (seconds / period * 5) % 5;
        return new Pressure(
            smooth(.180, 1.950, t) * (1 - smooth(1.950, 2.440, t)),
            smooth(2.010, 3.250, t),
            smooth(3.250, 3.450, t) * (1 - smooth(3.500, 4.760, t)));
    }
}
