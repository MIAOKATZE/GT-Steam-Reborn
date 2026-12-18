// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.singularity;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GLContext;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.client.render.ClientRenderFrame;
import com.miaokatze.gtsr.common.blocks.SingularityPreset;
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
    private static final int SOFT_GLOW_SIZE = 64;
    private static final double TAU = Math.PI * 2;
    private final FloatBuffer matrix = BufferUtils.createFloatBuffer(16);
    private final FloatBuffer vm = BufferUtils.createFloatBuffer(16);
    private final FloatBuffer pm = BufferUtils.createFloatBuffer(16);
    private final IntBuffer viewport = BufferUtils.createIntBuffer(16);
    private SingularityProgram field, stable, focus;
    private boolean attempted, frameReady, captured;
    private int vertices, opticalTexture, softGlowTexture, whiteTexture, textureWidth, textureHeight, fullFields,
        lenses;
    private int lastFbo = Integer.MIN_VALUE;
    private int lastRenderPass = Integer.MIN_VALUE;
    private int lastVpX = Integer.MIN_VALUE, lastVpY = Integer.MIN_VALUE, lastVpW = Integer.MIN_VALUE,
        lastVpH = Integer.MIN_VALUE;
    private long lastFrameId = Long.MIN_VALUE;
    private float lastPartialTick = Float.NaN;
    private double lastCamX = Double.NaN, lastCamY = Double.NaN, lastCamZ = Double.NaN;
    private double eyeX, eyeY, eyeZ;
    private float rx, ry, rz, ux, uy, uz, fx, fy, fz;
    private World frameWorld;

    public static void register() {
        ClientRenderFrame.register();
        SingularityRenderer renderer = new SingularityRenderer();
        ClientRegistry.bindTileEntitySpecialRenderer(TileRunawaySingularity.class, renderer);
        ClientRegistry.bindTileEntitySpecialRenderer(TileSpacetimeSingularity.class, renderer);
        ClientRegistry.bindTileEntitySpecialRenderer(TileSpacetimeAltar.class, renderer);
        registerAngelicaDynamicBounds();
        MinecraftForge.EVENT_BUS.register(renderer);
        if (Minecraft.getMinecraft()
            .getResourceManager() instanceof IReloadableResourceManager reloadable)
            reloadable.registerReloadListener(renderer);
    }

    private static void registerAngelicaDynamicBounds() {
        try {
            Class<?> registry = Class.forName("com.gtnewhorizons.angelica.rendering.TileEntityRenderBoundsRegistry");
            var registerDynamic = registry.getMethod("registerDynamicClass", String.class);
            registerDynamic.invoke(null, TileRunawaySingularity.class.getName());
            registerDynamic.invoke(null, TileSpacetimeSingularity.class.getName());
            registerDynamic.invoke(null, TileSpacetimeAltar.class.getName());
        } catch (ClassNotFoundException | NoSuchMethodException ignored) {
            // Optional Angelica integration.
        } catch (ReflectiveOperationException failure) {
            GTSteamReborn.LOG.warn("Cannot register Singularity dynamic Angelica render bounds", failure);
        }
    }

    @SubscribeEvent
    public void endWorldFrame(RenderWorldLastEvent event) {
        if (event != null) {
            IsotopeSites.flushQueued();
        } else {
            IsotopeSites.clearQueued();
        }
        frameReady = false;
        captured = false;
        fullFields = 0;
        lenses = 0;
        lastFbo = Integer.MIN_VALUE;
        lastRenderPass = Integer.MIN_VALUE;
        lastVpX = Integer.MIN_VALUE;
        lastVpY = Integer.MIN_VALUE;
        lastVpW = Integer.MIN_VALUE;
        lastVpH = Integer.MIN_VALUE;
        lastFrameId = Long.MIN_VALUE;
        lastPartialTick = Float.NaN;
        lastCamX = Double.NaN;
        lastCamY = Double.NaN;
        lastCamZ = Double.NaN;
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
        if (softGlowTexture != 0) GL11.glDeleteTextures(softGlowTexture);
        if (whiteTexture != 0) GL11.glDeleteTextures(whiteTexture);
        vertices = opticalTexture = softGlowTexture = whiteTexture = textureWidth = textureHeight = 0;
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

    private void frame(World world, float partialTick) {
        if (frameWorld != world) {
            frameWorld = world;
            endWorldFrame(null);
        }
        long frameId = ClientRenderFrame.id();
        if (frameId != lastFrameId) {
            fullFields = 0;
            lenses = 0;
            frameReady = false;
            captured = false;
            lastFrameId = frameId;
        }
        int fbo = SingularityShaderCompat.currentDrawFramebuffer();
        int renderPass = MinecraftForgeClient.getRenderPass();
        double camX = TileEntityRendererDispatcher.staticPlayerX;
        double camY = TileEntityRendererDispatcher.staticPlayerY;
        double camZ = TileEntityRendererDispatcher.staticPlayerZ;
        viewport.clear();
        GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
        int vpX = viewport.get(0), vpY = viewport.get(1), vpW = viewport.get(2), vpH = viewport.get(3);
        if (frameReady && fbo == lastFbo
            && renderPass == lastRenderPass
            && vpX == lastVpX
            && vpY == lastVpY
            && vpW == lastVpW
            && vpH == lastVpH
            && Float.floatToIntBits(partialTick) == Float.floatToIntBits(lastPartialTick)
            && Double.doubleToLongBits(camX) == Double.doubleToLongBits(lastCamX)
            && Double.doubleToLongBits(camY) == Double.doubleToLongBits(lastCamY)
            && Double.doubleToLongBits(camZ) == Double.doubleToLongBits(lastCamZ)) {
            return;
        }
        frameReady = true;
        captured = false;
        lastFbo = fbo;
        lastRenderPass = renderPass;
        lastVpX = vpX;
        lastVpY = vpY;
        lastVpW = vpW;
        lastVpH = vpH;
        lastPartialTick = partialTick;
        lastCamX = camX;
        lastCamY = camY;
        lastCamZ = camZ;
        vm.clear();
        pm.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, vm);
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, pm);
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
        fx = vm.get(2);
        fy = vm.get(6);
        fz = vm.get(10);
        float tx = vm.get(12), ty = vm.get(13), tz = vm.get(14);
        eyeX = -(rx * tx + ux * ty + fx * tz);
        eyeY = -(ry * tx + uy * ty + fy * tz);
        eyeZ = -(rz * tx + uz * ty + fz * tz);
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
            withCleanPixelUnpack(
                () -> GL11.glTexImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    GL11.GL_RGBA8,
                    width,
                    height,
                    0,
                    GL11.GL_RGBA,
                    GL11.GL_UNSIGNED_BYTE,
                    (java.nio.ByteBuffer) null));
        }
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, viewport.get(0), viewport.get(1), width, height);
        captured = true;
    }

    @Override
    public void renderTileEntityAt(TileEntity tile, double x, double y, double z, float partialTick) {
        if (SingularityShaderCompat.isRenderingShadowPass()) return;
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
        frame(tile.getWorldObj(), partialTick);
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
        boolean separateBlend = GLContext.getCapabilities().OpenGL14;
        int prevProgram = coreGL ? GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) : 0;
        boolean shaderPackActive = SingularityShaderCompat.isShaderPackInUse(prevProgram);
        int prevArrayBuffer = coreGL ? GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING) : 0;
        boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        int prevBlendSrcRgb = GL11.glGetInteger(separateBlend ? GL14.GL_BLEND_SRC_RGB : GL11.GL_BLEND_SRC);
        int prevBlendDstRgb = GL11.glGetInteger(separateBlend ? GL14.GL_BLEND_DST_RGB : GL11.GL_BLEND_DST);
        int prevBlendSrcAlpha = separateBlend ? GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA) : prevBlendSrcRgb;
        int prevBlendDstAlpha = separateBlend ? GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA) : prevBlendDstRgb;
        boolean prevDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean prevDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean prevCullFace = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean prevLighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
        boolean prevAlphaTest = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        int prevActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        boolean prevTexture2D = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        int prevTextureBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        float prevLightX = OpenGlHelper.lastBrightnessX;
        float prevLightY = OpenGlHelper.lastBrightnessY;
        boolean touchedClientArray = false;
        try {
            if (shaderPackActive) {
                renderShaderSafe(node, site, detail, wire, pressure);
                return;
            }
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
            GL11.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
            touchedClientArray = true;
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vertices);
            GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
            GL11.glVertexPointer(3, GL11.GL_FLOAT, 0, 0L);
            paint(site, detail);
            if (detail && wire != null && wire.emit() && pressure.travel > 0 && pressure.travel < 1)
                paintPressure(node, site, wire, pressure.travel);
        } finally {
            if (touchedClientArray) {
                GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
                GL11.glPopClientAttrib();
            }
            if (!shaderPackActive && coreGL) {
                GL20.glUseProgram(prevProgram);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, prevArrayBuffer);
            }
            if (shaderPackActive) {
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, prevLightX, prevLightY);
            }
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTextureBinding);
            setGlCap(GL11.GL_TEXTURE_2D, prevTexture2D);
            GL13.glActiveTexture(prevActiveTexture);
            GL11.glDepthMask(prevDepthMask);
            setGlCap(GL11.GL_DEPTH_TEST, prevDepthTest);
            setGlCap(GL11.GL_CULL_FACE, prevCullFace);
            setGlCap(GL11.GL_LIGHTING, prevLighting);
            setGlCap(GL11.GL_ALPHA_TEST, prevAlphaTest);
            if (separateBlend) {
                OpenGlHelper.glBlendFunc(prevBlendSrcRgb, prevBlendDstRgb, prevBlendSrcAlpha, prevBlendDstAlpha);
            } else {
                GL11.glBlendFunc(prevBlendSrcRgb, prevBlendDstRgb);
            }
            setGlCap(GL11.GL_BLEND, prevBlend);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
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

    private void ensureShaderSafeTextures() {
        if (softGlowTexture == 0) {
            ByteBuffer pixels = BufferUtils.createByteBuffer(SOFT_GLOW_SIZE * SOFT_GLOW_SIZE * 4);
            double center = (SOFT_GLOW_SIZE - 1) * 0.5;
            for (int py = 0; py < SOFT_GLOW_SIZE; py++) {
                double dy = (py - center) / center;
                for (int px = 0; px < SOFT_GLOW_SIZE; px++) {
                    double dx = (px - center) / center;
                    double r2 = dx * dx + dy * dy;
                    double alpha = r2 >= 1.0 ? 0.0 : Math.exp(-4.2 * r2) * (1.0 - r2);
                    int a = Math.max(0, Math.min(255, (int) Math.round(alpha * 255.0)));
                    pixels.put((byte) 255)
                        .put((byte) 255)
                        .put((byte) 255)
                        .put((byte) a);
                }
            }
            pixels.flip();
            softGlowTexture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, softGlowTexture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            withCleanPixelUnpack(
                () -> GL11.glTexImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    GL11.GL_RGBA8,
                    SOFT_GLOW_SIZE,
                    SOFT_GLOW_SIZE,
                    0,
                    GL11.GL_RGBA,
                    GL11.GL_UNSIGNED_BYTE,
                    pixels));
        }
        if (whiteTexture == 0) {
            ByteBuffer pixel = BufferUtils.createByteBuffer(4);
            pixel.put((byte) 255)
                .put((byte) 255)
                .put((byte) 255)
                .put((byte) 255)
                .flip();
            whiteTexture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, whiteTexture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            withCleanPixelUnpack(
                () -> GL11.glTexImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    GL11.GL_RGBA8,
                    1,
                    1,
                    0,
                    GL11.GL_RGBA,
                    GL11.GL_UNSIGNED_BYTE,
                    pixel));
        }
    }

    private static void withCleanPixelUnpack(Runnable upload) {
        int prevRowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        int prevSkipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int prevSkipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        int prevAlignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        boolean hasPbo = GLContext.getCapabilities().OpenGL21;
        int prevPbo = hasPbo ? GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING) : 0;
        try {
            if (prevRowLength != 0) GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            if (prevSkipRows != 0) GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            if (prevSkipPixels != 0) GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            if (prevAlignment != 4) GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
            if (hasPbo && prevPbo != 0) GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            upload.run();
        } finally {
            if (hasPbo && prevPbo != 0) GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, prevPbo);
            if (prevAlignment != 4) GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, prevAlignment);
            if (prevSkipPixels != 0) GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, prevSkipPixels);
            if (prevSkipRows != 0) GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, prevSkipRows);
            if (prevRowLength != 0) GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, prevRowLength);
        }
    }

    private void renderShaderSafe(TileRunawaySingularity node, Site site, boolean detail, Module wire,
        Pressure pressure) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240F, 240F);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        ensureShaderSafeTextures();

        SingularityVisual visual = site.visual;
        SingularityPreset seat = node.getManagedSeat();
        Color tint = visual.tint(), accent = visual.accent();
        float pulse = 0.96F + 0.04F * (float) Math.sin(site.seconds * (1.2F + visual.spin()) + visual.seed() * 0.13F);

        // 1. Soft outer corona glow behind the core (HDR-safe alpha blending).
        float haloRadius = site.radius * (visual.form() == SingularityVisual.Form.STAR ? 2.45F
            : visual.form() == SingularityVisual.Form.WELL ? 2.15F : 2.30F) * pulse;
        float haloAlpha = clamp01((visual.form() == SingularityVisual.Form.STAR ? 0.28F : 0.22F) * site.level);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, softGlowTexture);
        drawShaderSafeBillboard(
            site.x - fx * site.radius * 0.15,
            site.y - fy * site.radius * 0.15,
            site.z - fz * site.radius * 0.15,
            haloRadius,
            capColor(tint.red() * 0.55F + accent.red() * 0.45F, 0.72F),
            capColor(tint.green() * 0.55F + accent.green() * 0.45F, 0.72F),
            capColor(tint.blue() * 0.55F + accent.blue() * 0.45F, 0.72F),
            haloAlpha);

        // 2. Event-horizon core sphere with depth write only when opaque enough to occlude back-side geometry.
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, whiteTexture);
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glDepthMask(site.level >= 0.5F);
        drawShaderSafeCoreSphere(site);
        GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_CULL_FACE);

        // 3. Crisp photon ring framing the event horizon silhouette.
        drawShaderSafePhotonRing(site);

        if (detail) {
            boolean hasParticles = seat == SingularityPreset.AGGREGATE_INTAKE
                || visual.type() == SingularityType.RUNAWAY;
            double primaryTilt = 0.26;
            double primaryReach = Math.max(site.radius * 2.6, 1.5);
            for (Module module : visual.modules()) {
                double reach = Math.min(module.reach(), Math.max(site.radius * 5.2, 4.5));
                double inclination = tilt(site, module);
                switch (module.kind()) {
                    case DISK, VEIL -> {
                        primaryTilt = inclination;
                        primaryReach = Math.max(primaryReach, reach);
                        drawShaderSafeTiltedDisk(site, module, reach, inclination, true);
                    }
                    case ORBITS, FOCUS, WAVE -> {
                        primaryTilt = inclination;
                        primaryReach = Math.max(primaryReach, reach);
                        drawShaderSafeTiltedDisk(site, module, reach, inclination, false);
                        hasParticles = true;
                    }
                    case POLES -> drawShaderSafePolarJets(site, module, reach, inclination);
                    case CORONA, INFALL, ARCS, EJECTA -> hasParticles = true;
                    default -> {}
                }
            }
            if (hasParticles) {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, softGlowTexture);
                drawShaderSafeOrbitParticles(site, seat, primaryReach, primaryTilt);
            }
            if (wire != null && wire.emit() && pressure.travel > 0 && pressure.travel < 1) {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, softGlowTexture);
                drawShaderSafePressure(node, site, wire, pressure.travel);
            }
        }
    }

    private void drawShaderSafeBillboard(double x, double y, double z, float halfSize, float r, float g, float b,
        float a) {
        if (a <= 0.002F) return;
        Tessellator tess = Tessellator.instance;
        double rdx = rx * halfSize, rdy = ry * halfSize, rdz = rz * halfSize;
        double udx = ux * halfSize, udy = uy * halfSize, udz = uz * halfSize;
        tess.startDrawingQuads();
        tess.setBrightness(0x00F000F0);
        tess.setNormal(fx, fy, fz);
        tess.setColorRGBA_F(r, g, b, a);
        tess.addVertexWithUV(x - rdx - udx, y - rdy - udy, z - rdz - udz, 0.0, 0.0);
        tess.addVertexWithUV(x + rdx - udx, y + rdy - udy, z + rdz - udz, 1.0, 0.0);
        tess.addVertexWithUV(x + rdx + udx, y + rdy + udy, z + rdz + udz, 1.0, 1.0);
        tess.addVertexWithUV(x - rdx + udx, y - rdy + udy, z - rdz + udz, 0.0, 1.0);
        tess.draw();
    }

    private void drawShaderSafeCoreSphere(Site site) {
        SingularityVisual visual = site.visual;
        Color tint = visual.tint(), accent = visual.accent();
        float radius = site.radius;
        int stacks = 14, slices = 22;
        float baseR, baseG, baseB, coreAlpha;
        switch (visual.form()) {
            case LENS -> {
                baseR = capColor(0.03F + tint.red() * 0.10F, 0.24F);
                baseG = capColor(0.06F + tint.green() * 0.12F, 0.28F);
                baseB = capColor(0.11F + tint.blue() * 0.14F, 0.34F);
                coreAlpha = clamp01(0.92F * site.level);
            }
            case STAR -> {
                baseR = capColor(0.16F + tint.red() * 0.56F, 0.72F);
                baseG = capColor(0.14F + tint.green() * 0.52F, 0.68F);
                baseB = capColor(0.12F + tint.blue() * 0.48F, 0.64F);
                coreAlpha = clamp01(0.96F * site.level);
            }
            case PULSAR -> {
                baseR = capColor(0.03F + tint.red() * 0.12F, 0.24F);
                baseG = capColor(0.03F + tint.green() * 0.12F, 0.24F);
                baseB = capColor(0.05F + tint.blue() * 0.15F, 0.28F);
                coreAlpha = clamp01(0.96F * site.level);
            }
            default -> {
                baseR = 0.015F;
                baseG = 0.015F;
                baseB = 0.025F;
                coreAlpha = clamp01(0.97F * site.level);
            }
        }

        Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        tess.setBrightness(0x00F000F0);
        for (int i = 0; i < stacks; i++) {
            double lat0 = Math.PI * i / stacks;
            double lat1 = Math.PI * (i + 1) / stacks;
            double y0 = Math.cos(lat0), sr0 = Math.sin(lat0);
            double y1 = Math.cos(lat1), sr1 = Math.sin(lat1);
            double v0 = (double) i / stacks, v1 = (double) (i + 1) / stacks;
            for (int j = 0; j < slices; j++) {
                double lon0 = TAU * j / slices;
                double lon1 = TAU * (j + 1) / slices;
                double c0 = Math.cos(lon0), s0 = Math.sin(lon0);
                double c1 = Math.cos(lon1), s1 = Math.sin(lon1);
                double u0 = (double) j / slices, u1 = (double) (j + 1) / slices;

                addSphereVertex(
                    tess,
                    site,
                    radius,
                    sr0 * c0,
                    y0,
                    sr0 * s0,
                    u0,
                    v0,
                    baseR,
                    baseG,
                    baseB,
                    coreAlpha,
                    accent);
                addSphereVertex(
                    tess,
                    site,
                    radius,
                    sr0 * c1,
                    y0,
                    sr0 * s1,
                    u1,
                    v0,
                    baseR,
                    baseG,
                    baseB,
                    coreAlpha,
                    accent);
                addSphereVertex(
                    tess,
                    site,
                    radius,
                    sr1 * c1,
                    y1,
                    sr1 * s1,
                    u1,
                    v1,
                    baseR,
                    baseG,
                    baseB,
                    coreAlpha,
                    accent);
                addSphereVertex(
                    tess,
                    site,
                    radius,
                    sr1 * c0,
                    y1,
                    sr1 * s0,
                    u0,
                    v1,
                    baseR,
                    baseG,
                    baseB,
                    coreAlpha,
                    accent);
            }
        }
        tess.draw();
    }

    private void addSphereVertex(Tessellator tess, Site site, float radius, double nx, double ny, double nz, double u,
        double v, float baseR, float baseG, float baseB, float alpha, Color accent) {
        float facing = (float) Math.max(0.0, nx * fx + ny * fy + nz * fz);
        float rim = (float) Math.pow(1.0F - facing, 2.4);
        float rimScale = site.visual.form() == SingularityVisual.Form.STAR ? 0.14F
            : site.visual.form() == SingularityVisual.Form.PULSAR ? 0.28F : 0.20F;
        float r = capColor(baseR + accent.red() * rim * rimScale, 0.74F);
        float g = capColor(baseG + accent.green() * rim * rimScale, 0.74F);
        float b = capColor(baseB + accent.blue() * rim * rimScale, 0.74F);
        tess.setNormal((float) nx, (float) ny, (float) nz);
        tess.setColorRGBA_F(r, g, b, alpha);
        tess.addVertexWithUV(site.x + nx * radius, site.y + ny * radius, site.z + nz * radius, u, v);
    }

    private void drawShaderSafePhotonRing(Site site) {
        SingularityVisual visual = site.visual;
        Color tint = visual.tint(), accent = visual.accent();
        float inner = site.radius * 0.98F;
        float mid = site.radius * 1.07F;
        float outer = site.radius * 1.24F;
        float peakAlpha = clamp01((0.34F + 0.14F * Math.min(1.0F, visual.horizon())) * site.level);
        float r = capColor(accent.red() * 0.65F + tint.red() * 0.35F + 0.08F, 0.78F);
        float g = capColor(accent.green() * 0.65F + tint.green() * 0.35F + 0.08F, 0.78F);
        float b = capColor(accent.blue() * 0.65F + tint.blue() * 0.35F + 0.08F, 0.78F);
        int segments = 36;
        Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        tess.setBrightness(0x00F000F0);
        tess.setNormal(fx, fy, fz);
        for (int i = 0; i < segments; i++) {
            double a0 = TAU * i / segments;
            double a1 = TAU * (i + 1) / segments;
            double c0 = Math.cos(a0), s0 = Math.sin(a0);
            double c1 = Math.cos(a1), s1 = Math.sin(a1);
            float shimmer0 = 0.80F + 0.20F * (float) Math.cos(a0 - site.seconds * 0.9 + visual.seed());
            float shimmer1 = 0.80F + 0.20F * (float) Math.cos(a1 - site.seconds * 0.9 + visual.seed());
            double u0 = (double) i / segments, u1 = (double) (i + 1) / segments;

            // Inner feather: inner (alpha 0) -> mid (peakAlpha)
            tess.setColorRGBA_F(r, g, b, 0.0F);
            addCamRingVertex(tess, site, inner * c0, inner * s0, u0, 0.0);
            addCamRingVertex(tess, site, inner * c1, inner * s1, u1, 0.0);
            tess.setColorRGBA_F(r, g, b, peakAlpha * shimmer1);
            addCamRingVertex(tess, site, mid * c1, mid * s1, u1, 0.5);
            tess.setColorRGBA_F(r, g, b, peakAlpha * shimmer0);
            addCamRingVertex(tess, site, mid * c0, mid * s0, u0, 0.5);

            // Outer feather: mid (peakAlpha) -> outer (alpha 0)
            tess.setColorRGBA_F(r, g, b, peakAlpha * shimmer0);
            addCamRingVertex(tess, site, mid * c0, mid * s0, u0, 0.5);
            tess.setColorRGBA_F(r, g, b, peakAlpha * shimmer1);
            addCamRingVertex(tess, site, mid * c1, mid * s1, u1, 0.5);
            tess.setColorRGBA_F(r, g, b, 0.0F);
            addCamRingVertex(tess, site, outer * c1, outer * s1, u1, 1.0);
            addCamRingVertex(tess, site, outer * c0, outer * s0, u0, 1.0);
        }
        tess.draw();
    }

    private void addCamRingVertex(Tessellator tess, Site site, double a, double b, double u, double v) {
        tess.addVertexWithUV(site.x + a * rx + b * ux, site.y + a * ry + b * uy, site.z + a * rz + b * uz, u, v);
    }

    private void drawShaderSafeTiltedDisk(Site site, Module module, double reach, double inclination, boolean broad) {
        SingularityVisual visual = site.visual;
        Color tint = visual.tint(), accent = visual.accent();
        double axX = site.localX, axY = 0.0, axZ = site.localZ;
        double cosT = Math.cos(inclination), sinT = Math.sin(inclination);
        double bxX = -cosT * site.localZ, bxY = sinT, bxZ = cosT * site.localX;
        double nX = axY * bxZ - axZ * bxY;
        double nY = axZ * bxX - axX * bxZ;
        double nZ = axX * bxY - axY * bxX;
        if (nX * fx + nY * fy + nZ * fz < 0.0) {
            nX = -nX;
            nY = -nY;
            nZ = -nZ;
        }
        double inner = Math.max(site.radius * 1.18, broad ? site.radius * 1.24 : reach * 0.68);
        double outer = Math.max(inner + site.radius * 0.45, broad ? reach * 0.88 : reach * 0.84);
        double mid = inner + (outer - inner) * (broad ? 0.34 : 0.50);
        float peakAlpha = clamp01((broad ? 0.30F : 0.34F) * Math.min(1.0F, module.strength()) * site.level);
        float rIn = capColor(accent.red() * 0.72F + tint.red() * 0.28F, 0.76F);
        float gIn = capColor(accent.green() * 0.72F + tint.green() * 0.28F, 0.76F);
        float bIn = capColor(accent.blue() * 0.72F + tint.blue() * 0.28F, 0.76F);
        float rOut = capColor(tint.red() * 0.75F + accent.red() * 0.25F, 0.68F);
        float gOut = capColor(tint.green() * 0.75F + accent.green() * 0.25F, 0.68F);
        float bOut = capColor(tint.blue() * 0.75F + accent.blue() * 0.25F, 0.68F);
        double spinPhase = site.seconds * (TAU / Math.max(1.2, module.period())) + module.seed() * 0.17;
        int segments = 40;
        Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        tess.setBrightness(0x00F000F0);
        tess.setNormal((float) nX, (float) nY, (float) nZ);
        for (int i = 0; i < segments; i++) {
            double a0 = TAU * i / segments;
            double a1 = TAU * (i + 1) / segments;
            double c0 = Math.cos(a0), s0 = Math.sin(a0);
            double c1 = Math.cos(a1), s1 = Math.sin(a1);
            float wave0 = 0.70F + 0.30F * (float) Math.cos(2.0 * a0 - spinPhase);
            float wave1 = 0.70F + 0.30F * (float) Math.cos(2.0 * a1 - spinPhase);
            double u0 = (double) i / segments, u1 = (double) (i + 1) / segments;

            // Inner -> Mid
            tess.setColorRGBA_F(rIn, gIn, bIn, 0.0F);
            addPlaneVertex(tess, site, axX, axY, axZ, bxX, bxY, bxZ, inner * c0, inner * s0, u0, 0.0);
            addPlaneVertex(tess, site, axX, axY, axZ, bxX, bxY, bxZ, inner * c1, inner * s1, u1, 0.0);
            tess.setColorRGBA_F(rIn, gIn, bIn, peakAlpha * wave1);
            addPlaneVertex(tess, site, axX, axY, axZ, bxX, bxY, bxZ, mid * c1, mid * s1, u1, 0.5);
            tess.setColorRGBA_F(rIn, gIn, bIn, peakAlpha * wave0);
            addPlaneVertex(tess, site, axX, axY, axZ, bxX, bxY, bxZ, mid * c0, mid * s0, u0, 0.5);

            // Mid -> Outer
            tess.setColorRGBA_F(rIn, gIn, bIn, peakAlpha * wave0);
            addPlaneVertex(tess, site, axX, axY, axZ, bxX, bxY, bxZ, mid * c0, mid * s0, u0, 0.5);
            tess.setColorRGBA_F(rIn, gIn, bIn, peakAlpha * wave1);
            addPlaneVertex(tess, site, axX, axY, axZ, bxX, bxY, bxZ, mid * c1, mid * s1, u1, 0.5);
            tess.setColorRGBA_F(rOut, gOut, bOut, 0.0F);
            addPlaneVertex(tess, site, axX, axY, axZ, bxX, bxY, bxZ, outer * c1, outer * s1, u1, 1.0);
            addPlaneVertex(tess, site, axX, axY, axZ, bxX, bxY, bxZ, outer * c0, outer * s0, u0, 1.0);
        }
        tess.draw();
    }

    private void addPlaneVertex(Tessellator tess, Site site, double axX, double axY, double axZ, double bxX, double bxY,
        double bxZ, double a, double b, double u, double v) {
        tess.addVertexWithUV(site.x + axX * a + bxX * b, site.y + axY * a + bxY * b, site.z + axZ * a + bxZ * b, u, v);
    }

    private void drawShaderSafePolarJets(Site site, Module module, double reach, double inclination) {
        Color tint = site.visual.tint(), accent = site.visual.accent();
        double cosT = Math.cos(inclination), sinT = Math.sin(inclination);
        // Orthogonal normal to disk plane spanned by ax=(localX,0,localZ) and bx=(-cosT*localZ,sinT,cosT*localX).
        double dirX = sinT * site.localZ, dirY = cosT, dirZ = -sinT * site.localX;
        double sideX = dirY * fz - dirZ * fy;
        double sideY = dirZ * fx - dirX * fz;
        double sideZ = dirX * fy - dirY * fx;
        double sideLen = Math.sqrt(sideX * sideX + sideY * sideY + sideZ * sideZ);
        if (sideLen < 1.0E-4) return;
        sideX /= sideLen;
        sideY /= sideLen;
        sideZ /= sideLen;
        double baseOffset = site.radius * 1.02;
        double tipOffset = Math.max(site.radius * 2.2, Math.min(reach * 0.72, 3.6));
        double baseHalf = site.radius * 0.16;
        double tipHalf = site.radius * 0.42;
        float alpha = clamp01(0.24F * Math.min(1.0F, module.strength()) * site.level);
        float r = capColor(accent.red() * 0.6F + tint.red() * 0.4F, 0.76F);
        float g = capColor(accent.green() * 0.6F + tint.green() * 0.4F, 0.76F);
        float b = capColor(accent.blue() * 0.6F + tint.blue() * 0.4F, 0.76F);
        Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        tess.setBrightness(0x00F000F0);
        tess.setNormal(fx, fy, fz);
        for (int sign = -1; sign <= 1; sign += 2) {
            double bx = site.x + dirX * baseOffset * sign;
            double by = site.y + dirY * baseOffset * sign;
            double bz = site.z + dirZ * baseOffset * sign;
            double tx = site.x + dirX * tipOffset * sign;
            double ty = site.y + dirY * tipOffset * sign;
            double tz = site.z + dirZ * tipOffset * sign;
            tess.setColorRGBA_F(r, g, b, alpha);
            tess.addVertexWithUV(bx - sideX * baseHalf, by - sideY * baseHalf, bz - sideZ * baseHalf, 0.0, 0.0);
            tess.addVertexWithUV(bx + sideX * baseHalf, by + sideY * baseHalf, bz + sideZ * baseHalf, 1.0, 0.0);
            tess.setColorRGBA_F(r, g, b, 0.0F);
            tess.addVertexWithUV(tx + sideX * tipHalf, ty + sideY * tipHalf, tz + sideZ * tipHalf, 1.0, 1.0);
            tess.addVertexWithUV(tx - sideX * tipHalf, ty - sideY * tipHalf, tz - sideZ * tipHalf, 0.0, 1.0);
        }
        tess.draw();
    }

    private void drawShaderSafeOrbitParticles(Site site, SingularityPreset seat, double reach, double inclination) {
        SingularityVisual visual = site.visual;
        Color tint = visual.tint(), accent = visual.accent();
        int count = seat == SingularityPreset.AGGREGATE_INTAKE ? 20
            : visual.type() == SingularityType.RUNAWAY ? 18 : 14;
        double cosT = Math.cos(inclination), sinT = Math.sin(inclination);
        double axX = site.localX, axY = 0.0, axZ = site.localZ;
        double bxX = -cosT * site.localZ, bxY = sinT, bxZ = cosT * site.localX;
        double nX = axY * bxZ - axZ * bxY;
        double nY = axZ * bxX - axX * bxZ;
        double nZ = axX * bxY - axY * bxX;
        float pr = capColor(accent.red() * 0.72F + tint.red() * 0.28F + 0.06F, 0.76F);
        float pg = capColor(accent.green() * 0.72F + tint.green() * 0.28F + 0.06F, 0.76F);
        float pb = capColor(accent.blue() * 0.72F + tint.blue() * 0.28F + 0.06F, 0.76F);
        Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        tess.setBrightness(0x00F000F0);
        tess.setNormal(fx, fy, fz);
        for (int i = 0; i < count; i++) {
            double frac = (double) i / count;
            double orbitR = site.radius * 1.38 + (reach * 0.78 - site.radius * 1.38) * ((i * 0.6180339887) % 1.0);
            double angularSpeed = (0.55 + 0.65 * (1.0 - frac)) * (0.65 + visual.spin());
            double angle = frac * TAU + site.seconds * angularSpeed + visual.seed() * 0.37;
            double lift = Math.sin(angle * 2.0 + i) * site.radius * 0.22;
            double a = Math.cos(angle) * orbitR;
            double b = Math.sin(angle) * orbitR;
            double px = site.x + axX * a + bxX * b + nX * lift;
            double py = site.y + axY * a + bxY * b + nY * lift;
            double pz = site.z + axZ * a + bxZ * b + nZ * lift;
            float size = site.radius * (0.14F + 0.08F * (float) ((i * 0.37) % 1.0));
            float alpha = clamp01((0.26F + 0.12F * (float) (0.5 + 0.5 * Math.sin(angle + i))) * site.level);
            if (alpha <= 0.002F) continue;
            double rdx = rx * size, rdy = ry * size, rdz = rz * size;
            double udx = ux * size, udy = uy * size, udz = uz * size;
            tess.setColorRGBA_F(pr, pg, pb, alpha);
            tess.addVertexWithUV(px - rdx - udx, py - rdy - udy, pz - rdz - udz, 0.0, 0.0);
            tess.addVertexWithUV(px + rdx - udx, py + rdy - udy, pz + rdz - udz, 1.0, 0.0);
            tess.addVertexWithUV(px + rdx + udx, py + rdy + udy, pz + rdz + udz, 1.0, 1.0);
            tess.addVertexWithUV(px - rdx + udx, py - rdy + udy, pz - rdz + udz, 0.0, 1.0);
        }
        tess.draw();
    }

    private void drawShaderSafePressure(TileRunawaySingularity node, Site site, Module wire, double progress) {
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
        Color tint = site.visual.tint(), accent = site.visual.accent();
        double px = site.x + (peer.xCoord - node.xCoord) * progress;
        double py = site.y + (peer.yCoord - node.yCoord) * progress;
        double pz = site.z + (peer.zCoord - node.zCoord) * progress;
        drawShaderSafeBillboard(
            px,
            py,
            pz,
            0.16F,
            capColor(tint.red() * 0.5F + accent.red() * 0.5F + 0.1F, 0.78F),
            capColor(tint.green() * 0.5F + accent.green() * 0.5F + 0.1F, 0.78F),
            capColor(tint.blue() * 0.5F + accent.blue() * 0.5F + 0.1F, 0.78F),
            clamp01(0.45F * site.level));
    }

    private static void setGlCap(int cap, boolean enabled) {
        if (enabled) GL11.glEnable(cap);
        else GL11.glDisable(cap);
    }

    private static float clamp01(float v) {
        return v <= 0.0F ? 0.0F : Math.min(1.0F, v);
    }

    private static float capColor(float v, float max) {
        return v <= 0.0F ? 0.0F : Math.min(max, v);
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
