"""Verify all four profile screens and per-screen activation on one emulator gallery."""
import argparse
import json
import time
from copy import deepcopy

from acceptance import import_file, restart
from gallery import APP, TITLE, Gallery
from regressions import settings
from routes import profile

# Every item number belongs to one screen and can only satisfy one assertion.
SCREENS = [
    ('VIEWER', 'Single item', 'normal'),
    ('STORY', 'Story', 'story'),
    ('FEED', 'Scrolling feed', 'scroll+shift'),
    # Rotation alone is insufficient. Expose the live fullscreen viewer as well.
    ('PLAYER', 'Full-screen player', 'full+shown+semantic'),
]


def definition():
    data = profile('SHARE_COPY')
    original = data['screens'][0]
    data['screens'] = []
    for key, _, _ in SCREENS:
        flow = deepcopy(original)
        flow['screen'] = key
        if key == 'FEED':
            flow.update(layout='MOVING_ROW', container=APP+':id/panel')
            flow['controls'][0]['method'] = 'ANCHORED'
        data['screens'].append(flow)
    return data


def item(d, key, mode, number, trial):
    def verify():
        log = d.save(number, mode)
        assert 'screen=' + key + ' result=accepted' in log
        if trial:
            assert 'verified=true revision=1' in log
        assert log.count('observed=fresh_payload') == 1
    if key != 'PLAYER':
        verify()
        return
    old = {k: settings(d, k) for k in ('accelerometer_rotation', 'user_rotation')}
    assert old['user_rotation'] == '0'
    try:
        d.shell('settings', 'put', 'system', 'accelerometer_rotation', '0')
        d.shell('settings', 'put', 'system', 'user_rotation', '1')
        time.sleep(1.4)
        assert '-land-' in d.shell('am', 'get-config')
        verify()
    finally:
        for k, value in reversed(list(old.items())):
            if value == 'null':
                d.shell('settings', 'delete', 'system', k)
            else:
                d.shell('settings', 'put', 'system', k, value)
        time.sleep(1.3)


def verify_screens(d, first):
    d.applications()
    assert not d.visible(TITLE)
    import_file(d, 'screens-' + str(first), json.dumps(definition()), fresh=True)
    for index, (key, title, mode) in enumerate(SCREENS):
        if index:
            d.details()
        d.select_screen(title)
        assert d.visible('Verification required'), 'Unverified screen was activated prematurely'
        d.choose('Resume setup')
        item(d, key, mode, first + index, True)
        d.back()
        assert d.visible('Verified revision 1'), key
        print(key, 'verified independently', flush=True)
    restart(d)
    for index, (key, _, mode) in enumerate(SCREENS):
        item(d, key, mode, first + 4 + index, False)
    d.details()
    d.choose('Remove integration')
    d.choose('Remove', scroll=0)
    time.sleep(.6)
    assert not d.visible(TITLE)
    print('PASS four screens, one package, verified independently and after restart')


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('serial')
    parser.add_argument('--run', required=True)
    parser.add_argument('--first', type=int, required=True)
    args = parser.parse_args()
    assert 1 <= args.first < 59985
    verify_screens(Gallery(args.serial, args.run), args.first)
