"""CR-014 unchanged-APK proof for isolated Android emulators only.

The settings helper runs inside the unrelated, offline PostWindowCheck APK.
Only Gallery.save taps the overlay. No source selectors or target coordinates
are provided to the app. Item numbers come from this driver, before Share.
"""
import argparse
import hashlib
import json
import re
import shlex
import subprocess
import time
import zipfile

from acceptance import config, identity, pick_document, record, restart
from gallery import APP, TITLE, PKG, Gallery, name, proof
from device import ROOT
from measurements import verify_narrow_share

COMPANION = 'com.codex.postcheck/com.codex.mediadownloader.ProfileUi'


class Profiles(Gallery):
    def nodes(self):
        output = self.shell('am', 'instrument', '-w', COMPANION)
        if 'PROFILE_UI=' not in output:
            raise AssertionError('Install the current PostWindowCheck companion')
        rows, _ = json.JSONDecoder().raw_decode(output.split('PROFILE_UI=', 1)[1])
        return [{'package': p, 'class': c, 'resource-id': rid, 'text': t, 'content-desc': desc,
                 'bounds': f'[{x},{y}][{r},{b}]', 'clickable': str(click).lower(),
                 'focused': str(focus).lower(), 'enabled': str(enabled).lower()}
                for p, c, rid, t, desc, click, focus, enabled, x, y, r, b in rows]

    def details(self):
        self.applications()
        installed = 'package:' + APP in self.shell('pm', 'list', 'packages', APP).splitlines()
        self.select_integration(TITLE if installed else APP)
        self.expect(APP)

    def expect(self, text):
        for _ in range(3):
            if self.visible(text):
                return
            time.sleep(.4)
        raise AssertionError('Expected ' + text)

    def show(self, item, mode='normal'):
        self.wait_clipboard_clear()
        super().show(item, mode)

    def case(self, item, mode='normal', result='accepted', *, method=None, workflow=None,
             no_share=False, no_copy=False, label=None, observe_after=0):
        log = self.save(item, mode, expected=result, label=label, observe_after=observe_after)
        if no_share:
            assert 'share item=' not in log
        if no_copy:
            assert 'copy item=' not in log
        assert log.count('share item=') <= 1 and log.count('copy item=') <= 1
        if result == 'accepted':
            assert re.findall(r'copy item=(\d+)', log) == [str(item)]
        if workflow:
            assert f'Capture source={APP} screen={workflow} result=' in log
        if method:
            assert re.search(r'role=SHARE .*?method=' + method + ' ', log), item
        return log

    def put(self, label, value, *, fresh=False, rejected=None):
        if fresh:
            self.applications()
        else:
            self.details()
        filename = label + '.json'
        path = self.directory / filename
        path.write_bytes(value if isinstance(value, bytes) else json.dumps(value).encode())
        destination = '/sdcard/Download/' + filename
        self.adb('push', path, destination)
        assert self.shell('sha256sum', destination).split()[0] == hashlib.sha256(path.read_bytes()).hexdigest()
        self.choose('Import profile' if fresh else 'Import update', scroll=12)
        time.sleep(.75)
        pick_document(self, filename)
        time.sleep(.9)
        if rejected:
            self.expect(rejected)
            self.choose('OK', scroll=0)
            print('Rejected', label, rejected, flush=True)

    def export_names(self):
        return {n.replace('\\ ', ' ') for n in self.adb('exec-out', 'ls', '-1', '/sdcard/Download').splitlines()
                if re.fullmatch(re.escape(APP) + r'(?: \(\d+\))?\.json', n.replace('\\ ', ' '))}

    def export(self, label):
        previous = self.export_names()
        self.details()
        self.choose('Export profile', scroll=8)
        time.sleep(.65)
        self.choose('Save')
        time.sleep(.85)
        replaced = self.visible('Replace')
        if replaced:
            self.choose('Replace')
            time.sleep(.85)
        new = self.export_names() - previous
        if replaced and not new:
            filename = APP + '.json'
        else:
            filename, = new
        path = '/sdcard/Download/' + filename
        raw = subprocess.check_output(self.prefix + ['exec-out', 'cat', path], timeout=12)
        digest = hashlib.sha256(raw).hexdigest()
        assert self.shell('sha256sum', shlex.quote(path)).split()[0] == digest
        check = json.loads(raw)
        assert check['schema'] == 2 and check['package'] == APP and check['name'] == TITLE
        assert not re.search(rb'://|cookie|token|credential|clipboard|request|verified|device|coordinates|'
                             rb'calibration|width|height|stats|username|caption|private', raw, re.I)
        (self.directory / (label + '.json')).write_bytes(raw)
        print(label, check['type'], len(check['screens']), digest, flush=True)
        return check


