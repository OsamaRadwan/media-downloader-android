"""Deterministic local test patterns and distinct, non-musical tone tracks."""
from pathlib import Path
import sys, subprocess, shutil
ff = shutil.which("ffmpeg")
if not ff:
    from imageio_ffmpeg import get_ffmpeg_exe
    ff = get_ffmpeg_exe()
root=Path(sys.argv[1])
root.mkdir(exist_ok=True,parents=True)
def generate(name, *args):
    dest=root/name
    # The existing separate-track path explicitly consumes fragmented DASH MP4s.
    fragmented = name in ("high.mp4", "matching.m4a", "wrong.m4a")
    if dest.is_file() and dest.stat().st_size>1024 and (not fragmented or b"moof" in dest.read_bytes()):
        return
    flags = "+frag_keyframe+empty_moov+default_base_moof" if fragmented else "+faststart"
    subprocess.run([ff,"-nostdin","-y","-loglevel","error",*args,"-movflags",flags,str(dest)],check=True)
for name,size,fc in (("high","1920x1080","blue"),("low","1280x720","red"),("other","960x540","green"),
                     ("neighbor","3840x2160","yellow"),("silent","1920x1080","blue")):
    source=f"color={fc}:size={size}:rate=24:duration=2,drawbox=x=32:y=42:w=176:h=132:color=white:t=fill"
    extra=["-f","lavfi","-i","sine=frequency=431:duration=2","-c:a","aac","-ac","2"] if name not in ("high","silent") else ["-an"]
    generate(name+".mp4","-f","lavfi","-i",source,*extra,"-c:v","libx264","-pix_fmt","yuv420p",
             "-crf","18","-g","12","-preset","ultrafast","-threads","2")
for key,hz in (("matching",661),("wrong",917)):
    generate(key+".m4a","-f","lavfi","-i",f"sine=frequency={hz}:duration=2","-c:a","aac","-ac","2")
