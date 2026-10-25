#!/usr/bin/env bash
# Exercises .github/scripts/pr-scope.sh against throwaway repositories.
# Run from the repository root: bash .github/scripts/test-pr-scope.sh
set -euo pipefail

script="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/pr-scope.sh"
workdir="$(mktemp -d)"
trap 'rm -rf "${workdir}"' EXIT

git init --quiet --initial-branch=master "${workdir}/repo"
cd "${workdir}/repo"
git config user.name "scope test"
git config user.email "scope@example.invalid"
printf 'readme\n' > README.md
git add README.md
git commit --quiet -m "base"
base_sha="$(git rev-parse HEAD)"

failures=0
pass_case() {
  local name="$1"; shift
  local output
  if output="$("$@" 2>&1)"; then
    echo "ok   - ${name}"
  else
    echo "FAIL - ${name}"
    printf '%s\n' "${output}" | sed 's/^/       /'
    failures=$((failures + 1))
  fi
}
fail_case() {
  local name="$1"; shift
  local output
  if output="$("$@" 2>&1)"; then
    echo "FAIL - ${name} (expected a failure, got success)"
    printf '%s\n' "${output}" | sed 's/^/       /'
    failures=$((failures + 1))
  else
    echo "ok   - ${name}"
  fi
}

# 1. Only allowed paths changed.
mkdir -p android docs
printf 'x\n' > android/file.txt
printf 'x\n' > docs/file.txt
git add android docs
git commit --quiet -m "allowed"
pass_case "android and docs paths pass" \
  env BASE_REF=master BASE_SHA="${base_sha}" bash "${script}"

# 2. A base other than master only warns.
pass_case "non-master base stays green" \
  env BASE_REF=release/1.x BASE_SHA="${base_sha}" bash "${script}"

# 3. A protected path is rejected unless an exception is declared.
mkdir -p prototypes
printf 'x\n' > prototypes/probe.txt
git add prototypes
git commit --quiet -m "prototype"
proto_sha="$(git rev-parse HEAD)"
fail_case "prototypes path fails" \
  env BASE_REF=master BASE_SHA="${base_sha}" bash "${script}"
pass_case "prototypes path passes with Scope-Override line" \
  env BASE_REF=master BASE_SHA="${base_sha}" PR_BODY=$'Scope: something\nScope-Override: spike approved' bash "${script}"
pass_case "prototypes path passes with scope:proto label" \
  env BASE_REF=master BASE_SHA="${base_sha}" PR_LABELS='bug,scope:proto' bash "${script}"

# 4. Deleting a protected path is still a protected change.
git rm --quiet prototypes/probe.txt
git commit --quiet -m "remove prototype"
fail_case "prototypes deletion fails" \
  env BASE_REF=master BASE_SHA="${proto_sha}" bash "${script}"

# 5. Moving a protected path elsewhere is still a protected change.
git checkout --quiet --detach "${proto_sha}"
mkdir -p android
git mv prototypes/probe.txt android/probe.txt
git commit --quiet -m "move prototype"
fail_case "prototypes move fails" \
  env BASE_REF=master BASE_SHA="${proto_sha}" bash "${script}"

# 6. Generated and machine-local files never trip the check.
git checkout --quiet --detach "${proto_sha}"
printf 'generated\n' > local.properties
mkdir -p build
printf 'generated\n' > build/generated.txt
git add -f local.properties build/generated.txt
git commit --quiet -m "generated"
pass_case "generated and local files are ignored" \
  env BASE_REF=master BASE_SHA="${proto_sha}" bash "${script}"

if [ "${failures}" -ne 0 ]; then
  echo "${failures} case(s) failed."
  exit 1
fi
echo "All scope check cases passed."
