package my.warisan.pos;

import android.app.AlertDialog;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Read-only estimates from the active branch records available on this phone. */
final class SatayOwnerInsightsPanel {
  private final MainActivity host;
  private final SimpleDateFormat date=new SimpleDateFormat("yyyy-MM-dd",Locale.US);
  SatayOwnerInsightsPanel(MainActivity host){this.host=host;}
  private String t(String ms,String english){return host.english()?english:ms;}
  private static final class Day {
    long sales;
    final int[] paidSkewers=new int[3];
  }
  private Map<String,Day> read(String today){
    Map<String,Day> byDate=new TreeMap<>();
    JSONArray closed=host.entries("pos_closings");
    for(int i=0;i<closed.length();i++){
      JSONObject e=closed.optJSONObject(i);
      if(e==null)continue;
      String key=host.entryDay(e);
      // A confirmed zero-sale closing is a usable zero sample, not a missing day.
      if(key.matches("\\d{4}-\\d{2}-\\d{2}")&&key.compareTo(today)<0
          &&e.has("sales")&&e.optLong("sales",-1)==0)byDate.put(key,new Day());
    }
    JSONArray paid=host.entries("stock_sales");
    Set<String> liveIds=new HashSet<>();
    for(int i=0;i<paid.length();i++){
      JSONObject e=paid.optJSONObject(i);
      if(e==null||e.optBoolean("refunded",false)||!e.optBoolean("paid",true)||e.optBoolean("cancelled",false))continue;
      String key=host.entryDay(e);
      if(!key.matches("\\d{4}-\\d{2}-\\d{2}")||key.compareTo(today)>0)continue;
      String liveId=e.optString("liveOrderId","");
      if(!liveId.isEmpty()&&!liveIds.add(liveId))continue;
      Day day=byDate.get(key);
      if(day==null){day=new Day();byDate.put(key,day);}
      day.sales+=Math.max(0,host.saleTotal(e));
      // Edar sales may be recognized on different days from demand at the counter.
      if("edar".equals(e.optString("source")))continue;
      JSONArray q=e.optJSONArray("qty");
      if(q!=null)for(int k=0;k<day.paidSkewers.length;k++)
        day.paidSkewers[k]=(int)Math.min(Integer.MAX_VALUE,(long)day.paidSkewers[k]+Math.max(0,q.optInt(k)));
    }
    return byDate;
  }
  private Calendar calendar(String day)throws java.text.ParseException{
    Calendar c=Calendar.getInstance();c.setTime(date.parse(day));return c;
  }
  private String format(Calendar c){return date.format(c.getTime());}
  private long total(Map<String,Day> days,String start,String end){
    long sum=0;
    for(Map.Entry<String,Day> e:days.entrySet())
      if(e.getKey().compareTo(start)>=0&&e.getKey().compareTo(end)<=0)sum+=e.getValue().sales;
    return sum;
  }
  private int[] numbers(List<Integer> items){
    int[] result=new int[items.size()];for(int i=0;i<items.size();i++)result[i]=items.get(i);
    return result;
  }
  private String money(long cents){return String.format(Locale.US,"RM %,.2f",cents/100.0);}
  private void label(LinearLayout group,String value,int size,int color,boolean bold){
    host.add(group,host.text(value,size,color,bold),-1,-2);
    host.gap(group,5);
  }
  private void trend(LinearLayout group,String title,long current,long previous,String period){
    SataySalesInsights.Trend trend=SataySalesInsights.compare(current,previous);
    label(group,title+" · "+money(current),16,host.ink,true);
    String comparison;
    if(!trend.hasBaseline)
      comparison=t("Tiada jualan rujukan untuk kira peratus.","No baseline sales available for a percentage.");
    else if(trend.differenceCents==0)
      comparison=t("Tiada perubahan.","Unchanged.");
    else {
      String direction=trend.differenceCents>0?t("Naik","Up"):t("Turun","Down");
      comparison=direction+" "+money(Math.abs(trend.differenceCents))+" ("+
        String.format(Locale.US,"%.1f%%",Math.abs(trend.percent))+").";
    }
    label(group,comparison+" "+period,12,host.muted,false);host.gap(group,9);
  }
  void show(){
    if(!host.branchAccounts.owner())return;
    String today=host.businessDay();
    ScrollView scroll=new ScrollView(host);
    LinearLayout box=host.col();box.setPadding(host.dp(18),host.dp(12),host.dp(18),host.dp(12));
    scroll.addView(box);
    label(box,host.branchAccounts.branchName()+" · "+today,13,host.gold,true);
    label(box,t("Daripada jualan yang direkod pada telefon ini. Angka Live pada peranti lain mungkin belum lengkap.",
      "Based on sales recorded on this phone. Live sales on other devices may not be included."),12,host.muted,false);
    try{
      Map<String,Day> days=read(today);
      Calendar current=calendar(today),weekAgo=(Calendar)current.clone();
      weekAgo.add(Calendar.DATE,-7);
      trend(box,t("Jualan hari ini","Today's sales"),total(days,today,today),
        total(days,format(weekAgo),format(weekAgo)),
        t("Banding hari sama minggu lepas. Hari ini mungkin belum tamat.",
          "Compared with the same weekday last week. Today may still be in progress."));
      Calendar previous=(Calendar)current.clone();previous.set(Calendar.DAY_OF_MONTH,1);previous.add(Calendar.MONTH,-1);
      int comparable=Math.min(current.get(Calendar.DAY_OF_MONTH),previous.getActualMaximum(Calendar.DAY_OF_MONTH));
      Calendar comparableNow=(Calendar)current.clone();comparableNow.set(Calendar.DAY_OF_MONTH,comparable);
      Calendar previousEnd=(Calendar)previous.clone();previousEnd.set(Calendar.DAY_OF_MONTH,comparable);
      String thisMonth=today.substring(0,7)+"-01";
      if(comparable<current.get(Calendar.DAY_OF_MONTH)){
        label(box,t("Jumlah bulan ini setakat ini","Month-to-date total")+" · "+money(total(days,thisMonth,today)),16,host.ink,true);
      }
      trend(box,t("Jualan bulan ini","Month-to-date sales"),
        total(days,thisMonth,format(comparableNow)),total(days,format(previous),format(previousEnd)),
        t("Kedua-dua tempoh hingga hari ke-","Both periods through day ")+comparable+".");
      label(box,t("Cadangan stok esok","Tomorrow's stock estimate"),16,host.ink,true);
      boolean stockReady=host.live==null||host.live.inventoryChecked()&&(!host.live.enabled()||host.live.usable());
      Calendar tomorrow=(Calendar)current.clone();tomorrow.add(Calendar.DATE,1);
      Calendar search=(Calendar)current.clone();search.add(Calendar.DATE,-1);
      for(int id=0;id<Math.min(3,host.names.length);id++){
        if(host.posPrefs().getBoolean("menu_hidden_"+id,false))continue;
        List<Integer> same=new ArrayList<>(),recent=new ArrayList<>();
        Calendar past=(Calendar)search.clone();
        for(int i=0;i<42;i++,past.add(Calendar.DATE,-1)){
          Day d=days.get(format(past));if(d==null)continue;
          if(recent.size()<7)recent.add(d.paidSkewers[id]);
          if(past.get(Calendar.DAY_OF_WEEK)==tomorrow.get(Calendar.DAY_OF_WEEK))same.add(d.paidSkewers[id]);
        }
        int stock=stockReady?host.stock(id):0;
        SataySalesInsights.Forecast f=SataySalesInsights.estimate(numbers(same),numbers(recent),stock);
        String info;
        if(!f.available)info=t("Belum cukup rekod jualan.","Not enough past sales.");
        else if(!stockReady)info=t("Anggaran ","Estimate ")+f.expected+t(" cucuk. Baki stok belum disahkan."," skewers. Current stock is not confirmed.");
        else info=t("Tambah ","Prepare ")+f.additional+t(" cucuk · anggaran laku "," more skewers · estimated demand ")+f.expected+
          t(" · baki "," · on hand ")+stock+" ("+f.samples+
          (f.usedSameWeekday?t(" hari sepadan"," matching weekdays"):t(" hari jualan"," trading days"))+").";
        label(box,host.names[id]+" · "+info,13,host.muted,false);
      }
      label(box,t("Anggaran untuk perancangan sahaja. Giveaway tidak dikira sebagai jualan.",
        "For planning only. Giveaways do not count as sales."),12,host.muted,false);
    }catch(java.text.ParseException ignored){
      label(box,t("Tarikh jualan tidak dapat dibaca.","Could not read the sales date."),13,host.muted,false);
    }
    AlertDialog dialog=host.darkBuilder().setTitle(t("Ringkasan Pintar","Smart Insights")).setView(scroll).setPositiveButton("Tutup",null).create();
    dialog.setOnShowListener(v->host.styleDarkDialogNow(dialog));dialog.show();
  }
}
