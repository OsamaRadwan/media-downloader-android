"""Summarize automatic_profiles.py output without publishing screen content or raw logs."""
import argparse
from collections import Counter
import hashlib
import json
import math
import re
from statistics import median

from gallery import name as expected_name
from measurements import ROOT, record, controls, events, verify_narrow_share


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def stats(values):
    v = sorted(float(n) for n in values if n is not None)
    if v:
        return [len(v), round(median(v), 3), v[math.ceil(len(v)*.95)-1]]
    return []


def timing(rows, steps):
    def times(data, keys):
        return {key: stats(row[key] for row in data) for key in keys}
    table = {'outcomes': Counter(row['result'] for row in rows),
             'requests': times(rows, ('feedback', 'profile', 'select', 'mediaVisits', 'indexedMedia', 'markerNodes', 'markerQueries',
                 'sourceCostAll', 'copyCostAll', 'validationAll', 'controlCostAll',
                 'menuVisits', 'menuControls', 'menuDetection', 'destinationRechecks', 'dispatchAll', 'transitionWaitAll',
                 'acquired', 'queue', 'transfer', 'total')),
             'compactFeedOwnerRechecks': sum(r['ownerRechecks'] for r in rows),
             'steps': {}}
    for role, method in sorted({(s['role'], s['method']) for s in steps}):
        group = [s for s in steps if s['role'] == role and s['method'] == method]
        table['steps'][role + '/' + method] = {
            'results': Counter(s['result'] for s in group),
            'fallbacks': Counter(s['reason'] for s in group if s['fallback'] == 'true'),
            'cold': sum(s['cold'] == 'true' for s in group),
            'totalWalks': sum(int(s['walks']) for s in group),
            'discovery': sum(s['discovery'] == 'true' for s in group),
            'above100ms': sum(s['local'] > 100 for s in group),
            **times(group, ('probes', 'visited', 'controls', 'lookup', 'validation', 'local', 'action'))}
    return table


