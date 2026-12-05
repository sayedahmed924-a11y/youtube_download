import json
import os
import re
from yt_dlp import YoutubeDL


def _safe_filename(value):
    value = re.sub(r'[\\/:*?"<>|]+', "_", value or "video")
    return value.strip(" ._")[:120] or "video"


def _options():
    return {
        "quiet": True,
        "no_warnings": True,
        "noplaylist": True,
        "cachedir": False,
    }


def analyze_url(url):
    if not isinstance(url, str) or not url.strip():
        raise ValueError("الرابط فارغ")

    options = _options()
    options["skip_download"] = True

    with YoutubeDL(options) as ydl:
        info = ydl.extract_info(url.strip(), download=False)

    formats = []
    for item in info.get("formats", []):
        if not item.get("url"):
            continue
        formats.append({
            "format_id": item.get("format_id"),
            "ext": item.get("ext"),
            "height": item.get("height"),
            "filesize": item.get("filesize") or item.get("filesize_approx"),
            "has_audio": item.get("acodec") not in (None, "none"),
            "has_video": item.get("vcodec") not in (None, "none"),
        })

    result = {
        "title": info.get("title"),
        "duration_seconds": info.get("duration"),
        "extractor": info.get("extractor"),
        "formats": formats[:80],
    }
    return json.dumps(result, ensure_ascii=False, indent=2)


def download_video(url, output_dir, max_height=None):
    if not isinstance(url, str) or not url.strip():
        raise ValueError("الرابط فارغ")

    os.makedirs(output_dir, exist_ok=True)

    # Progressive MP4 is preferred in this first build because FFmpeg is
    # not bundled yet. Separate video/audio streams need the bundled merger.
    if max_height:
        format_selector = (
            f"best[height<={int(max_height)}][ext=mp4]/"
            f"best[height<={int(max_height)}]/best"
        )
    else:
        format_selector = "best[ext=mp4]/best"

    options = _options()
    options.update({
        "format": format_selector,
        "outtmpl": os.path.join(output_dir, "%(title).120B.%(ext)s"),
        "overwrites": False,
        "continuedl": True,
    })

    with YoutubeDL(options) as ydl:
        info = ydl.extract_info(url.strip(), download=True)
        filename = ydl.prepare_filename(info)

    return json.dumps({
        "title": info.get("title"),
        "file": filename,
        "message": "تم التنزيل"
    }, ensure_ascii=False, indent=2)
