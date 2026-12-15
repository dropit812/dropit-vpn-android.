package su.dropit.vpn;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

final class OutlineController {
    static volatile String stage="O00";
    static volatile String failure="";

    private static volatile DropitOutlineService service;
    private static ServiceConnection connection;

    static boolean active(){
        DropitOutlineService s=service;
        return s!=null&&s.isConnected();
    }

    static void connect(Context context,String key)
        throws Exception {

        Context ctx=context.getApplicationContext();

        disconnect(ctx);

        stage="O00_BIND";
        CountDownLatch ready=new CountDownLatch(1);

        ServiceConnection link=new ServiceConnection(){

            @Override
            public void onServiceConnected(
                ComponentName name,IBinder binder){

                if(connection==this){
                    service=
                        ((DropitOutlineService.LocalBinder)
                            binder).service();
                }

                ready.countDown();
            }

            @Override
            public void onServiceDisconnected(
                ComponentName name){

                if(connection==this)
                    service=null;

                ready.countDown();
            }
        };

        connection=link;

        Intent intent=new Intent(
            ctx,DropitOutlineService.class);

        try{
            if(!ctx.bindService(
                intent,link,Context.BIND_AUTO_CREATE)){

                connection=null;
                throw new IOException(
                    "Outline service unavailable");
            }

            if(!ready.await(10,TimeUnit.SECONDS))
                throw new IOException(
                    "Outline service timeout");

            DropitOutlineService s=service;

            if(s==null)
                throw new IOException(
                    "Outline service disconnected");

            s.connect(key);

            if(!s.isConnected())
                throw new IOException(
                    "Outline connection failed");

        }catch(Exception|LinkageError e){
            disconnect(ctx);
            throw e;
        }
    }

    static void disconnect(Context context){

        DropitOutlineService s=service;

        try{
            if(s!=null)
                s.disconnect();

        }finally{
            service=null;

            if(connection!=null){
                try{
                    context.getApplicationContext()
                        .unbindService(connection);
                }catch(Exception ignored){}

                connection=null;
            }
        }
    }
}
