package su.dropit.vpn;

import android.util.Base64;
import android.os.SystemClock;
import java.security.SecureRandom;
import java.io.IOException;
import org.json.JSONObject;

final class SessionManager {

    static final String KEY="session";

    private static long deadline=0;
    private static String currentAccess=null;

    static boolean valid(String value){
        return value!=null &&
            value.matches("[A-Za-z0-9_-]{43}");
    }

    static synchronized String device(VpnApp app)
        throws Exception {

        String id=app.vault.get("device_id");

        if(valid(id))return id;

        byte[] bytes=new byte[32];
        new SecureRandom().nextBytes(bytes);

        id=Base64.encodeToString(bytes,
            Base64.URL_SAFE|
            Base64.NO_WRAP|
            Base64.NO_PADDING);

        app.vault.put("device_id",id);
        return id;
    }

    static synchronized void save(
        VpnApp app,JSONObject result
    )throws Exception {

        String access=result.getString("access_token");
        String refresh=result.getString("refresh_token");
        String sid=result.getString("session_id");

        long ttl=result.getLong("expires_in");
        long remaining=result.getLong("refresh_expires_in");

        if(!valid(access)||!valid(refresh)||
           !sid.matches("[a-f0-9]{32}")||
           ttl<=0||ttl>3600||
           remaining<ttl||remaining>2592000)
            throw new IOException("Invalid session");

        JSONObject stored=new JSONObject()
            .put("access_token",access)
            .put("refresh_token",refresh)
            .put("session_id",sid)
            .put("expires_at",
                System.currentTimeMillis()+ttl*1000L);

        app.vault.put(KEY,stored.toString());

        currentAccess=access;
        deadline=SystemClock.elapsedRealtime()+ttl*1000L;
    }

    static synchronized String token(VpnApp app)
        throws Exception {

        String raw=app.vault.get(KEY);

        if(raw==null)
            throw new Pairing.ApiError(401);

        // Alpha 2 compatibility
        if(valid(raw))return raw;

        JSONObject session=new JSONObject(raw);

        String access=session.getString("access_token");
        String refresh=session.getString("refresh_token");

        if(!valid(access)||!valid(refresh))
            throw new Pairing.ApiError(401);

        long remaining=session.getLong("expires_at")
            -System.currentTimeMillis();

        if(access.equals(currentAccess)&&
           deadline-SystemClock.elapsedRealtime()>60000L&&
           remaining>60000L)
            return access;

        if(!access.equals(currentAccess)&&
           remaining>60000L&&remaining<=3600000L){

            currentAccess=access;
            deadline=SystemClock.elapsedRealtime()+remaining;
            return access;
        }

        if(session.optBoolean("refresh_pending",false))
            throw new Pairing.ApiError(401);

        JSONObject body=new JSONObject()
            .put("refresh_token",refresh)
            .put("device_id",device(app));

        session.put("refresh_pending",true);
        app.vault.put(KEY,session.toString());

        try {
            JSONObject result=Pairing.request(
                "auth/refresh",body,null);

            save(app,result);

            return result.getString("access_token");

        } catch(Pairing.ApiError e) {
            if(e.status==429){
                session.remove("refresh_pending");
                app.vault.put(KEY,session.toString());
                throw e;
            }

            throw new Pairing.ApiError(401);

        } catch(Exception e) {
            throw new Pairing.ApiError(401);
        }
    }

    static synchronized void clear(VpnApp app){
        app.vault.remove(KEY);
        currentAccess=null;
        deadline=0;
    }
}