def independent():
    markers = [s.encode(fmt) for s in [APP, APP.replace('.', '/')] for fmt in ('utf8', 'utf-16-le')]
    with zipfile.ZipFile(ROOT / 'MediaDownloader.apk') as apk:
        assert 'classes.dex' in apk.namelist()
        for file in apk.namelist():
            if file.endswith('.dex') or file in ('AndroidManifest.xml', 'resources.arsc'):
                data = apk.read(file)
                assert not any(marker in data for marker in markers), 'Registered source compiled into ' + file
    assert not any(APP in f.read_text(encoding='utf8') for f in (ROOT / 'src').rglob('*.java'))
    assert APP not in (ROOT / 'AndroidManifest.xml').read_text(encoding='utf8')


def list_applications(d):
    """Obtain the entire Applications list even when earlier test fixtures fill a page."""
    d.applications()
    d.expect('Add application')
    seen, previous = {}, None
    for _ in range(32):
        nodes = [n for n in d.nodes() if n['package'] == PKG]
        assert nodes, 'Missing Applications window'
        view = [(n['text'], n['bounds']) for n in nodes if n['text']]
        if view == previous:
            return list(seen)
        for title, _ in view:
            if title not in ('‹  Settings', 'Applications', 'Add application', 'Import profile',
                             'Built in', 'Added', '›'):
                seen[title] = True
        previous = view
        d._next_page(nodes)
    raise AssertionError('Incomplete inventory')


def inventory(d, first):
    before = identity(d)
    record(d, 'before', before)
    record(d, 'device', config(d))
    d.show(first)
    time.sleep(.7)
    assert not d.overlay(), 'Use a previously unregistered gallery'
    assert not d.files(), 'Reserve a new gallery package for the unchanged-APK proof'
    entries = list_applications(d)
    assert TITLE not in entries and APP not in entries
    record(d, 'initial-applications', entries)
    independent()


def checked(d):
    independent()
    after = identity(d)
    assert json.loads((d.directory / 'before.json').read_bytes()) == after
    seen = set()
    hashes = set()
    for line in (d.directory / 'results.jsonl').read_text().splitlines():
        row = json.loads(line)
        if row['result'] != 'accepted':
            continue
        assert row['job'] not in seen
        seen.add(row['job'])
        observed = proof(d, row['item'], row['name'])
        assert all(value == row[key] for key, value in observed.items())
        assert row['sha256'] not in hashes
        hashes.add(row['sha256'])
    assert len(seen) >= 5
    record(d, 'after', after)
    print('PASS unchanged install, distinct jobs and independent PNGs:', len(seen), flush=True)

