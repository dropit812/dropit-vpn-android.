package su.dropit.vpn;
import android.app.*;import android.os.*;import android.content.*;import android.graphics.*;import android.graphics.Typeface;import android.graphics.drawable.GradientDrawable;import android.net.Uri;import android.net.VpnService;import android.view.*;import android.widget.*;import com.wireguard.android.backend.Tunnel;import org.json.JSONObject;
public final class MainActivity extends Activity {
 private static final int BG=0xfff7fafb, WHITE=0xffffffff, INK=0xff101c24, MUTED=0xff52666c, TEAL=0xff007f70, LINE=0xffe4eaec;
 private VpnApp app; private LinearLayout body; private TextView status,elapsed,actionText,rxText,txText; private boolean statsPending=false; private long lastRx=-1,lastTx=-1,lastSample=0; private String serverFilter="all";
    private boolean pingPending=false; private int selectedPlan=12; private int powerMode=-1; private PowerView power; private String page="home"; private boolean en; private final Handler h=new Handler(Looper.getMainLooper());


 private boolean foreground=false;
 private boolean recovering=false;
 private volatile boolean cancelRecovery=false;
 private int recoveryFailures=0;
 private int recoveryAttempts=0;
 private long recoveryAt=0;
 private String recoveryOrigin="";

 void resetRecovery(){
    recoveryFailures=0;
    recoveryAttempts=0;
    recoveryAt=0;
    recoveryOrigin="";
 }

 void maybeRecover(){
    if(!foreground||switching||recovering||app.busy||
       recoveryFailures<2||recoveryAttempts>=3||
       recoveryAt==0||!hasSession())
        return;

    if(!page.equals("home"))return;

    if(SystemClock.elapsedRealtime()<recoveryAt)
        return;

    if(!AutoReconnect.networkAvailable(app))
        return;

    if(VpnService.prepare(this)!=null){
        resetRecovery();
        return;
    }

    if(app.state!=Tunnel.State.UP){
        resetRecovery();
        return;
    }

    final int attempt=++recoveryAttempts;
    final String selected=selectedRegion();

    if(recoveryOrigin.isEmpty())
        recoveryOrigin=app.activeRegion;

    final String target=AutoReconnect.target(
        selected,recoveryOrigin,attempt);

    recovering=true;
    cancelRecovery=false;
    app.busy=true;

    app.worker.execute(()->{
        boolean prepared=false;
        boolean authFailed=false;

        try{
            if(!cancelRecovery){
                Pairing.fetch(app,target);
                prepared=true;
            }

            if(prepared&&!cancelRecovery)
                app.connect(target);

        }catch(Pairing.ApiError e){
            if(e.status==401){
                app.vault.remove("session");
                app.account=null;
                authFailed=true;
            }
        }catch(Exception|LinkageError ignored){
        }finally{
            app.vault.remove("de");
            app.vault.remove("nl");
            try{app.refresh();}catch(Exception ignored){}
        }

        final boolean stopAuth=authFailed;

        runOnUiThread(()->{
            recovering=false;
            app.busy=false;

            if(cancelRecovery){
                resetRecovery();
                app.busy=true;

                app.worker.execute(()->{
                    try{app.disconnect();}
                    catch(Exception ignored){}
                    finally{app.busy=false;}

                    runOnUiThread(()->{
                        if(!isDestroyed())update();
                    });
                });

                return;
            }

            if(stopAuth||app.state!=Tunnel.State.UP){
                resetRecovery();
            }else{
                recoveryAt=SystemClock.elapsedRealtime()
                    +AutoReconnect.delay(recoveryAttempts);
            }

            lastCheck=0;
            connectionHealth=0;

            if(!isDestroyed())
                update();
        });
    });
 }

 private boolean checkPending=false;
 private int connectionHealth=0;
 private long lastCheck=0;
 private long checkedSession=0;

 void checkConnection(){if(!foreground)return;
    if(app.state!=Tunnel.State.UP){
        connectionHealth=0;
        lastCheck=0;
        checkedSession=0;
        return;
    }

    long session=app.connectedSince;

    if(checkedSession!=session){
        checkedSession=session;
        connectionHealth=0;
        lastCheck=0;
    }

    long now=SystemClock.elapsedRealtime();

    if(checkPending||app.busy||
       (lastCheck>0&&now-lastCheck<15000))
        return;

    checkPending=true;
    lastCheck=now;

    app.worker.execute(()->{
        boolean ok=false;

        try{
            ok=ConnectionCheck.verify(app);
        }catch(Exception ignored){}

        final boolean verified=ok;

        runOnUiThread(()->{
            checkPending=false;

            if(isDestroyed())return;

            if(app.state==Tunnel.State.UP&&
               app.connectedSince==session){
                connectionHealth=verified?1:2;

                if(verified){
                    resetRecovery();
                }else{
                    recoveryFailures++;

                    if(recoveryFailures>=2&&recoveryAt==0)
                        recoveryAt=SystemClock.elapsedRealtime()
                            +AutoReconnect.delay(recoveryAttempts);
                }
            }

            update();
        });
    });
 }

