"""Offline CR-014 checks for the published summaries. Does not require a device or SDK."""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import re
from statistics import median
import math

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'docs' / 'verification' / 'cr-014'


def install_identity(raw):
    # Android 10 formats both package timestamps with the current locale's
    # digits. Retain the raw evidence and normalize only decimal glyphs here.
    identity = raw.copy()
    for field in ('firstInstallTime', 'lastUpdateTime'):
        value = ''.join(str(int(c)) if c.isdecimal() else c for c in raw[field])
        assert re.fullmatch(r'[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}', value), field
        identity[field] = value
    return identity


def check_files(documents):
    identifiers, jobs, digests = set(), set(), set()
    installs, signers, labels = {}, set(), set()
    for doc in documents:
        for key, run in doc['runs'].items():
            assert key not in labels, key
            labels.add(key)
            identity = install_identity(run['identity'])
            assert identity['sha256'] == doc['apk']
            signers.add(identity['signer'])
            device = run['device']
            platform = device['getprop ro.build.version.sdk'], device['getprop ro.product.cpu.abi']
            assert installs.setdefault(platform, identity) == identity
            data = run['items']
            assert run['captures'] == len(data) == len({item[0] for item in data})
            assert Counter(it[3] for it in data) == run['outcomes'] == run['timing']['all']['outcomes']
            elapsed = sorted(item[4] for item in data)
            n = len(elapsed)
            assert run['timing']['all']['requests']['total'] == [
                n, round(median(elapsed), 3), elapsed[math.ceil(.95*n)-1]]
            files, size = 0, 0
            for item in data:
                label, _, _, status, _, steps, *values = item
                if status != 'accepted':
                    assert not values
                    continue
                assert len(steps) == len(set(steps)), label
                item_id, job, w, h, length, digest = values
                if label.startswith('item-'):
                    assert int(label.split('-')[1]) == item_id
                assert w == 640 + item_id % 149 and h == 704 + item_id % 109 and length > 0
                assert job > 0 and (platform, job) not in jobs
                assert item_id not in identifiers and digest not in digests
                assert re.fullmatch(r'[0-9a-f]{64}', digest)
                jobs.add((platform, job))
                identifiers.add(item_id)
                digests.add(digest)
                files += 1
                size += length
            assert run['jobs'] == files >= 5 and run['bytes'] == size
            assert all(s['discovery'] == 0 for name, s in run['timing']['all']['steps'].items()
                       if name in ('SHARE/STATIC', 'SHARE/ANCHORED'))
    assert len(signers) == 1 and set(installs) == {
        ('29', 'x86'), ('35', 'arm64-v8a'), ('35', 'x86_64')}
    return len(digests)


def check_profiles(runs):
    example = runs['cr014-arden29']
    assert example['captures'] == 57 and example['jobs'] == 32
    items = {it[0]: it for it in example['items']}
    for case, result in (
            ('existing-file', 'saved'), ('item-31015-story+timeline+unknown', 'resolver_required'),
            ('item-31040-competing', 'ambiguous_target'), ('item-31041-id_mismatch', 'ambiguous_target'),
            ('item-31042-id_only+wrong', 'media_changed'), ('item-31043-wrong', 'media_changed'),
            ('item-31052-fake_copy', 'timeout'), ('item-31056-multi', 'ambiguous_payload')):
        assert items[case][3] == result, case
    for case in ('item-31040-competing', 'item-31041-id_mismatch', 'item-31004-replace'):
        assert items[case][5] == []
    assert items['item-31043-wrong'][5] == ['SHARE/DYNAMIC', 'COPY/DYNAMIC']
    excluded = [it for it in example['items'] if it[3] == 'excluded']
    assert len(excluded) == 3 and all(not it[5] for it in excluded)
    axis = runs['cr014-axis29']
    docs = axis['documents']
    assert docs['unavailable'] == docs['zero'] == docs['again']
    assert docs['few-first'] == docs['few-reloaded'] == docs['fewagain']
    assert docs['few-first'] != docs['few-learned'] and axis['jobs'] == 5
    complete = runs['cr014-scope-c29']
    assert complete['jobs'] == complete['captures'] == 10
    assert {it[1] for it in complete['items']} == {'detail', 'home', 'stories', 'PLAYER'}