def register(d, first):
    inventory(d, first)
    d.register()
    initial = d.export('minimal')
    assert initial['type'] == 'MINIMAL' and not initial['screens']
    restart(d)
    d.details()
    d.expect('Needs observation')
    d.case(first, method='DYNAMIC', workflow='VIEWER')
    d.case(first, result='saved', label='existing-file')
    restart(d)
    d.case(first + 1, method='DYNAMIC', workflow='VIEWER')
    d.details()
    d.choose('Disable integration')
    d.show(first + 2)
    time.sleep(.85)
    assert not d.overlay() and name(first + 2) not in d.files()
    d.details()
    d.choose('Enable integration')
    d.case(first + 2, method='DYNAMIC')
    d.case(first + 3, method='STATIC')
    # Same app version, same bounds, different role. No action is safe.
    d.case(first + 4, 'replace', 'missing_control', no_share=True)
    log = d.case(first + 5, 'changed', method='DYNAMIC')
    assert 'revision=2' in log and 'verified=true' in log
    d.case(first + 6, 'changed', method='DYNAMIC')
    d.case(first + 7, 'changed', method='DYNAMIC')
    d.case(first + 8, 'changed', method='STATIC')
    d.details()
    d.select_screen()
    d.expect('Verified revision 2')
    d.choose('Restore revision 1')
    d.wait_overlay()
    d.case(first + 9, workflow='VIEWER')
    d.details()
    d.select_screen()
    d.expect('Verified revision 1')


def recovery(d, first):
    """Relearn both the selector and geometry and require reuse across a process death."""
    inventory(d, first)
    d.register()
    for i, method in enumerate(('DYNAMIC', 'DYNAMIC', 'STATIC')):
        d.case(first+i, method=method, workflow='VIEWER')
    d.case(first+3, 'replace', 'missing_control', no_share=True, no_copy=True)
    for i in range(3):
        d.case(first+4+i, 'changed+moved', method='DYNAMIC', workflow='VIEWER')
    restart(d)
    log = d.case(first+7, 'changed+moved', method='STATIC', workflow='VIEWER')
    assert re.search(r'role=SHARE .*?discovery=false .*?result=dispatched', log)
    d.case(first+8, 'changed+moved+replace', 'missing_control', no_share=True, no_copy=True)
    # Secondary Share lives in a moving menu. Restoring the original source
    # preference must survive process death without reusing its old location.
    menu = d.case(first+9, 'overflow+chain+reorder', workflow='VIEWER')
    assert menu.count('intermediate item=') == 1
    restart(d)
    source = d.case(first+10, 'via_local+reorder', method='DYNAMIC', workflow='VIEWER')
    assert source.count('intermediate item=') == 1
    for i in range(3):
        d.case(first+11+i, method='DYNAMIC', workflow='VIEWER')
    restart(d)
    log = d.case(first+14, method='STATIC', workflow='VIEWER')
    assert re.search(r'role=SHARE .*?discovery=false .*?result=dispatched', log)
    profile = d.export('recovered-source')
    viewer, = (s for s in profile['screens'] if s['id'] == 'VIEWER')
    share, = (c for c in viewer['controls'] if c['role'] == 'SHARE')
    assert viewer['route'] == 'SHARE_COPY' and viewer['origin'] == 'REPAIRED'
    assert share['method'] == 'STATIC' and share['resource'] == APP + ':id/share'
    d.details()
    d.choose('Remove integration', scroll=8)
    d.choose('Remove', scroll=0)
    time.sleep(.55)
    assert not d.visible(TITLE)
    checked(d)


