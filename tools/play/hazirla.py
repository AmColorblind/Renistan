#!/usr/bin/env python3
"""Play surumunu hazirlar (deponun KOPYASI uzerinde; ana depo degismez).

GitHub APK'si erisilebilirlik BILDIRMEZ: internetten indirilip kurulan ve erisilebilirlik bildiren uygulamalari Google Play
Protect engelliyor (6 Aralik 2026, telefonda A-D testi). Play'den kurulan uygulamada bu engel yok; Play surumu kareyi
erisilebilirlik pencere goruntusunden alabilir (simge katmani goruntude yok; emulator testi U7).
Kullanim (depo kokunde): python3 tools/play/hazirla.py [--deneme]
  --deneme: telefonda denemek icin ayri paket (com.renkayirt.oyun.erisim, ad "RenkAyırt Erişim"); ana uygulamanin
            yanina kurulur, onu silmez. Play'e yuklenen surumde KULLANILMAZ (paket adi com.renkayirt.oyun kalmali).
"""
import os, shutil, sys

deneme = '--deneme' in sys.argv[1:]

root = os.getcwd()
src = os.path.join(root, 'tools', 'play')
pkg = os.path.join(root, 'app', 'src', 'main', 'java', 'com', 'renkayirt', 'oyun')
res = os.path.join(root, 'app', 'src', 'main', 'res')

shutil.copy(os.path.join(src, 'RenkErisimService.java'), pkg)
for sub in ('xml', 'values'):
    os.makedirs(os.path.join(res, sub), exist_ok=True)
shutil.copy(os.path.join(src, 'res', 'xml', 'renk_erisim.xml'), os.path.join(res, 'xml'))
vals = os.path.join(res, 'values', 'strings.xml')
assert not os.path.exists(vals), 'res/values/strings.xml zaten var: birlestirme gerekir'
shutil.copy(os.path.join(src, 'res', 'values', 'strings.xml'), vals)

man = os.path.join(root, 'app', 'src', 'main', 'AndroidManifest.xml')
m = open(man, encoding='utf-8').read()
service = '''        <service
            android:name=".RenkErisimService"
            android:exported="true"
            android:label="@string/erisim_ad"
            android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
            <intent-filter>
                <action android:name="android.accessibilityservice.AccessibilityService" />
            </intent-filter>
            <meta-data
                android:name="android.accessibilityservice"
                android:resource="@xml/renk_erisim" />
        </service>
    </application>'''
assert m.count('    </application>') == 1, 'manifest bicimi beklenmedik'
m = m.replace('    </application>', service, 1)
if deneme:
    assert 'android:label="RenkAyırt"' in m, 'manifest etiketi bulunamadi'
    m = m.replace('android:label="RenkAyırt"', 'android:label="RenkAyırt Erişim"', 1)
open(man, 'w', encoding='utf-8').write(m)
paket = 'com.renkayirt.oyun'
if deneme:
    gp = os.path.join(root, 'app', 'build.gradle')
    g = open(gp, encoding='utf-8').read()
    assert "applicationId 'com.renkayirt.oyun'" in g, 'applicationId bulunamadi'
    paket += '.erisim'
    g = g.replace("applicationId 'com.renkayirt.oyun'", "applicationId '%s'" % paket, 1)
    open(gp, 'w', encoding='utf-8').write(g)
print('play hazir: erisilebilirlik servisi eklendi (%s)' % paket)
