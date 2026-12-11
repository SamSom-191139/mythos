from __future__ import annotations

import hashlib
import json
import logging
import os
import re
import shutil
import subprocess
import tempfile
import wave
from dataclasses import dataclass
from pathlib import Path
from typing import Callable, Dict, List, Optional, Tuple

import httpx

from cue_builder import (
    RawSegment,
    WordTiming,
    build_english_cues,
    cues_to_srt,
    cues_to_vtt,
)
from translator import translate_cues_to_arabic

logger = logging.getLogger("mythos.subtitle_worker")


@dataclass
class PipelineResult:
    cache_key: str
    detected_language: str
    cues_count: int
    en_srt_path: Path
    en_vtt_path: Path
    ar_srt_path: Path
    ar_vtt_path: Path


def build_cache_key(
    tmdb_id: int,
    media_type: str,
    season: int,
    episode: int,
    stream_url: str,
) -> str:
    if tmdb_id > 0:
        return f"{media_type.lower()}_{tmdb_id}_s{season}_e{episode}"
    digest = hashlib.sha1(stream_url.encode("utf-8")).hexdigest()[:16]
    return f"url_{digest}"


def check_cached_subtitles(cache_dir: Path, cache_key: str) -> Optional[PipelineResult]:
    folder = cache_dir / cache_key
    en_srt = folder / "en.srt"
    en_vtt = folder / "en.vtt"
    ar_srt = folder / "ar.srt"
    ar_vtt = folder / "ar.vtt"
    meta_file = folder / "meta.json"
    if en_srt.exists() and en_vtt.exists() and ar_srt.exists() and ar_vtt.exists() and meta_file.exists():
        ar_text = ar_srt.read_text(encoding="utf-8", errors="ignore")
        if not re.search(r"[\u0600-\u06FF]", ar_text):
            return None
        meta = json.loads(meta_file.read_text(encoding="utf-8"))
        return PipelineResult(
            cache_key=cache_key,
            detected_language=meta.get("detected_language", "auto"),
            cues_count=int(meta.get("cues_count", 0)),
            en_srt_path=en_srt,
            en_vtt_path=en_vtt,
            ar_srt_path=ar_srt,
            ar_vtt_path=ar_vtt,
        )
    return None


def _resolve_ffmpeg_bin() -> str:
    found = shutil.which("ffmpeg")
    if found:
        return found
    raise RuntimeError("ffmpeg binary not found on PATH. Install ffmpeg and ensure it is on PATH.")


def _build_http_headers(referer: str, user_agent: str) -> Dict[str, str]:
    headers = {
        "User-Agent": user_agent,
        "Accept": "*/*",
    }
    if referer:
        headers["Referer"] = referer
        from urllib.parse import urlparse
        parsed = urlparse(referer)
        if parsed.scheme and parsed.netloc:
            headers["Origin"] = f"{parsed.scheme}://{parsed.netloc}"
    return headers


