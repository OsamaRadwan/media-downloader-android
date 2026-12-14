"""Test-only comparison of Share intervals with Android gallery frame counters."""
import json
import re
from decimal import Decimal

from gallery import APP


def collect(d, item):
    # Collect only after the file and fixture events have been verified.
    trace = d.shell('dumpsys', 'gfxinfo', APP, 'framestats')
    events = d.adb('logcat', '-d', '-v', 'threadtime', '-v', 'monotonic',
                   '-v', 'usec', '-s', 'MediaDownloader:I', 'Prism:I')
    target = [s for s in events.splitlines() if 'Target source=' + APP + ' ' in s
              and ' role=SHARE ' in s and ' result=dispatched ' in s][-1]
    t = int(Decimal(re.match(r'\s*(\d+\.\d+)\s', target)[1]) * 1000000000)
    local, action = map(int, re.search(r'localUs=(\d+) actionUs=(\d+)', target).groups())
    end = t - action * 1000
    start = end - local * 1000
    frames = []
    columns = []
    for line in trace.splitlines():
        if 'IntendedVsync,' in line:
            columns = line.split(',')
        elif columns and re.match(r'^\d+,\d+,\d+,', line):
            f = dict(zip(columns, line.split(',')))
            vsync = int(f['IntendedVsync'])
            completed = int(f['FrameCompleted'])
            if vsync < completed < vsync + 2000000000:
                frames.append((vsync, completed))
    assert frames and abs(max(t1 for _, t1 in frames) - t) < 5000000000
    # Times are relative. The window is approximate because the log is written
    # shortly after dispatch and the frame times cover a different process.
    nearby = [[(a-start)//1000, (b-start)//1000] for a, b in frames
              if b > start - 300000000 and a < t + 300000000]
    result = dict(item=item, localUs=local, actionUs=action, framesUs=nearby)
    selected = [s for s in events.splitlines() if 'selected item=' + str(item) + ' mode=' in s]
    if selected:
        visible = Decimal(re.match(r'\s*(\d+\.\d+)\s', selected[-1])[1])
        result['selectionToLookupUs'] = (start - int(visible * 1000000000)) // 1000
    with (d.directory / 'frames.jsonl').open('a', encoding='utf8') as f:
        print(json.dumps(result), file=f)
