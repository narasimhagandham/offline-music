# Beats

Beats is an Android music player built with Jetpack Compose and Media3. It plays the music on your
device and also searches YouTube, YouTube Music and JioSaavn from the same search box, so you can
play online tracks in the same player. The app lives in the [`JetNews/`](JetNews/) module.

## Features

### On-device library
* Songs, Albums, Artists, Favorites and Playlists tabs
* Sort, recently played and most played filters
* Queue, sleep timer, playback speed, equalizer and light/dark/AMOLED themes
* Background playback through a Media3 `MediaSession` service

### Online search
Open the search icon and start typing. Beats searches after a short pause and shows grouped results:

| Group | Sources |
|:------|:--------|
| Songs | YouTube Music, JioSaavn |
| Videos | YouTube |
| Albums | YouTube Music, JioSaavn |
| Playlists | YouTube, YouTube Music |
| Channels | YouTube |
| On device | your local files |

* YouTube and YouTube Music results come first, then JioSaavn, then local files.
* Use the filter chips to show a single group.
* Tap an album, playlist or channel to list its tracks. Each row shows the artist, duration,
  published date and source, for example `Artist • 3:45 • 12 Mar 2025, 4:30 PM • YouTube`.
  YouTube sometimes only provides relative dates such as "2 years ago".
* Online tracks play in the main mini player and full-screen player. Use the track menu for
  Play next, Add to queue, Add to playlist and Download (Android 10+, saved to `Music/OfflineMusic`).
* Online songs can be added to Favorites and appear in the same Favorites tab as local songs.

### How online search works
* **YouTube and YouTube Music:** [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor)
  (no API key needed), fetched through JitPack.
* **JioSaavn:** JioSaavn's own web API (`jiosaavn.com/api.php`).
* Stream links are resolved right before playback because YouTube links expire.

> **Note:** these are unofficial integrations. Scraping YouTube is against its terms of service, so
> use it for personal use only. Either source can stop working when the service changes. If one
> source fails, the others still work and the results screen shows which one failed.

## Requirements
* The latest stable [Android Studio](https://developer.android.com/studio) with JDK 17+
* Android 7.0 (API 24) or newer
* Permissions: audio/media access (to read your library) and internet (for online search)

## Build and run
1. Open the `JetNews` folder in Android Studio.
2. Let Gradle sync, then run the `app` configuration on a device or emulator.
3. Grant the audio permission when asked.

Command line: `cd JetNews`, then `./gradlew assembleDebug`.

## Formatting
To check for errors: `cd JetNews`, then `./gradlew spotlessCheck`.
To format: `./gradlew spotlessApply`, or run `./scripts/format.sh` from the repository root.

## License
See [LICENSE](LICENSE).
