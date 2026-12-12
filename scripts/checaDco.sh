#!/usr/bin/env bash
# Confere que todo commit do intervalo tem "Signed-off-by:". Uso: scripts/checaDco.sh <base>..<head>
# Localmente: scripts/checaDco.sh origin/main..HEAD
set -euo pipefail

range="${1:?uso: checaDco.sh <base>..<head>}"
faltando=0
for sha in $(git rev-list --no-merges "$range"); do
  if ! git show -s --format=%B "$sha" | grep -qE '^Signed-off-by: .+ <.+>$'; then
    echo "sem Signed-off-by: $(git show -s --format='%h %s' "$sha")"
    faltando=1
  fi
done

if [ "$faltando" -ne 0 ]; then
  echo "Assine os commits com 'git commit -s' (veja CONTRIBUTING.md, seção DCO)."
  exit 1
fi
echo "DCO ok em $range"
