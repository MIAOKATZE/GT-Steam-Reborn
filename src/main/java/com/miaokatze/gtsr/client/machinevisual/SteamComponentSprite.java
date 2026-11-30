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
    private final boolean end;

    private SteamComponentSprite(String name, String casingTexture, Shape shape, boolean end) {
        super(name);
        this.casingTexture = casingTexture;
        this.shape = shape;
        this.end = end;
    }

    public static IIcon register(IIconRegister register, String name, String casingTexture, Shape shape, boolean end) {
        if (!(register instanceof TextureMap atlas)) {
            throw new IllegalArgumentException("Steam components require the block texture atlas");
        }
        SteamComponentSprite sprite = new SteamComponentSprite(name, casingTexture, shape, end);
        if (!atlas.setTextureEntry(name, sprite)) return atlas.getTextureExtry(name);
        return sprite;
    }

    @Override
    public boolean hasCustomLoader(IResourceManager manager, ResourceLocation location) {
        return true;
    }

    @Override
    public boolean load(IResourceManager manager, ResourceLocation location) {
        BufferedImage image = compose(manager, casingTexture, shape, end);
        width = image.getWidth();
        height = image.getHeight();
        setFramesTextureData(
            Collections.singletonList(new int[][] { image.getRGB(0, 0, width, height, null, 0, width) }));
        // Forge's custom loader returns false to continue normal atlas stitching and upload.
        return false;
    }

    public static BufferedImage readFireboxSide(IResourceManager manager, BlockSteamComponent component) {
        return compose(manager, component.casingTexture(), Shape.FIREBOX, false);
    }

    private static BufferedImage compose(IResourceManager manager, String casingTexture, Shape shape, boolean end) {
        String detailTexture = switch (shape) {
            case PIPE -> "MACHINE_CASING_PIPE_STEEL";
            case GEARBOX -> "MACHINE_CASING_GEARBOX_STEEL";
            case FIREBOX -> end ? "MACHINE_CASING_FIREBOX_STEEL_TOP" : "MACHINE_CASING_FIREBOX_STEEL";
        };
        return compose(read(manager, detailTexture), read(manager, casingTexture), shape == Shape.FIREBOX && !end);
    }

    private static BufferedImage compose(BufferedImage detail, BufferedImage casing, boolean grate) {
        if (detail.getWidth() != detail.getHeight() || casing.getWidth() != casing.getHeight()) {
            throw new IllegalArgumentException("Steam component source textures must be square");
        }
        int size = Math.max(detail.getWidth(), casing.getWidth());
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        // The firebox detail includes the full steel grate and the dark opening near its lower right edge.
        int right = grate ? 15 : 13;
        int bottom = grate ? 14 : 13;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                boolean recess = x * 16 >= size * 3 && x * 16 < size * right
                    && y * 16 >= size * 3
                    && y * 16 < size * bottom;
                BufferedImage source = recess ? detail : casing;
                image.setRGB(x, y, source.getRGB(x * source.getWidth() / size, y * source.getHeight() / size));
            }
        }
        return image;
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
