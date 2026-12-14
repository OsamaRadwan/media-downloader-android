"""Run remaining finite operation sequences on a standalone, offline test package."""
import argparse
import json
import re
import time

from acceptance import import_file
from gallery import APP, TITLE, Gallery

# One mode per route. The fixture inserts a non-Share operation before the intended
# action. A transport error after admission is expected for synthetic HTTPS links.
PATHS = {
    'MORE_SHARE_COPY': 'overflow+chain',
    'SHARE_VIA_COPY': 'via_local',
    'SHARE_RECEIVE': 'dest+prepend',
    'MORE_SHARE_RECEIVE': 'overflow+chain+dest+prepend',
}


def profile(route):
    roles = route.split('_')
    receiver = roles[-1] == 'RECEIVE'
    controls = []
    for pos, role in enumerate(roles):
        first = pos == 0
        suffix = {'SHARE': 'share', 'MORE': 'overflow', 'VIA': 'copy_link', 'COPY': 'copy_link'}
        controls.append(dict(role=role, resource=APP+':id/'+suffix[role] if role in suffix else '',
                             parent=APP+':id/tools' if first else '',
                             method='STATIC' if first else 'DYNAMIC', fallback='DYNAMIC',
                             expect=roles[pos+1] if pos+1 < len(roles) else 'PAYLOAD'))
    flow = dict(screen='VIEWER', mediaType='VIDEO' if receiver else 'PHOTO',
                route=route, layout='FIXED_VIEWER', media=APP+':id/media', container='',
                controls=controls, resolver='TIKTOK' if receiver else 'SHARED_IMAGE',
                payload='HTTPS' if receiver else 'GRANTED_IMAGE', validation='CURRENT_ITEM',
                recovery='LIVE_OR_REPAIR')
    capabilities = ['ACCESSIBLE_CONTROLS'] + (['ANDROID_SHARE'] if receiver else ['COPY_LINK', 'READ_GRANT'])
    return dict(schema=1, profileId='media.'+APP, revision=1, package=APP, name=TITLE,
                minVersion=0, maxVersion=0, capabilities=capabilities, screens=[flow])


def check(d, route, first):
    assert 'Active default network: none' in d.shell('dumpsys', 'connectivity')
    d.applications()
    assert not d.visible(TITLE), 'Use a dedicated unregistered gallery for the route tests'
    body = json.dumps(profile(route))
    import_file(d, 'route-' + str(first), body, fresh=True)
    assert d.visible('Verification required')
    d.choose('Resume setup')
    mode = PATHS[route]
    receive = route.endswith('RECEIVE')
    if 'chain' in mode or 'via_local' in mode:
        log = d.save(first, mode + '+no_next', expected='timeout|missing_menu_control')
        assert 'intermediate item=' not in log and 'copy item=' not in log
        assert log.count('result=dispatched') == 1
        d.back()  # Dismiss the fixture's intentionally incomplete dialog.
    if receive:
        assert 'Override' not in d.shell('wm', 'density')
        d.shell('wm', 'density', 240)
        time.sleep(1.45)
    try:
        for offset, expectation in [(1, 'media_changed'), (2, 'accepted')]:
            n = first + offset
            layout = mode + ('+wrong' if offset == 1 else '+reorder')
            log = d.save(n, layout, expected=expectation, check=not receive)
            roles = re.findall(r' role=(\w+) [^\r\n]*result=dispatched', log)
            assert roles == route.split('_'), roles
            if len(roles) == 3:
                assert re.findall(r'intermediate item=(\d+)', log) == [str(n)]
            if receive:
                assert 'observed=received_payload' in log and 'manual=' not in log
            else:
                assert 'observed=fresh_payload' in log
                assert 'copy item=' + str(n + (offset == 1)) in log
                if offset == 2:
                    assert 'verified=true revision=1' in log
            assert 'WRONG' not in log
    finally:
        if receive:
            d.shell('wm', 'density', 'reset')
            time.sleep(1.1)
    d.details()
    d.choose('Remove integration')
    d.choose('Remove', scroll=0)
    time.sleep(.6)
    assert not d.visible(TITLE)
    print(route, 'correct Android intake' if receive else 'verified new image', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('serial')
    parser.add_argument('--run', required=True)
    parser.add_argument('--first', type=int, required=True)
    parser.add_argument('--only', choices=PATHS)
    args = parser.parse_args()
    d = Gallery(args.serial, args.run)
    assert d.shell('getprop', 'ro.build.version.sdk').strip() == '29'
    assert 1 <= args.first < 59970
    for index, route in enumerate(PATHS):
        if not args.only or args.only == route:
            check(d, route, args.first + index * 5)
