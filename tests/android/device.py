"""SDK-only UI driver for the isolated CR-013 Android fixtures."""
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
PKG = 'com.codex.mediadownloader'
SDK = Path(os.environ.get('ANDROID_SDK_ROOT', 'D:/Random/AndroidSdk'))


class Device:
    def __init__(self, serial):
        if not re.fullmatch(r'emulator-\d+', serial):
            raise ValueError('Fixture runner requires an isolated Android emulator')
        self.serial = serial
        self.prefix = [str(SDK / 'platform-tools' / 'adb.exe'), '-s', serial]
        if self.shell('getprop', 'ro.kernel.qemu').strip() != '1':
            raise ValueError('Expected an emulator')

    def adb(self, *args, timeout=20):
        return subprocess.run(self.prefix + list(map(str, args)), capture_output=True,
                              timeout=timeout, check=True).stdout.decode('utf-8', 'replace')

    def shell(self, *args, **kwargs):
        return self.adb('shell', *args, **kwargs)

    def start(self, component, *extra):
        result = self.shell('am', 'start', '-W', '-n', component, *extra)
        if 'Error' in result or 'Exception' in result:
            raise RuntimeError(result)

    def tap(self, position):
        self.shell('input', 'tap', *position)

    def swipe(self, start, end, duration=320):
        self.shell('input', 'swipe', *start, *end, duration)

    def wait_clipboard_clear(self):
        # A system preview from another case can cover a lower action. Only
        # wait in the fixture harness. Do not dismiss or tap any system UI.
        for _ in range(16):
            if 'ClipboardOverlay' not in self.shell('dumpsys', 'window', 'windows'):
                return
            time.sleep(.4)
        raise AssertionError('Clipboard overlay is still present')

    def overlay(self):
        # AccessibilityWindowInfo can retain pre-rotation bounds for a floating
        # overlay. Prefer WindowManager's live frame and validate its owner.
        report = self.shell('dumpsys', 'window', 'windows')
        for section in re.split(r'Window #\d+ ', report):
            if ' ' + PKG + '}' not in section[:180]:
                continue
            found = re.search(r'(?:mFrame| frame)=\[(-?\d+),(-?\d+)\]\[(\d+),(\d+)\]', section)
            if found:
                x, y, r, b = map(int, found.groups())
                if b - y == r - x and 36 <= r - x <= 360:
                    return (x + r) // 2, (y + b) // 2
        report = self.shell('dumpsys', 'accessibility')
        for line in report.splitlines():
            if 'AccessibilityWindowInfo[' not in line:
                continue
            if 'TYPE_SYSTEM' not in line and PKG not in line:
                continue
            found = re.search(r'bounds=Rect\((-?\d+), (-?\d+) - (\d+), (\d+)\)', line)
            if found:
                x, y, r, b = map(int, found.groups())
                if 36 <= r - x <= 360 and b - y == r - x:
                    return (x + r) // 2, (y + b) // 2
        return None

    def wait_overlay(self, timeout=5):
        end = time.monotonic() + timeout
        while time.monotonic() < end:
            result = self.overlay()
            if result:
                return result
            time.sleep(.22)
        raise AssertionError('Missing overlay on ' + self.serial)

    def mark_log(self):
        # Anchor the capture on the emulator clock before the tap. Reading
        # the entire ring buffer on every poll can dominate the measurement.
        anchor = self.shell('date', '+%s.%N').strip()
        if not re.fullmatch(r'[0-9]{10,}\.[0-9]{1,9}', anchor):
            raise RuntimeError('Emulator did not provide a log timestamp')
        return anchor

    def log(self, *tags, since=None):
        args = ('-T', since) if since else ()
        return self.adb('logcat', '-d', *args, '-v', 'brief', '-s', 'MediaDownloader:I',
                        'AndroidRuntime:E', *[t + ':I' for t in tags])

    def capture(self, *tags, timeout=13, position=None, double=False):
        point = position or self.wait_overlay()
        before = self.mark_log()
        self.tap(point)
        if double:
            self.tap(point)
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            time.sleep(.25)
            data = self.log(*tags, since=before)
            if 'FATAL EXCEPTION' in data:
                raise RuntimeError(data[-2000:])
            if 'Capture source=' in data:
                return data
        raise AssertionError('No capture result ' + data[-1000:])

    def nodes(self):
        out = self.adb('exec-out', 'uiautomator', 'dump', '/dev/tty')
        start, end = out.find('<?xml'), out.find('</hierarchy>')
        if start < 0 or end < 0:
            return []
        return [n.attrib for n in ET.fromstring(out[start:end+12]).iter('node')]

    @staticmethod
    def center(node):
        x, y, r, b = map(int, re.findall(r'-?\d+', node['bounds']))
        return (x + r) // 2, (y + b) // 2

    def click(self, label, scroll=0, field=None):
        for attempt in range(scroll+1):
            nodes = self.nodes()
            choices = [n for n in nodes if (n.get(field) == label if field else
                       label in (n.get('text'), n.get('content-desc')))]
            if len(choices) == 1:
                self.tap(self.center(choices[0]))
                return
            if len(choices) > 1:
                raise AssertionError('Ambiguous UI label ' + label)
            if attempt < scroll:
                x, y = self.center(nodes[0])
                self.swipe((x, y * 3 // 2), (x, y // 2))
        raise AssertionError('Missing ' + label + ' in ' + repr([n.get('text') for n in nodes if n.get('text')]))
