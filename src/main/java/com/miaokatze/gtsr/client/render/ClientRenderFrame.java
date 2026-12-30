// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.client.render;

import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;
import com.miaokatze.miaokatzecore.api.animation.runtime.FrameBudget;
import com.miaokatze.miaokatzecore.client.render.RenderFrameClock;

/** Render-thread admission policy for physical groups and background virtual modules. */
public final class ClientRenderFrame {

    private static final FrameBudget UPLOADS = new FrameBudget(4);

    private ClientRenderFrame() {}

    public static void register() {
        RenderFrameClock.register();
    }

    public static boolean primary() {
        return !SingularityShaderCompat.isRenderingShadowPass();
    }

    public static long id() {
        return RenderFrameClock.id();
    }

    public static double seconds() {
        return RenderFrameClock.seconds();
    }

    public static boolean tryBuild() {
        return tryBuild(false);
    }

    public static boolean tryBuild(boolean background) {
        UPLOADS.begin(id());
        return UPLOADS.tryAcquire(background);
    }
}
