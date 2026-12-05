import json
import os
from yt_dlp import YoutubeDL


class DownloadCancelled(Exception):
    pass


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
    return json.dumps({
        "title": info.get("title"),
        "duration_seconds": info.get("duration"),
        "extractor": info.get("extractor"),
        "formats": formats[:80],
    }, ensure_ascii=False, indent=2)


def download_video(url, output_dir, max_height=None,
                   progress_path=None, cancel_path=None):
    if not isinstance(url, str) or not url.strip():
        raise ValueError("الرابط فارغ")
    os.makedirs(output_dir, exist_ok=True)

    if max_height:
        format_selector = (
            f"best[height<={int(max_height)}][ext=mp4]/"
            f"best[height<={int(max_height)}]/best"
        )
    else:
        format_selector = "best[ext=mp4]/best"

    def progress_hook(data):
        if cancel_path and os.path.exists(cancel_path):
            raise DownloadCancelled("تم إلغاء التنزيل")
        if progress_path:
            payload = {
                "status": data.get("status"),
                "downloaded_bytes": data.get("downloaded_bytes", 0),
                "total_bytes": data.get("total_bytes"),
                "total_bytes_estimate": data.get("total_bytes_estimate"),
                "speed_text": (
                    f"{data.get('speed') / 1024:.1f} KB/s"
                    if data.get("speed") else ""
                ),
                "filename": data.get("filename", ""),
            }
            temporary = progress_path + ".tmp"
            try:
                with open(temporary, "w", encoding="utf-8") as handle:
                    json.dump(payload, handle, ensure_ascii=False)
                os.replace(temporary, progress_path)
            except OSError:
                pass

    options = _options()
    options.update({
        "format": format_selector,
        "outtmpl": os.path.join(output_dir, "%(title).120B.%(ext)s"),
        "overwrites": False,
        "continuedl": True,
        "progress_hooks": [progress_hook],
    })

    with YoutubeDL(options) as ydl:
        info = ydl.extract_info(url.strip(), download=True)
        filename = ydl.prepare_filename(info)

    return json.dumps({
        "title": info.get("title"),
        "file": filename,
        "message": "تم التنزيل"
    }, ensure_ascii=False, indent=2)
