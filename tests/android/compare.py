"""Compare release and integrated click-to-link messages from the same fixture.

Inputs must use logcat's epoch format. The first tap is shown separately.
Each tap must yield exactly one fresh link, with no wrong fixture action.
"""
import argparse
import csv
from decimal import Decimal
import math
from pathlib import Path
import re
import statistics


def samples(path, marker):
    taps = []
    for row in path.read_text(encoding='utf-8-sig').splitlines():
        if not row.strip():
            continue
        if 'WRONG' in row or 'FATAL EXCEPTION' in row:
            raise ValueError(f'Unexpected action or crash in {path.name}')
        if 'Overlay tapped; source=com.zhiliaoapp.musically' in row:
            taps.append([])
        elif marker not in row or not taps:
            continue
        stamp = re.match(r'\s*(\d+\.\d+)\s', row)
        if not stamp:
            raise ValueError('Use logcat -v epoch')
        taps[-1].append(Decimal(stamp[1]))
    if not taps or any(len(event) != 2 for event in taps):
        raise ValueError(f'Expected one link per tap in {path.name}, got {[len(t)-1 for t in taps]}')
    times = [int((end-start)*1000) for start, end in taps]
    if min(times) < 0:
        raise ValueError('Non-monotonic log clock')
    return times


def describe(name, delays):
    p95 = sorted(delays)[math.ceil(len(delays)*.95)-1]
    print(name, 'n', len(delays), 'median', statistics.median(delays), 'p95', p95, 'ms')


def main():
    args = argparse.ArgumentParser()
    args.add_argument('baseline', type=Path)
    args.add_argument('candidate', type=Path)
    args.add_argument('output', type=Path)
    opt = args.parse_args()
    baseline = samples(opt.baseline, 'Fresh post link copied at')
    candidate = samples(opt.candidate, 'Fresh post link copied at')
    validated = samples(opt.candidate, 'Acquired screen=TIKTOK_POST ')
    if len(baseline) != 8 or len(candidate) != len(baseline) or len(validated) != len(baseline):
        raise ValueError('Expected eight observations from each build')
    with opt.output.open('w', encoding='utf8', newline='') as stream:
        table = csv.writer(stream, lineterminator='\n')
        table.writerow(['trial', 'release_ms', 'candidate_ms', 'candidate_confirmed_ms'])
        for idx, (before, after, confirmed) in enumerate(zip(baseline, candidate, validated), 1):
            table.writerow([idx, before, after, confirmed])
    for name, group in [('release', baseline), ('candidate', candidate), ('confirmed', validated)]:
        print(name, 'first', group[0], 'ms')
        describe(name, group)
        describe(name+' subsequent', group[1:])


if __name__ == '__main__':
    main()