def learn(d, first):
    d.case(first + 10, 'feed', method='DYNAMIC', workflow='FEED')
    d.case(first + 11, 'feed+scrolled', method='DYNAMIC', workflow='FEED')
    d.case(first + 12, 'feed+reorder', method='ANCHORED', workflow='FEED')
    d.case(first + 13, 'story', workflow='STORY')
    d.case(first + 14, 'full+shown+semantic', workflow='PLAYER')
    portable = d.export('learned')
    assert portable['type'] == 'MINIMAL'
    flows = {f['id']: f for f in portable['screens']}
    assert set(flows) == {'FEED', 'VIEWER', 'PLAYER', 'STORY'}
    for f in flows.values():
        assert f['route'] == 'SHARE_COPY' and f['mediaTypes'] == ['PHOTO']
        assert {n['role'] for n in f['controls']} == {'SHARE', 'COPY'}
    d.case(first + 15, 'story+timeline+unknown', 'resolver_required', workflow='STORY_2')
    restart(d)
    d.details()
    d.select_screen('Story · STORY 2')
    d.expect('Media resolver required')
    d.expect('Link or shared image confirmed')
    assert not d.visible('Verified revision')
    unavailable = d.export('missing-resolver')
    unresolved, = [s for s in unavailable['screens'] if s['id'] == 'STORY_2']
    assert unresolved['route'] == 'SHARE_COPY' and not unresolved.get('resolver')
    d.case(first + 16, 'story+timeline+unknown+wrong', 'media_changed')
    d.case(first + 17, 'story+timeline', workflow='STORY_2')
    d.case(first + 18, 'full+semantic', workflow='PLAYER')
    d.case(first + 19, 'enter', workflow='VIEWER')

def imports(d, first):
    base = {'package': APP, 'name': TITLE}
    partial = dict(base, revision=20, type='Partial', exclude=['favorites'], screens=[
        {'id': 'library', 'screen': 'FEED', 'marker': APP + ':id/gallery_local',
         'controls': [{'role': 'SHARE', 'resource': APP + ':id/share'}]},
        {'id': 'favorites', 'screen': 'FEED', 'marker': APP + ':id/gallery_favorites'}])
    d.put('partial20', partial)
    d.expect('Partial profile')
    before = d.export('incomplete')
    previous = {f['id']: f for f in before['screens']}
    assert [f['role'] for f in previous['library']['controls']] == ['SHARE']
    d.case(first + 20, 'feed+favorites', 'excluded', no_share=True)
    d.case(first + 21, 'feed+local', workflow='library')
    d.case(first + 22, 'feed+favorites+scrolled', 'excluded', no_share=True)
    after = d.export('filled')
    current = {f['id']: f for f in after['screens']}
    assert current['library']['route'] == 'SHARE_COPY'
    assert {c['role'] for c in current['library']['controls']} == {'SHARE', 'COPY'}
    assert current['library']['controls'][0]['resource'] == APP + ':id/share'
    for k in ['FEED', 'STORY', 'VIEWER', 'favorites']:
        assert current[k] == previous[k], 'Unrelated definition changed'
    full = json.loads((ROOT / 'tests/fixtures/AutomaticProfiles/complete.json').read_bytes())
    full.update(base, revision=30, replace=True, scope=['VIEWER'])
    full['screens'] = [dict(full['screens'][1], id='VIEWER')]
    invalid = json.loads(json.dumps(full))
    invalid['screens'][0]['controls'].pop()
    d.put('contradiction29', invalid, rejected='Complete profile is missing')
    d.details()
    d.select_screen()
    d.expect('Verified revision 1')
    d.put('complete30', full)
    d.expect('Awaiting test')
    d.choose('Resume setup')
    d.wait_overlay()
    d.case(first + 23, 'replace', 'missing_control', no_share=True)
    d.details()
    d.select_screen()
    d.expect('Verified revision 1')
    d.expect('Awaiting test')
    d.choose('Resume setup')
    d.wait_overlay()
    d.case(first + 24, 'no_ids+moved+reorder', method='DYNAMIC')
    d.details()
    d.select_screen()
    d.expect('Verified revision 30')
    d.expect('Partially supported')
    assert not d.visible('Photo, Video')
    d.choose('Restore revision 1')
    d.wait_overlay()
    d.case(first + 25, 'normal')
    d.details()
    d.select_screen()
    d.expect('Verified revision 1')
    d.case(first + 26, 'feed+favorites', 'excluded', no_share=True)
    assert d.export('restored')['type'] == 'COMPLETE'


