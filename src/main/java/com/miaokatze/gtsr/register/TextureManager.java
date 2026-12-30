// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.register;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.util.ResourceLocation;

import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IIconContainer;
import gregtech.api.interfaces.ITexture;
import gregtech.api.render.TextureFactory;

/**
 * 材质注册管理器
 * 统一管理模组内的所有材质资源，提供材质缓存、自定义图标定义以及资源路径创建功能。
 */
public class TextureManager {

    // v0.3.0 奇点节点机器自定义材质 (32x32 高分辨率)
    public static final IIconContainer TEX_SINGULARITY_MINER_OFF = Textures.BlockIcons
        .custom("gtsr", "MTESingularityMinerNode_OFF");
    public static final IIconContainer TEX_SINGULARITY_MINER_ON = Textures.BlockIcons
        .custom("gtsr", "MTESingularityMinerNode_ON");
    public static final IIconContainer TEX_SINGULARITY_DRILLING_OFF = Textures.BlockIcons
        .custom("gtsr", "MTESingularityDrillingNode_OFF");
    public static final IIconContainer TEX_SINGULARITY_DRILLING_ON = Textures.BlockIcons
        .custom("gtsr", "MTESingularityDrillingNode_ON");

    // RC2 native alpha icons; no legacy signature probe or placeholder downgrade.
    public static final IIconContainer HUB_FRAME_RECEIVE = Textures.BlockIcons.customAlpha("gtsr", "hub_frame_receive");
    public static final IIconContainer HUB_FRAME_SEND = Textures.BlockIcons.customAlpha("gtsr", "hub_frame_send");
    public static final IIconContainer HUB_FRAME_UNBOUND = Textures.BlockIcons.customAlpha("gtsr", "hub_frame_unbound");

    private static final Map<String, ITexture> textureCache = new HashMap<>();

    public static ITexture getOrCreateTexture(String name, IIconContainer icon) {
        return textureCache.computeIfAbsent(name, k -> TextureFactory.of(icon));
    }

    public static ITexture getTexture(String name) {
        return textureCache.get(name);
    }

    public static void registerTexture(String name, ITexture texture) {
        textureCache.put(name, texture);
    }

    public static ResourceLocation createResourceLocation(String path) {
        return new ResourceLocation("gtsr", path);
    }

    public static void clearCache() {
        textureCache.clear();
    }
}
