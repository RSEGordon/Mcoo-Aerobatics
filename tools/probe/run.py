"""Run only the bundled, invisible in-process MC test harness. No launcher or OS input."""
from pathlib import Path
import json, os, re, shutil, subprocess, sys, time, zipfile

root = Path(__file__).resolve().parents[2]
lab = root/'.sandbox'
template = lab/'game'
jdk = Path(os.environ['JAVA_HOME'])
runtime = lab/'runtime'
# Keep the test runtime separate from all launchers and IDE processes.
for subdir in ('bin','lib','conf','legal'):
    if not (runtime/subdir).exists():
        shutil.copytree(jdk/subdir,runtime/subdir)
launcher = runtime/'bin/AeroLab.exe'
if not launcher.exists():
    shutil.copyfile(runtime/'bin/java.exe',launcher)
for profile in sys.argv[1:]:
    if not re.fullmatch('[a-z_]+',profile):
        raise ValueError(profile)
    name = f'{profile}-{time.time_ns()//1000000}'
    game = lab/'runs'/name
    game.mkdir(parents=True)
    host = profile in ('legacy_host', 'baseline_host')
    guest = profile in ('legacy_guest', 'baseline_guest')
    legacy = host or guest
    shutil.copytree(template/'mods',game/'mods',
                    ignore=shutil.ignore_patterns('fabric-api-*.jar','flymetothemcoo-*.jar'))
    fabric_api = template/'mods/fabric-api-0.159.0+26.2.jar'
    shutil.copyfile(fabric_api,game/'mods'/fabric_api.name)
    if profile == 'baseline_host':
        fly = template/'mods/flymetothemcoo-26.37.69+26.2.aerobatics.2-standalone.jar'
    elif host:
        fly = lab/'deps/flymetothemcoo-26.35.67+26.2.jar'
    elif profile == 'baseline_guest' or os.getenv('LAB_CAMERA_FLY') == '4':
        fly = template/'mods/flymetothemcoo-26.37.69+26.2.aerobatics.2.camera.1-standalone.jar'
    elif os.getenv('LAB_CAMERA_FLY') == '3':
        fly = template/'mods/flymetothemcoo-26.38.71+26.2-standalone.jar'
    elif os.getenv('LAB_CAMERA_FLY') == '2':
        fly = template/'mods/flymetothemcoo-26.37.69+26.2.aerobatics.2-standalone.jar'
    elif os.getenv('LAB_CAMERA_FLY') == '1':
        fly = template/'mods/flymetothemcoo-26.37.69+26.2.camera.1-standalone.jar'
    else:
        fly = template/'mods/flymetothemcoo-26.37.69+26.2.jar'
    shutil.copyfile(fly,game/'mods'/fly.name)
    shutil.copytree(template/'config',game/'config')
    (game/'.aero-test-only').touch()
    with zipfile.ZipFile(game/'mods/aero_lab.jar') as z:
        assert 'lab/mixin/Hidden.class' in z.namelist() and 'lab/mixin/NoCursor.class' in z.namelist()
        assert json.loads(z.read('lab.mixins.json'))['required']
    if profile != 'baseline' and not host:
        shutil.copyfile(root/'build/libs/mcoo-aerobatics-1.0.5+26.2.jar',game/'mods/mcoo-aerobatics.jar')
    if profile=='ui' and os.getenv('LAB_RELOAD')=='1':
        prev = sorted((lab/'runs').glob('lifecycle-*/config/mcoo_aerobatics.json'))[-1]
        shutil.copyfile(prev,game/'config/mcoo_aerobatics.json')
    if profile=='pad':
        hardware_guard = lab/'aero_lab_pad.jar'
        if not hardware_guard.is_file(): raise FileNotFoundError('Missing hardware isolation probe')
        shutil.copyfile(hardware_guard,game/'mods'/hardware_guard.name)
        for pattern in ('*yet_another_config_lib*.jar', 'mixinextras-fabric-0.5.5.jar'):
            path, = (lab/'fa').glob(pattern)
            shutil.copyfile(path,game/'mods'/path.name)
        path, = (lab/'pad').glob('*controlify*.jar')
        shutil.copyfile(path,game/'mods/controlify.jar')
    if os.getenv('LAB_FA')=='1':
        for path in (lab/'fa').glob('*.jar'):
            shutil.copyfile(path,game/'mods'/path.name)
        hud = game/'config/flightassistant'
        hud.mkdir(exist_ok=True)
        (hud/'displays.json5').write_text('{"notFlyingNoElytra":{"showAttitude":"HORIZON_AND_LADDER"}}')
    w, h = (int(v) for v in os.getenv('LAB_SIZE','854x480' if legacy else '1280x768').split('x'))
    (game/'options.txt').write_text(f'''version:4900
fullscreen:false
onboardAccessibility:false
tutorialStep:none
skipMultiplayerWarning:true
lang:zh_cn
pauseOnLostFocus:false
renderDistance:4
simulationDistance:5
maxFps:{20 if legacy else 30}
enableVsync:false
soundCategory_master:0.0
guiScale:2
overrideWidth:{w}
overrideHeight:{h}
''')
    (game/'offline.hosts').write_text('127.0.0.1 localhost\n')
    env = {k:v for k,v in os.environ.items() if k.upper() in {
        'WINDIR','SYSTEMROOT','SYSTEMDRIVE','COMSPEC','PATH','PATHEXT','PROCESSOR_ARCHITECTURE','NUMBER_OF_PROCESSORS'}}
    env.update(ALSOFT_DRIVERS='null',TEMP=str(lab/'temp'),TMP=str(lab/'temp'),
               APPDATA=str(game),LOCALAPPDATA=str(game),USERPROFILE=str(lab/'home'))
    command = [str(launcher),'-Xms384m','-Xmx2304m','-XX:ActiveProcessorCount=3',
        '-Dstdout.encoding=UTF-8','-Dstderr.encoding=UTF-8',
        '-Djava.awt.headless=true','-Djava.net.useSystemProxies=false','-Djdk.net.hosts.file='+str(game/'offline.hosts'),
        '-Duser.home='+str(lab/'home'),'-Djava.io.tmpdir='+str(lab/'temp'),
        '-Dorg.lwjgl.system.SharedLibraryExtractPath='+str(lab/'temp/natives'),
        '--enable-native-access=ALL-UNNAMED','-Dflymetothemcoo.devHooks=true','-Dlab.profile='+profile,
        '-Dlab.exchange='+os.getenv('LAB_EXCHANGE',''),
        '-cp',str(lab/'lib/*'),'net.fabricmc.loader.impl.launch.knot.KnotClient',
        '--username','AeroGuest' if guest else 'AeroLab','--uuid','f0a1ddc4-29fa-3027-a128-c46d3cbe90d3' if guest else '992755df-aee7-41b6-b911-30289781b9ee',
        '--accessToken','0','--version','26.2','--gameDir',str(game),'--assetsDir',str(lab/'assets'),
        '--assetIndex','32','--width',str(w),'--height',str(h),'--disableMultiplayer','--disableChat']
    if legacy:
        if not os.getenv('LAB_EXCHANGE'):
            raise ValueError('Use legacy.py for the isolated loopback pair')
        command.remove('--disableMultiplayer')
    print('Run:',name,flush=True)
    log = game/'client.log'
    with log.open('w',encoding='utf-8') as dest:
        proc = subprocess.Popen(command,cwd=game,env=env,stdout=dest,stderr=subprocess.STDOUT,
            stdin=subprocess.DEVNULL,creationflags=subprocess.CREATE_NO_WINDOW|subprocess.BELOW_NORMAL_PRIORITY_CLASS)
        print('Lab PID', proc.pid,flush=True)
        try:
            code = proc.wait(timeout=195)
        except subprocess.TimeoutExpired:
            proc.terminate()
            proc.wait()
            raise
    out = log.read_text(encoding='utf-8',errors='replace')
    print('Lab exit',code,flush=True)
    print('\n'.join(l for l in out.splitlines() if '[LAB]' in l)[-1600:],flush=True)
    if code or '[LAB] complete' not in out or '[LAB] FAILED' in out or 'GLFW_VISIBLE=0' not in out:
        print(out[-3500:],flush=True)
        raise SystemExit(1)
