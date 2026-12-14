#!/usr/bin/env bash
# ============================================================================
# install-runner-sotina.sh — Installe un runner GitHub Actions self-hosted
# sur le serveur sotina, pour UN des deux dépôts (backend ou frontend).
#
# Contrairement à refonte_acteur_pj (un seul dépôt monorepo), ob_sotina_backend
# et ob_sotina_frontend sont deux dépôts GitHub distincts : il faut donc lancer
# ce script DEUX FOIS sur ce serveur (une fois par dépôt), avec un token et un
# nom de dossier différents à chaque fois, mais le même label "srv-sotina"
# (c'est ce label que les workflows ci.yml attendent dans "runs-on").
#
# PRÉ-REQUIS :
#   - setup-vm-sotina.sh déjà exécuté (Docker installé).
#   - Un token d'enregistrement frais par dépôt, récupéré sur GitHub juste
#     avant de lancer ce script : sur la page du dépôt concerné ->
#     Settings -> Actions -> Runners -> New self-hosted runner -> Linux.
#     Le token expire vite (~1h), donc le récupérer au dernier moment.
#
# Usage :
#   chmod +x install-runner-sotina.sh
#   ./install-runner-sotina.sh backend  <TOKEN_DU_DEPOT_ob_sotina_backend>
#   ./install-runner-sotina.sh frontend <TOKEN_DU_DEPOT_ob_sotina_frontend>
# ============================================================================
set -euo pipefail

APP="${1:-}"
TOKEN="${2:-}"

if [[ "$APP" != "backend" && "$APP" != "frontend" ]] || [[ -z "$TOKEN" ]]; then
    echo "❌ Usage : $0 <backend|frontend> <TOKEN_COPIE_DEPUIS_GITHUB>"
    exit 1
fi

REPO_URL="https://github.com/MikeDelta007/ob_sotina_${APP}"
RUNNER_VERSION="2.338.0"   # vérifier s'il y en a une plus récente :
                           # https://github.com/actions/runner/releases
LABEL="srv-sotina"
RUNNER_NAME="srv-sotina-${APP}"
INSTALL_DIR="$HOME/actions-runner-${APP}"

echo "=== Installation du runner pour ob_sotina_${APP} ($REPO_URL) ==="

mkdir -p "$INSTALL_DIR"
cd "$INSTALL_DIR"

if [[ ! -f actions-runner-linux-x64.tar.gz ]]; then
    curl -o actions-runner-linux-x64.tar.gz -L \
        "https://github.com/actions/runner/releases/download/v${RUNNER_VERSION}/actions-runner-linux-x64-${RUNNER_VERSION}.tar.gz"
fi

tar xzf ./actions-runner-linux-x64.tar.gz

# Dépendances système (sans sudo si déjà root, même constat que refonte_acteur_pj).
./bin/installdependencies.sh

# Ces serveurs n'ont pas forcément d'utilisateur applicatif dédié -- à adapter
# si le tien en a un (retirer cette ligne et lancer le script sous cet utilisateur).
export RUNNER_ALLOW_RUNASROOT=1

# Le nom du runner doit être unique par dépôt GitHub -- RUNNER_NAME sert aussi
# de nom au service systemd, pour que les deux runners cohabitent sans conflit.
./config.sh --url "$REPO_URL" \
    --token "$TOKEN" \
    --name "$RUNNER_NAME" \
    --labels "$LABEL" \
    --unattended

unset SUDO_USER
./svc.sh install
SERVICE_FILE=$(systemctl list-unit-files 2>/dev/null | awk -v n="$RUNNER_NAME" '$1 ~ n".service"{print $1}')
if [[ -n "$SERVICE_FILE" ]]; then
    sed -i 's/^User=.*/User=root/' "/etc/systemd/system/${SERVICE_FILE}"
    systemctl daemon-reload
fi
./svc.sh start
./svc.sh status

echo ""
echo "✅ Runner '$RUNNER_NAME' (label '$LABEL') installé et démarré pour ob_sotina_${APP}."
echo "   Vérifier sur GitHub : $REPO_URL/settings/actions/runners -- doit apparaître 'Idle' avec un point vert."
