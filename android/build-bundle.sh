#!/usr/bin/env bash
set -euo pipefail

# Builds a release Android App Bundle signed with the Transit upload key from the
# system keyring. With --publish-internal it uploads the bundle to the Google
# Play Internal testing track, with --publish-closed to Closed testing (alpha). While the app is still a draft in Play Console,
# Google accepts only draft releases; the script then creates one and says so.

project_dir="$(cd "$(dirname "$0")" && pwd)"
step_wrapper="$project_dir/../../step/gradlew"
package_name="uk.hrebeni.iasitransport"
publish=false
track="internal"
track_label="Internal testing"

case "${1:-}" in
    "") ;;
    --publish-internal) publish=true ;;
    --publish-closed) publish=true; track="alpha"; track_label="Closed testing" ;;
    -h|--help) echo "Usage: $0 [--publish-internal | --publish-closed]"; exit 0 ;;
    *) echo "Usage: $0 [--publish-internal | --publish-closed]" >&2; exit 2 ;;
esac

export TRANSIT_KEYSTORE_PATH="${TRANSIT_KEYSTORE_PATH:-$HOME/.android/transit-release.jks}"
export TRANSIT_KEY_ALIAS="${TRANSIT_KEY_ALIAS:-transit}"
export TRANSIT_KEYSTORE_PASSWORD="${TRANSIT_KEYSTORE_PASSWORD:-$(secret-tool lookup service transit account release-keystore 2>/dev/null || true)}"
export TRANSIT_KEY_PASSWORD="${TRANSIT_KEY_PASSWORD:-$TRANSIT_KEYSTORE_PASSWORD}"
export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"

if [[ -z "$TRANSIT_KEYSTORE_PASSWORD" ]]; then
    echo "Transit release signing password was not found in the system keyring." >&2
    exit 1
fi
if [[ ! -f "$TRANSIT_KEYSTORE_PATH" ]]; then
    echo "Keystore not found: $TRANSIT_KEYSTORE_PATH" >&2
    exit 1
fi

bash "$step_wrapper" -p "$project_dir" --no-daemon --console=plain :app:bundleRelease

bundle_path="$project_dir/app/build/outputs/bundle/release/app-release.aab"
if [[ ! -f "$bundle_path" ]]; then
    echo "Gradle finished but the app bundle was not found: $bundle_path" >&2
    exit 1
fi
echo
echo "Built: $bundle_path"
sha256sum "$bundle_path"

[[ "$publish" == true ]] || exit 0

sa_json="${PLAY_SERVICE_ACCOUNT_JSON:-$project_dir/.play-signing/google-play-service-account.json}"
[[ -f "$sa_json" ]] || { echo "Google Play service-account key not found: $sa_json" >&2; exit 1; }

b64url() { base64 | tr -d '\n=' | tr '+/' '-_'; }
key_dir="$(mktemp -d)"
trap 'rm -rf "$key_dir"' EXIT
jq -r '.private_key' "$sa_json" > "$key_dir/key.pem"
iat="$(date +%s)"
token_url="$(jq -r '.token_uri // "https://oauth2.googleapis.com/token"' "$sa_json")"
payload="$(jq -cn --arg iss "$(jq -r .client_email "$sa_json")" --arg aud "$token_url" --argjson iat "$iat" \
    '{iss: $iss, scope: "https://www.googleapis.com/auth/androidpublisher", aud: $aud, iat: $iat, exp: ($iat + 3600)}')"
unsigned="$(printf '%s' '{"alg":"RS256","typ":"JWT"}' | b64url).$(printf '%s' "$payload" | b64url)"
signature="$(printf '%s' "$unsigned" | openssl dgst -sha256 -sign "$key_dir/key.pem" -binary | b64url)"
access_token="$(curl --fail-with-body --silent --show-error --request POST "$token_url" \
    --data-urlencode 'grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer' \
    --data-urlencode "assertion=$unsigned.$signature" | jq -er '.access_token')"

api="https://androidpublisher.googleapis.com/androidpublisher/v3/applications/$package_name"
upload_api="https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/$package_name"

play_request() {
    local out status
    out="$(mktemp)"
    status="$(curl --silent --show-error --output "$out" --write-out '%{http_code}' \
        --header "Authorization: Bearer $access_token" "$@")" || { cat "$out" >&2; rm -f "$out"; return 1; }
    if [[ ! "$status" =~ ^2 ]]; then
        echo "Google Play API returned HTTP $status:" >&2; cat "$out" >&2; echo >&2
        rm -f "$out"; return 1
    fi
    cat "$out"; rm -f "$out"
}

echo
echo "Publishing to Google Play $track_label..."
edit_id="$(play_request --request POST --header 'Content-Type: application/json' --data '{}' "$api/edits" | jq -er '.id')"
version_code="$(play_request --max-time 600 --request POST --header 'Content-Type: application/octet-stream' \
    --data-binary "@$bundle_path" "$upload_api/edits/$edit_id/bundles?uploadType=media" | jq -er '.versionCode | tostring')"

release_notes="${PLAY_RELEASE_NOTES:-Bug fixes and improvements.}"
track_payload() {
    jq -cn --arg track "$track" --arg code "$version_code" --arg notes "$release_notes" --arg status "$1" \
        '{track: $track, releases: [{versionCodes: [$code], status: $status, releaseNotes: [{language: "en-US", text: $notes}]}]}'
}

# A draft app accepts only draft releases. Google reports this either on the
# track update or only on commit, so fall back to draft at either step.
put_track_and_commit() {
    play_request --request PUT --header 'Content-Type: application/json' \
        --data "$(track_payload "$1")" "$api/edits/$edit_id/tracks/$track" >/dev/null &&
        commit_edit
}

# When the app has rejected or pending changes, Google refuses to auto-submit
# for review; commit anyway and leave "Send for review" to Play Console.
commit_edit() {
    local err
    if ! err="$(play_request --request POST "$api/edits/$edit_id:commit" 2>&1 >/dev/null)"; then
        if grep -q 'changesNotSentForReview' <<< "$err"; then
            touch "$key_dir/not-sent-for-review"
            play_request --request POST "$api/edits/$edit_id:commit?changesNotSentForReview=true" >/dev/null
        else
            echo "$err" >&2
            return 1
        fi
    fi
}

status="completed"
if ! error_output="$(put_track_and_commit completed 2>&1)"; then
    if grep -qi 'draft app' <<< "$error_output"; then
        status="draft"
        put_track_and_commit draft
    else
        echo "$error_output" >&2
        exit 1
    fi
fi
if [[ "$status" == "draft" ]]; then
    echo "Uploaded version code $version_code to $track_label as a DRAFT release."
    echo "The app is still a draft in Play Console: finish its setup there and roll the release out."
else
    echo "Published version code $version_code to Google Play $track_label."
fi
if [[ -e "$key_dir/not-sent-for-review" ]]; then
    echo "Changes were NOT sent for review automatically: open Play Console → Publishing overview → Send for review."
fi
