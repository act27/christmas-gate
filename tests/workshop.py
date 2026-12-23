"""SpacePro63 only. Run just after tests/probe.sh 43, using default pose."""
from unwrap import *
import re
pkg='dev.tidegate.mr.probe'
ready()
pid=adb('shell','pidof',pkg).decode().strip()
def log():
    return adb('logcat','-d','--pid='+pid,'-s','Workshop:I','Unbox:I','Tidegate:I','AndroidRuntime:E').decode()
def check(action,previous=0):
    lines=log()[previous:]
    assert action in lines and 'FATAL EXCEPTION' not in lines, lines[-1350:]
def look(x,y,z):
    gaze(.5+.595*x/(.746-z),.5+.595*(.358-y)/(.746-z),.746-z)
def use(tag,x,y,z,shot=None):
    now=len(log())
    hand('open',.58,.73)
    look(x,y,z)
    time.sleep(.57)
    hand('pinch',.58,.73)
    time.sleep(.45)
    check('press '+tag,now)
    if shot:capture(shot)
    hand('open',.58,.73)
    time.sleep(.79)
    print('PASS',tag,flush=True)
try:
    capture('hint240')
    gaze(.281,.404);hand('open');time.sleep(.45)
    gaze(.5,.262);time.sleep(.19)
    hand('pinch');time.sleep(.42)
    check('take 1 gift0')
    capture('holding240')
    hand('open');time.sleep(.6)
    check('open parcel')
    end()
    sample(210);time.sleep(1.46);check('workshop ready')
    capture('bench240')
    use('CRANK',-.178,.285,.064)
    time.sleep(.26)
    check('hopper impulse=0.74')
    check('hopper impulse=0.64')
    for effect in ('crank','pop'):
        assert len(re.findall(r'sound '+effect+r' stream=[1-9]',log()))==1
    use('EGG',-.09,.046,.155,'capsule240')
    check('open capsule')
    time.sleep(.53)
    capture('prize240')
    for k,p in enumerate([('STAR',.15,.082,.13),('HEART',.28,.082,.025),('MOON',.397,.082,.136)]):
        use(*p,shot='charm240' if not k else None)
        check('release '+p[0])
    check('tree lit')
    end();time.sleep(.35);capture('lit240')
    use('AGAIN',.013,.39,-.162)
    use('LEAVE',.342,.614,-.205)
    capture('stay240')
    use('STAY',-.12,.614,-.205)
    time.sleep(.4);check('press STAY')
    use('LEAVE',.342,.614,-.205)
    look(.12,.614,-.205);time.sleep(.36);hand('pinch');time.sleep(.77)
    check('press CONFIRM')
    print('PASS confirmed exit',flush=True)
finally:
    end()
    out=[x for x in log().splitlines() if re.search(r'Workshop|guide |open |reveal |FATAL|Tidegate:',x)]
    pathlib.Path('evidence/workshop/actions.log').write_text('\n'.join(out)+'\n')
