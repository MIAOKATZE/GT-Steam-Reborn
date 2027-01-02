// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.weapons;

import static com.miaokatze.gtsr.common.weapons.PortableWeapons.matches;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.Vec3;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtStasis;
import com.miaokatze.miaokatzecore.api.firearm.FireMode;
import com.miaokatze.miaokatzecore.api.firearm.FirearmEnchantments;
import com.miaokatze.miaokatzecore.api.firearm.Magazine;
import com.miaokatze.miaokatzecore.api.firearm.ShotClock;
import com.miaokatze.miaokatzecore.api.firearm.Trigger;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Server tick owns every state transition and inventory debit. Reloads hold stack identity, never a copied stack. */
public final class WeaponController {

    private final Map<UUID, Session> sessions = new HashMap<UUID, Session>();
    private long tick;
    private static final String KEY = "gtsr.weapon";
    public static final int BEAM_TICKS = 6 * 20;

    static final class Session {

        EntityPlayerMP player;
        ItemStack gun, activeBelt;
        ReloadSource reloadPack;
        int slot, reload, reloadDuration, reloadType, serial, spin, dimension, drawTicks;
        boolean swappingFeed, spentCell;
        long refreshed, stoppedAt;
        boolean paused, releaseRequired;
        final Trigger trigger = new Trigger(FireMode.AUTO, 1, true);
        ShotClock cadence;
        boolean focusing, reloadDown, switchDown, awaitRelease;
        int remoteTicks, remoteAmmoType, chargeTicks;
        boolean modeDown, releaseShot, charging, chargeBlocked, hit;
        EntityWeaponProjectile remoteProjectile;
    }

    public static NBTTagCompound data(ItemStack s) {
        if (!s.hasTagCompound()) s.setTagCompound(new NBTTagCompound());
        if (!s.getTagCompound()
            .hasKey(KEY, 10))
            s.getTagCompound()
                .setTag(KEY, new NBTTagCompound());
        return s.getTagCompound()
            .getCompoundTag(KEY);
    }

    /** The paid interval belongs to this gun, including time spent holstered. Reading never creates NBT. */
    public static int beamRemaining(ItemStack gun, long now) {
        if (gun == null || !gun.hasTagCompound()) return 0;
        NBTTagCompound state = gun.getTagCompound()
            .getCompoundTag(KEY);
        if (!state.hasKey("beamStart", 4)) return 0;
        long elapsed = now - state.getLong("beamStart");
        return elapsed >= 0 && elapsed < BEAM_TICKS ? BEAM_TICKS - (int) elapsed : 0;
    }

    private static Magazine magazine(WeaponKind kind, int mode, NBTTagCompound n) {
        int loaded = n.getInteger("magazine");
        int capacity = WeaponMode.capacity(kind, mode);
        // A missing mimic pack can delay a refund. The old rounds can still be fired, never topped up.
        if (kind == WeaponKind.QLZ04) capacity = Math.max(capacity, Math.min(loaded, WeaponMode.LEGACY_QLZ_CAPACITY));
        return new Magazine(capacity, loaded, false);
    }

    public static int remaining(ItemStack pack) {
        WeaponKind k = PortableWeapons.ammoKind(pack);
        if (k == WeaponKind.CONTAINMENT) return Math.max(0, pack.stackSize);
        return k == null || pack.stackSize != 1 ? 0 : Math.max(0, k.capacity - Math.max(0, pack.getItemDamage()));
    }

    public static boolean debit(ItemStack pack, int amount) {
        if (pack == null || amount < 0 || remaining(pack) < amount) return false;
        if (PortableWeapons.ammoKind(pack) == WeaponKind.CONTAINMENT) {
            pack.stackSize -= amount;
            return true;
        }
        WeaponKind kind = PortableWeapons.ammoKind(pack);
        if (kind == null) return false;
        Magazine belt = new Magazine(kind.capacity, remaining(pack), false);
        for (int i = 0; i < amount; i++) if (!belt.fire(Magazine.Bolt.OPEN)) return false;
        pack.setItemDamage(belt.missing());
        return true;
    }

    public static int paidUnits(int units, int economy, Random random) {
        return FirearmEnchantments.paidUnits(units, economy, random);
    }

    private static String packId(ItemStack pack) {
        NBTTagCompound n = data(pack);
        if (n.getString("id")
            .isEmpty())
            n.setString(
                "id",
                UUID.randomUUID()
                    .toString());
        return n.getString("id");
    }

    private static boolean samePack(ItemStack pack, String id) {
        return !id.isEmpty() && pack.hasTagCompound()
            && id.equals(
                pack.getTagCompound()
                    .getCompoundTag(KEY)
                    .getString("id"));
    }

    private static int selected(ItemStack gun, EntityPlayerMP p, WeaponKind k) {
        if (k == WeaponKind.CONTAINMENT) return 0;
        NBTTagCompound n = data(gun);
        if (!n.hasKey("ammoType")) {
            // A paid chamber predates direct consumption. Otherwise prefer ordinary cores when both are present.
            ItemStack[] items = p.inventory.mainInventory;
            int type = k == WeaponKind.SINGULARITY && n.getInteger("magazine") > 0 ? n.getInteger("loadedType")
                : k == WeaponKind.SINGULARITY && firstReserve(items, k, 0, "") != null ? 0
                    : firstReserve(items, k, 1, "") == null ? 0 : 1;
            if (beltFed(k)) {
                String id = n.getString("loadedPack");
                if (findPack(items, k, 0, id) != null) type = 0;
                else if (findPack(items, k, 1, id) != null) type = 1;
            }
            n.setInteger("ammoType", type);
        }
        return n.getInteger("ammoType") == 1 ? 1 : 0;
    }

    private static int units(ItemStack item, WeaponKind k) {
        return item == null ? 0 : k == WeaponKind.SINGULARITY ? item.stackSize : remaining(item);
    }

    private static boolean beltFed(WeaponKind k) {
        return k == WeaponKind.LM12 || k == WeaponKind.T20;
    }

