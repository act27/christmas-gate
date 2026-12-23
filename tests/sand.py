"""Run on SpacePro63 with tests/probe.sh 210. Synthetic input supports one hand at a time."""
from unwrap import *
import re
ready()
pid=adb("shell","pidof","dev.tidegate.mr.probe").decode().strip()
def log():
    return adb("logcat","-d","--pid="+pid,"-s","Workshop:I","AndroidRuntime:E","Tidegate:I").decode()
try:
    gaze(.5,.3)
    hand('open',.77,.76,.66);time.sleep(.45)
    hand('open',.77,.882,.66);time.sleep(.2)
    for i in range(16):
        hand('open',.77+i*.011,.882,.66)
        time.sleep(.032)
    hand('pinch',.94,.847,.66);time.sleep(.29)
    for i in range(9):
        hand('pinch',.94-i*.017,.847-i*.021,.66)
        time.sleep(.03)
    time.sleep(.22);capture('pour241')
    hand('open',.8,.67,.66);time.sleep(.3)
    end()
    time.sleep(.62)
    capture('trench241')
    hand('open',.77,.87,.67,'left')
    time.sleep(.52)
    for i in range(8):
        hand('open',.77+i*.01,.87,.67,'left')
        time.sleep(.045)
    time.sleep(.36)
finally:
    end('left')
    end()
    t=log().split('workshop ready')[-1]
    directory=pathlib.Path('evidence/crystal')
    directory.mkdir(parents=True,exist_ok=True)
    (directory/'dig.log').write_text(t)
    for i in (0,1):assert re.search(f'sand {i} .*touching=true',t)
    assert 'FATAL' not in t and 'press ' not in t
    assert re.search(r'load=[1-9.0]*[1-9]\d* grains=[1-9]',t)
    print("PASS fingertip, scoop, trickle, left and right separately")
