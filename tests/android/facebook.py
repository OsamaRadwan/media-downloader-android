"""Check the signed app's overlay against offline, permission-free Facebook test windows."""
import argparse
import re
import time

from device import Device, ROOT

SOURCE = 'com.facebook.katana'
TAG = 'OfflineWindow'
CASES = {
    'feed': ('FACEBOOK_FEED', 'accepted'),
    'feedScroll': ('FACEBOOK_FEED', 'accepted'),
    'feedArabic': ('FACEBOOK_FEED', 'accepted'),
    'feedWrong': ('FACEBOOK_FEED', 'media_changed'),
    'feedAmbiguous': ('UNKNOWN', 'ambiguous_target'),
    'reel': ('FACEBOOK_REEL', 'accepted'),
    'reelFixed': ('FACEBOOK_REEL', 'accepted'),
    'reelMoved': ('FACEBOOK_REEL', 'accepted'),
    'reelAmbiguous': ('UNKNOWN', 'ambiguous_target'),
    'reelPublish': ('', 'hidden'),
    'reelDuplicateCopy': ('FACEBOOK_REEL', 'ambiguous_target'),
    'photo': ('FACEBOOK_PHOTO', 'accepted'),
    'video': ('FACEBOOK_VIDEO', 'accepted'),
    'wide': ('FACEBOOK_PLAYER', 'accepted'),
    'story': ('FACEBOOK_STORY', 'accepted'),
    'storyDirect': ('FACEBOOK_STORY', 'accepted'),
    'storyChanged': ('FACEBOOK_STORY', 'accepted'),
    'storyPost': ('FACEBOOK_STORY', 'media_changed'),
    'feedScrollAfterCopy': ('FACEBOOK_FEED', 'accepted'),
    'reelScrollAfterCopy': ('FACEBOOK_REEL', 'accepted'),
}


def check_device(device):
    installed = device.shell('dumpsys', 'package', SOURCE)
    if 'versionName=offline-window-fixture' not in installed or 'TEST_ONLY' not in installed:
        raise RuntimeError('Install only the test fixture on an empty, offline emulator')
    if 'Active default network: none' not in device.shell('dumpsys', 'connectivity'):
        raise RuntimeError('Test windows require an offline emulator')