def verify(folder, apk):
    def data(key):
        return json.loads((folder / (key + '.json')).read_bytes())

    before = data('before')
    assert before == data('after') and before['sha256'] == apk, 'Changed APK or incomplete proof'
    items = [json.loads(l) for l in (folder / 'results.jsonl').read_text(encoding='utf8').splitlines()]
    assert len({r['label'] for r in items}) == len(items) >= 5
    assert {r['label'] for r in items} == {p.stem for p in folder.glob('*.log')}, 'Uncounted capture'
    rows, steps, evidence = [], [], []
    packages = set()
    processes = []
    jobs, hashes, ids = set(), set(), set()
    for item in items:
        label = item['label']
        assert re.fullmatch(r'[\w+\-]+', label)
        p = folder / (label + '.log')
        log = p.read_text(encoding='utf8')
        row = record(p)
        row['ownerRechecks'] = verify_narrow_share(log, label)
        assert row['captures'] == 1 and row['wrong'] == 0 and row['result'] == item['result'], label
        assert log.count('share item=') <= 1 and log.count('copy item=') <= 1, label
        source = events(log, 'Capture')[0]['source']
        packages.add(source)
        processes.append(re.search(r'MediaDownloader\(\s*(\d+)\): Capture source=', log)[1])
        rows.append(row)
        attempts = list(controls(p))
        steps.extend(attempts)
        row_evidence = [label, row['screen'], row['revision'], row['result'], row['total'],
                        [s['role'] + '/' + s['method'] for s in attempts if s['result'] == 'dispatched']]
        if item['result'] == 'accepted':
            job, n = item['job'], item['item']
            assert job not in jobs and item['sha256'] not in hashes and n not in ids
            # Test inputs are independent of the workflow name, copied payload, and saved name.
            case = re.fullmatch(r'item-(\d+)-([\w+]+)', label)
            if case:
                assert n == int(case[1]), label
            story = bool(case and 'story' in case[2].split('+'))
            assert item['name'] == expected_name(n, story, source), label
            # System clipboard preview readers can open the grant too. The device driver
            # additionally checks the downloader's own UID exactly once at capture time.
            readers = re.findall(r'open item=(\d+) uid=(\d+)', log)
            assert readers and {k for k, _ in readers} == {str(n)}, label
            assert 1 in Counter(readers).values(), label
            assert row['accepts'] == 1 and events(log, 'Accepted')[0]['job'] == str(job)
            transfer, = events(log, 'Transfer')
            assert transfer['job'] == str(job) and transfer['state'] == 'complete'
            assert int(transfer['bytes']) == item['bytes']
            assert re.findall(r'copy item=(\d+)', log) == re.findall(r'share item=(\d+)', log) == [str(n)]
            assert item['width'] == 640 + n % 149 and item['height'] == 704 + n % 109
            assert re.fullmatch('[a-f0-9]{64}', item['sha256'])
            jobs.add(job)
            hashes.add(item['sha256'])
            ids.add(n)
            row_evidence += [n, job, item['width'], item['height'], item['bytes'], item['sha256']]
        else:
            assert row['accepts'] == 0 and not events(log, 'Transfer')
        evidence.append(row_evidence)
    assert len(jobs) >= 5
    package, = packages
    assert re.fullmatch(r'[\w.]+', package), 'Unexpected lab source'
    result = dict(package=package, identity=before, device=data('device'), jobs=len(jobs), captures=len(items),
                  bytes=sum(i.get('bytes', 0) for i in items), outcomes=Counter(r['result'] for r in rows))
    result['documents'] = {p.stem: digest(p) for p in sorted(folder.glob('*.json'))
                           if p.stem not in ['before', 'after', 'device', 'observed-after', 'initial-applications', 'summary']}
    if (folder / 'observed-after.json').exists():
        # Retain a configuration transition separately from the stable matrix.
        result['deviceAfter'] = data('observed-after')
    if (folder / 'initial-applications.json').exists():
        result['inventorySHA256'] = digest(folder / 'initial-applications.json')
    groups = [('all', rows)]
    if (folder / 'paced-registry.json').is_file():
        report = data('paced-registry')
        registry = dict(pair.split('=', 1) for pair in report['registry'].split())
        assert report['profiles'] == int(registry['profiles']) == 100
        assert registry['unrelatedReads'] == '0' and int(registry['indexEntries']) >= 101
        assert len(rows) == 30 and len(set(processes)) == 1
        assert all(r['result'] == 'accepted' and r['profileReads'] == '0' for r in rows)
        first = items[0]['item']
        assert [r['case'] for r in rows] == [f'item-{i}-normal' for i in range(first, first + 30)]
        result['pacedRegistry'] = report
    if rows[0]['case'].startswith('restart-'):
        n = len(rows) // 3
        assert [r['case'] for r in rows] == [
            f'{phase}-{index:03d}' for phase in ('restart', 'viewer', 'feed') for index in range(n)]
        assert all(r['result'] == 'accepted' for r in rows)
        first = items[0]['item']
        assert [item['item'] for item in items] == list(range(first, first + len(items)))
        assert len(set(processes[:n])) == n and len(set(processes[n-1:])) == 1
        assert all(r['firstCold'] == 'true' for r in rows[:n])
        result['coldProcesses'] = n
        result['warmProcesses'] = 1
        groups += [(part, [r for r in rows if r['case'].startswith(part + '-')])
                   for part in ['restart', 'viewer', 'feed']]
        assert all(len(subset) * 3 == len(rows) for _, subset in groups[1:])
    elif rows[0]['case'].startswith('scale-'):
        # RegistryBench creates synthetic profiles alongside the real integration.
        # Count both populations. Zero extras does not mean an empty registry.
        sizes = (0, 10, 100)
        n = len(rows) // len(sizes)
        assert n >= 2 and len(rows) == len(sizes) * n
        assert all(r['result'] == 'accepted' and r['profileReads'] == '0' for r in rows)
        first = items[0]['item']
        result['scale'] = {}
        base = None
        for i, size in enumerate(sizes):
            label = f'scale-{size:03d}'
            report = data(label)
            subset = rows[i*n:(i+1)*n]
            assert [r['case'] for r in subset] == [f'{label}-{j:02d}' for j in range(n)]
            assert [r['item'] for r in items[i*n:(i+1)*n]] == [first + i*100 + j for j in range(n)]
            assert report['profiles'] == size and not report['errors'] and report['idleTargets'] == 0
            assert report['idleWall'] >= 8 and report['startMs'] > 0 and report['pssBeforeKiB'] > 0
            registry = dict(field.split('=') for field in report['registry'].split())
            if base is None:
                base = int(registry['indexEntries'])
            assert int(registry['indexEntries']) == base + size and int(registry['profiles']) == size
            assert registry['unrelatedReads'] == '0' and int(registry['n']) >= 30
            for key in ('startupUs', 'coldUs', 'lookupUs', 'warmNs'):
                typical, tail = map(int, registry[key].split('/'))
                assert 0 <= typical <= tail
            result['scale'][label] = report
            groups.append((label, subset))
    else:
        groups += [(part, [r for r in rows if r['firstCold'] == cold])
                   for part, cold in [('cold', 'true'), ('warm', 'false')]]
    result['timing'] = {}
    for part, subset in groups:
        names = {r['case'] for r in subset}
        result['timing'][part] = timing(subset, [s for s in steps if s['case'] in names])
    result['items'] = evidence
    # Keep the local costs for the imported feed and subsequent timing run.
    # Replaying these choices does not require retaining the underlying posts.
    feed = {s['case']: round(s['local'] * 1000) for s in steps
            if s['screen'] == 'FEED' and s['role'] == 'SHARE' and s['result'] == 'dispatched'}
    if feed:
        result['feedShareUs'] = feed
    return result


