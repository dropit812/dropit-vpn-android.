from pathlib import Path

base = Path("app/src/main/java/su/dropit/vpn")

a = base / "MainActivity.java"
v = base / "VpnApp.java"
p = base / "Pairing.java"
g = Path("app/build.gradle")

activity = a.read_text()
vpn = v.read_text()
pairing = p.read_text()
gradle = g.read_text()

def replace(text, old, new):
    if text.count(old) != 1:
        raise SystemExit(
            "SOURCE MISMATCH: " + old[:80])
    return text.replace(old, new, 1)

block = """
 void outlineToggle(){
    if(app.busy)return;

    if(OutlineController.active()){
        task(()->OutlineController.disconnect(app),true);
        return;
    }

    if(!hasSession()){
        login();
        return;
    }

    Intent permission=VpnService.prepare(this);

    if(permission!=null){
        startActivityForResult(permission,11);
    }else{
        connectOutline();
    }
 }

 void connectOutline(){
    resetRecovery();

    task(()->{
        String key=Pairing.outline(app);

        if(app.state==Tunnel.State.UP)
            app.disconnect();

        OutlineController.connect(app,key);
    },true);

    show("home");
 }

"""

activity = replace(
    activity,
    " void selectRegion(String region){",
    block + " void selectRegion(String region){"
)

activity = replace(
    activity,
    "void selectRegion(String region){\n    if(app.busy)return;",
    """void selectRegion(String region){
    if(app.busy)return;

    if(OutlineController.active()){
        toast(tr(
            "Сначала отключите Outline",
            "Disconnect Outline first"));
        return;
    }"""
)

start = activity.index(
    'add(body,card("Outline",'
)

end = activity.index("\n", start)

activity = activity[:start] + """
    add(body,card("Outline",
        tr("Встроенный протокол",
           "Built-in protocol")),12);

    add(body,button(
        OutlineController.active()?
        tr("Отключить Outline","Disconnect Outline"):
        tr("Подключить Outline","Connect Outline"),
        false,()->outlineToggle()),12);
 }
""" + activity[end:]

activity = replace(
    activity,
    "void toggle(){",
    """void toggle(){
        if(OutlineController.active()){
            outlineToggle();
            return;
        }
"""
)

activity = replace(
    activity,
    "if(r==10&&s==RESULT_OK)connect();",
    """if(r==10&&s==RESULT_OK)connect();
       if(r==11&&s==RESULT_OK)connectOutline();"""
)

activity = replace(
    activity,
    "void update(){checkConnection();maybeRecover();",
    """void update(){

        if(OutlineController.active()){

            if(status==null)return;

            status.setText(app.busy?
                tr("Выполняется","Working"):
                "Outline");

            status.setTextColor(TEAL);

            actionText.setText(tr(
                "Туннель Outline активен",
                "Outline tunnel active"));

            elapsed.setText("");

            if(rxText!=null)rxText.setText("—");
            if(txText!=null)txText.setText("—");

            power.setEnabled(!app.busy);

            if(powerMode!=1){
                powerMode=1;
                power.up=true;
                power.invalidate();
            }

            return;
        }

        checkConnection();
        maybeRecover();"""
)

activity = replace(
    activity,
    'regionName(displayedRegion()),"WireGuard",',
    """OutlineController.active()?
        "Outline":regionName(displayedRegion()),
        OutlineController.active()?
        "Shadowsocks":"WireGuard","""
)

vpn = replace(
    vpn,
    "void disconnect()throws Exception {",
    """void disconnect()throws Exception {
        OutlineController.disconnect(this);
"""
)

vpn = replace(
    vpn,
    "GoBackend b=backend();",
    """if(OutlineController.active())
            throw new IllegalStateException(
                "Disconnect Outline first");

        GoBackend b=backend();"""
)

pairing = replace(
    pairing,
    "static void logout(VpnApp app)throws Exception {",
    """static void logout(VpnApp app)throws Exception {
        OutlineController.disconnect(app);
"""
)

gradle = replace(
    gradle,
    "versionCode 13; versionName '0.4.9'",
    "versionCode 14; versionName '0.5.0-alpha1'"
)

activity = activity.replace(
    "0.4.9","0.5.0-alpha1"
)

a.write_text(activity)
v.write_text(vpn)
p.write_text(pairing)
g.write_text(gradle)

print("OUTLINE CONTROLLER INTEGRATED")
print("OUTLINE UI INTEGRATED")
print("VERSION 0.5.0-alpha1")

s = a.read_text()

old = "String key=Pairing.outline(app);"
assert s.count(old)==1

s = s.replace(old, '''
        OutlineController.failure="";
        OutlineController.stage="O00_API";
        try {
        String key=Pairing.outline(app);
''',1)

old = "OutlineController.connect(app,key);"
assert s.count(old)==1

s = s.replace(old, '''
        OutlineController.connect(app,key);
        } catch(Exception|LinkageError e) {
            OutlineController.failure =
                OutlineController.stage+" / "+
                e.getClass().getSimpleName();
            throw e;
        }
''',1)

old = 'msg=tr("Ошибка сети или профиля","Network or profile error");'
assert s.count(old)==1

