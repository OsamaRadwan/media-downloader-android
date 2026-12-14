"""Repeat the PNG oracle on an offline gallery emulator after the last case."""
import argparse
import hashlib
import json
import re
import tempfile
from pathlib import Path

from acceptance import identity
from device import Device, ROOT
from gallery import name, proof


def folder(label):
    if not re.fullmatch(r'[A-Za-z0-9_-]+', label):
        raise ValueError('Use a run label from build/')
    return ROOT / 'build' / label


def reread(serial, installed, selections):
    if not __debug__:
        raise RuntimeError('Run with assertions enabled')
    d = Device(serial)
    assert d.shell('getprop', 'ro.kernel.qemu').strip() == '1'
    assert 'Active default network: none' in d.shell('dumpsys', 'connectivity')
    expected = json.loads((folder(installed) / 'before.json').read_bytes())
    with tempfile.TemporaryDirectory(dir=ROOT / 'build') as tmp:
        d.directory = Path(tmp)
        assert identity(d) == expected

    totals, measured = {}, {}
    for package, *labels in selections:
        assert re.fullmatch(r'[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+', package)
        assert labels
        for label in labels:
            assert label not in totals
            totals[label] = 0
            for line in (folder(label) / 'results.jsonl').read_text(encoding='utf-8').splitlines():
                saved = json.loads(line)
                if 'sha256' not in saved:
                    continue
                n = saved['item']
                assert isinstance(n, int) and 0 < n < 59998 and n not in measured
                # Pass only a filename regenerated from the original test input.
                filename = name(n, app=package)
                assert filename == saved['name']
                actual = proof(d, n, filename)
                assert all(saved[k] == v for k, v in actual.items()), (label, n)
                measured[n] = actual
                totals[label] += 1
            assert totals[label], label
    canonical = json.dumps([measured[n] for n in sorted(measured)],
                           sort_keys=True, separators=(',', ':')).encode()
    return dict(rereadImages=totals, afterSHA256=expected['sha256'],
                contentSHA256=hashlib.sha256(canonical).hexdigest())


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('serial')
    parser.add_argument('installed', help='Test run with before.json from the installed APK')
    parser.add_argument('--gallery', action='append', nargs='+', required=True,
                        help='Fixture package followed by run labels. Repeat for each gallery.')
    options = parser.parse_args()
    print(json.dumps(reread(options.serial, options.installed, options.gallery), indent=2))
