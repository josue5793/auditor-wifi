#!/usr/bin/env python3
"""Compila Auditor WiFi sin Gradle: aapt2 + kotlinc/javac + d8 + zipalign + apksigner."""
import os, pathlib, shutil, subprocess, sys, zipfile
import xml.etree.ElementTree as ET
ROOT=pathlib.Path(__file__).resolve().parent.parent
MB=ROOT/'manual-build'; DEPS=MB/'deps'; OUT=MB/'out'
TOOLS=pathlib.Path.home()/'workspace/tools'
JDK=next(TOOLS.glob('jdk-*')); BT=TOOLS/'android-sdk/build-tools/35.0.0'
ANDROID_JAR=TOOLS/'android-sdk/platforms/android-35/android.jar'
KOTLINC=TOOLS/'kotlinc/bin/kotlinc'
APP_ID='mx.cev.auditorwifi'; VERSION_CODE='4'; VERSION_NAME='0.1.3'
AND='{http://schemas.android.com/apk/res/android}'
def run(cmd,**kw):
    print('+',' '.join(str(c) for c in cmd)[:300],flush=True)
    subprocess.run([str(c) for c in cmd],check=True,**kw)
def main():
    if OUT.exists(): shutil.rmtree(OUT)
    (OUT/'aar').mkdir(parents=True); (OUT/'flat').mkdir(); (OUT/'gen').mkdir(); (OUT/'classes').mkdir(); (OUT/'dex').mkdir()
    jars=[]; res_dirs=[ROOT/'app/src/main/res']; packages=[]; lib_manifests=[]; native=[]; assets=[]
    for dep in sorted(DEPS.iterdir()):
        if dep.suffix=='.jar': jars.append(dep)
        elif dep.suffix=='.aar':
            d=OUT/'aar'/dep.stem; d.mkdir()
            with zipfile.ZipFile(dep) as z: z.extractall(d)
            if (d/'classes.jar').exists(): jars.append(d/'classes.jar')
            jars += [j for j in sorted((d/'libs').glob('*.jar')) if j.name!='lint.jar'] if (d/'libs').exists() else []
            if (d/'res').exists() and any((d/'res').rglob('*.*')): res_dirs.append(d/'res')
            if (d/'AndroidManifest.xml').exists():
                lib_manifests.append(d/'AndroidManifest.xml')
                pkg=ET.parse(d/'AndroidManifest.xml').getroot().get('package')
                if pkg and pkg!=APP_ID: packages.append(pkg)
            if (d/'jni').exists(): native += [p for p in (d/'jni').rglob('*.so')]
            if (d/'assets').exists(): assets += [p for p in (d/'assets').rglob('*') if p.is_file()]
    jars.append(TOOLS/'kotlinc/lib/kotlin-stdlib.jar')
    # Fusionar manifiestos de librerias en el de la app
    ET.register_namespace('android','http://schemas.android.com/apk/res/android')
    ET.register_namespace('tools','http://schemas.android.com/tools')
    tree=ET.parse(ROOT/'app/src/main/AndroidManifest.xml'); man=tree.getroot()
    man.set('package',APP_ID); man.set(AND+'versionCode',VERSION_CODE); man.set(AND+'versionName',VERSION_NAME)
    app=man.find('application')
    existing={(el.tag,el.get(AND+'name')) for el in man.iter()}
    for lm in lib_manifests:
        try: lroot=ET.parse(lm).getroot()
        except Exception: continue
        for el in lroot:
            if el.tag=='uses-sdk': continue
            if el.tag=='application':
                for child in el:
                    key=(child.tag,child.get(AND+'name'))
                    if key not in existing:
                        # Resolver nombres relativos de la libreria
                        nm=child.get(AND+'name')
                        pkg=lroot.get('package')
                        if nm and nm.startswith('.') and pkg: child.set(AND+'name',pkg+nm)
                        auth=child.get(AND+'authorities')
                        if auth: child.set(AND+'authorities',auth.replace('${applicationId}',APP_ID))
                        app.append(child); existing.add(key)
            else:
                key=(el.tag,el.get(AND+'name'))
                if key not in existing: man.insert(list(man).index(app),el); existing.add(key)
    for el in man.iter():
        for k,v in list(el.attrib.items()):
            if '${applicationId}' in v: el.set(k,v.replace('${applicationId}',APP_ID))
    merged=OUT/'AndroidManifest.xml'; tree.write(merged,xml_declaration=True,encoding='utf-8')
    # aapt2 compile + link
    flats=[]
    for i,rd in enumerate(res_dirs):
        flat=OUT/'flat'/f'res{i}.zip'
        run([BT/'aapt2','compile','--dir',rd,'-o',flat]); flats.append(flat)
    unsigned=OUT/'app-unsigned.apk'
    cmd=[BT/'aapt2','link','-o',unsigned,'-I',ANDROID_JAR,'--manifest',merged,
         '--min-sdk-version','26','--target-sdk-version','35','--version-code',VERSION_CODE,
         '--version-name',VERSION_NAME,'--java',OUT/'gen','--auto-add-overlay']
    if packages: cmd += ['--extra-packages',':'.join(sorted(set(packages)))]
    cmd += flats
    run(cmd)
    # BuildConfig
    bc=OUT/'gen/mx/cev/auditorwifi/BuildConfig.java'; bc.parent.mkdir(parents=True,exist_ok=True)
    bc.write_text(f'''package mx.cev.auditorwifi;
public final class BuildConfig {{
  public static final boolean DEBUG = false;
  public static final String APPLICATION_ID = "{APP_ID}";
  public static final String BUILD_TYPE = "release";
  public static final int VERSION_CODE = {VERSION_CODE};
  public static final String VERSION_NAME = "{VERSION_NAME}";
  public static final String GITHUB_OWNER = "josue5793";
  public static final String GITHUB_REPO = "auditor-wifi";
}}
''')
    cp=':'.join(str(j) for j in jars+[ANDROID_JAR])
    java_srcs=[str(p) for p in (OUT/'gen').rglob('*.java')]
    run([JDK/'bin/javac','-source','17','-target','17','-cp',cp,'-d',OUT/'classes']+java_srcs)
    kt_srcs=[str(p) for p in (ROOT/'app/src/main/java').rglob('*.kt')]
    compiler_cp=':'.join(str(x) for x in [TOOLS/'kotlin-compiler-embeddable-2.0.21.jar',TOOLS/'trove4j.jar',
        TOOLS/'kotlinc/lib/kotlin-stdlib.jar',TOOLS/'kotlinc/lib/annotations-13.0.jar',
        DEPS/'kotlinx-coroutines-core-jvm-1.9.0.jar'])
    run([JDK/'bin/java','-cp',compiler_cp,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
         '-no-stdlib','-no-reflect','-jvm-target','17','-cp',cp+':'+str(OUT/'classes'),
         '-Xplugin='+str(TOOLS/'compose-compiler-plugin-2.0.21.jar'),
         '-d',OUT/'classes']+kt_srcs)
    # d8: clases propias + dependencias
    own_jar=OUT/'own-classes.jar'
    run([JDK/'bin/jar','cf',own_jar,'-C',OUT/'classes','.'])
    run([BT/'d8','--release','--min-api','26','--lib',ANDROID_JAR,'--output',OUT/'dex',own_jar]+jars,env={**os.environ,'JAVA_TOOL_OPTIONS':'-Xmx4G'})
    # Empaquetar dex, assets, nativas y servicios en la APK de recursos
    with zipfile.ZipFile(unsigned,'a',zipfile.ZIP_DEFLATED) as z:
        names=set(z.namelist())
        for dex in sorted((OUT/'dex').glob('*.dex')): z.write(dex,dex.name)
        for so in native:
            arc='lib/'+str(so.relative_to(so.parents[1])) if False else 'lib/'+so.parent.name+'/'+so.name
            if arc not in names: z.write(so,arc,compress_type=zipfile.ZIP_STORED)
        for a in assets:
            arc='assets/'+a.name
            if arc not in names: z.write(a,arc)
        services={}
        for j in jars:
            try:
                with zipfile.ZipFile(j) as zj:
                    for n in zj.namelist():
                        if n.startswith('META-INF/services/'):
                            services.setdefault(n,set()).update(zj.read(n).decode(errors='ignore').splitlines())
            except Exception: pass
        for n,lines in services.items():
            if n not in names: z.writestr(n,'\n'.join(sorted(l for l in lines if l.strip()))+'\n')
    aligned=OUT/'app-aligned.apk'
    run([BT/'zipalign','-p','-f','4',unsigned,aligned])
    keystore=os.environ.get('ANDROID_KEYSTORE_PATH','/tmp/auditor-wifi-release.keystore')
    pass_file=os.environ.get('ANDROID_KEYSTORE_PASS_FILE','/tmp/keystore-pass.txt')
    final=ROOT/f'auditor-wifi-v{VERSION_NAME}.apk'
    pass2=OUT/'signer-pass.txt'; pw=pathlib.Path(pass_file).read_text().strip(); pass2.write_text(pw+'\n'+pw+'\n')
    run([BT/'apksigner','sign','--ks',keystore,'--ks-key-alias',os.environ.get('ANDROID_KEY_ALIAS','auditor-wifi'),
         '--ks-pass','file:'+str(pass2),'--key-pass','file:'+str(pass2),'--out',final,aligned])
    run([BT/'apksigner','verify','--verbose','--print-certs',final])
    run([BT/'aapt2','dump','badging',final])
    print('APK FINAL:',final,final.stat().st_size,'bytes')
if __name__=='__main__': main()
