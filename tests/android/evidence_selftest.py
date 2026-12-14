"""Negative controls for the archived CR-013 verification. Never modifies files."""
from contextlib import redirect_stdout
from io import StringIO
from unittest.mock import patch

import verify_evidence as verify


# Description, run, fixture case, field, deliberately incorrect value.
REQUESTS = [
    ('probe before local verification', 'roundtrip-import29', 'imported', 'probes', '1'),
    ('position reused with no probe', 'roundtrip-import29', 'device-restart', 'probes', '0'),
    ('mismatched item taught a selector', 'finalcheck-gallery35', 'wrong-item', 'learned', 'True'),
    ('duplicate copy', 'finalcheck-panel35', 'storyPanelOpening', 'fixtureCopy', '2'),
    ('competitor activated', 'finalcheck-panel-rtl35', 'storyPanelCompeting', 'copied', '1'),
    ('early decision', 'finalcheck-transition35', 'feed_transition_sticky', 'returnedBeforeDecision', 'False'),
    ('ignored delayed payload', 'finalcheck-transition35', 'detail_transition_delayed_sticky', 'freshWait', '80'),
    ('admission lost', 'finalcheck-gallery35', 'A', 'jobs', ''),
    ('missing duration', 'finalcheck-gallery35', 'E', 'copyCostAll', '0.001'),
    ('previous bug erased', 'menu-social35', 'reelWrong', 'copiedOther', '0'),
    ('viewer not ready', 'delivery-return35', 'reelReturning', 'viewerBeforeDecision', 'False'),
    ('second click', 'delivery-return35', 'reelReturnWrong', 'copyClicks', '2'),
    ('wrong media mistaken for A', 'delivery-return35', 'reelReturnWrong', 'copiedOther', '0'),
    ('change missing', 'delivery-return35', 'reelReturnChanged', 'reelReplaced', '0'),
    ('unavailable learned', 'delivery-return35', 'reelUnavailable', 'learned', 'True'),
    ('missed failure', 'before-return-reel35', 'reelReturning', 'result', 'active'),
    ('multiple admissions', 'delivery-return35', 'reelReturning', 'accepts', '2'),
    ('wrong Instagram source', 'delivery-social35', 'tile', 'sourceLabels', 'right'),
    ('actual source wrong', 'delivery-scroll29', 'second', 'sourceLabels', 'left1'),
    ('boot reused another file', 'delivery-import35', 'device-restart', 'openedItems', '37503'),
    ('copy twice after wait', 'delivery-return29', 'reelReturning', 'copyClicks', '2'),
    ('unacknowledged job', 'delivery-gallery35', 'E', 'acknowledged', 'False'),
    ('inactive request learned', 'delivery-gallery35', 'two-buttons', 'learned', 'True'),
    ('admitted a changed post', 'delivery-social29', 'playerChanged', 'acquired', '1'),
    ('wrong location after import', 'delivery-import29', 'imported', 'probes', '1'),
    ('stationary promoted early', 'delivery-import29', 'local-second', 'method', 'STATIC'),
    ('file read twice', 'delivery-scale35', 'scale-010-10', 'downloadReads', '2'),
    ('cold registry press lost', 'delivery-scale29', 'scale-100-00', 'firstCold', 'false'),
    ('unexpected media scan', 'delivery-scale29', 'scale-010-28', 'mediaDiscovery', 'true'),
    ('saved position not rechecked', 'delivery-scale29', 'scale-000-13', 'probes', '0'),
    ('unrelated profile read', 'delivery-scale35', 'scale-100-15', 'profileReads', '1'),
    ('warm assigned cold', 'delivery-time-warm35', 'press-01', 'firstCold', 'true'),
    ('no cold restart', 'delivery-time-cold35', 'press-12', 'process', ''),
    ('missing time link', 'delivery-source35', 'press-18', 'acquired', ''),
    ('wrong source proof', 'delivery-ready35', 'press-21', 'fixtureShare', '2'),
    ('warm cache in cold group', 'delivery-coldanchor29', 'item-37556-scroll', 'firstCold', 'false'),
    ('missing process trace', 'delivery-colddynamic29', 'item-37600-scroll+removed_anchor', 'process', ''),
    ('suppressed second probe', 'delivery-colddynamic29', 'item-37600-scroll+removed_anchor', 'probes', '1'),
    ('resolver outcome disguised', 'delivery-resolver29', 'item-39801-unknown',
     'result', 'missing_control'),
    ('steady frame assigned to another job', 'delivery-barfade29', 'item-39702-pinned+steady',
     'shareItem', '39703'),
    ('cold retry got another job', 'delivery-time-cold29', 'press-08', 'jobs', '3001'),
    ('anchor promoted on first press', 'delivery-anchor29', 'item-36400-scroll', 'method', 'ANCHORED'),
    ('reacquired control hidden', 'delivery-dynamic29', 'item-36500-scroll+removed_anchor',
     'fallback', 'false'),
    ('moving control treated as static', 'delivery-anchor29', 'item-36402-scroll', 'method', 'STATIC'),
    ('missed post inspection', 'delivery-anchor29', 'item-36401-scroll+shift', 'mediaVisits', '0'),
    ('omitted fallback probe', 'delivery-mixed29', 'item-36607-scroll', 'probes', '1'),
    ('ready press counted twice', 'delivery-ready29', 'press-15', 'copyClicks', '2'),
    ('caption not ready', 'delivery-source29', 'press-21', 'settledBeforeCopy', 'False'),
]

