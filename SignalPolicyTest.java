package local.motostack.lsp;
public class SignalPolicyTest {
 public static void main(String[] args){
  int n=0;
  for(int slots=0;slots<=3;slots++)for(int mode=-1;mode<=3;mode++)for(boolean flight:new boolean[]{true,false}){
   boolean expected=!flight && slots==2 && mode>0 && mode<=2;
   if(SignalPolicy.compact(slots,mode,flight)!=expected)throw new AssertionError();
   n++;
  }
  System.out.println("Signal policy PASS "+n);
 }
}
