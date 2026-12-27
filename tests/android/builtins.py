"""Run only where the built-in package names belong to the isolated fixtures."""
import argparse
from pathlib import Path
import re
import time
from device import Device, ROOT

TT = 'com.zhiliaoapp.musically'
IG = 'com.instagram.android'
TAGS = ['TikTokPostChangeFixture', 'TikTokLandscapeFixture', 'TikTokStoryFixture',
        'InstagramStoryFixture', 'InstagramReelFixture', 'InstagramColumnsFixture', 'RedNoteFixture']
SUITE = [
    ('feed', TT, 'Main', '', 'ok', 1),
    ('replaced', TT, 'Main', 'move_after_share', 'ok', 1),
    ('story', TT, 'Story', '', 'ok', 1),
    ('storyDirect', TT, 'Story', 'direct_tile', 'ok', 1),
    ('storyExpanding', TT, 'Story', 'expanding_tile', 'ok', 1),
    ('storyOpening', TT, 'Story', 'opening_row', 'ok', 1),
    ('storyCovered', TT, 'Story', 'covered_row', 'reject', 0),
    ('storyClipped', TT, 'Story', 'clipped_tile', 'reject', 0),
    ('storyCompeting', TT, 'Story', 'competing_tiles', 'reject', 0),
    ('advancing', TT, 'Story', 'move_after_share', 'ok', 1),
    ('behind', TT, 'Story', 'move_behind_sheet', 'ok', 1),
    ('player', TT, 'Landscape', '', 'ok', 1),
    ('playerChanged', TT, 'Landscape', 'move_after_share', 'ok', 1),
    ('columns', IG, 'Main', '', 'ok', 1),
    ('tray', IG, 'Main', 'tray', 'ok', 1),
    ('tile', IG, 'Main', 'tile', 'ok', 1),
    ('leftMoved', IG, 'Main', 'scroll_left', 'ok', 1),
    ('leftChanged', IG, 'Main', 'move_after_share', 'reject', 0),
    ('missing', IG, 'Main', 'omit_left', 'reject', 0),
    ('reelWrong', IG, 'Reel', 'wrong_result', 'reject', 1),
    ('reel', IG, 'Reel', '', 'ok', 1),
    ('reelSwapped', IG, 'Reel', 'swapped', 'reject', 0),
    ('reelChanged', IG, 'Reel', 'move_after_share', 'reject', 0),
    ('reelSticky', IG, 'Reel', 'sticky', 'ok', 1),
    ('instagramStory', IG, 'Story', '', 'ok', 1),
    ('instagramChanged', IG, 'Story', 'move_behind_sheet', 'ok', 1),
    ('instagramStoryWrong', IG, 'Story', 'wrong_account scroll_after_copy', 'reject', 1),
    ('instagramStorySwipe', IG, 'Story', 'scroll_after_copy', 'ok', 1),
    ('feedSwipe', TT, 'Main', 'scroll_after_copy', 'ok', 1),
    ('playerSwipe', TT, 'Landscape', 'scroll_after_copy', 'ok', 1),
    ('leftSwipe', IG, 'Main', 'scroll_left scroll_after_copy', 'ok', 1),
    ('reelSwipe', IG, 'Reel', 'scroll_after_copy', 'ok', 1),
    ('reelSwipeWrong', IG, 'Reel', 'wrong_result scroll_after_copy', 'reject', 1),
    ('reelCoveredWrong', IG, 'Reel', 'move_after_share wrong_result', 'reject', 1),
]
EXTRA_STORY_TILES = [
    ('storyCaption', TT, 'Story', 'direct_tile caption_only', 'ok', 1),
    ('storyCaptionCovered', TT, 'Story', 'covered_row caption_only', 'reject', 0),
    ('storyPartial', TT, 'Story', 'covered_row partial_cover', 'reject', 0),
    ('storyCaptionPartial', TT, 'Story', 'covered_row caption_only partial_cover', 'reject', 0),
]


SINGLE_COPY = [
    ('storySingleOpening', TT, 'Story', 'single_label opening_row', 'ok', 1),
    ('storySingleCovered', TT, 'Story', 'single_label covered_row', 'reject', 0),
    ('storySinglePartial', TT, 'Story', 'single_label covered_row partial_cover', 'reject', 0),
]

PANEL_COPY = [
    ('storyPanelOpening', TT, 'Story', 'panel_only opening_row', 'ok', 1),
    ('storyPanelCovered', TT, 'Story', 'panel_only covered_row', 'reject', 0),
    ('storyPanelPartial', TT, 'Story', 'panel_only covered_row partial_cover', 'reject', 0),
    ('storyPanelCompeting', TT, 'Story', 'panel_only competing_tiles', 'reject', 0),
]

