#!/usr/bin/env python3
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
"""Generate docs/ROADMAP.md from GitHub and the checked-in coverage bounds."""

import argparse
import ast
import json
import os
import re
import subprocess
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
DEFAULT_REPOSITORY = "BEKO2210/ordo"
BAR_WIDTH = 5


def parse_bounds(source):
    """Return the literal BOUNDS dictionary without executing coverage-check.py."""
    tree = ast.parse(source)
    for node in tree.body:
        if isinstance(node, ast.Assign) and any(
            isinstance(target, ast.Name) and target.id == "BOUNDS" for target in node.targets
        ):
            value = ast.literal_eval(node.value)
            if not isinstance(value, dict) or not all(
                isinstance(key, str) and isinstance(bound, (int, float)) for key, bound in value.items()
            ):
                raise ValueError("BOUNDS muss ein Dictionary aus Paketnamen und Zahlen sein")
            return value
    raise ValueError("BOUNDS wurde nicht gefunden")


def version_key(title):
    match = re.search(r"(?<!\d)(\d+)\.(\d+)\.(\d+)(?!\d)", title)
    if not match:
        return (10**9, 10**9, 10**9, title.casefold())
    return tuple(map(int, match.groups())) + (title.casefold(),)


def progress_bar(closed, total):
    filled = 0 if not total else (closed * BAR_WIDTH) // total
    return f"{'▓' * filled}{'░' * (BAR_WIDTH - filled)} {closed}/{total}"


def first_line(text):
    lines = (text or "").splitlines()
    return lines[0].strip() if lines else ""


# Titles and release notes come from anyone who can open an issue on a public repository: neutralise every Markdown
# and HTML character so a title cannot add links, images, HTML or table cells to the committed file.
MARKDOWN_SPECIAL = set("\\`*_{}[]()<>#+-.!|~")
HTML_ENTITIES = {"&": "&amp;", "<": "&lt;", ">": "&gt;"}


def markdown_text(text):
    text = " ".join(str(text or "").split())
    out = []
    for char in text:
        if char in HTML_ENTITIES:
            out.append(HTML_ENTITIES[char])
        elif char in MARKDOWN_SPECIAL:
            out.append("\\" + char)
        else:
            out.append(char)
    return "".join(out)


def link(label, url):
    return f"[{markdown_text(label)}]({url})"


def date_part(value):
    return value[:10] if value else None


def newest_data_date(data):
    timestamps = []
    for collection in (data["milestones"], data["releases"], data["pulls"], data["unplanned"]):
        for item in collection:
            timestamps.extend(
                item.get(field) for field in ("updated_at", "published_at", "created_at", "merged_at")
                if item.get(field)
            )
    for issues in data["milestone_issues"].values():
        for issue in issues:
            timestamps.extend(issue.get(field) for field in ("updated_at", "created_at") if issue.get(field))
    return date_part(max(timestamps)) if timestamps else "unbekannt"


def issue_line(issue):
    labels = sorted(label["name"] for label in issue.get("labels", []) if label.get("name"))
    state = "offen" if issue.get("state") == "open" else "geschlossen"
    suffix = f" · {state}"
    if labels:
        suffix += " · " + ", ".join(f"`{name.replace('`', '')}`" for name in labels)
    issue_label = f"#{issue['number']} {issue['title']}"
    return f"- {link(issue_label, issue['html_url'])}{suffix}"


def milestone_heading(milestone):
    return link(milestone["title"], milestone["html_url"])


def render_milestone(milestone, issues, *, next_milestone=False):
    total = milestone.get("open_issues", 0) + milestone.get("closed_issues", 0)
    lines = []
    if next_milestone:
        lines.append(f"## Nächster Meilenstein: {milestone_heading(milestone)}")
        lines.append("")
        lines.append(f"Fortschritt: `{progress_bar(milestone.get('closed_issues', 0), total)}`")
    else:
        lines.append(f"## {milestone_heading(milestone)}")
        lines.append("")
        lines.append(f"Fortschritt: `{progress_bar(milestone.get('closed_issues', 0), total)}`")
    if milestone.get("due_on"):
        lines.append(f"Fällig am {date_part(milestone['due_on'])}.")
    description = (milestone.get("description") or "").strip()
    if description:
        lines.extend(("", description))
    visible = [issue for issue in issues if issue.get("state") == "open"] if next_milestone else issues
    visible = sorted(visible, key=lambda issue: issue["number"])
    lines.extend(("", "Offene Issues:" if next_milestone else "Issues:"))
    lines.extend(issue_line(issue) for issue in visible)
    if not visible:
        lines.append("- Keine.")
    return lines


