#!/usr/bin/env python3
"""Ayri DENEY uygulamasi hazirlar (CI'da, deponun KOPYASI uzerinde calisir; ana uygulamaya dokunmaz).

Ana uygulama erisilebilirlik servisi bildirmez: internetten indirilip dosya yoneticisiyle kurulan ve erisilebilirlik
bildiren uygulamalari Play Protect engelleyebiliyor (29 Kas 2026: "Uygulama yuklenmedi"). Bu yuzden deney ayri bir
uygulama kimligiyle (com.renkayirt.oyun.deney) derlenir: kurulmazsa ana uygulama etkilenmez.

Deney sorusu: erisilebilirlik servisi on plandaki uygulamanin penceresini (takeScreenshotOfWindow, Android 14+)
bizim simge katmanimiz OLMADAN alabiliyor mu? Alabilirse simgeler kendi kendini olcmez (geri besleme biter).
Kullanim: python3 tools/deney/hazirla.py  (depo kokunde)
"""
import os, shutil, sys

# Varyant (kurulum engelinin nedenini bulmak icin; her biri ayri paket adi, yan yana kurulabilir):
#   A: yalniz paket adi ve etiket degisir (servis yok, kaynak yok)
#   B: A + res/ (strings, xml) + servis sinifi (manifestte servis YOK)
#   C: B + manifestte erisilebilirlik servisi, en sade ayar (ekran goruntusu / pencere icerigi izni YOK)
#   D: tam deney (varsayilan; ekran goruntusu + pencere icerigi izni, isAccessibilityTool)
var = (sys.argv[1] if len(sys.argv) > 1 else 'D').upper()
assert var in ('A', 'B', 'C', 'D'), 'varyant A/B/C/D'
suffix = '.deney' if var == 'D' else '.deney' + var.lower()
label = 'RenkAyırt Deney' if var == 'D' else 'Deney ' + var

root = os.getcwd()
src = os.path.join(root, 'tools', 'deney')
pkg = os.path.join(root, 'app', 'src', 'main', 'java', 'com', 'renkayirt', 'oyun')
res = os.path.join(root, 'app', 'src', 'main', 'res')

if var in ('B', 'C', 'D'):
    shutil.copy(os.path.join(src, 'AccessProbeService.java'), pkg)
    for sub in ('xml', 'values'):
        os.makedirs(os.path.join(res, sub), exist_ok=True)
    shutil.copy(os.path.join(src, 'res', 'xml', 'access_probe.xml'), os.path.join(res, 'xml'))
    shutil.copy(os.path.join(src, 'res', 'values', 'strings.xml'), os.path.join(res, 'values'))
if var == 'C':
    open(os.path.join(res, 'xml', 'access_probe.xml'), 'w', encoding='utf-8').write(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:accessibilityEventTypes="typeWindowStateChanged"\n'
        '    android:accessibilityFeedbackType="feedbackGeneric"\n'
        '    android:notificationTimeout="100"\n'
        '    android:description="@string/probe_desc" />\n')

man = os.path.join(root, 'app', 'src', 'main', 'AndroidManifest.xml')
m = open(man, encoding='utf-8').read()
assert 'android:label="RenkAyırt Oyun"' in m, 'manifest etiketi bulunamadi'
m = m.replace('android:label="RenkAyırt Oyun"', 'android:label="%s"' % label, 1)
service = '''
        <service
            android:name=".AccessProbeService"
            android:exported="true"
            android:label="@string/probe_label"
            android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
            <intent-filter>
                <action android:name="android.accessibilityservice.AccessibilityService" />
            </intent-filter>
            <meta-data
                android:name="android.accessibilityservice"
                android:resource="@xml/access_probe" />
        </service>
    </application>'''
assert m.count('</application>') == 1
if var in ('C', 'D'):
    m = m.replace('    </application>', service.lstrip('\n'), 1) if '    </application>' in m else m.replace('</application>', service, 1)
open(man, 'w', encoding='utf-8').write(m)

gr = os.path.join(root, 'app', 'build.gradle')
g = open(gr, encoding='utf-8').read()
assert "applicationId 'com.renkayirt.oyun'" in g, 'applicationId bulunamadi'
g = g.replace("applicationId 'com.renkayirt.oyun'", "applicationId 'com.renkayirt.oyun%s'" % suffix, 1)
open(gr, 'w', encoding='utf-8').write(g)
print('deney hazir: varyant %s, com.renkayirt.oyun%s, "%s"' % (var, suffix, label))