def verify_portable_reuse(folder, items):
    """Keep the failed layout match and prove an actual narrow reuse after restart."""
    def target(item):
        log = (folder / (item[0] + '.log')).read_text(encoding='utf8')
        capture, = re.findall(r'MediaDownloader\(\s*(\d+)\): Capture source=', log)
        share, = [s for s in events(log, 'Target') if s['role'] == 'SHARE']
        assert share['result'] == 'dispatched' and share['attempted'] == share['method']
        return capture, share

    def shortcut(row):
        assert row['method'] == 'STATIC' and row['reason'] == 'compatible'
        assert row['discovery'] == row['fallback'] == 'false'
        assert int(row['probes']) == 1 and int(row['inspected']) > 0

    first = items[0][6]
    assert [r[6] for r in items[:4]] == list(range(first, first + 4))
    before, learned = target(items[2])
    shortcut(learned)
    for case in items[:2]:
        pid, fresh = target(case)
        assert pid == before and fresh['method'] == 'DYNAMIC' and fresh['probes'] == '0'
    after, resumed = target(items[3])
    assert after != before and resumed['cold'] == 'true'
    position = 3
    if resumed['method'] != 'STATIC':
        assert resumed['method'] == 'DYNAMIC' and resumed['fallback'] == 'true'
        assert resumed['probes'] == '0' and resumed['reason'] == 'layout_changed'
        position = 4
        assert items[position][6] == first + 10
    pid, reuse = target(items[position])
    assert pid == after
    shortcut(reuse)
    assert all(item[1] == 'VIEWER' and item[2] == items[0][2] and item[3] == 'accepted'
               for item in items[:position + 1])
    feed = items[position + 1:position + 4]
    assert [r[6] for r in feed] == [first + 4, first + 5, first + 6]
    assert [r[5][0] for r in feed] == ['SHARE/DYNAMIC', 'SHARE/DYNAMIC', 'SHARE/ANCHORED']
    return dict(restarted=True, firstReason=resumed['reason'], firstProbes=int(resumed['probes']),
                reusedOn=items[position][0], actualProbes=int(reuse['probes']),
                discovery=reuse['discovery'] == 'true')


