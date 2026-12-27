"""Offline CR-013 evidence checks. These check consistency, not the original device UI."""
import argparse
import csv
import hashlib
import json
import math
import uuid
import zipfile
from collections import Counter, defaultdict
from decimal import Decimal
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / 'docs' / 'verification' / 'cr-013'


def data(name):
    return json.loads((DATA / (name + '.json')).read_text(encoding='utf-8'))


def rows(name):
    with (DATA / (name + '.csv')).open(encoding='utf-8', newline='') as stream:
        return list(csv.DictReader(stream))


def key(row):
    group = row['group'] if 'group' in row else (row['apk'], row['device'])
    return group, row['run'], row['case']


def check_cost(row, field, attempts, component='local'):
    values = [Decimal(part[component]) for part in attempts if part[component]]
    assert (Decimal(row[field]) if row[field] else None) == (sum(values) if values else None), (key(row), field)


def joined(prefix=''):
    requests = rows(prefix + 'requests')
    attempts = rows(prefix + 'controls')
    by_request = defaultdict(list)
    for step in attempts:
        by_request[key(step)].append(step)
        if step['result'] == 'changed_before_action':
            assert Decimal(step['action']) == 0, key(step)
    indexed = {key(row): row for row in requests}
    assert len(requests) == len(indexed) and by_request.keys() <= indexed.keys()
    for trial, row in indexed.items():
        actions = by_request[trial]
        assert [int(step['step']) for step in actions] == list(range(int(row['targets']))), trial
        assert all(step['outcome'] == row['result'] for step in actions), trial
        assert row['captures'] == '1' and row['wrong'] == '0' and int(row['accepts']) <= 1, trial
        assert int(row['accepts']) == int(row['result'] == 'accepted'), trial
        check_cost(row, 'sourceCostAll', [x for x in actions if x['role'] in ('SHARE', 'MORE')])
        check_cost(row, 'copyCostAll', [x for x in actions if x['role'] == 'COPY'])
        check_cost(row, 'controlCostAll', actions)
        check_cost(row, 'validationAll', actions, 'validation')
        check_cost(row, 'dispatchAll', actions, 'action')
    print(prefix or 'Initial', len(requests), 'captures,', len(attempts), 'attempts. Joined outcomes and costs verified.')
    return indexed, by_request


def controls():
    indexed, _ = joined()
    timed = [row for row in indexed.values() if row['group'] == 'timing']
    assert Counter(row['method'] for row in timed) == {'STATIC': 89, 'ANCHORED': 100, 'DYNAMIC': 138}
    assert all(r['discovery'] == 'false' for r in timed if r['method'] in ('STATIC', 'ANCHORED'))
    assert all(r['transfer'] and r['accepts'] == '1' for r in timed)
    for cold, count in [(True, 128), (False, 199)]:
        subset = [row for row in timed if ('cold' in row['run']) == cold]
        assert len(subset) == count
        for field in ('feedback', 'sourceCostAll', 'copyCostAll'):
            p95 = sorted(Decimal(r[field]) for r in subset)[math.ceil(.95 * count) - 1]
            print('API 29', 'cold' if cold else 'warm', count, field, 'p95', p95, 'ms')
    return indexed


def check_files(cases, first, digests):
    assert [row['item'] for row in cases] == list(range(first, first + 5))
    assert len({row['job'] for row in cases}) == 5
    for row in cases:
        item = row['item']
        assert row['result'] == 'accepted' and row['bytes'] > 0 and row['name'].endswith('.png')
        assert (row['width'], row['height']) == (640 + item % 149, 704 + item % 109)
        assert row['sha256'] not in digests
        digests.add(row['sha256'])


