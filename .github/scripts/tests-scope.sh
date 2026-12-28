#!/usr/bin/env bash
# What tests.yml has to play for the files a pull request or a push changes:
# `suite` (backend, frontend, Sonar) and `e2e` (the browser stack), as lines
# for $GITHUB_OUTPUT. An unknown base, or no file at all, plays everything.
#
# Usage: EVENT=pull_request BASE_REF=main tests-scope.sh
#        EVENT=push BEFORE=<sha> tests-scope.sh
set -euo pipefail

# Documents a backend test rereads (DocumentationStructuralTest,
# McpToolNamesTest, DiagramsStructuralTest) or that the `test` job compares
# with what it builds: changed alone, they still play the suite.
# DiagramsStructuralTest checks that every page showing a diagram is here by
# name, even when a pattern below covers it.
reread=(
  'docs/schema/*'
  'docs/diagrammes/*'
  'docs/decisions/*'
  'docs/licences-tierces.md'
  'AGENTS.md'
  'site/src/docs/comprendre/vue-d-ensemble.md'
  'site/src/docs/comprendre/cloisonnement-par-edition.md'
  'site/src/docs/comprendre/comment-le-planning-est-calcule.md'
  'site/src/docs/comprendre/modele-des-donnees.md'
  'site/src/docs/comprendre/pourquoi-ces-regles.md'
  'site/src/docs/comprendre/scenario-yaml.md'
  'site/src/docs/comprendre/imports-csv.md'
  'site/src/docs/comprendre/api-calcul.md'
  'site/src/docs/comprendre/api-conventions.md'
  'site/src/docs/comprendre/api-espace-animateur.md'
  'site/src/docs/comprendre/api-planning-et-publication.md'
  'site/src/docs/comprendre/mcp-connexion.md'
  'site/src/docs/comprendre/api-*.md'
  'site/src/docs/comprendre/mcp-*.md'
  'site/src/docs/installer/exploitation.md'
  'site/src/docs/installer/securite.md'
  'site/src/docs/installer/versioning.md'
  'site/src/docs/installer/securite-jetons-publics.md'
  'site/src/docs/installer/sauvegarde-et-restauration.md'
  'site/src/docs/installer/publier-une-version.md'
  'site/src/docs/installer/envois-automatiques.md'
  'site/src/docs/installer/variables-environnement.md'
  # DocumentationStructuralTest walks these trees whole (links, English twins).
  'docs/*'
  'site/src/docs/*'
  'site/src/docs-en/*'
)

case "${EVENT:-}" in
  pull_request) range="origin/$BASE_REF...HEAD" ;;
  push) range="$BEFORE..HEAD" ;;
  *) range='' ;;
esac

# --no-renames: a file moved out of the code counts as removed from it.
changed() { git diff --no-renames --name-only "$range" -- "$@"; }

suite=true e2e=true
if [ -n "$range" ] && all="$(changed . 2>/dev/null)" && [ -n "$all" ]; then
  [ -n "$(changed . ':!docs' ':!site' ':!*.md')" ] || e2e=false
  [ "$e2e" = true ] || [ -n "$(changed "${reread[@]}")" ] || suite=false
fi
echo "suite=$suite"
echo "e2e=$e2e"
