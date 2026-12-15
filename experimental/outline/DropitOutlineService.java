package su.dropit.vpn;

// Native Outline integration.
// Based on Outline Authors' Android VPN implementation.
// Apache License 2.0. Adapted for DROPIT VPN.

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.VpnService;
import android.os.Build;
import android.os.IBinder;
import android.os.Binder;
import android.os.ParcelFileDescriptor;

import outline.ClientConfig;
import outline.NewClientResult;
import tun2socks.ConnectRemoteDeviceResult;
import tun2socks.RemoteDevice;
import tun2socks.Tun2socks;

import java.io.IOException;

public final class DropitOutlineService extends VpnService {

    private static final String CHANNEL =
        "dropit_outline_vpn";

    private ParcelFileDescriptor tun;
    private RemoteDevice remote;

    private volatile boolean connected=false;

    private final LocalBinder binder=
        new LocalBinder();

    public final class LocalBinder extends Binder {
        public DropitOutlineService service(){
            return DropitOutlineService.this;
        }
    }

    @Override
    public IBinder onBind(Intent intent){
        if(SERVICE_INTERFACE.equals(intent.getAction()))
            return super.onBind(intent);

        return binder;
    }

    public boolean isConnected(){
        return connected;
    }

    public synchronized void connect(String key)
        throws Exception {

        if(connected)
            throw new IOException("Tunnel already active");

        if(key==null||
           !key.startsWith("ss://")||
           key.length()>16384)
            throw new IOException("Invalid Outline key");

        if(VpnService.prepare(this)!=null)
            throw new IOException("VPN permission required");

        try{
            OutlineController.stage="O01_NOTIFICATION";
            startNotification();

            ClientConfig config=new ClientConfig();

            config.setDataDir(
                getFilesDir().getAbsolutePath());

            OutlineController.stage="O02_CLIENT";
            NewClientResult result=
                config.new_("dropit-outline",
                    new org.json.JSONObject()
                        .put("transport",key.trim())
                        .toString());

            if(result.getError()!=null||
               result.getClient()==null)
                throw new IOException(
                    "Outline client initialization failed");

            Builder builder=new Builder()
                .setSession("DROPIT VPN - Outline")
                .setMtu(1500)
                .addAddress("10.111.222.1",24)
                .addDnsServer("169.254.113.53")
                .addRoute("0.0.0.0",0)
                .setBlocking(true)
                .addDisallowedApplication(getPackageName());

            if(Build.VERSION.SDK_INT>=29)
                builder.setMetered(false);

            OutlineController.stage="O03_TUN";
            tun=builder.establish();

            if(tun==null)
                throw new IOException("TUN setup failed");

            OutlineController.stage="O04_REMOTE";
            ConnectRemoteDeviceResult device=
                Tun2socks.connectRemoteDevice(
                    result.getClient());

            if(device.getError()!=null||
               device.getDevice()==null)
                throw new IOException(
                    "Outline remote connection failed");

            remote=device.getDevice();

            OutlineController.stage="O05_HEALTH";
            if(remote.getHealthStatus()!=null)
                throw new IOException(
                    "Outline health check failed");

            OutlineController.stage="O06_RELAY";
            if(Tun2socks.goRelayTraffic(
                tun.getFd(),remote)!=null)
                throw new IOException(
                    "Outline relay failed");

            connected=true;

        }catch(Exception|LinkageError e){
            disconnect();
            throw e;
        }
    }

    public synchronized void disconnect(){

        connected=false;

        if(tun!=null){
            try{
                tun.close();
            }catch(IOException ignored){}
            finally{
                tun=null;
            }
        }

        if(remote!=null){
            try{
                remote.close();
            }catch(Exception|LinkageError ignored){}
            finally{
                remote=null;
            }
        }

        stopForeground(STOP_FOREGROUND_REMOVE);
    }

    public synchronized boolean checkHealth(){

        if(!connected||remote==null)
            return false;

        try{
            return remote.getHealthStatus()==null;
        }catch(Exception|LinkageError e){
            return false;
        }
    }

    public synchronized void networkChanged(){

        if(remote!=null){
            try{
                remote.notifyNetworkChanged();
            }catch(Exception|LinkageError ignored){}
        }
    }

    private void startNotification(){

        NotificationManager manager=
            getSystemService(NotificationManager.class);

        manager.createNotificationChannel(
            new NotificationChannel(
                CHANNEL,
                "DROPIT VPN",
                NotificationManager.IMPORTANCE_LOW));

        Intent intent=new Intent(
            this,MainActivity.class);

        PendingIntent pending=
            PendingIntent.getActivity(
                this,0,intent,
                PendingIntent.FLAG_IMMUTABLE|
                PendingIntent.FLAG_UPDATE_CURRENT);

        Notification notification=
            new Notification.Builder(this,CHANNEL)
                .setSmallIcon(
                    android.R.drawable.ic_lock_lock)
                .setContentTitle("DROPIT VPN")
                .setContentText("Outline")
                .setOngoing(true)
                .setVisibility(
                    Notification.VISIBILITY_SECRET)
                .setContentIntent(pending)
                .build();

        if(Build.VERSION.SDK_INT>=34){
            startForeground(
                502,notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED);
        }else{
            startForeground(502,notification);
        }
    }

    @Override
    public void onRevoke(){
        disconnect();
        stopSelf();
        super.onRevoke();
    }

    @Override
    public void onDestroy(){
        disconnect();
        super.onDestroy();
    }
}
