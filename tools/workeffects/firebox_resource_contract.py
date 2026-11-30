"""Exercise the current renderer and sprite composition with GT and Modernity PNG bytes.

Minecraft world, atlas and tessellation APIs are stubbed. Coverage is limited to
reload, material selection, submission geometry and installed frame lifecycle.
"""

import argparse
from pathlib import Path
import re
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "src/main/java/com/miaokatze/gtsr"
PACKAGE = JAVA / "client/workeffects"
ICON_PATH = "assets/gregtech/textures/blocks/iconsets/"
NATIVE = ("BRONZE", "STEEL", "TITANIUM", "TUNGSTENSTEEL")
CASINGS = ("MACHINE_CASING_FROST_PROOF", "MACHINE_CASING_CLEAN_STAINLESSSTEEL")

STUBS = r'''
class ResourceLocation {
    final String domain,path;
    ResourceLocation(String domain,String path) { this.domain=domain;this.path=path; }
    public String toString() { return domain+":"+path; }
}
interface IResourceManager { Resource getResource(ResourceLocation location) throws IOException; }
interface IReloadableResourceManager extends IResourceManager {
    void registerReloadListener(IResourceManagerReloadListener listener);
}
interface IResourceManagerReloadListener { void onResourceManagerReload(IResourceManager manager); }
record Resource(Path path) {
    InputStream getInputStream() throws IOException { return Files.newInputStream(path); }
}
class Resources implements IReloadableResourceManager {
    Path base,foreground;
    public Resource getResource(ResourceLocation location) {
        return new Resource(location.domain.equals("gtsr") ? foreground :
            base.resolve(location.path.substring(location.path.lastIndexOf('/')+1)));
    }
    public void registerReloadListener(IResourceManagerReloadListener listener) { listener.onResourceManagerReload(this); }
}
interface IIcon {}
interface IIconRegister {}
class TextureAtlasSprite implements IIcon {
    int width,height;
    List<int[][]> frames;
    TextureAtlasSprite(String name) {}
    boolean hasCustomLoader(IResourceManager manager,ResourceLocation location) { return false; }
    boolean load(IResourceManager manager,ResourceLocation location) { return false; }
    void setFramesTextureData(List<int[][]> frames) { this.frames=frames; }
    int[][] getFrameTextureData(int i) { return frames.get(i); }
    void generateMipmaps(int levels) {}
}
class TextureMap implements IIconRegister {
    boolean setTextureEntry(String name,TextureAtlasSprite sprite) { return true; }
    IIcon getTextureExtry(String name) { return null; }
}
class BlockSteamComponent extends Block {
    enum Shape { PIPE,GEARBOX,FIREBOX }
    final String texture;
    BlockSteamComponent(String texture) { this.texture=texture; }
    String casingTexture() { return texture; }
}
class BlocksGTSR {
    static final BlockSteamComponent aluminiumFirebox=new BlockSteamComponent("MACHINE_CASING_FROST_PROOF");
    static final BlockSteamComponent stainlessSteelFirebox=new BlockSteamComponent("MACHINE_CASING_CLEAN_STAINLESSSTEEL");
}
class Minecraft {
    static final Minecraft SINGLE=new Minecraft();
    final TextureManager textures=new TextureManager();
    Entity renderViewEntity;
    Entity thePlayer=new Entity();
    World theWorld=new World();
    Resources resources=new Resources();
    static Minecraft getMinecraft() { return SINGLE; }
    IResourceManager getResourceManager() { return resources; }
    TextureManager getTextureManager() { return textures; }
}
class MachineVisualClient {
    enum Quality { STANDARD,OFF }
    static Quality activeQuality=Quality.STANDARD;
    static Quality quality() { return activeQuality; }
}
class MinecraftForge {
    static final EventBus EVENT_BUS=new EventBus();
    static class EventBus {
        WorkEffectRenderer listener;
        void register(WorkEffectRenderer listener) { this.listener=listener; }
    }
}
class Entity { double posX,posY,posZ,lastTickPosX,lastTickPosY,lastTickPosZ; }
class TextureManager { ResourceLocation last; void bindTexture(ResourceLocation location) { last=location; } }
class Frustrum {
    static boolean visible=true;
    void setPosition(double x,double y,double z) {}
    boolean isBoxInFrustum(double x,double y,double z,double right,double top,double back) { return visible; }
}
class RenderWorldLastEvent { float partialTicks; }
class World {
    int material;
    boolean loaded=true,exposed=true;
    final Block firebox=new Block();
    int getHeight() { return 256; }
    boolean blockExists(int x,int y,int z) { return loaded; }
    Block getBlock(int x,int y,int z) { return firebox; }
    int getBlockMetadata(int x,int y,int z) { return material; }
}
class Block { boolean shouldSideBeRendered(World world,int x,int y,int z,int side) { return world.exposed; } }
class FireboxEffects {
    static final int MATERIAL_COUNT=6;
    static int material(Block block,int meta) { return meta; }
}
class FireboxFrame {
    static final int INSTALL=0,WORKING=1,IDLE=2,REMOVE=3;
    int x,y,z,chunkX,chunkZ,operation;
    long session=1,generation=1,sequence;
    boolean working;
    int[] cells;
}
class VirtualStructureFrame {
    static boolean newer(long session,long generation,long sequence,long[] previous) {
        return previous==null || previous[0]==session &&
            (previous[1]<generation || previous[1]==generation && previous[2]<sequence);
    }
}
class CoordinatePacker {
    static long pack(int x,int y,int z) { return ((long)x & 0xffffffL)<<32 | ((long)z & 0xffffffL)<<8 | y; }
}
class LongOpenHashSet extends HashSet<Long> {}
class Tessellator {
    static final Tessellator instance=new Tessellator();
    final List<double[]> vertices=new ArrayList<>();
    void startDrawingQuads() {}
    void setBrightness(int brightness) {}
    void setColorOpaque_F(float a,float b,float c) {}
    void setNormal(float a,float b,float c) {}
    void draw() {}
    void addVertexWithUV(double x,double y,double z,double u,double v) { vertices.add(new double[]{x,y,z,u,v}); }
}
class GL11 {
    static final int GL_ALL_ATTRIB_BITS=1,GL_LIGHTING=2,GL_DEPTH_TEST=3,GL_BLEND=4,GL_SRC_ALPHA=5,
        GL_ONE_MINUS_SRC_ALPHA=6,GL_ALPHA_TEST=7,GL_GREATER=8,GL_POLYGON_OFFSET_FILL=9,GL_TEXTURE_2D=10;
    static void glPushMatrix() {}
    static void glPopMatrix() {}
    static void glPushAttrib(int i) {}
    static void glPopAttrib() {}
    static void glDisable(int i) {}
    static void glEnable(int i) {}
    static void glDepthMask(boolean b) {}
    static void glBlendFunc(int a,int b) {}
    static void glAlphaFunc(int a,float b) {}
    static void glPolygonOffset(float a,float b) {}
}
class FireboxResourceContract {
    static final Minecraft MC=Minecraft.getMinecraft();
    static void check(boolean result,String message) { if (!result) throw new AssertionError(message); }
    static FireboxFrame frame(int owner,int material,int operation,long sequence,boolean working) {
        FireboxFrame frame=new FireboxFrame();
        frame.x=owner;
        frame.cells=operation==FireboxFrame.INSTALL ? new int[]{material<<16} : new int[0];
        frame.operation=operation;frame.sequence=sequence;frame.working=working;
        return frame;
    }
    static List<double[]> render() {
        Tessellator.instance.vertices.clear();
        MinecraftForge.EVENT_BUS.listener.render(new RenderWorldLastEvent());
        return Tessellator.instance.vertices;
    }
    static void verifyFaces(BufferedImage foreground,List<double[]> vertices,int expectedPixels) {
        check(!vertices.isEmpty(),"Working record must submit exposed firebox sides");
        double area=0;
        for (int i=0;i<vertices.size();i+=4) {
            double[] a=vertices.get(i),c=vertices.get(i+2);
            check((a[0]==c[0])!=(a[2]==c[2]),"Each foreground quad must use exactly one vertical block side");
            for (int y=0;y<16;y++) for (int x=0;x<16;x++) {
                double u=(x+.5)/16,v=(y+.5)/16;
                if (u>=Math.min(a[3],c[3]) && u<Math.max(a[3],c[3]) &&
                    v>=Math.min(a[4],c[4]) && v<Math.max(a[4],c[4]) &&
                    (foreground.getRGB(x,y)>>>24)!=0) area+=1.0/256;
            }
            for (int j=0;j<4;j++) {
                double[] v=vertices.get(i+j);
                check(Math.abs(v[1]-(1-v[4]))<1e-12,"Geometry must be cropped with foreground UV");
            }
        }
        check(Math.abs(area*256/4-expectedPixels)<1e-10,
            "Expected "+expectedPixels+" aperture pixels per face; got "+area*256/4);
        check(MC.textures.last.domain.equals("gtsr"),"Heat foreground remains separate from the block texture");
    }
    static void pack(Path pack,BufferedImage foreground,int expectedPixels) {
        Resources resources=MC.resources;
        resources.base=pack;
        MinecraftForge.EVENT_BUS.listener.onResourceManagerReload(resources);
        World world=MC.theWorld;
        for (int material=0;material<6;material++) {
            WorkEffectRenderer.clear();
            world.material=material;
            WorkEffectRenderer.accept(frame(0,material,FireboxFrame.INSTALL,1,false),world);
            check(render().isEmpty(),"Idle must not render");
            WorkEffectRenderer.accept(frame(0,material,FireboxFrame.WORKING,2,true),world);
            verifyFaces(foreground,render(),expectedPixels);
            MachineVisualClient.activeQuality=MachineVisualClient.Quality.OFF;
            check(render().isEmpty(),"OFF quality must stop all submissions from an installed working owner");
            MachineVisualClient.activeQuality=MachineVisualClient.Quality.STANDARD;
            verifyFaces(foreground,render(),expectedPixels);
            WorkEffectRenderer.accept(frame(1,material,FireboxFrame.INSTALL,1,true),world);
            verifyFaces(foreground,render(),expectedPixels);
            world.exposed=false;
            check(render().isEmpty(),"Occluded sides must not render");
            world.exposed=true;
            world.loaded=false;
            check(render().isEmpty(),"Unloaded sections must not render");
            world.loaded=true;
            Frustrum.visible=false;
            check(render().isEmpty(),"Camera-culled sections must not render");
            Frustrum.visible=true;
            world.material=(material+1)%6;
            check(render().isEmpty(),"Replaced block identity must not render stale heat");
            world.material=material;
            WorkEffectRenderer.accept(frame(0,material,FireboxFrame.IDLE,3,false),world);
            verifyFaces(foreground,render(),expectedPixels);
            WorkEffectRenderer.accept(frame(1,material,FireboxFrame.REMOVE,2,false),world);
            WorkEffectRenderer.accept(frame(0,material,FireboxFrame.WORKING,2,true),world);
            check(render().isEmpty(),"Removed or stale working frames must not draw");
        }
        System.out.println("PASS six material slots, "+expectedPixels+" pixels per side: "+pack);
    }
    public static void main(String[] args) throws Exception {
        Resources resources=MC.resources;
        resources.foreground=Paths.get(args[0]);
        resources.base=Paths.get(args[1]);
        BufferedImage foreground=ImageIO.read(resources.foreground.toFile());
        WorkEffectRenderer.listen();
        pack(Paths.get(args[1]),foreground,48);
        pack(Paths.get(args[2]),foreground,36);
        pack(Paths.get(args[1]),foreground,48);
        WorkEffectRenderer.clear();
        check(render().isEmpty(),"World unload must clear all owners");
        System.out.println("PASS live source renderer/sprite contract; Minecraft/GPU=NOT_RUN");
    }
}
'''


