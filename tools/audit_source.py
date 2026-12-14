"""Conservative local secret/resource audit. Never prints matching secret material."""
from pathlib import Path
import re,json,zipfile
import xml.etree.ElementTree as ET
ROOT=Path(__file__).resolve().parents[1]
EXCLUDED={'node_modules','build','.gradle','.git','runtime','data','dist'}
PATTERNS={
 'private_key': re.compile(rb'-----BEGIN (?:RSA |EC )?PRIVATE KEY-----'),
 'google_api_key':re.compile(rb'AIza[0-9A-Za-z_\-]{35}'),
 'supabase_service_jwt':re.compile(rb'eyJ[A-Za-z0-9_\-]{50,}\.[A-Za-z0-9_\-]{50,}\.[A-Za-z0-9_\-]{20,}')
}
findings=[];count=0
for path in ROOT.rglob('*'):
 if not path.is_file() or any(part in EXCLUDED for part in path.relative_to(ROOT).parts) or path.suffix.lower() in {'.apk','.zip','.ttf','.png','.webp','.jar'}:continue
 if path.name=='.env':continue # private runtime configuration is never exported
 data=path.read_bytes();count+=1
 for kind,pattern in PATTERNS.items():
  if pattern.search(data):findings.append({'path':str(path.relative_to(ROOT)),'kind':kind})
apk=ROOT/'artifacts/BalMitraAI-debug.apk'
if apk.exists():
 with zipfile.ZipFile(apk) as z:
  for name in z.namelist():
   if name.endswith('.dex') or name.startswith('assets/'):
    data=z.read(name)
    for kind,pattern in PATTERNS.items():
     if pattern.search(data):findings.append({'path':'APK:'+name,'kind':kind})
sets=[]
for language in ['values','values-hi','values-mr']:
 tree=ET.parse(ROOT/f'android/app/src/main/res/{language}/strings.xml')
 sets.append({e.attrib['name'] for e in tree.getroot()})
missing=list((sets[0]|sets[1]|sets[2])-(sets[0]&sets[1]&sets[2]))
report={'scanned_files':count,'credential_findings':findings,'localized_string_count':len(sets[0]),'missing_translations':missing,'note':'Pattern scan is not a guarantee against all possible secret formats. No matching values are printed.'}
(ROOT/'artifacts/source-audit.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
print(json.dumps(report,indent=2));raise SystemExit(bool(findings or missing))
