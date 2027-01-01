#!/usr/bin/env python3
"""Makes assets/sites.json, the list of sites for the search by nickname.

    python3 tools/sites.py wmn-data.json maigret-data.json

WhatsMyName (CC BY-SA 4.0): https://github.com/WebBreacher/WhatsMyName/blob/main/wmn-data.json
Maigret (MIT): https://github.com/soxoj/maigret/blob/main/maigret/resources/data.json

Left out on purpose: sites for adults, dating, health, religion, politics and gambling. That somebody has an account
there is nobody else's business. Sites behind a wall against robots are left out too, they would only give wrong answers.
"""
import json, re, sys
from pathlib import Path
from urllib.parse import urlsplit

WANTED = 900
PRIVATE_KINDS = {"xx NSFW xx", "dating", "health", "political", "archived"}
PRIVATE_TAGS = {"porn", "erotic", "dating", "medicine", "religion", "gambling", "politics", "webcam", "lgbt", "military", "hacking", "sex", "adult", "health"}
PRIVATE_WORDS = re.compile(r"porn|xxx|sex|nude|fetish|adult|escort|dating|hentai|nsfw|onlyfans|fansly|erotic|casino|suicid|addict", re.I)
KINDS = {"social": 0, "blog": 0, "news": 0, "discussion": 0, "forum": 0, "coding": 1, "tech": 1, "gaming": 2, "music": 3, "video": 3, "images": 3, "photo": 3, "art": 3, "design": 3, "streaming": 3, "business": 4, "finance": 4, "shopping": 4, "career": 4}


def host(url):
    return ".".join(urlsplit(url.replace("{account}", "x").replace("{username}", "x")).netloc.lower().removeprefix("www.").split(".")[-2:])


def main(wmn, maigret):
    sites, known = [], set()

    def add(name, check, page, code, yes, no, kind, follow):
        if not check.startswith("https://") or PRIVATE_WORDS.search(name + check):
            return
        known.add(host(page))
        sites.append({"n": name, "u": check, "p": "" if page == check else page, "c": code, "y": yes, "m": no, "k": kind, "f": int(follow)})

    for site in json.loads(Path(wmn).read_text("utf-8"))["sites"]:
        if site["cat"] in PRIVATE_KINDS or site.get("protection") or site.get("post_body") or site.get("headers") or site.get("valid") is False:
            continue
        check = site["uri_check"]
        add(site["name"], check, site.get("uri_pretty", check), site["e_code"], [site["e_string"]] if site["e_string"] else [], [site["m_string"]] if site["m_string"] else [], KINDS.get(site["cat"], 5), False)

    more = json.loads(Path(maigret).read_text("utf-8"))["sites"]
    for name, site in sorted(more.items(), key=lambda one: one[1].get("alexaRank") or 10**9):
        if len(sites) >= WANTED:
            break
        tags = set(site.get("tags", []))
        kind, yes, no = site.get("checkType"), site.get("presenseStrs") or [], site.get("absenceStrs") or []
        page = site.get("url", "")
        if site.get("disabled") or site.get("protection") or site.get("headers") or site.get("activation") or site.get("requestPayload") or site.get("type", "username") != "username" or tags & PRIVATE_TAGS:
            continue
        # A bare answer "200" says little, so it is taken only from places where a missing page is honestly missing: the app asks for a made up name too.
        if kind not in ("status_code", "message") or kind == "message" and not (yes and no) or "{username}" not in page or "{url" in page or host(page) in known:
            continue
        page = page.replace("{username}", "{account}")
        check = (site.get("urlProbe") or page).replace("{username}", "{account}")
        if "{account}" not in check:
            continue
        add(name, check, page, 200, yes if kind == "message" else [], no if kind == "message" else [], next((KINDS[t] for t in site.get("tags", []) if t in KINDS), 5), True)

    sites.sort(key=lambda one: one["n"].lower())
    to = Path(__file__).resolve().parent.parent / "app/src/main/assets/sites.json"
    to.write_text("[\n" + ",\n".join(json.dumps(one, ensure_ascii=False, separators=(",", ":")) for one in sites) + "\n]\n", "utf-8")
    print(len(sites), "sites,", to.stat().st_size // 1024, "KB")


main(*sys.argv[1:3])
