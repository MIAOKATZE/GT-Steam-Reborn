// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.StatCollector;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponController;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.miaokatzecore.client.firearm.FirearmHud;

/** Projects the server receipt and portable weapon controls onto Core's shared HUD. */
final class WeaponHud {

    private static final int WHITE = 0xfffbed, ORANGE = 0xffad39, RED = 0xff5549, BLUE = 0x77ccff;
    private WeaponKind held;
    private Snapshot previous;
    private FirearmHud hud;
    private String reload, reloadKey;
    private final FirearmHud.Warning warning = new FirearmHud.Warning();
    private Alert alert = Alert.NONE;
    private long hitTick = -100;

    enum Alert {
        NONE,
        LOW,
        EMPTY,
        LOAD,
        HOT,
        BEAM
    }

    void clear() {
        held = null;
        previous = null;
        hitTick = -100;
        alert = Alert.NONE;
        warning.clear();
    }

    static String modeName(WeaponKind kind, int mode) {
        if (kind == WeaponKind.CONTAINMENT) return mode == 0 ? "field" : "beam";
        if (mode == WeaponMode.STANDARD) return "standard";
        return switch (kind) {
            case LM12 -> "suppression";
            case T20 -> "airburst";
            case QLZ04 -> mode == WeaponMode.DRUM ? "drum" : "shotgun";
            case SINGULARITY -> "unstable";
            default -> throw new IllegalArgumentException();
        };
    }

    static String ammoName(WeaponKind kind, int type) {
        if (kind == WeaponKind.CONTAINMENT) return "containment";
        if (kind == WeaponKind.SINGULARITY) return type == 1 ? "critical" : "singularity";
        return type == 1 ? "mimic" : "portable";
    }

    static int spare(WeaponKind kind, Snapshot state) {
        // The active belt is still in the inventory. A chambered grenade or singularity has already been debited.
        return kind == WeaponKind.LM12 || kind == WeaponKind.T20 ? Math.max(0, state.reserve - state.magazine)
            : state.reserve;
    }

    static Alert alert(WeaponKind kind, Snapshot state) {
        if (state.overheated) return Alert.HOT;
        if (kind == WeaponKind.CONTAINMENT) {
            if (state.mode == WeaponMode.ALTERNATE && state.beamTicks > 0)
                return state.beamTicks <= 20 ? Alert.BEAM : Alert.NONE;
            return state.reserve == 0 ? Alert.EMPTY : state.reserve == 1 ? Alert.LOW : Alert.NONE;
        }
        if (state.reloadTicks > 0 || state.inFlight || state.remoteTicks > 0) return Alert.NONE;
        if (state.magazine == 0) return state.reserve > 0 ? Alert.LOAD : Alert.EMPTY;
        return state.magazine <= WeaponMode.capacity(kind, state.mode) / 5 ? Alert.LOW : Alert.NONE;
    }

    static int rpm(WeaponKind kind, Snapshot state) {
        if (kind == WeaponKind.CONTAINMENT || kind == WeaponKind.SINGULARITY) return 0;
        // shotInterval describes the previous round, even after switching mode or spinning down.
        int interval = kind == WeaponKind.LM12
            ? WeaponMode
                .lm12Interval(Math.max(state.mode == WeaponMode.ALTERNATE ? 20 : 40, state.chargeTicks), state.mode)
            : WeaponMode.interval(kind, state.mode);
        return Math.round(1200f / interval);
    }

    private static String label(String key) {
        return StatCollector.translateToLocal("gtsr.weapon." + key);
    }

    private static String hint(String key) {
        return key.isEmpty() ? "" : "[" + key + "] ";
    }

