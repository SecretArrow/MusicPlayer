#!/usr/bin/env python3
"""Fetch GitHub Actions run/job status + failed-job logs (authenticated).

Reads the token from MP_TOKEN (never writes it anywhere). Usage:
  gh_fetch.py runs [sha]
  gh_fetch.py jobs <run_id>
  gh_fetch.py logs <job_id>       # prints error-relevant log lines
"""
import json
import os
import sys
import urllib.error
import urllib.request

TOKEN = os.environ.get("MP_TOKEN", "")
HEADERS = {
    "Authorization": f"Bearer {TOKEN}",
    "Accept": "application/vnd.github+json",
    "User-Agent": "ci-monitor",
}


def api(url):
    # Default urlopen follows 302 transparently and re-sends the
    # Authorization header to the pre-signed blob target, which 401s.
    # Disable auto-redirect, then fetch the Location WITHOUT auth.
    class _NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, *args, **kwargs):
            return None

    opener = urllib.request.build_opener(_NoRedirect)
    req = urllib.request.Request(url, headers=HEADERS)
    try:
        return opener.open(req).read()
    except urllib.error.HTTPError as e:
        if e.code in (301, 302, 303, 307) and e.headers.get("Location"):
            loc = e.headers["Location"]
            return urllib.request.urlopen(
                urllib.request.Request(loc, headers={"User-Agent": "ci-monitor"})
            ).read()
        raise


def main():
    mode = sys.argv[1]
    if mode == "runs":
        url = "https://api.github.com/repos/SecretArrow/MusicPlayer/actions/runs?per_page=10"
        if len(sys.argv) > 2 and sys.argv[2]:
            url += f"&head_sha={sys.argv[2]}"
        d = json.loads(api(url))
        if "workflow_runs" not in d:
            print("API:", d.get("message"))
            return 1
        for r in d["workflow_runs"]:
            print(f"{r['name']} | {r['status']} | {r.get('conclusion')} | sha {r['head_sha'][:8]} | run {r['id']} | {r['created_at']}")
    elif mode == "jobs":
        d = json.loads(api(f"https://api.github.com/repos/SecretArrow/MusicPlayer/actions/runs/{sys.argv[2]}/jobs"))
        for j in d.get("jobs", []):
            print(f"{j['conclusion']} | {j['status']} | {j['name']} | id {j['id']}")
    elif mode == "logs":
        raw = api(f"https://api.github.com/repos/SecretArrow/MusicPlayer/actions/jobs/{sys.argv[2]}/logs")
        text = raw.decode("utf-8", "replace")
        keys = ("error", "Error", "ERROR", "error[", "failed", "FAILED", "panicked", "expected", "-->")
        lines = [l for l in text.splitlines() if any(k in l for k in keys)]
        print("\n".join(lines[:100]))
    else:
        print(__doc__)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