def negative(d, first):
    for i, (mode, result, no_share, no_copy) in enumerate([
            ('competing', 'ambiguous_target', True, True),
            ('id_mismatch', 'ambiguous_target', True, True),
            ('id_only+wrong', 'media_changed', False, False),
            ('wrong', 'media_changed', False, False),
            ('after_copy+wrong', 'media_changed', False, False),
            ('remote_rival', 'missing_control|changed_before_action', True, True),
            ('mixed_copy', 'ambiguous_target', False, True),
            ('nested', 'missing_control|changed_before_action', True, True),
            ('reveal+recycled', 'media_changed', True, True),
            ('full+semantic+recycled', 'media_changed', True, True),
            ('unsafe', 'missing_control', True, True),
            ('conflict', 'missing_control', True, True),
            ('fake_copy', 'timeout|missing_menu_control', False, True),
            ('double_copy', 'ambiguous_target', False, True),
            ('replace', 'missing_control', True, True),
            ('ambiguous', 'missing_control|changed_before_action', True, True),
            ('multi', 'ambiguous_payload', False, False)]):
        d.case(first + 40 + i, mode, result, no_share=no_share, no_copy=no_copy)


def scroll_after_copy(d, first):
    """A new profile keeps the original image as the gallery advances before or after Copy."""
    inventory(d, first)
    d.register()
    for i, mode in enumerate(('after_copy', 'feed+scrolled+after_copy', 'scroll+after_copy',
                              'story+timeline+after_copy', 'overflow+chain+after_copy',
                              'via_local+reorder+after_copy', 'wrong+after_copy', 'multi+after_copy',
                              'before_copy', 'feed+scrolled+before_copy', 'wrong+before_copy')):
        item = first + i * 3
        error = 'media_changed' if 'wrong' in mode else 'ambiguous_payload' if 'multi' in mode else None
        log = d.case(item, mode, error or 'accepted')
        assert log.count('copy item=') == 1
        next_item = f'selected item={item + 1} mode=normal'
        if 'before_copy' in mode:
            assert log.index('share item=') < log.index(next_item) < log.index('copy item=')
        else:
            assert log.index('copy item=') < log.index(next_item)
        if not error:
            assert log.index(next_item) < log.index('Transfer job=')
    checked(d)


def routes(d, first):
    for i, mode in enumerate(['normal', 'feed+no_ids+scrolled', 'scroll', 'scroll+shift',
                              'reveal', 'story+timeline+arabic+rtl', 'id_only', 'delay+reorder',
                              'tile+animating', 'tile+growing', 'overflow+chain+reorder', 'via_local+reorder']):
        log = d.case(first + 60 + i, mode)
        if mode == 'reveal':
            assert 'reveal item=' in log
        if 'chain' in mode or 'via_local' in mode:
            assert log.count('intermediate item=') == 1


def receive(d, first, source):
    inventory(d, first)
    raw = source.read_bytes()
    assert json.loads(raw)['package'] == APP
    d.put('portable14', raw, fresh=True)
    d.expect('Minimal profile')
    d.select_screen()
    verify_imported(d, first)


def verify_imported(d, first):
    # Instructional text also says “when it’s ready”. Check the actual
    # status rows together, before any press can establish local evidence.
    d.expect('Verification required')
    labels = [n['text'].strip() for n in d.nodes() if n['package'] == PKG]
    assert 'Verification required' in labels and 'Needs observation' in labels
    assert any(label.startswith('Awaiting test  ·  Revision ') for label in labels)
    assert not any(label.startswith(('Verified revision', 'Ready')) for label in labels)
    restart(d)
    log = d.case(first, method='DYNAMIC', workflow='VIEWER')
    assert 'probes=0' in log
    d.case(first + 1, method='DYNAMIC', workflow='VIEWER')
    d.case(first + 2, method='STATIC', workflow='VIEWER')
    restart(d)
    resumed = d.case(first + 3, workflow='VIEWER')
    if not re.search(r'role=SHARE .*?method=STATIC .*?result=dispatched', resumed):
        # A changing window during launch must disqualify an otherwise
        # confirmed position. A new item must still prove retained calibration.
        assert re.search(r'role=SHARE cold=true attempted=DYNAMIC method=DYNAMIC .*?probes=0 '
                         r'.*?fallback=true reason=layout_changed result=dispatched', resumed)
        d.case(first + 10, workflow='VIEWER', method='STATIC', observe_after=2.5)
    receive_other_screens(d, first)


