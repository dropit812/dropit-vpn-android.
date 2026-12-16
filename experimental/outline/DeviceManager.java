package su.dropit.vpn;

import org.json.JSONObject;
import org.json.JSONArray;
import java.io.IOException;

final class DeviceManager {

    static String current(VpnApp app)
        throws Exception {

        String raw=app.vault.get("session");

        if(raw==null||SessionManager.valid(raw))
            return "";

        String sid=new JSONObject(raw)
            .optString("session_id","");

        return sid.matches("[a-f0-9]{32}")?sid:"";
    }

    static JSONArray list(VpnApp app)
        throws Exception {

        JSONObject result=Pairing.request(
            "account/devices",
            null,
            SessionManager.token(app));

        JSONArray devices=result.getJSONArray("devices");

        if(devices.length()>100)
            throw new IOException("Invalid device list");

        return devices;
    }

    static void revoke(VpnApp app,String sid)
        throws Exception {

        if(sid==null||!sid.matches("[a-f0-9]{32}"))
            throw new IOException("Invalid session");

        if(sid.equals(current(app)))
            throw new IOException("Current session");

        JSONObject result=Pairing.request(
            "account/devices/revoke",
            new JSONObject().put("session_id",sid),
            SessionManager.token(app));

        if(!"OK".equals(result.optString("status")))
            throw new IOException("Revocation failed");
    }

    static boolean legacy(VpnApp app)
        throws Exception {

        String raw=app.vault.get("session");
        return SessionManager.valid(raw);
    }
}
