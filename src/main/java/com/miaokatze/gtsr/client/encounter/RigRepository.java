// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.io.IOException;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;

import com.miaokatze.miaokatzecore.client.miaomodel.ModelCache;

/** 重载时释放显示列表，保留上次成功解析的模型；失败只记录一次，防止缺交资产每帧刷日志。 */
public final class RigRepository implements IResourceManagerReloadListener {

    private final ModelCache<String, RigAsset> assets = new ModelCache<>(40, RigAsset::release);
    private final ModelCache.Loader<String, RigAsset, IOException> loader;
    private final Set<String> failed = new HashSet<String>();

    public RigRepository(String modid) {
        this(code -> new RigAsset(modid, code));
    }

    RigRepository(ModelCache.Loader<String, RigAsset, IOException> loader) {
        this.loader = loader;
    }

    public RigAsset get(String code) {
        if (code == null || code.isEmpty() || failed.contains(code)) return null;
        try {
            return assets.getOrLoad(code, loader);
        } catch (Exception e) {
            RigAsset previous = assets.get(code);
            if (previous == null) failed.add(code);
            System.err.println("[GTSR/encounter] Missing or invalid asset " + code + ": " + e);
            return previous;
        }
    }

    public void preload(Collection<String> codes) {
        for (String code : codes) get(code);
    }

    public void onResourceManagerReload(IResourceManager manager) {
        assets.invalidateAll(RigAsset::release);
        failed.clear();
    }
}
