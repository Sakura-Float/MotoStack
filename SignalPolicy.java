package local.motostack.lsp;
final class SignalPolicy {
 static boolean compact(int slots,int mode,boolean airplane){
  return slots==2&&(mode==1||mode==2)&&!airplane;
 }
}
