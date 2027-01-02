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
    private static final int TACTICAL = 2;
    private WeaponKind held;
    private Snapshot previous;
    private FirearmHud hud;
    private String mode, ammo, reload;
    private final FirearmHud.Warning warning = new FirearmHud.Warning();
    private Alert alert = Alert.NONE;
    private long hitTick = -100;

    enum Alert {
        NONE,
        LOW,
        EMPTY,
        LOAD,
        RESERVE,
        NO_RESERVE,
        HOT,
        BEAM
    }

    void clear() {
        held = null;
        previous = null;
        hud = null;
        hitTick = -100;
        alert = Alert.NONE;
        warning.clear();
    }

    static String modeName(WeaponKind kind, int mode) {
        if (kind == WeaponKind.CONTAINMENT) return mode == 0 ? "field" : "beam";
        if (mode == WeaponMode.STANDARD) return kind == WeaponKind.QLZ04 ? "quick" : "standard";
        return switch (kind) {
            case LM12 -> "suppression";
            case T20 -> "airburst";
            case QLZ04 -> mode == WeaponMode.DRUM ? "drum" : "shotgun";
            case SINGULARITY -> "unstable";
            default -> throw new IllegalArgumentException();
        };
    }

    static String modeLabel(WeaponKind kind, int mode) {
        return label("mode." + modeName(kind, mode));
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

    private static boolean otherBelt(WeaponKind kind, Snapshot state) {
        return (kind == WeaponKind.LM12 || kind == WeaponKind.T20) && state.alternateAmmo;
    }

    static Alert alert(WeaponKind kind, Snapshot state) {
        if (state.overheated) return Alert.HOT;
        if (kind == WeaponKind.CONTAINMENT) {
            if (state.mode == WeaponMode.ALTERNATE && state.beamTicks > 0)
                return state.beamTicks <= 20 ? Alert.BEAM : Alert.NONE;
            return state.reserve == 0 ? Alert.EMPTY : state.reserve == 1 ? Alert.LOW : Alert.NONE;
        }
        if (state.reloadTicks > 0 || state.inFlight || state.remoteTicks > 0) return Alert.NONE;
        if (kind == WeaponKind.SINGULARITY) {
            int cores = state.magazine + state.reserve;
            return cores == 0 ? Alert.EMPTY : cores == 1 ? Alert.LOW : Alert.NONE;
        }
        if (state.magazine == 0) return state.reserve > 0 || otherBelt(kind, state) ? Alert.LOAD : Alert.EMPTY;
        int capacity = WeaponMode.capacity(kind, state.mode);
        if (state.magazine <= capacity / 5) return Alert.LOW;
        int spare = spare(kind, state);
        if (spare == 0 && otherBelt(kind, state)) return Alert.NONE;
        return spare == 0 ? Alert.NO_RESERVE : spare <= capacity ? Alert.RESERVE : Alert.NONE;
    }

    static int rpm(WeaponKind kind, Snapshot state) {
        if (kind == WeaponKind.CONTAINMENT || kind == WeaponKind.SINGULARITY) return 0;
        // shotInterval describes the previous round, even after switching mode or spinning down.
        int interval = kind == WeaponKind.LM12 ? WeaponMode.lm12Interval(state.chargeTicks, state.mode)
            : WeaponMode.interval(kind, state.mode);
        return Math.round(1200f / interval);
    }

    private static String label(String key) {
        return StatCollector.translateToLocal("gtsr.weapon." + key);
    }

    static String hint(String key) {
        return key.isEmpty() ? "" : "[" + key + "] ";
    }

    static boolean showReload(WeaponKind kind, Snapshot state) {
        return kind != WeaponKind.CONTAINMENT && kind != WeaponKind.SINGULARITY
            && state.reloadTicks == 0
            && !state.inFlight
            && state.remoteTicks == 0
            && state.magazine <= WeaponMode.capacity(kind, state.mode) / 5
            && (spare(kind, state) > 0 || state.magazine == 0 && otherBelt(kind, state));
    }

    static boolean sameReadout(WeaponKind kind, Snapshot old, Snapshot state) {
        return old != null && old.mode == state.mode
            && old.ammoType == state.ammoType
            && old.alternateAmmo == state.alternateAmmo
            && old.alternateReserve == state.alternateReserve
            && old.magazine == state.magazine
            && old.reserve == state.reserve
            && rpm(kind, old) == rpm(kind, state);
    }

    static boolean readable(WeaponKind kind, Snapshot state) {
        if (state == null || state.kind != kind.id || state.mode != WeaponMode.mode(kind, state.mode)) return false;
        // A legacy box can still hold paid rounds when its original mimic pack is missing.
        int limit = kind == WeaponKind.QLZ04 && state.mode != WeaponMode.DRUM ? WeaponMode.LEGACY_QLZ_CAPACITY
            : WeaponMode.capacity(kind, state.mode);
        return state.magazine >= 0 && state.magazine <= limit
            && state.reserve >= 0
            && (state.ammoType == 0 || state.ammoType == 1);
    }

    void update(EntityPlayer player, WeaponKind kind, Snapshot state, long tick) {
        if (!readable(kind, state)) {
            clear();
            return;
        }
        if (held != kind || previous.mode != state.mode || previous.ammoType != state.ammoType) clear();
        if (state == previous) return;
        if (state.hit) hitTick = tick;
        Alert next = alert(kind, state);
        if (next != alert) {
            alert = next;
            warning.clear();
            if (alert != Alert.NONE) warning.update(tick, 0, 0);
        }
        Snapshot old = previous;
        previous = state;
        if (sameReadout(kind, old, state)) return;
        boolean direct = kind == WeaponKind.CONTAINMENT || kind == WeaponKind.SINGULARITY;
        // Opening controls or language settings clears this panel. Never scan the binding list per shot.
        if (old == null) {
            held = kind;
            mode = hint(WeaponKeys.current.modeLabel()) + modeLabel(kind, state.mode);
            String key = direct ? "" : WeaponKeys.current.reloadLabel();
            reload = key.isEmpty() ? "" : hint(key) + label("reload");
        }
        if (old == null || old.alternateAmmo != state.alternateAmmo || old.alternateReserve != state.alternateReserve) {
            String key = kind == WeaponKind.CONTAINMENT || !state.alternateAmmo ? "" : WeaponKeys.current.ammoLabel();
            ammo = label("ammo." + ammoName(kind, state.ammoType));
            if (otherBelt(kind, state) && state.alternateReserve > 0) {
                ammo += "  " + hint(key)
                    + label("ammo." + ammoName(kind, 1 - state.ammoType))
                    + " ×"
                    + state.alternateReserve;
            } else ammo = hint(key) + ammo;
        }
        int rate = rpm(kind, state);
        String speed = rate == 0 ? "" : rate + " RPM";
        hud = new FirearmHud(
            player.getHeldItem()
                .getDisplayName(),
            mode,
            ammo,
            speed,
            label("stock"),
            WeaponMode.capacity(kind, state.mode),
            state.magazine,
            kind == WeaponKind.SINGULARITY ? state.magazine + state.reserve : spare(kind, state),
            direct);
        if (!direct) hud.layout(TACTICAL, 1, null, null, null, false);
    }

    static boolean showWarning(Snapshot state, float focus) {
        return state.reloadTicks == 0 && focus < .5f;
    }

    void center(int x, int y, Snapshot state, float focus, float age, long tick, float partial) {
        // Five bare sights keep the center dot under focus. GTMD clears the warning lane halfway through ADS.
        if (state == null || state != previous || state.reloadTicks == 0) FirearmHud.crosshair(x, y, focus, age);
        if (held == null || state != previous) return;
        FirearmHud.hit(x, y, tick - hitTick + partial, 1);
        if (!showWarning(state, focus)) return;
        float active = warning.age(tick, partial);
        if (active >= FirearmHud.Warning.DURATION) return;
        String text = switch (alert) {
            case HOT -> label("overheated");
            case BEAM -> label("beam_end");
            case LOW -> label("low");
            case EMPTY -> StatCollector.translateToLocal("miaokatzecore.firearm.empty");
            case LOAD -> label("empty_magazine");
            case RESERVE -> StatCollector.translateToLocal("miaokatzecore.firearm.reserve");
            case NO_RESERVE -> StatCollector.translateToLocal("miaokatzecore.firearm.none");
            default -> "";
        };
        FirearmHud.alert(
            x,
            y,
            FirearmHud.gap(focus, age) + 4,
            active,
            text,
            "",
            alert == Alert.LOW || alert == Alert.LOAD || alert == Alert.RESERVE ? ORANGE : RED);
    }

    void draw(Minecraft mc, int width, int height, Snapshot state, float elapsed, float partial) {
        if (held == null || state != previous) return;
        hud.draw(mc, width, height, state.overheated);
        if (state.reloadTicks > 0) {
            hud.reload(label("reloading"), PortableWeaponClient.reloadProgress(mc.thePlayer, partial));
        } else if (!reload.isEmpty() && showReload(held, state)) hud.hint(reload);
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
            if (progress > 0 && (spin || state.mode == WeaponMode.ALTERNATE || progress < 1))
                hud.charge(label(spin ? "spin" : "charge"), progress);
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
