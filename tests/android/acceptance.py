"""Single-build verification. Run only with the test source packages on a dedicated emulator."""
import argparse
import hashlib
import json
import os
import re
import subprocess
import time

from device import ROOT, SDK, PKG
from gallery import Gallery, APP, TITLE, name, proof
TT = 'com.zhiliaoapp.musically'
TAGS = ['TikTokPostChangeFixture']


def file_hash(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def identity(d):
    location = d.shell('pm', 'path', PKG).strip().split('package:', 1)[1].splitlines()[0].strip()
    installed = d.shell('sha256sum', location).split()[0]
    package = d.shell('dumpsys', 'package', PKG)
    fields = {k: re.search(r'^\s*' + k + '=(.*)', package, re.M).group(1).strip()
              for k in ['versionCode', 'versionName', 'firstInstallTime', 'lastUpdateTime']}
    assert file_hash(ROOT / 'MediaDownloader.apk') == installed, 'Installed APK changed'
    # Read the actual installed signer. Keep only the digest in the result.
    binary = d.directory / 'installed.apk'
    d.adb('pull', location, binary)
    assert installed == file_hash(binary)
    result = subprocess.check_output([str(SDK / 'build-tools' / '35.0.0' / 'apksigner.bat'),
                                      'verify', '--print-certs', str(binary)], text=True)
    binary.unlink()
    signer = re.search('certificate SHA-256 digest: ([a-f0-9]+)', result, re.I).group(1)
    fields['sha256'] = installed
    fields['signer'] = signer
    return fields


def config(d):
    return {key: d.shell(*key.split()).strip() for key in ('getprop ro.product.manufacturer',
        'getprop ro.product.model', 'getprop ro.build.version.sdk', 'getprop ro.product.cpu.abi',
        'wm size', 'wm density', 'settings get system font_scale', 'settings get secure navigation_mode',
        'am get-config')}


def record(d, key, value):
    print(key, str(value)[:320], flush=True)
    (d.directory / (key + '.json')).write_text(json.dumps(value, ensure_ascii=False, indent=2), encoding='utf8')


def builtin(d, label):
    d.shell('am', 'force-stop', TT)
    d.start(TT + '/.MainActivity')
    time.sleep(.75)
    # The launch can finish while Android is still replacing the old window.
    # Use the fixture itself to establish the expected item before pressing.
    shown = [n for n in d.nodes() if n['package'] == TT]
    assert [n['text'] for n in shown if n['resource-id'].endswith(':id/title')] == ['fixture_first']
    assert any(n['text'] == 'First visible post caption' for n in shown)
    result = d.capture(*TAGS)
    (d.directory / (label + '.log')).write_text(result, encoding='utf8')
    assert result.count('copied=first') == 1 and result.count('Acquired screen=') == 1, result[-800:]
    assert result.count('Accepted job=') <= 1
    assert re.search(r'Capture source=.*? result=(accepted|active|saved)', result)
    print(label, 'one copy, accepted or deduplicated', flush=True)


def restart(d):
    prior = d.shell('pidof', PKG).strip()
    old = d.shell('settings', 'get', 'secure', 'enabled_accessibility_services').strip()
    d.shell('am', 'force-stop', PKG)
    time.sleep(.5)
    d.start(PKG + '/.MainActivity')
    time.sleep(1.0)
    new = d.shell('pidof', PKG).strip()
    assert prior and new and prior != new
    print('process', prior, '->', new, flush=True)
    # Force stop clears the grant on some Android builds. This is a test
    # emulator, and no other service is enabled. Restore exactly its prior state.
    if old != d.shell('settings', 'get', 'secure', 'enabled_accessibility_services').strip():
        # Android can flatten the same component to either a full or a relative class name.
        assert old in (PKG + '/' + PKG + '.OverlayAccessibilityService', PKG + '/.OverlayAccessibilityService')
        d.shell('settings', 'put', 'secure', 'enabled_accessibility_services', old)
        d.shell('settings', 'put', 'secure', 'accessibility_enabled', '1')
        print('Emulator service restored after explicit Force stop', flush=True)
        time.sleep(1)


def begin(d, first):
    record(d, 'before', identity(d))
    record(d, 'device', config(d))
    d.show(first)
    time.sleep(.7)
    assert not d.overlay(), 'Source already recognized'
    assert not d.files().intersection({name(n) for n in range(first, first+15)})
    d.applications()
    assert not d.visible(TITLE), 'Source already in Applications'
    print('unregistered, no overlay, all reserved files absent', flush=True)
    builtin(d, 'builtin-before')
    d.register()
    # Exercise a wrong-but-fresh payload while only a draft exists.
    d.save(first+8, 'wrong', expected='media_changed', label='wrong-item')
    d.save(first+10, 'competing', expected='ambiguous_target', label='two-items')
    d.save(first+11, 'ambiguous', expected='missing_control|ambiguous_target', label='two-buttons')
    assert 'method=DYNAMIC' in d.save(first, label='A')
    d.details()
    d.select_screen()
    assert d.visible('Ready')
    assert d.visible('Verified revision 1')
    restart(d)
    after_restart(d, first)


def after_restart(d, first):
    d.save(first+1, label='B')
    d.details()
    d.choose('Disable integration')
    before = d.files()
    d.show(first+2)
    time.sleep(.65)
    assert not d.overlay() and d.files() == before
    d.back()
    d.choose('Enable integration')
    d.save(first+2, label='C')
    d.back()


def export(d):
    d.choose('Export profile')
    time.sleep(.6)
    d.choose('Save')
    time.sleep(1)
    file = APP + '.json'
    if d.visible('Replace'):  # The existing isolated fixture export may be replaced.
        d.choose('Replace')
        time.sleep(.9)
    source = '/sdcard/Download/' + file
    # Preserve Android's serialized bytes, including whitespace and UTF-8.
    # A JSON round trip or a Windows text-mode write changes the SHA-256.
    exported = subprocess.check_output(d.prefix + ['exec-out', 'cat', source], timeout=20)
    digest = d.shell('sha256sum', source).split()[0]
    assert hashlib.sha256(exported).hexdigest() == digest
    raw = exported.decode('utf8')
    data = json.loads(raw)
    assert data['package'] == APP and data['revision'] == 1 and len(data['screens']) == 1
    assert data['screens'][0]['resolver'] == 'SHARED_IMAGE'
    assert not re.search('://|cookie|secret|token|device|request|verifiedAt|stats|coordinates|width|height|pixel',
                         raw, re.I), 'Device information or private content in export'
    destination = d.directory / 'portable.json'
    destination.write_bytes(exported)
    assert file_hash(destination) == digest
    record(d, 'export-digest', dict(android=digest, host=file_hash(destination), bytes=len(exported)))
    return data


def pick_document(d, filename):
    """Select the named test file even when Downloads contains thousands of other files."""
    assert re.fullmatch(r'[a-zA-Z0-9_.-]+\.json', filename)
    def search_field(node):
        # AOSP 10 and Google DocumentsUI 15 expose different search widgets.
        return node['package'].endswith('.documentsui') and node['class'].endswith(
            ('EditText', 'AutoCompleteTextView'))

    def select_file(nodes):
        matches = [n for n in nodes if n['package'] in ('com.android.documentsui', 'com.google.android.documentsui')
                   and n['text'] == filename and not search_field(n)]
        assert len(matches) < 2, 'Ambiguous test document'
        if not matches:
            return False
        d.tap(d.center(matches[0]))
        time.sleep(.4)
        return True

    # A freshly pushed file may exist in Downloads before it is indexed in
    # Recent. DocumentsUI can publish the toolbar after the first frame.
    def picker_nodes():
        return [n for n in d.nodes() if n['package'] in
                ('com.android.documentsui', 'com.google.android.documentsui')]

    for _ in range(3):
        nodes = picker_nodes()
        if select_file(nodes):
            return
        if any(n['content-desc'] in ('Show roots', 'Search') for n in nodes):
            break
        time.sleep(.5)
    roots = [n for n in nodes if n['content-desc'] == 'Show roots']
    if len(roots) == 1 and any(n['text'] in ('Recent', 'Recent files') for n in nodes):
        d.tap(d.center(roots[0]))
        time.sleep(.5)
        downloads = [n for n in picker_nodes() if n['text'] == 'Downloads']
        assert len(downloads) == 1, 'Missing or ambiguous Downloads location'
        d.tap(d.center(downloads[0]))
        time.sleep(.9)
        nodes = picker_nodes()
        if select_file(nodes):
            return
    if any(n['content-desc'] == 'Search' for n in nodes):
        d.choose('Search', scroll=0)
        time.sleep(.45)
        assert any(search_field(n) and n['focused'] == 'true' for n in d.nodes()), 'Picker search unavailable'
        d.shell('input', 'text', filename)
        d.shell('input', 'keyevent', 'ENTER')
        time.sleep(.9)
        for _ in range(3):
            if select_file(d.nodes()):
                return
            time.sleep(.65)
        raise AssertionError('Document not found in search ' + filename)
    d.choose(filename, scroll=3)


def import_file(d, label, raw, expected=None, fresh=False):
    filename = label + '.json'
    document = d.directory / filename
    # Preserve LF and the export digest on Windows as well as on Android.
    document.write_bytes(raw.encode('utf8'))
    d.adb('push', document, '/sdcard/Download/' + filename)
    d.choose('Import profile' if fresh else 'Import update')
    time.sleep(.65)
    pick_document(d, filename)
    time.sleep(.95)
    if expected:
        assert d.visible(expected), 'Incorrect import result for ' + filename
        d.choose('OK', scroll=0)
        print('Rejected', label, expected, flush=True)
        assert d.visible('Ready') or d.visible('Verified revision 1'), 'Lost active revision'


def revisions(d, first):
    profile = export(d)
    profile['revision'] = 2
    raw = json.dumps(profile)
    for label, body, message in [('bad', '{"wrong"', 'Invalid profile'),
            ('schema', raw.replace('"schema": 2', '"schema": 99'), 'Unsupported profile version'),
            ('resolver', raw.replace('SHARED_IMAGE', 'not a name'), 'Invalid profile'),
            ('operation', raw.replace('SHARE_COPY', 'EXECUTE'), 'Unsupported workflow')]:
        import_file(d, label, body, message)
    controls = profile['screens'][0]['controls']
    controls[0]['resource'] = APP + ':id/share_new'
    controls[0]['parent'] = APP + ':id/secondary'
    import_file(d, 'valid', json.dumps(profile))
    assert d.visible('Awaiting test')
    assert d.visible('Verified revision 1')
    d.choose('Resume setup')
    d.save(first+3, 'changed+reorder', label='D')
    d.back()
    assert d.visible('Verified revision 2')
    d.choose('Restore revision 1')
    d.save(first+4, label='E')
    d.back()
    assert d.visible('Verified revision 1')
    d.back()


def complete(d, first):
    before = d.files()
    d.choose('Remove integration')
    d.choose('Remove', scroll=0)
    time.sleep(.55)
    assert not d.visible(TITLE)
    d.show(first+5)
    time.sleep(.55)
    assert not d.overlay() and before == d.files()
    for n in range(first, first+5):
        proof(d, n)
    builtin(d, 'builtin-after')
    after = identity(d)
    record(d, 'after', after)
    assert json.loads((d.directory / 'before.json').read_text()) == after
    print('PASS unchanged APK, inactive source, all five files verified', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('serial')
    parser.add_argument('--run', default='same-build')
    parser.add_argument('--first', type=int, required=True)
    options = parser.parse_args()
    device = Gallery(options.serial, options.run)
    assert options.first > 0 and options.first < 59970
    begin(device, options.first)
    revisions(device, options.first)
    complete(device, options.first)
