"""Verify the redacted CR-014 phone follow-up, without contacting a device or provider."""
import argparse
from collections import Counter
import hashlib
import json
import math
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'docs' / 'verification' / 'cr-014'
APK = '261d075c5d4f090f56e39dcdaef9e830f52e7e4442d89f5923e7e505dfe0f7fa'


def check_sources(identity):
    paths = [ROOT / 'AndroidManifest.xml', ROOT / 'build.ps1']
    for folder in ('src', 'res'):
        paths.extend(f for f in (ROOT / folder).rglob('*') if f.is_file())
    digest = hashlib.sha256()
    for path in sorted(paths, key=Path.as_posix):
        digest.update(path.relative_to(ROOT).as_posix().encode() + b'\0')
        digest.update(hashlib.sha256(path.read_bytes()).digest())
    assert len(paths) == identity['files'] and digest.hexdigest() == identity['codeHash']


def check_live(doc):
    samples = doc['live']
    by = {r['case']: r for r in samples}
    assert len(by) == len(samples) == 32
    assert Counter(r['build'] for r in samples) == dict(gate=21, patch1=3, patch3=1, current=7)
    assert Counter(r['result'] for r in samples) == dict(accepted=25, saved=2, media_changed=2,
                                                       missing_control=3)
    jobs, files = set(), []
    for r in samples:
        assert r['observed']['sameApp'] and r['observed']['overlayAfter']
        actions = [t['role'] for t in r['targets'] if t['result'] == 'dispatched']
        assert actions.count('COPY') == int(r['payload']) and len(actions) == len(set(actions))
        assert ('job' in r) == (r['result'] == 'accepted')
        if 'job' not in r:
            assert not r.get('files')
            continue
        assert r['job'] not in jobs and r['payload']
        jobs.add(r['job'])
        if r['transfer'] == 'saved_duplicate':
            assert r['bytes'] == 0 and 'files' not in r
            continue
        assert r['transfer'] == 'complete' and r['build'] == 'gate'
        assert r['deviceHashMatched'] and r['fresh'] and r['files']
        assert r['bytes'] == sum(f['bytes'] for f in r['files'])
        for f in r['files']:
            assert min(f['pixels']) > 0 and f['fullDecode'] and f['bytes'] > 0
            assert f['urls'] == 1 and f['fileMatchesId'] and not f['query'] and not f['tokens']
            if 'video' in f:
                assert f['frames'] > 0 and f['audio'] == 'aac' and f['peakDb'] > -90
            else:
                assert f['image'] == 'JPEG'
            files.append(f)
    cleanup = doc['cleanup']
    assert len(files) == doc['verifiedFiles'] == doc['distinctFiles'] == cleanup['socialFiles'] == 18
    assert sum('video' in f for f in files) == 11
    assert sum(f['bytes'] for f in files) == cleanup['checkedBytes'] == 152447707
    assert all(cleanup[k] for k in ('matchingHashes', 'home', 'helpersRemoved', 'galleryRemoved', 'serviceActive'))
    assert cleanup['galleryFilesRemoved'] == 4 and cleanup['apk'] == APK

    # These checks depend on which item was visible, not just whether a link arrived.
    assert by['tt01']['result'] == 'media_changed' and by['tt01r']['observed']['comparedWith'] == 'tt01'
    for case in ('tt02', 'tt03', 'tt03warm', 'tt04', 'tt05'):
        obs = by[case]['observed']
        assert obs['counted'] and obs['sameIdAsLike'] and obs['sameTitleAndCaption']
        assert by[case]['payload'] and by[case]['targets'][0]['method'] == 'DYNAMIC'
    feed = by['ig02']['observed']
    assert len(feed['rows']) == feed['target'] == 2
    assert by['ig05']['targets'][0]['method'] == 'STATIC'
    assert by['ig06']['targets'][0]['reason'] == 'invalid_position'
    assert by['fb01']['targets'][0]['variant'] != by['fb03']['targets'][0]['variant']
    for a, b in [('fb01', 'fb02'), ('fb03', 'fb06'), ('ig03', 'ig06')]:
        assert by[a]['observed']['shareCentersY'] != by[b]['observed']['shareCentersY']
    assert by['rn02']['observed']['unlabelledTopButtons'] == 3
    for case in ('rn01', 'rn02'):
        assert by[case]['observed']['landscape'] and by[case]['result'] == 'missing_control'
    album = by['rn04']
    assert [f['pixels'] for f in album['files']] == [[3072, 4096]] * 4
    errors = album['observed']['photoOrderError']
    assert len(errors) == 4
    for index, row in enumerate(errors):
        assert len(row) == 4 and row[index] < 1 and sorted(row)[1] > 78
    for case in ('rn10', 'rn11', 'rn12', 'rn13', 'tt05', 'ig06', 'fb06'):
        r = by[case]
        assert r['build'] == 'current' and r['payload'] and r.get('bytes', 0) == 0
        if case.startswith('rn'):
            assert r['observed']['restored'] and r['transfer'] == 'saved_duplicate'
            assert [t['role'] for t in r['targets']] == ['REVEAL', 'MORE', 'COPY', 'RESTORE']
            expected_top = 210 if case in ('rn10', 'rn12') else 480
            assert r['observed']['latePhotoTop'] == expected_top
        else:
            assert by[r['observed']['comparedWith']]['transfer'] == 'complete'
    series = by['rn13']['observed']['samplesSecondsNormalZoom']
    assert len(series) == 5 and series[-1][0] >= 14
    assert all(max(zoom) < 4 and min(normal) > 75 for _, normal, zoom in series)
    return jobs


