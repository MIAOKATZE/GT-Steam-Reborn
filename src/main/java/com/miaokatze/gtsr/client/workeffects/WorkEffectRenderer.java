// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.workeffects;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.imageio.ImageIO;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.culling.Frustrum;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.opengl.GL11;

import com.gtnewhorizon.gtnhlib.util.CoordinatePacker;
import com.miaokatze.gtsr.client.machinevisual.MachineVisualClient;
import com.miaokatze.gtsr.client.machinevisual.SteamComponentSprite;
import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.machinevisual.FireboxFrame;
import com.miaokatze.gtsr.common.workeffects.FireboxEffects;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/** Working grate foreground over the native block faces, independent of the machine TESR. */
@SideOnly(Side.CLIENT)
public final class WorkEffectRenderer implements IResourceManagerReloadListener {

    private static final WorkEffectRenderer INSTANCE = new WorkEffectRenderer();
    private static final ResourceLocation FOREGROUND = new ResourceLocation("gtsr", "workeffects/firebox_grate.png");
    private static final int[][] NORMALS = { { 0, 0, -1 }, { 0, 0, 1 }, { -1, 0, 0 }, { 1, 0, 0 } };
    private static final String[] NATIVE_MATERIALS = { "BRONZE", "STEEL", "TITANIUM", "TUNGSTENSTEEL" };
    private static final int MAX_ENTRIES = 8192;
    private static List<List<double[]>> openings = Collections.emptyList();
    private static boolean foregroundAvailable;
    private static long renderedFrames;
    private static long renderedFaces;

    private final Map<Key, Entry> entries = new LinkedHashMap<>();
    private final Map<Key, long[]> removals = new LinkedHashMap<>();
    private final Set<Entry> active = new HashSet<>();
    private final LongOpenHashSet drawn = new LongOpenHashSet();
    private World world;
    private long session;

    private static final class Key {

        private final long owner, area;

        Key(FireboxFrame frame) {
            owner = CoordinatePacker.pack(frame.x, frame.y, frame.z);
            area = (long) frame.chunkX << 32 | frame.chunkZ & 0xffffffffL;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && owner == key.owner && area == key.area;
        }

        @Override
        public int hashCode() {
            return 31 * Long.hashCode(owner) + Long.hashCode(area);
        }
    }

    private static final class Entry {

        final int chunkX, chunkZ;
        final int[] cells;
        final long generation;
        long sequence;

        Entry(FireboxFrame frame) {
            chunkX = frame.chunkX;
            chunkZ = frame.chunkZ;
            cells = frame.cells;
            generation = frame.generation;
            sequence = frame.sequence;
        }
    }

    private WorkEffectRenderer() {}

    public static void listen() {
        MinecraftForge.EVENT_BUS.register(INSTANCE);
        ((IReloadableResourceManager) Minecraft.getMinecraft()
            .getResourceManager()).registerReloadListener(INSTANCE);
    }

    @Override
    public void onResourceManagerReload(IResourceManager manager) {
        BufferedImage foreground = image(manager, FOREGROUND);
        ArrayList<List<double[]>> next = new ArrayList<>(FireboxEffects.MATERIAL_COUNT);
        for (String material : NATIVE_MATERIALS) {
            String path = "textures/blocks/iconsets/MACHINE_CASING_FIREBOX_" + material + ".png";
            next.add(FireboxGrateMask.openings(image(manager, new ResourceLocation("gregtech", path)), foreground));
        }
        next.add(
            FireboxGrateMask
                .openings(SteamComponentSprite.readFireboxSide(manager, BlocksGTSR.aluminiumFirebox), foreground));
        next.add(
            FireboxGrateMask
                .openings(SteamComponentSprite.readFireboxSide(manager, BlocksGTSR.stainlessSteelFirebox), foreground));
        openings = Collections.unmodifiableList(next);
        foregroundAvailable = true;
    }

    private static BufferedImage image(IResourceManager manager, ResourceLocation location) {
        try (InputStream stream = manager.getResource(location)
            .getInputStream()) {
            BufferedImage image = ImageIO.read(stream);
            if (image == null) throw new IllegalStateException("Invalid firebox image: " + location);
            return image;
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot load firebox image: " + location, failure);
        }
    }

    public static void clear() {
        INSTANCE.entries.clear();
        INSTANCE.removals.clear();
        INSTANCE.active.clear();
        INSTANCE.drawn.clear();
        INSTANCE.world = null;
    }

    public static void accept(FireboxFrame frame, World world) {
        INSTANCE.acceptFrame(frame, world);
    }

    private void acceptFrame(FireboxFrame frame, World currentWorld) {
        if (world != currentWorld) {
            clear();
            world = currentWorld;
            session = frame.session;
        }
        if (session != frame.session) return;
        Key key = new Key(frame);
        Entry previous = entries.get(key);
        long[] removed = removals.get(key);
        if (previous != null && !follows(frame, previous.generation, previous.sequence)) return;
        if (removed != null && !follows(frame, removed[0], removed[1])) return;
        if (frame.operation == FireboxFrame.REMOVE) {
            if (previous != null) active.remove(entries.remove(key));
            removals.put(key, new long[] { frame.generation, frame.sequence });
            if (removals.size() > MAX_ENTRIES * 4) removals.remove(
                removals.keySet()
                    .iterator()
                    .next());
        } else if (frame.operation == FireboxFrame.INSTALL) {
            removals.remove(key);
            if (previous != null) active.remove(previous);
            else if (entries.size() >= MAX_ENTRIES) active.remove(
                entries.remove(
                    entries.keySet()
                        .iterator()
                        .next()));
            Entry entry = new Entry(frame);
            entries.put(key, entry);
            if (frame.working) active.add(entry);
        } else if (previous != null && previous.generation == frame.generation) {
            previous.sequence = frame.sequence;
            if (frame.operation == FireboxFrame.WORKING) active.add(previous);
            else active.remove(previous);
        }
    }

