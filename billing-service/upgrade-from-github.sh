#!/usr/bin/env bash
# Bootstrap a tagged release alongside the currently installed billing project.
set -Eeuo pipefail
umask 077
[[ $EUID == 0 ]] || { echo "Run this script with sudo" >&2; exit 1; }
tag=${1:-}
[[ $tag =~ ^billing-v(0|[1-9][0-9]{0,5})\.(0|[1-9][0-9]{0,5})\.(0|[1-9][0-9]{0,5})$ ]] ||
    { echo "Pass the published panel tag, for example billing-v1.0.0" >&2; exit 1; }
release_root=/opt/pasarguard-billing/releases
install -d -m 700 "$release_root"
release="$release_root/$tag"
if [[ ! -d $release ]]; then
    work=$(mktemp -d "$release_root/.download.XXXXXX")
    trap 'rm -rf -- "$work"' EXIT
    git clone --quiet --depth 1 --branch "$tag" --single-branch \
        https://github.com/danialrad04-sketch/panel-pasargaurd-plus.git "$work"
    mv -T -- "$work" "$release"
fi
settings="$release/billing-service/.env"
if [[ ! -f $settings ]]; then
    container=$(docker ps -a --filter label=com.docker.compose.project=billing-service \
        --filter label=com.docker.compose.service=billing --format '{{.ID}}')
    if [[ -n $container && $container != *$'\n'* ]]; then
        existing=$(docker inspect --format '{{index .Config.Labels "com.docker.compose.project.working_dir"}}' "$container")
        if [[ $existing == /* && -f $existing/.env && ! -L $existing/.env ]]; then
            install -m 600 "$existing/.env" "$settings"
        fi
    fi
fi
bash "$release/billing-service/install.sh" --update
