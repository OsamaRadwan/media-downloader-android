"""Offline Android check of a shared ID, changed role, replacement and restart."""
import argparse
import re
import time

from acceptance import restart
from device import Device, ROOT

SOURCE = 'com.zhiliaoapp.musically'
TAG = 'TikTokPostChangeFixture'
CASES = ('count', 'recording', 'arabic', 'changed', 'changedAgain', 'afterRestart',
         'resource', 'chinese', 'clickAction', 'tooltip', 'destination', 'publish',
         'ambiguous', 'numberOnly', 'contradiction', 'noId',
         'movedOnly', 'movedAgain', 'movedRestart')


def exercise(d, directory, first):
    assert 'Active default network: none' in d.shell('dumpsys', 'connectivity')
    assert 'versionName=fixture-1' in d.shell('dumpsys', 'package', SOURCE)
    jobs = set()
    failures = []
    for i, case in enumerate(CASES, 1):
        if i in (6, 19):
            restart(d)  # Must load the replacement from disk.
        d.wait_clipboard_clear()
        d.shell('am', 'force-stop', SOURCE)
        marker = d.mark_log()
        item = str(first + i)
        d.start(SOURCE + '/.MainActivity', '--ei', 'button_case', str(i), '--ei', 'button_item', item)
        time.sleep(.65)
        assert re.findall(r'selectedItem=(\d+)', d.log(TAG, since=marker)) == [item]
        result = d.capture(TAG)
        (directory / (case + '.log')).write_text(result, encoding='utf-8')
        try:
            assert 'WRONG' not in result
            state, = re.findall(r'Capture source=.*? result=(\w+)', result)
            attempts = re.findall(r'Target .*?role=SHARE .*?method=(\w+).*?result=dispatched', result)
            opened = re.findall(r'openedItem=(\d+)', result)
            copied = re.findall(r'copiedItem=(\d+)', result)
            accepted = re.findall(r'Accepted job=(\d+)', result)
            print(case, state, attempts, accepted, flush=True)
            if 11 <= i <= 15:
                assert not (opened or copied or accepted or attempts)
                assert state in ('missing_control', 'ambiguous_target')
                continue
            assert state == 'accepted' and len(accepted) == 1 and accepted[0] not in jobs
            jobs.add(accepted[0])
            assert opened == copied == [item] and len(attempts) == 1
            if i in (3, 6, 19):
                assert attempts == ['STATIC']
                target, = [line for line in result.splitlines() if ' role=SHARE ' in line]
                assert ' discovery=false ' in target
            if i in (4, 17):
                target, = [line for line in result.splitlines() if ' role=SHARE ' in line]
                assert attempts == ['DYNAMIC'] and 'fallback=true' in target
        except (AssertionError, ValueError):
            failures.append(case)
    assert not failures, failures
    assert len(jobs) == 14