def _extract_hls_via_httpx_pipe(
    ffmpeg_bin: str,
    m3u8_url: str,
    out_wav: Path,
    headers: Dict[str, str],
) -> Optional[str]:
    """Fallback for HLS streams with disguised extensions or strict TLS/headers."""
    from urllib.parse import urljoin

    with httpx.Client(headers=headers, follow_redirects=True, timeout=30.0) as client:
        resp = client.get(m3u8_url)
        if resp.status_code != 200:
            return f"HTTP {resp.status_code} fetching playlist"
        playlist_text = resp.text
        base_url = str(resp.url)

        # Handle master playlist -> prefer dedicated TYPE=AUDIO playlist if present, else first variant
        if "#EXT-X-STREAM-INF" in playlist_text or "#EXT-X-MEDIA:" in playlist_text:
            audio_uri = None
            for line in playlist_text.splitlines():
                s = line.strip()
                if s.startswith("#EXT-X-MEDIA:") and "TYPE=AUDIO" in s and 'URI="' in s:
                    candidate = s.split('URI="', 1)[1].split('"', 1)[0]
                    if "DEFAULT=YES" in s:
                        audio_uri = urljoin(base_url, candidate)
                        break
                    if audio_uri is None:
                        audio_uri = urljoin(base_url, candidate)

            variant_url = audio_uri
            if not variant_url:
                for line in playlist_text.splitlines():
                    s = line.strip()
                    if s and not s.startswith("#"):
                        variant_url = urljoin(base_url, s)
                        break
            if not variant_url:
                return "Empty master playlist"
            resp = client.get(variant_url)
            if resp.status_code != 200:
                return f"HTTP {resp.status_code} fetching variant playlist"
            playlist_text = resp.text
            base_url = str(resp.url)

        if "#EXT-X-KEY:" in playlist_text and "METHOD=NONE" not in playlist_text:
            return "HLS segments are encrypted (#EXT-X-KEY)"

        # Handle fMP4 init segment if present
        init_url = None
        for line in playlist_text.splitlines():
            s = line.strip()
            if s.startswith("#EXT-X-MAP:") and 'URI="' in s:
                uri_part = s.split('URI="', 1)[1].split('"', 1)[0]
                init_url = urljoin(base_url, uri_part)
                break

        seg_urls = [
            urljoin(base_url, line.strip())
            for line in playlist_text.splitlines()
            if line.strip() and not line.strip().startswith("#")
        ]
        if not seg_urls:
            return "No segments found in playlist"

        tmp_ts = out_wav.with_suffix(".ts")
        with tmp_ts.open("wb") as out_fh:
            if init_url:
                init_resp = client.get(init_url)
                if init_resp.status_code == 200:
                    out_fh.write(init_resp.content)
            for seg_url in seg_urls:
                seg_resp = client.get(seg_url)
                if seg_resp.status_code != 200:
                    return f"HTTP {seg_resp.status_code} fetching segment"
                data = seg_resp.content
                # Some anime CDNs prepend a fake PNG/GIF header before the 0x47 MPEG-TS sync byte
                if not init_url and data and data[0] != 0x47:
                    sync_idx = data.find(b"\x47", 0, 2048)
                    if sync_idx > 0:
                        data = data[sync_idx:]
                out_fh.write(data)

    cmd = [
        ffmpeg_bin, "-y", "-hide_banner", "-loglevel", "error",
        "-i", str(tmp_ts),
        "-vn",
        "-acodec", "pcm_s16le",
        "-ar", "16000",
        "-ac", "1",
        str(out_wav),
    ]
    proc = subprocess.run(cmd, capture_output=True, text=True, timeout=600)
    tmp_ts.unlink(missing_ok=True)
    if proc.returncode != 0 or not out_wav.exists() or out_wav.stat().st_size == 0:
        lines = [ln.strip() for ln in (proc.stderr or "").splitlines() if ln.strip()]
        return (lines[-1] if lines else "") or "ffmpeg failed on downloaded TS"
    return None


def extract_audio_16k_mono_wav(
    video_url: str,
    out_wav: Path,
    referer: str = "",
    user_agent: str = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
) -> None:
    """Extract 16kHz mono PCM WAV audio from a video URL or file using ffmpeg."""
    ffmpeg_bin = _resolve_ffmpeg_bin()
    is_http = video_url.startswith("http://") or video_url.startswith("https://")
    headers = _build_http_headers(referer, user_agent)

    cmd: List[str] = [ffmpeg_bin, "-y", "-hide_banner", "-loglevel", "error"]
    if is_http:
        headers_str = "\r\n".join(f"{k}: {v}" for k, v in headers.items()) + "\r\n"
        cmd.extend([
            "-headers", headers_str,
            "-allowed_extensions", "ALL",
            "-protocol_whitelist", "file,http,https,tcp,tls,crypto",
            "-reconnect", "1",
            "-reconnect_streamed", "1",
            "-reconnect_delay_max", "5",
        ])
    cmd.extend([
        "-i", video_url,
        "-vn",
        "-acodec", "pcm_s16le",
        "-ar", "16000",
        "-ac", "1",
        str(out_wav),
    ])
    proc = subprocess.run(cmd, capture_output=True, text=True, timeout=600)
    if proc.returncode == 0 and out_wav.exists() and out_wav.stat().st_size > 0:
        return

    full_err = (proc.stderr or "").strip()
    err_tail = full_err[-300:] or "empty output"
    if is_http and (
        ".m3u8" in video_url.lower()
        or "/playlist/" in video_url.lower()
        or "hls" in full_err.lower()
        or "extension" in full_err.lower()
    ):
        fallback_err = _extract_hls_via_httpx_pipe(ffmpeg_bin, video_url, out_wav, headers)
        if fallback_err is None and out_wav.exists() and out_wav.stat().st_size > 0:
            return
        err_tail = f"HLS fallback failed: {fallback_err}"

    raise RuntimeError(f"ffmpeg audio extraction failed: {err_tail}")


