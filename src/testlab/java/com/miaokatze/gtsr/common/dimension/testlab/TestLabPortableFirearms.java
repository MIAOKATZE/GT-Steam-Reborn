// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Queue;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.EnumConnectionState;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.NetworkManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ItemInWorldManager;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.weapons.EntityContainmentField;
import com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.WeaponController;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponNetwork;
import com.mojang.authlib.GameProfile;

import gregtech.common.GTDummyWorld;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;

/** One production controller step per server tick. No player joins and no shot enters a live chunk. */
final class TestLabPortableFirearms {

    private static final WeaponKind[] STAGES = { WeaponKind.LM12, WeaponKind.T20, WeaponKind.QLZ04,
        WeaponKind.CONTAINMENT, WeaponKind.SINGULARITY, WeaponKind.SINGULARITY };
    private static final int CRITICAL_STAGE = 5;
    private final WeaponController controller = new WeaponController();
    private final Queue<?> inputs = (Queue<?>) TestLabReflect.getUnchecked(WeaponNetwork.class, "INPUT");
    private final Map<String, Object> report;
    private final EntityPlayerMP actor;
    private final Range range;
    private final EmbeddedChannel channel;
    private int stage, age, pulses;
    private long beamStart;
    private ItemStack supply;

    TestLabPortableFirearms(WorldServer world, Map<String, Object> report) {
        this.report = report;
        require(TestLabDimension.ownsWorld(world), "Firearms require the isolated dimension");
        exclusive();
        catalog();
        range = new Range(world);
        MinecraftServer server = MinecraftServer.getServer();
        actor = new EntityPlayerMP(
            server,
            world,
            new GameProfile(TestLabFixtures.OWNER, "GTSR Test Lab"),
            new ItemInWorldManager(world));
        actor.worldObj = range;
        actor.dimension = range.provider.dimensionId;
        actor.setPosition(8.5, 160, 8.5);
        actor.rotationPitch = 90;
        NetworkManager manager = new NetworkManager(false);
        actor.playerNetServerHandler = new NetHandlerPlayServer(server, manager, actor);
        channel = new EmbeddedChannel(manager);
        manager.setConnectionState(EnumConnectionState.PLAY);
    }

    private void exclusive() {
        MinecraftServer server = MinecraftServer.getServer();
        require(
            server.isDedicatedServer() && server.getConfigurationManager().playerEntityList.isEmpty()
                && inputs.isEmpty(),
            "Firearms require an empty dedicated TestLab server and idle input queue");
    }

    private void catalog() {
        require(
            com.miaokatze.gtsr.mixin.WeaponDamageAccess.class
                .isAssignableFrom(net.minecraft.entity.EntityLivingBase.class),
            "Native hurt window accessor missing");
        var catalog = PortableWeapons.catalog();
        require(
            catalog.guns()
                .size() == 5
                && catalog.ammo()
                    .size() == 9
                && catalog.parts()
                    .isEmpty(),
            "Core firearm catalog");
        for (WeaponKind k : WeaponKind.values()) {
            Item gun = PortableWeapons.weapons[k.id];
            require(
                catalog.guns()
                    .get(gun) == k && Item.getIdFromItem(gun) > 0,
                "Missing gun " + k);
            Item base = k == WeaponKind.SINGULARITY ? GTSRItemList.SteamEntangledSingularity.getItem()
                : PortableWeapons.ammo[k.id];
            Item variant = k == WeaponKind.SINGULARITY ? GTSRItemList.CriticalSteamEntangledSingularity.getItem()
                : PortableWeapons.mimicAmmo[k.id];
            require(PortableWeapons.matches(new ItemStack(base), k, 0), "Base round " + k);
            if (k == WeaponKind.CONTAINMENT) {
                require(
                    catalog.rounds(base)
                        .isEmpty() && k.reloadTicks == 0,
                    "1225 only accepts loose rounds");
                continue;
            }
            require(
                catalog.rounds(base)
                    .equals(Arrays.asList(base, variant)) && PortableWeapons.matches(new ItemStack(variant), k, 1),
                "Variant round " + k);
            if (k == WeaponKind.SINGULARITY) continue;
            for (Item item : catalog.rounds(base)) {
                ItemStack pack = new ItemStack(item);
                require(
                    pack.getMaxDamage() == k.capacity && WeaponController.debit(pack, k.capacity)
                        && pack.getItemDamage() == k.capacity
                        && !WeaponController.debit(pack, 1),
                    "Ammo durability " + k);
            }
        }
        report.put(
            "firearms.guns",
            catalog.guns()
                .size());
        report.put(
            "firearms.ammo",
            catalog.ammo()
                .size());
        report.put(
            "firearms.parts",
            catalog.parts()
                .size());
    }

