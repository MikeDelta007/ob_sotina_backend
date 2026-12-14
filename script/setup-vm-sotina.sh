#!/usr/bin/env bash
# ============================================================================
# setup-vm-sotina.sh — Prépare le serveur sotina (Docker + dossiers + .env)
#
# Même principe que refonte_acteur_pj/script/setup-vm.sh.
#
# PRÉ-REQUIS : être root ou avoir sudo.
# Usage : chmod +x setup-vm-sotina.sh && sudo ./setup-vm-sotina.sh
# ============================================================================
set -euo pipefail

echo "=== Installation sur $(hostname) ==="

# ── Docker ──────────────────────────────────────────────────────────────
if command -v docker &>/dev/null; then
    echo "Docker déjà installé, on passe."
else
    echo "--- Installation de Docker ---"
    # ⚠️ Suppose un serveur Debian/Ubuntu. Si c'est une autre distribution,
    # adapter DOCKER_OS/DOCKER_CODENAME (voir https://docs.docker.com/engine/install/).
    DOCKER_OS="debian"
    DOCKER_CODENAME="bookworm"

    apt-get update
    apt-get install -y ca-certificates curl gnupg
    install -m 0755 -d /etc/apt/keyrings
    curl -fsSL "https://download.docker.com/linux/${DOCKER_OS}/gpg" | gpg --dearmor -o /etc/apt/keyrings/docker.gpg
    chmod a+r /etc/apt/keyrings/docker.gpg

    echo \
      "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.gpg] https://download.docker.com/linux/${DOCKER_OS} \
      ${DOCKER_CODENAME} stable" \
      > /etc/apt/sources.list.d/docker.list

    apt-get update
    apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin

    # Pour que le runner (tournant sous l'utilisateur SSH) lance docker sans sudo.
    /usr/sbin/usermod -aG docker "${SUDO_USER:-$USER}"
    echo "⚠️  Reconnecte-toi en SSH (ou relance 'newgrp docker') pour que l'appartenance au groupe docker prenne effet."
fi

# ── Dossiers + .env ─────────────────────────────────────────────────────
mkdir -p /opt/sotina/ob-sotina-backend /opt/sotina/ob-sotina-frontend
chown -R "${SUDO_USER:-$USER}:${SUDO_USER:-$USER}" /opt/sotina

# Backend : les clés ci-dessous surchargent application.properties via le
# binding "relaxed" de Spring Boot (spring.data.mongodb.host <-> SPRING_DATA_MONGODB_HOST,
# etc.) -- aucune modification du code n'est nécessaire. api.yas.password
# référence littéralement ${YAS_PASSWORD}, d'où le nom différent pour cette clé.
cat > /opt/sotina/ob-sotina-backend/.env <<'EOF'
SPRING_DATA_MONGODB_HOST=localhost
SPRING_DATA_MONGODB_PORT=27017
SPRING_DATA_MONGODB_DATABASE=office_du_bac_sotina
SPRING_DATA_MONGODB_USERNAME=admin
SPRING_DATA_MONGODB_PASSWORD=<MOT_DE_PASSE_MONGO_PROD>
SPRING_DATA_MONGODB_AUTHENTICATION_DATABASE=admin

SPRING_MAIL_PASSWORD=<MOT_DE_PASSE_MAIL_PROD>
WHATSAPP_API_ACCESS_TOKEN=<TOKEN_WHATSAPP_PROD>
YAS_PASSWORD=<MOT_DE_PASSE_YAS_SMS_PROD>
EOF

# Frontend : rien de sensible au runtime (NEXT_PUBLIC_* est figé au build),
# mais --env-file exige que le fichier existe.
touch /opt/sotina/ob-sotina-frontend/.env

chmod 600 /opt/sotina/ob-sotina-backend/.env /opt/sotina/ob-sotina-frontend/.env

echo ""
echo "✅ /opt/sotina/{ob-sotina-backend,ob-sotina-frontend}/.env créés."
echo "⚠️  À compléter à la main dans ob-sotina-backend/.env :"
echo "   - <MOT_DE_PASSE_MONGO_PROD> / <MOT_DE_PASSE_MAIL_PROD> / <TOKEN_WHATSAPP_PROD> / <MOT_DE_PASSE_YAS_SMS_PROD>"
echo "   (valeurs actuellement en clair dans application.properties -- à rotater une fois migrées ici)"