def verify_policy(primer, series):
    """Replay the fresh, success-only gallery policy from measured local times.

    This is deliberately limited to a stable selector per screen, no failed
    probes, two independent observations, and a moving feed anchor. Costs are
    measured on the device, never supplied to the downloader by this script.
    """
    state = {'VIEWER': 'STATIC', 'FEED': 'ANCHORED'}
    histories = {key: [] for key in state}
    for folder in (primer, series):
        lines = (folder / 'results.jsonl').read_text(encoding='utf8').splitlines()
        for line in lines:
            item = json.loads(line)
            assert item['result'] == 'accepted'
            p = folder / (item['label'] + '.log')
            target, = [t for t in events(p.read_text(encoding='utf8'), 'Target') if t['role'] == 'SHARE']
            assert target['result'] == 'dispatched' and target['fallback'] == 'false'
            histories[target['screen']].append((item, target))
        if folder == primer:
            assert all(len(data) == 3 for data in histories.values())
    result = {}
    for screen, position in state.items():
        seen, cost, switches = Counter(), {}, []
        prior = None
        data = histories[screen]
        assert len({s['variant'] for _, s in data}) == 1
        for i, (item, s) in enumerate(data):
            # Two different files are required. The shared summary checks
            # uniqueness of the planned item, accepted job and actual file.
            if i < 2:
                expected = 'DYNAMIC'
            elif seen[position] < 2:
                expected = position
            elif cost['DYNAMIC'] * 10 < cost[position] * 9:
                expected = 'DYNAMIC'
            elif cost[position] * 10 < cost['DYNAMIC'] * 9:
                expected = position
            else:
                expected = prior
            assert s['method'] == expected, (item['label'], expected, s['method'], cost)
            if prior != expected:
                switches.append(dict(case=item['label'], method=expected, priorCostUs=dict(cost)))
            sample = min(5_000_000, max(1, int(s['localUs'])))
            cost[expected] = (3 * cost.get(expected, sample) + sample) // 4
            seen[expected] += 1
            prior = expected
        result[screen] = {'actionsIncludingPrimer': seen, 'switches': switches}
    return result


def main():
    p = argparse.ArgumentParser()
    p.add_argument('runs', nargs='+')
    p.add_argument('--output', default='automatic-evidence.json')
    p.add_argument('--require-portability', action='store_true',
                   help='Require a matching exported/imported profile on distinct Android versions')
    p.add_argument('--replay-policy', nargs=2, metavar=('PRIMER', 'SERIES'),
                   help='Reproduce method choices in a fresh two-screen gallery timing pair')
    args = p.parse_args()
    if not __debug__ or not re.fullmatch(r'[\w-]+\.json', args.output):
        p.error('Run with assertions enabled and a simple JSON output name')
    apk = digest(ROOT / 'MediaDownloader.apk')
    result = {'apk': apk, 'statistics': 'n, median, nearest-rank p95. Time in milliseconds.',
              'columns': ['case', 'workflow', 'revision', 'result', 'elapsedMs', 'actions',
                          'item', 'job', 'width', 'height', 'bytes', 'sha256'], 'runs': {}}
    for name in args.runs:
        assert re.fullmatch(r'[\w-]+', name)
        report = verify(ROOT / 'build' / name, apk)
        result['runs'][name] = report
        print(name, report['captures'], 'presses', report['jobs'], 'distinct files', report['outcomes'])
    runs = result['runs']
    fingerprints = [(item[6], item[-1]) for r in runs.values() for item in r['items'] if item[3] == 'accepted']
    assert len(runs) == len(args.runs)
    assert len({sha for n, sha in fingerprints}) == len(fingerprints), 'Reused file across runs'
    assert len({n for n, sha in fingerprints}) == len(fingerprints), 'Reused gallery item'
    assert len({r['identity']['signer'] for r in runs.values()}) == 1
    if args.require_portability:
        send, = [k for k, r in runs.items() if 'learned' in r['documents']]
        receive, = [k for k, r in runs.items() if 'portable14' in r['documents']]
        origin, other = runs[send], runs[receive]
        portable = origin['documents']['learned']
        assert portable == other['documents']['portable14'] and origin['package'] == other['package']
        assert origin['device']['getprop ro.build.version.sdk'] != other['device']['getprop ro.build.version.sdk']
        reuse = verify_portable_reuse(ROOT / 'build' / receive, other['items'])
        result['portability'] = dict(exportedFrom=send, importedBy=receive, sha256=portable, restart=reuse)
    if args.replay_policy:
        primer, series = args.replay_policy
        assert primer in runs and series in runs and primer != series
        first, second = runs[primer], runs[series]
        assert first['package'] == second['package'] and first['identity'] == second['identity']
        assert first['captures'] == 6 and 'coldProcesses' in second
        assert len({it[7] for r in (first, second) for it in r['items']}) == 6 + second['captures']
        analysis = verify_policy(ROOT / 'build' / primer, ROOT / 'build' / series)
        result['policy'] = dict(primer=primer, series=series, workflows=analysis)
    output = ROOT / 'build' / args.output
    output.write_text(json.dumps(result, indent=2, ensure_ascii=False) + '\n', encoding='utf8', newline='\n')


if __name__ == '__main__':
    main()
