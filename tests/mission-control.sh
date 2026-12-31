#!/usr/bin/env bash
# Run only with a trusted local Mission Control repository and revision.
set -euo pipefail

if [[ $# != 2 ]]; then
  echo 'Usage: tests/mission-control.sh LOCAL_CHECKOUT REVISION' >&2
  exit 2
fi
cli="$(cd "$(dirname "$0")/.." && pwd)/target/auto-mate/auto-mate"
[[ -x "$cli" ]] || { echo 'Run sbt stage first.' >&2; exit 1; }
source_root=$(git -C "$1" rev-parse --show-toplevel)
revision=$(git -C "$source_root" rev-parse --verify --end-of-options "$2^{commit}")
scratch=$(mktemp -d)
project="$scratch/project"
cleanup() {
  if [[ -f "$project/.config/mise/config.toml" ]]; then
    mise untrust "$project/.config/mise/config.toml" || echo 'Could not remove temporary mise trust' >&2
  fi
  rm -rf -- "$scratch"
}
trap cleanup EXIT
git clone -q --local --shared --no-checkout "$source_root" "$project"
cd "$project"
git remote remove origin
git checkout -q --detach "$revision"
echo "Testing Mission Control at $revision"
mise trust .config/mise/config.toml

"$cli" migration --require checks --require validate:factory --require factory \
  --require factory:bundle:check --require openspec:check --require factory:brief \
  --require factory:summary --require factory:health --require validate:web-assets

# Compare successful checks and deliberately introduce drift only in the scratch copy.
compare_failure() {
  local expected=$1 old=0 new=0
  shift
  mise run "$@" > "$scratch/mise.log" 2>&1 || old=$?
  "$cli" run "$@" > "$scratch/auto.log" 2>&1 || new=$?
  if [[ $old != 1 || $new != 1 ]] || ! grep -Fq "$expected" "$scratch/mise.log" ||
      ! grep -Fq "$expected" "$scratch/auto.log"; then
    cat "$scratch/mise.log" "$scratch/auto.log" >&2
    return 1
  fi
  echo "Both runners rejected $expected"
}

compare_drift() {
  local task=$1 file=$2
  mise run "$task"
  "$cli" run "$task"
  printf '\n# drift\n' >> "$file"
  cp "$file" "$scratch/changed"
  compare_failure "${file##*/}" "$task"
  cmp "$file" "$scratch/changed"
  git restore -- "$file"
}

mise run validate:factory
"$cli" run validate:factory
compare_failure 'missing draft missing-migration-check' checks -- draft missing-migration-check
compare_drift factory:bundle:check tests/bundle-fixtures/factory/.agents/skills/mission-control/SKILL.md
compare_drift openspec:check tests/openspec-ext-fixtures/openspec/schemas/html-design/schema.yaml
if grep -Fq 'moonrockz-design snapshot: OK' "$scratch/auto.log"; then
  echo 'The second schema ran after the first failed.' >&2
  exit 1
fi

# Share one disposable ledger. Fix the replay clock for byte-for-byte comparisons.
mise run factory -- open trial-migration --base-branch main --require-check validate:factory --storage local
"$cli" run factory -- record-evidence trial-migration --evidence-id ev-1 --check validate:factory \
  --kind structural --revision "$revision" --outcome passed --command 'auto-mate run validate:factory' --storage local
compare_json() {
  mise run "$@" --json > "$scratch/mise.json"
  "$cli" run "$@" --json > "$scratch/auto.json"
  python3 -m json.tool "$scratch/auto.json" > /dev/null
  cmp "$scratch/mise.json" "$scratch/auto.json"
  echo "Matching JSON for $*"
}
compare_json factory:brief -- trial-migration --storage local --now 2000000000000
compare_json factory:summary -- trial-migration --storage local --now 2000000000000
compare_json factory:health -- --storage local
compare_json factory -- converge --base HEAD~1
git diff --exit-code HEAD --stat
