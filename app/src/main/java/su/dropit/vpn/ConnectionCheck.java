
package su.dropit.vpn;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import java.net.URL;
import java.net.Proxy;
import javax.net.ssl.HttpsURLConnection;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import org.json.JSONObject;

final class ConnectionCheck {

    static boolean verify(Context context) {
        ConnectivityManager cm =
            (ConnectivityManager)context.getSystemService(
                Context.CONNECTIVITY_SERVICE);

        if(cm==null)return false;

        for(Network network:cm.getAllNetworks()){
            NetworkCapabilities caps=
                cm.getNetworkCapabilities(network);

            if(caps==null||
               !caps.hasTransport(
                   NetworkCapabilities.TRANSPORT_VPN))
                continue;

            HttpsURLConnection c=null;

            try{
                c=(HttpsURLConnection)network.openConnection(
                    new URL("https://connect.dropit.su/android/health"),
                    Proxy.NO_PROXY);

                c.setConnectTimeout(5000);
                c.setReadTimeout(5000);
                c.setInstanceFollowRedirects(false);
                c.setUseCaches(false);
                c.setRequestProperty("Cache-Control","no-store");

                if(c.getResponseCode()!=200)
                    continue;

                ByteArrayOutputStream out=
                    new ByteArrayOutputStream();

                try(InputStream in=c.getInputStream()){
                    byte[] buf=new byte[512];
                    int count;
                    while((count=in.read(buf))!=-1){
                        if(out.size()+count>4096)
                            return false;
                        out.write(buf,0,count);
                    }
                }

                JSONObject result=
                    new JSONObject(out.toString("UTF-8"));

                if("OK".equals(result.optString("status")))
                    return true;

            }catch(Exception ignored){
            }finally{
                if(c!=null)c.disconnect();
            }
        }

        return false;
    }
}