def split_wav_into_chunks(
    wav_path: Path,
    chunk_dir: Path,
    chunk_seconds: int = 600,
    overlap_seconds: int = 5,
) -> List[Tuple[Path, int]]:
    """
    Split a 16kHz mono WAV into ~10-minute chunks with small overlap.
    Returns list of (chunk_wav_path, offset_ms).
    """
    with wave.open(str(wav_path), "rb") as wf:
        frame_rate = wf.getframerate()
        total_frames = wf.getnframes()
        total_seconds = total_frames / float(frame_rate)

    if total_seconds <= chunk_seconds + overlap_seconds:
        return [(wav_path, 0)]

    ffmpeg_bin = _resolve_ffmpeg_bin()
    chunks: List[Tuple[Path, int]] = []
    start_sec = 0
    idx = 0
    step_sec = max(60, chunk_seconds - overlap_seconds)

    while start_sec < total_seconds:
        chunk_file = chunk_dir / f"chunk_{idx:03d}.wav"
        cmd = [
            ffmpeg_bin, "-y", "-hide_banner", "-loglevel", "error",
            "-ss", str(start_sec),
            "-t", str(chunk_seconds),
            "-i", str(wav_path),
            "-acodec", "copy",
            str(chunk_file),
        ]
        proc = subprocess.run(cmd, capture_output=True, text=True, timeout=180)
        if proc.returncode != 0 or not chunk_file.exists():
            raise RuntimeError(f"ffmpeg chunk split failed at {start_sec}s: {proc.stderr.strip()}")
        chunks.append((chunk_file, start_sec * 1000))
        if start_sec + chunk_seconds >= total_seconds:
            break
        start_sec += step_sec
        idx += 1

    return chunks


GROQ_TRANSLATIONS_URL = "https://api.groq.com/openai/v1/audio/translations"
MAX_GROQ_UPLOAD_BYTES = 24 * 1024 * 1024


def _prepare_groq_audio_file(wav_path: Path) -> Path:
    """Convert WAV chunk to 16kHz mono FLAC (or 64k MP3 if >24MB) for Groq upload."""
    ffmpeg_bin = _resolve_ffmpeg_bin()
    flac_path = wav_path.with_suffix(".flac")
    cmd = [
        ffmpeg_bin, "-y", "-hide_banner", "-loglevel", "error",
        "-i", str(wav_path),
        "-ar", "16000",
        "-ac", "1",
        "-c:a", "flac",
        str(flac_path),
    ]
    proc = subprocess.run(cmd, capture_output=True, text=True, timeout=180)
    if proc.returncode == 0 and flac_path.exists() and 0 < flac_path.stat().st_size <= MAX_GROQ_UPLOAD_BYTES:
        return flac_path

    mp3_path = wav_path.with_suffix(".mp3")
    cmd_mp3 = [
        ffmpeg_bin, "-y", "-hide_banner", "-loglevel", "error",
        "-i", str(wav_path),
        "-ar", "16000",
        "-ac", "1",
        "-b:a", "64k",
        str(mp3_path),
    ]
    proc_mp3 = subprocess.run(cmd_mp3, capture_output=True, text=True, timeout=180)
    if proc_mp3.returncode == 0 and mp3_path.exists() and mp3_path.stat().st_size > 0:
        return mp3_path
    return wav_path


def _parse_groq_verbose_segments(data: dict, offset_ms: int) -> List[RawSegment]:
    """Parse Groq verbose_json response segments into offset-adjusted RawSegment items."""
    out: List[RawSegment] = []
    for seg in data.get("segments") or []:
        text = (seg.get("text") or "").strip()
        if not text:
            continue
        abs_start = int(round(float(seg.get("start", 0.0)) * 1000)) + offset_ms
        abs_end = int(round(float(seg.get("end", 0.0)) * 1000)) + offset_ms
        words = None
        raw_words = seg.get("words")
        if isinstance(raw_words, list) and raw_words:
            words = [
                WordTiming(
                    start_ms=int(round(float(w.get("start", 0.0)) * 1000)) + offset_ms,
                    end_ms=int(round(float(w.get("end", 0.0)) * 1000)) + offset_ms,
                    text=str(w.get("word") or ""),
                )
                for w in raw_words
            ]
        out.append(RawSegment(start_ms=abs_start, end_ms=abs_end, text=text, words=words))
    return out


def _transcribe_chunks_groq(
    chunks: List[Tuple[Path, int]],
    on_progress: Optional[Callable[[int, str], None]] = None,
) -> Tuple[List[RawSegment], str]:
    api_key = os.getenv("GROQ_API_KEY", "").strip()
    if not api_key:
        raise RuntimeError("GROQ_API_KEY is not set on the worker server.")

    model_name = os.getenv("GROQ_WHISPER_MODEL", "whisper-large-v3").strip() or "whisper-large-v3"
    merged_segments: List[RawSegment] = []
    detected_language = "auto"

    with httpx.Client(timeout=180.0) as client:
        for idx, (chunk_path, offset_ms) in enumerate(chunks):
            if on_progress:
                pct = 20 + int(45 * (idx / max(1, len(chunks))))
                on_progress(pct, f"Transcribing chunk {idx + 1}/{len(chunks)} via Groq ({model_name})...")

            upload_path = _prepare_groq_audio_file(chunk_path)
            mime = "audio/flac" if upload_path.suffix == ".flac" else (
                "audio/mpeg" if upload_path.suffix == ".mp3" else "audio/wav"
            )
            with upload_path.open("rb") as fh:
                resp = client.post(
                    GROQ_TRANSLATIONS_URL,
                    headers={"Authorization": f"Bearer {api_key}"},
                    files={"file": (upload_path.name, fh, mime)},
                    data={
                        "model": model_name,
                        "response_format": "verbose_json",
                        "temperature": "0",
                    },
                )
            if resp.status_code != 200:
                raise RuntimeError(f"Groq audio API error {resp.status_code}: {resp.text[:300]}")

            data = resp.json()
            if idx == 0 and data.get("language"):
                detected_language = str(data["language"])

            chunk_segments = _parse_groq_verbose_segments(data, offset_ms)
            for seg in chunk_segments:
                # Deduplicate overlap region from previous chunk
                if merged_segments and seg.start_ms < merged_segments[-1].end_ms - 250:
                    continue
                merged_segments.append(seg)

    return merged_segments, detected_language


