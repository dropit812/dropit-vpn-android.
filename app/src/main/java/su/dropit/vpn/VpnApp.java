package su.dropit.vpn;
import android.app.Application;
import com.wireguard.android.backend.GoBackend;
import com.wireguard.android.backend.Tunnel;
import com.wireguard.config.Config;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class VpnApp extends Application {
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    GoBackend backend; Vault vault; volatile org.json.JSONObject account;
    volatile String activeRegion="";
    volatile Tunnel.State state=Tunnel.State.DOWN;
    volatile boolean busy=false;
    final Tunnel tunnel=new Tunnel(){public String getName(){return "dropit";} public void onStateChange(State s){state=s;if(s==State.DOWN)activeRegion="";}};
    @Override public void onCreate(){super.onCreate();vault=new Vault(this);}
    GoBackend backend(){if(backend==null)backend=new GoBackend(this);return backend;}
    static Config parse(String text)throws Exception {return Config.parse(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));}
    void connect(String region)throws Exception {
        String raw=vault.get(region); if(raw==null)throw new IllegalStateException("missing profile");
        Config config=parse(raw); GoBackend b=backend();
        if(b.getState(tunnel)==Tunnel.State.UP)b.setState(tunnel,Tunnel.State.DOWN,null);
        state=b.setState(tunnel,Tunnel.State.UP,config); if(state==Tunnel.State.UP)activeRegion=region;
    }
    void disconnect()throws Exception {state=backend().setState(tunnel,Tunnel.State.DOWN,null);activeRegion="";}
    void refresh()throws Exception {if(backend!=null){state=backend.getState(tunnel);if(state==Tunnel.State.DOWN)activeRegion="";}}
}
