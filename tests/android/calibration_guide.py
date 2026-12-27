"""Verify the opt-in calibration guide on an isolated Android emulator.

Start with a fresh install or replay the guide from Detection. This runner never
grants permissions, initiates a scan or installs/removes apps. Use English labels.
"""
import argparse
import time

from device import Device, PKG


class Guide(Device):
    def require_window(self, activity):
        windows = self.shell('dumpsys', 'window')
        focused = next((line for line in windows.splitlines() if 'mCurrentFocus=' in line), '')
        if PKG not in focused or activity not in focused:
            raise AssertionError('Expected Media Downloader ' + activity)

    def page(self, step, *labels):
        self.require_window('CalibrationIntroActivity')
        nodes = [n for n in self.nodes() if n['package'] == PKG]
        for label in ('Step ' + str(step) + ' of 3', 'Later', *labels):
            self.unique(nodes, label)
        return nodes

    def unique(self, nodes, label):
        buttons = [n for n in nodes if n['text'].casefold() == label.casefold()]
        if len(buttons) != 1:
            raise AssertionError('Expected one visible ' + label)
        return buttons[0]

    def press(self, nodes, label):
        control = self.unique(nodes, label)
        if control['enabled'] != 'true' or control['clickable'] != 'true':
            raise AssertionError('Inactive ' + label)
        self.require_window('CalibrationIntroActivity')
        self.tap(self.center(control))
        time.sleep(.6)


def verify(d, count, enabled, fresh):
    d.press(d.page(1, 'Save with one tap'), 'Next')
    d.press(d.page(2, 'How setup works'), 'Back')
    d.press(d.page(1), 'Next')
    d.press(d.page(2), 'Next')
    if not count:
        d.press(d.page(3, 'No apps to check yet'), 'Done')
    else:
        expected = str(count) + (' app' if count == 1 else ' apps') + ' to check'
        if enabled:
            d.page(3, 'Ready to calibrate', 'Start calibration', expected)
        else:
            last = d.page(3, 'Allow access', expected)
            d.press(last, 'Review access')
            dialog = [n for n in d.nodes() if n['package'] == PKG]
            d.unique(dialog, 'Open settings')
            d.press(dialog, 'Cancel')
            d.page(3, 'Review access', expected)
        d.shell('input', 'keyevent', 'BACK')
        time.sleep(.6)
        d.press(d.page(2), 'Later')
    d.require_window('MainActivity' if fresh else 'ControlScanActivity')
    print('PASS guide, expected app count', count, 'access enabled', enabled)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('emulator')
    parser.add_argument('--apps', type=int, required=True, help='Installed, enabled download sources')
    parser.add_argument('--fresh', action='store_true', help='Start from a clean launcher entry')
    parser.add_argument('--enabled', action='store_true', help='Expect Accessibility already enabled')
    args = parser.parse_args()
    d = Guide(args.emulator)
    if args.fresh:
        d.start(PKG + '/.MainActivity', '-a', 'android.intent.action.MAIN',
                '-c', 'android.intent.category.LAUNCHER')
        time.sleep(.7)
    verify(d, args.apps, args.enabled, args.fresh)
