"""Real overlay and synthetic note views in an isolated, offline emulator."""
import argparse
import re
import time

from device import Device, ROOT

SOURCE = 'com.xingin.xhs'
TAG = 'RedNoteFixture'
# Each archive assigns item IDs by iteration order. Keep the old expectations
# and order intact when extending the live driver for a new verification run.
CR013_VIEWS = {
    'feed': 'share', 'feed_sticky': 'share', 'feed_anonymous_sticky': 'share',
    'feed_changed_sticky': 'media_changed', 'detail': 'more', 'detail_share': 'share',
    'detail_sticky': 'more', 'detail_replaced': 'missing_control',
    'detail_changed_sticky': 'media_changed', 'photo_ready': 'photo', 'photo': 'photo',
    'photo_missing': 'missing_control', 'search_sticky': 'more', 'search_changed': 'media_changed',
    'photo_ready_covered': 'ambiguous_target', 'search_covered': 'ambiguous_target',
    'wide': 'player', 'wide_shift': 'player', 'wide_missing': 'missing_control',
    'zoom': 'more', 'zoom_sticky': 'more', 'zoom_stuck': 'missing_control',
    'zoom_changed': 'media_changed', 'zoom_anonymous': 'ambiguous_target',
    'zoom_blocked': 'missing_control', 'zoom_dialog': 'more', 'zoom_slot': 'more',
    'zoom_slot_action': 'missing_control', 'zoom_slot_badge': 'missing_control', 'zoom_slow': 'more',
    'feed_delayed': 'share', 'feed_delayed_sticky': 'share', 'feed_delayed_changed_sticky': 'media_changed',
    'detail_delayed_sticky': 'more', 'detail_delayed_changed_sticky': 'media_changed',
    'feed_transition_sticky': 'share', 'feed_transition_delayed_sticky': 'share',
    'feed_transition_delayed_changed_sticky': 'media_changed', 'detail_transition_sticky': 'more',
    'detail_transition_delayed_sticky': 'more', 'detail_transition_delayed_changed_sticky': 'media_changed',
}

CR014_VIEWS = {
    **CR013_VIEWS,
    'zoom_sticker': 'more', 'zoom_sticker_action': 'missing_control',
    'zoom_sticker_badge': 'missing_control', 'zoom_sticker_label': 'missing_control',
    'zoom_sticker_inset': 'missing_control',
    'zoom_late': 'more', 'zoom_late_changed': 'media_changed',
}

# The archived expectations remain unchanged. In these cases the fixture
# can change labels during reveal, before Copy, or after setPrimaryClip.
VIEWS = {
    **CR014_VIEWS,
    'zoom_changed': 'more', 'zoom_late_changed': 'more',
    'feed_changed_sticky': 'share', 'detail_changed_sticky': 'more', 'search_changed': 'more',
    'feed_delayed_changed_sticky': 'share', 'detail_delayed_changed_sticky': 'more',
    'feed_transition_delayed_changed_sticky': 'share', 'detail_transition_delayed_changed_sticky': 'more',
    'feed_scroll_after_copy': 'share', 'search_scroll_after_copy': 'more', 'zoom_scroll_after_copy': 'more',
}


