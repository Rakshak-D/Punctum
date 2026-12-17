#!/usr/bin/env python3
"""Independent check of the numbers Punctum shows: pulls the same public commit search, buckets by IST day, prints the figures.

    python tools/verify-counts.py <github-login> [today-IST YYYY-MM-DD]

Unauthenticated, read-only; the search API allows 10 requests a minute, so this pauses when asked to.
"""
import json, sys, time, urllib.request, urllib.error
from datetime import datetime, timedelta, timezone

login = sys.argv[1] if len(sys.argv) > 1 else sys.exit("usage: verify-counts.py <github-login> [today-IST YYYY-MM-DD]")
IST = timezone(timedelta(hours=5, minutes=30))
today = datetime.strptime(sys.argv[2], "%Y-%m-%d").date() if len(sys.argv) > 2 else datetime.now(IST).date()
start = today - timedelta(days=29)

def get(url):
    req = urllib.request.Request(url, headers={"Accept": "application/vnd.github+json", "User-Agent": "punctum-verify"})
    for _ in range(4):
        try:
            with urllib.request.urlopen(req, timeout=30) as r: return json.load(r)
        except urllib.error.HTTPError as e:
            if e.code in (403, 429): time.sleep(35); continue
            raise
    raise SystemExit("rate limited")

seen = {}
lo, hi = start - timedelta(days=1), today + timedelta(days=1)   # widened by a day, then filtered by IST day, as the app does
page = 1
while True:
    d = get(f"https://api.github.com/search/commits?q=author:{login}+author-date:{lo}..{hi}&per_page=100&page={page}&sort=author-date&order=desc")
    for it in d["items"]:
        when = datetime.fromisoformat(it["commit"]["author"]["date"].replace("Z", "+00:00")).astimezone(IST)
        seen[(it["repository"]["full_name"].lower(), it["sha"])] = when
    if len(d["items"]) < 100 or page >= 10: break
    page += 1; time.sleep(7)

days = {}
for when in seen.values():
    if start <= when.date() <= today: days[when.date()] = days.get(when.date(), 0) + 1
total30 = sum(days.values()); total7 = sum(v for k, v in days.items() if k > today - timedelta(days=7))
prior7 = sum(v for k, v in days.items() if today - timedelta(days=14) < k <= today - timedelta(days=7))
streak, d = 0, today if days.get(today, 0) else today - timedelta(days=1)
while days.get(d, 0): streak += 1; d -= timedelta(days=1)
print(f"login={login} today(IST)={today}")
print(f"today={days.get(today,0)}  7d={total7}  prior7={prior7}  30d={total30}  active_days_30={len(days)}  streak={streak}")
if prior7: print(f"week-over-week={round(100*(total7-prior7)/prior7)}%")
