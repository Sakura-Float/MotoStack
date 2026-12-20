package local.motostack.lsp;
public class RateTest {
 public static void main(String[] args){
  int count=0;
  for(String pkg:new String[]{"com.tencent.mobileqq","com.tencent.mm","com.alibaba.android.rimet","com.tencent.tim","com.tencent.wework","com.ss.android.lark"})
   if(!RateAgent.chat(pkg))throw new AssertionError(pkg);
  if(RateAgent.chat(null)||RateAgent.chat("other"))throw new AssertionError();
  for(int p=0;p<3;p++)for(int ms=0;ms<=25000;ms+=10){
   int a=RateAgent.floor(ms,p,false,false,false);
   if(RateAgent.floor(ms,p,true,true,true)!=0 || RateAgent.floor(ms,p,false,true,false)!=Math.max(60,a)
     ||RateAgent.floor(ms,p,false,false,true)!=Math.max(60,a)
     ||ms==0&&a!=144||ms>=20000&&a!=24)throw new AssertionError(ms);
   count++;
  }
  RateAgent.Motion m=new RateAgent.Motion();
  m.switched(0);
  if(m.active(10,1)||m.active(70,2)||m.active(140,3)||m.active(320,4)||m.active(600,5))throw new AssertionError("false motion");
  if(!m.active(665,6)||!m.active(1200,6)||m.active(1700,6))throw new AssertionError("motion hold");
  System.out.println("PASS "+count);
 }
}