REEL_RETURN = [
    ('reelReturning', IG, 'Reel', 'sticky delayed_return', 'ok', 1),
    ('reelReturnChanged', IG, 'Reel', 'sticky delayed_return replace_on_return', 'ok', 1),
    ('reelReturnWrong', IG, 'Reel', 'sticky delayed_return wrong_result', 'reject', 1),
    ('reelUnavailable', IG, 'Reel', 'sticky delayed_return stay_hidden', 'ok', 1),
]

REEL_IDENTITY = [
    ('reelInsetWrong', IG, 'Reel', 'inset_author wrong_result', 'reject', 1),
    ('reelHiddenWrong', IG, 'Reel', 'hide_author wrong_result', 'reject', 1),
    ('reelInsetChanged', IG, 'Reel', 'inset_author move_after_share', 'reject', 0),
    ('reelHiddenChanged', IG, 'Reel', 'hide_author move_after_share', 'reject', 0),
    ('reelDescribedWrong', IG, 'Reel', 'inset_author described wrong_result', 'reject', 1),
    ('reelConflicting', IG, 'Reel', 'inset_author conflicting_identity', 'reject', 0),
    ('reelHidden', IG, 'Reel', 'hide_author', 'ok', 1),
    ('reelDescribed', IG, 'Reel', 'inset_author described', 'ok', 1),
]


def ready_story(device, arabic):
    rows = [n for n in device.nodes() if n['package'] == TT]
    assert any(n['text'] == 'Story tab one' for n in rows)
    assert any(n['content-desc'] == ('مشاركة' if arabic else 'Share') for n in rows)


def ready_player(device):
    """Prove the rotated viewer and selected item before using an overlay frame."""
    nodes = [n for n in device.nodes() if n['package'] == TT]
    assert any(n['text'] == 'First rotated post' for n in nodes)
    assert any(n['content-desc'] == 'Fixture rotated Share' for n in nodes)
    players = [n for n in nodes if n['resource-id'].endswith(':id/player_view')]
    assert len(players) == 1
    x1, y1, x2, y2 = map(int, re.findall(r'-?\d+', players[0]['bounds']))
    assert x2-x1 > y2-y1, 'Viewer has not rotated'
    return x2, y2