def check_configurations(runs):
    change = runs['cr014-nav-change-c29']
    assert change['outcomes'] == {'accepted': 9}
    assert '1184x720-v29' in change['device']['am get-config']
    assert '1248x720-v29' in change['deviceAfter']['am get-config']
    for label, locale, direction, nav in (
            ('rtl', 'ar-rJO', 'ldrtl', '0'), ('rtl-gesture', 'ar-rJO', 'ldrtl', '2'),
            ('en-gesture', 'en-rUS', 'ldltr', '2'), ('en', 'en-rUS', 'ldltr', '0')):
        run = runs['cr014-' + label + '-c29']
        device = run['device']
        assert locale in device['am get-config'] and '-' + direction + '-' in device['am get-config']
        assert device['settings get secure navigation_mode'] == nav
        area = '1248x720-v29' if nav == '2' else '1184x720-v29'
        assert area in device['am get-config'] and 'deviceAfter' not in run
        assert run['package'] == runs['cr014-axis29']['package']
        assert run['outcomes'] == {'accepted': 9}
        assert [r[1] for r in run['items']] == ['VIEWER'] * 4 + ['FEED'] * 4 + ['VIEWER']


def check_imported_feed(destination, series):
    """Replay 33 consecutive confirmed feed choices on the receiving device."""
    seen, cost = Counter(), {}
    previous = 'DYNAMIC'
    changes = []
    for run in (destination, series):
        assert run['identity'] == destination['identity'] and run['package'] == destination['package']
        for label, screen, _, result, _, steps, *_ in run['items']:
            if screen != 'FEED':
                continue
            assert result == 'accepted'
            method = steps[0].split('/')[1]
            if seen['DYNAMIC'] < 2:
                expected = 'DYNAMIC'
            elif seen['ANCHORED'] < 2:
                expected = 'ANCHORED'
            elif cost['DYNAMIC'] * 10 < cost['ANCHORED'] * 9:
                expected = 'DYNAMIC'
            elif cost['ANCHORED'] * 10 < cost['DYNAMIC'] * 9:
                expected = 'ANCHORED'
            else:
                expected = previous
            assert method == expected, label
            if method != previous:
                changes.append((label, method, dict(cost)))
            sample = run['feedShareUs'][label]
            assert 0 < sample <= 5_000_000
            cost[method] = (3 * cost.get(method, sample) + sample) // 4
            seen[method] += 1
            previous = method
    assert seen == {'DYNAMIC': 31, 'ANCHORED': 2}
    assert changes == [
        ('item-35006-feed', 'ANCHORED', {'DYNAMIC': 32557}),
        ('feed-001', 'DYNAMIC', {'DYNAMIC': 32557, 'ANCHORED': 50180})]