def followup_checks(report, host, digests):
    indexed, steps = joined('followup/')
    assert report['host'] == host
    assert report['phone']['sha256'] == report['signed']
    physical = report['physicalFollowup']
    assert report['phoneRestartChecked'] and report['phoneRemovalChecked']
    assert all(physical[k] for k in ('beforeCleanup', 'birchRemovedIdentity', 'afterRestartIdentity',
                                    'bootChanged', 'serviceBoundAfterReboot', 'meadowAfterReboot', 'home',
                                    'birchIntegrationRemoved', 'meadowIntegrationRemoved', 'meadowAfterRemoval',
                                    'birchAPKRemoved', 'meadowAPKRemoved', 'observerRemoved'))
    assert physical['afterCleanup'] == report['phone'] and physical['testDocumentsRemoved'] == 6
    assert physical['fixtureAPKs']['org.birch.collection'] == report['galleryAPKs']['org.birch.collection']
    assert physical['earlierFilesRechecked'] == list(range(2900, 2905))
    assert physical['historyAfterRemoval'] == {'org.birch.collection': 8, 'org.meadow.frames': 12}
    assert report['reconstructedSHA256'] == report['signed']
    assert {'fix-import29', 'fix-import35', 'fix-accept29', 'fix-accept35'} <= report['emulators'].keys()
    assert set(report['totals']) == {r['apk'] for r in indexed.values()} == {'fixed', 'initial'}
    for for_apk, totals in report['totals'].items():
        samples = [r for r in indexed.values() if r['apk'] == for_apk]
        assert totals['requests'] == len(samples)
        assert totals['results'] == Counter(r['result'] for r in samples)
        assert totals['targets'] == sum(int(r['targets']) for r in samples)
        assert totals['wrong'] == 0
    for run, info in report['emulators'].items():
        assert info['afterMatches'] and info['installation']['sha256'] == report['signed'], run
        assert info['installation']['signer'] == report['signer'], run
        assert run.endswith(info['device']['getprop ro.build.version.sdk']), run
    profile = (ROOT / 'tests/fixtures/PrismGallery/birch-v1.json').read_bytes()
    assert hashlib.sha256(profile).hexdigest() == report['portableSHA256']
    assert json.loads(profile)['package'] == 'org.birch.collection'

    def selections(run, device='API29', apk='fixed'):
        return {case: r for ((version, source), group, case), r in indexed.items()
                if (group, source, version) == (run, device, apk)}

    def expect_one_copy(row, moving=True):
        assert row['fixtureShare'] == row['fixtureCopy'] == row['copied'] == '1', key(row)
        assert row['settledBeforeCopy'] == ('True' if moving else '') and int(row['rechecks']) <= 2
        assert [s['role'] for s in steps[key(row)] if s['result'] == 'dispatched'] == ['SHARE', 'COPY']
        assert row['acquired'] and row['result'] in ('accepted', 'active', 'saved')

    before = selections('tile-baseline', apk='initial')['storyOpening']
    assert before['result'] == 'ambiguous_target' and before['fixtureCopy'] == '0'
    for group in ('social-fixed', 'social-repeat'):
        suite = selections(group)
        expect_one_copy(suite['storyOpening'])
        expect_one_copy(suite['storyExpanding'])
        for label in ('storyClipped', 'storyCovered', 'storyCompeting'):
            row = suite[label]
            assert row['fixtureCopy'] == row['accepts'] == '0' and row['result'] == 'ambiguous_target'
            assert not row['acquired'] and int(row['rechecks']) <= 2
            assert not any(s['role'] == 'COPY' and Decimal(s['action']) for s in steps[key(row)])
    assert len(set(selections('social-fixed')) | set(selections('social-repeat'))) == 26
    for group in ('cr013-followup-notes-delay', 'cr013-followup-notes-transition'):
        cases = selections(group)
        assert len(cases) == 6
        for label, row in cases.items():
            if 'delayed' in label:
                assert int(row['freshWait']) >= 1200
            assert row['copied'] == '1' and int(row['closed']) == int('sticky' in label)
            assert row['result'] == ('media_changed' if 'changed' in label else 'accepted')
    print('Controlled Story rechecks, ambiguous controls and delayed sheet returns verified.')

    def check_story_series(stem, api, moving=True):
        def cases(temperature):
            return selections('fix-%s-%s%d' % (stem, temperature, api), 'API' + str(api))

        prime = cases('prime')
        assert len(prime) == 1
        outcomes = set()
        for part, cold in [('prime', None), ('cold', 'true'), ('warm', 'false')]:
            samples = list(cases(part).values())
            assert len(samples) == (1 if part == 'prime' else 30)
            for item in samples:
                assert item['screen'] == 'TIKTOK_STORY' and item['actionCount'] == '2'
                expect_one_copy(item, moving)
                if cold is not None:
                    assert item['firstCold'] == cold
                if item['jobs']:
                    outcomes.add(item['jobs'])
                attempts = steps[key(item)]
                assert all(Decimal(x['action']) == 0 for x in attempts if x['result'] != 'dispatched')
                assert int(item['menuWaits']) <= 2
            if part != 'prime':
                measures = []
                for field in ('feedback', 'sourceCostAll', 'copyCostAll'):
                    values = sorted(Decimal(r[field]) for r in samples)
                    p95 = values[math.ceil(len(samples) * .95) - 1]
                    measures.append('%s=%s ms (%d over 100)' % (field, p95, sum(v > 100 for v in values)))
                print(stem, api, part, len(samples), 'single copies, p95', ', '.join(measures))
        # A force-stopped offline transfer may be acknowledged again on a new
        # intentional press, but it must not turn into another transfer row.
        assert len(outcomes) == 1

    check_story_series('story', 29)
    check_story_series('story', 35)
    check_story_series('hardware', 35)
    check_story_series('direct', 35, moving=False)
    graphics = report['renderers']
    assert 'SwiftShader' in graphics['software']['gles']
    assert 'Intel' in graphics['hardware']['gles']
    for name, info in graphics.items():
        assert info['downloaderSHA256'] == report['signed'] and info['offline'] and info['readOnly']
        for field in ('fixtureSHA256', 'cores', 'density', 'resolution', 'navigation', 'font'):
            assert info[field] == graphics['software'][field], (name, field)
    assert graphics['software']['cores'] == 2 and graphics['software']['resolution'] == '1080x2400'
    anchors = selections('fix-anchor29')
    assert len(anchors) == 32
    assert all(r['result'] == 'accepted' for r in anchors.values())
    for r in indexed.values():
        if r['run'] in ('fix-feed29', 'fix-anchor29', 'fix-repeat29', 'fix-matched29') and r['method'] == 'ANCHORED':
            assert r['discovery'] == 'false' and int(r['probes']) in (1, 2)
    mixed = selections('fix-both29')
    assert len(mixed) == 27 and mixed['intentional-duplicate']['result'] == 'saved'
    assert mixed['item-33622-stale']['result'] == 'timeout'
    assert mixed['item-33618-wrong']['result'] == 'media_changed'
    assert all(not r['acquired'] for r in mixed.values() if r['result'] not in ('accepted', 'saved'))

    hmd = selections('phone', 'HMD')
    earlier = selections('earlier-live', 'HMD', 'initial')
    for label, method, cold in [('warm', 'DYNAMIC', 'false'), ('cold', 'DYNAMIC', 'true'),
                                ('static', 'STATIC', 'false')]:
        samples = [hmd['fix-%s-%02d' % (label, i)] for i in range(1, 31)]
        assert all(r['cold'] == cold and r['method'] == method and r['result'] == 'saved'
                   and r['fixtureOpen'] == r['accepts'] == '0' for r in samples)
        if method == 'STATIC':
            assert all(r['probes'] == '1' and r['discovery'] == 'false' for r in samples)
        for field in ('feedback', 'sourceCostAll', 'copyCostAll'):
            p95 = sorted(Decimal(r[field]) for r in samples)[math.ceil(len(samples) * .95) - 1]
            print('HMD', label, field, 'p95', p95, 'ms')
    for label, outcome in [('wrong', 'media_changed'), ('two-items', 'ambiguous_target'),
                           ('two-actions', 'missing_control')]:
        row = hmd['fix-birch-' + label]
        assert row['result'] == outcome and not row['learned'] and not row['acquired']
    assert [hmd['fix-birch-' + label]['method'] for label in ('train-1', 'train-2', 'reused')] == [
        'DYNAMIC', 'DYNAMIC', 'STATIC']
    phone_images = data('followup/phone-gallery')
    assert {r['case'] for r in phone_images} >= {'fix-birch-' + l for l in 'ABCDE'}
    initial_files = list(range(30001, 30006)) + list(range(31000, 31008))
    assert physical['beforeFiles'] == physical['afterRemovalFiles'] == initial_files
    assert physical['afterRestartFiles'] == physical['afterCleanupFiles'] == initial_files + [30006, 30007]
    assert physical['afterCleanupFiles'] == [image['item'] for image in phone_images]
    assert len({image['job'] for image in phone_images}) == len(phone_images)
    assert hmd['fix-meadow-after-removal']['jobs'] == '4413'
    reboot = hmd['fix-meadow-reboot']
    assert reboot['jobs'] == '4414' and reboot['cold'] == 'true' and reboot['method'] == 'DYNAMIC'
    assert reboot['actionCount'] == '2' and reboot['state'] == 'complete'
    for image in phone_images:
        row = (hmd if image['case'].startswith('fix-') else earlier)[image['case']]
        assert image['opens'] == 1 and str(image['job']) == row['jobs']
        assert row['state'] == 'complete' and int(row['finalBytes']) == image['bytes']
        assert (image['width'], image['height']) == (640 + image['item'] % 149, 704 + image['item'] % 109)
        assert image['sha256'] not in digests
        digests.add(image['sha256'])

    em_images = data('followup/emulator-gallery')
    assert len({(i['device'], i['job']) for i in em_images}) == len(em_images)
    assert len({i['item'] for i in em_images}) == len(em_images)
    for img in em_images:
        # Derive the expected filename from the chosen item and test app.
        # Neither the copied URI nor the downloader's output drives this oracle.
        package = 'org.linden.frames' if img['run'].startswith('fix-accept') else 'org.birch.collection'
        uri = 'content://%s.images/images/%d' % (package, img['item'])
        item_key = uuid.UUID(bytes=hashlib.md5(uri.encode()).digest(), version=3).hex
        assert img['name'] == package + '_PostID_img' + item_key + '_photo_001-of-001.png'
        row = indexed[('fixed', img['device']), img['run'], img['label']]
        assert img['result'] == row['result'] == 'accepted' and row['state'] == 'complete'
        assert img['job'] == int(row['jobs']) and img['bytes'] == int(row['finalBytes'])
        assert (img['width'], img['height']) == (640 + img['item'] % 149, 704 + img['item'] % 109)
        assert img['sha256'] not in digests
        digests.add(img['sha256'])
    for run, params in report['emulators'].items():
        images = [img for img in em_images if img['run'] == run]
        if run.startswith('fix-import'):
            assert len(images) == 5
            first = {'fix-import29': 33200, 'fix-import35': 33300}[run]
            assert [img['item'] for img in images] == list(range(first, first + 5))
            assert params['restart']['bootChanged'] and params['restart']['packageUnchanged']
            labels = ['imported', 'local-second', 'local-third', 'process-restart', 'device-restart']
            assert [img['label'] for img in images] == labels
            gallery = selections(run, 'API' + run[-2:])
            assert [gallery[n]['method'] for n in labels[:4]] == ['DYNAMIC', 'DYNAMIC', 'STATIC', 'STATIC']
            assert [gallery[n]['probes'] for n in labels[:4]] == ['0', '0', '1', '1']
            assert all(gallery[n]['cold'] == 'true' for n in labels[-2:])
        if run.startswith('fix-accept'):
            first = {'fix-accept29': 33100, 'fix-accept35': 34200}[run]
            assert [img['label'] for img in images] == list('ABCDE')
            assert [img['item'] for img in images] == list(range(first, first + 5))
            trials = selections(run, 'API' + run[-2:])
            assert all(trials[n]['copied'] == '1' for n in ('builtin-before', 'builtin-after'))
            assert trials['wrong-item']['copied'] == '1'
            for name, result in [('wrong-item', 'media_changed'), ('two-buttons', 'missing_control'),
                                 ('two-items', 'ambiguous_target')]:
                rejected = trials[name]
                assert rejected['result'] == result and rejected['accepts'] == '0'
                assert not rejected['acquired'] and not rejected['learned']
                if name != 'wrong-item':
                    assert rejected['copied'] == '0'

    stories = selections('cr013-followup-api35-stories', 'API35')
    assert len(stories) == 9
    for case in ('story', 'storyDirect', 'advancing', 'behind'):
        attempt = stories[case]
        assert attempt['fixtureShare'] == attempt['fixtureCopy'] == attempt['copied'] == '1'
        assert attempt['actionCount'] == '2' and attempt['result'] in ('accepted', 'active')
    for case in ('storyOpening', 'storyExpanding'):
        expect_one_copy(stories[case])
    for case in ('storyClipped', 'storyCovered', 'storyCompeting'):
        assert stories[case]['result'] == 'ambiguous_target'
        assert stories[case]['fixtureCopy'] == stories[case]['accepts'] == '0'
    assert all(not r['acquired'] for r in stories.values() if r['result'] == 'ambiguous_target')

    for name in ('fix-repeat29', 'fix-matched29'):
        assert len(selections(name)) == 32 and all(r['result'] == 'accepted' for r in selections(name).values())
    assert len(selections('fix-display29')) == 6
    rotated = selections('fix-rotate29')
    assert rotated['turn-in-flight']['copied'] == rotated['turn-in-flight']['accepts'] == '0'
    assert rotated['after-turn']['result'] == rotated['portrait-again']['result'] == 'accepted'
    social, notes = selections('cr013-followup-social-suite'), selections('cr013-followup-notes-suite')
    assert len(social) == 26 and len(notes) == 41
    expect_one_copy(social['storyOpening'])
    assert all(social[n]['fixtureCopy'] == '0' and social[n]['result'] == 'ambiguous_target'
               for n in ('storyClipped', 'storyCovered', 'storyCompeting'))
    assert social['reelWrong']['result'] == 'media_changed' and not social['reelWrong']['acquired']
    assert notes['feed_sticky']['result'] == 'accepted'
    assert notes['feed_changed_sticky']['result'] == 'media_changed'
    assert notes['detail']['result'] == 'accepted'
    for label, row in notes.items():
        assert row['result'] in ('accepted', 'media_changed', 'ambiguous_target', 'missing_control')
        if row['result'] != 'accepted':
            assert not row['acquired'] and row['accepts'] == '0'
        if 'sticky' in label:
            assert row['closed'] == '1'
    for run, area in report['emulators'].items():
        if run.startswith('fix-import'):
            verified = area['verification']
            assert verified['afterSHA256'] == report['signed']
            assert verified['rereadImages'] == Counter(image['run'] for image in em_images
                                                       if image['device'] == 'API' + run[-2:])

    live = data('followup/live-files')
    for label, job in live.items():
        row = (hmd if label.startswith('fix-') else earlier)[label]
        assert row['state'] == 'complete' and row['jobs'] == str(job['job'])
        assert int(row['finalBytes']) == job['jobBytes'] == job['fileBytes'] == sum(f['bytes'] for f in job['files'])
        for file in job['files']:
            assert file['matchesHash'] and file['fullDecode'] and file['fileMatchesID']
            assert not file['linkHasQuery'] and not file['shareParameters'] and file['linkCount'] == 1
            if 'video' in file:
                assert file['audio'] == 'aac'
    assert earlier['tt-story-current']['copied'] == '0' and hmd['fix-tt-story-a']['copied'] == '1'
    assert live['fix-tt-story-a']['files'][0]['pixels'] == [1080, 1920]
    album = live['tt-album-original']['files']
    assert [f['index'] for f in album] == list(range(1, 17))
    assert all(f['listedMatch'] and f['match'] > .92 for f in album)
    assert earlier['tt-photo-a']['state'] == 'active_duplicate' and earlier['tt-photo-a']['finalBytes'] == '0'
    assert earlier['tt-rotated-replay']['state'] == 'saved_duplicate' and earlier['tt-rotated-replay']['finalBytes'] == '0'
    print(len(phone_images), 'phone and', len(em_images), 'emulator gallery images and',
          sum(len(item['files']) for item in live.values()), 'live media records checked.')


