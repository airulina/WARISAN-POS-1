package my.warisan.pos;

import android.content.SharedPreferences;
import android.view.Gravity;
import android.widget.TextView;
import android.widget.LinearLayout;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldPath;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.HashSet;
import java.util.Set;
import java.text.SimpleDateFormat;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Owner-only consolidated gross sales: cloud DAILY reports per branch, with
 * local historical receipts used ONLY on dates without a cloud DAILY report.
 *
 * Never add a local sale to a cloud sale on the same date: Owner's phone may
 * have mirrored that cloud order, which would double count revenue.
 * Older device-only receipts on OTHER phones cannot be inferred here.
 */
final class OwnerCashflow {
  private final MainActivity host;
  private final FirebaseFirestore db;
  private final BranchAccounts accounts;
  private String subscriptionKey = "", selectedBranchId = "";
  private boolean listLoaded = false;
  private String loadError = "";
  private ListenerRegistration branchListener;
  private final ArrayList<ListenerRegistration> dayListeners = new ArrayList<>();
  private final ArrayList<BranchRow> rows = new ArrayList<>();
  private int detailPeriod=0; // 0 daily, 1 Monday-Sunday, 2 monthly

  static final class Day {
    long sales, cash, qr, transactions, unknown;
    boolean cloud,hasLocalSupplement;
    Day(){}
    Day(long s,long c,long q,long t,boolean isCloud){
      sales=s;cash=c;qr=q;transactions=t;cloud=isCloud;
      unknown=Math.max(0,s-c-q);
    }
    void add(Day other){
      sales+=other.sales;cash+=other.cash;qr+=other.qr;
      transactions+=other.transactions;unknown+=other.unknown;
    }
  }
  static final class BranchRow {
    final String id,name,status;
    final boolean archived;
    final TreeMap<String,Day> remote = new TreeMap<>();
    TreeMap<String,Day> local = new TreeMap<>();
    TreeMap<String,Day> legacyOnly = new TreeMap<>();
    boolean seen=false,cache=false;
    int copiedLegacySales=0;
    boolean hasCopiedLocalData=false;
    BranchRow(String id,String name,String status,boolean archived){
      this.id=id;this.name=name;this.status=status;this.archived=archived;
    }
    TreeMap<String,Day> combined(){
      // The old version replaced a whole local day with the cloud day.
      // When some pre-LIVE QR receipts shared that date, their QR revenue
      // disappeared. Keep only the pre-LIVE receipts without a liveOrderId
      // alongside cloud totals; cloud-synced orders remain counted ONCE.
      TreeMap<String,Day> merged=new TreeMap<>(local);
      for(Map.Entry<String,Day> entry:remote.entrySet()){
        Day src=entry.getValue();
        Day day=new Day(src.sales,src.cash,src.qr,src.transactions,true);
        Day legacy=legacyOnly.get(entry.getKey());
        if(legacy!=null){
          day.add(legacy);
          day.hasLocalSupplement=true;
        }
        merged.put(entry.getKey(),day);
      }
      return merged;
    }
    Day totals(){
      Day total=new Day();
      for(Day d:combined().values())total.add(d);
      return total;
    }
    boolean hasHistoricalFallback(){
      for(String day:local.keySet())if(!remote.containsKey(day))return true;
      for(String day:legacyOnly.keySet())if(remote.containsKey(day))return true;
      return false;
    }
  }
  OwnerCashflow(MainActivity activity){
    host=activity;db=activity.firestoreForStaff();accounts=activity.branchAccounts;
  }
  void stop(){
    if(branchListener!=null){branchListener.remove();branchListener=null;}
    for(ListenerRegistration l:dayListeners)l.remove();
    dayListeners.clear();rows.clear();subscriptionKey="";
    listLoaded=false;loadError="";selectedBranchId="";
  }
  private boolean inBranchDetail(){
    return host.activePage==17||host.activePage==19;
  }
  /** Inclusive date range: the same interval drives sale cards and Closing. */
  private String[] detailRange(){
    String day=host.selectedCashDay;
    if(day==null||!day.matches("\\d{4}-\\d{2}-\\d{2}"))day=host.date();
    if(detailPeriod==0)return new String[]{day,day};
    if(detailPeriod==2)return new String[]{day.substring(0,7)+"-01",day.substring(0,7)+"-31"};
    try{
      SimpleDateFormat iso=new SimpleDateFormat("yyyy-MM-dd",Locale.US);
      iso.setLenient(false);
      Calendar week=Calendar.getInstance();week.setTime(iso.parse(day));
      int back=(week.get(Calendar.DAY_OF_WEEK)+5)%7;
      week.add(Calendar.DAY_OF_MONTH,-back);
      String from=iso.format(week.getTime());
      week.add(Calendar.DAY_OF_MONTH,6);
      return new String[]{from,iso.format(week.getTime())};
    }catch(Exception ignored){return new String[]{day,day};}
  }
  private String detailPeriodLabel(){
    String[] range=detailRange();
    if(detailPeriod==0)return range[0];
    if(detailPeriod==1)return "Minggu "+range[0]+" hingga "+range[1];
    return host.monthLabel(range[0].substring(0,7));
  }
  String start(){
    if(host.activePage==3)return overviewRange()[0];
    if(inBranchDetail())return detailRange()[0];
    return host.cashDailyMode?host.selectedCashDay:host.selectedMonth+"-01";
  }
  String end(){
    if(host.activePage==3)return overviewRange()[1];
    if(inBranchDetail())return detailRange()[1];
    return host.cashDailyMode?host.selectedCashDay:host.selectedMonth+"-31";
  }
  String period(){
    if(inBranchDetail())return detailPeriodLabel();
    return host.cashDailyMode?host.selectedCashDay:host.monthLabel(host.selectedMonth);
  }
  static String rm(long cents){
    return String.format(Locale.US,"RM %,.2f",cents/100.0);
  }
  long value(DocumentSnapshot d,String field){
    Long v=d.getLong(field);return v==null?0:v;
  }
  void refresh(){
    String current=selectedBranchId;
    stop();selectedBranchId=current;
    ensureLoaded();
  }
  void openArchivedBranchReport(String id){
    if(!accounts.owner())return;
    selectedBranchId=id;
    detailPeriod=2;
    host.cashDailyMode=false;
    host.activePage=19;
    host.draw();
  }
  /** Closing expenses are synced as audit records, not assumed to be complete profit. */
  void showCloudClosingHistory(String id){
    if(!accounts.owner())return;
    final String from=start(),to=end();
    db.collection("workspaces").document(accounts.ownerUid())
      .collection("branches").document(id).collection("liveSessions")
      .whereGreaterThanOrEqualTo(FieldPath.documentId(),from)
      .whereLessThanOrEqualTo(FieldPath.documentId(),to)
      .get(com.google.firebase.firestore.Source.SERVER)
      .addOnSuccessListener(snapshot->{
        StringBuilder report=new StringBuilder();int records=0;long allExpenses=0;
        for(DocumentSnapshot doc:snapshot.getDocuments()){
          if(Boolean.TRUE.equals(doc.getBoolean("open")))continue;
          records++;
          Long closing=doc.getLong("closing"),spent=doc.getLong("expenseTotal");
          long expense=spent==null?0:spent;allExpenses+=expense;
          report.append(doc.getId()).append("\n")
            .append("Baki tunai: ").append(closing==null?"—":rm(closing)).append("\n")
            .append("Duit keluar: ").append(spent==null?"Tiada rekod lama":rm(expense)).append("\n");
          Object lines=doc.get("expenses");
          if(lines instanceof List)for(Object line:(List<?>)lines){
            if(!(line instanceof Map))continue;
            Map<?,?> item=(Map<?,?>)line;
            Object amount=item.get("amount"),category=item.get("category");
            if(amount instanceof Number)
              report.append("  ").append(category==null?"Belanja":category)
                .append(": ").append(rm(((Number)amount).longValue())).append("\n");
          }
          String note=doc.getString("closingRemark");
          if(note!=null&&!note.isEmpty())report.append("Remark: ").append(note).append("\n");
          report.append("Ditutup oleh: ")
            .append(doc.getString("closedByEmail")==null?"Owner":doc.getString("closedByEmail"))
            .append("\n\n");
        }
        if(records==0)report.append("Tiada sesi Closing Cloud untuk tempoh ini.");
        else report.append("JUMLAH DUIT KELUAR DIREKOD: ").append(rm(allExpenses));
        host.darkBuilder().setTitle("REKOD CLOSING · "+records)
          .setMessage(report.toString()).setPositiveButton("TUTUP",null).show();
      }).addOnFailureListener(e->host.message("Gagal semak Closing Cloud: "+e.getMessage()));
  }
  void ensureLoaded(){
    if(!accounts.owner())return;
    final String uid=accounts.ownerUid();
    final String from=start(),to=end(),scope=uid+":"+from+":"+to;
    if(scope.equals(subscriptionKey)&&branchListener!=null)return;
    String previousSelection=selectedBranchId;
    stop();selectedBranchId=previousSelection;subscriptionKey=scope;
    branchListener=db.collection("workspaces").document(uid).collection("branches")
      .addSnapshotListener((results,error)->{
        if(!scope.equals(subscriptionKey)||!accounts.owner()||
          !uid.equals(accounts.ownerUid()))return;
        if(error!=null){
          loadError="Gagal baca semua branch: "+error.getMessage();
          listLoaded=true;redrawIfVisible();return;
        }
        if(results==null)return;
        for(ListenerRegistration l:dayListeners)l.remove();
        dayListeners.clear();rows.clear();
        listLoaded=true;loadError="";
        boolean originalMainExists=false;
        for(QueryDocumentSnapshot branch:results){
          if(BranchAccounts.LEGACY_BRANCH.equals(branch.getId()))
            originalMainExists=true;
        }
        for(QueryDocumentSnapshot branch:results){
          String name=branch.getString("name");
          if(name==null||name.trim().isEmpty())name="Branch "+branch.getId();
          String status=branch.getString("operatingStatus");
          boolean archived=Boolean.TRUE.equals(branch.getBoolean("archived"));
          BranchRow row=new BranchRow(branch.getId(),name,
            archived?"ARKIB · REKOD LAMA":BranchAccounts.operatingLabel(status),archived);
          if(!BranchAccounts.LEGACY_BRANCH.equals(row.id)){
            BranchDataAudit.Result audit=BranchDataAudit.compare(
              host.getPreferences(0),
              host.getSharedPreferences("warisan_branch_"+row.id,0));
            row.hasCopiedLocalData=audit.proven;
            row.copiedLegacySales=audit.copiedSales;
          }
          row.local=readLocalDays(row.id,from,to,false,originalMainExists);
          row.legacyOnly=readLocalDays(row.id,from,to,true,originalMainExists);
          rows.add(row);
          ListenerRegistration listener=branch.getReference().collection("daily")
            .whereGreaterThanOrEqualTo(FieldPath.documentId(),from)
            .whereLessThanOrEqualTo(FieldPath.documentId(),to)
            .addSnapshotListener((days,e)->{
              if(!scope.equals(subscriptionKey)||!rows.contains(row))return;
              if(e!=null){
                // Do NOT pretend missing cloud data equals zero sales.
                loadError="Gagal baca jualan "+row.name+": "+e.getMessage();
                row.seen=false;redrawIfVisible();return;
              }
              if(days==null)return;
              row.remote.clear();
              row.cache=days.getMetadata().isFromCache();
              for(DocumentSnapshot d:days.getDocuments()){
                row.remote.put(d.getId(),new Day(value(d,"sales"),value(d,"cash"),
                  value(d,"qr"),value(d,"transactions"),true));
              }
              row.seen=true;
              redrawIfVisible();
            });
          dayListeners.add(listener);
        }
        redrawIfVisible();
      });
  }
  TreeMap<String,Day> readLocalDays(String branchId,String from,String to,
      boolean legacyOnly,boolean originalMainIncluded){
    TreeMap<String,Day> result=new TreeMap<>();
    boolean isOriginal=BranchAccounts.LEGACY_BRANCH.equals(branchId);
    SharedPreferences p=isOriginal?host.getPreferences(0):
      host.getSharedPreferences("warisan_branch_"+branchId,0);
    SharedPreferences source=host.getPreferences(0);
    // Only suppress duplicates when the original Main Branch is ALSO
    // represented in this overall report. Never silently drop historical
    // sales when its source branch is absent.
    boolean ignoreExactCopies=false;
    Map<String,Integer> remainingCopies=java.util.Collections.emptyMap();
    if(originalMainIncluded&&!isOriginal){
      BranchDataAudit.Result audit=BranchDataAudit.compare(source,p);
      if(audit.proven){
        ignoreExactCopies=true;
        remainingCopies=BranchDataAudit.frequencies(
          BranchDataAudit.ledger(source,"stock_sales"));
      }
    }
    try{
      JSONArray sales=new JSONArray(p.getString("stock_sales","[]"));
      for(int i=0;i<sales.length();i++){
        JSONObject receipt=sales.optJSONObject(i);
        if(receipt==null||receipt.optBoolean("refunded",false))continue;
        if(ignoreExactCopies){
          String sign=BranchDataAudit.signature(receipt);
          int copies=remainingCopies.containsKey(sign)?
            remainingCopies.get(sign):0;
          if(copies>0){
            remainingCopies.put(sign,copies-1);
            continue; // Proven historical copy; its source remains counted.
          }
        }
        // Only pre-LIVE receipts may supplement a day with cloud totals.
        if(legacyOnly&&!receipt.optString("liveOrderId","").isEmpty())continue;
        String day=host.entryDay(receipt);
        if(day.compareTo(from)<0||day.compareTo(to)>0)continue;
        long value=host.saleTotal(receipt);
        Day d=result.get(day);
        if(d==null){d=new Day();result.put(day,d);}
        d.sales+=value;d.transactions++;
        int kind=host.paymentKind(receipt); // QR/Bank/TnG/Touch/Online as in old POS
        if(kind==1)d.cash+=value;
        else if(kind==2)d.qr+=value;
        else d.unknown+=value;
      }
    }catch(Exception ignored){
      // Never erase or modify the old POS preferences on a read failure.
    }
    // Very old Warisan POS saved only day totals, not per-sale receipts.
    // Those totals cannot safely be supplemented into an existing cloud day
    // because the underlying order IDs/methods are unavailable.
    if(!legacyOnly)for(String k:p.getAll().keySet()){
      if(!k.startsWith("sales_")||k.length()!=16)continue;
      String day=k.substring(6);
      if(day.compareTo(from)<0||day.compareTo(to)>0)continue;
      // The former signup migration also copied old sales_YYYY-MM-DD
      // summary keys. Do not count them twice when source+clone match.
      if(ignoreExactCopies&&source.contains(k)&&
        source.getInt(k,0)==p.getInt(k,0))continue;
      if(!result.containsKey(day))
        result.put(day,new Day(p.getInt(k,0),0,0,0,false));
    }
    return result;
  }
  boolean ready(){
    if(!listLoaded||!loadError.isEmpty())return false;
    for(BranchRow row:rows)if(!row.seen)return false;
    return true;
  }
  void redrawIfVisible(){
    if(host.activePage==3||host.activePage==16||host.activePage==17||host.activePage==19||host.activePage==21)
      host.draw();
  }
  int copiedLegacySaleCount(){
    int copies=0;
    for(BranchRow row:rows)copies+=row.copiedLegacySales;
    return copies;
  }
  boolean hasCopiedLocalBranchData(){
    for(BranchRow row:rows)if(row.hasCopiedLocalData)return true;
    return false;
  }
  void duplicatedDataWarning(){
    if(!hasCopiedLocalBranchData())return;
    boolean hasOriginal=false;
    for(BranchRow row:rows)
      if(BranchAccounts.LEGACY_BRANCH.equals(row.id))hasOriginal=true;
    host.add(host.body,host.text(
      hasOriginal?
        "AMARAN: Salinan rekod lama Branch Utama dikesan dalam cawangan tambahan. "+
        "Resit tempatan yang sama telah dikecualikan daripada pengiraan berganda. "+
        "Rekod Cloud dan stok masih perlu diaudit.":
        "AMARAN: Data tempatan yang sepadan dengan Branch Utama dikesan, "+
        "tetapi dokumen cawangan asal tiada dalam senarai. "+
        "Jumlah jualan belum boleh dianggap tepat; jangan padam atau pulihkan backup.",
      12,host.gold,true),-1,-2);
    host.gap(host.body,8);
    host.action("🔎  AUDIT DATA CAWANGAN (BACA SAHAJA)",
      ()->BranchDataAudit.show(host));
  }
  Day overall(){
    Day all=new Day();
    for(BranchRow row:rows){
      if(row.archived)continue; // Active dashboard excludes permanently closed branches.
      Day one=row.totals();
      all.add(one);
    }
    return all;
  }
  Day overallOn(String selectedDay){
    Day all=new Day();
    for(BranchRow row:rows){
      if(row.archived)continue;
      Day one=row.combined().get(selectedDay);
      if(one!=null)all.add(one);
    }
    return all;
  }
  void modeSelector(){
    LinearLayout mode=host.row();
    android.widget.TextView daily=host.chip("HARIAN",
      host.cashDailyMode?host.gold:0xff294563,host.cashDailyMode?0xff17202c:android.graphics.Color.WHITE);
    android.widget.TextView monthly=host.chip("BULANAN",
      host.cashDailyMode?0xff294563:host.gold,host.cashDailyMode?android.graphics.Color.WHITE:0xff17202c);
    daily.setGravity(android.view.Gravity.CENTER);monthly.setGravity(android.view.Gravity.CENTER);
    mode.addView(daily,new LinearLayout.LayoutParams(0,host.dp(42),1));
    LinearLayout.LayoutParams m=new LinearLayout.LayoutParams(0,host.dp(42),1);
    m.leftMargin=host.dp(8);mode.addView(monthly,m);
    host.add(host.body,mode,-1,-2);host.gap(host.body,8);
    daily.setOnClickListener(v->{host.cashDailyMode=true;host.draw();});
    monthly.setOnClickListener(v->{host.cashDailyMode=false;host.draw();});
    if(host.cashDailyMode)
      host.action("Tarikh: "+host.selectedCashDay+"  ▼",()->host.chooseCashDay());
    else host.action("Bulan: "+host.monthLabel(host.selectedMonth)+"  ▼",()->host.chooseMonth());
  }
  void dataMessage(){
    if(!loadError.isEmpty())
      host.add(host.body,host.text(loadError,12,0xffff6b6b,true),-1,-2);
    else if(!ready())
      host.add(host.body,host.text("Memuatkan laporan semua branch dari Firebase...",12,host.muted,false),-1,-2);
    else {
      boolean cached=false,local=false;
      for(BranchRow row:rows){cached|=row.cache;local|=row.hasHistoricalFallback();}
      host.add(host.body,host.text(
        (cached?"Sebahagian angka daripada cache. Sambung internet untuk sahkan semula. ":"")+
        (local?"Termasuk rekod lama daripada telefon Owner pada tarikh yang belum ada data Cloud. ":"")+
        "Rekod lama sebelum Live dipaparkan bersama transaksi Cloud tanpa mengira resit Live dua kali. "+
        "Rekod yang hanya ada pada telefon lain mungkin belum diselaraskan. "+
        "Bayaran tanpa kaedah jelas ditunjukkan sebagai BELUM DIKELASKAN, bukan QR atau Tunai. "+
        "Untung bersih memerlukan kos setiap branch; angka ini jualan kasar.",
        11,host.muted,false),-1,-2);
    }
  }
  private int salesWindow=0;
  private String salesBranchId="";
  private String[] overviewRange(){
    String day=host.selectedCashDay;
    if(day==null||!day.matches("\\d{4}-\\d{2}-\\d{2}"))day=host.date();
    if(salesWindow==1)return new String[]{SataySalesSeries.move(day,-6),day};
    if(salesWindow==2){
      String first=day.substring(0,7)+"-01";
      Calendar c=host.calendarDay(first);c.add(Calendar.MONTH,1);
      return new String[]{first,SataySalesSeries.move(new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(c.getTime()),-1)};
    }
    return new String[]{day,day};
  }
  private String tr(String english,String malay){return host.english()?english:malay;}
  private LinearLayout salesCard(){
    LinearLayout card=host.col();card.setPadding(host.dp(14),host.dp(14),host.dp(14),host.dp(14));
    card.setBackground(host.borderedCard(false,18));return card;
  }
  private void salesLine(LinearLayout card,String name,String value,int color,int size){
    LinearLayout line=host.row();
    line.addView(host.text(name,size,host.ink,true),new LinearLayout.LayoutParams(0,-2,1));
    TextView amount=host.text(value,size,color,true);amount.setPadding(host.dp(5),0,0,0);
    host.add(line,amount,-2,-2);host.add(card,line,-1,-2);
  }
  private void finishSalesCard(LinearLayout card){host.add(host.body,card,-1,-2);host.gap(host.body,12);}
  private void openSalesBranch(BranchRow branch){
    selectedBranchId=branch.id;
    // The existing branch report has a calendar week, not a trailing week.
    detailPeriod=salesWindow==2?2:0;
    host.cashDailyMode=detailPeriod==0;host.activePage=17;host.draw();
  }
  private TreeMap<String,Day> dashboardDays(List<BranchRow> branches,String from,String to){
    TreeMap<String,Day> result=new TreeMap<>();
    for(BranchRow branch:branches)for(Map.Entry<String,Day> e:branch.combined().entrySet()){
      String date=e.getKey();if(date.compareTo(from)<0||date.compareTo(to)>0)continue;
      Day src=e.getValue(),daily=result.get(date);
      if(daily==null){daily=new Day();result.put(date,daily);}
      long[] p=SataySalesSeries.parts(src.sales,src.cash,src.qr);
      daily.add(new Day(p[0]+p[1]+p[2],p[0],p[1],src.transactions,src.cloud));
    }
    return result;
  }
  private Day dashboardTotal(Map<String,Day> days){
    Day total=new Day();for(Day day:days.values())total.add(day);return total;
  }
  void drawOverview(){
    if(!accounts.owner()){host.heading("Akses Owner","Laporan semua cawangan hanya untuk Owner.");return;}
    host.heading(tr("Sales","Penjualan"),tr("Track payments and shop performance.","Pantau jualan dan cara pelanggan bayar."));
    final String[] range=overviewRange();
    final String from=range[0],to=range[1];
    ensureLoaded();
    final ArrayList<BranchRow> branches=new ArrayList<>();
    BranchRow picked=null;
    for(BranchRow b:rows){
      if(b.archived)continue;
      branches.add(b);if(b.id.equals(salesBranchId))picked=b;
    }
    final BranchRow filtered=picked;
    final ArrayList<BranchRow> scope=new ArrayList<>();
    if(filtered!=null)scope.add(filtered);else scope.addAll(branches);
    host.action((filtered==null?tr("All branches","Semua cawangan"):filtered.name)+"  ▼",()->{
      String[] labels=new String[branches.size()+1];labels[0]=tr("All branches","Semua cawangan");
      for(int i=0;i<branches.size();i++)labels[i+1]=branches.get(i).name;
      host.darkBuilder().setTitle(tr("Select branch","Pilih cawangan")).setItems(labels,(d,i)->{
        salesBranchId=i==0?"":branches.get(i-1).id;host.draw();
      }).setNegativeButton(tr("Close","Tutup"),null).show();
    });
    LinearLayout tabs=host.row();
    String[] periods={tr("Today","Hari ini"),tr("7 days","7 hari"),tr("This month","Bulan ini")};
    for(int i=0;i<periods.length;i++){
      final int index=i;
      TextView tab=host.chip(periods[i],i==salesWindow?host.gold:host.surfaceAlt,
        i==salesWindow?host.onPrimary:host.ink);
      tab.setGravity(Gravity.CENTER);
      LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,host.dp(43),1);
      if(i>0)params.leftMargin=host.dp(6);tabs.addView(tab,params);
      tab.setOnClickListener(v->{salesWindow=index;host.selectedCashDay=host.date();
        host.selectedMonth=host.selectedCashDay.substring(0,7);host.draw();});
    }
    host.add(host.body,tabs,-1,-2);host.gap(host.body,8);
    final String day=host.selectedCashDay;
    String label=from.equals(to)?from:from+" – "+to;
    host.action(label+"  ▾",()->host.pickDay(tr("Select sales date","Pilih tarikh jualan"),day,value->{
      host.selectedCashDay=value;host.selectedMonth=value.substring(0,7);host.draw();
    }));
    if(!ready()){dataMessage();return;}
    duplicatedDataWarning();
    TreeMap<String,Day> days=dashboardDays(scope,from,to);
    Day total=dashboardTotal(days);
    final long[] split=SataySalesSeries.parts(total.sales,total.cash,total.qr);
    final int[] colors={SataySalesCharts.cash(host),SataySalesCharts.qr(host),SataySalesCharts.other(host)};
    String[] methods={tr("Cash","Tunai"),"QR / DuitNow",tr("Unclassified","Belum dikelaskan")};
    LinearLayout summary=salesCard();
    host.add(summary,host.text(tr("TOTAL SALES","JUMLAH JUALAN"),13,host.gold,true),-1,-2);
    host.gap(summary,5);
    host.add(summary,host.text(rm(total.sales),30,host.ink,true),-1,-2);
    host.gap(summary,5);host.add(summary,host.text(tr("Received sales","Jualan diterima"),12,host.muted,false),-1,-2);
    LinearLayout circle=host.row(),legend=host.col();
    SataySalesCharts donut=new SataySalesCharts(host,split,rm(total.sales));
    donut.setContentDescription(tr("Payment breakdown","Pecahan bayaran"));
    circle.addView(donut,new LinearLayout.LayoutParams(0,host.dp(143),.88f));
    circle.addView(legend,new LinearLayout.LayoutParams(0,-2,1.12f));
    for(int i=0;i<3;i++){
      if(i==2&&split[i]==0)continue;
      String pct=total.sales<=0?"":String.format(Locale.US,"  %.0f%%",100d*split[i]/total.sales);
      host.add(legend,host.text("● "+methods[i]+pct,12,colors[i],true),-1,-2);
      TextView amount=host.text(rm(split[i]),17,host.ink,true);
      if(i==1){amount.setContentDescription("QR / DuitNow · "+rm(split[i]));amount.setOnClickListener(v->showQrHistory(filtered,from,to));}
      host.add(legend,amount,-1,-2);host.gap(legend,8);
    }
    host.add(summary,circle,-1,-2);
    host.add(summary,host.text(split[2]>0?tr("Cash + QR + unclassified = total","Tunai + QR + belum dikelaskan = jumlah"):
      tr("Cash + QR = total sales","Tunai + QR = jumlah jualan"),11,host.muted,false),-1,-2);
    finishSalesCard(summary);

