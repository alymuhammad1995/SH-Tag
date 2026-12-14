# Audio Tagger (وسوم الأغاني)

A small Android app for fixing the tags inside music files: title, artist, album, album artist,
year, genre, track number and the cover image. The point of it is that the edit lands in the file
itself and the phone's media database is updated at the same moment, so the built-in player shows
the new name without a restart.

Package `com.aly.audiotagger`. Version 1.0 (versionCode 1), minSdk 24, targetSdk 34.

It exists because a third-party tag editor wrote the tags but the Vivo stock player (i Music) kept
showing the old ones: Android keeps its own table of every track and the player reads that table,
not the file. This app writes the file and then updates that table.

![list](docs/screenshots/list.png) ![editor](docs/screenshots/editor-with-cover.png)

## What it does

- Lists the audio files the system knows about, with a search box.
- Editing screen: cover preview, then title, artist, album, album artist, year, genre, track.
- Cover: pick an image from the device, or remove the current one. Images are scaled to 1000 px on
  the long side and stored as JPEG, so a 12 MP photo does not become a 6 MB tag.
- Save: backs the original up, writes the tags into the file, writes the new values into the
  system's media row, then reads the row back and tells you in plain Arabic what changed and
  whether the system database now agrees.
- Undo: puts the backup back and updates the media row to match.

Formats: MP3 (ID3v2), FLAC and Ogg (Vorbis comments plus a picture block), M4A (MP4 atoms). The tag
engine is [jaudiotagger](https://github.com/Adonai/jaudiotagger), built for Android (it works on
`java.io` and `BitmapFactory`, not `java.nio.file` and `javax.imageio`).

## Permissions

The app asks to read audio files (READ_MEDIA_AUDIO on Android 13+, READ_EXTERNAL_STORAGE below
that). It does **not** ask for all-files access.

Writing works differently by version. On Android 11 and later the app asks the system for a write
grant on one file at a time (`MediaStore.createWriteRequest`), which is the "allow this app to edit
this file?" dialog; after that it copies the file out, edits the copy, copies it back through the
row's output stream and updates the row with `ContentResolver.update`. If the grant is refused the
app says so instead of failing quietly. On Android 10 and below it writes by path with the storage
permission.

## Build

There is no Gradle build here, same as the other app: the toolchain is `aapt2`, `javac` and `d8`.

```sh
./build.sh    # writes build/out/SH-Tag-<version>-<hash>.apk
```

`build.sh` expects `JAVA_HOME` (JDK 17) and an Android SDK with `build-tools/34.0.0` and
`platforms/android-34`, either at `$ANDROID_SDK_ROOT` or `~/android-sdk`. It fetches the tag
library jar into `libs/` on the first run. Signing uses `$KEYSTORE`, `$KS_PASS` and `$KEY_ALIAS`;
with no keystore it generates a throwaway one under `build/`, which builds a testable APK but not
one you would distribute. The release APK is signed with a keystore that is deliberately not in
this repository.

### Tests

`tests/jvm/Test.java` runs the tag engine on the desktop JVM against real files, which is how the
MP3/FLAC/M4A/Ogg write paths were checked before anything touched a phone:

```sh
javac -cp libs/adonai-2.3.14.jar -d /tmp/cls core/src/com/aly/audiotagger/core/*.java app/src/main/java/com/aly/audiotagger/Nav.java app/src/main/java/com/aly/audiotagger/EditorBind.java app/src/main/java/com/aly/audiotagger/BatchPrefill.java tests/CoreTest.java
java -cp /tmp/cls:libs/adonai-2.3.14.jar com.aly.audiotagger.CoreTest /tmp/t.mp3 /tmp/t.flac /tmp/t.ogg /tmp/t.m4a
```

`tests/jvm/stub` holds a two-method stand-in for `android.text.TextUtils`; the MP4 reader calls it,
and it only exists so the desktop test can run.

## Releases

Each version is a GitHub release tagged with its version, with that version's APK attached. The
asset keeps the app's name: `SH-Tag-<version>-<hash>.apk`. Test builds are handed over as
`SH-Tag-test-build-<n>-<hash>.apk`, so no artifact carries the old project name:

https://github.com/alymuhammad1995/SH-Tag/releases

The release notes carry the file's size and sha256, so a download can be checked against the build
it claims to be. `docs/tag-proof.txt` records what an independent reader (mutagen) saw in files
before and after the app edited them on an emulator.

## Known limits

- M4A: rewriting a file drops unknown freeform iTunes atoms (for example
  `----:com.apple.iTunes:REPLAYGAIN_TRACK_GAIN`). Standard fields, comments and the cover survive.
  MP3, FLAC and Ogg keep everything else in the file.
- Files the system has not indexed (some app-private folders, for example) do not appear in the
  list.
- Cover art is always stored as JPEG; a PNG with transparency comes out with a black background.
- The tag library reads a few container edge cases poorly: a file it cannot parse is reported as an
  error rather than half-written.
