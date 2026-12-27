// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import java.nio.DoubleBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;
import net.minecraftforge.client.IItemRenderer;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.client.model.IModelCustom;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.client.render.ClientDisplayList;
import com.miaokatze.gtsr.common.weapons.EntityContainmentField;
import com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile;
import com.miaokatze.gtsr.common.weapons.EntityWeaponSingularity;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponController;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponPose;
import com.miaokatze.miaokatzecore.client.miaomodel.ModelCache;

import cpw.mods.fml.client.registry.RenderingRegistry;

/** Factory assemblies with independent feeds and moving parts. Lists cache geometry, never animation state. */
public final class PortableWeaponRenderer implements IItemRenderer, IResourceManagerReloadListener {

    private static final ResourceLocation HEAT_RAMP = new ResourceLocation(
        "gtsr",
        "textures/weapons/turret_heat_ramp.png");
    private static final DoubleBuffer BASIS = BufferUtils.createDoubleBuffer(16);
    private static final ModelCache<String, Integer> LISTS = new ModelCache<>(64, list -> GL11.glDeleteLists(list, 1));

    public static void register() {
        PortableWeaponRenderer renderer = new PortableWeaponRenderer();
        ((IReloadableResourceManager) Minecraft.getMinecraft()
            .getResourceManager()).registerReloadListener(renderer);
        PortableWeaponPlayerPose.register();
        for (WeaponKind kind : WeaponKind.values()) {
            MinecraftForgeClient.registerItemRenderer(PortableWeapons.weapons[kind.id], renderer);
            if (PortableWeapons.ammo[kind.id] != null)
                MinecraftForgeClient.registerItemRenderer(PortableWeapons.ammo[kind.id], renderer);
            if (PortableWeapons.mimicAmmo[kind.id] != null)
                MinecraftForgeClient.registerItemRenderer(PortableWeapons.mimicAmmo[kind.id], renderer);
        }
        RenderingRegistry
            .registerEntityRenderingHandler(EntityWeaponProjectile.class, new PortableProjectileRenderer());
        RenderingRegistry
            .registerEntityRenderingHandler(EntityWeaponSingularity.class, new PortableSingularityRenderer());
        RenderingRegistry.registerEntityRenderingHandler(EntityContainmentField.class, new ContainmentFieldRenderer());
    }

    @Override
    public void onResourceManagerReload(IResourceManager manager) {
        WeaponModelLoader.reload();
        LISTS.clear();
    }

    public boolean handleRenderType(ItemStack stack, ItemRenderType type) {
        if (type == ItemRenderType.INVENTORY
            && (PortableWeapons.kind(stack) != null || PortableWeapons.ammoKind(stack) == WeaponKind.CONTAINMENT))
            return false;
        return PortableWeapons.kind(stack) != null || PortableWeapons.ammoKind(stack) != null;
    }

    public boolean shouldUseRenderHelper(ItemRenderType type, ItemStack stack, ItemRendererHelper helper) {
        return type == ItemRenderType.ENTITY
            && (helper == ItemRendererHelper.ENTITY_BOBBING || helper == ItemRendererHelper.ENTITY_ROTATION);
    }