def run(d, folder, n, mode):
    assert "Active default network: none" in d.shell("dumpsys", "connectivity")
    d.shell('am', 'force-stop', SOURCE)
    component = '.WideActivity' if mode.startswith('wide') else '.MainActivity'
    d.start(SOURCE + '/' + component, '--es', 'mode', mode, '--ei', 'post', n)
    time.sleep(1.1)
    if mode.startswith('search'):
        d.wait_clipboard_clear()
    point = d.wait_overlay()
    if 'covered' in mode:
        # Independent touch control. A later sibling with no elevation would
        # still draw behind a Material button and would not test occlusion.
        view = next(n for n in d.nodes() if n['resource-id'].endswith((
            ':id/section_share', ':id/tv_view_note')))
        original = d.mark_log()
        d.tap(d.center(view))
        time.sleep(.5)
        probe = d.log(TAG, since=original)
        assert 'WRONG cover' in probe and 'opened=' not in probe and 'opened detail' not in probe
        print('Confirmed physical cover in', mode, flush=True)
        # Inspecting the source can replace the overlay window. Use the live
        # downloader frame following the independent cover probe.
        time.sleep(.55)
        point = d.wait_overlay()
        time.sleep(.3)
        assert d.overlay() == point, 'Overlay still moving after the probe'
    before = d.mark_log()
    d.tap(point)
    stop = time.monotonic() + 12
    while time.monotonic() < stop:
        time.sleep(.34)
        if 'Capture source=' + SOURCE in d.log(TAG, since=before):
            break
    time.sleep(1.75 if mode.startswith(('zoom', 'search')) else .70)
    log = d.log(TAG, since=before)
    (folder / (mode + '.log')).write_text(log, encoding='utf8')
    assert 'WRONG' not in log and 'FATAL EXCEPTION' not in log, log[-700:]
    results = re.findall(r'Capture source=com\.xingin\.xhs screen=(\w+) result=(\w+)', log)
    actions = re.findall(r'opened=(\w+)', log)
    copies = re.findall(r'copied=(\d+)', log)
    jobs = re.findall(r'Accepted job=(\d+)', log)
    print(mode, results, actions, copies, jobs, flush=True)
    assert len(results) == 1, log[-560:]
    screen, result = results[0]
    expected = VIEWS[mode]
    assert screen == ('REDNOTE_PLAYER' if mode.startswith('wide') else
                      'REDNOTE_PHOTO' if mode.startswith(('photo', 'search', 'zoom')) else
                      'REDNOTE_VIDEO' if mode.startswith('feed') else 'REDNOTE_POST')
    if expected in ['missing_control', 'ambiguous_target', 'media_changed']:
        assert result == expected and not jobs and 'Acquired screen=' not in log
        if expected != 'media_changed':
            assert not actions and not copies
        else:
            assert len(actions) == 1 and copies == [str(n)]
    else:
        assert result in ['active', 'accepted', 'saved'] and len(jobs) <= 1
        assert actions == [expected] and copies == [str(n)] and log.count('Acquired screen=') == 1
        assert 'resolver=REDNOTE' in log
    assert log.count('closed once') == int('sticky' in mode)
    if mode.endswith('_scroll_after_copy'):
        assert log.index('copied=') < log.index('scrolled after copy') < log.index('Capture source=')
        assert 'returned to photo' not in log and 'reopened zoom' not in log
    if 'delayed' in mode:
        assert log.count('observed=fresh_payload from=COPY') == 1
    if 'transition' in mode:
        assert log.count('source window not interactive') == log.count('source interactive again') == 1
        returned = log.index('source interactive again')
        assert log.index('Acquired screen=') < log.index('closed once') < returned
    assert log.count('revealed') == int(mode in ('photo', 'photo_missing'))
    assert log.count('opened detail') == int(mode.startswith('search') and 'covered' not in mode)
    assert log.count('returned to photo') == int(mode == 'search_sticky')
    if mode.startswith('zoom'):
        assert log.count('closed zoom') == int(mode not in ('zoom_anonymous', 'zoom_blocked'))
        restore = int(mode in ('zoom', 'zoom_sticky', 'zoom_slot', 'zoom_slow', 'zoom_sticker', 'zoom_late'))
        assert log.count('reopened zoom') == restore
        assert log.count('Return screen=REDNOTE_PHOTO restored=true') == restore
        assert len(re.findall(r'role=RESTORE .*result=dispatched', log)) == restore


if __name__ == '__main__':
    p = argparse.ArgumentParser()
    p.add_argument('serial')
    p.add_argument('cases', nargs='*')
    p.add_argument('--run', required=True)
    p.add_argument('--first', type=int, default=210)
    a = p.parse_args()
    device = Device(a.serial)
    assert 'TEST_ONLY' in device.shell('dumpsys', 'package', SOURCE)
    assert re.fullmatch(r'[A-Za-z0-9_-]+', a.run)
    directory = ROOT / 'build' / a.run
    directory.mkdir(exist_ok=True)
    failed = []
    for index, case in enumerate(VIEWS):
        if a.cases and case not in a.cases:
            continue
        try:
            run(device, directory, a.first + index, case)
        except Exception as error:
            failed.append(case)
            print('FAIL', case, str(error)[:380], flush=True)
    device.shell('am', 'force-stop', SOURCE)
    if failed:
        raise SystemExit('Failed: ' + ', '.join(failed))
