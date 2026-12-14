"""Follow portable.py on Android 10 with the same single-screen test gallery.

Use a disconnected emulator. The Android Sharesheet case checks payload
identity and queue acceptance with a synthetic URL. Its file is unavailable.
"""
import argparse
import json
from pathlib import Path
import time

from acceptance import import_file
from gallery import APP, Gallery


def propose(d, data, label):
    d.details()
    d.select_screen()
    assert d.visible('Verified revision 1')
    d.back()
    import_file(d, label, json.dumps(data))
    assert d.visible('Awaiting test') and d.visible('Verified revision 1')
    d.choose('Resume setup')


def updated(d, data, first, version, mode):
    package = d.shell('dumpsys', 'package', APP)
    assert 'versionCode=' + str(version) + ' ' in package
    d.details()
    d.select_screen()
    assert d.visible('Verification required')
    methods = []
    for i in range(3):
        log = d.save(first + i, mode)
        source = [line for line in log.splitlines()
                  if ' role=SHARE ' in line and 'result=dispatched' in line]
        assert len(source) == 1
        methods.append(source[0].split(' method=')[1].split()[0])
        if i == 0:
            assert methods[0] == 'DYNAMIC' and 'probes=0 ' in source[0], source[0]
        if version == 3 and i == 1:
            assert methods[1] == 'DYNAMIC', 'A new control needs two different verified items'
    d.back()
    assert d.visible('Verified revision ' + str(data['revision']))
    assert d.visible('Fully supported')
    print('Revalidated source', version, mode, methods, flush=True)


def same(d, data, first):
    updated(d, data, first, 2, 'normal')


def moved(d, data, first):
    updated(d, data, first, 3, 'changed+moved+reorder')


def rollback(d, data, first):
    data['revision'] = 2
    flow = data['screens'][0]
    flow['route'] = 'MORE_COPY'
    flow['controls'][0].update(role='MORE', resource=APP + ':id/overflow')
    propose(d, data, 'update-overflow')
    log = d.save(first, 'overflow+reorder', 'more')
    assert 'role=MORE ' in log and 'verified=true revision=2' in log
    d.back()
    assert d.visible('Verified revision 2')
    for i in [1, 2]:
        log = d.save(first+i, 'missing', expected='missing_control')
        assert 'result=dispatched' not in log
    log = d.save(first+3, label='recovered')
    assert 'role=SHARE ' in log and 'verified=true revision=1' in log
    d.back()
    assert d.visible('Verified revision 1')
    print('Restored the original Share route only after a verified save')


def chooser(d, data, first):
    data.update(revision=3, capabilities=['ACCESSIBLE_CONTROLS', 'ANDROID_SHARE'])
    flow = data['screens'][0]
    flow.update(route='SHARE_VIA_RECEIVE', resolver='TIKTOK', payload='HTTPS', mediaType='VIDEO')
    flow['controls'][0]['expect'] = 'VIA'
    flow['controls'][1].update(role='VIA', expect='RECEIVE')
    flow['controls'].append(dict(role='RECEIVE', parent='', resource='', method='DYNAMIC',
                                 fallback='DYNAMIC', expect='PAYLOAD'))
    propose(d, data, 'update-chooser')
    # At 320 dpi the OS clips the second caption in the collapsed sheet.
    # Give all labels room for this automatic case, and restore the display.
    assert 'Override' not in d.shell('wm', 'density')
    try:
        d.shell('wm', 'density', 240)
        time.sleep(1.5)
        for offset, result in [(0, 'media_changed'), (1, 'accepted')]:
            mode = 'via+prepend+reorder' + ('+wrong' if not offset else '')
            log = d.save(first+offset, mode, expected=result, check=False)
            for role in ['SHARE', 'VIA', 'RECEIVE']:
                rows = [s for s in log.splitlines() if 'role='+role+' ' in s and 'result=dispatched' in s]
                assert len(rows) == 1 and ('method=DYNAMIC' in rows[0] or role == 'SHARE')
            assert 'observed=received_payload' in log
        print('Reordered Android chooser returned the expected receiver. The wrong item was rejected.')
    finally:
        d.shell('wm', 'density', 'reset')
        time.sleep(1.2)
        assert 'Override' not in d.shell('wm', 'density')


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('serial')
    parser.add_argument('case', choices=['rollback', 'chooser', 'same', 'moved'])
    parser.add_argument('profile', type=Path)
    parser.add_argument('--run', required=True)
    parser.add_argument('--first', type=int, required=True)
    args = parser.parse_args()
    device = Gallery(args.serial, args.run)
    assert device.shell('getprop', 'ro.build.version.sdk').strip() == '29'
    assert device.shell('getprop', 'ro.kernel.qemu').strip() == '1'
    assert 'Active default network: none' in device.shell('dumpsys', 'connectivity')
    assert 1 <= args.first <= 59990
    original = json.loads(args.profile.read_text(encoding='utf8'))
    assert original['package'] == APP and original['revision'] == 1 and len(original['screens']) == 1
    {'rollback': rollback, 'chooser': chooser, 'same': same, 'moved': moved}[args.case](device, original, args.first)
