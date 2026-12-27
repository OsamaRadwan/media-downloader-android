"""Regression matrix for a registered gallery. Use fresh item ranges on a test emulator."""
import argparse
import re
import time

from gallery import Gallery, name, proof

def variants(d, first):
    # Both FEED and VIEWER profiles must have been verified on this emulator.
    results = []
    tests = [
        ('normal', 'accepted'), ('normal', 'accepted'), ('normal', 'accepted'),
        ('moved+changed+reorder', 'accepted'), ('moved+changed', 'accepted'),
        ('moved+changed', 'accepted'), ('normal', 'accepted'),
        ('caption', 'accepted'), ('rtl+arabic+reorder', 'accepted'),
        ('scroll+removed_anchor', 'accepted'), ('scroll+resized', 'accepted'),
        ('scroll+clip', 'accepted'), ('nested', 'missing_control|ambiguous_target'),
        ('replace', 'missing_control'), ('ambiguous', 'missing_control|ambiguous_target'),
        ('double_copy', 'ambiguous_target'), ('multi', 'ambiguous_payload'),
        ('missing', 'missing_control'), ('wrong', 'media_changed'), ('dialog', 'ambiguous_target'),
        ('absent', 'missing_menu_control|timeout'), ('delay', 'accepted'),
        ('stale', 'timeout'), ('no_copy', 'missing_menu_control|timeout'),
        ('navigated', 'unexpected_window|cancelled'), ('normal', 'accepted'),
    ]
    for i, (mode, expected) in enumerate(tests):
        log = d.save(first+i, mode, expected=expected, double=i==25)
        if mode in ('nested', 'missing', 'dialog', 'replace', 'ambiguous'):
            assert 'share item=' not in log, 'Activated an uncertain control'
        if mode == 'wrong':
            assert 'copy item=' + str(first+i+1) in log
        if mode == 'double_copy':
            assert 'copy item=' not in log
        results.append(log)
    assert all('WRONG' not in s for s in results)
    d.save(first+25, 'normal', 'intentional-duplicate', expected='saved')
    proof(d, first+25)


def tiles(d, first):
    # A nested icon and the adjacent caption describe a single action. Their
    # geometry can disagree transiently while the menu expands. Two separately
    # actionable tiles must still fail, including during the transition.
    for i, mode in enumerate(('tile', 'tile+animating', 'tile+animating',
                              'tile+animating+double_copy', 'tile+double_copy', 'tile+growing',
                              'tile+growing+animating', 'tile+growing+double_copy',
                              'tile+animating+growing+double_copy', 'normal')):
        blocked = 'double_copy' in mode
        log = d.save(first + i, mode, expected='ambiguous_target' if blocked else 'accepted')
        assert log.count('copy item=') == (0 if blocked else 1)


def settings(d, key):
    return d.shell('settings', 'get', 'system', key).strip()


def display(d, first):
    # Only modify default-size emulator displays. Always restore the prior settings.
    assert all('Override' not in d.shell('wm', k) for k in ('size', 'density'))
    prior = {k: settings(d, k) for k in ('accelerometer_rotation', 'user_rotation', 'font_scale')}
    def change(key, value):
        if value == 'null':
            d.shell('settings', 'delete', 'system', key)
        else:
            d.shell('settings', 'put', 'system', key, value)
    def snap(i, label, mode='normal'):
        time.sleep(1.35)
        config = d.shell('am', 'get-config').splitlines()[0].strip()
        print(label, config, flush=True)
        log = d.save(first+i, mode, label)
        assert 'WRONG' not in log
    try:
        change('accelerometer_rotation', '0')
        change('user_rotation', '1')
        snap(0, 'rotated')
        change('user_rotation', '0')
        snap(1, 'returned')
        change('font_scale', '1.3')
        snap(2, 'font130')
        change('font_scale', prior['font_scale'])
        d.shell('wm', 'density', '280')
        snap(3, 'density280')
        d.shell('wm', 'size', '800x1400')
        snap(4, 'resized-window')
    finally:
        d.shell('wm', 'size', 'reset')
        d.shell('wm', 'density', 'reset')
        for key, value in prior.items():
            change(key, value)
    snap(5, 'after-restore')
    assert all(settings(d, k) == v for k, v in prior.items())


