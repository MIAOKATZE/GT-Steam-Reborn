"""Exact production methods at isolated SR01/02/04/05 boundaries; not a GT/game integration test."""
from pathlib import Path
import argparse
import hashlib
import json
import re
import shutil
import subprocess
from hub_pending_output_contract import ROOT, SOURCES, method

OUT = ROOT / "build/machine-audit/resource-boundaries"
BASE = ROOT / "src/main/java/com/miaokatze/gtsr"


def methods(path, required, optional=(), constants=()):
    text = (BASE / path).read_text(encoding="utf-8")
    members = [re.search(r"private static final \w+ " + name + r"\s*=.*?;", text).group() for name in constants]
    members.extend(method(text, sig) for sig in [*required, *(s for s in optional if s in text)])
    return "\n".join(members)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--weapon-only", action="store_true", help="Run only the SR05 ammunition refund checks.")
    weapon_only = parser.parse_args().weapon_only
    out = OUT / "weapon" if weapon_only else OUT
    sources = {k: v for k, v in SOURCES.items() if k.startswith("net/minecraft/nbt/")}
    sources["net/minecraft/nbt/NBTTagCompound.java"] = sources["net/minecraft/nbt/NBTTagCompound.java"].replace(
        ' public void removeTag(',
        ' public Object getTag(String k){return data.get(k);}'
        ' public void setLong(String k,long v){data.put(k,v);} public long getLong(String k){return ((Number)data.getOrDefault(k,0L)).longValue();}'
        ' public boolean hasKey(String k,int type){Object v=data.get(k);return type==4?v instanceof Long:type==9?v instanceof NBTTagList:type==10?v instanceof NBTTagCompound:data.containsKey(k);}'
        ' public NBTTagCompound copy(){NBTTagCompound n=new NBTTagCompound();for(Map.Entry<String,Object> e:data.entrySet()){Object v=e.getValue();n.setTag(e.getKey(),v instanceof NBTTagCompound?((NBTTagCompound)v).copy():v instanceof NBTTagList?((NBTTagList)v).copy():v);}return n;}'
        ' public void removeTag(')
    sources["net/minecraft/nbt/NBTTagList.java"] = sources["net/minecraft/nbt/NBTTagList.java"].replace(
        ' public NBTTagCompound getCompoundTagAt(',
        ' public int func_150303_d(){return data.isEmpty()?0:10;}'
        ' public NBTTagCompound removeTag(int i){return data.remove(i);}'
        ' public NBTTagList copy(){NBTTagList n=new NBTTagList();for(NBTTagCompound v:data)n.appendTag(v.copy());return n;}'
        ' public NBTTagCompound getCompoundTagAt(')
    sources["net/minecraft/item/ItemStack.java"] = '''
package net.minecraft.item;
import net.minecraft.nbt.NBTTagCompound;
public class ItemStack {
 public int stackSize,id,damage;public NBTTagCompound tag;private Object item;
 public ItemStack(int id,int size,int damage){this.id=id;stackSize=size;this.damage=damage;item=id;}
 public ItemStack(Object item){this.item=item;stackSize=1;id=1;}
 public NBTTagCompound getTagCompound(){return tag;}public void setTagCompound(NBTTagCompound n){tag=n;}public boolean hasTagCompound(){return tag!=null;}
 public Object getItem(){return item;}public int getItemDamage(){return damage;}public void setItemDamage(int v){damage=v;}
 public NBTTagCompound writeToNBT(NBTTagCompound n){n.setInteger("id",id);n.setInteger("Damage",damage);n.setByte("Count",(byte)stackSize);if(tag!=null)n.setTag("tag",tag);return n;}
 public static ItemStack loadItemStackFromNBT(NBTTagCompound n){if(n.getInteger("id")<=0)return null;ItemStack s=new ItemStack(n.getInteger("id"),n.getByte("Count"),n.getInteger("Damage"));s.tag=n.hasKey("tag")?n.getCompoundTag("tag"):null;return s;}
}'''
    sources["com/miaokatze/gtsr/common/api/enums/GTSRItemList.java"] = '''
package com.miaokatze.gtsr.common.api.enums;
import net.minecraft.item.ItemStack;
public enum GTSRItemList {CriticalSteamEntangledSingularity,SteamEntangledSingularity;
 public ItemStack get(int amount){return new ItemStack(20+ordinal(),amount,0);}}'''
    paths = {
        "FoundationBoundary": "common/critical/CriticalWorldData.java",
        "MinerBoundary": "common/machine/MTESingularityMinerNode.java",
        "BucketBoundary": "common/event/AbyssalFluidConversionHandler.java",
        "WeaponBoundary": "common/weapons/WeaponController.java",
    }
    snippets = {
        "FoundationBoundary": lambda: methods(paths["FoundationBoundary"], [
            "public CriticalFoundationChunk foundation(", "public CriticalFoundationChunk findFoundation(",
            "public void discardIncompleteFoundations(",
            "public boolean acquire(String id, String owner, int x, int y, int z, int size", "public void release(String id)"],
            ["private boolean referencedByOtherRegion("]),
        "MinerBoundary": lambda: methods(paths["MinerBoundary"], [
            "public static final class MinerQueueCursor", "private void clearOreQueue(",
            "public void saveNBTData(", "public void setItemNBT(", "public void loadNBTData("],
            ["private void savePendingItems("], constants=("MINED_BLOCKS_NBT", "UNKNOWN_MINED_BLOCKS")),
        "BucketBoundary": lambda: methods(paths["BucketBoundary"], [
            "public void onFillBucket(", "private static int offset(", "private static boolean playerCanEdit("]),
        "WeaponBoundary": lambda: methods(paths["WeaponBoundary"], [
            "public static NBTTagCompound data(", "private static String packId(", "private static boolean samePack(",
            "static ItemStack findPack(", "private static void rememberPayment(", "private boolean refundMagazine(",
            "private boolean refundTo(", "private static int returnAmmo(", "private static NBTTagList magazinePayments(",
            "private static boolean readablePayments("]),
    }
    if weapon_only:
        paths = {"WeaponBoundary": paths["WeaponBoundary"]}
    for fixture in paths:
        snippet = snippets[fixture]()
        template = Path(__file__).with_name("resource-boundaries").joinpath(fixture + ".java").read_text(encoding="utf-8")
        # Keep the old caller usable for the pre-fix red run; method bodies are copied unchanged.
        discard = "discardIncompleteFoundations(id, chunks)" if "String retiringId" in snippet else "discardIncompleteFoundations(chunks)"
        sources[fixture + ".java"] = template.replace("__METHODS__", snippet).replace("__DISCARD__", discard)
    out.mkdir(parents=True, exist_ok=True)
    files = []
    for name, text in sources.items():
        path = out / "src" / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")
        files.append(path)
    jdk = Path.home() / ".gradle/jdks/azul_systems__inc_-17-amd64-windows.2/bin"
    javac = str(jdk / "javac.exe") if jdk.exists() else shutil.which("javac")
    java = str(jdk / "java.exe") if jdk.exists() else shutil.which("java")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out / "classes"), *map(str, files)], check=True)
    results = {}
    for fixture in paths:
        result = subprocess.run([java, "-cp", str(out / "classes"), fixture], capture_output=True, text=True)
        results[fixture] = {"exit": result.returncode, "output": result.stdout + result.stderr}
        print(result.stdout + result.stderr, end="")
    (out / "result.json").write_text(json.dumps(results, indent=2), encoding="utf-8")
    (out / "sources.json").write_text(json.dumps({p: hashlib.sha256((BASE / p).read_bytes()).hexdigest() for p in paths.values()}, indent=2), encoding="utf-8")
    if any(r["exit"] for r in results.values()):
        raise SystemExit(1)


if __name__ == "__main__":
    main()
