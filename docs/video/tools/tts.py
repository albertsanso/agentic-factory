#!/usr/bin/env python3
"""Step 5: voice every turn of a script, one WAV file per turn.

    python3 docs/video/tools/tts.py ep01 --provider placeholder|gemini|elevenlabs

Writes build/<episode>/public/audio/<hash>.wav and build/<episode>/audio.json. A turn is voiced
again only when its spoken text, voice or provider settings change, so editing one turn costs one call.

Providers (each behind the same function, so the rest of the pipeline does not change):
  placeholder  silence as long as the turn would take to say; no key, for building and timing
  gemini       Gemini TTS, one call per turn with the host's prebuilt voice
               GEMINI_API_KEY, optional GEMINI_TTS_MODEL and GEMINI_TTS_STYLE
  elevenlabs   ElevenLabs text to speech, one call per turn, with the neighbouring turns as context
               ELEVENLABS_API_KEY, ELEVENLABS_VOICE_A, ELEVENLABS_VOICE_B, optional ELEVENLABS_MODEL

Model names and endpoints change: check them against the provider's documentation before a paid run.
Keys come from the environment only and never enter the repository.
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import io
import json
import os
import re
import time
import urllib.error
import urllib.request
import wave
from pathlib import Path

import yaml

from common import REPO, VIDEO, build_dir, fail, script, series

RATE = 24_000
WORDS_PER_SECOND = 2.6
GEMINI_MODEL = os.environ.get("GEMINI_TTS_MODEL", "gemini-3.8-flash-tts")
# Gemini reads `text` word for word; how to say it goes in speech_metadata.style. Google advises starting
# without a style and adding a short one (e.g. "relaxed and conversational") only to adjust.
GEMINI_STYLE = os.environ.get("GEMINI_TTS_STYLE", "")
ELEVENLABS_MODEL = os.environ.get("ELEVENLABS_MODEL", "eleven_multilingual_v2")


def lexicon() -> list[tuple[re.Pattern, str]]:
    entries = yaml.safe_load((VIDEO / "tts" / "lexicon.yaml").read_text(encoding="utf-8")) or {}
    rules = []
    for word in sorted(entries, key=len, reverse=True):
        left = r"(?<![\w-])" if word[0].isalnum() else ""
        right = r"(?![\w])" if word[-1].isalnum() else ""
        rules.append((re.compile(left + re.escape(word) + right), str(entries[word])))
    return rules


def spoken(text: str, rules) -> str:
    text = text.replace("`", "")
    for pattern, replacement in rules:
        text = pattern.sub(replacement, text)
    return text


def write_wav(path: Path, audio: bytes) -> None:
    """Writes 24 kHz mono 16-bit audio, given as raw PCM or as a WAV file (Gemini answers with WAV)."""
    pcm = audio
    if audio[:4] == b"RIFF":
        with wave.open(io.BytesIO(audio), "rb") as source:
            shape = (source.getframerate(), source.getnchannels(), source.getsampwidth())
            if shape != (RATE, 1, 2):
                fail(f"expected {RATE} Hz mono 16-bit audio, got {shape}")
            pcm = source.readframes(source.getnframes())
    with wave.open(str(path), "wb") as out:
        out.setnchannels(1)
        out.setsampwidth(2)
        out.setframerate(RATE)
        out.writeframes(pcm)


def seconds_of(path: Path) -> float:
    with wave.open(str(path), "rb") as audio:
        return audio.getnframes() / audio.getframerate()


def post(url: str, headers: dict, body: dict) -> bytes:
    request = urllib.request.Request(url, data=json.dumps(body).encode(), headers=headers, method="POST")
    for attempt in range(5):
        try:
            with urllib.request.urlopen(request, timeout=120) as response:
                return response.read()
        except urllib.error.HTTPError as e:
            detail = e.read().decode(errors="replace")
            daily = e.code == 429 and "per day" in detail
            if e.code in (429, 500, 502, 503) and attempt < 4 and not daily:
                time.sleep(2 ** attempt * 5)
                continue
            fail(f"{url.split('?')[0]} answered {e.code}" + (" (daily quota: voiced turns are kept; run again later or raise the quota)" if daily else "") + f": {detail[:500]}")
    raise AssertionError


def voice_placeholder(text: str, voice: str, context: dict) -> bytes:
    seconds = 0.4 + len(text.split()) / WORDS_PER_SECOND
    return bytes(int(seconds * RATE) * 2)


def voice_gemini(text: str, voice: str, context: dict) -> bytes:
    key = os.environ.get("GEMINI_API_KEY") or fail("set GEMINI_API_KEY")
    body = {
        "contents": [{"role": "user", "parts": [
            {"text": text, **({"speech_metadata": {"style": GEMINI_STYLE}} if GEMINI_STYLE else {})}]}],
        "generationConfig": {
            "responseModalities": ["AUDIO"],
            "speechConfig": {"voiceConfig": {"voice": voice}},
        },
    }
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{GEMINI_MODEL}:generateContent"
    answer = json.loads(post(url, {"x-goog-api-key": key, "Content-Type": "application/json"}, body))
    try:
        part = answer["candidates"][0]["content"]["parts"][0]["inlineData"]
    except (KeyError, IndexError):
        fail(f"Gemini returned no audio: {json.dumps(answer)[:500]}")
    mime = part.get("mimeType", "")
    if not (mime.startswith("audio/wav") or mime.startswith("audio/l16")):
        fail(f"unexpected audio format '{mime}'")
    return base64.b64decode(part["data"])


def voice_elevenlabs(text: str, voice: str, context: dict) -> bytes:
    key = os.environ.get("ELEVENLABS_API_KEY") or fail("set ELEVENLABS_API_KEY")
    if not voice or voice.startswith("$"):
        fail("set ELEVENLABS_VOICE_A and ELEVENLABS_VOICE_B to voice IDs")
    body = {"text": text, "model_id": ELEVENLABS_MODEL,
            "previous_text": context.get("previous", ""), "next_text": context.get("next", "")}
    url = f"https://api.elevenlabs.io/v1/text-to-speech/{voice}?output_format=pcm_{RATE}"
    return post(url, {"xi-api-key": key, "Content-Type": "application/json"}, body)


PROVIDERS = {"placeholder": voice_placeholder, "gemini": voice_gemini, "elevenlabs": voice_elevenlabs}
SETTINGS = {"placeholder": str(WORDS_PER_SECOND), "gemini": f"{GEMINI_MODEL}|{GEMINI_STYLE}",
            "elevenlabs": ELEVENLABS_MODEL}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("episode")
    parser.add_argument("--provider", default=os.environ.get("TTS", "placeholder"), choices=PROVIDERS)
    args = parser.parse_args()

    voices = series()["voices"].get(args.provider, {"A": "A", "B": "B"})
    voices = {host: os.path.expandvars(name) for host, name in voices.items()}
    rules = lexicon()
    data = script(args.episode)
    build = build_dir(args.episode)
    audio_dir = build / "public" / "audio"
    audio_dir.mkdir(parents=True, exist_ok=True)

    flat = [(segment, index, turn) for segment in data["segments"]
            for index, turn in enumerate(segment.get("turns", []))]
    result, made = [], 0
    for position, (segment, index, turn) in enumerate(flat):
        text = spoken(turn["text"], rules)
        voice = voices[turn["speaker"]]
        digest = hashlib.sha256(f"{args.provider}|{SETTINGS[args.provider]}|{voice}|{text}".encode()).hexdigest()[:20]
        path = audio_dir / f"{digest}.wav"
        if not path.exists():
            context = {"previous": flat[position - 1][2]["text"] if position else "",
                       "next": flat[position + 1][2]["text"] if position + 1 < len(flat) else ""}
            write_wav(path, PROVIDERS[args.provider](text, voice, context))
            made += 1
            print(f"  voiced {segment['id']}[{index}] ({turn['speaker']}, {seconds_of(path):.1f}s)")
        result.append({"segment": segment["id"], "index": index, "file": f"audio/{path.name}",
                       "seconds": round(seconds_of(path), 3)})

    (build / "audio.json").write_text(json.dumps({"provider": args.provider, "turns": result}, indent=2))
    total = sum(turn["seconds"] for turn in result)
    print(f"{args.episode}: {len(result)} turns, {made} voiced now, {total / 60:.1f} min of speech "
          f"({args.provider}) -> {(build / 'audio.json').relative_to(REPO)}")


if __name__ == "__main__":
    main()
