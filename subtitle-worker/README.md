# Mythos Audio Subtitle Worker (Groq)

Lightweight background worker service that extracts 16kHz mono audio via `ffmpeg`, sends compressed FLAC/MP3 chunks (<25 MB) to **Groq's `whisper-large-v3` API** for speech-to-English transcription with timestamps, normalizes cue durations (`1–7s`) and line wrapping (`<=42` chars, max 2 lines), and translates cue-by-cue into Modern Standard Arabic while preserving exact speech timestamps.

Because Whisper runs on Groq's servers, this worker uses **<150 MB RAM** and needs **no GPU, PyTorch, or `faster-whisper`**.

## What You Need to Host It for Free

1. **A free Groq API key** from [console.groq.com](https://console.groq.com).
2. **A free Docker host** (any 512 MB+ container host works, e.g. **Render**, **Koyeb**, or **Hugging Face Spaces** Docker Space):
   - Point the host at the `subtitle-worker/` directory (using the included `Dockerfile`).
   - Set environment variable: `GROQ_API_KEY=gsk_...`
   - Deploy and copy your public HTTPS URL (e.g. `https://mythos-subtitles.onrender.com`).
3. **In the Mythos Android app:**
   - Open **Settings → Audio Subtitle Worker URL**, paste your deployed URL, and tap **Save**.

## Local Development

```bash
cd subtitle-worker
python -m venv .venv
# Windows: .venv\Scripts\activate
# Linux/macOS: source .venv/bin/activate
pip install -r requirements.txt
cp .env.example .env
# Add GROQ_API_KEY to .env
python server.py
```
