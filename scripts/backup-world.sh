#!/usr/bin/env bash
# Бэкап мира HaswellCore/Minecraft 1.7.10 с ротацией.
#
#   ./scripts/backup-world.sh [каталог-сервера] [сколько-хранить]
#
# По умолчанию каталог сервера — текущий, хранить 7 последних архивов.
# Архивирует: world/, world/DIM-1 (Незер), world/DIM1 (Энд), world/level.dat*.
#
# ВАЖНО: для консистентности сервер должен быть остановлен. Если запущен -
# сначала в консоли сервера: save-off / save-all / save-on, либо stop.
set -euo pipefail

SERVER_DIR="${1:-.}"
KEEP="${2:-7}"
WORLD="$SERVER_DIR/world"

if [ ! -d "$WORLD" ]; then
    echo "Мир не найден: $WORLD" >&2
    exit 1
fi

# Простая защита от бэкапа работающего сервера: свежая сессия = скорее всего запущен.
if [ -f "$WORLD/session.lock" ] && [ -n "$(find "$WORLD/session.lock" -cmin -1 2>/dev/null)" ]; then
    echo "ВНИМАНИЕ: world/session.lock изменён меньше минуты назад - сервер, возможно, запущен."
    echo "Сделайте save-off/save-all/save-on или остановите сервер, иначе бэкап может быть несогласованным."
fi

BACKUPS="$SERVER_DIR/backups"
STAMP="$(date +%Y%m%d-%H%M%S)"
ARCHIVE="$BACKUPS/backup-$STAMP.tar.gz"
mkdir -p "$BACKUPS"

cd "$SERVER_DIR"
PARTS=(world)
[ -d world/DIM-1 ] && PARTS+=(world/DIM-1)
[ -d world/DIM1 ] && PARTS+=(world/DIM1)

tar -czf "$ARCHIVE" "${PARTS[@]}"
echo "Готово: $ARCHIVE ($(du -h "$ARCHIVE" | cut -f1))"

# Ротация: оставляем последние KEEP архивов (имена сортируются хронологически).
mapfile -t ALL < <(ls -1 "$BACKUPS"/backup-*.tar.gz 2>/dev/null | sort)
TOTAL="${#ALL[@]}"
if [ "$TOTAL" -gt "$KEEP" ]; then
    for ((i = 0; i < TOTAL - KEEP; i++)); do
        rm -f "${ALL[$i]}"
        echo "Удалён старый: ${ALL[$i]}"
    done
fi