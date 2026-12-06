// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.machinevisual;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;

import javax.imageio.ImageIO;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.IIcon;
import net.minecraft.util.ResourceLocation;

import com.miaokatze.gtsr.common.blocks.BlockSteamComponent;
import com.miaokatze.gtsr.common.blocks.BlockSteamComponent.Shape;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Composes GT casing and component visuals once per atlas load. */
@SideOnly(Side.CLIENT)
public final class SteamComponentSprite extends TextureAtlasSprite {

    private final String casingTexture;
    private final Shape shape;
    private final int materialColor;

    private SteamComponentSprite(String name, String casingTexture, Shape shape, int materialColor) {
        super(name);
        this.casingTexture = casingTexture;
        this.shape = shape;
        this.materialColor = materialColor;
    }

    public static IIcon register(IIconRegister register, String name, String casingTexture, Shape shape,
        int materialColor) {
        if (!(register instanceof TextureMap atlas)) {
            throw new IllegalArgumentException("Steam components require the block texture atlas");
        }
        SteamComponentSprite sprite = new SteamComponentSprite(name, casingTexture, shape, materialColor);
        if (!atlas.setTextureEntry(name, sprite)) return atlas.getTextureExtry(name);
        return sprite;
    }

    @Override
    public boolean hasCustomLoader(IResourceManager manager, ResourceLocation location) {
        return true;
    }

    @Override
    public boolean load(IResourceManager manager, ResourceLocation location) {
        BufferedImage image = compose(manager, casingTexture, shape, materialColor);
        width = image.getWidth();
        height = image.getHeight();
        setFramesTextureData(
            Collections.singletonList(new int[][] { image.getRGB(0, 0, width, height, null, 0, width) }));
        // Forge's custom loader returns false to continue normal atlas stitching and upload.
        return false;
    }

    public static BufferedImage readFireboxSide(IResourceManager manager, BlockSteamComponent component) {
        return compose(manager, component.casingTexture(), Shape.FIREBOX, 0);
    }

    private static BufferedImage compose(IResourceManager manager, String casingTexture, Shape shape,
        int materialColor) {
        String detailTexture = switch (shape) {
            case PIPE -> "MACHINE_CASING_PIPE_STEEL";
            case GEARBOX -> "MACHINE_CASING_GEARBOX_STEEL";
            case FIREBOX -> "MACHINE_CASING_FIREBOX_STEEL";
        };
        return compose(read(manager, detailTexture), read(manager, casingTexture), shape, materialColor);
    }

    private static BufferedImage compose(BufferedImage detail, BufferedImage casing, Shape shape, int materialColor) {
        if (detail.getWidth() != detail.getHeight() || casing.getWidth() != casing.getHeight()) {
            throw new IllegalArgumentException("Steam component source textures must be square");
        }
        int size = Math.max(detail.getWidth(), casing.getWidth());
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        boolean compact = hasCompactLayout(detail, shape);
        boolean grate = shape == Shape.FIREBOX;
        for (int y = 0; y < size; y++) {
            int gridY = y * 16 / size;
            for (int x = 0; x < size; x++) {
                int gridX = x * 16 / size;
                int pixel;
                if (containsDetail(shape, compact, gridX, gridY)) {
                    pixel = sample(detail, x, y, size);
                    if (shape == Shape.PIPE) {
                        // Across GT metals the Modernity bore is unpainted. Only its mounting lip changes metal.
                        boolean bore = compact && gridX >= 4 && gridX < 12 && gridY >= 4 && gridY < 12;
                        if (!compact) {
                            pixel = shelledPipe(pixel, sample(casing, x, y, size), materialColor);
                        } else if (!bore) {
                            pixel = pipeMetal(pixel, materialColor);
                        }
                    } else if (!grate) {
                        pixel = tint(pixel, materialColor, 255);
                    }
                } else {
                    pixel = sample(casing, x, y, size);
                    if (compact && grate && containsCompactGrateRim(gridX, gridY)) {
                        pixel = tint(sample(detail, x, y, size), pixel, luma(pixel));
                    }
                }
                image.setRGB(x, y, pixel);
            }
        }
        return image;
    }

    private static boolean hasCompactLayout(BufferedImage detail, Shape shape) {
        // Modernity has a central pipe bore, teeth along the top of the gear recess, and a lower first grate opening.
        // Detect these details in the active image so both layouts survive resource reloads and nearest-neighbor
        // scaling.
        return switch (shape) {
            case PIPE -> isDark(detail, 7, 7) && isDark(detail, 8, 8);
            case GEARBOX -> isDark(detail, 4, 4) && !isDark(detail, 7, 4);
            case FIREBOX -> !isDark(detail, 4, 4) && isDark(detail, 4, 5);
        };
    }

