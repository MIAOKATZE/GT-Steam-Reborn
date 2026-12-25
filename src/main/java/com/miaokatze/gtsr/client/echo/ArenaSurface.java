// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ChunkProviderClient;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.entity.Entity;
import net.minecraft.util.IIcon;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.echo.BossFieldMesh.Style;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;

/** One impact owns its sampled atlas patches. All motion is evaluated against that impact's clock. */
final class ArenaSurface {

    static final int PROBES_PER_TICK = 80, MAX_TILES = 64;
    static final int VERTICES = 4 + 24 + 24; // contact shadow, paving, detached chip
    private static final int RANGE = 48;
    final Tile[] tiles;
    final Style style;
    int size, probes;

    ArenaSurface(Style style, int limit, int particles) {
        this.style = style;
        int count = style == Style.FOUNDRY ? 36 : style == Style.HIVE ? 24 : 20;
        tiles = new Tile[Math.min(limit, count >> particles)];
    }

    void capture(WorldClient world, Entity eye, CombatEffects.Signal s, int skill) {
        IChunkProvider provider = world.getChunkProvider();
        if (!(provider instanceof ChunkProviderClient)) return;
        scatter(s.geometry, s.sequence, s.duration, skill, eye.posX, eye.posY, eye.posZ, (x, y, z) -> {
            // In 1.7.10 chunkExists on the client always succeeds. Its cache lookup returns an empty
            // sentinel on a miss. Never call the equivalent method on a generating provider.
            if (!provider.chunkExists(x >> 4, z >> 4)) return null;
            Chunk chunk = provider.provideChunk(x >> 4, z >> 4);
            return sample(chunk, x, y, z, world.skylightSubtracted);
        });
    }

    static Tile sample(Chunk chunk, int x, double y, int z, int darkness) {
        if (chunk == null || !chunk.isChunkLoaded || chunk.isEmpty()) return null;
        int bx = x & 15, bz = z & 15;
        for (int by = Math.min(255, (int) Math.floor(y + 1.99)); by >= Math.max(0, y - 6); by--) {
            Block block = chunk.getBlock(bx, by, bz);
            Material material = block.getMaterial();
            if (material == Material.air) continue;
            // Stop at the first obstruction. Looking through water, stairs or machinery exposes false floors.
            if (by >= 255 || by + 1 > y + 1.99
                || material.isLiquid()
                || !block.isOpaqueCube()
                || !block.renderAsNormalBlock()
                || block.getRenderType() != 0) return null;
            int meta = chunk.getBlockMetadata(bx, by, bz);
            if (block.hasTileEntity(meta)) return null;
            IIcon top = block.getIcon(1, meta), side = block.getIcon(2, meta);
            if (top == null || side == null) return null;
            int sky = chunk.getSavedLightValue(EnumSkyBlock.Sky, bx, by + 1, bz) - darkness;
            int torch = chunk.getSavedLightValue(EnumSkyBlock.Block, bx, by + 1, bz);
            return new Tile(x, by + 1, z, top, side, block.getRenderColor(meta), .5 + Math.max(sky, torch) / 30D);
        }
        return null;
    }

    interface Sampler {

        Tile read(int x, double y, int z);
    }

    void scatter(CombatGeometry g, int sequence, int duration, int skill, double ex, double ey, double ez,
        Sampler sampler) {
        if (g.radius <= 0 || Math.abs(ey - g.y) > RANGE) return;
        boolean lane = g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN;
        boolean charge = lane && style == Style.FOUNDRY && skill == 2;
        double offset = (sequence * 73L & 255) / 256D;
        for (int i = 0; i < tiles.length; i++) {
            // Interleave three broken rings. Keep the same prefix for observers with fewer particles.
            double u = (i * .61803398875 + offset) % 1, noise = (i * .41421356 + offset) % 1;
            double v = .22 + i % 3 * .29 + .13 * noise;
            double[] p = CombatEffectsClient.point(g, u, lane ? 2 * v - 1 : v);
            int x = (int) Math.floor(p[0]), z = (int) Math.floor(p[1]);
            double dx = x + .5 - ex, dz = z + .5 - ez;
            if (dx * dx + dz * dz > RANGE * RANGE || !g.contains(x + .5, g.y, z + .5) || occupied(x, z)) continue;
            probes++;
            Tile tile = sampler.read(x, g.y, z);
            if (tile == null || !g.contains(x + .5, tile.y, z + .5)) continue;
            double angle = lane ? Math.atan2(g.tz - g.z, g.tx - g.x) : Math.atan2(z + .5 - g.z, x + .5 - g.x);
            tile.dx = Math.cos(angle);
            tile.dz = Math.sin(angle);
            tile.noise = noise;
            double wave = lane ? u : v;
            if (style == Style.MIRROR) wave = 1 - wave;
            tile.start = charge ? Math.max(0, u * 21.1 - 5.5) / .65 : wave * duration * .32;
            tile.end = Math.min(duration, tile.start + (charge ? 7 : duration * (.62 + noise * .06)));
            if (tile.end - tile.start < 2) continue;
            tiles[size++] = tile;
        }
    }

    private boolean occupied(int x, int z) {
        for (int i = 0; i < size; i++) if (tiles[i].x == x && tiles[i].z == z) return true;
        return false;
    }