 private final Runnable tick=new Runnable(){public void run(){update();h.postDelayed(this,700);}};
 String tr(String ru,String eng){return en?eng:ru;}
 @Override public void onCreate(Bundle b){super.onCreate(b);app=(VpnApp)getApplication();en=getPreferences(0).getBoolean("english",!java.util.Locale.getDefault().getLanguage().equals("ru"));if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) {
getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);
}show(!hasSession()&&!getPreferences(0).getBoolean("welcomed",false)?"welcome":"home");if(hasSession())task(()->Pairing.refresh(app),false);}
 @Override protected void onStart(){super.onStart();foreground=true;h.post(tick);}@Override protected void onStop(){foreground=false;h.removeCallbacks(tick);super.onStop();}
 boolean hasSession(){return getSharedPreferences("vault",0).contains("session");} int dp(float d){return (int)(d*getResources().getDisplayMetrics().density+.5f);}
 GradientDrawable shape(int color,int r,int border){GradientDrawable x=new GradientDrawable();x.setColor(color);x.setCornerRadius(dp(r));if(border!=0)x.setStroke(dp(1),border);return x;}
 LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
 TextView text(String s,int z,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(z);t.setTextColor(color);t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));t.setIncludeFontPadding(false);return t;}
 void add(LinearLayout l,View v,int gap){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(gap);l.addView(v,p);}
 Button button(String s,boolean primary,Runnable action){Button b=new Button(this);b.setAllCaps(false);b.setStateListAnimator(null);b.setElevation(0);b.setText(s);b.setTextSize(14);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setMinHeight(dp(48));b.setTextColor(primary?WHITE:TEAL);GradientDrawable bg=primary?new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff00c895,0xff008d84}):shape(WHITE,18,LINE);bg.setCornerRadius(dp(15));b.setBackground(bg);b.setOnClickListener(v->action.run());return b;}
 LinearLayout card(String title,String sub){LinearLayout c=col();c.setPadding(dp(18),dp(17),dp(18),dp(17));c.setBackground(shape(WHITE,24,LINE));add(c,text(title,18,INK,true),0);if(!sub.isEmpty())add(c,text(sub,14,MUTED,false),8);return c;}
 void show(String name){
  boolean animatePage=!name.equals(page);page=name;rxText=null;txText=null;status=null;power=null;elapsed=null;actionText=null;powerMode=-1;
  LinearLayout root=col();root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xfff9fdfd,0xfff2f7f8}));
  if(Build.VERSION.SDK_INT>=30)root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(a.left,a.top,a.right,a.bottom);return i;});
  LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(18),dp(2),dp(18),dp(2));
  Icon menu=new Icon(name.equals("home")?"menu":"back",INK);menu.setContentDescription(tr("Меню","Menu"));menu.setOnClickListener(v->show(name.equals("home")?"account":"home"));header.addView(menu,new LinearLayout.LayoutParams(dp(42),dp(48)));
  LinearLayout brand=new LinearLayout(this);brand.setGravity(Gravity.CENTER);ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.brand_icon);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);brand.addView(logo,new LinearLayout.LayoutParams(dp(30),dp(30)));TextView title=text("DROPIT ",19,INK,true);brand.addView(title);brand.addView(text("VPN",19,TEAL,true));if(name.equals("home")){header.addView(brand,new LinearLayout.LayoutParams(0,dp(48),1));}else{TextView heading=text(pageTitle(name),18,INK,true);heading.setGravity(Gravity.CENTER);header.addView(heading,new LinearLayout.LayoutParams(0,dp(48),1));}
  Button lang=button(en?"EN":"RU",false,()->language(!en));lang.setMinHeight(0);lang.setPadding(0,0,0,0);lang.setContentDescription(tr("Переключить язык","Switch language"));header.addView(lang,new LinearLayout.LayoutParams(dp(44),dp(36)));if(!name.equals("welcome"))root.addView(header);
  ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setVerticalScrollBarEnabled(false);body=col();body.setPadding(dp(18),0,dp(18),dp(16));sc.addView(body);root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout nav=new LinearLayout(this);nav.setGravity(Gravity.CENTER);nav.setBackgroundColor(WHITE);nav.setPadding(dp(12),dp(7),dp(12),dp(6));
  String[] labels={"VPN",tr("Серверы","Servers"),tr("Профиль","Profile")};String[] pages={"home","servers","account"};String[] icons={"shield","layers","user"};
  for(int i=0;i<3;i++){final String dest=pages[i];boolean chosen=name.equals(dest)||(i==2&&(name.equals("help")||name.equals("plans")||name.equals("activation")));LinearLayout tab=col();tab.setGravity(Gravity.CENTER);int color=chosen?TEAL:INK;Icon icon=new Icon(icons[i],color);tab.addView(icon,new LinearLayout.LayoutParams(dp(24),dp(24)));TextView label=text(labels[i],11,color,chosen);label.setGravity(Gravity.CENTER);tab.addView(label,new LinearLayout.LayoutParams(-1,-2));tab.setContentDescription(labels[i]);tab.setOnClickListener(v->show(dest));nav.addView(tab,new LinearLayout.LayoutParams(0,dp(52),1));}
  if(name.equals("home")||name.equals("servers")||name.equals("account"))root.addView(nav);setContentView(root);root.requestApplyInsets();
  switch(name){case "servers":servers();break;case "account":account();break;case "help":help();break;case "plans":plans();break;case "settings":settings();break;case "activation":activation();break;case "welcome":welcome();break;default:home();}if(animatePage){body.setAlpha(0f);body.animate().alpha(1f).setDuration(180).start();}update();
 }
 class Icon extends View {
  final String kind;final int color;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  Icon(String k,int c){super(MainActivity.this);kind=k;color=c;}
  @Override protected void onDraw(Canvas c){super.onDraw(c);c.save();float scale=Math.min(getWidth(),getHeight())/32f;c.translate((getWidth()-32*scale)/2,(getHeight()-32*scale)/2);c.scale(scale,scale);p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.9f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);Path q=new Path();
   switch(kind){case "back":c.drawLine(20,7,10,16,p);c.drawLine(10,16,20,25,p);break; case "down":c.drawLine(16,6,16,25,p);c.drawLine(9,18,16,25,p);c.drawLine(23,18,16,25,p);break; case "up":c.drawLine(16,6,16,25,p);c.drawLine(9,13,16,6,p);c.drawLine(23,13,16,6,p);break; case "crown":q.moveTo(5,9);q.lineTo(11,14);q.lineTo(16,5);q.lineTo(21,14);q.lineTo(27,9);q.lineTo(24,24);q.lineTo(8,24);q.close();c.drawPath(q,p);break; case "menu":c.drawLine(8,10,24,10,p);c.drawLine(8,16,24,16,p);c.drawLine(8,22,24,22,p);break;
   case "shield":q.moveTo(16,4);q.lineTo(26,8);q.lineTo(25,18);q.quadTo(23,25,16,28);q.quadTo(9,25,7,18);q.lineTo(6,8);q.close();c.drawPath(q,p);c.drawLine(12,16,15,19,p);c.drawLine(15,19,21,12,p);break;
   case "layers":for(int y=0;y<3;y++){q.reset();q.moveTo(5,10+y*6);q.lineTo(16,4+y*6);q.lineTo(27,10+y*6);q.lineTo(16,16+y*6);q.close();c.drawPath(q,p);}break;
   case "user":c.drawCircle(16,10,5,p);c.drawRoundRect(7,18,25,28,5,5,p);break;
   case "settings":c.drawCircle(16,16,5,p);c.drawCircle(16,16,10,p);for(int k=0;k<8;k++){double a=k*Math.PI/4;c.drawLine(16+10*(float)Math.cos(a),16+10*(float)Math.sin(a),16+13*(float)Math.cos(a),16+13*(float)Math.sin(a),p);}break; case "info":c.drawCircle(16,16,11,p);c.drawLine(16,14,16,22,p);c.drawCircle(16,10,0.8f,p);break; case "key":c.drawCircle(11,11,6,p);c.drawLine(15,15,25,25,p);c.drawLine(21,21,25,17,p);break;
   case "help":c.drawArc(6,5,26,25,180,180,false,p);c.drawRoundRect(5,15,10,24,2,2,p);c.drawRoundRect(22,15,27,24,2,2,p);c.drawLine(24,24,17,28,p);break;
   case "arrow":c.drawLine(12,8,20,16,p);c.drawLine(20,16,12,24,p);break;
   case "clock":c.drawCircle(16,16,11,p);c.drawLine(16,16,16,9,p);c.drawLine(16,16,21,19,p);break;
   default:c.drawRoundRect(6,7,26,25,4,4,p);c.drawLine(6,13,26,13,p);break;
   }c.restore();
  }
 }
 class PowerView extends View {
  final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);boolean up=false;
  PowerView(){super(MainActivity.this);setClickable(true);setFocusable(true);}
  @Override public CharSequence getAccessibilityClassName(){return Button.class.getName();}
  @Override public boolean performClick(){return super.performClick();}
  @Override protected void onDraw(Canvas c){super.onDraw(c);float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(x,y);p.setStyle(Paint.Style.FILL);p.setShader(new RadialGradient(x,y,r,new int[]{0x006ce6ce,0x3371e8d0,0x00b2eee4},null,Shader.TileMode.CLAMP));c.drawCircle(x,y,r,p);p.setShader(null);p.setColor(0x70c5f3e8);c.drawCircle(x,y,r*.84f,p);p.setColor(0xffe5fbf5);c.drawCircle(x,y,r*.75f,p);p.setShader(new LinearGradient(x-r,y-r,x+r,y+r,up?0xff00d7a0:0xff23c9aa,up?0xff008e83:0xff07988d,Shader.TileMode.CLAMP));c.drawCircle(x,y,r*.69f,p);p.setShader(null);p.setColor(WHITE);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(r*.045f);p.setStrokeCap(Paint.Cap.ROUND);float a=r*.26f;c.drawArc(x-a,y-a,x+a,y+a,-48,276,false,p);c.drawLine(x,y-r*.36f,x,y-r*.08f,p);p.setStyle(Paint.Style.FILL);}
 }
 LinearLayout rowCard(String icon,String title,String sub,Runnable action){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(9),dp(12),dp(9));row.setMinimumHeight(dp(58));row.setBackground(shape(WHITE,14,LINE));Icon v=new Icon(icon,TEAL);v.setBackground(shape(0xffe0f7f0,10,0));row.addView(v,new LinearLayout.LayoutParams(dp(32),dp(32)));LinearLayout labels=col();labels.setPadding(dp(10),0,dp(4),0);add(labels,text(title,14,INK,true),0);if(!sub.isEmpty())add(labels,text(sub,12,MUTED,false),3);row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));row.addView(new Icon("arrow",INK),new LinearLayout.LayoutParams(dp(24),dp(24)));row.setOnClickListener(x->action.run());return row;}
 void heading(String icon,String title,String sub){LinearLayout h=col();h.setGravity(Gravity.CENTER);Icon i=new Icon(icon,TEAL);i.setBackground(shape(0xffd8f6ee,22,0));h.addView(i,new LinearLayout.LayoutParams(dp(60),dp(60)));TextView a=text(title,22,INK,true);a.setGravity(Gravity.CENTER);add(h,a,12);TextView b=text(sub,14,MUTED,false);b.setGravity(Gravity.CENTER);add(h,b,7);add(body,h,18);}

 String selectedRegion(){
    String r=getPreferences(0).getString("region","de");
    return "auto".equals(r)?"auto":("nl".equals(r)?"nl":"de");
 }

 String regionName(String r){
    if("auto".equals(r))
        return "Smart Connect";
    return "nl".equals(r)?
        tr("Нидерланды","Netherlands"):
        tr("Германия","Germany");
 }

 String displayedRegion(){
    if(app.state==Tunnel.State.UP &&
       ("de".equals(app.activeRegion)||
        "nl".equals(app.activeRegion)))
        return app.activeRegion;
    return selectedRegion();
 }


 private volatile boolean switching=false;

 void selectRegion(String region){
    if(app.busy)return;

    if(!"auto".equals(region)&&
       !"de".equals(region)&&
       !"nl".equals(region))
        return;

    resetRecovery();

    if(app.state!=Tunnel.State.UP){
        getPreferences(0).edit()
            .putString("region",region).apply();

        show("home");
        return;
    }

    switching=true;

    task(()->{
        try{
            FastSwitch.change(app,region);

            getPreferences(0).edit()
                .putString("region",region).apply();

        }finally{
            switching=false;
        }
    },true);

    show("home");
 }

 void home(){
  FrameLayout orbit=new FrameLayout(this);ImageView map=new ImageView(this);map.setImageResource(R.drawable.world_dots);map.setScaleType(ImageView.ScaleType.FIT_CENTER);orbit.addView(map,new FrameLayout.LayoutParams(-1,-1));power=new PowerView();power.setContentDescription(tr("Подключить или отключить VPN","Connect or disconnect VPN"));power.setOnClickListener(v->toggle());orbit.addView(power,new FrameLayout.LayoutParams(dp(166),dp(166),Gravity.CENTER));body.addView(orbit,new LinearLayout.LayoutParams(-1,dp(218)));
  status=text("",20,INK,true);status.setGravity(Gravity.CENTER);add(body,status,0);actionText=text("",12,MUTED,false);actionText.setGravity(Gravity.CENTER);add(body,actionText,5);elapsed=text("",12,TEAL,true);elapsed.setGravity(Gravity.CENTER);add(body,elapsed,5);
  add(body,rowCard("layers",regionName(displayedRegion()),"WireGuard",()->show("servers")),18);
  LinearLayout stats=new LinearLayout(this);stats.addView(speedCard(false),new LinearLayout.LayoutParams(0,dp(68),1));LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,dp(68),1);right.leftMargin=dp(8);stats.addView(speedCard(true),right);add(body,stats,8);
  if(!hasSession())add(body,button(tr("Войти","Log in"),true,()->show("activation")),16);
 }
 LinearLayout speedCard(boolean upload){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(9),dp(6),dp(8),dp(6));row.setBackground(shape(WHITE,14,LINE));Icon icon=new Icon(upload?"up":"down",TEAL);icon.setBackground(shape(0xffe0f7f0,18,0));row.addView(icon,new LinearLayout.LayoutParams(dp(33),dp(33)));LinearLayout labels=col();labels.setPadding(dp(7),0,0,0);TextView value=text("—",14,INK,true);if(upload)txText=value;else rxText=value;add(labels,value,0);add(labels,text(upload?tr("Отправка","Upload"):tr("Загрузка","Download"),11,MUTED,false),2);row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));return row;}
 String pageTitle(String n){switch(n){case "servers":return tr("Выбор сервера","Select Server");case "account":return tr("Профиль","Profile");case "plans":return tr("Премиум","Go Premium");case "help":return tr("Поддержка","Support");case "activation":return tr("Код активации","Activation Code");case "settings":return tr("Настройки","App Settings");default:return "DROPIT VPN";}}
 void sampleSpeed(){if(rxText==null||txText==null)return;if(app.state!=Tunnel.State.UP){lastRx=lastTx=-1;lastSample=0;rxText.setText("—");txText.setText("—");return;}if(statsPending||app.busy)return;statsPending=true;app.worker.execute(()->{try{com.wireguard.android.backend.Statistics st=app.backend().getStatistics(app.tunnel);long rx=st.totalRx(),tx=st.totalTx(),now=SystemClock.elapsedRealtime();runOnUiThread(()->{statsPending=false;if(rxText==null||txText==null||app.state!=Tunnel.State.UP)return;if(lastSample>0&&now>lastSample&&rx>=lastRx&&tx>=lastTx){double dt=now-lastSample;rxText.setText(String.format(java.util.Locale.ROOT,"%.2f Mbps",(rx-lastRx)*.008/dt));txText.setText(String.format(java.util.Locale.ROOT,"%.2f Mbps",(tx-lastTx)*.008/dt));}lastRx=rx;lastTx=tx;lastSample=now;});}catch(Exception|LinkageError e){runOnUiThread(()->{statsPending=false;lastSample=0;if(rxText!=null)rxText.setText("—");if(txText!=null)txText.setText("—");});}});}
 String subscriptionLabel(){JSONObject a=app.account;JSONObject sub=a==null?null:a.optJSONObject("subscription");if(sub==null)return tr("Не проверена","Not verified");return "ACTIVE".equals(sub.optString("status"))&&sub.optLong("expires_at")>System.currentTimeMillis()/1000?tr("Активна","Active"):tr("Не активна","Inactive");}
 void plans(){heading("crown",tr("Откройте полный доступ","Unlock full access"),subscriptionLabel());add(body,rowCard("clock",tr("72 часа пробного доступа","72-hour trial"),tr("Доступность уточняется в боте","Check eligibility in the bot"),()->open("https://t.me/dropit_vpn_bot")),18);for(int months:new int[]{12,3,1}){String title=months+" "+tr(months==1?"месяц":"мес.",months==1?"Month":"Months");LinearLayout row=rowCard("card",title,tr("Цена и доступность в Telegram","Price and availability in Telegram"),()->{selectedPlan=months;show("plans");});if(selectedPlan==months)row.setBackground(shape(0xffe5f8f2,17,TEAL));add(body,row,8);}add(body,button(tr("Проверить пробный доступ","Check 72-hour Trial"),true,()->open("https://t.me/dropit_vpn_bot")),18);add(body,text(tr("Оплата и активация в приложении пока недоступны.","In-app billing and trial activation are not available yet."),12,MUTED,false),10);}
 void welcome(){
  body.setGravity(Gravity.CENTER_HORIZONTAL);body.setPadding(dp(24),dp(14),dp(24),dp(20));body.setBackground(new GradientDrawable(GradientDrawable.Orientation.TR_BL,new int[]{0xffd9faf3,0xfff9fcfd,0xfff9fcfd}));ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.brand_logo);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);body.addView(logo,new LinearLayout.LayoutParams(-1,dp(112)));ImageView globe=new ImageView(this);globe.setImageResource(R.drawable.welcome_globe);globe.setScaleType(ImageView.ScaleType.FIT_CENTER);body.addView(globe,new LinearLayout.LayoutParams(-1,dp(230)));TextView title=text(tr("Безопасный интернет\nбез границ","Secure internet\nwithout limits"),23,INK,true);title.setGravity(Gravity.CENTER);add(body,title,8);TextView sub=text(tr("Защищайте соединение и сохраняйте приватность в сети.","Protect your connection and stay private online."),14,MUTED,false);sub.setGravity(Gravity.CENTER);add(body,sub,9);add(body,button(tr("Начать","Get Started"),true,()->{getPreferences(0).edit().putBoolean("welcomed",true).apply();show("activation");}),25);add(body,button(tr("Войти","Log In"),false,()->show("activation")),8);TextView locale=text(en?"Русский":"English",13,TEAL,true);locale.setGravity(Gravity.CENTER);locale.setMinHeight(dp(48));locale.setOnClickListener(v->language(!en));add(body,locale,4);
 }
 void activation(){heading("key",tr("Введите код входа","Enter sign-in code"),tr("Получите /app_login в Telegram. Код действует 5 минут.","Get /app_login in Telegram. The code expires in 5 minutes."));add(body,button(tr("Открыть Telegram-бот","Open Telegram bot"),false,()->open("https://t.me/dropit_vpn_bot")),24);EditText input=new EditText(this);input.setSingleLine(true);input.setHint(tr("Код из Telegram","Telegram code"));input.setInputType(129);input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(256)});input.setPadding(dp(14),dp(10),dp(14),dp(10));input.setBackground(shape(WHITE,14,LINE));add(body,input,14);add(body,button(tr("Активировать","Activate"),true,()->{if(app.busy||app.state==Tunnel.State.UP){toast(tr("Сначала отключите VPN","Disconnect VPN first"));return;}String code=input.getText().toString().trim();if(code.isEmpty()){toast(tr("Введите код","Enter code"));return;}input.setText("");task(()->{Pairing.login(app,code);runOnUiThread(()->{page="home";getPreferences(0).edit().putBoolean("welcomed",true).apply();});},true);}),12);}

 void refreshPing(){
        if(pingPending||app.busy)return;
        if(app.state==Tunnel.State.UP){
            toast(tr("Отключите VPN для прямого измерения",
                     "Disconnect VPN for direct measurement"));
            return;
        }
        pingPending=true;
        app.worker.execute(()->{
            try{LivePing.refresh();}
            finally{
                runOnUiThread(()->{
                    pingPending=false;
                    if(!isDestroyed()&&page.equals("servers"))
                        show("servers");
                });
            }
        });
    }

    void servers(){LinearLayout filters=new LinearLayout(this);String[] keys={"all","favorites","recent"};String[] labels={tr("Все","All"),tr("Избранное","Favorites"),tr("Недавние","Recent")};for(int i=0;i<3;i++){final String key=keys[i];Button b=button(labels[i],serverFilter.equals(key),()->{serverFilter=key;show("servers");});b.setTextSize(11);b.setMinHeight(0);filters.addView(b,new LinearLayout.LayoutParams(0,dp(38),1));}add(body,filters,8);if(!serverFilter.equals("all")){add(body,text(tr("Список пока недоступен","List not available yet"),14,MUTED,false),20);return;}add(body,button(
        pingPending?tr("Измерение…","Measuring…"):
        tr("Обновить задержку","Refresh latency"),
        false,()->refreshPing()),8);
    add(body,text(tr("Рекомендуемый","Recommended"),14,INK,true),20);add(body,rowCard("shield",
        "Smart Connect",
        selectedRegion().equals("auto")?
        tr("Выбран · Автоматически","Selected · Automatic"):
        tr("Автоматический выбор","Automatic selection"),
        ()->selectRegion("auto")),8);
    add(body,rowCard("shield",
        tr("Германия","Germany"),
        selectedRegion().equals("de")?
            tr("Выбран · WireGuard","Selected · WireGuard")+" · "+LivePing.label("de"):
            "WireGuard · "+LivePing.label("de"),
        ()->selectRegion("de")),8);
    add(body,rowCard("shield",
        tr("Нидерланды","Netherlands"),
        selectedRegion().equals("nl")?
            tr("Выбран · Закрытая бета","Selected · Private beta")+" · "+LivePing.label("nl"):
            tr("WireGuard · Закрытая бета","WireGuard · Private beta")+" · "+LivePing.label("nl"),
        ()->selectRegion("nl")),8);add(body,text(tr("Все протоколы","All protocols"),14,INK,true),20);add(body,card("Outline",tr("Ключ доступен через API. В этой версии нужен отдельный клиент Outline.","Key available via API. This version requires the separate Outline client.")),12);add(body,button(tr("Получить ключ Outline","Get Outline key"),false,()->task(()->{String k=Pairing.outline(app);runOnUiThread(()->{if(!isDestroyed())new AlertDialog.Builder(this).setTitle("Outline").setMessage(tr("Скопируйте ключ в официальный клиент Outline. Не передавайте его другим.","Copy the key into the official Outline client. Do not share it.")).setPositiveButton(tr("Копировать","Copy"),(d,w)->{android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);ClipData clip=ClipData.newPlainText("Outline",k);if(Build.VERSION.SDK_INT>=24){PersistableBundle extras=new PersistableBundle();extras.putBoolean("android.content.extra.IS_SENSITIVE",true);clip.getDescription().setExtras(extras);}cm.setPrimaryClip(clip);}).setNegativeButton(tr("Закрыть","Close"),null).show();});},false)),12);}
 void account(){heading("user",tr("Мой аккаунт","My Account"),subscriptionLabel());add(body,rowCard("card",tr("Подписка","Subscription"),tr("Управление тарифом","Manage your plan"),()->show("plans")),18);add(body,rowCard("key",tr("Код активации","Activation Code"),tr("Войти через Telegram","Sign in via Telegram"),()->show("activation")),6);add(body,rowCard("settings",tr("Настройки","App Settings"),tr("Язык и параметры","Language and preferences"),()->show("settings")),6);add(body,rowCard("shield",tr("Конфиденциальность","Privacy"),tr("Данные и разрешения","Data and permissions"),()->new AlertDialog.Builder(this).setTitle(tr("Конфиденциальность","Privacy")).setMessage(tr("Для VPN требуется системное разрешение. Токен хранится с шифрованием Android Keystore.","VPN requires system consent. The token is encrypted using Android Keystore.")).setPositiveButton("OK",null).show()),6);add(body,rowCard("help",tr("Поддержка","Support"),tr("Помощь и связь","Help and contact"),()->show("help")),6);add(body,rowCard("info",tr("О приложении","About"),"0.4.9 · BETA",()->new AlertDialog.Builder(this).setTitle("DROPIT VPN").setMessage("0.4.9 · BETA").setPositiveButton("OK",null).show()),6);}
 void settings(){heading("settings",tr("Настройки","App Settings"),tr("Язык приложения","App language"));add(body,button("Русский",!en,()->language(false)),12);add(body,button("English",en,()->language(true)),8);if(hasSession()){add(body,button(tr("Обновить подписку","Refresh subscription"),false,()->task(()->Pairing.refresh(app),true)),12);add(body,button(tr("Выйти из всех сессий","Sign out of all sessions"),false,()->new AlertDialog.Builder(this).setMessage(tr("Завершить все сессии приложения?","Revoke all app sessions?")).setPositiveButton(tr("Выйти","Sign out"),(d,w)->task(()->{app.disconnect();Pairing.logout(app);},true)).setNegativeButton(tr("Отмена","Cancel"),null).show()),8);}add(body,button(tr("Приветственный экран","Welcome screen"),false,()->show("welcome")),12);}
 void language(boolean v){en=v;getPreferences(0).edit().putBoolean("english",v).apply();show(page);}
 void help(){heading("help",tr("Чем можем помочь?","How can we help?"),tr("Ответы на вопросы и связь с нашей командой.","Get answers and contact our support team."));add(body,rowCard("card",tr("Центр помощи","Help Center"),tr("Инструкции и ответы","Guides and common questions"),()->open("https://t.me/dropitvpn")),24);add(body,rowCard("help",tr("Сообщить о проблеме","Report a Problem"),tr("Используйте /support в боте","Use /support in the bot"),()->open("https://t.me/dropit_vpn_bot")),7);add(body,rowCard("user",tr("Связаться с поддержкой","Contact Support"),"@dropit_vpn_bot",()->open("https://t.me/dropit_vpn_bot")),7);}
 void open(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){toast(tr("Ссылка недоступна","Cannot open link"));}}
 void login(){if(app.busy||app.state==Tunnel.State.UP){toast(tr("Сначала отключите VPN","Disconnect VPN first"));return;}EditText input=new EditText(this);input.setSingleLine(true);input.setHint(tr("Код из Telegram","Telegram code"));input.setInputType(129);input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(256)});new AlertDialog.Builder(this).setTitle(tr("Авторизация","Sign in")).setMessage(tr("Отправьте /app_login в боте и введите свежий код.","Send /app_login in the bot and enter the fresh code.")).setView(input).setNeutralButton(tr("Открыть бот","Open bot"),(d,w)->open("https://t.me/dropit_vpn_bot")).setNegativeButton(tr("Отмена","Cancel"),null).setPositiveButton(tr("Войти","Sign in"),(d,w)->{String code=input.getText().toString().trim();input.setText("");task(()->Pairing.login(app,code),true);}).show();}
 void update(){checkConnection();maybeRecover();if(status==null)return;boolean up=app.state==Tunnel.State.UP;status.setText(switching?
        tr("Переключение сервера","Switching server"):
        recovering?
        tr("Восстановление соединения","Reconnecting"):
        app.busy?tr("Выполняется…","Working…"):up?(connectionHealth==1?
       tr("Подключено","Connected"):
       connectionHealth==2?
       tr("Нет связи с DROPIT","DROPIT unreachable"):
       tr("Проверка соединения","Checking connection")):tr("Не подключено","Disconnected"));status.setTextColor(up?(connectionHealth==2?0xffd64b4b:connectionHealth==1?TEAL:0xffb7791f):INK);power.setEnabled(!app.busy||recovering);int mode=up?1:0;if(mode!=powerMode){powerMode=mode;power.up=up;power.invalidate();}long sec=up&&app.connectedSince>0?Math.max(0,(SystemClock.elapsedRealtime()-app.connectedSince)/1000):0;elapsed.setText(String.format(java.util.Locale.ROOT,"%02d:%02d:%02d",sec/3600,(sec/60)%60,sec%60));sampleSpeed();actionText.setText(up?(connectionHealth==1?
       tr("Связь через VPN подтверждена","VPN connectivity verified"):
       connectionHealth==2?
       tr("Туннель активен · проверка не прошла","Tunnel active · check failed"):
       tr("Проверяем доступность сети","Checking network availability")):tr("Нажмите для подключения","Tap to connect"));}
 void toggle(){
        if(recovering){
            cancelRecovery=true;
            resetRecovery();
            return;
        }

        if(app.busy)return;

        resetRecovery();if(app.state==Tunnel.State.UP){task(()->app.disconnect(),true);return;}if(!hasSession()){login();return;}new AlertDialog.Builder(this).setTitle(tr("Разрешение VPN","VPN permission")).setMessage(tr("DROPIT VPN направляет трафик через зашифрованный туннель согласно серверному профилю.","DROPIT VPN routes traffic through an encrypted tunnel according to the server profile.")).setNegativeButton(tr("Отмена","Cancel"),null).setPositiveButton(tr("Продолжить","Continue"),(d,w)->{Intent i=VpnService.prepare(this);if(i!=null)startActivityForResult(i,10);else connect();}).show();}
 void connect(){resetRecovery();
        final String selected=selectedRegion();
        task(()->{
            String region=selected;
            try{
                if("auto".equals(selected)){
                    region=Pairing.fetchAuto(app);
                }else{
                    Pairing.fetch(app,region);
                }
                app.connect(region);
            }finally{
                app.vault.remove("de");
                app.vault.remove("nl");
            }
        },true);
    }
 @Override protected void onActivityResult(int r,int s,Intent d){super.onActivityResult(r,s,d);if(r==10&&s==RESULT_OK)connect();}
 interface Work{void run()throws Exception;}
 void task(Work w,boolean notify){if(app.busy)return;app.busy=true;update();app.worker.execute(()->{String msg=tr("Готово","Done");try{w.run();}catch(Pairing.ApiError e){if(e.status==401){app.vault.remove("session");app.account=null;}msg=e.status==401?tr("Код или сессия истекли. Войдите снова.","Code or session expired. Sign in again."):e.status==403?tr("Нет доступа к серверу или активной подписки","Server access or active subscription required"):tr("API недоступен: ","API unavailable: ")+e.status;}catch(Exception|LinkageError e){msg=tr("Ошибка сети или профиля","Network or profile error");}finally{try{app.refresh();}catch(Exception ignored){}app.busy=false;}final String m=msg;runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){if(notify)toast(m);show(page);}});});}
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
}