    LinearLayout graph=salesCard();
    host.add(graph,host.text(tr("Sales by day","Jualan ikut hari"),19,host.ink,true),-1,-2);
    host.gap(graph,5);
    LinearLayout key=host.row();
    for(int i=0;i<3;i++)if(i<2||split[i]>0){
      TextView k=host.text("● "+methods[i],11,colors[i],true);k.setPadding(0,0,host.dp(9),0);host.add(key,k,-2,-2);
    }
    host.add(graph,key,-1,-2);
    List<String> dates=SataySalesSeries.days(from,to);
    SataySalesCharts chart=new SataySalesCharts(host,dates,days);
    StringBuilder dayAmounts=new StringBuilder();
    for(String date:dates){Day value=days.get(date);dayAmounts.append(date).append(" · ").append(rm(value==null?0:value.sales)).append("\n");}
    chart.setContentDescription(tr("Daily sales; tap for amounts","Jualan harian; tekan untuk jumlah"));
    chart.setOnClickListener(v->host.darkBuilder().setTitle(tr("Sales by day","Jualan ikut hari"))
      .setMessage(dayAmounts.toString()).setPositiveButton(tr("Close","Tutup"),null).show());
    host.add(graph,chart,-1,172);finishSalesCard(graph);

    LinearLayout numbers=host.row();
    host.metric(numbers,tr("PAID RECEIPTS","RESIT DIBAYAR"),String.valueOf(total.transactions),host.gold,null);
    host.metric(numbers,tr("AVERAGE RECEIPT","PURATA SETIAP RESIT"),
      total.transactions==0?"—":rm(Math.round(total.sales/(double)total.transactions)),host.ink,null);
    host.add(host.body,numbers,-1,-2);host.gap(host.body,13);

