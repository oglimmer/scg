#!/usr/bin/env bash
# Build, push and roll out SCG to https://scg.oglimmer.com/ (Helm chart: helm/scg).
#   ./oglimmer.sh build   build the arm64 image with the private card images and theme, push it, restart the pod
#   ./oglimmer.sh helm    apply the sealed Discord token, then helm upgrade --install the chart
#   ./oglimmer.sh seal    ask for the Discord bot token and write helm/sealed-discord.yaml (safe to commit)
set -euo pipefail
cd "$(dirname "$0")"

REGISTRY="registry.oglimmer.com"
RELEASE="scg"
NAMESPACE="${NAMESPACE:-default}"
SECRET="scg-discord"
# Private card images and theme. They never go into this public repo, only into the image.
PRIVATE_DIR="${SCG_PRIVATE_DIR:-$HOME/dev/scg-private}"
# Own docker-container builder, not Kiri's kiri-build: its docker.io mirror can give amd64 base
# images, and the cluster is all arm64 Raspberry Pis.
BUILDER="scg-builder"

ctx() { kubectl config current-context; }

theme() {
  local files=("$PRIVATE_DIR"/src/main/resources/*.theme)
  [ -f "${files[0]}" ] || { echo "No *.theme in $PRIVATE_DIR/src/main/resources" >&2; exit 1; }
  basename "${files[0]}" .theme
}

case "${1:-}" in
  build)
    theme >/dev/null
    private="$(mktemp -d)"
    trap 'rm -rf "$private"' EXIT
    # only the files the app reads, never the private repo's .git
    mkdir -p "$private/src/main/resources" "$private/src/main/webapp/images"
    cp "$PRIVATE_DIR"/src/main/resources/*.theme "$private/src/main/resources/"
    cp "$PRIVATE_DIR"/src/main/webapp/images/card[1-8].png "$private/src/main/webapp/images/"
    docker buildx inspect "$BUILDER" >/dev/null 2>&1 || docker buildx create --name "$BUILDER" --driver docker-container
    docker buildx build --pull --builder "$BUILDER" --platform linux/arm64 \
      --build-context scg-private="$private" \
      -t "$REGISTRY/scg:latest" -t "$REGISTRY/scg:$(git rev-parse --short HEAD)" --push .
    # Only the Helm Deployment: the old pre-Helm "scg" Deployment has the same name.
    if [ "$(kubectl get deployment "$RELEASE" -n "$NAMESPACE" -o jsonpath='{.metadata.labels.app\.kubernetes\.io/managed-by}' 2>/dev/null)" = "Helm" ]; then
      echo "Restarting $RELEASE in $(ctx)/$NAMESPACE"
      kubectl rollout restart "deployment/$RELEASE" -n "$NAMESPACE"
      kubectl rollout status "deployment/$RELEASE" -n "$NAMESPACE" --timeout=300s
    else
      echo "No Helm deployment yet: run ./oglimmer.sh helm"
    fi
    ;;
  helm)
    t="$(theme)"
    echo "helm upgrade --install $RELEASE (theme $t) in $(ctx)/$NAMESPACE"
    if [ -f helm/sealed-discord.yaml ]; then
      kubectl apply -n "$NAMESPACE" -f helm/sealed-discord.yaml
    else
      echo "No helm/sealed-discord.yaml: the bot stays off. Run ./oglimmer.sh seal first."
    fi
    helm upgrade --install "$RELEASE" helm/scg -n "$NAMESPACE" --set theme="$t" --wait --timeout 5m
    echo "Done: https://scg.oglimmer.com/"
    ;;
  seal)
    read -rsp "Discord bot token: " token; echo
    [ -n "$token" ] || { echo "No token given"; exit 1; }
    # the token goes through a pipe, never onto a command line
    kubectl create secret generic "$SECRET" -n "$NAMESPACE" \
      --from-env-file=<(printf 'DISCORD_TOKEN=%s\n' "$token") --dry-run=client -o yaml |
      kubeseal -n "$NAMESPACE" --format yaml > helm/sealed-discord.yaml
    echo "Wrote helm/sealed-discord.yaml. Roll it out: ./oglimmer.sh helm"
    ;;
  *) sed -n '2,5p' "$0"; exit 1 ;;
esac