    private void equip(WeaponKind kind) {
        ItemStack[] slots = actor.inventory.mainInventory;
        if (stage == CRITICAL_STAGE) {
            supply = slots[2];
            return;
        }
        Arrays.fill(slots, null);
        slots[0] = new ItemStack(PortableWeapons.weapons[kind.id]);
        if (kind == WeaponKind.SINGULARITY) {
            slots[1] = GTSRItemList.SteamEntangledSingularity.get(1);
            slots[2] = GTSRItemList.CriticalSteamEntangledSingularity.get(1);
        } else slots[1] = new ItemStack(PortableWeapons.ammo[kind.id], kind == WeaponKind.CONTAINMENT ? 3 : 1);
        supply = slots[1];
    }

    boolean tick() {
        exclusive();
        WeaponKind kind = STAGES[stage];
        if (age == 0) equip(kind);
        try {
            boolean complete = kind == WeaponKind.SINGULARITY ? singularity(stage == CRITICAL_STAGE)
                : kind == WeaponKind.CONTAINMENT ? containment() : projectile(kind);
            age++;
            if (complete) {
                stage++;
                age = 0;
            }
            return stage == STAGES.length;
        } finally {
            if (range.shot != null) range.shot.setDead();
            range.shot = null;
            range.reject = false;
        }
    }

    private int input(boolean fire, boolean reload, boolean switchAmmo, boolean switchMode) {
        String key = "gtsr.weaponShotSerial";
        int before = actor.getEntityData()
            .getInteger(key);
        WeaponNetwork.enqueueControls(actor, 0, fire, false, reload, switchAmmo, switchMode);
        controller.serverTick();
        return actor.getEntityData()
            .getInteger(key) - before;
    }

    private boolean projectile(WeaponKind kind) {
        int fired = input(age >= kind.reloadTicks, age == 0, false, false);
        boolean loaded = age + 1 >= kind.reloadTicks;
        boolean shot = age == kind.reloadTicks + (kind == WeaponKind.LM12 ? 19 : 0);
        var gun = WeaponController.data(actor.getHeldItem());
        require(fired == (shot ? 1 : 0) && (range.shot != null) == shot, kind + " firing tick " + age);
        if (kind == WeaponKind.QLZ04) {
            require(
                supply.getItemDamage() == (loaded ? 12 : 0)
                    && gun.getInteger("magazine") == (shot ? 11 : loaded ? 12 : 0),
                "QLZ04 chamber " + age);
        } else {
            require(
                supply.getItemDamage() == (shot ? 1 : 0) && WeaponController.data(supply)
                    .getBoolean("chain") == loaded,
                kind + " belt " + age);
        }
        if (!shot) return false;
        require(
            range.shot instanceof EntityWeaponProjectile round && round.kind() == kind && !round.critical(),
            "Wrong projectile " + kind);
        report.put("firearms." + kind.modelKey + ".firstShotTick", age + 1);
        return true;
    }

