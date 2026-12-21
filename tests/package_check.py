import sys, zipfile, struct
with zipfile.ZipFile(sys.argv[1]) as apk:
    assert apk.testzip() is None
    names=apk.namelist()
    libraries=[n for n in names if n.startswith('lib/') and n.endswith('.so')]
    assert 'lib/arm64-v8a/libwinlator.so' in libraries
    for name in libraries:
        data=apk.read(name)
        assert name.startswith('lib/arm64-v8a/') and data[:5]==b'\x7fELF\x02' and struct.unpack_from('<H',data,18)[0]==183,name
    probe=apk.read('assets/PixelProbe.exe')
    offset=struct.unpack_from('<I',probe,60)[0]
    assert probe[offset:offset+6]==b'PE\x00\x00\x64\x86'
    assert b'D3D11CreateDevice' in probe
    dex=b''.join(apk.read(n) for n in names if n.endswith('.dex'))
    for cls in ['LiteActivity','XServerDisplayActivity','core/Transfer','core/RuntimeStore',
                'core/StartupCheck','core/RuntimeRepair','core/RuntimeFiles','core/WineDrive','core/SteamLibrary','SessionStats']:
        assert ('Lcom/winlator/cmod/'+cls+';').encode() in dex
    assert not any(n.lower().endswith(('.iso','.jks','steamsetup.exe')) for n in names)
    print(len(libraries),'AArch64 libraries, DEX classes, x64 D3D11 probe and CRC checks passed')