    int draw(Minecraft mc, double age, double ox, double oy, double oz, int budget) {
        int used = 0;
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glBegin(GL11.GL_QUADS);
        for (int i = 0; i < size; i++) {
            Tile tile = tiles[i];
            tile.alpha = 0;
            if (age <= tile.start || age >= tile.end || used + VERTICES > budget) continue;
            double x = tile.x + .5, z = tile.z + .5, dx = x - ox, dz = z - oz, dy = tile.y - oy;
            double d = Math.sqrt(dx * dx + dz * dz + dy * dy);
            if (d < 2 || d >= RANGE) continue;
            tile.pose(style, age);
            tile.alpha *= Math.min(1, Math.min(d - 2, (RANGE - d) / 8));
            double w = tile.width, y = tile.y + .018;
            GL11.glColor4d(.05, .04, .07, tile.alpha * (.54 - .18 * tile.lift));
            GL11.glVertex3d(x - w, y, z - w);
            GL11.glVertex3d(x - w, y, z + w);
            GL11.glVertex3d(x + w, y, z + w);
            GL11.glVertex3d(x + w, y, z - w);
            used += VERTICES;
        }
        GL11.glEnd();
        if (used == 0) return 0;
        mc.getTextureManager()
            .bindTexture(TextureMap.locationBlocksTexture);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_CULL_FACE);
        try {
            for (int i = 0; i < size; i++) {
                Tile tile = tiles[i];
                if (tile.alpha <= 0) continue;
                tile.draw(style, false);
                tile.draw(style, true);
            }
        } finally {
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
        }
        return used;
    }

    static final class Tile {

        final int x, y, z, color;
        final IIcon top, side;
        final double light;
        double start, end, dx, dz, noise;
        double lift, shift, pitch, spin, width, thickness, alpha;

        Tile(int x, int y, int z, IIcon top, IIcon side, int color, double light) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.top = top;
            this.side = side;
            this.color = color;
            this.light = light;
        }

        void pose(Style style, double age) {
            double t = Math.max(0, Math.min(1, (age - start) / (end - start)));
            double arc = 4 * t * (1 - t), strength = .63 + .37 * noise;
            alpha = Math.min(1, arc * 3);
            spin = 0;
            width = .32 + .15 * noise;
            thickness = .14 + .16 * noise;
            switch (style) {
                case HIVE:
                    width *= .58;
                    thickness *= 1.35;
                    lift = 1.32 * strength * arc;
                    shift = .36 * arc;
                    pitch = 62 * arc;
                    spin = 145 * arc * noise;
                    break;
                case ROYAL:
                    width = .47;
                    lift = .64 * arc;
                    shift = .25 * arc;
                    pitch = 79 * arc;
                    break;
                case MIRROR:
                    lift = .86 * strength * arc;
                    shift = -.53 * arc;
                    pitch = -48 * arc;
                    spin = 220 * (t - .5) * arc;
                    break;
                case COURT:
                    thickness *= .65;
                    lift = 1.48 * strength * (1 - Math.pow(1 - arc, 3));
                    shift = .08 * arc;
                    pitch = 12 * arc;
                    spin = -25 * arc;
                    break;
                default:
                    lift = 1.14 * strength * arc;
                    shift = .24 * arc;
                    pitch = (19 + 26 * noise) * arc;
            }
        }

        void draw(Style style, boolean chip) {
            double w = chip ? width * .26 : width, h = chip ? w * 1.4 : thickness;
            double scatter = chip ? .33 + .28 * lift : 0;
            GL11.glPushMatrix();
            try {
                GL11.glTranslated(
                    x + .5 + dx * shift - dz * scatter,
                    y + lift * (chip ? 1.34 : 1),
                    z + .5 + dz * shift + dx * scatter);
                GL11.glRotated(pitch * (chip ? -3 : 1), dz, 0, -dx);
                GL11.glRotated(spin, 0, 1, 0);
                GL11.glBegin(GL11.GL_QUADS);
                try {
                    tint(color, light);
                    cap(top, w, 0, 1);
                    tint(style.edge, .64);
                    cap(side, w, -h, -1);
                    for (int face = 0; face < 4; face++) {
                        double ax = face == 0 || face == 3 ? -w : w, az = face < 2 ? -w : w;
                        tint(0xFFFFFF, light * (face % 2 == 0 ? .83 : .67));
                        vertex(side, ax, 0, az, 8 - 16 * w, 0);
                        vertex(side, -az, 0, ax, 8 + 16 * w, 0);
                        tint(style.edge, .56);
                        vertex(side, -az, -h, ax, 8 + 16 * w, 16 * h);
                        vertex(side, ax, -h, az, 8 - 16 * w, 16 * h);
                    }
                } finally {
                    GL11.glEnd();
                }
            } finally {
                GL11.glPopMatrix();
            }
        }

        private void tint(int rgb, double shade) {
            GL11.glColor4d(
                (rgb >> 16 & 255) * shade / 255,
                (rgb >> 8 & 255) * shade / 255,
                (rgb & 255) * shade / 255,
                alpha * .92);
        }

        private static void cap(IIcon icon, double w, double y, int sign) {
            double u = 16 * w, v = sign * u;
            vertex(icon, -w, y, -sign * w, 8 - u, 8 - v);
            vertex(icon, -w, y, sign * w, 8 - u, 8 + v);
            vertex(icon, w, y, sign * w, 8 + u, 8 + v);
            vertex(icon, w, y, -sign * w, 8 + u, 8 - v);
        }

        private static void vertex(IIcon icon, double x, double y, double z, double u, double v) {
            GL11.glTexCoord2f(icon.getInterpolatedU(u), icon.getInterpolatedV(v));
            GL11.glVertex3d(x, y, z);
        }
    }
}
