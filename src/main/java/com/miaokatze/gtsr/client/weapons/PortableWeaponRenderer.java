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
import net.minecraftforge.client.model.obj.GroupObject;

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
import com.miaokatze.gtsr.common.weapons.WeaponPose;
import com.miaokatze.gtsr.common.weapons.WeaponReload;
import com.miaokatze.miaokatzecore.client.miaomodel.ModelCache;

import cpw.mods.fml.client.registry.RenderingRegistry;

/** Factory assemblies with independent feeds and moving parts. Lists cache geometry, never animation state. */
public final class PortableWeaponRenderer implements IItemRenderer, IResourceManagerReloadListener {

    private static final ResourceLocation HEAT_RAMP = new ResourceLocation(
        "gtsr",
        "textures/weapons/turret_heat_ramp.png");
    private static final DoubleBuffer BASIS = BufferUtils.createDoubleBuffer(16);
    private static final ModelCache<String, Integer> LISTS = new ModelCache<>(64, list -> GL11.glDeleteLists(list, 1));

    private static final ModelCache<WeaponKind, Integer> CARTRIDGES = new ModelCache<>(
        2,
        list -> { if (list != 0) GL11.glDeleteLists(list, 1); });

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
        SingularityWeaponFx.CHARGE.reset();
        LISTS.clear();
        CARTRIDGES.clear();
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
                // Only ammo cases use this branch. Face the calibre plate towards the slot and Core item chips.
                GL11.glDisable(GL11.GL_LIGHTING);
                GL11.glScalef(14, -14, 14);
                GL11.glRotatef(20, 1, 0, 0);
                GL11.glRotatef(150, 0, 1, 0);
                GL11.glTranslatef(0, -.02F, 0);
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
        partial = PortableWeaponClient.sample(player, partial);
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
            if (firstPerson && player instanceof AbstractClientPlayer)
                PortableWeaponPlayerPose.renderArms((AbstractClientPlayer) player, kind, partial);
            bind(kind.modelKey);
            drawWeapon(
                kind,
                player.getHeldItem(),
                player,
                partial,
                PortableWeaponClient.reloadProgress(player, partial));
        }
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
            ContainmentModel.draw(player, partial, mode);
            return;
        }
        if (kind == WeaponKind.SINGULARITY) {
            SingularityModel.draw(player, partial);
            return;
        }
        String key = kind.modelKey;
        part(key, "body");
        FeedMotion motion = FeedMotion.sample(kind, state, reload);
        float age = PortableWeaponClient.shotAge(player, partial);
        float fire = WeaponMotion.recoil(kind, age);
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
            GL11.glTranslatef(0, 0, motion == null ? fire * .075F : motion.bolt());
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
                float hinge = WeaponMotion.hinge(kind);
                GL11.glTranslatef(-.14F, hinge, 0);
                GL11.glRotatef(motion == null ? 0 : motion.cover(), 0, 0, 1);
                GL11.glTranslatef(.14F, -hinge, 0);
                part(key, "cover");
            } finally {
                GL11.glPopMatrix();
            }
        }
        int loaded = state != null ? state.magazine : launcher ? 0 : kind.capacity;
        if (motion == null) {
            feed(kind, WeaponReload.wheel(kind, mode), null, 0, age, loaded);
            return;
        }
        Vec3 old = motion.outgoing();
        if (old != null) feed(kind, motion.fromWheel, old, motion.tumble(), age, loaded);
        Vec3 fresh = motion.incoming();
        if (fresh != null)
            feed(kind, motion.wheel, fresh, motion.cant(), Float.POSITIVE_INFINITY, motion.replacementRounds(state));
    }

    /** Old and new parts have separate transforms. Never reverse the drop path to insert the replacement. */
    private static void feed(WeaponKind kind, boolean wheel, Vec3 delta, float angle, float shotAge, int loaded) {
        String key = kind.modelKey;
        GL11.glPushMatrix();
        try {
            if (delta != null) GL11.glTranslated(delta.xCoord, delta.yCoord, delta.zCoord);
            if (angle != 0) {
                float x = kind == WeaponKind.QLZ04 ? 0 : kind == WeaponKind.LM12 ? -.18F : -.21F;
                float y = kind == WeaponKind.QLZ04 ? WeaponMotion.DRUM_Y : -.15F;
                GL11.glTranslatef(x, y, .13F);
                GL11.glRotatef(angle, 0, 0, 1);
                GL11.glRotatef(angle * .47F, 1, 0, 0);
                GL11.glTranslatef(-x, -y, -.13F);
            }
            if (wheel) {
                part(key, "cradle");
                int chambers = Math.min(8, loaded);
                float rotation = WeaponMotion.drum(chambers, shotAge);
                GL11.glTranslatef(0, WeaponMotion.DRUM_Y, 0);
                GL11.glRotatef(rotation, 0, 0, 1);
                GL11.glTranslatef(0, -WeaponMotion.DRUM_Y, 0);
                part(key, "drum");
                if (chambers > 0) {
                    bind("bullet_he");
                    for (int slot = 1; slot <= chambers; slot++) {
                        double a = slot * (Math.PI / 4);
                        grenade(.145 * Math.sin(a), WeaponMotion.DRUM_Y + .145 * Math.cos(a), .13);
                    }
                    bind(key);
                }
            } else {
                part(key, "magazine");
                if (kind != WeaponKind.QLZ04) belt(kind, shotAge, loaded);
            }
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static void belt(WeaponKind kind, float age, int remaining) {
        BeltFeed path = BeltFeed.of(kind);
        float progress = path.progress(age);
        if (remaining <= 0 && progress >= 1) return;
        int list = CARTRIDGES.getOrLoad(kind, k -> {
            GroupObject round = path.cartridge(WeaponModelLoader.shared(k.modelKey));
            return round == null ? 0 : ClientDisplayList.compile(round::render);
        });
        GL11.glTranslatef(0, 0, -.1F);
        if (list == 0) {
            if (remaining > 0) part(kind.modelKey, "belt");
            return;
        }
        int last = Math.min(path.slots, remaining);
        for (int slot = path.first(progress); slot <= last; slot++) {
            GL11.glPushMatrix();
            try {
                GL11.glTranslated(path.offset(path.x, slot, progress), path.offset(path.y, slot, progress), 0);
                GL11.glCallList(list);
            } finally {
                GL11.glPopMatrix();
            }
        }
    }

    private static void grenade(double x, double y, double z) {
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(x, y, z);
            GL11.glRotatef(180, 0, 1, 0);
            GL11.glScalef(
                WeaponMotion.ROUND_RADIUS_SCALE,
                WeaponMotion.ROUND_RADIUS_SCALE,
                WeaponMotion.ROUND_LENGTH_SCALE);
            GL11.glTranslatef(0, -WeaponMotion.ROUND_AXIS_Y, 0);
            part("bullet_he", "projectile");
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
