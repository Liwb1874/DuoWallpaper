import urllib.request, zipfile, os, json, sys
root=os.getcwd(); tc=os.path.join(root,'toolchain'); os.makedirs(tc,exist_ok=True)
items=[
 ('jdk.zip','https://aka.ms/download-jdk/microsoft-jdk-17.0.13-windows-x64.zip'),
 ('build-tools.zip','https://dl.google.com/android/repository/build-tools_r36_windows.zip'),
 ('platform.zip','https://dl.google.com/android/repository/platform-36_r02.zip'),
]
for name,url in items:
    dst=os.path.join(tc,name)
    if os.path.exists(dst) and os.path.getsize(dst)>1000000:
        print('exists',name,os.path.getsize(dst),flush=True); continue
    print('download',name,url,flush=True)
    req=urllib.request.Request(url,headers={'User-Agent':'dsh-agent'})
    with urllib.request.urlopen(req,timeout=180) as r, open(dst,'wb') as f:
        total=int(r.headers.get('Content-Length') or 0); got=0
        while True:
            chunk=r.read(1024*1024)
            if not chunk: break
            f.write(chunk); got+=len(chunk)
            if got % (20*1024*1024) < 1024*1024:
                print('  progress',got,total,flush=True)
    print('downloaded',name,os.path.getsize(dst),flush=True)

for name in ['jdk.zip','build-tools.zip','platform.zip']:
    dst=os.path.join(tc,name); out=os.path.join(tc,name.replace('.zip',''))
    if not os.path.exists(out):
        print('extract',name,flush=True)
        with zipfile.ZipFile(dst) as z: z.extractall(out)
        print('extracted',name,flush=True)

def find(base, filename):
    for dp,dn,fn in os.walk(base):
        if filename in fn: return os.path.join(dp,filename)
    return None
java=find(os.path.join(tc,'jdk'),'java.exe')
aapt2=find(os.path.join(tc,'build-tools'),'aapt2.exe')
androidjar=find(os.path.join(tc,'platform'),'android.jar')
print('JAVA',java,flush=True); print('AAPT2',aapt2,flush=True); print('ANDROID_JAR',androidjar,flush=True)
open(os.path.join(tc,'paths.json'),'w').write(json.dumps({'java':java,'aapt2':aapt2,'androidjar':androidjar},indent=2))
print('DONE',flush=True)
