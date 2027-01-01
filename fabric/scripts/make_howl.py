"""Synthesize the wolf howls. Run by hand, not by the build: python3 fabric/scripts/make_howl.py

The game no longer ships a wolf howl and TFC has none of its own, so these are original, made from scratch:
a gliding voice with harmonics, formants, breath and a short forest echo. Needs numpy and ffmpeg.
"""
from pathlib import Path
import subprocess
import numpy as np

RATE = 44100
OUT = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/tfc/sounds/entity/wolf'


def curve(points, t):
    """Smooth interpolation between (time, value) pairs."""
    xs, ys = np.array(points, float).T
    i = np.clip(np.searchsorted(xs, t, side='right') - 1, 0, len(xs) - 2)
    u = np.clip((t - xs[i]) / (xs[i + 1] - xs[i]), 0, 1)
    u = u * u * (3 - 2 * u)
    return ys[i] + (ys[i + 1] - ys[i]) * u


def howl(seed, length, pitch, loudness, formant):
    rng = np.random.default_rng(seed)
    t = np.arange(int(length * RATE)) / RATE
    drift = np.interp(t, np.arange(0, length + .2, .11), rng.normal(0, .006, int(length / .11) + 3)[:len(np.arange(0, length + .2, .11))])
    vibrato = .011 * np.sin(2 * np.pi * (4.6 * t + .25 * np.sin(t * 1.7))) * np.clip((t - .9) / 1.0, 0, 1)
    f0 = curve(pitch, t) * (1 + drift + vibrato)
    phase = 2 * np.pi * np.cumsum(f0) / RATE
    level = curve(loudness, t) * (1 + .06 * np.sin(2 * np.pi * 5.1 * t + 1))
    voice = np.zeros_like(t)
    for n in range(1, 15):
        f = f0 * n
        # A howling wolf is close to a whistle: strong fundamental, a formant that follows the open mouth, little above.
        gain = n ** -1.75 * (1 + 2.1 * np.exp(-((f - formant) / 260) ** 2) + .8 * np.exp(-((f - 2.45 * formant) / 420) ** 2))
        voice += gain * np.where(f < 9000, 1, 0) * np.sin(n * phase + rng.uniform(0, 6.28)) * level ** (1 + .12 * n)
    noise = rng.normal(size=len(t))
    spectrum = np.fft.rfft(noise)
    hz = np.fft.rfftfreq(len(t), 1 / RATE)
    breath = np.fft.irfft(spectrum * np.exp(-((hz - 1150) / 800) ** 2), len(t))
    voice += .05 * breath / breath.std() * level * voice.std()
    tail = np.zeros(int(1.3 * RATE))
    dry = np.concatenate([voice, tail])
    # Diffuse echo from the trees, darker the later it arrives.
    k = np.arange(int(1.25 * RATE)) / RATE
    impulse = rng.normal(size=len(k)) * np.exp(-k * 4.2) * np.clip(k / .03, 0, 1)
    size = 1 << int(np.ceil(np.log2(len(dry) + len(impulse))))
    band = np.fft.rfftfreq(size, 1 / RATE)
    wet = np.fft.irfft(np.fft.rfft(dry, size) * np.fft.rfft(impulse, size) / (1 + (band / 1800) ** 2), size)[:len(dry)]
    mix = dry / dry.std() + .42 * wet / wet.std()
    fade = np.minimum(1, np.minimum(np.arange(len(mix)) / 400, np.arange(len(mix))[::-1] / (.25 * RATE)))
    mix *= fade
    return np.tanh(1.1 * mix / np.abs(mix).max()) * .86


def save(name, samples):
    OUT.mkdir(parents=True, exist_ok=True)
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 's16le', '-ar', str(RATE), '-ac', '1', '-i', '-', '-map_metadata', '-1',
                    '-fflags', '+bitexact', '-flags:a', '+bitexact', '-c:a', 'libvorbis', '-q:a', '4', str(OUT / name)],
                   input=(samples * 32767).astype('<i2').tobytes(), check=True)


if __name__ == '__main__':
    # Rise, break upwards, long hold, slow fall.
    save('howl1.ogg', howl(11, 4.3, [(0, 265), (.35, 330), (.62, 520), (.8, 585), (2.5, 560), (3.3, 500), (4.3, 300)],
                           [(0, 0), (.25, .45), (.7, .95), (2.4, 1), (3.3, .7), (4.3, 0)], 760))
    # A lower voice with a second lift in the middle.
    save('howl2.ogg', howl(29, 5.0, [(0, 215), (.5, 290), (.95, 410), (1.9, 432), (2.25, 505), (3.5, 470), (4.3, 400), (5.0, 245)],
                           [(0, 0), (.35, .5), (1.0, .9), (1.9, .8), (2.4, 1), (3.6, .85), (5.0, 0)], 640))
