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
  --require factory:summary --require factory:health --require validate:web-assets \
  --require validate:openspec --require validate \
  --require list-tasks --require lint:yaml --require rdf:tests:sync --require rego:engine \
  --require build:glibc --require test:native-zig --require test:browser --require test:rego-wasm \
  --require extension:kits --require test:extension-kits --require test:scala-consumer --require test:tutorials

mise run list-tasks > "$scratch/mise.tasks"
"$cli" run list-tasks > "$scratch/auto.tasks"
cmp "$scratch/mise.tasks" "$scratch/auto.tasks"
mise run lint:yaml
"$cli" run lint:yaml
mise run rego:engine
engine=_build/rego-engine/rego-engine.wasm
mv "$engine" "$scratch/mise.wasm"
"$cli" run rego:engine
cmp "$scratch/mise.wasm" "$engine"
echo "Matched task listings and Rego engine bytes"

# Exercise argument forwarding without fetching new RDF data or building native targets.
for task in rdf:tests:sync build:glibc test:native-zig; do
  old=0 new=0
  mise run "$task" -- --invalid > "$scratch/mise.log" 2>&1 || old=$?
  "$cli" run "$task" -- --invalid > "$scratch/auto.log" 2>&1 || new=$?
  for log in "$scratch/mise.log" "$scratch/auto.log"; do
    if [[ $old != 2 || $new != 2 ]] || ! grep -Fq "Usage: mise run $task" "$log" ||
        { [[ $task == rdf:tests:sync ]] && ! grep -Fq 'embedded.generated.mbt is up to date' "$log"; }; then
      cat "$scratch/mise.log" "$scratch/auto.log" >&2
      exit 1
    fi
  done
  echo "Matched usage failure for $task"
done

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

# Compare the complete group. Mise may run independent tasks concurrently.
mise run validate 2>&1 | tee "$scratch/validate.mise"
"$cli" run validate 2>&1 | tee "$scratch/validate.auto"
python3 - "$scratch" <<'PYTHON'
from collections import Counter
from pathlib import Path
import re
import sys

root = Path(sys.argv[1])
original = (root / "validate.mise").read_text()
candidate = (root / "validate.auto").read_text()
expected = Counter(re.findall(r"^\[([^\]]+)\] \$ ", original, re.M))
actual = Counter(re.findall(r"^Running (\S+)$", candidate, re.M))
if expected != actual or actual["validate:openspec"] != 2:
    sys.exit(f"Different validation steps: {expected} vs {actual}")
for pattern in (r"Totals: [1-9]\d* passed, 0 failed", r"Total tests: [1-9]\d*, passed: \d+, failed: 0"):
    results = re.findall(pattern, original)
    if not results or sorted(results) != sorted(re.findall(pattern, candidate)):
        sys.exit(f"Different validation results for {pattern}")
print(f"Matched {len(actual)} tasks and {sum(actual.values())} commands")
PYTHON

spec=openspec/specs/agents/authoring/spec.md
printf '# Invalid specification\n' > "$spec"
compare_failure 'spec/agents/authoring' validate:openspec
if grep -q 'Total tests:' "$scratch/mise.log" "$scratch/auto.log"; then
  echo 'Acceptance tests ran after the invalid specification.' >&2
  exit 1
fi
git restore -- "$spec"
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
