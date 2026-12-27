#!/usr/bin/env python3
"""Makes the sounds in app/src/main/assets/sounds. docs/SOUNDS.md says where the recordings come from.

Usage: scripts/sounds.py OMARCHY_AMBIENT BLANKET
Both are clones: github.com/funcoder/omarchy-ambient and github.com/rafaelmardojai/blanket.
Needs numpy, and ffmpeg with libmp3lame. MP3, because Media3 cuts what an encoder adds at its ends, so the noises repeat without a gap.
The app draws pieces of the recordings by chance. How long they are is written in the enum Noise, too.
"""
import pathlib
import re
import subprocess
import sys

import numpy as np

RATE = 44_100
OUT = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets/sounds"

# name: file, from, to (seconds), loudness (LUFS)
RECORDINGS = {
    "rain": ("sounds/window.ogg", 0, 150, -23),
    "roof": ("sounds/rain.ogg", 20, 184, -23),
    "storm": ("sounds/storm.ogg", 78, 348, -23),
    "waves": ("sounds/waves.ogg", 0, 154, -23),
    "stream": ("sounds/stream.ogg", 0, 124, -23),
    "wind": ("sounds/wind.ogg", 0, 154, -23),
    "night": ("sounds/crickets.ogg", 0, 104, -25),
    "fire": ("data/resources/sounds/fireplace.ogg", 0, 25.5, -25),
}


def ffmpeg(args, data=None):
    return subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", *args] if data is None else ["ffmpeg", "-v", "error", "-y", *args], input=data, check=True, capture_output=True).stdout


def read(path, start, end, calm):
    # Thunder that is far louder than the rain would wake whoever falls asleep to it.
    calm = ["-af", "volume=6dB,acompressor=threshold=-22dB:ratio=2:attack=60:release=1500:knee=6"] if calm else []
    raw = ffmpeg(["-ss", str(start), "-t", str(end - start), "-i", str(path), *calm, "-f", "f32le", "-ar", str(RATE), "-ac", "2", "-"])
    return np.frombuffer(raw, np.float32).reshape(-1, 2).astype(np.float64)


def noise(slope, low, high, seconds=30):
    """Noise that falls by [slope] decibels an octave. Made from its spectrum, so it has no seam at all."""
    r = np.random.default_rng(7)
    n = RATE * seconds
    f = np.fft.rfftfreq(n, 1 / RATE)
    f[0] = 1
    shape = f ** (slope / 6.02) / np.sqrt(1 + (low / f) ** 4) / np.sqrt(1 + (f / high) ** 4)
    shape[0] = 0
    return np.stack([np.fft.irfft(np.fft.rfft(r.standard_normal(n)) * shape, n) for _ in range(2)], 1)


def loudness(x):
    p = subprocess.run(["ffmpeg", "-hide_banner", "-f", "f32le", "-ar", str(RATE), "-ac", "2", "-i", "-", "-af", "ebur128", "-f", "null", "-"], input=x.astype(np.float32).tobytes(), capture_output=True, check=True)
    return float(re.findall(r"I:\s+(-?[\d.]+) LUFS", p.stderr.decode())[-1])


def write(name, x, lufs):
    x = x / np.abs(x).max() * 0.5
    x = x * 10 ** ((lufs - loudness(x)) / 20)
    # Rare peaks are bent, not cut.
    top = 0.6
    over = np.abs(x) > top
    x[over] = np.sign(x[over]) * (top + 0.3 * np.tanh((np.abs(x[over]) - top) / 0.3))
    ffmpeg(["-f", "f32le", "-ar", str(RATE), "-ac", "2", "-i", "-", "-c:a", "libmp3lame", "-b:a", "128k", "-map_metadata", "-1", str(OUT / f"{name}.mp3")], x.astype(np.float32).tobytes())
    print(f"{name}: {len(x) / RATE:.1f} s, {np.mean(over):.4%} bent, {(OUT / f'{name}.mp3').stat().st_size // 1024} KB")


def main(omarchy, blanket):
    OUT.mkdir(parents=True, exist_ok=True)
    for name, (file, start, end, lufs) in RECORDINGS.items():
        write(name, read(pathlib.Path(blanket if name == "fire" else omarchy) / file, start, end, name == "storm"), lufs)
    write("white", noise(0, 20, 9_000), -23)
    write("pink", noise(-3.01, 25, 18_000), -23)
    write("brown", noise(-6.02, 40, 18_000), -23)


main(*sys.argv[1:])
