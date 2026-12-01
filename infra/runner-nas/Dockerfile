# Runner-Image für DmnkEls/vacation-planner. Baut auf dem Factory-Image auf und ergänzt, was die
# Workflows OHNE Docker brauchen: das Compose-Plugin (nur fuer 'docker compose config'), shellcheck
# fuer den Infra-Job sowie die Systempakete, die Playwright fuer Chromium braucht. Enthaelt bewusst
# keinen Docker-Daemon; der Container bleibt unprivilegiert.
#
# shellcheck wird als aktuelles Release von GitHub geladen, wie es auch die GitHub-Runner haben.
# Die Version aus dem Ubuntu-Archiv (0.9.0) meldet fuer die Repo-Skripte 14 reine Info-Hinweise
# (SC2317, SC2015) und beendet sich deshalb mit Fehlercode 1.
#
# Bauen und Deployen: siehe README.md daneben.
FROM runner-factory:full

USER root
ENV DEBIAN_FRONTEND=noninteractive

ARG COMPOSE_VERSION=5.8.1
ARG SHELLCHECK_VERSION=0.11.0

# Systempakete: genau die Liste, die 'playwright install --with-deps chromium' fuer Playwright 1.65
# auf Ubuntu 24.04 nachladen wuerde. Damit entfaellt das Installieren waehrend des Jobs.
RUN apt-get update -y \
    && apt-get install -y --no-install-recommends \
      at-spi2-common fontconfig fontconfig-config fonts-freefont-ttf fonts-ipafont-gothic \
      fonts-liberation fonts-noto-color-emoji fonts-tlwg-loma-otf fonts-unifont fonts-wqy-zenhei \
      libasound2-data libasound2t64 libatk-bridge2.0-0t64 libatk1.0-0t64 libatspi2.0-0t64 \
      libavahi-client3 libavahi-common-data libavahi-common3 libcairo2 libcups2t64 libdatrie1 \
      libdrm-amdgpu1 libdrm-common libdrm-intel1 libdrm2 libfontconfig1 libfontenc1 libfreetype6 \
      libfribidi0 libgbm1 libgl1 libgl1-mesa-dri libglvnd0 libglx-mesa0 libglx0 libgraphite2-3 \
      libharfbuzz0b libice6 libllvm20 libpango-1.0-0 libpciaccess0 libpixman-1-0 libpng16-16t64 \
      libsensors-config libsensors5 libsm6 libthai-data libthai0 libvulkan1 libx11-xcb1 libxaw7 \
      libxcb-dri3-0 libxcb-glx0 libxcb-present0 libxcb-randr0 libxcb-render0 libxcb-shm0 libxcb-sync1 \
      libxcb-xfixes0 libxcomposite1 libxdamage1 libxfixes3 libxfont2 libxi6 libxkbcommon0 libxkbfile1 \
      libxmu6 libxpm4 libxrandr2 libxrender1 libxshmfence1 libxt6t64 libxxf86vm1 mesa-libgallium \
      x11-common x11-xkb-utils xfonts-cyrillic xfonts-encodings xfonts-scalable xfonts-utils xkb-data \
      xserver-common xvfb \
    && rm -rf /var/lib/apt/lists/* \
    && mkdir -p /usr/local/lib/docker/cli-plugins \
    && curl -fsSL "https://github.com/docker/compose/releases/download/v${COMPOSE_VERSION}/docker-compose-linux-x86_64" \
      -o /usr/local/lib/docker/cli-plugins/docker-compose \
    && chmod 755 /usr/local/lib/docker/cli-plugins/docker-compose \
    && curl -fsSL "https://github.com/koalaman/shellcheck/releases/download/v${SHELLCHECK_VERSION}/shellcheck-v${SHELLCHECK_VERSION}.linux.x86_64.tar.xz" | tar -xJ -C /tmp \
    && install -m 755 "/tmp/shellcheck-v${SHELLCHECK_VERSION}/shellcheck" /usr/local/bin/shellcheck \
    && rm -rf "/tmp/shellcheck-v${SHELLCHECK_VERSION}"

USER runner