def menu_checks(report, host, digests):
    indexed, steps = joined('menu/')
    builds = {'previous', 'candidate', 'identity', 'single', 'returnGuard', 'instrumented', 'rootCheck', 'panel', 'current'}
    assert report['host'] == host and len({report[k] for k in builds}) == len(builds)
    assert {r['apk'] for r in indexed.values()} == set(report['totals']) == builds
    for version, totals in report['totals'].items():
        samples = [r for r in indexed.values() if r['apk'] == version]
        assert totals['captures'] == len(samples) and totals['results'] == Counter(r['result'] for r in samples)
        assert totals['targets'] == sum(int(r['targets']) for r in samples)
        assert totals['wrong'] == 0  # The fixture's WRONG marker alone does not prove post identity.
    for r in indexed.values():
        assert (r['acknowledged'] == 'True') == (r['result'] == 'accepted') == bool(r['jobs'])
        assert int(r['rechecks']) <= 2
        if r['apk'] in ('panel', 'current') and r['result'] not in ('accepted', 'saved', 'active'):
            assert not r['acquired'] and not r['learned'], key(r)

    # The top-level method must describe the control actually dispatched.
    # Preserve earlier unsuccessful attempts in the totals. A multi-action
    # workflow can dispatch both More and Share in succession.
    def selected(actions):
        return next((action for action in actions if action['result'] == 'dispatched'), actions[-1])

    for r in indexed.values():
        sources = [s for s in steps[key(r)] if s['role'] in ('SHARE', 'MORE')]
        copies = [s for s in steps[key(r)] if s['role'] == 'COPY']
        assert len(sources) == int(r['sourceAttempts'])
        if r['mediaDiscovery']:
            assert int(r['mediaVisits']) >= 0
            assert (r['mediaDiscovery'] == 'true') == (int(r['mediaVisits']) > 0)
        else:
            assert r['mediaVisits'] == ''
        check_cost(r, 'sourceActionsAll', sources, 'action')
        if sources:
            actual = selected(sources)
            assert r['firstCold'] == sources[0]['cold']
            for field in ('attempted', 'method', 'cold', 'discovery', 'fallback', 'reason',
                          'probes', 'validation', 'lookup', 'local', 'calibration'):
                assert r[field] == actual[field], (key(r), field)
            assert r['layout'] == actual['frame'] and r['dispatch'] == actual['action']
        else:
            assert not r['firstCold'] and r['method'] == 'NONE'
        if copies:
            actual = selected(copies)
            assert r['copyLocal'] == actual['local'] and r['copyDispatch'] == actual['action']
        else:
            assert not r['copyLocal'] and not r['copyDispatch']

    sessions = report['sessions']
    assert all(s['diskUnchanged'] for s in sessions.values())
    assert sessions['first']['casesBeforeHostInterruption'] == 30
    assert sessions['first']['casesMissingAtInterruption'] == 11
    assert set(sessions) == {'first', 'continued', 'updated', 'minimum', 'raw35', 'raw29'}
    baseline = sessions['minimum']['priorCheck']
    assert baseline['afterSHA256'] == report['previous']
    assert sum(baseline['rereadImages'].values()) == 147
    rechecked = sessions['minimum']['afterUpdate']
    assert rechecked['afterSHA256'] == report['current']
    assert rechecked['rereadImages'] == baseline['rereadImages']
    prior = rechecked['baseline']
    now = report['emulators']['delivery-import29']['installation']
    assert prior['sha256'] == report['previous']
    assert prior['lastUpdateTime'] < now['lastUpdateTime']
    assert all(prior[k] == now[k] for k in ('firstInstallTime', 'signer', 'versionName', 'versionCode'))
    for label, session in sessions.items():
        expected = 'panel' if label in ('first', 'continued') else 'current'
        assert session['apk'] == report[expected] and session['readOnly']
    for r in indexed.values():
        if r['apk'] in ('panel', 'current'):
            assert sessions[r['session']]['apk'] == report[r['apk']]
            assert sessions[r['session']]['device'] == r['device']
            assert all(s['session'] == r['session'] for s in steps[key(r)])
        else:
            assert not r['session']

    def run(name):
        subset = {r['case']: r for r in indexed.values() if r['run'] == name}
        assert subset and len(subset) == sum(r['run'] == name for r in indexed.values()), name
        return subset

    assert [(gap['run'], gap['case'], gap['verifiedRun']) for gap in report['driverGaps']] == [
        ('finalcheck-social35', 'player', 'finalcheck-landscape35'),
        ('finalcheck-single-rtl35', 'storySinglePartial', 'finalcheck-ready35')]
    for gap in report['driverGaps']:
        assert gap['case'] not in run(gap['run']) and gap['case'] in run(gap['verifiedRun'])

    def dispatched(r):
        return [s['role'] for s in steps[key(r)] if s['result'] == 'dispatched']

    # The previous APK copied through a cover even when the link was a
    # duplicate. Check separate fixture events, not just downloader jobs.
    old = run('cr013-followup-api35-ready')
    assert old['storyOpening']['settledBeforeCopy'] == 'False'
    assert old['storyCovered']['fixtureCopy'] == '1'
    for lang in ('ar', 'en'):
        before = run('menu-baseline-' + lang)
        for name in ('storyCaptionCovered', 'storyCaptionPartial', 'storyPartial'):
            assert before[name]['fixtureCopy'] == '1' and before[name]['result'] == 'active'

    def one_copy(r, moving):
        assert r['screen'] == 'TIKTOK_STORY' and r['acquired']
        assert r['result'] in ('accepted', 'active', 'saved')
        assert r['fixtureShare'] == r['shareClicks'] == r['fixtureCopy'] == r['copyClicks'] == r['copied'] == '1'
        assert dispatched(r) == ['SHARE', 'COPY']
        assert r['settledBeforeCopy'] == ('True' if moving else '')

    def story_group(name, arabic):
        tests = run(name)
        moving = {'storyOpening', 'storyExpanding'}
        good = moving | {'story', 'storyDirect', 'storyCaption', 'advancing', 'behind'}
        unsafe = {'storyCovered', 'storyClipped', 'storyCompeting', 'storyCaptionCovered',
                  'storyPartial', 'storyCaptionPartial'}
        assert tests.keys() == good | unsafe, name
        for case, r in tests.items():
            assert r['mirroredShare'] == ('1' if arabic else '')
            if case in good:
                one_copy(r, case in moving)
            else:
                assert r['result'] == 'ambiguous_target' and r['fixtureShare'] == '1'
                assert r['fixtureCopy'] == r['copyClicks'] == r['copied'] == r['accepts'] == '0'
                assert dispatched(r) == ['SHARE'] and not r['acquired']
                assert not any(Decimal(x['action']) for x in steps[key(r)] if x['role'] == 'COPY')

    story_group('menu-current-ar', True)
    story_group('menu-current-en', False)
    old_social, cause = run('menu-social35'), run('menu-cause35')
    assert old_social['reelWrong']['copiedOther'] == '1' and old_social['reelWrong']['jobs'] == '3016'
    assert old_social['reelChanged']['reelReplaced'] == '1' and old_social['reelChanged']['acquired']
    assert all(old_social[k]['result'] == 'target_obscured' for k in ('tray', 'leftMoved'))
    assert all(run('menu-diagnosis35')[k]['acquired'] for k in ('tray', 'leftMoved'))
    assert cause['reelInsetWrong']['result'] == cause['reelInsetChanged']['result'] == 'media_changed'
    for name in ('reelHiddenWrong', 'reelHiddenChanged', 'reelDescribedWrong'):
        assert cause[name]['result'] == 'active' and cause[name]['acquired']
    assert sum(s['result'] == 'target_obscured' for s in run('menu-notes35').values()) == 30

    def reels(name):
        cases = run(name)
        wrong = {'reelWrong', 'reelHiddenWrong', 'reelInsetWrong', 'reelDescribedWrong'}
        changed = {'reelChanged', 'reelHiddenChanged', 'reelInsetChanged'}
        matching = {'reel', 'reelHidden', 'reelDescribed', 'reelSticky'}
        assert cases.keys() == wrong | changed | matching | {'reelConflicting', 'reelSwapped'}
        for case, r in cases.items():
            assert r['screen'] == 'INSTAGRAM_REEL'
            if case in wrong | changed | matching:
                assert r['reelClicked'] == r['copyClicks'] == '1' and dispatched(r) == ['SHARE', 'COPY']
                assert r['copiedOther'] == ('1' if case in wrong else '0')
                assert r['copiedA'] == ('0' if case in wrong else '1')
                assert r['reelReplaced'] == ('1' if case in changed else '0')
                if case in matching:
                    assert r['acquired'] and r['result'] in ('accepted', 'active', 'saved')
                else:
                    assert r['result'] == 'media_changed' and not r['jobs'] and not r['acquired']
            else:
                assert r['reelClicked'] == '0' and not dispatched(r)
                assert r['result'] == ('ambiguous_target' if case == 'reelConflicting' else 'missing_control')

    reels('check-reel35')
    assert run('check-single-before35')['storySingleOpening']['result'] == 'ambiguous_target'
    assert not run('check-single-before35')['storySingleOpening']['acquired']
    assert report['bars'] == {'behind-bar': {'top': 136, 'shareY': 79},
                              'inset': {'top': 136, 'shareY': 215}}
    blocked = run('check-bars35')['behind-bar']
    assert blocked['result'] == 'target_obscured' and not dispatched(blocked)
    assert run('check-bars35')['inset']['result'] == 'accepted'
    for label in ('search_covered', 'photo_ready_covered'):
        assert run('check-note-probe35')[label]['result'] == 'ambiguous_target'

    def singles(api, series='same'):
        observed_wait = False
        for prefix in (series + '-single', series + '-single-rtl'):
            single = run(prefix + str(api))
            if prefix == 'finalcheck-single-rtl' and api == 35:
                assert 'storySinglePartial' not in single
                single['storySinglePartial'] = run('finalcheck-ready35')['storySinglePartial']
            assert set(single) == {'storySingleOpening', 'storySingleCovered', 'storySinglePartial'}
            for r in single.values():
                assert r['mirroredShare'] == ('1' if 'rtl' in prefix else '')
                if r['case'] == 'storySingleOpening':
                    one_copy(r, True)
                    observed_wait |= int(r['rechecks']) > 0
                else:
                    assert r['result'] == 'ambiguous_target' and r['copied'] == r['fixtureCopy'] == '0'
                    assert dispatched(r) == ['SHARE'] and not r['acquired']
        return observed_wait

    assert singles(35)

    def integrated_sources(api, series='same'):
        story_group(series + '-rtl' + str(api), True)
        story_group(series + '-en' + str(api), False)
        combined_sources(api, series)

    def combined_sources(api, series):
        social = run(series + '-social' + str(api))
        initial = series == 'finalcheck' and api == 35
        if initial:
            assert len(social) == 25 and 'player' not in social
            assert social['reelSticky']['result'] == 'media_changed' and not social['reelSticky']['acquired']
            assert social['reelSticky']['copiedA'] == '1' and not social['reelSticky']['learned']
            social['player'] = run('finalcheck-landscape35')['player']
        assert len(social) == 26
        changed = {'replaced', 'leftChanged', 'playerChanged', 'instagramChanged', 'reelChanged', 'reelWrong'}
        unsafe = {'storyClipped', 'storyCompeting', 'storyCovered'}
        if initial:
            changed.add('reelSticky')
        missing = {'missing', 'reelSwapped'}
        for label, r in social.items():
            if label in changed | unsafe | missing:
                assert r['result'] == ('media_changed' if label in changed else
                                       'ambiguous_target' if label in unsafe else 'missing_control')
                assert not r['acquired'] and not r['jobs']
            else:
                assert r['acquired'] and r['result'] in ('accepted', 'active', 'saved')
        assert social['reelWrong']['copiedLabels'] == 'B'
        assert social['instagramChanged']['copiedLabels'] == 'one,two'
        assert social['instagramStory']['copiedLabels'] == 'one,one'
        for label in ('story', 'advancing', 'behind', 'storyOpening', 'storyExpanding', 'storyDirect'):
            one_copy(social[label], label in ('storyOpening', 'storyExpanding'))
        for label in unsafe:
            assert social[label]['fixtureCopy'] == '0'
        for label, expected in [('columns', 'left'), ('tray', 'left'), ('tile', 'left'),
                                ('feed', 'first'), ('player', 'first'), ('leftMoved', 'left1')]:
            assert social[label]['sourceLabels'] == social[label]['copiedLabels'] == expected

    def note_views(api, first, series='finalcheck'):
        from notes import CR013_VIEWS
        cases = run(series + '-notes' + str(api))
        assert len(cases) == 41 and set(cases) == set(CR013_VIEWS)
        if api == 35 and series == 'finalcheck':
            assert Counter(r['session'] for r in cases.values()) == {'first': 30, 'continued': 11}
        for i, (case, expected) in enumerate(CR013_VIEWS.items()):
            r = cases[case]
            if expected in ('ambiguous_target', 'media_changed', 'missing_control'):
                assert r['result'] == expected and not r['acquired'] and not r['jobs'], case
                if expected != 'media_changed' or case == 'zoom_changed':
                    assert not r['sourceLabels'] and not r['copiedLabels']
                else:
                    assert r['sourceLabels'] and r['copiedLabels'] == str(first+i)
            else:
                assert r['result'] in ('accepted', 'active', 'saved') and r['acquired']
                assert r['sourceLabels'] == expected and r['copiedLabels'] == str(first+i), case
            assert int(r['closed']) == int('sticky' in case)
            if 'transition' in case:
                assert r['sourceTransition'] == '1' and r['returnedBeforeDecision'] == 'True'
            if 'delayed' in case:
                assert r['freshWait']
            if case.startswith('zoom'):
                restore = case in {'zoom', 'zoom_sticky', 'zoom_slot', 'zoom_slow'}
                assert int(r['returnedZoom']) == dispatched(r).count('RESTORE') == int(restore)

    def swipe(api, series='same'):
        cases = run(series + '-scroll' + str(api))
        expected = {'first': 'left1', 'second': 'left2', 'return': 'left1'}
        assert set(cases) == set(expected)
        for case, selected in expected.items():
            r = cases[case]
            assert r['acquired'] and r['result'] in ('active', 'accepted', 'saved')
            assert r['sourceLabels'] == r['copiedLabels'] == selected
            assert r['method'] != 'STATIC'

    integrated_sources(35)
    reels('same-reel35')
    swipe(35)
    first_notes = run('same-notes35')
    isolated = run('same-return-test35')
    assert first_notes['search_changed']['result'] == 'target_obscured'
    assert isolated['search_changed']['result'] == 'media_changed'
    assert len(first_notes) == 41 and len(isolated) == 3
    for name in ('detail_transition_delayed_sticky', 'detail_transition_delayed_changed_sticky'):
        entry = first_notes[name]
        assert entry['result'] == 'unexpected_window' and not entry['acquired']
        assert int(entry['freshWait']) >= 1400 and entry['closed'] == entry['sourceTransition'] == '1'
    assert isolated['detail_transition_delayed_changed_sticky']['result'] == 'unexpected_window'
    assert isolated['detail_transition_delayed_sticky']['result'] == 'accepted'

    original = data('tests')['testOnlyResults']
    assert set(report['testApks']) == {'PostWindowCheck', 'Upgrade', 'MixedShareFixture', 'RegistryBench'}
    assert len(set(report['testApks'].values())) == 4
    assert report['priorTestApks'].keys() == report['testApks'].keys()
    for item in report['testApks']:
        unchanged = item in ('RegistryBench', 'MixedShareFixture')
        assert (report['testApks'][item] == report['priorTestApks'][item]) == unchanged
    for version, required in [('priorTestOnlyResults', {'api35'}), ('testOnlyResults', {'api35', 'api29'})]:
        assert set(report[version]) == required
        for api, actual in report[version].items():
            assert set(actual) == set(original[api])
            for test, values in actual.items():
                assert sorted(values) == sorted(original[api][test]), (api, test)

    initial_return = run('return-transition35')
    for name in ('feed', 'detail'):
        for state in ('', 'changed_'):
            observed = initial_return[name + '_transition_delayed_' + state + 'sticky']
            assert observed['returnedBeforeDecision'] == str(name == 'detail')
            assert observed['result'] == ('media_changed' if state else 'accepted')
    probes = run('probe-return35')
    assert len(probes) == 7 and any(int(r['staleFocused']) for r in probes.values())
    assert all(int(r['windowProbes']) >= 2 for r in probes.values())

    for group in ('verified-transition35', 'verified-settled35'):
        cases = run(group)
        assert len(cases) == 6 and cases['detail_transition_sticky']['result'] == 'ambiguous_target'
        assert not cases['detail_transition_sticky']['copiedLabels']
    assert run('verified-settled35')['feed_transition_delayed_sticky']['returnedBeforeDecision'] == 'False'

    def transitions(api, first):
        subset = run('finalcheck-transition' + str(api))
        assert len(subset) == 6
        for i, case in enumerate(('feed_transition_sticky', 'feed_transition_delayed_sticky',
                                  'feed_transition_delayed_changed_sticky', 'detail_transition_sticky',
                                  'detail_transition_delayed_sticky', 'detail_transition_delayed_changed_sticky')):
            r = subset[case]
            assert r['sourceTransition'] == r['closed'] == '1' and r['returnedBeforeDecision'] == 'True'
            assert r['copiedLabels'] == str(first+35+i) and r['copied'] == '1'
            if 'delayed' in case:
                assert int(r['freshWait']) >= 1400
            if 'changed' in case:
                assert r['result'] == 'media_changed' and not r['acquired']
            else:
                assert r['result'] == 'accepted' and r['acquired']

    def panels(api, series='finalcheck'):
        waited = 0
        for lang in ('panel', 'panel-rtl'):
            cases = run(series + '-' + lang + str(api))
            assert set(cases) == {'storyPanelOpening', 'storyPanelCovered', 'storyPanelPartial', 'storyPanelCompeting'}
            for name, r in cases.items():
                assert r['mirroredShare'] == ('1' if 'rtl' in lang else '')
                if name == 'storyPanelOpening':
                    one_copy(r, True)
                    waited += int(r['rechecks']) > 0
                else:
                    assert r['result'] == 'ambiguous_target' and r['fixtureCopy'] == r['copied'] == '0'
                    assert dispatched(r) == ['SHARE'] and not r['acquired']
        return waited

    transitions(35, 2400)
    panels(35)
    singles(35, 'finalcheck')
    integrated_sources(35, 'finalcheck')
    swipe(35, 'finalcheck')
    reels('finalcheck-reel35')
    note_views(35, 2600)

    def delay_checks(name, timings, corrected):
        cases = run(name)
        assert set(cases) == set(timings) == {
            'reelReturning', 'reelReturnWrong', 'reelReturnChanged', 'reelUnavailable'}
        for label, r in cases.items():
            assert r['apk'] == ('current' if corrected else 'panel')
            assert r['screen'] == 'INSTAGRAM_REEL' and dispatched(r) == ['SHARE', 'COPY']
            assert r['reelClicked'] == r['copyClicks'] == r['viewerHidden'] == r['sheetClosed'] == '1'
            wrong = label == 'reelReturnWrong'
            assert r['copiedA'] == str(int(not wrong)) and r['copiedOther'] == str(int(wrong))
            returned = timings[label]['closeToReturnMs']
            decision = timings[label]['closeToDecisionMs' if corrected else 'closeToRejectionMs']
            assert 0 <= decision <= Decimal(r['total'])
            if label == 'reelUnavailable':
                assert returned is None and r['viewerReturned'] == '0' and not r['viewerBeforeDecision']
            elif corrected:
                assert r['viewerReturned'] == '1' and r['viewerBeforeDecision'] == 'True'
                assert 0 < returned <= decision
            else:
                # The original fixture log may end before the viewer returns.
                assert returned > decision and r['viewerBeforeDecision'] != 'True'
            if corrected:
                assert r['reelReplaced'] == str(int(label == 'reelReturnChanged'))
            if corrected and label == 'reelReturning':
                assert r['acquired'] and r['result'] in ('accepted', 'active', 'saved')
            else:
                assert r['result'] == 'media_changed' and not r['jobs'] and not r['acquired'] and not r['learned']

    delay_checks('before-return-reel35', report['earlyRejection'], False)
    delay_checks('delivery-return35', report['reelReturn']['API35'], True)
    delay_checks('delivery-return29', report['reelReturn']['API29'], True)

    reels('delivery-reel35')
    reels('delivery-reel29')
    integrated_sources(35, 'delivery')
    swipe(35, 'delivery')
    integrated_sources(29, 'delivery')
    swipe(29, 'delivery')
    singles(29, 'delivery')
    panels(29, 'delivery')
    note_views(29, 2900, 'delivery')
    singles(35, 'delivery')
    panels(35, 'delivery')
    note_views(35, 2800, 'delivery')

    def cross_device_sources():
        coverage = 0
        for name in ('return', 'reel', 'social', 'scroll', 'en', 'rtl', 'single',
                     'single-rtl', 'panel', 'panel-rtl', 'notes'):
            devices = [run('delivery-' + name + str(api)) for api in (35, 29)]
            assert devices[0].keys() == devices[1].keys()
            for case in devices[0]:
                newer, minimum = (test[case] for test in devices)
                for field in ('screen', 'result', 'sourceLabels'):
                    assert newer[field] == minimum[field], (name, case, field)
                if name == 'social' and case == 'playerChanged':
                    # The pager event reached the second device after Copy.
                    # Both workflows stopped without acquisition or learning.
                    assert newer['copiedLabels'] == '' and minimum['copiedLabels'] == 'first'
                elif name != 'notes':
                    assert newer['copiedLabels'] == minimum['copiedLabels'], (name, case)
                # Each RedNote suite uses a different item range. note_views
                # already compares the selected item with that run's own input.
                coverage += 1
        assert coverage == 127
    cross_device_sources()

    def timing_cases(api):
        job = run('delivery-time-prime' + str(api))['press-01']['jobs']
        assert job
        groups = [('time-prime', 1), ('time-warm', 30), ('time-cold', 30),
                  ('source', 30), ('normal', 30), ('ready', 30)]
        for phase, count in groups:
            name = 'delivery-' + phase + str(api)
            trials = run(name)
            assert set(trials) == {'press-%02d' % (i+1) for i in range(count)}, name
            for r in trials.values():
                one_copy(r, phase not in ('ready', 'normal'))
                if phase != 'time-prime':
                    assert r['firstCold'] == str(phase == 'time-cold').lower(), key(r)
                assert not r['state'] and not r['finalBytes']
                # Subsequent deliberate presses on this disconnected source can
                # retry the original interrupted row, never create another file.
                if phase in ('time-prime', 'time-cold'):
                    assert r['result'] == 'accepted' and r['jobs'] == job
                else:
                    assert r['result'] == 'active' and not r['jobs']
                copies = [s for s in steps[key(r)] if s['role'] == 'COPY']
                assert copies[-1]['result'] == 'dispatched'
                assert all(Decimal(s['action']) == 0 for s in copies[:-1])
                if api == 29 and phase != 'time-prime':
                    assert len(copies) == (1 if phase in ('ready', 'normal') else 2)
                assert sum(int(s['result'] == 'dispatched') for s in steps[key(r)]) == 2
            processes = {r['process'] for r in trials.values()}
            assert '' not in processes
            assert len(processes) == (count if phase == 'time-cold' else 1)
            if phase == 'time-warm':
                assert processes == {run('delivery-time-prime' + str(api))['press-01']['process']}
            if count > 1:
                parts = []
                for column in ('feedback', 'sourceCostAll', 'copyCostAll'):
                    values = sorted(Decimal(r[column]) for r in trials.values())
                    p95 = values[math.ceil(.95 * count) - 1]
                    parts.append('%s=%s ms (%d over 100)' % (column, p95, sum(v > 100 for v in values)))
                print('Story menu', api, phase, count, 'single copies, p95', ', '.join(parts))

    for api in (35, 29):
        timing_cases(api)
        graphics = report['gfx']['API' + str(api)]
        assert set(graphics) == {'fixture', 'downloader'}
        for stats in graphics.values():
            assert 0 <= stats['janky'] <= stats['frames'] and stats['frames'] > 0
            assert 0 <= stats['missed'] <= stats['frames']
            assert 0 < stats['median'] <= stats['p95']

    def check_transfer(r, image):
        assert r['jobs'] == str(image['job']) and r['state'] == 'complete'
        assert r['shareItem'] == r['copyItem'] == str(image['item'])
        if r['apk'] in ('panel', 'current'):
            assert r['downloadReads'] == '1' and r['openedItems'] == r['copyItem']
        assert r['copied'] == '1' and int(r['finalBytes']) == image['bytes'] > 0
        assert r['transfer'] and r['result'] == 'accepted' and dispatched(r) == ['SHARE', 'COPY']

    phone = report['phone']
    assert phone['unregistered'] and phone['integrationRemoved'] and phone['apkRemoved']
    assert phone['serviceBound'] and phone['home'] and phone['after']['sha256'] == report['candidate']
    assert phone['checked'] == [35100, 35101, 35102, 35103, 35105]
    assert phone['checked'] == [v['item'] for v in phone['images']]
    assert [v['job'] for v in phone['images']] == list(range(4415, 4420))
    test = run('menu-hmd')
    for image in phone['images']:
        n, label = image['item'], image['case']
        r = test[label]
        check_transfer(r, image)
        assert image['opens'] == int(r['fixtureOpen']) == 1
        assert image['method'] == r['method'] and int(r['probes']) == image['probes']
        assert (image['width'], image['height']) == (640 + n % 149, 704 + n % 109)
        assert len(image['sha256']) == 64 and image['sha256'] not in digests
        digests.add(image['sha256'])
    for label in ('linden-growing', 'linden-arabic-growth'):
        assert test[label]['captionSettled'] == 'True'
    assert test['linden-arabic-growth']['reason'] == 'invalid_position'
    assert test['linden-recovered']['method'] == 'STATIC'
    blocked = test['linden-two-copies']
    assert blocked['fixtureOpen'] == blocked['accepts'] == blocked['copied'] == '0'
    assert blocked['result'] == 'ambiguous_target' and not blocked['learned']

    def acceptance(name, first):
        cases = run(name)
        wrong = cases['wrong-item']
        assert wrong['shareItem'] == str(first+8) and wrong['copyItem'] == str(first+9)
        assert wrong['result'] == 'media_changed' and not wrong['acquired'] and not wrong['learned']
        for label in ('two-items', 'two-buttons'):
            assert not dispatched(cases[label]) and not cases[label]['learned']
            assert cases[label]['result'] in ('missing_control', 'ambiguous_target')
        for label in ('builtin-before', 'builtin-after'):
            assert cases[label]['sourceClick'] == cases[label]['sourceCopy'] == '1'
            assert cases[label]['acquired'] and cases[label]['result'] in ('accepted', 'active', 'saved')

    acceptance('menu-gallery35', 35200)
    assert run('menu-accept35')['builtin-before']['result'] == 'media_changed'
    stopped = run('menu-gallery35')['D']
    assert stopped['result'] == 'ambiguous_target' and not stopped['copyItem'] and not stopped['jobs']
    assert run('menu-gallery35')['D-recovered']['shareItem'] == stopped['shareItem']
    acceptance('check-gallery35', 35500)
    trial = run('check-gallery35')
    assert trial['E']['result'] == 'ambiguous_target' and trial['E']['copied'] == '0'
    assert trial['E']['shareItem'] == trial['E-recovered']['copyItem']
    images = data('menu/images')
    groups = {'menu-gallery35': (35200, 'org.linden.frames'), 'menu-import35': (35300, 'org.birch.collection'),
              'check-gallery35': (35500, 'org.river.photos'),
              'same-gallery35': (35700, 'org.cedar.gallery'),
              'finalcheck-gallery35': (37000, 'org.alder.photobook'),
              'delivery-gallery35': (37300, 'org.alder.photobook'),
              'delivery-import35': (37500, 'org.alder.photobook'),
              'delivery-import29': (37100, 'org.alder.photobook'),
              'roundtrip-gallery35': (40500, 'org.alder.photobook'),
              'roundtrip-import29': (40600, 'org.alder.photobook')}
    acceptance('same-gallery35', 35700)
    acceptance('finalcheck-gallery35', 37000)
    acceptance('delivery-gallery35', 37300)
    acceptance('roundtrip-gallery35', 40500)
    assert [image['label'] for image in images if image['run'] == 'delivery-gallery35'] == list('ABCDE')
    assert [image['label'] for image in images if image['run'] == 'finalcheck-gallery35'] == list('ABCDE')
    assert [image['label'] for image in images if image['run'] == 'same-gallery35'] == list('ABCDE')
    def filename_for(pkg, n):
        identity = ('content://' + pkg + '.images/images/' + str(n)).encode()
        signature = uuid.UUID(bytes=hashlib.md5(identity).digest(), version=3).hex
        return pkg + '_PostID_img' + signature + '_photo_001-of-001.png'

    def extended_files(name, items, pkg):
        media = [i for i in images if i['run'] == name]
        assert [i['item'] for i in media] == list(items), name
        assert len({i['job'] for i in media}) == len(media)
        tests = run(name)
        assert set(tests) == {i['label'] for i in media}
        for image in media:
            n = image['item']
            assert image['result'] == 'accepted'
            assert (image['width'], image['height']) == (640 + n % 149, 704 + n % 109)
            assert image['name'] == filename_for(pkg, n)
            assert len(image['sha256']) == 64 and image['sha256'] not in digests
            digests.add(image['sha256'])
            check_transfer(tests[image['label']], image)
        return tests

    def scale_results(api, first):
        label = 'API' + str(api)
        trials = report['scaling'][label]
        assert [batch['profiles'] for batch in trials] == [0, 10, 100]
        items = [first + series * 100 + i for series in range(3) for i in range(33)]
        tests = extended_files('delivery-scale' + str(api), items, 'org.alder.photobook')
        entries, processes = [], set()
        for trial in trials:
            n = trial['profiles']
            assert not trial['errors'] and trial['idleTargets'] == 0 and trial['idleWall'] >= 8
            assert all(trial[k] > 0 for k in ('startMs', 'pssBeforeKiB', 'pssAfterKiB', 'captureCPUms'))
            registry = dict(part.split('=', 1) for part in trial['registry'].split() if '=' in part)
            assert int(registry['profiles']) == n and registry['unrelatedReads'] == '0'
            entries.append(int(registry['indexEntries']) - n)
            assert registry['n'] == '31'
            process = tests['scale-%03d-00' % n]['process']
            assert process and process not in processes
            processes.add(process)
            for i in range(33):
                r = tests['scale-%03d-%02d' % (n, i)]
                assert r['profileReads'] == '0' and r['process'] == process
                assert r['firstCold'] == str(i == 0).lower()
                if api == 29:
                    assert r['method'] == 'STATIC' and r['mediaDiscovery'] == 'false'
                assert r['method'] in ('DYNAMIC', 'STATIC')
                if r['method'] == 'STATIC':
                    assert r['discovery'] == 'false' and r['probes'] == '1'
                else:
                    assert r['discovery'] == 'true'
                    assert (r['probes'] == '0') == (r['fallback'] == 'false')
        assert len(set(entries)) == 1 and min(entries) >= 1

    scale_results(35, 38000)
    scale_results(29, 39000)
    additional = {'delivery-scale35', 'delivery-scale29'}
    additional.add('delivery-settled35')
    extended_files('delivery-settled35', range(38400, 38433), 'org.alder.photobook')
    additional.add('delivery-settled29')
    extended_files('delivery-settled29', range(39400, 39433), 'org.alder.photobook')

    def group29(name, first, count, layouts, cold=False):
        label = 'delivery-' + name + '29'
        additional.add(label)
        cases = extended_files(label, range(first, first + count), 'org.birch.collection')
        processes, ordered = set(), []
        for i in range(count):
            mode = layouts[i % len(layouts)]
            r = cases['item-%d-%s' % (first + i, mode)]
            assert int(r['shareItem']) == first + i
            assert r['process'] and r['sourceAttempts'] == '1'
            processes.add(r['process'])
            if cold:
                assert r['firstCold'] == 'true'
            if r['method'] in ('STATIC', 'ANCHORED'):
                assert r['discovery'] == 'false' and int(r['probes']) in (1, 2)
            else:
                assert r['method'] == 'DYNAMIC' and r['discovery'] == 'true'
            assert r['mediaVisits'] and r['mediaDiscovery'] and r['feedback']
            ordered.append(r)
        assert len(processes) == (count if cold else 1)
        return ordered

    rows = ('scroll', 'scroll+shift')
    missing = tuple(mode + '+removed_anchor' for mode in rows)
    anchored = group29('anchor', 36400, 32, rows)
    no_anchor = group29('dynamic', 36500, 32, missing)
    for i, r in enumerate(anchored):
        assert r['screen'] == 'FEED' and r['fallback'] == 'false'
        assert r['method'] == ('DYNAMIC' if i < 2 else 'ANCHORED')
        assert r['probes'] == ('0' if i < 2 else '1')
        assert r['firstCold'] == str(i == 0).lower()
    for i, r in enumerate(no_anchor):
        assert r['screen'] == 'FEED' and r['fallback'] == 'true'
        assert r['attempted'] == 'ANCHORED' and r['method'] == 'DYNAMIC'
        assert r['probes'] == '1' and r['firstCold'] == 'false'
        assert r['reason'] == ('invalid_position' if i else 'layout_changed')
    # Narrow control probes and discovery of the correct media are
    # independent. Shifted rows can expose additional plausible owners.
    for i, r in enumerate(anchored + no_anchor):
        assert r['mediaVisits'] == ('19' if i % 2 else '0')
        share, copy = steps[key(r)]
        assert share['role'] == 'SHARE' and share['inspected'] == r['probes']
        assert copy['role'] == 'COPY' and copy['method'] == 'DYNAMIC'

    layouts = ('pinned', 'pinned+shift', 'pinned', 'scroll', 'scroll+shift',
               'scroll+moved', 'scroll+shift+moved', 'scroll', 'pinned+shift')
    mixed = group29('mixed', 36600, 36, layouts)
    for i, r in enumerate(mixed):
        fixed = layouts[i % len(layouts)].startswith('pinned')
        assert r['screen'] == ('VIEWER' if fixed else 'FEED')
        expected = 'STATIC' if fixed else 'ANCHORED'
        assert r['method'] == ('DYNAMIC' if i in (0, 1, 5, 6) else expected)
        assert r['firstCold'] == str(i == 0).lower()
        assert r['fallback'] == str(r['method'] == 'DYNAMIC' or r['probes'] == '2').lower()
        if fixed:
            assert r['mediaVisits'] == '0'
        assert steps[key(r)][-1]['role'] == 'COPY' and steps[key(r)][-1]['method'] == 'DYNAMIC'
    assert sum(r['method'] == 'ANCHORED' and r['probes'] == '2' for r in mixed) == 7

    recovery = group29('recovery', 36700, 35,
                       ('normal', 'moved+changed+reorder', 'moved+changed',
                        'moved+changed', 'normal', 'rtl+arabic+reorder', 'normal'))
    assert len({r['process'] for r in anchored + no_anchor + mixed + recovery}) == 1
    assert Counter(r['method'] for r in recovery) == {'STATIC': 25, 'DYNAMIC': 10}
    for i, r in enumerate(recovery):
        assert r['screen'] == 'VIEWER' and r['firstCold'] == 'false'
        if i in (1, 2) or i % 7 == 5:
            assert r['method'] == 'DYNAMIC' and r['probes'] == '2'
        if i % 7 in (0, 3, 4, 6):
            assert r['method'] == 'STATIC'
        share, copy = steps[key(r)]
        assert copy['role'] == 'COPY' and copy['method'] == 'DYNAMIC'

    frames = data('menu/frames')
    def frame_check(name, first, modes):
        captured = group29(name, first, 64, modes)
        tests = frames['delivery-' + name + '29']
        assert len(tests) == len(captured)
        for r, f in zip(captured, tests):
            assert r['firstCold'] == 'false' and r['screen'] == 'VIEWER'
            assert r['shareItem'] == str(f['item']) and r['mediaVisits'] == '0'
            assert f['localUs'] == Decimal(r['sourceCostAll']) * 1000
            assert f['actionUs'] == Decimal(r['dispatch']) * 1000
            assert r['method'] in ('STATIC', 'DYNAMIC')
            for start, end in f['framesUs']:
                assert start <= end < start + 2_000_000
                assert end >= -300_000 and start < f['localUs'] + f['actionUs'] + 300_000
        return captured
    def frame_counts(name, captured, suffix):
        """Count goal misses, nearby gallery frames, and their intersection."""
        counts = Counter()
        for r, timing in zip(captured, frames['delivery-' + name + '29']):
            if not r['case'].endswith(suffix):
                continue
            slow = timing['localUs'] > 100_000
            near = any(-16_667 <= start <= 16_667 for start, end in timing['framesUs'])
            counts[(slow, near)] += 1
        assert sum(counts.values()) == 32
        both = counts[True, True]
        return both + counts[True, False], both + counts[False, True], both

    toolbar = frame_check('toolbar', 39500, ('pinned+shift', 'pinned'))
    assert frame_counts('toolbar', toolbar, 'pinned') == (20, 26, 20)
    assert frame_counts('toolbar', toolbar, '+shift') == (0, 0, 0)
    assert toolbar[0]['method'] == 'DYNAMIC'
    assert all(r['method'] == 'STATIC' for r in toolbar[1:])
    assert toolbar[0]['process'] == recovery[-1]['process']

    settled = frame_check('toolbarsettled', 39600, ('pinned+shift', 'pinned'))
    assert settled[0]['process'] == toolbar[-1]['process']
    assert all(r['method'] == 'STATIC' and r['probes'] == '1' for r in settled)
    for offset in ('pinned', '+shift'):
        assert frame_counts('toolbarsettled', settled, offset) == (0, 0, 0)

    moving_cold = group29('coldanchor', 37550, 30, rows, cold=True)
    missing_cold = group29('colddynamic', 37600, 30, missing, cold=True)
    assert len({r['process'] for r in moving_cold + missing_cold}) == 60
    assert Counter(r['method'] for r in moving_cold) == {'ANCHORED': 27, 'DYNAMIC': 3}
    for r in missing_cold:
        assert r['probes'] == '2' and r['fallback'] == 'true' and r['method'] == 'DYNAMIC'

    viewer_cold = group29('coldstatic', 37700, 30, ('normal',), cold=True)
    cold_trials = moving_cold + missing_cold + viewer_cold
    assert len({r['process'] for r in cold_trials}) == 90
    assert all(r['process'] != toolbar[-1]['process'] for r in cold_trials)
    assert all(r['screen'] == 'FEED' for r in moving_cold + missing_cold)
    assert all(r['screen'] == 'VIEWER' for r in viewer_cold)
    for i, r in enumerate(moving_cold + missing_cold):
        assert r['mediaVisits'] == ('19' if i % 2 else '0')
        assert r['method'] != 'STATIC'
    assert all(r['mediaVisits'] == '0' and r['method'] != 'ANCHORED' for r in viewer_cold)
    assert all(r['method'] == 'DYNAMIC' for r in missing_cold)
    for r in cold_trials:
        copy = steps[key(r)][-1]
        assert copy['role'] == 'COPY' and copy['method'] == 'DYNAMIC'
        assert copy['cold'] == 'true'
    print('Fresh images after', len(cold_trials), 'process restarts on API 29.',
          dict(Counter(r['method'] for r in cold_trials)))
    unsupported = run('delivery-resolver29')['item-39801-unknown']
    assert unsupported['result'] == 'resolver_required' and unsupported['freshWait']
    assert unsupported['shareItem'] == unsupported['copyItem'] == '39801'
    assert dispatched(unsupported) == ['SHARE', 'COPY']
    assert not unsupported['jobs'] and not unsupported['state'] and not unsupported['transfer']
    assert not unsupported['learned'] and not unsupported['acquired']

    assert report['barFadeFixture'] == '52c77cee85968cb9e5e0d994b34ae96a0c11c2d51fd2efe5a1cb5d8fb92b5ac5'
    fade_modes = ('pinned', 'pinned+steady', 'pinned+steady', 'pinned')
    compared = frame_check('barfade', 39700, fade_modes)
    assert all(r['method'] == 'STATIC' for r in compared)
    assert frame_counts('barfade', compared, 'pinned') == (3, 8, 3)
    assert frame_counts('barfade', compared, '+steady') == (0, 0, 0)

    early = frame_check('barearly', 39900, fade_modes)
    assert set(frames) == {'delivery-' + group + '29' for group in
                           ('toolbar', 'toolbarsettled', 'barfade', 'barearly')}
    assert all(r['method'] == 'STATIC' for r in early)
    assert early[0]['process'] == compared[-1]['process']
    assert frame_counts('barearly', early, 'pinned') == (8, 10, 8)
    assert frame_counts('barearly', early, '+steady') == (0, 0, 0)
    assert all(t['selectionToLookupUs'] > 500_000 for t in frames['delivery-barearly29'])
    assert set(groups) == set(report['emulators'])
    assert set(groups) | additional == {image['run'] for image in images}
    for name, (first, pkg) in groups.items():
        env = report['emulators'][name]
        version = {'menu': 'candidate', 'check': 'identity', 'same': 'single',
                   'finalcheck': 'panel', 'delivery': 'current', 'roundtrip': 'current'}[name.split('-')[0]]
        assert env['installation']['sha256'] == report[version] and env['afterMatches']
        assert env['installation']['signer'] == report['signer']
        assert env['device']['getprop ro.build.version.sdk'] == name[-2:]
        tests = run(name)
        media = [r for r in images if r['run'] == name]
        check_files(media, first, digests)
        for image in media:
            check_transfer(tests[image['label']], image)
            assert image['name'] == filename_for(pkg, image['item'])
        if 'import' in name:
            assert env['restart']['bootChanged'] and env['restart']['packageUnchanged']
            assert env['reread']['afterSHA256'] == report[version]
            assert env['reread']['rereadImages'][name] == 5
            for label in ('imported', 'local-second'):
                assert tests[label]['method'] == 'DYNAMIC' and tests[label]['probes'] == '0'
            for label in ('local-third', 'process-restart'):
                assert tests[label]['method'] == 'STATIC' and tests[label]['probes'] == '1'
                assert tests[label]['discovery'] == 'false'
            if name == 'delivery-import35':
                boot = tests['device-restart']
                assert boot['reason'] == 'live_selector' and boot['firstCold'] == 'true'
                assert any(s['role'] == 'COPY' and s['result'] == 'changed_before_action'
                           for s in steps[key(boot)])

    def confirm_reread(stamp, images):
        counts = Counter(i['run'] for i in images)
        assert stamp['rereadImages'] == counts
        assert len({image['item'] for image in images}) == len(images)
        keys = ('item', 'name', 'bytes', 'width', 'height', 'sha256')
        material = [{k: i[k] for k in keys} for i in sorted(images, key=lambda i: i['item'])]
        encoded = json.dumps(material, sort_keys=True, separators=(',', ':')).encode()
        assert stamp['contentSHA256'] == hashlib.sha256(encoded).hexdigest()

    previous = [i for i in data('followup/emulator-gallery') if i['device'] == 'API29']
    confirm_reread(sessions['minimum']['afterUpdate'], previous)
    for api in (35, 29):
        subset = [i for i in images if i['run'].startswith('delivery-') and i['device'] == 'API' + str(api)]
        stamp = report['emulators']['delivery-import' + str(api)]['reread']
        if api == 29:
            confirm_reread(stamp, subset)
            assert len(subset) == 618 and len(previous) == 147
        assert stamp['afterSHA256'] == report['current']
        assert stamp['rereadImages'] == Counter(i['run'] for i in subset)
        assert len({i['job'] for i in subset}) == len(subset)
        assert len({i['item'] for i in subset}) == len(subset)

    # Each clean replay starts from the read-only image. Local job numbers
    # may recur across installations. Test items and final contents cannot.
    assert len({i['item'] for i in images}) == len(images)
    assert set(report['portable']) == {'linden', 'birch', 'river', 'cedar', 'alder', 'alder-android'}
    direct = report['portable']['alder-android']
    assert direct == '2e1a96272e7a970e2dd46577aeddacd0faeffeb948d7db9754aca0aa1dfb9d18'
    assert report['directAndroid']['source'] == report['directAndroid']['target'] == {
        'android': direct, 'host': direct, 'bytes': 1119}
    fixtures = ROOT / 'tests/fixtures/PrismGallery'
    original = (fixtures / 'alder-android-v1.json').read_bytes()
    windows = (fixtures / 'alder-v1.json').read_bytes()
    assert len(original) == 1119 and len(windows) == 1160
    assert json.loads(original) == json.loads(windows)
    for name in ('roundtrip-gallery35', 'roundtrip-import29'):
        records = [r for r in images if r['run'] == name]
        stamp = report['emulators'][name]['reread']
        assert stamp['onDeviceProfile'] == direct and stamp['afterSHA256'] == report['current']
        confirm_reread(stamp, records)
        assert all(r['session'] == 'raw' + name[-2:] for r in run(name).values())
    recipient = run('roundtrip-import29')
    assert recipient['local-third']['process'] != recipient['process-restart']['process']
    rebooted = recipient['device-restart']
    assert rebooted['firstCold'] == 'true'

    assert rebooted['method'] == 'STATIC' and rebooted['probes'] == '1'
    assert rebooted['discovery'] == 'false'

    def replay_share(api):
        # Replay the simple no-failure fixed-viewer sequence from independent
        # job order. Every row here is a different final image. Reject any
        # unexpected layout change or failed candidate instead of assuming
        # the no-penalty cost policy still applies after one.
        names = {'delivery-' + part + str(api) for part in ('import', 'scale', 'settled')}
        ordered = sorted((i for i in images if i['run'] in names), key=lambda i: i['job'])
        assert len({i['job'] for i in ordered}) == len(ordered)
        assert len({i['item'] for i in ordered}) == len(ordered)
        by_run = {label: run(label) for label in names if label in {i['run'] for i in ordered}}
        costs, counts, variants = {}, Counter(), set()
        last = 'DYNAMIC'
        for i, image in enumerate(ordered):
            r = by_run[image['run']][image['label']]
            s, = [t for t in steps[key(r)] if t['role'] == 'SHARE']
            assert s['result'] == 'dispatched' and s['fallback'] == 'false'
            variants.add(s['variant'])
            if i < 2:
                expected = 'DYNAMIC'
            elif counts['STATIC'] < 2:
                expected = 'STATIC'
            elif 10 * costs['STATIC'] < 9 * costs['DYNAMIC']:
                expected = 'STATIC'
            elif 10 * costs['DYNAMIC'] < 9 * costs['STATIC']:
                expected = 'DYNAMIC'
            else:
                expected = last
            assert s['method'] == expected, (key(r), expected, costs)
            if api == 35 and i == 4:
                assert costs == {'DYNAMIC': 8148, 'STATIC': 34999}
            value = int(Decimal(s['local']) * 1000)
            prior = costs.get(expected)
            costs[expected] = value if prior is None else (3 * prior + value) // 4
            counts[expected] += 1
            last = expected
        assert len(variants) == 1 and '' not in variants
        print('API', api, 'replayed', len(ordered), 'fixed-viewer Share decisions', dict(counts))

    replay_share(35)
    replay_share(29)
    for key_name, digest in report['portable'].items():
        path = ROOT / 'tests/fixtures/PrismGallery' / (key_name + '-v1.json')
        assert hashlib.sha256(path.read_bytes()).hexdigest() == digest
        assert json.loads(path.read_bytes())['revision'] == 1

    print(len(indexed), 'menu and identity checks with independent fixture observations.')


