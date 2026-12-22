#!/usr/bin/env python3
# Copyright (c) 2026 Ordo contributors
# SPDX-License-Identifier: GPL-3.0-or-later
"""New Google Play reviews with text become GitHub issues (label play-review), anonymous, one per review.

The Play Developer API lists the reviews of the last 7 days, so a daily run sees each one. Already filed reviews are
recognised by the marker in their issue body. Review text is untrusted: it is escaped for Markdown/HTML and @mentions
are neutralised before it reaches an issue. No AI: what is a good idea is decided in triage, not here.

Env: PLAY_SERVICE_ACCOUNT_JSON (service account key), GH_TOKEN (issues: write), GITHUB_REPOSITORY.
Usage: play_reviews.py [--dry-run] | --self-test
https://developers.google.com/android-publisher/api-ref/rest/v3/reviews/list
"""
import json
import os
import re
import subprocess
import sys
import urllib.request
from datetime import datetime, timezone

PACKAGE = "com.beko2210.ordo"
LABEL = "play-review"
MARKER = "<!-- play-review-id: {} -->"
API = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}/reviews"


def esc(text, limit=None):
    """Untrusted text as inert Markdown: no HTML, no links/mentions/formatting, one paragraph per line."""
    text = (text or "").replace("\r", "").strip()
    if limit and len(text) > limit:
        text = text[: limit - 1].rstrip() + "…"
    text = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    text = re.sub(r"([\\`*_{}\[\]()#+\-!|~])", r"\\\1", text)
    text = text.replace("@", "@​").replace("://", ":​//")
    return text


def quote(text):
    return "\n".join("> " + line for line in esc(text).split("\n"))


def title_for(stars, text):
    one_line = " ".join((text or "").split())
    return f"Play review ({stars}★): {esc(one_line, 70)}"


def body_for(review_id, c):
    stars = c.get("starRating", 0)
    when = datetime.fromtimestamp(int(c.get("lastModified", {}).get("seconds", 0)), timezone.utc).strftime("%Y-%m-%d")
    original = c.get("originalText") or c.get("text", "")
    translated = c.get("text", "") if c.get("originalText") else ""
    lines = [
        f"**{'★' * stars}{'☆' * (5 - stars)}** · {when} · app {esc(c.get('appVersionName', '?'))} · "
        f"language {esc(c.get('reviewerLanguage', '?'))} · Android SDK {esc(str(c.get('androidOsVersion', '?')))}",
        "",
        quote(original),
    ]
    if translated and translated.strip() != original.strip():
        lines += ["", "German translation by Google Play:", "", quote(translated)]
    lines += [
        "",
        "**Triage:** a wish or a bug worth building gets a milestone; pure praise is closed. "
        "Reply to the reviewer in the Play Console, in their language.",
        "",
        MARKER.format(esc(review_id)),
    ]
    return "\n".join(lines)


def token():
    from google.oauth2 import service_account  # pip install google-auth
    from google.auth.transport.requests import Request
    info = json.loads(os.environ["PLAY_SERVICE_ACCOUNT_JSON"])
    creds = service_account.Credentials.from_service_account_info(
        info, scopes=["https://www.googleapis.com/auth/androidpublisher"])
    creds.refresh(Request())
    return creds.token


def reviews(tok):
    out, page = [], None
    while True:
        url = API + "?maxResults=100&translationLanguage=de" + (f"&token={page}" if page else "")
        req = urllib.request.Request(url, headers={"Authorization": f"Bearer {tok}"})
        with urllib.request.urlopen(req, timeout=30) as r:
            data = json.load(r)
        out += data.get("reviews", [])
        page = data.get("tokenPagination", {}).get("nextPageToken")
        if not page:
            return out


def gh(*args):
    return subprocess.run(["gh", *args, "-R", os.environ["GITHUB_REPOSITORY"]], check=True,
                          capture_output=True, text=True).stdout


def filed_ids():
    issues = json.loads(gh("issue", "list", "--label", LABEL, "--state", "all", "--limit", "1000", "--json", "body"))
    return {m for i in issues for m in re.findall(r"play-review-id: (\S+) -->", i["body"] or "")}


def main(dry):
    known = set() if dry else filed_ids()
    new = 0
    for r in reviews(token()):
        rid = r.get("reviewId", "")
        user = next((c["userComment"] for c in r.get("comments", []) if "userComment" in c), None)
        if not rid or not user or not (user.get("text") or "").strip() or esc(rid) in known:
            continue
        title, body = title_for(user.get("starRating", 0), user.get("originalText") or user["text"]), body_for(rid, user)
        if dry:
            print(title, "\n", body, "\n---")
        else:
            gh("issue", "create", "--title", title, "--body", body, "--label", LABEL)
        new += 1
    print(f"{new} new review(s)" + (" (dry run)" if dry else " filed"))


def self_test():
    evil = 'Great! @everyone <img src=x onerror=alert(1)> [click](https://evil.example) `rm -rf` # Head\n**bold**'
    e = esc(evil)
    assert "<" not in e and ">" not in e, e
    assert "@everyone" not in e and "@​everyone" in e, e
    assert "](" not in e and "https://" not in e, e
    assert "`" not in e.replace("\\`", ""), e
    assert not quote("a\n# b").split("\n")[1].startswith("> #"), quote("a\n# b")
    t = title_for(5, "x" * 200 + "\nsecond line")
    assert len(t) < 100 and "\n" not in t, t
    b = body_for("gp:AOqp-1", {"starRating": 4, "text": "Toll", "originalText": "Great", "reviewerLanguage": "en",
                               "appVersionName": "1.0.7", "lastModified": {"seconds": "1765400000"}})
    assert "★★★★☆" in b and "> Great" in b and "> Toll" in b and MARKER.format(esc("gp:AOqp-1")) in b, b
    assert re.findall(r"play-review-id: (\S+) -->", b) == [esc("gp:AOqp-1")], b
    print("self-test ok")


if __name__ == "__main__":
    if "--self-test" in sys.argv:
        self_test()
    else:
        main("--dry-run" in sys.argv)
