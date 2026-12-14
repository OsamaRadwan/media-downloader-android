"""Collect cold, warm and mixed-layout timings on an already registered test gallery."""
import argparse
import re
import time
from collections import Counter

from acceptance import restart
from gallery import Gallery

LAYOUTS = {
    'viewer': ('normal',),
    # Keep the same Share in the toolbar while alternating the scroll offset
    # of the media underneath it. The app still selects the method itself.
    'toolbar': ('pinned+shift', 'pinned'),
    # Counterbalance both orders while holding the scroll offset at zero.
    'barfade': ('pinned', 'pinned+steady', 'pinned+steady', 'pinned'),
    # Repeat the second layout only after recovery has verified it on distinct
    # items. Method choice is left to the application for every sample.
    'relocated': ('moved+changed',),
    'scroll': ('scroll', 'scroll+shift'),
    # Locations still move, but this row exposes no complete anchor. A
    # verified action must be reacquired in the selected post each time.
    'dynamic': ('scroll+removed_anchor', 'scroll+shift+removed_anchor'),
    'mixed': ('pinned', 'pinned+shift', 'pinned', 'scroll', 'scroll+shift',
              'scroll+moved', 'scroll+shift+moved', 'scroll', 'pinned+shift'),
    'recovery': ('normal', 'moved+changed+reorder', 'moved+changed',
                 'moved+changed', 'normal', 'rtl+arabic+reorder', 'normal'),
}


def run(args):
    d = Gallery(args.serial, args.run)
    layouts = LAYOUTS[args.path]
    if args.frames:
        if not __debug__ or args.path not in ('toolbar', 'barfade'):
            raise ValueError('--frames needs an offline toolbar test with assertions enabled')
        assert d.shell('getprop', 'ro.kernel.qemu').strip() == '1'
        assert 'Active default network: none' in d.shell('dumpsys', 'connectivity')
        from gallery_frames import collect
    if args.fresh_feed:
        # Only clear the scrolling fixture's device-local history. Let the
        # live downloader select all controls and learn the moved row again.
        if not __debug__ or args.path != 'scroll' or args.samples < 3:
            raise ValueError('--fresh-feed requires assertions, scroll and at least three samples')
        assert d.shell('getprop', 'ro.kernel.qemu').strip() == '1'
        assert 'Active default network: none' in d.shell('dumpsys', 'connectivity')
        d.details()
        d.select_screen('Scrolling feed')
        assert d.visible('Verified revision')
        d.choose('Reset this screen')
        d.choose('Reset', scroll=0)
        time.sleep(.5)
    methods = Counter()
    failures = []
    for i in range(args.samples):
        item = args.first + i
        if args.cold:
            restart(d)
        try:
            mode = layouts[i % len(layouts)]
            if args.settle_ms:
                # Separate test of a source that has been visible for longer.
                # This changes only the delay before pressing the overlay.
                d.show(item, mode)
                time.sleep(args.settle_ms / 1000)
            log = d.save(item, mode, arrived=bool(args.settle_ms))
            line = next(s for s in log.splitlines() if ' role=SHARE ' in s and 'result=dispatched' in s)
            if args.cold:
                assert ' cold=true ' in line, 'Requested a cold lookup but cache is warm'
            method = re.search(r' method=(\w+)', line)[1]
            methods[method] += 1
            if args.frames:
                collect(d, item)
            if args.fresh_feed and i < 3:
                expected = 'DYNAMIC' if i < 2 else 'ANCHORED'
                assert method == expected, 'Expected ' + expected + ' on item ' + str(item)
                if i < 2:
                    assert ' probes=0 ' in line, 'Position reused before independent observations'
                else:
                    assert ' discovery=false ' in line, 'Anchored lookup ran discovery'
        except Exception as error:
            failures.append(item)
            print('FAILED', item, str(error)[:500], flush=True)
    print('Source actions', methods, 'failed items', failures)
    if failures:
        raise SystemExit(1)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('serial')
    parser.add_argument('path', choices=LAYOUTS)
    parser.add_argument('--run', required=True)
    parser.add_argument('--first', type=int, required=True)
    parser.add_argument('--samples', type=int, default=32)
    parser.add_argument('--cold', action='store_true')
    parser.add_argument('--frames', action='store_true',
                        help='Read fixture frame times after each verified transfer on the offline emulator')
    parser.add_argument('--fresh-feed', action='store_true',
                        help='Clear only the test feed calibration on an offline emulator before measuring scroll')
    parser.add_argument('--settle-ms', type=int, default=0, help='Extra visible time before the press')
    options = parser.parse_args()
    assert 0 <= options.settle_ms <= 10000
    assert 0 < options.samples <= 150 and 1 <= options.first < 59995 - options.samples
    run(options)
