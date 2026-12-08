package my.warisan.pos;

import android.content.SharedPreferences;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.app.AlertDialog;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.Source;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Reconciles bank credits only by Owner confirmation, never by the estimated date. */
final class SatayDeliveryLedger {
  private final MainActivity h;
  SatayDeliveryLedger(MainActivity host){h=host;}

  private static final class Entry {
    final String id,method,receipt,day,due,bankDay,time;
    final int localIndex;
    final long gross;
    final Long banked;
    Entry(String id,String method,String receipt,String day,String due,String bankDay,
          String time,int localIndex,long gross,Long banked){
      this.id=id;this.method=method;this.receipt=receipt;this.day=day;this.due=due;
      this.bankDay=bankDay;this.time=time;this.localIndex=localIndex;this.gross=gross;this.banked=banked;
    }
  }

  void show(){
    if(!h.branchAccounts.owner())return;
    final SharedPreferences scope=h.posPrefs();
    final String today=h.date();
    final ArrayList<Entry> ledger=localEntries();
    ScrollView sc=new ScrollView(h);
    LinearLayout panel=h.col();panel.setPadding(h.dp(16),h.dp(12),h.dp(16),h.dp(14));sc.addView(panel);
    TextView loading=h.text("Sedang menyemak rekod Cloud…",14,h.muted,false);h.add(panel,loading,-1,-2);
    final AlertDialog sheet=h.darkBuilder().setTitle("Bayaran platform · "+h.branchAccounts.branchName())
      .setView(sc).setNegativeButton("Tutup",null).create();
    h.applyDarkReportDialog(sheet);
    h.live.branch().collection("liveOrders").whereIn("method",SatayDelivery.methods()).get(Source.SERVER)
      .addOnSuccessListener(result->{
        if(!sheet.isShowing()||scope!=h.posPrefs()||!h.branchAccounts.owner())return;
        for(DocumentSnapshot doc:result.getDocuments()){
          if(!"PAID".equals(doc.getString("status")))continue;
          Long gross=doc.getLong("total"),no=doc.getLong("receiptNo");if(gross==null||gross<=0)continue;
          String id=doc.getId(),day=s(doc.getString("day"));
          String due=s(doc.getString(SatayDelivery.EXPECTED));
          ledger.add(new Entry(id,s(doc.getString("method")),no==null?id.substring(0,Math.min(8,id.length())):"#"+no,
            day,due,s(doc.getString(SatayDelivery.RECEIVED_DAY)),"",-1,gross,doc.getLong(SatayDelivery.RECEIVED)));
        }
        draw(sheet,panel,scope,ledger,today,false);
      }).addOnFailureListener(error->{
        if(sheet.isShowing()&&scope==h.posPrefs()&&h.branchAccounts.owner())
          draw(sheet,panel,scope,ledger,today,true);
      });
  }

  private static String s(String value){return value==null?"":value;}
  private ArrayList<Entry> localEntries(){
    ArrayList<Entry> list=new ArrayList<>();
    JSONArray sales=h.entries("stock_sales");
    for(int i=0;i<sales.length();i++){
      JSONObject row=sales.optJSONObject(i);
      if(row==null||row.optBoolean("refunded")||!row.optString("liveOrderId").isEmpty())continue;
      String method=row.optString("method");if(!SatayDelivery.isPlatform(method))continue;
      long gross=h.saleTotal(row);if(gross<=0)continue;
      list.add(new Entry("",method,"#"+row.optInt("order"),h.entryDay(row),
        row.optString(SatayDelivery.EXPECTED),row.optString(SatayDelivery.RECEIVED_DAY),
        row.optString("time"),i,gross,row.has(SatayDelivery.RECEIVED)?row.optLong(SatayDelivery.RECEIVED):null));
    }
    return list;
  }

  private void draw(AlertDialog sheet,LinearLayout panel,SharedPreferences scope,List<Entry> list,String today,boolean cloudMissing){
    panel.removeAllViews();
    if(cloudMissing)h.add(panel,h.text("Cloud belum disahkan. Senarai ini hanya tunjuk rekod tempatan, bukan jumlah penuh.",13,h.gold,true),-1,-2);
    long sum=0;long[] subtotals=new long[3];int pending=0;
    for(Entry e:list)if(e.banked==null){sum+=e.gross;subtotals[SatayDelivery.index(e.method)]+=e.gross;pending++;}
    h.add(panel,h.text("BELUM MASUK BANK · "+pending+" PESANAN",13,h.gold,true),-1,-2);
    h.add(panel,h.text(OwnerCashflow.rm(sum),29,h.ink,true),-1,-2);
    h.add(panel,h.text("Jumlah jualan sebelum caj platform. Tarikh +3 hari ialah anggaran, bukan pengesahan bank.",12,h.muted,false),-1,-2);h.gap(panel,8);
    List<String> names=SatayDelivery.methods();
    for(int i=0;i<names.size();i++)
      h.add(panel,h.text(names.get(i)+"  ·  "+OwnerCashflow.rm(subtotals[i]),14,h.ink,true),-1,-2);
    h.gap(panel,10);
    Collections.sort(list,(a,b)->a.day.compareTo(b.day));
    int shown=0;
    for(Entry e:list){
      if(e.banked!=null||shown==60)continue;
      shown++;
      LinearLayout card=h.col();card.setPadding(h.dp(12),h.dp(10),h.dp(12),h.dp(10));card.setBackground(h.cardShape(13));
      h.add(card,h.text(e.method+" · "+e.receipt+"   "+OwnerCashflow.rm(e.gross),15,h.ink,true),-1,-2);
      h.add(card,h.text("Jualan "+e.day+(e.due.isEmpty()?"":" · Anggaran "+e.due),12,h.muted,false),-1,-2);
      if(SatayDelivery.isLate(e.due,today))h.add(card,h.text("LEPAS ANGGARAN · BELUM DISAHKAN",11,h.gold,true),-1,-2);
      h.gap(card,5);
      TextView confirm=h.chip("SAHKAN DUIT MASUK",h.blue,android.graphics.Color.WHITE);
      confirm.setGravity(android.view.Gravity.CENTER);h.add(card,confirm,-1,48);
      confirm.setOnClickListener(v->confirm(sheet,scope,e));h.add(panel,card,-1,-2);h.gap(panel,6);
    }
    if(pending>shown)h.add(panel,h.text("Memaparkan "+shown+" pesanan terawal daripada "+pending+". Jumlah di atas merangkumi semua.",12,h.muted,false),-1,-2);
    if(pending==0)h.add(panel,h.text("Tiada rekod tertunggak dalam senarai ini.",13,h.muted,false),-1,-2);
    Collections.sort(list,(a,b)->b.bankDay.compareTo(a.bankDay));
    h.gap(panel,12);h.add(panel,h.text("TERKINI · SUDAH DISAHKAN MASUK",13,h.gold,true),-1,-2);
    int history=0;
    for(Entry e:list)if(e.banked!=null&&history++<12){
      h.add(panel,h.text(e.method+" · "+e.receipt+" · "+OwnerCashflow.rm(e.banked)+" · "+e.bankDay,13,h.ink,false),-1,-2);
      h.gap(panel,4);
    }
    if(history==0)h.add(panel,h.text("Belum ada kemasukan bank disahkan.",12,h.muted,false),-1,-2);
  }

