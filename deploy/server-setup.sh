#!/usr/bin/env bash
# D-053: pregătirea VM-ului Azure (Ubuntu 24.04). Se rulează cu sudo, din folderul cu fișierele
# din deploy/; se poate rula din nou (fiecare pas verifică dacă e deja făcut).
# - Docker Engine + pluginul compose, din repo-ul apt al Docker; log-uri rotite (10m x 3).
# - Swap de 2 GB (1 GB RAM nu ajunge la vârfuri).
# - Actualizări automate de securitate (unattended-upgrades), fără repornire automată.
# - /opt/p21 (fișierele de deploy) și /var/backups/p21 (backup zilnic, ultimele 7).
set -euo pipefail

[ "$(id -u)" -eq 0 ] || { echo "Rulați cu sudo." >&2; exit 1; }
src="$(cd "$(dirname "$0")" && pwd)"
user=${SUDO_USER:-azureuser}

# Docker (https://docs.docker.com/engine/install/ubuntu/)
if ! command -v docker >/dev/null; then
    apt-get update
    apt-get install -y ca-certificates curl
    install -m 0755 -d /etc/apt/keyrings
    curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
    chmod a+r /etc/apt/keyrings/docker.asc
    . /etc/os-release
    echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu ${UBUNTU_CODENAME:-$VERSION_CODENAME} stable" \
        > /etc/apt/sources.list.d/docker.list
    apt-get update
    apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
fi
cat > /etc/docker/daemon.json <<'JSON'
{
  "log-driver": "json-file",
  "log-opts": { "max-size": "10m", "max-file": "3" }
}
JSON
systemctl enable docker
systemctl restart docker
usermod -aG docker "$user"

# Swap de 2 GB
if ! swapon --show=NAME --noheadings | grep -qx /swapfile; then
    [ -f /swapfile ] || fallocate -l 2G /swapfile
    chmod 600 /swapfile
    mkswap /swapfile
    swapon /swapfile
fi
grep -q '^/swapfile ' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
echo 'vm.swappiness=10' > /etc/sysctl.d/99-p21.conf
sysctl -q --system

# Actualizări automate de securitate; repornirea rămâne manuală.
apt-get install -y unattended-upgrades
cat > /etc/apt/apt.conf.d/20auto-upgrades <<'CONF'
APT::Periodic::Update-Package-Lists "1";
APT::Periodic::Unattended-Upgrade "1";
CONF
cat > /etc/apt/apt.conf.d/52p21-unattended-upgrades <<'CONF'
Unattended-Upgrade::Automatic-Reboot "false";
CONF
systemctl enable --now unattended-upgrades

# Fișierele de deploy
install -d -m 750 -o "$user" -g "$user" /opt/p21 /opt/p21/db-init
install -m 640 -o "$user" -g "$user" "$src/docker-compose.prod.yml" "$src/Caddyfile" "$src/check.sql" /opt/p21/
install -m 750 -o "$user" -g "$user" "$src/make-env.sh" "$src/deploy.sh" /opt/p21/
# db-init se montează în containerul postgres, care îl citește ca alt utilizator.
install -m 755 "$src/db-init/10-roles.sh" /opt/p21/db-init/
chmod 755 /opt/p21/db-init

# Backup zilnic la 03:00, ora României
install -d -m 700 /var/backups/p21
install -m 750 "$src/backup.sh" /usr/local/sbin/p21-backup
install -m 644 "$src/p21-backup.service" "$src/p21-backup.timer" /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now p21-backup.timer

echo "Gata. Docker $(docker --version | cut -d' ' -f3) · compose $(docker compose version --short)"
swapon --show
systemctl list-timers p21-backup.timer --no-pager
