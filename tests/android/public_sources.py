"""Exercise built-in source profiles in offline test-only windows. No phone or online emulator."""
import argparse
import json
from pathlib import Path
import re
import time

from device import Device, ROOT, PKG

FIXTURE = ROOT / 'tests/fixtures/PublicSourceWindow'
PROFILES = json.loads((FIXTURE / 'profiles.json').read_text(encoding='utf8'))
MARK = 'versionName=offline-public-window-check'
ACTIVITY = 'org.example.sourcefixture.PublicWindow'
TAG = 'PublicWindowTest'


def check_offline(device):
    if 'Active default network: none' not in device.shell('dumpsys', 'connectivity'):
        raise RuntimeError('Requires an isolated emulator with no network')


def installed(device, package):
    if 'package:' + package not in device.shell('pm', 'list', 'packages', package).splitlines():
        return False
    details = device.shell('dumpsys', 'package', package)
    if MARK not in details or 'TEST_ONLY' not in details or ACTIVITY not in details:
        raise RuntimeError('Refusing to modify or open a non-fixture installed package ' + package)
    return True


def setup(device, release, profiles, cleanup):
    check_offline(device)
    for profile in profiles:
        package = profile['packageName']
        present = installed(device, package)
        if cleanup and present:
            if 'Success' not in device.adb('uninstall', package):
                raise RuntimeError('Could not remove ' + package)
        elif release and not present:
            apk = release / (package + '-aligned-debugSigned.apk')
            if not apk.is_file() or FIXTURE.resolve() not in apk.resolve().parents:
                raise RuntimeError('Expected the output of PublicSourceWindow/build.ps1')
            if 'Success' not in device.adb('install', '-t', apk, timeout=45) or not installed(device, package):
                raise RuntimeError('Could not load ' + package)
        elif not cleanup and not present:
            raise RuntimeError('Install the test fixture first ' + package)


def check_comment_share(d, mode, item, out):
    stamp = d.mark_log()
    expected = 'https://www.reddit.com/r/fixture/s/alias' + str(item)
    probe = d.shell('am', 'instrument', '-w', '-e', 'mode', mode, '-e', 'item', item,
                    'com.reddit.frontpage/org.example.sourcefixture.ReplyShareCheck', timeout=30)
    assert 'INSTRUMENTATION_RESULT: selected=downloader' in probe, probe[-400:]
    time.sleep(.6)
    data = d.log(TAG, since=stamp)
    queued = re.findall(r'Manual share result=accepted job=(\d+)', data)
    assert len(queued) == 1 and 'WRONG' not in data and 'Capture source=' not in data, data[-600:]
    picture = re.findall(r'Manual share result=accepted job=(\d+) source=reddit_comment_picture\b', data)
    assert picture == (queued if mode in ('replyMenu', 'replyGif') else []), 'Wrong comment attachment handoff'
    # The emulator has no network. An independent share of the expected
    # permalink must find the same active job, including the exact asset ID.
    check_offline(d)
    if mode == 'replyMenu':
        expected = 'https://i.redd.it/picture' + str(item) + '.jpeg'
    if mode == 'replyGif':
        expected = 'https://media.giphy.com/media/Gif' + str(item) + '/giphy.gif'
    # This receiver finishes without ever drawing a window. On Android 10
    # waiting for an Activity frame can time out after both receipts arrive.
    result = d.shell('am', 'start', '-n', PKG + '/.ShareReceiverActivity',
                     '-a', 'android.intent.action.SEND', '-t', 'text/plain',
                     '--es', 'android.intent.extra.TEXT', expected)
    assert 'Error' not in result and 'Exception' not in result, result
    # Under host load Android can deliver the independent share several
    # seconds after 'am start' exits. Keep receipts in their own case.
    deadline = time.monotonic() + 10
    while True:
        time.sleep(.2)
        data = d.log(TAG, since=stamp)
        if data.count('Manual share result=') >= 2 or time.monotonic() >= deadline:
            break
    (out / (str(item) + '-Reddit-' + mode + '.log')).write_text(data, encoding='utf8')
    receipts = re.findall(r'Manual share result=(\w+) job=(\d+)', data)
    print('Reddit', mode, 'receipts', receipts, flush=True)
    assert receipts == [('accepted', queued[0]), ('active', queued[0])], 'Wrong job or selection'