def direct(d, first):
    # Android 10 AOSP chooser on 720x1280 with no network.
    log = d.save(first, 'missing+web', 'prior-automatic-failure', expected='missing_control')
    assert 'share item=' not in log
    for i, (flags, expected) in enumerate([('+delivery', 'accepted'), ('+delivery', 'replay'), ('', 'active')]):
        d.show(first, 'direct+web'+flags)
        d.choose('Send to Android')
        time.sleep(.5)
        # The second caption of the system chooser may start below the
        # navigation bar. Expand from the title only if still collapsed.
        for _ in range(2):
            rows = d.nodes()
            if any(n['text'] == 'Download with Media Downloader' and
                   n['bounds'] != '[0,0][0,0]' for n in rows):
                break
            title = next(n for n in rows if n['text'] == 'Share')
            start = d.center(title)
            assert start[1] > 320
            d.swipe(start, (start[0], 85), 550)
            time.sleep(.62)
        before = d.mark_log()
        d.choose('Download with Media Downloader', 0)
        time.sleep(1.25)
        result = d.log('Prism', since=before)
        (d.directory/('manual'+str(i)+'.log')).write_text(result, encoding='utf8')
        matched = re.findall(r'Manual share result=(\w+) job=(\d+)', result)
        print('chooser', i, matched, flush=True)
        assert len(matched) == 1 and matched[0][0] == expected, result[-500:]
        if i == 0:
            job = matched[0][1]
        assert matched[0][1] == job


def interrupted(d, first):
    """Stop during an actual transfer, then exercise missing and existing file protection."""
    import acceptance as a
    N=first
    d.show(N,'interrupt')
    assert name(N) not in d.files()
    prior=d.mark_log()
    d.tap(d.wait_overlay())
    end=time.monotonic()+7
    while time.monotonic()<end:
        time.sleep(.18)
        log=d.log('Prism', since=prior)
        if 'midstream item='+str(N) in log: break
    assert 'midstream item='+str(N)+' bytes=4096' in log and 'state=complete' not in log,log[-560:]
    job=re.search(r'Accepted job=(\d+)',log)[1]
    print('kill after 4096 bytes, job',job,flush=True)
    a.restart(d)
    (d.directory/'before-stop.log').write_text(log,encoding='utf8')
    assert name(N) not in d.files()
    d.show(N)
    d.wait_overlay()
    time.sleep(.5)
    retry=d.save(N,label='after-stop',arrived=True)
    assert 'Accepted job='+job+' ' in retry
    print('one resumed history item',job)
    before=proof(d,N)
    filename=name(N)
    assert re.fullmatch(r'[a-z0-9_.]+_PostID_img[a-f0-9]{32}_photo_001-of-001\.png',filename)
    same=d.save(N,label="held",expected='saved')
    assert 'Accepted job=' not in same
    assert proof(d,N)['sha256']==before['sha256']
    d.shell('rm','/sdcard/Download/'+filename)
    assert filename not in d.files()
    d.jobs.remove(job)  # intentional restoration reuses the history record
    result=d.save(N,label='restore',restore=True)
    restored=re.search(r'Saved album photo 1/1 (.+\.png) ',result)[1]
    assert proof(d,N,restored)['sha256']==before['sha256']
    assert 'Accepted job='+job+' ' in result
    import shlex
    stem = re.escape(filename[:-4])
    assert re.fullmatch(stem + r'(?: \([1-9]\d*\))?\.png', restored)
    d.shell('rm', shlex.quote('/sdcard/Download/' + restored))
    assert restored not in d.files()
    d.jobs.remove(job)
    again = d.save(N, label='restore-again', restore=True)
    final = re.search(r'Saved album photo 1/1 (.+\.png) ', again)[1]
    assert proof(d, N, final)['sha256'] == before['sha256']
    assert 'Accepted job=' + job + ' ' in again
    d.save(N, label='held-again', expected='saved')
    print('identical restored hashes twice', before['sha256'][:16])


def size_change(d, first):
    N=first
    first=d.save(N,label='before-size-change')
    job=re.search(r'Accepted job=(\d+)',first)[1]
    filename=name(N)
    valid=proof(d,N)
    testfile=d.directory/'wrong-size.dat'
    testfile.write_bytes(b'test truncated')
    d.adb('push',testfile,'/sdcard/Download/'+filename)
    assert int(d.shell('stat','-c','%s','/sdcard/Download/'+filename).strip())==14
    d.jobs.remove(job)
    second=d.save(N,label='after-size-change',restore=True)
    assert 'Accepted job='+job+' ' in second
    actual=re.search(r'Saved album photo 1/1 (.+\.png) ',second)[1]
    assert proof(d,N,actual)['sha256']==valid['sha256']
    assert int(d.shell('stat','-c','%s','/sdcard/Download/'+filename).strip())==14
    d.save(N,label='third',expected='saved')
    print('changed size protected and retry restored complete image, job',job)


