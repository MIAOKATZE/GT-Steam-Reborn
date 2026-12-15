"""Execute the exact production turbine selection/debit methods at finite inventory boundaries.

Only the surrounding GT/world/API surface is a fixture. This is not a game or live AE-grid test.
Use --source to compare controller revisions with the current long-request hatch API.
Neighboring production sources are used when present, otherwise the repository supplies them.
"""
from pathlib import Path
import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[2]
DEFAULT_SOURCE = ROOT / 'src/main/java/com/miaokatze/gtsr/common/machine/MTEMegaSteamTurbineArray.java'


def method(source, signature):
    start = source.index(signature)
    body = source.index('{', start)
    depth = 1
    end = body + 1
    while depth:
        depth += (source[end] == '{') - (source[end] == '}')
        end += 1
    return source[start:end]


def declaration(source, signature):
    start = source.index(signature)
    return source[start:source.index(';', start) + 1]


def probe_source(controller):
    dependencies = {}

    def read(relative):
        path = controller.parent / relative
        if not path.is_file():
            path = DEFAULT_SOURCE.parent / relative
        dependencies[str(path.resolve())] = hashlib.sha256(path.read_bytes()).hexdigest()
        return path.read_text(encoding='utf-8')

    source = controller.read_text(encoding='utf-8')
    steam = read('turbine/SteamTurbineSteamTypes.java')
    fuel = read('../steam/SteamFuel.java')
    policy = read('turbine/MegaSteamTurbinePolicy.java')
    materials = read('../structure/RebuiltMachineMaterials.java')
    # Keep the real fuel thresholds, constructor and mapping. Only the Forge fluid registry is simulated.
    fuel_enum = declaration(fuel, 'enum SteamFuel {')
    fuel_fields = fuel[fuel.index('private final String registryName;'):fuel.index('public static SteamFuel of(')]
    material_constants = re.findall(r'public static final int \w+\s*=\s*\d+;', materials)
    domain = '\n'.join([
        fuel_enum, fuel_fields, method(fuel, 'public int density('),
        'static SteamFuel of(FluidStack stack) { return stack.type.fuel(); } }',
        method(steam, 'enum SteamType {'),
        'class SteamTurbineSteamTypes {',
        declaration(steam, 'public static final SteamType[] PRIORITY'),
        method(steam, 'public static SteamType classifyFluid('),
        method(steam, 'public static float effectiveSteamEffFactor('),
        method(steam, 'public static float effectiveSteamEuPerL('), '}',
        'class RebuiltMachineMaterials {', *material_constants, method(materials, 'public static int materialRank('), '}',
        method(policy, 'final class MegaSteamTurbinePolicy {'),
    ])
    signatures = [
        'public CheckRecipeResult checkProcessing()', 'private boolean depleteSteamByType(',
        'private List<FluidStack> workingSteamInputs()', 'private long getTotalSteamAmount(',
        'private SteamType classifyFluid(', 'public int getPowerGroupCount()', 'private int getSingularityPowerMult()',
        'public float getEffectiveSteamEffFactor(', 'public int getMaxEfficiencyLimit(',
        'private float getCustomEfficiency()', 'public boolean isCycleOverlimitActive()',
        'public long calcSteamConsumption(',
    ]
    if 'private long nominalPower(' in source:
        signatures.append('private long nominalPower(')
    else:
        signatures.append('private float getEffectiveSteamEuPerL(')
    methods = '\n'.join([
        declaration(source, 'public static final int BASE_POWER_MULTIPLIER'),
        declaration(source, 'public static final int MAX_EXTRA_STACKS'),
        *(method(source, signature) for signature in signatures),
    ])
    java = SCAFFOLD.replace('// PRODUCTION_DOMAIN', domain).replace('// PRODUCTION_METHODS', methods)
    return java, dependencies


