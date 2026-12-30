#!/usr/bin/env python3
"""Actual screen recording of Google's private testing splits of Play code 26 in a clean emulator.
No mocked UI, synthetic screenshots, injected app state, user accounts or books.
Video is retained only after the actual foreground service and notification
are observed. Failure retains diagnostic UI separately, not a purported proof.
"""
import os, re, subprocess, sys, time, pathlib, xml.etree.ElementTree as ET
api=int(sys.argv[1])
assert api in (34,35)
temp=pathlib.Path(os.environ['RUNNER_TEMP'])
out=temp/f'fgs-proof-{api}'
out.mkdir(exist_ok=True)
package='com.tifloacosta.app'
activity=package+'/com.tifloacosta.nativeprototype.NativePrototypeActivity'
doc='TifloAcosta export demonstration'
def adb(*args,timeout=35,check=True):
    result=subprocess.run(['adb',*map(str,args)],check=False,timeout=timeout,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    output=result.stdout.decode(errors='replace')
    if check and result.returncode:
        print('ADB error:',output.strip(),flush=True)
        result.check_returncode()
    return output
def shell(*args,**kw): return adb('shell',*args,**kw)
def snap():
    shell('uiautomator','dump','/sdcard/fgs-demo-ui.xml',timeout=30)
    raw=adb('exec-out','cat','/sdcard/fgs-demo-ui.xml')
    (out/'last-ui.xml').write_text(raw)
    return ET.fromstring(raw)
def label(x):
    # Some Android system buttons repeat the same text as contentDescription,
    # for example notification action "Cancel". Preserve one unique label.
    values=[x.get('text','').strip(),x.get('content-desc','').strip()]
    return ' '.join(dict.fromkeys(v for v in values if v))
def labels(root):
    return [(x,label(x)) for x in root.iter('node') if label(x) and x.get('enabled')!='false']
def tap_node(x):
    bounds=re.findall(r'\d+',x.get('bounds',''))
    assert len(bounds)==4
    a,b,c,d=map(int,bounds)
    assert c>a and d>b
    shell('input','tap',(a+c)//2,(b+d)//2)
    time.sleep(.65)
def find(pattern, seconds=22, scroll=False, required=True):
    regex=re.compile(pattern,re.I)
    end=time.monotonic()+seconds
    last=[]
    attempted_scroll=0
    while time.monotonic()<end:
        try:
            root=snap(); last=labels(root)
            hits=[(x,l) for x,l in last if regex.search(l)]
            if hits:
                x,l=hits[0]
                print('Observed control:',l[:160],flush=True)
                return x
        except (ET.ParseError,subprocess.CalledProcessError,subprocess.TimeoutExpired): pass
        if scroll and attempted_scroll<5:
            shell('input','swipe',width//2,int(height*.82),width//2,int(height*.25),450)
            attempted_scroll+=1
        time.sleep(.75)
    if required:
        raise RuntimeError(f'Cannot locate {pattern}: {[l[:120] for x,l in last][:20]}')
def tap(pattern,**kwargs):
    x=find(pattern,**kwargs)
    if x is not None: tap_node(x); return True
    return False
def screenshot(name):
    with open(out/name,'wb') as f: subprocess.run(['adb','exec-out','screencap','-p'],stdout=f,check=True)
def active_service():
    raw=shell('dumpsys','activity','services',package)
    record='NativeReaderConversionService'
    if record not in raw or 'isForeground=true' not in raw: return None
    # Inspect the specific ServiceRecord rather than a different playback service.
    block=next((x for x in re.split(r'(?m)^\s*\* ServiceRecord',raw) if record in x.splitlines()[0] and 'isForeground=true' in x),None)
    if block is None: return None
    # dumpsys reports an actual type mask; require the declared conversion type
    # when the Android version exposes it.
    mask=re.search(r'(?:mForegroundServiceType|foregroundServiceType)=(0x[0-9a-f]+|[0-9]+)',block,re.I)
    expected=1 if api==34 else 8192
    if mask:
        value=int(mask.group(1),0)
        if value!=expected: raise RuntimeError(f'Unexpected foreground service type {value} on API {api}')
    (out/'foreground-service.txt').write_text(block)
    return block
rec=None
try:
    assert shell('getprop','ro.build.version.sdk').strip()==str(api)
    size=shell('wm','size')
    width,height=map(int,re.findall(r'(\d+)x(\d+)',size)[-1])
    shell('settings','put','system','show_touches','1')
    shell('settings','put','system','screen_off_timeout','600000')
    # Deliberately generated neutral test document, not a user's private file.
    para=('This is an instructional demonstration of the accessible TifloLector application. '
          'A reader may convert a document to spoken audio, continue with another task, and cancel the conversion from the notification. ')
    p=temp/'TifloAcosta-export-demonstration.txt'
    p.write_text('\n\n'.join(f'Paragraph {i}. {para}' for i in range(1,301)),encoding='utf-8')
    # Google-generated, signed local testing splits from the same Play bundle.
    # No app or Play-protection settings are changed.
    parts=[temp/'fgs26-package'/name for name in ('base.apk','config.x86_64.apk','config.xxhdpi.apk','config.en.apk')]
    assert all(part.is_file() for part in parts)
    adb('install-multiple','-r',*parts,timeout=160)
    installed=shell('dumpsys','package',package)
    assert re.search(r'versionCode=26\b',installed) and 'versionName=1.8.0' in installed
    shell('pm','grant',package,'android.permission.POST_NOTIFICATIONS')
    shell('input','keyevent','KEYCODE_WAKEUP')
    shell('wm','dismiss-keyguard',check=False)
    # External storage may not have mounted when the emulator runner first
    # sees sys.boot_completed. Wait after installation/unlock and retry the
    # real push, including ADB's error output, rather than assuming mkdir worked.
    destination='/sdcard/Download/TifloAcosta-export-demonstration.txt'
    deadline=time.monotonic()+75
    while True:
        try:
            shell('mkdir','-p','/sdcard/Download')
            print(adb('push',p,destination),flush=True)
            shell('test','-s',destination)
            break
        except (subprocess.CalledProcessError,subprocess.TimeoutExpired):
            if time.monotonic()>=deadline: raise
            time.sleep(3)
    shell('am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE','-d','file://'+destination,check=False)
    shell('am','start','-W','-n',activity,'--es','tifloacosta-open-section','reader',timeout=45)
    # A slow fresh emulator may show a Pixel Launcher ANR. Dismiss only
    # that system launcher dialog, then try the real app launch once.
    launcher=find(r"Pixel Launcher isn't responding",seconds=5,required=False)
    if launcher is not None:
        tap(r'^Close app$',seconds=10)
        shell('am','start','-W','-n',activity,'--es','tifloacosta-open-section','reader',timeout=45)
    tap(r'^Import$|^Importar$',seconds=55)
    tap(r'^Files$|^Archivos$')
    # Android document picker. Select the local file from Downloads.
    # The Android 15 DocumentsUI also exposes "Preview the file ..." in
    # a neighboring control. Match the actual file row, never its preview.
    item=r'^TifloAcosta[- ]export[- ]demonstration(?:\.txt)?(?:$|[., ])'
    if not tap(item,seconds=8,required=False):
        tap(r'Open from|Show roots|Abrir desde|Mostrar raíces|Navigate up',seconds=15)
        tap(r'^Downloads$|^Descargas$',seconds=15)
        tap(item,seconds=20)
    # Some document-picker versions require an explicit Open after selection.
    try:
        picker_still_open=any('documentsui' in x.get('package','') for x in snap().iter('node'))
    except Exception: picker_still_open=False
    if picker_still_open:
        tap(r'^Open$|^Abrir$|^Select$|^Seleccionar$',seconds=8)
    # Record the book selection and conversion workflow itself, not just
    # Generate. Ensure the actual imported library item is present first.
    book=find(item,seconds=40,scroll=True)
    rec=subprocess.Popen(['adb','shell','screenrecord','--bit-rate','5000000','--time-limit','180','/sdcard/fgs26-proof.mp4'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
    time.sleep(2)
    tap_node(book)
    # In the menu presentation a book tap opens a menu; in the adjustable
    # presentation a tap opens the book directly.
    tap(r'^Open$|^Abrir$',seconds=4,required=False)
    tap(r'^Convert to audio or DAISY$|^Convertir a audio o DAISY$',scroll=True,seconds=35)
    # Reader tool page may have a second explicit export button.
    tap(r'^Convert to audio or DAISY$|^Convertir a audio o DAISY$',seconds=5,required=False)
    gen=find(r'^Generate$|^Generar$',scroll=True,seconds=35)
    screenshot('before-generate.png')
    # The exact UI and visible finger indicators are recorded. No video
    # manipulation, no mock or test-only app service.
    tap_node(gen)
    end=time.monotonic()+18
    running=None
    while time.monotonic()<end:
        running=active_service()
        if running: break
        time.sleep(.3)
    if not running: raise RuntimeError('No real foreground conversion service observed after Generate')
    screenshot('generation-active.png')
    # Moving to the ordinary device settings screen proves foreground-service
    # behavior while a different application is in front, avoiding a cold
    # Pixel Launcher ANR. The notification remains user-accessible.
    shell('am','start','-a','android.settings.SETTINGS')
    time.sleep(.8)
    running=active_service()
    if not running: raise RuntimeError('Conversion ended before leaving app; no background proof')
    shell('cmd','statusbar','expand-notifications')
    time.sleep(1.5)
    notification=find(r'Audio conversions|Conversiones de audio',seconds=10)
    screenshot('background-notification.png')
    if not active_service(): raise RuntimeError('Foreground service ended before notification proof')
    # Show that the user may stop the running task from the visible notification.
    if not tap(r'^Cancel(?: Cancel)?$|^Cancelar(?: Cancelar)?$',seconds=3,required=False):
        bounds=list(map(int,re.findall(r'\d+',notification.get('bounds',''))))
        if len(bounds)!=4: raise RuntimeError('No valid notification bounds')
        a,b,c,d=bounds
        shell('input','swipe',(a+c)//2,(b+d)//2,(a+c)//2,min(height-80,(b+d)//2+int(height*.28)),500)
        tap(r'^Cancel(?: Cancel)?$|^Cancelar(?: Cancelar)?$',seconds=10)
    end=time.monotonic()+10
    while time.monotonic()<end and active_service(): time.sleep(.5)
    if active_service(): raise RuntimeError('Cancel did not stop foreground service')
    time.sleep(3)
    shell('pkill','-INT','screenrecord',check=False)
    rec.wait(timeout=20); rec=None
    adb('pull','/sdcard/fgs26-proof.mp4',out/'demo.mp4',timeout=120)
    video=out/'demo.mp4'
    if video.stat().st_size<100000: raise RuntimeError('Screen recording is too short or empty')
    (out/'verified.txt').write_text(f'Actual installed Google Play signed private testing splits of TifloAcosta 1.8.0 code 26, Android API {api}. User-visible Generate, active service outside app, notification and Cancel, service stopped. Synthetic test document.\n')
    print((out/'verified.txt').read_text())
except BaseException:
    try:screenshot('failure.png')
    except Exception:pass
    if rec:
        shell('pkill','-INT','screenrecord',check=False)
        try:rec.wait(timeout=15)
        except Exception:rec.kill()
    raise
