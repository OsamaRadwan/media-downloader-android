"""Measure repeated presses on the same visible item in the TikTok fixture."""
import argparse
import re
import time

from acceptance import TT, TAGS, restart
from device import Device, ROOT
from measurements import events, record, summary


def run(args):
    device = Device(args.serial)
    assert 'versionName=fixture-1' in device.shell('dumpsys', 'package', TT)
    assert 'Active default network: none' in device.shell('dumpsys', 'connectivity')
    directory = ROOT / 'build' / args.run
    directory.mkdir(parents=True, exist_ok=False)
    device.shell('am', 'force-stop', TT)
    story = args.opening_story or args.direct_story
    tags = ('TikTokStoryFixture',) if story else TAGS
    rows = []
    errors = []
    for n in range(args.samples):
        if args.cold:
            restart(device)
        if n == 0 or args.cold:
            if story:
                flag = 'opening_row' if args.opening_story else 'direct_tile'
                device.start(TT + '/.StoryActivity', '--ez', flag, 'true')
            else:
                device.start(TT + '/.MainActivity')
            time.sleep(.75)
        try:
            point = None
            if args.confirm_visible:
                # A brought-to-front activity can still be animating after
                # am start -W. Confirm the independent test item before pressing.
                shown = [n for n in device.nodes() if n['package'] == TT]
                title, caption = (('fixture_account', 'Story tab one') if story else
                                  ('fixture_first', 'First visible post caption'))
                assert [n['text'] for n in shown if n['resource-id'].endswith(':id/title')] == [
                    title], 'Original source was not in the foreground'
                assert any(n['text'] == caption for n in shown)
                # UIAutomator can briefly detach overlays while inspecting. Wait
                # for a stable button before starting the measured operation.
                time.sleep(.55)
                point = device.wait_overlay()
                time.sleep(.35)
                assert point == device.overlay(), 'Overlay moved after source inspection'
            # Only tap the downloader overlay. The fixture records the actual
            # source Share and Copy clicks independently of the downloader.
            log = device.capture(*tags, position=point)
            target = directory / ('press-%02d.log' % (n+1))
            target.write_text(log, encoding='utf8')
            row = record(target)
            rows.append(row)
            assert row['captures'] == 1 and row['accepts'] <= 1 and not row['wrong']
            assert row['result'] in ('accepted', 'active', 'saved'), row['result']
            assert row['acquired'] is not None
            if story:
                assert row['screen'] == 'TIKTOK_STORY'
                assert log.count('share_clicked=') == log.count('share_clicked=tab_one') == 1
                assert log.count('copied=') == log.count('copied=tab_one') == 1
                if args.opening_story:
                    assert log.index('tile settled') < log.index('copied=tab_one')
                else:
                    assert 'tile settled' not in log
                assert all(int(t['rechecks']) <= 2 for t in events(log, 'Menu'))
            else:
                assert row['screen'] == 'TIKTOK_POST'
                assert log.count('clicked=first') == 1 and log.count('copied=first') == 1
            assert [t['role'] for t in events(log, 'Target') if t['result'] == 'dispatched'] == ['SHARE', 'COPY']
            if args.cold:
                assert row['firstCold'] == 'true'
            print(n+1, row['result'], row['method'], row['sourceCostAll'], row['copyCostAll'], flush=True)
        except Exception as issue:
            errors.append(n+1)
            print('Failed', n+1, repr(issue)[:200], flush=True)
            # An uncertain transition is never a reason to tap again.
            break
        time.sleep(1)
    for field in ('feedback', 'sourceCostAll', 'copyCostAll', 'acquired', 'total'):
        print(field, summary(rows, field))
    if errors:
        raise SystemExit('Check failed at ' + str(errors))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('serial')
    parser.add_argument('--run', required=True)
    parser.add_argument('--samples', type=int, default=32)
    parser.add_argument('--cold', action='store_true')
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--opening-story', action='store_true',
                      help='Exercise the Story menu while a neighboring tile is moving')
    mode.add_argument('--direct-story', action='store_true',
                      help='Exercise the same named Story button with no moving neighbor')
    parser.add_argument('--confirm-visible', action='store_true',
                        help='Check the fixture identity independently before each measured press')
    args = parser.parse_args()
    assert 1 <= args.samples <= 100 and re.fullmatch(r'[A-Za-z0-9_-]+', args.run)
    run(args)