def run(d, profile, mode, item, out, scroll_after_copy=False, scroll_before_copy=False):
    check_offline(d)
    package = profile['packageName']
    if not installed(d, package):
        raise RuntimeError('Missing test window')
    is_feed = mode.startswith('feed')
    screen = profile['feed' if is_feed else 'viewer']
    if not screen:
        raise ValueError('Unavailable test mode')
    template = profile.get('feedUrl', profile['url']) if is_feed else profile['url']
    links = ','.join(template.format(item + n) for n in range(3))
    d.shell('am', 'force-stop', package)
    d.wait_clipboard_clear()
    if mode.startswith('reply'):
        return check_comment_share(d, mode, item, out)
    d.start(package + '/' + ACTIVITY, '--es', 'mode', mode, '--ei', 'item', item, '--esa', 'urls', links,
            '--ez', 'scroll_after_copy', str(scroll_after_copy).lower(),
            '--ez', 'scroll_before_copy', str(scroll_before_copy).lower())
    time.sleep(.75)
    if mode in ('otherTab', 'feedFooterUnsafe', 'pagerHidden', 'pagerAmbiguous'):
        for _ in range(3):
            assert d.overlay() is None, 'An unrelated action must stay inactive'
            time.sleep(.25)
        print(profile['source'], mode, 'no overlay', flush=True)
        return
    d.wait_overlay()
    if mode in ('feedScroll', 'feedMixed', 'feedFooterScroll', 'feedSplitScroll', 'feedMarkerScroll'):
        x, y = d.center(d.nodes()[0])
        d.swipe((x, y * 3 // 2), (x, y // 2))
        time.sleep(.65)
        actions = {'feedFooterScroll': ('post_footer',), 'feedSplitScroll': ('feed_post_ufi_share_button',),
                   'feedMarkerScroll': ('virtualGlyph',)}
        markers = actions.get(mode, (':id/post_share', ':id/share_button'))
        assert len([n for n in d.nodes() if n.get('resource-id', '').endswith(markers)]) == 2
    position = d.wait_overlay()
    d.wait_clipboard_clear()
    stamp = d.mark_log()
    try:
        d.capture(TAG, position=position)
        time.sleep(.45)
    finally:
        data = d.log(TAG, since=stamp)
        (out / (str(item) + '-' + profile['source'] + '-' + mode + '.log')).write_text(data, encoding='utf8')
    events = re.findall(r'Capture source=([\w.]+) screen=(\w+) result=(\w+)', data)
    opened = re.findall(r'opened=(\d+)', data)
    copied = re.findall(r'copied=(\d+)', data)
    jobs = re.findall(r'Accepted job=(\d+)', data)
    methods = re.findall(r' role=SHARE .*?method=(\w+)', data)
    expected = item + int(mode.startswith('feedFooterCompact') or mode in (
        'feedScroll', 'feedMixed', 'feedFooterScroll', 'feedSplitScroll', 'feedMarkerScroll'))
    wrong = mode.endswith('Wrong')
    print(profile['source'], mode, events, 'methods', methods, 'opened', opened, 'copied', copied, 'jobs', jobs, flush=True)
    assert 'WRONG' not in data and 'FATAL EXCEPTION' not in data
    via = re.findall(r'via=(\d+)', data)
    if mode in ('viaAmbiguous', 'feedSplitIconDuplicate', 'feedSplitIconStuck'):
        assert len(events) == 1 and events[0][-1] == 'ambiguous_target' and opened == [str(expected)]
        assert not via and not copied and not jobs
        if mode == 'feedSplitIconStuck':
            assert data.count('result=settling') == 2 and 'rechecks=2 result=rejected' in data
        if mode == 'feedSplitIconDuplicate':
            assert 'result=settling' not in data
        return
    if mode == 'feedSplitIcon':
        assert 'iconReady' in data and data.index('iconReady') < data.find('copied='), data[-700:]
    assert via == ([str(expected)] if mode in ('via', 'viaSystem') else [])
    if mode in ('ambiguous', 'ambiguousId', 'feedFooterCompactText'):
        assert len(events) == 1 and events[0][-1] in ('ambiguous_target', 'no_target')
        assert not opened and not copied and not jobs
        return
    assert events == [(package, screen, 'media_changed' if wrong else 'accepted')], data[-700:]
    assert len(jobs) == (0 if wrong else 1)
    assert opened == [str(expected)]
    assert copied == ([] if mode == 'viaSystem' else [str(item + 2 if wrong else expected)])
    if scroll_before_copy and copied:
        assert re.findall(r'scrolledBeforeCopy=(\d+)', data) == [str(item + (expected - item + 1) % 3)]
        assert data.index('opened=') < data.index('scrolledBeforeCopy=') < data.index('copied=')
    if scroll_after_copy and copied:
        distance = 2 if scroll_before_copy else 1
        assert re.findall(r'scrolledAfterCopy=(\d+)', data) == [str(item + (expected - item + distance) % 3)]
        # A swipe after the request finished would not exercise the race.
        assert data.index('copied=') < data.index('scrolledAfterCopy=') < data.index('Capture source=')
        if not wrong:
            assert data.index('scrolledAfterCopy=') < data.index('Accepted job=')
        if mode.startswith('copyChannel'):
            assert 'nextWindow' in data and 'channel=native' in data
            assert data.index('nextWindow') < data.index('Fresh post link copied')
    dispatched = [row for row in data.splitlines() if 'Target source=' in row and 'result=dispatched' in row]
    assert len([s for s in dispatched if ' role=SHARE ' in s]) == 1
    assert len([s for s in dispatched if ' role=VIA ' in s]) == len(via)
    copy, = [s for s in dispatched if ' role=COPY ' in s]
    assert ' method=DYNAMIC ' in copy, copy
    if is_feed:
        assert 'STATIC' not in methods, 'Never follow a static coordinate in a moving feed'


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('emulator')
    p.add_argument('--release', type=Path)
    p.add_argument('--out', type=Path, default=ROOT / 'build/public-source-results')
    p.add_argument('--only', nargs='+')
    p.add_argument('--mode', choices=['all', 'viewer', 'moved', 'feed', 'feedScroll', 'feedWrong',
                                       'copyChannel', 'copyChannelWrong',
                                       'ambiguous', 'chinese', 'feedArabic', 'viewerWrong', 'unnamed',
                                       'via', 'viaSystem', 'both', 'feedTall', 'viaAmbiguous', 'feedId', 'viewerId',
                                       'feedBare', 'feedMixed', 'ambiguousId', 'viewerMenu', 'feedMenu', 'otherTab', 'spotlightArabic',
                                       'feedMarker', 'feedMarkerWrong', 'feedMarkerScroll',
                                       'feedSplit', 'feedSplitWrong', 'feedSplitScroll', 'feedFooter',
                                       'feedFooterWrong', 'feedFooterScroll', 'feedFooterUnsafe', 'install',
                                       'feedFooterCompact', 'feedFooterCompactText', 'feedFooterCompactWrong',
                                       'pager', 'pagerHidden', 'pagerAmbiguous',
                                       'feedSplitIcon', 'feedSplitIconStuck', 'feedSplitIconDuplicate',
                                       'replyMenu', 'replyGif', 'replyCancelled', 'replyText'], default='all')
    p.add_argument('--cleanup', action='store_true')
    p.add_argument('--scroll-after-copy', action='store_true', help='Replace the post as soon as Copy writes the link')
    p.add_argument('--scroll-before-copy', action='store_true', help='Replace the post when the Share menu opens')
    p.add_argument('--first', type=int, default=101010101, help='Use an unused nine-digit range per replay')
    args = p.parse_args()
    if not 100000000 <= args.first <= 999900000:
        p.error('Use a nine-digit starting number with space for all tests')
    d = Device(args.emulator)
    profiles = [v for v in PROFILES if not args.only or v['source'] in args.only]
    if not profiles:
        p.error('Unknown source')
    setup(d, args.release, profiles, args.cleanup)
    if args.cleanup or args.mode == 'install':
        return
    args.out.mkdir(parents=True, exist_ok=True)
    n = args.first
    failures = []
    total = 0
    for profile in profiles:
        modes = ['viewer', 'viewer', 'viewer', 'moved', 'viewerWrong', 'ambiguous', 'ambiguousId']
        if profile['feed']:
            modes += ['feed', 'feedScroll', 'feedArabic', 'feedWrong', 'feedTall', 'feedId', 'feedBare', 'feedMixed']
        modes += ['via', 'unnamed', 'viewerId', 'viewerMenu']
        if profile['feed']:
            modes.append('feedMenu')
        if profile['source'] == 'Spotlight':
            modes += ['otherTab', 'spotlightArabic']
        if profile['source'] == 'Threads':
            modes += ['both', 'viaAmbiguous', 'viaSystem', 'feedSplit', 'feedSplitWrong', 'feedSplitScroll']
            modes += ['feedSplitIcon', 'feedSplitIconStuck', 'feedSplitIconDuplicate']
        if profile['source'] == 'X':
            modes += ['feedMarker', 'feedMarkerWrong', 'feedMarkerScroll']
        if profile['source'] == 'Reddit':
            modes += ['feedFooter', 'feedFooterWrong', 'feedFooterScroll', 'feedFooterUnsafe',
                      'feedFooterCompact', 'feedFooterCompactText', 'feedFooterCompactWrong',
                      'pager', 'pagerHidden', 'pagerAmbiguous', 'replyMenu', 'replyGif', 'replyCancelled', 'replyText']
        if profile['source'] in ('Weibo', 'Douyin'):
            modes.append('chinese')
        modes = profile.get('cases', modes)
        if args.mode != 'all':
            modes = [args.mode]
        for mode in modes:
            if mode in ('spotlightArabic', 'otherTab') and profile['source'] != 'Spotlight':
                continue
            if mode.startswith('feedMarker') and profile['source'] != 'X':
                continue
            if mode.startswith(('feedFooter', 'pager', 'reply')) and profile['source'] != 'Reddit':
                continue
            if mode.startswith('feedSplit') and profile['source'] != 'Threads':
                continue
            if mode.startswith('feed') and not profile['feed']:
                continue
            total += 1
            try:
                run(d, profile, mode, n, args.out, args.scroll_after_copy, args.scroll_before_copy)
            except (AssertionError, RuntimeError) as error:
                print('Failed', profile['source'], mode, str(error)[:350], flush=True)
                failures.append((profile['source'], mode, n))
            n += 11
    print('Passed', total - len(failures), 'of', total, 'failed', failures, flush=True)
    if failures:
        raise SystemExit(1)


if __name__ == '__main__':
    main()
