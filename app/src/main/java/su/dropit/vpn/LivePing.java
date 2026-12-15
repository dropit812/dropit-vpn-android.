
package su.dropit.vpn;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class LivePing {
    static volatile double de=-1;
    static volatile double nl=-1;

    static double measure(String host) {
        Process process=null;
        try {
            process=new ProcessBuilder(
                "/system/bin/ping",
                "-c","2","-W","2",host
            ).redirectErrorStream(true).start();

            if(!process.waitFor(6,TimeUnit.SECONDS))
                return -1;

            double sum=0;
            int count=0;

            Pattern pattern=Pattern.compile(
                "time[=<]([0-9.]+)"
            );

            try(BufferedReader reader=new BufferedReader(
                new InputStreamReader(
                    process.getInputStream()
                ))){
                String line;
                while((line=reader.readLine())!=null){
                    Matcher m=pattern.matcher(line);
                    if(m.find()){
                        sum+=Double.parseDouble(m.group(1));
                        count++;
                    }
                }
            }

            return count>0?sum/count:-1;
        }catch(Exception e){
            return -1;
        }finally{
            if(process!=null)process.destroy();
        }
    }

    static void refresh(){
        de=measure("87.120.187.129");
        nl=measure("31.77.9.212");
    }

    static String label(String region){
        double value="nl".equals(region)?nl:de;
        return value<0?"—":Math.max(1,Math.round(value))+" ms";
    }

    static String[] order(){
        if(nl>=0&&(de<0||nl<de))
            return new String[]{"nl","de"};
        return new String[]{"de","nl"};
    }
}