def run_audio_subtitle_pipeline(
    stream_url: str,
    referer: str,
    tmdb_id: int,
    media_type: str,
    season: int,
    episode: int,
    gemini_api_key: Optional[str] = None,
    cache_dir: Optional[Path] = None,
    on_progress: Optional[Callable[[int, str], None]] = None,
) -> PipelineResult:
    cache_root = cache_dir or Path(os.getenv("SUBTITLE_CACHE_DIR", "./cache"))
    cache_root.mkdir(parents=True, exist_ok=True)
    cache_key = build_cache_key(tmdb_id, media_type, season, episode, stream_url)

    cached = check_cached_subtitles(cache_root, cache_key)
    if cached:
        if on_progress:
            on_progress(100, "Loaded cached subtitles")
        return cached

    with tempfile.TemporaryDirectory(prefix="mythos_sub_") as tmp:
        tmp_dir = Path(tmp)
        wav_path = tmp_dir / "audio_16k.wav"

        if on_progress:
            on_progress(5, "Extracting 16kHz mono audio with ffmpeg...")
        extract_audio_16k_mono_wav(stream_url, wav_path, referer=referer)

        if on_progress:
            on_progress(15, "Splitting audio into chunks...")
        chunk_secs = int(os.getenv("AUDIO_CHUNK_SECONDS", "600"))
        overlap_secs = int(os.getenv("AUDIO_CHUNK_OVERLAP_SECONDS", "5"))
        chunks = split_wav_into_chunks(wav_path, tmp_dir, chunk_seconds=chunk_secs, overlap_seconds=overlap_secs)

        raw_segments, detected_lang = _transcribe_chunks_groq(chunks, on_progress=on_progress)

        if on_progress:
            on_progress(68, "Building timed English cues...")
        en_cues = build_english_cues(raw_segments)
        if not en_cues:
            raise RuntimeError("No speech segments detected in audio.")

        def on_tr_progress(done: int, total: int) -> None:
            if on_progress:
                pct = 70 + int(25 * (done / max(1, total)))
                on_progress(pct, f"Translating to Modern Standard Arabic ({done}/{total})...")

        ar_cues = translate_cues_to_arabic(
            en_cues,
            batch_size=40,
            gemini_api_key=gemini_api_key,
            on_progress=on_tr_progress,
        )

        out_dir = cache_root / cache_key
        out_dir.mkdir(parents=True, exist_ok=True)

        en_srt_path = out_dir / "en.srt"
        en_vtt_path = out_dir / "en.vtt"
        ar_srt_path = out_dir / "ar.srt"
        ar_vtt_path = out_dir / "ar.vtt"

        en_srt_path.write_text(cues_to_srt(en_cues), encoding="utf-8")
        en_vtt_path.write_text(cues_to_vtt(en_cues), encoding="utf-8")
        ar_srt_path.write_text(cues_to_srt(ar_cues), encoding="utf-8")
        ar_vtt_path.write_text(cues_to_vtt(ar_cues), encoding="utf-8")

        (out_dir / "meta.json").write_text(
            json.dumps(
                {
                    "cache_key": cache_key,
                    "tmdb_id": tmdb_id,
                    "media_type": media_type,
                    "season": season,
                    "episode": episode,
                    "detected_language": detected_lang,
                    "cues_count": len(ar_cues),
                },
                ensure_ascii=False,
                indent=2,
            ),
            encoding="utf-8",
        )

        if on_progress:
            on_progress(100, "Done")

        return PipelineResult(
            cache_key=cache_key,
            detected_language=detected_lang,
            cues_count=len(ar_cues),
            en_srt_path=en_srt_path,
            en_vtt_path=en_vtt_path,
            ar_srt_path=ar_srt_path,
            ar_vtt_path=ar_vtt_path,
        )
