#!/usr/bin/env bash
# rollback_osd_doble.sh — anula el fix OSD-doble y restaura el estado exacto anterior
# Uso:  bash rollback_osd_doble.sh          (revert limpio, conserva historia)
#       bash rollback_osd_doble.sh --hard   (reset duro al ancla, reescribe master)
set -e
if [ "$1" = "--hard" ]; then
  git fetch origin
  git checkout master && git reset --hard rollback-osd-doble-2026-12-08
  git push --force-with-lease origin master
  echo "RESTAURADO (hard): master == 4c0c7a5910adb34f94d6d9e89d79ba27c1e18965"
else
  git fetch origin
  git checkout master
  git revert --no-edit HEAD   # el commit del fix es el ultimo; revert lo anula
  git push origin master
  echo "RESTAURADO (revert): contenido identico al ancla 4c0c7a5, historia conservada"
fi