  private void confirm(AlertDialog parent,SharedPreferences scope,Entry e){
    if(scope!=h.posPrefs()||!h.branchAccounts.owner())return;
    LinearLayout body=h.col();body.setPadding(h.dp(16),h.dp(10),h.dp(16),0);
    h.add(body,h.text("Semak penyata bank. Isi amaun sebenar bagi order ini selepas caj, bukan jumlah jualan kasar.",14,h.ink,false),-1,-2);
    EditText amount=new EditText(h);amount.setSingleLine(true);
    amount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
    amount.setHint("Amaun masuk (RM)");h.styleInput(amount);h.add(body,amount,-1,-2);
    final String[] bankDate={h.date()};
    TextView dateButton=h.chip("Tarikh masuk: "+bankDate[0]+"  ▾",h.surfaceAlt,h.ink);
    h.add(body,dateButton,-1,48);
    dateButton.setOnClickListener(v->h.pickDay("Tarikh duit masuk bank",bankDate[0],day->{
      if(day.compareTo(e.day)<0){h.message("Tarikh masuk tak boleh sebelum tarikh jualan.");return;}
      bankDate[0]=day;dateButton.setText("Tarikh masuk: "+day+"  ▾");
    }));
    AlertDialog prompt=h.darkBuilder().setTitle(e.method+" · "+e.receipt).setView(body)
      .setPositiveButton("Sahkan",null).setNegativeButton("Batal",null).create();
    prompt.setOnShowListener(x->{
      h.styleDarkDialogNow(prompt);
      prompt.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
        Integer net=SatayDelivery.parseBanked(amount.getText().toString());
        if(net==null){amount.setError("Isi amaun RM yang sah, contoh 12.50.");return;}
        if(scope!=h.posPrefs()||!h.branchAccounts.owner())return;
        prompt.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        if(e.id.isEmpty()){
          boolean ok=saveLocal(scope,e,net,bankDate[0]);
          if(ok){prompt.dismiss();parent.dismiss();show();}
          else{prompt.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);h.message("Rekod berubah atau sudah disahkan.");}
          return;
        }
        DocumentReference ref=h.live.orders(e.id);
        String bankDay=bankDate[0];
        h.firestoreForStaff().runTransaction(tx->{
          DocumentSnapshot current=tx.get(ref);
          if(!"PAID".equals(current.getString("status"))||!e.method.equals(current.getString("method"))
            ||current.contains(SatayDelivery.RECEIVED))
            throw new IllegalStateException("Pesanan sudah disahkan atau dibayar balik.");
          tx.update(ref,SatayDelivery.RECEIVED,(long)net,SatayDelivery.RECEIVED_DAY,bankDay);
          return null;
        }).addOnSuccessListener(done->{
          prompt.dismiss();parent.dismiss();
          if(scope==h.posPrefs()&&h.branchAccounts.owner())show();
        }).addOnFailureListener(error->{
          prompt.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
          h.message("Pengesahan belum disimpan. Semak internet atau segar semula senarai.");
        });
      });
    });
    prompt.show();
  }
  private boolean saveLocal(SharedPreferences scope,Entry e,int net,String bankDay){
    try{
      JSONArray sales=h.entries("stock_sales");JSONObject row=sales.optJSONObject(e.localIndex);
      if(scope!=h.posPrefs()||row==null||row.has(SatayDelivery.RECEIVED)||row.optBoolean("refunded")
        ||!e.method.equals(row.optString("method"))||!e.time.equals(row.optString("time"))
        ||!e.day.equals(h.entryDay(row))||!row.optString("liveOrderId").isEmpty()||e.gross!=h.saleTotal(row))return false;
      row.put(SatayDelivery.RECEIVED,net);row.put(SatayDelivery.RECEIVED_DAY,bankDay);
      return scope.edit().putString("stock_sales",sales.toString()).commit();
    }catch(Exception error){return false;}
  }
}
