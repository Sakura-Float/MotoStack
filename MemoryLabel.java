package local.motostack.lsp;
import android.view.*;
import android.widget.TextView;
import java.io.*;
import java.util.Locale;
final class MemoryLabel {
 boolean enabled,busy;
 TextView label; ViewGroup root; long next; String value="";
 void clear(){if(root!=null&&label!=null)root.getOverlay().remove(label);label=null;root=null;}
 void frame(ViewGroup r,float alpha){
  if(!enabled||alpha<=0||!r.isShown()){clear();return;}
  if(!(r.getRootView() instanceof ViewGroup))return;
  if(root!=r.getRootView()){
   clear();root=(ViewGroup)r.getRootView();
   label=new TextView(r.getContext());label.setTextSize(11);label.setTextColor(0xdfffffff);
   label.setShadowLayer(5,0,2,0x77000000);label.setGravity(21);label.setText(value);
   root.getOverlay().add(label);
  }
  int w=root.getWidth(),h=root.getHeight();
  int width=w*96/100-w/8,height=h*106/1000-h*72/1000;
  if(label.isLayoutRequested()||label.getWidth()!=width||label.getHeight()!=height){
   label.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
   label.layout(w/8,h*72/1000,w*96/100,h*106/1000);
  }
  label.setAlpha(alpha);
  if(!busy&&android.os.SystemClock.uptimeMillis()>=next){
   next=android.os.SystemClock.uptimeMillis()+2000;busy=true;
   r.postInvalidateDelayed(2020);
   new Thread(()->{
    try(BufferedReader b=new BufferedReader(new FileReader("/proc/meminfo"))){
     long ram=0,avail=0,swap=0,free=0;
     for(String line;(line=b.readLine())!=null;){
      String[] p=line.split("\\s+");
      if(p[0].equals("MemTotal:"))ram=Long.parseLong(p[1]);
      if(p[0].equals("MemAvailable:"))avail=Long.parseLong(p[1]);
      if(p[0].equals("SwapTotal:"))swap=Long.parseLong(p[1]);
      if(p[0].equals("SwapFree:")){free=Long.parseLong(p[1]);break;}
     }
     String text=String.format(Locale.CHINA,"内存 %.1f/%.1f G  ·  ZRAM %.1f/%.1f G",(ram-avail)/1048576.,ram/1048576.,(swap-free)/1048576.,swap/1048576.);
     if(ram>0)r.post(()->{value=text;if(label!=null){label.setText(text);r.invalidate();}});
    }catch(Exception ignored){}finally{r.post(()->busy=false);}
   },"StackMemory").start();
  }
 }
}