    public void renderItem(ItemRenderType type, ItemStack stack, Object... data) {
        WeaponKind kind = PortableWeapons.kind(stack);
        boolean ammo = kind == null;
        if (ammo) kind = PortableWeapons.ammoKind(stack);
        if (kind == null) return;
        // Held guns are drawn in shared world coordinates, independent of native equip/use/bobbing matrices.
        if (!ammo && (type == ItemRenderType.EQUIPPED || type == ItemRenderType.EQUIPPED_FIRST_PERSON)) return;
        EntityPlayer player = null;
        for (Object value : data) if (value instanceof EntityPlayer) player = (EntityPlayer) value;
        float partial = PortableWeaponClient.renderPartialTicks();
        float reload = player == null ? 0 : PortableWeaponClient.reloadProgress(player, partial);
        try (GlScope scope = new GlScope()) {
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_NORMALIZE);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glColor4f(1, 1, 1, 1);
            if (type == ItemRenderType.INVENTORY) {
                GL11.glTranslatef(8, 8, 0);
                GL11.glScalef(5.7F, -5.7F, 5.7F);
                GL11.glRotatef(65, 0, 1, 0);
                GL11.glRotatef(-15, 1, 0, 0);
                GL11.glTranslatef(0, .05F, -.07F);
            } else if (type == ItemRenderType.EQUIPPED_FIRST_PERSON || type == ItemRenderType.EQUIPPED) {
                // Ammo packs retain native item placement; held weapons never enter this branch.
                GL11.glTranslatef(.55F, .4F, .2F);
                GL11.glScalef(.7F, .7F, .7F);
            } else {
                GL11.glScalef(.35F, .35F, .35F);
                GL11.glTranslatef(0, .22F, 0);
            }
            bind(kind.modelKey);
            if (ammo && kind == WeaponKind.CONTAINMENT) {
                ContainmentModel.drawCell();
            } else if (ammo) {
                WeaponMeshes.ammoPack(kind, stack.getItem() == PortableWeapons.mimicAmmo[kind.id]);
            } else {
                drawWeapon(kind, stack, player, partial, reload);
            }
        }
    }

    static void renderHeld(EntityPlayer player, WeaponKind kind, float partial, boolean firstPerson) {
        WeaponView pose = WeaponView.held(player, kind, partial);
        try (GlScope scope = new GlScope()) {
            Vec3 origin = pose.origin;
            GL11.glTranslated(
                origin.xCoord - RenderManager.renderPosX,
                origin.yCoord - RenderManager.renderPosY,
                origin.zCoord - RenderManager.renderPosZ);
            multiply(pose.right, pose.up, pose.forward, -1, null);
            GL11.glScaled(pose.scale, pose.scale, pose.scale);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_NORMALIZE);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glColor4f(1, 1, 1, 1);
            bind(kind.modelKey);
            drawWeapon(
                kind,
                player.getHeldItem(),
                player,
                partial,
                PortableWeaponClient.reloadProgress(player, partial));
        }
        if (firstPerson && player instanceof AbstractClientPlayer)
            PortableWeaponPlayerPose.renderArms((AbstractClientPlayer) player, kind, partial, pose);
    }

    /** Render thread only. OpenGL consumes the buffer before the next arm or weapon reuses it. */
    static void multiply(Vec3 x, Vec3 y, Vec3 z, int sign, Vec3 origin) {
        BASIS.clear();
        BASIS.put(x.xCoord)
            .put(x.yCoord)
            .put(x.zCoord)
            .put(0);
        BASIS.put(y.xCoord)
            .put(y.yCoord)
            .put(y.zCoord)
            .put(0);
        BASIS.put(sign * z.xCoord)
            .put(sign * z.yCoord)
            .put(sign * z.zCoord)
            .put(0);
        if (origin == null) BASIS.put(0)
            .put(0)
            .put(0);
        else BASIS.put(origin.xCoord)
            .put(origin.yCoord)
            .put(origin.zCoord);
        BASIS.put(1)
            .flip();
        GL11.glMultMatrix(BASIS);
    }

    private static void drawWeapon(WeaponKind kind, ItemStack stack, EntityPlayer player, float partial, float reload) {
        Snapshot state = PortableWeaponClient.snapshot(player);
        int mode = state == null ? WeaponController.mode(stack, kind) : state.mode;
        if (kind == WeaponKind.CONTAINMENT) {
            ContainmentModel.draw(player, partial, reload, mode);
            return;
        }
        if (kind == WeaponKind.SINGULARITY) {
            SingularityModel.draw(player, partial, reload);
            return;
        }
        String key = kind.modelKey;
        part(key, "body");
        float fire = WeaponMotion.recoil(kind, PortableWeaponClient.shotAge(player, partial));
        GL11.glPushMatrix();
        try {
            if (kind == WeaponKind.LM12) {
                float y = (float) WeaponPose.localMuzzle(kind).yCoord;
                GL11.glTranslatef(0, y, 0);
                GL11.glRotatef(PortableWeaponClient.spinAngle(player, partial), 0, 0, 1);
                GL11.glTranslatef(0, -y, 0);
            }
            part(key, "barrel");
            if (state != null && kind != WeaponKind.QLZ04) renderHeat(kind, state);
        } finally {
            GL11.glPopMatrix();
        }
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(0, 0, WeaponMotion.bolt(reload, fire));
            part(key, "charging_handle");
        } finally {
            GL11.glPopMatrix();
        }

        boolean launcher = kind == WeaponKind.QLZ04;
        if (kind != WeaponKind.LM12) {
            GL11.glPushMatrix();
            try {
                GL11.glTranslatef(0, 0, fire * (launcher ? .034F : .065F));
                part(key, "sled");
            } finally {
                GL11.glPopMatrix();
            }
        }
        if (!launcher) {
            GL11.glPushMatrix();
            try {
                if (reload > 0) {
                    Vec3 box = WeaponMotion.hopper(reload);
                    GL11.glTranslated(box.xCoord, box.yCoord, box.zCoord);
                }
                part(key, "magazine");
            } finally {
                GL11.glPopMatrix();
            }
            GL11.glPushMatrix();
            try {
                float hinge = WeaponMotion.hinge(kind);
                GL11.glTranslatef(-.14F, hinge, 0);
                GL11.glRotatef(WeaponMotion.cover(reload), 0, 0, 1);
                GL11.glTranslatef(.14F, -hinge, 0);
                part(key, "cover");
            } finally {
                GL11.glPopMatrix();
            }
        }
        GL11.glPushMatrix();
        try {
            String feed = launcher ? "magazine" : "belt";
            Vec3 offset = WeaponMotion.feedOffset(kind, reload);
            GL11.glTranslated(offset.xCoord, offset.yCoord, offset.zCoord);
            if (launcher && mode == WeaponMode.DRUM) {
                part(key, "cradle");
                float rotation = PortableWeaponClient.drumAngle(player, partial);
                GL11.glTranslatef(WeaponMotion.DRUM_X, WeaponMotion.DRUM_Y, 0);
                GL11.glRotatef(rotation, 0, 0, 1);
                GL11.glTranslatef(-WeaponMotion.DRUM_X, -WeaponMotion.DRUM_Y, 0);
                part(key, "drum");
            } else {
                if (!launcher && reload <= 0) {
                    // The 20 mm belt has twice the link pitch. Keep the bottom round in the hopper.
                    float travel = (kind == WeaponKind.T20 ? .024F : .011F) * fire;
                    GL11.glTranslatef(travel, .16F * travel, 0);
                }
                part(key, feed);
            }
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static void renderHeat(WeaponKind kind, Snapshot snapshot) {
        float h = WeaponMotion.heat(snapshot.heat, snapshot.overheated);
        if (h <= 0) return;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            Minecraft.getMinecraft()
                .getTextureManager()
                .bindTexture(HEAT_RAMP);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
            GL11.glPolygonOffset(-1, -1);
            GL11.glColor4f(h, h * (snapshot.overheated ? .3F : .18F), .05F * h, 1);
            part(kind.modelKey + "_heat", "barrel");
        } finally {
            GL11.glPopAttrib();
        }
    }

    static void bind(String key) {
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(new ResourceLocation("gtsr", "textures/weapons/" + key + ".png"));
    }

    static void part(String key, String group) {
        String cacheKey = key + ":" + group;
        Integer list = LISTS.get(cacheKey);
        if (list == null) {
            IModelCustom compiledModel = WeaponModelLoader.shared(key);
            list = ClientDisplayList.compile(() -> {
                if ("all".equals(group)) compiledModel.renderAll();
                else compiledModel.renderOnly(group);
            });
            LISTS.put(cacheKey, list);
        }
        GL11.glCallList(list);
    }
}
