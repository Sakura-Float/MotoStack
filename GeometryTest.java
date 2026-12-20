package local.motostack.lsp;
public class GeometryTest {
 public static void main(String[] args){

  for(float width:new float[]{720,1080,1440}){
   if(!Geometry.quickSwitch(.21f*width,.04f*width,width)||!Geometry.quickSwitch(-.12f*width,0,width)||
      Geometry.quickSwitch(.02f*width,.01f*width,width)||Geometry.quickSwitch(.15f*width,.33f*width,width))
    throw new AssertionError("navigation axis");
   float prev=0;
   int w=(int)width,h=w*2;
   if(Geometry.dragZone(.86f*w,.31f*h,.85f*w,.16f*h,w,h,0)!=4||
      Geometry.dragZone(.86f*w,.50f*h,.85f*w,.16f*h,w,h,4)!=0||
      Geometry.dragZone(.16f*w,.155f*h,.85f*w,.16f*h,w,h,4)!=3||
      !Geometry.shallowReturn(0,.02f*w,.11f*w,w)||Geometry.shallowReturn(.45f*w,0,.10f*w,w)||
      Geometry.quickSwitch(.115f*w,.135f*w,w))
    throw new AssertionError("gesture handover");
   if(Geometry.dock(.795f*width,.4f*width,(int)width,(int)width*2)>=1 ||
      Geometry.dock(.50f*width,.3f*width,(int)width,(int)width*2)!=0)
    throw new AssertionError("premature parking");
   for(int j=0;j<=200;j++){
    float p=j/200f;
    float next=Geometry.dock(width*(.5f+.34f*p),width*2*(1-.845f*p),(int)width,(int)width*2);
    if(next<prev||next>1||j==200&&next!=1)throw new AssertionError("dock path");
    prev=next;
   }
  }
  int count=0;
  for(float scale:new float[]{.88f,.97f,1f}){
   float prev=0,prevAlpha=0;
   for(int y=0;y<=1700;y++){
    float edge=Geometry.headerEdge(285,-y,120,970,scale);
    float room=(edge-212)/scale;
    float alpha=Geometry.smooth((room-136)/43.2f);
    if(edge<prev||alpha<prevAlpha||alpha-prevAlpha>.12f||y==0&&edge!=285||
       y>=200&&alpha!=1||y>=450&&room<970)throw new AssertionError("header handoff "+y);
    prev=edge;prevAlpha=alpha;
   }
   if(Geometry.headerEdge(285,200,120,970,scale)!=285)throw new AssertionError("pull to lock");
  }
  int valid=0;
  for(int a=2;a<=5;a++)for(int b=2;b<=5;b++)for(int c=2;c<=5;c++)for(int d=2;d<=5;d++){
   for(int mask=0;mask<16;mask++){
    int[] ids={a,b,c,d};
    for(int i=0;i<4;i++)if((mask&(1<<i))!=0)ids[i]*=-1;
    int[] result=Geometry.menu(ids);
    if(result==ids)valid++;
    else if(!java.util.Arrays.equals(result,new int[]{2,3,4,5}))throw new AssertionError("fallback");
    int n=Geometry.count(result);
    if(n==0||Geometry.row(0,n)+Geometry.row(n-1,n)!=0)throw new AssertionError("centering");
   }
  }
  if(valid!=24*15)throw new AssertionError("menu validation");
  System.out.println("Menu PASS "+valid+" layouts");
  for(int spread:new int[]{75,90,100,110,125}){
   float last=-Float.MAX_VALUE;
   for(int i=-5200;i<=5200;i++){
    float x=i+Geometry.offset(i,1000,spread);
    if(!Float.isFinite(x)||x<last-.001f)throw new AssertionError("spacing "+spread+" "+i);
    if(i>=0&&x!=i+Geometry.offset(i,1000))throw new AssertionError("front motion changed");
    last=x;
   }
  }
  if(Geometry.offset(-1022,970,75)<=Geometry.offset(-1022,970,125))throw new AssertionError("spacing direction");
  for(int id=0;id<4;id++){
   float last=0;
   for(int frame=0;frame<=1000;frame++){
    float phase=frame*.001f, t=Geometry.menuItem(phase,id), scale=Geometry.menuScale(t);
    if(t<last||scale<.519f||scale>1.02f||frame==0&&t!=0||frame==1000&&scale!=1)
     throw new AssertionError("menu "+id+" "+frame);
    if(id>0&&t>Geometry.menuItem(phase,id-1))throw new AssertionError("menu order");
    last=t;
   }
  }
  if(Geometry.residual(Float.NaN,0,1000)!=0||Geometry.residual(2000,0,1000)!=0||
     Geometry.residual(52,690,1000)+690!=52)throw new AssertionError("reflow");
  if(Geometry.pairRoom(Float.POSITIVE_INFINITY,120,20)!=1||
     Geometry.pairRoom(196,120,20)!=0||Geometry.pairRoom(260,120,20)!=0||
     Geometry.pairRoom(326,120,20)!=1)throw new AssertionError("split header bounds");
  for(int px=260;px<326;px++)
   if(Geometry.pairRoom(px,120,20)>=Geometry.pairRoom(px+1,120,20))throw new AssertionError("split fade");
  for(float w:new float[]{720,1080,1440})for(int sign:new int[]{1,-1}){
   if(!Geometry.shortStroke(.249f*w,0,w,.3f))throw new AssertionError("short");
   if(Geometry.zone(w*.16f,w*.31f,(int)w,(int)(2*w),0)!=3||Geometry.zone(w*.84f,w*.31f,(int)w,(int)(2*w),0)!=4||Geometry.zone(.5f*w,0,(int)w,(int)(2*w),0)!=0)throw new AssertionError("targets");
   if(Geometry.sizeFor(1,3)!=12||Geometry.sizeFor(3,1)!=2||Geometry.sizeFor(2,2)!=20||Geometry.sizeFor(1,1)!=0)throw new AssertionError("folder");
   float prev=0;for(int i=0;i<=1000;i++){float v=Geometry.settle(i/1000f);if(v<prev||v>1||i==1000&&v!=1)throw new AssertionError("ease");prev=v;}
   if(Geometry.shortStroke(.25f*w,0,w,.3f)||Geometry.shortStroke(.251f*w,0,w,.3f)||Geometry.shortStroke(.1f*w,.15f*w,w,.3f))throw new AssertionError("free");
   if(Geometry.shortStroke(.1f*w,0,w,1.4f)||Geometry.shortStroke(.249f*w,0,w,Geometry.FLICK))throw new AssertionError("flick");
  }
  for(float w:new float[]{720,965,970,1024,1100}){
   float last=Float.NEGATIVE_INFINITY;
   for(int x=-6000;x<=6000;x++){
    float pos=x+Geometry.offset(x,w),q=x/w,s=Geometry.scale(q);
    if(!Float.isFinite(pos)||pos<last-.0005f||s<.91f||s>1.04f)throw new AssertionError(x+" "+pos);
    if(Math.abs(q)>=5&&(s!=1||pos!=x))throw new AssertionError();
    last=pos;count++;
   }
  }
  float left=0,prior=1;
  for(int i=0;i<=3;i++){
   float x=-1022f*i,s=Geometry.scale(x/970),edge=235+x+Geometry.offset(x,970)+(1-s)*485;
   edge+=Geometry.inset(edge,970,x/970);System.out.println("layer "+i+" scale "+s+" left "+edge+" opacity "+Geometry.opacity(x/970));
   if(i>0&&(s>=prior||edge>=left))throw new AssertionError();
   if(i==1&&(edge<28||edge>62))throw new AssertionError();
   prior=s;left=edge;
  }
  for(float k:new float[]{1f,1.05f,1.12f,1.22f}){
   float lastOpacity=1;
   for(int i=0;i<=4200;i++){
    float q=-i/1000f,x=q*970;
    float raw=235+x+Geometry.offset(x,970)+(1-Geometry.scale(q))*485+720/k-720;
    float a=Geometry.opacity(q);
    if(a>lastOpacity||a<0||a>1||q>=-1.1f&&a!=1)throw new AssertionError(q);
    float corrected=raw+Geometry.inset(raw,970,q);
    if(a>0&&corrected<0)throw new AssertionError("clip "+q+" "+corrected);
    lastOpacity=a;count++;
   }
  }
  for(int i=-2100;i<=1100;i++){
   float x=i*.97f,y=x+1022;
   float gap=y+Geometry.offset(y,970)-x-Geometry.offset(x,970);
   if(gap<0||gap>970*(Geometry.scale(x/970)+Geometry.scale(y/970))/2)throw new AssertionError("gap "+gap);
   count++;
  }
  float worst=0;
  for(int sign:new int[]{-1,1}){
   for(int i=1;i<1100;i++){
    float x=sign>0?i:1101-i;
    float edge=x+Geometry.offset(x,970)+485*(1-Geometry.scale(x/970));
    float y=x+sign;
    float next=y+Geometry.offset(y,970)+485*(1-Geometry.scale(y/970));
    float gain=(next-edge)*sign*Geometry.GAIN;
    worst=Math.max(worst,Math.abs(1-gain));
    if(gain<.998f||gain>1.025f)throw new AssertionError("gain "+gain);
    count++;
   }
  }
  System.out.println("Max leading-edge gain deviation "+worst);
  float priorGain=1;
  for(int i=-10000;i<=10000;i++){
   float speed=i/1000f,g=Geometry.dragGain(speed),h=Geometry.releaseGain(speed);
   if(i<=0&&(g!=1.69f||h!=1f))throw new AssertionError("reverse changed");
   if(g<1.69f||g>2.029f||h<priorGain||h>1.651f)throw new AssertionError(speed);
   priorGain=h;count++;
  }
  int[] defaults=Geometry.defaults();
  if(!java.util.Arrays.equals(defaults,new int[]{100,100,100,100}))throw new AssertionError("defaults");
  int[] levels={50,150,120,80};
  for(int i=0;i<=5000;i++){
   float v=i*.001f,l=Geometry.sensitivity(levels,false,v),r=Geometry.sensitivity(levels,true,v);
   float expected=1.4f*((90+10*Geometry.smooth((v-.55f)/2.30f))/100f);
   if(Geometry.sensitivity(defaults,false,v)!=expected||Geometry.sensitivity(defaults,true,v)!=expected)throw new AssertionError("default "+v);
   float t=Geometry.smooth((v-.55f)/2.30f);
   if(Math.abs(l-1.4f*(.45f+1.05f*t))>.00001f||Math.abs(r-1.4f*(1.08f-.28f*t))>.00001f)throw new AssertionError(v);
   count++;
  }
  System.out.println("PASS "+count);
 }
}
