// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.client.event.FOVUpdateEvent;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalCrush;

/** Only players carrying the king's synchronized speed modifier brace. The floor warning alone never moves a view. */
final class CrushFeedback {

    private static final Map<EntityPlayer, CrushFeedback> BODIES = new IdentityHashMap<>();
    private static EntitySilentKing caster;
    private float previous, current;
    private boolean loaded;

    private static boolean weighted(EntityPlayer p) {
        return p.getEntityAttribute(SharedMonsterAttributes.movementSpeed)
            .getModifier(RoyalCrush.WEIGHT) != null;
    }

    private static int remaining(EntitySilentKing king) {
        int tick = king.getSkillTicks();
        return RoyalCrush.contact(tick > RoyalCrush.FIRST ? 1 : 0) - tick;
    }

    static boolean pressed(EntityPlayer p) {
        if (caster == null || caster.worldObj != p.worldObj
            || !caster.isEntityAlive()
            || caster.getSkillId() != EntitySilentKing.SKILL_ECHO) return false;
        int until = remaining(caster);
        return until > 0 && until <= RoyalCrush.LOAD && weighted(p);
    }

    // Remove only the vanilla optical effect of this multiplier. Bow draw, sprint, other mods and ADS stay intact.
    static float opticalCorrection(double speed, double walk, double multiplier) {
        if (walk <= 0 || multiplier <= 0 || speed <= 0 || !Double.isFinite(speed)) return 1;
        return (float) ((speed / multiplier + walk) / (speed + walk));
    }

    static void correct(FOVUpdateEvent event) {
        var speed = event.entity.getEntityAttribute(SharedMonsterAttributes.movementSpeed);
        var weight = speed.getModifier(RoyalCrush.WEIGHT);
        if (weight != null) event.newfov *= opticalCorrection(
            speed.getAttributeValue(),
            event.entity.capabilities.getWalkSpeed(),
            1 + weight.getAmount());
    }

    static void tick(Minecraft mc, EntitySilentKing king) {
        if (king == null || king.getSkillId() != EntitySilentKing.SKILL_ECHO
            || !king.isEntityAlive()
            || mc.thePlayer == null
            || !mc.thePlayer.isEntityAlive()) {
            if (caster != null) {
                BODIES.clear();
                caster = null;
            }
            return;
        }
        if (mc.isGamePaused()) return;
        if (caster != king) {
            BODIES.clear();
            caster = king;
        }
        int until = remaining(king);
        if (until >= 0 && until <= RoyalCrush.LOAD) {
            for (Object obj : mc.theWorld.playerEntities) {
                EntityPlayer p = (EntityPlayer) obj;
                if (weighted(p)) BODIES.computeIfAbsent(p, key -> new CrushFeedback());
            }
        }
        if (BODIES.isEmpty()) return;
        BODIES.entrySet()
            .removeIf(entry -> {
                EntityPlayer p = entry.getKey();
                return !p.isEntityAlive() || mc.theWorld.getEntityByID(p.getEntityId()) != p
                    || entry.getValue()
                        .release(until, weighted(p));
            });
    }

    boolean release(int until, boolean pressed) {
        // The speed reset can arrive before contact. Do not re-press somebody who is already standing up.
        boolean atContact = until == 0 && loaded;
        loaded = pressed && until > 0 && until <= RoyalCrush.LOAD;
        previous = current;
        if (atContact && previous > .5F) current = 1;
        else if (loaded) current = Math.min(previous + .34F, (float) RoyalCrush.pressure(RoyalCrush.LOAD - until));
        else current = Math.max(0, previous - .20F);
        return current == 0 && previous == 0 && !loaded;
    }

    float sample(float partial) {
        return previous + (current - previous) * Math.max(0, Math.min(1, partial));
    }

    static float weight(EntityPlayer p, float partial) {
        if (BODIES.isEmpty() || p.isPlayerSleeping() || p.ridingEntity != null) return 0;
        CrushFeedback body = BODIES.get(p);
        return body == null ? 0 : body.sample(partial);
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
