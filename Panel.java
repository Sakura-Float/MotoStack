package local.motostack.lsp;
import android.app.*;
import android.os.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import android.hardware.display.DisplayManager;

public final class Panel extends Activity implements DisplayManager.DisplayListener {
 static final int WHITE=0xfff1f6fb,GRAY=0xffa5b6c7,MINT=0xff85e8ce,CARD=0xff192633;
 final String[] names={"省电","均衡","舒缓"};
 final TextView[] choices=new TextView[3],times=new TextView[6],steps=new TextView[6];
 TextView rate,owner,hint,summary,info;
LinearLayout root;
Switch toggle,aodSwitch;
TextView aodHint;
 final TextView[] signals=new TextView[3];int lastSignal=-1;
DisplayManager dm;
 float density;
 boolean supported;
 int dp(float n){return Math.round(n*density);}
 GradientDrawable shape(int c,int r){GradientDrawable g=new GradientDrawable();g.setColor(c);g.setCornerRadius(dp(r));return g;}
 LinearLayout box(LinearLayout parent,boolean vertical,int gap,int pad,int bg){
  LinearLayout b=new LinearLayout(this);b.setOrientation(vertical?1:0);b.setGravity(Gravity.CENTER_VERTICAL);
  b.setPadding(dp(pad),dp(pad),dp(pad),dp(pad));if(bg!=0)b.setBackground(shape(bg,24));
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(gap);parent.addView(b,p);return b;
 }
 TextView text(LinearLayout b,String s,int size,int color,boolean bold,int top){
  TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setIncludeFontPadding(false);
  if(bold)v.setTypeface(Typeface.create("sans-serif-medium",0));v.setLineSpacing(dp(3),1);
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.topMargin=dp(top);b.addView(v,p);return v;
 }
 void expand(View v){LinearLayout.LayoutParams l=(LinearLayout.LayoutParams)v.getLayoutParams();l.width=0;l.weight=1;v.setLayoutParams(l);}
 void update(TextView t,String value){if(!value.contentEquals(t.getText()))t.setText(value);}
 final SeekBar[] bars=new SeekBar[4];
 final Runnable save=()->{
  SharedPreferences.Editor ed=getSharedPreferences("panel",0).edit();
  for(int i=0;i<4;i++)ed.putInt(Sens.keys[i],bars[i].getProgress());
  ed.apply();getContentResolver().notifyChange(Sens.URI,null);
 };
 // Show changes locally on every frame. Publish only on release or after a
 // quiet interval so a long drag doesn't wake the launcher for every pixel.
 final class DeckSample extends View {
  final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
  final int[] colors={0xffc1f8e8,0xff74c8d5,0xff839ccd};
  final Paint backdrop=new Paint(Paint.ANTI_ALIAS_FLAG);
  int lastDepth=-1;
  protected void onSizeChanged(int w,int h,int oldW,int oldH){
   backdrop.setShader(new LinearGradient(0,0,w,h,new int[]{0xff397c80,0xff182f43,0xff39487e},null,Shader.TileMode.CLAMP));
  }
  int spread,depth;
  DeckSample(){super(Panel.this);setBackground(shape(0xff101d2c,18));setClipToOutline(true);}
  protected void onDraw(Canvas canvas){
   float w=getWidth(),h=getHeight(),cx=w*.54f,cy=h*.52f;
   float card=Math.min(h*.68f,w*.42f),corner=card*.13f;
   if(lastDepth!=depth){
    float r=dp(33)*depth*.01f;
    backdrop.setMaskFilter(r>0?new BlurMaskFilter(r,BlurMaskFilter.Blur.NORMAL):null);
    lastDepth=depth;
   }
   canvas.drawCircle(w*.14f,h*.15f,w*.34f,backdrop);
   canvas.drawCircle(w*.87f,h*.93f,w*.36f,backdrop);
   for(int i=2;i>=0;i--){
    float q=-1.0536f*i;
    float x=cx+(q*card+Geometry.offset(q*card,card,spread))*1.65f;
    float a=card*.5f*Geometry.scale(q),b=a*1.28f;
    ink.setColor(colors[i]);ink.setAlpha(Math.round(255*Geometry.opacity(q)));
    canvas.drawRoundRect(x-a,cy-b,x+a,cy+b,corner,corner,ink);
   }
   ink.setColor(0xff509489);
   ink.setStrokeCap(Paint.Cap.ROUND);ink.setStrokeWidth(dp(3));
   canvas.drawLine(cx-card*.31f,cy-card*.40f,cx+card*.04f,cy-card*.40f,ink);
   canvas.drawLine(cx-card*.31f,cy-card*.27f,cx+card*.23f,cy-card*.27f,ink);
  }
 }
 void appearance(LinearLayout parent){
  SharedPreferences prefs=getSharedPreferences("panel",0);
  LinearLayout title=box(parent,false,10,0,0);
  expand(text(title,"堆叠外观",15,MINT,true,0));
  TextView more=text(title,"展开  ﹀",13,GRAY,false,0);more.setHeight(dp(42));more.setGravity(17);
  LinearLayout area=box(parent,true,0,0,0);
  area.setVisibility(View.GONE);
  title.setOnClickListener(v->{
   boolean open=area.getVisibility()!=View.VISIBLE;
   area.animate().cancel();area.setVisibility(open?View.VISIBLE:View.GONE);
   more.setText(open?"收起  ︿":"展开  ﹀");
   if(open){area.setAlpha(0);area.setTranslationY(-dp(7));area.animate().alpha(1).translationY(0).setDuration(185).start();}
  });
  DeckSample sample=new DeckSample();
  sample.setLayerType(View.LAYER_TYPE_SOFTWARE,null);
  area.addView(sample,new LinearLayout.LayoutParams(-1,dp(128)));
  SeekBar[] adjust=new SeekBar[2];
  LinearLayout options=box(area,false,0,0,0);
  Switch memory=new Switch(this);memory.setContentDescription("显示内存与 ZRAM");
  memory.setChecked(prefs.getBoolean(Sens.MEMORY,true));
  Runnable publish=()->{
   prefs.edit().putInt(Sens.SPREAD,sample.spread).putInt(Sens.DEPTH,sample.depth)
    .putBoolean(Sens.MEMORY,memory.isChecked()).apply();
   getContentResolver().notifyChange(Sens.URI,null);
  };
  for(int i=0;i<2;i++){
   final int index=i;
   String name=i==0?"后卡间距":"背景模糊";
   LinearLayout row=box(area,false,i==0?9:0,0,0);
   text(row,name,14,WHITE,false,0);
   SeekBar slider=adjust[i]=new SeekBar(this);slider.setContentDescription(name);
   slider.setMax(i==0?125:100);slider.setMin(i==0?75:0);
   slider.setProgress(prefs.getInt(i==0?Sens.SPREAD:Sens.DEPTH,100));
   slider.setThumbTintList(ColorStateList.valueOf(MINT));
   slider.setProgressTintList(ColorStateList.valueOf(MINT));
   slider.setProgressBackgroundTintList(ColorStateList.valueOf(0xff405364));slider.setSplitTrack(false);
   row.addView(slider,new LinearLayout.LayoutParams(0,dp(46),1));
   TextView number=text(row,"",14,MINT,true,0);number.setWidth(dp(48));number.setGravity(Gravity.END);
   SeekBar.OnSeekBarChangeListener listener=new SeekBar.OnSeekBarChangeListener(){
    public void onProgressChanged(SeekBar b,int value,boolean user){
     if(index==0)sample.spread=value;else sample.depth=value;
     sample.invalidate();number.setText(value+"%");
     if(user){root.removeCallbacks(publish);root.postDelayed(publish,160);}
    }
    public void onStartTrackingTouch(SeekBar b){}
    public void onStopTrackingTouch(SeekBar b){root.removeCallbacks(publish);publish.run();}
   };
   slider.setOnSeekBarChangeListener(listener);
   listener.onProgressChanged(slider,slider.getProgress(),false);
  }
  expand(text(options,"显示内存与 ZRAM",14,WHITE,false,0));options.addView(memory,-2,dp(48));
  memory.setOnCheckedChangeListener((b,on)->{root.removeCallbacks(publish);publish.run();});
  options.setOnClickListener(v->memory.toggle());
  TextView edit=text(area,"自定义长按菜单  ›",15,MINT,true,0);
  edit.setHeight(dp(46));edit.setGravity(Gravity.CENTER_VERTICAL);
  edit.setOnClickListener(v->editActions(prefs));
  TextView reset=text(area,"恢复外观默认值",14,GRAY,false,0);
  reset.setHeight(dp(44));reset.setGravity(Gravity.CENTER_VERTICAL);
  reset.setOnClickListener(v->{
   root.removeCallbacks(publish);for(SeekBar b:adjust)b.setProgress(100);
   if(!memory.isChecked())memory.setChecked(true);else publish.run();
  });
 }
 void saveActions(SharedPreferences prefs,int[] ids){
  SharedPreferences.Editor editor=prefs.edit();
  for(int i=0;i<4;i++)editor.putInt(Sens.MENU+i,ids[i]);
  editor.apply();getContentResolver().notifyChange(Sens.URI,null);
 }
 void editActions(SharedPreferences prefs){
  int[] ids=Sens.actions(prefs);
  LinearLayout rows=new LinearLayout(this);rows.setOrientation(LinearLayout.VERTICAL);
  rows.setPadding(dp(14),dp(6),dp(12),dp(8));
  String[] labels={"AI 保活","分屏","小窗","应用管理"};
  class Editor {
   void draw(){
    rows.removeAllViews();
    for(int i=0;i<4;i++){
     final int index=i;
     String name=labels[Math.abs(ids[i])-2];
     LinearLayout row=box(rows,false,0,0,0);row.setTransitionName("action"+Math.abs(ids[i]));
     CheckBox check=new CheckBox(Panel.this);check.setText(name);check.setTextSize(15);
     check.setChecked(ids[i]>0);check.setTextColor(ids[i]>0?WHITE:GRAY);
     check.setButtonTintList(ColorStateList.valueOf(ids[i]>0?MINT:GRAY));
     row.addView(check,new LinearLayout.LayoutParams(0,dp(54),1));
     check.setOnClickListener(v->{
      if(ids[index]>0&&Geometry.count(ids)==1){
       check.setChecked(true);
       Toast.makeText(Panel.this,"至少保留一个操作",Toast.LENGTH_SHORT).show();return;
      }
      ids[index]=-ids[index];draw();
     });
     for(int direction:new int[]{-1,1}){
      int to=index+direction;
      TextView arrow=text(row,direction<0?"↑":"↓",22,MINT,true,0);
      arrow.setContentDescription((direction<0?"上移":"下移")+name);
      arrow.setGravity(17);arrow.setWidth(dp(46));arrow.setHeight(dp(50));
      arrow.setBackgroundResource(android.R.drawable.list_selector_background);
      if(to<0||to>=4){arrow.setAlpha(.16f);arrow.setEnabled(false);continue;}
      arrow.setOnClickListener(v->{
       android.transition.TransitionManager.beginDelayedTransition(rows,new android.transition.ChangeBounds().setDuration(180));
       int tmp=ids[index];ids[index]=ids[to];ids[to]=tmp;
       draw();
      });
     }
    }
   }
  }
  new Editor().draw();
  ScrollView container=new ScrollView(this);container.addView(rows);
  new AlertDialog.Builder(this).setTitle("长按菜单").setView(container)
   .setNeutralButton("恢复默认",(dialog,which)->saveActions(prefs,Geometry.menu(null)))
   .setNegativeButton("取消",null).setPositiveButton("保存",(dialog,which)->saveActions(prefs,ids)).show();
 }
 void tuning(){
  int[] values=Sens.read(this);
  LinearLayout card=box(root,true,15,19,CARD),head=box(card,false,0,0,0);
  expand(text(head,"滑动灵敏度",19,WHITE,true,0));
  TextView reset=text(head,"恢复默认",14,MINT,true,0);
  reset.setGravity(17);reset.setHeight(dp(42));
  reset.setOnClickListener(v->{
   root.removeCallbacks(save);
   int[] defaults=Geometry.defaults();
   for(int i=0;i<bars.length;i++)bars[i].setProgress(defaults[i]);
   save.run();
  });
  text(card,"按手指移动方向调节。快划也会影响松手后的滑行距离。",13,GRAY,false,2);
  for(int i=0;i<4;i++){
   int color=i<2?MINT:0xff99c5ff;
   String label=(i<2?"向左":"向右")+(i%2==0?"慢划":"快划");
   LinearLayout row=box(card,false,i%2==0?12:0,0,0);
   text(row,label,14,WHITE,false,0);
   SeekBar b=bars[i]=new SeekBar(this);
   b.setMin(50);b.setMax(150);b.setProgress(values[i]);b.setContentDescription(label);
   b.setThumbTintList(ColorStateList.valueOf(color));b.setProgressTintList(ColorStateList.valueOf(color));
   b.setProgressBackgroundTintList(ColorStateList.valueOf(0xff405364));b.setSplitTrack(false);
   row.addView(b,new LinearLayout.LayoutParams(0,dp(46),1));
   TextView value=text(row,values[i]+"%",14,color,true,0);value.setWidth(dp(48));value.setGravity(Gravity.END);
   b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
    public void onProgressChanged(SeekBar bar,int n,boolean user){
     value.setText(n+"%");if(user){root.removeCallbacks(save);root.postDelayed(save,120);}
    }
    public void onStartTrackingTouch(SeekBar b){}
    public void onStopTrackingTouch(SeekBar b){root.removeCallbacks(save);save.run();}
   });
  }
 }
 protected void onCreate(Bundle state){
  super.onCreate(state);density=getResources().getDisplayMetrics().density;dm=getSystemService(DisplayManager.class);
  supported=RateService.capable(this);
  ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(0xff0e1823);scroll.setFillViewport(true);
  scroll.setOnApplyWindowInsetsListener((v,i)->{Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(a.left,a.top,a.right,a.bottom);return i;});
  root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(20),dp(12),dp(20),dp(24));scroll.addView(root);
  LinearLayout head=box(root,false,0,0,0);
  ImageView logo=new ImageView(this);logo.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));head.addView(logo,dp(38),dp(38));
  expand(text(head,"  叠影多任务",24,WHITE,true,0));text(head,"v3.8.5",13,GRAY,true,0);
  LinearLayout hero=box(root,false,20,22,0);
  GradientDrawable sky=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff184d51,0xff203b50,0xff233049});sky.setCornerRadius(dp(28));hero.setBackground(sky);
  LinearLayout nums=box(hero,true,0,0,0);expand(nums);
  text(nums,"当前屏幕刷新率",14,0xffb9d8d5,false,0);
  LinearLayout digits=box(nums,false,5,0,0);digits.setGravity(Gravity.BOTTOM);rate=text(digits,"—",52,WHITE,true,0);rate.setLetterSpacing(-.045f);
  TextView unit=text(digits," Hz",21,MINT,true,0);unit.setPadding(0,0,0,dp(6));
  owner=text(nums,"系统调度",13,MINT,true,7);
  hero.addView(new View(this){
   final Paint p=new Paint(3);
   protected void onDraw(Canvas c){
    int[] colors={0x664dbfb9,0xbb69cfc5,0xffbbf4e4};
    for(int j=0;j<3;j++){
     float x=dp(3+22*j),y=dp(17-7*j);
     p.setStyle(Paint.Style.FILL);p.setColor(colors[j]);c.drawRoundRect(x,y,x+dp(60),getHeight()-y,dp(13),dp(13),p);
    }
    p.setColor(0xff539891);p.setStrokeWidth(dp(3));p.setStrokeCap(Paint.Cap.ROUND);
    c.drawLine(dp(59),dp(20),dp(78),dp(20),p);
    c.drawLine(dp(59),dp(29),dp(92),dp(29),p);
   }
  },new LinearLayout.LayoutParams(dp(110),dp(117)));
  LinearLayout more=box(root,true,15,18,CARD);
  LinearLayout bottom=box(more,false,0,0,0);
  expand(text(bottom,"原生堆叠多任务",17,WHITE,true,0));text(bottom,"使用说明  ›",14,MINT,true,0);
  text(more,"上滑停顿呼出，横滑浏览，上滑移除单张卡片。下拉松手后卡片回弹并锁定，再次下拉解锁。白锁表示普通锁定，金锁表示 AI 保活。长按可切换 AI 保活、分屏、开小窗或查看应用管理，底部 × 为系统全部清除。",13,GRAY,false,8);
  more.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("原生堆叠多任务").setMessage("在 LSPosed 启用叠影多任务，作用域勾选系统桌面 com.motorola.launcher3 和系统界面 com.android.systemui。使用竖屏、横向单排布局。应用底部上滑停留，拖至左上角松手分屏，右上角松手挂起迷你小窗。极短横滑松手回弹。\n\n桌面双指捏合进入编辑，向外展开退出。长按文件夹直接移动，松手后拖右下角白色弧线，在单格、横条、竖条和大文件夹之间切换。向对角拖动或拉宽长文件夹的短边，切换为联想原生 8 + 4 大文件夹，桌面可能自动调整相邻图标。大文件夹向内收为单格。长文件夹显示两个直达图标和四个小图标，点击小图标区打开文件夹。扩展区不占用系统格位。\n\n更新或卸载模块前，请先关闭高刷开关。").setPositiveButton("知道了",null).show());
  appearance(more);
  tuning();
  LinearLayout sim=box(root,true,15,19,CARD);
  text(sim,"仿 iOS 堆叠信号",19,WHITE,true,0);
  LinearLayout modes=box(sim,false,14,4,0xff0f1b28);
  String[] labels={"关闭","自动","始终堆叠"};
  for(int i=0;i<3;i++){
   final int mode=i;
   TextView b=signals[i]=text(modes,labels[i],15,WHITE,true,0);
   b.setHeight(dp(44));b.setGravity(17);expand(b);
   b.setOnClickListener(v->sendBroadcast(new Intent(RateCore.AOD).setPackage("com.motorola.launcher3").putExtra("signal",mode)));
  }
  text(sim,"需勾选系统界面。自动模式在双卡均有服务时启用，始终堆叠在副卡无服务时保留暗点。",13,GRAY,false,9);
  LinearLayout aod=box(root,true,15,19,CARD);
  LinearLayout aodRow=box(aod,false,0,0,0);
  expand(text(aodRow,"全天候 AOD 壁纸",19,WHITE,true,0));
  aodSwitch=new Switch(this);aodSwitch.setContentDescription("全天候 AOD 壁纸");aodSwitch.setSwitchMinWidth(dp(54));
  aodSwitch.setThumbTintList(ColorStateList.valueOf(WHITE));
  aodSwitch.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{0xff19ae93,0xff526576}));
  aodRow.addView(aodSwitch);aodSwitch.setOnClickListener(v->sendAod(aodSwitch.isChecked()));
  aodRow.setOnClickListener(v->{if(aodSwitch.isEnabled())aodSwitch.performClick();});
  aodHint=text(aod,"",13,GRAY,false,8);
  LinearLayout control=box(root,true,15,19,CARD);
  LinearLayout row=box(control,false,0,0,0);
  expand(text(row,"全局 144 Hz",19,WHITE,true,0));
  toggle=new Switch(this);toggle.setContentDescription("全局 144 Hz");toggle.setSwitchMinWidth(dp(54));
  toggle.setThumbTintList(ColorStateList.valueOf(WHITE));
  toggle.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{0xff19ae93,0xff526576}));
  row.addView(toggle);toggle.setOnClickListener(v->{toggle.setChecked(RateService.alive);activate();});
  row.setOnClickListener(v->{if(toggle.isEnabled())toggle.performClick();});
  hint=text(control,"",14,GRAY,false,9);
  LinearLayout timing=box(root,true,15,19,CARD);
  LinearLayout title=box(timing,false,0,0,0);
  expand(text(title,"静置降刷",18,WHITE,true,0));summary=text(title,"",13,MINT,false,0);
  LinearLayout tabs=box(timing,false,16,4,0xff0f1b28);
  for(int i=0;i<3;i++){
   final int n=i;TextView t=choices[i]=text(tabs,names[i],15,WHITE,true,0);
   t.setHeight(dp(44));t.setGravity(17);expand(t);
   t.setOnClickListener(v->{getSharedPreferences("panel",0).edit().putInt("pace",n).apply();preset();});
  }
  LinearLayout graph=box(timing,false,18,0,0);graph.setGravity(Gravity.BOTTOM);
  for(int i=0;i<6;i++){
   LinearLayout col=box(graph,true,0,0,0);expand(col);col.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
   steps[i]=text(col,""+RateAgent.rates[i],14,WHITE,true,0);
   View bar=new View(this);bar.setBackground(shape(Color.rgb(100-i*4,219-i*13,193-i*6),6));
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(22),dp(9+RateAgent.rates[i]*.24f));lp.topMargin=dp(7);col.addView(bar,lp);
   times[i]=text(col,"",12,GRAY,false,6);
  }
  text(timing,"触屏时请求 144 Hz，松手后逐级降刷。检测到连续画面更新时保留 60 Hz。",13,GRAY,false,15);
  LinearLayout group=box(root,true,15,19,CARD);
  LinearLayout gHead=box(group,false,0,0,0);
  expand(text(gHead,"Y70 新一代交流群",17,WHITE,true,0));text(gHead,"长按复制群号",13,MINT,true,0);
  text(group,"问题与建议请在群内反馈 · 1137256377",14,GRAY,false,8);
  group.setOnLongClickListener(v->{
   try{
    ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
    cm.setPrimaryClip(ClipData.newPlainText("群号","1137256377"));
    Toast.makeText(this,"已复制群号 1137256377",Toast.LENGTH_SHORT).show();
   }catch(Exception e){Toast.makeText(this,"复制失败",Toast.LENGTH_SHORT).show();}
   return true;
  });
  LinearLayout dev=box(root,true,15,19,CARD);
  text(dev,"关于开发者",17,WHITE,true,0);
  profile(dev,"落樱","叠影多任务开发者","酷安","https://www.coolapk.com/u/30033086");
  LinearLayout thanks=box(root,true,15,19,CARD);
  text(thanks,"特别鸣谢与参考项目",17,WHITE,true,0);
  profile(thanks,"L3FeL","小窗与多任务参考","酷安","https://www.coolapk.com/u/3391677");
  profile(thanks,"PixelLauncherEnhanced","堆叠交互参考","GitHub","https://github.com/Mahmud0808/PixelLauncherEnhanced");
  profile(thanks,"miuix","界面设计参考","GitHub","https://github.com/compose-miuix-ui/miuix");
  info=text(root,"",13,GRAY,false,15);
  TextView settings=text(root,"打开系统显示设置  ›",14,MINT,true,8);
  settings.setMinHeight(dp(44));settings.setGravity(Gravity.CENTER_VERTICAL);
  settings.setOnClickListener(v->{try{startActivity(new Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS));}catch(Exception ignored){}});
  setContentView(scroll);preset();refresh();
 }
 void profile(LinearLayout parent,String name,String detail,String platform,String url){
  LinearLayout row=box(parent,false,12,12,0);
  row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x3385e8ce),shape(0xff101e2b,16),null));
  LinearLayout label=box(row,true,0,0,0);expand(label);
  label.setPadding(0,0,dp(6),0);
  TextView title=text(label,name,15,WHITE,true,0);
  title.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
  text(label,detail,12,GRAY,false,3);
  TextView link=text(row,platform+"  ↗",13,MINT,true,0);
  link.setBackground(shape(0xff204340,18));link.setPadding(dp(11),dp(7),dp(11),dp(7));
  row.setContentDescription(name+"，"+detail+"，打开"+platform);
  row.setFocusable(true);
  row.setOnClickListener(v->{
   try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)));}
   catch(Exception e){Toast.makeText(this,"未找到可打开链接的应用",Toast.LENGTH_SHORT).show();}
  });
 }
