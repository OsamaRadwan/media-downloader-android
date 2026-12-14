"""Import the unchanged gallery export on a different, isolated emulator."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import time

from acceptance import identity, config, record, import_file, restart
from gallery import Gallery, APP, TITLE


def check(d, first, raw, digest):
    assert hashlib.sha256(raw).hexdigest() == digest
    body = raw.decode('utf8')
    profile = json.loads(body)
    assert profile['package'] == APP and profile['revision'] == 1
    assert not re.search('://|cookie|secret|token|device|request|verifiedAt|stats|coordinates|width|height|pixel',
                         body, re.I)
    record(d, 'before', identity(d))
    record(d, 'device', config(d))
    d.show(first)
    time.sleep(.8)
    assert not d.overlay()
    d.applications()
    assert not d.visible(TITLE)
    label = 'portable-' + digest[:8]
    import_file(d, label, body, fresh=True)
    on_device = d.shell('sha256sum', '/sdcard/Download/' + label + '.json').split()[0]
    assert on_device == digest
    record(d, 'import-digest', dict(android=on_device, host=digest, bytes=len(raw)))
    assert d.visible('Verification required')
    d.choose('Resume setup')
    log = d.save(first, label='imported')
    def share(log):
        rows = [s for s in log.splitlines() if ' role=SHARE ' in s and 'result=dispatched' in s]
        assert len(rows) == 1 and ' screen=VIEWER ' in rows[0], rows
        return rows[0]
    action = share(log)
    assert 'method=DYNAMIC' in action and 'probes=0' in action, action
    d.back()
    assert d.visible('Verified revision 1')
    second = share(d.save(first+1, label='local-second'))
    assert 'method=DYNAMIC' in second and 'probes=0' in second, second
    third = share(d.save(first+2, label='local-third'))
    assert 'method=STATIC' in third and 'probes=1' in third and 'discovery=false' in third, third
    restart(d)
    restored = share(d.save(first+3, label='process-restart'))
    assert 'cold=true' in restored and 'method=STATIC' in restored and 'discovery=false' in restored, restored
    record(d, 'after', identity(d))
    assert (d.directory/'before.json').read_bytes() == (d.directory/'after.json').read_bytes()
    print('PASS identical profile, first live lookup, local verification and four different files')


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('serial')
    parser.add_argument('profile', type=Path)
    parser.add_argument('sha256')
    parser.add_argument('--run', required=True)
    parser.add_argument('--first', type=int, required=True)
    args = parser.parse_args()
    assert 1 <= args.first < 59990 and re.fullmatch(r'[a-f0-9]{64}', args.sha256)
    check(Gallery(args.serial, args.run), args.first, args.profile.read_bytes(), args.sha256)
