import json
import re
import sys
import urllib.request
from pathlib import Path

OUT = Path(sys.argv[1])
OUT.mkdir(parents=True, exist_ok=True)


def fetch(url, agent):
    request = urllib.request.Request(
        url, headers={"User-Agent": agent, "Accept": "text/html,application/xhtml+xml"}
    )
    with urllib.request.urlopen(request, timeout=20) as response:
        return response.read().decode("utf-8")


def instagram():
    code = "DfkkknjD6vm"
    html = fetch("https://www.instagram.com/p/" + code + "/embed/", "Mozilla/5.0")
    marker = '"contextJSON":'
    start = html.index(marker) + len(marker)
    encoded, _ = json.JSONDecoder().raw_decode(html[start:])
    data = json.loads(encoded)
    post = data["gql_data"]["shortcode_media"]
    assert post["shortcode"] == code and post["id"] == "4027504812815789030"
    for mode in ("partial", "absent", "none"):
        clone = json.loads(json.dumps(data))
        media = clone["gql_data"]["shortcode_media"]
        media.pop("edge_media_to_caption", None)
        if mode == "partial":
            media.get("owner", {}).pop("id", None)
        elif mode == "absent":
            media.pop("owner", None)
        else:
            media.pop("owner", None)
            media.pop("edge_sidecar_to_children", None)
            media.pop("display_url", None)
            media.pop("display_resources", None)
        fixture = marker + json.dumps(json.dumps(clone), ensure_ascii=False)
        (OUT / ("instagram-" + mode + ".html")).write_text(fixture, encoding="utf-8")


def rednote():
    post_id = "6a411804000000000e031400"
    agent = (
        "Mozilla/5.0 (Linux; Android 15; Pixel 9 Pro) AppleWebKit/537.36 "
        "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    )
    html = fetch("https://www.rednote.com/discovery/item/" + post_id, agent)
    match = re.search(r"window\.__INITIAL_STATE__=(.*?)</script>", html, re.S)
    data = json.loads(re.sub(r":undefined(?=[,}])", ":null", match.group(1).strip().rstrip(";")))
    note = data["noteData"]["data"]["noteData"]
    assert note["noteId"] == post_id and note.get("imageList")
    for mode in ("partial", "absent", "none"):
        clone = json.loads(json.dumps(data))
        item = clone["noteData"]["data"]["noteData"]
        item.pop("time", None)
        item.pop("title", None)
        item.pop("desc", None)
        item.pop("tagList", None)
        if mode == "partial":
            item.get("user", {}).pop("userId", None)
        else:
            item.pop("user", None)
        if mode == "none":
            item.pop("imageList", None)
        fixture = "<script>window.__INITIAL_STATE__=" + json.dumps(clone, ensure_ascii=False) + "</script>"
        (OUT / ("rednote-" + mode + ".html")).write_text(fixture, encoding="utf-8")


instagram()
rednote()
print("Wrote six controlled fixtures with exact public post IDs")
