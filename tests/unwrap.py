"""SpacePro63 emulator only. Inject tracked hands and independent binocular gaze."""
import json, socket, struct, time, subprocess, sys, pathlib
def ask(op,**kw):
    # The emulator will not accept synthetic input while the desktop is in use.
    for attempt in range(21):
        response=send(op,**kw)
        if response.get('error')!='release host mouse buttons and modifiers before acquiring synthetic input':break
        time.sleep(.15)
    assert response['ok'],response
    return response['data']
def send(op,**kw):
    data=dict(version=1,requestId='winter-'+str(time.monotonic_ns()),op=op,**kw)
    b=json.dumps(data).encode()
    with socket.create_connection(('127.0.0.1',20178),timeout=3) as s:
        s.sendall(struct.pack('>II',2,len(b))+b)
        f=s.makefile('rb')
        response=json.loads(f.read(struct.unpack('>I',f.read(4))[0]))
    assert response['requestId']==data['requestId'],response
    if not response['ok']:return response
    if op!='get_state':print(data,'accepted',response['data'].get('accepted'),flush=True)
    assert response['protocolVersion']==1
    return response
def adb(*args):
    return subprocess.check_output(['adb','-s','emulator-5554',*args])
def ready(package='dev.tidegate.mr.probe'):
    assert b'emulator' in adb('shell','getprop','ro.product.device')
    # A cold start can spend several seconds loading the GLBs before placement.
    pid=adb('shell','pidof',package).decode().strip()
    assert pid
    deadline=time.monotonic()+45
    while 'interaction tracking active' not in events(pid):
        assert time.monotonic()<deadline, 'Timeout waiting for stage placement'
        time.sleep(.22)
    d=ask('get_state')
    assert d['uiControlEnabled'] and d['interaction']['mode']=='eye_hand'
    for name in ('spatial_hand_input_v1','gaze_input_v1'):
        c=d['capabilities'][name]
        assert c['version']==1 and c['supported']
    assert not d['handInput']['active'] and not d['gazeInput']['active']
def gaze(x,y,z=.92):
    ask('set_gaze',x=x,y=y,depthMeters=z,leaseMs=9800)
def hand(pose,x=.66,y=.76,z=.435,side='right'):
    ask('set_hand_gesture',hand=side,gesture=pose,x=x,y=y,depthMeters=z,leaseMs=9600)
def end(side='right'):
    if ask('get_state')['handInput']['active']:
        ask('set_hand_gesture',hand=side,gesture='release')
        for _ in range(40):
            if not ask('get_state')['handInput']['active']:break
            time.sleep(.04)
    if ask('get_state')['gazeInput']['active']:ask('release_gaze')
def capture(name):
    root=pathlib.Path('.work/interaction')
    root.mkdir(parents=True,exist_ok=True)
    (root/(name+'.png')).write_bytes(adb('exec-out','screencap','-p'))
def sample(s):
    subprocess.run(['adb','-s','emulator-5554','shell','run-as','dev.tidegate.mr.probe','tee','files/sample'],input=str(s)+'\n',text=True,check=True)
def move(side,x0,y0,z0,x1,y1,z1):
    start=time.monotonic()
    for i in range(22):
        u=(i+1)/22
        u=u*u*(3-2*u)
        hand('pinch',x0+(x1-x0)*u,y0+(y1-y0)*u,z0+(z1-z0)*u,side)
        time.sleep(max(0,start+.037*(i+1)-time.monotonic()))
def open_box(side='right',slow=False,index=0):
    x=.66 if side=='right' else .34
    # The three visible, reachable boxes on the first wave at 43 seconds.
    gaze(*[(.281,.404),(.197,.613),(.431,.798)][index])
    hand('open',x,.76,.435,side)
    time.sleep(1.15 if slow else .43)
    hand('pinch',x,.76,.435,side)
    time.sleep(.72 if slow else .39)
    if slow:move(side,x,.76,.435,x,.66,.49)
    gaze(.88,.34)
    hand('open',x,.66,.49,side)
    time.sleep(.98 if slow else .53)
    hand('open',.84 if side=='right' else .16,.91,.435,side)
    time.sleep(1.28 if slow else .31)

