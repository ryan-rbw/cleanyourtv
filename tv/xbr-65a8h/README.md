# Sony XBR-65A8H

One owner's setup: the package list and the launcher settings for a 2020 Sony A8H OLED (Android TV 10).
Voice search, casting, AirPlay, HomeKit and the streaming apps stay. On the TV since 2026-12-31.

| File | What it is |
|---|---|
| [`debloat.txt`](debloat.txt) | 18 packages to turn off. It names its TV, so `tools/disable.sh` refuses any other. |
| [`config.json`](config.json) | Launcher settings: Netflix, YouTube, Spotify and Jellyfin in the dock with tiles for the PS5 (HDMI 4) and PS4 (HDMI 2), Sony's Live TV app, the owner's whisky-lounge pictures changing every minute, and after 5 idle minutes a moving clock over the same pictures, darkened, against burn-in. |
| `wallpapers/` | The owner's 24 AI-generated pictures (01-12 whisky lounge, 13-24 country and whisky), 1920x1080, made for this room. |

## Set up the computer once

These two commands install only files whose hashes are in this repo:

```bash
python3 -m venv tools/venv && tools/venv/bin/pip install --require-hashes -r tools/requirements-build.lock
tools/venv/bin/pip install --require-hashes --no-build-isolation -r tools/requirements.lock
```

Android installs an update only when it is signed with the same key as the app on the TV. Keep that key in a
folder outside this repo and back it up:

```bash
mkdir -p ~/.cleanyourtv/signing
HOST_KEY_DIR="$HOME/.cleanyourtv/signing" tools/docker-build.sh
```

## Order on the TV

1. `TV_HOST=<tv ip> tools/venv/bin/python -I tools/tv.py --probe`: the device has to be `BRAVIA_UR3`.
2. `TV_HOST=<tv ip> tools/disable.sh tv/xbr-65a8h/debloat.txt`. Then check the picture, sound, every HDMI input, the voice button,
   casting and each streaming app, wait two minutes, restart, and check again.
3. Wake the TV with the remote first: on a screensaver the launcher's start check can time out (nothing is changed then).
   `TV_HOST=<tv ip> SKIP_BUILD=1 launcher/build-and-install.sh`, then `TV_HOST=<tv ip> tools/theme.sh tv/xbr-65a8h`.
4. Make the same clock the TV's own screensaver, so it also runs over other apps:
   `TV_HOST=<tv ip> tools/venv/bin/python -I tools/tv.py "settings put secure screensaver_components com.gathin.tvhome/.ClockDream"`.
   Before, it was `com.google.android.backdrop/.Backdrop`. Settings, System, Screen saver, Start now shows it at once.
5. Close ADB on the TV and confirm with `tools/venv/bin/python -I tools/adb-closed.py <tv ip>`.

Every script ends with status 0 only when the TV confirmed the result. From `disable.sh` and `restore.sh`, 3 means
"look at the messages": a safety check left something on, or an answer could not be read. Anything else is a failure.

## Undo

`TV_HOST=<tv ip> tools/restore.sh tv/xbr-65a8h/debloat.txt` brings back the packages, the stock launcher and Home. Remove the new
launcher only after the stock one is on the screen.