    LinearLayout insights=salesCard();
    host.add(insights,host.text(tr("Smart Insights · Owner","Ringkasan Pintar · Owner"),18,host.ink,true),-1,-2);
    host.gap(insights,7);
    host.add(insights,host.text(tr("Local sales trends and stock suggestions for ","Trend jualan tempatan dan cadangan stok untuk ")+
      accounts.branchName(),12,host.muted,false),-1,-2);
    host.surfacePressFeedback(insights,18);insights.setOnClickListener(v->new SatayOwnerInsightsPanel(host).show());
    finishSalesCard(insights);

    LinearLayout branchesCard=salesCard();
    host.add(branchesCard,host.text(tr("Sales by branch","Jualan ikut cawangan"),18,host.ink,true),-1,-2);
    host.gap(branchesCard,9);
    if(scope.isEmpty())host.add(branchesCard,host.text(tr("No active branches","Tiada cawangan aktif"),12,host.muted,false),-1,-2);
    for(BranchRow b:scope){
      Day slice=dashboardTotal(dashboardDays(java.util.Collections.singletonList(b),from,to));
      LinearLayout branchLine=host.col();salesLine(branchLine,b.name,rm(slice.sales)+" ›",host.gold,14);
      host.add(branchLine,host.text(b.status,10,host.muted,false),-1,-2);
      android.widget.ProgressBar bar=new android.widget.ProgressBar(host,null,android.R.attr.progressBarStyleHorizontal);
      bar.setMax(1000);bar.setProgress(total.sales==0?0:(int)Math.round(1000.0*slice.sales/total.sales));
      bar.setProgressTintList(android.content.res.ColorStateList.valueOf(colors[0]));
      bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(host.surfaceAlt));
      host.add(branchLine,bar,-1,11);host.gap(branchLine,9);
      host.surfacePressFeedback(branchLine,10);branchLine.setOnClickListener(v->openSalesBranch(b));
      host.add(branchesCard,branchLine,-1,-2);
    }
    finishSalesCard(branchesCard);
    if(filtered==null||filtered.id.equals(accounts.branchId())){
      LinearLayout items=salesCard();
      host.add(items,host.text(tr("Sales by item","Jualan ikut barang"),18,host.ink,true),-1,-2);
      host.gap(items,5);host.add(items,host.text(tr("Recorded on this phone · ","Direkod pada telefon ini · ")+accounts.branchName(),11,host.muted,false),-1,-2);
      int[] units=host.soldNetBetween(from,to);boolean hasItems=false;
      for(int i=0;i<Math.min(units.length,host.names.length);i++)if(units[i]>0){
        hasItems=true;host.gap(items,9);
        salesLine(items,host.names[i],units[i]+" unit",colors[i%3],14);
      }
      if(!hasItems){host.gap(items,8);host.add(items,host.text(tr("No items sold in this period","Tiada barang terjual dalam tempoh ini"),12,host.muted,false),-1,-2);}
      finishSalesCard(items);

      int cost=host.productCostBetween(from,to),expenses=0;
      for(String date:dates)expenses+=host.operatingExpenseTotal(date,true);
      int localTotal=host.saleTotalBetween(from,to),profit=localTotal-cost-expenses;
      LinearLayout earnings=salesCard();
      host.add(earnings,host.text(tr("Local profit estimate","Anggaran untung tempatan"),18,host.ink,true),-1,-2);
      host.gap(earnings,6);
      host.add(earnings,host.text(rm(profit),24,host.profitColor(profit),true),-1,-2);
      host.gap(earnings,6);
      host.add(earnings,host.text(tr("Local sales ","Jualan tempatan ")+rm(localTotal)+
        tr(" · Recorded costs "," · Kos direkod ")+rm((long)cost+expenses),12,host.muted,false),-1,-2);
      finishSalesCard(earnings);
    }
    host.action(tr("View details  ›","Lihat Butiran  ›"),()->showSalesTransactions(scope,from,to));
    host.action(tr("Opening / Closing · ","Buka / Tutup sesi · ")+accounts.branchName(),()->{
      selectedBranchId=accounts.branchId();detailPeriod=0;host.activePage=17;host.draw();
    });
    host.action(tr("Full monthly report  ›","Laporan bulanan penuh  ›"),()->{
      host.cashDailyMode=false;host.activePage=21;host.draw();
    });
    host.action(tr("Supplier payments","Bayaran pembekal"),()->host.supplierHub());
    host.action(tr("Supplier payment history","Sejarah bayaran pembekal"),()->host.supplierAllHistory());
    dataMessage();
  }
  private static final class SalesReceipt {
    final String id, branch, date, clock, method, items;
    final long total;
    SalesReceipt(String id,String branch,String date,String clock,String method,long total,String items){
      this.id=id;this.branch=branch;this.date=date;this.clock=clock;this.method=method;
      this.total=total;this.items=items;
    }
  }
  private String itemQuantities(JSONArray qty,boolean activeBranch){
    if(qty==null)return "";
    StringBuilder sb=new StringBuilder();
    for(int i=0;i<qty.length();i++){
      long count=qty.optLong(i);if(count<=0)continue;
      if(sb.length()>0)sb.append('\n');
      sb.append(count).append(" × ").append(activeBranch&&i<host.names.length?
        host.names[i]:tr("Menu item ","Item menu ")+(i+1));
    }
    return sb.toString();
  }
  private void showSalesTransactions(List<BranchRow> scope,String from,String to){
    if(!accounts.owner())return;
    final String uid=accounts.ownerUid();
    ArrayList<BranchRow> branches=new ArrayList<>(scope);
    if(branches.isEmpty()){renderSalesTransactions(branches,from,to,null,false);return;}
    ArrayList<Task<QuerySnapshot>> queries=new ArrayList<>();
    for(BranchRow branch:branches)queries.add(db.collection("workspaces").document(uid)
      .collection("branches").document(branch.id).collection("liveOrders")
      .whereGreaterThanOrEqualTo("day",from).whereLessThanOrEqualTo("day",to)
      .get(com.google.firebase.firestore.Source.SERVER));
    host.message(tr("Loading receipts…","Memuatkan resit…"));
    Tasks.whenAllSuccess(queries).addOnSuccessListener(results->{
      if(accounts.owner()&&uid.equals(accounts.ownerUid())&&host.activePage==3)
        renderSalesTransactions(branches,from,to,results,false);
    }).addOnFailureListener(error->{
      if(accounts.owner()&&uid.equals(accounts.ownerUid())&&host.activePage==3)
        renderSalesTransactions(branches,from,to,null,true);
    });
  }
  private void renderSalesTransactions(List<BranchRow> branches,String from,String to,
      List<Object> remote,boolean offline){
    ArrayList<SalesReceipt> receipts=new ArrayList<>();
    Set<String> cloudIds=new HashSet<>();
    final String active=accounts.branchId();
    if(remote!=null)for(int i=0;i<remote.size();i++){
      BranchRow branch=branches.get(i);
      for(DocumentSnapshot doc:((QuerySnapshot)remote.get(i)).getDocuments()){
        String id=doc.getId(),day=doc.getString("day");
        cloudIds.add(branch.id+"/"+id);
        if(!"PAID".equals(doc.getString("status"))||day==null)continue;
        Long amount=doc.getLong("total"),number=doc.getLong("receiptNo");if(amount==null)continue;
        com.google.firebase.Timestamp stamp=doc.getTimestamp("paidAt");
        String clock=stamp==null?"":new SimpleDateFormat("HH:mm:ss",Locale.US).format(stamp.toDate());
        String method=doc.getString("method");
        Object q=doc.get("qty");
        receipts.add(new SalesReceipt(number!=null&&number>0?"#"+number:"#"+id.substring(0,Math.min(8,id.length())),
          branch.name,day,clock,method==null?tr("Unclassified","Belum dikelaskan"):method,
          amount,itemQuantities(q instanceof List?new JSONArray((List<?>)q):null,branch.id.equals(active))));
      }
    }
    boolean originalIncluded=false;
    for(BranchRow branch:rows)originalIncluded|=BranchAccounts.LEGACY_BRANCH.equals(branch.id);
    for(BranchRow branch:branches){
      SharedPreferences original=host.getPreferences(0);
      SharedPreferences pref=BranchAccounts.LEGACY_BRANCH.equals(branch.id)?original:
        host.getSharedPreferences("warisan_branch_"+branch.id,0);
      Map<String,Integer> copied=new HashMap<>();
      if(originalIncluded&&branch.hasCopiedLocalData)
        copied.putAll(BranchDataAudit.frequencies(BranchDataAudit.ledger(original,"stock_sales")));
      JSONArray local;
      try{local=new JSONArray(pref.getString("stock_sales","[]"));}catch(Exception error){continue;}
      for(int i=0;i<local.length();i++){
        JSONObject sale=local.optJSONObject(i);
        if(sale==null||sale.optBoolean("refunded",false))continue;
        if(!copied.isEmpty()){
          String key=BranchDataAudit.signature(sale);Integer matches=copied.get(key);
          if(matches!=null&&matches>0){copied.put(key,matches-1);continue;}
        }
        String day=host.entryDay(sale),cloud=sale.optString("liveOrderId","");
        if(day.compareTo(from)<0||day.compareTo(to)>0)continue;
        if(!cloud.isEmpty()&&(cloudIds.contains(branch.id+"/"+cloud)||!cloudIds.add(branch.id+"/"+cloud)))continue;
        String clock=sale.optString("time","");
        if(clock.length()>=16)clock=clock.substring(11);
        String method=sale.optString("method",sale.optString("paymentMethod",tr("Unclassified","Belum dikelaskan")));
        int no=sale.optInt("order",-1);
        receipts.add(new SalesReceipt(no>0?"#"+no:"#"+(i+1),branch.name,day,clock,method,
          host.saleTotal(sale),itemQuantities(sale.optJSONArray("qty"),branch.id.equals(active))));
      }
    }
    receipts.sort((a,b)->{int d=b.date.compareTo(a.date);return d!=0?d:b.clock.compareTo(a.clock);});
    android.widget.ScrollView scroll=new android.widget.ScrollView(host);
    LinearLayout content=host.col();content.setPadding(host.dp(13),host.dp(9),host.dp(13),host.dp(14));
    content.setBackgroundColor(host.cream);scroll.addView(content);
    host.add(content,host.text(from.equals(to)?from:from+" – "+to,13,host.muted,true),-1,-2);
    host.gap(content,10);
    host.add(content,host.text(tr("Recent paid transactions","Transaksi dibayar terkini"),16,host.ink,true),-1,-2);
    if(offline)host.add(content,host.text(tr("Cloud unavailable. Showing only saved phone receipts.","Cloud belum dapat dibaca. Hanya resit pada telefon dipaparkan."),12,host.muted,false),-1,-2);
    if(receipts.isEmpty())host.add(content,host.text(tr("No receipts available for this period.","Tiada resit tersedia bagi tempoh ini."),12,host.muted,false),-1,-2);
    for(int i=0;i<Math.min(100,receipts.size());i++){
      SalesReceipt r=receipts.get(i);LinearLayout box=salesCard();
      String payment=r.method.trim().toLowerCase(Locale.ROOT);
      int color=qrMethod(r.method)?SataySalesCharts.qr(host):
        payment.contains("tunai")||payment.contains("cash")?SataySalesCharts.cash(host):SataySalesCharts.other(host);
      salesLine(box,r.id,rm(r.total),color,15);host.gap(box,6);
      host.add(box,host.text(r.date+" · "+r.clock+" · "+r.method,12,host.muted,false),-1,-2);
      host.add(box,host.text(r.branch,11,host.muted,false),-1,-2);
      host.surfacePressFeedback(box,18);
      box.setOnClickListener(v->host.darkBuilder().setTitle(tr("Receipt ","Resit ")+r.id)
        .setMessage(r.branch+"\n"+r.date+" · "+r.clock+" · "+r.method+"\n\n"+
          (r.items.isEmpty()?tr("Item quantities unavailable","Butiran kuantiti tidak tersedia"):r.items)
          +"\n\n"+tr("Amount received: ","Jumlah diterima: ")+rm(r.total))
        .setPositiveButton(tr("Close","Tutup"),null).show());
      host.gap(content,7);host.add(content,box,-1,-2);
    }
    if(receipts.size()>100)host.add(content,host.text(tr("Latest 100 receipts shown. Select a shorter period for older receipts.",
      "100 resit terkini dipaparkan. Pilih tempoh lebih pendek untuk resit lama."),12,host.muted,false),-1,-2);
    boolean localVisible=false;for(BranchRow b:branches)localVisible|=b.id.equals(active);
    if(localVisible){
      LinearLayout gifts=salesCard();salesLine(gifts,"Giveaway","RM0",SataySalesCharts.other(host),16);
      host.gap(gifts,6);
      host.add(gifts,host.text(tr("Local records · Stock only, not sales","Rekod tempatan · Tolak stok, bukan jualan"),12,host.muted,false),-1,-2);
      Map<String,Long> counts=host.giveawayCounts(from,to);
      if(counts.isEmpty())host.add(gifts,host.text(tr("No giveaways","Tiada giveaway"),12,host.muted,false),-1,-2);
      for(Map.Entry<String,Long> gift:counts.entrySet()){
        host.gap(gifts,6);salesLine(gifts,gift.getKey(),gift.getValue()+" unit",SataySalesCharts.other(host),13);
      }
      host.gap(content,10);host.add(content,gifts,-1,-2);
    }
    final android.app.AlertDialog dialog=host.darkBuilder().setTitle(tr("Sales details","Butiran jualan"))
      .setView(scroll).setPositiveButton(tr("Close","Tutup"),null)
      .setNeutralButton(tr("Closing history","Rekod Closing"),(d,w)->{
        if(branches.size()==1)showCloudClosingHistory(branches.get(0).id);
        else host.closingHistory();
      }).create();
    host.applyDarkReportDialog(dialog);
  }

  TreeMap<String,Day> overallDays(){return overallDays(false);}
  TreeMap<String,Day> overallDays(boolean includeArchived){
    TreeMap<String,Day> byDay=new TreeMap<>();
    for(BranchRow branch:rows){
      if(!includeArchived&&branch.archived)continue;
      for(Map.Entry<String,Day> record:branch.combined().entrySet()){
        Day day=byDay.get(record.getKey());
        if(day==null){day=new Day();byDay.put(record.getKey(),day);}
        day.add(record.getValue());
      }
    }
    return byDay;
  }
  void drawOverallReport(){
    if(!accounts.owner()){
      host.heading("Akses Ditolak","Laporan gabungan hanya untuk Owner.");return;
    }
    host.cashDailyMode=false;
    host.heading("LAPORAN KESELURUHAN · SEMUA BRANCH",
      "Jumlah jualan gabungan dan pecahan setiap branch, tanpa menggandakan resit Live.");
    host.action("‹  KEMBALI KE DUIT",()->{host.activePage=3;host.draw();});
    host.action("Bulan: "+host.monthLabel(host.selectedMonth)+"  ▼",()->host.chooseMonth());
    ensureLoaded();
    if(!ready()){
      dataMessage();
      host.action("↻  CUBA SEMULA",()->refresh());
      return;
    }
    Day total=overall();
    duplicatedDataWarning();
    host.add(host.body,host.text("SEMUA BRANCH · "+period(),12,host.gold,true),-1,-2);
    host.gap(host.body,7);
    LinearLayout summary=host.row();
    host.metric(summary,"JUMLAH JUALAN",rm(total.sales),host.blue,null);
    host.metric(summary,"TRANSAKSI",String.valueOf(total.transactions),host.gold,null);
    host.add(host.body,summary,-1,-2);host.gap(host.body,8);
    LinearLayout methods=host.row();
    host.metric(methods,"TUNAI",rm(total.cash),host.ink,null);
    host.metric(methods,"QR / DUITNOW",rm(total.qr),host.blue,null);
    host.add(host.body,methods,-1,-2);host.gap(host.body,10);
    if(total.unknown>0)
      host.add(host.body,host.text("BAYARAN TIDAK DIKELASKAN: "+rm(total.unknown),
        12,host.gold,true),-1,-2);
    host.add(host.body,host.text("GRAF JUALAN · SEMUA BRANCH",13,host.gold,true),-1,-2);
    host.gap(host.body,7);
    host.add(host.body,new OwnerSalesChart(host,overallDays(),host.selectedMonth),
      -1,host.dp(218));
    host.gap(host.body,11);
    host.action("📄  EXPORT PDF A4 · LAPORAN SEMUA BRANCH",()->{
      // Downloadable monthly history includes archived branches, even though
      // active in-app charts exclude them.
      OwnerOverallReportPdf.print(host,host.selectedMonth,rows,overallDays(true));
    });
    host.add(host.body,host.text("PECAHAN IKUT BRANCH",13,host.gold,true),-1,-2);
    host.gap(host.body,7);
    for(BranchRow branch:rows){
      if(branch.archived)continue;
      Day figure=branch.totals();
      host.action("🏪  "+branch.name+"  ·  "+rm(figure.sales)+
        "  ·  "+figure.transactions+" transaksi",()->{
        selectedBranchId=branch.id;
        host.activePage=19;host.draw();
      });
    }
    host.gap(host.body,7);
    host.add(host.body,host.text("Untung bersih dan kos keseluruhan belum dipaparkan: "+
      "kos pembekal, stok rosak dan operasi setiap branch belum semuanya "+
      "diselaraskan ke Cloud. Jangan anggap jualan kasar sebagai untung.",
      12,host.muted,false),-1,-2);
    host.gap(host.body,8);
    host.add(host.body,host.text("JUALAN MENGIKUT TARIKH · SEMUA BRANCH",13,host.gold,true),-1,-2);
    host.gap(host.body,6);
    for(Map.Entry<String,Day> entry:overallDays().descendingMap().entrySet()){
      Day d=entry.getValue();
      host.add(host.body,host.text(entry.getKey()+"  ·  "+rm(d.sales)+
        "  ·  Tunai "+rm(d.cash)+"  ·  QR "+rm(d.qr),12,host.ink,false),-1,-2);
      host.gap(host.body,4);
    }
    dataMessage();
  }
  void drawBranchList(){
    if(!accounts.owner()){host.heading("Akses ditolak","Owner sahaja.");return;}
    ensureLoaded();
    host.heading("Pilih Branch",period()+" · Tekan nama branch untuk melihat TOTAL SALE masing-masing.");
    if(!loadError.isEmpty()){dataMessage();host.action("↻  Cuba Lagi",()->refresh());return;}
    if(!ready()){dataMessage();return;}
    if(rows.isEmpty()){
      host.add(host.body,host.text("Tiada branch berdaftar untuk Owner.",13,host.muted,false),-1,-2);
      return;
    }
    host.add(host.body,host.text("JUMLAH SEMUA BRANCH: "+rm(overall().sales),16,host.gold,true),-1,-2);
    host.gap(host.body,12);
    for(BranchRow row:rows){
      if(row.archived)continue;
      Day total=row.totals();
      host.action("🏪  "+row.name+"\n      "+rm(total.sales)+
        "  ·  "+total.transactions+" transaksi"+
        ("BUKA".equals(row.status)?"":"  ·  "+row.status),()->{
          selectedBranchId=row.id;host.activePage=17;host.draw();
        });
    }
    host.gap(host.body,10);
    dataMessage();
  }
  void drawBranchDetail(){
    // A branch opens its complete report directly as page two. No extra
    // "tap TOTAL SALE" screen between Owner SALE and the actual detail.
    drawUnifiedReport();
  }
  /** Kept for compatibility while the second-screen report is consolidated. */
  private void drawLegacyBranchSummary(){
    if(!accounts.owner()){host.heading("Akses ditolak","Owner sahaja.");return;}
    ensureLoaded();
    BranchRow branch=null;
    for(BranchRow row:rows)if(row.id.equals(selectedBranchId)){branch=row;break;}
    if(branch==null){
      host.heading("Branch tidak dijumpai","Pilih branch semula.");
      host.action("‹  Senarai Branch",()->{host.activePage=16;host.draw();});
      return;
    }
    final BranchRow chosen=branch;
    host.heading(chosen.name,"Jualan "+period()+" · "+chosen.status);
    host.action("‹  Kembali ke Jualan Semua Branch",()->{host.activePage=16;host.draw();});
    if(!branch.seen){dataMessage();return;}
    Day total=branch.totals();
    LinearLayout main=host.row();
    host.metric(main,"TOTAL SALE · "+chosen.name+"  ›",rm(total.sales),host.blue,
      ()->{host.activePage=19;host.draw();});
    host.add(host.body,main,-1,-2);host.gap(host.body,9);
    LinearLayout pay=host.row();
    host.metric(pay,"TUNAI",rm(total.cash),host.gold,null);
    host.metric(pay,"QR / DUITNOW  ›",rm(total.qr),host.blue,
      ()->showQrHistory(chosen));
    host.add(host.body,pay,-1,-2);host.gap(host.body,9);
    if(total.unknown>0)
      host.add(host.body,host.text(
        host.english()?"Uncategorized payments: "+rm(total.unknown)+
          " · Review historical records that did not save a payment method.":
          "Bayaran belum dikelaskan: "+rm(total.unknown)+
          " · Semak rekod lama yang tidak menyimpan kaedah pembayaran.",
        12,host.gold,true),-1,-2);
    LinearLayout count=host.row();
    host.metric(count,"BILANGAN TRANSAKSI",String.valueOf(total.transactions),host.ink,null);
    host.add(host.body,count,-1,-2);host.gap(host.body,10);
    host.action("📒  REKOD CLOSING & DUIT KELUAR (CLOUD)",
      ()->showCloudClosingHistory(chosen.id));
    if(chosen.id.equals(accounts.branchId())){
      int branchLocalProfit=host.cashDailyMode?
        host.businessProfit(host.selectedCashDay,true):
        host.businessProfit(host.selectedMonth,false);
      LinearLayout profitBox=host.row();
      host.metric(profitBox,host.cashDailyMode?
          "UNTUNG HARIAN POS TEMPATAN":"UNTUNG BULANAN POS TEMPATAN",
        rm(branchLocalProfit),host.profitColor(branchLocalProfit),null);
      host.add(host.body,profitBox,-1,-2);host.gap(host.body,6);
      host.add(host.body,host.text(host.english()?
          "Costs and profits come only from records on the active branch's phone. "+
          "Cloud sales not saved locally are excluded from this profit.":
          "Kos dan keuntungan hanya berdasarkan rekod pada telefon cawangan aktif. "+
          "Jualan awan yang belum disimpan secara tempatan tidak termasuk dalam keuntungan ini.",
        11,host.muted,false),-1,-2);
      host.gap(host.body,8);
    }else{
      host.add(host.body,host.text(host.english()?
          "Profit for this branch is unavailable because its business costs "+
          "have not been synchronized from the branch's phone.":
          "Keuntungan cawangan ini belum tersedia kerana kos perniagaannya "+
          "belum diselaraskan daripada telefon cawangan tersebut.",
        11,host.muted,false),-1,-2);
      host.gap(host.body,8);
    }
    host.add(host.body,host.text(host.english()?
        "Tap TOTAL SALES above to view sales, QR payments, costs and "+
        "local history for this branch.":
        "Tekan JUMLAH JUALAN di atas untuk melihat laporan jualan, bayaran QR, "+
        "kos dan sejarah tempatan cawangan ini.",12,host.muted,false),-1,-2);
    host.gap(host.body,8);
    dataMessage();
  }
  BranchRow selectedBranch(){
    for(BranchRow row:rows)if(row.id.equals(selectedBranchId))return row;
    return null;
  }
  private void drawDetailPeriodControls(){
    final boolean english=host.english();
    LinearLayout selector=host.row();
    String[] labels=english?new String[]{"DAILY","WEEKLY","MONTHLY"}:
      new String[]{"HARIAN","MINGGUAN","BULANAN"};
    for(int i=0;i<labels.length;i++){
      final int selection=i;
      boolean selected=detailPeriod==i;
      TextView tab=host.chip(labels[i],selected?host.gold:host.surfaceAlt,
        selected?host.onAccent:host.ink);
      tab.setGravity(Gravity.CENTER);
      LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,host.dp(43),1);
      p.setMargins(host.dp(3),0,host.dp(3),0);
      selector.addView(tab,p);
      tab.setOnClickListener(v->{detailPeriod=selection;host.draw();});
    }
    host.add(host.body,selector,-1,-2);
    host.gap(host.body,8);
    host.action((english?"📅  SELECT DATE · ":"📅  PILIH TARIKH · ")+
      host.selectedCashDay,()->host.pickDay(
        english?"Choose report date":"Pilih tarikh laporan",host.selectedCashDay,value->{
          host.selectedCashDay=value;
          host.selectedMonth=value.substring(0,7);
          host.draw();
        }));
    host.add(host.body,host.text((english?"PERIOD · ":"TEMPOH · ")+
      detailPeriodLabel(),12,host.gold,true),-1,-2);
    host.gap(host.body,10);
  }
  private int localExpenseInPeriod(String from,String to,boolean personal){
    if(detailPeriod==0)return personal?host.personalTotal(from,true):
      host.operatingExpenseTotal(from,true);
    if(detailPeriod==2){
      String month=from.substring(0,7);
      return personal?host.personalTotal(month,false):
        host.operatingExpenseTotal(month,false);
    }
    try{
      SimpleDateFormat iso=new SimpleDateFormat("yyyy-MM-dd",Locale.US);
      iso.setLenient(false);
      Calendar cursor=Calendar.getInstance();cursor.setTime(iso.parse(from));
      int total=0;
      for(int i=0;i<7;i++){
        String date=iso.format(cursor.getTime());
        if(date.compareTo(to)>0)break;
        total+=personal?host.personalTotal(date,true):
          host.operatingExpenseTotal(date,true);
        cursor.add(Calendar.DAY_OF_MONTH,1);
      }
      return total;
    }catch(Exception ignored){
      // A bad date must not silently turn unknown expenses into RM0 profit.
      throw new IllegalArgumentException("Julat tarikh perbelanjaan tidak sah: "+from+" hingga "+to);
    }
  }
  private void drawBranchSessionControls(BranchRow chosen){
    host.gap(host.body,14);
    host.add(host.body,host.text("OPENING & CLOSING · "+chosen.name,13,host.gold,true),-1,-2);
    host.gap(host.body,8);
    if(chosen.archived){
      host.add(host.body,host.text("Cawangan arkib: rekod boleh disemak, sesi baharu tidak boleh dibuka.",
        12,host.muted,false),-1,-2);
    }else if(chosen.id.equals(accounts.branchId())){
      host.drawPosSession();
      host.gap(host.body,7);
      host.add(host.body,host.text("Opening/Closing di atas ialah sesi operasi semasa. "+
        "Tarikh laporan di atas tidak mengubah sesi aktif.",11,host.muted,false),-1,-2);
    }else{
      host.add(host.body,host.text("Sesi cawangan lain diurus pekerja. "+
        "Untuk Closing tertinggal, pilih sesi cawangan yang betul daripada senarai.",
        11,host.muted,false),-1,-2);
      host.gap(host.body,7);
      host.action("CLOSING TERTINGGAL · OWNER",()->host.live.showOwnerForcedClosing());
    }
    host.gap(host.body,9);
    host.action("📒  REKOD CLOSING & DUIT KELUAR (CLOUD)",
      ()->showCloudClosingHistory(chosen.id));
  }
  void drawUnifiedReport(){
    if(!accounts.owner()){
      host.heading("Akses Ditolak","Laporan branch hanya boleh dilihat oleh Owner.");
      return;
    }
    ensureLoaded();
    BranchRow branch=selectedBranch();
    if(branch==null){
      host.heading("Laporan","Pilih branch dahulu untuk lihat rekod jualan.");
      return;
    }
    final BranchRow chosen=branch;
    host.heading(chosen.name,
      "SALE · "+chosen.status+" · Jualan, kos, graf dan sesi dalam satu halaman.");
    drawDetailPeriodControls();
    // Session actions must remain accessible while sales reports refresh,
    // including when Firestore is slow or temporarily unavailable.
    drawBranchSessionControls(chosen);
    host.gap(host.body,12);
    if(!loadError.isEmpty()||!ready()){
      dataMessage();
      host.action("↻  SEMAK SEMULA",()->refresh());
      return;
    }
    Day total=chosen.totals();
    host.add(host.body,host.text("RINGKASAN JUALAN · "+period(),13,host.gold,true),-1,-2);
    host.gap(host.body,8);
    LinearLayout gross=host.row();
    host.metric(gross,"JUMLAH JUALAN LAMA + LIVE",rm(total.sales),host.blue,null);
    host.add(host.body,gross,-1,-2);host.gap(host.body,8);
    LinearLayout payment=host.row();
    host.metric(payment,"TUNAI",rm(total.cash),host.ink,null);
    host.metric(payment,"QR / DUITNOW",rm(total.qr),host.gold,
      ()->showQrHistory(chosen));
    host.add(host.body,payment,-1,-2);host.gap(host.body,8);
    LinearLayout counts=host.row();
    host.metric(counts,"JUMLAH TRANSAKSI",String.valueOf(total.transactions),
      host.blue,null);
    host.add(host.body,counts,-1,-2);
    if(total.unknown>0){
      host.gap(host.body,6);
      host.add(host.body,host.text("Kaedah bayaran tidak dikelaskan: "+rm(total.unknown),
        12,host.muted,false),-1,-2);
    }
    host.gap(host.body,12);
    host.add(host.body,host.text("GRAF JUALAN · "+chosen.name,13,host.gold,true),-1,-2);
    host.gap(host.body,7);
    host.add(host.body,new OwnerSalesChart(host,chosen.combined(),start(),end()),
      -1,168);
    host.gap(host.body,9);
    host.action("📊  EXPORT PDF A4 · GRAF & REKOD JUALAN",()->{
      OwnerReportPdf.print(host,chosen,period(),start(),end(),
        chosen.id.equals(accounts.branchId()));
    });
    host.action("🧾  REKOD RESIT QR / TNG / DUITNOW",
      ()->showQrHistory(chosen,start(),end()));
    host.gap(host.body,12);
    host.add(host.body,host.text("KOS & UNTUNG · REKOD TEMPATAN",13,host.gold,true),-1,-2);
    host.gap(host.body,7);
    if(chosen.id.equals(accounts.branchId())){
      // Only this branch's locally stored receipts/costs are visible.
      // Cloud sales from other phones must never be labelled local profit.
      String first=start(),last=end();
      int localSales=host.saleTotalBetween(first,last);
      int cost=host.productCostBetween(first,last);
      int operations=localExpenseInPeriod(first,last,false);
      int branchLocalProfit=localSales-cost-operations;
      int personal=localExpenseInPeriod(first,last,true);
      LinearLayout local=host.row();
      host.metric(local,"JUALAN POS TEMPATAN",rm(localSales),host.blue,null);
      host.metric(local,"KOS PRODUK",rm(cost),host.ink,null);
      host.add(host.body,local,-1,-2);host.gap(host.body,8);
      LinearLayout expenses=host.row();
      host.metric(expenses,"BELANJA OPERASI",rm(operations),host.ink,null);
      host.metric(expenses,"UNTUNG POS TEMPATAN",rm(branchLocalProfit),
        host.profitColor(branchLocalProfit),null);
      host.add(host.body,expenses,-1,-2);host.gap(host.body,8);
      host.add(host.body,host.text("Pengeluaran peribadi tempoh ini: "+rm(personal)+
        "  ·  Baki pembekal semasa: "+rm(host.supplierDue()),12,host.muted,false),-1,-2);
      host.gap(host.body,6);
      host.add(host.body,host.text(host.english()?
        "These costs and profits use only the active branch's local POS "+
        "records, not overall cloud profit.":
        "Kos dan keuntungan di sini hanya berdasarkan rekod POS tempatan "+
        "cawangan aktif, bukan keuntungan keseluruhan awan.",11,host.muted,false),-1,-2);
    }else{
      host.add(host.body,host.text(host.english()?
        "Cloud sales are available for this branch, but local costs and "+
        "profit have not been synchronized from its phone. Costs are hidden "+
        "to avoid incorrectly displaying RM0.":
        "Jualan awan cawangan ini tersedia, tetapi kos dan keuntungan tempatan "+
        "belum diselaraskan daripada telefon cawangan. Nilai kos disembunyikan "+
        "supaya tidak tersalah dipaparkan sebagai RM0.",12,host.muted,false),-1,-2);
    }
    if(chosen.id.equals(accounts.branchId())){
      host.gap(host.body,10);
      host.add(host.body,host.text("ITEM TERJUAL · REKOD TEMPATAN",12,host.gold,true),-1,-2);
      String localFrom=start(),localTo=end();
      int[] sold=host.soldNetBetween(localFrom,localTo);
      boolean anyProduct=false;
      for(int i=0;i<Math.min(sold.length,host.names.length);i++){
        if(sold[i]<=0)continue;
        anyProduct=true;
        host.add(host.body,host.text(host.names[i]+"  ·  "+sold[i]+
          (i<3?" cucuk":" unit"),12,host.ink,false),-1,-2);
        host.gap(host.body,4);
      }
      if(!anyProduct)host.add(host.body,host.text("Tiada butiran produk tempatan.",
        12,host.muted,false),-1,-2);
      host.gap(host.body,11);
      host.add(host.body,host.text("PECAHAN KOS / PENGELUARAN TEMPATAN",
        12,host.gold,true),-1,-2);
      java.util.TreeMap<String,Long> costs=new java.util.TreeMap<>();
      JSONArray spent=host.entries("cash_entries");
      for(int i=0;i<spent.length();i++){
        JSONObject entry=spent.optJSONObject(i);
        if(entry==null||host.legacySupplierRestock(entry)||entry.optInt("amount",0)>=0)continue;
        String d=host.entryDay(entry);
        if(d.compareTo(localFrom)<0||d.compareTo(localTo)>0)continue;
        String category=entry.optString("category","Lain-lain");
        if(category.trim().isEmpty())category="Lain-lain";
        costs.put(category,costs.getOrDefault(category,0L)-
          entry.optLong("amount",0));
      }
      if(costs.isEmpty()){
        host.add(host.body,host.text("Tiada rekod kos tunai untuk tempoh ini.",
          12,host.muted,false),-1,-2);
      }else for(Map.Entry<String,Long> item:costs.entrySet()){
        host.add(host.body,host.text(item.getKey()+"  ·  "+rm(item.getValue()),
          12,host.ink,false),-1,-2);
        host.gap(host.body,4);
      }
      host.add(host.body,host.text(
        "Ini sejarah duit keluar (termasuk pembekal/peribadi). "+
        "Ia bukan jumlah tambahan untuk ditolak sekali lagi daripada untung POS.",
        11,host.muted,false),-1,-2);
    }
    host.gap(host.body,13);
    host.add(host.body,host.text("REKOD JUALAN MENGIKUT TARIKH",13,host.gold,true),-1,-2);
    host.gap(host.body,7);
    TreeMap<String,Day> days=chosen.combined();
    if(days.isEmpty()){
      host.add(host.body,host.text("Tiada rekod jualan untuk tarikh dipilih.",
        12,host.muted,false),-1,-2);
    }else{
      for(Map.Entry<String,Day> item:days.descendingMap().entrySet()){
        final String dayDate=item.getKey();
        final Day figures=item.getValue();
        String kind=figures.cloud?
          (figures.hasLocalSupplement?"Live + Rekod Lama":"Live"):"Rekod Lama";
        android.widget.TextView itemRow=host.text(
          dayDate+"     "+rm(figures.sales)+"\n"+kind+
          "   ·   Tunai "+rm(figures.cash)+"   ·   QR "+rm(figures.qr),
          12,host.ink,false);
        itemRow.setPadding(host.dp(12),host.dp(11),host.dp(10),host.dp(11));
        itemRow.setBackground(host.shape(host.surface,10));
        host.add(host.body,itemRow,-1,-2);host.gap(host.body,5);
        itemRow.setOnClickListener(v->showDay(dayDate,figures,chosen.name));
      }
    }
    host.gap(host.body,12);
    dataMessage();
  }
  String reportText(BranchRow row){
    Day total=row.totals();
    StringBuilder b=new StringBuilder();
    b.append("WARISAN POS · LAPORAN JUALAN\n")
      .append(row.name).append("\n")
      .append(period()).append("\n")
      .append("-------------------------------\n")
      .append("Jumlah Jualan: ").append(rm(total.sales)).append("\n")
      .append("Tunai: ").append(rm(total.cash)).append("\n")
      .append("QR/DuitNow: ").append(rm(total.qr)).append("\n")
      .append("Belum dikelaskan: ").append(rm(total.unknown)).append("\n")
      .append("Transaksi: ").append(total.transactions).append("\n")
      .append("-------------------------------\n");
    for(Map.Entry<String,Day> item:row.combined().descendingMap().entrySet()){
      Day d=item.getValue();
      b.append(item.getKey()).append(" : ").append(rm(d.sales)).append("\n")
        .append("  Tunai ").append(rm(d.cash))
        .append("  QR ").append(rm(d.qr))
        .append("  TX ").append(d.transactions)
        .append("  ")
        .append(d.cloud?"Live":"Lama")
        .append(d.hasLocalSupplement?"+Lama":"")
        .append("\n");
    }
    if(row.id.equals(accounts.branchId())){
      String begin=host.selectedMonth+"-01",finish=host.selectedMonth+"-31";
      b.append("-------------------------------\n")
        .append("KOS & UNTUNG POS TEMPATAN SAHAJA\n")
        .append("Jualan tempatan: ").append(rm(host.saleTotalBetween(begin,finish))).append("\n")
        .append("Kos produk: ").append(rm(host.productCostBetween(begin,finish))).append("\n")
        .append("Kos operasi: ").append(rm(host.operatingExpenseTotal(host.selectedMonth,false))).append("\n")
        .append("Untung tempatan: ").append(rm(host.businessProfit(host.selectedMonth,false))).append("\n");
    }else{
      b.append("Kos branch lain belum diselaraskan.\n");
    }
    b.append("-------------------------------\n")
      .append("Data lama pada telefon lain mungkin belum sync.\n")
      .append("Untung POS tempatan tidak termasuk semua jualan Cloud.\n");
    return b.toString();
  }
  static final class QrReceipt {
    final String date,branch,method,status,reference,source,clock;
    final long amount;
    QrReceipt(String date,String branch,String method,String status,
              String reference,String source,String clock,long amount){
      this.date=date;this.branch=branch;this.method=method;this.status=status;
      this.reference=reference;this.source=source;this.clock=clock;this.amount=amount;
    }
    String shortLabel(){
      return date+"  "+branch+"\n"+rm(amount)+" · "+method+
        ("REFUNDED".equals(status)?" · REFUND":"");
    }
  }
  static boolean qrMethod(String method){
    if(method==null)return false;
    String value=method.toLowerCase(Locale.ROOT);
    return value.contains("qr")||value.contains("duitnow")||
      value.contains("tng")||value.contains("touch")||
      value.contains("bank")||value.contains("online");
  }
  void showQrHistory(BranchRow selected){
    showQrHistory(selected,start(),end());
  }
  void showQrHistory(BranchRow selected,String from,String to){
    if(!accounts.owner())return;
    ensureLoaded();
    final String ownerId=accounts.ownerUid();
    final String rangeLabel=from.equals(to)?from:from+" – "+to;
    final ArrayList<BranchRow> chosen=new ArrayList<>();
    for(BranchRow r:rows)if(selected==null||selected.id.equals(r.id))chosen.add(r);
    if(chosen.isEmpty()){
      host.message("Tiada branch yang boleh diperiksa.");return;
    }
    // Read the liveOrders receipts only on demand to limit Spark free reads.
    // Each branch is a separate query. We do not edit or delete any receipt.
    final ArrayList<Task<QuerySnapshot>> calls=new ArrayList<>();
    for(BranchRow r:chosen)
      calls.add(db.collection("workspaces").document(ownerId)
        .collection("branches").document(r.id)
        .collection("liveOrders")
        .whereGreaterThanOrEqualTo("day",from)
        .whereLessThanOrEqualTo("day",to)
        .get(com.google.firebase.firestore.Source.SERVER));
    host.message("Mendapatkan rekod bayaran QR daripada Cloud dan telefon Owner...");
    Tasks.whenAllSuccess(calls).addOnSuccessListener(results->{
      if(!accounts.owner()||!ownerId.equals(accounts.ownerUid()))return;
      final ArrayList<QrReceipt> receipts=new ArrayList<>();
      final Set<String> cloudIds=new HashSet<>();
      long paidSum=0;
      for(int index=0;index<results.size();index++){
        QuerySnapshot response=(QuerySnapshot)results.get(index);
        BranchRow branch=chosen.get(index);
        for(DocumentSnapshot r:response.getDocuments()){
          // Keep Cloud IDs for all payment methods to avoid duplicates when
          // local records already mirror the same cloud transaction.
          cloudIds.add(branch.id+"/"+r.getId());
          String method=r.getString("method");
          String status=r.getString("status");
          if(!qrMethod(method)||(!"PAID".equals(status)&&!"REFUNDED".equals(status)))continue;
          Long amount=r.getLong("total");
          if(amount==null)continue;
          String clock="";
          com.google.firebase.Timestamp stamp=r.getTimestamp("paidAt");
          if(stamp!=null)clock=new java.text.SimpleDateFormat(
            "HH:mm",Locale.US).format(stamp.toDate());
          receipts.add(new QrReceipt(r.getString("day"),branch.name,method,status,
            r.getId(),"CLOUD LIVE",clock,amount));
          if("PAID".equals(status))paidSum+=amount;
        }
      }
      for(BranchRow branch:chosen){
        SharedPreferences pref=BranchAccounts.LEGACY_BRANCH.equals(branch.id)?
          host.getPreferences(0):
          host.getSharedPreferences("warisan_branch_"+branch.id,0);
        JSONArray local;
        try{local=new JSONArray(pref.getString("stock_sales","[]"));}
        catch(Exception e){continue;}
        for(int i=0;i<local.length();i++){
          JSONObject receipt=local.optJSONObject(i);
          if(receipt==null||host.paymentKind(receipt)!=2)continue;
          String day=host.entryDay(receipt);
          if(day.compareTo(from)<0||day.compareTo(to)>0)continue;
          String cloudId=receipt.optString("liveOrderId","");
          if(!cloudId.isEmpty()&&cloudIds.contains(branch.id+"/"+cloudId))continue;
          String method=receipt.optString("method",
            receipt.optString("paymentMethod","QR"));
          String clock=receipt.optString("time","");
          if(clock.length()>19)clock=clock.substring(clock.length()-8);
          boolean refund=receipt.optBoolean("refunded",false);
          long amount=host.saleTotal(receipt);
          receipts.add(new QrReceipt(day,branch.name,method,refund?"REFUNDED":"PAID",
            receipt.optString("order",""+(i+1)),
            "REKOD LAMA TELEFON",clock,amount));
          if(!refund)paidSum+=amount;
        }
      }
      receipts.sort((a,b)->{
        int day=b.date.compareTo(a.date);
        if(day!=0)return day;
        return b.clock.compareTo(a.clock);
      });
      if(receipts.isEmpty()){
        host.darkBuilder().setTitle("REKOD QR · "+rangeLabel)
          .setMessage("Tiada resit QR/DuitNow/TnG dalam rekod Cloud atau telefon Owner bagi tarikh dipilih."+
            "\nJika transaksi lama dibuat di telefon lain tetapi belum diselaraskan, ia belum boleh dipaparkan.")
          .setPositiveButton("TUTUP",null).show();
        return;
      }
      // Both refunds and paid orders appear. The headline sums only PAID.
      String[] labels=new String[Math.min(receipts.size(),250)];
      for(int i=0;i<labels.length;i++)labels[i]=receipts.get(i).shortLabel();
      final long shownTotal=paidSum;
      host.darkBuilder().setTitle("REKOD QR · "+receipts.size()+
        " resit · "+rm(shownTotal))
        .setItems(labels,(dialog,i)->{
          QrReceipt q=receipts.get(i);
          host.darkBuilder().setTitle("RESIT QR · "+q.branch)
            .setMessage("Tarikh: "+q.date+(q.clock.isEmpty()?"":" · "+q.clock)+
              "\nJumlah: "+rm(q.amount)+"\nKaedah: "+q.method+
              "\nStatus: "+q.status+"\nRujukan: "+q.reference+
              "\nSumber: "+q.source+
              "\n\nRekod ini untuk semakan sahaja. Tiada jualan atau bayaran diubah.")
            .setPositiveButton("OK",null).show();
        })
        .setNegativeButton("TUTUP",null).show();
      if(receipts.size()>labels.length)
        host.message("Memaparkan 250 resit terbaru. Pilih tarikh lebih pendek untuk resit lain.");
    }).addOnFailureListener(error->
      host.darkBuilder().setTitle("Rekod QR tidak dapat dimuatkan")
        .setMessage("Cloud perlu dapat dihubungi untuk memastikan resit QR tidak digandakan."+
          "\nTiada data diubah.\n\n"+error.getMessage())
        .setPositiveButton("OK",null).show());
  }
  void showDay(String day,Day value,String branchName){
    host.darkBuilder().setTitle("Jualan "+branchName+" · "+day)
      .setMessage("Jumlah jualan: "+rm(value.sales)+
        "\nTunai: "+rm(value.cash)+"\nQR: "+rm(value.qr)+
        "\nTransaksi: "+value.transactions+
        "\nBelum dikelaskan: "+rm(value.unknown)+
        "\nSumber: "+(value.cloud?"Firebase Live":"Rekod lama telefon Owner")+
        (value.hasLocalSupplement?" + jualan sebelum Live":"")+
        "\n\nRekod lama mungkin tidak mempunyai pecahan Tunai/QR lengkap.")
      .setPositiveButton("TUTUP",null).show();
  }
}