def check_timing(data):
    def p95(values):
        return sorted(values)[math.ceil(len(values) * .95) - 1]

    groups = data['groups']
    assert sum(len(g['rows']) for g in groups.values()) == 276
    for name, group in groups.items():
        rows = [dict(zip(data['rows'], row, strict=True)) for row in group['rows']]
        share, destination = [], []
        for row in rows:
            assert row['jobs'] == row['wrongActions'] == 0 and row['sourceDispatches'] == 1
            attempts = [dict(zip(data['attempt'], a, strict=True)) for a in row['targetAttempts']]
            assert all(a['role'] == group['target'] for a in attempts)
            sent = [a for a in attempts if a['result'] == 'dispatched']
            assert len(sent) == int(row['returnedPayload'])
            if group['build'] != 'current':
                continue
            assert row['returnedPayload'] and row['result'] == 'media_changed'
            assert sent[0]['method'] == 'DYNAMIC'
            assert all(a['dispatchUs'] == 0 for a in attempts[:-1])
            if group['target'] == 'COPY':
                assert row['sourceMethod'] == 'STATIC' and not row['sourceDiscovery']
                assert row['sourceProbes'] == row['sourceInspected'] == 1
            else:
                assert row['sourceMethod'] == 'DYNAMIC' and row['shownMs'] > 0
            if row['case'] == 'storypick20':
                assert row['rechecks'] == 1 and len(attempts) == 2
                assert attempts[0]['result'] == 'media_changed'
            share.append(row['shareUs'])
            destination.append(sum(a['localUs'] for a in attempts))
        if group['build'] == 'current':
            assert len(rows) == (1 if name == 'learnedCopyOnChooser' else 30)
            misses = sum(x > 100000 for x in destination)
            print(f'{name:<22} n={len(rows):2}  p95 ms {p95(share)/1000:.3f} / '
                  f'{p95(destination)/1000:.3f}  destination over 100 ms {misses}')
    assert {k for k, g in groups.items() if g['build'] == 'current'} == {
        'picker', 'pickerStory', 'successive', 'spaced', 'learnedCopyOnChooser'}