def cutout(d, first):
    k='com.android.internal.display.cutout.emulation.corner'
    def option(): return next((s.strip() for s in d.shell("cmd","overlay","list").splitlines() if k in s),'')
    assert option().startswith("[ ]")
    try:
        print(d.shell('cmd','overlay','enable','--user','0',k));time.sleep(4.2)
        assert option().startswith('[x]'),option()
        print(d.shell('am','get-config').splitlines()[0])
        d.show(first)
        time.sleep(1)
        d.save(first,'normal','cutout',arrived=True)
        print(next((s.strip()[:166] for s in d.shell('dumpsys','window','displays').splitlines() if 'DisplayCutout{' in s),''))
    finally:
        d.shell('cmd','overlay','disable','--user','0',k)
        time.sleep(4.2)
        assert option().startswith("[ ]")
    d.save(first+1,'normal','no-cutout')
    print('Split screen:', d.shell('am','supports-split-screen-multi-window'))


def split(d, first):
    """Exercise both panes, the other focus, resize and rotation on AOSP 10."""
    from gallery import APP, TITLE, COMPONENT
    other = 'org.example.prismgallery'
    assert APP != other and d.shell('pm', 'path', other).startswith('package:')
    assert '720x1280' in d.shell('wm', 'size') and 'Override' not in d.shell('wm', 'size')
    assert 'Override' not in d.shell('wm', 'density')
    assert d.shell('getprop', 'ro.build.version.sdk').strip() == '29'
    prior = {k: settings(d, k) for k in ('accelerometer_rotation', 'user_rotation')}

    def check(item):
        time.sleep(.8)
        row = next(s for s in d.shell('dumpsys', 'accessibility').splitlines()
                   if 'title=' + TITLE + ',' in s and 'type=TYPE_APPLICATION' in s)
        frame = re.search(r'bounds=Rect\((\d+), (\d+) - (\d+), (\d+)\)', row)
        x, y, r, b = map(int, frame.groups())
        px, py = d.wait_overlay()
        print('pane', (x, y, r, b), 'button', (px, py), flush=True)
        assert 'focused=true' in row
        assert x or y or r < 720 or b < 1280
        assert x + 48 <= px <= r - 48 and y + 48 <= py <= b - 48
        d.save(item, arrived=True)

    def rotate(rotation):
        d.shell('settings', 'put', 'system', 'user_rotation', str(rotation))
        time.sleep(2.1)

    def close():
        d.shell('am', 'force-stop', other)
        d.shell('am', 'force-stop', APP)
        time.sleep(.7)
    try:
        close()
        d.shell('settings', 'put', 'system', 'accelerometer_rotation', '0')
        rotate(0)
        d.start(other + '/.MainActivity')
        d.start(COMPONENT, '--windowingMode', '3', '--ei', 'item', str(first), '--es', 'mode', 'normal')
        check(first)
        d.tap((230, 1010))
        time.sleep(.8)
        assert not d.overlay(), 'Inactive source retained button'
        d.tap((201, 308))
        d.wait_overlay()
        stacks = d.shell('am', 'stack', 'list')
        primary = re.search(r'Stack id=(\d+) bounds=\[0,0\]\[720,606\]', stacks)
        assert primary, stacks[:400]
        d.shell('am', 'stack', 'resize', primary[1], '0', '0', '720', '780')
        time.sleep(.7)
        d.show(first + 1)
        check(first + 1)
        rotate(1)
        d.show(first + 2)
        check(first + 2)
        rotate(0)
        close()
        d.show(first + 3)
        d.start(other + '/.MainActivity', '--windowingMode', '3')
        time.sleep(1)
        d.tap((310, 980))
        check(first + 3)
        rotate(1)
        d.show(first + 4)
        check(first + 4)
    finally:
        close()
        for key, value in prior.items():
            if value == 'null':
                d.shell('settings', 'delete', 'system', key)
            else:
                d.shell('settings', 'put', 'system', key, value)
        time.sleep(1.5)


