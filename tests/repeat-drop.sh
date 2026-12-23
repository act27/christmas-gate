#!/bin/bash
# Run from this project. All injected code lives in a temporary copy, never in the app.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -f ../../env.sh ]]; then source ../../env.sh; fi
function simadb(){ adb -s emulator-5554 "$@"; }
[[ "$(simadb shell getprop ro.product.device)" == *emulator* ]]
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cp -R src gradle gradlew gradle.properties build.gradle settings.gradle "$tmp/"
cd "$tmp"
python3 - <<'PY'
from pathlib import Path
d=Path('src/main/java/dev/tidegate/mr')
p=d/'TideStage.kt'
s=p.read_text().replace('    override fun doFrame','''    private var cycle = 0
    private lateinit var checkWorld: Dynamics
    private lateinit var ball: Entity
    private fun cycleCheck(){
        if(cycle==0){
            checkWorld=Dynamics(stage)
            ball=Entity()
            checkWorld.world.addChild(ball)
        }
        if(cycle<600 && cycle%30==0){
            ball.pose.position=Vector3(0f,1f,-1f)
            checkWorld.release(ball,Keepsake.TRAIN,Vector3.ZERO,Vector3.ZERO)
            Log.i(TAG,"repeat drop " + (cycle/30+1))
        }
        if(cycle<600 && cycle%30==28)checkWorld.take(ball)
        if(cycle==600){checkWorld.close();Log.i(TAG,"repeat completed")}
        cycle++
    }
    override fun doFrame''').replace('        presents.step(dt,input,reserved)','        presents.step(dt,input,reserved)\n        cycleCheck()')
p.write_text(s)
PY
./gradlew --offline -PsampleTime=43 assembleDebug
pkg=dev.tidegate.mr.probe
simadb shell am force-stop "$pkg"
simadb install -r build/outputs/apk/debug/Tidegate-debug.apk
simadb shell run-as "$pkg" rm -f files/sample
simadb shell am start -W -n "$pkg/dev.tidegate.mr.TideActivity"
pid=$(simadb shell pidof "$pkg")
for n in {1..50}; do
    simadb logcat --pid="$pid" -d -s Tidegate:I AndroidRuntime:E > run.log
    grep -Eq 'repeat completed|FATAL EXCEPTION' run.log && break
    sleep 1
done
cat run.log
grep -q 'repeat completed' run.log && [[ "$(grep -c 'repeat drop ' run.log)" == 20 ]]