def check_calibration(acceptance, timing, scale):
    check_profiles(acceptance['runs'])
    check_configurations(acceptance['runs'])
    for key in ('cr014-verified-methods-c29', 'cr014-series-c29', 'cr014-series-c35'):
        run = timing['runs'][key]
        assert run['coldProcesses'] == 30 and run['warmProcesses'] == 1
        assert run['outcomes'] == {'accepted': 90}
        assert [it[0] for it in run['items']] == [
            f'{phase}-{i:03d}' for phase in ('restart', 'viewer', 'feed') for i in range(30)]
    proof = acceptance['portability']
    source, destination = [acceptance['runs'][proof[k]] for k in ('exportedFrom', 'importedBy')]
    assert source['package'] == destination['package']
    check_imported_feed(destination, timing['runs']['cr014-series-c35'])
    assert source['documents']['learned'] == destination['documents']['portable14'] == proof['sha256']
    assert source['device']['getprop ro.build.version.sdk'] != destination['device']['getprop ro.build.version.sdk']
    assert proof['restart'] == dict(restarted=True, firstReason='layout_changed', firstProbes=0,
                                    reusedOn='item-35010-normal', actualProbes=1, discovery=False)
    assert [it[6] for it in destination['items'][:8]] == [35000, 35001, 35002, 35003, 35010, 35004, 35005, 35006]
    assert [it[5][0] for it in destination['items'][:8]] == [
        'SHARE/' + kind for kind in ('DYNAMIC', 'DYNAMIC', 'STATIC', 'DYNAMIC', 'STATIC',
                                    'DYNAMIC', 'DYNAMIC', 'ANCHORED')]
    recovery = acceptance['runs']['cr014-replacements-e29']
    assert recovery['outcomes'] == {'accepted': 13, 'missing_control': 2}
    dynamic, fixed = ['SHARE/DYNAMIC', 'COPY/DYNAMIC'], ['SHARE/STATIC', 'COPY/DYNAMIC']
    assert [row[5] for row in recovery['items']] == [
        dynamic, dynamic, fixed, [], dynamic, dynamic, dynamic, fixed, [],
        ['MORE/DYNAMIC', *dynamic], ['SHARE/DYNAMIC', 'VIA/DYNAMIC', 'COPY/DYNAMIC'],
        dynamic, dynamic, dynamic, fixed]
    phone, = (run for run in acceptance['runs'].values()
              if run['device']['getprop ro.product.cpu.abi'] == 'arm64-v8a')
    assert phone['outcomes'] == {
        'accepted': 20, 'missing_control': 2, 'media_changed': 1, 'ambiguous_target': 1}
    anchored = ['SHARE/ANCHORED', 'COPY/DYNAMIC']
    assert [row[5] for row in phone['items'][:6]] == [
        dynamic, dynamic, fixed, dynamic, dynamic, anchored]
    assert [row[5] for row in phone['items'][11:]] == [
        [], [], dynamic, dynamic, dynamic, fixed, [],
        ['MORE/DYNAMIC', *dynamic], ['SHARE/DYNAMIC', 'VIA/DYNAMIC', 'COPY/DYNAMIC'],
        dynamic, dynamic, dynamic, fixed]
    # A verified replacement, the menu detour and the restored toolbar each
    # need their own revision. Only the final toolbar can regain its shortcut.
    assert 'recovered-source' in recovery['documents']
    for run in (phone, recovery):
        assert [int(row[2]) for row in run['items'][-11:]] == [2] * 5 + [3, 4, 5, 5, 5, 5]
    policy = timing['policy']
    for screen, rule in policy['workflows'].items():
        actual = [item[5][0].split('/')[1] for label in ('primer', 'series')
                  for item in timing['runs'][policy[label]]['items'] if item[1] == screen]
        assert actual[:2] == ['DYNAMIC', 'DYNAMIC']
        assert actual[2] == ('STATIC' if screen == 'VIEWER' else 'ANCHORED')
        assert Counter(actual) == rule['actionsIncludingPrimer']
        assert [m for i, m in enumerate(actual) if not i or m != actual[i-1]] == [
            change['method'] for change in rule['switches']]
    paced = timing['runs']['cr014-scale-paced-c35']
    reference = scale['runs']['cr014-scale-c35']
    assert paced['identity'] == reference['identity'] and paced['package'] == reference['package']
    assert paced['outcomes'] == {'accepted': 30}
    assert [item[6] for item in paced['items']] == list(range(39100, 39130))
    assert all([step.split('/')[0] for step in item[5]] == ['SHARE', 'COPY'] for item in paced['items'])
    assert paced['pacedRegistry']['profiles'] == 100
    assert {'profiles=100', 'indexEntries=101', 'unrelatedReads=0'} <= set(paced['pacedRegistry']['registry'].split())
    assert len(scale['runs']) == 2
    for run in scale['runs'].values():
        assert set(run['scale']) == {'scale-000', 'scale-010', 'scale-100'}
        for key, data in run['scale'].items():
            assert not data['errors'] and data['idleTargets'] == 0 and data['idleWall'] >= 8
            assert 'unrelatedReads=0' in data['registry'].split()
            assert run['timing'][key]['outcomes'] == {'accepted': 33}


def check_windows(windows):
    for run, group in windows.items():
        rows = group['events']
        assert group['observations'] == len(rows) == len({row[0] for row in rows}), run
        assert group['outcomes'] == Counter(row[2] for row in rows), run
        for _, screen, status, job, steps, _ in rows:
            if screen != 'manual':
                assert bool(job) == (status == 'accepted'), (run, status)
            assert all(s.endswith(('/DYNAMIC', '/ANCHORED', '/STATIC')) for s in steps), run


def check_recovery(inputs):
    shots = {}
    jobs = set()
    for key, total in (('pagedRecovery', 19), ('crossSourceRecovery', 14), ('reelRecovery', 6)):
        series = inputs[key]
        assert len(series['events']) == len(series['targets']) == total
        targets = {t[0]: t for t in series['targets']}
        assert set(targets) == {e[0] for e in series['events']}
        for row in series['events']:
            label, _, result, job, actions, _ = row
            _, _, method, _, _, discovery, outcome, inspected, _ = targets[label]
            if method in ('STATIC', 'ANCHORED'):
                assert not discovery and inspected >= 1, label
            if result == 'accepted':
                assert outcome == 'dispatched' and actions == ['SHARE/' + method, 'COPY/DYNAMIC'], label
            else:
                assert method == 'NONE' and outcome != 'dispatched', label
            if label in ('destination', 'publish', 'ambiguous', 'numberOnly',
                         'contradiction', 'instagram-unrelated'):
                assert result in ('missing_control', 'ambiguous_target') and not actions and not job
            else:
                assert result == 'accepted' and job not in jobs and len(actions) == 2
                jobs.add(job)
                assert actions[-1] == 'COPY/DYNAMIC' and actions[0].startswith('SHARE/')
        for event in series['targets']:
            assert event[0] not in shots
            shots[event[0]] = event
    assert len(jobs) == 33 and len(shots) == 39
    for label in ('changed', 'movedOnly', 'facebook-replacement', 'rednote-replacement', 'reel-replacement'):
        _, _, method, _, fallback, discovery, result, *_ = shots[label]
        assert method == 'DYNAMIC' and fallback and discovery and result == 'dispatched'
    for label in ('afterRestart', 'movedRestart', 'facebook-restart', 'rednote-restart', 'reel-restart'):
        assert shots[label][1:4] == ['STATIC', 'STATIC', 'compatible']
        assert shots[label][5:7] == [False, 'dispatched']
    assert shots['instagram-replacement'][2] == 'DYNAMIC'


