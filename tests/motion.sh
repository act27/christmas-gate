#!/bin/bash
# JVM-only checks for the rate adaptation and gesture transitions. Uses the local Gradle cache.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -f ../../env.sh ]]; then source ../../env.sh; fi
libs="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
out=.work/motion/test
mkdir -p "$out"
for module in core foundation; do
    aar=$(find "$libs/com.pico.spatial.$module/$module/6.3.4" -name "$module-6.3.4.aar" -print -quit)
    unzip -p "$aar" classes.jar > "$out/$module.jar"
done
compiler=$(find "$libs" -name '*.jar' | grep -E '/(trove4j-[^/]*|kotlin-stdlib-2.0.0|kotlin-reflect-1.9.24|kotlin-daemon-embeddable-2.0.0|kotlin-compiler-embeddable-2.0.0|annotations-13.0|kotlinx-coroutines-core-jvm-1.5.0)\.jar$' | paste -sd : -)
cp="$compiler:$out/core.jar:$out/foundation.jar"
java -cp "$compiler" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-stdlib -no-reflect -jvm-target 11 \
  -classpath "$cp:$ANDROID_HOME/platforms/android-35/android.jar" \
  src/main/java/dev/tidegate/mr/HandMotion.kt src/main/java/dev/tidegate/mr/GiftDeck.kt src/main/java/dev/tidegate/mr/ShowClock.kt src/main/java/dev/tidegate/mr/Hopper.kt src/main/java/dev/tidegate/mr/Sand.kt src/main/java/dev/tidegate/mr/RoomSnow.kt src/main/java/dev/tidegate/mr/Snowpack.kt src/main/java/dev/tidegate/mr/ReleaseHints.kt tests/ReleaseHintsCheck.kt tests/PowderCheck.kt tests/SnowCheck.kt tests/WorkshopCheck.kt tests/ClockCheck.kt tests/MotionCheck.kt tests/DeckCheck.kt -d "$out/check.jar"
java -cp "$out/check.jar:$cp" dev.tidegate.mr.MotionCheckKt
java -cp "$out/check.jar:$cp" dev.tidegate.mr.DeckCheckKt
java -cp "$out/check.jar:$cp" dev.tidegate.mr.ClockCheckKt
java -cp "$out/check.jar:$cp" dev.tidegate.mr.WorkshopCheckKt
java -cp "$out/check.jar:$cp" dev.tidegate.mr.SnowCheckKt
java -cp "$out/check.jar:$cp" dev.tidegate.mr.PowderCheckKt
java -cp "$out/check.jar:$cp" dev.tidegate.mr.ReleaseHintsCheckKt