    private boolean singularity(boolean critical) {
        // Switch from default critical to ordinary, then back on the same gun. Each reload takes 100 ticks.
        int t = age - 100;
        // Ordinary: switch to standard mid-charge, keep holding, release, then press again.
        // Critical: refuse the first full release, wait five idle ticks, then charge and release afresh.
        boolean held = t >= 0 && (critical ? t < 100 || t >= 106 && t < 206 : t != 15);
        boolean shot = t == (critical ? 206 : 16);
        range.reject = critical && t == 100;
        int fired = input(held, false, age == 0, t == 0 || !critical && t == 10);
        var gun = WeaponController.data(actor.getHeldItem());
        int loaded = t >= -1 && !shot ? 1 : 0;
        require(
            supply.stackSize == (t >= -1 ? 0 : 1) && gun.getInteger("magazine") == loaded
                && gun.getInteger("paidMagazine") == loaded
                && gun.getInteger("ammoType") == (critical ? 1 : 0),
            "1017 payment " + stage + "/" + age);
        require(
            gun.getInteger("mode") == (t >= 0 && (critical || t < 10) ? 1 : 0) && fired == (shot ? 1 : 0)
                && (range.shot != null) == (shot || range.reject),
            "1017 trigger " + t);
        if (range.shot != null) require(
            range.shot instanceof EntityWeaponProjectile round && round.kind() == WeaponKind.SINGULARITY
                && round.critical() == critical
                && round.mode() == (critical ? WeaponMode.ALTERNATE : WeaponMode.STANDARD)
                && round.isDead == range.reject,
            "Wrong or unreleased 1017 projectile " + t);
        if (shot)
            report.put(critical ? "firearms.1017.rejectedThenRecharged" : "firearms.1017.cancelledThenRearmed", true);
        return shot;
    }

    private boolean containment() {
        int fired = input(true, false, false, age == 0 || age == 124);
        ItemStack gun = actor.getHeldItem();
        long now = range.getTotalWorldTime();
        if (age == 0) beamStart = now;
        require(now - beamStart == age, "1225 world clock drift");
        require(
            WeaponController.data(gun)
                .getInteger("magazine") == 0,
            "1225 unexpectedly chambered");
        if (age < 124) {
            require(
                WeaponController.mode(gun, WeaponKind.CONTAINMENT) == WeaponMode.ALTERNATE && range.shot == null
                    && fired == (age % 4 == 0 ? 1 : 0)
                    && supply.stackSize == (age < 120 ? 2 : 1)
                    && WeaponController.beamRemaining(gun, now) == 120 - age % 120,
                "1225 beam payment " + age);
            pulses += fired;
            return false;
        }
        require(
            fired == 1 && supply.stackSize == 0
                && actor.inventory.mainInventory[1] == null
                && range.shot instanceof EntityContainmentField field
                && field.duration() == 240,
            "1225 field must pay separately during a paid beam window");
        report.put("firearms.1225.beamPulses", pulses);
        report.put("firearms.1225.roundsSpent", 3 - supply.stackSize);
        return true;
    }

    void close() {
        channel.close();
        Object packet;
        while ((packet = channel.readOutbound()) != null) ReferenceCountUtil.release(packet);
    }

    /** Use the real TestLab clock. Capture admission before Forge tracking, collisions or explosions. */
    private static final class Range extends GTDummyWorld {

        private final WorldServer clock;
        private Entity shot;
        private boolean reject;

        Range(WorldServer clock) {
            this.clock = clock;
            provider.dimensionId = clock.provider.dimensionId;
        }

        @Override
        public long getTotalWorldTime() {
            return clock == null ? super.getTotalWorldTime() : clock.getTotalWorldTime();
        }

        @Override
        public List<Entity> getEntitiesWithinAABBExcludingEntity(Entity entity, AxisAlignedBB bounds) {
            return Collections.emptyList();
        }

        @Override
        public <T> List<T> getEntitiesWithinAABB(Class<T> type, AxisAlignedBB bounds) {
            return Collections.emptyList();
        }

        @Override
        public boolean spawnEntityInWorld(Entity entity) {
            require(shot == null && entity.worldObj == this, "Unexpected extra entity in firearm fixture");
            shot = entity;
            return !reject;
        }
    }
}
