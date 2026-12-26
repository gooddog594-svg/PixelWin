"""Check the actual upstream runtime without executing any guest code."""
import hashlib,sys,subprocess,zipfile,tarfile,io
from pathlib import Path
fixtures=Path(sys.argv[2]) if len(sys.argv)>2 else None
path=sys.argv[1]
h=hashlib.sha256()
with open(path,'rb') as f:
    for chunk in iter(lambda:f.read(1024*1024),b''):h.update(chunk)
assert h.hexdigest()=='a106e46f3da92263df269fcd1e2b4712b3a35f89e0aaa202e2b6821ab64a1fda'
sizes={
    'bin/wine':15800,'bin/wineserver':3471656,
    'lib/wine/i386-windows/ntdll.dll':843776,'lib/wine/aarch64-windows/ntdll.dll':1769472,
    'usr/lib/libevshim.so':14560,'usr/lib/libandroid-sysvshm.so':22272
}
components={
    'home/xuser/.wine/drive_c/windows/winhandler.exe':61376,
    'home/xuser/.wine/drive_c/windows/wfm.exe':259072,
    'usr/lib/libvulkan_wrapper.so':27317184,'usr/share/vulkan/icd.d/wrapper_icd.aarch64.json':140,
    'system32/d3d11.dll':3145742,'syswow64/d3d9.dll':3272718,
    'libwow64fex.dll':4526080,'libarm64ecfex.dll':5644288,
}
checked=set()
with zipfile.ZipFile(path) as z:
    for name,expected in {
        'imagefs.txz':['usr/lib/libevshim.so','usr/lib/libandroid-sysvshm.so'],
        'proton-9.0-arm64ec.txz':['bin/wine','bin/wineserver','lib/wine/aarch64-windows/notepad.exe','lib/wine/aarch64-windows/taskmgr.exe','lib/wine/aarch64-windows/winecfg.exe','lib/wine/aarch64-windows/ntdll.dll','lib/wine/i386-windows/ntdll.dll'],
        'proton-9.0-x86_64.txz':['bin/wine'],
        'proton-9.0-arm64ec_container_pattern.tzst':['.wine/drive_c/windows/system32'],
        'container_pattern_common.tzst':['home/xuser/.wine/drive_c/windows/wfm.exe','home/xuser/.wine/drive_c/windows/winhandler.exe'],
        'graphics_driver/wrapper.tzst':['usr/lib/libvulkan_wrapper.so','usr/share/vulkan/icd.d/wrapper_icd.aarch64.json'],
        'dxwrapper/dxvk-1.10.1.tzst':['system32/d3d11.dll','syswow64/d3d9.dll'],
        'fexcore/fexcore-2507.tzst':['libarm64ecfex.dll','libwow64fex.dll'],
        'box86_64/box64-0.3.7.tzst':['usr/bin/box64']
    }.items():
        with z.open('assets/'+name) as src:
            data=src if name.endswith('txz') else io.BytesIO(subprocess.check_output(['zstd','-dc'],input=src.read()))
            with tarfile.open(fileobj=data,mode='r|*') as archive:
                names={}
                for entry in archive:
                    key=entry.name.removeprefix('./').rstrip('/')
                    names[key]=(entry.size,entry.issym(),entry.isdir())
                    if key in expected and key in components:
                        assert entry.isfile() and entry.size==components[key] and key not in checked,(key,entry.size)
                        checked.add(key)
                        payload=archive.extractfile(entry).read()
                        print('Bundled digest',key,hashlib.sha256(payload).hexdigest(),flush=True)
                        if fixtures:
                            dest=fixtures/'components'/name/key
                            dest.parent.mkdir(parents=True,exist_ok=True)
                            dest.write_bytes(payload)
                    if key in sizes and name in ('imagefs.txz','proton-9.0-arm64ec.txz'):
                        assert entry.isfile() and entry.size==sizes[key]
                        payload=archive.extractfile(entry).read()
                        relative=('opt/proton-9.0-arm64ec/' if name.startswith('proton') else '')+key
                        print('Runtime digest',relative,hashlib.sha256(payload).hexdigest(),flush=True)
                        if fixtures:
                            dest=fixtures/relative
                            dest.parent.mkdir(parents=True,exist_ok=True)
                            dest.write_bytes(payload)
            for key in expected:
                assert key in names,(name,key,[p for p in names if p.endswith('/'+key)])
                size,link,directory=names[key]
                if key in sizes and name in ('imagefs.txz','proton-9.0-arm64ec.txz'):
                    assert size==sizes[key] and not link,(key,size)
                if not directory:
                    assert size>0 or link,(name,key,'empty')
                print('Checked',name,key,'link' if link else size,flush=True)
            print(name,len(names),'entries',flush=True)
assert checked==set(components),checked
print('Checked all eight bundled component sizes',flush=True)
