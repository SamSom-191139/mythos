from __future__ import annotations

import json
import os
import re
from typing import Callable, Dict, List, Optional
import urllib.parse

import httpx

from cue_builder import SubtitleCue, wrap_lines

MSA_SYSTEM_PROMPT = (
    "Translate each English subtitle cue into natural Modern Standard Arabic (الفصحى) "
    "suitable for subtitles: concise, keep character names and terms consistent, no added notes or explanations. "
    "Never return SRT format or timestamps. Return ONLY a valid JSON array of objects with exact keys "
    '\"index\" (integer) and \"text\" (string), matching the exact same count and indexes as the input array.'
)


def _validate_translation_payload(raw_json: str, expected_indexes: List[int]) -> Optional[Dict[int, str]]:
    """Validate that model output is a JSON array with exact matching count and indexes."""
    cleaned = raw_json.strip()
    if cleaned.startswith("```"):
        cleaned = re.sub(r"^```(?:json)?\s*", "", cleaned)
        cleaned = re.sub(r"\s*```$", "", cleaned)
    # Extract JSON array if LLM wrapped it in brief prose
    start_arr = cleaned.find("[")
    end_arr = cleaned.rfind("]")
    if start_arr != -1 and end_arr > start_arr:
        cleaned = cleaned[start_arr : end_arr + 1]
    try:
        parsed = json.loads(cleaned)
    except json.JSONDecodeError:
        return None
    if not isinstance(parsed, list) or len(parsed) != len(expected_indexes):
        return None
    mapping: Dict[int, str] = {}
    for item in parsed:
        if not isinstance(item, dict):
            return None
        idx = item.get("index")
        txt = item.get("text")
        if isinstance(idx, str) and idx.strip().isdigit():
            idx = int(idx.strip())
        if not isinstance(idx, int) or not isinstance(txt, str):
            return None
        mapping[idx] = txt.strip()
    if set(mapping.keys()) != set(expected_indexes):
        return None
    return mapping


def _translate_batch_gemini(
    client: httpx.Client,
    batch: List[SubtitleCue],
    context_cues: List[SubtitleCue],
    api_key: str,
    model: str,
) -> Optional[Dict[int, str]]:
    payload_cues = [{"index": c.index, "text": c.text} for c in batch]
    ctx_cues = [{"index": c.index, "text": c.text} for c in context_cues]
    user_msg = (
        f"Previous context cues (do NOT translate or include in output):\n{json.dumps(ctx_cues, ensure_ascii=False)}\n\n"
        f"Cues to translate:\n{json.dumps(payload_cues, ensure_ascii=False)}"
    )
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={api_key}"
    body = {
        "systemInstruction": {"parts": [{"text": MSA_SYSTEM_PROMPT}]},
        "contents": [{"parts": [{"text": user_msg}]}],
        "generationConfig": {"responseMimeType": "application/json", "temperature": 0.2},
    }
    resp = client.post(url, json=body, timeout=45.0)
    if resp.status_code != 200:
        return None
    data = resp.json()
    text = (
        data.get("candidates", [{}])[0]
        .get("content", {})
        .get("parts", [{}])[0]
        .get("text", "")
    )
    return _validate_translation_payload(text, [c.index for c in batch])


def _translate_batch_openai(
    client: httpx.Client,
    batch: List[SubtitleCue],
    context_cues: List[SubtitleCue],
    api_key: str,
    base_url: str,
    model: str,
) -> Optional[Dict[int, str]]:
    payload_cues = [{"index": c.index, "text": c.text} for c in batch]
    ctx_cues = [{"index": c.index, "text": c.text} for c in context_cues]
    user_msg = (
        f"Previous context cues (do NOT translate or include in output):\n{json.dumps(ctx_cues, ensure_ascii=False)}\n\n"
        f"Cues to translate:\n{json.dumps(payload_cues, ensure_ascii=False)}"
    )
    url = f"{base_url.rstrip('/')}/chat/completions"
    headers = {"Authorization": f"Bearer {api_key}", "Content-Type": "application/json"}
    body = {
        "model": model,
        "temperature": 0.2,
        "messages": [
            {"role": "system", "content": MSA_SYSTEM_PROMPT},
            {"role": "user", "content": user_msg},
        ],
    }
    resp = client.post(url, headers=headers, json=body, timeout=45.0)
    if resp.status_code != 200:
        return None
    text = resp.json().get("choices", [{}])[0].get("message", {}).get("content", "")
    return _validate_translation_payload(text, [c.index for c in batch])


