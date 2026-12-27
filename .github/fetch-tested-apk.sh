#!/bin/bash
# Gets the signed APK for a release from the run that tested the same commit on main, so nothing is tested twice.
# Waits for that run if it is still going. Usage: fetch-tested-apk.sh <commit> <tag>, needs GH_TOKEN and GH_REPO.
set -euo pipefail
commit=$1
tag=$2
for _ in $(seq 90); do
    # Newest run first; a rerun keeps its number and updates its result
    run=$(gh api "repos/$GH_REPO/actions/workflows/android.yml/runs?head_sha=$commit&branch=main&event=push&per_page=1" \
        --jq '.workflow_runs[0] | select(.) | "\(.id) \(.status) \(.conclusion)"')
    read -r id status result <<<"$run" || true
    [ -n "${id:-}" ] || { echo "No run on main for $commit. Push the commit to main first."; exit 1; }
    [ "$status" != completed ] || break
    echo "Waiting for run $id: $status"
    sleep 20
done
[ "$status $result" = "completed success" ] || { echo "Run $id on main is not green: $status $result"; exit 1; }
gh run download "$id" -R "$GH_REPO" -n apk -D out
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
badging=$("$tools/aapt2" dump badging out/sunset-ride.apk)
[[ $badging == *"versionName='${tag#v}'"* ]] || { echo "The APK is not version ${tag#v}"; exit 1; }
echo "Tested in run $id: out/sunset-ride.apk, version ${tag#v}"
