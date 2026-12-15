package su.dropit.vpn;

import java.security.SecureRandom;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import android.util.Base64;
import org.json.JSONObject;

final class AccountLogin {

    final String verifier;
    String requestId;
    long deadline;

    AccountLogin(){
        byte[] random=new byte[32];
        new SecureRandom().nextBytes(random);

        verifier=Base64.encodeToString(
            random,
            Base64.URL_SAFE|
            Base64.NO_WRAP|
            Base64.NO_PADDING);
    }

    void start()throws Exception{
        JSONObject result=Pairing.request(
            "auth/start",
            new JSONObject().put("verifier",verifier),
            null);

        requestId=result.getString("request_id");

        if(!requestId.matches("[A-Za-z0-9_-]{43}"))
            throw new java.io.IOException("Invalid request");

        deadline=android.os.SystemClock.elapsedRealtime()
            +300000L;
    }

    JSONObject body()throws Exception{
        return new JSONObject()
            .put("request_id",requestId)
            .put("verifier",verifier);
    }

    String status()throws Exception{
        return Pairing.request(
            "auth/status",body(),null)
            .getString("status");
    }

    JSONObject complete(String deviceId)throws Exception{
        return Pairing.request(
            "auth/complete/device",
            body().put("device_id",deviceId),null);
    }

    String telegramUrl(){
        return "https://t.me/dropit_vpn_bot?start=auth_"
            +requestId;
    }

    String number()throws Exception{
        byte[] hash=MessageDigest.getInstance("SHA-256")
            .digest(requestId.getBytes(
                StandardCharsets.US_ASCII));

        long value=0;

        for(int i=0;i<6;i++)
            value=(value<<8)|(hash[i]&255);

        return String.format(
            java.util.Locale.ROOT,
            "%06d",value%1000000);
    }

    boolean expired(){
        return android.os.SystemClock.elapsedRealtime()
            >=deadline;
    }
}