    private static boolean isDark(BufferedImage detail, int x, int y) {
        // The probes use the centers of the corresponding texels on a 16 × 16 reference tile.
        int pixel = sample(detail, x * 2 + 1, y * 2 + 1, 32);
        return (pixel >> 16 & 255) <= 20 && (pixel >> 8 & 255) <= 20 && (pixel & 255) <= 20;
    }

    private static boolean containsDetail(Shape shape, boolean compact, int x, int y) {
        if (compact) {
            if (shape == Shape.PIPE) return x >= 3 && x < 13 && y >= 3 && y < 13;
            // Keep the grate's two horizontal lips and four vertical supports.
            int left = shape == Shape.FIREBOX ? 3 : 4;
            return x >= left && x < 16 - left && y >= 4 && y < 12;
        }
        return switch (shape) {
            case PIPE -> {
                // The original three pipes have wider joints on alternating pairs of rows.
                int left = (y + 1) % 4 < 2 ? 3 : 4;
                yield x >= left && x < 16 - left && y >= 2 && y < 14;
            }
            case GEARBOX -> x >= 3 && x < 13 && y >= 3 && y < 13;
            case FIREBOX -> x >= 2 && x < 14 && y >= 2 && y < 14;
        };
    }

    private static boolean containsCompactGrateRim(int x, int y) {
        // Include the outer jambs, horizontal bevels, and the four small fasteners.
        if (x < 2 || x > 13) return false;
        return y >= 3 && y <= 12 || (y == 2 || y == 13) && (x <= 3 || x >= 12);
    }

    private static int sample(BufferedImage source, int x, int y, int size) {
        return source.getRGB(x * source.getWidth() / size, y * source.getHeight() / size);
    }

    private static int luma(int pixel) {
        int red = pixel >> 16 & 255;
        int green = pixel >> 8 & 255;
        int blue = pixel & 255;
        return (77 * red + 150 * green + 29 * blue + 128) >> 8;
    }

    private static int pipeMetal(int pixel, int color) {
        int shade = luma(pixel);
        int red = pipeChannel(shade, color >> 16 & 255);
        int green = pipeChannel(shade, color >> 8 & 255);
        int blue = pipeChannel(shade, color & 255);
        return pixel & 0xff000000 | red << 16 | green << 8 | blue;
    }

    private static int pipeChannel(int shade, int channel) {
        // The sprite is finished GT steel (#808080). Keep black and white as the ends of its shading ramp.
        if (shade <= 128) return (shade * channel + 64) / 128;
        return channel + ((shade - 128) * (255 - channel) + 63) / 127;
    }

    private static int shelledPipe(int pixel, int casing, int metal) {
        // Keep the raised side of each horizontal tube just below the surrounding casing.
        int reflectance = Math.min(240, 112 + (7 * luma(pixel) + 4) / 8);
        int shade = (luma(casing) * reflectance + 127) / 255;
        return colorAtShade(pixel, metal, luma(metal), shade);
    }

    private static int tint(int pixel, int color, int referenceLuma) {
        return colorAtShade(pixel, color, referenceLuma, luma(pixel));
    }

    private static int colorAtShade(int pixel, int color, int referenceLuma, int shade) {
        if (referenceLuma == 0) {
            // A black casing texel has no hue to transfer to the grate rim.
            return pixel & 0xff000000 | shade << 16 | shade << 8 | shade;
        }
        int rounding = referenceLuma / 2;
        int red = Math.min(255, (shade * (color >> 16 & 255) + rounding) / referenceLuma);
        int green = Math.min(255, (shade * (color >> 8 & 255) + rounding) / referenceLuma);
        int blue = Math.min(255, (shade * (color & 255) + rounding) / referenceLuma);
        return pixel & 0xff000000 | red << 16 | green << 8 | blue;
    }

    private static BufferedImage read(IResourceManager manager, String name) {
        ResourceLocation source = new ResourceLocation("gregtech", "textures/blocks/iconsets/" + name + ".png");
        try (InputStream stream = manager.getResource(source)
            .getInputStream()) {
            BufferedImage image = ImageIO.read(stream);
            if (image == null) throw new IOException("Unsupported image");
            return image;
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot load steam component texture " + source, exception);
        }
    }

    @Override
    public void generateMipmaps(int levels) {
        // Vanilla indexes every mip level before generating it; custom loaders supply the null slots.
        setFramesTextureData(Collections.singletonList(Arrays.copyOf(getFrameTextureData(0), levels + 1)));
        super.generateMipmaps(levels);
    }
}
