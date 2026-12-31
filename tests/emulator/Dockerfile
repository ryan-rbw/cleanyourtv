# Android TV 10 (API 29) in Google's emulator, with the repo's Python tools. Built by tests/emulator/run.sh.
# The base is the launcher's build image (tools/docker-build.sh), which holds the SDK tools and build-tools.
FROM cleanyourtv-android-build
USER root
RUN apt-get update -qq && apt-get install -y -qq --no-install-recommends python3 python3-venv procps \
      libx11-6 libxcb1 libxext6 libxi6 libxcursor1 libxdamage1 libxcomposite1 libxrandr2 libxtst6 libxkbfile1 \
      libxkbcommon0 libnss3 libasound2* libpulse0 libgl1 libdbus-1-3 libdrm2 libgbm1 libfontconfig1 >/dev/null \
    && rm -rf /var/lib/apt/lists/*
RUN yes | sdkmanager "platform-tools" "emulator" "system-images;android-29;android-tv;x86" >/dev/null
COPY requirements-build.lock requirements.lock /opt/
RUN python3 -m venv /opt/venv \
    && /opt/venv/bin/pip install -q --require-hashes -r /opt/requirements-build.lock \
    && /opt/venv/bin/pip install -q --require-hashes --no-build-isolation -r /opt/requirements.lock