def java_body(path, public_class=None):
    source = re.sub(r"(?m)^package .*;\s*|^import .*;\s*|^@SideOnly.*\s*|^\s*@SubscribeEvent\s*",
                    "", path.read_text(encoding="utf-8"))
    if public_class is not None:
        source = source.replace("public final class " + public_class, "final class " + public_class)
    return source


def write_textures(gt_jar, modernity, native_out, modernity_out):
    names = [f"MACHINE_CASING_FIREBOX_{material}" for material in NATIVE] + list(CASINGS)
    with zipfile.ZipFile(gt_jar) as gt:
        for name in names:
            png = name + ".png"
            (native_out / png).write_bytes(gt.read(ICON_PATH + png))
    if modernity.is_dir():
        for name in names:
            png = name + ".png"
            resource = modernity / ICON_PATH / png
            (modernity_out / png).write_bytes((resource if resource.is_file() else native_out / png).read_bytes())
    else:
        with zipfile.ZipFile(modernity) as pack:
            for name in names:
                png = name + ".png"
                try:
                    value = pack.read(ICON_PATH + png)
                except KeyError:
                    value = (native_out / png).read_bytes()
                (modernity_out / png).write_bytes(value)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--gt", type=Path, required=True)
    parser.add_argument("--modernity", type=Path, required=True)
    parser.add_argument("--source", type=Path, default=PACKAGE / "WorkEffectRenderer.java")
    parser.add_argument("--jar", type=Path, help="Optional candidate jar whose foreground resource is checked")
    parser.add_argument("--out", type=Path, default=ROOT / "build/firebox-resource-contract")
    args = parser.parse_args()
    foreground_name = "assets/gtsr/workeffects/firebox_grate.png"
    foreground = ROOT / "src/main/resources" / foreground_name
    if args.jar:
        with zipfile.ZipFile(args.jar) as archive:
            assert archive.read(foreground_name) == foreground.read_bytes(), "Candidate foreground differs from source"
    native = args.out / "native"
    modernity = args.out / "modernity"
    native.mkdir(parents=True, exist_ok=True)
    modernity.mkdir(parents=True, exist_ok=True)
    write_textures(args.gt, args.modernity, native, modernity)
    renderer = java_body(args.source, "WorkEffectRenderer")
    mask = java_body(PACKAGE / "FireboxGrateMask.java")
    sprite = java_body(JAVA / "client/machinevisual/SteamComponentSprite.java", "SteamComponentSprite")
    sprite = re.sub(r"\bShape\b", "BlockSteamComponent.Shape", sprite)
    header = "import java.awt.image.*;import java.io.*;import java.nio.file.*;import java.util.*;import javax.imageio.*;\n"
    java = args.out / "FireboxResourceContract.java"
    java.write_text(header + renderer + mask + sprite + STUBS, encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(args.out), str(java)], check=True)
    subprocess.run(["java", "-cp", str(args.out), "FireboxResourceContract", str(foreground), str(native), str(modernity)],
                   check=True)


if __name__ == "__main__":
    main()