def receive_other_screens(d, first):
    d.case(first + 4, 'feed', method='DYNAMIC', workflow='FEED')
    d.case(first + 5, 'feed+scrolled', method='DYNAMIC', workflow='FEED')
    d.case(first + 6, 'feed', method='ANCHORED', workflow='FEED')
    d.case(first + 7, 'story', workflow='STORY')
    d.case(first + 8, 'full+shown+semantic', workflow='PLAYER')
    d.case(first + 9, 'wrong', 'media_changed')


def absent(d):
    """Start once before installing this lab's second, unrelated gallery."""
    independent()
    assert not d.shell('pm', 'list', 'packages', APP).strip()
    record(d, 'before', identity(d))
    record(d, 'device', config(d))
    entries = list_applications(d)
    assert TITLE not in entries and APP not in entries
    record(d, 'initial-applications', entries)
    d.put('twokeys', {'name': TITLE, 'package': APP}, fresh=True)
    d.expect('Minimal profile')
    d.expect('Temporarily unavailable')
    assert not d.visible('Open app')
    restart(d)
    d.details()
    d.expect('Temporarily unavailable')
    zero = d.export('unavailable')
    assert zero['type'] == 'MINIMAL' and not zero['screens']


def roundtrips(d, first):
    """Continue after installing the second fixture. No prior media required."""
    def remove():
        d.details()
        d.choose('Remove integration', scroll=8)
        d.choose('Remove', scroll=0)
        d.show(first + 20)
        time.sleep(.65)
        assert not d.overlay()
    def detection():
        d.applications()
        d.back()
        d.choose('Detection', column='content-desc')
        for _ in range(7):
            if d.visible(TITLE + '  ·  Supported source'):
                return
            x, y = d.center(d.nodes()[0])
            d.swipe((x, int(1.5*y)), (x, int(.7*y)))
            time.sleep(.4)
        raise AssertionError('Minimal profile missing from Detection')
    d.details()
    d.expect('Needs observation')
    detection()
    remove()
    zero = (d.directory / 'unavailable.json').read_bytes()
    d.put('zero', zero, fresh=True)
    d.expect('Needs observation')
    assert d.export('again') == json.loads(zero)
    partial = {'name': TITLE, 'package': APP, 'screens': [
        {'id': 'VIEWER', 'screen': 'VIEWER',
         'controls': [{'role': 'SHARE', 'resource': APP + ':id/share'}]},
        {'id': 'FEED', 'screen': 'FEED'}], 'type': 'PARTIAL'}
    d.put('few', partial)
    d.expect('Partial profile')
    first_export = d.export('few-first')
    assert len(first_export['screens']) == 2
    remove()
    d.put('fewagain', (d.directory / 'few-first.json').read_bytes(), fresh=True)
    d.expect('Partial profile')
    restart(d)
    assert d.export('few-reloaded') == first_export
    assert not d.files()
    d.case(first, 'normal', workflow='VIEWER')
    d.case(first + 1, 'feed', workflow='FEED')
    d.case(first + 2, 'story', workflow='STORY')
    d.case(first + 3, 'full+shown+semantic', workflow='PLAYER')
    d.case(first + 4, 'feed+scrolled', workflow='FEED')
    learned = d.export('few-learned')
    assert learned['type'] == 'PARTIAL'
    assert {s['id'] for s in learned['screens']} == {'STORY', 'VIEWER', 'PLAYER', 'FEED'}
    assert all(s['route'] == 'SHARE_COPY' for s in learned['screens'])
    before = d.files()
    remove()
    assert d.files() == before
    checked(d)


