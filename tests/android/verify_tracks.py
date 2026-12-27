"""Decode exported test MP4s and compare encoded video and audio to the signed fixture."""
import argparse
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import zipfile


def find_ffmpeg():
    found = shutil.which('ffmpeg')
    if found:
        return found
    try:
        import imageio_ffmpeg
        return imageio_ffmpeg.get_ffmpeg_exe()
    except ImportError:
        raise SystemExit('Supply --ffmpeg or install FFmpeg on PATH') from None


def run(exe, media, *args):
    result = subprocess.run([exe, '-nostdin', '-v', 'error', '-xerror', '-threads', '3',
                             '-i', str(media), *args], capture_output=True, timeout=120)
    if result.returncode or result.stderr:
        raise RuntimeError(f'{media.name} failed verification\n{result.stderr.decode(errors="replace")[:500]}')
    return result.stdout.decode('ascii').strip()


def digest(exe, media, kind):
    text = run(exe, media, '-map', '0:' + kind + ':0', '-c', 'copy',
               '-f', 'streamhash', '-hash', 'sha256', '-')
    match = re.fullmatch('0,' + kind + ',SHA256=([0-9a-f]{64})', text)
    if not match:
        raise RuntimeError(f'Expected a {kind} stream hash for {media.name}')
    return match[1]


def verify(exe, apk, directory):
    clips = ('stripe.mp4', 'orbit.mp4', 'grid.webm')
    with zipfile.ZipFile(apk) as fixture, tempfile.TemporaryDirectory() as tmp:
        for name in ('tone.m4a', *clips):
            info = fixture.getinfo('assets/' + name)
            if not 0 < info.file_size <= 32 * 1024 * 1024:
                raise ValueError('Unexpected test asset size')
            (Path(tmp) / name).write_bytes(fixture.read(info))
        audio = digest(exe, Path(tmp) / 'tone.m4a', 'a')
        for name in clips:
            out = directory / ('verified-' + name + '.mp4')
            expected = digest(exe, Path(tmp) / name, 'v')
            run(exe, out, '-map', '0:v:0', '-map', '0:a:0', '-f', 'null', '-')
            if digest(exe, out, 'v') != expected or digest(exe, out, 'a') != audio:
                raise ValueError('Encoded samples changed in ' + out.name)
            print(name, 'decoded to end with matching video and audio')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('fixture', type=Path, help='Signed test APK used by YouTubeTrackProbe')
    parser.add_argument('directory', type=Path, help='Fresh directory with the three exported test clips')
    parser.add_argument('--ffmpeg')
    arg = parser.parse_args()
    verify(arg.ffmpeg or find_ffmpeg(), arg.fixture, arg.directory)
