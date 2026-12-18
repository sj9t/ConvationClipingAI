import json
import os
import yt_dlp


def _check_drm_or_restricted(info: dict) -> str | None:
    if not info:
        return "Empty media metadata."
    if info.get("has_drm"):
        return "Stream is DRM-protected. Convation Cliping AI never bypasses DRM."
    for fmt in info.get("formats") or []:
        if fmt.get("has_drm"):
            return "Formats indicate DRM protection. Refusing to bypass DRM."
    availability = (info.get("availability") or "").lower()
    if availability in ("private", "needs_auth", "subscriber_only", "premium_only"):
        return f"Access restricted ({availability}). Refusing to bypass authentication or paywalls."
    return None


def inspect_media_metadata(url: str) -> str:
    opts = {
        "quiet": True,
        "no_warnings": True,
        "skip_download": True,
        "extract_flat": False,
        "noplaylist": True,
    }
    try:
        with yt_dlp.YoutubeDL(opts) as ydl:
            info = ydl.extract_info(url, download=False)
        restricted_reason = _check_drm_or_restricted(info)
        chapters = [
            {
                "title": ch.get("title") or "Chapter",
                "startMs": int(float(ch.get("start_time") or 0) * 1000),
                "endMs": int(float(ch.get("end_time") or 0) * 1000),
            }
            for ch in (info.get("chapters") or [])
        ]
        direct_url = ""
        for fmt in reversed(info.get("formats") or []):
            if (
                not fmt.get("has_drm")
                and fmt.get("vcodec") != "none"
                and fmt.get("acodec") != "none"
                and (fmt.get("ext") in ("mp4", "m3u8") or fmt.get("protocol") in ("m3u8", "m3u8_native"))
                and fmt.get("url")
            ):
                direct_url = fmt["url"]
                break

        return json.dumps(
            {
                "ok": True,
                "id": info.get("id") or "",
                "title": info.get("title") or "",
                "channel": info.get("uploader") or info.get("channel") or "",
                "thumbnail": info.get("thumbnail") or "",
                "durationMs": int(float(info.get("duration") or 0) * 1000),
                "description": info.get("description") or "",
                "isLive": bool(info.get("is_live")),
                "chapters": chapters,
                "directUrl": direct_url if not restricted_reason else "",
                "restrictedReason": restricted_reason or "",
            }
        )
    except Exception as exc:
        return json.dumps({"ok": False, "error": str(exc)})


def download_permitted_media(url: str, output_dir: str) -> str:
    os.makedirs(output_dir, exist_ok=True)
    probe = json.loads(inspect_media_metadata(url))
    if not probe.get("ok"):
        return json.dumps(probe)
    if probe.get("restrictedReason"):
        return json.dumps({"ok": False, "error": probe["restrictedReason"]})

    out_tmpl = os.path.join(output_dir, "%(id)s.%(ext)s")
    opts = {
        "quiet": True,
        "no_warnings": True,
        "noplaylist": True,
        "format": "best[ext=mp4][acodec!=none][vcodec!=none]/best[acodec!=none][vcodec!=none]/best[ext=mp4]",
        "outtmpl": out_tmpl,
    }
    try:
        with yt_dlp.YoutubeDL(opts) as ydl:
            info = ydl.extract_info(url, download=True)
            file_path = ydl.prepare_filename(info)
        return json.dumps({"ok": True, "filePath": file_path, "title": info.get("title") or ""})
    except Exception as exc:
        return json.dumps({"ok": False, "error": str(exc)})