s = s.replace(old, old+'''
    if(!OutlineController.failure.isEmpty()){
        msg=OutlineController.failure;
        OutlineController.failure="";
    }
''',1)

a.write_text(s)

activity=a.read_text()
pairing=p.read_text()
gradle=g.read_text()

marker=" void activation(){"

assert activity.count(marker)==1

activity=activity.replace(
    marker,
    Path("experimental/outline/account_ui.txt").read_text()
    +"\n"+marker,1
)

activity=activity.replace(
    marker,
    marker+'''
        add(body,button(
            tr("Войти через Telegram","Sign in with Telegram"),
            true,()->beginAccountLogin()),16);
    ''',1
)

start=activity.index(" void login(){")
end=activity.index("\n",start)

activity=activity[:start]+'''
 void login(){
    show("activation");
 }
'''+activity[end:]

marker='void account(){'
assert activity.count(marker)==1

activity=activity.replace(marker,marker+'''
    if(app.account!=null){
        String id=app.account.optString("account_id","");
        if(!id.isEmpty())
            add(body,text("DROPIT ID: "+id,12,MUTED,false),8);
    }
''',1)

old='JSONObject a=request("me",null,token(app));'
new='''JSONObject a;
    try{
        a=request("account/me",null,token(app));
    }catch(ApiError e){
        if(e.status!=404)throw e;
        a=request("me",null,token(app));
    }
'''

assert pairing.count(old)==1
pairing=pairing.replace(old,new,1)

activity=activity.replace(
    "0.5.0-alpha1","0.5.0-alpha2"
)

gradle=gradle.replace(
    "versionCode 14; versionName '0.5.0-alpha1'",
    "versionCode 15; versionName '0.5.0-alpha2'"
)

assert "versionCode 15" in gradle

a.write_text(activity)
p.write_text(pairing)
g.write_text(gradle)

print("ACCOUNT UI: INTEGRATED")
print("DROPIT ID: INTEGRATED")
print("APP VERSION: 0.5.0-alpha2")

# SESSION ALPHA3

pairing = Path("app/src/main/java/su/dropit/vpn/Pairing.java")
src = pairing.read_text()

old = 'static String token(VpnApp app)throws Exception {String t=app.vault.get("session");if(t==null)throw new ApiError(401);return t;}'

new = 'static String token(VpnApp app)throws Exception {return SessionManager.token(app);}'

assert src.count(old)==1
src=src.replace(old,new,1)

assert 'app.vault.remove("session")' in src

src=src.replace(
    'app.vault.remove("session")',
    'SessionManager.clear(app)'
)

pairing.write_text(src)

activity=Path("app/src/main/java/su/dropit/vpn/MainActivity.java")
src=activity.read_text()

assert 'app.vault.remove("session")' in src

src=src.replace(
    'app.vault.remove("session")',
    'SessionManager.clear(app)'
)

activity.write_text(src)

build=Path("app/build.gradle")
src=build.read_text()

old="versionCode 15; versionName '0.5.0-alpha2'"
new="versionCode 16; versionName '0.5.0-alpha3'"

assert src.count(old)==1
build.write_text(src.replace(old,new,1))

print("SESSION ALPHA3 INTEGRATED")

# DEVICE ALPHA4

activity=Path("app/src/main/java/su/dropit/vpn/MainActivity.java")
src=activity.read_text()

assert "0.5.0-alpha2" in src

activity.write_text(
    src.replace("0.5.0-alpha2","0.5.0-alpha4")
)

build=Path("app/build.gradle")
src=build.read_text()

old="versionCode 16; versionName '0.5.0-alpha3'"
new="versionCode 17; versionName '0.5.0-alpha4'"

assert src.count(old)==1
build.write_text(src.replace(old,new,1))

print("APP VERSION: 0.5.0-alpha4")

# DEVICE MANAGEMENT UI

activity=Path("app/src/main/java/su/dropit/vpn/MainActivity.java")
src=activity.read_text()

old='case "settings":settings();break;'
assert src.count(old)==1

src=src.replace(
    old,
    old+'case "devices":devices();break;',1)

old='case "settings":return tr("Настройки","App Settings");'
assert src.count(old)==1

src=src.replace(
    old,
    old+'case "devices":return tr("Мои устройства","My devices");',1)

marker='void settings(){'
assert src.count(marker)==1

ui=Path("experimental/outline/devices_ui.txt").read_text()
src=src.replace(marker,ui+marker,1)

old='if(hasSession()){add(body,button(tr("Обновить подписку"'

new='if(hasSession()){add(body,button(tr("Мои устройства","My devices"),false,()->show("devices")),12);add(body,button(tr("Обновить подписку"'

assert src.count(old)==1
src=src.replace(old,new,1)

activity.write_text(src)

print("DEVICE MANAGEMENT UI: INTEGRATED")

# DEVICE AUTO LOAD

activity=Path("app/src/main/java/su/dropit/vpn/MainActivity.java")
src=activity.read_text()

old='case "devices":devices();break;'

new='case "devices":devices();body.post(()->{if("devices".equals(page)&&!isFinishing()&&!isDestroyed())loadDevices();});break;'

assert src.count(old)==1
activity.write_text(src.replace(old,new,1))

print("DEVICE AUTO LOAD: ENABLED")
