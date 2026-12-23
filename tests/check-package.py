"""Confirm the non-probe APK includes exactly the intended art and loop."""
from pathlib import Path
from zipfile import ZipFile
from hashlib import sha256
import struct
root=Path(__file__).resolve().parent.parent
with ZipFile(root/'圣诞之门.apk') as apk:
    assert apk.testzip() is None
    assets=root/'src/main/assets'
    names={'assets/'+p.name for p in assets.glob('*.glb')}
    assert names=={p for p in apk.namelist() if p.startswith('assets/') and p.endswith('.glb')}
    for key in sorted(names|{'res/raw/noel.ogg'}):
        data=apk.read(key)
        assert data==(root/'src/main'/key).read_bytes()
        print(key,sha256(data).hexdigest())
    for name in ('capsule_pop','ratchet'):
        key=f'res/raw/{name}.wav'
        wav=apk.read(key)
        assert wav==(root/'src/main'/key).read_bytes() and wav[:4]==b'RIFF'
        assert 4000<len(wav)<150000
    pos=data.rindex(b'OggS')
    granule=struct.unpack_from('<Q',data,pos+6)[0]
    sample_rate=struct.unpack_from('<I',data,data.index(b'\x01vorbis')+12)[0]
    assert sample_rate==48000 and granule==sample_rate*210
    print(len(names),'GLBs, audio',sample_rate,'Hz,',granule//sample_rate,'seconds')