def check_emulator(lab):
    from notes import CR014_VIEWS

    assert lab['api'] == 29 and lab['signed']['com.codex.mediadownloader'] == APK
    sets = lab['sets']
    assert {k: len(v) for k, v in sets.items()} == dict(
        tt=19, ig=6, shared=14, notes=48, collision=1, receiver=2, recovery=15)
    cases = {c['case']: c for group in sets.values() for c in group}
    assert len(cases) == 105
    assert {c['case'] for c in sets['notes']} == set(CR014_VIEWS)
    for name, expected in CR014_VIEWS.items():
        outcome = 'accepted' if expected in ('share', 'more', 'photo', 'player') else expected
        assert cases[name]['result'] == outcome, name
    assert Counter(c['result'] for c in cases.values()) == dict(
        accepted=72, missing_control=19, media_changed=10, ambiguous_target=3, timeout=1)
    jobs, images = set(), []
    for key, c in cases.items():
        assert c['captures'] == 1 and c['wrong'] == 0
        assert c['accepts'] == int('job' in c) == int(c['result'] == 'accepted')
        if c['accepts']:
            assert c['job'] not in jobs
            jobs.add(c['job'])
        if 'png' in c:
            images.append(c['png'])

    def dispatched(key):
        return [(t[0], t[3]) for t in cases[key]['targets'] if t[1] == 'dispatched']

    for key in ('afterRestart', 'movedRestart', 'facebook-restart', 'rednote-restart',
                'reel-restart', 'item-43007-changed+moved', 'item-43014-normal'):
        assert dispatched(key) == [('SHARE', 'STATIC'), ('COPY', 'DYNAMIC')], key
    for key in ('reel-replacement', 'facebook-replacement', 'rednote-replacement', 'wide', 'wide_shift'):
        assert dispatched(key)[0] == ('SHARE', 'DYNAMIC')
    assert not dispatched('wide_missing') and not dispatched('instagram-unrelated')
    for key in ('zoom_sticker', 'zoom_late'):
        assert cases[key]['restored'] and cases[key]['result'] == 'accepted'
        assert [role for role, _ in dispatched(key)] == ['REVEAL', 'MORE', 'COPY', 'RESTORE']
    for key in ('zoom_late_changed', 'zoom_sticker_action', 'zoom_sticker_label',
                'zoom_sticker_inset', 'zoom_sticker_badge'):
        assert dispatched(key) == [('REVEAL', 'DYNAMIC')] and not cases[key]['accepts']
    for c in sets['receiver']:
        assert [role for role, _ in dispatched(c['case'])] == ['SHARE', 'RECEIVE']
    collision, = sets['collision']
    assert collision['manual'] == 'competing' and collision['result'] == 'timeout'
    assert dispatched(collision['case']) == [('SHARE', 'DYNAMIC')]
    assert len(images) == 13
    return images


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk', type=Path, help='Also check the signed follow-up APK digest')
    parser.add_argument('--sources', action='store_true', help='Compare the working tree build inputs')
    args = parser.parse_args()
    if not __debug__:
        parser.error('Enable Python assertions')
    raw = (ARCHIVE / 'phone.json').read_text(encoding='utf-8')
    assert not re.search(r'https?://|/sdcard|@|igsh=|fbclid=|\\Users\\', raw, re.I)
    doc = json.loads(raw)
    assert doc['identity']['apk'] == doc['builds']['current'] == APK
    assert json.loads((ARCHIVE / 'acceptance.json').read_bytes())['apk'] == doc['builds']['gate']
    if args.apk:
        assert hashlib.sha256(args.apk.read_bytes()).hexdigest() == APK
    if args.sources:
        check_sources(doc['identity'])
    jobs = check_live(doc)
    check_timing(doc['timing'])
    images = check_emulator(doc['emulator'])
    gallery = doc['gallery']
    assert [g['item'] for g in gallery] == [42111, 42301, 42302, 42303]
    assert [g['source']['method'] for g in gallery[1:]] == ['DYNAMIC', 'DYNAMIC', 'STATIC']
    assert len(jobs.union(g['job'] for g in gallery)) == len(jobs) + 4
    images.extend(gallery)
    assert len({g['sha256'] for g in images}) == len({g['item'] for g in images}) == 17
    for image in images:
        item = image['item']
        assert (image['width'], image['height']) == (640 + item % 149, 704 + item % 109)
        assert image['bytes'] > 0 and re.fullmatch('[0-9a-f]{64}', image['sha256'])
    print('Verified archive of 32 live presses, 276 controlled negative cases, '
          '4 HMD gallery images and 105 emulator cases.')


if __name__ == '__main__':
    main()