def complete_scope(d, first):
    """Use the complete example as supplied and learn a fourth, undeclared layout."""
    independent()
    record(d, 'before', identity(d))
    record(d, 'device', config(d))
    entries = list_applications(d)
    assert TITLE not in entries and APP not in entries
    record(d, 'initial-applications', entries)
    body = json.loads((ROOT / 'tests/fixtures/AutomaticProfiles/complete.json').read_bytes())
    body.update(name=TITLE, package=APP)
    d.put('semantic', body, fresh=True)
    d.expect('Complete profile')
    d.case(first, 'no_ids', workflow='detail', method='DYNAMIC')
    d.case(first + 1, 'feed+no_ids+scrolled', workflow='home', method='DYNAMIC')
    d.case(first + 2, 'story+timeline+arabic+rtl', workflow='stories', method='DYNAMIC')
    d.case(first + 3, 'full+shown+semantic', workflow='PLAYER')
    restart(d)
    d.case(first + 4, 'full+shown+semantic', workflow='PLAYER')
    d.case(first + 5, 'normal', workflow='detail', method='DYNAMIC')
    d.case(first + 6, 'no_ids', workflow='detail', method='DYNAMIC')
    d.case(first + 7, 'feed+scrolled', workflow='home', method='DYNAMIC')
    restart(d)
    d.case(first + 8, 'feed+no_ids+scrolled', workflow='home', method='DYNAMIC')
    d.case(first + 9, 'normal', workflow='detail', method='DYNAMIC')
    updated = d.export('beyond-scope')
    assert updated['type'] == 'COMPLETE' and set(updated['scope']) == set(body['scope'])
    rows = {row['id']: row for row in updated['screens']}
    assert set(rows) == set(body['scope']) | {'PLAYER'}
    assert rows['PLAYER']['origin'] == 'DISCOVERED' and rows['PLAYER']['mediaTypes'] == ['PHOTO']
    for initial in body['screens']:
        row = rows[initial['id']]
        assert row['screen'] == initial['screen']
        assert set(row['mediaTypes']) == set(initial['mediaTypes'])
        assert row['controls'][0]['method'] == 'DYNAMIC'
    d.details()
    d.choose('Remove integration', scroll=8)
    d.choose('Remove', scroll=0)
    time.sleep(.6)
    assert TITLE not in list_applications(d)
    checked(d)


def sharesheet(d, first, ambiguous=False):
    """A receiver route must never choose the system clipboard or a remembered slot."""
    assert d.shell('getprop', 'ro.build.version.sdk').strip() == '29'
    assert 'Override' not in d.shell('wm', 'density')
    d.register()
    d.shell('wm', 'density', 240)
    time.sleep(1.5)
    try:
        if ambiguous:
            log = d.save(first, 'dest+prepend', expected='timeout')
            assert re.search('manual=competing|manual=unverified', log), log[-710:]
            assert 'observed=manual_destination' in log and 'role=RECEIVE' not in log
            assert 'role=COPY' not in log and log.count('result=dispatched') == 1
            d.back()
        else:
            for i, (mode, outcome) in enumerate([('dest+prepend+wrong', 'media_changed'),
                                                  ('dest+prepend+reorder', 'accepted')]):
                log = d.save(first+i, mode, expected=outcome, check=False)
                assert 'role=COPY' not in log and 'manual=' not in log
                assert re.findall(r' role=(\w+) [^\r\n]*result=dispatched', log) == ['SHARE', 'RECEIVE']
                assert 'observed=received_payload' in log
    finally:
        d.shell('wm', 'density', 'reset')
        time.sleep(1.35)
    d.details()
    d.choose('Remove integration', scroll=8)
    d.choose('Remove', scroll=0)
    time.sleep(.55)
    assert not d.visible(TITLE)