def permission(d, first):
    """Drop a previously granted overlay permission while waiting for the source."""
    from device import PKG
    def mode():
        return d.shell('appops', 'get', PKG, 'SYSTEM_ALERT_WINDOW')
    assert 'allow' in mode()
    previous_files = d.files()
    d.show(first, 'delay')
    previous = d.mark_log()
    d.tap(d.wait_overlay())
    try:
        time.sleep(.16)
        d.shell('appops', 'set', PKG, 'SYSTEM_ALERT_WINDOW', 'ignore')
        time.sleep(2.4)
        log = d.log('Prism', since=previous)
        (d.directory / 'revoked.log').write_text(log, encoding='utf8')
        assert 'share item=' in log, log[-500:]
        assert re.search(r'result=(permission|unavailable|cancelled|destroyed)', log), log[-500:]
        assert not d.overlay() and d.files() == previous_files
        assert not any(k in log for k in ('Accepted job=', 'copy item=', 'Acquired screen=', 'WRONG'))
        print('revoked, late dialog ignored, no job', flush=True)
    finally:
        d.shell('appops', 'set', PKG, 'SYSTEM_ALERT_WINDOW', 'allow')
        time.sleep(.65)
        assert 'allow' in mode()
    d.save(first, 'normal', 'retry-after-grant')


def unsupported_link(d, item):
    log = d.save(item, 'unknown', expected='resolver_required')
    assert 'copy item=' + str(item) in log and 'observed=fresh_payload' in log
    assert log.count('share item=') == log.count('copy item=') == 1
    assert 'share item=' + str(item) in log and 'Transfer job=' not in log