def check_chooser(samples):
    for key, group in samples.items():
        rows = group['cases']
        expected = Counter(row[1] for row in rows)
        assert expected == group['timing']['outcomes']
        assert all(0 <= row[2] <= 6 and row[3] >= 0 for row in rows)
        if key == 'chooser-fixed29':
            assert expected == {'media_changed': 4, 'timeout': 1}
            assert rows[-1][1] == 'timeout'
        else:
            assert rows[-1][1] == 'accepted'
            assert expected == {'media_changed': len(rows)-1, 'accepted': 1}
    assert len(samples['destination-c29']['cases']) == 30


def check_probes(data):
    assert set(data['runs']) == {'api29', 'api35'}
    versions = data['companionByApi']
    assert versions.keys() == data['runs'].keys()
    assert all(set(pair) == {'1', '2'} for pair in versions.values())
    assert len({apk for pair in versions.values() for apk in pair.values()}) == 4
    assert data['previousUiCompanion'] == versions['api29']['1']
    assert re.fullmatch(r'[0-9a-f]{64}', data['companionDexSha256'])
    for probe in data['runs'].values():
        assert len(probe['windows']) == 9 and len(probe['upgrade']) == 10
        assert all('=PASS' in row for row in probe['upgrade'])
        assert any('source-silent' in row for row in probe['media'])
        assert any('3 concurrent requests' in row for row in probe['offlineTransfers'])
        for name in ('sameVersion', 'acrossUpdate'):
            stage = probe[name]
            assert stage['interruptedAt'] == [
                'profile_migration', 'profile_migration', 'partial_profile',
                'profile_commit', 'before_commit', 'after_commit_before_ack']
            assert 'exact backup and removal' in stage['migration']
            assert 'active=1 staged=2 lazyReads=1 removed=true late=4' in stage['profiles']
            assert 'passed job=6700 replays=3 extraTransfers=0' in stage['acceptance']


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk', type=Path, help='Also require this exact signed development build')
    args = parser.parse_args()
    if not __debug__:
        parser.error('Enable Python assertions')
    names = ('acceptance', 'timing', 'scale', 'sources', 'layouts', 'probes')
    docs = [json.loads((ARCHIVE / (k + '.json')).read_bytes()) for k in names]
    apk, = {doc['apk'] for doc in docs}
    assert apk == 'b1a313614fa243097f59637a1ae1de36f135b16484347898faae09aac1a5690b'
    if args.apk:
        assert hashlib.sha256(args.apk.read_bytes()).hexdigest() == apk
    count = check_files(docs[:3])
    check_calibration(*docs[:3])
    sources, layouts, probes = docs[3:]
    assert len(sources['sourceApks']) == 4 and all(d['match'] for d in sources['sourceApks'])
    check_windows(sources['sourceRuns'])
    assert sum(r['observations'] for r in sources['sourceRuns'].values()) == 140
    assert sources['sourceRuns']['facebook']['hidden'] == ['reelPublish']
    check_windows(sources['additionalRuns'])
    check_recovery(sources['additionalRuns'])
    feed_jobs = set()
    for label in ('arabicFeed', 'arabicWarm', 'arabicQuiet'):
        sample = sources['additionalRuns'][label]
        assert sample['outcomes'] == {'accepted': 30}
        feed_jobs.update(r[3] for r in sample['events'])
    assert len(feed_jobs) == 90
    check_windows(layouts['runs'])
    manual = layouts['runs']['cr014-extra-c29-direct']['events']
    assert [r[2] for r in manual if r[1] == 'manual'] == ['accepted', 'replay', 'active']
    assert len({r[3] for r in manual if r[1] == 'manual'}) == 1
    collision, = layouts['runs']['cr014-collision-c29']['events']
    assert collision[2:5] == ['timeout', 0, ['SHARE/DYNAMIC']]
    check_chooser(layouts['chooser'])
    check_probes(probes)
    print(f'CR-014 archive verified. {count} unique gallery files across the three installations.')


if __name__ == '__main__':
    main()