def unwrap(side='right',slow=False):
    x=.66 if side=='right' else .34
    gaze(.50,.602,.77)
    time.sleep(.58 if slow else .39)
    hand('pinch',x,.74,.447,side)
    time.sleep(.66 if slow else .38)
    if slow:
        move(side,x,.74,.447,.625 if side=='right' else .375,.703,.363)
        time.sleep(1.28)
    hand('open',x,.74,.447,side)
    time.sleep(1.1 if slow else .29)
    end(side)
    time.sleep(.23)

def reset():
    # Exit then re-enter the first wave. This resets its boxes, not its draw order.
    sample(69)
    time.sleep(.34)
    sample(43)
    time.sleep(.33)

def events(pid):
    return adb('logcat','--pid='+pid,'-d','-s','Unbox:I','Tidegate:I','AndroidRuntime:E').decode()

def probe(count=15):
    import re
    out=pathlib.Path('.work/atelier')
    out.mkdir(parents=True,exist_ok=True)
    pid=adb('shell','pidof','dev.tidegate.mr.probe').decode().strip()
    assert pid
    ready()
    sample(43)
    time.sleep(.36)
    dest='/data/local/tmp/presents-'+str(time.monotonic_ns())+'.mp4'
    recorder=subprocess.Popen(['adb','-s','emulator-5554','shell','screenrecord','--size','1280x1280','--bit-rate','12000000','--time-limit','31',dest])
    start=events(pid)
    log=''
    try:
        for i in range(count):
            if i and i%3==0:reset()
            side='right' if i%2==0 else 'left'
            prev=events(pid)
            open_box(side,i<3,i%3)
            text=events(pid)[len(prev):]
            assert 'take '+str(1-i%2)+' gift'+str(i%3)+' ->' in text,text[-1100:]
            assert text.count('open parcel')==text.count('reveal ')==1, text[-1800:]
            unwrap(side,i<3)
            text=events(pid)[len(prev):]
            print('BOX',i+1,' / '.join(line.split(' : ')[-1] for line in text.splitlines() if re.search(' (lock |open |reveal |take |drop )',line)),flush=True)
            assert text.count('take ')==2 and text.count('drop ')==1 and text.count('reveal ')==1
            if i==2:time.sleep(1.1)
        time.sleep(2.6)
    finally:
        if ask('get_state')['handInput']['active']:end(side)
        log=events(pid)[len(start):]
        (out/'sequence.log').write_text(log)
        assert recorder.wait(timeout=30)==0
        subprocess.run(['adb','-s','emulator-5554','pull',dest,str(out/'interact.mp4')],check=True)
        adb('shell','rm',dest)
    from collections import Counter
    reveals=re.findall(r'reveal ([a-z]+)\d active=(\d+)',log)
    names=[r[0] for r in reveals]
    assert len(reveals)==count and len(set(names[:15]))==min(15,count)
    assert all(int(n)<=8 for key,n in reveals)
    assert names==re.findall(r'drop ([a-z]+)\d ',log)
    assert 'FATAL' not in log
    for key in names[:15]:
        ys=[int(y) for y in re.findall('fall '+key+r'0 -?\d+,(-?\d+),',log)]
        # The same virtual hand drops into a pile. Check the oriented box against
        # the stage or another solid below it instead of imposing a centre height.
        assert max(ys)>850 and max(ys)-ys[-1]>600 and min(ys)>=-3,key
        frames=[s for s in log.splitlines() if 'solids floor=' in s and key+'0=' in s]
        def support(line):
            floor=int(re.search(r'floor=(-?\d+)',line)[1])
            boxes={k:tuple(map(int,(pt+','+half).split(','))) for k,pt,half in re.findall(r'(\w+)=([-0-9,]+)/([0-9,]+)',line)}
            x,y,z,w,h,d=boxes[key+'0']
            if -6<=y-h-floor<=6:return 'ground'
            for other,(a,b,c,l,m,n) in boxes.items():
                if b<y and abs(x-a)<=w+l+6 and abs(z-c)<=d+n+6 and y-b<=h+m+6:
                    return 'overlap '+other
            return None
        # Use the final samples of this drop, before later boxes can knock it aside.
        rest=[support(s) for s in frames[:len(ys)][-3:]]
        print(key,ys,rest)
        assert any(rest),key
    print('OK',count,'releases',len(names),'reveals',len(set(names)),'different')
if __name__=='__main__':probe(int(sys.argv[1]) if len(sys.argv)>1 else 15)