def guards(d, first):
    """An obstructed action, no installed resolver, and a missing source file."""
    assert d.shell('getprop', 'ro.build.version.sdk').strip() == '29'
    # Depending on pan/resize, the IME can hide Share or leave it accessible.
    # Determine exposure independently and never accept a covered activation.
    def keyboard():
        return re.search(r'mInputShown=true|mIsInputViewShown=true', d.shell('dumpsys', 'input_method'))
    for item, mode in ((first, 'keyboard'), (first+3, 'keyboard+bottom')):
        d.show(item, mode)
        time.sleep(1)
        assert keyboard()
        share = [n for n in d.nodes() if n['resource-id'].endswith(':id/share')]
        report = d.shell('dumpsys', 'accessibility')
        ime = [line for line in report.splitlines() if 'TYPE_INPUT_METHOD' in line and 'bounds=Rect' in line]
        assert ime, 'No IME frame available for the independent oracle'
        area = re.search(r'bounds=Rect\((-?\d+), (-?\d+) - (\d+), (\d+)\)', ime[0])
        left, top, right, bottom = map(int, area.groups())
        exposed = False
        if len(share) == 1:
            x, y, r, b = map(int, re.findall(r'-?\d+', share[0]['bounds']))
            exposed = (r > x and b > y and not
                       (left <= (x + r) // 2 < right and top <= (y + b) // 2 < bottom))
        print(mode, 'Share', [n['bounds'] for n in share], 'IME', area[0], 'exposed', exposed, flush=True)
        try:
            expected = 'missing_control|ambiguous_target|target_obscured'
            log = d.save(item, mode, arrived=True, expected=expected + ('|accepted' if exposed else ''))
            assert 'method=STATIC' not in log and 'method=ANCHORED' not in log
            if 'Accepted job=' in log:
                assert exposed and 'method=DYNAMIC' in log
            else:
                assert 'share item=' not in log
        finally:
            if keyboard():
                d.back()
    # Keyboard dismissal can resize the original viewer. A link for B is a
    # mismatch. Showing B after copying the link for A must still save A.
    for offset, mode in [(5, 'keyboard+bottom+wrong'), (6, 'keyboard+bottom+after_copy')]:
        d.show(first + offset, mode)
        time.sleep(1)
        assert keyboard()
        try:
            copied_result = 'accepted' if 'after_copy' in mode else 'media_changed'
            log = d.save(first + offset, mode, arrived=True,
                         expected=copied_result + '|missing_control|target_obscured|ambiguous_target')
            assert 'method=STATIC' not in log and 'method=ANCHORED' not in log
            if 'copy item=' in log:
                assert 'result=' + copied_result in log
            else:
                assert 'share item=' not in log
        finally:
            if keyboard():
                d.back()
    d.save(first+4, 'normal', 'retry-without-keyboard')
    unsupported_link(d, first + 1)
    prior = d.files()
    since = d.mark_log()
    log = d.save(first+2, 'missing_file', check=False)
    job = re.search(r'Accepted job=(\d+)', log)[1]
    pattern = 'Transfer job=' + job + ' state=failed'
    end = time.monotonic() + 15
    while pattern not in log and time.monotonic() < end:
        time.sleep(.4)
        log = d.log('Prism', since=since)
    assert pattern in log and d.files() == prior
    print('Missing content failed after acceptance', job, flush=True)
    repaired = d.save(first+2, 'normal', 'source-restored', reuse_job=job)
    assert 'Accepted job=' + job + ' ' in repaired, 'Recovery must reuse the failed job'


def rotation(d, first):
    """Rotate while a successful Share dispatch is awaiting its menu."""
    before = d.files()
    prior = {key: settings(d, key) for key in ('accelerometer_rotation', 'user_rotation')}
    assert prior['user_rotation'] == '0', 'Run from portrait'
    try:
        d.shell('settings', 'put', 'system', 'accelerometer_rotation', '0')
        d.show(first, 'absent')
        old = d.mark_log()
        d.tap(d.wait_overlay())
        deadline = time.monotonic() + 2
        def delta():
            return d.log('Prism', since=old)
        while time.monotonic() < deadline and 'share item=' not in delta():
            time.sleep(.05)
        assert 'share item=' + str(first) in delta() and 'Capture source=' not in delta()
        d.shell('settings', 'put', 'system', 'user_rotation', '1')
        time.sleep(1.2)
        assert '-land-' in d.shell('am','get-config')
        deadline = time.monotonic() + 6
        while time.monotonic() < deadline and 'Capture source=' not in delta():
            time.sleep(.25)
        log = delta()
        (d.directory / 'turn-in-flight.log').write_text(log, encoding='utf8')
        assert log.count('share item=') == log.count('Capture source=') == 1
        assert not any(t in log for t in ('Acquired screen=', 'Accepted job=', 'WRONG', 'copy item='))
        assert d.files() == before
        print('Rotated while waiting', re.search(r'Capture source=.*?result=(\w+)', log)[1], flush=True)
        d.save(first+1, 'normal', 'after-turn')
    finally:
        for key, value in prior.items():
            if value == 'null':
                d.shell('settings', 'delete', 'system', key)
            else:
                d.shell('settings', 'put', 'system', key, value)
        time.sleep(1.2)
    assert '-port-' in d.shell('am', 'get-config')
    d.save(first+2, 'normal', 'portrait-again')


def maintenance(d, first):
    """Exercise screen-specific reset and user-identified repair from the phone UI."""
    def share(log, screen):
        actions = [l for l in log.splitlines() if ' role=SHARE ' in l and ' result=dispatched ' in l]
        assert len(actions) == 1 and ' screen=' + screen + ' ' in actions[0], actions
        return actions[0]

    # Warm both independent workflows before resetting one of them.
    share(d.save(first), 'VIEWER')
    share(d.save(first+1, 'scroll'), 'FEED')
    d.details()
    d.select_screen()
    assert d.visible('Verified revision')
    d.choose('Reset this screen')
    d.choose('Reset', scroll=0)
    time.sleep(.5)
    viewer = share(d.save(first+2), 'VIEWER')
    assert ' cold=true ' in viewer and ' method=DYNAMIC ' in viewer and ' probes=0 ' in viewer
    feed = share(d.save(first+3, 'scroll+shift'), 'FEED')
    assert ' cold=false ' in feed, 'Reset affected another screen'

    d.details()
    d.select_screen()
    d.choose('Repair a control')
    d.choose('Share')
    d.choose('Open app')
    mode = 'moved+changed+reorder'
    d.show(first+4, mode)
    before = d.files()
    previous = d.mark_log()
    d.tap(d.wait_overlay())
    time.sleep(1)
    log = d.log('Prism', since=previous)
    (d.directory / 'mark.log').write_text(log, encoding='utf8')
    assert ' role=SHARE identified=true' in log and d.files() == before
    assert not any(s in log for s in ('share item=', 'Target source=', 'Acquired screen=', 'Accepted job=', 'WRONG'))
    tested = d.save(first+4, mode, 'repaired', arrived=True)
    assert 'verified=true revision=' in tested and ' method=DYNAMIC ' in share(tested, 'VIEWER')
    for offset in range(5):
        proof(d, first + offset)
    print('PASS screen-specific reset, repair without dispatch, five separate files preserved')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('serial')
    parser.add_argument('test', choices=['variants','tiles','display','direct','interrupted','cutout','size','split','permission','guards','resolver','rotation','maintenance'])
    parser.add_argument('--run', required=True)
    parser.add_argument('--first', type=int, required=True)
    args = parser.parse_args()
    assert 1 <= args.first <= 59960
    d = Gallery(args.serial, args.run)
    {'variants': variants, 'tiles': tiles, 'display': display, 'direct': direct,
     'interrupted': interrupted, 'cutout': cutout, 'size': size_change, 'split': split,
     'permission': permission, 'guards': guards, 'resolver': unsupported_link,
     'rotation': rotation, 'maintenance': maintenance}[args.test](d, args.first)


if __name__ == '__main__':
    main()
