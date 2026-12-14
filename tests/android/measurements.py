"""Per-request timing, including validation, fallbacks, failures and cold lookups."""
import argparse
import csv
from collections import Counter
import math
from pathlib import Path
import re
import statistics

from device import ROOT


def fields(line):
    return dict(re.findall(r'(\w+)=([^ \r\n]+)', line))


def events(log, message):
    return [fields(line) for line in log.splitlines() if (': ' + message + ' ') in line]


def ms(event, field):
    return round(int(event[field]) / (1000 if field.endswith('Us') else 1), 3) if field in event else None


def record(path):
    log = path.read_text(encoding='utf8')
    def first(msg):
        return next(iter(events(log, msg)), {})
    targets = events(log, 'Target')
    transitions = events(log, 'Transition')
    # A failed first lookup can legitimately lead to a reveal and a successful
    # second lookup. Attribute the method to the real dispatch and retain every
    # attempt, including its local cost, in the companion controls file.
    def attempt(group):
        return next((t for t in group if t.get('result') == 'dispatched'), group[-1] if group else {})
    def spent(group, field='localUs'):
        samples = [int(t[field]) for t in group if field in t]
        return round(sum(samples) / 1000, 3) if samples else None
    sources = [x for x in targets if x.get('role') in ['SHARE', 'MORE']]
    copies = [x for x in targets if x.get('role') == 'COPY']
    source, copy = attempt(sources), attempt(copies)
    total = first('Capture')
    registry = first('Registry')
    row = dict(case=path.stem, screen=total.get('screen'), result=total.get('result', 'no_result'),
               cold=source.get('cold', 'unknown'), attempted=source.get('attempted'),
               method=source.get('method', 'NONE'), probes=source.get('probes'),
               discovery=source.get('discovery'), mediaDiscovery=registry.get('mediaDiscovery'),
               mediaVisits=registry.get('mediaVisits'), profileReads=registry.get('reads'),
               fallback=source.get('fallback'), reason=source.get('reason'),
               feedback=ms(first('Feedback'), 'frameUs'), profile=ms(registry, 'profileUs'),
               select=ms(registry, 'selectUs'), layout=ms(source, 'frameUs'),
               calibration=ms(source, 'calibrationUs'), lookup=ms(source, 'lookupUs'),
               validation=ms(source, 'validationUs'), local=ms(source, 'localUs'),
               sourceAttempts=len(sources), sourceCostAll=spent(sources),
               firstCold=sources[0].get('cold') if sources else None,
               sourceActionsAll=spent(sources, 'actionUs'),
               dispatchAll=spent(targets, 'actionUs'),
               transitions=len(transitions),
               transitionWaitAll=sum(int(t['waitMs']) for t in transitions if 'waitMs' in t)
               if transitions else None,
               controlCostAll=spent(targets), validationAll=spent(targets, 'validationUs'),
               copyCostAll=spent(copies), dispatch=ms(source, 'actionUs'),
               menu=ms(first('Transition'), 'waitMs'),
               copyLocal=ms(copy, 'localUs'), copyDispatch=ms(copy, 'actionUs'),
               acquired=ms(first('Acquired'), 'elapsedMs'), queue=ms(first('Accepted'), 'queueMs'),
               total=ms(total, 'elapsedMs'), transfer=ms(first('Transfer'), 'elapsedMs'),
               targets=len(targets), captures=len(events(log, 'Capture')),
               accepts=len(events(log, 'Accepted')), wrong=log.count('WRONG'))
    return row


def controls(path):
    """Also retain individual attempts, including failed dispatch and recovery."""
    log = path.read_text(encoding='utf8')
    result = next(iter(events(log, 'Capture')), {}).get('result', 'no_result')
    for index, target in enumerate(events(log, 'Target')):
        row = {'case': path.stem, 'step': index, 'outcome': result}
        for key in ('screen', 'role', 'cold', 'attempted', 'method', 'probes', 'inspected',
                    'discovery', 'fallback', 'reason', 'result', 'variant'):
            row[key] = target.get(key)
        for key in ('frame', 'calibration', 'lookup', 'validation', 'local', 'action'):
            row[key] = ms(target, key + 'Us')
        yield row


def summary(rows, key):
    observations = sorted(r[key] for r in rows if r[key] is not None)
    if not observations:
        return '-'
    return f'{len(observations)}:{statistics.median(observations):.2f}/{observations[math.ceil(.95*len(observations))-1]:.2f}'


def describe(rows, label):
    if not rows:
        return
    print(label, len(rows), 'results', dict(Counter(r['result'] for r in rows)))
    for name in ['feedback', 'profile', 'select', 'layout', 'calibration', 'lookup', 'validation', 'local',
                 'sourceCostAll', 'dispatch', 'menu', 'copyLocal', 'copyDispatch', 'acquired', 'queue', 'transfer', 'total',
                 'controlCostAll', 'dispatchAll', 'transitionWaitAll']:
        print(name + '=' + summary(rows, name), end=' ')
    print()


if __name__ == '__main__':
    command = argparse.ArgumentParser()
    command.add_argument('directories', nargs='+')
    command.add_argument('--output', default='timing.csv')
    command.add_argument('--pattern', action='append', help='Log name pattern, repeat for other extensions')
    args = command.parse_args()
    rows = []
    steps = []
    for directory in args.directories:
        samples = {p for pattern in (args.pattern or ['*.log'])
                   for p in (ROOT / 'build' / directory).glob(pattern) if p.is_file()}
        if not samples:
            command.error('No input logs in ' + directory)
        for sample in sorted(samples):
            row = record(sample)
            if row['captures'] > 1:
                command.error('Split multi-request logs before analysis: ' + str(sample))
            row['run'] = directory
            rows.append(row)
            steps.extend(dict(r, run=directory) for r in controls(sample))
    if steps:
        target = (ROOT / 'build' / args.output).with_suffix('.controls.csv')
        with target.open('w', newline='', encoding='utf8') as out:
            w = csv.DictWriter(out, fieldnames=list(steps[0]))
            w.writeheader()
            w.writerows(steps)
    with (ROOT / 'build' / args.output).open('w', newline='', encoding='utf8') as out:
        w = csv.DictWriter(out, fieldnames=list(rows[0]))
        w.writeheader()
        w.writerows(rows)
    print('Timers in ms. Each entry is n:median/p95 using nearest rank.')
    print('Wrong clicks', sum(r['wrong'] for r in rows), 'multiple jobs', sum(r['accepts'] > 1 for r in rows))
    describe(rows, 'all')
    for temp in ['true', 'false', 'unknown']:
        subset = [r for r in rows if r['cold'] == temp]
        describe(subset, 'cold=' + temp)
        for method in ['STATIC', 'ANCHORED', 'DYNAMIC', 'NONE']:
            describe([r for r in subset if r['method'] == method], 'cold=' + temp + ' ' + method)
    describe([r for r in rows if r['fallback'] == 'true'], 'fallback')
    describe([r for r in rows if r['result'] != 'accepted'], 'failures and duplicates')
