#!/usr/bin/env bash
# Run the local-voice-ime build with a trimmed environment.
#
# Two Windows-specific problems make the plain `./scripts/build.sh` hang here:
#
#  1. The inherited environment is ~35 KB, over the 32 KB CreateProcess limit.
#     `gradlew` already trips on it (`xargs: environment is too large for exec`),
#     and Gradle needs to fork cmake/ninja the same way for the native build.
#     Only CODEBUDDY_MCP_CONFIG is ~18 KB of that, and no build step reads it.
#  2. build-logic resolves against gradlePluginPortal(), which is unreachable
#     from this network; the mirrors added to its settings.gradle.kts fix that.
#
# We start from a minimal env rather than unsetting names one by one, so the
# size stays bounded whatever the parent shell carries.

set -euo pipefail

export JAVA_HOME="C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot"
export ANDROID_HOME="C:/Users/Administrator/AppData/Local/Android/Sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export ECM_DIR="C:/Users/Administrator/tools/ecm/share/ECM/cmake"
export GRADLE_USER_HOME="C:/Users/Administrator/.gradle"

# msgfmt shim (no package-manager access to GNU gettext on this host) plus the
# toolchain dirs cmake and git need.
export PATH="/c/Users/Administrator/tools/gettext:/c/Users/Administrator/bin:/usr/bin:/bin:$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:/c/Program Files/Git/cmd"

# Kept because the shell and the toolchain read them.
export SYSTEMROOT="${SYSTEMROOT:-C:\\Windows}"
export TEMP="${TEMP:-/tmp}"
export TMP="$TEMP"
export HOME="${HOME:-/c/Users/Administrator}"
export LANG="${LANG:-C.UTF-8}"
export ABI="${ABI:-arm64-v8a}"

echo "env block: $(env | wc -c) bytes"

cd "$(dirname "$0")/.."
exec "$@"
