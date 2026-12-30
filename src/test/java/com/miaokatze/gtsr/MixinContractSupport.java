// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr;

import java.io.File;
import java.net.URL;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

import net.minecraft.launchwrapper.IClassTransformer;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;

import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;

/** Shared offline Mixin bootstrap for transform-verification contracts; never starts Minecraft or FML. */
public final class MixinContractSupport {

    private MixinContractSupport() {}

    public static IClassTransformer bootstrap(Path output, String configFile, MixinEnvironment.Side side,
        boolean deobfuscated, boolean mixinExtras, Class<?> owner) throws Exception {
        List<URL> urls = new ArrayList<>();
        urls.add(
            output.toAbsolutePath()
                .toUri()
                .toURL());
        for (String path : System.getProperty("java.class.path")
            .split(File.pathSeparator))
            urls.add(
                new File(path).toURI()
                    .toURL());
        Launch.classLoader = new LaunchClassLoader(urls.toArray(new URL[0]));
        Launch.blackboard = new HashMap<>();
        Launch.blackboard.put("TweakClasses", new ArrayList<String>());
        Launch.blackboard.put("Tweaks", new ArrayList<>());
        Launch.blackboard.put("fml.deobfuscatedEnvironment", deobfuscated);
        Launch.classLoader.addClassLoaderExclusion("org.spongepowered.");
        if (mixinExtras) Launch.classLoader.addClassLoaderExclusion("com.llamalad7.mixinextras.");
        Launch.classLoader.addClassLoaderExclusion("org.lwjgl.");
        Launch.classLoader.addClassLoaderExclusion(owner.getName());
        ContractSupport.set(
            MixinBootstrap.class,
            null,
            "platform",
            new org.spongepowered.asm.launch.platform.MixinPlatformManager() {

                @Override
                public void init() {}

                @Override
                public Collection<String> getPhaseProviderClasses() {
                    return Collections.emptyList();
                }
            });
        MixinBootstrap.init();
        if (mixinExtras) com.llamalad7.mixinextras.MixinExtrasBootstrap.init();
        MixinEnvironment.getDefaultEnvironment()
            .setSide(side);
        Mixins.addConfiguration(configFile);
        ContractSupport.invoke(
            MixinEnvironment.class,
            null,
            "gotoPhase",
            new Class<?>[] { MixinEnvironment.Phase.class },
            MixinEnvironment.Phase.DEFAULT);
        Launch.classLoader.registerTransformer("org.spongepowered.asm.mixin.transformer.Proxy");
        IClassTransformer transformer = null;
        for (IClassTransformer candidate : Launch.classLoader.getTransformers()) {
            if (candidate.getClass()
                .getName()
                .equals("org.spongepowered.asm.mixin.transformer.Proxy")) transformer = candidate;
        }
        return transformer;
    }
}
