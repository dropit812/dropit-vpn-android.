package su.dropit.vpn;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;
final class Pairing {
    static final String BASE="https://connect.dropit.su/android/v1/";
    static final class ApiError extends IOException { final int status; ApiError(int s){super("HTTP "+s);status=s;} }
    static JSONObject request(String path, JSONObject body, String token)throws Exception {
        HttpsURLConnection c=(HttpsURLConnection)new URL(BASE+path).openConnection(java.net.Proxy.NO_PROXY);
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(20000);c.setUseCaches(false);
        c.setRequestProperty("Accept","application/json");c.setRequestProperty("Cache-Control","no-store");
        if(token!=null)c.setRequestProperty("Authorization","Bearer "+token);
        try {
            if(body!=null){c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");byte[] b=body.toString().getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(b.length);try(OutputStream out=c.getOutputStream()){out.write(b);}}
            int status=c.getResponseCode();if(status!=200)throw new ApiError(status);
            ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>65536)throw new IOException("size");out.write(b,0,n);}}
            return new JSONObject(out.toString("UTF-8"));
        }finally{c.disconnect();}
    }
    static void login(VpnApp app,String code)throws Exception {
        if(code.isEmpty()||code.length()>256)throw new IOException("code");
        String token=request("auth/exchange",new JSONObject().put("code",code),null).getString("access_token");
        if(token.isEmpty())throw new IOException("token");app.vault.put("session",token);app.account=null;refresh(app);
    }
    static String token(VpnApp app)throws Exception {String t=app.vault.get("session");if(t==null)throw new ApiError(401);return t;}
    static JSONObject refresh(VpnApp app)throws Exception {JSONObject a=request("me",null,token(app));app.account=a;return a;}
    static void fetch(VpnApp app,String region)throws Exception {
        if(!"de".equals(region)&&!"nl".equals(region))
            throw new IOException("region");
        JSONObject s=refresh(app).getJSONObject("subscription");long now=System.currentTimeMillis()/1000;
        if(!"ACTIVE".equals(s.getString("status"))||s.optLong("expires_at")<=now)throw new ApiError(403);
        JSONObject p=request("nl".equals(region)?"profile/wireguard/nl":"profile/wireguard",new JSONObject(),token(app));
        if(!"wireguard".equals(p.getString("protocol"))||!"OK".equals(p.getString("status"))||p.getLong("expires_at")<=now)throw new IOException("profile");
        String raw=p.getString("config");VpnApp.parse(raw);app.vault.put(region,raw);
    }

    static String fetchAuto(VpnApp app)throws Exception {
        Exception last=null;
        LivePing.refresh();
        for(String region:LivePing.order()){
            try{
                fetch(app,region);
                return region;
            }catch(ApiError e){
                app.vault.remove(region);
                if(e.status==401)throw e;
                last=e;
            }catch(Exception e){
                app.vault.remove(region);
                last=e;
            }
        }
        throw new IOException("No available profile",last);
    }

    static String outline(VpnApp app)throws Exception {JSONObject p=request("profile",new JSONObject(),token(app));String k=p.getString("key");if(!k.startsWith("ss://")||p.getLong("expires_at")<=System.currentTimeMillis()/1000)throw new IOException("profile");return k;}
    static void logout(VpnApp app)throws Exception {try{request("auth/logout",new JSONObject(),token(app));}finally{app.vault.remove("session");app.vault.remove("server");app.vault.remove("de");app.vault.remove("nl");app.account=null;}}
}
