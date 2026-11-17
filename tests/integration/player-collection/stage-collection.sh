#!/usr/bin/env bash
set -euo pipefail
# Archive a reviewed revision without checking out or changing its source worktree.
source_repo=${1:?Usage: stage-collection.sh SOURCE_REPOSITORY [COMMIT]}
revision=${2:-HEAD}
root=$(git rev-parse --show-toplevel)
destination="$root/tests/integration/player-collection/.local/collection-source"
commit=$(git -C "$source_repo" rev-parse --verify "$revision^{commit}")
git -C "$source_repo" cat-file -e "$commit:services/collection-service/pom.xml"
if [[ -e "$destination" ]]; then
  echo 'Staged source already exists; use a fresh integration worktree or remove only the disposable .local directory.' >&2
  exit 1
fi
mkdir -p "$destination"
git -C "$source_repo" archive "$commit" services/collection-service | tar -x -C "$destination"
chmod -R u+rwX,go+rX "$destination"
printf '%s\n' "$commit" > "$root/tests/integration/player-collection/.local/collection-commit"
echo "$destination/services/collection-service"
