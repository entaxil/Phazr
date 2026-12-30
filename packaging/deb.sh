#!/bin/bash
# Usage: deb.sh <app folder> <out folder>
set -euo pipefail
top="$(cd "$(dirname "$0")/.." && pwd)"; version="$(sed -n 's/\r$//;s/^app\.version=//p' "$top/gradle.properties")"; root="$(mktemp -d)"
mkdir -p "$root/opt" "$root/usr/bin" "$root/DEBIAN"; cp -r "$1" "$root/opt/Phazr"; ln -s /opt/Phazr/bin/Phazr "$root/usr/bin/Phazr"
install -Dm644 "$top/packaging/phazr.desktop" "$root/usr/share/applications/phazr.desktop"
for n in 16 24 32 48 64 128 256 512; do install -Dm644 "$top/desktop/icons/$n.png" "$root/usr/share/icons/hicolor/${n}x$n/apps/Phazr.png"; done
install -Dm644 "$top/licences/LICENCES.txt" "$root/usr/share/doc/Phazr/copyright"
cat > "$root/DEBIAN/control" <<C
Package: Phazr
Version: $version
Architecture: amd64
Maintainer: Phazr <noreply@github.com>
Installed-Size: $(du -sk "$root" | cut -f1)
Depends: libc6 (>= 2.31), libasound2 | libasound2t64, libfreetype6, libfontconfig1, libx11-6, libxext6, libxi6, libxrender1, libxtst6, libgl1, ca-certificates
Recommends: pkexec | policykit-1, xdg-utils, xdg-user-dirs, libasound2-plugins
Replaces: phazr-play
Conflicts: phazr-play
Section: sound
Priority: optional
Description: Music from YouTube, radio and your own files
 Phazr needs no account and shows no ads. It has synchronised lyrics, an
 equaliser with measured headphone corrections, lossless concerts and radio.
C
find "$root" -type d -exec chmod 755 {} +; mkdir -p "$2"
dpkg-deb --root-owner-group -Zxz --build "$root" "$2/Phazr-$version-Linux-x86_64.deb"; rm -rf "$root"
