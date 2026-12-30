// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.function.Function;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.model.AdvancedModelLoader;
import net.minecraftforge.client.model.IModelCustom;
import net.minecraftforge.client.model.ModelFormatException;
import net.minecraftforge.client.model.obj.WavefrontObject;

import com.miaokatze.miaokatzecore.client.miaomodel.ModelCache;

/** Resource packs keep their original OBJ override path, including Forge's failure behavior. */
public final class WeaponModelLoader {

    interface Opener {

        InputStream open(ResourceLocation location) throws IOException;
    }

    // Forge owns any backend attached by its OBJ handler. Only our display lists require explicit deletion.
    private static final ModelCache<String, IModelCustom> MODELS = new ModelCache<>(11, model -> {});
    private static boolean missingCasing;

    private WeaponModelLoader() {}

    static void reload() {
        MODELS.invalidateAll();
        missingCasing = false;
    }

    public static IModelCustom casing() {
        if (missingCasing) return null;
        try {
            return shared("casing");
        } catch (RuntimeException missing) {
            missingCasing = true;
            System.err.println("[GTSR/weapons] Invalid casing: " + missing);
            return null;
        }
    }

    static IModelCustom shared(String key) {
        try {
            return MODELS.getOrLoad(key, id -> load(new ResourceLocation("gtsr", "models/weapons/" + id + ".obj")));
        } catch (RuntimeException failure) {
            IModelCustom previous = MODELS.get(key);
            if (previous == null) throw failure;
            System.err.println("[GTSR/weapons] Keeping previous " + key + ": " + failure);
            return previous;
        }
    }

    public static IModelCustom load(ResourceLocation source) {
        return load(
            source,
            path -> Minecraft.getMinecraft()
                .getResourceManager()
                .getResource(path)
                .getInputStream(),
            AdvancedModelLoader::loadModel);
    }

    static IModelCustom load(ResourceLocation source, Opener opener) {
        return load(source, opener, null);
    }

    static IModelCustom load(ResourceLocation source, Opener opener,
        Function<ResourceLocation, IModelCustom> rawLoader) {
        InputStream obj;
        try {
            obj = opener.open(source);
        } catch (FileNotFoundException absent) {
            String path = source.getResourcePath();
            if (!path.endsWith(".obj")) throw new ModelFormatException("Invalid weapon OBJ path " + source);
            ResourceLocation compiled = new ResourceLocation(
                source.getResourceDomain(),
                path.substring(0, path.length() - 4) + ".weaponmesh");
            try (InputStream input = opener.open(compiled)) {
                return new ForgeWeaponModel(WeaponModelData.readCompiled(input), source.toString());
            } catch (IOException failure) {
                throw new ModelFormatException("IO Exception reading model format", failure);
            }
        } catch (IOException failure) {
            throw new ModelFormatException("IO Exception reading model format", failure);
        }
        if (rawLoader != null) {
            // This stream only probes presence. The registered Forge handler opens and owns its own stream.
            try {
                obj.close();
            } catch (IOException ignored) {
                // Forge's original OBJ parser also ignores stream-close failures.
            }
            return rawLoader.apply(source);
        }
        // WavefrontObject owns/closes the stream. Bad OBJ overrides must never select the bundled binary.
        return new WavefrontObject(source.toString(), obj);
    }
}