    /** Use the fullest spare belt, breaking ties in inventory order. Other weapons draw from the first source. */
    static ItemStack firstReserve(ItemStack[] inventory, WeaponKind k, int type, String loaded) {
        ItemStack best = null;
        int most = 0;
        for (ItemStack item : inventory) {
            if (!matches(item, k, type) || samePack(item, loaded)) continue;
            int rounds = units(item, k);
            if (rounds <= most) continue;
            if (!beltFed(k) || rounds == k.capacity) return item;
            most = rounds;
            best = item;
        }
        return best;
    }

    /** Exhausted mimic vessels are valid refund targets. Two copies of an ID cannot identify a unique belt. */
    static ItemStack findPack(ItemStack[] inventory, WeaponKind k, int type, String id) {
        if (id.isEmpty()) return null;
        ItemStack found = null;
        for (ItemStack item : inventory) {
            if (!matches(item, k, type) || item.stackSize != 1 || !samePack(item, id)) continue;
            if (found != null) return null;
            found = item;
        }
        return found;
    }

    /** A newly copied pack may share the active ID. Only a still-present, previously verified stack can keep it. */
    private static ItemStack activeBelt(Session s, WeaponKind k, int type, NBTTagCompound n) {
        ItemStack[] items = s.player.inventory.mainInventory;
        String id = n.getString("loadedPack");
        ItemStack found = findPack(items, k, type, id);
        if (found == null && matches(s.activeBelt, k, type) && samePack(s.activeBelt, id)) {
            for (ItemStack item : items) {
                if (item == s.activeBelt && item.stackSize == 1) found = item;
            }
            if (found != null) {
                for (ItemStack item : items) {
                    if (item != found && matches(item, k, type) && samePack(item, id)) data(item).removeTag("id");
                }
                s.player.inventory.markDirty();
            }
        }
        s.activeBelt = found;
        return found;
    }

    /** A slot move may copy a pack. Its identity survives, but duplicated IDs fail closed. */
    static final class ReloadSource {

        private final String id;

        ReloadSource(WeaponKind kind, ItemStack source) {
            if (kind == WeaponKind.SINGULARITY || kind == WeaponKind.CONTAINMENT) throw new IllegalArgumentException();
            id = packId(source);
        }

