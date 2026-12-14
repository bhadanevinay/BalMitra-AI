from pathlib import Path
import hashlib,json,zipfile
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'artifacts';OUT.mkdir(exist_ok=True)
apk=OUT/'BalMitraAI-debug.apk'
metadata={'package':'in.balmitra.ai','versionName':'0.1.0-demo','versionCode':1,'minSdk':24,'targetSdk':36,'file':apk.name,'bytes':apk.stat().st_size,'sha256':hashlib.sha256(apk.read_bytes()).hexdigest(),'signing':'Android debug; development only','mode':'synthetic offline demo'}
(OUT/'apk-metadata.json').write_text(json.dumps(metadata,indent=2),encoding='utf-8')
(OUT/'BalMitraAI-debug.apk.sha256').write_text(f'{metadata["sha256"]}  {apk.name}\n',encoding='ascii')
allowed={'android','backend','infra','assets','docs','tools'}
rootfiles={'README.md','prompt.md','.env.example','.gitignore','firebase.json','render.yaml'}
excluded={'node_modules','build','.gradle','.git','.idea','runtime','data','dist','__pycache__'}
count=0
with zipfile.ZipFile(OUT/'BalMitraAI-source.zip','w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
 for p in ROOT.rglob('*'):
  if not p.is_file():continue
  parts=p.relative_to(ROOT).parts
  if parts[0] not in allowed and str(p.relative_to(ROOT)) not in rootfiles:continue
  if any(c in excluded for c in parts) or p.name in {'.env','local.properties','google-services.json'} or p.suffix in {'.log','.jks','.keystore','.hprof'}:continue
  z.write(p,p.relative_to(ROOT));count+=1
print(json.dumps(metadata,indent=2));print(f'Packaged {count} source files; no private configuration, build cache, runtime or credentials.')
