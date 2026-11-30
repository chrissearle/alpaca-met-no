#!/usr/bin/env bash
# Turns one ConformU run into a markdown section (and, on GitHub Actions, annotations).
#
#   ci/conformu-report.sh <title> <log file> [results.json]
#
# conformance runs write a JSON results file (-r); alpacaprotocol runs only write a log, so their
# counts and messages are read from the log's "Found ..." line and its "... Summary" sections.
# Markdown goes to $GITHUB_STEP_SUMMARY when set, otherwise to stdout, so it also works locally.
set -euo pipefail

title=$1
log=$2
json=${3:-}
summary=${GITHUB_STEP_SUMMARY:-/dev/stdout}
entries=$(mktemp)
trap 'rm -f "$entries"' EXIT

if [[ -n "$json" && -f "$json" ]]; then
    errors=$(jq '.ErrorCount' "$json")
    issues=$(jq '.IssueCount' "$json")
    information="-"
    jq -r '(.Errors[] | ["Error", .Key, .Value]), (.Issues[] | ["Issue", .Key, .Value])
        | map(gsub("[\r\n\t]+"; " ") | sub(" +$"; "")) | @tsv' "$json" >"$entries"
elif [[ -f "$log" ]]; then
    found=$(grep -Eo 'Found [0-9]+ errors?, [0-9]+ issues? and [0-9]+ information messages?' "$log" | tail -1 || true)
    if [[ -z "$found" ]] && grep -q 'Congratulations there were no errors, issues or information alerts' "$log"; then
        # A perfect run has no "Found ..." line, only this message.
        errors=0 issues=0 information=0
    elif [[ -z "$found" ]]; then
        errors=1 issues=0 information="-"
        printf 'Error\tConformU\tNo result summary in the log - the run did not complete\n' >"$entries"
    else
        errors=$(sed -E 's/^Found ([0-9]+) .*/\1/' <<<"$found")
        issues=$(sed -E 's/.* ([0-9]+) issues? .*/\1/' <<<"$found")
        information=$(sed -E 's/.* ([0-9]+) information .*/\1/' <<<"$found")
        awk '
            /Error Summary/               { severity = "Error"; next }
            /Issue Summary/               { severity = "Issue"; next }
            /Information Message Summary/ { severity = "Information"; next }
            { sub(/\r$/, "") }  # ConformU writes Windows line endings
            severity != "" && index($0, " ==> ") {
                line = $0
                sub(/^[0-9:.]+ +/, "", line)
                split_at = index(line, " ==> ")
                key = substr(line, 1, split_at - 1); sub(/ +$/, "", key)
                message = substr(line, split_at + 5); sub(/ +$/, "", message)
                printf "%s\t%s\t%s\n", severity, key, message
            }
        ' "$log" >"$entries"
    fi
else
    errors=1 issues=0 information="-"
    printf 'Error\tConformU\tNo log file at %s - ConformU did not run\n' "$log" >"$entries"
fi

if [[ "$errors" -eq 0 && "$issues" -eq 0 ]]; then status="✅"; else status="❌"; fi

{
    echo "### ${status} ConformU: ${title}"
    echo
    echo "| Errors | Issues | Information |"
    echo "|---|---|---|"
    echo "| ${errors} | ${issues} | ${information} |"
    echo
    if [[ -s "$entries" ]]; then
        echo "| Severity | Test | Message |"
        echo "|---|---|---|"
        while IFS=$'\t' read -r severity key message; do
            echo "| ${severity} | ${key//|/\\|} | ${message//|/\\|} |"
        done <"$entries"
        echo
    fi
} >>"$summary"

# Annotations show on the run page and in PR checks; GitHub displays at most 10 of each kind per step.
if [[ "${GITHUB_ACTIONS:-}" == "true" ]]; then
    escape() { local s=${1//'%'/'%25'}; s=${s//$'\r'/'%0D'}; echo "${s//$'\n'/'%0A'}"; }
    while IFS=$'\t' read -r severity key message; do
        case "$severity" in
            Error) echo "::error title=ConformU ${title}::$(escape "${key}: ${message}")" ;;
            Issue) echo "::warning title=ConformU ${title}::$(escape "${key}: ${message}")" ;;
        esac
    done <"$entries"
fi
