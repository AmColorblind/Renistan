#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""APK'yi ACIP icini yazar (CI'da, Android build-tools ile): paket, surum, Android seviyeleri, izinler, ekranlar,
servisler, sorgular, boyut, uygulama siniflari ve koddaki kullanici yazilari (Turkce arayuz metinleri).

Kullanim: incele.py AD APK [ONCEKI_AD]   -> ONCEKI_AD verilirse yazilardan yalniz o APK'da OLMAYANLAR yazilir.
Ciktilar 'APK|' ile baslar. Yazi listesi /tmp/apk_yazi_<AD>.txt dosyasina da kaydedilir (karsilastirma icin).
"""
import glob
import os
import re
import subprocess
import sys
import zipfile

BT = sorted(glob.glob(os.path.join(os.environ.get('ANDROID_HOME', '/usr/local/lib/android/sdk'), 'build-tools', '*')))[-1]
AAPT2 = os.path.join(BT, 'aapt2')
DEXDUMP = os.path.join(BT, 'dexdump')
TR = re.compile(r'[ıİşŞğĞüÜöÖçÇ]')


def run(cmd):
    return subprocess.run(cmd, capture_output=True, text=True, errors='replace').stdout


def p(ad, s):
    print('APK|%s| %s' % (ad, s), flush=True)


def main():
    ad, apk = sys.argv[1], sys.argv[2]
    onceki = sys.argv[3] if len(sys.argv) > 3 else None
    p(ad, 'dosya: %s (%.0f KB)' % (os.path.basename(apk), os.path.getsize(apk) / 1024.0))
    b = run([AAPT2, 'dump', 'badging', apk])
    for l in b.splitlines():
        if l.startswith(('package:', 'sdkVersion', 'targetSdkVersion', 'application-label:', 'uses-permission',
                         'launchable-activity', 'uses-feature:')):
            p(ad, l.strip())
    x = run([AAPT2, 'dump', 'xmltree', '--file', 'AndroidManifest.xml', apk])
    bilesen = {'activity': [], 'service': [], 'receiver': [], 'provider': [], 'uses-permission': [], 'action': [],
               'package': []}
    cur = None
    for l in x.splitlines():
        m = re.match(r'\s*E: ([\w-]+) ', l)
        if m:
            cur = m.group(1)
            continue
        m = re.match(r'\s*A: (?:http://schemas.android.com/apk/res/android:)?name\(0x01010003\)="([^"]+)"', l)
        if m and cur in bilesen:
            bilesen[cur].append(m.group(1))
    for tur in ('activity', 'service', 'receiver', 'provider'):
        p(ad, '%s: %s' % (tur, ', '.join(sorted(set(n.replace('com.renkayirt.oyun.', '') for n in bilesen[tur]))) or '-'))
    p(ad, 'intent eylemleri (manifest): %s' % ', '.join(sorted(set(bilesen['action']))))
    for anahtar in ('android.speech.tts.TtsService', 'android.accessibilityservice.AccessibilityService',
                    'android.intent.action.SEND', 'android.intent.action.VIEW', 'foregroundServiceType'):
        if anahtar in x:
            p(ad, 'manifestte var: %s' % anahtar)
    with zipfile.ZipFile(apk) as z:
        dexler = [n for n in z.namelist() if n.endswith('.dex')]
        p(ad, 'dex: %s; asset sayisi: %d' % (', '.join(dexler), sum(1 for n in z.namelist() if n.startswith('assets/'))))
        tmp = '/tmp/apk_%s' % ad
        os.makedirs(tmp, exist_ok=True)
        for n in dexler:
            z.extract(n, tmp)
    siniflar, yazilar = set(), []
    for n in dexler:
        d = run([DEXDUMP, '-d', os.path.join('/tmp/apk_%s' % ad, n)])
        siniflar.update(re.findall(r"Class descriptor\s*:\s*'Lcom/renkayirt/oyun/([^;$']+)", d))
        for m in re.finditer(r'const-string(?:/jumbo)? v\d+, "(.*?)" // string@', d):
            s = m.group(1)
            if len(s) >= 4 and ' ' in s and TR.search(s):
                yazilar.append(s)
    p(ad, 'uygulama siniflari (%d): %s' % (len(siniflar), ', '.join(sorted(siniflar))))
    goruldu, tekil = set(), []
    for s in yazilar:
        if s not in goruldu:
            goruldu.add(s)
            tekil.append(s)
    with open('/tmp/apk_yazi_%s.txt' % ad, 'w') as f:
        f.write('\n'.join(tekil))
    if onceki and os.path.exists('/tmp/apk_yazi_%s.txt' % onceki):
        eski = set(open('/tmp/apk_yazi_%s.txt' % onceki).read().split('\n'))
        yeni = [s for s in tekil if s not in eski]
        p(ad, 'Turkce arayuz yazilari: %d (bunlardan %s APK\'sinda olmayan: %d)' % (len(tekil), onceki, len(yeni)))
        for s in yeni:
            p(ad, 'YAZI+ ' + s[:160])
    else:
        p(ad, 'Turkce arayuz yazilari: %d' % len(tekil))
        for s in tekil:
            p(ad, 'YAZI ' + s[:160])


if __name__ == '__main__':
    main()
