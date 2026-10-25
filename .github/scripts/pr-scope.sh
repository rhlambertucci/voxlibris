#!/usr/bin/env bash
# Validates a pull request destination and declared scope.
#
# Environment:
#   BASE_REF    Target branch name (e.g. master).
#   BASE_SHA    Commit SHA of the target branch for this pull request.
#   PR_BODY     Pull request body. Optional.
#   PR_LABELS   Comma-separated label names. Optional.
#
# Rules:
#   - A base other than master only emits a warning. Release and hotfix
#     flows stay possible.
#   - Changes under prototypes/ or to GLOSSARY.md fail the check unless the
#     pull request carries the `scope:proto` label or a body line
#     `Scope-Override: <reason>`.
#   - Only paths are inspected, never file contents.
set -euo pipefail

base_ref="${BASE_REF:-}"
base_sha="${BASE_SHA:-}"
body="${PR_BODY:-}"
labels="${PR_LABELS:-}"

warn() { printf '::warning::%s\n' "$*"; }
error() { printf '::error::%s\n' "$*"; }
notice() { printf '::notice::%s\n' "$*"; }

if [ -z "${base_ref}" ] || [ -z "${base_sha}" ]; then
  error "BASE_REF and BASE_SHA are required."
  exit 1
fi

if [ "${base_ref}" != "master" ]; then
  warn "Pull request targets '${base_ref}' instead of 'master'. Release and hotfix flows are allowed; confirm the target before merging."
fi

override_reason=""
if printf '%s' "${labels}" | tr ',' '\n' | sed 's/^[[:space:]]*//; s/[[:space:]]*$//' | grep -Fxq 'scope:proto'; then
  override_reason="label scope:proto"
else
  override_line="$(printf '%s\n' "${body}" | grep -iE '^[[:space:]]*scope-override[[:space:]]*:[[:space:]]*[^[:space:]]' | head -n 1 || true)"
  if [ -n "${override_line}" ]; then
    override_reason="$(printf '%s' "${override_line}" | sed -E 's/^[[:space:]]*scope-override[[:space:]]*:[[:space:]]*//I')"
  fi
fi

if ! git cat-file -e "${base_sha}^{commit}" 2>/dev/null; then
  if ! git fetch --no-tags origin "${base_sha}"; then
    error "Unable to fetch base commit ${base_sha}."
    exit 1
  fi
fi

changed="$(git diff --no-renames --name-only "${base_sha}...HEAD")" || {
  error "Unable to diff ${base_sha}...HEAD."
  exit 1
}

protected=()
while IFS= read -r path; do
  [ -n "${path}" ] || continue
  case "${path}" in
    # Generated or machine-local files never count as scope violations.
    build/*|*/build/*|.gradle/*|*/.gradle/*|local.properties|*/local.properties)
      continue
      ;;
    prototypes/*|GLOSSARY.md)
      protected+=("${path}")
      ;;
  esac
done <<< "${changed}"

if [ "${#protected[@]}" -eq 0 ]; then
  echo "Scope check: no protected paths changed."
  exit 0
fi

if [ -n "${override_reason}" ]; then
  notice "Scope exception granted by ${override_reason}"
  printf 'Allowed protected paths:\n'
  printf '  %s\n' "${protected[@]}"
  exit 0
fi

error "This pull request changes paths reserved for explicit scope exceptions:"
printf '  %s\n' "${protected[@]}"
error "Add the 'scope:proto' label or a 'Scope-Override: <reason>' line to the pull request body to allow these paths."
exit 1