    void update(EntityPlayer player, WeaponKind kind, Snapshot state, long tick) {
        if (state == null || state.kind != kind.id
            || state.magazine < 0
            || state.reserve < 0
            || state.mode != WeaponMode.mode(kind, state.mode)) {
            clear();
            return;
        }
        if (held != kind) clear();
        if (state.hit && state != previous) hitTick = tick;
        Alert next = alert(kind, state);
        if (next != alert) {
            alert = next;
            warning.clear();
            if (alert != Alert.NONE) warning.update(tick, 0, 0);
        }
        Snapshot old = previous;
        previous = state;
        int rate = rpm(kind, state);
        if (old != null && old.mode == state.mode
            && old.ammoType == state.ammoType
            && old.magazine == state.magazine
            && old.reserve == state.reserve
            && rpm(kind, old) == rate) return;
        held = kind;
        boolean direct = kind == WeaponKind.CONTAINMENT;
        String mode = hint(WeaponKeys.current.modeLabel()) + label("mode." + modeName(kind, state.mode));
        String ammo = (direct ? "" : hint(WeaponKeys.current.ammoLabel()))
            + label("ammo." + ammoName(kind, state.ammoType));
        int capacity = WeaponMode.capacity(kind, state.mode);
        int spare = spare(kind, state);
        reloadKey = WeaponKeys.current.reloadLabel();
        reload = !direct && spare > 0 && state.magazine == 0 && !reloadKey.isEmpty() ? hint(reloadKey) + label("reload")
            : "";
        String speed = rate == 0 ? "" : rate + " RPM";
        hud = new FirearmHud(
            player.getHeldItem()
                .getDisplayName(),
            mode,
            ammo,
            speed,
            label("stock"),
            capacity,
            state.magazine,
            spare,
            direct);
    }

    void center(int x, int y, Snapshot state, float focus, float age, long tick, float partial) {
        if (state == null || state.reloadTicks <= 0) FirearmHud.crosshair(x, y, focus, age);
        if (held == null || state != previous) return;
        FirearmHud.hit(x, y, tick - hitTick + partial, 1);
        float active = warning.age(tick, partial);
        if (active >= FirearmHud.Warning.DURATION) return;
        String text = switch (alert) {
            case HOT -> label("overheated");
            case BEAM -> label("beam_end");
            case LOW -> label("low");
            case EMPTY -> StatCollector.translateToLocal("miaokatzecore.firearm.empty");
            case LOAD -> label("reload");
            default -> "";
        };
        FirearmHud.alert(
            x,
            y,
            FirearmHud.gap(focus, age),
            active,
            text,
            alert == Alert.LOAD ? reloadKey : "",
            alert == Alert.LOW || alert == Alert.LOAD ? ORANGE : RED);
    }

    void draw(Minecraft mc, int width, int height, Snapshot state, float elapsed, float partial) {
        if (held == null || held.id != state.kind) return;
        hud.draw(mc, width, height, state.overheated);
        if (state.reloadTicks > 0) {
            hud.reload(label("reloading"), PortableWeaponClient.reloadProgress(mc.thePlayer, partial));
        } else if (!reload.isEmpty() && !state.inFlight && state.remoteTicks == 0) hud.hint(reload);
        if (held == WeaponKind.SINGULARITY) {
            if (state.inFlight) hud.hint(label("detonate"));
            else if (state.remoteTicks - elapsed > 40) hud.hint(label("fuse"));
        }
        if (held == WeaponKind.T20 || held == WeaponKind.LM12 && state.mode == WeaponMode.STANDARD) {
            hud.heat(label(state.overheated ? "overheated" : "heat"), state.heat, state.overheated);
        }
        if (state.chargeDuration > 0) {
            boolean spin = held == WeaponKind.LM12;
            float progress = spin ? state.spin : PortableWeaponClient.chargeProgress(mc.thePlayer, partial);
            if (progress > 0) hud.charge(label(spin ? "spin" : "charge"), progress);
        } else if (held == WeaponKind.CONTAINMENT && state.mode == WeaponMode.ALTERNATE && state.beamTicks > elapsed) {
            int tenths = (int) Math.ceil((state.beamTicks - elapsed) / 2);
            String beam = StatCollector
                .translateToLocalFormatted("gtsr.weapon.beam_left", tenths / 10 + "." + tenths % 10);
            hud.detail(beam, WHITE);
            hud.bar(0, (state.beamTicks - elapsed) / WeaponController.BEAM_TICKS, BLUE);
        }
        if (state.shotCooldown > elapsed && state.reloadTicks <= 0)
            hud.cooldown(1 - (state.shotCooldown - elapsed) / Math.max(1, state.shotInterval));
    }
}
