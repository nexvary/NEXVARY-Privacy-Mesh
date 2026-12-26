#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export PYTHONDONTWRITEBYTECODE=1
python3 tools/ci.py source
python3 tools/test_permissions.py
python3 tools/test_lint.py
python3 tools/test_run_lab.py
python3 tools/site_qa.py
python3 tools/lab35_test.py
python3 field-kit/test_qualification.py
python3 tools/rc14/test_pair.py
python3 tools/rc14/test_capture_pair.py
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
export PATH="$ANDROID_HOME/build-tools/37.0.0:$ANDROID_HOME/platform-tools:$PATH"
opts=(--no-daemon --warning-mode=fail)
if [[ ${MESH_OFFLINE:-} == 1 ]]; then opts+=(--offline); fi
./gradlew "${opts[@]}" -I tools/ci.gradle :app:ciVerifyRuntime
./gradlew "${opts[@]}" :app:testDebugUnitTest :app:lintDebug :app:lintInternalRc :app:lintRelease :app:assembleInternalRc :app:assembleDebug :app:assembleRelease
python3 tools/ci.py lint
release=app/build/outputs/apk/release/app-release-unsigned.apk
tools/check-apk.sh "$release" unsigned
tools/check-apk.sh app/build/outputs/apk/internalRc/app-internalRc-unsigned.apk internal-unsigned
python3 tools/ci.py apk app/build/outputs/apk/debug/app-debug.apk
if [[ -e .git ]]; then git diff --exit-code --quiet HEAD; fi
