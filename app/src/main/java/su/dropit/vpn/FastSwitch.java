
package su.dropit.vpn;

import com.wireguard.android.backend.Tunnel;
import com.wireguard.config.Config;
import java.io.IOException;

final class FastSwitch {

    static boolean verify(VpnApp app)
        throws Exception {

        for(int i=0;i<3;i++){
            if(app.state!=Tunnel.State.UP)
                return false;

            if(ConnectionCheck.verify(app))
                return true;

            if(i<2)Thread.sleep(1500);
        }

        return false;
    }

    static String prepare(
        VpnApp app,String selected
    )throws Exception {

        if(!"auto".equals(selected)){
            Pairing.fetch(app,selected);
            return selected;
        }

        Exception last=null;

        for(String region:LivePing.order()){
            try{
                Pairing.fetch(app,region);
                return region;
            }catch(Pairing.ApiError e){
                app.vault.remove(region);

                if(e.status==401)
                    throw e;

                last=e;
            }catch(Exception e){
                app.vault.remove(region);
                last=e;
            }
        }

        throw new IOException(
            "No available profile",last);
    }

    static void change(
        VpnApp app,String selected
    )throws Exception {

        String previous=app.activeRegion;
        Config oldConfig=app.activeConfig;

        if(app.state!=Tunnel.State.UP||
           oldConfig==null||
           previous.isEmpty())
            throw new IOException(
                "Missing active tunnel");

        boolean changed=false;

        try{
            if(selected.equals(previous))
                return;

            String target=prepare(app,selected);

            if(target.equals(previous)&&verify(app))
                return;

            changed=true;
            app.connect(target);

            if(!verify(app))
                throw new IOException(
                    "New tunnel verification failed");

        }catch(Exception|LinkageError failure){

            if(changed){
                try{
                    app.connectConfig(
                        previous,oldConfig);

                    if(!verify(app))
                        throw new IOException(
                            "Rollback verification failed");

                }catch(Exception|LinkageError rollback){
                    failure.addSuppressed(rollback);
                    try{app.disconnect();}
                    catch(Exception ignored){}
                }
            }

            throw failure;

        }finally{
            app.vault.remove("de");
            app.vault.remove("nl");
        }
    }
}