def other_sources(d, directory, first, *, reels=False):
    """Use the same replacement protocol through three different source adapters."""
    assert 'Active default network: none' in d.shell('dumpsys', 'connectivity')
    jobs = set()
    failed = []
    windows = (
            ('facebook', 'com.facebook.katana', '.WindowCheck', 'OfflineWindow', 'reelFixed', 'FACEBOOK_REEL'),
            ('rednote', 'com.xingin.xhs', '.MainActivity', 'RedNoteFixture', 'feed', 'REDNOTE_VIDEO'),
            ('instagram', 'com.instagram.android', '.MainActivity', 'InstagramColumnsFixture', '', 'INSTAGRAM_FEED'))
    if reels:
        windows = [('reel', 'com.instagram.android', '.ReelActivity', 'InstagramReelFixture',
                    'viewer', 'INSTAGRAM_REEL')]
    for index, (name, pkg, activity, tag, mode, screen) in enumerate(windows):
        if name == 'facebook':
            from facebook import check_device
            check_device(d)
        else:
            assert 'versionName=fixture-1' in d.shell('dumpsys', 'package', pkg)
        # Fixed toolbar and viewer can reuse verified geometry. A moving post
        # must still supply its own current row and matching column.
        cases = ['before', 'confirm', 'warm', 'replacement', 'second', 'restart'] if mode else [
            'replacement', 'unrelated']
        for i, case in enumerate(cases):
            if case == 'restart':
                restart(d)
            d.wait_clipboard_clear()
            d.shell('am', 'force-stop', pkg)
            n = str(first + 20 * index + i)
            flags = ['--es', 'mode', mode, '--ei', 'post', n] if mode else []
            if reels:
                flags = ['--ez', 'inset_author', 'true', '--ei', 'window_item', n]
            if i >= 3 or not mode:
                flags += ['--ez', 'changed_button', 'true']
            if case == 'unrelated':
                flags += ['--ez', 'generic_action', 'true']
            marker = d.mark_log() if reels else None
            d.start(pkg + '/' + activity, *flags)
            time.sleep(.85)
            if reels:
                assert re.findall(r'selectedItem=(\d+)', d.log(tag, since=marker)) == [n]
            point = d.wait_overlay()
            expected = n
            if not mode:
                media = [node for node in d.nodes() if node['resource-id'].endswith(':id/media_group')]
                assert len(media) == 2
                time.sleep(.35)
                point = d.wait_overlay()
                def under(node):
                    x, y, r, b = map(int, re.findall(r'-?\d+', node['bounds']))
                    return x <= point[0] < r and y <= point[1] < b
                expected, = [node['content-desc'].split()[0] for node in media if under(node)]
            before = d.mark_log()
            d.capture(tag, position=point)
            time.sleep(.5)
            result = d.log(tag, since=before)
            key = name + '-' + case
            (directory / (key + '.log')).write_text(result, encoding='utf-8')
            try:
                assert 'WRONG' not in result and 'FATAL EXCEPTION' not in result
                found, = re.findall(r'Capture source=' + re.escape(pkg) + r' screen=(\w+) result=(\w+)', result)
                attempts = [s for s in result.splitlines() if ' role=SHARE ' in s and 'result=dispatched' in s]
                opened = re.findall(r'(?:opened|clicked)=(\w+)', result)
                copied = re.findall(r'copied=(\w+)', result)
                accepted = re.findall(r'Accepted job=(\d+)', result)
                print(key, found, re.findall(r'method=(\w+)', ''.join(attempts)), opened,
                      copied, accepted, flush=True)
                if case == 'unrelated':
                    assert not (opened or copied or accepted or attempts)
                    assert found[1] in ('missing_control', 'ambiguous_target')
                    continue
                assert found == (screen, 'accepted') and len(accepted) == 1 and accepted[0] not in jobs
                jobs.add(accepted[0])
                assert opened == [{'rednote': 'share', 'reel': 'reel'}.get(name, expected)]
                assert copied == [expected] and len(attempts) == 1
                if mode and case in ('warm', 'restart'):
                    assert 'method=STATIC ' in attempts[0] and 'discovery=false ' in attempts[0]
                if mode and case == 'replacement':
                    assert 'method=DYNAMIC ' in attempts[0] and 'fallback=true ' in attempts[0]
            except (AssertionError, ValueError):
                failed.append(key)
    assert not failed, failed
    assert len(jobs) == (6 if reels else 13)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('serial')
    parser.add_argument('--first', type=int, required=True)
    parser.add_argument('--run', required=True)
    windows = parser.add_mutually_exclusive_group()
    windows.add_argument('--other-sources', action='store_true')
    windows.add_argument('--reels', action='store_true')
    args = parser.parse_args()
    if not __debug__ or not re.fullmatch(r'[A-Za-z0-9_-]+', args.run) or not 1 <= args.first <= 9999999:
        parser.error('Use a new local run, a positive item range and enabled assertions')
    folder = ROOT / 'build' / args.run
    folder.mkdir(exist_ok=False)
    device = Device(args.serial)
    if args.other_sources or args.reels:
        other_sources(device, folder, args.first, reels=args.reels)
    else:
        exercise(device, folder, args.first)
