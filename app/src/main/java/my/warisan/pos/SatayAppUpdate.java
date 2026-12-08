package my.warisan.pos;

import android.content.Intent;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

final class SatayAppUpdate {
    private static final String REPO = "https://github.com/airulina/WARISAN-POS-1";
    private static final String API = "https://api.github.com/repos/airulina/WARISAN-POS-1/releases/latest";
    private static boolean checking;
    private SatayAppUpdate() {}
    static String currentVersion(MainActivity host) {
        try { return host.getPackageManager().getPackageInfo(host.getPackageName(),0).versionName; }
        catch (Exception e) { return "unknown"; }
    }
    static int compareVersions(String a,String b) {
        String x=a.replaceFirst("^v",""), y=b.replaceFirst("^v","");
        if(!x.matches("[0-9]+\\.[0-9]+\\.[0-9]+") || !y.matches("[0-9]+\\.[0-9]+\\.[0-9]+")) throw new IllegalArgumentException("Invalid version");
        String[] aa=x.split("\\."),bb=y.split("\\.");
        for(int i=0;i<3;i++){int result=Integer.compare(Integer.parseInt(aa[i]),Integer.parseInt(bb[i]));if(result!=0)return result;}
        return 0;
    }
    static void openReleases(MainActivity host) {
        try { host.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(REPO+"/releases"))); }
        catch(Exception e){host.message("Pelayar tidak tersedia.");}
    }
    static void check(MainActivity host) {
        if(checking){host.message("Semakan sedang berjalan.");return;}
        checking=true;
        final String installed=currentVersion(host);
        host.message("Menyemak versi terkini…");
        new Thread(()->{
            HttpURLConnection c=null;
            String title="Semak Update", message;
            boolean open=false;
            try {
                c=(HttpURLConnection)new URL(API).openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(8000);
                c.setRequestProperty("Accept","application/vnd.github+json");
                c.setRequestProperty("User-Agent","SatayCorner-Android");
                int status=c.getResponseCode();
                if(status==404){message="Versi sekarang: "+installed+"\nBelum ada release APK rasmi.";open=true;}
                else if(status!=200){message="Semakan gagal (HTTP "+status+"). Cuba semula.";}
                else {
                    ByteArrayOutputStream out=new ByteArrayOutputStream();
                    try(InputStream in=c.getInputStream()){byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(out.size()+n>1024*1024)throw new IllegalStateException("Response too large");out.write(buf,0,n);}}
                    JSONObject release=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
                    String tag=release.getString("tag_name"); JSONArray assets=release.optJSONArray("assets");boolean apk=false;
                    if(assets!=null)for(int i=0;i<assets.length();i++){JSONObject a=assets.optJSONObject(i);if(a!=null&&a.optString("name").equals("Satay-Corner-"+tag+".apk")&&"uploaded".equals(a.optString("state"))&&a.optLong("size",0)>0)apk=true;}
                    if(release.optBoolean("draft")||release.optBoolean("prerelease")){message="Tiada release stabil yang tersedia.";}
                    else if(compareVersions(tag,installed)>0 && apk){title="Update tersedia";message="Versi sekarang: "+installed+"\nVersi baharu: "+tag+"\nBackup data dahulu. Muat turun APK rasmi dan pasang di atas aplikasi sedia ada. Jangan uninstall.";open=true;}
                    else if(compareVersions(tag,installed)>0){message="Versi "+tag+" belum mempunyai APK yang siap. Cuba semula nanti.";open=true;}
                    else {title="Aplikasi terkini";message="Versi sekarang: "+installed+"\nTiada versi baharu dalam release rasmi.";}
                }
            }catch(Exception e){message="Semakan tidak berjaya. Pastikan internet tersedia dan cuba semula."; }
            finally {if(c!=null)c.disconnect();}
            final String t=title,m=message; final boolean showOpen=open;
            host.runOnUiThread(()->{checking=false;if(host.isFinishing()||host.isDestroyed())return;android.app.AlertDialog.Builder d=host.darkBuilder().setTitle(t).setMessage(m).setNegativeButton("TUTUP",null);if(showOpen)d.setPositiveButton("BUKA RELEASE",(dialog,w)->openReleases(host));d.show();});
        },"satay-update-check").start();
    }
}