def scrolled_column(device, directory):
    """Only touch the downloader and the list. Check selected media before each press."""
    device.shell('am', 'force-stop', IG)
    device.start(IG + '/.MainActivity', '--ez', 'scroll_left', 'true')
    time.sleep(1.1)

    def bounds(node):
        return tuple(map(int, re.findall(r'-?\d+', node['bounds'])))

    observations = []
    for case, expected, direction in [('first', 'left1', -1), ('second', 'left2', 1), ('return', 'left1', 0)]:
        device.wait_clipboard_clear()
        nodes = [n for n in device.nodes() if n['package'] == IG]
        scroll = [n for n in nodes if n['class'].endswith('ScrollView') and n['scrollable'] == 'true']
        assert len(scroll) == 1, 'Expected exactly one scrollable column'
        x1, y1, x2, y2 = bounds(scroll[0])
        media = [n for n in nodes if n['resource-id'].endswith(':id/media_group')]
        time.sleep(.5)
        point = device.wait_overlay()
        under = []
        for n in media:
            left, top, right, bottom = bounds(n)
            if left <= point[0] < right and top <= point[1] < bottom:
                under.append(n['content-desc'])
        assert under == [expected + ' post media'], (expected, under, point)
        assert device.overlay() == point, 'Overlay is still moving'
        log = device.capture(*TAGS, position=point)
        (directory / (case + '.txt')).write_text(log, encoding='utf8')
        assert re.findall(r'clicked=(\w+)', log) == [expected], log[-500:]
        assert re.findall(r'copied=(\w+)', log) == [expected]
        assert log.count('Capture source=') == log.count('Acquired screen=') == 1
        assert re.search('Capture source=.* result=(active|saved|accepted) ', log)
        observations.append(expected)
        print(case, expected, 'selected and acquired', flush=True)
        if direction:
            device.wait_clipboard_clear()
            # Swipe the list itself, never the source Share row or the downloader.
            x = x1 + 2 * (x2 - x1) // 3
            assert abs(x-point[0]) > (x2-x1) // 6
            top, bottom = (x, y1+(y2-y1)//10), (x, y2-(y2-y1)//10)
            a, b = (bottom, top) if direction < 0 else (top, bottom)
            device.swipe(a, b, 420)
            time.sleep(.95)
    assert observations == ['left1', 'left2', 'left1']


def main():
    args = argparse.ArgumentParser()
    args.add_argument('serial')
    args.add_argument('cases', nargs='*')
    args.add_argument('--run', default='builtin')
    args.add_argument('--arabic-story', action='store_true',
                      help='Use the mirrored TikTok Story fixture with Arabic Share and Copy labels')
    args.add_argument('--story-tiles', action='store_true',
                      help='Check Story cases and extra caption-only and partial-cover layouts')
    args.add_argument('--scroll-column', action='store_true',
                      help='Swipe the left Home column and verify the item under the button each time')
    args.add_argument('--panel-copy', action='store_true',
                      help='Exercise a labelled Copy action with only its menu group identified')
    args.add_argument('--single-copy', action='store_true',
                      help='Exercise a single labelled button while another tile overlaps it')
    args.add_argument('--reel-return', action='store_true',
                      help='Verify original link acceptance before the retained Copy sheet closes')
    args.add_argument('--reel-identity', action='store_true',
                      help='Check Reel selection with absent, covered and conflicting metadata')
    options = args.parse_args()
    if not __debug__:
        raise SystemExit('Run with assertions enabled')
    device = Device(options.serial)
    assert 'Active default network: none' in device.shell('dumpsys', 'connectivity')
    stories = options.arabic_story or options.story_tiles or options.single_copy or options.panel_copy
    selected = [case for case in SUITE if not stories or case[1:3] == (TT, 'Story')]
    if options.story_tiles:
        selected += EXTRA_STORY_TILES
    if options.scroll_column:
        assert not options.cases and not options.reel_identity and not stories
        assert 'versionName=fixture-1' in device.shell('dumpsys', 'package', IG)
        assert re.fullmatch(r'[a-zA-Z0-9_-]+', options.run)
        directory = ROOT / 'build' / options.run
        directory.mkdir(parents=True, exist_ok=False)
        scrolled_column(device, directory)
        return
    if options.panel_copy:
        assert not options.single_copy and not options.story_tiles
        selected = PANEL_COPY
    if options.single_copy:
        assert not options.story_tiles
        selected = SINGLE_COPY
    if options.reel_return:
        assert not stories and not options.reel_identity
        selected = REEL_RETURN
    if options.reel_identity:
        assert not stories
        selected = [case for case in SUITE if case[2] == 'Reel'] + REEL_IDENTITY
    assert set(options.cases) <= {case[0] for case in selected}, 'Unknown or incompatible fixture case'
    selected = [case for case in selected if not options.cases or case[0] in options.cases]
    for app in {case[1] for case in selected}:
        assert 'versionName=fixture-1' in device.shell('dumpsys', 'package', app)
    directory = ROOT / 'build' / options.run
    directory.mkdir(parents=True, exist_ok=True)
    failed = []
    for case, app, activity, switch, outcome, copies in selected:
        try:
            device.shell('am', 'force-stop', app)
            extras = [arg for name in switch.split() for arg in ('--ez', name, 'true')]
            # Only Instagram stops on a visible selection change before Copy.
            # The covered case independently checks B against A's original ID.
            if 'move_after_share' in switch and activity != 'Story' and case != 'reelCoveredWrong':
                extras += ['--ez', 'expose_change', 'true']
            if case == 'leftChanged':
                extras += ['--ez', 'scroll_left', 'true']
            if options.arabic_story:
                extras += ['--ez', 'arabic_story', 'true']
            device.start(app + '/.' + activity + 'Activity', *extras)
            time.sleep(1.05 if 'player' in case else .65)
            if stories or app == IG or activity == 'Landscape':
                device.wait_clipboard_clear()
            point = None
            if activity == 'Landscape':
                width, height = ready_player(device)
                time.sleep(.55)
                point = device.wait_overlay()
                time.sleep(.35)
                assert point == device.overlay() and 0 < point[0] < width and 0 < point[1] < height
            if stories:
                ready_story(device, options.arabic_story)
                # UI Automator can briefly replace the service window while
                # reading the independent fixture. Verify its return before a tap.
                time.sleep(.55)
                point = device.wait_overlay()
                time.sleep(.35)
                assert device.overlay() == point, 'Overlay moved after Story inspection'
            if activity == 'Reel':
                # Establish the intended media before touching the downloader.
                rows = [n for n in device.nodes() if n['package'] == IG]
                captions = [n for n in rows if n['resource-id'].endswith(':id/clips_caption_component')]
                assert len(captions) == 1 and captions[0]['text'].endswith('/PrismTestA1/')
                if 'conflicting_identity' in switch:
                    assert captions[0]['content-desc'].endswith('/PrismTestB2/')
                if 'hide_author' in switch:
                    assert not any(n['resource-id'].endswith(':id/clips_author_username') for n in rows)
                time.sleep(.45)
            stamp = device.mark_log()
            log = device.capture(*TAGS, position=point)
            if options.reel_return:
                # Sheet cleanup now runs independently of handoff. Observe the
                # later UI outcome without making the transfer wait for it.
                time.sleep(1.12)
                log = device.log(*TAGS, since=stamp)
            (directory / (case + '.txt')).write_text(log, 'utf-8')
            result = re.search(r'Capture source=.*? result=(\w+)', log).group(1)
            copied = log.count('copied=')
            print(case, result, 'copies', copied, 'queued', log.count('Accepted job='), flush=True)
            if 'scroll_after_copy' in switch:
                assert log.count('scroll_after_copy=second') == 1 and copied == 1
                assert log.index('copied=') < log.index('scroll_after_copy=second')
            if 'expose_change' in extras:
                movement, original = {
                    'Main': ('changed_visible_post=second', 'copied=first') if app == TT else
                            ('movedLeftAfterShare', 'copied=left1'),
                    'Landscape': ('pager_moved=second', 'copied=first'),
                    'Reel': ('replaced=B', 'copied=A'),
                }[activity]
                if app == IG:
                    assert result == 'media_changed' and copied == 0
                    assert log.index(movement) < log.index('Capture source=')
                    assert 'Acquired screen=' not in log and 'Accepted job=' not in log
                    assert 'saved=true verified=true' not in log
                    continue
                assert log.index(movement) < log.index(original) < log.index('Acquired screen=')
                assert copied == 1 and result in ('accepted', 'active', 'saved')
            if outcome == 'ok':
                assert result in ['accepted', 'saved', 'active'] and log.count('Acquired screen=') == 1
                assert log.count('Accepted job=') <= 1
                assert copied == copies
            else:
                assert not log.count('Acquired screen=') and not log.count('Accepted job=')
                assert copied <= copies
            if case in ('columns', 'tray', 'tile'):
                assert 'clicked=left' in log and 'clicked=right' not in log
            if case.startswith('reel'):
                assert 'screen=INSTAGRAM_REEL ' in log and 'WRONG' not in log
                assert log.count('clicked=reel') == int(case not in ('reelSwapped', 'reelConflicting'))
                if options.reel_return:
                    assert log.count('viewer hidden') == log.count('sheet closed') == 1
                    assert log.count('copied=') == 1
                    if outcome == 'ok':
                        assert 'copied=A' in log and log.index('Acquired screen=') < log.index('sheet closed')
                    else:
                        assert result == 'media_changed' and ' saved=true verified=true' not in log
                    if case == 'reelUnavailable':
                        assert 'viewer returned' not in log and 'copied=A' in log
                        continue
                    assert 'viewer returned' in log
                    if case == 'reelReturnChanged':
                        assert log.index('Acquired screen=') < log.index('replaced=B')
                        continue
                if case.endswith('Wrong'):
                    assert 'copied=B' in log and result == 'media_changed'
                elif case == 'reelConflicting':
                    assert result == 'ambiguous_target' and 'result=dispatched' not in log
                elif case == 'reelSwapped':
                    assert 'result=dispatched' not in log
                else:
                    assert 'copied=A' in log
                    time.sleep(.4)
                    active = device.shell('dumpsys', 'window')
                    assert any('mCurrentFocus' in s and 'ReelActivity' in s for s in active.splitlines()), 'Exited Reel'
                    rows = device.nodes()
                    expected = 'Selected item B' if case == 'reelSwipe' or case.endswith('Changed') else 'Selected item A'
                    assert any(expected in n['text'] for n in rows), 'Unexpected Reel after capture'
                    assert not any(n['text'] == 'Copy link' for n in rows), 'Share still open'
            if case == 'player':
                assert log.count('share_clicked=first') == log.count('copied=first') == 1
                time.sleep(.4)
                assert ready_player(device) == (width, height), 'Exited the rotated viewer'
            if case == 'missing':
                assert 'clicked=' not in log
            if case.startswith('story') or case in ('advancing', 'behind'):
                assert log.count('share_clicked=') == 1 and 'WRONG' not in log
                if options.arabic_story:
                    assert re.findall(r'Arabic share left=(\d+)', log) == ['22']
                assert log.count('Capture source=') == 1
                assert log.count('copied=tab_one') == copies
                if case in ('storyOpening', 'storyExpanding', 'storySingleOpening', 'storyPanelOpening'):
                    assert 'tile settled' in log and log.index('tile settled') < log.index('copied=tab_one')
                if outcome == 'reject':
                    assert 'role=COPY' not in log or not re.search(r'role=COPY [^\n]+result=dispatched', log)
                    assert result == 'ambiguous_target'
            elif app == IG and activity == 'Story':
                assert log.count('share_clicked=') == log.count('copied=one') == 1
                if 'wrong_account' in switch:
                    assert result == 'media_changed'
        except Exception as problem:
            failed.append(case)
            print('FAIL', case, str(problem)[:360], flush=True)
        time.sleep(.45)
    if failed:
        raise SystemExit('Failed: ' + ', '.join(failed))


if __name__ == '__main__':
    main()