def render(data, bounds):
    """Render complete deterministic German Markdown from already-fetched data."""
    milestones = sorted(data["milestones"], key=lambda item: version_key(item["title"]))
    open_milestones = [item for item in milestones if item.get("state") == "open"]
    releases = sorted(
        data["releases"], key=lambda item: item.get("published_at") or item.get("created_at") or "", reverse=True
    )
    stable_releases = [release for release in releases if not release.get("prerelease")]
    latest = stable_releases[0] if stable_releases else (releases[0] if releases else None)
    current = latest.get("tag_name", "unbekannt") if latest else "unbekannt"
    lines = [
        "# Ordo – Roadmap",
        "",
        "<!-- Automatisch von utils/roadmap.py aus GitHub-Daten und utils/coverage-check.py erzeugt. Nicht von Hand ändern. -->",
        "",
        "Ordos Versionsplan: **1.0.x** bringt Fehlerbehebungen und Härtung. Jede Minor-Version hat ein großes Thema: "
        "**1.1.0 Ordo Bilder**, **1.2.0 PDF**, … **2.0.0** bedeutet 100 % Abdeckung in allen unten "
        "aufgeführten Paketen; danach erscheint die visuelle Überarbeitung als Ordo 2.0. "
        "Das Ziel hinter allen Versionen steht in der [Vision](VISION.md).",
        "",
        f"Stand der neuesten Quelldaten: **{newest_data_date(data)}**.",
        "",
        "## Aktuelle Version",
        "",
    ]
    if latest:
        released = date_part(latest.get("published_at") or latest.get("created_at"))
        lines.append(f"{link(current, latest['html_url'])} – {markdown_text(latest.get('name') or current)} ({released})")
    else:
        lines.append("Noch kein GitHub-Release vorhanden.")

    if open_milestones:
        first = open_milestones[0]
        lines.extend(("", *render_milestone(first, data["milestone_issues"].get(str(first["number"]), []), next_milestone=True)))
        for milestone in open_milestones[1:]:
            lines.extend(("", *render_milestone(milestone, data["milestone_issues"].get(str(milestone["number"]), []))))
    else:
        lines.extend(("", "## Nächster Meilenstein", "", "Kein offener Meilenstein."))

    lines.extend(("", "## Veröffentlichte Versionen", ""))
    if releases:
        for release in releases:
            published = date_part(release.get("published_at") or release.get("created_at"))
            summary = first_line(release.get("body"))
            suffix = f" – {markdown_text(release.get('name') or release['tag_name'])}"
            if summary:
                suffix += f": {markdown_text(summary)}"
            lines.append(f"- {link(release['tag_name'], release['html_url'])} ({published}){suffix}")
    else:
        lines.append("- Keine.")

    lines.extend(("", f"## Änderungen seit {markdown_text(current)}", ""))
    pulls = sorted(data["pulls"], key=lambda item: (item.get("merged_at") or "", item["number"]), reverse=True)
    if pulls:
        lines.extend(f"- {link('#{} {}'.format(pr['number'], pr['title']), pr['html_url'])}" for pr in pulls)
    else:
        lines.append("- Keine zusammengeführten Pull Requests.")

    at_least_80 = sum(bound >= 80 for bound in bounds.values())
    lines.extend((
        "",
        "## Testabdeckung auf dem Weg zu 2.0",
        "",
        f"**{at_least_80} von {len(bounds)} Paketen bei ≥ 80 %.** Die Werte sind die Mindestgrenzen aus "
        "`utils/coverage-check.py`; das Ziel für 2.0 liegt überall bei 100 %.",
        "",
        "| Paket | Mindestgrenze | Ziel 2.0 |",
        "| --- | ---: | ---: |",
    ))
    for package, bound in sorted(bounds.items()):
        lines.append(f"| `{package}` | {bound:g} % | 100 % |")

    lines.extend(("", "## Noch nicht geplant", ""))
    unplanned = sorted(data["unplanned"], key=lambda issue: issue["number"])
    lines.extend(issue_line(issue) for issue in unplanned)
    if not unplanned:
        lines.append("- Keine.")
    lines.append("")
    return "\n".join(lines)


