"""Compare the controlled 720x1600 before/after recordings and their Android evidence.
Usage: python compare.py <recordings folder> [prefix]. Requires ffmpeg on PATH or imageio-ffmpeg.
No social app or Android device is contacted. The local recordings stay on this computer.
"""
from pathlib import Path
from xml.etree import ElementTree
import re
import shutil
import subprocess
import sys

ff = shutil.which("ffmpeg")
if not ff:
    from imageio_ffmpeg import get_ffmpeg_exe
    ff = get_ffmpeg_exe()
root = Path(sys.argv[1])
revision = sys.argv[2] if len(sys.argv)>2 else "verified"
cases = ["before-normal", "before-retry"] + [revision+"-"+mode
         for mode in ("normal", "recovery", "slow", "retry", "stop")]
saved = "[4000x3000, 1600x1200, 2048x1536]"
done = ("Album complete", "3 of 3 photos saved")
failed = ("Download failed", "Instagram did not make all 3 album items available through the public link.")
base = root/"before-normal"

def read(folder, name):
    return (folder/name).read_text(encoding="utf-8-sig")

def raw(path, filters):
    return subprocess.check_output([ff, "-nostdin", "-v", "error", "-xerror",
         "-i", str(path), "-an", "-vf", filters, "-pix_fmt", "gray", "-f", "rawvideo", "-"])

def crop(data, rect):
    x,y,w,h = rect
    return b"".join(data[r*180+x:r*180+x+w] for r in range(y,y+h))

def trace_check(folder):
    mode = folder.name.split("-")[-1]
    text = read(folder, "last.txt" if mode=="stop" else "events.txt")
    timeline = read(folder,"timeline.txt")
    assert "verified" in timeline and timeline.count("tap 56 839")==1, folder
    for marker in ("FeedFlow: share ", "FeedFlow: copy ", "Accepted job="):
        assert text.count(marker)==1, (folder,marker)
    job = re.search(r"Accepted job=(\d+)",text).group(1)
    if mode=="stop":
        assert "STOP true" in text and "Saved album photo" not in text and "complete refs=" not in text
        assert "state=interrupted" in text and "interrupted Interrupted" in text, text[-350:]
        return job
    if mode=="retry":
        assert "end "+job+" failed" in text and "files=[] error="+failed[1] in text
        assert "visible Retry download" in text
        retry = read(folder,"retry.txt")
        assert "FeedFlow: share " not in retry and "FeedFlow: copy " not in retry
        text += "\n"+retry
    assert "end "+job+" complete" in text and "files="+saved+" error=" in text
    assert "visible Downloads " in text and text.count("visible Open photo ")>=3
    assert set(re.findall(r"PageFlow: job=(\d+)", text))=={job}
    if mode=="slow":
        playing = text.split("FeedFlow: playing",1)[1].split("FeedFlow: activity paused",1)[0]
        ticks = [int(x) for x in re.findall(r"playback true at (\d+)", playing)]
        assert "second post in view" in text and "audio focus=1" in text and "audio focus=-" not in text
        assert len(ticks)>1 and max(ticks)>min(ticks) and "window focus false" not in playing, ticks
        assert "switch to launcher" in timeline
    for name,want in (("complete",done),("failed",failed)):
        if name=="failed" and mode!="retry":
            continue
        labels=[node.get("text") for node in ElementTree.parse(folder/("notice-"+name+".xml")).iter("node")]
        for value in want:
            assert labels.count(value)==1,(folder,value)
        assert not any("browser" in s.lower() or "webview" in s.lower() for s in labels if s)
    return job

def review(folder):
    # Compare the actual recording to the corresponding full-size Android captures. This prevents a
    # stopped recorder or a blank movie from counting as visual evidence for later steps.
    w,h = 180,400
    film=raw(folder/"recording.mp4","fps=3,scale=180:400")
    assert len(film)>w*h and len(film)%(w*h)==0
    frames=[film[n:n+w*h] for n in range(0,len(film),w*h)]
    markers = {"feed":(0,187,33,47), "active":(8,100,165,181), "notice-complete":(9,165,160,110),
        "notice-failed":(9,165,160,110), "downloads-complete":(1,30,178,302),
        "downloads-failed":(1,30,178,302), "after-stop":(2,165,175,134),
        "downloads-active":(1,30,178,302)}
    found=[]
    for name,rect in markers.items():
        still=folder/(name+".png")
        if not still.exists():
            continue
        reference=crop(raw(still,"scale=180:400"),rect)
        # Score by mean absolute difference on a regularly subsampled luminance crop.
        def score(frame):
            pixels=crop(frame,rect)
            return sum(abs(a-b) for a,b in zip(pixels[::13],reference[::13]))/len(reference[::13])
        distance,i=min((score(f),j) for j,f in enumerate(frames))
        assert distance<18,(folder,name,distance)
        found.append("%s@%.1fs=%.2f"%(name,i/3,distance))
    return found

arrow = raw(base/"feed.png","crop=118:148:0:764")
assert max(arrow)-min(arrow)>100, "missing baseline arrow contrast"
progress = None
for prefix in ("before","normal","recovery"):
    case=root/("active-"+prefix)
    if not case.is_dir():
        continue
    cases.append(case.name)
    text=read(case,"events.txt")
    match=re.search(r"PageFlow: progress (\d+) title=([^\r\n]+)",text)
    assert match,case
    identifier,fields=match.groups()
    labels=[n.get("text") for n in ElementTree.parse(case/"notice-active.xml").iter("node")]
    assert labels.count("Download "+identifier)==1
    assert "Download "+identifier+" at " in read(case,"timeline.txt")
    assert "silent=true opens=true" in fields and "indeterminate=true" in fields,fields
    normalized = fields.replace("Download "+identifier,"Download [job]")
    if progress is None:
        progress=normalized
        print("Active notification",progress)
    assert normalized==progress,(progress,normalized)
    assert text.count("visible Downloads ")>=2
for name in cases:
    case=root/name
    entry=trace_check(case)
    current=raw(case/"feed.png","crop=118:148:0:764")
    assert current==arrow, (name,"different arrow area")
    evidence=review(case)
    print("%s job %s arrow identical, one Share/Copy, %s"%(name,entry,", ".join(evidence)),flush=True)