        ItemStack resolve(ItemStack[] inventory, WeaponKind kind, int type) {
            return findPack(inventory, kind, type, id);
        }
    }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        UUID id = e.player.getUniqueID();
        Session s = sessions.get(id);
        if (s != null && s.player == e.player) sessions.remove(id);
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        serverTick();
    }

    static boolean connected(EntityPlayerMP player) {
        return player != null && player.isEntityAlive()
            && player.playerNetServerHandler != null
            && player.playerNetServerHandler.playerEntity == player
            && player.playerNetServerHandler.netManager.isChannelOpen();
    }

    private static boolean handControls(EntityPlayerMP player) {
        return player.openContainer == player.inventoryContainer && !PortableWeapons.isEmplacement(player.ridingEntity);
    }

    private static void interrupt(Session s, boolean awaitRelease) {
        s.trigger.cancel();
        cancelCharge(s);
        s.awaitRelease = awaitRelease;
        s.focusing = s.modeDown = s.switchDown = s.reloadDown = false;
        s.reload = s.spin = s.remoteTicks = s.drawTicks = 0;
        s.swappingFeed = false;
        s.reloadPack = null;
    }

    /** Preserve the physical magazine and its remaining animation. Never replay a held trigger on thaw. */
    private void pause(Session s) {
        if (s.paused) return;
        s.paused = true;
        s.stoppedAt = s.player.worldObj.getTotalWorldTime();
        s.trigger.cancel();
        s.releaseShot = s.charging = false;
        s.releaseRequired = true;
    }

    private void resume(Session s) {
        s.paused = false;
        s.refreshed = tick;
        s.chargeTicks = 0;
        s.focusing = false;
        long elapsed = s.player.worldObj.getTotalWorldTime() - s.stoppedAt;
        if (elapsed <= 0) return;
        for (ItemStack gun : s.player.inventory.mainInventory) {
            if (PortableWeapons.kind(gun) == null || !gun.hasTagCompound()
                || !gun.getTagCompound()
                    .hasKey(KEY, 10))
                continue;
            NBTTagCompound n = data(gun);
            for (String key : PAUSED_CLOCKS) if (n.hasKey(key, 4)) n.setLong(key, n.getLong(key) + elapsed);
        }
    }

    private static final String[] PAUSED_CLOCKS = { "lastShot", "nextShot", "feedReady", "beamStart", "heatTick" };

    public void serverTick() {
        tick++;
        WeaponNetwork.Pending pending;
        int count = 0;
        while (count++ < 256 && (pending = WeaponNetwork.INPUT.poll()) != null) {
            EntityPlayerMP p = pending.player;
            WeaponNetwork.Controls c = pending.controls;
            if (!connected(p) || CourtStasis.held(p)
                || !handControls(p)
                || pending.dimension != p.dimension
                || !Float.isFinite(c.yaw)
                || !Float.isFinite(c.pitch)
                || c.pitch < -90
                || c.pitch > 90
                || c.slot < 0
                || c.slot > 8
                || p.inventory.currentItem != c.slot
                || PortableWeapons.kind(p.getHeldItem()) == null) continue;
            Session s = sessions.get(p.getUniqueID());
            ItemStack held = p.getHeldItem();
            // Respawn and dimension-transfer handlers may replace the player while retaining its UUID.
            // Never let fresh input keep driving the old entity, world or network handler.
            if (s == null || s.player != p || s.gun != held || s.slot != c.slot || s.dimension != p.dimension) {
                boolean heldTrigger = s != null && (s.trigger.held() || s.awaitRelease || s.releaseRequired);
                s = new Session();
                s.player = p;
                s.awaitRelease = heldTrigger;
                s.gun = held;
                s.slot = c.slot;
                s.dimension = p.dimension;
                s.serial = p.getEntityData()
                    .getInteger("gtsr.weaponShotSerial");
                sessions.put(p.getUniqueID(), s);
                if (PortableWeapons.kind(held) == WeaponKind.QLZ04) resizeLauncher(s);
            }
            if (s.paused) resume(s);
            s.refreshed = tick;
            if (s.releaseRequired) {
                if (c.firing || c.cancelCharge) continue;
                s.releaseRequired = false;
            }
            // AUTO triggers treat even an unarmed press as held. Cancellation must bypass press and release.
            if (c.cancelCharge || s.awaitRelease && c.firing) {
                interrupt(s, c.firing);
                continue;
            }
            s.awaitRelease = false;
            // Apply on the server thread before muzzle, ray and effects are sampled.
            p.rotationYaw = net.minecraft.util.MathHelper.wrapAngleTo180_float(c.yaw);
            p.rotationPitch = c.pitch;
            p.rotationYawHead = p.rotationYaw;
            WeaponKind heldKind = PortableWeapons.kind(held);
            selected(held, p, heldKind);
            if (c.switchMode && !s.modeDown) switchMode(s, heldKind);
            s.modeDown = c.switchMode;
            if (c.switchAmmo && !s.switchDown) switchAmmo(s, heldKind);
            s.switchDown = c.switchAmmo;
            if (heldKind == WeaponKind.SINGULARITY && c.firing
                && !s.trigger.held()
                && s.remoteProjectile != null
                && !s.remoteProjectile.isDead
                && s.remoteTicks == 0) {
                s.remoteAmmoType = s.remoteProjectile.critical() ? 1 : 0;
                s.remoteTicks = 50;
                s.chargeBlocked = true;
                effect(s, 3);
            }
            if (heldKind == WeaponKind.SINGULARITY && mode(s.gun, heldKind) == WeaponMode.ALTERNATE
                && s.trigger.held()
                && !c.firing) {
                s.releaseShot = s.charging && s.chargeTicks >= WeaponMode.UNSTABLE_TICKS;
                s.charging = false;
                if (!s.releaseShot) s.chargeTicks = 0;
            }
            if (c.firing) s.trigger.press(tick, true);
            else {
                s.chargeBlocked = false;
                s.trigger.release(data(s.gun).getLong("nextShot"));
            }
            if (c.firing) p.getEntityData()
                .setLong("gtsr.lastFiring", p.worldObj.getTotalWorldTime());
            s.focusing = c.focusing;
            if (c.reload && !s.reloadDown) startReload(s, Reload.MANUAL);
            s.reloadDown = c.reload;
        }
        if (sessions.isEmpty()) return;
        Iterator<Session> it = sessions.values()
            .iterator();
        while (it.hasNext()) {
            Session s = it.next();
            EntityPlayerMP p = s.player;
            if (!connected(p) || p.getHeldItem() != s.gun
                || p.dimension != s.dimension
                || p.inventory.currentItem != s.slot) {
                it.remove();
                continue;
            }
            if (s.refreshed < 0) continue;
            if (CourtStasis.held(p)) {
                pause(s);
                continue;
            }
            if (s.paused) resume(s);
            if (!handControls(p) || (s.trigger.held() ? s.trigger.stale(tick, 10) : tick - s.refreshed > 10)) {
                interrupt(s, true);
                s.refreshed = -1;
                sendState(s);
                continue;
            }
            // Cool all carried weapons, so slot changes cannot erase heat or freeze cooling.
            for (ItemStack carried : p.inventory.mainInventory) cool(carried, p.worldObj.getTotalWorldTime());
            update(s);
            sendState(s);
        }
    }

    public static float coolingRate(WeaponKind kind) {
        return kind == WeaponKind.LM12 ? .009f : kind == WeaponKind.T20 ? .012f : 0;
    }

    private static void cool(ItemStack gun, long now) {
        WeaponKind k = PortableWeapons.kind(gun);
        if (k == null || !gun.hasTagCompound()
            || !gun.getTagCompound()
                .hasKey(KEY, 10))
            return;
        NBTTagCompound n = data(gun);
        // A transferred gun may have been fired against a later world clock. Respect the last
        // shot's full interval, but never strand a loaded magazine behind a foreign deadline.
        int max = k == WeaponKind.LM12 ? 16 : k.interval;
        int interval = n.hasKey("shotInterval") ? Math.max(1, Math.min(max, n.getInteger("shotInterval"))) : max;
        if (k == WeaponKind.CONTAINMENT && n.hasKey("beamStart", 4)
            && (n.getLong("beamStart") > now || beamRemaining(gun, now) == 0)) n.removeTag("beamStart");
        if (n.hasKey("feedReady", 4) && (n.getLong("feedReady") <= now || n.getLong("feedReady") > now + k.reloadTicks))
            n.removeTag("feedReady");
        if (n.getLong("lastShot") > now) n.setLong("lastShot", now);
        if (n.getLong("nextShot") > now + interval) n.setLong("nextShot", now + interval);
        if (k != WeaponKind.LM12 && k != WeaponKind.T20) return;
        if (!(n.getFloat("heat") > 0) && !n.getBoolean("hot")) return;
        long previous = n.hasKey("heatTick") ? n.getLong("heatTick") : now - 1;
        previous = Math.min(previous, now);
        // Count only tick endpoints in (previous, now] that have reached the 20-tick quiet window.
        // The first eligible endpoint is lastShot+20, including that boundary exactly once.
        long eligibleStart = n.hasKey("lastShot") ? Math.max(previous, n.getLong("lastShot") + 19) : previous;
        long elapsed = Math.max(0, now - eligibleStart);
        n.setLong("heatTick", now);
        float heat = Math.max(0, Math.min(1, n.getFloat("heat")) - Math.min(1000, elapsed) * coolingRate(k));
        n.setFloat("heat", heat);
        if (heat <= .25f) n.setBoolean("hot", false);
    }

    private static void removeEmpty(EntityPlayerMP player, ItemStack item, WeaponKind k) {
        if (item == null || units(item, k) > 0
            || (item.getItem() instanceof PortableWeapons.AmmoItem
                && ((PortableWeapons.AmmoItem) item.getItem()).mimic))
            return;
        for (int i = 0; i < player.inventory.mainInventory.length; i++)
            if (player.inventory.mainInventory[i] == item) player.inventory.mainInventory[i] = null;
    }

    private void switchAmmo(Session s, WeaponKind k) {
        if (k == WeaponKind.CONTAINMENT) return;
        if (beltFed(k)) {
            startReload(s, Reload.CHANGE_AMMO);
            return;
        }
        NBTTagCompound n = data(s.gun);
        int old = selected(s.gun, s.player, k), next = 1 - old;
        if (firstReserve(s.player.inventory.mainInventory, k, next, "") == null) return;
        if (!refundMagazine(s, k, old)) return;
        n.setInteger("ammoType", next);
        cancelCharge(s);
        s.drawTicks = 0;
        s.reload = 0;
        s.reloadPack = null;
        startReload(s, Reload.MANUAL);
        s.player.inventoryContainer.detectAndSendChanges();
    }

    public static boolean usesMimicPack(ItemStack gun) {
        return gun.hasTagCompound() && gun.getTagCompound()
            .getCompoundTag(KEY)
            .getInteger("ammoType") == 1;
    }

    public static int mode(ItemStack gun, WeaponKind kind) {
        int selected = gun == null || !gun.hasTagCompound() ? 0
            : gun.getTagCompound()
                .getCompoundTag(KEY)
                .getInteger("mode");
        return WeaponMode.mode(kind, selected);
    }

    private static void cancelCharge(Session s) {
        s.chargeBlocked = s.trigger.held() && (s.chargeBlocked || s.charging
            || PortableWeapons.kind(s.gun) == WeaponKind.SINGULARITY
                && mode(s.gun, WeaponKind.SINGULARITY) == WeaponMode.ALTERNATE);
        s.chargeTicks = 0;
        s.charging = false;
        s.releaseShot = false;
    }

    private void switchMode(Session s, WeaponKind k) {
        NBTTagCompound n = data(s.gun);
        if (k == WeaponKind.QLZ04 && !refundMagazine(s, k, selected(s.gun, s.player, k))) return;
        int oldMode = mode(s.gun, k);
        cancelCharge(s);
        n.setInteger("mode", (oldMode + 1) % WeaponMode.count(k));
        s.spin = 0;
        s.reload = 0;
        s.reloadPack = null;
        if (k == WeaponKind.QLZ04) {
            boolean swap = WeaponReload.wheel(k, oldMode) != WeaponReload.wheel(k, mode(s.gun, k));
            startReload(s, swap ? Reload.CHANGE_FEED : Reload.MANUAL);
        }
        s.player.inventoryContainer.detectAndSendChanges();
    }

    /** Validate all sources before the first inventory change. Economy rounds carry no receipt. */
    private static boolean readablePayments(NBTTagCompound n) {
        if (n.hasKey("magazine") && !n.hasKey("magazine", 3)
            || n.hasKey("paidMagazine") && !n.hasKey("paidMagazine", 3)) return false;
        int balance = n.getInteger("paidMagazine");
        if (balance < 0 || balance > n.getInteger("magazine")) return false;
        if (!n.hasKey("magazinePayments")) return balance == 0;
        if (!n.hasKey("magazinePayments", 9)) return false;
        NBTTagList payments = (NBTTagList) n.getTag("magazinePayments");
        int type = payments.func_150303_d();
        if ((type != 0 && type != 10) || payments.tagCount() > balance) return false;
        for (int i = 0; i < payments.tagCount(); i++) {
            NBTTagCompound payment = payments.getCompoundTagAt(i);
            int amount = payment.getInteger("paid");
            if (amount <= 0 || amount > balance
                || !payment.hasKey("paid", 3)
                || !payment.hasKey("id", 8)
                || payment.hasKey("tag") && !payment.hasKey("tag", 10)) return false;
            balance -= amount;
        }
        return balance == 0;
    }

    /** Paid rounds retain their source tags. */
    private static NBTTagList magazinePayments(NBTTagCompound n) {
        if (!n.hasKey("magazinePayments", 9)) n.setTag("magazinePayments", new NBTTagList());
        return n.getTagList("magazinePayments", 10);
    }

    private static void rememberPayment(NBTTagCompound n, ItemStack source, WeaponKind k, int paid) {
        if (paid <= 0) return;
        NBTTagList payments = magazinePayments(n);
        NBTTagCompound payment = new NBTTagCompound();
        payment.setInteger("paid", paid);
        payment.setString("id", k == WeaponKind.SINGULARITY ? "" : packId(source));
        if (source.hasTagCompound()) payment.setTag(
            "tag",
            source.getTagCompound()
                .copy());
        payments.appendTag(payment);
    }

    private static void spendPayment(NBTTagCompound n) {
        NBTTagList payments = magazinePayments(n);
        if (payments.tagCount() == 0) return;
        NBTTagCompound payment = payments.getCompoundTagAt(0);
        int left = payment.getInteger("paid") - 1;
        if (left <= 0) payments.removeTag(0);
        else payment.setInteger("paid", left);
    }

    /** Settle the surplus of an old twelve-round feed once on equip, using the original paid sources. */
    private void resizeLauncher(Session s) {
        NBTTagCompound n = data(s.gun);
        int capacity = WeaponMode.capacity(WeaponKind.QLZ04, mode(s.gun, WeaponKind.QLZ04));
        if (n.getInteger("magazine") <= capacity) return;
        int type = n.hasKey("loadedType") ? n.getInteger("loadedType") : selected(s.gun, s.player, WeaponKind.QLZ04);
        refundTo(s, WeaponKind.QLZ04, type, capacity);
    }

    private boolean refundMagazine(Session s, WeaponKind k, int old) {
        return refundTo(s, k, old, 0);
    }

    private boolean refundTo(Session s, WeaponKind k, int old, int keep) {
        NBTTagCompound n = data(s.gun);
        if ((k == WeaponKind.QLZ04 || k == WeaponKind.SINGULARITY) && !readablePayments(n)) return false;
        int paid = n.getInteger("paidMagazine");
        if (paid > keep && (k == WeaponKind.QLZ04 || k == WeaponKind.SINGULARITY)) {
            NBTTagList payments = magazinePayments(n);
            while (paid > keep && payments.tagCount() > 0) {
                NBTTagCompound payment = payments.getCompoundTagAt(0);
                int receipt = payment.getInteger("paid");
                int amount = Math.min(receipt, paid - keep), restored = 0;
                if (k == WeaponKind.SINGULARITY) {
                    ItemStack returned = (old == 1
                        ? com.miaokatze.gtsr.common.api.enums.GTSRItemList.CriticalSteamEntangledSingularity
                        : com.miaokatze.gtsr.common.api.enums.GTSRItemList.SteamEntangledSingularity).get(amount);
                    if (payment.hasKey("tag", 10)) returned.setTagCompound(
                        (NBTTagCompound) payment.getCompoundTag("tag")
                            .copy());
                    restored = returnAmmo(s.player, returned);
                } else {
                    ItemStack target = findPack(s.player.inventory.mainInventory, k, old, payment.getString("id"));
                    // A missing mimic is still a valuable regenerating vessel elsewhere. Keep its
                    // rounds loaded and reject this switch; never reconstruct a second vessel.
                    if (old == 1 && target == null) return false;
                    if (target != null) {
                        restored = Math.min(amount, Math.max(0, target.getItemDamage()));
                        target.setItemDamage(target.getItemDamage() - restored);
                        // Regeneration has already replaced any capacity the receipt can no longer fit.
                        if (old == 1) restored = amount;
                    }
                    if (restored < amount) {
                        ItemStack returned = new ItemStack(PortableWeapons.ammo[k.id]);
                        if (payment.hasKey("tag", 10)) returned.setTagCompound(
                            (NBTTagCompound) payment.getCompoundTag("tag")
                                .copy());
                        // A detached ordinary package has no independent empty-container value.
                        // Preserve custom tags, but do not clone a live package's routing identity.
                        data(returned).removeTag("id");
                        returned.setItemDamage(k.capacity - (amount - restored));
                        if (returnAmmo(s.player, returned) == 1) restored = amount;
                    }
                }
                paid -= restored;
                n.setInteger("paidMagazine", paid);
                n.setInteger("magazine", n.getInteger("magazine") - restored);
                payment.setInteger("paid", receipt - restored);
                if (restored == receipt) payments.removeTag(0);
                s.player.inventory.markDirty();
                if (restored < amount) return false;
            }
            if (paid > keep) return false;
        }
        n.setInteger("magazine", keep);
        if (keep > 0) return true;
        n.setInteger("paidMagazine", 0);
        n.removeTag("magazinePayments");
        n.setString("loadedPack", "");
        return true;
    }

    /** Return the quantity actually delivered, not the inventory API's possibly partial boolean. */
    private static int returnAmmo(EntityPlayerMP player, ItemStack returned) {
        int count = returned.stackSize;
        player.inventory.addItemStackToInventory(returned);
        if (returned.stackSize > 0) {
            // Native entityDropItem returns an entity even when World rejects its admission.
            EntityItem drop = player.entityDropItem(returned, 0);
            if (drop != null && (player.worldObj.loadedEntityList.contains(drop)
                || player.captureDrops && player.capturedDrops.contains(drop))) return count;
        }
        return count - returned.stackSize;
    }

    enum Reload {
        MANUAL,
        AUTOMATIC,
        CHANGE_AMMO,
        CHANGE_FEED
    }

    void startReload(Session s, Reload action) {
        if (s.reload > 0) return;
        WeaponKind k = PortableWeapons.kind(s.gun);
        if (k == null || k == WeaponKind.CONTAINMENT || k == WeaponKind.SINGULARITY) return;
        NBTTagCompound n = data(s.gun);
        int type = selected(s.gun, s.player, k), mode = mode(s.gun, k);
        ItemStack[] items = s.player.inventory.mainInventory;
        boolean belt = beltFed(k);
        ItemStack active = belt ? activeBelt(s, k, type, n) : null;
        int loaded = belt ? remaining(active) : n.getInteger("magazine");
        boolean change = action == Reload.CHANGE_AMMO;
        if (belt && !change && loaded == k.capacity) return;
        String linked = active == null || change ? "" : n.getString("loadedPack");
        if (change) type = 1 - type;
        ItemStack a = firstReserve(items, k, type, linked);
        // Only a deliberate reload may draw from another ammunition type.
        if (a == null && belt && loaded == 0 && action == Reload.MANUAL) {
            type = 1 - type;
            a = firstReserve(items, k, type, "");
        }
        if (a == null) return;
        int duration = WeaponReload.duration(k, mode, loaded, remaining(a));
        if (duration == 0) return;
        if (belt && findPack(items, k, type, packId(a)) == null) {
            // No known original after a save/restore. A reload can identify a new source without crediting any rounds.
            if (action == Reload.AUTOMATIC) return;
            if (active == null && samePack(a, n.getString("loadedPack"))) n.removeTag("loadedPack");
            data(a).removeTag("id");
            s.player.inventory.markDirty();
        }
        s.reloadPack = new ReloadSource(k, a);
        s.reloadType = type;
        s.swappingFeed = action == Reload.CHANGE_FEED;
        s.reload = s.reloadDuration = duration;
    }

    /** Seat the whole feed at one contact. Holding fire never shortens the closing motion. */
    void advanceReload(Session s, WeaponKind k) {
        int elapsed = s.reloadDuration - --s.reload;
        if (s.reload == 0) {
            s.reloadPack = null;
            s.swappingFeed = false;
            return;
        }
        if (s.reloadPack == null || elapsed != WeaponReload.seat(k, s.reloadDuration)) return;
        int type = s.reloadType;
        ItemStack a = s.reloadPack.resolve(s.player.inventory.mainInventory, k, type);
        s.reloadPack = null;
        if (remaining(a) <= 0) return;
        NBTTagCompound n = data(s.gun);
        if (k == WeaponKind.QLZ04) {
            int economy = FirearmEnchantments.level(s.gun, FirearmEnchantments.economy);
            if (!loadMagazine(n, k, a, economy, s.player.getRNG())) return;
            removeEmpty(s.player, a, k);
        } else {
            // Commit the type and the link together. An interrupted change leaves the previous belt usable.
            data(a).setBoolean("chain", true);
            n.setInteger("ammoType", type);
            n.setString("loadedPack", packId(a));
            s.activeBelt = a;
        }
        n.setInteger("loadedType", type);
        // Switching away after seating may stop the pose, never skip the latch or action.
        n.setLong("feedReady", s.player.worldObj.getTotalWorldTime() + s.reload);
        s.player.inventory.markDirty();
        s.player.inventoryContainer.detectAndSendChanges();
    }

    static boolean loadMagazine(NBTTagCompound n, WeaponKind k, ItemStack source, int economy, Random random) {
        if (!readablePayments(n)) return false;
        Magazine chamber = magazine(k, WeaponMode.mode(k, n.getInteger("mode")), n);
        int accepted = chamber.load(units(source, k));
        if (accepted == 0) return false;
        int cost = k == WeaponKind.QLZ04 ? paidUnits(accepted, economy, random) : accepted;
        if (k == WeaponKind.SINGULARITY) source.stackSize -= cost;
        else if (!debit(source, cost)) return false;
        rememberPayment(n, source, k, cost);
        n.setInteger("paidMagazine", n.getInteger("paidMagazine") + cost);
        n.setInteger("magazine", chamber.total());
        return true;
    }

    private void update(Session s) {
        WeaponKind k = PortableWeapons.kind(s.gun);
        if (k == null) return;
        if (s.remoteTicks > 0 && --s.remoteTicks == 40) {
            if (s.remoteProjectile != null && !s.remoteProjectile.isDead
                && s.remoteProjectile.worldObj == s.player.worldObj
                && s.player.worldObj.loadedEntityList.contains(s.remoteProjectile)) {
                s.remoteProjectile.detonate();
                effect(s, 4);
            }
            s.remoteProjectile = null;
        }
        if (s.reload > 0) {
            cancelCharge(s);
            advanceReload(s, k);
            s.spin = Math.max(0, s.spin - 8);
            return;
        }
        if (k == WeaponKind.SINGULARITY
            && (s.remoteTicks > 0 || (s.remoteProjectile != null && !s.remoteProjectile.isDead))) return;
        NBTTagCompound n = data(s.gun);
        if (n.getLong("feedReady") > s.player.worldObj.getTotalWorldTime()) return;
        long deadline = n.getLong("nextShot");
        if (s.cadence == null || s.cadence.nextShot() != deadline) s.cadence = new ShotClock(deadline);
        int mode = mode(s.gun, k);
        if (k == WeaponKind.CONTAINMENT) {
            containment(s, n, mode);
            return;
        }
        if (k == WeaponKind.SINGULARITY) {
            singularity(s, n, mode);
            return;
        }
        boolean heatBlocks = (k == WeaponKind.T20 || k == WeaponKind.LM12 && mode == WeaponMode.STANDARD)
            && n.getBoolean("hot");
        if (!s.trigger.wantsShot() || heatBlocks) {
            s.spin = Math.max(0, s.spin - 8);
            return;
        }
        boolean chambered = k == WeaponKind.QLZ04;
        ItemStack a = chambered ? null : activeBelt(s, k, selected(s.gun, s.player, k), n);
        if (chambered ? n.getInteger("magazine") <= 0 : remaining(a) <= 0) {
            // A held trigger cannot keep an empty motor running, even if there is no spare belt.
            s.spin = Math.max(0, s.spin - 8);
            startReload(s, Reload.AUTOMATIC);
            return;
        }
        if (k == WeaponKind.LM12) {
            int limit = WeaponMode.lm12SpinLimit(mode);
            s.spin = Math.min(limit, s.spin + WeaponMode.SPIN_STEP);
            if (s.spin < WeaponMode.lm12SpinStart(mode)) return;
        }
        if (!s.cadence.ready(s.player.worldObj.getTotalWorldTime())) return;
        int oldMagazine = n.getInteger("magazine"), oldDamage = a == null ? 0 : a.getItemDamage();
        if (chambered) {
            Magazine chamber = magazine(k, mode, n);
            if (!readablePayments(n) || !chamber.fire(Magazine.Bolt.OPEN)) return;
            n.setInteger("magazine", chamber.total());
        } else {
            int economy = FirearmEnchantments.level(s.gun, FirearmEnchantments.economy);
            if (!debit(a, paidUnits(1, economy, s.player.getRNG()))) return;
        }
        EntityWeaponProjectile projectile = new EntityWeaponProjectile(
            s.player.worldObj,
            s.player,
            k,
            WeaponEnchantments.damage(k, mode, s.gun),
            WeaponEnchantments.penetration(k, s.gun),
            FirearmEnchantments.fireSeconds(s.gun) / 5);
        projectile.freezeEnchantments(s.gun);
        projectile.setMode(mode);
        projectile.setCritical(n.getInteger("loadedType") == 1);
        if (!s.player.worldObj.spawnEntityInWorld(projectile)) {
            if (chambered) n.setInteger("magazine", oldMagazine);
            else a.setItemDamage(oldDamage);
            cancelCharge(s);
            projectile.setDead();
            return;
        }
        if (chambered) consumeReceipt(n);
        else removeEmpty(s.player, a, k);
        recordShot(s, k, n, mode, null);
    }

    private static void consumeReceipt(NBTTagCompound n) {
        if (n.getInteger("paidMagazine") <= 0) return;
        spendPayment(n);
        n.setInteger("paidMagazine", n.getInteger("paidMagazine") - 1);
    }

    /** Raise on equip. No mechanical reload or inventory reservation, including during an unstable draw. */
    private void singularity(Session s, NBTTagCompound n, int mode) {
        WeaponKind kind = WeaponKind.SINGULARITY;
        boolean chambered = n.getInteger("magazine") == 1;
        int type = chambered ? n.getInteger("loadedType") : selected(s.gun, s.player, kind);
        ItemStack round = chambered ? null : firstReserve(s.player.inventory.mainInventory, kind, type, "");
        if (!readablePayments(n) || !chambered && round == null) {
            s.drawTicks = 0;
            cancelCharge(s);
            return;
        }
        s.drawTicks = Math.min(WeaponMode.DRAW_TICKS, s.drawTicks + 1);
        if (s.chargeBlocked) return;
        if (mode == WeaponMode.ALTERNATE) {
            if (s.trigger.held()) {
                s.charging = true;
                s.chargeTicks = Math.min(WeaponMode.UNSTABLE_TICKS, s.chargeTicks + 1);
                return;
            }
            if (!s.releaseShot) return;
        } else if (!s.trigger.wantsShot() || s.drawTicks < WeaponMode.DRAW_TICKS) return;
        cancelCharge(s);
        if (!s.cadence.ready(s.player.worldObj.getTotalWorldTime())) return;
        EntityWeaponProjectile projectile = new EntityWeaponProjectile(s.player.worldObj, s.player, kind, 0, 0, 0);
        projectile.freezeEnchantments(s.gun);
        projectile.setMode(mode);
        projectile.setCritical(type == 1);
        if (!s.player.worldObj.spawnEntityInWorld(projectile)) {
            projectile.setDead();
            return;
        }
        // Existing worlds may have one already-paid (or economy) round. It has priority over loose cores.
        if (chambered) {
            n.setInteger("magazine", 0);
            consumeReceipt(n);
        } else {
            round.stackSize--;
            removeEmpty(s.player, round, kind);
            s.player.inventory.markDirty();
        }
        n.setInteger("loadedType", type);
        s.remoteProjectile = projectile;
        s.drawTicks = 0;
        recordShot(s, kind, n, mode, null);
    }

    private void containment(Session s, NBTTagCompound n, int mode) {
        if (!s.trigger.wantsShot()) {
            s.chargeTicks = 0;
            return;
        }
        boolean beam = mode == WeaponMode.ALTERNATE;
        long now = s.player.worldObj.getTotalWorldTime();
        if (!s.cadence.ready(now)) {
            if (beam && s.chargeTicks > 0) s.chargeTicks++;
            return;
        }
        ItemStack round = beam && beamRemaining(s.gun, now) > 0 ? null
            : firstReserve(s.player.inventory.mainInventory, WeaponKind.CONTAINMENT, 0, "");
        EntityContainmentField.Shot shot = fireContainment(s.player, s.gun, mode, round);
        if (shot == null) {
            s.chargeTicks = 0;
            return;
        }
        if (round != null) {
            s.spentCell = n.hasKey("lastShot", 4);
            removeEmpty(s.player, round, WeaponKind.CONTAINMENT);
            s.player.inventory.markDirty();
        }
        s.chargeTicks = beam ? s.chargeTicks + 1 : 0;
        recordShot(s, WeaponKind.CONTAINMENT, n, mode, shot);
    }

    /** Reserve one real round at the first pulse of each six-second window, or for each field. */
    static EntityContainmentField.Shot fireContainment(EntityPlayer player, ItemStack gun, int mode, ItemStack round) {
        boolean beam = mode == WeaponMode.ALTERNATE;
        long now = player.worldObj.getTotalWorldTime();
        boolean buy = !beam || beamRemaining(gun, now) == 0;
        if (buy && (PortableWeapons.ammoKind(round) != WeaponKind.CONTAINMENT || !debit(round, 1))) return null;
        EntityContainmentField.Shot shot = EntityContainmentField.fire(player, gun, mode);
        if (buy) {
            if (shot == null) round.stackSize++;
            else if (beam) data(gun).setLong("beamStart", now);
        }
        return shot;
    }

    private static void recordShot(Session s, WeaponKind k, NBTTagCompound n, int mode,
        EntityContainmentField.Shot shot) {
        s.player.getEntityData()
            .setLong("gtsr.lastWeaponShot", s.player.worldObj.getTotalWorldTime());
        s.serial = s.player.getEntityData()
            .getInteger("gtsr.weaponShotSerial") + 1;
        s.player.getEntityData()
            .setInteger("gtsr.weaponShotSerial", s.serial);
        effect(s, 0, shot);
        // A fully charged 1017 round is released after the physical trigger has gone up.
        if (s.trigger.wantsShot()) s.trigger.paid();
        int interval = k == WeaponKind.LM12 ? WeaponMode.lm12Interval(s.spin, mode) : WeaponMode.interval(k, mode);
        long now = s.player.worldObj.getTotalWorldTime();
        s.cadence.advance(now, interval);
        n.setLong("nextShot", (long) s.cadence.nextShot());
        n.setLong("lastShot", now);
        n.setInteger("shotInterval", interval);
        if (k == WeaponKind.LM12 || k == WeaponKind.T20) {
            float heat = Math.min(1, n.getFloat("heat") + (k == WeaponKind.LM12 ? .00625f : .04f));
            n.setFloat("heat", heat);
            if (heat >= 1 && !(k == WeaponKind.LM12 && mode == WeaponMode.ALTERNATE)) n.setBoolean("hot", true);
        }
        s.player.inventoryContainer.detectAndSendChanges();
    }

    private static void effect(Session s, int type) {
        effect(s, type, null);
    }

    private static void effect(Session s, int type, EntityContainmentField.Shot shot) {
        Effect e = new Effect();
        e.entityId = s.player.getEntityId();
        e.kind = PortableWeapons.kind(s.gun).id;
        e.type = type;
        e.mode = mode(s.gun, PortableWeapons.kind(s.gun));
        e.ammoType = type == 3 || type == 4 ? s.remoteAmmoType : data(s.gun).getInteger("loadedType");
        Vec3 muzzle = shot == null ? WeaponPose.muzzle(s.player, PortableWeapons.kind(s.gun)) : shot.muzzle;
        Vec3 eject = shot == null ? WeaponPose.eject(s.player, PortableWeapons.kind(s.gun)) : shot.end;
        e.x = muzzle.xCoord;
        e.y = muzzle.yCoord;
        e.z = muzzle.zCoord;
        e.ejectX = eject.xCoord;
        e.ejectY = eject.yCoord;
        e.ejectZ = eject.zCoord;
        e.yaw = s.player.rotationYaw;
        e.pitch = s.player.rotationPitch;
        e.shotSerial = s.serial;
        WeaponNetwork.effect(s.player.worldObj, e);
    }

    // A blast or a beam can damage several targets in one tick. Acknowledge it once on the next receipt.
    void confirmHit(EntityPlayerMP shooter, WeaponKind kind) {
        Session s = sessions.get(shooter.getUniqueID());
        if (s != null && s.player == shooter && s.gun == shooter.getHeldItem() && PortableWeapons.kind(s.gun) == kind)
            s.hit = true;
    }

    private static void sendState(Session s) {
        WeaponKind k = PortableWeapons.kind(s.gun);
        if (k == null) return;
        Snapshot snap = new Snapshot();
        NBTTagCompound n = data(s.gun);
        snap.entityId = s.player.getEntityId();
        snap.kind = k.id;
        snap.reloadTicks = s.reload;
        snap.reloadDuration = s.reload > 0 ? s.reloadDuration : k.reloadTicks;
        snap.swappingFeed = s.reload > 0 && s.swappingFeed;
        snap.drawTicks = s.drawTicks;
        snap.shotSerial = s.serial;
        long now = s.player.worldObj.getTotalWorldTime();
        snap.mode = mode(s.gun, k);
        snap.chargeTicks = k == WeaponKind.LM12 ? s.spin : s.chargeTicks;
        if (k == WeaponKind.LM12) snap.chargeDuration = WeaponMode.lm12SpinLimit(snap.mode);
        if (k == WeaponKind.SINGULARITY) {
            if (snap.mode == WeaponMode.ALTERNATE) snap.chargeDuration = WeaponMode.UNSTABLE_TICKS;
            else {
                snap.chargeDuration = WeaponMode.DRAW_TICKS;
                snap.chargeTicks = s.drawTicks;
            }
        }
        int maximumInterval = k == WeaponKind.LM12 ? 16 : k.interval;
        snap.shotInterval = n.hasKey("shotInterval")
            ? Math.max(1, Math.min(maximumInterval, n.getInteger("shotInterval")))
            : k == WeaponKind.LM12 ? (snap.mode == WeaponMode.ALTERNATE ? 16 : 8) : WeaponMode.interval(k, snap.mode);
        snap.shotCooldown = (int) Math.max(0, Math.min(snap.shotInterval, n.getLong("nextShot") - now));
        snap.shotAge = n.hasKey("lastShot") ? (int) Math.max(0, Math.min(1000000, now - n.getLong("lastShot")))
            : 1000000;
        snap.heat = n.getFloat("heat");
        snap.overheated = (k == WeaponKind.T20 || k == WeaponKind.LM12 && snap.mode == WeaponMode.STANDARD)
            && n.getBoolean("hot");
        snap.spin = k == WeaponKind.LM12 ? (float) s.spin / snap.chargeDuration : 0;
        snap.focusing = s.focusing;
        snap.ammoType = selected(s.gun, s.player, k);
        snap.remoteAmmoType = s.remoteProjectile != null ? (s.remoteProjectile.critical() ? 1 : 0)
            : s.remoteTicks > 0 ? s.remoteAmmoType : snap.ammoType;
        snap.hit = s.hit;
        s.hit = false;
        snap.inFlight = s.remoteProjectile != null && !s.remoteProjectile.isDead && s.remoteTicks == 0;
        snap.remoteTicks = s.remoteTicks;
        if (k == WeaponKind.CONTAINMENT) {
            snap.beamTicks = beamRemaining(s.gun, now);
            snap.spentCell = s.spentCell
                && (snap.shotInterval == WeaponMode.interval(k, WeaponMode.ALTERNATE) ? BEAM_TICKS - snap.beamTicks
                    : snap.shotAge) < 16;
        }
        inventoryState(snap, s, k, n);
        boolean hint = snap.alternateAmmo && snap.reserve > 0;
        if (hint != n.getBoolean("switchHint")) {
            if (hint) s.player
                .addChatMessage(new net.minecraft.util.ChatComponentTranslation("gtsr.weapon.ammo.switch_hint"));
            n.setBoolean("switchHint", hint);
        }
        WeaponNetwork.state(s.player, snap);
    }

    static void inventoryState(Snapshot snap, Session s, WeaponKind k, NBTTagCompound n) {
        if (k == WeaponKind.QLZ04 || k == WeaponKind.SINGULARITY) snap.magazine = magazine(k, snap.mode, n).total();
        boolean belt = beltFed(k);
        if (belt) snap.magazine = remaining(activeBelt(s, k, snap.ammoType, n));
        for (ItemStack ammo : s.player.inventory.mainInventory) {
            if (matches(ammo, k, snap.ammoType)) {
                snap.reserve += units(ammo, k);
            } else if (k != WeaponKind.CONTAINMENT && (belt || !snap.alternateAmmo)
                && matches(ammo, k, 1 - snap.ammoType)) {
                    int count = units(ammo, k);
                    if (count > 0) snap.alternateAmmo = true;
                    if (belt) snap.alternateReserve += count;
                }
        }
    }
}
