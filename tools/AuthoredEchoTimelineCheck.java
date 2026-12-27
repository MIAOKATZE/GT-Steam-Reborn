package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.lang.reflect.Field;

import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.Entity;

/** Offline production predicates/profile loader, not a running Forge server. */
public final class AuthoredEchoTimelineCheck {
    static final class WatchedEcho extends EntityOldEcho {
        private WatchedEcho() { super(null); }
        @Override public void func_145781_i(int index) { }
    }
    static void check(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
    public static void main(String[] args) throws Exception {
        Field uf = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); uf.setAccessible(true);
        sun.misc.Unsafe u = (sun.misc.Unsafe) uf.get(null);
        EntityOldEcho owner = (EntityOldEcho) u.allocateInstance(WatchedEcho.class);
        DataWatcher watcher = new DataWatcher(owner);
        watcher.addObject(25, EchoKind.DR19.ordinal()); watcher.addObject(23, -1);
        Field dw = Entity.class.getDeclaredField("dataWatcher"); dw.setAccessible(true); dw.set(owner, watcher);
        owner.setNodeIndex(314159); check(owner.getPlatformId() == 314159, "large node index");
        AuthoredEchoAbilities abilities = new AuthoredEchoAbilities(owner);
        int profiles=0, timelineEvents=0;
        for (EchoKind kind : EchoKind.values()) {
            if (kind.isRetired()) continue;
            JsonObject p=AuthoredEchoAbilities.profile(kind);
            check(kind.isMinor() == (p != null), "profile routing " + kind);
            if(p==null)continue; profiles++;
            watcher.updateObject(25,kind.ordinal());
            int index=0;
            for(JsonElement element:p.getAsJsonArray("skills")) {
                JsonObject s=element.getAsJsonObject(); index++;
                check(abilities.clip(index).equals(s.get("clip").getAsString()),"skill clip " + kind);
                check(abilities.duration(index)>0 && abilities.range(index)>0,"duration/range " + kind);
                for(JsonElement event:s.getAsJsonArray("events")) {
                    int tick=event.getAsJsonObject().get("at").getAsInt();
                    check(tick>=0 && tick<abilities.duration(index),"event inside cast " + kind); timelineEvents++;
                }
            }
        }
        check(profiles==21,"11 ordinary and 10 elite profiles");
        System.out.println("PASS: " + profiles + " active profiles, " + timelineEvents + " timed events, large node");
    }
}
