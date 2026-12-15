package su.dropit.vpn;

import org.json.JSONObject;

final class AccountFlow {

    private AccountLogin login;

    synchronized void start()throws Exception{
        login=new AccountLogin();
        login.start();
    }

    synchronized String number()throws Exception{
        return login.number();
    }

    synchronized String url(){
        return login.telegramUrl();
    }

    synchronized boolean active(){
        return login!=null&&!login.expired();
    }

    synchronized String check()throws Exception{
        if(login==null||login.expired())
            return "INVALID";

        return login.status();
    }

    synchronized JSONObject complete(VpnApp app)
        throws Exception {

        JSONObject result=login.complete(SessionManager.device(app));

        String token=result.getString("access_token");

        if(!token.matches("[A-Za-z0-9_-]{43}"))
            throw new java.io.IOException("Invalid token");

        JSONObject account=Pairing.request(
            "account/me",null,token);

        login=null;

        return new JSONObject()
            .put("credentials",result)
            .put("account",account);
    }

    synchronized void cancel(){
        login=null;
    }
}
