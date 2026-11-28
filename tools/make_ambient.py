"""Generates the bundled soothing background loop (res/raw/ambient_calm.wav): 80 BPM, A minor ambient,
soft pads + gentle pulse + bell arpeggio, seamless loop. Usage: python make_ambient.py out.wav"""
import sys, wave
import numpy as np
SR = 32000; BPM = 80; BEAT = 60 / BPM
BARS_PER_CHORD = 2; BEATS = 4
chords = [  # Am9, Fmaj7, Cmaj7, G6   (midi notes)
    [45, 57, 60, 64, 67], [41, 57, 60, 64, 65], [48, 55, 59, 64, 67], [43, 55, 59, 62, 64]]
ROUNDS = 2
chord_len = BARS_PER_CHORD * BEATS * BEAT
total = chord_len * len(chords) * ROUNDS
N = int(total * SR)
t = np.arange(N) / SR
out = np.zeros(N)
mf = lambda m: 440 * 2 ** ((m - 69) / 12)

def add(sig, start, amp=1.0):
    i = int(start * SR); n = min(len(sig), N - i) if i < N else 0
    if n > 0: out[i:i + n] += sig[:n] * amp
    # wrap tail for seamless looping
    if len(sig) > n and i + len(sig) > N:
        extra = sig[n:]; m = min(len(extra), N)
        out[:m] += extra[:m] * amp

def pad(midis, dur):
    n = int((dur + 2.5) * SR); tt = np.arange(n) / SR
    s = np.zeros(n)
    for k, m in enumerate(midis):
        for det in (-0.07, 0.0, 0.08):
            f = mf(m) * (1 + det / 100 * 3)
            s += np.sin(2 * np.pi * f * tt + k) * (0.5 if m > 50 else 0.8)
        s += 0.25 * np.sin(2 * np.pi * mf(m) * 2 * tt)
    env = np.minimum(tt / 1.8, 1) * np.where(tt < dur, 1, np.exp(-(tt - dur) * 1.6))
    return s * env / (len(midis) * 3)

def bell(m, dur=2.2):
    n = int(dur * SR); tt = np.arange(n) / SR
    s = np.sin(2 * np.pi * mf(m) * tt) + 0.35 * np.sin(2 * np.pi * mf(m) * 2.76 * tt) * np.exp(-tt * 6) + 0.2 * np.sin(2 * np.pi * mf(m) * 5.4 * tt) * np.exp(-tt * 10)
    return s * np.exp(-tt * 2.2) * np.minimum(tt / 0.005, 1)

def thump(f0, dur=0.55):
    n = int(dur * SR); tt = np.arange(n) / SR
    f = f0 * (1 + 1.2 * np.exp(-tt * 18))
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-tt * 7)

def tick(dur=0.12):
    n = int(dur * SR); tt = np.arange(n) / SR
    rng = np.random.default_rng(3)
    return rng.standard_normal(n) * np.exp(-tt * 38) * 0.5

for r in range(ROUNDS):
    for ci, ch in enumerate(chords):
        st = (r * len(chords) + ci) * chord_len
        add(pad(ch, chord_len), st, 0.9)
        # soft pulse on every beat (the thing the beat detector + animation lock onto); stronger on beat 1 of each bar
        for b in range(BARS_PER_CHORD * BEATS):
            amp = 0.95 if b % 4 == 0 else 0.6
            add(thump(mf(ch[0] - 12 if ch[0] > 40 else ch[0]) if False else 62), st + b * BEAT, amp * 0.55)
            if b % 2 == 1: add(tick(), st + b * BEAT + BEAT / 2, 0.10)
        # bell arpeggio, 8th notes, pattern varies per round
        notes = ch[1:] + [ch[2] + 12]
        pat = [0, 2, 1, 3, 2, 4, 3, 1] if r == 0 else [4, 2, 3, 1, 4, 2, 0, 3]
        for k in range(BARS_PER_CHORD * BEATS * 2):
            if (k % 8) in (0, 3, 5, 6) or r == 1:
                add(bell(notes[pat[k % 8] % len(notes)] + 12), st + k * BEAT / 2, 0.16 if r == 0 else 0.13)

# gentle circular reverb-ish echoes (wraps => seamless)
rev = out.copy()
for d, g in [(0.37, 0.35), (0.61, 0.28), (0.93, 0.2), (1.41, 0.14)]:
    rev += g * np.roll(out, int(d * SR))
out = rev
# soft low-pass via moving average, then normalise
k = 6; out = np.convolve(np.concatenate([out[-k:], out, out[:k]]), np.ones(k) / k, mode="same")[k:-k]
out = out / np.max(np.abs(out)) * 0.62
w = wave.open(sys.argv[1], "wb"); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
w.writeframes((out * 32767).astype("<i2").tobytes()); w.close()
print("seconds", total, "bytes", N * 2)
