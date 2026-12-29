#!/usr/bin/env bash
# Recover only the SDK pinned by the previously authorized encrypted transfer.
# Never write the password, AAR or transfer bytes to logs, caches or artifacts.
set -euo pipefail
umask 077
: "${RUNNER_TEMP:?Runner temporary directory required}"
: "${GITHUB_ENV:?GitHub Actions environment file required}"
: "${GH_TOKEN:?Repository read token required}"
[[ "${GITHUB_REPOSITORY:-}" == 'TifloAcosta/tifloacosta-app' ]]
if ! [[ "${SDK_TRANSFER_PASSWORD:-}" =~ ^[[:xdigit:]]{64}$ ]]; then
    echo 'Existing ShazamKit SDK transfer secret is unavailable or invalid.' >&2
    exit 1
fi
dir="$RUNNER_TEMP/tiflo-shazam-sdk"
mkdir -m 700 -- "$dir"
trap 'rm -rf -- "$dir"' EXIT
while read -r sha; do
  gh api "repos/$GITHUB_REPOSITORY/git/blobs/$sha" | jq -er '.content' | base64 --decode
done > "$dir/sdk-transfer.enc" <<'BLOBS'
5ab6452e32701ea7e81e1ad0a684b698a7791580
f60ed5688ab3e15ec9be582dd005edd2a1c5b027
42c590f82463c7e0ebc9e5dc6475e0787ee34f28
07cf25c845553140e87bfa27c644241cd21dc26e
3a06133ad1186f41b484905e025290a1b148d86e
772041b761702a0bd22e87be2a4fe4e287cb0cbd
f349a75d64ccd639cfdc18a02a611c04cd8b7fb1
5c3b2a401d6922896df89af600c0145d0885a885
bd3f102791e7c129ff7687d1dd10ce8ee224012e
01789df104c0c9c4dd6141cd8f7357e74b17b53b
be12665a1ba59847b23d95df871676813abb568d
a5a161210cd6a7f141622eb1aa346c3c9776246d
29ad36222209d4846b885edc292857ce61163752
208d1e5a30c63b24b2fb916e4d70bbcc20827559
9b75b622ac92390c4b9909a80aadc0eb6cbf24ae
5c92b2e5904eea3d9c112fc5af30fba7472d1214
34df1c263ec3457691fce81dade1984218d703a3
70e89fb70d2e7e65dce539aee64e9899491b6e05
9207a687044dae1fb606fb79d7d3d23c4e26efd0
6c8caf6b09002252c6335704f869ddc485fad9b6
ddb52a2378c4401d3310627b27558b8af0a3a618
eb188d2e1d3ff9014dd26621268aaa2d0b23d705
5a62e4632aceeb8b8b7f5926d9066036c30e264e
dcef60ef1bf96ec966049776c71a50bfc4591f30
BLOBS
printf '%s  %s\n' 30ac7d3da61e634e7339468cf2e3bcad29dbb18daf2700905a7d2e7fc5b21e34 "$dir/sdk-transfer.enc" | sha256sum --check
openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 -pass env:SDK_TRANSFER_PASSWORD -in "$dir/sdk-transfer.enc" -out "$dir/shazamkit.aar"
printf '%s  %s\n' e85310c6737f1025a3b0f7852fa73f06840fad5b484ea38ca4912d5d8ad2bc86 "$dir/shazamkit.aar" | sha256sum --check
{
  printf 'ORG_GRADLE_PROJECT_tifloShazamAar=%s\n' "$dir/shazamkit.aar"
  printf '%s\n' 'ORG_GRADLE_PROJECT_tifloShazamEndpoint=https://shazam-token.tifloacosta.com/v1/shazam/token'
  printf '%s\n' 'ORG_GRADLE_PROJECT_tifloShazamCloudProject=1003706088304'
} >> "$GITHUB_ENV"
rm -f -- "$dir/sdk-transfer.enc"
trap - EXIT


