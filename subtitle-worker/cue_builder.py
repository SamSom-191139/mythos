from __future__ import annotations

from dataclasses import dataclass
from typing import Iterable, List, Optional


@dataclass
class WordTiming:
    start_ms: int
    end_ms: int
    text: str


@dataclass
class RawSegment:
    start_ms: int
    end_ms: int
    text: str
    words: Optional[List[WordTiming]] = None


@dataclass
class SubtitleCue:
    index: int
    start_ms: int
    end_ms: int
    text: str


MAX_LINE_CHARS = 42
MAX_LINES = 2
MIN_CUE_MS = 1000
MAX_CUE_MS = 7000


def wrap_lines(text: str, max_chars: int = MAX_LINE_CHARS, max_lines: int = MAX_LINES) -> str:
    """Wrap cue text cleanly into at most `max_lines` lines of ~`max_chars` characters."""
    words = " ".join(text.strip().split()).split(" ")
    if not words or words == [""]:
        return ""
    lines: List[str] = []
    current = ""
    for w in words:
        candidate = f"{current} {w}".strip() if current else w
        if len(candidate) <= max_chars or not current:
            current = candidate
        else:
            lines.append(current)
            current = w
            if len(lines) == max_lines - 1:
                break
    # Append remaining words if we hit max_lines - 1 early
    consumed_words = sum(len(l.split()) for l in lines)
    if consumed_words < len(words):
        tail = " ".join(words[consumed_words:])
        if len(lines) < max_lines:
            lines.append(tail)
        else:
            lines[-1] = f"{lines[-1]} {tail}".strip()
    return "\n".join(lines[:max_lines])


def _split_long_segment(seg: RawSegment) -> List[RawSegment]:
    """Split segments longer than MAX_CUE_MS or >84 chars before translation."""
    clean = " ".join(seg.text.strip().split())
    if not clean:
        return []
    duration = seg.end_ms - seg.start_ms
    if duration <= MAX_CUE_MS and len(clean) <= MAX_LINE_CHARS * MAX_LINES:
        return [RawSegment(seg.start_ms, seg.end_ms, clean, seg.words)]

    # Prefer word-level splitting when word timings exist
    if seg.words and len(seg.words) >= 2:
        out: List[RawSegment] = []
        bucket: List[WordTiming] = []
        for wt in seg.words:
            w_text = wt.text.strip()
            if not w_text:
                continue
            if not bucket:
                bucket.append(wt)
                continue
            cand_text = " ".join(b.text.strip() for b in bucket) + " " + w_text
            cand_dur = wt.end_ms - bucket[0].start_ms
            if cand_dur > MAX_CUE_MS or len(cand_text) > MAX_LINE_CHARS * MAX_LINES:
                out.append(
                    RawSegment(
                        start_ms=bucket[0].start_ms,
                        end_ms=max(bucket[-1].end_ms, bucket[0].start_ms + MIN_CUE_MS),
                        text=" ".join(b.text.strip() for b in bucket),
                    )
                )
                bucket = [wt]
            else:
                bucket.append(wt)
        if bucket:
            out.append(
                RawSegment(
                    start_ms=bucket[0].start_ms,
                    end_ms=max(bucket[-1].end_ms, bucket[0].start_ms + MIN_CUE_MS),
                    text=" ".join(b.text.strip() for b in bucket),
                )
            )
        return out

    # Fallback proportional text/time split
    words = clean.split(" ")
    parts_count = max(2, (duration + MAX_CUE_MS - 1) // MAX_CUE_MS, (len(clean) + 83) // 84)
    chunk_size = max(1, (len(words) + parts_count - 1) // parts_count)
    out = []
    total_chars = max(1, len(clean))
    cursor_ms = seg.start_ms
    for i in range(0, len(words), chunk_size):
        sub_text = " ".join(words[i : i + chunk_size])
        frac = len(sub_text) / total_chars
        sub_dur = max(MIN_CUE_MS, int(duration * frac))
        sub_end = seg.end_ms if i + chunk_size >= len(words) else min(seg.end_ms, cursor_ms + sub_dur)
        if sub_end <= cursor_ms:
            sub_end = cursor_ms + MIN_CUE_MS
        out.append(RawSegment(cursor_ms, sub_end, sub_text))
        cursor_ms = sub_end
    return out


def build_english_cues(segments: Iterable[RawSegment]) -> List[SubtitleCue]:
    """
    Normalize raw Whisper segments into well-timed English cues:
    - Split segments exceeding 7s or 2x42 chars
    - Merge tiny (<1s) adjacent segments when combined <=7s and <=84 chars
    - Clamp minimum duration to 1s without overlapping the next cue
    """
    split_list: List[RawSegment] = []
    for seg in segments:
        split_list.extend(_split_long_segment(seg))

    if not split_list:
        return []

    merged: List[RawSegment] = []
    for seg in split_list:
        if not merged:
            merged.append(seg)
            continue
        prev = merged[-1]
        prev_dur = prev.end_ms - prev.start_ms
        gap = seg.start_ms - prev.end_ms
        combined_text = f"{prev.text} {seg.text}".strip()
        combined_dur = seg.end_ms - prev.start_ms
        if (
            (prev_dur < MIN_CUE_MS or (seg.end_ms - seg.start_ms) < MIN_CUE_MS)
            and gap <= 600
            and combined_dur <= MAX_CUE_MS
            and len(combined_text) <= MAX_LINE_CHARS * MAX_LINES
        ):
            merged[-1] = RawSegment(prev.start_ms, seg.end_ms, combined_text)
        else:
            merged.append(seg)

    cues: List[SubtitleCue] = []
    for i, seg in enumerate(merged):
        start_ms = max(0, seg.start_ms)
        end_ms = max(start_ms + MIN_CUE_MS, seg.end_ms)
        if end_ms - start_ms > MAX_CUE_MS:
            end_ms = start_ms + MAX_CUE_MS
        if i + 1 < len(merged):
            next_start = max(0, merged[i + 1].start_ms)
            if end_ms > next_start and next_start > start_ms + 300:
                end_ms = next_start
        wrapped = wrap_lines(seg.text)
        if wrapped:
            cues.append(SubtitleCue(index=len(cues) + 1, start_ms=start_ms, end_ms=end_ms, text=wrapped))
    return cues


def format_timestamp(ms: int, vtt: bool = False) -> str:
    ms = max(0, int(ms))
    hours = ms // 3_600_000
    minutes = (ms % 3_600_000) // 60_000
    seconds = (ms % 60_000) // 1000
    millis = ms % 1000
    sep = "." if vtt else ","
    return f"{hours:02d}:{minutes:02d}:{seconds:02d}{sep}{millis:03d}"


def cues_to_srt(cues: List[SubtitleCue]) -> str:
    blocks = []
    for c in cues:
        blocks.append(f"{c.index}\n{format_timestamp(c.start_ms, vtt=False)} --> {format_timestamp(c.end_ms, vtt=False)}\n{c.text}")
    return "\n\n".join(blocks) + ("\n" if blocks else "")


def cues_to_vtt(cues: List[SubtitleCue]) -> str:
    blocks = ["WEBVTT", ""]
    for c in cues:
        blocks.append(f"{format_timestamp(c.start_ms, vtt=True)} --> {format_timestamp(c.end_ms, vtt=True)}\n{c.text}\n")
    return "\n".join(blocks)