void preset(){
  int p=RateService.pace(this);
  for(int i=0;i<3;i++){
   choices[i].setBackground(shape(i==p?0xff285250:0,20));choices[i].setTextColor(i==p?MINT:GRAY);choices[i].setSelected(i==p);
  }
  for(int i=0;i<6;i++)times[i].setText(i==0?"触控":RateAgent.times[p][i]+" 秒");
  summary.setText(RateAgent.times[p][5]+" 秒后最低 24 Hz");
 }
 boolean wallpaperEnabled(){
  return android.provider.Settings.Secure.getInt(getContentResolver(),RateCore.K_AOD_WALLPAPER,1)!=0;
 }
 void sendAod(boolean on){
  aodSwitch.setEnabled(false);
  try{sendBroadcast(new Intent(RateCore.AOD).setPackage("com.motorola.launcher3")
    .putExtra("on",on).putExtra("wallpaper",on));}catch(Exception ignored){}
  root.postDelayed(()->{
   boolean now=android.provider.Settings.Secure.getInt(getContentResolver(),RateCore.K_AOD,0)!=0;
   if(now!=on||wallpaperEnabled()!=on)Toast.makeText(this,"设置未完全生效，请检查叠影的系统桌面作用域",Toast.LENGTH_SHORT).show();
   aodSwitch.setEnabled(true);
   refresh();
  },600);
 }
 void activate(){
  String state=RateCore.state(this);
  if(RateService.alive||state!=null&&!"off".equals(state)){
   startService(new Intent(this,RateService.class).setAction(RateService.STOP));
   refresh();return;
  }
  new AlertDialog.Builder(this).setTitle("启用全局动态高刷？").setMessage("在 LSPosed 中启用叠影多任务后，由桌面模块接管刷新率上下限。触控通过桌面进程内的监视通道识别，只记录触摸时间；动画检测会只读屏幕帧提交时间戳，不读取画面，未授权时按触控计时。\n\n锁屏、省电或温度偏高时暂停，关闭开关后恢复原设置。").setNegativeButton("取消",null).setPositiveButton("启用",(a,b)->{
   try{
    startForegroundService(new Intent(this,RateService.class));
    if(checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},144);
   }catch(Exception e){RateService.message="启动失败，请允许前台服务";}
  }).show();
 }
 void refresh(){
  Display screen=dm.getDisplay(0);
  int hz=screen==null?0:Math.round(screen.getMode().getRefreshRate());
  boolean on=RateService.alive;int n=RateService.target;
  update(rate,hz>0?""+hz:"—");
  String state=RateCore.state(this);
  boolean pending=state!=null&&!"off".equals(state);
  update(owner,!on?(pending?"等待恢复":"系统调度"):RateService.stopping?"正在恢复":n<0?"正在连接模块":n==0?"已暂停 · 系统调度":"目标 "+n+" Hz");
  toggle.setChecked(on||pending);toggle.setEnabled((supported||on||pending)&&!RateService.stopping);
  int mode=android.provider.Settings.Secure.getInt(getContentResolver(),SignalStack.KEY,0);
  if(mode!=lastSignal){
   lastSignal=mode;
   for(int i=0;i<3;i++){
    signals[i].setBackground(i==mode?shape(0xff28605d,12):null);
    signals[i].setTextColor(i==mode?WHITE:GRAY);signals[i].setSelected(i==mode);
   }
  }
  boolean aodOn=android.provider.Settings.Secure.getInt(getContentResolver(),RateCore.K_AOD,0)!=0;
  boolean wallpaper=wallpaperEnabled();
  if(aodSwitch.isEnabled())aodSwitch.setChecked(aodOn&&wallpaper);
  update(aodHint,aodOn&&!wallpaper?"系统息屏显示已开启。打开此开关可同时显示暗化壁纸。":"息屏时持续显示暗化壁纸、时钟和电量。关闭后将同时关闭全天候息屏显示。常亮壁纸会增加耗电。");
  String msg=RateService.message;
  if(!supported)msg="此设备未开放所需显示档位";
  int tint=msg.isEmpty()?GRAY:0xffffc28d;if(hint.getCurrentTextColor()!=tint)hint.setTextColor(tint);
  update(hint,!msg.isEmpty()?msg:on?RateService.detector+" · 锁屏、省电或温度偏高时暂停。":"开启后触屏优先 144 Hz，关闭后恢复原设置。");
  for(int i=0;i<6;i++){int color=RateAgent.rates[i]==hz?MINT:WHITE;if(steps[i].getCurrentTextColor()!=color)steps[i].setTextColor(color);}
  String meta=Build.MODEL+"   ·   "+(screen==null?"":screen.getMode().getPhysicalWidth()+" × "+screen.getMode().getPhysicalHeight());
  update(info,supported?meta:meta+"\n此设备不支持所需显示档位");
 }
 final Runnable poll=new Runnable(){public void run(){refresh();root.postDelayed(this,700);}};
 public void onDisplayChanged(int id){if(id==0)refresh();}
 public void onDisplayAdded(int id){}
 public void onDisplayRemoved(int id){}
 protected void onResume(){super.onResume();dm.registerDisplayListener(this,null);root.post(poll);}
 protected void onPause(){root.removeCallbacks(poll);dm.unregisterDisplayListener(this);super.onPause();}
}

