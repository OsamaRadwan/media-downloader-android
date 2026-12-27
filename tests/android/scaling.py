"""Benchmark the unchanged APK on an isolated emulator with RegistryBench installed."""
import argparse
import json
import re
import time

from gallery import Gallery, APP
from device import PKG

SERVICE = PKG + '/' + PKG + '.OverlayAccessibilityService'
PROBE = 'com.codex.registrybench/com.codex.mediadownloader.ScaleProbe'


def cpu(d, pid):
    fields = d.shell('cat', '/proc/' + pid + '/stat').split()
    return int(fields[13])+int(fields[14])


def memory(d):
    info = d.shell('dumpsys', 'meminfo', PKG)
    return int(re.search(r'TOTAL(?: PSS)?:\s+(\d+)', info)[1])


def instrument(d, number):
    # Instrumentation replaces the target process. On API 29 the framework can
    # leave the old service in "binding" state. Disconnect this emulator's test
    # service only, and restore the previous grant as soon as instrumentation exits.
    setting = 'enabled_accessibility_services'
    old = d.shell('settings', 'get', 'secure', setting).strip()
    # Android writes this one component in either long or relative form.
    # Never overwrite a different grant or a list of other services.
    if old not in (SERVICE, PKG + '/.OverlayAccessibilityService'):
        raise AssertionError('Dedicated emulator with only the downloader service required')
    try:
        d.shell('am', 'force-stop', PKG)
        time.sleep(.6)
        if d.shell('settings', 'get', 'secure', setting).strip() == old:
            d.shell('settings', 'delete', 'secure', setting)
            time.sleep(.6)
        report = d.shell('am', 'instrument', '-w', '-e', 'active', APP, '-e', 'count', str(number),
                         PROBE, timeout=75)
        if 'unrelatedReads=0' not in report:
            raise AssertionError(report[:640])
        result = re.search(r'result=(.+)', report)[1].strip()
        print(result, flush=True)
        start = d.shell('am', 'start', '-W', '-n', PKG + '/.MainActivity', '--activity-clear-top')
    finally:
        d.shell('settings', 'put', 'secure', setting, old)
        d.shell('settings', 'put', 'secure', 'accessibility_enabled', '1')
    time.sleep(.9)
    assert 'LaunchState: COLD' in start, start
    return {'registry': result, 'profiles': number, 'startMs': int(re.search(r'TotalTime: (\d+)', start)[1])}


def measure(d, number, first, samples):
    stats = instrument(d, number)
    d.show(first)
    d.wait_overlay(8)
    time.sleep(1.5)
    pid = d.shell('pidof', PKG).strip()
    hz = int(d.shell('getconf', 'CLK_TCK').strip())
    prior = d.mark_log()
    stats['pssBeforeKiB'] = memory(d)
    t0 = time.monotonic()
    zero = cpu(d, pid)
    time.sleep(8)
    idle = cpu(d, pid)
    duration = time.monotonic() - t0
    stats['idleWall'] = round(duration, 2)
    stats['idleCPUms'] = (idle - zero)*1000/hz
    stats['idleTargets'] = d.log('Prism', since=prior).count('Target source=')
    assert stats['idleTargets'] == 0
    start = time.monotonic()
    before = cpu(d, pid)
    stats['errors'] = []
    for i in range(samples):
        label = 'scale-%03d-%02d' % (number, i)
        try:
            log = d.save(first+i, 'normal', label, arrived=i == 0)
            assert 'reads=0' in log, 'Extra reads at press after recognition'
        except Exception as error:
            stats['errors'].append(label)
            print(label, str(error)[:360], flush=True)
    after = cpu(d, pid)
    stats['captureWall'] = round(time.monotonic() - start, 2)
    stats['captureCPUms'] = (after-before)*1000/hz
    stats['pssAfterKiB'] = memory(d)
    assert pid == d.shell('pidof', PKG).strip(), 'Unexpected app restart'
    print(stats, flush=True)
    (d.directory / ('scale-%03d.json' % number)).write_text(json.dumps(stats, indent=2), encoding='utf8')
    return stats['errors']


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('serial')
    parser.add_argument('--run', default='scale')
    parser.add_argument('--first', type=int, default=1000)
    parser.add_argument('--samples', type=int, default=11)
    parser.add_argument('--proof', action='store_true',
                        help='Check the installed APK, gallery isolation and all saved files again at the end')
    args = parser.parse_args()
    if args.proof and (not __debug__ or not 2 <= args.samples <= 100 or not 0 < args.first < 59500):
        parser.error('Proof needs assertions enabled, 2–100 samples and an unused gallery range')
    device = Gallery(args.serial, args.run)
    if args.proof:
        from automatic_profiles import checked, independent, config, record, identity
        assert 'Active default network: none' in device.shell('dumpsys', 'connectivity')
        assert not (device.directory / 'results.jsonl').exists(), 'Use an empty run directory'
        independent()
        record(device, 'before', identity(device))
        record(device, 'device', config(device))
    failed = []
    try:
        for index, number in enumerate([0, 10, 100]):
            failed.extend(measure(device, number, args.first + index*100, args.samples))
    finally:
        instrument(device, 0)
    if failed:
        raise SystemExit('Failed scaling cases: ' + ', '.join(failed))
    if args.proof:
        checked(device)
