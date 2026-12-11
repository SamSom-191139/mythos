import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from cue_builder import RawSegment, SubtitleCue, WordTiming, build_english_cues, cues_to_srt, cues_to_vtt, wrap_lines
from pipeline import _parse_groq_verbose_segments, build_cache_key, check_cached_subtitles
from translator import _validate_translation_payload


def test_wrap_lines_respects_42_chars_and_2_lines():
    long_text = "This is a much longer sentence that definitely needs to wrap cleanly across two subtitle lines"
    wrapped = wrap_lines(long_text)
    lines = wrapped.split("\n")
    assert len(lines) <= 2
    assert len(lines[0]) <= 42


def test_build_english_cues_splits_and_merges():
    # Segment > 7s with word timings must split BEFORE translation
    words = [
        WordTiming(0, 2000, "First"),
        WordTiming(2000, 4000, "part"),
        WordTiming(4000, 6000, "of"),
        WordTiming(6000, 9000, "speech"),
        WordTiming(9000, 11000, "continues"),
    ]
    cues = build_english_cues([
        RawSegment(0, 11000, "First part of speech continues", words=words),
        RawSegment(11200, 11700, "Short"),
        RawSegment(11800, 12300, "reply."),
    ])
    assert len(cues) >= 2
    for c in cues:
        assert 1000 <= (c.end_ms - c.start_ms) <= 7000
    # The two tiny 500ms adjacent segments should merge
    assert "Short reply." in cues[-1].text


def test_srt_and_vtt_formatting():
    cues = [SubtitleCue(1, 1500, 4250, "Hello world")]
    srt = cues_to_srt(cues)
    vtt = cues_to_vtt(cues)
    assert "00:00:01,500 --> 00:00:04,250" in srt
    assert vtt.startswith("WEBVTT")
    assert "00:00:01.500 --> 00:00:04.250" in vtt


def test_validate_translation_payload_rejects_mismatched_indexes():
    bad = json.dumps([{"index": 1, "text": "مرحبا"}])
    assert _validate_translation_payload(bad, [1, 2]) is None
    wrong_idx = json.dumps([{"index": 1, "text": "أ"}, {"index": 3, "text": "ب"}])
    assert _validate_translation_payload(wrong_idx, [1, 2]) is None
    good = json.dumps([{"index": 1, "text": "مرحبا"}, {"index": 2, "text": "أهلا"}])
    assert _validate_translation_payload(good, [1, 2]) == {1: "مرحبا", 2: "أهلا"}


def test_cache_lookup(tmp_path: Path):
    key = build_cache_key(260506, "TV", 1, 1, "https://example.com/ep1.m3u8")
    folder = tmp_path / key
    folder.mkdir(parents=True)
    for name in ("en.srt", "en.vtt", "ar.srt", "ar.vtt"):
        text = "مرحبا" if name.startswith("ar") else "test"
        (folder / name).write_text(f"1\n00:00:01,000 --> 00:00:02,000\n{text}\n", encoding="utf-8")
    (folder / "meta.json").write_text(json.dumps({"detected_language": "ja", "cues_count": 1}), encoding="utf-8")
    cached = check_cached_subtitles(tmp_path, key)
    assert cached is not None
    assert cached.detected_language == "ja"
    assert cached.cues_count == 1

    # English-only ar.srt should be invalidated so it re-translates
    (folder / "ar.srt").write_text("1\n00:00:01,000 --> 00:00:02,000\nEnglish only\n", encoding="utf-8")
    assert check_cached_subtitles(tmp_path, key) is None


def test_parse_groq_verbose_segments_applies_offset():
    payload = {
        "language": "ja",
        "segments": [
            {
                "start": 1.25,
                "end": 3.5,
                "text": " Hello there ",
                "words": [
                    {"start": 1.25, "end": 2.0, "word": "Hello"},
                    {"start": 2.1, "end": 3.5, "word": "there"},
                ],
            }
        ],
    }
    segs = _parse_groq_verbose_segments(payload, offset_ms=600_000)
    assert len(segs) == 1
    assert segs[0].start_ms == 601_250
    assert segs[0].end_ms == 603_500
    assert segs[0].text == "Hello there"
    assert segs[0].words is not None
    assert segs[0].words[0].start_ms == 601_250