def configuration(d, first):
    """Check an existing integration after changing the emulator's locale or navigation."""
    independent()
    assert not (d.directory / 'results.jsonl').exists(), 'Use an empty run directory'
    before = config(d)
    record(d, 'before', identity(d))
    record(d, 'device', before)
    # Relaunch only the controlled gallery to pick up the current window configuration.
    d.shell('am', 'force-stop', APP)
    for i, mode in enumerate(('normal', 'reorder', 'normal', 'normal', 'feed',
                              'feed+scrolled', 'feed', 'feed+reorder', 'normal')):
        log = d.case(first + i, mode, workflow='FEED' if mode.startswith('feed') else 'VIEWER')
        verify_narrow_share(log, f'item-{first + i}-{mode}')
    assert config(d) == before, 'Device configuration changed within a sample'
    checked(d)


def series(d, first, count):
    """True process starts and warm runs, with a new independent item for every sample."""
    assert 1 <= count <= 100 and first + 3 * count < 60000
    assert not (d.directory / 'results.jsonl').exists(), 'Choose a fresh series directory'
    record(d, 'before', identity(d))
    record(d, 'device', config(d))
    failures = []
    for phase, mode in enumerate(('restart', 'viewer', 'feed')):
        for index in range(count):
            item = first + phase * count + index
            label = f'{mode}-{index:03d}'
            if mode == 'restart':
                restart(d)
            shape = 'normal' if mode != 'feed' else ('feed+scrolled' if index % 2 else 'feed')
            try:
                # Do not start logcat while the two-vCPU emulator is locating and
                # validating controls. Every timestamp comes from the app itself.
                log = d.case(item, shape, workflow='FEED' if mode == 'feed' else 'VIEWER',
                             label=label, observe_after=2.5)
                target, = [s for s in log.splitlines() if ' role=SHARE ' in s and ' result=dispatched ' in s]
                verify_narrow_share(log, label)
                assert 'WRONG' not in log
            except (AssertionError, ValueError) as error:
                print('FAIL', label, str(error)[:300], flush=True)
                failures.append(label)
    checked(d)
    assert not failures, failures


if __name__ == '__main__':
    from pathlib import Path
    parser = argparse.ArgumentParser()
    parser.add_argument('serial')
    parser.add_argument('--run', required=True)
    parser.add_argument('--first', type=int, required=True)
    parser.add_argument('--receive', type=Path)
    parser.add_argument('--series', type=int, help='Samples per timing phase for a verified gallery')
    parser.add_argument('--only', choices=[
        'register', 'learn', 'imports', 'routes', 'negative', 'check', 'absent', 'roundtrips',
        'complete', 'receiver', 'collision', 'recovery', 'configuration', 'scroll',
    ])
    options = parser.parse_args()
    assert 0 < options.first < 59500
    device = Profiles(options.serial, options.run)
    assert 'Active default network: none' in device.shell('dumpsys', 'connectivity')
    if options.only == 'scroll':
        scroll_after_copy(device, options.first)
    elif options.only == 'absent':
        absent(device)
    elif options.only == 'roundtrips':
        roundtrips(device, options.first)
    elif options.only == 'configuration':
        configuration(device, options.first)
    elif options.only == 'recovery':
        recovery(device, options.first)
    elif options.only == 'complete':
        complete_scope(device, options.first)
    elif options.only in ['receiver', 'collision']:
        sharesheet(device, options.first, options.only == 'collision')
    elif options.series is not None:
        assert not options.receive and not options.only
        series(device, options.first, options.series)
    elif options.receive:
        receive(device, options.first, options.receive)
    else:
        for step in (register, learn, imports, negative, routes):
            if options.only in [None, step.__name__]:
                step(device, options.first)
    if options.series is None and options.only in [None, 'check']:
        checked(device)
