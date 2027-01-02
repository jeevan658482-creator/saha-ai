package org.saha.ai;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;
import org.saha.ai.core.UpdatePolicy;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

final class AppUpdater implements AutoCloseable {
    private final Activity activity;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private boolean busy;
    private volatile boolean closed;
    private AtomicBoolean activeCancellation;
    private ProgressDialog progressDialog;
    AppUpdater(Activity a){activity=a;}
    boolean available(){return UpdatePolicy.APP.equals(activity.getPackageName());}
    private void ui(Runnable r){activity.runOnUiThread(()->{if(!closed&&!activity.isFinishing()&&!activity.isDestroyed())r.run();});}
    private void say(String t){Toast.makeText(activity,t,Toast.LENGTH_LONG).show();}
    boolean isBusy(){return busy;}
    void check(boolean manual){
        if(!available()||closed)return;
        if(busy){if(manual)say("Update check running.");return;}
        long last=activity.getPreferences(0).getLong("lastUpdateCheck",0);
        if(!manual&&last<=System.currentTimeMillis()&&System.currentTimeMillis()-last<21600000L)return;
        busy=true;
        worker.submit(()->{
            try{ByteArrayOutputStream out=new ByteArrayOutputStream();fetch(UpdatePolicy.MANIFEST,16384,out);
                JSONObject j=new JSONObject(out.toString(StandardCharsets.UTF_8.name()));
                if(!UpdatePolicy.APP.equals(j.getString("packageName")))throw new IOException("Wrong package");
                UpdatePolicy.Release release=new UpdatePolicy.Release(j.getLong("versionCode"),j.getString("versionName"),j.getString("tag"),j.getString("sha256"),j.getLong("sizeBytes"));
                long current=version(installed());
                ui(()->{busy=false;activity.getPreferences(0).edit().putLong("lastUpdateCheck",System.currentTimeMillis()).apply();
                    if(!release.newer(current)){if(manual)say("Saha AI is up to date.");return;}
                    new AlertDialog.Builder(activity).setTitle("Saha AI update available")
                        .setMessage("Version "+release.versionName()+" ("+String.format(java.util.Locale.ROOT,"%.1f",release.size()/1048576.0)+" MB). Keep your notes and reminders. Android will ask to install."+(release.size()>30L*1024*1024?"\nLarge update: use Wi-Fi if mobile data is limited.":""))
                        .setPositiveButton("Update",(d,w)->download(release)).setNegativeButton("Later",null).show();
                });
            }catch(Exception e){ui(()->{busy=false;if(manual)say("Could not check for a verified release. Try again when online.");});}
        });
    }
    private void download(UpdatePolicy.Release r){
        if(busy||closed)return;
        if(!activity.getPackageManager().canRequestPackageInstalls()){
            new AlertDialog.Builder(activity).setTitle("One-time Android permission")
                .setMessage("Allow Saha AI to install updates. Return to Saha and tap Check for updates again. Installation is never silent.")
                .setPositiveButton("Open settings",(d,w)->{try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));}catch(ActivityNotFoundException e){say("Installation settings unavailable.");}})
                .setNegativeButton("Cancel",null).show();return;
        }
        busy=true;
        AtomicBoolean cancelled=new AtomicBoolean(false);activeCancellation=cancelled;
        ProgressDialog dialog=new ProgressDialog(activity);
        dialog.setTitle("Downloading verified Saha update");
        dialog.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);dialog.setMax(100);
        dialog.setMessage("Keep Saha open. You can cancel before installation.");
        dialog.setCancelable(false);dialog.setButton(DialogInterface.BUTTON_NEGATIVE,"Cancel",(d,w)->{
            cancelled.set(true);say("Stopping download…");
        });
        progressDialog=dialog;dialog.show();
        worker.submit(()->{
            File dst=UpdateFileProvider.verified(activity),part=new File(dst.getParentFile(),"saha-update-staging.apk");
            try{
                if(dst.exists()&&!dst.delete())throw new IOException("Old update");
                long[] last={0};
                try(OutputStream out=new FileOutputStream(part)){
                    fetch(r.apkUrl(),r.size(),out,()->cancelled.get()||closed,size->{
                        long now=android.os.SystemClock.elapsedRealtime();
                        if(size==r.size()||now-last[0]>=250){last[0]=now;
                            int percent=(int)Math.min(100,size*100/r.size());
                            ui(()->{if(progressDialog==dialog&&dialog.isShowing())dialog.setProgress(percent);});
                        }
                    });
                }
                if(cancelled.get()||closed)throw new IOException("Cancelled");
                if(part.length()!=r.size()||!hash(part).equals(r.sha256()))throw new IOException("Digest mismatch");
                if(!verifyPackage(activity,part,r.versionCode()))throw new IOException("APK identity mismatch");
                if(cancelled.get()||closed)throw new IOException("Cancelled");
                if(!part.renameTo(dst))throw new IOException("Stage failed");
                ui(()->{
                    if(cancelled.get()){dst.delete();finishDownload(dialog,"Update cancelled. Nothing installed.");}
                    else{finishDownload(dialog,null);install();}
                });
            }catch(Exception e){part.delete();dst.delete();ui(()->finishDownload(dialog,cancelled.get()?"Update cancelled. Nothing installed.":"Update failed verification or download. Nothing installed."));}
        });
    }
    private void finishDownload(ProgressDialog dialog,String message){
        busy=false;activeCancellation=null;
        if(progressDialog==dialog){if(dialog.isShowing())dialog.dismiss();progressDialog=null;}
        if(message!=null)say(message);
    }
    private void install(){
        Uri uri=Uri.parse("content://"+activity.getPackageName()+".updates/verified-saha-update.apk");
        Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("Verified update",uri));
        try{activity.startActivity(intent);}catch(ActivityNotFoundException|SecurityException e){say("Android installer unavailable.");}
    }
    private static int flags(){return Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;}
    private PackageInfo installed()throws PackageManager.NameNotFoundException{return activity.getPackageManager().getPackageInfo(activity.getPackageName(),flags());}
    static boolean verifyPackage(Context c,File apk,long expected)throws Exception{
        PackageManager pm=c.getPackageManager();
        PackageInfo original=pm.getPackageInfo(c.getPackageName(),flags()),candidate=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags());
        return candidate!=null&&UpdatePolicy.accepts(original.packageName,candidate.packageName,version(original),version(candidate),expected,signer(original),signer(candidate));
    }
    private static long version(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private static String signer(PackageInfo p)throws Exception{
        Signature[] s=Build.VERSION.SDK_INT>=28?(p.signingInfo==null?null:p.signingInfo.getApkContentsSigners()):p.signatures;
        return s==null||s.length!=1?null:hex(MessageDigest.getInstance("SHA-256").digest(s[0].toByteArray()));
    }
    private static String hash(File f)throws Exception{
        MessageDigest d=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(f)){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("Cancelled");d.update(b,0,n);}}
        return hex(d.digest());
    }
    private static String hex(byte[] b){StringBuilder out=new StringBuilder();for(byte v:b)out.append(String.format(java.util.Locale.ROOT,"%02x",v&255));return out.toString();}
    private static void fetch(String address,long limit,OutputStream out)throws Exception{
        fetch(address,limit,out,()->false,size->{});
    }
    private static void fetch(String address,long limit,OutputStream out,BooleanSupplier cancelled,LongConsumer progress)throws Exception{
        URI uri=URI.create(address);
        for(int i=0;i<=5;i++){
            if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())throw new IOException("Cancelled");
            if(!UpdatePolicy.allowed(uri))throw new IOException("Untrusted URL");
            HttpURLConnection c=(HttpURLConnection)uri.toURL().openConnection();c.setConnectTimeout(15000);c.setReadTimeout(25000);c.setInstanceFollowRedirects(false);c.setRequestProperty("User-Agent","Saha-AI");
            try{
                int status=c.getResponseCode();
                if(status>=300&&status<400){String next=c.getHeaderField("Location");if(next==null)throw new IOException("Redirect missing");uri=uri.resolve(next);continue;}
                if(status!=200||c.getContentLengthLong()>limit)throw new IOException("Invalid response");
                try(InputStream in=c.getInputStream()){byte[] b=new byte[32768];long size=0;int n;
                    while((n=in.read(b))!=-1){if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted()||(size+=n)>limit)throw new IOException("Download cancelled or limit exceeded");out.write(b,0,n);progress.accept(size);}}
                return;
            }finally{c.disconnect();}
        }throw new IOException("Too many redirects");
    }
    @Override public void close(){closed=true;if(activeCancellation!=null)activeCancellation.set(true);
        if(progressDialog!=null&&progressDialog.isShowing())progressDialog.dismiss();progressDialog=null;worker.shutdownNow();}
}
