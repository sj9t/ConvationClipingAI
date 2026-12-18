import json
import re
from collections import Counter


STOP_WORDS = {
    "this", "that", "with", "from", "have", "they", "what", "when", "where",
    "about", "which", "their", "there", "your", "just", "like", "know", "very",
    "really", "actually", "because", "then", "than", "into", "also", "more",
}


def analyze_transcript_segments(segments_json: str) -> str:
    try:
        segments = json.loads(segments_json)
    except Exception:
        return json.dumps({"topics": [], "scores": []})

    all_tokens = []
    scores = []
    cues = ("secret", "unexpected", "never", "actually", "truth", "problem", "funny", "clutch", "sach", "kyunki")

    for seg in segments:
        text = (seg.get("text") or "").strip()
        lower = text.lower()
        words = [w for w in re.split(r"[^\w]+", lower) if len(w) >= 4 and w not in STOP_WORDS]
        all_tokens.extend(words)
        cue_hits = sum(1 for c in cues if c in lower)
        q_bonus = 8.0 if ("?" in text or "!" in text) else 0.0
        score = min(100.0, 40.0 + len(words) * 1.4 + cue_hits * 12.0 + q_bonus)
        scores.append(round(score, 2))

    top_topics = [w.capitalize() for w, _ in Counter(all_tokens).most_common(6)]
    return json.dumps({"topics": top_topics, "scores": scores})
