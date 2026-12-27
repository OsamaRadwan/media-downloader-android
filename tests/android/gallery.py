"""UI journey and file oracle for the standalone offline gallery. See the CR-013 report."""
import hashlib
import io
import json
import os
import re
import subprocess
import sys
import time
import uuid

from device import Device, ROOT, PKG

sys.path.insert(0, str(ROOT / 'build' / 'fixture-tools'))
from PIL import Image

APP = os.environ.get('MD_FIXTURE_PACKAGE', 'org.example.prismgallery')
TITLE = os.environ.get('MD_FIXTURE_LABEL', 'Prism Gallery')
assert re.fullmatch(r'[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+', APP)
COMPONENT = APP + '/.MainActivity'


def name(item, story=False, app=APP):
    raw = ('content://' + app + '.images/images/' + str(item)).encode()
    key = uuid.UUID(bytes=hashlib.md5(raw).digest(), version=3).hex
    return app + ('_StoryID_img' if story else '_PostID_img') + key + '_photo_001-of-001.png'


def proof(device, item, file=None):
    # Expected item comes from test input, never the URL or downloader log.
    path = '/sdcard/Download/' + (file or name(item))
    data = subprocess.run(device.prefix + ['exec-out', 'cat', path],
                          timeout=15, capture_output=True, check=True).stdout
    with Image.open(io.BytesIO(data)) as im:
        assert im.format == 'PNG' and im.size == (640 + item % 149, 704 + item % 109), im.size
        im.load()
        pixels = im.convert('RGB')
        color = ((item * 0x438a1d + 0x24547b) & 0xffffff).to_bytes(3, 'big')
        assert pixels.getpixel((4, 4)) == tuple(color), 'Wrong background for item ' + str(item)
        assert pixels.getpixel((im.width // 2, im.height // 2)) == tuple(255 - v for v in color), item
        assert b'content://' not in data and b'http' not in data[:128], 'Unexpected metadata'
        return dict(item=item, name=path.split('/')[-1], bytes=len(data),
                    width=im.width, height=im.height, sha256=hashlib.sha256(data).hexdigest())


class Gallery(Device):
    def __init__(self, serial, run):
        super().__init__(serial)
        assert re.fullmatch(r'[a-zA-Z0-9_-]+', run)
        self.directory = ROOT / 'build' / run
        self.directory.mkdir(parents=True, exist_ok=True)
        self.jobs = set()
        packages = self.shell('pm', 'list', 'packages', '-U', PKG)
        self.uid, = re.findall(r'^package:' + re.escape(PKG) + r'\s+uid:(\d+)\s*$', packages, re.M)

    def show(self, item, mode='normal'):
        self.start(COMPONENT, '--ei', 'item', str(item), '--es', 'mode', mode)
        time.sleep(.38)

    def files(self):
        return {line.strip().replace('\\ ', ' ') for line in self.adb('exec-out', 'ls', '-1', '/sdcard/Download').splitlines()
                if line.startswith((APP + '_PostID_', APP + '_StoryID_'))}

    def save(self, item, mode='normal', label=None, arrived=False, expected='accepted', double=False,
             check=True, restore=False, reuse_job=None, observe_after=0):
        if not arrived:
            self.show(item, mode)
        before = self.files()
        filename = name(item, 'story' in mode.split('+'))
        if expected == 'accepted' and not restore:
            assert filename not in before, 'Select a fresh item ' + str(item)
        point = self.wait_overlay()
        prior = self.mark_log()
        self.tap(point)
        if double:
            self.tap(point)
        stop = time.monotonic() + 15
        if observe_after:
            time.sleep(observe_after)
        while True:
            time.sleep(.20)
            log = self.log('Prism', since=prior)
            if 'FATAL EXCEPTION' in log or 'WRONG' in log:
                raise AssertionError(log[-1200:])
            outcome = re.search('Capture source=' + re.escape(APP) + r' screen=\S+ result=(\S+)', log)
            if outcome and (outcome[1] != 'accepted' or not check or (
                    'Saved album photo' in log and 'Transfer job=' in log)):
                break
            if time.monotonic() >= stop:
                break
        label = label or f'item-{item}-{mode}'
        (self.directory / (label + '.log')).write_text(log, encoding='utf8')
        assert outcome and outcome[1] in expected.split('|'), (label, log[-900:])
        assert log.count('Capture source=') == 1, 'Unexpected secondary capture'
        jobs = re.findall(r'Accepted job=(\d+)', log)
        result = {'label': label, 'result': outcome[1]}
        if outcome[1] == 'accepted':
            assert log.count('Acquired screen=') == 1 and len(jobs) == 1
            if reuse_job is None:
                assert jobs[0] not in self.jobs, 'Unexpected job reuse'
            else:
                assert jobs[0] == str(reuse_job) and jobs[0] in self.jobs, 'Retry changed job'
            result['job'] = int(jobs[0])
            self.jobs.add(jobs[0])
            assert log.count('share item=') == 1 and 'share item=' + str(item) in log
            if check:
                # SystemUI and keyboards may open a clipboard item for preview.
                # Query the calling UID in the independent provider to count only
                # reads made by the downloader (older probes ran on Android 10).
                readers = re.findall(r'open item=(\d+) uid=(\d+)', log)
                if readers:
                    assert [n for n, uid in readers if uid == self.uid] == [str(item)], readers
                else:
                    assert log.count('open item=') == 1, 'Unexpected transfer count'
                assert log.count('Transfer job=') == 1 and 'state=complete' in log
                created = self.files() - before
                if restore and len(created) == 1:
                    actual = next(iter(created))
                    stem, dot, ext = filename.rpartition('.')
                    assert actual == filename or re.fullmatch(
                        re.escape(stem) + r' \([1-9]\d*\)\.' + ext, actual), 'Unexpected restored name'
                    filename = actual
                assert created == {filename}, 'Unexpected new files'
                result.update(proof(self, item, filename))
        else:
            assert not jobs and self.files() == before, log[-600:]
            if outcome[1] not in ['saved', 'active']:
                assert 'Acquired screen=' not in log, log[-600:]
        if mode in ('competing', 'ambiguous', 'replace', 'missing', 'dialog'):
            assert 'share item=' not in log, 'Speculative tap'
        print(label, result['result'], result.get('job', ''), result.get('sha256', '')[:12], flush=True)
        with (self.directory / 'results.jsonl').open('a', encoding='utf8') as stream:
            print(json.dumps(result), file=stream)
        time.sleep(.38)
        return log

    def back(self):
        self.shell('input', 'keyevent', 'BACK')
        time.sleep(.38)

    def choose(self, value, scroll=3, contains=False, column=None):
        for attempt in range(scroll+1):
            nodes = self.nodes()
            if not nodes:
                time.sleep(.3)
                continue
            def match(n):
                for field in ([column] if column else ['text', 'content-desc']):
                    text = n.get(field, '').casefold()
                    if (value.casefold() in text if contains else text == value.casefold()):
                        return True
                return False
            choices = [n for n in nodes if match(n)]
            if len(choices) > 1:
                buttons = [n for n in choices if n['clickable'] == 'true']
                if len(buttons) == 1:
                    choices = buttons
            if len(choices) == 1:
                x, y, right, bottom = map(int, re.findall(r'-?\d+', choices[0]['bounds']))
                if bottom - y > 12:
                    self.tap(((x+right)//2, (y+bottom)//2))
                    time.sleep(.40)
                    return
            assert len(choices) < 2, 'Ambiguous ' + value
            if attempt < scroll:
                x, y = self.center(nodes[0])
                self.swipe((x, int(y*1.55)), (x, int(y*.67)))
                time.sleep(.32)
        raise AssertionError('Missing ' + value + ' in ' +
                             repr([n['text'] for n in nodes if n['text']])[:530])

    def visible(self, value):
        return any(value.casefold() in n['text'].casefold() for n in self.nodes())

    def applications(self):
        self.start(PKG + '/.MainActivity', '--activity-clear-top')
        time.sleep(.5)
        # A refreshing Downloads list can keep UIAutomator from becoming idle.
        # On portrait English fixtures use MainActivity's 60 dp tab strip below
        # the live status bar (including the display cutout). Other configurations
        # must expose the tab itself. This does not select any source control.
        cfg = self.shell('am', 'get-config')
        frames = self.shell('dumpsys', 'window', 'displays')
        top = (re.search(r'type=statusBars frame=\[0,0\]\[\d+,(\d+)\] visible=true', frames)
               or re.search(r'mStable=\[0,(\d+)\]', frames))
        if top and '-port-' in cfg and '-ldltr-' in cfg:
            size = re.findall(r'(\d+)x(\d+)', self.shell('wm', 'size'))[-1]
            dpi = int(re.findall(r'(\d+)', self.shell('wm', 'density'))[-1])
            self.tap((int(size[0]) * 3 // 4, int(top[1]) + round(dpi * 30 / 160)))
        else:
            self.choose('Settings', scroll=0, column='text')
        time.sleep(.37)
        self.choose('Applications', column='content-desc')
        time.sleep(.33)

    def details(self):
        self.applications()
        self.select_integration(TITLE)

    def select_integration(self, title):
        # The Add/Import header stays fixed. A full-window fling on small
        # displays can jump from the first page to the last, skipping a row.
        for _ in range(32):
            nodes = [n for n in self.nodes() if n['package'] == PKG]
            assert nodes, 'Missing Applications window'
            if any(n['text'] == title and self._row_visible(n) for n in nodes):
                self.choose(title, scroll=0, column='text')
                return
            self._next_page(nodes)
        raise AssertionError('Missing integration ' + title)

    @staticmethod
    def _row_visible(node):
        _, top, _, bottom = map(int, re.findall(r'-?\d+', node['bounds']))
        return bottom - top > 12

    def _next_page(self, nodes):
        x, y = self.center(nodes[0])
        self.swipe((x, int(y * 1.5)), (x, int(y * 1.05)), 640)
        time.sleep(.45)

    def select_screen(self, label='Single item'):
        self.choose(label + '\n', contains=True)

    def register(self):
        self.applications()
        self.choose('Add application')
        self.choose(APP, 16)
        assert self.visible('Minimal profile') and self.visible('Needs observation')
        self.choose('Open app')
        self.wait_overlay()