IMAGES = [
    (37003, 'name', 'other.png'),
    (37001, 'bytes', 11),
    (37104, 'width', 601),
    (38414, 'name', 'wrong.png'),
    (37550, 'bytes', 1),
    (39963, 'sha256', '0' * 64),
    (40604, 'sha256', '0' * 64),
]


def main():
    if not __debug__:
        raise SystemExit('Run without -O so assertions are enabled')
    report = verify.data('menu/verification')
    host = verify.data('tests')['host']
    requests = verify.rows('menu/requests')
    controls = verify.rows('menu/controls')
    images = verify.data('menu/images')
    frames = verify.data('menu/frames')
    original_rows, original_data = verify.rows, verify.data

    def rows(name):
        if name == 'menu/requests':
            return requests
        if name == 'menu/controls':
            return controls
        return original_rows(name)

    def data(name):
        if name == 'menu/frames':
            return frames
        return images if name == 'menu/images' else original_data(name)

    def check():
        with redirect_stdout(StringIO()):
            verify.menu_checks(report, host, set())

    def reject(label, row, key, wrong):
        original = row[key]
        assert wrong != original, label
        try:
            row[key] = wrong
            check()
        except AssertionError:
            return
        finally:
            row[key] = original
        raise AssertionError('Undetected evidence change: ' + label)

    # Prove that the same verifier succeeds before and after the changes.
    with patch.object(verify, 'rows', rows), patch.object(verify, 'data', data):
        check()
        for label, run, case, key, value in REQUESTS:
            row, = [r for r in requests if r['run'] == run and r['case'] == case]
            reject(label, row, key, value)
        for item, key, value in IMAGES:
            row, = [r for r in images if r['item'] == item]
            reject('file %d %s' % (item, key), row, key, value)
        timing = frames['delivery-toolbar29'][1]
        reject('mismatched frame owner', timing, 'item', 39500)
        reject('local cost lost', timing, 'localUs', 0)
        reject('impossible frame duration', timing, 'framesUs', [[100, -200]])
        reject('frame observation missing', timing, 'framesUs', [])
        reject('Android bytes changed before import', report['directAndroid']['target'], 'android', '0' * 64)
        reject('unexpected host file length', report['directAndroid']['source'], 'bytes', 1160)
        check()
    print('Clean evidence passed. Rejected', len(REQUESTS) + len(IMAGES) + 6, 'in-memory changes.')


if __name__ == '__main__':
    main()
