#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Android Lint (ucretsiz, Android'in kendi denetleyicisi) raporunu gunluge kisa yazar.

Kullanim: lint_ozet.py <ad> <lint-results-*.xml>
Ozellikle bakilanlar: NewApi (eski Android'de olmayan bir sey cagriliyor mu: 5+ yillik telefonlarda cokme),
erisilebilirlik (dokunma, aciklama), dogruluk hatalari. Satirlar 'LINT' ile baslar.
"""
import collections
import sys
import xml.etree.ElementTree as ET

ONEMLI = ('NewApi', 'InlinedApi', 'WrongConstant', 'MissingPermission', 'UnspecifiedRegisterReceiverFlag',
          'ForegroundServiceType', 'ContentDescription', 'ClickableViewAccessibility', 'KeyboardInaccessibleWidget',
          'SmallSp', 'TextFields', 'DrawAllocation', 'Wakelock', 'StaticFieldLeak', 'HandlerLeak', 'Recycle',
          'CommitPrefEdits', 'ApplySharedPref', 'DefaultLocale', 'SetTextI18n', 'UnsafeIntentLaunch',
          'ExportedContentProvider', 'ExportedService', 'MutableImplicitPendingIntent')


def ozet(ad, yol):
    try:
        root = ET.parse(yol).getroot()
    except Exception as e:  # noqa
        print('LINT %s rapor okunamadi: %s' % (ad, e))
        return
    sayac = collections.Counter()
    ayrinti = []
    for is_ in root.iter('issue'):
        i, sev = is_.get('id'), is_.get('severity')
        sayac[(sev, i)] += 1
        if sev in ('Error', 'Fatal') or i in ONEMLI:
            loc = is_.find('location')
            yer = ''
            if loc is not None:
                yer = '%s:%s' % (loc.get('file', '').split('/src/main/')[-1], loc.get('line', '?'))
            ayrinti.append('LINT-AYRINTI %s %s %s %s | %s' % (ad, sev, i, yer, (is_.get('message') or '')[:220]))
    print('LINT %s toplam=%d' % (ad, sum(sayac.values())))
    for (sev, i), n in sorted(sayac.items(), key=lambda kv: (kv[0][0] != 'Error', -kv[1])):
        print('LINT %s %-7s %-34s %d' % (ad, sev, i, n))
    for a in ayrinti[:120]:
        print(a)


if __name__ == '__main__':
    ozet(sys.argv[1], sys.argv[2])
