package local.motostack.lsp;
final class Geometry {

 static boolean quickSwitch(float dx,float rise,float width){
  return width>0&&Math.abs(dx)>.045f*width&&Math.abs(dx)>1.25f*Math.abs(rise);
 }
 static float dock(float x,float y,int w,int h){
  if(w<=0||h<=0)return 0;
  return smooth((x/w-.52f)/.31f)*smooth((.77f-y/h)/.49f);
 }
 static int dragZone(float x,float y,float cx,float cy,int w,int h,int prior){
  int hit=zone(x,y,w,h,prior);
  if(hit!=0||x<.63f*w||y>.435f*h)return hit;
  return zone(cx,cy,w,h,prior)==4?4:0;
 }
 static boolean shallowReturn(float dx,float rise,float peak,int w){
  return w>0&&Math.abs(dx)<.14f*w&&peak>.02f*w&&peak<.30f*w&&rise<.09f*w&&rise<peak*.65f;
 }
 static int zone(float x,float y,int w,int h,int prior){
  if(w<=0||h<=0)return 0;
  int id=x<w*.5f?3:4;float dx=x-w*(id==3?.16f:.84f),dy=y-h*.155f;
  float radius=w*(prior==id?.168f:.127f);
  return dx*dx+dy*dy<=radius*radius?id:0;
 }
 static int sizeFor(float cols,float rows){
  if(cols>=1.52f&&rows>=1.52f)return 20;
  if(cols>rows)return cols>=2.45f?2:cols>=1.52f?1:0;
  return rows>=2.45f?12:rows>=1.52f?11:0;
 }
 // Short strokes settle back to the page nearest the touch, but only when the
 // finger moved slowly. A fast flick over the same distance is a deliberate
 // scroll: the release fling decides how far the page travels from its speed.
 static final float FLICK=.8f;
 static boolean shortStroke(float reach,float dy,float card,float speed){
  return card>0&&reach>0&&reach<card*.25f&&Math.abs(dy)<reach*.8f&&speed<FLICK;
 }
 static float settle(float t){
  float u=1-Math.min(1,Math.max(0,t));
  return 1-u*u*u*(1+2.25f*(1-u));
 }
 static float smooth(float x){x=Math.max(0f,Math.min(1f,x));return x*x*(3-2*x);}
 // Signed position in native card widths. At rest native pitch is 1.054 widths.
 // Match slopes at zero; the back layers converge to the left while the
 // leading card moves farther right. There is no velocity/touch mode switch.
 // The left edge of a moving card also shifts by half its scale change.
 // Match the finger at 1.69x page travel. Same mapping in either direction.
 static final float GAIN=1.69f;
 static final float FRONT=1f/GAIN+.013f;
 // Only positive finger travel gets an extra response. Projection stays
 // independent of direction so stopping or reversing cannot move a card.
 static float dragGain(float screensPerSecond){
  if(screensPerSecond<=0)return GAIN;
  return GAIN*(1+.045f*smooth(screensPerSecond/.55f)+.155f*smooth((screensPerSecond-.55f)/2.45f));
 }
 static float releaseGain(float screensPerSecond){
  return 1+.65f*smooth((screensPerSecond-.55f)/2.3f);
 }
 static final float BASE_SENSITIVITY=1.4f;
 static int[] defaults(){return new int[]{100,100,100,100};}
 static float sensitivity(int[] levels,boolean right,float speed){
  int i=right?2:0;
  float slow=levels[i]*.9f,fast=levels[i+1];
  return BASE_SENSITIVITY*((slow+(fast-slow)*smooth((speed-.55f)/2.30f))/100f);
 }
 // Absolute IDs stay bound to native actions. Negative IDs keep hidden rows
 // in their chosen place for the next time they are enabled.
 static int[] menu(int[] ids){
  int mask=0;
  boolean visible=false;
  if(ids!=null&&ids.length==4){
   for(int id:ids){
    int k=Math.abs(id);
    if(k<2||k>5)break;
    mask|=1<<k;
    visible|=id>0;
   }
   if(mask==60&&visible)return ids;
  }
  return new int[]{2,3,4,5};
 }
 static int count(int[] ids){
  int n=0;for(int id:ids)if(id>0)n++;return n;
 }
 static float row(int i,int total){return i-(total-1)*.5f;}
 static float menuItem(float phase,int i){
  return Math.max(0,Math.min(1,(phase-.045f-i*.054f)/.79f));
 }
 static float menuScale(float t){
  float u=1-t;
  return 1-.48f*u*u*u*(1-1.8f*t);
 }
 static float residual(float previous,float next,float width){
  float delta=previous-next;
  return Math.abs(delta)<1.35f*width&&Math.abs(delta)>.25f?delta:0;
 }
 static float offset(float x,float width){return offset(x,width,100);}
 static float offset(float x,float width,int spread){
  float q=x/width;
  if(q<0){
   float d=-q;
   float knee=.19f*(Math.max(75,Math.min(125,spread))*.01f);
   // atan gives a horizontal tangent in the velocity curve at handoff.
   float depth=.077f*d+(FRONT-.077f)*knee*(float)Math.atan(d/knee);
   return width*(d-depth)*(1-smooth((d-2.54f)/2.4f));
  }
  // Keep adjacent previews overlapping through the whole visible sweep.
  if(q>=4.52f)return 0;
  return x*(FRONT-1)*(1-smooth((q-2.12f)/2.4f));
 }
 static float scale(float q){
  float depth=Math.max(-3.1f,Math.min(1.1f,q));
  return 1+.026f*depth*(1-smooth(Math.abs(q)-3.4f));
 }
 // Keep the trailing corners inside the viewport. A soft lower bound
 // preserves velocity near the edge. Release only after the layer is invisible.
 static float inset(float left,float width,float q){
  if(q>=0||q<=-3.4f)return 0;
  float knee=.029f*width;
  float correction=knee*(float)Math.log1p(Math.exp((.004f*width-left)/knee));
  return correction*smooth(-q/.55f)*(1-smooth((-q-2.82f)/.58f));
 }
 static float opacity(float q){
  return 1-smooth((-q-1.23f)/1.58f)*(1-smooth((-q-4.25f)/.65f));
 }
 static float icon(float q){return 1-smooth((-q-.85f)/.68f);}
 // A departing header stops blocking the next one as it clears the row.
 // Allow the icon first, then the longer title. A cancelled swipe retraces
 // exactly the same curve without a separate timer.
 static float headerEdge(float left,float dismissY,float size,float width,float scale){
  float unit=Math.max(1,size*scale);
  float lift=Math.max(0,-dismissY)/unit;
  float iconRoom=1.4f*unit*smooth((lift-.46f)/1.38f);
  float textRoom=width*scale*smooth((lift-1.65f)/2.05f);
  return left+iconRoom+textRoom;
 }
 static float pairRoom(float width,float size,float gap){
  if(size<=0)return 0;
  return smooth((width-2*size-gap)/(.55f*size));
 }
}
