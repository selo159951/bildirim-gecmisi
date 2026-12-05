#!/usr/bin/env bash
# Türkçe karakterli yol Gradle testlerini bozduğu için kaynakları ASCII klasöre kopyalayıp orada derler.
# Kullanım: ./derle.sh [gradle görevleri]   (varsayılan: testDebugUnitTest assembleDebug)
set -e
KAYNAK="$(cd "$(dirname "$0")" && pwd -W)"
HEDEF='C:\Users\seloo\dev\bildirim-build'
MSYS_NO_PATHCONV=1 robocopy "$KAYNAK" "$HEDEF" /MIR /XD build .gradle /XF derle.sh /NFL /NDL /NJH /NJS /NP >/dev/null || [ $? -lt 8 ]
export JAVA_HOME='C:\Users\seloo\dev\android\jdk-17.0.21.1+2'
export PATH="/c/Users/seloo/dev/android/jdk-17.0.21.1+2/bin:$PATH"
cd /c/Users/seloo/dev/bildirim-build
./gradlew.bat ${@:-testDebugUnitTest assembleDebug} --console=plain -q
