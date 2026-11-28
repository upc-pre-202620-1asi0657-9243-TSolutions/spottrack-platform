#!/bin/bash
# Runs on every boot of the database VM: install Docker, mount the data disk,
# then make sure the mysql container is running.
set -euo pipefail

md() {
  curl -sf -H "Metadata-Flavor: Google" \
    "http://metadata.google.internal/computeMetadata/v1/instance/attributes/$1"
}
secret() { gcloud secrets versions access latest --secret="$PREFIX-$1"; }
running() { [ "$(docker inspect -f '{{.State.Running}}' "$1" 2>/dev/null)" = "true" ]; }

if ! command -v docker >/dev/null; then
  apt-get update
  apt-get install -y docker.io
fi
systemctl enable --now docker

# Data disk: formatted once, mounted on every boot.
DISK=/dev/disk/by-id/google-db-data
MNT=/mnt/data
blkid "$DISK" >/dev/null || mkfs.ext4 -F "$DISK"
mkdir -p "$MNT"
mountpoint -q "$MNT" || mount -o discard,defaults "$DISK" "$MNT"
grep -q " $MNT " /etc/fstab || echo "$DISK $MNT ext4 discard,defaults,nofail 0 2" >> /etc/fstab

PREFIX=$(md name-prefix)

# Users and database are only created on the first start (empty data dir).
# Published on every interface; the firewall only lets the backend VM reach 3306.
if ! running mysql; then
  docker rm -f mysql 2>/dev/null || true
  docker run -d --name mysql --restart=always \
    -p 3306:3306 \
    -v "$MNT/mysql:/var/lib/mysql" \
    -e MYSQL_ROOT_PASSWORD="$(secret mysql-root-password)" \
    -e MYSQL_DATABASE=spottrack \
    -e MYSQL_USER=spottrack \
    -e MYSQL_PASSWORD="$(secret db-password)" \
    mysql:8.4
fi
