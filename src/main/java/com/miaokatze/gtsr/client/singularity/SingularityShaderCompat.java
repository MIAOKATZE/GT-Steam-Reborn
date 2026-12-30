// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.singularity;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.EXTFramebufferObject;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/** Zero-dependency reflection guard for Iris/Angelica shadow passes and active shader packs. */
public final class SingularityShaderCompat {

    private static final String[] IRIS_API_CLASSES = { "net.irisshaders.iris.api.v0.IrisApi",
        "net.coderbot.iris.api.v0.IrisApi" };
    private static final String[] SHADOW_STATE_CLASSES = { "net.irisshaders.iris.shadows.ShadowRenderingState",
        "net.coderbot.iris.shadows.ShadowRenderingState" };

    private static boolean initialized;
    private static Method irisGetInstance;
    private static Method irisIsShadowPass;
    private static Method irisIsShaderPackInUse;
    private static Method shadowStateAreShadowsRendered;

    private SingularityShaderCompat() {}

    private static void ensureInitialized() {
        if (initialized) return;
        initialized = true;
        for (String name : IRIS_API_CLASSES) {
            try {
                Class<?> apiClass = Class.forName(name);
                irisGetInstance = apiClass.getMethod("getInstance");
                try {
                    irisIsShadowPass = apiClass.getMethod("isRenderingShadowPass");
                } catch (Throwable ignored) {
                    irisIsShadowPass = null;
                }
                try {
                    irisIsShaderPackInUse = apiClass.getMethod("isShaderPackInUse");
                } catch (Throwable ignored) {
                    irisIsShaderPackInUse = null;
                }
                break;
            } catch (Throwable ignored) {
                irisGetInstance = null;
                irisIsShadowPass = null;
                irisIsShaderPackInUse = null;
            }
        }
        for (String name : SHADOW_STATE_CLASSES) {
            try {
                Class<?> stateClass = Class.forName(name);
                shadowStateAreShadowsRendered = stateClass.getMethod("areShadowsCurrentlyBeingRendered");
                break;
            } catch (Throwable ignored) {
                shadowStateAreShadowsRendered = null;
            }
        }
    }

    public static boolean isRenderingShadowPass() {
        ensureInitialized();
        if (irisGetInstance != null && irisIsShadowPass != null) {
            try {
                Object api = irisGetInstance.invoke(null);
                if (api != null && Boolean.TRUE.equals(irisIsShadowPass.invoke(api))) return true;
            } catch (InvocationTargetException ignored) {
                // Transient runtime failure (e.g. mid-shader reload); keep method handles intact.
            } catch (IllegalAccessException | IllegalArgumentException | LinkageError ignored) {
                irisIsShadowPass = null;
            }
        }
        if (shadowStateAreShadowsRendered != null) {
            try {
                if (Boolean.TRUE.equals(shadowStateAreShadowsRendered.invoke(null))) return true;
            } catch (InvocationTargetException ignored) {
                // Transient runtime failure; keep method handle intact.
            } catch (IllegalAccessException | IllegalArgumentException | LinkageError ignored) {
                shadowStateAreShadowsRendered = null;
            }
        }
        return false;
    }

    static boolean isIrisShaderPackInUse() {
        ensureInitialized();
        if (irisGetInstance == null || irisIsShaderPackInUse == null) return false;
        try {
            Object api = irisGetInstance.invoke(null);
            return api != null && Boolean.TRUE.equals(irisIsShaderPackInUse.invoke(api));
        } catch (InvocationTargetException ignored) {
            return false;
        } catch (IllegalAccessException | IllegalArgumentException | LinkageError ignored) {
            irisIsShaderPackInUse = null;
            return false;
        }
    }

    public static boolean isShaderPackInUse(int currentProgram) {
        return currentProgram != 0 || isIrisShaderPackInUse();
    }

    static int currentDrawFramebuffer() {
        try {
            ContextCapabilities caps = GLContext.getCapabilities();
            if (caps.OpenGL30) return GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            if (caps.GL_EXT_framebuffer_object)
                return GL11.glGetInteger(EXTFramebufferObject.GL_FRAMEBUFFER_BINDING_EXT);
        } catch (Throwable ignored) {
            return 0;
        }
        return 0;
    }
}
