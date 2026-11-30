#!/usr/bin/env bash
# Starts a stand-in for api.met.no serving recorded responses, for running the server without the real service.
#
#   ci/metno-stub.sh <directory> <port>
#
# The Nowcast is served as recorded: its freshness is judged by when it was fetched. The Locationforecast's
# timestamps are shifted so its first hourly step is the current hour - otherwise no step would cover "now"
# and CloudCover would (rightly) be unavailable. python3's http.server ignores query strings and answers
# If-Modified-Since with 304, so conditional requests are exercised too.
set -euo pipefail

dir=$1
port=$2
fixtures="$(cd "$(dirname "$0")/.." && pwd)/src/test/resources"

mkdir -p "${dir}/weatherapi/nowcast/2.0" "${dir}/weatherapi/locationforecast/2.0"
cp "${fixtures}/nowcast/dry.json" "${dir}/weatherapi/nowcast/2.0/complete"

python3 -I - "${fixtures}/locationforecast/overcast.json" "${dir}/weatherapi/locationforecast/2.0/compact" <<'PY'
import json, sys
from datetime import datetime, timedelta, timezone

source, target = sys.argv[1], sys.argv[2]
doc = json.load(open(source))
parse = lambda s: datetime.fromisoformat(s.replace("Z", "+00:00"))
fmt = lambda d: d.strftime("%Y-%m-%dT%H:%M:%SZ")

now = datetime.now(timezone.utc)
shift = now.replace(minute=0, second=0, microsecond=0) - parse(doc["properties"]["timeseries"][0]["time"])
for step in doc["properties"]["timeseries"]:
    step["time"] = fmt(parse(step["time"]) + shift)
doc["properties"]["meta"]["updated_at"] = fmt(now - timedelta(minutes=10))

json.dump(doc, open(target, "w"))
PY

nohup python3 -m http.server "$port" --bind 127.0.0.1 --directory "$dir" >"${dir}.log" 2>&1 &
echo "met.no stub serving ${dir} on http://127.0.0.1:${port}"
