// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.model.ModelBiped;
import net.minecraft.entity.player.EntityPlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;

/** A short visual brace, with no speed, jump, body collision or FOV attribute changes. */
final class CrushFeedback {

    private CrushFeedback() {}

    static float compression(double tick) {
        return (float) (BossRigMotion.smooth((tick - 32) / 8) * (1 - BossRigMotion.smooth((tick - 40) / 7)));
    }

    static float weight(EntityPlayer p, float partial) {
        double age = RoyalCue.age(p, EntitySilentKing.SKILL_ECHO, partial);
        if (age <= 32 || age >= 47 || p.isPlayerSleeping() || p.ridingEntity != null) return 0;
        return RoyalCue.inside(p) ? compression(age) : 0;
    }

    // A 12 pixel shin with a 2 pixel half-depth touches a corner first. RenderPlayer scales the model by 15/16.
    static float drop(boolean sneak, float w) {
        return (sneak ? .037F : .213F) * w * w;
    }

    /** The hip follows the tilted breastplate. Opposed legs keep both boots under the new, lower silhouette. */
    static void brace(ModelBiped model, EntityPlayer p, float w) {
        if (w <= 0) return;
        model.bipedBody.rotateAngleX += w * (.61F - model.bipedBody.rotateAngleX);
        float hip = model.bipedBody.rotateAngleX;
        float y = model.isSneak ? 9 + .84F * w : 12 * (float) Math.cos(hip);
        float z = model.isSneak ? 4 + 2.87F * w : 12 * (float) Math.sin(hip);
        model.bipedRightLeg.rotationPointY = model.bipedLeftLeg.rotationPointY = y;
        model.bipedRightLeg.rotationPointZ = model.bipedLeftLeg.rotationPointZ = z;
        model.bipedLeftLeg.rotateAngleX += w * (-.69F - .82F * model.bipedLeftLeg.rotateAngleX);
        model.bipedRightLeg.rotateAngleX += w * (.69F - .82F * model.bipedRightLeg.rotateAngleX);
        if (p.getHeldItem() == null) {
            model.bipedHead.rotateAngleX += w * .34F;
            model.bipedHeadwear.rotateAngleX = model.bipedHead.rotateAngleX;
            model.bipedLeftArm.rotateAngleX += w * (-.84F - model.bipedLeftArm.rotateAngleX);
            model.bipedRightArm.rotateAngleX += w * (-.26F - model.bipedRightArm.rotateAngleX);
            model.bipedLeftArm.rotateAngleZ -= w * .36F;
            model.bipedRightArm.rotateAngleZ += w * .29F;
        }
    }
}
