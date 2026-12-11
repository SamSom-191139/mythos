from __future__ import annotations

import logging
import os
import threading
import uuid
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from typing import Dict, Optional

from dotenv import load_dotenv
from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import FileResponse
from pydantic import BaseModel

from pipeline import PipelineResult, build_cache_key, check_cached_subtitles, run_audio_subtitle_pipeline

load_dotenv()

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(name)s: %(message)s",
)
logger = logging.getLogger("mythos.server")

CACHE_DIR = Path(os.getenv("SUBTITLE_CACHE_DIR", "./cache"))
CACHE_DIR.mkdir(parents=True, exist_ok=True)

app = FastAPI(title="Mythos Audio Subtitle Worker", version="1.0.0")
executor = ThreadPoolExecutor(max_workers=2)


class JobRequest(BaseModel):
    stream_url: str
    referer: str = ""
    tmdb_id: int = 0
    media_type: str = "TV"
    season: int = 1
    episode: int = 1
    gemini_api_key: Optional[str] = None


class JobState(BaseModel):
    job_id: str
    cache_key: str
    status: str  # queued | running | completed | failed
    progress: int = 0
    stage: str = "Queued"
    error: Optional[str] = None
    detected_language: Optional[str] = None
    cues_count: int = 0
    ar_srt_url: Optional[str] = None
    ar_vtt_url: Optional[str] = None
    en_srt_url: Optional[str] = None
    en_vtt_url: Optional[str] = None


_jobs: Dict[str, JobState] = {}
_job_requests: Dict[str, JobRequest] = {}
_lock = threading.Lock()


def _populate_urls(state: JobState, res: PipelineResult, base_url: str) -> None:
    prefix = f"{base_url.rstrip('/')}/api/subtitles/cache/{res.cache_key}"
    state.status = "completed"
    state.progress = 100
    state.stage = "Completed"
    state.error = None
    state.detected_language = res.detected_language
    state.cues_count = res.cues_count
    state.ar_srt_url = f"{prefix}/ar.srt"
    state.ar_vtt_url = f"{prefix}/ar.vtt"
    state.en_srt_url = f"{prefix}/en.srt"
    state.en_vtt_url = f"{prefix}/en.vtt"


def _run_job(job_id: str, req: JobRequest, base_url: str) -> None:
    with _lock:
        state = _jobs[job_id]
        state.status = "running"
        state.progress = 2
        state.stage = "Starting..."
        state.error = None

    def on_progress(pct: int, stage: str) -> None:
        with _lock:
            if job_id in _jobs:
                _jobs[job_id].progress = pct
                _jobs[job_id].stage = stage

    try:
        res = run_audio_subtitle_pipeline(
            stream_url=req.stream_url,
            referer=req.referer,
            tmdb_id=req.tmdb_id,
            media_type=req.media_type,
            season=req.season,
            episode=req.episode,
            gemini_api_key=req.gemini_api_key,
            cache_dir=CACHE_DIR,
            on_progress=on_progress,
        )
        with _lock:
            _populate_urls(_jobs[job_id], res, base_url)
    except Exception as exc:
        logger.exception("Subtitle job %s failed", job_id)
        with _lock:
            _jobs[job_id].status = "failed"
            _jobs[job_id].stage = "Failed"
            _jobs[job_id].error = str(exc)


@app.get("/health")
def health() -> dict:
    return {"status": "ok"}


@app.post("/api/subtitles/jobs", response_model=JobState)
def enqueue_job(req: JobRequest, request: Request) -> JobState:
    base_url = str(request.base_url).rstrip("/")
    cache_key = build_cache_key(req.tmdb_id, req.media_type, req.season, req.episode, req.stream_url)
    cached = check_cached_subtitles(CACHE_DIR, cache_key)
    job_id = str(uuid.uuid4())[:12]

    state = JobState(job_id=job_id, cache_key=cache_key, status="queued", progress=0, stage="Queued")
    if cached:
        _populate_urls(state, cached, base_url)
        with _lock:
            _jobs[job_id] = state
            _job_requests[job_id] = req
        return state

    with _lock:
        # Reuse active job if same cache_key is already running/queued
        for existing in _jobs.values():
            if existing.cache_key == cache_key and existing.status in ("queued", "running"):
                return existing
        _jobs[job_id] = state
        _job_requests[job_id] = req

    executor.submit(_run_job, job_id, req, base_url)
    return state


@app.get("/api/subtitles/jobs/{job_id}", response_model=JobState)
def get_job(job_id: str) -> JobState:
    with _lock:
        state = _jobs.get(job_id)
        if not state:
            raise HTTPException(status_code=404, detail="Job not found")
        return state


@app.post("/api/subtitles/jobs/{job_id}/retry", response_model=JobState)
def retry_job(job_id: str, request: Request) -> JobState:
    base_url = str(request.base_url).rstrip("/")
    with _lock:
        req = _job_requests.get(job_id)
        state = _jobs.get(job_id)
        if not req or not state:
            raise HTTPException(status_code=404, detail="Job not found")
        if state.status in ("queued", "running"):
            return state
        state.status = "queued"
        state.progress = 0
        state.stage = "Retrying..."
        state.error = None

    executor.submit(_run_job, job_id, req, base_url)
    return state


@app.get("/api/subtitles/cache/{cache_key}/{filename}")
def get_cached_file(cache_key: str, filename: str) -> FileResponse:
    if filename not in ("ar.srt", "ar.vtt", "en.srt", "en.vtt"):
        raise HTTPException(status_code=400, detail="Invalid subtitle filename")
    path = CACHE_DIR / cache_key / filename
    if not path.exists():
        raise HTTPException(status_code=404, detail="Subtitle file not found")
    media_type = "text/vtt; charset=utf-8" if filename.endswith(".vtt") else "application/x-subrip; charset=utf-8"
    return FileResponse(path, media_type=media_type, filename=filename)


if __name__ == "__main__":
    import uvicorn

    port = int(os.getenv("WORKER_PORT", "8765"))
    uvicorn.run("server:app", host="0.0.0.0", port=port, reload=False)