def run(d, directory, mode, n, sample=None, reuse=False):
    check_device(d)
    if not reuse:
        d.shell('am', 'force-stop', SOURCE)
    component = SOURCE + '/.WindowCheck' + (r'\$Wide' if mode == 'wide' else '')
    flags = ['--activity-clear-top'] if reuse else []
    d.start(component, *flags, '--es', 'mode', mode, '--ei', 'post', n)
    time.sleep(.9)
    screen, result = CASES[mode]
    if result == 'hidden':
        assert d.overlay() is None, 'Show no arrow over a publishing action'
        print(mode, 'hidden', flush=True)
        return
    d.wait_overlay()
    expected = n
    if mode == 'feedScroll':
        x, y = d.center(d.nodes()[0])
        d.swipe((x, y * 3 // 2), (x, y // 2))
        time.sleep(.8)
        assert len([node for node in d.nodes() if
                    node.get('resource-id', '').endswith(':id/post_share')]) == 2
        expected = n + 1
    point = d.wait_overlay()
    d.wait_clipboard_clear()
    before = d.mark_log()
    d.capture(TAG, position=point)
    time.sleep(.55)
    data = d.log(TAG, since=before)
    name = mode if sample is None else str(sample) + '-' + mode
    (directory / (name + '.log')).write_text(data, encoding='utf8')
    assert 'WRONG' not in data and 'FATAL EXCEPTION' not in data, data[-700:]
    events = re.findall(r'Capture source=com\.facebook\.katana screen=(\w+) result=(\w+)', data)
    opened = re.findall(r'opened=(\d+)', data)
    more = re.findall(r'more=(\d+)', data)
    copied = re.findall(r'copied=(\d+)', data)
    accepted = re.findall(r'Accepted job=(\d+)', data)
    print(mode, events, 'menu', more, 'opened', opened, 'copied', copied, 'jobs', accepted, flush=True)
    assert events == [(screen, result)], data[-620:]
    assert len(accepted) == int(result == 'accepted'), 'Unexpected number of jobs'
    if mode.endswith('AfterCopy') or mode == 'storyChanged':
        assert data.count('scroll_after_copy=second') == 1
        assert data.index('copied=') < data.index('scroll_after_copy=second')
    assert opened == ([] if screen == 'UNKNOWN' else [str(expected)])
    assert more == ([str(n)] if mode.startswith('story') and mode != 'storyDirect' else [])
    assert copied == ([] if result == 'ambiguous_target' else
                      [str(expected + (2 if mode == 'feedWrong' else 0))])
    return data


def check_copy_attempts(data):
    """A moving sheet can invalidate a lookup. Only one action may be sent."""
    attempts = [row for row in data.splitlines() if 'Target source=' in row and ' role=COPY ' in row]
    assert attempts, 'No Copy lookup'
    for row in attempts:
        assert ' attempted=DYNAMIC ' in row and ' discovery=true ' in row, row
    for row in attempts[:-1]:
        # A moving sheet may temporarily expose no unique target. No tap is safe yet.
        moved = ' method=DYNAMIC ' in row and ' result=changed_before_action ' in row
        unsettled = ' method=NONE ' in row and re.search(
            r' reason=(ambiguous_target|target_obscured) result=\1 ', row)
        assert (moved or unsettled) and re.search(r'\bactionUs=0\b', row), row
    assert ' method=DYNAMIC ' in attempts[-1] and ' result=dispatched ' in attempts[-1], attempts[-1]


def targeting(d, folder, first):
    """Begin after resetting just this source in Detection. No coordinates are seeded."""
    steps = [('feed', 'DYNAMIC'), ('feedScroll', 'DYNAMIC'), ('feed', 'ANCHORED'),
             ('reelFixed', 'DYNAMIC'), ('reelFixed', 'DYNAMIC'), ('reelFixed', 'STATIC'),
             ('reelMoved', 'DYNAMIC')]
    for i, (mode, method) in enumerate(steps):
        data = run(d, folder, mode, first + 11 * i, i)
        share, = [line for line in data.splitlines() if 'Target source=' in line and ' role=SHARE ' in line]
        check_copy_attempts(data)
        print('control', i, share.split(' cold=')[1].split(' variant=')[0], flush=True)
        assert ' result=dispatched ' in share, share
        assert ' method=' + method + ' ' in share, share
        if method != 'DYNAMIC':
            assert 'probes=1' in share and 'discovery=false' in share and 'fallback=false' in share, share
        elif mode == 'reelMoved':
            assert 'attempted=STATIC' in share and 'fallback=true' in share and 'discovery=true' in share, share
        else:
            assert 'probes=0' in share, share
        if mode.startswith('reel'):
            assert 'mediaDiscovery=false mediaVisits=0' in data, 'Named item unexpectedly walked the viewer'


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('serial')
    parser.add_argument('cases', nargs='*')
    parser.add_argument('--run', required=True)
    parser.add_argument('--samples', type=int, help='Repeat one feed or feedArabic case on distinct posts')
    parser.add_argument('--keep-process', action='store_true', help='Recreate only the source Activity between samples')
    parser.add_argument('--targeting', action='store_true', help='Fresh calibration and moved control checks')
    parser.add_argument('--first', type=int, required=True, help='Unique synthetic item ID, at least six digits')
    args = parser.parse_args()
    if not re.fullmatch('[A-Za-z0-9_-]+', args.run) or not 100000 <= args.first <= 2_000_000_000:
        parser.error('Specify a run name and an unused numeric range')
    cases = args.cases or list(CASES)
    if set(cases) - CASES.keys():
        parser.error('Unknown test window')
    if args.keep_process and args.samples is None:
        parser.error('--keep-process needs --samples')
    if args.samples is not None and (args.targeting or args.cases not in (['feed'], ['feedArabic'])
                                     or not 2 <= args.samples <= 100):
        parser.error('Choose just feed or feedArabic and 2–100 samples for a repeated series')
    device = Device(args.serial)
    check_device(device)
    folder = ROOT / 'build' / ('facebook-windows-' + args.run)
    folder.mkdir(exist_ok=False)
    failed = []
    try:
        if args.samples is not None:
            original = None
            for i in range(args.samples):
                run(device, folder, cases[0], args.first + 11 * i, i, args.keep_process and i > 0)
                current = device.shell('pidof', SOURCE).strip()
                assert current and (not original or not args.keep_process or current == original)
                original = current
            print('Series verified', args.samples, 'same source process' if args.keep_process else 'restarted source')
            cases = []
        elif args.targeting:
            targeting(device, folder, args.first)
            cases = []
        for i, case in enumerate(cases):
            try:
                run(device, folder, case, args.first + 10 * i)
            except Exception as error:
                failed.append(case)
                print('FAIL', case, str(error)[:440], flush=True)
    finally:
        device.shell('am', 'force-stop', SOURCE)
    if failed:
        raise SystemExit('Failed: ' + ', '.join(failed))
