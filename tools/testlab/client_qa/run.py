"""Owned offline full-client UI QA. No launcher account/token or source world is used."""
from pathlib import Path
import argparse, ctypes, hashlib, json, os, re, shutil, subprocess, time
from contextlib import ExitStack

ROOT=Path(__file__).resolve().parents[3]
OUT=ROOT/'build/mui2-client-qa'
FIXTURE=ROOT/'build/client-testlab-mui2'

def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def read_json(p):return json.loads(Path(p).read_text(encoding='utf-8-sig'))
def audio_options(plan, mode, run):
    # Mod settings reload options.txt after joining the world, replacing in-memory slider changes.
    if not isinstance(plan,dict) or plan.get("scriptOnly")!="gtsr-royal-film-v1":
        return 'soundCategory_master:0.0\n'
    if mode!='ui' or os.environ.get('ALSOFT_DRIVERS')!='wave' or plan.get('runId')!=run:
        raise ValueError('Royal capture requires an owned local run and the private OpenAL wave driver')
    return 'soundCategory_master:0.8\nsoundCategory_music:0.0\n'

def ui_shutdown_complete(payload,environment):
    if not payload:return False
    import client_qa
    if not client_qa.integrated_shutdown_complete(payload):return False
    if payload.get('integratedLifecycle',{}).get('noServerCreated') is True:return True
    return environment.get('policyOwnsWorld') is True and environment.get('serverStopped') is True and environment.get('registered') is False
def process_memory(proc):
    class Counters(ctypes.Structure):
        _fields_=[('cb',ctypes.c_ulong),('faults',ctypes.c_ulong)]+[(name,ctypes.c_size_t) for name in
            ['peakWorkingSet','workingSet','peakPagedPool','pagedPool','peakNonPagedPool','nonPagedPool','pagefile','peakPagefile','privateBytes']]
    counters=Counters();counters.cb=ctypes.sizeof(counters)
    if not ctypes.windll.psapi.GetProcessMemoryInfo(ctypes.c_void_p(int(proc._handle)),ctypes.byref(counters),counters.cb):
        return {'samplingError':ctypes.get_last_error()}
    return {name:getattr(counters,name) for name in ['workingSet','peakWorkingSet','privateBytes']}

