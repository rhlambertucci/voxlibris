"""Verify this device's original/repaged Opus independently with ffprobe + ffmpeg."""
import json, subprocess
from probe import adb, state, OUT
from lab import PACKAGE

current=state(); file_hash=current['hash']
manifest=json.loads(adb('exec-out','run-as',PACKAGE,'cat',f'files/audio/{file_hash}/segments.json'))
folder=OUT/'container-verification'; folder.mkdir(exist_ok=True)
rows=[]
for segment in manifest['segments']:
    identity=segment['sentence']; files=[]
    for name in [f's{identity}.ogg',f's{identity}.compact.ogg']:
        path=folder/name
        path.write_bytes(adb('exec-out','run-as',PACKAGE,'cat',f'files/audio/{file_hash}/{name}',binary=True))
        files.append(path)
    probes=[json.loads(subprocess.check_output(['ffprobe','-v','error','-show_packets','-show_format',
        '-show_entries','packet=data_hash:format=duration','-show_data_hash','sha256','-of','json',str(path)])) for path in files]
    pcm=[subprocess.check_output(['ffmpeg','-v','error','-i',str(path),'-f','hash','-hash','sha256','-']).decode().strip() for path in files]
    row={'sentence':identity,'original_bytes':files[0].stat().st_size,'compact_bytes':files[1].stat().st_size,
         'duration_ms':round(float(probes[0]['format']['duration'])*1000),
         'compact_duration_ms':round(float(probes[1]['format']['duration'])*1000),
         'packets_equal':probes[0]['packets']==probes[1]['packets'],'pcm_equal':pcm[0]==pcm[1],'decoded_sha256':pcm[0]}
    assert row['packets_equal'] and row['pcm_equal'] and row['duration_ms']==row['compact_duration_ms'],row
    rows.append(row)
result={'file_sha256':file_hash,'segments':rows,'seconds':sum(r['duration_ms'] for r in rows)/1000,
        'original_bytes':sum(r['original_bytes'] for r in rows),'compact_bytes':sum(r['compact_bytes'] for r in rows)}
result['original_file_kbps']=result['original_bytes']*8/result['seconds']/1000
result['compact_file_kbps']=result['compact_bytes']*8/result['seconds']/1000
(OUT/'container-verification.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print({key:value for key,value in result.items() if key!='segments'})
