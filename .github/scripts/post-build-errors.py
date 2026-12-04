#!/usr/bin/env python3
"""Debug helper: when the Build Check (PR) workflow fails, post the compile /
test errors as a PR comment so they are visible even when the raw CI log CDN
is not reachable. Reads gradle-output.txt / failing-tests.txt from the runner
workdir and POSTs a comment via the GitHub Issues API."""
import json
import os
import sys
import urllib.request

repo = os.environ.get("GITHUB_REPOSITORY", "")
pr = os.environ.get("PR_NUMBER", "")
token = os.environ.get("GITHUB_TOKEN", "")

KEYS = ("e: ", "What went wrong", "FAILED", "FAILURE:", "error:",
        "Execution failed", "Caused by", "> Task")

lines = []
for fn in ("gradle-output.txt", "failing-tests.txt", "rel-standard.txt", "rel-full.txt"):
    try:
        with open(fn, "r", errors="replace") as f:
            for raw in f:
                s = raw.rstrip()
                if any(k in s for k in KEYS):
                    lines.append(s)
    except FileNotFoundError:
        pass

# De-duplicate while preserving order, cap length.
seen = set()
uniq = []
for s in lines:
    if s not in seen:
        seen.add(s)
        uniq.append(s)

if not uniq:
    uniq = ["Build Check failed but no matching error lines were found in the logs."]

body = "## :x: Build Check failed (debug)\n\n```\n" + "\n".join(uniq[:100]) + "\n```"

if not (repo and pr and token):
    print("missing env: repo=%r pr=%r token=%r" % (repo, pr, bool(token)))
    sys.exit(0)

req = urllib.request.Request(
    "https://api.github.com/repos/%s/issues/%s/comments" % (repo, pr),
    data=json.dumps({"body": body}).encode(),
    headers={
        "Authorization": "Bearer " + token,
        "Accept": "application/vnd.github+json",
    },
    method="POST",
)
try:
    resp = urllib.request.urlopen(req, timeout=30)
    print("posted comment, status", resp.status)
except Exception as e:
    print("comment post failed:", e)