    private static boolean follows(FireboxFrame frame, long generation, long sequence) {
        return frame.generation > generation || frame.generation == generation && frame.sequence > sequence;
    }

    @SubscribeEvent
    public void render(RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        Entity eye = mc.renderViewEntity == null ? mc.thePlayer : mc.renderViewEntity;
        if (MachineVisualClient.quality() == MachineVisualClient.Quality.OFF || !foregroundAvailable
            || world == null
            || world != mc.theWorld
            || eye == null
            || active.isEmpty()) return;
        double cx = eye.lastTickPosX + (eye.posX - eye.lastTickPosX) * event.partialTicks;
        double cy = eye.lastTickPosY + (eye.posY - eye.lastTickPosY) * event.partialTicks;
        double cz = eye.lastTickPosZ + (eye.posZ - eye.lastTickPosZ) * event.partialTicks;
        Frustrum camera = new Frustrum();
        camera.setPosition(cx, cy, cz);
        drawn.clear();
        GL11.glPushMatrix();
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_LIGHTING_BIT
                | GL11.GL_TEXTURE_BIT
                | GL11.GL_CURRENT_BIT
                | GL11.GL_POLYGON_BIT);
        try {
            mc.getTextureManager()
                .bindTexture(FOREGROUND);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glAlphaFunc(GL11.GL_GREATER, .01F);
            GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
            GL11.glPolygonOffset(-1F, -1F);
            Tessellator tess = Tessellator.instance;
            tess.startDrawingQuads();
            tess.setBrightness(0x00f000f0);
            tess.setColorOpaque_F(1F, 1F, 1F);
            renderedFrames++;
            for (Entry entry : active) {
                int x0 = entry.chunkX << 4, z0 = entry.chunkZ << 4;
                if (!camera.isBoxInFrustum(x0, 0, z0, x0 + 16, world.getHeight(), z0 + 16)
                    || !world.blockExists(x0, 0, z0)) continue;
                for (int cell : entry.cells) {
                    int x = x0 + (cell & 15), z = z0 + (cell >> 4 & 15), y = cell >> 8 & 255;
                    int material = cell >>> 16;
                    List<double[]> mask = openings.get(material);
                    if (mask.isEmpty()) continue;
                    Block block = world.getBlock(x, y, z);
                    if (FireboxEffects.material(block, world.getBlockMetadata(x, y, z)) != material
                        || !drawn.add(CoordinatePacker.pack(x, y, z))) continue;
                    for (int side = 2; side < 6; side++) {
                        int[] normal = NORMALS[side - 2];
                        int nx = x + normal[0], nz = z + normal[2];
                        if (!world.blockExists(nx, y, nz) || !block.shouldSideBeRendered(world, nx, y, nz, side)) {
                            continue;
                        }
                        tess.setNormal(normal[0], 0, normal[2]);
                        for (double[] opening : mask) face(tess, x - cx, y - cy, z - cz, side, opening);
                        renderedFaces++;
                    }
                }
            }
            tess.draw();
        } finally {
            GL11.glPopAttrib();
            GL11.glPopMatrix();
        }
    }

    private static void face(Tessellator t, double x, double y, double z, int side, double[] opening) {
        double u0 = opening[0], v0 = opening[1], u1 = opening[2], v1 = opening[3];
        switch (side) {
            case 2 -> {
                t.addVertexWithUV(x + 1 - u0, y + 1 - v1, z, u0, v1);
                t.addVertexWithUV(x + 1 - u1, y + 1 - v1, z, u1, v1);
                t.addVertexWithUV(x + 1 - u1, y + 1 - v0, z, u1, v0);
                t.addVertexWithUV(x + 1 - u0, y + 1 - v0, z, u0, v0);
            }
            case 3 -> {
                t.addVertexWithUV(x + u0, y + 1 - v1, z + 1, u0, v1);
                t.addVertexWithUV(x + u1, y + 1 - v1, z + 1, u1, v1);
                t.addVertexWithUV(x + u1, y + 1 - v0, z + 1, u1, v0);
                t.addVertexWithUV(x + u0, y + 1 - v0, z + 1, u0, v0);
            }
            case 4 -> {
                t.addVertexWithUV(x, y + 1 - v1, z + u0, u0, v1);
                t.addVertexWithUV(x, y + 1 - v1, z + u1, u1, v1);
                t.addVertexWithUV(x, y + 1 - v0, z + u1, u1, v0);
                t.addVertexWithUV(x, y + 1 - v0, z + u0, u0, v0);
            }
            default -> {
                t.addVertexWithUV(x + 1, y + 1 - v1, z + 1 - u0, u0, v1);
                t.addVertexWithUV(x + 1, y + 1 - v1, z + 1 - u1, u1, v1);
                t.addVertexWithUV(x + 1, y + 1 - v0, z + 1 - u1, u1, v0);
                t.addVertexWithUV(x + 1, y + 1 - v0, z + 1 - u0, u0, v0);
            }
        }
    }

    public static String diagnostics() {
        int bronze = openings.isEmpty() ? 0
            : openings.get(0)
                .size();
        int steel = openings.isEmpty() ? 0
            : openings.get(1)
                .size();
        return "foreground=" + foregroundAvailable
            + ",bronze="
            + (bronze > 0)
            + ",steel="
            + (steel > 0)
            + ",bronzeOpenings="
            + bronze
            + ",steelOpenings="
            + steel
            + ",frames="
            + renderedFrames
            + ",faces="
            + renderedFaces;
    }
}
