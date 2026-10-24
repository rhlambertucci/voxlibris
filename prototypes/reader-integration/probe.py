"""DISCARDABLE adb driver and evidence capture; never supplies the reader's verdict."""
import argparse, json, subprocess, time, re, sys
from pathlib import Path
from lab import ROOT, ADB, PACKAGE

OUT = ROOT / 'local'
OUT.mkdir(exist_ok=True)
sys.stdout.reconfigure(encoding='utf-8')

def adb(*args, binary=False):
    data = subprocess.check_output([str(ADB), *map(str,args)])
    return data if binary else data.decode('utf-8',errors='replace')

def state():
    return json.loads(adb('exec-out','run-as',PACKAGE,'cat','files/state.json'))

def command(name, **values):
    args=['shell','am','start','-n',PACKAGE+'/.MainActivity','--es','command',name]
    for key,value in values.items():
        args += ['--ef' if isinstance(value,float) else '--ei' if isinstance(value,int) else '--es',key,str(value)]
    return adb(*args)

def memory():
    processes=adb('shell','dumpsys','activity','processes')
    rows=[]
    for record in re.split(r'\n\s*\*APP\* ',processes):
        if 'packageList={'+PACKAGE+'}' not in record: continue
        match=re.search(r'ProcessRecord\{\S+ (\d+):([^\r\n}]+)',record)
        if not match: continue
        details=adb('shell','dumpsys','meminfo',match[1])
        total=re.search(r'TOTAL PSS:\s*(\d+)',details)
        if total: rows.append({'pid':int(match[1]),'process':match[2], 'pss_kb':int(total[1])})
    return {'wall_ms':int(time.time()*1000),'processes':rows,'sum_pss_kb':sum(row['pss_kb'] for row in rows)}

def capture(name):
    folder=OUT/name; folder.mkdir(exist_ok=True)
    (folder/'screen.png').write_bytes(adb('exec-out','screencap','-p',binary=True))
    (folder/'state.json').write_text(json.dumps(state(),ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    (folder/'meminfo.txt').write_text(adb('shell','dumpsys','meminfo',PACKAGE),encoding='utf-8')
    (folder/'events.jsonl').write_bytes(adb('exec-out','run-as',PACKAGE,'cat','files/events.jsonl',binary=True))
    (folder/'memory-processes.json').write_text(json.dumps(memory(),indent=2)+'\n',encoding='utf-8')
    print(folder)

if __name__=='__main__':
    p=argparse.ArgumentParser(); p.add_argument('action',choices=['status','command','capture','wait'])
    p.add_argument('name',nargs='?',default='capture'); p.add_argument('--args',default='{}')
    a=p.parse_args()
    if a.action=='status': print(json.dumps(state(),ensure_ascii=False,indent=2))
    elif a.action=='command': print(command(a.name,**json.loads(a.args)))
    elif a.action=='capture': capture(a.name)
    else:
        # One bounded wait, suitable for preparing a short excerpt; call again if still busy.
        deadline=time.monotonic()+45
        while time.monotonic()<deadline:
            current=state()
            if not current.get('busy'): break
            time.sleep(2)
        print(json.dumps(current,ensure_ascii=False,indent=2))
