"""Builds PakMap's built-in voice: short spoken clips used when the head unit has no
text-to-speech engine (many Android 6 head units ship without one, so only beeps were heard).

Voice: Piper TTS (GPL-3.0, github.com/OHF-voice/piper1-gpl) with the "en_US-ljspeech-high"
voice (rhasspy/piper-voices, MIT), trained on the public-domain LJ Speech recordings. Output: OGG Vorbis (Android 6 plays it natively), mono.

Usage (Python 3.12 venv with: pip install piper-tts soundfile numpy):
  python -I tools/voice/make_voice_clips.py --voice data/work/piper-voices/en_US-ljspeech-high.onnx \
         --out app/src/main/assets/voice

Clips: speed_limit_<N>.ogg = "Speed limit N. Slow down!" for every limit the settings allow
(10-160 km/h in steps of 5). The app picks the clip by name (see BuiltInVoice.kt).
"""
import argparse
import sys
from pathlib import Path

LIMIT_MIN, LIMIT_MAX, LIMIT_STEP = 10, 160, 5
# Quiet edge (seconds) kept around each clip so playback never clips the first/last sound.
PAD_SECONDS = 0.08
# Spoken a little slower than the voice's default: easier to understand over road noise.
LENGTH_SCALE = 1.08
# Peak level after normalising. Vorbis encoding overshoots by up to ~30 %, so 0.7 keeps the
# decoded clip below full scale (no distortion) while staying loud.
PEAK = 0.7

ONES = ["", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen",
        "eighteen", "nineteen"]
TENS = ["", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"]


def words(n: int) -> str:
    """0 < n < 1000 in English words (numbers are spelled out so every voice reads them alike)."""
    if not 0 < n < 1000:
        raise ValueError(n)
    parts = []
    if n >= 100:
        parts.append(ONES[n // 100] + " hundred")
        n %= 100
    if n >= 20:
        parts.append(TENS[n // 10] + ("-" + ONES[n % 10] if n % 10 else ""))
    elif n:
        parts.append(ONES[n])
    return " ".join(parts)


def phrases() -> dict:
    return {f"speed_limit_{n}": f"Speed limit {words(n)}. Slow down!"
            for n in range(LIMIT_MIN, LIMIT_MAX + 1, LIMIT_STEP)}


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--voice", required=True, help="Piper .onnx voice (its .onnx.json next to it)")
    p.add_argument("--out", required=True, help="output folder, e.g. app/src/main/assets/voice")
    a = p.parse_args()

    import numpy as np
    import soundfile as sf
    from piper_tts import PiperVoice
    from piper_tts.config import SynthesisConfig

    voice = PiperVoice.load(a.voice)
    config = SynthesisConfig(length_scale=LENGTH_SCALE)
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    total = 0
    for name, text in phrases().items():
        chunks = list(voice.synthesize(text, syn_config=config))
        rate = chunks[0].sample_rate
        audio = np.concatenate([c.audio_float_array for c in chunks])
        audio = audio * (PEAK / max(float(np.abs(audio).max()), 1e-6))
        pad = np.zeros(int(rate * PAD_SECONDS), dtype=audio.dtype)
        path = out / f"{name}.ogg"
        sf.write(path, np.concatenate([pad, audio, pad]), rate, format="OGG", subtype="VORBIS")
        total += path.stat().st_size
        print(f"{path.name}: {text}")
    print(f"{len(phrases())} clips, {total // 1024} KB")
    return 0


if __name__ == "__main__":
    sys.exit(main())