def main():
    global OUT, FIXTURE
    p=argparse.ArgumentParser();p.add_argument('--client-resource-packs',type=Path);p.add_argument('--workspace',type=Path,default=OUT);p.add_argument('--client-sandbox',type=Path);p.add_argument('--owner-host-run');p.add_argument('--plan',type=Path);p.add_argument('--mode',choices=['ui','gallery','gallery-batch','ticket-restart'],default='ui');p.add_argument('--keep-open',action='store_true');p.add_argument('--jar',type=Path,required=True);p.add_argument('--run',required=True);p.add_argument('--language',default='en_US');p.add_argument('--width',type=int,default=1280);p.add_argument('--height',type=int,default=720);p.add_argument('--scale',type=int,default=2);p.add_argument('--heap-gib',type=int,choices=[4],default=4);p.add_argument('--reserve-gib',type=float,choices=[1],default=1);p.add_argument('--render-distance',type=int,default=3);p.add_argument('--deadline',type=int,default=900);p.add_argument('--hidden-desktop',action='store_true',default=True,help='Required private Windows desktop; no foreground fallback');a=p.parse_args()
    if a.mode=='ticket-restart':p.error('Historical GT205/v12138 ticket-restart mode is retired; use tools/testlab/recovery_restart_driver.py and tools/critical/CriticalRecoveryContracts.java. No client or host operation was started.')
    native_tooltip=False
    declared=read_json(a.plan) if a.plan else None
    levels=audio_options(declared,a.mode,a.run)
    if a.plan:
        if isinstance(declared,dict) and declared.get("scriptOnly")=="gtsr-royal-film-v1":
            a.language='zh_CN'
            a.render_distance=3
        if a.mode=='gallery' and isinstance(declared,list) and declared and isinstance(declared[0],dict):
            a.language=declared[0].get("language",a.language)
        if isinstance(declared,dict) and declared.get("scriptOnly") in ("gtsr-native-tooltip-table-v1", "gtsr-native-tooltip-charts-v2", "gtsr-center-tooltip-v1", "gtsr-weapon-tooltip-v1", "core-tooltip-interaction-v1"):
            a.language=declared.get("language","zh_CN")
            native_tooltip=True
        if isinstance(declared,dict) and declared.get("scriptOnly")=="gtsr-critical-visual-profile-v1":
            render=declared.get("render",{})
            a.width=int(render.get("width",2560));a.height=int(render.get("height",1334))
            a.render_distance=int(render.get("distance",12))
            if not (640<=a.width<=3840 and 480<=a.height<=2160 and 8<=a.render_distance<=16):
                raise ValueError('Critical visual profile viewport or distance outside explicit bounds')
    if os.name!='nt' or not a.hidden_desktop:raise RuntimeError('Private Windows desktop is mandatory; foreground fallback is forbidden')
    import sys
    sys.path.insert(0,str(ROOT.parent/'tools/testlab'))
    import host
    OUT=a.workspace.resolve();FIXTURE=a.client_sandbox.resolve() if a.client_sandbox else host.registered(host.REGISTRY,'gtsr','client')['_path']
    registered=host.find_registered(FIXTURE,'client')
    host_lease=FIXTURE/'.testlab-host/lease.json'
    if not a.owner_host_run or not host_lease.is_file() or host.read(host_lease).get('runId')!=a.owner_host_run:raise RuntimeError('Run the client through shared host; an exact host lease is required')
    if OUT.parent!=ROOT/'build':raise ValueError('Use direct owned build workspace only')
    pack_plan = None
    if a.client_resource_packs:
        import client_resource_packs, profiles
        if a.mode != 'gallery' or not a.plan or a.heap_gib != 4 or a.run != a.owner_host_run or a.keep_open:
            raise ValueError('Only the lease-owned two-machine gallery can mount resource packs')
        pack_plan = host.read(host.unredirected(a.client_resource_packs))
        ctm = profiles.load('gtsr', 'ctm_gallery')
        profile = pack_plan['structureGallery']
        if (ctm.check_plan(host, a.plan) != profile['planSHA256']
                or [(Path(r['relativePath']).name, r['sha256']) for r in pack_plan['packs']] != list(ctm.PACKS)
                or host.sha(FIXTURE/'mods'/ctm.RUNTIME) != ctm.DIGEST):
            raise ValueError('Structure plan, stack or MyCTMLib identity mismatch')
        a.width, a.height, a.render_distance = 2000, 1600, 9
    if a.mode=='ticket-restart' and a.plan:raise ValueError('ticket-restart is independent of UI plans')
    if a.mode in ('gallery','gallery-batch') and not a.plan:raise ValueError('gallery requires an explicit frozen visual plan')
    if not re.fullmatch(r'[a-z]{2}_[A-Z]{2}',a.language):raise ValueError('Invalid language code')
    if not re.fullmatch(r'[a-zA-Z0-9_-]+',a.run):raise ValueError('Unsafe run name')
    assert FIXTURE.resolve()==FIXTURE
    result=OUT/'client-runs'/a.run;result.mkdir(parents=True,exist_ok=False)
    spec=read_json(OUT/'client-launch.json');compile_receipt=read_json(OUT/'qa-compile-receipt.json')
    helper=OUT/'gtsr-mui2-qa-owned-only.jar';assert sha(helper)==compile_receipt['jarSHA256']
    if not 2<=a.render_distance<=16:raise ValueError('Require render distance2..16')
    host.require_java26(spec['command'][0])
    available=host.require_memory();required=host.required_memory()
    preflight=dict(availableBytes=available,requiredBytes=required,heapGiB=host.HEAP_GIB,reserveGiB=host.SYSTEM_RESERVE_GIB,renderDistance=a.render_distance,leaseExists=host_lease.exists(),state='PRECHECK')
    (result/'preflight.json').write_text(json.dumps(preflight,indent=2),encoding='utf-8')
    owned_world=None;installed_helper=FIXTURE/'mods/gtsr-mui2-qa-owned-only.jar';helper_owned=False
    proc=None;desktop=None;payload=None;options=FIXTURE/'options.txt';original_options=options.read_bytes() if options.exists() else None;receipt=dict(status='PREPARED',sourceJar=str(a.jar.resolve()),candidateSHA256=sha(a.jar),helperSHA256=sha(helper),inputType='Synthetic actual ModularScreen hit-test/key/drag dispatch, lwjgl3ify injectTextEvent, legacy GuiScreen.keyTyped and native PlayerController.windowClick; physical mouse/keyboard/IME NOT_RUN',mode='Real full client with integrated server',forcedStop=False,qaMode=a.mode)
    pack_scope = ExitStack()
    scoped_backups={}
    companion_installed=[]
    scoped_empty_directories=[]
    if native_tooltip:
        backup=result/'native-tooltip-before';backup.mkdir()
        extra_files=declared.get('scopedFiles',[]) if declared.get('scriptOnly')=='core-tooltip-interaction-v1' else []
        if not isinstance(extra_files,list) or len(extra_files)>32:raise ValueError('Bounded explicit scoped file list required')
        for rel in ['ops.json','config/miaokatzecore/tooltip.properties',*extra_files]:
            path=FIXTURE/rel
            if not path.resolve().is_relative_to(FIXTURE) or path.is_dir():raise ValueError('Scoped file escaped instance or names a directory')
            scoped_backups[rel]=path.read_bytes() if path.is_file() else None
            if scoped_backups[rel] is not None:
                saved=backup/rel;saved.parent.mkdir(parents=True,exist_ok=True);saved.write_bytes(scoped_backups[rel])
        (backup/'inventory.json').write_text(json.dumps({k:hashlib.sha256(v).hexdigest() if v is not None else None for k,v in scoped_backups.items()},indent=2),encoding='utf8')
        for rel in declared.get('emptyDirectoriesToRestore',[]):
            path=FIXTURE/rel
            if not path.resolve().is_relative_to(FIXTURE):raise ValueError('Scoped directory escaped instance')
            if not path.exists():scoped_empty_directories.append(path)
    try:
        # Optional companions belong only to the explicit interaction profile and the enclosing host lease.
        # Existing mod IDs are refused: this path adds a missing dependency and restores its prior absence.
        if native_tooltip and declared.get('scriptOnly')=='core-tooltip-interaction-v1':
            existing_ids={entry['modId'] for entry in host.inventory(FIXTURE/'mods')}
            companions=declared.get('companionArtifacts',[])
            if not isinstance(companions,list) or len(companions)>4:raise ValueError('Bounded explicit companion list required')
            for entry in companions:
                source=Path(entry['path']).resolve(strict=True)
                modid=entry['modId']
                if modid in existing_ids or sha(source)!=entry['sha256'] or modid not in {m.get('modid') for m in host.mods_in(source)}:raise ValueError('Companion identity/hash mismatch or mod ID already installed')
                destination=FIXTURE/'mods'/source.name
                if destination.exists():raise FileExistsError('Companion filename collision')
                companion_installed.append(dict(path=str(destination),sha256=entry['sha256'],modId=modid,source=str(source)))
                host.write(result/'companion-recovery.json',dict(state='INSTALLING',installed=companion_installed,originals=[]))
                shutil.copy2(source,destination)
                existing_ids.add(modid)
            if companion_installed:host.write(result/'companion-recovery.json',dict(state='INSTALLED',installed=companion_installed,originals=[]))
        if installed_helper.exists():raise FileExistsError('Owned helper filename already exists; inspect previous recovery')
        helper_owned=True;shutil.copy2(helper,installed_helper)
        import client_qa as common_client_qa
        owned_world=common_client_qa.create_world(FIXTURE/'saves',a.run)
        candidates=[Path(entry['path']) for entry in host.inventory(FIXTURE/'mods') if entry['modId']=='gtsr' and entry['sha256']==sha(a.jar)]
        if len(candidates)!=1:raise RuntimeError('Shared host must install exactly one bundle testlab GTSR candidate')
        destination=candidates[0]
        # Shared host owns candidate replacement/restoration; direct legacy replacement is refused.
        if not destination.is_file() or sha(destination)!=sha(a.jar):raise RuntimeError('Candidate must be installed by shared host with a recovery inventory')
        settings_text = f'fullscreen:false\npauseOnLostFocus:false\n{levels}guiScale:{a.scale}\nlang:{a.language}\nrenderDistance:{a.render_distance}\n'
        if pack_plan:
            import file_state
            active = lambda: proc is not None and proc.poll() is None
            # The pack reload rebuilds the Carpenter's Blocks zip even when only its timestamps change.
            cache = host.unredirected(FIXTURE/'mods/carpentersblocks/CarpentersBlocksCachedResources.zip')
            if cache.parent.is_dir():
                prior = cache.read_bytes() if cache.is_file() else None
                pack_scope.enter_context(file_state.settings(cache.parent, {cache.name: prior or b''},
                                                            result/'ctm-cache', active, lease_root=FIXTURE))
                if prior is None: cache.unlink()
            names = pack_scope.enter_context(client_resource_packs.staged(FIXTURE, pack_plan, result/'client-resource-packs', active))
            settings_text += 'resourcePacks:' + json.dumps(names) + '\nviewBobbing:false\n'
            pack_scope.enter_context(file_state.settings(FIXTURE, {'options.txt': settings_text.encode('utf-8')}, result/'client-settings', active))
        else:
            options.write_text(settings_text, encoding='utf-8')
        cmd=[x for x in spec['command'] if not x.startswith('-Xmx')];cmd.insert(1,f'-Xmx{host.HEAP_GIB}G')
        cmd=[x for x in cmd if not x.startswith('-Dgtsr.uiqa.receipt=')]
        cmd[1:1]=['-Dgtsr.uiqa.mode='+a.mode,'-Dgtsr.uiqa.batch.keepOpen='+str(a.keep_open).lower(),'-Dgtsr.uiqa.launchEpochMillis='+str(int(time.time()*1000)),'-Dgtsr.uiqa.timeoutMillis='+str(max(60,a.deadline-30)*1000),'-Dgtsr.uiqa.language='+a.language,'-Dgtsr.uiqa.receipt='+str(result/'checks.json'),'-Dgtsr.uiqa.world='+owned_world.name, '-Dmiaotest.host.environment=true', '-Dmiaotest.host.worldPath='+str(owned_world), '-Dmiaotest.host.runId='+a.run, '-Dmiaotest.host.receiptDir='+str(result), '-Xlog:class+load=info:file='+os.path.relpath(result/'class-loading.log',FIXTURE).replace(chr(92),'/')]
        if a.plan:
            cmd.insert(1,'-Dgtsr.uiqa.plan='+str(result/'plan.json' if pack_plan else a.plan.resolve(strict=True)))
        if pack_plan:
            cmd.insert(1,'-Dgtsr.uiqa.ctmGallery='+a.run)
        shutil.copy2(helper,result/'helper.jar')
        shutil.copy2(OUT/'qa-compile-receipt.json',result/'helper-compile-receipt.json')
        for source in Path(__file__).parent.glob('*.java'):shutil.copy2(source,result/source.name)
        if a.plan:
            shutil.copy2(a.plan,result/'plan.json')
            if pack_plan and ctm.check_plan(host, result/'plan.json') != profile['planSHA256']:
                raise ValueError('Copied gallery plan changed before launch')
            manifest=a.plan.with_suffix('.manifest.json')
            if manifest.exists():
                frozen=read_json(manifest)
                if frozen['sha256']!=sha(a.plan):raise RuntimeError('Plan manifest SHA mismatch')
                shutil.copy2(manifest,result/'plan-manifest.json')
        cmd[cmd.index('--width')+1]=str(a.width);cmd[cmd.index('--height')+1]=str(a.height)
        host.require_java26(cmd[0])
        receipt.update(command=cmd,workingDirectory=str(FIXTURE),javaVersion=subprocess.run([cmd[0],'-version'],capture_output=True,text=True,encoding='utf-8',errors='replace').stderr,language=a.language,resolution=[a.width,a.height],guiScale=a.scale,heapGiB=a.heap_gib,reserveGiB=a.reserve_gib,renderDistance=a.render_distance)
        (result/'launch.json').write_text(json.dumps(receipt,indent=2),encoding='utf-8')
        started=time.monotonic()
        with (result/'stdout.log').open('wb') as log:
            desktop_name='GTSR-owned-'+a.run+'-'+str(os.getpid())
            user32,desktop,startup=host.create_private_desktop(desktop_name)
            receipt['hiddenDesktop']=dict(name=desktop_name,switched=False,scope='Owned separate desktop from window creation; real GL, never SwitchDesktop')
            proc=host.launch_private_desktop(cmd,cwd=FIXTURE,stdout=log,startup=startup)
            client_identity=host.identity(proc.pid)
            (result/'pid.json').write_text(json.dumps(dict(pid=proc.pid,identity=client_identity,ownerRunner=os.getpid(),hostRunId=a.owner_host_run)),encoding='utf-8')
            print('OWNED CLIENT',proc.pid,'candidate',receipt['candidateSHA256'],flush=True)
            try:
                with (result/'memory-samples.jsonl').open('w',encoding='utf-8') as memory:
                    while True:
                        if (FIXTURE/'.testlab-host'/('stop-'+a.owner_host_run+'.json')).exists():
                            if a.mode=='ui':receipt['forcedStop']|=host.terminate_verified(proc, lambda: host.write(result / 'stop.json', {'runId': a.run, 'graceSeconds': 30}), timeout=30, expected_identity=client_identity)
                            raise RuntimeError('Owned host requested cancellation')
                        sample=dict(elapsedSeconds=time.monotonic()-started,availableBytes=host.available_memory(),**process_memory(proc))
                        memory.write(json.dumps(sample)+'\n');memory.flush()
                        remaining=a.deadline-(time.monotonic()-started)
                        if remaining<=0:raise subprocess.TimeoutExpired(cmd,a.deadline)
                        try:code=proc.wait(min(1,remaining));break
                        except subprocess.TimeoutExpired:
                            if time.monotonic()-started>=a.deadline:raise
            except subprocess.TimeoutExpired:
                # Only this exact owned child may be stopped. User/launcher processes are never touched.
                if a.mode=='ui':
                    receipt['forcedStop']|=host.stop_owned_process(proc,lambda:host.write(result/'stop.json',dict(reason='UI process deadline; normal owned shutdown required')),timeout=120);code=proc.poll()
                else:receipt['forcedStop']=True;proc.terminate();code=proc.wait(30)
        checks=result/'checks.json';payload=read_json(checks) if checks.exists() else None
        receipt.update(exitCode=code,elapsedSeconds=time.monotonic()-started,checksStatus=payload.get('status') if payload else 'NO_RECEIPT',candidateUnchanged=sha(destination)==receipt['candidateSHA256'])
        if True:
            # BetterCrashes can recover and leave exit0. Lifecycle checks alone cannot mean crash-free.
            markers=('Unreported exception thrown!', 'Reported exception thrown!', 'Minecraft ran into a problem!', 'Exception in server tick loop')
            receipt['runtimeCrashFindings']=[dict(line=i,text=line) for i,line in enumerate((result/'stdout.log').read_text(encoding='utf-8',errors='replace').splitlines(),1) if any(marker in line for marker in markers)]
        receipt['status']='PASS' if code==0 and payload and payload['status']=='PASS' and not receipt['forcedStop'] and receipt['candidateUnchanged'] else 'FAIL'
        if receipt.get('runtimeCrashFindings'):receipt['status']='FAIL'
        try:environment=host.read(result/'environment.json') if (result/'environment.json').is_file() else {}
        except (OSError,ValueError) as error:
            if a.mode!='ui':raise
            environment={};receipt['environmentReadError']=str(error)
        receipt['environment']=environment
        if environment.get('policyOwnsWorld') is not True or environment.get('serverStopped') is not True or environment.get('registered') is not False:receipt['status']='FAIL'
        if a.mode=='ui':
            receipt['guiChecksStatus']=payload.get('guiChecksStatus',payload.get('status')) if payload else 'NO_RECEIPT'
            receipt['integratedShutdownComplete']=ui_shutdown_complete(payload,environment)
            if not receipt['integratedShutdownComplete']:receipt['status']='FAIL'
        receipt['screenshots']=[dict(file=str(p.relative_to(result)),sha256=sha(p),bytes=p.stat().st_size) for p in result.rglob('*.png')]
        if pack_plan:
            receipt['loadedResourceManagers'] = client_resource_packs.verify_loaded(result/'stdout.log', names)
            with (result/'class-loading.log').open(encoding='utf-8', errors='replace') as stream:
                loaded = next((line.strip() for line in stream if 'com.github.wohaopa.MyCTMLib.' in line and ctm.RUNTIME in line), None)
            receipt['ctmLoadedClass'] = loaded
            expected = {v['name']+'.png' for v in ctm.plan() if v.get('stage') == 'capture'}
            if not loaded or host.sha(FIXTURE/'mods'/ctm.RUNTIME) != ctm.DIGEST or expected != {Path(o['file']).name for o in receipt['screenshots']}:
                receipt['status']='FAIL'
        print(json.dumps({k:receipt[k] for k in ['status','exitCode','elapsedSeconds','checksStatus','forcedStop']},indent=2),flush=True)
    except BaseException as error:
        receipt.update(status='ERROR',error=str(error))
        raise
    finally:
        if proc is not None and proc.poll() is None:
            if a.mode=='ui':receipt['forcedStop']|=host.stop_owned_process(proc,lambda:host.write(result/'stop.json',dict(reason='Runner failure; normal owned UI shutdown required')),timeout=120)
            else:
                receipt['forcedStop']=True
                proc.terminate()
                try:proc.wait(30)
                except subprocess.TimeoutExpired:proc.kill();proc.wait(20)
        if pack_plan:
            pack_scope.close()
        elif original_options is None:options.unlink(missing_ok=True)
        else:options.write_bytes(original_options)
        receipt['optionsRestored']=(options.read_bytes() if options.is_file() else None)==original_options
        if not receipt['optionsRestored']:receipt['status']='FAIL'
        if scoped_backups and (proc is None or proc.poll() is not None):
            for rel,raw in scoped_backups.items():
                path=FIXTURE/rel
                if raw is None:path.unlink(missing_ok=True)
                else:path.parent.mkdir(parents=True,exist_ok=True);path.write_bytes(raw)
            receipt['nativeTooltipScopedFilesRestored']=True
            for path in sorted(scoped_empty_directories,key=lambda p:len(p.parts),reverse=True):
                if path.is_dir() and not any(path.iterdir()):path.rmdir()
        if helper_owned and (proc is None or proc.poll() is not None):installed_helper.unlink(missing_ok=True);receipt['helperRemoved']=True
        if companion_installed and (proc is None or proc.poll() is not None):
            for entry in companion_installed:
                path=Path(entry['path'])
                if path.exists() and sha(path)!=entry['sha256']:raise RuntimeError('Companion changed during run; retain for explicit recovery')
                path.unlink(missing_ok=True)
            host.write(result/'companion-recovery.json',dict(state='RESTORED_PRIOR_ABSENCE',installed=companion_installed,originals=[]))
            receipt['companionArtifactsRestored']=True
        if owned_world is not None and (proc is None or proc.poll() is not None):
            if a.mode=='ui' and (result/'checks.json').is_file():
                try:payload=host.read(result/'checks.json')
                except (OSError,ValueError) as error:receipt['lifecycleReadError']=str(error)
            try:environment=host.read(result/'environment.json') if (result/'environment.json').is_file() else {}
            except (OSError,ValueError) as error:
                if a.mode!='ui':raise
                environment={};receipt['environmentReadError']=str(error)
            if (a.mode=='ticket-restart' and receipt['status']!='PASS') or (a.mode=='ui' and proc is not None and not ui_shutdown_complete(payload,environment)):
                receipt['worldRetainedForRecovery']=str(owned_world)
                host.write(FIXTURE/'.testlab-host/business-recovery-pending.json',dict(runId=a.run,world=str(owned_world),evidence=str(result)))
            else:
                try:
                    for report in owned_world.glob('*/gtsr-testlab/*.json'):
                        target=result/'native-world-reports'/report.name;target.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(report,target)
                    common_client_qa.delete_world(owned_world,owned_world.parent,a.run);receipt['ownedWorldDeleted']=True
                except BaseException as error:
                    receipt.update(status='ERROR',worldCleanupError=str(error))
                    host.write(FIXTURE/'.testlab-host/business-recovery-pending.json',dict(runId=a.run,world=str(owned_world),evidence=str(result)))
        (result/'receipt.json').write_text(json.dumps(receipt,indent=2),encoding='utf-8')
        if proc is not None and proc.poll() is None:print('Owned process remains alive; host lease retained for explicit recovery',flush=True)
        if desktop and (proc is None or proc.poll() is not None):
            receipt['hiddenDesktop']['handleClosed']=bool(user32.CloseDesktop(desktop))
            (result/'receipt.json').write_text(json.dumps(receipt,indent=2),encoding='utf-8')

if __name__=='__main__':main()
