#!/usr/bin/env bash
# Makes the two files of a release: the app, and its source without the signing key.
set -euo pipefail
cd "$(dirname "$0")/.."; apk=${1:?the built apk}; out=${2:-out}; v=$(sed -n 's/^app.version=//p' gradle.properties); name="Phazr-$v"
mkdir -p "$out"; out=$(cd "$out" && pwd); tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT; mkdir "$tmp/$name"
tar cf - --exclude=./keystore --exclude=./.git --exclude=./.github --exclude=./out --exclude=.gradle --exclude=build --exclude=.kotlin --exclude=__pycache__ --exclude=local.properties --exclude='*.apk' . | tar xf - -C "$tmp/$name"
# Nothing that can sign may leave: neither a key file nor the words that open it.
if find "$tmp/$name" -iname '*.jks' -o -iname '*.keystore' -o -iname '*.p12' -o -iname 'keystore.properties' | grep -q .; then echo "A signing key is in the source. Nothing was made." >&2; exit 1; fi
if [ -f keystore/keystore.properties ]; then sed -n 's/^[A-Za-z]*Password=//p' keystore/keystore.properties | sort -u > "$tmp/words"; if [ -s "$tmp/words" ] && grep -rqFf "$tmp/words" "$tmp/$name"; then echo "The key's password is in the source. Nothing was made." >&2; exit 1; fi; fi
# The app shows the changelog when it offers this version: without an entry nobody would learn what is new.
awk -v v="$v" '/^## /{on=($2==v)} on&&!/^## /' CHANGELOG.md | sed '/./,$!d' > "$tmp/notes"
if ! grep -q '^- ' "$tmp/notes"; then echo "CHANGELOG.md has no entry for $v. Nothing was made." >&2; exit 1; fi
cp "$tmp/notes" "$out/$name-notes.md"
for f in LICENSE NOTICE licences/LICENCES.txt; do test -s "$tmp/$name/$f"; done
rm -f "$out/$name-source.zip"; (cd "$tmp" && zip -qr "$out/$name-source.zip" "$name"); cp "$apk" "$out/$name.apk"; ls -l "$out/$name.apk" "$out/$name-source.zip"