def main():
    if not __debug__:
        raise SystemExit('Run without -O so assertions are enabled')
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk', type=Path, help='Optional signed 2.1.0 release or recorded development APK to compare')
    args = parser.parse_args()
    verified, portable = data('verified'), data('portability')
    followup = data('followup/verification')
    assert followup['initial'] == verified['signed'] and followup['signed'] != verified['signed']
    menu = data('menu/verification')
    assert menu['previous'] == followup['signed'] and menu['signer'] == followup['signer']
    builds = {verified['signed']: 'initial build', followup['signed']: 'Story fix',
              menu['candidate']: 'Copy owner fix', menu['identity']: 'Reel identity fix',
              menu['single']: 'single Copy guard', menu['returnGuard']: 'return timer',
              menu['instrumented']: 'window diagnostics', menu['rootCheck']: 'active source return',
              menu['panel']: 'verified return and panel guard', menu['current']: 'bounded Reel return'}
    # The release keeps the measured DEX and resources. Its version fields
    # and signing metadata differ, so give it its own artifact identity.
    release = '337acb8451c57e8bb0279f3767b038ce0e06ff00c0e1473301f79fb095a5690e'
    builds[release] = 'v2.1.0 (84)'
    assert len(builds) == 11
    if args.apk:
        digest = hashlib.sha256(args.apk.read_bytes()).hexdigest()
        assert digest in builds, 'APK does not match a recorded build'
        print('APK matches', builds[digest], digest)
        if digest in (menu['current'], release):
            assert args.apk.stat().st_size == menu['apkBytes']
            with zipfile.ZipFile(args.apk) as archive:
                assert hashlib.sha256(archive.read('classes.dex')).hexdigest() == menu['dex']
                assert sum(n.endswith('.dex') for n in archive.namelist()) == 1
                markers = ['PrismTestA1', 'PrismTestB2', 'Return observed at=']
                for name in menu['portable']:
                    path = ROOT / 'tests/fixtures/PrismGallery' / (name + '-v1.json')
                    profile = json.loads(path.read_bytes())
                    markers.extend([profile['package'], profile['name']])
                for member in archive.namelist():
                    assert not member.endswith('.so')
                    blob = archive.read(member)
                    assert not any(m.encode(encoding) in blob for m in markers
                                   for encoding in ('utf-8', 'utf-16le')), member
    indexed = controls()
    packages = list(verified['journeys'].values()) + [portable['api29'], portable['api35']]
    assert all(p['installation']['sha256'] == verified['signed'] for p in packages)
    assert len({p['installation']['signer'] for p in packages}) == 1
    digests = set()
    for group, run, first in [('hmd', 'hmd-meadow', 2900), ('acceptance', 'single-final', 6000)]:
        cases = verified['journeys'][run]['tests']
        assert [r['result'] for r in cases[:3]] == ['media_changed', 'ambiguous_target', 'missing_control']
        assert [r['label'] for r in cases[3:]] == list('ABCDE')
        for row in cases:
            capture = indexed[group, run, row['label']]
            assert capture['result'] == row['result']
            assert int(capture['accepts']) == int(row['result'] == 'accepted')
        check_files(cases[3:], first, digests)
    profile = (ROOT / 'tests/fixtures/PrismGallery/meadow-v1.json').read_bytes()
    assert hashlib.sha256(profile).hexdigest() == portable['exportSHA256']
    for api, first in [(29, 6200), (35, 6300)]:
        cases = portable['api' + str(api)]['tests']
        check_files(cases, first, digests)
        assert [row['method'] for row in cases[:4]] == ['DYNAMIC', 'DYNAMIC', 'STATIC', 'STATIC']
        assert [row['probes'] for row in cases[:4]] == [0, 0, 1, 1]
    phone = data('phone')
    assert len(phone) == 9 and len({r['job'] for r in phone}) == 5
    assert all(r['matchesHash'] and r['fileMatchesID'] and r['linkCount'] == 1 and
               not r['linkHasQuery'] for r in phone)
    assert sum(r['bytes'] for r in phone) == 29303025
    print(len(digests), 'distinct registration and portability images,', len(phone), 'live media entries.')
    images = rows('images')
    checks = {(r['run'], r['case']): r for r in indexed.values()
              if r['group'] in ('timing', 'scaling') or
              (r['group'] == 'android35' and r['run'].startswith('s6r-35-') and r['transfer'])}
    for field in ('item', 'job', 'sha256'):
        assert len({r[field] for r in images}) == len(images), field
    assert set(checks) == {(r['run'], r['case']) for r in images} and len(checks) == len(images)
    for image in images:
        item = int(image['item'])
        assert (int(image['width']), int(image['height'])) == (640 + item % 149, 704 + item % 109)
        assert int(image['bytes']) > 0 and len(image['sha256']) == 64
        capture = checks[image['run'], image['case']]
        assert capture['transfer'] and capture['accepts'] == '1'
    print(len(images), 'unique timed images with matching transfer and dimensions.')
    scale = data('scaling')
    assert [r['profiles'] for r in scale['samples']] == [0, 10, 100]
    assert all('unrelatedReads=0' in r['registry'] and r['idleTargets'] == 0 for r in scale['samples'])
    defects = [k for r in scale['samples'] for k in r['errors']]
    assert defects == [row['label'] for row in scale['independentRecheck']]
    scaled = [r for r in indexed.values() if r['group'] == 'scaling']
    assert len(scaled) == 99 and all(r['profileReads'] == '0' and r['transfer'] for r in scaled)
    probes = data('tests')
    assert len(set(probes['host'])) == 53 and set(probes['testOnlyResults']) == {'api29', 'api35'}
    for probe in probes['testOnlyResults'].values():
        assert len(probe['v1']) == 9 and set(probe['v2']) == set(probe['v1']) | {'upgrade'}
        for phase in ('sameVersion', 'acrossUpdate'):
            assert 'result=passed job=6700 replays=3 extraTransfers=0' in probe[phase]
            assert 'result=passed active=1 staged=2 lazyReads=1 removed=true' in probe[phase]
        assert 'changed child rejected' in probe['media'][-1]
    print('Three registry sizes, 53 host groups and both isolated upgrade suites verified.')
    followup_checks(followup, probes['host'], digests)
    menu_checks(menu, probes['host'], digests)


if __name__ == '__main__':
    main()
