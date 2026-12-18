import urllib.request, xml.etree.ElementTree as ET, pathlib, re, sys
NS={'m':'http://maven.apache.org/POM/4.0.0'}
REPOS=['https://dl.google.com/dl/android/maven2/','https://repo1.maven.org/maven2/','https://repo.maven.apache.org/maven2/']
OUT=pathlib.Path(__file__).parent/'deps'; OUT.mkdir(exist_ok=True)
cache={}
def fetch(path):
    if path in cache: return cache[path]
    for repo in REPOS:
        try:
            req=urllib.request.Request(repo+path,headers={'User-Agent':'Mozilla/5.0'})
            data=urllib.request.urlopen(req,timeout=30).read(); cache[path]=data; return data
        except Exception as e: last=e
    raise RuntimeError(f'No se pudo descargar {path}: {last}')
def pom_path(g,a,v): return f"{g.replace('.','/')}/{a}/{v}/{a}-{v}.pom"
def text(el,tag):
    x=el.find(f'm:{tag}',NS); return x.text.strip() if x is not None and x.text else ''
def parse_pom(g,a,v,depth=0):
    root=ET.fromstring(fetch(pom_path(g,a,v)))
    props={}
    parent=root.find('m:parent',NS)
    managed={}
    if parent is not None and depth<5:
        pg,pa,pv=text(parent,'groupId'),text(parent,'artifactId'),text(parent,'version')
        try:
            pp,pm,_=parse_pom(pg,pa,pv,depth+1); props.update(pp); managed.update(pm)
        except Exception as e: print('parent omitido',pg,pa,pv,e)
    props.update({'project.groupId':g,'project.artifactId':a,'project.version':v,'pom.groupId':g,'pom.version':v})
    pel=root.find('m:properties',NS)
    if pel is not None:
        for c in pel: props[c.tag.split('}')[-1]]=c.text.strip() if c.text else ''
    def subst(s):
        for _ in range(5):
            s=re.sub(r'\$\{([^}]+)\}',lambda m:props.get(m.group(1),m.group(0)),s or '')
        return s
    dm=root.find('m:dependencyManagement/m:dependencies',NS)
    if dm is not None:
        for d in dm.findall('m:dependency',NS):
            dg,da,dv=subst(text(d,'groupId')),subst(text(d,'artifactId')),subst(text(d,'version'))
            scope,typ=text(d,'scope'),text(d,'type')
            if scope=='import' and typ=='pom' and depth<5:
                try:
                    _,im,_=parse_pom(dg,da,dv,depth+1); managed.update(im)
                except Exception as e: print('bom omitido',dg,da,dv,e)
            elif dv: managed[(dg,da)]=dv
    deps=[]
    del_ = root.find('m:dependencies',NS)
    if del_ is not None:
        for d in del_.findall('m:dependency',NS):
            dg,da=subst(text(d,'groupId')),subst(text(d,'artifactId'))
            dv=subst(text(d,'version')) or managed.get((dg,da),'')
            scope=text(d,'scope') or 'compile'; typ=text(d,'type') or 'jar'; opt=text(d,'optional')
            if scope in ('test','provided','system') or opt=='true' or not dv or '${' in dv: continue
            deps.append((dg,da,dv,typ))
    return props,managed,deps

initial=[('androidx.activity','activity-compose','1.9.3'),('androidx.core','core-ktx','1.15.0'),
('androidx.lifecycle','lifecycle-runtime-ktx','2.8.7'),('org.jetbrains.kotlinx','kotlinx-coroutines-android','1.9.0')]
_,bom,_=parse_pom('androidx.compose','compose-bom','2024.12.01')
for a in ['ui','ui-graphics','material3']:
    initial.append(('androidx.compose.ui' if a!='material3' else 'androidx.compose.material3',a,bom[('androidx.compose.ui' if a!='material3' else 'androidx.compose.material3',a)]))
initial.append(('androidx.compose.material','material-icons-extended',bom[('androidx.compose.material','material-icons-extended')]))
print('iniciales',initial)
seen={}; queue=list(initial)
while queue:
    g,a,v=queue.pop(0)
    if (g,a) in seen: continue
    seen[(g,a)]=v
    try: _,_,deps=parse_pom(g,a,v)
    except Exception as e: print('POM fallo',g,a,v,e); continue
    for dg,da,dv,typ in deps:
        if (dg,da) not in seen: queue.append((dg,da,dv))
print('resueltas',len(seen))
lines=[]
for (g,a),v in sorted(seen.items()):
    base=f"{g.replace('.','/')}/{a}/{v}/{a}-{v}"
    got=None
    for ext in ('aar','jar'):
        try:
            data=fetch(f'{base}.{ext}'); fn=OUT/f'{a}-{v}.{ext}'; fn.write_bytes(data); got=fn; break
        except Exception: pass
    if got: lines.append(f'{g}:{a}:{v} {got.name} {got.stat().st_size}')
    else: lines.append(f'{g}:{a}:{v} FALLO')
    print(lines[-1])
(OUT/'deps.txt').write_text('\n'.join(lines)+'\n')
