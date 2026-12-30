# Phazr

A clean, premium music player for Android. Search, tap, listen.

**[Download the latest version](https://github.com/entaxil/Phazr/releases/latest/download/Phazr.apk)** · [What's new](https://github.com/entaxil/Phazr/releases/latest)

Phazr is a modified version of [1-wave](https://github.com/xskysharma/1-wave), reworked heavily in code and design by Entax. 
It was designed to be better in functionality and aesthetics. 

![Home, player, lock screen and liked songs](screenshots.png)

<p align="center"><img src="foldable.png" width="480" alt="Phazr on a foldable"></p>

## Features

- **Fast streaming:** the next 10 songs are prepared while you listen, adjustable from 1 to 25
- **Backup sources:** if YouTube can't play a song, Phazr tries another way, then SoundCloud
- **Lock screen player:** full-screen artwork, controls and a like button
- **Playlist import:** bring your playlists over from Spotify and YouTube Music
- **Synced lyrics:** follow along as the song plays, when lyrics are available
- **Made for you:** playlists built from what you listen to
- **Downloads:** save all your liked songs at once, without duplicates
- **Foldables:** browse on one side, player on the other
- **Themes and widgets:** choose your own look, and control music from your home screen

## Install

1. Download **Phazr.apk** using the link above.
2. Open it on your phone. If Android asks, allow installs from your browser.
3. Open Phazr, search for a song and press play. No account needed.

Phazr tells you when a new version is ready.

**Requires** Android 8.0 or newer on a 64-bit phone.

## Something not working?

In Phazr, go to **Settings → Backup → Problem report** and send it to me. It contains no passwords or sign-ins.

## Build it yourself

You need JDK 21 and the Android SDK (platform 37.2, build-tools 37.0.0):

    ./gradlew :android:assemblePhoneRelease

The audio tool has to be in `android/src/main/jniLibs/arm64-v8a/libffmpeg.so`; `packaging/sound.sh` builds it. The signing key is not part of the source. Put your own `keystore/keystore.properties` in place to sign a build. A build with another key can't install over the original Phazr.

## License

Based on [1-wave](https://github.com/xskysharma/1-wave). Modified by Entax, 2026. Phazr is free software under the [GPL-3.0](LICENSE), without any warranty. Notices for the components are in [licences/LICENCES.txt](licences/LICENCES.txt).
