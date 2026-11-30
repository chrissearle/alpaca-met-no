#!/usr/bin/env bash
# Runs ConformU's Alpaca protocol and device conformance checks against every device type on Device Number 0,
# reports each run (see conformu-report.sh), and fails if any run found errors or issues.
#
#   ci/conformu-check.sh <conformu binary> <server base URL> <output dir>
#
# ConformU's console output (its full log) stays visible in the step output.
# On Linux ConformU needs the ICU library (libicu); GitHub's ubuntu-latest runners already have it.
set -uo pipefail

conformu=$1
base_url=${2%/}
out=$3
here=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$out"
failed=0

for device in SafetyMonitor ObservingConditions; do
    uri="${base_url}/api/v1/$(tr "[:upper:]" "[:lower:]" <<<"$device")/0"

    echo "::group::ConformU alpacaprotocol ${device} 0"
    "$conformu" alpacaprotocol "$uri" -n "${out}/${device}-alpacaprotocol.log" || failed=1
    echo "::endgroup::"
    "${here}/conformu-report.sh" "${device} 0 (alpacaprotocol)" "${out}/${device}-alpacaprotocol.log"

    echo "::group::ConformU conformance ${device} 0"
    "$conformu" conformance "$uri" -n "${out}/${device}-conformance.log" -r "${out}/${device}-conformance.json" || failed=1
    echo "::endgroup::"
    "${here}/conformu-report.sh" "${device} 0 (conformance)" "${out}/${device}-conformance.log" "${out}/${device}-conformance.json"
done

exit "$failed"
