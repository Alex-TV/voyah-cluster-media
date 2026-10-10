"""Builds report.html from a notification log session.

    adb pull /storage/emulated/0/Android/data/ru.voboost.clustermedia/files/notiflog .
    python scripts/notiflog_report.py notiflog/<session>

Shows every recorded notification update: rendered layouts, icons and all texts, so the
format of navigation hints (arrow, distance, street) can be read off.
"""
import html
import json
import sys
from pathlib import Path


def texts(content):
    """Flattened 'key: value' list of text fields from extras and custom views."""
    out = []
    for key, value in (content.get("extras") or {}).items():
        if isinstance(value, (str, int, float)) and str(value):
            out.append(f"{key}: {value}")
    for name in ("content_view", "big_content_view", "heads_up_view"):
        for item in (content.get(name) or {}).get("views", []):
            if "text" in item:
                out.append(f"{name}/{item.get('id')}: {item['text']}")
    return out


def images(content):
    """All image file names referenced by the event, with their origin."""
    out = []

    def walk(prefix, value):
        if isinstance(value, dict):
            for k, v in value.items():
                walk(f"{prefix}/{k}", v)
        elif isinstance(value, list):
            for i, v in enumerate(value):
                walk(f"{prefix}[{i}]", v)
        elif isinstance(value, str) and value.endswith(".png"):
            out.append((prefix.strip("/"), value))

    walk("", content)
    return out


def main():
    session = Path(sys.argv[1])
    rows = []
    for line in (session / "log.jsonl").read_text(encoding="utf-8").splitlines():
        event = json.loads(line)
        if event["event"] != "posted":
            rows.append(f"<tr><td>{event['time']}</td><td colspan=3>removed {html.escape(event['key'])}</td></tr>")
            continue
        c = event["content"]
        pics = "".join(
            f'<figure><img src="{name}"><figcaption>{html.escape(origin)}</figcaption></figure>'
            for origin, name in images(c)
        )
        info = html.escape(f"{c['package']} id={c['id']} channel={c.get('channel')} ongoing={c.get('ongoing')}")
        txt = "<br>".join(html.escape(t) for t in texts(c))
        rows.append(f"<tr><td>{event['time']}</td><td>{info}</td><td>{txt}</td><td>{pics}</td></tr>")
    page = (
        '<!doctype html><meta charset="utf-8"><title>Notification log</title><style>'
        "body{font:13px sans-serif;background:#eee}td{vertical-align:top;border-bottom:1px solid #ccc;padding:4px}"
        "img{max-width:360px;max-height:200px;background:#888}figure{display:inline-block;margin:2px}"
        "figcaption{font-size:10px;color:#555;max-width:360px;word-break:break-all}</style>"
        "<table><tr><th>Time</th><th>Notification</th><th>Texts</th><th>Images</th></tr>" + "".join(rows) + "</table>"
    )
    (session / "report.html").write_text(page, encoding="utf-8")
    print(session / "report.html")


if __name__ == "__main__":
    main()
