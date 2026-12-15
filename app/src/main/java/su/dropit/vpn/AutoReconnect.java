
package su.dropit.vpn;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

final class AutoReconnect {

    private static final long[] DELAYS={
        5000L,15000L,30000L
    };

    static long delay(int attempts){
        return DELAYS[Math.min(attempts,2)];
    }

    static boolean networkAvailable(Context context){
        ConnectivityManager cm=
            (ConnectivityManager)context.getSystemService(
                Context.CONNECTIVITY_SERVICE);

        if(cm==null)return false;

        for(Network network:cm.getAllNetworks()){
            NetworkCapabilities c=
                cm.getNetworkCapabilities(network);

            if(c!=null&&
               !c.hasTransport(
                   NetworkCapabilities.TRANSPORT_VPN)&&
               c.hasCapability(
                   NetworkCapabilities.NET_CAPABILITY_INTERNET)&&
               c.hasCapability(
                   NetworkCapabilities.NET_CAPABILITY_VALIDATED))
                return true;
        }

        return false;
    }

    static String target(
        String selected,String original,int attempt){

        if(!"auto".equals(selected))
            return selected;

        if(attempt==2)
            return "nl".equals(original)?"de":"nl";

        return "nl".equals(original)?"nl":"de";
    }
}
