// The Starfall frame. Both states use the same arc-length knots so the
// glass, braid and berry sprays travel together throughout the opening.
import {Batch,V,C,seedRand,tint,mix,tau,clamp} from './forge.mjs'
const {sin,cos,abs,pow,PI,max,min}=Math, rng=seedRand(241225)
const ivory=0xfff6cb, sun=0xffbf50, warm=0xf18b23, gold=0xd98937, mulberry=0x670c21
const glint=V(-.38,.62,.66).normalize()
function pearl(b,p,r,c,n=8,m=5){
  b.oval(p,V(r,r,r),v=>mix(tint(c,.47+.28*v.y+.31*v.z-.10*v.x),0xfffbe7,pow(max(0,v.dot(glint)),10)*.99),n,m)
}
function glow(b,p,r,color=sun,n=16){
  const mid=b.vertex(p,0xfffbe9)
  for(let j=0;j<6;j++)for(let k=0;k<n;k++){
    const a=k*tau/n,d=r*[.033,.095,.188,.370,.682,1][j]
    const q=b.vertex(p.clone().add(V(d*cos(a),d*sin(a),0)),j?color:ivory)
    b.c[4*q+3]=[.96,.73,.41,.17,.043,0][j]
    const next=k===n-1?q-n+1:q+1
    if(!j)b.i.push(mid,q,next)
    else b.i.push(q,next,q-n,next,next-n,q-n)
  }
}
function jewel(b,p,r,N=8,elong=1,twist=0){
  for(const face of [1,-1]){
    for(let j=0;j<2*N;j++){
      const tip=k=>{
        let a=k*PI/N+twist, d=(k%2?.195:((k%4&&N===8)?.612:1))*r
        return p.clone().add(V(d*sin(a),d*cos(a)*elong,0))
      }
      const q=b.vertex(p.clone().add(V(0,0,r*.31*face)),ivory)
      b.vertex(tip(j),j%2?gold:0xffefb4)
      b.vertex(tip(j+1),j%2?0xffcb68:0xffec9b)
      b.i.push(q,q+1,q+2)
    }
  }
  pearl(b,p,r*.255,ivory)
}
function portal(w,h,r,wide){
  const cut=new Batch('Cut'),rim=new Batch('Vesper'),light=new Batch('Fireflies')
  const X=w-r,Y=h-r,L=X+Y+PI*r/2
  function edge(u,d=0,z=0){
    const s=Math.acos(clamp(abs(cos(tau*u))))*2*L/PI, a=clamp((s-Y)/r,0,PI/2)
    const x=X+(r+d)*cos(a)-max(0,s-Y-PI*r/2), y=min(s,Y)+(r+d)*sin(a)
    return V(cos(tau*u)<0?-x:x,sin(tau*u)<0?-y:y,z)
  }
  cut.vertex(V(),0xffffff)
  for(let k=0;k<256;k++){cut.vertex(edge(k/256),0xffffff);cut.i.push(0,k+1,(k+1)%256+1)}
  const lip=[[-.006,-.018,0x823420],[-.004,.014,0xd69434],[.001,.020,ivory],[.003,.020,0xf9c466],
   [.006,.012,0x9b491b],[.010,.015,0x52081c],[.016,.019,0xb21932],[.024,.019,0x87132b],[.031,.014,0x490820],
   [.034,.018,0xac6025],[.036,.022,0xfcd476],[.039,.022,0xffefbb],[.044,.017,0xd18833],
   [.047,.009,0x8b4320],[.047,-.016,0x652620],[.036,-.028,0x4c1211],[.004,-.027,0xb6742a],[-.006,-.018,0x823420]]
  rim.surface(256,lip.length-1,(u,t)=>{
    const [d,z,c]=lip[Math.round(t*(lip.length-1))]
    return [edge(u,d,z),mix(tint(c,.81+.13*cos(tau*6*u)),ivory,.30*pow(max(0,cos(tau*8*u+.3)),10))]
  })
  function wire(path,r,n,sides=7,base=gold){
    rim.curve(path,n,sides,r,(t,u,l)=>mix(tint(base,.75+.35*l.z+.27*l.y),ivory,.8*pow(max(0,l.dot(glint)),4)))
  }
  for(let k=0;k<56;k++){
    const u=(k+.5)/56
    const d=k%2?.005:.008
    pearl(rim,edge(u,.020,.024),d*1.37,gold)
    pearl(rim,edge(u,.020,.030),d,ivory)
    glow(light,edge(u,.020,.042),d*9,k%3?0xffb855:0xff7633)
  }
  // The sprays have their own rigid local coordinates. Only their anchors move.
  for(const sx of [-1,1])for(const sy of [-1,1]){
    const u0=wide?.102:.145
    const corner=(sx>0?1:-1)*sy*u0+(sx>0?0:.5)
    const anchor=edge(corner,.035,.053)
    const P=(x,y,z=0)=>anchor.clone().add(V(x*sx,y*sy,z))
    for(const side of [-1,1]){
      let angle=side===1?2.69:-.86
      const dir=V(sx*cos(angle),sy*sin(angle),0), across=V(-sx*sin(angle),sy*cos(angle),0)
      const at=(x,y,z)=>anchor.clone().addScaledVector(dir,x).addScaledVector(across,y).add(V(0,0,z))
      wire([at(0,0,-.004),at(.095,.013,-.008),at(.171,.005,-.004)],.0027,12)
      for(let j=0;j<16;j++){
        const t=.0057*j+.058,sign=j%2?-1:1
        rim.surface(2,4,(v,u)=>{
          const p=at(t+.053*u,(.012+.021*u*sign)+.011*(v-.5)*sin(PI*u),-.01+.019*u+.006*sin(v*PI))
          return [p,mix(v===.5?0xa8b6ac:0x376058,0xfff7e4,pow(u,1.4))]
        })
      }
    }
    for(const [a,length,width] of [[-.55,.13,.028],[.13,.085,.024],[1.18,.099,.024],[2.16,.113,.031],[2.96,.113,.031],[4.14,.062,.021]]){
      const place=(u,t)=>{
        let w=width*pow(max(0,sin(t*PI)),.74)*(.8+.22*cos(6*PI*t))*(u*2-1)
        return P(t*length*cos(a)-w*sin(a),t*length*sin(a)+w*cos(a),.012+.022*sin(t*PI)-Math.abs(w)*.46)
      }
      rim.surface(4,12,(u,t)=>[place(u,t),mix(u===.5?0xb8c880:u<.5?0x478665:0x235039,0x092f2c,abs(t-.55))])
    }
    for(const [x,y,j] of [[-.023,.011,0],[.018,.015,1],[.005,-.021,0],[0,0,2]]){
      pearl(rim,P(x,y,.045+.024*j),j===2?.022:.019,j===1?0xc10d2a:0xf32236,12,8)
    }
    // Twining gilded scrolls which adapt to the distance between anchors.
    const top=sy===1?.25:.75
    const arc=sx*sy*(.25-u0)
    for(const v of [-1,1]){
      const points=Array.from({length:40},(_,i)=>{
        const t=i/39
        return edge(top-arc*t,.053+.016*sin(PI*t)+.021*v*sin(t*PI*3),.021+.01*v*cos(t*PI*3))
      })
      wire(points,t=>.0038+.002*sin(PI*t),54,8)
    }
    const curl=Array.from({length:22},(_,i)=>{
      const f=i/21,a=-.94+f*5.55
      return edge(top-sx*sy*(.084+.15*f+.028*(1-f)*cos(a))/(4*L),.047+.025*f+.027*(1-f)*sin(a),.035)
    })
    wire(curl,t=>.004*(1-.77*t),28)
  }
  jewel(rim,edge(.75,.04,.041),.024,4,1.21)
  return {cut,rim,light}
}
const small=portal(.56,.56,.56,false),wide=portal(1.62,.91,.18,true)
for(const name of Object.keys(small))small[name].save(name,null,{target:wide[name],alpha:name==='light'})
const crown=new Batch('NorthStar'),halo=new Batch('Corona')
jewel(crown,V(),.107,8,1.41);glow(halo,V(0,0,.033),.256,0xffbf5a,28)
crown.save('polaris');halo.save('halo',null,{alpha:true})
const snow=new Batch('SnowCrystals')
for(let j=0;j<393;j++){
  const p=V((rng()-.5)*9.5,(rng()-.5)*5,-.16-5.4*rng()),r=.5*(.0021+.0065*rng()**2)*(1-.28*p.z)
  if(j%11) snow.oval(p,V(r,r,r),j%7?0xdbeaff:ivory,5,3)
  else{
    for(let i=0;i<6;i++){
      const a=tau*i/6+j,offset=(u,v=0)=>p.clone().add(V(u*cos(a)-v*sin(a),u*sin(a)+v*cos(a),0).multiplyScalar(2*r))
      const tri=snow.vertex(offset(-.08,-.044),0xfafcff)
      for(const [x,y] of [[.62,-.07],[.59,-.35],[.83,-.092],[1,0],[.83,.092],[.59,.35],[.62,.07],[0,.044]])snow.vertex(offset(x,y),0xbceaff)
      for(const [a,b,c] of [[0,1,8],[8,1,7],[1,2,3],[1,3,7],[7,3,5],[7,5,6],[3,4,5]])snow.i.push(tri+a,tri+b,tri+c)
    }
  }
}
snow.save('snow')
const sparks=new Batch('Stardust'), ember=new Batch('Diffraction')
for(let i=0;i<24;i++){
  const a=2.39996*i,d=rng()**.85
  const p=V(.205*d*cos(a),.16*d*sin(a),.16*rng()-.08)
  if(i%7===0){
    const sz=.013+rng()*.021
    jewel(sparks,p,sz,4,1.21,i*.124);glow(ember,p,sz*3.1,0xffac40,10)
  }else{
    const r=.002+.005*rng()
    sparks.oval(p,V(r,r,r),[ivory,0xffb85e,0xffdf92,0xe0faff][i%4],5,3)
  }
}
sparks.save('dust');ember.save('bloom',null,{alpha:true})
const line=new Batch('TwistedCord')
for(let j=0;j<3;j++){
  line.surface(7,104,(u,t)=>{
    const a=13*tau*t+j*tau/3, rad=.0033
    return [V(rad*(cos(a)+cos(tau*u)),rad*(sin(a)+sin(tau*u))-.055*sin(PI*t),t),mix(j===0?0xf5a736:j===1?0xb7052a:0x75091e,ivory,max(0,sin(tau*u))**7*(j===0?.76:.24))]
  })
}
line.save('rein')
const wake=new Batch('MeteorSilk')
for(let n=0;n<3;n++){
  wake.surface(12,6,(u,t)=>{
    const a=tau*u,r=[.0021,.006,.018][n]
    return [V(cos(a)*r,sin(a)*r,t*1.02-.01),[0xfff4b9,0xffb342,0xff7b21][n]]
  })
  for(let j=wake.c.length-13*7*4+3;j<wake.c.length;j+=4)wake.c[j]=[.98,.36,.077][n]
}
wake.save('filament',null,{alpha:true})