def _translate_batch_google_free(client: httpx.Client, batch: List[SubtitleCue]) -> Optional[Dict[int, str]]:
    delimiter = "\n###\n"
    joined = delimiter.join(c.text.replace("\n", " ") for c in batch)
    url = (
        "https://translate.googleapis.com/translate_a/single"
        f"?client=gtx&sl=en&tl=ar&dt=t&q={urllib.parse.quote(joined)}"
    )
    resp = client.get(url, headers={"User-Agent": "Mozilla/5.0"}, timeout=20.0)
    if resp.status_code != 200:
        return None
    arr = resp.json()[0]
    merged = "".join(part[0] for part in arr if part and part[0])
    pieces = re.split(r"\s*###\s*", merged)
    if len(pieces) != len(batch):
        return None
    return {batch[i].index: pieces[i].strip() for i in range(len(batch))}


def translate_cues_to_arabic(
    cues: List[SubtitleCue],
    batch_size: int = 40,
    gemini_api_key: Optional[str] = None,
    on_progress: Optional[Callable[[int, int], None]] = None,
) -> List[SubtitleCue]:
    """
    Translate English SubtitleCues to Modern Standard Arabic cue-by-cue while preserving
    original start_ms and end_ms timestamps. Retries mismatched batches and splits if needed.
    """
    if not cues:
        return []

    batch_size = max(30, min(50, batch_size))
    gem_key = (gemini_api_key or os.getenv("GEMINI_API_KEY", "")).strip()
    gem_model = os.getenv("GEMINI_MODEL", "gemini-2.5-flash").strip()
    oai_key = os.getenv("OPENAI_API_KEY", "").strip()
    oai_base = os.getenv("OPENAI_BASE_URL", "https://api.openai.com/v1").strip()
    oai_model = os.getenv("OPENAI_MODEL", "gpt-4o-mini").strip()
    if not oai_key:
        groq_key = os.getenv("GROQ_API_KEY", "").strip()
        if groq_key:
            oai_key = groq_key
            oai_base = "https://api.groq.com/openai/v1"
            oai_model = os.getenv("GROQ_LLM_MODEL", "openai/gpt-oss-120b").strip()
            if oai_model == "llama-3.3-70b-versatile":
                oai_model = "openai/gpt-oss-120b"

    translated_map: Dict[int, str] = {}

    with httpx.Client() as client:
        def process_chunk(chunk: List[SubtitleCue], ctx: List[SubtitleCue]) -> None:
            expected = [c.index for c in chunk]
            for _attempt in range(3):
                res: Optional[Dict[int, str]] = None
                if gem_key:
                    res = _translate_batch_gemini(client, chunk, ctx, gem_key, gem_model)
                if res is None and oai_key:
                    res = _translate_batch_openai(client, chunk, ctx, oai_key, oai_base, oai_model)
                    if res is None and "api.groq.com" in oai_base and oai_model != "openai/gpt-oss-20b":
                        res = _translate_batch_openai(client, chunk, ctx, oai_key, oai_base, "openai/gpt-oss-20b")
                if res is None:
                    res = _translate_batch_google_free(client, chunk)
                if res is not None and set(res.keys()) == set(expected):
                    translated_map.update(res)
                    return

            # Split chunk in half on persistent validation failure, or fallback per-cue
            if len(chunk) > 1:
                mid = len(chunk) // 2
                process_chunk(chunk[:mid], ctx)
                process_chunk(chunk[mid:], (ctx + chunk[:mid])[-5:])
            else:
                res = _translate_batch_google_free(client, chunk)
                if res and chunk[0].index in res:
                    translated_map[chunk[0].index] = res[chunk[0].index]

        total = len(cues)
        for start in range(0, total, batch_size):
            batch = cues[start : start + batch_size]
            context_cues = cues[max(0, start - 5) : start]
            process_chunk(batch, context_cues)
            if on_progress:
                on_progress(min(start + len(batch), total), total)

    arabic_count = sum(
        1 for v in translated_map.values() if re.search(r"[\u0600-\u06FF]", v or "")
    )
    if cues and arabic_count == 0:
        raise RuntimeError("Arabic translation failed for all cues (LLM and fallback returned no Arabic text).")

    return [
        SubtitleCue(
            index=c.index,
            start_ms=c.start_ms,
            end_ms=c.end_ms,
            text=wrap_lines(translated_map.get(c.index) or c.text, max_chars=42, max_lines=2),
        )
        for c in cues
    ]