SCAFFOLD = r'''
import java.util.*;
public class TurbineReceiptRegression {
  static int checks;
  static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);checks++;}
  static TurbineFixture machine(){return new TurbineFixture();}
  public static void main(String[] args){
    check(machine().calcSteamConsumption(SteamType.STEAM)==1000,"fixture must charge exactly 1000 L");
    for(SteamType type:SteamTurbineSteamTypes.PRIORITY){
      TurbineFixture lv=machine();
      lv.mCasingTier=1;lv.mPowerParameter=2;lv.mStackCount=0;lv.voltage=32;
      int litres=(int)lv.calcSteamConsumption(type);
      check(litres==(type.fuel().density()==1000?1:512),"LV steel nonzero "+type);
      lv.visible.add(new FluidStack(type,litres));
      lv.mInputHatches.add(new FluidStack(type,litres));
      check(lv.checkProcessing()==CheckRecipeResultRegistry.GENERATING && lv.cooling==litres
          && lv.mInputHatches.get(0).amount==0,"LV receipt "+type);
      check(lv.checkProcessing()==CheckRecipeResultRegistry.NO_FUEL_FOUND && lv.cooling==litres,"LV no double spend "+type);
    }
    TurbineFixture ghost=machine(); ghost.visible.add(new FluidStack(SteamType.STEAM,1000));
    ghost.mFullBaseEUt=900; ghost.mEUt=900; ghost.mMaxProgresstime=1;
    check(ghost.checkProcessing()==CheckRecipeResultRegistry.NO_FUEL_FOUND,"unpaid visible ME stock must not generate");
    check(ghost.cooling==0&&ghost.mFullBaseEUt==0&&ghost.mEUt==0&&ghost.mMaxProgresstime==0,"failed debit clears stale generation and emits no coolant");
    TurbineFixture partial=machine();partial.visible.add(new FluidStack(SteamType.STEAM,1000));
    partial.mInputHatches.add(new FluidStack(SteamType.STEAM,400));
    check(partial.checkProcessing()==CheckRecipeResultRegistry.NO_FUEL_FOUND&&partial.cooling==0&&partial.mEUt==0,"short real receipt cannot authorize full generation");
    check(partial.mInputHatches.get(0).amount==0,"partial fixture reports actual 400L removed (not a rollback claim)");
    TurbineFixture shortSource=machine();shortSource.visible.add(new FluidStack(SteamType.STEAM,999));
    shortSource.mInputHatches.add(new FluidStack(SteamType.STEAM,999));
    check(shortSource.checkProcessing()==CheckRecipeResultRegistry.NO_FUEL_FOUND&&shortSource.mInputHatches.get(0).amount==999
      &&shortSource.cooling==0,"insufficient visible stock remains untouched");
    TurbineFixture physical=machine();physical.visible.add(new FluidStack(SteamType.STEAM,1000));
    physical.mInputHatches.add(new FluidStack(SteamType.STEAM,1000));
    check(physical.checkProcessing()==CheckRecipeResultRegistry.GENERATING&&physical.cooling==1000&&physical.mFullBaseEUt>0,"ordinary physical paid generation remains intact");
    TurbineFixture large=machine();large.voltage=15_000_000L;
    large.visible.add(new FluidStack(SteamType.STEAM,2_000_000_000));large.visible.add(new FluidStack(SteamType.STEAM,1_000_000_000));
    large.mInputHatches.add(new FluidStack(SteamType.STEAM,2_000_000_000));large.mInputHatches.add(new FluidStack(SteamType.STEAM,1_000_000_000));
    check(large.checkProcessing()==CheckRecipeResultRegistry.GENERATING&&large.cooling==3_000_000_000L,"long demand over Integer.MAX_VALUE remains fully charged");
    check(large.mInputHatches.stream().allMatch(f->f.amount==0),"large receipt consumes each finite tank exactly");
    check(large.calcSteamConsumption(SteamType.STEAM)==3_000_000_000L
      &&large.mSteamConsumption==Integer.MAX_VALUE,"only the legacy display saturates");
    TurbineFixture dual=machine();dual.mDualInputHatches.add(new FluidStack(SteamType.STEAM,1000));
    check(dual.checkProcessing()==CheckRecipeResultRegistry.GENERATING&&dual.cooling==1000
      &&dual.mDualInputHatches.get(0).amount==0,"dual-only steam is identified and paid");
    TurbineFixture duplicate=machine();duplicate.visible.add(new FluidStack(SteamType.STEAM,500));
    duplicate.visible.add(new FluidStack(SteamType.STEAM,499));
    duplicate.mInputHatches.add(new FluidStack(SteamType.STEAM,999));
    check(duplicate.checkProcessing()==CheckRecipeResultRegistry.NO_FUEL_FOUND&&duplicate.cooling==0
      &&duplicate.mInputHatches.get(0).amount==999,"one identity must not be probed twice");
    System.out.println("PASS TurbineReceiptRegression checks="+checks+" (production methods; deterministic API seams)");
  }
}
// PRODUCTION_DOMAIN
class FluidStack {
  final SteamType type;
  int amount;
  FluidStack(SteamType type,int amount){this.type=type;this.amount=amount;}
}
class GTUtility {
  record FluidId(SteamType type) {
    static FluidId create(FluidStack stack){return new FluidId(stack.type);}
  }
}
class MTEHatchPressureSteamInput {FluidStack fluid;FluidStack getFluid(){return fluid;}FluidStack drain(int n,boolean commit){int actual=Math.min(n,fluid.amount);if(commit)fluid.amount-=actual;return new FluidStack(fluid.type,actual);} }
class MTEOverpressureTurbineInputHatch {FluidStack fluid;FluidStack getFluid(){return fluid;}void consumeSteam(int n){fluid.amount-=n;} }
class CheckRecipeResult {}
class CheckRecipeResultRegistry {static final CheckRecipeResult NO_FUEL_FOUND=new CheckRecipeResult(),GENERATING=new CheckRecipeResult();}
// ME can report a full simulated extraction and return less on commit.
class Tanks extends ArrayList<FluidStack> {
  final List<FluidStack> simulated;
  Tanks(List<FluidStack> simulated){this.simulated=simulated;}
}
class GTSRHatchFluidAccess {
  static long access(List<FluidStack> inputs, FluidStack identity, long amount, boolean commit){
    long remaining=amount;
    for(FluidStack tank:inputs) if(tank.type==identity.type){
      int take=(int)Math.min(remaining,tank.amount);
      if(commit)tank.amount-=take;
      remaining-=take;
    }
    return amount-remaining;
  }
  static long probeFluidAmountAcross(Tanks inputs,FluidStack f,long n){return access(inputs.simulated,f,n,false);}
  static long depleteFluidAcross(Tanks inputs,FluidStack f,long n){return access(inputs,f,n,true);}
  static List<FluidStack> getDualFluidIdentities(List<FluidStack> duals){return duals;}
  static long probeFluidAmountFromDuals(List<FluidStack> duals,FluidStack f,long n){return access(duals,f,n,false);}
  static long depleteFluidFromDuals(List<FluidStack> duals,FluidStack f,long n){return access(duals,f,n,true);}
}
class PipelessSteamSupport {
  static List<FluidStack> getStored(TurbineFixture controller){return controller.pipeless;}
  static long drain(TurbineFixture controller,FluidStack f,long n,boolean simulate){
    return GTSRHatchFluidAccess.access(controller.pipeless,f,n,!simulate);
  }
}
class TurbineFixture {
  List<FluidStack> visible=new ArrayList<>(),mDualInputHatches=new ArrayList<>(),pipeless=new ArrayList<>();
  Tanks mInputHatches=new Tanks(visible);
  List<MTEHatchPressureSteamInput> mPressureSteamInputs=new ArrayList<>();
  List<MTEOverpressureTurbineInputHatch> mOverpressureInputs=new ArrayList<>();
  int mEUt,mTheoreticalEUt,mSteamConsumption,mMaxProgresstime,mEfficiencyIncrease,mEfficiency=10000,excessWater;
  int mCasingTier=6,mPowerParameter=10,mMaterialTier=RebuiltMachineMaterials.STEEL,mStackCount=3,mSingularityMode;
  boolean workedThisTick;
  long mFullBaseEUt,cooling,voltage=5;
  final EnumSet<SteamType> mReusableAvailableTypes=EnumSet.noneOf(SteamType.class);
  final Set<GTUtility.FluidId> mReusableSeenFluids=new HashSet<>();
  SteamType mSteamType=SteamType.NONE,lastCoolingFuel=SteamType.NONE;
  List<FluidStack> getStoredFluids(){return new ArrayList<>(visible);}
  long getVoltage(){return voltage;}
  boolean hasCycleOverlimitChip(){return false;}
  float getSteamSavings(){return 0;}
  void outputCoolingProduct(SteamType t,long amount){cooling+=amount;}
  // PRODUCTION_METHODS
}
'''


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source',type=Path,default=DEFAULT_SOURCE)
    parser.add_argument('--out',type=Path,default=ROOT/'build/turbine-receipt-regression')
    parser.add_argument('--java-home',type=Path,default=Path(os.environ['JAVA_HOME']) if 'JAVA_HOME' in os.environ else None)
    args=parser.parse_args()
    source=args.source.read_text(encoding='utf-8')
    java,dependencies=probe_source(args.source)
    out=args.out.resolve();out.mkdir(parents=True,exist_ok=True)
    generated=out/'TurbineReceiptRegression.java';generated.write_text(java,encoding='utf-8')
    def exe(name):
        result=str(args.java_home/'bin'/name) if args.java_home else shutil.which(name)
        if not result: raise RuntimeError('Set --java-home or JAVA_HOME for JDK17+')
        return result
    commands=[('compile',[exe('javac'),'-J-Duser.language=en','-encoding','UTF-8','-d',str(out),str(generated)]),('test',[exe('java'),'-cp',str(out),'TurbineReceiptRegression'])]
    receipt={'source':str(args.source.resolve()),'sourceSHA256':hashlib.sha256(source.encode()).hexdigest(),
      'dependenciesSHA256':dependencies,'probeSHA256':hashlib.sha256(generated.read_bytes()).hexdigest(),
      'scope':'Exact production checkProcessing/depleteSteamByType methods; finite fake API inventories; no game, live AE, actual native hatch, or rollback claim.'}
    for name,cmd in commands:
        result=subprocess.run(cmd,capture_output=True,text=True,errors='replace')
        (out/(name+'.log')).write_text(result.stdout+result.stderr,encoding='utf-8')
        print(result.stdout+result.stderr,end='')
        receipt[name+'ExitCode']=result.returncode
        if result.returncode:
            (out/'receipt.json').write_text(json.dumps(receipt,indent=2));raise SystemExit(result.returncode)
    (out/'receipt.json').write_text(json.dumps(receipt,indent=2))


if __name__=='__main__': main()