class GitHubClient:
    def __init__(self, repository, token=None):
        self.repository = repository
        self.token = token

    def get(self, path, params=None):
        query = urllib.parse.urlencode(params or {})
        endpoint = path + (f"?{query}" if query else "")
        if self.token:
            return self._get_urllib(endpoint)
        return self._get_gh(endpoint)

    def _get_urllib(self, endpoint):
        url = f"https://api.github.com/repos/{self.repository}/{endpoint}"
        results = []
        while url:
            request = urllib.request.Request(url, headers={
                "Accept": "application/vnd.github+json",
                "Authorization": f"Bearer {self.token}",
                "User-Agent": "ordo-roadmap",
                "X-GitHub-Api-Version": "2022-11-28",
            })
            try:
                with urllib.request.urlopen(request, timeout=30) as response:
                    value = json.load(response)
                    link_header = response.headers.get("Link", "")
            except urllib.error.HTTPError as error:
                detail = error.read().decode("utf-8", "replace")
                raise RuntimeError(f"GitHub API {error.code} für {url}: {detail}") from error
            if not isinstance(value, list):
                return value
            results.extend(value)
            next_match = re.search(r'<([^>]+)>; rel="next"', link_header)
            url = next_match.group(1) if next_match else None
        return results

    def _get_gh(self, endpoint):
        command = ["gh", "api", "--paginate", f"repos/{self.repository}/{endpoint}"]
        try:
            completed = subprocess.run(command, check=True, capture_output=True, text=True)
        except FileNotFoundError as error:
            raise RuntimeError("Kein GITHUB_TOKEN/GH_TOKEN gesetzt und gh ist nicht installiert") from error
        except subprocess.CalledProcessError as error:
            raise RuntimeError(f"gh api fehlgeschlagen: {error.stderr.strip()}") from error
        # --paginate emits one JSON value per page. A jq slurp is deliberately avoided so this remains stdlib-only.
        decoder = json.JSONDecoder()
        values = []
        text = completed.stdout
        index = 0
        while index < len(text):
            while index < len(text) and text[index].isspace():
                index += 1
            if index >= len(text):
                break
            value, index = decoder.raw_decode(text, index)
            values.extend(value if isinstance(value, list) else [value])
        return values


def fetch_data(client):
    common = {"per_page": 100}
    milestones = client.get("milestones", {**common, "state": "all"})
    milestone_issues = {}
    for milestone in milestones:
        issues = client.get("issues", {**common, "state": "all", "milestone": milestone["number"]})
        milestone_issues[str(milestone["number"])] = [item for item in issues if "pull_request" not in item]
    releases = [release for release in client.get("releases", common) if not release.get("draft")]
    unplanned = client.get("issues", {**common, "state": "open", "milestone": "none"})
    # Only issues from the maintainers are listed by title; others wait until someone gives them a milestone.
    unplanned = [
        item for item in unplanned
        if "pull_request" not in item and item.get("author_association") in ("OWNER", "MEMBER", "COLLABORATOR")
    ]
    pulls = []
    if releases:
        latest = max(releases, key=lambda item: item.get("published_at") or item.get("created_at") or "")
        cutoff = latest.get("published_at") or latest.get("created_at")
        closed_pulls = client.get("pulls", {**common, "state": "closed", "sort": "updated", "direction": "desc"})
        pulls = [item for item in closed_pulls if item.get("merged_at") and item["merged_at"] > cutoff]
    return {
        "milestones": milestones,
        "milestone_issues": milestone_issues,
        "releases": releases,
        "pulls": pulls,
        "unplanned": unplanned,
    }


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--stdout", action="store_true", help="Roadmap ausgeben, Datei nicht schreiben")
    args = parser.parse_args(argv)
    repository = os.environ.get("GITHUB_REPOSITORY", DEFAULT_REPOSITORY)
    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    data = fetch_data(GitHubClient(repository, token))
    bounds = parse_bounds((ROOT / "utils/coverage-check.py").read_text(encoding="utf-8"))
    output = render(data, bounds)
    if args.stdout:
        print(output, end="")
    else:
        (ROOT / "docs/ROADMAP.md").write_text(output, encoding="utf-8")


if __name__ == "__main__":
    main()
