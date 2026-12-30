// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.machinevisual;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.data.IMetadataSection;
import net.minecraft.util.IIcon;
import net.minecraft.util.ResourceLocation;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.blocks.BlockSteamComponent;
import com.miaokatze.gtsr.common.blocks.BlockSteamComponent.Shape;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Composes GT casing and component visuals once per atlas load. */
@SideOnly(Side.CLIENT)
public final class SteamComponentSprite extends TextureAtlasSprite {

    private static final Logger LOG = LogManager.getLogger(SteamComponentSprite.class);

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
        IResourceManager manager = Minecraft.getMinecraft()
            .getResourceManager();
        if (manager != null && hasExternalTexture(manager, new ResourceLocation(name))) {
            // Allow external resource packs providing gtsr:textures/blocks/<name>.png (and optional .png.mcmeta)
            // to override dynamic composition and trigger native MyCTMLib handling.
            return register.registerIcon(name);
        }
        SteamComponentSprite sprite = new SteamComponentSprite(name, casingTexture, shape, materialColor);
        IIcon registered = atlas.setTextureEntry(name, sprite) ? sprite : atlas.getTextureExtry(name);
        if (manager != null && registered != null) {
            MyCtmBridge.tryRegisterDynamicCtm(atlas, manager, name, registered, casingTexture, shape, materialColor);
        }
        return registered;
    }

    @Override
    public boolean hasCustomLoader(IResourceManager manager, ResourceLocation location) {
        return !hasExternalTexture(manager, location);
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

    private static String detailTextureName(Shape shape) {
        return switch (shape) {
            case PIPE -> "MACHINE_CASING_PIPE_STEEL";
            case GEARBOX -> "MACHINE_CASING_GEARBOX_STEEL";
            case FIREBOX -> "MACHINE_CASING_FIREBOX_STEEL";
        };
    }

    private static BufferedImage compose(IResourceManager manager, String casingTexture, Shape shape,
        int materialColor) {
        return compose(read(manager, detailTextureName(shape)), read(manager, casingTexture), shape, materialColor);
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

    private static boolean hasExternalTexture(IResourceManager manager, ResourceLocation location) {
        if (manager == null || location == null) return false;
        ResourceLocation textureLoc = toBlockTextureLocation(location);
        try {
            IResource resource = manager.getResource(textureLoc);
            if (resource == null) return false;
            try (InputStream stream = resource.getInputStream()) {
                return stream != null;
            }
        } catch (IOException ignored) {
            return false;
        }
    }

    private static ResourceLocation toBlockTextureLocation(ResourceLocation location) {
        String path = location.getResourcePath();
        if (!path.startsWith("textures/")) {
            path = "textures/blocks/" + path;
        }
        if (!path.endsWith(".png")) {
            path = path + ".png";
        }
        return new ResourceLocation(location.getResourceDomain(), path);
    }

    private static BufferedImage read(IResourceManager manager, String name) {
        return readLocation(manager, new ResourceLocation("gregtech", "textures/blocks/iconsets/" + name + ".png"));
    }

    private static BufferedImage readLocation(IResourceManager manager, ResourceLocation source) {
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
        if (getFrameCount() > 0) {
            setFramesTextureData(Collections.singletonList(Arrays.copyOf(getFrameTextureData(0), levels + 1)));
        }
        super.generateMipmaps(levels);
    }

    /** Pre-composed single-tile sprite used for dynamically synthesized CTM sub-tiles. */
    private static final class ComposedTileSprite extends TextureAtlasSprite {

        private BufferedImage image;

        private ComposedTileSprite(String name, BufferedImage image) {
            super(name);
            this.image = image;
        }

        @Override
        public boolean hasCustomLoader(IResourceManager manager, ResourceLocation location) {
            return true;
        }

        @Override
        public boolean load(IResourceManager manager, ResourceLocation location) {
            BufferedImage source = this.image;
            if (source == null) {
                return true;
            }
            width = source.getWidth();
            height = source.getHeight();
            setFramesTextureData(
                Collections.singletonList(new int[][] { source.getRGB(0, 0, width, height, null, 0, width) }));
            this.image = null;
            return false;
        }

        @Override
        public void generateMipmaps(int levels) {
            if (getFrameCount() > 0) {
                setFramesTextureData(Collections.singletonList(Arrays.copyOf(getFrameTextureData(0), levels + 1)));
            }
            super.generateMipmaps(levels);
        }
    }

    /**
     * Zero-hard-dependency reflection bridge for MyCTMLib.
     * When MyCTMLib is installed and the underlying GT5U casing defines a {@code myctmlib} connection sheet,
     * synthesizes per-cell composed CTM tiles and registers a CtmIconManager into MyCTMLib's Textures map.
     */
    private static final class MyCtmBridge {

        private static final String METADATA_KEY = "myctmlib";
        private static final boolean AVAILABLE;

        private static Constructor<?> configCtor;
        private static Field configConnectionField;
        private static Field configAltField;
        private static Field configMethodField;
        private static Field configIsolatedBaseField;

        private static Method methodFromName;
        private static Method methodIsImplemented;
        private static Method methodGetColumns;
        private static Method methodGetRows;
        private static Method methodGetCellIndex;
        private static Object methodCompact;
        private static Object methodFull;
        private static Object methodFixed;

        private static Method managerBuilder;
        private static Method builderSetIconSmall;
        private static Method builderSetIconVariants;
        private static Method builderSetIconAlt;
        private static Method builderSetFaceTile;
        private static Method builderSetFaceTiles;
        private static Method builderSetIsolatedBase;
        private static Method builderBuildAndInit;

        private static Method texturesNormalizeIconName;
        private static Field texturesCtmIconMapField;
        private static Field texturesCtmAltMapField;

        static {
            boolean loaded = false;
            try {
                ClassLoader cl = SteamComponentSprite.class.getClassLoader();
                Class<?> configClass = Class.forName("com.github.wohaopa.MyCTMLib.client.ctm.CtmConfig", false, cl);
                Class<?> methodClass = Class.forName("com.github.wohaopa.MyCTMLib.client.ctm.CtmMethod", false, cl);
                Class<?> managerClass = Class
                    .forName("com.github.wohaopa.MyCTMLib.client.ctm.CtmIconManager", false, cl);
                Class<?> builderClass = Class
                    .forName("com.github.wohaopa.MyCTMLib.client.ctm.CtmIconManager$Builder", false, cl);
                Class<?> texturesClass = Class.forName("com.github.wohaopa.MyCTMLib.client.ctm.Textures", false, cl);

                configCtor = configClass.getConstructor(JsonObject.class);
                configConnectionField = configClass.getField("connectionTexture");
                configAltField = configClass.getField("altTexture");
                configMethodField = configClass.getField("method");
                configIsolatedBaseField = configClass.getField("isolatedBase");

                methodFromName = methodClass.getMethod("fromName", String.class);
                methodIsImplemented = methodClass.getMethod("isImplemented");
                methodGetColumns = methodClass.getMethod("getColumns");
                methodGetRows = methodClass.getMethod("getRows");
                methodGetCellIndex = methodClass.getMethod("getCellIndex", int.class);
                methodCompact = methodClass.getField("COMPACT")
                    .get(null);
                methodFull = methodClass.getField("FULL")
                    .get(null);
                try {
                    methodFixed = methodClass.getField("FIXED")
                        .get(null);
                } catch (NoSuchFieldException ignored) {
                    methodFixed = null;
                }

                managerBuilder = managerClass.getMethod("builder");
                builderSetIconSmall = builderClass.getMethod("setIconSmall", IIcon.class);
                builderSetIconVariants = builderClass.getMethod("setIconVariants", IIcon[].class);
                builderSetIconAlt = builderClass.getMethod("setIconAlt", IIcon.class);
                try {
                    builderSetFaceTile = builderClass.getMethod("setFaceTile", IIcon.class);
                } catch (NoSuchMethodException ignored) {
                    builderSetFaceTile = null;
                }
                builderSetFaceTiles = builderClass.getMethod("setFaceTiles", methodClass, IIcon[].class);
                builderSetIsolatedBase = builderClass.getMethod("setIsolatedBase", boolean.class);
                builderBuildAndInit = builderClass.getMethod("buildAndInit");

                texturesNormalizeIconName = texturesClass.getMethod("normalizeIconName", String.class);
                texturesCtmIconMapField = texturesClass.getField("ctmIconMap");
                texturesCtmAltMapField = texturesClass.getField("ctmAltMap");

                loaded = true;
            } catch (Throwable ignored) {
                loaded = false;
            }
            AVAILABLE = loaded;
        }

        private MyCtmBridge() {}

        @SuppressWarnings("unchecked")
        private static void tryRegisterDynamicCtm(TextureMap atlas, IResourceManager manager, String iconName,
            IIcon baseIcon, String casingTexture, Shape shape, int materialColor) {
            if (!AVAILABLE) return;
            try {
                JsonObject ctmJson = readCasingCtmMetadata(
                    manager,
                    shape == Shape.PIPE ? detailTextureName(shape) : casingTexture);
                if (ctmJson == null) return;

                Object config = configCtor.newInstance(ctmJson);
                String connectionTexture = (String) configConnectionField.get(config);
                if (connectionTexture == null || connectionTexture.isEmpty()) return;

                String methodName = resolveConfiguredMethodName((String) configMethodField.get(config));
                Object method = methodName == null ? methodCompact : methodFromName.invoke(null, methodName);
                if (method == null || !((Boolean) methodIsImplemented.invoke(method))) return;

                BufferedImage casingSheet = readLocation(
                    manager,
                    toBlockTextureLocation(new ResourceLocation(connectionTexture)));
                BufferedImage detailBase = read(manager, detailTextureName(shape));

                Object builder = managerBuilder.invoke(null);
                builderSetIconSmall.invoke(builder, baseIcon);

                boolean registeredTiles;
                if (method == methodCompact) {
                    BufferedImage[] composed = composeGridImages(casingSheet, detailBase, 2, 2, shape, materialColor);
                    if (composed == null) return;
                    IIcon[] variants = registerGridSprites(atlas, iconName, composed);
                    if (variants == null) return;
                    builderSetIconVariants.invoke(builder, (Object) variants);
                    registeredTiles = true;
                } else if (methodFixed != null && method == methodFixed && builderSetFaceTile != null) {
                    BufferedImage[] composed = composeGridImages(casingSheet, detailBase, 1, 1, shape, materialColor);
                    if (composed == null) return;
                    IIcon tileIcon = registerTileSprite(atlas, iconName + "_ctm_0", composed[0]);
                    if (tileIcon == null) return;
                    builderSetFaceTile.invoke(builder, tileIcon);
                    registeredTiles = true;
                } else {
                    int cols = (Integer) methodGetColumns.invoke(method);
                    int rows = (Integer) methodGetRows.invoke(method);
                    if (cols <= 0 || rows <= 0) return;
                    int total = cols * rows;
                    int[] cellMapping = new int[total];
                    for (int i = 0; i < total; i++) {
                        int cellIdx = (Integer) methodGetCellIndex.invoke(method, i);
                        if (cellIdx < 0 || cellIdx >= total) return;
                        cellMapping[i] = cellIdx;
                    }
                    BufferedImage[] composed = composeGridImages(
                        casingSheet,
                        detailBase,
                        cols,
                        rows,
                        shape,
                        materialColor);
                    if (composed == null) return;
                    IIcon[] rawTiles = registerGridSprites(atlas, iconName, composed);
                    if (rawTiles == null) return;
                    IIcon[] faceTiles = new IIcon[total];
                    for (int i = 0; i < total; i++) {
                        faceTiles[i] = rawTiles[cellMapping[i]];
                    }
                    builderSetFaceTiles.invoke(builder, method, faceTiles);
                    if (method == methodFull && configIsolatedBaseField.getBoolean(config)) {
                        builderSetIsolatedBase.invoke(builder, true);
                    }
                    registeredTiles = true;
                }

                if (!registeredTiles) return;

                String normalizedName = (String) texturesNormalizeIconName.invoke(null, iconName);
                String altTexture = (String) configAltField.get(config);
                if (altTexture != null && !altTexture.isEmpty()) {
                    try {
                        BufferedImage casingAlt = readLocation(
                            manager,
                            toBlockTextureLocation(new ResourceLocation(altTexture)));
                        if (casingAlt.getWidth() == casingAlt.getHeight()) {
                            BufferedImage composedAlt = composeConnectedTile(
                                detailBase,
                                casingAlt,
                                shape,
                                materialColor);
                            String altSpriteName = iconName + "_alt";
                            IIcon altIcon = registerTileSprite(atlas, altSpriteName, composedAlt);
                            if (altIcon != null) {
                                builderSetIconAlt.invoke(builder, altIcon);
                                Map<String, String> altMap = (Map<String, String>) texturesCtmAltMapField.get(null);
                                if (altMap != null) {
                                    altMap.put(normalizedName, altSpriteName);
                                }
                            }
                        }
                    } catch (Exception ignored) {
                        // Optional alt texture failure must not break primary CTM registration.
                    }
                }

                Object ctmManager = builderBuildAndInit.invoke(builder);
                Map<String, Object> iconMap = (Map<String, Object>) texturesCtmIconMapField.get(null);
                if (iconMap != null && ctmManager != null) {
                    iconMap.put(normalizedName, ctmManager);
                }
            } catch (Throwable t) {
                LOG.warn(
                    "Failed to synthesize dynamic MyCTMLib CTM for {}, falling back to single-tile texture",
                    iconName,
                    t);
            }
        }

        private static JsonObject readCasingCtmMetadata(IResourceManager manager, String casingTexture) {
            ResourceLocation casingLoc = new ResourceLocation(
                "gregtech",
                "textures/blocks/iconsets/" + casingTexture + ".png");
            try {
                IResource resource = manager.getResource(casingLoc);
                if (resource == null) return null;
                try (InputStream ignored = resource.getInputStream()) {
                    if (!resource.hasMetadata()) return null;
                    IMetadataSection section = resource.getMetadata(METADATA_KEY);
                    if (section == null) return null;
                    Method getJson = section.getClass()
                        .getMethod("getJson");
                    Object result = getJson.invoke(section);
                    return result instanceof JsonObject obj ? obj : null;
                }
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static IIcon[] registerGridSprites(TextureMap atlas, String iconName, BufferedImage[] composed) {
            IIcon[] tiles = new IIcon[composed.length];
            for (int idx = 0; idx < composed.length; idx++) {
                IIcon tileIcon = registerTileSprite(atlas, iconName + "_ctm_" + idx, composed[idx]);
                if (tileIcon == null) return null;
                tiles[idx] = tileIcon;
            }
            return tiles;
        }

        private static IIcon registerTileSprite(TextureMap atlas, String spriteName, BufferedImage image) {
            ComposedTileSprite tileSprite = new ComposedTileSprite(spriteName, image);
            return atlas.setTextureEntry(spriteName, tileSprite) ? tileSprite : atlas.getTextureExtry(spriteName);
        }
    }

    /**
     * Normalizes a {@code myctmlib.method} field from {@code .png.mcmeta}.
     * Per MyCTMLib (and Modernity's casing metadata), omitted/blank {@code method} defaults to compact 2x2 CTM
     * (represented here by {@code null}).
     */
    static String resolveConfiguredMethodName(String configured) {
        if (configured == null) return null;
        String trimmed = configured.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    // A connected pipe sheet already contains the complete run, including corners and capped faces.
    // Stamping the isolated bore onto these cells breaks both the joints and MyCTMLib's alternate face.
    private static BufferedImage composeConnectedTile(BufferedImage detail, BufferedImage tile, Shape shape,
        int color) {
        if (shape != Shape.PIPE) return compose(detail, tile, shape, color);
        int size = tile.getWidth();
        BufferedImage result = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                result.setRGB(x, y, pipeMetal(tile.getRGB(x, y), color));
            }
        }
        return result;
    }

    /** Pre-composes all grid tiles before any atlas mutation so invalid sheets fail with zero orphan sprites. */
    static BufferedImage[] composeGridImages(BufferedImage casingSheet, BufferedImage detailBase, int cols, int rows,
        Shape shape, int materialColor) {
        if (casingSheet == null || detailBase == null || cols <= 0 || rows <= 0) return null;
        int sheetW = casingSheet.getWidth();
        int sheetH = casingSheet.getHeight();
        if (sheetW < cols || sheetW % cols != 0) return null;
        int tileSize = sheetW / cols;
        if (tileSize <= 0 || sheetH < tileSize * rows) return null;

        BufferedImage[] tiles = new BufferedImage[cols * rows];
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                int idx = row * cols + col;
                BufferedImage casingTile = casingSheet.getSubimage(col * tileSize, row * tileSize, tileSize, tileSize);
                tiles[idx] = composeConnectedTile(detailBase, casingTile, shape, materialColor);
            }
        }
        return tiles;
    }
}
