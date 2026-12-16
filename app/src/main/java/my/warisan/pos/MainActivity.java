package my.warisan.pos;

import android.app.*;
import android.os.*;
import android.bluetooth.*;
import android.content.pm.PackageManager;
import android.Manifest;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.media.MediaPlayer;
import android.graphics.drawable.GradientDrawable;
import android.content.Intent;
import android.content.ContentValues;
import android.provider.MediaStore;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.io.OutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.json.*;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

public class MainActivity extends Activity {
  private FirebaseAuth firebaseAuth;
  private FirebaseFirestore firestore;
  private boolean cloudSyncBusy = false;
private GoogleSignInClient googleSignInClient;
private static final int RC_SIGN_IN = 9001;
  String[] names={"Sate Ayam","Sate Daging","Sate Kambing","Nasi Impit","Extra Kuah Kacang","Laksa Utara","Kuih Siput"};
  String[] icons={"🍢","🥩","🍢","🍚","🥣","🍜","🥨"};
  int[] prices={160,180,200,60,100,700,500}, qty=new int[7];
  int[] defaultCosts={110,130,150,800,0,500,350};
  int costUnit(int id){return posPrefs().getInt("cost_"+id,id<defaultCosts.length?defaultCosts[id]:0);}
  int costPack(int id){return Math.max(1,posPrefs().getInt("cost_pack_"+id,id==3?30:1));}
  int restockCost(int id,int units){long total=((long)units*costUnit(id)+costPack(id)/2)/costPack(id);if(total>Integer.MAX_VALUE)throw new ArithmeticException("Kos terlalu besar");return (int)total;}
  // Display-only palette; loaded from device preference, never from branch sales data.
  int blue=Color.rgb(69,126,202), ink=Color.rgb(238,244,252),
      gold=Color.rgb(218,166,48), cream=Color.rgb(7,20,34),
      surface=Color.rgb(18,40,64), muted=Color.rgb(166,183,204);
  int surfaceAlt=0xff203f61, onPrimary=Color.WHITE,
      onAccent=0xff131822, navOff=0xff143a65, navOffText=Color.WHITE;
  boolean themeLight=false, premiumTheme=false;
  private final android.util.LruCache<String,Bitmap> premiumPhotoCache=
    new android.util.LruCache<String,Bitmap>(6*1024*1024){
      @Override protected int sizeOf(String key,Bitmap value){return value.getByteCount();}
    };
  // Layout and Canvas components are independent of the selected palette.
  android.graphics.drawable.Drawable premiumPanel(int radius,boolean emphasis){
    int top=Color.rgb((Color.red(surface)*2+Color.red(surfaceAlt))/3,
      (Color.green(surface)*2+Color.green(surfaceAlt))/3,
      (Color.blue(surface)*2+Color.blue(surfaceAlt))/3);
    return new SatayCanvas(dp(radius),dp(emphasis?2:1),top,surface,
      emphasis?gold:surfaceAlt);
  }
  void raiseSurface(View view,int height){
    view.setElevation(dp(height));
    if(Build.VERSION.SDK_INT>=28){
      view.setOutlineAmbientShadowColor(0xff000000);
      view.setOutlineSpotShadowColor(0xff000000);
    }
  }
  private android.graphics.drawable.Drawable primaryCanvas(int radius){
    // Shift the gradient toward the color that improves foreground contrast.
    boolean darkText=WarisanTheme.contrastRatio(onPrimary,Color.WHITE)>
      WarisanTheme.contrastRatio(onPrimary,Color.BLACK);
    int end=darkText?Color.rgb(Color.red(blue)+(255-Color.red(blue))/10,
      Color.green(blue)+(255-Color.green(blue))/10,Color.blue(blue)+(255-Color.blue(blue))/10)
      :Color.rgb(Color.red(blue)*9/10,Color.green(blue)*9/10,Color.blue(blue)*9/10);
    return new SatayCanvas(dp(radius),dp(1),blue,end,gold);
  }
  private void premiumProductImage(LinearLayout card,int id){
    android.widget.FrameLayout frame=new android.widget.FrameLayout(this);
    frame.setBackground(new SatayCanvas(dp(10),dp(1),0xff452b1c,0xff170f0c,0xff7d5236,
      id<7?id:-1));
    String uri=posPrefs().getString("menu_image_"+id,"");
    if(!uri.isEmpty()){
      ImageView photo=new ImageView(this);
      photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
      photo.setBackground(shape(Color.TRANSPARENT,10));photo.setClipToOutline(true);
      try{
        Bitmap cached=premiumPhotoCache.get(uri);
        if(cached==null){
          loadMenuPhoto(photo,uri);
          android.graphics.drawable.Drawable drawable=photo.getDrawable();
          if(drawable instanceof android.graphics.drawable.BitmapDrawable){
            cached=((android.graphics.drawable.BitmapDrawable)drawable).getBitmap();
            premiumPhotoCache.put(uri,cached);
          }
        }else photo.setImageBitmap(cached);
        if(cached!=null)frame.addView(photo,new android.widget.FrameLayout.LayoutParams(-1,-1));
      }catch(Exception ignored){/* Unavailable photo: keep the Canvas fallback. */}
    }
    if(id>=7&&frame.getChildCount()==0){
      TextView icon=text(icons[id],28,gold,true);icon.setGravity(Gravity.CENTER);
      frame.addView(icon,new android.widget.FrameLayout.LayoutParams(-1,-1));
    }
    frame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    add(card,frame,-1,82);
  }
  private void premiumProduct(LinearLayout line,int id){
    LinearLayout card=col();card.setPadding(dp(10),dp(10),dp(10),dp(16));
    card.setBackground(premiumPanel(17,qty[id]>0));raiseSurface(card,5);
    premiumProductImage(card,id);gap(card,7);
    TextView name=text(names[id],14,ink,true);name.setGravity(Gravity.CENTER);name.setMinLines(2);name.setMaxLines(2);
    name.setEllipsize(android.text.TextUtils.TruncateAt.END);add(card,name,-1,-2);
    TextView price=text(money(prices[id]),16,gold,true);price.setGravity(Gravity.CENTER);add(card,price,-1,-2);gap(card,3);
    int available=unlimited(id)?Integer.MAX_VALUE:stock(id);
    String shownStock=unlimited(id)?"Stok: Tanpa had":(live!=null&&live.enabled()&&!live.usable()?
      "Baki terakhir (offline): ":"Baki stok: ")+available+" "+(id<3?"cucuk":"unit");
    TextView stockLabel=text(shownStock,11,muted,false);stockLabel.setGravity(Gravity.CENTER);stockLabel.setMinLines(2);
    add(card,stockLabel,-1,-2);gap(card,5);
    LinearLayout controls=row();
    TextView minus=chip("−",surfaceAlt,ink),number=text(""+qty[id],15,ink,true),
      plus=chip("+",gold,onAccent);
    for(TextView control:new TextView[]{minus,number,plus}){
      control.setGravity(Gravity.CENTER);
      control.setPadding(0,0,0,0);
      LinearLayout.LayoutParams controlSize=new LinearLayout.LayoutParams(0,dp(54),1);
      controlSize.setMargins(dp(2),0,dp(2),0);controls.addView(control,controlSize);
    }
    minus.setContentDescription(ui("Kurangkan")+" "+names[id]);
    number.setContentDescription(ui("Kuantiti")+" "+names[id]+": "+qty[id]);
    plus.setContentDescription(ui("Tambah")+" "+names[id]);
    minus.setOnClickListener(v->{qty[id]=Math.max(0,qty[id]-1);draw();});
    number.setOnClickListener(v->editOrderQuantity(id));
    plus.setAlpha(available<=qty[id]?.35f:1f);plus.setEnabled(available>qty[id]);
    plus.setOnClickListener(v->stockLimit(id,1));
    raiseSurface(minus,3);raiseSurface(plus,3);
    surfacePressFeedback(minus,10);surfacePressFeedback(number,10);surfacePressFeedback(plus,10);
    add(card,controls,-1,-2);
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);
    p.setMargins(dp(3),0,dp(3),0);line.addView(card,p);
  }
  LinearLayout body,basket; TextView total,today,items; Button payButton;
  static final int REQUEST_BLUETOOTH=42, EXPORT_CSV=43, EXPORT_PDF=44, PICK_IMAGE=45, EXPORT_BACKUP=46, IMPORT_BACKUP=47, PICK_TNG_QR=49, PICK_SHOP_LOGO=50;
  int exportYear;
  int activePage=0, imageItem=-1;
  String selectedMonth,selectedDay,rangeStart,selectedStockDay,selectedCashDay;
  boolean cashDailyMode=false;
  int salesReportMode=0; // 0=harian, 1=bulanan, 2=tarikh tersuai
  String salesReportStart="",salesReportEnd="";
  int[] cachedStock;
  final UUID printerUuid=UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
  String pendingReceipt;
  BranchAccounts branchAccounts;
  OwnerPassword ownerPassword;
  StaffSecurity staffSecurity;
  LiveBranchStore live;
  OwnerCashflow ownerCashflow;
  OwnerBranchOrders ownerBranchOrders;
  SharedPaymentQr sharedPaymentQr;
  BranchPresence presence;
  FirebaseFirestore firestoreForStaff(){return firestore;}
  android.content.SharedPreferences posPrefs(){
    return branchAccounts==null?getPreferences(0):branchAccounts.posPrefs();
  }
  // Language is shared across Owner/Staff branches and survives logouts.
  // Fall back once to the older branch-scoped preference for upgrades.
  boolean english(){
    String selected=getSharedPreferences("warisan_language",MODE_PRIVATE)
      .getString("app_language",null);
    if(selected==null)selected=posPrefs().getString("app_language","ms");
    return "en".equals(selected);
  }
  String ui(String value){
    return WarisanLanguage.translate(value,english());
  }
  String[] ui(String[] a){String[] b=new String[a.length];for(int i=0;i<a.length;i++)b[i]=ui(a[i]);return b;}
  CharSequence[] uiChars(CharSequence[] a){CharSequence[] b=new CharSequence[a.length];for(int i=0;i<a.length;i++)b[i]=ui(a[i]==null?"":a[i].toString());return b;}
  void chooseLanguage(){
    String[] labels={"Bahasa Melayu (Malaysia)","Bahasa Inggeris"};
    int checked=english()?1:0;
    darkBuilder().setTitle("Pilih bahasa aplikasi")
      .setSingleChoiceItems(ui(labels),checked,(d,which)->{
        String value=which==1?"en":"ms";
        // Both apps on this device use one display language. Do not change
        // sale, product, payment method, branch or receipt data.
        getSharedPreferences("warisan_language",MODE_PRIVATE).edit()
          .putString("app_language",value).commit();
        posPrefs().edit().putString("app_language",value).apply();
        d.dismiss();draw();
        message(which==1?"Bahasa ditukar kepada Bahasa Inggeris.":
          "Bahasa ditukar kepada Bahasa Melayu (Malaysia).");
      }).setNegativeButton("Tutup",null).show();
  }
  int dp(int x){return (int)(x*getResources().getDisplayMetrics().density+.5f);}
  String money(int cents){return String.format(Locale.US,"RM %.2f",cents/100.0);}
  String date(){return new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(new Date());}
  int sum(){int n=0;for(int i=0;i<qty.length;i++)n+=qty[i]*prices[i];return n;}
  int count(){int n=0;for(int q:qty)n+=q;return n;}
  boolean unlimited(int id){return id==4;}
  String entryDay(JSONObject entry){String business=entry.optString("businessDay","");if(business.matches("\\d{4}-\\d{2}-\\d{2}"))return business;String time=entry.optString("time","");return time.length()>=10?time.substring(6,10)+"-"+time.substring(3,5)+"-"+time.substring(0,2):"";}
  boolean hasOpeningStock(int id){JSONArray list=entries("stock_entries");for(int i=0;i<list.length();i++){JSONObject record=list.optJSONObject(i);if(record!=null&&record.optInt("item",-1)==id&&!"giveaway".equals(record.optString("type")))return true;}return false;}
  int[] stockForDay(int id,String target){
    int[] summary=new int[6];long opening=0,giveaway=0;JSONArray incoming=entries("stock_entries"),sales=entries("stock_sales"),damaged=entries("stock_damage"),distributed=entries("stock_distribution");
    for(int i=0;i<incoming.length();i++){JSONObject e=incoming.optJSONObject(i);if(e==null||e.optInt("item",-1)!=id)continue;String day=entryDay(e),type=e.optString("type","restock");int value=e.optInt("qty",0);if(day.compareTo(target)<0)opening+=value;else if(day.equals(target)){if("restock".equals(type))summary[1]+=Math.max(0,value);else if("opening".equals(type)||"opening_adjustment".equals(type))opening+=value;else if("giveaway".equals(type))giveaway+=Math.max(0,-(long)value);}}
    for(int i=0;i<sales.length();i++){JSONObject e=sales.optJSONObject(i);if(e==null||"edar".equals(e.optString("source")))continue;JSONArray q=e.optJSONArray("qty");if(q==null)continue;String day=entryDay(e);int value=Math.max(0,q.optInt(id));if(day.compareTo(target)<0)opening-=value;else if(day.equals(target))summary[2]+=value;}
    for(int i=0;i<distributed.length();i++){JSONObject e=distributed.optJSONObject(i);if(e==null||e.optInt("item",-1)!=id)continue;String day=entryDay(e);int net=Math.max(0,e.optInt("qty",0)-e.optInt("returned",0));if(day.compareTo(target)<0)opening-=net;else if(day.equals(target))summary[5]+=net;}
    for(int i=0;i<damaged.length();i++){JSONObject e=damaged.optJSONObject(i);if(e==null||e.optBoolean("stockReset",false)||e.optInt("item",-1)!=id)continue;boolean refund=e.optBoolean("refund",false);if(refund)continue; // Refunded items were already deducted by the original sale; never deduct them twice.
      String day=entryDay(e);int value=Math.max(0,e.optInt("qty"));if(day.compareTo(target)<0)opening-=value;else if(day.equals(target))summary[4]+=value;}
    JSONArray pending=entries("pending_orders");for(int i=0;i<pending.length();i++){JSONObject e=pending.optJSONObject(i);if(e==null||e.optBoolean("paid",false)||e.optBoolean("cancelled",false))continue;JSONArray q=e.optJSONArray("qty");if(q==null)continue;String day=entryDay(e);int value=Math.max(0,q.optInt(id));if(day.compareTo(target)<0)opening-=value;else if(day.equals(target))summary[2]+=value;}
    summary[0]=(int)Math.max(0,Math.min(Integer.MAX_VALUE,opening));summary[3]=(int)Math.max(0,Math.min(Integer.MAX_VALUE,(long)summary[0]+summary[1]-summary[2]-summary[5]-summary[4]-giveaway));return summary;
  }
  int[] stockToday(int id){return stockForDay(id,businessDay());}
  int stock(int id){
    if(unlimited(id))return Integer.MAX_VALUE;
    if(live!=null&&live.enabled())return live.stock(id);
    return stockToday(id)[3];
  }
  void stockLimit(int id,int amount){if(unlimited(id)){qty[id]+=amount;draw();return;}int available=stock(id)-qty[id];if(available<=0){message(names[id]+" habis. Masukkan stok dahulu.");return;}qty[id]+=Math.min(amount,available);draw();}
  void loadMenuPhoto(ImageView view,String location)throws Exception{Uri uri=Uri.parse(location);BitmapFactory.Options size=new BitmapFactory.Options();size.inJustDecodeBounds=true;
    try(InputStream source=getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(source,null,size);}
    BitmapFactory.Options scaled=new BitmapFactory.Options();scaled.inSampleSize=1;while(size.outWidth/scaled.inSampleSize>360||size.outHeight/scaled.inSampleSize>360)scaled.inSampleSize*=2;
    try(InputStream source=getContentResolver().openInputStream(uri)){Bitmap bitmap=BitmapFactory.decodeStream(source,null,scaled);if(bitmap==null)throw new IOException("Gambar tidak dapat dibuka");view.setImageBitmap(bitmap);}}
  int themeColor(int color){
    // Older POS layouts contain literal navy colors. Re-map UI cards only.
    // Do not recolor white receipt paper, printable reports or semantic warnings.
    switch(color){
      case 0xff203f61: case 0xff173b60: case 0xff294563:
      case 0xff17314a: case 0xff20384f: case 0xff293a4d:
      case 0xff102f4d: case 0xff10283f: case 0xff2b3f55:
      case 0xff15263a: case 0xff31485f: case 0xff203b57:
      case 0xff173f62:
        return surfaceAlt;
      default:return color;
    }
  }
  GradientDrawable shape(int color,int radius){
    GradientDrawable d=new GradientDrawable();
    d.setColor(themeColor(color));d.setCornerRadius(dp(radius));return d;
  }
  android.graphics.drawable.Drawable cardShape(int radius){
    return premiumPanel(radius,false);
  }
  android.graphics.drawable.Drawable borderedCard(boolean accent,int radius){
    return premiumPanel(radius,accent);
  }
  android.graphics.drawable.Drawable raisedColor(int background,int radius,int rim){
    int base=themeColor(background);
    return new SatayCanvas(dp(radius),dp(1),base,base,rim);
  }
  void makeCircle(ImageView view){
    GradientDrawable oval=new GradientDrawable();oval.setShape(GradientDrawable.OVAL);oval.setColor(Color.TRANSPARENT);view.setBackground(oval);view.setClipToOutline(true);view.setScaleType(ImageView.ScaleType.CENTER_CROP);
  }
  /** A shared UI-only badge. Keep the full custom or built-in artwork visible. */
  ImageView brandLogoBadge(int sizeDp){
    ImageView logo=new ImageView(this);
    setStoreLogo(logo);
    logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
    GradientDrawable oval=new GradientDrawable();
    oval.setShape(GradientDrawable.OVAL);
    oval.setColor(Color.WHITE);
    oval.setStroke(dp(1),themeColor(gold));
    logo.setBackground(oval);
    logo.setClipToOutline(true);
    // The safe inner square keeps even the corners of the artwork inside the oval.
    int inset=(int)Math.ceil(dp(sizeDp)*0.15);
    logo.setPadding(inset,inset,inset,inset);
    logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    return logo;
  }
  void surfacePressFeedback(View view,int radius){
    view.setFocusable(true);
    view.setForeground(new android.graphics.drawable.RippleDrawable(
      android.content.res.ColorStateList.valueOf(themeLight?0x18000000:0x22ffffff),
      null,shape(Color.WHITE,radius)));
  }
  TextView text(String s,int size,int color,boolean bold){
    TextView t=new TextView(this);
    t.setText(ui(s));t.setTextSize(size);
    t.setTextColor(WarisanTheme.readableText(color,surface,ink));
    t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
    t.setIncludeFontPadding(false);
    t.setGravity(Gravity.CENTER_VERTICAL);
    return t;
  }
  LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
  LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
  LinearLayout.LayoutParams params(int w,int h){return new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));}
  void add(LinearLayout l,View v,int w,int h){l.addView(v,params(w,h));}
  void gap(LinearLayout l,int h){add(l,new View(this),1,h);}
  TextView chip(String s,int back,int fore){
    int contrast=fore;
    if(back==blue&&fore==Color.WHITE)contrast=onPrimary;
    else if(back==gold&&(fore==0xff17202c||fore==0xff131822))
      contrast=onAccent;
    else if(fore==Color.WHITE&&themeColor(back)==surfaceAlt)
      contrast=navOffText;
    int background=themeColor(back);
    TextView t=text(ui(s),13,contrast,true);
    t.setTextColor(WarisanTheme.readableText(contrast,background,ink));
    t.setGravity(Gravity.CENTER);t.setBackground(new SatayCanvas(dp(12),dp(1),background,background,background==gold?gold:surfaceAlt));
    t.setPadding(dp(8),dp(5),dp(8),dp(8));return t;
  }
  void loadMenu(){JSONArray custom=entries("custom_menu");int size=7+custom.length();names=Arrays.copyOf(new String[]{"Sate Ayam","Sate Daging","Sate Kambing","Nasi Impit","Extra Kuah Kacang","Laksa Utara","Kuih Siput"},size);icons=Arrays.copyOf(new String[]{"🍢","🥩","🍢","🍚","🥣","🍜","🥨"},size);prices=Arrays.copyOf(new int[]{160,180,200,60,100,700,500},size);int[] previousQty=qty;qty=new int[size];if(previousQty!=null)for(int i=0;i<Math.min(size,previousQty.length);i++)qty[i]=posPrefs().getBoolean("menu_hidden_"+i,false)?0:Math.max(0,previousQty[i]);
    for(int i=7;i<size;i++){JSONObject item=custom.optJSONObject(i-7);names[i]=item==null?"Menu":item.optString("name","Menu");icons[i]="🍽";prices[i]=item==null?0:item.optInt("price");}for(int i=0;i<size;i++)prices[i]=posPrefs().getInt("price_"+i,prices[i]);}
  void clearCurrentNasiDamageOnce(){
    android.content.SharedPreferences p=posPrefs();if(p.getBoolean("fix_nasi_damage_20260926",false))return;try{JSONArray old=entries("stock_damage"),keep=new JSONArray();String today=date();for(int i=0;i<old.length();i++){JSONObject e=old.optJSONObject(i);if(e==null)continue;boolean remove=e.optInt("item",-1)==3&&today.equals(entryDay(e));if(!remove)keep.put(e);}p.edit().putString("stock_damage",keep.toString()).putBoolean("fix_nasi_damage_20260926",true).commit();}catch(Exception ignored){}
  }
  void applyCorrection20260926(){
    android.content.SharedPreferences p=posPrefs();if(p.getBoolean("fix_stock_supplier_20260926_v2",false))return;
    try{
      String today=date();JSONArray old=entries("stock_entries"),keep=new JSONArray();
      // Sate Daging: keadaan semasa diminta = stok awal 71, restock hari ini 0.
      for(int i=0;i<old.length();i++){JSONObject e=old.optJSONObject(i);if(e==null)continue;boolean remove=e.optInt("item",-1)==1&&today.equals(entryDay(e));if(!remove)keep.put(e);}
      JSONObject opening=new JSONObject();opening.put("time",timestamp());opening.put("item",1);opening.put("qty",71);opening.put("type","opening");opening.put("cost",0);opening.put("note","Pembetulan stok awal kepada 71");keep.put(opening);
      android.content.SharedPreferences.Editor ed=p.edit().putString("stock_entries",keep.toString())
        .putInt("supplier_due_sate",17500).remove("supplier_due")
        .putBoolean("menu_supplier_5",true).putBoolean("menu_supplier_6",true)
        .putBoolean("fix_stock_supplier_20260926_v2",true);
      if(!ed.commit())throw new Exception();
    }catch(Exception ignored){}
  }
  void applySupplierReceiptDetailFix20260926(){
    android.content.SharedPreferences p=posPrefs();if(p.getBoolean("fix_supplier_receipt_detail_20260926",false))return;
    try{
      if(supplierDue(-1)==17500 && supplierItems(-1).length()==0){
        JSONArray lines=new JSONArray();addSupplierItem(lines,0,100,11000);addSupplierItem(lines,1,50,6500);
        p.edit().putString(supplierItemsKey(-1),lines.toString()).putBoolean("fix_supplier_receipt_detail_20260926",true).commit();
      }else p.edit().putBoolean("fix_supplier_receipt_detail_20260926",true).commit();
    }catch(Exception ignored){}
  }
  @Override public void onCreate(Bundle b){super.onCreate(b);WarisanTheme.apply(this);firebaseAuth = FirebaseAuth.getInstance();firestore = FirebaseFirestore.getInstance();branchAccounts=new BranchAccounts(this,firebaseAuth,firestore);ownerPassword=new OwnerPassword(this);staffSecurity=new StaffSecurity(this);live=new LiveBranchStore(this);ownerCashflow=new OwnerCashflow(this);ownerBranchOrders=new OwnerBranchOrders(this);sharedPaymentQr=new SharedPaymentQr(this);presence=new BranchPresence(this);
GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
        .requestIdToken(getString(R.string.default_web_client_id))
        .requestEmail()
        .build();
googleSignInClient = GoogleSignIn.getClient(this, gso);snapshotBeforeUpdate317();snapshotBeforeUpdate();loadMenu();
// Legacy one-off 2026-09 fixes are NOT rerun on a live shop.
// Some old patches used today's date and could delete today's stock records.
// Historic repairs remain available in code for manual recovery only.
selectedDay=date();selectedMonth=selectedDay.substring(0,7);rangeStart=selectedDay;selectedStockDay=selectedDay;selectedCashDay=selectedDay;if(b!=null){int[] saved=b.getIntArray("cart");if(saved!=null)System.arraycopy(saved,0,qty,0,Math.min(saved.length,qty.length));activePage=b.getInt("page",0);selectedDay=b.getString("selectedDay",selectedDay);selectedMonth=selectedDay.substring(0,7);rangeStart=b.getString("rangeStart",rangeStart);selectedStockDay=b.getString("selectedStockDay",selectedStockDay);selectedCashDay=b.getString("selectedCashDay",selectedCashDay);cashDailyMode=b.getBoolean("cashDailyMode",cashDailyMode);}if(branchAccounts.active()){
  sharedPaymentQr.attach();
  live.attach();
  if(branchAccounts.staff())staffSecurity.observeWorker();
}draw();}
  @Override protected void onSaveInstanceState(Bundle b){b.putIntArray("cart",qty);b.putInt("page",activePage);b.putString("selectedDay",selectedDay);b.putString("rangeStart",rangeStart);b.putString("selectedStockDay",selectedStockDay);b.putString("selectedCashDay",selectedCashDay);b.putBoolean("cashDailyMode",cashDailyMode);super.onSaveInstanceState(b);}
  void showNewUserSignup(){
    if(firebaseAuth.getCurrentUser()!=null){
      branchAccounts.registerOwner();return;
    }
    darkBuilder().setTitle("SIGN UP · PENGGUNA BARU")
      .setItems(new String[]{
        "Daftar menggunakan Email + Password",
        "Daftar menggunakan Google"
      },(d,choice)->{
        if(choice==0)staffSecurity.signupOwnerWithEmail();
        else startActivityForResult(googleSignInClient.getSignInIntent(),RC_SIGN_IN);
      }).setNegativeButton("BATAL",null).show();
  }
  @Override public void onBackPressed(){
    // System Back handles navigation. Pages do not need duplicate "Kembali"
    // buttons; dialogs still handle their own Back key normally.
    if(branchAccounts!=null&&branchAccounts.active()){
      if(activePage==17||activePage==19||activePage==16||activePage==21||activePage==22){
        activePage=3;draw();return;
      }
      if(activePage==13||activePage==20){activePage=1;draw();return;}
      if(activePage==14){activePage=5;draw();return;}
      if(branchAccounts.owner()&&(isOwnerManagementPage(activePage)||(activePage>=6&&activePage<=9))){
        activePage=4;draw();return;
      }
      if(activePage!=0){activePage=0;draw();return;}
    }
    super.onBackPressed();
  }
  void draw(){
    if(sharedPaymentQr!=null&&branchAccounts!=null)sharedPaymentQr.attach();
    if(live!=null&&branchAccounts!=null&&branchAccounts.active())live.attachDay();
    cachedStock=null;
    LinearLayout screen=col();screen.setBackgroundColor(cream);
    getWindow().setStatusBarColor(cream);
    getWindow().setNavigationBarColor(cream);
    int systemFlags=0;
    if(themeLight){
      systemFlags|=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
      if(Build.VERSION.SDK_INT>=26)systemFlags|=View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
    }
    getWindow().getDecorView().setSystemUiVisibility(systemFlags);
    if(Build.VERSION.SDK_INT>=35){
      screen.setOnApplyWindowInsetsListener((view,insets)->{
        view.setPadding(0,insets.getSystemWindowInsetTop(),0,insets.getSystemWindowInsetBottom());
        return insets;
      });
    }
    setContentView(screen);
    ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);screen.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
    body=col();body.setPadding(dp(15),dp(14),dp(15),dp(22));scroll.addView(body);
    // Every screen, including Login, Menu and both roles' subpages, shares this masthead.
    drawBrandHeader();
    if(branchAccounts!=null&&branchAccounts.blocked()){
      heading("LOG IN","Log In · Email / Password atau Google");
      action(english()?"🌐 Language: English":"🌐 Bahasa: Bahasa Melayu (Malaysia)",
        ()->chooseLanguage());
      FirebaseUser signed=firebaseAuth.getCurrentUser();
      if(signed==null){
        add(body,text("EMAIL",12,gold,true),-1,-2);
        EditText loginEmail=new EditText(this);
        loginEmail.setSingleLine(true);
        loginEmail.setHint(ui("Email"));
        loginEmail.setInputType(android.text.InputType.TYPE_CLASS_TEXT|
          android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        styleInput(loginEmail);add(body,loginEmail,-1,-2);gap(body,10);
        add(body,text("PASSWORD",12,gold,true),-1,-2);
        EditText loginPassword=new EditText(this);
        loginPassword.setSingleLine(true);
        loginPassword.setHint(ui("Password"));
        loginPassword.setInputType(android.text.InputType.TYPE_CLASS_TEXT|
          android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        styleInput(loginPassword);add(body,loginPassword,-1,-2);gap(body,12);
        action("LOG IN",()->staffSecurity.loginWithCredentials(
          loginEmail.getText().toString(),loginPassword.getText().toString()));
        gap(body,12);
        add(body,text("ATAU",13,muted,true),-1,-2);gap(body,8);
        action("Teruskan dengan Google",()->
          startActivityForResult(googleSignInClient.getSignInIntent(),RC_SIGN_IN));
        gap(body,20);
        add(body,text("Belum ada akaun? Sign Up untuk pengguna baru sahaja.",12,muted,false),-1,-2);
        action("SIGN UP · DAFTAR AKAUN BAHARU",()->showNewUserSignup());
      }else{
        if(branchAccounts.staff()){
          add(body,text("Menyemak status branch pekerja di Firebase. "+
            "Akses hanya dibuka apabila branch berstatus BUKA.",13,gold,true),-1,-2);
        }else{
          action("Log In Owner Sedia Ada",()->branchAccounts.chooseBranch());
          action("Daftar Owner Baharu / Sign Up",()->branchAccounts.registerOwner());
          if(branchAccounts.hasLegacyRecords())
            action("Owner Lama · Gunakan Data POS Asal",()->branchAccounts.linkLegacyOwner());
        }
        action("Log keluar",()->{
          if(live!=null)live.stop();
          firebaseAuth.signOut();
          googleSignInClient.signOut().addOnCompleteListener(task->draw());
        });
      }
      return;
    }
    if(branchAccounts!=null&&branchAccounts.staff()
      &&activePage!=0&&activePage!=11&&activePage!=5&&activePage!=12&&activePage!=14&&activePage!=20)activePage=0;
    if(activePage!=0){drawPage();addNavigation(screen);return;}
    add(body,text("🏪  "+(branchAccounts.staff()?"BRANCH PEKERJA: ":"BRANCH AKTIF: ")+
      branchAccounts.branchName().toUpperCase(new Locale("ms","MY")),
      13,gold,true),-1,-2);
    // Menu is for product selection only. Opening/Closing and sales totals keep their own screens.
    gap(body,5);
    LinearLayout title=row();title.addView(text("Pilih menu",20,ink,true),new LinearLayout.LayoutParams(0,-2,1));TextView historyButton=chip("HISTORY",0xff203f61,gold);add(title,historyButton,-2,-2);historyButton.setOnClickListener(v->{
      if(branchAccounts.staff())saleHistory(businessDay());
      else saleHistoryChooseDate();
     });
    add(body,title,-1,-2);gap(body,8);
    LinearLayout menuTools=row();
    menuTools.addView(text("Tekan + untuk tambah pesanan",11,muted,false),new LinearLayout.LayoutParams(0,-2,1));
    if(!branchAccounts.staff()){
      TextView manage=chip("URUS MENU",surfaceAlt,ink);add(menuTools,manage,-2,-2);
      manage.setOnClickListener(v->{activePage=6;draw();});
    }
    items=chip("0 item",surfaceAlt,gold);LinearLayout.LayoutParams itemLp=params(-2,-2);
    itemLp.leftMargin=dp(7);menuTools.addView(items,itemLp);
    add(body,menuTools,-1,-2);gap(body,14);
    ArrayList<Integer> visibleMenu=new ArrayList<>();for(int i=0;i<names.length;i++){boolean manuallyHidden=posPrefs().getBoolean("menu_hidden_"+i,false);boolean hasStock=unlimited(i)||stock(i)>0;if(!manuallyHidden&&hasStock)visibleMenu.add(i);}if(getResources().getConfiguration().screenWidthDp>=360
      &&getResources().getConfiguration().fontScale<=1.15f){
      for(int i=0;i<visibleMenu.size();i+=2){
        LinearLayout line=row();line.setGravity(Gravity.TOP);
        premiumProduct(line,visibleMenu.get(i));
        if(i+1<visibleMenu.size())premiumProduct(line,visibleMenu.get(i+1));
        else line.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        add(body,line,-1,-2);gap(body,9);
      }
    }else for(int id:visibleMenu){LinearLayout line=row();premiumProduct(line,id);add(body,line,-1,-2);gap(body,9);}
    // "Pesanan semasa" removed from MENU because confirmed orders are managed in ORDER.
    // Keep an off-screen basket container so the existing cart refresh logic remains unchanged.
    basket=col();
    gap(body,8);
    LinearLayout footer=row();footer.setPadding(dp(14),dp(10),dp(14),dp(15));footer.setBackground(premiumPanel(16,true));raiseSurface(footer,5);
    LinearLayout amount=col();add(amount,text("JUMLAH",11,muted,true),-1,-2);total=text("RM 0.00",22,gold,true);add(amount,total,-1,-2);footer.addView(amount,new LinearLayout.LayoutParams(0,-2,1));
    payButton=new Button(this);payButton.setAllCaps(false);payButton.setText(ui("Confirm Order  →"));payButton.setTextColor(WarisanTheme.readableText(onPrimary,blue,ink));payButton.setTextSize(14);payButton.setGravity(Gravity.CENTER);payButton.setPadding(dp(4),0,dp(4),dp(5));payButton.setIncludeFontPadding(false);payButton.setBackgroundTintList(null);payButton.setBackground(primaryCanvas(14));raiseSurface(payButton,4);payButton.setOnClickListener(v->confirmOrder());add(footer,payButton,140,58);add(screen,footer,-1,-2);refresh();addNavigation(screen);
  }

  void startHeaderClock(TextView view){final android.os.Handler h=new android.os.Handler(android.os.Looper.getMainLooper());final Runnable[] tick=new Runnable[1];tick[0]=()->{if(!view.isAttachedToWindow())return;view.setText(new SimpleDateFormat("dd/MM/yyyy  HH:mm:ss",Locale.US).format(new Date()));h.postDelayed(tick[0],1000);};view.post(tick[0]);}
  void product(LinearLayout pair,int id){
    LinearLayout card=row();card.setGravity(Gravity.CENTER_VERTICAL);card.setPadding(dp(10),dp(9),dp(10),dp(9));card.setBackground(cardShape(13));
    // Menu sengaja guna ikon ringan sahaja. Logo kedai kekal pada header/resit.
    TextView icon=chip(icons[id],0xff203f61,gold);icon.setTextSize(20);icon.setGravity(Gravity.CENTER);add(card,icon,46,46);
    LinearLayout info=col();info.setPadding(dp(11),0,dp(8),0);TextView name=text(names[id],15,ink,true);name.setMaxLines(2);add(info,name,-1,-2);gap(info,3);add(info,text(money(prices[id]),14,gold,true),-1,-2);
    int available=unlimited(id)?Integer.MAX_VALUE:stock(id);
    String shownStock=unlimited(id)?"Stok: Tanpa had":(live!=null&&live.enabled()&&!live.usable()?"Baki terakhir (offline): ":"Baki stok: ")+available+(available==0?" · HABIS":"")+" "+(id<3?"cucuk":"unit");
    TextView stockLabel=text(shownStock,11,available==0?0xffff4d4d:blue,true);add(info,stockLabel,-1,-2);card.addView(info,new LinearLayout.LayoutParams(0,-2,1));
    LinearLayout controls=row();controls.setGravity(Gravity.CENTER_VERTICAL);TextView minus=chip("−",surfaceAlt,ink),number=text(""+qty[id],16,ink,true),plus=chip("+",blue,onPrimary);minus.setGravity(Gravity.CENTER);number.setGravity(Gravity.CENTER);plus.setGravity(Gravity.CENTER);
    add(controls,minus,36,44);add(controls,number,30,44);add(controls,plus,36,44);add(card,controls,-2,-2);
    number.setClickable(true);number.setOnClickListener(v->editOrderQuantity(id));
    minus.setOnClickListener(v->{qty[id]=Math.max(0,qty[id]-1);draw();});
    plus.setAlpha(available<=qty[id]?.35f:1f);plus.setEnabled(available>qty[id]);plus.setOnClickListener(v->stockLimit(id,1));
    LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.setMargins(dp(2),0,dp(2),0);pair.addView(card,cp);
  }
  void editOrderQuantity(int id){
    EditText input=new EditText(this);input.setSingleLine(true);input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);input.setText(""+qty[id]);input.setSelectAllOnFocus(true);input.setHint(ui("Masukkan kuantiti"));styleInput(input);
    AlertDialog dialog=darkBuilder().setTitle("Kuantiti · "+names[id]).setMessage(unlimited(id)?"Masukkan jumlah yang customer beli.":"Stok tersedia: "+stock(id)).setView(input).setPositiveButton("OK",null).setNegativeButton("Batal",null).create();
    dialog.setOnShowListener(v->{styleDarkDialogNow(dialog);input.requestFocus();dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x->{try{String raw=input.getText().toString().trim();if(raw.isEmpty())throw new NumberFormatException();int value=Integer.parseInt(raw);if(value<0||value>100000)throw new NumberFormatException();if(!unlimited(id)&&value>stock(id)){message("Stok "+names[id]+" hanya tinggal "+stock(id)+".");return;}qty[id]=value;dialog.dismiss();draw();}catch(Exception e){message("Masukkan nombor 0 hingga 100000.");}});});
    dialog.show();
  }

  void refresh(){items.setText(count()+" "+ui("item"));total.setText(money(sum()));payButton.setAlpha(sum()==0?.55f:1f);basket.removeAllViews();
    if(count()==0){TextView empty=text("Belum ada pesanan. Pilih menu di atas.",13,muted,false);empty.setPadding(0,dp(13),0,dp(13));add(basket,empty,-1,-2);return;}
    for(int i=0;i<qty.length;i++)if(qty[i]>0){final int id=i;LinearLayout r=row();r.addView(text(names[i]+" × "+qty[i],14,ink,true),new LinearLayout.LayoutParams(0,dp(39),1));add(r,text(money(qty[i]*prices[i]),13,blue,true),-2,-2);TextView minus=chip("−",0xffc83f46,Color.WHITE);LinearLayout.LayoutParams m=params(32,30);m.leftMargin=dp(8);r.addView(minus,m);minus.setOnClickListener(v->{qty[id]--;draw();});add(basket,r,-1,-2);}
  }
  private static boolean isOwnerManagementPage(int page){return page==1||page==13||page==15;}
  void addNavigation(LinearLayout screen){
    LinearLayout nav=row();nav.setBackgroundColor(cream);nav.setPadding(dp(7),dp(5),dp(7),dp(7));
    boolean worker=branchAccounts.staff();
    String[] labels=worker?new String[]{"MENU","ORDER","SALE","SETTING"}:new String[]{"MENU","ORDER","SALE","SETTING"};
    int[] pages=worker?new int[]{0,11,12,5}:new int[]{0,11,3,4};
    for(int i=0;i<labels.length;i++){
      final int page=pages[i];
      boolean selected=(activePage==page)||(worker&&page==5&&activePage==14)||(page==3&&(activePage==2||activePage==16||activePage==17||activePage==18||activePage==19||activePage==21||activePage==22))||(page==4&&((activePage>=4&&activePage<=9)||isOwnerManagementPage(activePage)));
      int background=selected?blue:navOff,foreground=selected?onPrimary:navOffText;
      TextView tab=text(labels[i],12,foreground,true);
      String[] glyphs={"⌂","▤","▥","⚙"};tab.setText(glyphs[i]+"\n"+ui(labels[i]));tab.setContentDescription(ui(labels[i]));
      tab.setTextColor(WarisanTheme.readableText(foreground,background,ink));
      tab.setGravity(Gravity.CENTER);
      tab.setMinHeight(dp(48));
      tab.setPadding(dp(2),dp(4),dp(2),dp(9));
      tab.setMaxLines(2);
      tab.setEllipsize(android.text.TextUtils.TruncateAt.END);
      tab.setSelected(selected);
      GradientDrawable tabShape=shape(background,10);
      if(!selected)tabShape.setStroke(dp(1),surfaceAlt);
      tab.setBackground(selected?primaryCanvas(14):new SatayCanvas(dp(14),dp(1),navOff,navOff,surfaceAlt));raiseSurface(tab,3);
      surfacePressFeedback(tab,10);
      LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(62),1);
      p.setMargins(dp(2),0,dp(2),0);
      nav.addView(tab,p);
      tab.setOnClickListener(v->{activePage=page;draw();});
    }
    add(screen,nav,-1,-2);
  }
  void drawBrandHeader(){
    LinearLayout brand=row();
    brand.setPadding(dp(13),dp(12),dp(13),dp(18));
    brand.setBackground(premiumPanel(17,true));raiseSurface(brand,5);
    add(brand,brandLogoBadge(46),46,46);
    LinearLayout copy=col();
    copy.setPaddingRelative(dp(9),0,0,0);
    add(copy,text("SATAY CORNER",17,gold,true),-1,-2);
    gap(copy,3);
    TextView clock=text("",10,muted,false);
    add(copy,clock,-1,-2);
    startHeaderClock(clock);
    brand.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
    add(body,brand,-1,-2);
    gap(body,12);
  }
  TextView pageTitle(String title){
    TextView label=text(title,24,ink,true);
    if(Build.VERSION.SDK_INT>=28)label.setAccessibilityHeading(true);
    return label;
  }
  void heading(String title,String subtitle){
    add(body,pageTitle(title),-1,-2);
    if(subtitle!=null&&!subtitle.isEmpty()){
      gap(body,4);add(body,text(subtitle,12,muted,false),-1,-2);
    }
    gap(body,10);
  }
  // Account email comes from the currently authenticated Firebase user, never
  // from a saved local role or a shop's transaction preferences.
  void showSignedInEmail(){
    FirebaseUser signed=firebaseAuth==null?null:firebaseAuth.getCurrentUser();
    if(signed==null)return;
    String email=signed.getEmail();
    String account=branchAccounts!=null&&branchAccounts.active()
      ?(branchAccounts.staff()?"PEKERJA":"OWNER"):"AKAUN";
    LinearLayout panel=col();panel.setPadding(dp(11),dp(7),dp(11),dp(7));
    panel.setBackground(cardShape(12));
    add(panel,text("✓  LOG IN · "+account,11,gold,true),-1,-2);gap(panel,3);
    TextView address=text(email==null||email.trim().isEmpty()
      ?"Email akaun tidak tersedia":email.trim(),13,ink,true);
    address.setMaxLines(2);
    address.setEllipsize(android.text.TextUtils.TruncateAt.END);
    add(panel,address,-1,-2);
    add(body,panel,-1,-2);gap(body,9);
  }
  void action(String label,Runnable callback){
    TextView button=text(ui(label)+"   ›",14,ink,true);
    button.setMinHeight(dp(48));
    button.setPadding(dp(12),dp(8),dp(12),dp(8));
    button.setLineSpacing(dp(2),1f);
    button.setBackground(premiumPanel(14,false));raiseSurface(button,3);
    surfacePressFeedback(button,14);
    add(body,button,-1,-2);gap(body,6);
    button.setOnClickListener(v->callback.run());
  }
  void salesSummary(LinearLayout parent,String title,String value,String cash,String qr,String subtitle,Runnable tap){
    LinearLayout card=col();card.setPadding(dp(15),dp(12),dp(15),dp(12));
    card.setBackground(premiumPanel(18,true));raiseSurface(card,5);
    add(card,text(title,11,muted,true),-1,-2);gap(card,7);
    TextView figure=text(value,32,gold,true);figure.setMaxLines(2);add(card,figure,-1,-2);
    gap(card,5);add(card,text(subtitle,11,muted,false),-1,-2);gap(card,10);
    View divider=new View(this);divider.setBackgroundColor(surfaceAlt);add(card,divider,-1,1);gap(card,8);
    LinearLayout payments=row();
    for(String[] item:new String[][]{{"CASH",cash},{"QR",qr}}){
      LinearLayout part=col();add(part,text(item[0],10,muted,true),-1,-2);gap(part,5);
      add(part,text(item[1],16,ink,true),-1,-2);
      payments.addView(part,new LinearLayout.LayoutParams(0,-2,1));
    }
    add(card,payments,-1,-2);add(parent,card,-1,-2);
    if(tap!=null){surfacePressFeedback(card,14);card.setOnClickListener(v->tap.run());}
  }
  void metric(LinearLayout row,String title,String value,int highlight,Runnable tap){
    LinearLayout card=col();
    card.setGravity(Gravity.CENTER_VERTICAL);
    card.setPadding(dp(12),dp(12),dp(12),dp(17));
    card.setMinimumHeight(dp(96));
    card.setBackground(premiumPanel(16,false));raiseSurface(card,4);
    TextView name=text(title,11,muted,true);
    add(card,name,-1,-2);gap(card,5);
    add(card,text(value,value.startsWith("RM")?16:20,highlight,true),-1,-2);
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);
    p.setMargins(dp(3),0,dp(3),0);
    row.addView(card,p);
    if(tap!=null){surfacePressFeedback(card,12);card.setOnClickListener(v->tap.run());}
  }
  /** Green means earned profit, red means a loss, grey means break-even. */
  int profitColor(int cents){
    if(cents>0)return themeLight?0xff007D45:0xff4AF0A0;
    if(cents<0)return themeLight?0xffB42332:0xffff727B;
    return muted;
  }
  /** The product quantities here belong to the active branch's LOCAL POS only. */
  void drawProductSalesSummary(String day){
    int[] sold=soldNetBetween(day,day);
    int chicken=sold.length>0?sold[0]:0,beef=sold.length>1?sold[1]:0;
    boolean en=english();
    add(body,text((en?"DAILY SKEWERS · LOCAL POS · ":"JUALAN CUCUK HARIAN · POS TEMPATAN · ")+
      branchAccounts.branchName().toUpperCase(Locale.ROOT),13,gold,true),-1,-2);
    gap(body,7);
    LinearLayout counts=row();
    metric(counts,en?"CHICKEN SATAY":"SATE AYAM",chicken+" "+(en?"skewers":"cucuk"),
      themeLight?0xff087F65:0xff4ADEB9,null);
    metric(counts,en?"BEEF SATAY":"SATE DAGING",beef+" "+(en?"skewers":"cucuk"),
      themeLight?0xffA75D0B:0xffFFC46C,null);
    add(body,counts,-1,-2);gap(body,9);
    LinearLayout chartCard=col();
    chartCard.setPadding(dp(12),dp(13),dp(12),dp(10));
    chartCard.setBackground(cardShape(16));
    add(chartCard,text(en?"LAST 7 DAYS · CHICKEN VS BEEF":
      "GRAF 7 HARI · AYAM VS DAGING",13,ink,true),-1,-2);
    gap(chartCard,4);
    add(chartCard,text(en?"Daily number of skewers, ending "+day:
      "Bilangan cucuk sehari sehingga "+day,11,muted,false),-1,-2);
    // add() applies dp itself: passing dp(214) made this chart twice as tall.
    // The seven dates now use compact horizontal bars instead.
    add(chartCard,new ProductSalesChart(this,day),-1,196);
    add(body,chartCard,-1,-2);gap(body,6);
    add(body,text(en?
      "Quantities include only recorded, non-refunded sales on this device, not every branch.":
      "Kuantiti berdasarkan jualan tidak dipulangkan yang direkod pada telefon ini sahaja, bukan semua cawangan.",
      11,muted,false),-1,-2);
    gap(body,12);
  }
  boolean legacySupplierRestock(JSONObject e){
    String c=e==null?"":e.optString("category","");if(!c.startsWith("Restock · "))return false;String item=c.substring("Restock · ".length()).trim();for(int id=0;id<names.length;id++)if(names[id].equals(item)&&supplierItem(id))return true;return false;
  }
  int[] cashTotals(String month){int[] totals=new int[2];JSONArray entries=entries("cash_entries");for(int i=0;i<entries.length();i++){JSONObject e=entries.optJSONObject(i);if(e==null||legacySupplierRestock(e)||!month.equals(e.optString("month")))continue;int amount=e.optInt("amount");if(amount>=0)totals[0]+=amount;else totals[1]-=amount;}return totals;}
  int[] cashTotalsDay(String day){int[] totals=new int[2];JSONArray list=entries("cash_entries");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null||legacySupplierRestock(e)||!day.equals(entryDay(e)))continue;int amount=e.optInt("amount");if(amount>=0)totals[0]+=amount;else totals[1]-=amount;}return totals;}
  int damageTotalDay(String day){int n=0;JSONArray list=entries("stock_damage");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e!=null&&!e.optBoolean("stockReset",false)&&day.equals(entryDay(e)))n+=e.optInt("cost");}return n;}
  boolean personalCash(JSONObject e){if(e==null)return false;if(e.optBoolean("personal",false))return true;String c=e.optString("category","");return e.optInt("amount",0)<0&&(c.equals("Pengeluaran Peribadi")||c.equals("Rokok · Peribadi")||c.equals("Nescafe / Minuman · Peribadi")||c.equals("Makan / Air kedai · Peribadi")||c.equals("Makan / Minum · Peribadi"));}
  boolean stockPurchaseCash(JSONObject e){String c=e==null?"":e.optString("category","");return c.startsWith("Bayaran Pembekal · ")||c.startsWith("Tambah stok · ")||c.startsWith("Restock · ")||"Sate mentah".equals(c);}
  int personalTotal(String period,boolean daily){int n=0;JSONArray list=entries("cash_entries");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null||!personalCash(e))continue;boolean match=daily?period.equals(entryDay(e)):period.equals(e.optString("month"));if(match&&e.optInt("amount")<0)n-=e.optInt("amount");}return n;}
  int operatingExpenseTotal(String period,boolean daily){int n=0;JSONArray list=entries("cash_entries");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null||legacySupplierRestock(e)||personalCash(e)||stockPurchaseCash(e))continue;boolean match=daily?period.equals(entryDay(e)):period.equals(e.optString("month"));if(match&&e.optInt("amount")<0)n-=e.optInt("amount");}return n;}
  int cashCategoryTotal(String period,boolean daily,String... categories){int n=0;JSONArray list=entries("cash_entries");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null)continue;boolean match=daily?period.equals(entryDay(e)):period.equals(e.optString("month"));if(!match||e.optInt("amount",0)>=0)continue;String c=e.optString("category","");for(String wanted:categories)if(wanted.equals(c)){n-=e.optInt("amount");break;}}return n;}
  int supplierPaidTotal(String period,boolean daily){int n=0;JSONArray list=entries("cash_entries");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null)continue;boolean match=daily?period.equals(entryDay(e)):period.equals(e.optString("month"));if(match&&e.optInt("amount",0)<0&&e.optString("category","").startsWith("Bayaran Pembekal · "))n-=e.optInt("amount");}return n;}
  int businessCashBalance(){long total=0;for(String key:posPrefs().getAll().keySet())if(key.matches("sales_\\d{4}-\\d{2}-\\d{2}"))total+=posPrefs().getInt(key,0);JSONArray list=entries("cash_entries");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e!=null&&!legacySupplierRestock(e)&&!personalCash(e))total+=e.optInt("amount");}return (int)Math.max(Integer.MIN_VALUE,Math.min(Integer.MAX_VALUE,total));}
  int productCostBetween(String start,String end){long total=0;JSONArray sales=entries("stock_sales");for(int i=0;i<sales.length();i++){JSONObject sale=sales.optJSONObject(i);if(sale==null||sale.optBoolean("refunded",false))continue;String day=entryDay(sale);if(day.compareTo(start)<0||day.compareTo(end)>0)continue;JSONArray q=sale.optJSONArray("qty");if(q==null)continue;int storedCost=sale.optInt("costTotal",-1);if(storedCost>=0){total+=storedCost;continue;}for(int id=0;id<Math.min(q.length(),names.length);id++){int units=Math.max(0,q.optInt(id));if(units>0&&!unlimited(id))total+=restockCost(id,units);}}return (int)Math.min(Integer.MAX_VALUE,total);}
  int refundedSalesBetween(String start,String end){int total=0;JSONArray sales=entries("stock_sales");for(int i=0;i<sales.length();i++){JSONObject sale=sales.optJSONObject(i);if(sale!=null&&sale.optBoolean("refunded",false)){String day=entryDay(sale);if(day.compareTo(start)>=0&&day.compareTo(end)<=0)total+=saleTotal(sale);}}return total;}
  int businessProfit(String period,boolean daily){String start=daily?period:period+"-01",end=daily?period:period+"-31";int netSales=saleTotalBetween(start,end);return netSales-productCostBetween(start,end)-operatingExpenseTotal(period,daily);}
  void chooseStockDay(){pickDay("Pilih tarikh stok",selectedStockDay,value->{selectedStockDay=value;draw();});}
  void chooseCashDay(){pickDay("Pilih tarikh duit",selectedCashDay,value->{selectedCashDay=value;selectedMonth=value.substring(0,7);draw();});}
  String supplierDueKey(int group){return group<0?"supplier_due_sate":group==5?"supplier_due_laksa":group==6?"supplier_due_kuih":"supplier_due_item_"+group;}
  int supplierDue(int group){return Math.max(0,posPrefs().getInt(supplierDueKey(group),0));}
  int supplierDue(){int total=supplierDue(-1);for(int id=3;id<names.length;id++)if(id!=4&&supplierItem(id))total+=supplierDue(id);return total;}
  String supplierItemsKey(int group){return group<0?"supplier_items_sate":"supplier_items_"+group;}
  JSONArray supplierItems(int group){try{return new JSONArray(posPrefs().getString(supplierItemsKey(group),"[]"));}catch(Exception e){return new JSONArray();}}
  void addSupplierItem(JSONArray list,int id,int units,int cost)throws Exception{
    JSONObject x=new JSONObject();x.put("item",id);x.put("name",names[id]);x.put("qty",units);x.put("unitCost",costUnit(id));x.put("pack",costPack(id));x.put("subtotal",cost);list.put(x);
  }
  String supplierItemsText(JSONArray list){
    StringBuilder b=new StringBuilder();
    for(int i=0;i<list.length();i++){JSONObject x=list.optJSONObject(i);if(x==null)continue;int q=x.optInt("qty"),unit=x.optInt("unitCost"),pack=Math.max(1,x.optInt("pack",1)),sub=x.optInt("subtotal");
      if(b.length()>0)b.append("\n");b.append(x.optString("name","Item")).append(": ").append(q).append(q>0&&(x.optInt("item",-1)<3)?" cucuk":" unit").append(" × ").append(money(unit));
      if(pack>1)b.append(" / ").append(pack).append(" unit");b.append(" = ").append(money(sub));
    }return b.toString();
  }
  boolean sateItem(int id){return id>=0&&id<3;}
  boolean supplierItem(int id){return sateItem(id)||posPrefs().getBoolean("menu_supplier_"+id,id==5||id==6);}
  int totalMoneyBalance(){long total=0;for(String key:posPrefs().getAll().keySet())if(key.matches("sales_\\d{4}-\\d{2}-\\d{2}"))total+=posPrefs().getInt(key,0);JSONArray list=entries("cash_entries");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e!=null&&!legacySupplierRestock(e))total+=e.optInt("amount");}return (int)Math.max(Integer.MIN_VALUE,Math.min(Integer.MAX_VALUE,total));}
  String supplierReceiptDate(String raw){
    if(raw==null||raw.trim().isEmpty())return "Tarikh tidak diketahui";
    String v=raw.trim();
    String[] patterns={"yyyy-MM-dd HH:mm:ss","yyyy-MM-dd HH:mm","dd/MM/yyyy HH:mm:ss","dd/MM/yyyy HH:mm","dd/MM/yy HH:mm"};
    for(String pattern:patterns){try{SimpleDateFormat in=new SimpleDateFormat(pattern,Locale.US);in.setLenient(false);Date d=in.parse(v);if(d!=null)return new SimpleDateFormat("dd/MM/yyyy HH:mm",Locale.US).format(d);}catch(Exception ignored){}}
    if(v.matches("\\d{4}-\\d{2}-\\d{2}")){try{return new SimpleDateFormat("dd/MM/yyyy",Locale.US).format(new SimpleDateFormat("yyyy-MM-dd",Locale.US).parse(v));}catch(Exception ignored){}}
    return v;
  }
  String supplierReceipt(int original,int deduction,int paid,String remark,String receiptTime,String details){StringBuilder b=new StringBuilder();
    String shopName=posPrefs().getString("shop_name","SATAY CORNER");b.append(centerReceipt(shopName));
    String phone=posPrefs().getString("receipt_phone","");if(!phone.isEmpty())b.append(centerReceipt("Tel: "+phone));
    String email=posPrefs().getString("receipt_email","");if(!email.isEmpty())b.append(centerReceipt(email));
    b.append("--------------------------------\n").append(centerReceipt("RESIT BAYARAN PEMBEKAL"))
      .append(line("Tarikh",supplierReceiptDate(receiptTime))).append("--------------------------------\n");
    if(!details.isEmpty())b.append("PECAHAN STOK\n").append(details).append("\n--------------------------------\n");
    b.append(line("Jumlah asal",money(original))).append(line("Jumlah tolakan",money(deduction)))
      .append("--------------------------------\n").append(line("JUMLAH DIBAYAR",money(paid)));
    if(!remark.trim().isEmpty())b.append("--------------------------------\nRemark:\n").append(remark.trim()).append("\n");
    b.append("================================\n").append(centerReceipt("TELAH DIBAYAR")).append(ownerReceipt()).append("\n");return b.toString();}
  void showSupplierReceipt(String printed,int original,int deduction,int paid,String remark,String receiptTime,String details){
    // Dark rounded preview frame + white printer-style receipt with breathing room.
    LinearLayout previewFrame=col();previewFrame.setPadding(dp(12),dp(4),dp(12),dp(8));previewFrame.setBackground(shape(cream,20));
    ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(true);previewFrame.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
    int receiptText=0xff26384c,receiptMuted=0xff66788a;
    LinearLayout sheet=col();sheet.setPadding(dp(20),dp(14),dp(20),dp(16));sheet.setBackground(shape(Color.WHITE,10));scroll.addView(sheet);
    ImageView logo=brandLogoBadge(74);LinearLayout logoRow=row();logoRow.setGravity(Gravity.CENTER);add(logoRow,logo,74,74);add(sheet,logoRow,-1,-2);gap(sheet,5);
    TextView brand=text(posPrefs().getString("shop_name","SATAY CORNER"),17,blue,true);brand.setGravity(Gravity.CENTER);add(sheet,brand,-1,-2);
    String phone=posPrefs().getString("receipt_phone","");TextView contact=text(phone.isEmpty()?"No. telefon belum diisi":"Tel: "+phone,11,receiptMuted,false);contact.setGravity(Gravity.CENTER);add(sheet,contact,-1,-2);
    String email=posPrefs().getString("receipt_email","");if(!email.isEmpty()){TextView mail=text(email,11,receiptMuted,false);mail.setGravity(Gravity.CENTER);add(sheet,mail,-1,-2);}
    receiptRule(sheet);TextView title=text("RESIT BAYARAN PEMBEKAL",14,blue,true);title.setGravity(Gravity.CENTER);add(sheet,title,-1,-2);gap(sheet,9);
    receiptRowLight(sheet,"Tarikh",supplierReceiptDate(receiptTime),false);receiptRule(sheet);
    if(!details.isEmpty()){TextView dl=text("PECAHAN STOK",11,receiptMuted,true);add(sheet,dl,-1,-2);gap(sheet,4);for(String lineText:details.split("\\n")){TextView dv=text(lineText,12,receiptText,false);add(sheet,dv,-1,-2);gap(sheet,3);}receiptRule(sheet);}
    receiptRowLight(sheet,"Jumlah asal",money(original),false);gap(sheet,7);receiptRowLight(sheet,"Jumlah tolakan",money(deduction),false);receiptRule(sheet);receiptRowLight(sheet,"JUMLAH DIBAYAR",money(paid),true);
    if(!remark.trim().isEmpty()){receiptRule(sheet);TextView rl=text("REMARK",11,receiptMuted,true);add(sheet,rl,-1,-2);gap(sheet,4);TextView rv=text(remark.trim(),13,receiptText,false);add(sheet,rv,-1,-2);}
    receiptRule(sheet);TextView status=text("TELAH DIBAYAR",13,blue,true);status.setGravity(Gravity.CENTER);add(sheet,status,-1,-2);
    String owner=ownerDisplay();if(!owner.isEmpty()){gap(sheet,8);TextView owned=text("DIMILIKI OLEH : "+owner,10,receiptMuted,true);owned.setGravity(Gravity.CENTER);add(sheet,owned,-1,-2);}
    AlertDialog dialog=darkBuilder().setTitle("PREVIEW RESIT PEMBEKAL").setView(previewFrame).setPositiveButton("Cetak resit",(d,w)->print(printed)).setNeutralButton("Share",(d,w)->shareReceiptImage(sheet,"resit-pembekal")).setNegativeButton("Tutup",null).create();applyDarkReportDialog(dialog);
  }
  String saleReportStart(){if(salesReportMode==0)return selectedDay;if(salesReportMode==1)return selectedMonth+"-01";return salesReportStart.isEmpty()?selectedDay:salesReportStart;}
  String saleReportEnd(){if(salesReportMode==0)return selectedDay;if(salesReportMode==1)return selectedMonth+"-31";return salesReportEnd.isEmpty()?selectedDay:salesReportEnd;}
  int saleTotalBetween(String start,String end){int total=0;JSONArray list=entries("stock_sales");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null||e.optBoolean("refunded",false))continue;String d=entryDay(e);if(d.compareTo(start)>=0&&d.compareTo(end)<=0)total+=saleTotal(e);}return total;}
  int saleCountBetween(String start,String end){int total=0;JSONArray list=entries("stock_sales");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null||e.optBoolean("refunded",false))continue;String d=entryDay(e);if(d.compareTo(start)>=0&&d.compareTo(end)<=0){JSONArray q=e.optJSONArray("qty");if(q!=null)for(int n=0;n<q.length();n++)total+=Math.max(0,q.optInt(n));}}return total;}
  int transactionCountBetween(String start,String end){int total=0;JSONArray list=entries("stock_sales");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null||e.optBoolean("refunded",false))continue;String d=entryDay(e);if(d.compareTo(start)>=0&&d.compareTo(end)<=0)total++;}return total;}
  int[] soldNetBetween(String start,String end){int[] sold=new int[names.length];JSONArray list=entries("stock_sales");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null||e.optBoolean("refunded",false))continue;String d=entryDay(e);if(d.compareTo(start)<0||d.compareTo(end)>0)continue;JSONArray q=e.optJSONArray("qty");if(q!=null)for(int n=0;n<Math.min(q.length(),sold.length);n++)sold[n]+=Math.max(0,q.optInt(n));}return sold;}
  int paymentKind(JSONObject e){if(e!=null&&SatayDelivery.isPlatform(e.optString("method")))return 4;String m=e==null?"":e.optString("method",e.optString("paymentMethod","")).trim().toLowerCase(Locale.US);if(m.contains("tunai")||m.equals("cash")||m.equals("edar"))return 1;if(m.contains("qr")||m.contains("touch")||m.contains("tng")||m.contains("duitnow")||m.contains("online")||m.contains("bank"))return 2;return 0;}
  int paymentTotalBetween(String start,String end,String methodPart){int wanted=methodPart.toLowerCase(Locale.US).contains("tunai")?1:2,total=0;JSONArray list=entries("stock_sales");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null||e.optBoolean("refunded",false))continue;String d=entryDay(e);if(d.compareTo(start)<0||d.compareTo(end)>0)continue;if(paymentKind(e)==wanted)total+=saleTotal(e);}return total;}
  int paymentUnknownBetween(String start,String end){int total=0;JSONArray list=entries("stock_sales");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null||e.optBoolean("refunded",false))continue;String d=entryDay(e);if(d.compareTo(start)<0||d.compareTo(end)>0)continue;if(paymentKind(e)==0)total+=saleTotal(e);}return total;}
  void chooseSalesReportRange(){pickDay("Tarikh mula",salesReportStart.isEmpty()?selectedDay:salesReportStart,start->{salesReportStart=start;pickDay("Tarikh akhir",salesReportEnd.isEmpty()?selectedDay:salesReportEnd,end->{if(end.compareTo(start)<0){message("Tarikh akhir mesti selepas tarikh mula.");return;}salesReportEnd=end;salesReportMode=2;draw();});});}
  void addReportTabs(){
    LinearLayout tabs=row();String[] labels={"HARIAN","BULANAN","TARIKH"};for(int i=0;i<3;i++){final int m=i;TextView b=chip(labels[i],salesReportMode==i?gold:0xff173b60,salesReportMode==i?0xff17202c:Color.WHITE);b.setGravity(Gravity.CENTER);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(40),1);p.setMargins(dp(3),0,dp(3),0);tabs.addView(b,p);b.setOnClickListener(v->{if(m==2){chooseSalesReportRange();return;}salesReportMode=m;draw();});}add(body,tabs,-1,-2);gap(body,9);
    if(salesReportMode==0)action("Tarikh: "+selectedDay,()->chooseSalesDay());else if(salesReportMode==1)action("Bulan: "+monthLabel(selectedMonth),()->chooseMonth());else action("Dari "+saleReportStart()+"  hingga  "+saleReportEnd(),()->chooseSalesReportRange());
  }
  void addSalesBreakdown(String start,String end){
    int[] sold=soldNetBetween(start,end);int total=saleTotalBetween(start,end),allQty=0;for(int n:sold)allQty+=n;
    LinearLayout pieCard=col();pieCard.setPadding(dp(12),dp(12),dp(12),dp(12));pieCard.setBackground(premiumPanel(14,false));
    add(pieCard,text("PECAHAN JUALAN · NILAI",13,ink,true),-1,-2);gap(pieCard,8);add(pieCard,new SalesPieChart(sold),-1,220);add(body,pieCard,-1,-2);gap(body,10);

    LinearLayout detail=col();detail.setPadding(dp(12),dp(12),dp(12),dp(12));detail.setBackground(premiumPanel(14,false));
    add(detail,text("DETAIL JUALAN MENGIKUT PRODUK",13,ink,true),-1,-2);gap(detail,8);
    LinearLayout head=row();head.setGravity(Gravity.CENTER_VERTICAL);
    TextView h1=text("MENU",10,muted,true);TextView h2=text("KUANTITI",10,muted,true);TextView h3=text("JUMLAH / %",10,muted,true);
    head.addView(h1,new LinearLayout.LayoutParams(0,dp(28),1.35f));head.addView(h2,new LinearLayout.LayoutParams(0,dp(28),.8f));head.addView(h3,new LinearLayout.LayoutParams(0,dp(28),1.15f));add(detail,head,-1,28);
    int sateQty=0,sateValue=0;
    for(int i=0;i<names.length;i++){
      if(sold[i]<=0)continue;
      int value=sold[i]*prices[i];if(i<3){sateQty+=sold[i];sateValue+=value;}
      double pct=total<=0?0:(value*100.0/total);
      LinearLayout r=row();r.setGravity(Gravity.CENTER_VERTICAL);r.setPadding(0,dp(4),0,dp(4));
      TextView nm=text(icons[i]+"  "+names[i],11,ink,true);nm.setSingleLine(true);nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
      String unit=i<3?" cucuk":i==5?" mangkuk":" unit";
      TextView qty=text(sold[i]+unit,10,muted,true);qty.setGravity(Gravity.CENTER);
      TextView val=text(money(value)+"\n"+String.format(Locale.US,"%.1f%%",pct),10,gold,true);val.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
      r.addView(nm,new LinearLayout.LayoutParams(0,dp(46),1.35f));r.addView(qty,new LinearLayout.LayoutParams(0,dp(46),.8f));r.addView(val,new LinearLayout.LayoutParams(0,dp(46),1.15f));
      add(detail,r,-1,46);
    }
    if(allQty==0)add(detail,text("Belum ada item terjual untuk tempoh ini.",12,muted,false),-1,-2);
    LinearLayout totalRow=row();totalRow.setPadding(0,dp(7),0,0);TextView tl=text("JUMLAH",11,blue,true);totalRow.addView(tl,new LinearLayout.LayoutParams(0,-2,1));add(totalRow,text(allQty+" item  ·  "+money(total),11,blue,true),-2,-2);add(detail,totalRow,-1,-2);
    add(body,detail,-1,-2);gap(body,10);

    if(sateQty>0){
      LinearLayout sate=col();sate.setPadding(dp(12),dp(12),dp(12),dp(12));sate.setBackground(premiumPanel(14,false));add(sate,text("DETAIL SATE · PECAHAN",13,ink,true),-1,-2);gap(sate,7);
      for(int i=0;i<3;i++){if(sold[i]<=0)continue;double pct=sateValue<=0?0:(sold[i]*prices[i]*100.0/sateValue);LinearLayout r=row();r.setGravity(Gravity.CENTER_VERTICAL);TextView a=text(names[i],11,ink,true);r.addView(a,new LinearLayout.LayoutParams(0,dp(38),1));add(r,text(sold[i]+" cucuk",10,muted,true),dp(78),dp(38));TextView v=text(money(sold[i]*prices[i])+" · "+String.format(Locale.US,"%.1f%%",pct),10,gold,true);v.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);add(r,v,dp(120),dp(38));add(sate,r,-1,38);}
      add(sate,text("Jumlah sate: "+sateQty+" cucuk  ·  "+money(sateValue),11,blue,true),-1,-2);add(body,sate,-1,-2);gap(body,10);
    }
  }
  void addPaymentBreakdown(String start,String end){
    int cash=paymentTotalBetween(start,end,"tunai"),qr=paymentTotalBetween(start,end,"qr"),unknown=paymentUnknownBetween(start,end),total=saleTotalBetween(start,end);
    LinearLayout card=col();card.setPadding(dp(12),dp(12),dp(12),dp(12));card.setBackground(premiumPanel(14,false));add(card,text("KAEDAH BAYARAN",13,ink,true),-1,-2);gap(card,8);
    String[] n={"Tunai","QR / Online","Tidak dikenal pasti"};int[] v={cash,qr,unknown};for(int i=0;i<3;i++){LinearLayout r=row();r.addView(text(n[i],12,ink,true),new LinearLayout.LayoutParams(0,-2,1));double pct=total<=0?0:v[i]*100.0/total;add(r,text(money(v[i])+"   "+String.format(Locale.US,"%.1f%%",pct),12,i==0?gold:(i==1?blue:muted),true),-2,-2);add(card,r,-1,-2);gap(card,7);}add(body,card,-1,-2);gap(body,10);
  }
  void addRecentTransactions(String start,String end){
    JSONArray list=entries("stock_sales");LinearLayout card=col();card.setPadding(dp(12),dp(12),dp(12),dp(12));card.setBackground(premiumPanel(14,false));add(card,text("TRANSAKSI TERKINI",13,ink,true),-1,-2);gap(card,7);int shown=0;
    for(int i=list.length()-1;i>=0&&shown<8;i--){JSONObject e=list.optJSONObject(i);if(e==null||e.optBoolean("refunded",false))continue;String d=entryDay(e);if(d.compareTo(start)<0||d.compareTo(end)>0)continue;String tm=e.optString("time","");String clock=tm.length()>=16?tm.substring(11):tm;LinearLayout r=row();add(r,text(clock,11,muted,true),dp(52),-2);TextView desc=text(saleItemsText(e).replace("\n"," · "),11,ink,false);desc.setMaxLines(1);desc.setEllipsize(android.text.TextUtils.TruncateAt.END);r.addView(desc,new LinearLayout.LayoutParams(0,-2,1));add(r,text(money(saleTotal(e)),11,gold,true),-2,-2);add(card,r,-1,-2);gap(card,6);shown++;}
    if(shown==0)add(card,text("Tiada transaksi untuk tempoh ini.",12,muted,false),-1,-2);add(body,card,-1,-2);gap(body,10);
  }

  boolean cashCategoryMatches(JSONObject e,String category){
    String c=e.optString("category","");
    if("Bayaran Pembekal".equals(category))return c.startsWith("Bayaran Pembekal · ");
    if("Bahan Lain".equals(category))return c.equals("Bahan lain")||c.equals("Barang plastik")||c.equals("Lain-lain");
    if("Pengeluaran Peribadi".equals(category))return personalCash(e);
    if("Duit Masuk".equals(category))return e.optInt("amount",0)>0&&!legacySupplierRestock(e);
    if("Duit Keluar".equals(category))return e.optInt("amount",0)<0&&!legacySupplierRestock(e)&&!personalCash(e);
    return c.equals(category);
  }
  void filteredCashHistory(String title,String category){
    LinearLayout box=col();box.setPadding(dp(16),dp(12),dp(16),dp(12));box.setBackgroundColor(cream);
    ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setBackgroundColor(cream);sc.addView(box);
    JSONArray list=entries("cash_entries");int found=0,total=0;
    for(int i=list.length()-1;i>=0;i--){JSONObject e=list.optJSONObject(i);if(e==null||!cashCategoryMatches(e,category))continue;found++;int a=e.optInt("amount",0);total+=a;String when=e.optString("time",e.optString("date",""));String cat=e.optString("category",category),note=e.optString("note",e.optString("remark",""));LinearLayout row=col();row.setPadding(dp(12),dp(10),dp(12),dp(10));row.setBackground(premiumPanel(12,false));add(row,text(cat+"   "+money(Math.abs(a)),12,a>=0?0xff46c979:0xffff6b6b,true),-1,-2);add(row,text(when+(note.isEmpty()?"":"\n"+note),10,muted,false),-1,-2);add(box,row,-1,-2);gap(box,7);}
    if(found==0)add(box,text("Belum ada rekod "+title.toLowerCase(new Locale("ms","MY"))+".",12,muted,false),-1,-2);else{gap(box,6);add(box,text("Jumlah rekod: "+found+"   ·   Nilai: "+money(Math.abs(total)),12,gold,true),-1,-2);}
    AlertDialog dlg=darkBuilder().setTitle(title).setView(sc).setPositiveButton("TUTUP",null).create();
    dlg.setOnShowListener(x->{styleDarkDialogNow(dlg);int id=getResources().getIdentifier("alertTitle","id","android");TextView t=dlg.findViewById(id);if(t!=null)t.setTextColor(ink);dlg.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(gold);});
    dlg.show();
  }
  void cashExpenseHistory(String title,String category){
    LinearLayout box=col();box.setPadding(dp(16),dp(12),dp(16),dp(12));box.setBackgroundColor(cream);
    EditText amount=priceField("Jumlah RM, contoh 30.00","");add(box,text("REKOD "+title.toUpperCase(new Locale("ms","MY")),12,ink,true),-1,-2);gap(box,5);add(box,amount,-1,-2);gap(box,7);
    TextView save=chip("+ REKOD "+title.toUpperCase(new Locale("ms","MY")),blue,Color.WHITE);save.setGravity(Gravity.CENTER);add(box,save,-1,42);gap(box,12);add(box,text("HISTORY",11,muted,true),-1,-2);gap(box,7);
    JSONArray list=entries("cash_entries");int found=0,totalValue=0;
    for(int i=list.length()-1;i>=0;i--){JSONObject e=list.optJSONObject(i);if(e==null||!cashCategoryMatches(e,category))continue;found++;int a=e.optInt("amount",0);totalValue+=a;String when=e.optString("time",e.optString("date",""));LinearLayout r=col();r.setPadding(dp(12),dp(10),dp(12),dp(10));r.setBackground(premiumPanel(12,false));add(r,text(category+"   "+money(Math.abs(a)),12,0xffff6b6b,true),-1,-2);add(r,text(when,10,muted,false),-1,-2);add(box,r,-1,-2);gap(box,7);}
    if(found==0)add(box,text("Belum ada rekod.",12,muted,false),-1,-2);else add(box,text("Jumlah rekod: "+found+"   ·   Nilai: "+money(Math.abs(totalValue)),12,gold,true),-1,-2);
    ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setBackgroundColor(cream);sc.addView(box);AlertDialog dlg=darkBuilder().setTitle(title).setView(sc).setNegativeButton("TUTUP",null).create();
    save.setOnClickListener(v->{try{int cents=parseCents(amount);if(cents<=0||cents>10000000)throw new Exception();JSONObject e=new JSONObject();e.put("time",timestamp());e.put("businessDay",businessDay());e.put("month",businessDay().substring(0,7));e.put("amount",-cents);e.put("category",category);JSONArray cash=entries("cash_entries");cash.put(e);if(!posPrefs().edit().putString("cash_entries",cash.toString()).commit())throw new Exception();dlg.dismiss();draw();message(title+" "+money(cents)+" direkod untuk "+businessDay()+".");}catch(Exception ex){message("Masukkan jumlah RM yang betul.");}});
    dlg.setOnShowListener(x->{styleDarkDialogNow(dlg);int id=getResources().getIdentifier("alertTitle","id","android");TextView t=dlg.findViewById(id);if(t!=null)t.setTextColor(ink);dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(gold);});dlg.show();
  }
  void supplierAllHistory(){
    if(!branchAccounts.owner())return;
    JSONArray cash=entries("cash_entries");
    ArrayList<JSONObject> records=new ArrayList<>();
    ArrayList<String> rows=new ArrayList<>();
    for(int i=cash.length()-1;i>=0;i--){
      JSONObject record=cash.optJSONObject(i);
      if(record==null||!record.optString("category","").startsWith("Bayaran Pembekal · "))continue;
      records.add(record);
      rows.add(supplierReceiptDate(record.optString("time",record.optString("businessDay","")))+
        " · "+record.optString("supplierLabel",record.optString("category",""))+
        " · "+money(record.optInt("supplierPaid",Math.abs(record.optInt("amount")))));
    }
    int oldDue=supplierDue();
    String due=(english()?"Legacy outstanding balance: ":"Baki pembekal lama: ")+money(oldDue);
    if(records.isEmpty())rows.add(english()?"No saved payment receipts.":"Tiada resit bayaran tersimpan.");
    rows.add(due);
    darkBuilder().setTitle(english()?"Supplier archive · Read only":"Arkib pembekal · Lihat sahaja")
      .setItems(rows.toArray(new String[0]),(d,which)->{
        if(which>=records.size()){
          message(which==rows.size()-1?due:rows.get(which));return;
        }
        JSONObject e=records.get(which);
        int amount=Math.abs(e.optInt("amount",0));
        int original=e.optInt("supplierOriginal",amount),cut=e.optInt("supplierDeduction",0);
        int paid=e.optInt("supplierPaid",amount);
        String note=e.optString("note","");
        String at=e.optString("time",e.optString("businessDay",e.optString("month","")));
        String details="";
        try{details=supplierItemsText(new JSONArray(e.optString("supplierItemsSnapshot","[]")));}
        catch(Exception ignored){}
        showSupplierReceipt(supplierReceipt(original,cut,paid,note,at,details),
          original,cut,paid,note,at,details);
      }).setNegativeButton(english()?"Close":"Tutup",null).show();
  }
  // Temporary compatibility for other report entry points; no supplier action.
  void supplierHub(){supplierAllHistory();}
  String staffDailyReceipt(String day){
    StringBuilder report=new StringBuilder();
    report.append(centerReceipt(posPrefs().getString("shop_name","SATAY CORNER")))
      .append("--------------------------------\n")
      .append(centerReceipt("LAPORAN HARI INI"))
      .append(receiptPair("Tarikh",day))
      .append(receiptPair("Branch",branchAccounts.branchName()))
      .append("--------------------------------\n")
      .append(receiptPair("Jualan",money(sessionSales(day))))
      .append(receiptPair("Tunai",money(sessionCash(day))))
      .append(receiptPair("QR",money(sessionQr(day))))
      .append(receiptPair("Transaksi",String.valueOf(sessionTransactions(day))))
      .append("--------------------------------\n")
      .append(centerReceipt("SATAY CORNER")).append("\n");
    return report.toString();
  }
  void drawStaffPrinterSettings(){
    if(!branchAccounts.staff()){message("Halaman printer khas pekerja sahaja.");return;}
    heading("Printer & Resit","Tetapan printer untuk telefon pekerja sahaja, bukan harga/stok.");
    String address=getPreferences(0).getString("printer","");
    String mode=getPreferences(0).getString("printer_mode",address.isEmpty()?"system":"thermal");
    add(body,text("Jenis: "+("thermal".equals(mode)?"Thermal Bluetooth":"A4 / WiFi / Warna"),14,gold,true),-1,-2);
    if("thermal".equals(mode))add(body,text("Alamat printer: "+(address.isEmpty()?"Belum dipilih":address),11,muted,false),-1,-2);
    gap(body,12);
    action("🖨  Pilih Printer / Tukar Printer",()->choosePrinter());
    action("🧾  Test Print Resit",()->previewTestReceipt(true));
    action("Logo pada resit thermal: "+(getPreferences(0).getBoolean("printer_logo",false)?"ON":"OFF"),
      ()->{boolean current=getPreferences(0).getBoolean("printer_logo",false);
        getPreferences(0).edit().putBoolean("printer_logo",!current).apply();
        draw();
      });
    add(body,text("Tetapan ini disimpan untuk telefon ini sahaja. Pekerja tidak boleh mengubah stok, duit atau laporan Owner.",12,muted,false),-1,-2);
  }
  /** Read-only, server-verified inventory for staff. */
  void drawStaffStockBalances(){
    if(!branchAccounts.staff()){
      heading("Akses ditolak","Paparan ini khas untuk pekerja.");return;
    }
    heading("STOK · "+branchAccounts.branchName(),
      "PEKERJA · Semak baki sahaja. Semua perubahan stok dibuat oleh Owner.");
    if(live==null||!live.enabled()||!live.usable()){
      add(body,text("Menunggu baki Live disahkan oleh Firebase. Sambung internet. "+
        "Stok offline tidak dianggap baki semasa.",13,gold,true),-1,-2);
      return;
    }
    add(body,text("☁  LIVE ONLINE · Baki semasa daripada Firestore",12,0xff46c979,true),-1,-2);
    gap(body,10);
    for(int id=0;id<names.length;id++){
      if(posPrefs().getBoolean("menu_hidden_"+id,false))continue;
      LinearLayout card=col();card.setPadding(dp(14),dp(12),dp(14),dp(12));
      card.setBackground(premiumPanel(13,false));
      add(card,text(names[id],15,ink,true),-1,-2);gap(card,5);
      add(card,text(unlimited(id)?"Tiada had stok unit":
        "BAKI STOK: "+stock(id)+(id<3?" cucuk":" unit"),17,gold,true),-1,-2);
      add(body,card,-1,-2);gap(body,8);
    }
    add(body,text("Jika ada stok rosak, laporkan kepada Owner melalui luar aplikasi. "+
      "Pekerja boleh semak baki sahaja. Perubahan stok hanya untuk pemilik.",
      12,muted,false),-1,-2);
  }
  void drawLiveBranchStock(){
    heading("Stok · "+branchAccounts.branchName(),
      "OWNER · Baki stok dan jumlah terjual Live bagi branch ini.");
    action("‹  Kembali ke semua Branch",()->{activePage=1;draw();});
    action("☁  Live Branch: "+(live.usable()?"ONLINE":"Menunggu Server"),()->live.showDashboard());
    if(!live.usable())
      add(body,text("Offline: semua tindakan tambah, edit, rosak, Edar dan stok pulang "+
        "dikunci sehingga Cloud disahkan.",12,0xffff6b6b,true),-1,-2);
    String liveDay=live.day().isEmpty()?businessDay():live.day();
    long[] soldUnits=live.soldQuantities();
    boolean confirmedSold=live.soldQuantitiesConfirmed();
    boolean hasSold=confirmedSold||live.soldQuantitiesReady();
    long totalSold=0;for(long value:soldUnits)totalSold+=value;
    add(body,text("RINGKASAN JUALAN LIVE · "+liveDay,13,gold,true),-1,-2);gap(body,6);
    LinearLayout dayOverview=row();
    metric(dayOverview,"JUMLAH JUALAN HARI INI",live.usable()?money((int)live.sales()):"—",blue,null);
    metric(dayOverview,"JUMLAH ITEM TERJUAL",hasSold?
      totalSold+" unit":"—",themeLight?0xff087F65:0xff4ADEB9,null);
    add(body,dayOverview,-1,-2);gap(body,7);
    String soldInfo=confirmedSold?
      "SUMBER: TRANSAKSI CLOUD · Dikemas kini sebaik bayaran diterima; " +
        "order belum bayar, batal dan refund tidak dikira.":
      hasSold?"SUMBER: REKOD JUALAN LIVE TELEFON INI · Angka sementara, " +
        "mungkin belum termasuk jualan pekerja di telefon lain.":
        "Bilangan terjual belum disahkan. Tanda — bukan bermaksud sifar jualan.";
    add(body,text(soldInfo,11,confirmedSold?muted:0xffffb74d,false),-1,-2);gap(body,7);
    action("↻  SEMAK SEMULA REKOD JUALAN CLOUD",()->live.refreshPaidOrders());
    gap(body,7);
    if(live.usable())action(english()?"Record giveaway":"Rekod giveaway",()->chooseGiveawayItem());
    add(body,text("Stok awal branch Live ditetapkan semasa Live diaktifkan. "+
      "Gunakan EDIT BAKI untuk pembetulan stok awal/semasa, bukan pembelian baru.",
      11,muted,false),-1,-2);gap(body,9);
    for(int i=0;i<names.length;i++){
      final int id=i;
      if(posPrefs().getBoolean("menu_hidden_"+id,false))continue;
      if(unlimited(id)){action(names[id]+" · tanpa had unit",()->
        message("Item ini tiada had stok unit."));continue;}
      LinearLayout item=col();item.setPadding(dp(12),dp(12),dp(12),dp(12));
      item.setBackground(premiumPanel(13,false));
      add(item,text(names[id],16,ink,true),-1,-2);gap(item,8);
      String unit=id<3?" cucuk":" unit";
      LinearLayout numbers=row();
      liveStockTile(numbers,"TERJUAL HARI INI",hasSold?
        (id<soldUnits.length?soldUnits[id]:0)+unit:"—",false);
      liveStockTile(numbers,"BAKI STOK LIVE",live.usable()?
        stock(id)+unit:"—",true);
      add(item,numbers,-1,-2);gap(item,11);
      LinearLayout actions=row();
      TextView restock=chip("+ RESTOCK",blue,Color.WHITE);
      restock.setGravity(Gravity.CENTER);
      TextView edit=chip("EDIT BAKI",0xffffd54f,0xff6d3b16);
      edit.setGravity(Gravity.CENTER);
      actions.addView(restock,new LinearLayout.LayoutParams(0,dp(44),1));
      LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(0,dp(44),1);
      ep.leftMargin=dp(8);actions.addView(edit,ep);
      restock.setEnabled(live.usable());edit.setEnabled(live.usable());
      restock.setAlpha(live.usable()?1f:.4f);edit.setAlpha(live.usable()?1f:.4f);
      restock.setOnClickListener(v->live.restockDialog(id));
      edit.setOnClickListener(v->live.editStockDialog(id));
      add(item,actions,-1,-2);gap(item,7);
      LinearLayout extras=row();
      TextView damage=chip("− STOK ROSAK",0xffaa3844,Color.WHITE);
      damage.setGravity(Gravity.CENTER);
      extras.addView(damage,new LinearLayout.LayoutParams(0,dp(42),1));
      damage.setEnabled(live.usable());damage.setAlpha(live.usable()?1f:.4f);
      damage.setOnClickListener(v->damageEntry(id));
      if(distributionPrice(id)>0){
        TextView edar=chip("EDAR STOK",0xff865c25,Color.WHITE);
        edar.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(0,dp(42),1);
        pp.leftMargin=dp(8);extras.addView(edar,pp);
        edar.setEnabled(live.usable());edar.setAlpha(live.usable()?1f:.4f);
        edar.setOnClickListener(v->distributeStock(id));
      }
      add(item,extras,-1,-2);
      add(body,item,-1,-2);gap(body,8);
    }
    ownerSection("HISTORY & LAPORAN STOK");
    action("Tarikh rekod tempatan: "+selectedStockDay+"   ▼",()->chooseStockDay());
    action("HISTORY EDAR / BAYAR / STOK PULANG",()->distributionHistory());
    action("REKOD STOK ROSAK",()->damageHistory());
    action("HISTORY PERUBAHAN STOK LIVE · CLOUD",()->live.showStockAdjustmentHistory());
    action("RINGKASAN BAKI STOK LIVE",()->showLiveStockSummary());
    add(body,text("History Edar, bayaran dan rosak terdahulu disimpan pada "+
      "telefon branch ini. History perubahan Cloud dibaca terus dari Firebase. "+
      "Jualan terjual hanya order Live yang SUDAH DIBAYAR; baki stok juga "+
      "menolak tempahan belum bayar. Rekod lama pada telefon lain mungkin tiada di sini.",
      11,muted,false),-1,-2);
  }
  /** Two clear compact figures per Live inventory item, readable in every theme. */
  void liveStockTile(LinearLayout row,String label,String value,boolean balance){
    LinearLayout tile=col();tile.setGravity(Gravity.CENTER_VERTICAL);
    tile.setPadding(dp(11),dp(9),dp(8),dp(9));
    tile.setBackground(raisedColor(surfaceAlt,12,surfaceAlt));
    add(tile,text(label,10,muted,true),-1,-2);gap(tile,6);
    int highlight=balance?(value.startsWith("0 ")?profitColor(-1):gold):
      (themeLight?0xff087F65:0xff4ADEB9);
    add(tile,text(value,18,"—".equals(value)?muted:highlight,true),-1,-2);
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(73),1);
    lp.setMargins(dp(3),0,dp(3),0);row.addView(tile,lp);
  }
  void showLiveStockSummary(){
    if(!branchAccounts.owner()||live==null||!live.usable()){
      message("Ringkasan Live perlukan Owner dan sambungan Cloud yang disahkan.");return;
    }
    StringBuilder report=new StringBuilder("BRANCH: "+branchAccounts.branchName()+
      "\nBAKI STOK: FIRESTORE LIVE"+
      "\nTERJUAL: "+(live.soldQuantitiesConfirmed()?"TRANSAKSI CLOUD DISAHKAN":
        "REKOD LIVE TELEFON INI (SEMENTARA)")+"\n\n");
    for(int i=0;i<names.length;i++){
      if(posPrefs().getBoolean("menu_hidden_"+i,false))continue;
      if(unlimited(i)){report.append(names[i]).append(": tanpa had unit\n");continue;}
      report.append(names[i]).append(": terjual hari ini ")
        .append(live.soldQuantitiesReady()?String.valueOf(live.soldToday(i)):"belum disahkan")
        .append(" · baki ").append(stock(i))
        .append(i<3?" cucuk":" unit").append("\n");
    }
    report.append("\nTerjual = order Live sudah dibayar (bukan pending/refund). "+
      "Jika Cloud belum disahkan, jumlah daripada telefon mungkin tidak lengkap. "+
      "Baki semasa disahkan melalui Cloud dan boleh termasuk stok ditempah. "+
      "Untuk sejarah pembetulan, tekan HISTORY PERUBAHAN STOK LIVE.");
    darkBuilder().setTitle("RINGKASAN STOK LIVE").setMessage(report.toString())
      .setPositiveButton("TUTUP",null).show();
  }
  /** Shared row style for Branch and Settings actions. Cards expand with the text. */
  void ownerTile(LinearLayout line,String name,String detail,Runnable onClick){
    LinearLayout tile=col();
    tile.setPadding(dp(10),dp(12),dp(10),dp(15));
    tile.setMinimumHeight(dp(68));
    tile.setBackground(premiumPanel(15,false));raiseSurface(tile,4);
    surfacePressFeedback(tile,12);
    add(tile,text(name,13,ink,true),-1,-2);gap(tile,4);
    add(tile,text(detail,11,muted,false),-1,-2);
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);
    p.setMargins(dp(3),0,dp(3),0);
    line.addView(tile,p);
    tile.setOnClickListener(v->onClick.run());
  }
  void ownerSection(String name){
    gap(body,8);
    TextView label=text(name,11,gold,true);
    if(Build.VERSION.SDK_INT>=28)label.setAccessibilityHeading(true);
    add(body,label,-1,-2);
    gap(body,6);
  }
  void drawBranchHub(){
    if(!branchAccounts.owner()){
      heading("Akses Ditolak","Hanya Owner boleh menguruskan branch.");
      return;
    }
    heading("BRANCH","Urus cawangan, status operasi dan pekerja.");
    LinearLayout active=col();
    active.setPadding(dp(16),dp(14),dp(16),dp(14));
    active.setBackground(borderedCard(true,17));
    add(active,text("BRANCH AKTIF",11,muted,true),-1,-2);
    gap(active,5);
    add(active,text(branchAccounts.branchName(),20,ink,true),-1,-2);
    add(body,active,-1,-2);
    ownerSection("CAWANGAN");
    LinearLayout first=row();
    ownerTile(first,"Senarai / Off Day","BUKA · CUTI · STOK HABIS",
      ()->branchAccounts.manageBranchOperatingStatus());
    ownerTile(first,"+ Tambah Branch","Daftar kawasan baharu",
      ()->branchAccounts.createBranch());
    add(body,first,-1,-2);gap(body,7);
    LinearLayout second=row();
    ownerTile(second,"Tukar Branch","Pilih branch Owner",
      ()->branchAccounts.chooseBranch());
    ownerTile(second,"Opening Live","Status semua branch",
      ()->live.showOpeningBranches());
    add(body,second,-1,-2);
    gap(body,8);
    action("🔐  CLOSING TERTINGGAL · OWNER SAHAJA",
      ()->live.showOwnerForcedClosing());
    action("🗂  PADAM / ARKIB BRANCH · OWNER",()->
      branchAccounts.manageBranchRemoval());
    action("🔎  SEMAK DATA TERSALIN · BRANCH UTAMA / JALAN KEBUN",
      ()->BranchDataAudit.show(this));
    add(body,text("Pemeriksaan data tersalin ialah BACA SAHAJA. "+
      "Jangan padam cawangan atau pulihkan backup sebelum audit selesai.",
      11,gold,true),-1,-2);
    add(body,text("Branch dengan jualan, stok atau pekerja hanya boleh diarkibkan. "+
      "Rekod lama kekal dalam laporan semua branch.",11,muted,false),-1,-2);
    ownerSection("PEKERJA");
    LinearLayout staff=row();
    ownerTile(staff,"+ Daftar Pekerja","Email · Password · Branch",
      ()->staffSecurity.createEmployee());
    ownerTile(staff,"Urus Pekerja","Tukar Branch · Akses",
      ()->staffSecurity.manageWorkers());
    add(body,staff,-1,-2);gap(body,7);
    action("BAIKI AKSES PEKERJA · EMAIL / BRANCH",()->staffSecurity.repairStaffMembership());
    ownerSection("PERMOHONAN & LIVE");
    LinearLayout last=row();
    ownerTile(last,"Kelulusan Refund","Semak permohonan",
      ()->staffSecurity.ownerReview());
    ownerTile(last,"Sambungan Live","Pantau / aktifkan sync",
      ()->live.showDashboard());
    add(body,last,-1,-2);gap(body,7);
    action("↻  Terbit Menu ke Branch Live",()->live.publishMenu());
  }
  void ownerLogout(){
    if(!branchAccounts.owner()){message("Hanya Owner boleh log keluar Owner.");return;}
    if(live!=null)live.stop();
    if(ownerCashflow!=null)ownerCashflow.stop();
    firebaseAuth.signOut();
    googleSignInClient.signOut().addOnCompleteListener(task->{
      activePage=0;draw();
    });
  }
  void drawPage(){
    if(activePage==15){
      drawBranchHub();
    }else if(activePage==16){
      ownerCashflow.drawBranchList();
    }else if(activePage==17){
      ownerCashflow.drawBranchDetail();
    }else if(activePage==19){
      ownerCashflow.drawUnifiedReport();
    }else if(activePage==21){
      ownerCashflow.drawOverallReport();
    }else if(activePage==20){
      drawStaffStockBalances();
    }else if(activePage==3&&branchAccounts.owner()){
      ownerCashflow.drawOverview();
    }else if(activePage==14){
      drawStaffPrinterSettings();
    }else if(activePage==12||activePage==22){
      if(activePage==22&&!branchAccounts.owner()){
        heading("Akses ditolak","Hanya Owner boleh buka sesi Owner.");return;
      }
      if(activePage==12&&!branchAccounts.staff()){
        heading("Akses ditolak","Paparan ini khas untuk pekerja.");return;
      }
      String day=businessDay();
      heading((branchAccounts.staff()?"SALE · ":"HARI INI · ")+branchAccounts.branchName(),
        branchAccounts.owner()?"Sesi Owner · Opening / Closing dan jualan Branch aktif.":
          "Jualan hari ini · Opening dan Closing untuk cawangan ini.");
      add(body,text("OPENING / CLOSING",14,gold,true),-1,-2);gap(body,8);
      drawPosSession();
      if(localEdarSupplement(day,0,true)>0){gap(body,8);add(body,text(
        "Termasuk Edar berbayar dalam rekod telefon ini. Edar tempatan tidak diselaraskan antara telefon.",
        11,muted,false),-1,-2);}
      gap(body,12);
      add(body,text("RINGKASAN JUALAN HARI INI",12,gold,true),-1,-2);gap(body,7);
      salesSummary(body,"TOTAL SALE",money(sessionSales(day)),money(sessionCash(day)),
        money(sessionQr(day)),sessionTransactions(day)+" transaksi · "+day,null);
      gap(body,12);
      if(branchAccounts.staff()){
        LinearLayout pending=row();
        metric(pending,"ORDER BELUM BAYAR · TELEFON INI",String.valueOf(outstandingCount()),gold,
          ()->{activePage=11;draw();});
        add(body,pending,-1,-2);gap(body,9);
        drawProductSalesSummary(day);
      }
      gap(body,12);
      action("Cetak laporan harian",()->print(staffDailyReceipt(day)));
      action("Transaksi hari ini / Refund",()->saleHistory(day));
      if(branchAccounts.staff())
        action("Semak kelulusan refund",()->staffSecurity.showMyRefunds());
      else action("‹  Kembali ke DUIT",()->{activePage=3;draw();});
    }else if(activePage==11){
      heading(branchAccounts.owner()?"ORDER · SEMUA BRANCH":"PESANAN",
        "Pesanan dibayar awal kekal di sini sampai kau tandakan siap.");
      add(body,text("ORDER TEMPATAN · "+branchAccounts.branchName(),13,gold,true),-1,-2);
      gap(body,7);
      drawPendingOrders();
      if(branchAccounts.owner())ownerBranchOrders.draw();
      gap(body,12);
    }else if(activePage==1){
      if(branchAccounts.owner())branchAccounts.showStockBranches();
      else message("Hanya Owner boleh urus stok.");
    }else if(activePage==13){
      if(!branchAccounts.owner()){
        heading("Akses ditolak","Stok branch hanya untuk Owner.");
      }else if(live.enabled()){
        drawLiveBranchStock();
      }else if(!live.inventoryChecked()){
        heading("Stok · "+branchAccounts.branchName(),"Memeriksa status stok Live.");
        action("‹  Kembali ke semua Branch",()->{activePage=1;draw();});
        add(body,text("Sedang mengesahkan status branch di Firebase. Tunggu sambungan server. Stok belum boleh diubah untuk elak data bercanggah.",13,gold,true),-1,-2);
      }else{
      heading("Stok · "+branchAccounts.branchName(),"OWNER · Stok tempatan branch. Aktifkan Live untuk sync telefon pekerja.");
      action("‹  Kembali ke semua Branch",()->{activePage=1;draw();});
      action("☁  Aktifkan Live branch ini",()->live.activate());
      action("Tarikh stok: "+selectedStockDay+"   ▼",()->chooseStockDay());boolean stockTodayView=businessDay().equals(selectedStockDay);
      if(stockTodayView)action(english()?"Record giveaway":"Rekod giveaway",()->chooseGiveawayItem());
      for(int i=0;i<names.length;i++){final int id=i;if(posPrefs().getBoolean("menu_hidden_"+id,false))continue;if(unlimited(id)){action(names[id]+" · kuah ikut liter (tiada had unit)",()->message("Kuah kacang sentiasa boleh dijual."));continue;}
        int[] st=stockForDay(id,selectedStockDay);LinearLayout card=col();card.setPadding(dp(12),dp(10),dp(12),dp(10));card.setBackground(premiumPanel(15,false));
        add(card,text(names[id],16,ink,true),-1,-2);gap(card,7);
        LinearLayout stockRow=row();stockTile(stockRow,"AWAL",""+st[0]);stockTile(stockRow,"RESTOCK","+"+st[1]);stockTile(stockRow,"TERJUAL","−"+st[2]);stockTile(stockRow,"BAKI",""+st[3]);add(card,stockRow,-1,-2);if(st[5]>0){gap(card,5);TextView edarInfo=chip("EDAR DI LUAR  −"+st[5],0xff6a4b1f,0xffffd54f);edarInfo.setGravity(Gravity.CENTER);add(card,edarInfo,-1,32);}
        if(st[4]>0){TextView damaged=text("Rosak: "+st[4]+" unit",11,0xffff4d4d,true);damaged.setPadding(dp(3),dp(6),0,0);add(card,damaged,-1,-2);}
        gap(card,7);
        if(stockTodayView){LinearLayout controls=row();TextView startBtn=chip(hasOpeningStock(id)?"Edit awal":"+ Stok awal",0xffffd54f,0xff6d3b16),more=chip("+ Restock",blue,Color.WHITE),damage=chip("− Rosak",0xffff2d2d,Color.WHITE);startBtn.setGravity(Gravity.CENTER);more.setGravity(Gravity.CENTER);damage.setGravity(Gravity.CENTER);controls.addView(startBtn,new LinearLayout.LayoutParams(0,dp(38),1));LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(0,dp(38),1);mp.leftMargin=dp(5);controls.addView(more,mp);LinearLayout.LayoutParams dp2=new LinearLayout.LayoutParams(0,dp(38),1);dp2.leftMargin=dp(5);controls.addView(damage,dp2);startBtn.setOnClickListener(v->{if(hasOpeningStock(id))editOpeningStock(id);else stockEntryItem(id,true);});more.setOnClickListener(v->stockEntryItem(id,false));damage.setOnClickListener(v->damageEntry(id));add(card,controls,-1,-2);if(distributionPrice(id)>0){gap(card,6);TextView edar=chip("EDAR STOK",0xff8a5b17,Color.WHITE);edar.setGravity(Gravity.CENTER);edar.setOnClickListener(v->distributeStock(id));add(card,edar,-1,38);}}
        else{TextView old=chip("REKOD LAMA · PAPARAN SAHAJA",0xff31485f,muted);old.setGravity(Gravity.CENTER);add(card,old,-1,34);}
        add(body,card,-1,-2);gap(body,8);}
      action("HISTORY EDAR / BAYAR / STOK PULANG",()->distributionHistory());action("Lihat ringkasan stok tarikh dipilih",()->stockBalance());action("Rekod stok rosak",()->damageHistory());
      }
    }else if(activePage==2){heading("Detail Jualan","Dashboard laporan lengkap · graf, pie, produk, bayaran dan transaksi.");
      action("‹  Kembali ke DUIT",()->{activePage=3;draw();});addReportTabs();
      String rs=saleReportStart(),re=saleReportEnd();int reportSales=saleTotalBetween(rs,re),reportItems=saleCountBetween(rs,re),reportTx=transactionCountBetween(rs,re);
      LinearLayout summary=row();metric(summary,"JUMLAH JUALAN",money(reportSales),blue,null);add(body,summary,-1,-2);gap(body,7);
      LinearLayout summary2=row();metric(summary2,"JUMLAH ITEM",""+reportItems,0xffb987ff,null);metric(summary2,"TRANSAKSI",""+reportTx,gold,null);add(body,summary2,-1,-2);gap(body,10);
      if(salesReportMode==0){
        int[] byHour=new int[6];String[] labels={"4pm","6pm","8pm","10pm","12am","2am"};JSONArray sales=entries("stock_sales");for(int i=0;i<sales.length();i++){JSONObject e=sales.optJSONObject(i);if(e==null||e.optBoolean("refunded",false)||!selectedDay.equals(entryDay(e)))continue;String t=e.optString("time","");int h=8;try{h=Integer.parseInt(t.substring(11,13));}catch(Exception ignored){}int shifted=h<4?h+24:h;int bucket=Math.max(0,Math.min(5,(shifted-16)/2));byHour[bucket]+=saleTotal(e);}LinearLayout c=col();c.setPadding(dp(12),dp(12),dp(12),dp(8));c.setBackground(premiumPanel(14,false));add(c,text("GRAF JUALAN · HARIAN",13,ink,true),-1,-2);add(c,new SalesChart(byHour,labels),-1,205);add(body,c,-1,-2);gap(body,10);
      }else if(salesReportMode==1){
        int days=daysInMonth(selectedMonth);int[] totals=new int[days];String[] labels=new String[days];for(int i=0;i<days;i++){String d=selectedMonth+String.format(Locale.US,"-%02d",i+1);totals[i]=saleTotalBetween(d,d);labels[i]=(i==0||(i+1)%5==0||i==days-1)?""+(i+1):"";}LinearLayout c=col();c.setPadding(dp(12),dp(12),dp(12),dp(8));c.setBackground(premiumPanel(14,false));add(c,text("GRAF JUALAN · "+monthLabel(selectedMonth),13,ink,true),-1,-2);add(c,new SalesChart(totals,labels),-1,205);add(body,c,-1,-2);gap(body,10);
      }else{
        java.util.ArrayList<Integer> tv=new java.util.ArrayList<>();java.util.ArrayList<String> lv=new java.util.ArrayList<>();try{java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.US);java.util.Calendar a=java.util.Calendar.getInstance(),b=java.util.Calendar.getInstance();a.setTime(f.parse(rs));b.setTime(f.parse(re));int guard=0;while(!a.after(b)&&guard++<93){String d=f.format(a.getTime());tv.add(saleTotalBetween(d,d));lv.add(new java.text.SimpleDateFormat("d/M",Locale.US).format(a.getTime()));a.add(java.util.Calendar.DATE,1);}}catch(Exception ignored){}int[] totals=new int[tv.size()];String[] labels=new String[lv.size()];for(int i=0;i<tv.size();i++){totals[i]=tv.get(i);labels[i]=(i==0||i==tv.size()-1||i%5==0)?lv.get(i):"";}LinearLayout c=col();c.setPadding(dp(12),dp(12),dp(12),dp(8));c.setBackground(premiumPanel(14,false));add(c,text("GRAF JUALAN · TARIKH DIPILIH",13,ink,true),-1,-2);add(c,new SalesChart(totals,labels),-1,205);add(body,c,-1,-2);gap(body,10);
      }
      if(branchAccounts.owner())addGiveawaySummary(rs,re);
      addSalesBreakdown(rs,re);addPaymentBreakdown(rs,re);addRecentTransactions(rs,re);
      action("PREVIEW / SHARE / PRINT REPORT",()->previewSalesReportPrintShare());
      action("History customer / Refund",()->{if(salesReportMode==0)saleHistory(selectedDay);else if(salesReportMode==1)saleHistory(selectedMonth);else darkBuilder().setTitle("History Tarikh Dipilih").setMessage("History transaksi untuk "+rs+" hingga "+re+" dipaparkan pada bahagian Transaksi Terkini di atas.").setPositiveButton("OK",null).show();});action("Export laporan Excel / PDF",()->exportMenu());
    }else if(activePage==18){
      heading("Duit / POS · "+branchAccounts.branchName(),
        "Rekod terperinci pada telefon Owner bagi branch aktif sahaja.");
      action("‹  KEMBALI KE LAPORAN BRANCH",()->{activePage=19;draw();});
      // Original detailed Warisan POS cashflow lives here; Owner overview is page 3.
      LinearLayout mode=row();TextView daily=chip("HARIAN",cashDailyMode?gold:0xff294563,cashDailyMode?0xff17202c:Color.WHITE),monthlyBtn=chip("BULANAN",!cashDailyMode?gold:0xff294563,!cashDailyMode?0xff17202c:Color.WHITE);daily.setGravity(Gravity.CENTER);monthlyBtn.setGravity(Gravity.CENTER);mode.addView(daily,new LinearLayout.LayoutParams(0,dp(42),1));LinearLayout.LayoutParams mlp=new LinearLayout.LayoutParams(0,dp(42),1);mlp.leftMargin=dp(7);mode.addView(monthlyBtn,mlp);add(body,mode,-1,-2);gap(body,9);daily.setOnClickListener(v->{cashDailyMode=true;draw();});monthlyBtn.setOnClickListener(v->{cashDailyMode=false;draw();});
      if(cashDailyMode)action("Tarikh: "+selectedCashDay+"   ▼",()->chooseCashDay());else action("Bulan: "+monthLabel(selectedMonth)+"   ▼",()->chooseMonth());
      String period=cashDailyMode?selectedCashDay:selectedMonth;String from=cashDailyMode?period:period+"-01",to=cashDailyMode?period:period+"-31";int sale=saleTotalBetween(from,to);int fuel=cashCategoryTotal(period,cashDailyMode,"Minyak kereta"),rent=cashCategoryTotal(period,cashDailyMode,"Sewa");
      add(body,text("OPERASI JUALAN",12,muted,true),-1,-2);gap(body,7);
      LinearLayout saleCard=row();metric(saleCard,cashDailyMode?"JUALAN HARI INI  ›":"JUALAN BULAN INI  ›",money(sale),blue,()->{selectedDay=cashDailyMode?selectedCashDay:selectedMonth+"-01";selectedMonth=selectedDay.substring(0,7);salesReportMode=cashDailyMode?0:1;activePage=2;draw();});add(body,saleCard,-1,-2);gap(body,8);
      LinearLayout r2=row();metric(r2,"MINYAK KERETA  ›",money(fuel),ink,()->cashExpenseHistory("Minyak Kereta","Minyak kereta"));metric(r2,"SEWA  ›",money(rent),ink,()->cashExpenseHistory("Sewa","Sewa"));add(body,r2,-1,-2);gap(body,12);
      if(cashDailyMode)drawProductSalesSummary(selectedCashDay);
      if(cashDailyMode){
        if(date().equals(selectedCashDay))action("PADAM REKOD JUALAN HARI INI",()->confirmResetToday());
        add(body,text("SESI POS",12,muted,true),-1,-2);gap(body,7);
        String activeDay=posSessionOpen()?posSessionDay():"";
        if(selectedCashDay.equals(activeDay)||selectedCashDay.equals(date())){
          drawPosSession();
        }else{
          drawHistoricalPos(selectedCashDay);
          gap(body,8);
          if(!posSessionOpen())action("BUKA POS / OPENING BALANCE",()->openPosSession());
        }
        gap(body,8);
        action("HISTORY CLOSING / PRINT SEMULA",()->closingHistory());
      }
      else{gap(body,8);CashDonutChart cashChart=new CashDonutChart(selectedMonth);add(body,cashChart,-1,270);}
    }else if(activePage==4){
      if(!branchAccounts.owner()){
        heading("Setting","Tetapan utama hanya untuk Owner.");
      }else{
        heading("TETAPAN",english()?"Manage your business and app preferences.":
          "Urus kedai dan pilihan aplikasi.");
        ownerSection(english()?"STORE OPERATIONS":"OPERASI KEDAI");
        LinearLayout operations=row();
        ownerTile(operations,"STOK",english()?"Balances, restock and giveaway":"Baki, tambah stok dan giveaway",
          ()->{activePage=1;draw();});
        ownerTile(operations,"BRANCH",english()?"Branches, staff and status":"Cawangan, pekerja dan status",
          ()->{activePage=15;draw();});
        add(body,operations,-1,-2);
        ownerSection("JENAMA & KEDAI");
        LinearLayout branding=row();
        ownerTile(branding,"Tukar Nama","Nama pada resit",
          ()->editShopInfo("shop_name","Nama Kedai","SATAY CORNER"));
        ownerTile(branding,"Update Logo","Pilih gambar logo",
          ()->pickShopLogo());
        add(body,branding,-1,-2);gap(body,7);
        LinearLayout shop=row();
        ownerTile(shop,"Maklumat Kedai","Syarikat · Lesen · Alamat",
          ()->{activePage=8;draw();});
        ownerTile(shop,"Printer / Resit","Cetak & test resit",
          ()->{activePage=7;draw();});
        add(body,shop,-1,-2);
        ownerSection("PAPARAN & TEMA");
        LinearLayout themeControls=row();
        ownerTile(themeControls,"Pilih Tema",WarisanTheme.settingsSummary(this),
          ()->WarisanTheme.choose(this));
        ownerTile(themeControls,"Bahasa","BM Malaysia / English",
          ()->chooseLanguage());
        add(body,themeControls,-1,-2);gap(body,7);
        add(body,text("Tema pilihan disimpan pada telefon ini sahaja. "+
          "Jualan, stok, QR dan data branch tidak berubah.",11,muted,false),-1,-2);
        ownerSection("PEMBAYARAN");
        action("QR Kedai",()->openQrDuitNowSettings());
        add(body,text("Pilih gambar QR kedai untuk digunakan di semua cawangan.",12,muted,false),-1,-2);
        ownerSection("AKAUN & BACKUP");
        showSignedInEmail();
        LinearLayout accounts=row();
        ownerTile(accounts,"Tukar Password","Password Owner",
          ()->ownerPassword.change());
        add(body,accounts,-1,-2);gap(body,7);
        LinearLayout cloud=row();
        ownerTile(cloud,"Backup Cloud","Simpan ke Google",
          ()->syncToCloud());
        ownerTile(cloud,"Pulih Cloud","Pulihkan dari Google",
          ()->restoreFromCloud());
        add(body,cloud,-1,-2);gap(body,7);
        LinearLayout local=row();
        ownerTile(local,"Backup Telefon","Simpan fail JSON",
          ()->backupPicker(false));
        ownerTile(local,"Pulih Telefon","Import fail JSON",
          ()->backupPicker(true));
        add(body,local,-1,-2);gap(body,7);
        ownerSection("KEMAS KINI APLIKASI");
        LinearLayout updateControls=row();
        ownerTile(updateControls,"Semak Update","Versi "+SatayAppUpdate.currentVersion(this),()->SatayAppUpdate.check(this));
        ownerTile(updateControls,"Logo Asal","Satay Corner",()->confirmDefaultBrandLogo());
        add(body,updateControls,-1,-2);gap(body,7);
        action("↶  Pulihkan Salinan Sebelum Update",()->recoverInternal());
        action("Log Keluar Owner",()->ownerLogout());
        gap(body,4);
        action("⚠  Reset Data · Pilihan Lanjutan",()->{activePage=9;draw();});
      }
    }else if(activePage==5){
      if(branchAccounts.staff()){drawStaffSettings();return;}
      heading("Account",branchAccounts.staff()?
        "Akaun pekerja, branch aktif dan tetapan printer telefon.":"Akaun Owner, backup cloud dan salinan pada telefon.");
      action(branchAccounts.staff()?"‹  Kembali ke HARI INI":"‹  Kembali ke Setting",()->{activePage=branchAccounts.staff()?12:4;draw();});
      add(body,text("ACCOUNT",11,muted,true),-1,-2);gap(body,7);
      showSignedInEmail();
      if(branchAccounts.staff()){
        action(english()?"🌐 Language: English":"🌐 Bahasa: Bahasa Melayu (Malaysia)",
          ()->chooseLanguage());
      }
      if(!branchAccounts.staff())action(ownerPassword.isSet()?"🔐  Tukar Password Owner":"🔐  Tetapkan Password Owner",()->ownerPassword.change());
      if(branchAccounts.staff()&&branchAccounts.active())
        add(body,text("Branch: "+branchAccounts.summary(),13,gold,true),-1,-2);
      if(branchAccounts.staff()){
        action("🖨  Printer / Resit / Test Print",()->{activePage=14;draw();});
      }
      FirebaseUser user=firebaseAuth.getCurrentUser();
      if(user==null){
        action("Owner · Sign in Google",()->{Intent signInIntent=googleSignInClient.getSignInIntent();startActivityForResult(signInIntent,RC_SIGN_IN);});
        action("Pekerja · Email + Password",()->staffSecurity.loginEmployee());
      }else{
        action(branchAccounts.staff()?"Log keluar Pekerja":"Log keluar Owner",()->{
          if(live!=null)live.stop();
          firebaseAuth.signOut();
          googleSignInClient.signOut().addOnCompleteListener(task->draw());
        });
      }
      gap(body,7);
      add(body,text(branchAccounts.staff()?"AKSES PEKERJA":"AKAUN OWNER",11,gold,true),-1,-2);gap(body,7);
      if(branchAccounts.staff()&&user!=null)branchAccounts.showActions();
      if(branchAccounts.staff()){
        add(body,text(live.enabled()?"Live: "+(live.usable()?"ONLINE":"menunggu server"):"Owner belum aktifkan Live",12,gold,true),-1,-2);
      }
      if(!branchAccounts.staff()){
        gap(body,7);add(body,text("BACKUP / PULIHKAN",11,muted,true),-1,-2);gap(body,7);
        if(user!=null){action("☁  Backup / Sync ke Google",()->syncToCloud());action("↻  Pulihkan dari Google",()->restoreFromCloud());}
        gap(body,10);add(body,text("DEVICE",11,muted,true),-1,-2);gap(body,7);
        action("↓  Backup to phone",()->backupPicker(false));
        action("↑  Restore from phone",()->backupPicker(true));
        action("↶  Pulihkan salinan sebelum update / pulih",()->recoverInternal());
      }
    }else if(activePage==6){
      heading("Pengurusan Menu","Tambah, edit, gambar dan padam menu.");
      action("‹  Kembali ke Setting",()->{activePage=4;draw();});
      action(english()?"+ Add menu item":"+ Tambah menu",()->addMenu());
      action("Edit harga jualan & harga mentah",()->chooseMenuPrice());
      action("Edit harga edar",()->chooseDistributionPrice());
      action("Upload / tukar gambar menu",()->pickMenuImage());
      action("− Padam menu",()->deleteMenu());
    }else if(activePage==7){
      heading("Bill / Resit","Printer dan maklumat pada resit.");
      action("‹  Kembali ke Setting",()->{activePage=4;draw();});
      action("Printer A4 / WiFi / Thermal Bluetooth",()->choosePrinter());
      action("Logo thermal: "+(getPreferences(0).getBoolean("printer_logo",false)?"ON":"OFF")+" (tukar)",()->{
        boolean value=getPreferences(0).getBoolean("printer_logo",false);
        getPreferences(0).edit().putBoolean("printer_logo",!value).apply();draw();
      });
      action("PRINT Laporan Bulanan A4",()->WarisanPrinting.monthA4(this,selectedMonth));
      action("No. telefon pada resit",()->editPhone());
      action("Alamat Gmail pada resit",()->editEmail());
      action("Preview resit",()->previewTestReceipt(false));
      action(english()?"Supplier archive · Read only":"Arkib pembekal · Lihat sahaja",()->supplierAllHistory());
      action("History Closing / Print semula",()->closingHistory());
      action("Test Print",()->previewTestReceipt(true));
    }else if(activePage==8){
      heading("Maklumat Kedai","Nama perniagaan dan maklumat resit.");
      action("‹  Kembali ke SETTING",()->{activePage=4;draw();});
      action("Nama kedai",()->editShopInfo("shop_name","Nama kedai","SATAY CORNER"));
      action("Nama syarikat",()->editShopInfo("company_name","Nama syarikat",""));
      action("No. lesen / pendaftaran",()->editShopInfo("company_reg","No. lesen / pendaftaran perniagaan",""));
      action("Alamat HQ",()->editShopInfo("company_hq","Alamat HQ",""));
    }else if(activePage==9){
      heading("Reset","Pilihan reset data WarisanPOS.");
      action("‹  Kembali ke Setting",()->{activePage=4;draw();});
      action("Reset stok sahaja",()->resetData(false));
      action("Reset semua data",()->resetData(true));
    }}
  String dailyClosingReceipt(String day){
    int sales=posPrefs().getInt("sales_"+day,0),orders=posPrefs().getInt("orders_"+day,0);
    int[] sold=soldBetween(day,day),cash=cashTotalsDay(day);
    int personal=personalTotal(day,true),damage=damageTotalDay(day);
    StringBuilder b=new StringBuilder();String shopName=posPrefs().getString("shop_name","SATAY CORNER");
    b.append(centerReceipt(shopName));
    String phone=posPrefs().getString("receipt_phone","");if(!phone.isEmpty())b.append(centerReceipt("Tel: "+phone));
    b.append("--------------------------------\n").append(centerReceipt("LAPORAN CLOSING HARIAN"));
    b.append(line("Tarikh",day)).append("--------------------------------\n");
    b.append(line("JUALAN POS",money(sales))).append(line("PESANAN",String.valueOf(orders)));
    b.append("--------------------------------\nITEM TERJUAL\n");
    boolean any=false;for(int i=0;i<names.length;i++){if(sold[i]<=0)continue;any=true;String unit=i<3?" cucuk":i==4?" hidangan":" unit";b.append(line(names[i],sold[i]+unit));}
    if(!any)b.append("Tiada item terjual\n");
    b.append("--------------------------------\n");
    b.append(line("DUIT MASUK",money(cash[0]))).append(line("DUIT KELUAR",money(cash[1])));
    b.append(line("PERIBADI",money(personal))).append(line("STOK ROSAK",money(damage)));
    b.append("--------------------------------\n");
    b.append("================================\n").append(centerReceipt("CLOSING HARIAN")).append(ownerReceipt()).append("\n\n");return b.toString();
  }
  int defaultDistributionPrice(int id){if(id==0)return 130;if(id==1)return 160;if(id==3)return 60;if(id==5)return 600;if(id==6)return 400;return 0;}
  int distributionPrice(int id){int def=defaultDistributionPrice(id);return posPrefs().getInt("distribution_price_"+id,def);}
  void chooseDistributionPrice(){ArrayList<Integer> ids=activeMenuIds();if(ids.isEmpty()){message("Tiada menu aktif");return;}darkBuilder().setTitle("Harga Edar").setItems(activeMenuLabels(ids),(d,pos)->editDistributionPrice(ids.get(pos))).setNegativeButton("Tutup",null).show();}
  void editDistributionPrice(int id){int current=distributionPrice(id);LinearLayout form=col();form.setPadding(dp(18),dp(6),dp(18),0);EditText price=priceField("Harga edar RM",current>0?String.format(Locale.US,"%.2f",current/100.0):"");add(form,text("Harga edar (RM)",13,ink,true),-1,-2);add(form,price,-1,-2);add(form,text("Letak 0.00 jika produk ini tidak digunakan untuk Edar.",12,muted,false),-1,-2);darkBuilder().setTitle("Harga Edar · "+names[id]).setView(form).setPositiveButton("Simpan",(d,w)->{try{int cents=parseCents(price);if(cents<0||cents>10000000)throw new Exception();if(!posPrefs().edit().putInt("distribution_price_"+id,cents).commit())throw new Exception();draw();message("Harga Edar "+names[id]+" disimpan · "+money(cents));}catch(Exception e){message("Semak harga Edar RM.");}}).setNegativeButton("Batal",null).show();}
  boolean posSessionOpen(){return posPrefs().getBoolean("pos_session_open",false);}
  String posSessionDay(){String d=posPrefs().getString("pos_session_day",date());return d.isEmpty()?date():d;}
  int posOpening(){return posPrefs().getInt("pos_opening",0);}
  String nextDay(String day){try{SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd",Locale.US);Calendar c=Calendar.getInstance();c.setTime(f.parse(day));c.add(Calendar.DATE,1);return f.format(c.getTime());}catch(Exception e){return date();}}
  String previousDay(String day){try{SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd",Locale.US);Calendar c=Calendar.getInstance();c.setTime(f.parse(day));c.add(Calendar.DATE,-1);return f.format(c.getTime());}catch(Exception e){return day;}}
  void applyBusinessDayRepair20260929(){
    // Disabled permanently: older version wrongly moved valid 29/09 records to 28/09.
    android.content.SharedPreferences p=posPrefs();
    if(!p.getBoolean("fix_business_day_20260929",false))
      p.edit().putBoolean("fix_business_day_20260929",true).commit();
  }
  void repairDistributionBusinessDay20260929(){
    android.content.SharedPreferences p=posPrefs();
    if(p.getBoolean("fix_edar_day_20260929_v2",false))return;
    try{
      JSONArray dist=entries("stock_distribution"),sales=entries("stock_sales");boolean dc=false,sc=false;
      // Known damaged legacy record: Nasi Impit, Edar 20, Pulang 1, Terjual 19, RM11.40.
      // It was moved to 28/9 by the old applyBusinessDayRepair20260929().
      for(int i=0;i<dist.length();i++){
        JSONObject e=dist.optJSONObject(i);if(e==null)continue;
        int id=e.optInt("item",-1),q=e.optInt("qty",0),ret=e.optInt("returned",0);
        int total=e.optInt("saleTotal",Math.max(0,q-ret)*e.optInt("unitPrice",0));
        if(id==3&&q==20&&ret==1&&e.optBoolean("paid",false)&&total==1140&&"2026-09-28".equals(entryDay(e))){
          e.put("businessDay","2026-09-29");dc=true;
        }
      }
      // Move only matching EDAR sale generated from that damaged distribution.
      for(int i=0;i<sales.length();i++){
        JSONObject e=sales.optJSONObject(i);if(e==null||!"edar".equals(e.optString("source",""))||!"2026-09-28".equals(entryDay(e)))continue;
        JSONArray q=e.optJSONArray("qty");
        if(q!=null&&q.optInt(3,0)==19&&saleTotal(e)==1140){e.put("businessDay","2026-09-29");sc=true;}
      }
      android.content.SharedPreferences.Editor ed=p.edit();
      if(dc)ed.putString("stock_distribution",dist.toString());
      if(sc)ed.putString("stock_sales",sales.toString());
      ed.putBoolean("fix_edar_day_20260929_v2",true).commit();
    }catch(Exception ignored){}
  }

  void repairPaidDistributionSales20260930(){
    try{
      JSONArray dist=entries("stock_distribution"),sales=entries("stock_sales");boolean changed=false;
      for(int i=0;i<dist.length();i++){
        JSONObject e=dist.optJSONObject(i);if(e==null||!e.optBoolean("paid",false))continue;
        int id=e.optInt("item",-1),sold=Math.max(0,e.optInt("qty",0)-e.optInt("returned",0));
        if(id<0||id>=names.length||sold<=0)continue;
        String day=entryDay(e);int total=e.optInt("saleTotal",sold*e.optInt("unitPrice",0));boolean found=false;
        for(int j=0;j<sales.length();j++){JSONObject x=sales.optJSONObject(j);if(x==null||!"edar".equals(x.optString("source",""))||!day.equals(entryDay(x)))continue;JSONArray q=x.optJSONArray("qty");if(q!=null&&q.optInt(id,0)==sold&&saleTotal(x)==total){found=true;break;}}
        if(found)continue;
        JSONObject sale=new JSONObject();sale.put("time",e.optString("paidTime",e.optString("time",timestamp())));sale.put("businessDay",day);sale.put("source","edar");sale.put("total",total);sale.put("method","Edar");sale.put("refunded",false);sale.put("costTotal",restockCost(id,sold));
        JSONArray q=new JSONArray();for(int n=0;n<names.length;n++)q.put(n==id?sold:0);sale.put("qty",q);sales.put(sale);changed=true;
      }
      if(changed)posPrefs().edit().putString("stock_sales",sales.toString()).commit();
    }catch(Exception ignored){}
  }

  String businessDay(){return posSessionOpen()?posSessionDay():date();}
  int outstandingCount(){int n=0;JSONArray p=entries("pending_orders");for(int i=0;i<p.length();i++){JSONObject e=p.optJSONObject(i);if(e!=null&&!e.optBoolean("paid",false)&&!e.optBoolean("cancelled",false))n++;}JSONArray d=entries("stock_distribution");for(int i=0;i<d.length();i++){JSONObject e=d.optJSONObject(i);if(e!=null&&!e.optBoolean("paid",false)&&Math.max(0,e.optInt("qty")-e.optInt("returned"))>0)n++;}return n;}
  boolean sessionCloudReady(String day){return live!=null&&live.usable()&&day.equals(live.day());}
  int checkedCloudCents(long cents){if(cents<0||cents>Integer.MAX_VALUE)throw new ArithmeticException("Jumlah Cloud di luar julat");return (int)cents;}
  long localDeliveryOnly(String day,boolean count){
    long total=0;JSONArray list=entries("stock_sales");
    for(int i=0;i<list.length();i++){
      JSONObject e=list.optJSONObject(i);
      if(e!=null&&!e.optBoolean("refunded")&&day.equals(entryDay(e))&&paymentKind(e)==4
        &&e.optString("liveOrderId").isEmpty())total+=count?1:saleTotal(e);
    }
    return total;
  }
  long localEdarSupplement(String day,int kind,boolean count){
    long total=0;JSONArray list=entries("stock_sales");
    for(int i=0;i<list.length();i++){
      JSONObject e=list.optJSONObject(i);
      if(e==null||e.optBoolean("refunded",false)||!day.equals(entryDay(e))||
        !"edar".equals(e.optString("source",""))||!e.optString("liveOrderId","").isEmpty()||
        (kind!=0&&paymentKind(e)!=kind))continue;
      total+=count?1:saleTotal(e);
    }
    return total;
  }
  int sessionSales(String day){return sessionCloudReady(day)?checkedCloudCents(live.sales()+localEdarSupplement(day,0,false)+localDeliveryOnly(day,false)):saleTotalBetween(day,day);}
  int sessionCash(String day){return sessionCloudReady(day)?checkedCloudCents(live.cash()+localEdarSupplement(day,1,false)):paymentTotalBetween(day,day,"Tunai");}
  int sessionQr(String day){return sessionCloudReady(day)?checkedCloudCents(live.qr()+localEdarSupplement(day,2,false)):paymentTotalBetween(day,day,"QR");}
  int sessionDelivery(String day){
    boolean cloud=sessionCloudReady(day);
    long total=cloud?live.platformSales():0;
    JSONArray list=entries("stock_sales");
    for(int i=0;i<list.length();i++){
      JSONObject e=list.optJSONObject(i);
      if(e==null||e.optBoolean("refunded")||!day.equals(entryDay(e))||paymentKind(e)!=4)continue;
      if(!cloud||e.optString("liveOrderId").isEmpty())total+=saleTotal(e);
    }
    return checkedCloudCents(total);
  }
  int sessionTransactions(String day){return sessionCloudReady(day)?checkedCloudCents(live.transactions()+localEdarSupplement(day,0,true)+localDeliveryOnly(day,true)):transactionCountBetween(day,day);}
  JSONObject closingForDay(String day){JSONArray list=entries("pos_closings");JSONObject found=null;for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e!=null&&day.equals(entryDay(e)))found=e;}return found;}
  int legacyBalanceThrough(String day){long total=0;android.content.SharedPreferences p=posPrefs();for(String key:p.getAll().keySet()){if(!key.matches("sales_\\d{4}-\\d{2}-\\d{2}"))continue;String d=key.substring(6);if(d.compareTo(day)<=0)total+=p.getInt(key,0);}JSONArray list=entries("cash_entries");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null||legacySupplierRestock(e))continue;String d=entryDay(e);if(!d.isEmpty()&&d.compareTo(day)<=0)total+=e.optInt("amount");}return (int)Math.max(Integer.MIN_VALUE,Math.min(Integer.MAX_VALUE,total));}
  void drawHistoricalPos(String day){JSONObject c=closingForDay(day);int sales=saleTotalBetween(day,day),cash=paymentTotalBetween(day,day,"Tunai"),qr=paymentTotalBetween(day,day,"QR");int opening=0,balance;if(c!=null){opening=c.optInt("opening",0);sales=c.optInt("sales",sales);cash=c.optInt("cash",cash);qr=c.optInt("qr",qr);balance=c.has("closingBalance")?c.optInt("closingBalance",0):Math.max(0,opening+cash);}else balance=Math.max(0,legacyBalanceThrough(day));LinearLayout a=row();metric(a,"OPENING BALANCE",money(opening),gold,null);metric(a,"JUALAN HARI",money(sales),blue,null);add(body,a,-1,-2);gap(body,7);LinearLayout b=row();metric(b,c!=null?"BAKI CLOSING":"BAKI DUIT AKHIR HARI",money(balance),0xff46c979,null);add(body,b,-1,-2);gap(body,6);add(body,text("Tunai "+money(cash)+"   ·   QR "+money(qr)+(c==null?"\nRekod lama: baki dikira daripada rekod jualan + aliran duit sehingga tarikh ini.":""),11,muted,false),-1,-2);}
  void drawPosSession(){boolean open=posSessionOpen();String day=posSessionDay();int opening=open?posOpening():0,cash=open?sessionCash(day):0,qr=open?sessionQr(day):0;LinearLayout a=row();metric(a,"OPENING",money(opening),gold,null);metric(a,"TUNAI",money(cash),0xff46c979,null);metric(a,"QR",money(qr),blue,null);add(body,a,-1,-2);gap(body,8);if(open){action("OPENING DIKUNCI · "+day,()->message("Selagi sesi "+day+" belum Closing, Opening baru tidak boleh dibuat."));gap(body,6);action("CLOSING POS · "+day,()->requireClosingExpenses());}else{action("BUKA POS / OPENING BALANCE",()->openPosSession());}}
  /** Staff have four main tabs; printer is a settings detail, never a fifth tab. */
  void drawStaffSettings(){
    heading(english()?"SETTINGS":"SETTING",
      english()?"Employee app preferences":"Tetapan aplikasi pekerja sahaja.");
    showSignedInEmail();
    add(body,text("PEKERJA · "+branchAccounts.branchName(),13,gold,true),-1,-2);
    gap(body,12);
    action("🖨  "+(english()?"Receipt printer / test print":"Printer resit / Uji cetak"),
      ()->{activePage=14;draw();});
    action("◉  "+(english()?"Choose theme":"Pilih tema"),
      ()->WarisanTheme.choose(this));
    action("🌐  "+(english()?"Language: English":"Bahasa: Melayu (Malaysia)"),
      ()->chooseLanguage());
    action("↪  "+(english()?"Log out":"Log Keluar"),()->{
      darkBuilder().setTitle(english()?"Log out?":"Log keluar?")
        .setMessage(english()?"You will leave the employee session.":
          "Anda akan keluar daripada akaun pekerja. Rekod jualan tidak dipadam.")
        .setPositiveButton(english()?"LOG OUT":"LOG KELUAR",(d,w)->{
          if(live!=null)live.stop();
          firebaseAuth.signOut();
          googleSignInClient.signOut().addOnCompleteListener(task->{activePage=0;draw();});
        }).setNegativeButton(english()?"CANCEL":"BATAL",null).show();
    });
  }
  int lastClosingBalance(){JSONArray list=entries("pos_closings");JSONObject latest=null;String latestDay="";for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null)continue;String d=entryDay(e);if(latest==null||d.compareTo(latestDay)>=0){latest=e;latestDay=d;}}if(latest==null)return Math.max(0,totalMoneyBalance());if(latest.has("closingBalance"))return Math.max(0,latest.optInt("closingBalance",0));int legacy=latest.optInt("opening",0)+latest.optInt("cash",0);return Math.max(0,legacy);}
  void startPosSession(String day,int amount){
    int max=lastClosingBalance();
    if(posSessionOpen()){message("Sesi POS sudah dibuka.");return;}
    if(amount<0||amount>max){message("Opening mesti antara RM0.00 hingga "+money(max)+".");return;}
    if(branchAccounts.staff()){
      if(live==null||!live.usable()){
        message("Opening pekerja memerlukan Cloud Live ONLINE.");return;
      }
      if(!branchAccounts.staffBranchVerified){
        message("Branch belum disahkan BUKA oleh Firebase.");return;
      }
      // Firestore checks the operating status again when creating the session.
      live.sessionConfirmed(true,day,amount,()->{
        if(!branchAccounts.staff()||!branchAccounts.staffBranchVerified||posSessionOpen())return;
        persistPosOpening(day,amount);
      });
    }else persistPosOpening(day,amount);
  }
  void persistPosOpening(String day,int amount){
    if(posSessionOpen())return;
    if(posPrefs().edit().putBoolean("pos_session_open",true)
      .putString("pos_session_day",day).putInt("pos_opening",amount).commit()){
      if(branchAccounts.owner()&&live!=null&&live.usable())live.session(true,day,amount);
      selectedCashDay=day;draw();
    }else message("Opening gagal disimpan dalam telefon. Minta Owner semak sesi Live.");
  }
  void openPosSession(){if(posSessionOpen()){message("Closing sesi semasa dahulu sebelum Opening baru.");return;}String last=posPrefs().getString("pos_last_closed_day","");String proposed=date();final String day=proposed;final int lastBalance=lastClosingBalance();LinearLayout box=col();box.setPadding(dp(16),dp(10),dp(16),dp(8));box.setBackgroundColor(cream);add(box,text("OPENING POS · "+day,18,blue,true),-1,-2);gap(box,8);add(box,text("Baki Closing Terakhir  "+money(lastBalance),14,gold,true),-1,-2);if(!last.isEmpty())add(box,text("Closing terakhir · "+last,11,muted,false),-1,-2);gap(box,8);EditText amount=priceField("Opening RM","0.00");add(box,text("Opening RM0.00 dibenarkan. Masukkan hanya tunai yang benar-benar ada; maksimum "+money(lastBalance)+".",12,muted,false),-1,-2);gap(box,5);add(box,amount,-1,-2);AlertDialog dlg=darkBuilder().setView(box).setPositiveButton("SIMPAN OPENING",null).setNeutralButton("MULA RM0.00",null).setNegativeButton("BATAL",null).create();dlg.setOnShowListener(v->{styleDarkDialogNow(dlg);dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x->{try{int value=parseCents(amount);if(value<0||value>lastBalance){message("Opening tak boleh lebih daripada Baki Closing Terakhir "+money(lastBalance)+".");return;}startPosSession(day,value);dlg.dismiss();}catch(Exception e){message("Masukkan jumlah Opening yang betul.");}});dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(x->{startPosSession(day,0);dlg.dismiss();});});dlg.show();}
  int closingOil(String day){return cashCategoryTotal(day,true,"Minyak kereta","Minyak Kereta","Minyak");}
  int closingRent(String day){return cashCategoryTotal(day,true,"Sewa");}
  int[][] closingItemPayments(String day){
    int[][] value=new int[names.length][3];JSONArray list=entries("stock_sales");
    for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null||e.optBoolean("refunded",false)||!day.equals(entryDay(e)))continue;int kind="edar".equals(e.optString("source",""))?3:paymentKind(e);if(kind<1||kind>3)continue;JSONArray q=e.optJSONArray("qty");if(q==null)continue;int base=0;for(int id=0;id<Math.min(q.length(),names.length);id++)base+=Math.max(0,q.optInt(id))*prices[id];int total=saleTotal(e),used=0,last=-1;for(int id=0;id<Math.min(q.length(),names.length);id++)if(q.optInt(id)>0)last=id;for(int id=0;id<Math.min(q.length(),names.length);id++){int units=Math.max(0,q.optInt(id));if(units<=0)continue;int part=(id==last)?Math.max(0,total-used):(base<=0?0:(int)Math.round(total*(units*prices[id])/(double)base));part=Math.min(part,Math.max(0,total-used));value[id][kind-1]+=part;used+=part;}}
    return value;
  }
  int edarPaidTotal(String day){int n=0;JSONArray list=entries("stock_sales");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e!=null&&!e.optBoolean("refunded",false)&&day.equals(entryDay(e))&&"edar".equals(e.optString("source","")))n+=saleTotal(e);}return n;}
  String receiptPair(String left,String right){left=left==null?"":left;right=right==null?"":right;int width=32;if(left.length()+right.length()+1>width){int max=Math.max(1,width-right.length()-1);if(left.length()>max)left=left.substring(0,max);}int spaces=Math.max(1,width-left.length()-right.length());StringBuilder b=new StringBuilder(left);for(int i=0;i<spaces;i++)b.append(' ');return b.append(right).append("\n").toString();}
  String soldClosingText(String day){int[] sold=soldNetBetween(day,day);int[][] paid=closingItemPayments(day);StringBuilder b=new StringBuilder();for(int i=0;i<Math.min(sold.length,names.length);i++){if(sold[i]<=0)continue;String unit=i<3?" cucuk":i==5?" mangkuk":" unit";b.append(names[i]).append("\n");b.append(receiptPair("  Kuantiti",sold[i]+unit));if(paid[i][0]>0)b.append(receiptPair("  Tunai",money(paid[i][0])));if(paid[i][1]>0)b.append(receiptPair("  QR",money(paid[i][1])));if(paid[i][2]>0)b.append(receiptPair("  EDAR",money(paid[i][2])));b.append("\n");}return b.toString();}
  void addClosingSoldRows(LinearLayout box,String day){
    int[] sold=soldNetBetween(day,day);int[][] paid=closingItemPayments(day);int dark=0xff26384c,light=0xff66788a;
    LinearLayout head=row();String[] h={"ITEM","QTY","TUNAI","QR","EDAR"};float[] wt={1.55f,.75f,.92f,.92f,.92f};
    for(int j=0;j<h.length;j++){TextView v=text(h[j],9,light,true);v.setGravity(j==0?Gravity.LEFT:Gravity.RIGHT);head.addView(v,new LinearLayout.LayoutParams(0,dp(28),wt[j]));}add(box,head,-1,28);
    boolean any=false;int tq=0,tc=0,tqr=0,te=0;
    for(int i=0;i<Math.min(sold.length,names.length);i++){if(sold[i]<=0)continue;any=true;tq+=sold[i];tc+=paid[i][0];tqr+=paid[i][1];te+=paid[i][2];
      String unit=i<3?"c":i==5?"m":"u";LinearLayout r=row();String[] vals={names[i],sold[i]+unit,money(paid[i][0]),money(paid[i][1]),money(paid[i][2])};
      for(int j=0;j<vals.length;j++){TextView v=text(vals[j],9,dark,j==0);v.setGravity(j==0?Gravity.LEFT:Gravity.RIGHT);v.setSingleLine(true);v.setEllipsize(android.text.TextUtils.TruncateAt.END);r.addView(v,new LinearLayout.LayoutParams(0,dp(34),wt[j]));}add(box,r,-1,34);}
    if(!any){receiptRowLight(box,"Item terjual","Tiada",false);return;}
    LinearLayout totalRow=row();String[] vals={"JUMLAH",tq+"",money(tc),money(tqr),money(te)};
    for(int j=0;j<vals.length;j++){TextView v=text(vals[j],9,blue,true);v.setGravity(j==0?Gravity.LEFT:Gravity.RIGHT);totalRow.addView(v,new LinearLayout.LayoutParams(0,dp(36),wt[j]));}add(box,totalRow,-1,36);
  }
  String posClosingReceipt(String day,int opening,int sales,int cash,int qr,int tx,int outstanding,int balance,int supplierPaid,int supplierOutstanding,int oil,int rent){
    return posClosingReceipt(day,opening,sales,cash,qr,tx,outstanding,balance,
      supplierPaid,supplierOutstanding,oil,rent,new JSONArray(),"");
  }
  String posClosingReceipt(String day,int opening,int sales,int cash,int qr,int tx,int outstanding,int balance,int supplierPaid,int supplierOutstanding,int oil,int rent,JSONArray expenses,String remark){
    // Do NOT replace the session snapshot with this phone's subset of sales.
    // A worker's Cloud session includes orders paid on other staff devices.
    int edar=edarPaidTotal(day);int platform=sessionDelivery(day);
    StringBuilder b=new StringBuilder();String shop=posPrefs().getString("shop_name","SATAY CORNER");b.append(centerReceipt(shop));String phone=posPrefs().getString("receipt_phone","");if(!phone.isEmpty())b.append(centerReceipt("Tel: "+phone));
    b.append("--------------------------------\n").append(centerReceipt("RESIT PENUTUPAN POS")).append(receiptPair("Branch",branchAccounts.branchName())).append(receiptPair("Tarikh sesi",day)).append(receiptPair("Baki permulaan",money(opening))).append("--------------------------------\nITEM · REKOD TELEFON INI\n").append(soldClosingText(day)).append("--------------------------------\n").append(receiptPair("JUMLAH JUALAN SESI",money(sales))).append(receiptPair("Tunai",money(cash))).append(receiptPair("QR",money(qr)));if(edar>0)b.append(receiptPair("EDAR tempatan",money(edar)));
    if(platform>0)b.append(receiptPair("Jualan platform (bukan tunai)",money(platform)));
    b.append("--------------------------------\nDUIT KELUAR SEMASA CLOSING\n");
    if(expenses.length()>0){
      for(int i=0;i<expenses.length();i++){
        JSONObject e=expenses.optJSONObject(i);if(e!=null)
          b.append(receiptPair(e.optString("category","Belanja"),(isClosingRent(e.optString("category"))?"- ":"")+money(e.optInt("amount",0))));
      }
      b.append(receiptPair("Jumlah duit keluar",money(closingExpenseTotal(expenses))));
    }else if(oil>0||rent>0){
      // Historical closings without an itemized expense array.
      b.append(receiptPair("Minyak",money(oil))).append(receiptPair("Sewa",money(rent)));
    }else b.append(receiptPair("Duit keluar",money(0)));
    if(remark!=null&&!remark.isEmpty())b.append("Remark: ").append(remark).append("\n");
    if(supplierPaid>0||supplierOutstanding>0)b.append("--------------------------------\nPEMBEKAL · REKOD LAMA\n")
      .append(receiptPair("Dibayar hari ini",money(supplierPaid)))
      .append(receiptPair("Belum dibayar",money(supplierOutstanding)));
    b.append("--------------------------------\n")
      .append(receiptPair("Belum bayar tempatan",String.valueOf(outstanding)))
      .append(receiptPair("BAKI TUNAI POS",money(balance)))
      .append("================================\n")
      .append(centerReceipt("PENUTUPAN DISAHKAN")).append(ownerReceipt()).append("\n");
    return b.toString();
  }
  void confirmResetToday(){
    final String day=date();
    darkBuilder().setTitle("Padam rekod hari ini · "+day)
      .setMessage("Padam jualan, pesanan, stok rosak dan perbelanjaan biasa bertarikh hari ini. Rekod pembekal, restock dan edar tidak dipadam supaya hutang/stok tidak rosak. Sila buat backup dahulu. Teruskan?")
      .setPositiveButton("PADAM",(d,w)->resetTodayRecords(day))
      .setNegativeButton("BATAL",null).show();
  }
  void resetTodayRecords(String day){
    try{
      // Preserve supplier and distribution ledgers, and pending orders from earlier days.
      String[] keys={"stock_sales","pending_orders","stock_damage","pos_closings"};
      android.content.SharedPreferences.Editor edit=posPrefs().edit();
      for(String key:keys){
        JSONArray src=entries(key),dst=new JSONArray();
        for(int i=0;i<src.length();i++){JSONObject e=src.optJSONObject(i);if(e!=null&&!day.equals(entryDay(e)))dst.put(e);}
        edit.putString(key,dst.toString());
      }
      JSONArray cash=entries("cash_entries"),kept=new JSONArray();
      for(int i=0;i<cash.length();i++){
        JSONObject e=cash.optJSONObject(i);if(e==null)continue;
        boolean today=day.equals(entryDay(e));
        if(!today||stockPurchaseCash(e)||legacySupplierRestock(e))kept.put(e);
      }
      edit.putString("cash_entries",kept.toString());
      edit.remove("sales_"+day);
      // Reset only an opening session started today.
      if(posSessionOpen()&&day.equals(posSessionDay()))edit.putBoolean("pos_session_open",false).putInt("pos_opening",0);
      if(!edit.commit())throw new Exception("Gagal simpan");
      Arrays.fill(qty,0);draw();message("Rekod jualan hari ini dipadam. Rekod pembekal dan edar dikekalkan.");
    }catch(Exception ex){message("Gagal padam rekod. Data asal tidak diubah.");}
  }
  static boolean isClosingRent(String category){
    return category!=null&&category.trim().equalsIgnoreCase("Sewa");
  }
  CharSequence markClosingRent(String receipt){
    android.text.SpannableString styled=new android.text.SpannableString(receipt);
    int start=0;
    for(String line:receipt.split("\n",-1)){
      if(line.trim().matches("(?i)^SEWA:?\\s+[-−].*"))
        styled.setSpan(new android.text.style.ForegroundColorSpan(0xffA62232),start,start+line.length(),0);
      start+=line.length()+1;
    }
    return styled;
  }
  void requireClosingExpenses(){
    if(!posSessionOpen()){message("Tiada sesi POS dibuka.");return;}
    final String day=posSessionDay();
    ScrollView scroll=new ScrollView(this);
    LinearLayout form=col();form.setPadding(dp(18),dp(12),dp(18),dp(8));
    scroll.addView(form);add(form,text("Rekod duit keluar daripada tunai POS. Jika tiada, biarkan kosong.",13,ink,true),-1,-2);gap(form,10);
    int deductionColor=themeLight?0xffA62232:0xffff727B;
    add(form,text("POTONGAN SEWA (PILIHAN)",13,deductionColor,true),-1,-2);
    EditText closingRentInput=priceField("Sewa (RM)","");
    add(form,closingRentInput,-1,-2);gap(form,10);
    add(form,text("DUIT KELUAR LAIN",12,muted,true),-1,-2);
    LinearLayout expenseRows=col();add(form,expenseRows,-1,-2);
    ArrayList<EditText> categories=new ArrayList<>(),amounts=new ArrayList<>();
    addClosingExpenseRow(expenseRows,categories,amounts);
    TextView addMore=chip("+ Tambah Duit Keluar",0xff203f61,gold);
    addMore.setGravity(Gravity.CENTER);add(form,addMore,-1,dp(46));
    addMore.setOnClickListener(v->{if(categories.size()<20)addClosingExpenseRow(expenseRows,categories,amounts);else message("Maksimum 20 perbelanjaan satu sesi.");});
    gap(form,12);add(form,text("REMARK CLOSING (PILIHAN)",12,muted,true),-1,-2);
    EditText remark=new EditText(this);remark.setHint(ui("Contoh: Bayar sewa dan beli plastik"));
    remark.setSingleLine(false);remark.setMinLines(2);styleInput(remark);add(form,remark,-1,-2);
    AlertDialog dlg=darkBuilder().setTitle("Closing · Rekod Duit Keluar")
      .setView(scroll).setPositiveButton("SEMAK CLOSING",null).setNegativeButton("BATAL",null).create();
    dlg.setOnShowListener(v->{styleDarkDialogNow(dlg);dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x->{
      try{
        JSONArray rows=new JSONArray();long totalOut=0;
        if(!closingRentInput.getText().toString().trim().isEmpty()){
          int rentCents=parseCents(closingRentInput);
          if(rentCents<0||rentCents>100000000)throw new IllegalArgumentException("Jumlah sewa tidak sah.");
          if(rentCents>0){
            JSONObject item=new JSONObject();item.put("category","Sewa");item.put("amount",rentCents);
            rows.put(item);totalOut=rentCents;
          }
        }
        for(int i=0;i<categories.size();i++){
          String category=categories.get(i).getText().toString().trim();
          String amount=amounts.get(i).getText().toString().trim();
          if(category.isEmpty()&&amount.isEmpty())continue;
          if(isClosingRent(category))throw new IllegalArgumentException("Isi sewa di ruang Potongan Sewa supaya tidak ditolak dua kali.");
          if(category.isEmpty()||amount.isEmpty())throw new IllegalArgumentException("Isi tujuan dan jumlah untuk setiap duit keluar.");
          int cents=parseCents(amounts.get(i));
          if(cents<=0||cents>100000000)throw new IllegalArgumentException("Jumlah mesti lebih daripada RM0.00.");
          if(category.length()>70)throw new IllegalArgumentException("Nama perbelanjaan terlalu panjang.");
          totalOut+=cents;if(totalOut>100000000)throw new IllegalArgumentException("Jumlah duit keluar terlalu besar.");
          JSONObject item=new JSONObject();item.put("category",category);item.put("amount",cents);rows.put(item);
        }
        String note=remark.getText().toString().trim();
        if(note.length()>500)throw new IllegalArgumentException("Remark maksimum 500 aksara.");
        if(!posSessionOpen()||!day.equals(posSessionDay())){message("Sesi telah berubah. Cuba semula.");return;}
        pendingClosingExpenses=rows;pendingClosingRemark=note;
        dlg.dismiss();previewPosClosing();
      }catch(Exception ex){message(ex.getMessage()==null?"Semak duit keluar dan cuba lagi.":ex.getMessage());}
    });});dlg.show();
  }
  void addClosingExpenseRow(LinearLayout parent,ArrayList<EditText> categories,ArrayList<EditText> amounts){
    LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);
    EditText category=new EditText(this);category.setHint(ui("Tujuan · contoh: Plastik"));
    category.setSingleLine(true);styleInput(category);
    EditText amount=priceField("RM"," ");amount.setText("");
    line.addView(category,new LinearLayout.LayoutParams(0,dp(52),2));
    LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(0,dp(52),1);ap.leftMargin=dp(6);line.addView(amount,ap);
    TextView remove=chip("×",0xff412c3c,0xffff727B);
    remove.setGravity(Gravity.CENTER);LinearLayout.LayoutParams rp=params(38,45);rp.leftMargin=dp(5);line.addView(remove,rp);
    categories.add(category);amounts.add(amount);add(parent,line,-1,-2);gap(parent,7);
    remove.setOnClickListener(v->{int i=categories.indexOf(category);if(i>=0){categories.remove(i);amounts.remove(i);}parent.removeView(line);});
  }
  JSONArray pendingClosingExpenses=new JSONArray();
  String pendingClosingRemark="";
  int closingExpenseTotal(JSONArray expenses){
    long total=0;
    for(int i=0;i<expenses.length();i++){
      JSONObject e=expenses.optJSONObject(i);if(e==null)continue;
      total+=Math.max(0,e.optInt("amount",0));
    }
    if(total>Integer.MAX_VALUE)throw new ArithmeticException("Belanja terlalu besar");
    return (int)total;
  }
  void saveClosingExpense(JSONArray cash,String day,String category,int cents,String remark)throws Exception{
    if(cents==0)return;
    JSONObject e=new JSONObject();e.put("time",timestamp());e.put("businessDay",day);
    e.put("month",day.substring(0,7));e.put("amount",-cents);
    e.put("category",category);e.put("note",remark);e.put("source","pos_closing");cash.put(e);
  }
  void previewPosClosing(){
    if(!posSessionOpen()){message("Tiada sesi POS yang sedang dibuka.");return;}
    String day=posSessionDay();int opening=posOpening(),sales=sessionSales(day),cash=sessionCash(day),qr=sessionQr(day);
    if(branchAccounts.staff()&&!sessionCloudReady(day)){
      message("Closing perlukan jumlah jualan Cloud disahkan untuk tarikh sesi.");return;
    }
    int tx=sessionTransactions(day),out=outstandingCount(),supplierPaid=0;
    int supplierOutstanding=0,oil=closingOil(day),rent=closingRent(day);
    int expenses=closingExpenseTotal(pendingClosingExpenses);
    final int balance=ClosingMath.expectedCash(opening,cash,expenses);
    LinearLayout box=col();box.setPadding(dp(18),dp(14),dp(18),dp(10));box.setBackgroundColor(Color.WHITE);
    int dark=0xff26384c;
    TextView brand=text(posPrefs().getString("shop_name","SATAY CORNER"),17,blue,true);
    brand.setGravity(Gravity.CENTER);add(box,brand,-1,-2);
    TextView ttl=text("PENUTUPAN POS",14,dark,true);ttl.setGravity(Gravity.CENTER);add(box,ttl,-1,-2);gap(box,7);
    receiptRowLight(box,"Tarikh sesi",day,false);
    receiptRowLight(box,"Baki permulaan",money(opening),false);receiptRule(box);
    add(box,text("ITEM TERJUAL · REKOD TELEFON INI",11,0xff66788a,true),-1,-2);
    addClosingSoldRows(box,day);receiptRule(box);
    receiptRowLight(box,"JUMLAH JUALAN",money(sales),true);
    receiptRowLight(box,"Tunai",money(cash),false);receiptRowLight(box,"QR",money(qr),false);
    int platform=sessionDelivery(day);
    if(platform>0)receiptRowLight(box,"Jualan platform (bukan tunai)",money(platform),false);
    receiptRule(box);
    for(int i=0;i<pendingClosingExpenses.length();i++){
      JSONObject e=pendingClosingExpenses.optJSONObject(i);if(e==null)continue;
      String category=e.optString("category");
      if(isClosingRent(category))
        add(box,text("Potongan sewa     − "+money(e.optInt("amount")),13,0xffA62232,true),-1,-2);
      else receiptRowLight(box,category,money(e.optInt("amount")),false);
    }
    receiptRowLight(box,"JUMLAH DUIT KELUAR",money(expenses),true);
    receiptRowLight(box,"BAKI TUNAI DIJANGKA",money(balance),true);
    receiptRowLight(box,"Belum bayar (telefon ini)",String.valueOf(out),false);
    if(!pendingClosingRemark.isEmpty())receiptRowLight(box,"Remark",pendingClosingRemark,false);
    if((long)cash+qr+platform!=sales){gap(box,7);add(box,text("Semak bayaran: Tunai + QR + platform tidak sama dengan jumlah jualan.",11,0xffc83f46,true),-1,-2);}
    if(balance<0){gap(box,7);add(box,text("BAKI NEGATIF: Semak duit keluar dan nyatakan sebab sebelum sahkan.",12,0xffc83f46,true),-1,-2);}
    ScrollView sc=new ScrollView(this);sc.addView(box);
    AlertDialog dlg=darkBuilder().setView(sc).setPositiveButton("SAHKAN CLOSING",null).setNegativeButton("BATAL",null).create();
    dlg.setOnShowListener(v->{styleDarkDialogNow(dlg);dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x->{
      if(balance<0&&pendingClosingRemark.isEmpty()){message("Baki negatif perlu remark untuk audit.");return;}
      confirmPosClosing(day,opening,sales,cash,qr,tx,out,balance,supplierPaid,supplierOutstanding,oil,rent);
      dlg.dismiss();
    });});dlg.show();
  }
  void confirmPosClosing(String day,int opening,int sales,int cash,int qr,int tx,
      int outstanding,int balance,int supplierPaid,int supplierOutstanding,int oil,int rent){
    if(!posSessionOpen()||!day.equals(posSessionDay())){
      message("Sesi Opening telah berubah. Closing tidak disimpan.");return;
    }
    final JSONArray expenses;
    try{expenses=new JSONArray(pendingClosingExpenses.toString());}catch(Exception e){message("Rekod belanja tidak sah.");return;}
    final String remark=pendingClosingRemark;
    if(posOpening()!=opening||sessionSales(day)!=sales||sessionCash(day)!=cash||
      sessionQr(day)!=qr||sessionTransactions(day)!=tx||
      ClosingMath.expectedCash(opening,cash,closingExpenseTotal(expenses))!=balance){
      message("Jualan atau baki berubah. Semak semula Closing sebelum sahkan.");return;
    }
    if(branchAccounts.staff()){
      if(!branchAccounts.staffBranchVerified||live==null||!live.usable()){
        message("Closing pekerja perlukan branch BUKA dan Cloud Live ONLINE. "+
          "Tiada Closing direkodkan.");return;
      }
      // Cloud validates staff, branch, and the existing opened session first.
      // Do not close the local POS when Firestore rejects this operation.
      live.sessionConfirmed(false,day,balance,expenses,remark,()->
        persistPosClosing(day,opening,sales,cash,qr,tx,outstanding,balance,
          supplierPaid,supplierOutstanding,oil,rent,expenses,remark,true));
      return;
    }
    persistPosClosing(day,opening,sales,cash,qr,tx,outstanding,balance,
      supplierPaid,supplierOutstanding,oil,rent,expenses,remark,false);
  }
  void persistPosClosing(String day,int opening,int sales,int cash,int qr,int tx,
      int outstanding,int balance,int supplierPaid,int supplierOutstanding,
      int oil,int rent,JSONArray expenses,String remark,boolean cloudConfirmed){
    if(!posSessionOpen()||!day.equals(posSessionDay()))return;
    try{
      String closedAt=timestamp();
      String receipt=posClosingReceipt(day,opening,sales,cash,qr,tx,outstanding,
        balance,supplierPaid,supplierOutstanding,oil,rent,expenses,remark);
      JSONObject c=new JSONObject();
      c.put("time",closedAt);c.put("businessDay",day);
      c.put("opening",opening);c.put("sales",sales);c.put("cash",cash);
      c.put("qr",qr);c.put("platformSales",sessionDelivery(day));c.put("transactions",tx);
      c.put("outstandingCarryForward",outstanding);
      c.put("supplierPaid",supplierPaid);
      c.put("supplierOutstanding",supplierOutstanding);
      c.put("oil",oil);c.put("rent",rent);
      c.put("expenses",expenses);c.put("expenseTotal",closingExpenseTotal(expenses));
      c.put("remark",remark);
      c.put("closingBalance",balance);c.put("receipt",receipt);
      JSONArray list=entries("pos_closings");list.put(c);
      JSONArray closingCash=entries("cash_entries");
      for(int i=0;i<expenses.length();i++){
        JSONObject e=expenses.optJSONObject(i);if(e!=null)
          saveClosingExpense(closingCash,day,e.optString("category","Belanja"),
            e.optInt("amount",0),remark);
      }
      if(!posPrefs().edit().putString("cash_entries",closingCash.toString())
        .putString("pos_closings",list.toString())
        .putBoolean("pos_session_open",false)
        .putString("pos_last_closed_day",day).putInt("pos_opening",0).commit())
        throw new Exception("Simpanan tempatan gagal");
      // Worker Cloud was already confirmed above. Owner's existing sync stays.
      if(!cloudConfirmed&&live!=null&&live.enabled())
        live.session(false,day,balance,expenses,remark);
      pendingClosingExpenses=new JSONArray();pendingClosingRemark="";
      draw();showConfirmedClosingReport(day,receipt);
    }catch(Exception e){
      message(cloudConfirmed?
        "CLOSING CLOUD SUDAH DISAHKAN, tetapi simpanan telefon gagal. "+
          "Jangan cuba Closing sekali lagi; minta Owner semak History sesi Cloud.":
        "Closing gagal disimpan dalam telefon. Data sedia ada tidak direset.");
    }
  }
  void showConfirmedClosingReport(String day,String receipt){
    LinearLayout frame=col();frame.setPadding(dp(12),dp(6),dp(12),dp(8));frame.setBackgroundColor(cream);
    ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(true);frame.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
    // Keep the full sheet available for SHARE, even when it exceeds the screen width.
    HorizontalScrollView receiptScroll=new HorizontalScrollView(this);receiptScroll.setFillViewport(true);
    scroll.addView(receiptScroll);
    LinearLayout sheet=col();sheet.setPadding(dp(18),dp(16),dp(18),dp(18));sheet.setBackground(shape(Color.WHITE,10));
    receiptScroll.addView(sheet,new FrameLayout.LayoutParams(-2,-2));
    TextView title=text("PENUTUPAN DISAHKAN",15,blue,true);title.setGravity(Gravity.CENTER);add(sheet,title,-1,-2);gap(sheet,8);
    TextView content=text(receipt,12,0xff26384c,false);content.setTypeface(Typeface.MONOSPACE);content.setTextIsSelectable(true);
    content.setText(markClosingRent(receipt));
    // Center the block, not each line: receipt columns must remain left-aligned.
    content.setGravity(Gravity.LEFT|Gravity.TOP);content.setHorizontallyScrolling(true);
    LinearLayout.LayoutParams receiptParams=new LinearLayout.LayoutParams(-2,-2);
    receiptParams.gravity=Gravity.CENTER_HORIZONTAL;sheet.addView(content,receiptParams);
    AlertDialog dlg=darkBuilder().setTitle("REPORT CLOSING · "+day).setView(frame).setPositiveButton("PRINT",(d,w)->print(receipt)).setNeutralButton("SHARE",(d,w)->shareReceiptImage(sheet,"report-closing-"+day)).setNegativeButton("TUTUP",null).create();
    applyDarkReportDialog(dlg);
  }

  void closingHistory(){JSONArray list=entries("pos_closings");if(list.length()==0){message("Belum ada History Closing.");return;}ArrayList<JSONObject> rows=new ArrayList<>();for(int i=list.length()-1;i>=0;i--){JSONObject e=list.optJSONObject(i);if(e!=null)rows.add(e);}String[] labels=new String[rows.size()];for(int i=0;i<rows.size();i++){JSONObject e=rows.get(i);labels[i]=entryDay(e)+"   ·   "+money(e.optInt("closingBalance",0));}darkBuilder().setTitle("History Closing").setItems(labels,(d,pos)->{JSONObject e=rows.get(pos);String day=entryDay(e);String receipt=e.optString("receipt","");if(receipt.isEmpty()){int opening=e.optInt("opening"),sales=e.optInt("sales"),cash=e.optInt("cash"),qr=e.optInt("qr"),tx=e.optInt("transactions"),out=e.optInt("outstandingCarryForward"),balance=e.optInt("closingBalance"),supplierPaid=e.optInt("supplierPaid",0),supplierOutstanding=e.optInt("supplierOutstanding",0),oil=e.optInt("oil",0),rent=e.optInt("rent",0);receipt=posClosingReceipt(day,opening,sales,cash,qr,tx,out,balance,supplierPaid,supplierOutstanding,oil,rent,e.optJSONArray("expenses")==null?new JSONArray():e.optJSONArray("expenses"),e.optString("remark",""));}showConfirmedClosingReport(day,receipt);}).setNegativeButton("Tutup",null).show();}
  void distributeStockLive(int id){
    if(!branchAccounts.owner()||live==null||!live.usable()){
      message("Edar Live perlukan Owner dan sambungan Cloud.");return;
    }
    int price=distributionPrice(id);
    if(price<=0){message("Tetapkan harga Edar untuk "+names[id]+" dahulu.");return;}
    int available=stock(id);
    if(available<=0){message("Stok "+names[id]+" habis.");return;}
    EditText input=new EditText(this);
    input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    input.setHint("Kuantiti Edar · maksimum "+available);styleInput(input);
    darkBuilder().setTitle("EDAR STOK LIVE · "+names[id])
      .setMessage("Harga Edar "+money(price)+" / unit. "+
        "Stok akan ditolak di Firestore sebelum direkod BELUM BAYAR.")
      .setView(input).setPositiveButton("SAHKAN EDAR",(d,w)->{
        try{
          final int n=Integer.parseInt(input.getText().toString().trim());
          if(n<=0||n>100000||n>stock(id))throw new NumberFormatException();
          live.adjustStockDelta(id,-n,"EDAR",()->{
            try{
              JSONObject rec=new JSONObject();
              rec.put("time",timestamp());rec.put("businessDay",businessDay());
              rec.put("item",id);rec.put("qty",n);rec.put("returned",0);
              rec.put("unitPrice",price);rec.put("paid",false);
              rec.put("cloudManaged",true);
              JSONArray list=entries("stock_distribution");list.put(rec);
              if(!posPrefs().edit().putString("stock_distribution",list.toString()).commit())
                throw new IOException("Storan gagal");
              message(n+" unit ditolak daripada stok Live · EDAR BELUM BAYAR.");
            }catch(Exception error){
              message("Stok Cloud SUDAH ditolak, tetapi history Edar telefon gagal. "+
                "Jangan edar kali kedua; semak History Perubahan Stok Live.");
            }
          });
        }catch(Exception error){message("Kuantiti Edar tidak sah.");}
      }).setNegativeButton("BATAL",null).show();
  }
  void distributeStock(int id){
    if(!branchAccounts.owner()){message("Hanya Owner boleh edar stok.");return;}
    if(live!=null&&live.enabled()){distributeStockLive(id);return;}
int price=distributionPrice(id);if(price<=0){message("Produk ini belum ditetapkan untuk Edar.");return;}int available=stock(id);if(available<=0){message("Stok "+names[id]+" tidak cukup untuk Edar.");return;}EditText input=new EditText(this);input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);input.setHint("Kuantiti · maksimum "+available);styleInput(input);darkBuilder().setTitle("EDAR · "+names[id]).setMessage("Harga edar "+money(price)+" / unit. Stok akan keluar dari baki kedai dan masuk History Edar sebagai BELUM BAYAR.").setView(input).setPositiveButton("EDAR",(d,w)->{try{int n=Integer.parseInt(input.getText().toString().trim());if(n<=0||n>stock(id))throw new Exception();JSONObject e=new JSONObject();e.put("time",timestamp());e.put("businessDay",businessDay());e.put("item",id);e.put("qty",n);e.put("returned",0);e.put("unitPrice",price);e.put("paid",false);JSONArray list=entries("stock_distribution");list.put(e);if(!posPrefs().edit().putString("stock_distribution",list.toString()).commit())throw new Exception();draw();message(n+" "+names[id]+" direkod sebagai EDAR · BELUM BAYAR.");}catch(Exception e){message("Kuantiti Edar tidak sah.");}}).setNegativeButton("Batal",null).show();}
  void distributionHistory(){
    JSONArray list=entries("stock_distribution");
    ScrollView scroll=new ScrollView(this);LinearLayout panel=col();
    panel.setPadding(dp(10),dp(10),dp(10),dp(14));panel.setBackgroundColor(cream);scroll.addView(panel);

    LinearLayout head=row();head.setPadding(dp(8),dp(4),dp(8),dp(4));head.setBackground(raisedColor(0xff203b57,10,surfaceAlt));
    String[] hh={"ITEM / TARIKH","EDAR","PULANG","TERJUAL"};
    float[] hw={2.25f,.72f,.82f,.88f};
    for(int j=0;j<hh.length;j++){TextView v=text(hh[j],9,Color.WHITE,true);v.setGravity((j==0?Gravity.LEFT:Gravity.CENTER)|Gravity.CENTER_VERTICAL);head.addView(v,new LinearLayout.LayoutParams(0,dp(42),hw[j]));}
    add(panel,head,-1,42);gap(panel,5);

    int shown=0;
    for(int i=list.length()-1;i>=0;i--){
      JSONObject e=list.optJSONObject(i);if(e==null)continue;shown++;final int index=i;
      int id=e.optInt("item",-1),q=e.optInt("qty"),ret=e.optInt("returned"),sold=Math.max(0,q-ret),price=e.optInt("unitPrice"),due=sold*price;
      boolean paid=e.optBoolean("paid",false);String nm=id>=0&&id<names.length?names[id]:"Produk";

      LinearLayout card=col();card.setPadding(dp(8),dp(8),dp(8),dp(8));card.setBackground(premiumPanel(10,false));
      LinearLayout r=row();
      String[] vals={nm+"\n"+entryDay(e),String.valueOf(q),String.valueOf(ret),String.valueOf(sold)};
      for(int j=0;j<vals.length;j++){TextView v=text(vals[j],j==0?11:12,j==0?ink:muted,j==0);v.setGravity(j==0?Gravity.LEFT:Gravity.CENTER);r.addView(v,new LinearLayout.LayoutParams(0,dp(45),hw[j]));}
      add(card,r,-1,45);

      LinearLayout payrow=row();payrow.setPadding(0,dp(3),0,0);
      TextView amount=text("BAYARAN  "+money(due),11,paid?0xff46c979:gold,true);
      TextView status=text(paid?"SUDAH BAYAR":"BELUM BAYAR",11,paid?0xff46c979:gold,true);status.setGravity(Gravity.RIGHT);
      payrow.addView(amount,new LinearLayout.LayoutParams(0,dp(30),1));payrow.addView(status,new LinearLayout.LayoutParams(0,dp(30),1));
      add(card,payrow,-1,30);

      if(!paid){LinearLayout rr=row();TextView back=chip("STOK PULANG",0xff294563,Color.WHITE),pay=chip("BAYAR",blue,Color.WHITE);rr.addView(back,new LinearLayout.LayoutParams(0,dp(38),1));LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(0,dp(38),1);pp.leftMargin=dp(6);rr.addView(pay,pp);back.setOnClickListener(v->returnDistributedStock(index));pay.setOnClickListener(v->payDistribution(index));add(card,rr,-1,38);}
      add(panel,card,-1,-2);gap(panel,6);
    }
    if(shown==0)add(panel,text("Belum ada rekod Edar.",14,muted,false),-1,-2);
    AlertDialog dlg=darkBuilder().setTitle("HISTORY EDAR").setView(scroll).setPositiveButton("Tutup",null).create();applyDarkReportDialog(dlg);
  }
  void returnDistributedStockLive(int index,int item,int remaining){
    if(!branchAccounts.owner()||live==null||!live.usable()){
      message("Stok Pulang Live memerlukan sambungan Cloud.");return;
    }
    if(item<0||item>=names.length){message("Produk Edar tidak sah.");return;}
    EditText input=new EditText(this);
    input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    input.setHint("Pulangan maksimum "+remaining);styleInput(input);
    darkBuilder().setTitle("STOK PULANG LIVE · "+names[item])
      .setMessage("Stok yang pulang akan ditambah ke Firestore dahulu. "+
        "Bayaran Edar dikira atas kuantiti bersih selepas pulang.")
      .setView(input).setPositiveButton("SAHKAN PULANG",(d,w)->{
        try{
          final int n=Integer.parseInt(input.getText().toString().trim());
          if(n<=0||n>remaining||n>100000)throw new NumberFormatException();
          live.adjustStockDelta(item,n,"STOK PULANG",()->{
            try{
              JSONArray fresh=entries("stock_distribution");
              JSONObject itemRec=fresh.optJSONObject(index);
              if(itemRec==null||itemRec.optBoolean("paid",false))
                throw new IOException("Rekod Edar berubah");
              int stillLeft=Math.max(0,itemRec.optInt("qty")-itemRec.optInt("returned"));
              if(n>stillLeft)throw new IOException("Kuantiti pulang tidak selaras");
              itemRec.put("returned",itemRec.optInt("returned")+n);
              itemRec.put("returnTime",timestamp());
              fresh.put(index,itemRec);
              if(!posPrefs().edit().putString("stock_distribution",fresh.toString()).commit())
                throw new IOException("Storan gagal");
              message(n+" unit Stok Pulang sudah masuk ke baki Live.");
            }catch(Exception error){
              message("Stok Cloud SUDAH ditambah tetapi rekod pulang telefon gagal. "+
                "Semak History Perubahan Stok Live sebelum cuba lagi.");
            }
          });
        }catch(Exception error){message("Kuantiti Stok Pulang tidak sah.");}
      }).setNegativeButton("BATAL",null).show();
  }
  void returnDistributedStock(int index){
    if(!branchAccounts.owner()){message("Hanya Owner boleh rekod stok pulang.");return;}
    JSONArray current=entries("stock_distribution");
    JSONObject outgoing=current.optJSONObject(index);
    if(live!=null&&live.enabled()){
      if(outgoing==null||outgoing.optBoolean("paid",false)){
        message("Rekod Edar sudah dibayar atau tidak dijumpai.");return;
      }
      int left=Math.max(0,outgoing.optInt("qty")-outgoing.optInt("returned"));
      if(left==0){message("Tiada stok tertunggak untuk dipulang.");return;}
      returnDistributedStockLive(index,outgoing.optInt("item",-1),left);
      return;
    }
JSONArray list=entries("stock_distribution");JSONObject e=list.optJSONObject(index);if(e==null||e.optBoolean("paid",false)){message("Rekod sudah dibayar atau tidak dijumpai.");return;}int remaining=Math.max(0,e.optInt("qty")-e.optInt("returned"));if(remaining<=0){message("Semua stok Edar sudah dipulangkan.");return;}EditText input=new EditText(this);input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);input.setHint("Maksimum "+remaining);styleInput(input);darkBuilder().setTitle("STOK PULANG").setMessage("Boleh pulang sehingga "+remaining+" unit. Stok pulang masuk semula ke Baki dan bukan Stok Rosak.").setView(input).setPositiveButton("PULANG",(d,w)->{try{int n=Integer.parseInt(input.getText().toString().trim());if(n<=0||n>remaining)throw new Exception();JSONArray fresh=entries("stock_distribution");JSONObject x=fresh.optJSONObject(index);if(x==null||x.optBoolean("paid",false))throw new Exception();x.put("returned",x.optInt("returned")+n);x.put("returnTime",timestamp());fresh.put(index,x);if(!posPrefs().edit().putString("stock_distribution",fresh.toString()).commit())throw new Exception();draw();message(n+" unit stok pulang masuk semula ke Baki.");}catch(Exception ex){message("Kuantiti stok pulang tidak sah.");}}).setNegativeButton("Batal",null).show();}
  void payDistribution(int index){try{JSONArray dist=entries("stock_distribution");JSONObject e=dist.optJSONObject(index);if(e==null||e.optBoolean("paid",false)){message("Rekod Edar ini sudah dibayar.");return;}int id=e.optInt("item"),sold=Math.max(0,e.optInt("qty")-e.optInt("returned")),total=sold*e.optInt("unitPrice"),day=0;if(sold<=0){e.put("paid",true);e.put("paidTime",timestamp());dist.put(index,e);posPrefs().edit().putString("stock_distribution",dist.toString()).commit();draw();message("Edar ditutup RM0 kerana semua stok dipulangkan.");return;}String saleDay=entryDay(e);JSONObject sale=new JSONObject();sale.put("time",timestamp());sale.put("businessDay",saleDay);sale.put("paymentDate",date());sale.put("source","edar");sale.put("total",total);sale.put("method","Edar");sale.put("refunded",false);sale.put("costTotal",restockCost(id,sold));JSONArray q=new JSONArray();for(int i=0;i<names.length;i++)q.put(i==id?sold:0);sale.put("qty",q);JSONArray sales=entries("stock_sales");sales.put(sale);e.put("paid",true);e.put("paidTime",timestamp());e.put("saleTotal",total);dist.put(index,e);android.content.SharedPreferences.Editor ed=posPrefs().edit().putString("stock_sales",sales.toString()).putString("stock_distribution",dist.toString()).putInt("sales_"+saleDay,posPrefs().getInt("sales_"+saleDay,0)+total);if(!ed.commit())throw new Exception();draw();message("Bayaran Edar "+money(total)+" masuk rekod jualan "+saleDay+".");}catch(Exception ex){message("Bayaran Edar gagal direkod.");}}
  // Giveaways are inventory movements, never paid sales, cash entries or losses.
  Map<String,Long> giveawayCounts(String start,String end){
    Map<String,Long> result=new LinkedHashMap<>();
    JSONArray records=entries("stock_entries");
    for(int i=0;i<records.length();i++){
      JSONObject e=records.optJSONObject(i);
      if(e==null||!"giveaway".equals(e.optString("type")))continue;
      String day=entryDay(e);
      long units=-(long)e.optInt("qty",0);
      if(day.compareTo(start)<0||day.compareTo(end)>0||units<=0)continue;
      String name=e.optString("name","Item");
      Long count=result.get(name);result.put(name,(count==null?0L:count)+units);
    }
    return result;
  }
  void addGiveawaySummary(String start,String end){
    Map<String,Long> gifts=giveawayCounts(start,end);if(gifts.isEmpty())return;
    LinearLayout card=col();card.setPadding(dp(14),dp(12),dp(14),dp(12));
    card.setBackground(premiumPanel(14,false));
    add(card,text("GIVEAWAY · RM0",14,ink,true),-1,-2);
    add(card,text(english()?"Free items, not included in sales totals.":"Barang percuma, tidak masuk jumlah jualan.",12,muted,false),-1,-2);
    for(Map.Entry<String,Long> gift:gifts.entrySet())
      add(card,text(gift.getKey()+" · "+gift.getValue()+" unit",13,ink,false),-1,-2);
    add(body,card,-1,-2);gap(body,10);
  }
  void chooseGiveawayItem(){
    if(!branchAccounts.owner())return;
    if(live!=null&&(!live.inventoryChecked()||live.enabled()&&!live.usable())){
      message(english()?"Wait for stock to sync before recording a giveaway.":"Tunggu stok selesai diselaraskan sebelum merekod giveaway.");return;
    }
    ArrayList<Integer> ids=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();
    for(int id=0;id<names.length;id++){
      if(unlimited(id)||posPrefs().getBoolean("menu_hidden_"+id,false)||stock(id)<=0)continue;
      ids.add(id);labels.add(names[id]+" · "+stock(id)+" unit");
    }
    if(ids.isEmpty()){message(english()?"No stock available for a giveaway.":"Tiada stok untuk giveaway.");return;}
    darkBuilder().setTitle(english()?"Choose giveaway item":"Pilih item giveaway")
      .setItems(labels.toArray(new String[0]),(d,w)->giveawayEntry(ids.get(w)))
      .setNegativeButton("Batal",null).show();
  }
  void giveawayEntry(int id){
    if(!branchAccounts.owner()||id<0||id>=names.length||unlimited(id))return;
    final String branch=branchAccounts.ownerUid()+":"+branchAccounts.branchId();
    final String title=names[id];
    LinearLayout form=col();form.setPadding(dp(18),dp(6),dp(18),dp(8));
    EditText units=new EditText(this);
    units.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    units.setHint(english()?"Units, e.g. 5 or 10":"Bilangan, contoh 5 atau 10");
    styleInput(units);add(form,units,-1,-2);
    AlertDialog dlg=darkBuilder().setTitle("Giveaway · "+title)
      .setMessage(english()?"Stock is reduced. RM0 is shown separately from sales.":"Stok ditolak. RM0 dipaparkan berasingan daripada jualan.")
      .setView(form).setPositiveButton("Simpan",null).setNegativeButton("Batal",null).create();
    dlg.setOnShowListener(v->{
      styleDarkDialogNow(dlg);
      dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->{
        if(!branchAccounts.owner()||!branch.equals(branchAccounts.ownerUid()+":"+branchAccounts.branchId())){dlg.dismiss();return;}
        int n;
        try{n=Integer.parseInt(units.getText().toString().trim());}
        catch(NumberFormatException ignored){n=0;}
        if(n<=0||n>100000||n>stock(id)){
          message(english()?"Enter a quantity within available stock.":"Masukkan bilangan yang tidak melebihi baki stok.");return;
        }
        if(live!=null&&(!live.inventoryChecked()||live.enabled()&&!live.usable())){
          message(english()?"Wait for stock to sync before recording a giveaway.":"Tunggu stok selesai diselaraskan sebelum merekod giveaway.");return;
        }
        final int amount=n;final String day=businessDay();
        if(live!=null&&live.enabled()){
          dlg.dismiss();
          live.adjustStockDelta(id,-amount,"GIVEAWAY",()->{
            if(!branchAccounts.owner()||!branch.equals(branchAccounts.ownerUid()+":"+branchAccounts.branchId()))return;
            if(saveGiveawayRecord(id,title,day,amount,true)){
              qty[id]=Math.min(qty[id],stock(id));
              message(english()?"Giveaway saved.":"Giveaway direkod.");
            }else message(english()?"Live stock was updated. Check Stock Adjustment History; do not enter it again.":
              "Stok Live sudah ditolak. Semak Sejarah Perubahan Stok; jangan masukkan semula.");
          });
        }else if(saveGiveawayRecord(id,title,day,amount,false)){
          qty[id]=Math.min(qty[id],stock(id));dlg.dismiss();draw();
          message(english()?"Giveaway saved.":"Giveaway direkod.");
        }else message(english()?"Could not save the giveaway. Stock was not changed.":"Giveaway tidak disimpan. Baki stok tidak diubah.");
      });
    });dlg.show();
  }
  boolean saveGiveawayRecord(int id,String name,String day,int amount,boolean cloud){
    try{
      JSONObject e=new JSONObject();e.put("time",timestamp());e.put("businessDay",day);
      e.put("item",id);e.put("name",name);e.put("type","giveaway");e.put("qty",-amount);
      if(cloud)e.put("cloudManaged",true);
      JSONArray records=entries("stock_entries");records.put(e);
      return posPrefs().edit().putString("stock_entries",records.toString()).commit();
    }catch(JSONException ex){return false;}
  }
  String salesReportReceipt(String start,String end){
    int total=saleTotalBetween(start,end),items=saleCountBetween(start,end),tx=transactionCountBetween(start,end),cash=paymentTotalBetween(start,end,"tunai"),qr=paymentTotalBetween(start,end,"qr");int[] sold=soldNetBetween(start,end);
    StringBuilder b=new StringBuilder();b.append(centerReceipt(posPrefs().getString("shop_name","SATAY CORNER"))).append("--------------------------------\n").append(centerReceipt("LAPORAN JUALAN")).append(line("Tempoh",start.equals(end)?start:start+" - "+end)).append("--------------------------------\n");
    for(int i=0;i<Math.min(sold.length,names.length);i++)if(sold[i]>0){String unit=i<3?" cucuk":i==5?" mangkuk":" unit";b.append(line(names[i],sold[i]+unit));}
    b.append("--------------------------------\n").append(line("Jumlah item",String.valueOf(items))).append(line("Jumlah jualan",money(total))).append(line("Tunai",money(cash))).append(line("QR",money(qr))).append(line("Transaksi",String.valueOf(tx)));
    if(branchAccounts.owner()){Map<String,Long> gifts=giveawayCounts(start,end);if(!gifts.isEmpty()){
      b.append("--------------------------------\n").append(centerReceipt("GIVEAWAY · RM0"));
      for(Map.Entry<String,Long> gift:gifts.entrySet())b.append(line(gift.getKey(),gift.getValue()+" unit"));
    }}
    b.append("================================\n");return b.toString();
  }
  void previewSalesReportPrintShare(){String start=saleReportStart(),end=saleReportEnd(),printed=salesReportReceipt(start,end);LinearLayout sheet=col();sheet.setPadding(dp(18),dp(16),dp(18),dp(18));sheet.setBackground(shape(Color.WHITE,10));TextView t=text(printed,12,0xff26384c,false);t.setTypeface(Typeface.MONOSPACE);t.setTextIsSelectable(true);add(sheet,t,-1,-2);ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.addView(sheet);AlertDialog dlg=darkBuilder().setTitle("PREVIEW REPORT").setView(sc).setPositiveButton("PRINT",(d,w)->print(printed)).setNeutralButton("SHARE",(d,w)->shareReceiptImage(sheet,"report-jualan")).setNegativeButton("TUTUP",null).create();applyDarkReportDialog(dlg);}

  void dailyClosing(String day){
    String printed=dailyClosingReceipt(day);int sales=posPrefs().getInt("sales_"+day,0),orders=posPrefs().getInt("orders_"+day,0);int[] sold=soldBetween(day,day),cash=cashTotalsDay(day);
    ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);LinearLayout panel=col();panel.setPadding(dp(16),dp(12),dp(16),dp(14));panel.setBackgroundColor(cream);scroll.addView(panel);
    add(panel,text("CLOSING HARIAN · "+day,18,blue,true),-1,-2);gap(panel,10);LinearLayout top=row();metric(top,"JUALAN",money(sales),blue,null);metric(top,"PESANAN",""+orders,gold,null);add(panel,top,-1,-2);gap(panel,8);LinearLayout moneyRow=row();metric(moneyRow,"DUIT MASUK",money(cash[0]),blue,null);metric(moneyRow,"DUIT KELUAR",money(cash[1]),ink,null);add(panel,moneyRow,-1,-2);gap(panel,12);
    add(panel,text("ITEM TERJUAL",12,muted,true),-1,-2);gap(panel,6);boolean any=false;for(int i=0;i<names.length;i++){if(sold[i]<=0)continue;any=true;String unit=i<3?" cucuk":i==4?" hidangan":" unit";add(panel,text(names[i]+"  ·  "+sold[i]+unit,13,ink,false),-1,-2);gap(panel,4);}if(!any)add(panel,text("Tiada item terjual.",13,muted,false),-1,-2);
    AlertDialog dialog=darkBuilder().setView(scroll).setPositiveButton("PRINT",(d,w)->print(printed)).setNeutralButton("SHARE",(d,w)->shareReceiptImage(panel,"report-harian-"+day)).setNegativeButton("TUTUP",null).create();applyDarkReportDialog(dialog);
  }

  void loadQrFullResolution(ImageView view,String location)throws Exception{
    Uri uri=Uri.parse(location);BitmapFactory.Options options=new BitmapFactory.Options();options.inScaled=false;
    try(InputStream source=getContentResolver().openInputStream(uri)){Bitmap bitmap=BitmapFactory.decodeStream(source,null,options);if(bitmap==null)throw new IOException("QR tidak dapat dibuka");view.setImageBitmap(bitmap);}
    view.setAdjustViewBounds(true);view.setScaleType(ImageView.ScaleType.FIT_CENTER);view.setFilterTouchesWhenObscured(true);
  }
  /** Owner-selected shop logo. Old embedded logo stays as fallback. */
  Bitmap shopLogoBitmap(){
    String selected=posPrefs().getString("shop_logo_uri","");
    if(!selected.isEmpty()){
      Uri uri=Uri.parse(selected);
      try{
        BitmapFactory.Options bounds=new BitmapFactory.Options();
        bounds.inJustDecodeBounds=true;
        try(InputStream stream=getContentResolver().openInputStream(uri)){
          BitmapFactory.decodeStream(stream,null,bounds);
        }
        if(bounds.outWidth>0&&bounds.outHeight>0){
          BitmapFactory.Options opts=new BitmapFactory.Options();
          opts.inSampleSize=1;
          while(bounds.outWidth/opts.inSampleSize>512||
              bounds.outHeight/opts.inSampleSize>512)opts.inSampleSize*=2;
          try(InputStream stream=getContentResolver().openInputStream(uri)){
            Bitmap b=BitmapFactory.decodeStream(stream,null,opts);
            if(b!=null)return b;
          }
        }
      }catch(Exception ignored){
        // Keep working when photo is moved or external storage unavailable.
      }
    }
    return BitmapFactory.decodeResource(getResources(),R.drawable.warisan_logo);
  }
  void setStoreLogo(ImageView target){
    Bitmap bitmap=shopLogoBitmap();
    if(bitmap!=null)target.setImageBitmap(bitmap);
    else target.setImageResource(R.drawable.warisan_logo);
  }
  void confirmDefaultBrandLogo(){
    if(!branchAccounts.owner())return;
    darkBuilder().setTitle("Guna logo Satay Corner?").setMessage("Logo pilihan telefon ini akan diganti dengan logo asal aplikasi. Rekod jualan tidak berubah.").setPositiveButton("GUNA LOGO ASAL",(d,w)->{posPrefs().edit().remove("shop_logo_uri").apply();draw();}).setNegativeButton("BATAL",null).show();
  }
  void pickShopLogo(){
    if(!branchAccounts.owner()){message("Hanya Owner boleh tukar logo kedai.");return;}
    Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
    intent.addCategory(Intent.CATEGORY_OPENABLE);
    intent.setType("image/*");
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|
      Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
    try{startActivityForResult(intent,PICK_SHOP_LOGO);}
    catch(Exception e){message("Tidak dapat membuka galeri untuk logo.");}
  }
  void openQrDuitNowSettings(){
    if(!branchAccounts.owner()){message("Hanya Owner boleh ubah QR kedai.");return;}
    if(sharedPaymentQr.hasQr()){
      darkBuilder().setTitle("QR Kedai")
        .setMessage("QR kedai sudah tersedia untuk semua cawangan.")
        .setPositiveButton("PAPAR QR",(d,w)->previewTngQr())
        .setNeutralButton("TUKAR QR",(d,w)->pickTngQr())
        .setNegativeButton("TUTUP",null).show();
      return;
    }
    if(!sharedPaymentQr.loaded()){
      message("QR kedai belum dimuatkan. Semak internet dan cuba lagi.");
      return;
    }
    String previous=posPrefs().getString("tng_qr_uri","");
    if(!previous.isEmpty()){
      darkBuilder().setTitle("QR Kedai")
        .setMessage("QR lama dijumpai pada telefon ini. Guna semula atau pilih gambar baharu.")
        .setPositiveButton("GUNA QR LAMA",(d,w)->sharedPaymentQr.upload(Uri.parse(previous)))
        .setNeutralButton("PILIH GAMBAR",(d,w)->pickTngQr())
        .setNegativeButton("BATAL",null).show();
      return;
    }
    darkBuilder().setTitle("QR Kedai")
      .setMessage("Pilih gambar QR kedai. Gambar yang sama digunakan di semua cawangan.")
      .setPositiveButton("PILIH GAMBAR",(d,w)->pickTngQr())
      .setNegativeButton("BATAL",null).show();
  }
  void pickTngQr(){
    if(!branchAccounts.owner()){message("Hanya Owner boleh ubah QR kedai.");return;}
    Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
    intent.setType("image/*");intent.addCategory(Intent.CATEGORY_OPENABLE);
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|
      Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
    try{startActivityForResult(intent,PICK_TNG_QR);}
    catch(Exception e){message("Galeri tidak dapat dibuka");}
  }
  void previewTngQr(){
    if(!sharedPaymentQr.hasQr()){
      message("QR kedai belum tersedia. Minta Owner tambah gambar di Tetapan → QR Kedai.");return;
    }
    LinearLayout box=col();box.setPadding(dp(16),dp(14),dp(16),dp(12));
    box.setBackground(premiumPanel(18,false));
    add(box,text("QR KEDAI · SEMUA CAWANGAN",19,ink,true),-1,-2);gap(box,10);
    ImageView image=new ImageView(this);
    if(!sharedPaymentQr.display(image)){message("Gambar QR tidak dapat dibuka.");return;}
    add(box,image,-1,430);
    AlertDialog dialog=darkBuilder().setView(box).setPositiveButton("OK",null).create();
    dialog.setOnShowListener(v->styleDarkDialogNow(dialog));dialog.show();
  }
  void stockTile(LinearLayout row,String title,String value){LinearLayout box=col();box.setGravity(Gravity.CENTER);box.setPadding(dp(5),dp(6),dp(5),dp(6));int back="BAKI".equals(title)?0xff9fc9f5:("TERJUAL".equals(title)?0xff4caf70:0xffffd54f);box.setBackground(shape(back,9));int tileLabel=0xff5d4930;int tileValue=0xff15263a;TextView label=text(title,9,tileLabel,true);label.setGravity(Gravity.CENTER);TextView figure=text(value,17,"BAKI".equals(title)?blue:tileValue,true);figure.setGravity(Gravity.CENTER);add(box,label,-1,-2);add(box,figure,-1,-2);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(57),1);p.setMargins(dp(2),0,dp(2),0);row.addView(box,p);}
  private android.content.SharedPreferences.Editor saveStockMovement(
      android.content.SharedPreferences prefs,int id,int amount,boolean opening,String note)throws Exception{
    String day=businessDay();
    int cost=opening?0:restockCost(id,amount);
    JSONObject record=new JSONObject();
    record.put("time",timestamp());record.put("businessDay",day);
    record.put("item",id);record.put("qty",amount);
    record.put("type",opening?"opening":"restock");record.put("cost",cost);record.put("note",note);
    JSONArray stocks=entries("stock_entries");stocks.put(record);
    android.content.SharedPreferences.Editor edit=prefs.edit().putString("stock_entries",stocks.toString());
    if(cost>0){
      JSONObject expense=new JSONObject();
      expense.put("time",timestamp());expense.put("businessDay",day);expense.put("month",day.substring(0,7));
      expense.put("amount",-cost);expense.put("category","Tambah stok · "+names[id]);
      expense.put("note",note+" · "+amount+" unit");
      JSONArray cash=entries("cash_entries");cash.put(expense);
      edit.putString("cash_entries",cash.toString());
    }
    return edit;
  }
  void applyLiveStockRestock(int id,int amount){
    if(!branchAccounts.owner()||amount<=0||id<0||id>=names.length)return;
    try{
      if(!saveStockMovement(posPrefs(),id,amount,false,"Restock Live").commit())throw new Exception();
      cachedStock=null;draw();message(amount+" "+names[id]+" dimasukkan ke stok Live.");
    }catch(Exception error){
      message("Stok Cloud sudah ditambah, tetapi rekod telefon gagal. Jangan tambah stok sekali lagi.");
    }
  }
  void stockEntryItem(int id){stockEntryItem(id,false);}
  void stockEntryItem(int id,boolean opening){
    if(!branchAccounts.owner()){message("Restock dan stok awal hanya untuk pemilik.");return;}
    if(live!=null&&live.enabled()){
      if(opening){message("Stok awal telah dipindahkan ke Live. Guna + Tambah stok.");return;}
      live.restockDialog(id);return;
    }
    if(unlimited(id)){message("Kuah kacang diurus mengikut liter, tanpa had stok unit.");return;}
    if(opening&&hasOpeningStock(id)){editOpeningStock(id);return;}
    EditText input=new EditText(this);
    input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    input.setHint(ui("Bilangan unit / cucuk"));styleInput(input);
    int before=stock(id);
    String title=(opening?"Stok awal · ":"Tambah stok · ")+names[id];
    String instructions="Baki sebelum tambah: "+before;
    if(!opening&&costUnit(id)>0)instructions+="\nKos: "+money(costUnit(id))+" / "+costPack(id)+" unit.";
    darkBuilder().setTitle(title).setMessage(instructions).setView(input)
      .setPositiveButton("Simpan",(dialog,w)->{
        try{
          int value=Integer.parseInt(input.getText().toString().trim());
          if(value<0||(!opening&&value==0)||value>100000||(opening&&hasOpeningStock(id)))throw new IllegalArgumentException();
          if(!saveStockMovement(posPrefs(),id,value,opening,opening?"Stok awal":"Tambah stok").commit())throw new Exception();
          cachedStock=null;draw();message(names[id]+" · Baki sekarang: "+stock(id));
        }catch(Exception e){message("Gagal simpan. Semak bilangan stok dan cuba lagi.");}
      }).setNegativeButton("Batal",null).show();
  }
  void editOpeningStock(int id){if(!branchAccounts.owner()){message("Stok awal hanya untuk Owner.");return;}int current=stockToday(id)[0];EditText input=new EditText(this);input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);input.setText(""+Math.max(0,current));input.setHint(ui("0 dibenarkan"));styleInput(input);darkBuilder().setTitle("Edit stok awal · "+names[id]).setMessage("Stok awal semasa: "+current+"\nBoleh ubah sehingga 0. Ini pembetulan stok dan tidak dikira jualan atau duit keluar.").setView(input).setPositiveButton("Simpan",(d,w)->{try{int target=Integer.parseInt(input.getText().toString().trim());if(target<0||target>100000)throw new Exception();int delta=target-current;if(delta!=0){JSONObject e=new JSONObject();e.put("time",timestamp());e.put("businessDay",businessDay());e.put("item",id);e.put("qty",delta);e.put("type","opening_adjustment");e.put("note","Edit stok awal");JSONArray list=entries("stock_entries");list.put(e);if(!posPrefs().edit().putString("stock_entries",list.toString()).commit())throw new Exception();}cachedStock=null;qty[id]=Math.min(qty[id],stock(id));draw();message("Stok awal dikemas kini kepada "+target);}catch(Exception e){message("Masukkan stok awal 0 hingga 100000");}}).setNegativeButton("Batal",null).show();}
  ArrayList<Integer> activeMenuIds(){ArrayList<Integer> ids=new ArrayList<>();for(int i=0;i<names.length;i++)if(!posPrefs().getBoolean("menu_hidden_"+i,false))ids.add(i);return ids;}
  String[] activeMenuLabels(ArrayList<Integer> ids){String[] labels=new String[ids.size()];for(int i=0;i<ids.size();i++)labels[i]=names[ids.get(i)];return labels;}
  void chooseMenuPrice(){ArrayList<Integer> ids=activeMenuIds();if(ids.isEmpty()){message("Tiada menu aktif");return;}darkBuilder().setTitle("Harga menu").setItems(activeMenuLabels(ids),(d,pos)->editMenuPrice(ids.get(pos))).setNegativeButton("Tutup",null).show();}
  EditText priceField(String label,String value){EditText field=new EditText(this);field.setSingleLine(true);field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);field.setHint(label);field.setText(value);styleInput(field);return field;}
  int parseCents(EditText field){return new java.math.BigDecimal(field.getText().toString().trim()).movePointRight(2).intValueExact();}
  void editMenuPrice(int id){LinearLayout form=col();form.setPadding(dp(18),dp(3),dp(18),0);
    EditText selling=priceField("Harga jualan RM",String.format(Locale.US,"%.2f",prices[id]/100.0));EditText cost=priceField("Harga mentah RM",String.format(Locale.US,"%.2f",costUnit(id)/100.0));EditText pack=new EditText(this);pack.setSingleLine(true);pack.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);pack.setHint(ui("Bilangan unit bagi harga mentah"));pack.setText(""+costPack(id));styleInput(pack);
    add(form,text("Harga jualan (RM)",13,ink,true),-1,-2);add(form,selling,-1,-2);add(form,text("Harga mentah / belian (RM)",13,ink,true),-1,-2);add(form,cost,-1,-2);add(form,text("Bilangan unit bagi harga mentah (nasi: 30)",12,muted,false),-1,-2);add(form,pack,-1,-2);
    darkBuilder().setTitle("Edit harga · "+names[id]).setView(form).setPositiveButton("Simpan",(d,w)->{try{int sell=parseCents(selling),buy=parseCents(cost),units=Integer.parseInt(pack.getText().toString().trim());if(sell<=0||sell>10000000||buy<0||buy>1000000||units<=0||units>100000)throw new Exception();if(!posPrefs().edit().putInt("price_"+id,sell).putInt("cost_"+id,buy).putInt("cost_pack_"+id,units).commit())throw new Exception();prices[id]=sell;draw();publishMenuIfLive();message("Harga disimpan. Restock berikutnya akan guna harga mentah baru.");}catch(Exception e){message("Semak harga RM dan bilangan unit.");}}).setNegativeButton("Batal",null).show();}
  void editEmail(){EditText input=new EditText(this);input.setSingleLine(true);input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);input.setText(posPrefs().getString("receipt_email",""));input.setHint(ui("nama@gmail.com"));styleInput(input);
    darkBuilder().setTitle("Alamat e-mel pada resit").setView(input).setPositiveButton("Simpan",(d,w)->{String value=input.getText().toString().trim();if(!value.isEmpty()&&!android.util.Patterns.EMAIL_ADDRESS.matcher(value).matches()){message("Alamat e-mel tidak sah");return;}posPrefs().edit().putString("receipt_email",value).apply();message("E-mel disimpan");}).setNegativeButton("Batal",null).show();}
  static int parseMenuCents(String raw){return MenuRules.parseMenuCents(raw);}
  static String menuNameError(String title,String[] names,boolean[] hidden,int slots){return MenuRules.menuNameError(title,names,hidden,slots);}
  boolean[] hiddenMenuFlags(){boolean[] hidden=new boolean[names.length];for(int i=0;i<names.length;i++)hidden[i]=posPrefs().getBoolean("menu_hidden_"+i,false);return hidden;}
  // Owner menu changes are published to the Live branch so worker phones use
  // the same names, prices and stock slots.
  void publishMenuIfLive(){if(live!=null&&branchAccounts!=null&&branchAccounts.owner()&&live.enabled()&&live.usable())live.publishMenu();}
  void addMenu(){
    if(!branchAccounts.owner())return;
    final boolean en=english();
    final android.content.SharedPreferences prefs=posPrefs();
    LinearLayout form=col();
    form.setPadding(dp(18),dp(5),dp(18),0);
    EditText name=new EditText(this),price=priceField(en?"Selling price (RM)":"Harga jualan (RM)","");
    EditText opening=new EditText(this);
    name.setSingleLine(true);name.setHint(en?"Menu name":"Nama menu");styleInput(name);
    opening.setSingleLine(true);opening.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    opening.setHint(en?"Opening stock":"Stok awal");opening.setText("0");styleInput(opening);
    add(form,text(en?"Menu name":"Nama menu",13,ink,true),-1,-2);add(form,name,-1,-2);
    add(form,text(en?"Selling price (RM)":"Harga jualan (RM)",13,ink,true),-1,-2);add(form,price,-1,-2);
    add(form,text(en?"Opening stock":"Stok awal",13,ink,true),-1,-2);add(form,opening,-1,-2);
    AlertDialog dialog=darkBuilder().setTitle(en?"Add menu item":"+ Tambah menu").setView(form)
      .setPositiveButton("Simpan",null).setNegativeButton("Batal",null).create();
    dialog.setOnShowListener(v->{
      styleDarkDialogNow(dialog);
      dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x->{
        if(!branchAccounts.owner()||prefs!=posPrefs()){dialog.dismiss();return;}
        String title=name.getText().toString().trim().replaceAll("\\s+"," ");
        String error=menuNameError(title,names,hiddenMenuFlags(),names.length);
        if(error!=null){message(error);return;}
        int cents;
        try{cents=parseMenuCents(price.getText().toString());}
        catch(Exception e){message(en?"Enter a selling price, for example 7.00.":"Harga tidak sah. Contoh: 7.00");return;}
        if(cents<=0||cents>10000000){message("Harga mesti antara RM 0.01 dan RM 100000.00");return;}
        int initial;
        try{
          initial=Integer.parseInt(opening.getText().toString().trim());
          if(initial<0||initial>100000)throw new NumberFormatException();
        }catch(NumberFormatException e){message(en?"Enter opening stock between 0 and 100,000.":"Masukkan stok awal 0 hingga 100,000.");return;}
        try{
          int id=names.length;
          JSONArray list=entries("custom_menu");
          String previous=list.toString();
          JSONObject item=new JSONObject();item.put("name",title);item.put("price",cents);list.put(item);
          String custom=list.toString();
          final String openingDay=businessDay();
          final String openingTime=timestamp();
          if(live!=null&&live.enabled()){
            dialog.setCancelable(false);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
            live.createMenuWithOpeningStock(id,title,cents,initial,previous,custom,()->{
              dialog.dismiss();
              if(saveNewMenu(prefs,custom,id,cents,initial,openingDay,openingTime)){
                if(prefs==posPrefs()&&branchAccounts.owner()){cachedStock=null;loadMenu();draw();}
                message("Menu Live disimpan · stok awal "+initial+".");
              }else message("Menu dan stok sudah disimpan di Cloud, tetapi salinan telefon gagal. Jangan tambah menu ini sekali lagi.");
            },()->{
              dialog.setCancelable(true);
              dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
              dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
            });
          }else{
            if(live!=null&&branchAccounts.active()&&!live.inventoryChecked()){
              message("Sambung internet dahulu untuk sahkan status Live cawangan.");return;
            }
            if(!saveNewMenu(prefs,custom,id,cents,initial,openingDay,openingTime))throw new Exception();
            dialog.dismiss();cachedStock=null;loadMenu();draw();
            message("Menu disimpan · stok awal "+initial+".");
          }
        }catch(Exception e){message("Menu tidak dapat disimpan. Cuba lagi.");}
      });
    });
    dialog.show();
  }
  private boolean saveNewMenu(android.content.SharedPreferences prefs,String custom,int id,
      int cents,int initial,String openingDay,String openingTime){
    try{
      JSONArray records=new JSONArray(prefs.getString("stock_entries","[]"));
      JSONObject row=new JSONObject();row.put("item",id);row.put("qty",initial);
      row.put("type","opening");row.put("cost",0);row.put("businessDay",openingDay);
      row.put("time",openingTime);row.put("note","Stok awal menu");
      records.put(row);
      return prefs.edit().putString("custom_menu",custom).putInt("price_"+id,cents)
        .remove("menu_hidden_"+id).putString("stock_entries",records.toString()).commit();
    }catch(Exception e){return false;}
  }
  void deleteMenu(){
    ArrayList<Integer> ids=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();
    for(int i=0;i<names.length;i++)if(!posPrefs().getBoolean("menu_hidden_"+i,false)){ids.add(i);labels.add(names[i]);}
    if(ids.isEmpty()){message("Tiada menu untuk dipadam");return;}
    darkBuilder().setTitle("Padam menu").setItems(labels.toArray(new String[0]),(d,which)->{
      int id=ids.get(which);darkBuilder().setTitle("Padam "+names[id]+"?")
      .setMessage("Menu ini akan dibuang daripada paparan jualan dan stok. Rekod jualan lama dikekalkan supaya laporan tidak rosak.")
      .setPositiveButton("PADAM",(x,w)->{posPrefs().edit().putBoolean("menu_hidden_"+id,true).remove("menu_image_"+id).remove("distribution_price_"+id).commit();qty[id]=0;cachedStock=null;draw();publishMenuIfLive();message("Menu dipadam dan tetapan aktifnya dibersihkan. Rekod jualan lama kekal.");})
      .setNegativeButton("Batal",null).show();
    }).setNegativeButton("Batal",null).show();
  }
  void pickMenuImage(){ArrayList<Integer> ids=activeMenuIds();if(ids.isEmpty()){message("Tiada menu aktif");return;}darkBuilder().setTitle("Gambar untuk menu").setItems(activeMenuLabels(ids),(d,pos)->{int id=ids.get(pos);imageItem=id;Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.setType("image/*");intent.addCategory(Intent.CATEGORY_OPENABLE);try{startActivityForResult(intent,PICK_IMAGE);}catch(Exception e){message("Galeri tidak dapat dibuka");}}).show();}
  void today(){today.setText(money(posPrefs().getInt("sales_"+date(),0)));}
  void history(){darkBuilder().setTitle("Rekod & operasi").setItems(new String[]{"Jualan hari ini","Graf & jualan bulanan","Buka jualan / tambah stok","Baki stok","Duit masuk / keluar","Eksport rekod Excel / PDF","No. telefon resit","Tetapan & reset data"},(d,which)->{
    if(which==0)darkBuilder().setTitle("Rekod hari ini · "+date()).setMessage("Jualan: "+money(posPrefs().getInt("sales_"+date(),0))+"\nPesanan selesai: "+posPrefs().getInt("orders_"+date(),0)).setPositiveButton("Tutup",null).show();
    else if(which==1)monthly();else if(which==2)stockEntry();else if(which==3)stockBalance();else if(which==4)cashBook();else if(which==5)exportMenu();else if(which==6)editPhone();else settings();
  }).show();}
  void monthly(){Calendar now=Calendar.getInstance();String[] labels=new String[12],keys=new String[12];int[] totals=new int[12];int yearTotal=0;
    for(int i=0;i<12;i++){Calendar c=(Calendar)now.clone();c.add(Calendar.MONTH,i-11);keys[i]=new SimpleDateFormat("yyyy-MM",Locale.US).format(c.getTime());totals[i]=monthTotal(keys[i]);yearTotal+=totals[i];labels[i]=new SimpleDateFormat("MMM yy",new Locale("ms","MY")).format(c.getTime());}
    ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);LinearLayout panel=col();panel.setPadding(dp(16),dp(10),dp(16),dp(12));scroll.addView(panel);
    add(panel,text("JUMLAH 12 BULAN",12,muted,true),-1,-2);add(panel,text(money(yearTotal),28,blue,true),-1,-2);gap(panel,12);
    add(panel,new SalesChart(totals,labels),-1,210);gap(panel,10);
    for(int i=11;i>=0;i--){final String month=keys[i];LinearLayout row=row();row.setPadding(dp(10),dp(8),dp(10),dp(8));row.setBackground(shape(i%2==0?0xfff7f7f2:Color.WHITE,9));TextView name=text(labels[i],14,ink,true);row.addView(name,new LinearLayout.LayoutParams(0,dp(37),1));add(row,text(money(totals[i])+"  ›",14,blue,true),-2,-2);add(panel,row,-1,-2);row.setOnClickListener(v->{selectedMonth=month;draw();monthDetail(month);});}
    darkBuilder().setTitle("Rekod jualan bulanan").setView(scroll).setPositiveButton("Tutup",null).setNeutralButton("Eksport",(d,w)->exportMenu()).show();}
  String monthLabel(String key){try{Date parsed=new SimpleDateFormat("yyyy-MM",Locale.US).parse(key);return new SimpleDateFormat("MMMM yyyy",english()?Locale.ENGLISH:new Locale("ms","MY")).format(parsed);}catch(Exception e){return key;}}
  Calendar calendarDay(String value){Calendar c=Calendar.getInstance();try{SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd",Locale.US);f.setLenient(false);c.setTime(f.parse(value));}catch(Exception ignored){}return c;}
  interface DaySelected{void accept(String value);}
  void pickDay(String title,String initial,DaySelected chosen){Calendar c=calendarDay(initial);DatePickerDialog picker=new DatePickerDialog(this,(view,year,month,day)->chosen.accept(String.format(Locale.US,"%04d-%02d-%02d",year,month+1,day)),c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH));picker.setTitle(ui(title));picker.getDatePicker().setMaxDate(System.currentTimeMillis());picker.show();}
  void chooseSalesDay(){pickDay("Pilih tarikh jualan",selectedDay,value->{selectedDay=value;selectedMonth=value.substring(0,7);draw();});}
  String firstSaleDay(){String first=date();for(String key:posPrefs().getAll().keySet())if(key.matches("sales_\\d{4}-\\d{2}-\\d{2}")){String day=key.substring(6);if(day.compareTo(first)<0)first=day;}return first;}
  void chooseRangeStart(){pickDay("Dari tarikh (hingga hari ini)",rangeStart.equals(date())?firstSaleDay():rangeStart,value->{rangeStart=value;rangeSales(value);});}
  int[] soldBetween(String start,String end){int[] sold=new int[names.length];JSONArray records=entries("stock_sales");for(int i=0;i<records.length();i++){JSONObject record=records.optJSONObject(i);if(record==null)continue;String day=entryDay(record);if(day.compareTo(start)<0||day.compareTo(end)>0)continue;JSONArray q=record.optJSONArray("qty");if(q!=null)for(int n=0;n<sold.length;n++)sold[n]+=q.optInt(n);}return sold;}
  void rangeSales(String start){String end=date();Calendar cursor=calendarDay(start),last=calendarDay(end);if(cursor.after(last)){message("Tarikh mula tidak boleh selepas hari ini");return;}
    int sales=0,orders=0;ArrayList<String> days=new ArrayList<>();StringBuilder detail=new StringBuilder();SimpleDateFormat format=new SimpleDateFormat("yyyy-MM-dd",Locale.US);
    while(!cursor.after(last)){String day=format.format(cursor.getTime());int amount=posPrefs().getInt("sales_"+day,0),count=posPrefs().getInt("orders_"+day,0);sales+=amount;orders+=count;if(amount!=0||count!=0){days.add(day);detail.append(day).append("  ·  ").append(money(amount)).append("  (").append(count).append(" pesanan)\n");}cursor.add(Calendar.DAY_OF_MONTH,1);}
    int[] sold=soldBetween(start,end);ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);LinearLayout panel=col();panel.setPadding(dp(18),dp(12),dp(18),dp(14));panel.setBackgroundColor(cream);scroll.addView(panel);
    add(panel,text("DARI "+start+" HINGGA "+end,12,muted,true),-1,-2);gap(panel,9);
    LinearLayout metrics=row();metric(metrics,"TOTAL JUALAN",money(sales),blue,null);metric(metrics,"TOTAL PESANAN",""+orders,gold,null);add(panel,metrics,-1,-2);gap(panel,15);
    add(panel,text("JUMLAH ITEM TERJUAL",13,ink,true),-1,-2);gap(panel,8);
    for(int i=0;i<names.length;i++){TextView item=text(names[i]+"  ·  "+sold[i]+(i<3?" cucuk":i==4?" hidangan":" unit"),13,ink,false);item.setPadding(dp(10),dp(10),dp(10),dp(10));item.setBackground(premiumPanel(9,false));add(panel,item,-1,-2);gap(panel,5);}
    gap(panel,11);add(panel,text("REKOD HARIAN",13,ink,true),-1,-2);gap(panel,8);add(panel,text(detail.length()==0?"Belum ada jualan untuk tempoh ini.":detail.toString(),12,ink,false),-1,-2);
    AlertDialog reportDialog=darkBuilder().setTitle("Pecahan jualan · total").setView(scroll).setPositiveButton("Tutup",null).setNeutralButton("Tukar tarikh",(d,w)->chooseRangeStart()).create();applyDarkReportDialog(reportDialog);}
  String salesDailyPrintText(String month){
    StringBuilder b=new StringBuilder();int totalSales=0,totalOrders=0;int days=daysInMonth(month);
    b.append(centerReceipt(posPrefs().getString("shop_name","SATAY CORNER"))).append(centerReceipt("CATATAN JUALAN HARIAN"));
    b.append("--------------------------------\n").append(line("Bulan",monthLabel(month))).append("--------------------------------\n");
    for(int d=1;d<=days;d++){String day=month+String.format(Locale.US,"-%02d",d);int sale=posPrefs().getInt("sales_"+day,0),orders=posPrefs().getInt("orders_"+day,0);if(sale==0&&orders==0)continue;totalSales+=sale;totalOrders+=orders;b.append(String.format(Locale.US,"%02d/%02d  %3d order  %s\n",d,Integer.parseInt(month.substring(5,7)),orders,money(sale)));}
    b.append("--------------------------------\n").append(line("TOTAL ORDER",String.valueOf(totalOrders))).append(line("TOTAL SALE",money(totalSales))).append("================================\n").append(centerReceipt("SATAY CORNER")).append("\n");return b.toString();
  }
  void salesDailyReport(String month){
    int days=daysInMonth(month),totalSales=0,totalOrders=0;int[] daily=new int[days];String[] labels=new String[days];
    ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);LinearLayout panel=col();panel.setPadding(dp(16),dp(12),dp(16),dp(16));panel.setBackgroundColor(cream);scroll.addView(panel);
    for(int d=0;d<days;d++){String day=month+String.format(Locale.US,"-%02d",d+1);daily[d]=posPrefs().getInt("sales_"+day,0);int orders=posPrefs().getInt("orders_"+day,0);totalSales+=daily[d];totalOrders+=orders;labels[d]=(d==0||(d+1)%5==0||d==days-1)?String.valueOf(d+1):"";}
    add(panel,text("CATATAN JUALAN · "+monthLabel(month),13,gold,true),-1,-2);gap(panel,8);LinearLayout summary=row();metric(summary,"TOTAL SALE",money(totalSales),blue,null);metric(summary,"TOTAL ORDER",String.valueOf(totalOrders),gold,null);add(panel,summary,-1,-2);gap(panel,12);
    LinearLayout chart=col();chart.setPadding(dp(10),dp(10),dp(10),dp(8));chart.setBackground(premiumPanel(12,false));add(chart,text("GRAF SALE HARIAN",11,muted,true),-1,-2);add(chart,new SalesChart(daily,labels),-1,175);add(panel,chart,-1,-2);gap(panel,12);
    add(panel,text("CATATAN HARIAN",12,muted,true),-1,-2);gap(panel,7);boolean any=false;
    for(int d=0;d<days;d++){String day=month+String.format(Locale.US,"-%02d",d+1);int orders=posPrefs().getInt("orders_"+day,0);if(daily[d]==0&&orders==0)continue;any=true;LinearLayout card=col();card.setPadding(dp(12),dp(9),dp(12),dp(9));card.setBackground(premiumPanel(10,false));add(card,text(day,12,ink,true),-1,-2);add(card,text("Sale "+money(daily[d])+"   •   "+orders+" order",12,gold,true),-1,-2);add(panel,card,-1,-2);gap(panel,6);}
    if(!any)add(panel,text("Belum ada jualan untuk bulan ini.",12,muted,false),-1,-2);
    AlertDialog dlg=darkBuilder().setTitle("Catatan jualan harian").setView(scroll).setPositiveButton("PRINT",(d,w)->WarisanPrinting.monthA4(this,month)).setNeutralButton("Tukar bulan",(d,w)->chooseMonth()).setNegativeButton("Tutup",null).create();applyDarkReportDialog(dlg);
  }
  int daysInMonth(String key){try{Calendar c=Calendar.getInstance();c.setTime(new SimpleDateFormat("yyyy-MM-dd",Locale.US).parse(key+"-01"));return c.getActualMaximum(Calendar.DAY_OF_MONTH);}catch(Exception e){return 31;}}
  void chooseMonth(){Calendar now=Calendar.getInstance();String[] labels=new String[12],keys=new String[12];
    for(int i=0;i<12;i++){Calendar c=(Calendar)now.clone();c.add(Calendar.MONTH,-i);keys[i]=new SimpleDateFormat("yyyy-MM",Locale.US).format(c.getTime());labels[i]=monthLabel(keys[i]);}
    darkBuilder().setTitle("Pilih bulan jualan").setItems(labels,(d,i)->{selectedMonth=keys[i];draw();}).setNegativeButton("Batal",null).show();}
  int[] monthSold(String month){int[] sold=new int[names.length];JSONArray entries=entries("stock_sales");for(int i=0;i<entries.length();i++){JSONObject item=entries.optJSONObject(i);if(item==null)continue;String time=item.optString("time","");if(time.length()<10||!(time.substring(6,10)+"-"+time.substring(3,5)).equals(month))continue;JSONArray q=item.optJSONArray("qty");if(q!=null)for(int n=0;n<sold.length;n++)sold[n]+=q.optInt(n);}return sold;}
  class SalesChart extends View {
    final int[] values;final String[] labels;final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    SalesChart(int[] v,String[] l){super(MainActivity.this);values=v;labels=l;}
    @Override protected void onDraw(Canvas canvas){
      super.onDraw(canvas);
      float w=getWidth(),h=getHeight(),left=dp(36),right=w-dp(9),top=dp(17),bottom=h-dp(35);
      if(right<=left||bottom<=top)return;
      int max=1;for(int value:values)max=Math.max(max,Math.max(0,value));
      float step=(right-left)/Math.max(1,values.length);
      int grid=themeLight?0xffD7E2EE:surfaceAlt;
      paint.setTypeface(Typeface.DEFAULT);paint.setTextSize(dp(9));
      for(int line=0;line<=4;line++){
        float y=bottom-(bottom-top)*line/4f;
        paint.setColor(grid);paint.setStrokeWidth(Math.max(1f,getResources().getDisplayMetrics().density*.8f));
        canvas.drawLine(left,y,right,y,paint);
        paint.setColor(muted);paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(String.valueOf((long)max*line/4),left-dp(5),y+dp(3),paint);
      }
      for(int i=0;i<values.length;i++){
        float x=left+step*(i+.5f);
        float height=(bottom-top)*Math.max(0,values[i])/(float)max;
        float halfWidth=Math.min(dp(13),step*.34f);
        if(height>0){
          paint.setColor(i==values.length-1?gold:blue);
          canvas.drawRoundRect(x-halfWidth,bottom-Math.max(dp(2),height),
            x+halfWidth,bottom,dp(4),dp(4),paint);
        }
        if(i>=labels.length||labels[i].isEmpty())continue;
        String label=labels[i];int split=label.indexOf('|');
        paint.setColor(muted);paint.setTextSize(dp(values.length>12?8:9));
        paint.setTextAlign(Paint.Align.CENTER);
        if(split>=0){
          canvas.drawText(label.substring(0,split),x,h-dp(19),paint);
          paint.setTextSize(dp(8));
          canvas.drawText(label.substring(split+1),x,h-dp(7),paint);
        }else canvas.drawText(label.substring(0,Math.min(5,label.length())),x,h-dp(13),paint);
      }
      if(values.length==0){
        paint.setColor(muted);paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(dp(12));
        canvas.drawText(ui("Belum ada rekod jualan."),(left+right)/2,(top+bottom)/2,paint);
      }
    }
  }
  int monthTotal(String month){int total=0;for(int day=1;day<=31;day++)total+=posPrefs().getInt("sales_"+month+String.format(Locale.US,"-%02d",day),0);return total;}
  void monthDetail(String month){StringBuilder detail=new StringBuilder();int orders=0;for(int day=1;day<=31;day++){String key=month+String.format(Locale.US,"-%02d",day);int amount=posPrefs().getInt("sales_"+key,0);orders+=posPrefs().getInt("orders_"+key,0);if(amount!=0)detail.append(key).append("  ·  ").append(money(amount)).append("\n");}
    darkBuilder().setTitle(month).setMessage("Jumlah: "+money(monthTotal(month))+"\nPesanan: "+orders+"\n\n"+(detail.length()==0?"Tiada jualan direkod.":detail.toString())).setPositiveButton("Tutup",null).show();}
  JSONArray entries(String key){try{return new JSONArray(posPrefs().getString(key,"[]"));}catch(JSONException e){return new JSONArray();}}
  void appendEntry(String key,JSONObject entry){JSONArray list=entries(key);list.put(entry);posPrefs().edit().putString(key,list.toString()).apply();}
  String timestamp(){return new SimpleDateFormat("dd/MM/yyyy HH:mm",Locale.US).format(new Date());}
  void stockEntry(){String[] options=new String[names.length+1];options[0]="Lihat baki stok";System.arraycopy(names,0,options,1,names.length);
    darkBuilder().setTitle("Stok · pilih menu").setItems(options,(d,selection)->{if(selection==0){stockBalance();return;}int id=selection-1;
      stockEntryItem(id);
    }).setNegativeButton("Tutup",null).show();}
  int[] soldQty(){int[] sold=new int[names.length];JSONArray list=entries("stock_sales");for(int i=0;i<list.length();i++){JSONObject record=list.optJSONObject(i);if(record==null)continue;JSONArray q=record.optJSONArray("qty");if(q!=null)for(int j=0;j<sold.length;j++)sold[j]+=q.optInt(j); }return sold;}
  void styleInput(EditText field){
    if(field==null)return;
    field.setTextColor(WarisanTheme.readableText(ink,surface,ink));
    field.setHintTextColor(WarisanTheme.readableText(muted,surface,ink));
    field.setTextSize(17);
    field.setMinHeight(dp(56));
    field.setPadding(dp(13),dp(10),dp(13),dp(15));
    field.setBackgroundTintList(null);
    field.setBackground(raisedColor(surfaceAlt,13,gold));
  }
  private void styleDialogButton(Button button,boolean emphasis){
    if(button==null)return;
    button.setAllCaps(false);
    button.setTextSize(14);
    button.setTypeface(null,Typeface.BOLD);
    button.setGravity(Gravity.CENTER);
    button.setMinHeight(dp(58));
    button.setMinimumHeight(dp(58));
    button.setPadding(dp(12),dp(9),dp(12),dp(15));
    button.setBackgroundTintList(null);
    button.setStateListAnimator(null);
    int[] disabled={-android.R.attr.state_enabled};
    android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
    bg.addState(disabled,raisedColor(surface,14,surfaceAlt));
    bg.addState(new int[0],premiumPanel(14,emphasis));
    button.setBackground(bg);
    int color=WarisanTheme.readableText(emphasis?gold:ink,surface,ink);
    button.setTextColor(new android.content.res.ColorStateList(
      new int[][]{disabled,new int[0]},new int[]{
        WarisanTheme.readableText(muted,surface,ink),color}));
    raiseSurface(button,4);
    surfacePressFeedback(button,14);
  }
  void styleDarkDialogNow(AlertDialog dialog){
    if(dialog==null)return;
    Window window=dialog.getWindow();
    if(window!=null){
      // Keep rounded edges and the thick lower bevel outside the content.
      window.setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(
        premiumPanel(24,true),dp(5),dp(4),dp(5),dp(12)));
      window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
      WindowManager.LayoutParams lp=window.getAttributes();lp.dimAmount=.60f;window.setAttributes(lp);
    }
    int titleId=getResources().getIdentifier("alertTitle","id","android");
    TextView title=dialog.findViewById(titleId);
    if(title!=null){title.setTextColor(ink);title.setTextSize(22);title.setTypeface(null,Typeface.BOLD);}
    TextView message=dialog.findViewById(android.R.id.message);
    if(message!=null){message.setTextColor(WarisanTheme.readableText(muted,surface,ink));message.setTextSize(15);message.setLineSpacing(0,1.12f);}
    ListView list=dialog.getListView();
    if(list!=null){list.setBackgroundColor(Color.TRANSPARENT);list.setDividerHeight(dp(2));}
    styleDialogButton(dialog.getButton(AlertDialog.BUTTON_POSITIVE),true);
    styleDialogButton(dialog.getButton(AlertDialog.BUTTON_NEGATIVE),false);
    styleDialogButton(dialog.getButton(AlertDialog.BUTTON_NEUTRAL),false);
  }
  AlertDialog.Builder darkBuilder(){
    return new AlertDialog.Builder(this,themeLight?
      AlertDialog.THEME_DEVICE_DEFAULT_LIGHT:AlertDialog.THEME_DEVICE_DEFAULT_DARK){
      @Override public AlertDialog.Builder setTitle(CharSequence x){return super.setTitle(ui(x==null?"":x.toString()));}
      @Override public AlertDialog.Builder setMessage(CharSequence x){return super.setMessage(ui(x==null?"":x.toString()));}
      @Override public AlertDialog.Builder setItems(CharSequence[] x,android.content.DialogInterface.OnClickListener l){return super.setItems(uiChars(x),l);}
      @Override public AlertDialog.Builder setSingleChoiceItems(CharSequence[] x,int checked,
        android.content.DialogInterface.OnClickListener l){
        return super.setSingleChoiceItems(uiChars(x),checked,l);
      }
      @Override public AlertDialog.Builder setMultiChoiceItems(CharSequence[] x,boolean[] checked,
        android.content.DialogInterface.OnMultiChoiceClickListener l){
        return super.setMultiChoiceItems(uiChars(x),checked,l);
      }
      @Override public AlertDialog.Builder setPositiveButton(CharSequence x,android.content.DialogInterface.OnClickListener l){return super.setPositiveButton(ui(x==null?"":x.toString()),l);}
      @Override public AlertDialog.Builder setNegativeButton(CharSequence x,android.content.DialogInterface.OnClickListener l){return super.setNegativeButton(ui(x==null?"":x.toString()),l);}
      @Override public AlertDialog.Builder setNeutralButton(CharSequence x,android.content.DialogInterface.OnClickListener l){return super.setNeutralButton(ui(x==null?"":x.toString()),l);}
      @Override public AlertDialog show(){AlertDialog d=super.show();styleDarkDialogNow(d);return d;}
    };
  }
  void applyDarkReportDialog(AlertDialog dialog){
    dialog.setOnShowListener(v->styleDarkDialogNow(dialog));
    dialog.show();
  }
  void stockBalance(){String day=selectedStockDay;ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);LinearLayout panel=col();panel.setPadding(dp(16),dp(16),dp(16),dp(16));panel.setBackgroundColor(cream);scroll.addView(panel);
    LinearLayout hero=col();hero.setPadding(dp(16),dp(14),dp(16),dp(14));hero.setBackground(raisedColor(0xff102f4d,16,surfaceAlt));add(hero,text("BAKI STOK",22,ink,true),-1,-2);gap(hero,3);add(hero,text(day,13,gold,true),-1,-2);add(hero,text("Awal + restock − terjual − rosak = baki",11,muted,false),-1,-2);add(panel,hero,-1,-2);gap(panel,12);
    int[] soldDay=soldBetween(day,day);for(int i=0;i<names.length;i++){if(posPrefs().getBoolean("menu_hidden_"+i,false))continue;LinearLayout c=col();c.setPadding(dp(14),dp(13),dp(14),dp(13));c.setBackground(premiumPanel(15,false));LinearLayout title=row();title.addView(text(names[i],16,ink,true),new LinearLayout.LayoutParams(0,-2,1));
      if(unlimited(i)){add(title,chip(soldDay[i]+" TERJUAL",0xff203f61,blue),-2,-2);add(c,title,-1,-2);gap(c,4);add(c,text("Stok tanpa had unit",11,muted,false),-1,-2);}
      else{int[] st=stockForDay(i,day);int badgeBg=st[3]>0?0xff173f62:0xff4b2930;int badgeText=st[3]>0?blue:0xffff6b6b;add(title,chip("BAKI  "+st[3],badgeBg,badgeText),-2,-2);add(c,title,-1,-2);gap(c,10);
        LinearLayout stats=row();String[] lab={"AWAL","RESTOCK","TERJUAL","ROSAK"};int[] val={st[0],st[1],st[2],st[4]};for(int n=0;n<4;n++){LinearLayout box=col();box.setPadding(dp(5),dp(8),dp(5),dp(8));box.setBackground(raisedColor(0xff20384f,10,surfaceAlt));TextView l=text(lab[n],8,muted,true);l.setGravity(Gravity.CENTER);add(box,l,-1,-2);TextView vv=text(""+val[n],16,n==3&&val[n]>0?0xffff6b6b:ink,true);vv.setGravity(Gravity.CENTER);add(box,vv,-1,-2);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(2),0,dp(2),0);stats.addView(box,lp);}add(c,stats,-1,-2);}
      add(panel,c,-1,-2);gap(panel,9);}
    AlertDialog dialog=darkBuilder().setView(scroll).setPositiveButton("TUTUP",null).setNeutralButton(date().equals(day)?"TAMBAH STOK":"PILIH TARIKH",(d,w)->{if(date().equals(day))stockEntry();else chooseStockDay();}).create();applyDarkReportDialog(dialog);}
  void cashBook(){darkBuilder().setTitle("Duit masuk / keluar").setItems(new String[]{"Lihat rekod bulan ini","Catat duit masuk","Catat duit keluar"},(d,index)->{if(index==0)cashHistory();else cashEntry(index==1);}).show();}
  void cashEntry(boolean incoming){
    LinearLayout form=col();form.setPadding(dp(18),dp(12),dp(18),dp(8));form.setBackground(premiumPanel(16,false));
    add(form,text(incoming?"DUIT MASUK":"DUIT KELUAR",11,incoming?blue:0xffff6b6b,true),-1,-2);gap(form,4);
    add(form,text(incoming?"Rekod duit tambahan yang masuk.":"Pilih kategori supaya untung kedai dan duit peribadi tidak bercampur.",12,muted,false),-1,-2);gap(form,14);
    add(form,text("JUMLAH (RM)",11,muted,true),-1,-2);
    EditText amount=new EditText(this);amount.setSingleLine(true);amount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);amount.setHint(ui("Contoh: 10.50"));styleInput(amount);add(form,amount,-1,52);gap(form,10);
    String[] categories=incoming?new String[]{"Modal tambahan","Lain-lain"}:new String[]{"Sewa","Minyak kereta","Barang plastik","Sate mentah","Arang","Bahan lain","Rokok · Peribadi","Makan / Minum · Peribadi","Pengeluaran Peribadi","Lain-lain"};
    add(form,text("KATEGORI",11,muted,true),-1,-2);
    Spinner category=new Spinner(this);ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,categories){
      @Override public View getView(int position,View convertView,android.view.ViewGroup parent){TextView t=(TextView)super.getView(position,convertView,parent);t.setTextColor(ink);t.setTextSize(15);t.setPadding(dp(12),0,dp(12),0);t.setBackground(raisedColor(0xff203f61,10,surfaceAlt));return t;}
      @Override public View getDropDownView(int position,View convertView,android.view.ViewGroup parent){TextView t=(TextView)super.getDropDownView(position,convertView,parent);t.setTextColor(ink);t.setTextSize(15);t.setPadding(dp(16),dp(13),dp(16),dp(13));t.setBackgroundColor(surface);return t;}
    };category.setAdapter(adapter);category.setPopupBackgroundDrawable(shape(surface,12));add(form,category,-1,50);gap(form,10);
    add(form,text("CATATAN",11,muted,true),-1,-2);EditText note=new EditText(this);note.setSingleLine(true);note.setHint(ui("Catatan tambahan (jika ada)"));styleInput(note);add(form,note,-1,50);
    if(!incoming){gap(form,10);TextView info=text("Nota: hanya kategori bertanda Peribadi masuk PENGELUARAN PERIBADI. Lain-lain kekal kos operasi bisnes.",11,gold,true);info.setPadding(dp(10),dp(8),dp(10),dp(8));info.setBackground(raisedColor(0xff293a4d,9,surfaceAlt));add(form,info,-1,-2);}
    AlertDialog dialog=darkBuilder().setTitle(incoming?"Catat duit masuk":"Catat duit keluar").setView(form).setPositiveButton("SIMPAN",null).setNegativeButton("BATAL",null).create();
    dialog.setOnShowListener(v->{styleDarkDialogNow(dialog);Button save=dialog.getButton(AlertDialog.BUTTON_POSITIVE);save.setOnClickListener(x->{try{java.math.BigDecimal rm=new java.math.BigDecimal(amount.getText().toString().trim());int cents=rm.movePointRight(2).intValueExact();if(cents<=0)throw new Exception();JSONObject entry=new JSONObject();entry.put("time",timestamp());entry.put("businessDay",businessDay());entry.put("month",businessDay().substring(0,7));entry.put("amount",incoming?cents:-cents);String chosen=categories[category.getSelectedItemPosition()];entry.put("category",chosen);entry.put("personal",!incoming&&chosen.contains("Peribadi"));entry.put("note",note.getText().toString().trim());appendEntry("cash_entries",entry);dialog.dismiss();draw();message("Catatan disimpan");}catch(Exception e){message("Masukkan jumlah RM yang sah");}});});dialog.show();}
  void cashHistory(){String month=selectedMonth,day=selectedCashDay;JSONArray list=entries("cash_entries");int incoming=0,outgoing=0;ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);LinearLayout panel=col();panel.setPadding(dp(14),dp(10),dp(14),dp(14));panel.setBackgroundColor(cream);scroll.addView(panel);String period=cashDailyMode?day:monthLabel(month);add(panel,text((cashDailyMode?"HARIAN · ":"BULANAN · ")+period,12,muted,true),-1,-2);gap(panel,8);ArrayList<JSONObject> shown=new ArrayList<>();
    for(int i=list.length()-1;i>=0;i--){JSONObject e=list.optJSONObject(i);if(e==null||legacySupplierRestock(e))continue;boolean match=cashDailyMode?day.equals(entryDay(e)):month.equals(e.optString("month"));if(!match)continue;int value=e.optInt("amount");if(value>0)incoming+=value;else outgoing-=value;shown.add(e);}
    LinearLayout totals=row();metric(totals,"MASUK",money(incoming),blue,null);metric(totals,"KELUAR",money(outgoing),ink,null);add(panel,totals,-1,-2);gap(panel,10);add(panel,text("BAKI DUIT OVERALL  "+money(totalMoneyBalance()),14,gold,true),-1,-2);gap(panel,12);if(shown.isEmpty())add(panel,text("Belum ada catatan untuk tempoh ini.",13,muted,false),-1,-2);
    for(JSONObject e:shown){int value=e.optInt("amount");LinearLayout card=col();card.setPadding(dp(12),dp(10),dp(12),dp(10));card.setBackground(premiumPanel(11,false));LinearLayout r=row();r.addView(text(e.optString("time"),11,muted,true),new LinearLayout.LayoutParams(0,-2,1));add(r,text((value>0?"+ ":"− ")+money(Math.abs(value)),14,value>0?blue:0xffd45a55,true),-2,-2);add(card,r,-1,-2);gap(card,4);add(card,text(e.optString("category","Catatan"),13,ink,true),-1,-2);String note=e.optString("note");if(!note.isEmpty()&&!note.equals(e.optString("category")))add(card,text(note,12,muted,false),-1,-2);add(panel,card,-1,-2);gap(panel,7);}AlertDialog reportDialog=darkBuilder().setTitle("Duit masuk / keluar").setView(scroll).setPositiveButton("Tutup",null).create();applyDarkReportDialog(reportDialog);}
  void settings(){darkBuilder().setTitle("Tetapan data").setItems(new String[]{"No. telefon resit","Reset stok sahaja","Reset semua data (jualan, stok, duit & tetapan)"},(d,i)->{if(i==0)editPhone();else resetData(i==2);}).show();}
  void resetData(boolean all){String label=all?"SEMUA data jualan, stok, duit dan tetapan":"stok dan baki stok";
    darkBuilder().setTitle("Padam "+label+"?").setMessage(all?"Rekod tidak boleh dipulihkan selepas dipadam. Eksport rekod sebelum teruskan.":"Rekod jualan, duit, nombor telefon dan printer masih disimpan. Stok akan kembali 0.")
      .setPositiveButton("Teruskan",(d,w)->darkBuilder().setTitle("Sahkan reset").setMessage("Anda pasti mahu padam "+label+"?")
        .setPositiveButton("Ya, padam",(dd,ww)->{if(all)posPrefs().edit().clear().commit();else resetStockRecords();Arrays.fill(qty,0);if(all){loadMenu();activePage=4;}draw();message("Reset selesai");})
        .setNegativeButton("Batal",null).show()).setNegativeButton("Batal",null).show();}
  void exportMenu(){int current=Calendar.getInstance().get(Calendar.YEAR);String[] years=new String[2];years[0]="Tahun "+current;years[1]="Tahun "+(current-1);
    darkBuilder().setTitle("Eksport rekod jualan").setItems(years,(d,i)->{exportYear=current-i;
      darkBuilder().setTitle("Tahun "+exportYear).setItems(new String[]{"Excel (CSV)","PDF"},(dialog,kind)->{
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(kind==0?"text/csv":"application/pdf");intent.putExtra(Intent.EXTRA_TITLE,"WarisanPOS-Jualan-"+exportYear+(kind==0?".csv":".pdf"));
        try{startActivityForResult(intent,kind==0?EXPORT_CSV:EXPORT_PDF);}catch(Exception e){message("Telefon tidak boleh membuka pilihan simpan fail");}
      }).show();}).show();}
  @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);
  if (request == RC_SIGN_IN) {
    Task<GoogleSignInAccount> task =
            GoogleSignIn.getSignedInAccountFromIntent(data);

    try {
        GoogleSignInAccount account =
                task.getResult(ApiException.class);

        AuthCredential credential =
                GoogleAuthProvider.getCredential(account.getIdToken(), null);

        firebaseAuth.signInWithCredential(credential)
                .addOnCompleteListener(this, authTask -> {
                    if (authTask.isSuccessful()) {
                        darkBuilder()
                                .setTitle("Berjaya")
                                .setMessage("Google berjaya disambungkan")
                                .setPositiveButton("OK", null)
                                .show();
                        branchAccounts.afterLogin();
                    } else {
                        darkBuilder()
                                .setTitle("Firebase Error")
                                .setMessage(authTask.getException() == null
                                        ? "Unknown error"
                                        : authTask.getException().toString())
                                .setPositiveButton("OK", null)
                                .show();
                    }
                });

    } catch (ApiException e) {
        darkBuilder()
                .setTitle("Google Sign-In Error")
                .setMessage("Error code: " + e.getStatusCode()
                        + "\n\n" + e.getMessage())
                .setPositiveButton("OK", null)
                .show();
    }
    return;
  }                                                                              
    if(result!=RESULT_OK||data==null||data.getData()==null)return;Uri uri=data.getData();
    if(request==IMPORT_BACKUP){readBackup(uri);return;}
    if(request==PICK_SHOP_LOGO){
      try{
        if(!branchAccounts.owner()){message("Hanya Owner boleh tukar logo.");return;}
        getContentResolver().takePersistableUriPermission(
          uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
        posPrefs().edit().putString("shop_logo_uri",uri.toString()).apply();
        draw();
        message("Logo kedai dikemas kini pada telefon ini. Logo untuk telefon lain perlu diselaraskan berasingan.");
      }catch(Exception e){message("Logo gagal disimpan. Pilih gambar yang lain.");}
      return;
    }
    if(request==PICK_IMAGE){try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);if(imageItem<0||imageItem>=names.length)return;posPrefs().edit().putString("menu_image_"+imageItem,uri.toString()).apply();draw();message("Gambar menu disimpan");}catch(Exception e){message("Tidak dapat menyimpan gambar ini");}return;}
    if(request==PICK_TNG_QR){
      if(!branchAccounts.owner()){message("QR hanya boleh diubah Owner.");return;}
      try{
        getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
        // Retain the Owner's former phone URI only as a recovery option.
        // The QR shown to cashiers comes EXCLUSIVELY from Firebase.
        posPrefs().edit().putString("tng_qr_uri",uri.toString()).apply();
        sharedPaymentQr.upload(uri);
      }catch(Exception e){message("Tidak dapat menyimpan QR: "+e.getMessage());}
      return;
    }
    try(OutputStream out=getContentResolver().openOutputStream(uri)){
      if(out==null)throw new IOException("Gagal membuka fail");
      if(request==EXPORT_BACKUP){out.write(backupJson().toString(2).getBytes(StandardCharsets.UTF_8));message("Backup berjaya disimpan");return;}
      if(request==EXPORT_CSV)writeCsv(out,exportYear);else if(request==EXPORT_PDF)writePdf(out,exportYear);else return;
      message("Rekod "+exportYear+" berjaya disimpan");
    }catch(Exception e){darkBuilder().setTitle("Eksport gagal").setMessage(e.getMessage()).setPositiveButton("OK",null).show();}
  }
  void writeCsv(OutputStream out,int year)throws IOException{StringBuilder b=new StringBuilder("\uFEFFTahun,Bulan,Tarikh,Bilangan pesanan,Jualan (RM)\r\n");int annual=0;
    for(int month=1;month<=12;month++){String key=String.format(Locale.US,"%04d-%02d",year,month);int monthSales=0,monthOrders=0;
      for(int day=1;day<=31;day++){String dayKey=key+String.format(Locale.US,"-%02d",day);int sale=posPrefs().getInt("sales_"+dayKey,0),orders=posPrefs().getInt("orders_"+dayKey,0);if(sale==0&&orders==0)continue;monthSales+=sale;monthOrders+=orders;b.append(year).append(',').append(month).append(',').append(dayKey).append(',').append(orders).append(',').append(String.format(Locale.US,"%.2f",sale/100.0)).append("\r\n");}
      b.append(year).append(',').append(month).append(",JUMLAH BULAN,").append(monthOrders).append(',').append(String.format(Locale.US,"%.2f",monthSales/100.0)).append("\r\n");annual+=monthSales;}
    b.append(year).append(",,JUMLAH SETAHUN,,").append(String.format(Locale.US,"%.2f",annual/100.0)).append("\r\n");out.write(b.toString().getBytes(StandardCharsets.UTF_8));}
  String pdfAxis(int cents){return cents>=100000?String.format(Locale.US,"RM %.1fk",cents/100000.0):money(cents);}
  void pdfChart(Canvas c,Paint p,int[] values,int x,int top,int width,int height,boolean daily){
    int max=1;for(int value:values)max=Math.max(max,value);float left=x+77,right=x+width-18,upper=top+23,bottom=top+height-35;
    p.setTextSize(9);p.setTypeface(Typeface.DEFAULT);p.setStrokeWidth(1);
    for(int i=0;i<=2;i++){float y=upper+(bottom-upper)*i/2f;p.setColor(0xff294563);c.drawLine(left,y,right,y,p);p.setColor(muted);c.drawText(pdfAxis(max*(2-i)/2),x,y+3,p);}
    float lastX=0,lastY=0;String[] months={"Jan","Feb","Mac","Apr","Mei","Jun","Jul","Ogo","Sep","Okt","Nov","Dis"};
    for(int i=0;i<values.length;i++){float px=left+(right-left)*i/Math.max(1,values.length-1),py=bottom-(bottom-upper)*values[i]/max;
      if(i>0){p.setColor(blue);p.setStrokeWidth(2.6f);c.drawLine(lastX,lastY,px,py,p);}p.setColor(gold);c.drawCircle(px,py,3.7f,p);
      if(!daily||i==0||(i+1)%5==0||i==values.length-1){p.setColor(muted);p.setTextSize(9);p.setTextAlign(Paint.Align.CENTER);c.drawText(daily?String.valueOf(i+1):months[i],px,bottom+19,p);p.setTextAlign(Paint.Align.LEFT);}
      lastX=px;lastY=py;
    }
  }
  void writePdf(OutputStream out,int year)throws IOException{PdfDocument pdf=new PdfDocument();try{Paint p=new Paint(3);int[] months=new int[12];int annual=0;
      for(int i=0;i<12;i++){months[i]=monthTotal(String.format(Locale.US,"%04d-%02d",year,i+1));annual+=months[i];}
      PdfDocument.Page cover=pdf.startPage(new PdfDocument.PageInfo.Builder(595,842,1).create());Canvas c=cover.getCanvas();c.drawColor(cream);
      p.setColor(blue);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(23);c.drawText("SATAY CORNER",34,52,p);
      p.setColor(muted);p.setTextSize(12);p.setTypeface(Typeface.DEFAULT);c.drawText("LAPORAN JUALAN TAHUN "+year,34,76,p);
      p.setColor(blue);c.drawRoundRect(34,97,561,158,11,11,p);p.setColor(Color.WHITE);p.setTextSize(12);c.drawText("JUMLAH JUALAN SETAHUN",50,120,p);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(23);c.drawText(money(annual),50,148,p);
      p.setColor(ink);p.setTextSize(15);c.drawText("Trend jualan bulanan",34,195,p);pdfChart(c,p,months,34,205,527,245,false);
      p.setTextSize(12);p.setTypeface(Typeface.DEFAULT_BOLD);p.setColor(blue);c.drawText("PECAHAN 12 BULAN",34,485,p);
      String[] namesMonth={"Januari","Februari","Mac","April","Mei","Jun","Julai","Ogos","September","Oktober","November","Disember"};
      for(int i=0;i<12;i++){int column=i/6,row=i%6;float x=34+column*267,y=517+row*41;p.setColor(i%2==0?0xff17314a:0xff10283f);c.drawRoundRect(x,y-18,x+252,y+13,6,6,p);p.setColor(ink);p.setTextSize(11);p.setTypeface(Typeface.DEFAULT);c.drawText(namesMonth[i],x+10,y+2,p);p.setColor(blue);p.setTypeface(Typeface.DEFAULT_BOLD);c.drawText(money(months[i]),x+115,y+2,p);}
      pdf.finishPage(cover);
      int pageNo=1;
      for(int month=1;month<=12;month++){String key=String.format(Locale.US,"%04d-%02d",year,month);int[] daily=new int[daysInMonth(key)];int[] orders=new int[daily.length];int count=0;
        for(int day=0;day<daily.length;day++){String dateKey=key+String.format(Locale.US,"-%02d",day+1);daily[day]=posPrefs().getInt("sales_"+dateKey,0);orders[day]=posPrefs().getInt("orders_"+dateKey,0);count+=orders[day];}
        if(months[month-1]==0&&count==0)continue;
        PdfDocument.Page page=pdf.startPage(new PdfDocument.PageInfo.Builder(595,842,++pageNo).create());c=page.getCanvas();c.drawColor(cream);
        p.setColor(blue);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(20);c.drawText("SATAY CORNER  |  "+namesMonth[month-1]+" "+year,34,48,p);
        p.setColor(ink);p.setTextSize(13);c.drawText("Jualan: "+money(months[month-1])+"     Pesanan: "+count,34,77,p);
        p.setColor(blue);p.setTextSize(14);c.drawText("Trend jualan harian",34,112,p);pdfChart(c,p,daily,34,123,527,205,true);
        p.setColor(blue);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(11);c.drawText("TARIKH",40,361,p);c.drawText("PESANAN",300,361,p);c.drawText("JUALAN",434,361,p);
        int y=379;for(int day=0;day<daily.length;day++){if(daily[day]==0&&orders[day]==0)continue;
          p.setColor(day%2==0?0xff17314a:cream);c.drawRect(34,y-12,560,y+5,p);p.setColor(ink);p.setTypeface(Typeface.DEFAULT);p.setTextSize(10);c.drawText(String.format(Locale.US,"%02d/%02d/%04d",day+1,month,year),40,y,p);c.drawText(String.valueOf(orders[day]),300,y,p);c.drawText(money(daily[day]),434,y,p);y+=14;}
        p.setColor(muted);p.setTextSize(9);c.drawText("Jumlah harian dan carta berdasarkan bayaran yang telah direkod.",34,816,p);pdf.finishPage(page);
      }
      pdf.writeTo(out);
    }finally{pdf.close();}}
  void editPhone(){EditText input=new EditText(this);input.setSingleLine(true);input.setInputType(android.text.InputType.TYPE_CLASS_PHONE);input.setText(posPrefs().getString("receipt_phone",""));input.setHint(ui("Contoh: 012-345 6789"));styleInput(input);
    darkBuilder().setTitle("No. telefon pada resit").setView(input).setPositiveButton("Simpan",(d,w)->{posPrefs().edit().putString("receipt_phone",input.getText().toString().trim()).apply();message("No. telefon resit disimpan");}).setNegativeButton("Batal",null).show();}
  boolean orderStillPreparing(JSONObject order){
    return order!=null&&order.optBoolean("paid")&&order.optBoolean("needsPreparation")
      &&!order.optBoolean("cancelled")&&!order.optBoolean("refunded");
  }
  void drawPendingOrders(){
    JSONArray pending=entries("pending_orders");
    int unpaid=0,preparing=0;
    for(int i=0;i<pending.length();i++){
      JSONObject order=pending.optJSONObject(i);
      if(orderStillPreparing(order))preparing++;
      else if(order!=null&&!order.optBoolean("paid")&&!order.optBoolean("cancelled"))unpaid++;
    }
    if(preparing>0){
      add(body,text("DAH BAYAR · BELUM SIAP ("+preparing+")",14,gold,true),-1,-2);gap(body,6);
      for(int i=0;i<pending.length();i++){
        JSONObject order=pending.optJSONObject(i);
        if(orderStillPreparing(order))drawOrderCard(order,i,true);
      }
    }
    if(unpaid>0){
      add(body,text("BELUM BAYAR ("+unpaid+")",14,blue,true),-1,-2);gap(body,6);
      for(int i=pending.length()-1;i>=0;i--){
        JSONObject order=pending.optJSONObject(i);
        if(order!=null&&!order.optBoolean("paid")&&!order.optBoolean("cancelled"))
          drawOrderCard(order,i,false);
      }
    }
    if(preparing+unpaid==0)add(body,text("Tiada pesanan tempatan yang perlu tindakan.",14,muted,false),-1,-2);
  }
  void orderCardAction(LinearLayout bar,String label,int background,Runnable action){
    TextView button=chip(label,background,Color.WHITE);
    button.setGravity(Gravity.CENTER);button.setMinHeight(dp(56));raiseSurface(button,3);
    LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);
    if(bar.getChildCount()>0)params.leftMargin=dp(6);
    bar.addView(button,params);button.setOnClickListener(v->action.run());
  }
  android.widget.ImageButton orderPrintButton(String slip){
    android.widget.ImageButton icon=new android.widget.ImageButton(this);
    icon.setImageResource(R.drawable.ic_order_print);
    icon.setColorFilter(WarisanTheme.readableText(gold,themeColor(0xff203f61),ink));
    icon.setBackground(raisedColor(surfaceAlt,14,gold));raiseSurface(icon,4);
    icon.setContentDescription("Cetak slip pesanan");
    icon.setOnClickListener(v->print(slip));return icon;
  }
  void drawOrderCard(JSONObject order,int index,boolean preparing){
    LinearLayout card=col();card.setPadding(dp(13),dp(11),dp(13),dp(11));card.setBackground(premiumPanel(17,preparing));raiseSurface(card,5);
    LinearLayout top=row();top.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout info=col();
    add(info,text("ORDER #"+String.format(Locale.US,"%04d",order.optInt("order"))+
      " · "+money(order.optInt("total")),16,ink,true),-1,-2);
    add(info,text(pendingOrderReceiptNumber(order),11,muted,false),-1,-2);
    top.addView(info,new LinearLayout.LayoutParams(0,-2,1));
    add(top,orderPrintButton(orderSlip(order)),48,48);
    add(card,top,-1,-2);gap(card,6);
    if(preparing)add(card,text("DAH BAYAR · BELUM SIAP · "+order.optString("method"),12,gold,true),-1,-2);
    add(card,text(orderItemsText(order.optJSONArray("qty")),13,ink,false),-1,-2);gap(card,8);
    LinearLayout actions=row();
    if(preparing){
      android.content.SharedPreferences scope=posPrefs();
      orderCardAction(actions,"TANDA SIAP",blue,()->markOrderPrepared(scope,index,order));
    }else{
      orderCardAction(actions,"BAYAR",blue,()->payPendingOrder(index,false));
      orderCardAction(actions,"BAYAR & SIAP",0xff146347,()->payPendingOrder(index,true));
    }
    add(card,actions,-1,-2);
    if(!preparing){
      TextView cancel=chip("BATAL ORDER",0xff91333d,Color.WHITE);
      cancel.setGravity(Gravity.CENTER);gap(card,6);add(card,cancel,-1,48);
      cancel.setOnClickListener(v->cancelPendingOrder(index));
    }
    add(body,card,-1,-2);gap(body,8);
  }
  void markOrderPrepared(android.content.SharedPreferences scope,int index,JSONObject expected){
    if(scope!=posPrefs())return;
    try{
      JSONArray pending=entries("pending_orders");
      JSONObject order=pending.optJSONObject(index);
      if(!orderStillPreparing(order)||order.optInt("order")!=expected.optInt("order")
        ||!entryDay(order).equals(entryDay(expected))
        ||!order.optString("liveId").equals(expected.optString("liveId")))return;
      order.put("needsPreparation",false);order.put("preparedTime",timestamp());
      if(!scope.edit().putString("pending_orders",pending.toString()).commit())throw new IOException();
      draw();message("Pesanan ditandakan siap. Tiada bayaran tambahan.");
    }catch(Exception e){message("Status siap tidak disimpan. Cuba lagi.");}
  }
  boolean rememberOrderCheckout(int index,boolean readyNow){
    try{
      JSONArray pending=entries("pending_orders");
      JSONObject order=pending.optJSONObject(index);
      if(order==null||order.optBoolean("paid")||order.optBoolean("cancelled"))return false;
      order.put("awaitsPreparationOnPayment",!readyNow);
      return posPrefs().edit().putString("pending_orders",pending.toString()).commit();
    }catch(Exception e){return false;}
  }
  String pendingOrderReceiptNumber(JSONObject o){
    String branch=branchAccounts.branchId();
    if(branch==null)branch="utama";
    String dateValue=entryDay(o);
    return Integer.toHexString(branch.hashCode()).toUpperCase(Locale.US)+"-"+
      dateValue.replace("-","")+"-"+String.format(Locale.US,"%04d",o.optInt("order"));
  }
  String orderItemsText(JSONArray q){StringBuilder b=new StringBuilder();if(q!=null)for(int i=0;i<Math.min(q.length(),names.length);i++){int n=q.optInt(i);if(n>0){if(b.length()>0)b.append("  •  ");b.append(names[i]).append(" × ").append(n);}}return b.toString();}
  String orderSlip(JSONObject o){StringBuilder b=new StringBuilder();b.append(centerReceipt(posPrefs().getString("shop_name","SATAY CORNER"))).append("--------------------------------\n").append(centerReceipt("SLIP ORDER")).append(line("No. Resit",pendingOrderReceiptNumber(o))).append(line("Branch",branchAccounts.branchName())).append(line("Masa",o.optString("time"))).append("--------------------------------\n");JSONArray q=o.optJSONArray("qty");if(q!=null)for(int i=0;i<Math.min(q.length(),names.length);i++){int n=q.optInt(i);if(n>0)b.append(names[i]).append("\n").append(line("  "+n+" x "+money(prices[i]),money(n*prices[i])));}if(o.optInt("discountCents")>0)b.append(line("Diskaun","-"+money(o.optInt("discountCents"))));return b.append("--------------------------------\n").append(line("JUMLAH",money(o.optInt("total")))).append(centerReceipt(o.optBoolean("paid")?(orderStillPreparing(o)?"DAH BAYAR / BELUM SIAP":"DAH BAYAR"):"BELUM BAYAR")).append("\n\n").toString();}
  void confirmOrder(){
    if(sum()<=0){message("Tambah menu dahulu");return;}
    int[] purchased=Arrays.copyOf(qty,qty.length);
    for(int i=0;i<purchased.length;i++)if(!unlimited(i)&&purchased[i]>stock(i)){
      message("Stok "+names[i]+" tidak cukup. Semak pesanan.");return;
    }
    String day=businessDay();int total=sum();
    if(branchAccounts.staff()&&!live.enabled()){
      message("Owner belum aktifkan Live. Pekerja tidak boleh jual tanpa stok cloud.");return;
    }
    if(live.enabled()){
      if(!live.usable()){message("Live OFFLINE. Sambung internet sebelum simpan order.");return;}
      String id=UUID.randomUUID().toString();
      int receiptNo=posPrefs().getInt("order_seq_"+day,0)+1;
       live.reserve(purchased,total,day,id,receiptNo,
         ()->saveConfirmedOrder(purchased,total,day,id));
      return;
    }
    saveConfirmedOrder(purchased,total,day,"");
  }
  void saveConfirmedOrder(int[] purchased,int due,String orderDay,String cloudId){
    try{
      int order=posPrefs().getInt("order_seq_"+orderDay,0)+1;
      JSONObject o=new JSONObject();
      o.put("time",timestamp());o.put("businessDay",orderDay);
      o.put("order",order);o.put("total",due);
      o.put("paid",false);o.put("cancelled",false);
      if(!cloudId.isEmpty())o.put("liveId",cloudId);
      JSONArray q=new JSONArray();for(int n:purchased)q.put(n);o.put("qty",q);
      JSONArray list=entries("pending_orders");list.put(o);
      android.content.SharedPreferences.Editor editor=posPrefs().edit()
        .putString("pending_orders",list.toString())
        .putInt("order_seq_"+orderDay,order)
        .putInt("orders_"+orderDay,posPrefs().getInt("orders_"+orderDay,0)+1);
      if(!editor.commit())throw new IOException("Storan gagal");
      String slip=orderSlip(o);Arrays.fill(qty,0);draw();showOrderConfirmed(order,slip);
    }catch(Exception e){
      message(cloudId.isEmpty()?"Order gagal disimpan.":"Order disimpan di cloud tetapi telefon gagal simpan. JANGAN buat order baru; semak pemulihan Live.");
    }
  }
  void showOrderConfirmed(int order,String slip){
    LinearLayout box=col();box.setPadding(dp(20),dp(18),dp(20),dp(8));box.setBackgroundColor(Color.TRANSPARENT);
    LinearLayout heading=row(); heading.setGravity(Gravity.CENTER_VERTICAL);
    heading.addView(text("ORDER #"+String.format(Locale.US,"%04d",order)+" DISAHKAN",20,ink,true),
      new LinearLayout.LayoutParams(0,-2,1));
    add(heading,orderPrintButton(slip),48,48);add(box,heading,-1,-2);
    gap(box,8);add(box,text("Order disimpan sebagai BELUM BAYAR.",14,muted,false),-1,-2);
    AlertDialog dialog=darkBuilder().setView(box).setNegativeButton("TUTUP",null).create();
    dialog.setOnShowListener(v->{styleDarkDialogNow(dialog);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(ink);});
    dialog.show();
  }
  void cancelPendingOrder(int index){JSONArray list=entries("pending_orders");JSONObject o=list.optJSONObject(index);if(o==null||o.optBoolean("paid",false)||o.optBoolean("cancelled",false)){message("Order ini sudah dibayar, dibatalkan atau tidak dijumpai.");return;}int order=o.optInt("order");LinearLayout box=col();box.setPadding(dp(20),dp(18),dp(20),dp(8));box.setBackgroundColor(Color.TRANSPARENT);add(box,text("BATAL ORDER #"+String.format(Locale.US,"%04d",order),20,0xffff6b6b,true),-1,-2);gap(box,8);add(box,text(orderItemsText(o.optJSONArray("qty")),13,ink,true),-1,-2);gap(box,6);add(box,text("Order belum dibayar. Jika dibatalkan, stok yang ditempah akan dipulangkan semula.",13,muted,false),-1,-2);AlertDialog dialog=darkBuilder().setView(box).setPositiveButton("BATAL ORDER",null).setNegativeButton("KEMBALI",null).create();dialog.setOnShowListener(v->{styleDarkDialogNow(dialog);Button yes=dialog.getButton(AlertDialog.BUTTON_POSITIVE);yes.setBackground(raisedColor(0xff8d2634,14,0xffff9b9b));yes.setTextColor(Color.WHITE);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(ink);yes.setOnClickListener(x->{
      JSONObject current=entries("pending_orders").optJSONObject(index);
      String liveId=current==null?"":current.optString("liveId","");
      if(!liveId.isEmpty()){
        if(!live.usable()){message("Cloud offline. Batal order belum dibenarkan.");return;}
        live.cancel(liveId,()->{dialog.dismiss();cancelPendingLocally(index);});return;
      }
      try{JSONArray fresh=entries("pending_orders");JSONObject target=fresh.optJSONObject(index);if(target==null||target.optBoolean("paid",false)||target.optBoolean("cancelled",false)){dialog.dismiss();message("Order sudah berubah. Sila semak semula.");return;}target.put("cancelled",true);target.put("cancelledTime",timestamp());fresh.put(index,target);String day=entryDay(target);android.content.SharedPreferences.Editor ed=posPrefs().edit().putString("pending_orders",fresh.toString());if(!day.isEmpty())ed.putInt("orders_"+day,Math.max(0,posPrefs().getInt("orders_"+day,0)-1));if(!ed.commit())throw new IOException();dialog.dismiss();draw();message("Order #"+String.format(Locale.US,"%04d",order)+" dibatalkan. Stok dipulangkan.");}catch(Exception e){message("Order gagal dibatalkan.");}});});dialog.show();}
  void cancelPendingLocally(int index){
    try{
      JSONArray list=entries("pending_orders");JSONObject order=list.optJSONObject(index);
      if(order==null||order.optBoolean("cancelled",false)||order.optBoolean("paid",false))return;
      order.put("cancelled",true);order.put("cancelledTime",timestamp());list.put(index,order);
      String day=entryDay(order);
      android.content.SharedPreferences.Editor e=posPrefs().edit().putString("pending_orders",list.toString());
      if(!day.isEmpty())e.putInt("orders_"+day,Math.max(0,posPrefs().getInt("orders_"+day,0)-1));
      if(!e.commit())throw new IOException();
      draw();message("Order dibatalkan dan stok Live dipulangkan.");
    }catch(Exception e){message("Order cloud sudah dibatalkan tetapi rekod telefon perlu dibaiki.");}
  }
  void showDarkChoice(String titleText,String subtitle,String[] labels,int[] colors,java.util.function.IntConsumer onPick){
    LinearLayout box=col();box.setPadding(dp(20),dp(18),dp(20),dp(14));box.setBackgroundColor(Color.TRANSPARENT);
    add(box,text(titleText,21,ink,true),-1,-2);if(subtitle!=null&&!subtitle.isEmpty()){gap(box,5);add(box,text(subtitle,12,muted,false),-1,-2);}gap(box,14);
    AlertDialog dialog=darkBuilder().setView(box).setNegativeButton("BATAL",null).create();
    for(int i=0;i<labels.length;i++){final int which=i;int background=colors!=null&&i<colors.length?colors[i]:0xff203f61;TextView choice=text(labels[i],15,Color.WHITE,true);choice.setTextColor(WarisanTheme.readableText(Color.WHITE,themeColor(background),ink));choice.setGravity(Gravity.CENTER);choice.setPadding(dp(8),0,dp(8),0);choice.setBackground(background==blue?primaryCanvas(14):raisedColor(background,14,surfaceAlt));raiseSurface(choice,4);add(box,choice,-1,58);if(i<labels.length-1)gap(box,8);choice.setOnClickListener(v->{dialog.dismiss();onPick.accept(which);});}
    dialog.setOnShowListener(v->{styleDarkDialogNow(dialog);Button b=dialog.getButton(AlertDialog.BUTTON_NEGATIVE);if(b!=null){b.setTextColor(gold);b.setTypeface(null,Typeface.BOLD);}});dialog.show();
  }
  private Button themedCheckoutButton(String label,boolean primary){
    Button b=new Button(this);
    b.setText(label);b.setAllCaps(false);b.setTextSize(15);
    b.setTypeface(null,Typeface.BOLD);b.setSingleLine(false);
    b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(58));
    b.setPadding(dp(10),dp(10),dp(10),dp(16));b.setGravity(Gravity.CENTER);
    int background=primary?blue:surfaceAlt,foreground=primary?onPrimary:ink;
    android.graphics.drawable.Drawable normal=raisedColor(background,15,gold),disabled=raisedColor(surface,15,surfaceAlt);
    int[] disabledState={-android.R.attr.state_enabled};
    android.graphics.drawable.StateListDrawable fill=new android.graphics.drawable.StateListDrawable();
    fill.addState(disabledState,disabled);fill.addState(new int[0],primary?primaryCanvas(15):normal);
    b.setTextColor(new android.content.res.ColorStateList(new int[][]{disabledState,new int[0]},new int[]{
      WarisanTheme.readableText(muted,surface,ink),WarisanTheme.readableText(foreground,background,ink)}));
    b.setBackgroundTintList(null);b.setStateListAnimator(null);b.setBackground(fill);
    raiseSurface(b,4);surfacePressFeedback(b,15);return b;
  }
  void payPendingOrder(int index,boolean readyNow){
    JSONObject order=entries("pending_orders").optJSONObject(index);
    if(order==null||order.optBoolean("paid",false)||order.optBoolean("cancelled",false)){
      message("Order ini sudah dibayar, dibatalkan atau tidak dijumpai.");return;
    }
    int original=order.optInt("total");
    if(original<=0){message("Jumlah pesanan tidak sah.");return;}
    int orderNo=order.optInt("order");
    String day=entryDay(order),id=order.optString("liveId","");
    android.content.SharedPreferences scope=posPrefs();

    ScrollView scroll=new ScrollView(this);
    LinearLayout box=col();box.setPadding(dp(20),dp(16),dp(20),dp(12));scroll.addView(box);
    add(box,text((readyNow?"BAYAR & SIAP #":"BAYAR ORDER #")+
      String.format(Locale.US,"%04d",orderNo),20,ink,true),-1,-2);
    gap(box,8);
    add(box,text((english()?"Original total: ":"Jumlah asal: ")+money(original),14,muted,false),-1,-2);
    gap(box,8);
    add(box,text(english()?"Discount (RM) · Optional":"Diskaun (RM) · Pilihan",13,ink,true),-1,-2);
    EditText discount=new EditText(this);
    discount.setSingleLine(true);
    discount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
    discount.setHint(english()?"Example: 0.20":"Contoh: 0.20");
    styleInput(discount);add(box,discount,-1,-2);gap(box,8);
    TextView discountLine=text("",14,ink,false);add(box,discountLine,-1,-2);gap(box,4);
    TextView total=text("",22,gold,true);add(box,total,-1,-2);
    TextView error=text("",12,0xffff6b6b,false);error.setVisibility(View.GONE);add(box,error,-1,-2);
    gap(box,9);
    LinearLayout choices=row();
    Button cash=themedCheckoutButton(ui("Tunai"),true),qr=themedCheckoutButton("QR",true);
    LinearLayout.LayoutParams cashLayout=new LinearLayout.LayoutParams(0,-2,1);
    cashLayout.setMarginEnd(dp(8));choices.addView(cash,cashLayout);
    choices.addView(qr,new LinearLayout.LayoutParams(0,-2,1));
    add(box,choices,-1,-2);
    ArrayList<Button> platformButtons=new ArrayList<>();
    if(branchAccounts.owner()){
      gap(box,9);add(box,text("JUALAN PLATFORM",11,gold,true),-1,-2);
      for(String method:SatayDelivery.methods()){
        Button button=themedCheckoutButton(method,false);
        add(box,button,-1,-2);gap(box,6);platformButtons.add(button);
      }
    }
    AlertDialog dialog=darkBuilder().setView(scroll).setNegativeButton("BATAL",null).create();
    Runnable refresh=()->{
      SatayCheckoutDiscount quote=SatayCheckoutDiscount.parseRm(original,discount.getText().toString());
      cash.setEnabled(quote!=null);qr.setEnabled(quote!=null);
      for(Button button:platformButtons)button.setEnabled(quote!=null);
      discountLine.setText((english()?"Discount: ":"Diskaun: ")+
        (quote==null?"—":(quote.discountCents==0?"":"− ")+money(quote.discountCents)));
      total.setText((english()?"Amount due: ":"Jumlah bayar: ")+(quote==null?"—":money(quote.netCents)));
      error.setText(english()?"Enter an RM amount, e.g. 0.20, below the original total.":
        "Isi jumlah RM, contoh 0.20, kurang daripada jumlah asal.");
      error.setVisibility(quote==null?View.VISIBLE:View.GONE);
    };
    discount.addTextChangedListener(new android.text.TextWatcher(){
      public void beforeTextChanged(CharSequence s,int start,int count,int after){}
      public void onTextChanged(CharSequence s,int start,int before,int count){refresh.run();}
      public void afterTextChanged(android.text.Editable e){}
    });
    cash.setOnClickListener(v->{
      SatayCheckoutDiscount quote=SatayCheckoutDiscount.parseRm(original,discount.getText().toString());
      if(quote==null)return;
      dialog.dismiss();
      showCashCheckout(quote.netCents,tendered->
        completePendingPayment(scope,index,day,orderNo,id,"Tunai",quote,tendered,readyNow));
    });
    qr.setOnClickListener(v->{
      SatayCheckoutDiscount quote=SatayCheckoutDiscount.parseRm(original,discount.getText().toString());
      if(quote==null)return;
      dialog.dismiss();
      showStoredQrPayment(quote.netCents,()->
        completePendingPayment(scope,index,day,orderNo,id,"QR",quote,quote.netCents,readyNow));
    });
    for(int i=0;i<platformButtons.size();i++){
      final String method=SatayDelivery.methods().get(i);
      platformButtons.get(i).setOnClickListener(v->{
        SatayCheckoutDiscount quote=SatayCheckoutDiscount.parseRm(original,discount.getText().toString());
        if(quote==null||!branchAccounts.owner())return;
        dialog.dismiss();
        darkBuilder().setTitle("Rekod "+method+"?")
          .setMessage(money(quote.netCents)+" terus masuk jumlah jualan "+method+". Ia tidak masuk baki tunai POS.")
          .setPositiveButton("Rekod", (d,w)->completePendingPayment(scope,index,day,orderNo,id,method,quote,quote.netCents,readyNow))
          .setNegativeButton("Batal",null).show();
      });
    }
    dialog.setOnShowListener(v->styleDarkDialogNow(dialog));
    refresh.run();dialog.show();
  }
  String paymentReceiptFor(int[] purchased,String method,SatayCheckoutDiscount quote,int order,int tendered){
    int[] before=qty;
    try{qty=Arrays.copyOf(purchased,purchased.length);return receipt(method,quote.netCents,order,tendered,quote.discountCents);}
    finally{qty=before;}
  }
  boolean matchesPendingPayment(JSONObject order,String day,int orderNo,String id,int original){
    return order!=null&&!order.optBoolean("paid",false)&&!order.optBoolean("cancelled",false)
      &&order.optInt("order")==orderNo&&day.equals(entryDay(order))
      &&id.equals(order.optString("liveId",""))&&order.optInt("total")==original;
  }
  void completePendingPayment(android.content.SharedPreferences scope,int index,String day,int orderNo,
      String id,String method,SatayCheckoutDiscount quote,int tendered,boolean readyNow){
    JSONObject order=entries("pending_orders").optJSONObject(index);
    if(scope!=posPrefs()||!matchesPendingPayment(order,day,orderNo,id,quote.originalCents)){
      message("Pesanan sudah dibayar, dibatalkan atau tidak ditemui.");return;
    }
    boolean platform=SatayDelivery.isPlatform(method);
    if(tendered<quote.netCents||(!"Tunai".equals(method)&&!"QR".equals(method)&&!platform)
      ||(platform&&!branchAccounts.owner()))return;
    Runnable finish=()->{
      if(scope!=posPrefs()){message("Bayaran Live disimpan di cawangan asal.");return;}
      JSONObject fresh=entries("pending_orders").optJSONObject(index);
      if(!matchesPendingPayment(fresh,day,orderNo,id,quote.originalCents))return;
      recordPendingSettlement(index,id,method,quote,tendered,true,!readyNow);
    };
    if(!id.isEmpty()){
      if(!live.usable()){message("Tiada internet. Pembayaran belum direkod di Cloud.");return;}
      live.paid(id,method,quote,()->rememberOrderCheckout(index,readyNow),()->finish.run());
    }else if(branchAccounts.staff()&&live.enabled()){
      message("Order ini tiada rekod cloud. Minta Owner semak.");
    }else finish.run();
  }
  void restoreCloudPaymentLocal(int index,String id,String method,Long net,Long discount){
    SatayCheckoutDiscount quote=SatayCheckoutDiscount.settled(net,discount);
    JSONObject order=entries("pending_orders").optJSONObject(index);
    if(!id.isEmpty()&&quote!=null&&order!=null)
      recordPendingSettlement(index,id,method==null?"QR":method,quote,0,false,
        order.optBoolean("awaitsPreparationOnPayment"));
  }
  void recordPendingSettlement(int index,String id,String method,SatayCheckoutDiscount quote,
      int tendered,boolean showReceipt,boolean needsPreparation){
    try{
      JSONArray pending=entries("pending_orders");JSONObject o=pending.optJSONObject(index);
      if(o==null||o.optBoolean("paid",false)||o.optBoolean("cancelled",false)
          ||!id.equals(o.optString("liveId",""))||quote.originalCents!=o.optInt("total"))return;
      String originalDay=entryDay(o);
      int due=quote.netCents,order=o.optInt("order");
      JSONArray q=o.optJSONArray("qty"),sales=entries("stock_sales");
      int[] purchased=new int[names.length];
      int cost=0;
      for(int i=0;i<purchased.length;i++){
        purchased[i]=q==null?0:q.optInt(i);
        if(purchased[i]>0&&!unlimited(i))cost+=restockCost(i,purchased[i]);
      }
      boolean already=false;
      if(!id.isEmpty())for(int i=0;i<sales.length();i++){
        JSONObject existing=sales.optJSONObject(i);
        if(existing!=null&&id.equals(existing.optString("liveOrderId",""))){already=true;break;}
      }
      if(!already){
        JSONObject sale=new JSONObject();
        sale.put("time",timestamp());sale.put("businessDay",originalDay);
        sale.put("orderTime",o.optString("time",""));sale.put("paymentDate",date());
        sale.put("order",order);sale.put("total",due);sale.put("method",method);
        sale.put("refunded",false);sale.put("paid",true);sale.put("liveOrderId",id);
        sale.put("costTotal",cost);JSONArray quantities=new JSONArray();
        for(int n:purchased)quantities.put(n);sale.put("qty",quantities);
        if(quote.discountCents>0){
          sale.put("originalTotal",quote.originalCents);sale.put("discountCents",quote.discountCents);
        }
        sales.put(sale);
      }
      o.put("paid",true);o.put("paidTime",timestamp());o.put("method",method);o.put("total",due);
      o.put("needsPreparation",needsPreparation);o.remove("awaitsPreparationOnPayment");
      if(quote.discountCents>0){
        o.put("originalTotal",quote.originalCents);o.put("discountCents",quote.discountCents);
      }
      pending.put(index,o);
      android.content.SharedPreferences.Editor edit=posPrefs().edit()
        .putString("pending_orders",pending.toString()).putString("stock_sales",sales.toString());
      if(!already)edit.putInt("sales_"+originalDay,posPrefs().getInt("sales_"+originalDay,0)+due);
      if(!edit.commit())throw new IOException();
      if(showReceipt){
        String printed=paymentReceiptFor(purchased,method,quote,order,tendered);
        playPaymentSound();draw();
        previewReceipt(printed,purchased,method,due,order,tendered,quote.discountCents);
      }else{draw();message("Bayaran cloud yang tertinggal berjaya dipulihkan.");}
    }catch(Exception e){message(id.isEmpty()?"Bayaran gagal direkod. Cuba semula.":
      "Bayaran cloud ada tetapi rekod lokal belum pulih. Hubungi Owner.");}
  }
  void pay(){if(sum()==0){Toast.makeText(this,"Tambah menu dahulu",Toast.LENGTH_SHORT).show();return;}for(int i=0;i<qty.length;i++)if(!unlimited(i)&&qty[i]>stock(i)){message("Stok "+names[i]+" tidak cukup. Semak pesanan.");draw();return;}final int due=sum();
    showDarkChoice("PILIH BAYARAN",money(due),new String[]{"TUNAI","QR"},new int[]{blue,0xff203f61},
      which->{if(which==0)cashPayment(due);else showStoredQrPayment(due,()->completePayment("QR",due,due));});}
  int cashCents(EditText input){try{return new java.math.BigDecimal(input.getText().toString().trim()).movePointRight(2).intValueExact();}catch(Exception e){return -1;}}
  void cashPayment(int due){showCashCheckout(due,tendered->completePayment("Tunai",due,tendered));}
  void showCashCheckout(int due,java.util.function.IntConsumer receivedCallback){LinearLayout form=col();form.setPadding(dp(20),dp(3),dp(20),0);
    add(form,text("JUMLAH BELIAN",12,muted,true),-1,-2);gap(form,2);TextView dueAmount=text(money(due),30,blue,true);add(form,dueAmount,-1,-2);gap(form,10);
    EditText received=new EditText(this);received.setSingleLine(true);received.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);received.setHint(ui("Duit pelanggan beri · contoh 50.00"));styleInput(received);add(form,received,-1,-2);gap(form,10);
    TextView change=text("Masukkan jumlah tunai diterima",17,muted,true);add(form,change,-1,-2);
    AlertDialog dialog=darkBuilder().setTitle("Bayaran tunai").setView(form).setPositiveButton("Bayaran diterima",null).setNegativeButton("Batal",null).create();
    dialog.setOnShowListener(v->{styleDarkDialogNow(dialog);Button next=dialog.getButton(AlertDialog.BUTTON_POSITIVE);next.setEnabled(false);
      received.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){int tendered=cashCents(received);boolean enough=tendered>=due;next.setEnabled(enough);change.setText(ui(enough?"BAKI PULANGAN  "+money(tendered-due):tendered<0?"Masukkan jumlah tunai diterima":"Tunai belum cukup · kurang "+money(due-tendered)));change.setTextColor(enough?(premiumTheme?gold:blue):muted);}public void afterTextChanged(android.text.Editable value){}});
      next.setOnClickListener(view->{int tendered=cashCents(received);if(tendered<due){message("Tunai diterima tidak mencukupi");return;}dialog.dismiss();receivedCallback.accept(tendered);});});dialog.show();}
  void showStoredQrPayment(int due,Runnable markPaid){
    if(!sharedPaymentQr.hasQr()){
      message("QR kedai belum tersedia. Minta Owner tambah gambar di Tetapan → QR Kedai.");
      return;
    }
    ScrollView scroll=new ScrollView(this);
    LinearLayout box=col();box.setPadding(dp(18),dp(12),dp(18),dp(12));
    scroll.addView(box);
    TextView label=text("JUMLAH BAYAR",12,muted,true);
    label.setGravity(Gravity.CENTER);add(box,label,-1,-2);
    TextView amount=text(money(due),30,gold,true);
    amount.setGravity(Gravity.CENTER);add(box,amount,-1,-2);gap(box,9);
    ImageView image=new ImageView(this);
    if(!sharedPaymentQr.display(image)){message("Gambar QR kedai tidak dapat dipaparkan.");return;}
    image.setContentDescription(ui("Kod QR kedai"));
    add(box,image,-1,Math.min(310,Math.max(180,getResources().getConfiguration().screenHeightDp/2)));gap(box,9);
    add(box,text("1. Minta pelanggan imbas QR dan bayar jumlah di atas.",14,ink,false),-1,-2);gap(box,5);
    add(box,text("2. Semak bayaran masuk. Tekan Bayaran diterima hanya selepas disahkan.",14,ink,false),-1,-2);
    AlertDialog dialog=darkBuilder().setTitle("Bayaran QR").setView(scroll)
      .setPositiveButton("Bayaran diterima",(d,w)->markPaid.run())
      .setNegativeButton("Batal",null).create();
    dialog.setOnShowListener(v->styleDarkDialogNow(dialog));dialog.show();
  }
  String line(String left,String right){left=ui(left);right=ui(right);int spaces=Math.max(1,32-left.length()-right.length());return left+String.format(Locale.US,"%"+spaces+"s","")+right+"\n";}
  String receipt(String method,int due,int order,int tendered){return receipt(method,due,order,tendered,0);}
  String receipt(String method,int due,int order,int tendered,int discountCents){StringBuilder b=new StringBuilder();
    String shopName=posPrefs().getString("shop_name","SATAY CORNER");
    b.append(centerReceipt(shopName));
    String phone=posPrefs().getString("receipt_phone","");if(!phone.isEmpty())b.append("       Tel: ").append(phone).append("\n");
    String email=posPrefs().getString("receipt_email","");if(!email.isEmpty())b.append(email).append("\n");
    b.append(centerReceipt("BRANCH: "+branchAccounts.branchName()))
      .append("--------------------------------\n").append(line("No. resit",String.format(Locale.US,"#%04d",order)))
      .append(line("Tarikh",new SimpleDateFormat("dd/MM/yy HH:mm",Locale.US).format(new Date()))).append("--------------------------------\n");
    for(int i=0;i<qty.length;i++)if(qty[i]>0){b.append(names[i]).append("\n");b.append(line("  "+qty[i]+" x "+money(prices[i]),money(qty[i]*prices[i])));}
    b.append("--------------------------------\n");
    if(discountCents>0)b.append(line(english()?"SUBTOTAL":"JUMLAH ASAL",money(due+discountCents)))
      .append(line(english()?"DISCOUNT":"DISKAUN","-"+money(discountCents)));
    b.append(line("JUMLAH",money(due))).append(line("BAYAR",method));
    if("Tunai".equals(method))b.append(line("TUNAI DITERIMA",money(tendered))).append(line("BAKI PULANGAN",money(tendered-due)));
    return b
      .append("================================\n       TERIMA KASIH!\n   Sila datang lagi.\n").append(ownerReceipt()).append("\n\n").toString();}
  void confirm(String method,int due){completePayment(method,due,due);}
  void confirm(String method,int due,int tendered){completePayment(method,due,tendered);}
  void completePayment(String method,int due,int tendered){
      String saleDay=businessDay();int order=posPrefs().getInt("orders_"+saleDay,0)+1;
      int[] purchased=Arrays.copyOf(qty,qty.length);
      String printed=receipt(method,due,order,tendered);
      try{JSONObject sale=new JSONObject();sale.put("time",timestamp());sale.put("businessDay",saleDay);sale.put("order",order);sale.put("total",due);sale.put("method",method);sale.put("refunded",false);int saleCost=0;for(int id=0;id<purchased.length;id++)if(purchased[id]>0&&!unlimited(id))saleCost+=restockCost(id,purchased[id]);sale.put("costTotal",saleCost);JSONArray soldItems=new JSONArray();for(int amount:purchased)soldItems.put(amount);sale.put("qty",soldItems);JSONArray sales=entries("stock_sales");sales.put(sale);
        if(!posPrefs().edit().putInt("sales_"+saleDay,posPrefs().getInt("sales_"+saleDay,0)+due).putInt("orders_"+saleDay,order).putString("stock_sales",sales.toString()).commit())throw new IOException("Gagal simpan");
      }catch(Exception e){message("Bayaran gagal direkod. Semak simpanan telefon.");return;}
      playPaymentSound();
      Arrays.fill(qty,0);draw();
      previewReceipt(printed,purchased,method,due,order,tendered);
  }

  int saleTotal(JSONObject sale){
    int stored=sale.optInt("total",-1);if(stored>=0)return stored;JSONArray q=sale.optJSONArray("qty");int total=0;if(q!=null)for(int i=0;i<Math.min(q.length(),prices.length);i++)total+=q.optInt(i)*prices[i];return total;
  }
  String saleItemsText(JSONObject sale){
    JSONArray q=sale.optJSONArray("qty");StringBuilder b=new StringBuilder();if(q!=null)for(int i=0;i<Math.min(q.length(),names.length);i++){int n=q.optInt(i);if(n>0){if(b.length()>0)b.append("\n");b.append(names[i]).append(" × ").append(n).append("  ·  ").append(money(n*prices[i]));}}return b.length()==0?"Tiada butiran item":b.toString();
  }
  void saleHistoryChooseDate(){
    if(branchAccounts.staff()){saleHistory(businessDay());return;}
    pickDay("Pilih tarikh history",date(),value->saleHistory(value));
  }
  void saleHistory(String day){
    if(branchAccounts.staff()&&!businessDay().equals(day)){
      message("Pekerja hanya boleh lihat transaksi hari ini.");return;
    }
    JSONArray sales=entries("stock_sales");ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);LinearLayout panel=col();panel.setPadding(dp(14),dp(14),dp(14),dp(14));panel.setBackgroundColor(cream);scroll.addView(panel);
    LinearLayout hero=col();hero.setPadding(dp(14),dp(12),dp(14),dp(12));hero.setBackground(raisedColor(0xff102f4d,14,surfaceAlt));add(hero,text("HISTORY CUSTOMER",20,ink,true),-1,-2);add(hero,text(day,12,gold,true),-1,-2);add(hero,text("Tekan transaksi untuk lihat pembelian atau buat refund.",11,muted,false),-1,-2);add(panel,hero,-1,-2);gap(panel,10);
    int found=0;for(int i=sales.length()-1;i>=0;i--){JSONObject sale=sales.optJSONObject(i);if(sale==null||!day.equals(entryDay(sale)))continue;found++;final int saleIndex=i;int total=saleTotal(sale);boolean refunded=sale.optBoolean("refunded",false);
      LinearLayout card=col();card.setPadding(dp(13),dp(11),dp(13),dp(11));card.setBackground(premiumPanel(13,false));LinearLayout top=row();String time=sale.optString("time");String clock=time.length()>=16?time.substring(11):time;top.addView(text("CUSTOMER #"+sale.optInt("order",found)+"  ·  "+clock,12,muted,true),new LinearLayout.LayoutParams(0,-2,1));add(top,text(money(total),15,refunded?0xffff6b6b:blue,true),-2,-2);add(card,top,-1,-2);gap(card,5);add(card,text(saleItemsText(sale),12,ink,false),-1,-2);gap(card,6);TextView status=chip(refunded?"REFUNDED":"LIHAT / REFUND",refunded?0xff4b2930:0xff203f61,refunded?0xffff6b6b:gold);status.setGravity(Gravity.CENTER);add(card,status,-1,35);if(!refunded)card.setOnClickListener(v->saleDetailRefund(saleIndex));add(panel,card,-1,-2);gap(panel,8);}
    if(found==0)add(panel,text("Tiada pembelian customer pada tarikh ini.",13,muted,false),-1,-2);
    AlertDialog dialog=darkBuilder().setView(scroll).setPositiveButton("TUTUP",null).setNeutralButton("TUKAR TARIKH",(d,w)->saleHistoryChooseDate()).create();applyDarkReportDialog(dialog);
  }
  void saleDetailRefund(int saleIndex){
    JSONArray sales=entries("stock_sales");JSONObject sale=sales.optJSONObject(saleIndex);if(sale==null)return;int total=saleTotal(sale);LinearLayout box=col();box.setPadding(dp(16),dp(12),dp(16),0);box.setBackgroundColor(cream);add(box,text(saleItemsText(sale),14,ink,false),-1,-2);gap(box,10);add(box,text("Jumlah bayaran: "+money(total),16,blue,true),-1,-2);add(box,text(SatayDelivery.isPlatform(sale.optString("method"))?
      "Buat refund di platform dahulu. Rekod ini melaras jualan, bukan keluarkan tunai dari POS.":
      "Refund penuh akan direkod sebagai DUIT KELUAR dan item dipindahkan ke rekod STOK ROSAK dengan alasan Refund Customer.",11,muted,false),-1,-2);
    AlertDialog dialog=darkBuilder().setView(box).setPositiveButton(branchAccounts.staff()?"MOHON REFUND":"REFUND PENUH",null).setNegativeButton("BATAL",null).create();dialog.setOnShowListener(v->{styleDarkDialogNow(dialog);Button ok=dialog.getButton(AlertDialog.BUTTON_POSITIVE);ok.setTextColor(0xffff6b6b);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(gold);ok.setOnClickListener(x->{
      if(branchAccounts.staff())staffSecurity.requestRefund(saleIndex);
      else refundSale(saleIndex);
      dialog.dismiss();
    });});dialog.show();
  }
  void refundSale(int saleIndex){
    if(branchAccounts.staff()){
      message("Refund pekerja memerlukan kelulusan Owner.");return;
    }
    JSONObject transaction=entries("stock_sales").optJSONObject(saleIndex);
    String cloudId=transaction==null?"":transaction.optString("liveOrderId","");
    if(!cloudId.isEmpty()&&live!=null&&live.enabled()){
      if(!live.usable()){message("Refund Live perlu internet. Tiada rekod diubah.");return;}
      live.refund(cloudId,"OWNER",()->refundSaleAuthorized(saleIndex,"OWNER"));
      return;
    }
    refundSaleAuthorized(saleIndex,"OWNER");
  }
  boolean refundSaleAuthorized(int saleIndex,String approvalId){
    if(branchAccounts.staff()&&(approvalId==null||approvalId.isEmpty()||"OWNER".equals(approvalId)))return false;
    try{
      JSONArray sales=entries("stock_sales");JSONObject sale=sales.optJSONObject(saleIndex);if(sale==null||sale.optBoolean("refunded",false)){message("Transaksi ini sudah direfund.");return false;}int refund=saleTotal(sale);JSONArray q=sale.optJSONArray("qty");String now=timestamp();
      JSONArray damage=entries("stock_damage");if(q!=null)for(int i=0;i<Math.min(q.length(),names.length);i++){int n=q.optInt(i);if(n<=0||unlimited(i))continue;JSONObject d=new JSONObject();d.put("time",now);d.put("item",i);d.put("name",names[i]);d.put("qty",n);d.put("cost",restockCost(i,n));d.put("unitCost",costUnit(i));d.put("pack",costPack(i));d.put("note","Refund Customer");d.put("refund",true);damage.put(d);}
      JSONArray cash=entries("cash_entries");JSONObject out=new JSONObject();out.put("time",now);out.put("businessDay",entryDay(sale));out.put("month",entryDay(sale).substring(0,7));out.put("amount",-refund);out.put("category","Refund Customer");out.put("note","Refund transaksi "+sale.optString("time"));if(!SatayDelivery.isPlatform(sale.optString("method")))cash.put(out);
      sale.put("refunded",true);sale.put("refundTime",now);sale.put("refundAmount",refund);
      sale.put("refundApprovalId",approvalId);sales.put(saleIndex,sale);
      JSONArray pending=entries("pending_orders");
      String liveId=sale.optString("liveOrderId");
      for(int i=0;i<pending.length();i++){
        JSONObject candidate=pending.optJSONObject(i);
        if(!orderStillPreparing(candidate))continue;
        if(!liveId.isEmpty()?liveId.equals(candidate.optString("liveId")):
            candidate.optString("liveId").isEmpty()&&candidate.optInt("order",-1)==sale.optInt("order",-2)
              &&entryDay(candidate).equals(entryDay(sale))){
          candidate.put("refunded",true);break;
        }
      }
      android.content.SharedPreferences.Editor ed=posPrefs().edit().putString("stock_sales",sales.toString()).putString("stock_damage",damage.toString()).putString("cash_entries",cash.toString()).putString("pending_orders",pending.toString());if(!ed.commit())throw new IOException();
      draw();message("Refund "+money(refund)+" direkod. Duit keluar dan stok rosak telah dikemas kini.");
      return true;
    }catch(Exception e){message("Refund gagal direkod.");return false;}
  }
  void receiptRule(LinearLayout sheet){View rule=new View(this);rule.setBackgroundColor(0xffe5e7e2);LinearLayout.LayoutParams lp=params(-1,1);lp.setMargins(0,dp(13),0,dp(13));sheet.addView(rule,lp);}
  void receiptRow(LinearLayout sheet,String label,String value,boolean highlight){
    LinearLayout r=row();int receiptText=ink,receiptMuted=muted;TextView left=text(label,highlight?17:13,highlight?blue:receiptMuted,highlight);TextView right=text(value,highlight?20:13,highlight?blue:receiptText,true);
    r.addView(left,new LinearLayout.LayoutParams(0,-2,1));add(r,right,-2,-2);add(sheet,r,-1,-2);
  }
  void receiptRowLight(LinearLayout sheet,String label,String value,boolean highlight){
    LinearLayout r=row();int receiptText=0xff26384c,receiptMuted=0xff66788a;TextView left=text(label,highlight?17:13,highlight?blue:receiptMuted,highlight);TextView right=text(value,highlight?20:13,highlight?blue:receiptText,true);
    r.addView(left,new LinearLayout.LayoutParams(0,-2,1));add(r,right,-2,-2);add(sheet,r,-1,-2);
  }
  void previewReceipt(String printed,int[] purchased,String method,int due,int order,int tendered){
    previewReceipt(printed,purchased,method,due,order,tendered,0);
  }
  void previewReceipt(String printed,int[] purchased,String method,int due,int order,int tendered,int discountCents){
    // Customer receipt uses the same printer-paper preview language as supplier receipts.
    LinearLayout previewFrame=col();previewFrame.setPadding(dp(12),dp(4),dp(12),dp(8));previewFrame.setBackground(shape(cream,20));
    ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(true);previewFrame.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
    int receiptText=0xff26384c,receiptMuted=0xff66788a;
    LinearLayout sheet=col();sheet.setPadding(dp(20),dp(14),dp(20),dp(16));sheet.setBackground(shape(Color.WHITE,10));scroll.addView(sheet);
    ImageView logo=brandLogoBadge(74);
    LinearLayout logoRow=row();logoRow.setGravity(Gravity.CENTER);add(logoRow,logo,74,74);add(sheet,logoRow,-1,-2);gap(sheet,5);
    TextView brand=text(posPrefs().getString("shop_name","SATAY CORNER"),17,blue,true);brand.setGravity(Gravity.CENTER);add(sheet,brand,-1,-2);
    String phone=posPrefs().getString("receipt_phone","");
    TextView contact=text(phone.isEmpty()?"No. telefon belum diisi":"Tel: "+phone,11,receiptMuted,false);contact.setGravity(Gravity.CENTER);add(sheet,contact,-1,-2);
    String email=posPrefs().getString("receipt_email","");if(!email.isEmpty()){TextView mail=text(email,11,receiptMuted,false);mail.setGravity(Gravity.CENTER);add(sheet,mail,-1,-2);}
    receiptRule(sheet);
    receiptRowLight(sheet,"RESIT BAYARAN",String.format(Locale.US,"#%04d",order),false);gap(sheet,4);
    receiptRowLight(sheet,"Tarikh",new SimpleDateFormat("dd/MM/yyyy HH:mm",Locale.US).format(new Date()),false);
    receiptRowLight(sheet,"Branch",branchAccounts.branchName(),true);
    receiptRule(sheet);
    for(int i=0;i<purchased.length;i++)if(purchased[i]>0){receiptRowLight(sheet,names[i],money(prices[i]*purchased[i]),false);
      TextView details=text(purchased[i]+" × "+money(prices[i]),11,receiptMuted,false);add(sheet,details,-1,-2);gap(sheet,10);}
    receiptRule(sheet);
    if(discountCents>0){
      receiptRowLight(sheet,english()?"Subtotal":"Jumlah asal",money(due+discountCents),false);
      receiptRowLight(sheet,english()?"Discount":"Diskaun","-"+money(discountCents),false);
    }
    receiptRowLight(sheet,"JUMLAH",money(due),true);gap(sheet,8);
    receiptRowLight(sheet,"Kaedah bayaran",method,false);
    if("Tunai".equals(method)){gap(sheet,6);receiptRowLight(sheet,"Tunai diterima",money(tendered),false);gap(sheet,6);receiptRowLight(sheet,"BAKI PULANGAN",money(tendered-due),true);}receiptRule(sheet);
    TextView thanks=text("TERIMA KASIH · SILA DATANG LAGI",12,receiptMuted,true);thanks.setGravity(Gravity.CENTER);add(sheet,thanks,-1,-2);
    String owner=ownerDisplay();if(!owner.isEmpty()){gap(sheet,8);TextView owned=text("DIMILIKI OLEH : "+owner,10,receiptMuted,true);owned.setGravity(Gravity.CENTER);add(sheet,owned,-1,-2);}
    AlertDialog dialog=darkBuilder().setTitle("PREVIEW RESIT CUSTOMER").setView(previewFrame)
      .setPositiveButton("Cetak resit",(d,b)->print(printed))
      .setNeutralButton("Share",(d,b)->shareReceiptImage(sheet,"resit-customer"))
      .setNegativeButton("Tutup",null).create();applyDarkReportDialog(dialog);
  }
  void shareReceiptImage(View receiptView,String prefix){
    try{
      int width=receiptView.getWidth();
      if(width<=0)width=dp(560);
      int wSpec=View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY);
      int hSpec=View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED);
      receiptView.measure(wSpec,hSpec);
      int height=Math.max(1,receiptView.getMeasuredHeight());
      receiptView.layout(0,0,width,height);
      Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
      Canvas canvas=new Canvas(bitmap);canvas.drawColor(Color.WHITE);receiptView.draw(canvas);
      ContentValues values=new ContentValues();
      values.put(MediaStore.Images.Media.DISPLAY_NAME,prefix+"-"+new SimpleDateFormat("yyyyMMdd-HHmmss",Locale.US).format(new Date())+".png");
      values.put(MediaStore.Images.Media.MIME_TYPE,"image/png");
      if(Build.VERSION.SDK_INT>=29)values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/WarisanPOS");
      Uri uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
      if(uri==null)throw new IOException("Gagal menyediakan gambar resit");
      try(OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null||!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("Gagal menyimpan gambar resit");}
      Intent share=new Intent(Intent.ACTION_SEND);share.setType("image/png");share.putExtra(Intent.EXTRA_STREAM,uri);share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      startActivity(Intent.createChooser(share,"Share resit"));
    }catch(Exception e){message("Gagal share resit. Cuba semula.");}
  }
  String centerReceipt(String value){if(value==null)value="";value=ui(value).trim();if(value.length()>32)value=value.substring(0,32);int left=Math.max(0,(32-value.length())/2);return String.format(Locale.US,"%"+left+"s%s\n","",value);}
  String ownerDisplay(){String company=posPrefs().getString("company_name","").trim();String reg=posPrefs().getString("company_reg","").trim();if(company.isEmpty()&&reg.isEmpty())return "";if(company.isEmpty())return reg;if(reg.isEmpty())return company;return company+" ("+reg+")";}
  String ownerReceipt(){String company=posPrefs().getString("company_name","").trim();String reg=posPrefs().getString("company_reg","").trim();if(company.isEmpty()&&reg.isEmpty())return "";StringBuilder b=new StringBuilder();b.append(centerReceipt("DIMILIKI OLEH"));if(!company.isEmpty())b.append(centerReceipt(company));if(!reg.isEmpty())b.append(centerReceipt("("+reg+")"));return b.toString();}
  void editShopInfo(String key,String title,String fallback){EditText input=new EditText(this);input.setSingleLine(!"company_hq".equals(key));input.setText(posPrefs().getString(key,fallback));input.setHint(title);styleInput(input);darkBuilder().setTitle(title).setView(input).setPositiveButton("Simpan",(d,w)->{posPrefs().edit().putString(key,input.getText().toString().trim()).apply();message(title+" disimpan");}).setNegativeButton("Batal",null).show();}
  void previewTestReceipt(boolean directPrint){int[] sample=new int[names.length];if(sample.length>0)sample[0]=10;int due=sample.length>0?prices[0]*10:0;String printed=receipt("Tunai",due,1,due);if(directPrint){print(printed);return;}previewReceipt(printed,sample,"Tunai",due,1,due);}
  void choosePrinter(){
    ArrayList<BluetoothDevice> devices=new ArrayList<>();
    BluetoothAdapter adapter=BluetoothAdapter.getDefaultAdapter();
    boolean permissionOk=Build.VERSION.SDK_INT<31
      ||checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED;
    if(permissionOk&&adapter!=null&&adapter.isEnabled()){
      try{devices.addAll(adapter.getBondedDevices());}catch(SecurityException ignored){}
    }
    ArrayList<String> labels=new ArrayList<>();
    labels.add("A4 / Warna / WiFi (Android Print Service)");
    if(!permissionOk)labels.add("Benarkan Bluetooth dan cari printer thermal");
    else if(adapter!=null&&!adapter.isEnabled())labels.add("Hidupkan Bluetooth untuk printer thermal");
    for(BluetoothDevice d:devices){
      String name;
      try{name=d.getName();}catch(SecurityException e){name="Bluetooth";}
      labels.add("THERMAL RESIT · "+name);
    }
    final boolean allowed=permissionOk,bluetoothOff=permissionOk&&adapter!=null&&!adapter.isEnabled();
    darkBuilder().setTitle("Pilih Printer · A4 / Thermal")
      // Android AlertDialog cannot show both setMessage AND setItems: that hid the printer list.
      .setItems(labels.toArray(new String[0]),(dialog,index)->{
        if(index==0){
          getPreferences(0).edit().putString("printer_mode","system").remove("printer").apply();
          message("Printer A4 / WiFi dipilih. Pilih printer dalam dialog Android.");
          if(pendingReceipt!=null){String saved=pendingReceipt;pendingReceipt=null;WarisanPrinting.textA4(this,saved,"Satay Corner Resit");}
          return;
        }
        if(!allowed){
          if(Build.VERSION.SDK_INT>=31)requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},REQUEST_BLUETOOTH);
          return;
        }
        if(bluetoothOff){message("Hidupkan Bluetooth dalam tetapan telefon.");return;}
        int offset=1;
        int dIndex=index-offset;
        if(dIndex<0||dIndex>=devices.size())return;
        BluetoothDevice selected=devices.get(dIndex);
        getPreferences(0).edit().putString("printer",selected.getAddress())
          .putString("printer_mode","thermal").apply();
        message("Printer thermal dipilih.");
        if(pendingReceipt!=null){String saved=pendingReceipt;pendingReceipt=null;print(saved);}
      }).setNegativeButton("Batal",null).show();
  }
  @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
    super.onRequestPermissionsResult(request,permissions,results);
    if(request==REQUEST_BLUETOOTH&&results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)choosePrinter();
    if(request==BranchPresence.REQUEST_LOCATION&&presence!=null)presence.permissionAnswer(results);
  }
  void message(String s){Toast.makeText(this,ui(s),Toast.LENGTH_LONG).show();}
  void playPaymentSound(){try{MediaPlayer player=MediaPlayer.create(this,R.raw.payment_chime);if(player==null)return;player.setVolume(.85f,.85f);player.setOnCompletionListener(MediaPlayer::release);player.setOnErrorListener((mp,what,extra)->{mp.release();return true;});player.start();}catch(Exception ignored){}}
  void printLogo(OutputStream out)throws Exception{
    Bitmap source=shopLogoBitmap();
    if(source==null)return;
    int side=Math.min(source.getHeight(),source.getWidth());
    Bitmap square=Bitmap.createBitmap(source,
      (source.getWidth()-side)/2,(source.getHeight()-side)/2,side,side);
    Bitmap image=Bitmap.createScaledBitmap(square,192,192,true);
    out.write(new byte[]{27,97,1}); // pusatkan logo
    out.write(new byte[]{29,118,48,0,24,0,(byte)192,0}); // ESC/POS 192 x 192
    int[][] dither={{0,8,2,10},{12,4,14,6},{3,11,1,9},{15,7,13,5}};
    for(int y=0;y<192;y++)for(int bx=0;bx<24;bx++){
      int bits=0;
      for(int bit=0;bit<8;bit++){
        int x=bx*8+bit,c=image.getPixel(x,y);
        int gray=(Color.red(c)*30+Color.green(c)*59+Color.blue(c)*11)/100;
        int dx=x-96,dy=y-96;
        if(dx*dx+dy*dy<90*90&&gray<115+dither[y%4][x%4]*6)bits|=128>>bit;
      }
      out.write(bits);
    }
    out.write(new byte[]{10,27,97,0});
    image.recycle();square.recycle();source.recycle();
  }
  void print(String receipt){
    // Localize only the outgoing copy; saved JSON/receipt data stays intact.
    printLocalized(ui(receipt));
  }
  void printLocalized(String receipt){
    String address=getPreferences(0).getString("printer","");
    String mode=getPreferences(0).getString("printer_mode",address.isEmpty()?"system":"thermal");
    if(!"thermal".equals(mode)){
      // Android's PrintManager detects installed A4/Wi-Fi/color print services.
      WarisanPrinting.textA4(this,receipt,"Satay Corner Resit");
      return;
    }
    if(address.isEmpty()){
      pendingReceipt=receipt;
      darkBuilder().setTitle("Pilih printer thermal")
        .setMessage("Belum ada printer thermal dipilih. Order dan bayaran tidak dibatalkan.")
        .setPositiveButton("PILIH PRINTER",(d,w)->choosePrinter())
        .setNegativeButton("TANPA CETAK",(d,w)->pendingReceipt=null).show();
      return;
    }
    new Thread(()->{
      BluetoothSocket socket=null;
      try{
        if(Build.VERSION.SDK_INT>=31&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)
          throw new SecurityException("Benarkan akses Bluetooth dahulu melalui Setting → Bill / Resit.");
        BluetoothAdapter adapter=BluetoothAdapter.getDefaultAdapter();
        if(adapter==null||!adapter.isEnabled())throw new IOException("Bluetooth belum hidup");
        socket=adapter.getRemoteDevice(address).createRfcommSocketToServiceRecord(printerUuid);
        socket.connect();
        OutputStream out=socket.getOutputStream();
        out.write(new byte[]{27,64});  // ESC @ printer reset
        // Text FIRST and logo opt-in only, avoiding old behaviour where printer stopped after raster logo.
        int cut=receipt.indexOf('\n');
        String title=cut>=0?receipt.substring(0,cut+1):receipt+"\n";
        String detail=cut>=0?receipt.substring(cut+1):"";
        out.write(new byte[]{27,97,1,27,69,1});
        out.write(title.getBytes("windows-1252"));
        out.write(new byte[]{27,69,0,27,97,0});
        out.write(detail.getBytes("windows-1252"));
        out.write(new byte[]{10,10,10});
        out.flush();
        // Logo remains optional: many older low-memory ESC/POS printers choke on large raster data.
        if(getPreferences(0).getBoolean("printer_logo",false)){
          try{printLogo(out);out.flush();}catch(Exception ignored){}
        }
        runOnUiThread(()->message("Resit dihantar kepada printer thermal"));
      }catch(Exception e){
        String reason=e.getMessage();
        runOnUiThread(()->darkBuilder().setTitle("Cetakan gagal")
          .setMessage((reason==null?"Sambungan printer gagal.":reason)+
            "\n\nOrder/bayaran telah disimpan. Pilih printer lain atau cuba cetak semula.")
          .setPositiveButton("PILIH PRINTER",(d,w)->{pendingReceipt=receipt;choosePrinter();})
          .setNegativeButton("Tutup",null).show());
      }finally{if(socket!=null)try{socket.close();}catch(Exception ignored){}}
    }).start();
  }

  int damagedQty(int id){int n=0;JSONArray list=entries("stock_damage");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e!=null&&!e.optBoolean("stockReset",false)&&e.optInt("item",-1)==id)n+=e.optInt("qty");}return n;}
  int damageTotal(String month){int n=0;JSONArray list=entries("stock_damage");for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e!=null&&entryDay(e).startsWith(month+"-"))n+=e.optInt("cost");}return n;}
  void resetStockRecords(){try{JSONArray losses=entries("stock_damage");for(int i=0;i<losses.length();i++)losses.getJSONObject(i).put("stockReset",true);posPrefs().edit().remove("stock_entries").remove("stock_sales").putString("stock_damage",losses.toString()).commit();}catch(Exception e){message("Reset gagal");}}
  void damageLiveEntry(int id){
    if(!branchAccounts.owner()||live==null||!live.usable()){
      message("Owner mesti online untuk merekod stok rosak Live.");return;
    }
    if(costUnit(id)<=0){
      message("Tetapkan harga mentah dahulu untuk mengira kerugian.");
      editMenuPrice(id);return;
    }
    if(stock(id)<=0){message("Stok Live sudah habis.");return;}
    LinearLayout form=col();form.setPadding(dp(18),dp(6),dp(18),0);
    add(form,text("Baki Cloud: "+stock(id)+" · Kos "+money(costUnit(id))+
      " / "+costPack(id)+" unit",12,ink,true),-1,-2);
    EditText qtyInput=new EditText(this);
    qtyInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    qtyInput.setHint(ui("Kuantiti rosak"));styleInput(qtyInput);add(form,qtyInput,-1,-2);
    EditText reason=new EditText(this);
    reason.setHint(ui("Sebab: basi / jatuh / terbakar"));
    styleInput(reason);add(form,reason,-1,-2);
    AlertDialog dlg=darkBuilder().setTitle("STOK ROSAK LIVE · "+names[id])
      .setMessage("Stok rosak akan ditolak daripada Firestore dahulu, "+
        "kemudian direkodkan sebagai kerugian pada telefon Owner.")
      .setView(form).setPositiveButton("SAHKAN ROSAK",null)
      .setNegativeButton("BATAL",null).create();
    dlg.setOnShowListener(v->{
      styleDarkDialogNow(dlg);
      dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->{
        try{
          final int count=Integer.parseInt(qtyInput.getText().toString().trim());
          final String note=reason.getText().toString().trim();
          if(count<=0||count>stock(id)||count>100000||note.isEmpty()){
            message("Semak kuantiti dan nyatakan sebab rosak.");return;
          }
          final int loss=restockCost(id,count),unitPrice=costUnit(id),pack=costPack(id);
          live.adjustStockDelta(id,-count,"ROSAK: "+
            note.substring(0,Math.min(note.length(),42)),()->{
            try{
              JSONObject record=new JSONObject();
              record.put("time",timestamp());record.put("businessDay",businessDay());
              record.put("item",id);record.put("name",names[id]);
              record.put("qty",count);record.put("cost",loss);
              record.put("unitCost",unitPrice);record.put("pack",pack);
              record.put("note",note);record.put("cloudManaged",true);
              JSONArray history=entries("stock_damage");history.put(record);
              if(!posPrefs().edit().putString("stock_damage",history.toString()).commit())
                throw new IOException("Gagal simpan");
              qty[id]=Math.min(qty[id],stock(id));
              message("Stok Live ditolak "+count+" · kerugian "+money(loss));
            }catch(Exception e){
              message("Stok Cloud SUDAH ditolak, tetapi rekod kos telefon gagal. "+
                "Rujuk History Perubahan Stok Live sebelum cuba lagi.");
            }
          });
          dlg.dismiss();
        }catch(Exception e){message("Masukkan kuantiti rosak yang sah.");}
      });
    });
    dlg.show();
  }
  void damageEntry(int id){
    if(!branchAccounts.owner()){message("Hanya Owner boleh rekod stok rosak selepas menerima laporan pekerja.");return;}
    if(live!=null&&live.enabled()){damageLiveEntry(id);return;}
if(costUnit(id)<=0){message("Tetapkan harga mentah dahulu untuk kira kerugian");editMenuPrice(id);return;}if(stock(id)==0){message("Tiada stok untuk direkod rosak");return;}LinearLayout form=col();form.setPadding(dp(18),dp(6),dp(18),0);
    add(form,text("Baki: "+stock(id)+" unit · Kos "+money(costUnit(id))+" / "+costPack(id)+" unit",13,ink,true),-1,-2);
    EditText units=new EditText(this);units.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);units.setHint(ui("Bilangan stok rosak"));styleInput(units);add(form,units,-1,-2);
    EditText reason=new EditText(this);reason.setHint(ui("Sebab: basi / jatuh / terbakar"));styleInput(reason);add(form,reason,-1,-2);
    TextView preview=text("Kerugian ikut harga mentah semasa",13,0xffb54743,true);add(form,preview,-1,-2);
    units.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void afterTextChanged(android.text.Editable e){}public void onTextChanged(CharSequence s,int a,int b,int c){try{int n=Integer.parseInt(s.toString());preview.setText(n>0&&n<=stock(id)?"Nilai stok rosak: "+money(restockCost(id,n)):"Bilangan mesti 1 hingga "+stock(id));}catch(Exception e){preview.setText(ui("Masukkan bilangan stok rosak"));}}});
    AlertDialog dialog=darkBuilder().setTitle("Stok rosak · "+names[id]).setView(form).setPositiveButton("Simpan",null).setNegativeButton("Batal",null).create();
    dialog.setOnShowListener(v->{styleDarkDialogNow(dialog);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->{try{int n=Integer.parseInt(units.getText().toString().trim());String note=reason.getText().toString().trim();if(n<=0||n>stock(id)||note.isEmpty()){message("Semak bilangan dan isi sebab rosak");return;}
      JSONObject e=new JSONObject();e.put("time",timestamp());e.put("businessDay",businessDay());e.put("item",id);e.put("name",names[id]);e.put("qty",n);e.put("cost",restockCost(id,n));e.put("unitCost",costUnit(id));e.put("pack",costPack(id));e.put("note",note);JSONArray list=entries("stock_damage");list.put(e);
      if(!posPrefs().edit().putString("stock_damage",list.toString()).commit())throw new IOException();qty[id]=Math.min(qty[id],stock(id));dialog.dismiss();draw();message("Stok rosak direkod · kerugian "+money(e.optInt("cost")));
     }catch(Exception e){message("Gagal simpan. Semak bilangan dan simpanan telefon.");}});});dialog.show();}
  void damageHistory(){JSONArray list=entries("stock_damage");ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);LinearLayout panel=col();panel.setPadding(dp(14),dp(10),dp(14),dp(14));panel.setBackgroundColor(cream);scroll.addView(panel);boolean dayMode=activePage==1||activePage==13||cashDailyMode;String day=(activePage==1||activePage==13)?selectedStockDay:selectedCashDay;String month=selectedMonth;int totalLoss=0,countLoss=0;
    for(int i=list.length()-1;i>=0;i--){JSONObject e=list.optJSONObject(i);if(e==null||e.optBoolean("stockReset",false))continue;String d=entryDay(e);if(dayMode?!day.equals(d):!d.startsWith(month+"-"))continue;countLoss++;totalLoss+=e.optInt("cost");LinearLayout card=col();card.setPadding(dp(12),dp(10),dp(12),dp(10));card.setBackground(premiumPanel(11,false));LinearLayout r=row();r.addView(text(e.optString("name","Stok"),14,ink,true),new LinearLayout.LayoutParams(0,-2,1));add(r,text(money(e.optInt("cost")),14,0xffd45a55,true),-2,-2);add(card,r,-1,-2);add(card,text(e.optString("time")+"  ·  "+e.optInt("qty")+" unit",11,muted,true),-1,-2);String note=e.optString("note");if(!note.isEmpty())add(card,text(note,12,muted,false),-1,-2);add(panel,card,-1,-2);gap(panel,7);}
    LinearLayout summary=col();summary.setPadding(dp(12),dp(10),dp(12),dp(10));summary.setBackground(raisedColor(0xff2b3f55,11,surfaceAlt));add(summary,text("JUMLAH KERUGIAN",11,muted,true),-1,-2);add(summary,text(money(totalLoss),21,totalLoss>0?0xffd45a55:blue,true),-1,-2);panel.addView(summary,0);if(countLoss==0){TextView empty=text("Tiada stok rosak untuk tempoh ini.",13,muted,false);empty.setPadding(0,dp(12),0,0);add(panel,empty,-1,-2);}AlertDialog reportDialog=darkBuilder().setTitle("Stok rosak · "+(dayMode?day:monthLabel(month))).setView(scroll).setPositiveButton("Tutup",null).create();applyDarkReportDialog(reportDialog);}
  int[][] cashSeries(String month){int days=daysInMonth(month);int[][] values=new int[3][days];for(int d=0;d<days;d++)values[0][d]=posPrefs().getInt("sales_"+month+String.format(Locale.US,"-%02d",d+1),0);
    for(String key:new String[]{"cash_entries","stock_damage"}){JSONArray list=entries(key);for(int i=0;i<list.length();i++){JSONObject e=list.optJSONObject(i);if(e==null||(key.equals("cash_entries")&&legacySupplierRestock(e)))continue;String day=entryDay(e);if(!day.startsWith(month+"-"))continue;try{int d=Integer.parseInt(day.substring(8,10))-1;if(d<0||d>=days)continue;if(key.equals("stock_damage"))values[2][d]+=e.optInt("cost");else{int n=e.optInt("amount");values[n>=0?0:1][d]+=Math.abs(n);}}catch(Exception ignored){}}}return values;}
  void cashDaily(String month){int[][] v=cashSeries(month);ScrollView scroll=new ScrollView(this);LinearLayout panel=col();panel.setPadding(dp(16),dp(12),dp(16),dp(14));panel.setBackgroundColor(cream);scroll.addView(panel);String[] labels=new String[v[0].length];for(int d=0;d<labels.length;d++)labels[d]=(d==0||(d+1)%5==0)?""+(d+1):"";add(panel,text("PECAHAN HARIAN · "+monthLabel(month),13,gold,true),-1,-2);add(panel,text("Graf harian: Masuk / Jualan",11,muted,false),-1,-2);add(panel,new SalesChart(v[0],labels),-1,150);gap(panel,8);add(panel,text("Graf harian: Duit Keluar",11,muted,false),-1,-2);add(panel,new SalesChart(v[1],labels),-1,150);gap(panel,8);add(panel,text("Graf harian: Stok Rosak",11,muted,false),-1,-2);add(panel,new SalesChart(v[2],labels),-1,150);gap(panel,10);for(int d=0;d<v[0].length;d++)if(v[0][d]!=0||v[1][d]!=0||v[2][d]!=0){LinearLayout c=col();c.setPadding(dp(11),dp(8),dp(11),dp(8));c.setBackground(premiumPanel(10,false));add(c,text((d+1)+" "+monthLabel(month),11,muted,true),-1,-2);add(c,text("Masuk "+money(v[0][d])+"   •   Keluar "+money(v[1][d])+"   •   Rosak "+money(v[2][d]),11,ink,false),-1,-2);add(panel,c,-1,-2);gap(panel,5);}AlertDialog reportDialog=darkBuilder().setTitle("Pecahan harian").setView(scroll).setPositiveButton("Tutup",null).create();applyDarkReportDialog(reportDialog);}

  class SalesPieChart extends View{
    Paint p=new Paint(1);int[] sold;
    SalesPieChart(int[] values){super(MainActivity.this);sold=Arrays.copyOf(values,values.length);}
    protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight(),cx=w*.30f,cy=h*.50f,r=Math.min(w*.22f,h*.38f);int[] colors={0xff2f80ed,0xffff8a34,0xff25c77a,0xffffcf4a,0xff9b6dff,0xffff5f70,0xff5bc0de};float total=0;float[] values=new float[names.length];for(int i=0;i<names.length;i++){values[i]=sold[i]*prices[i];total+=values[i];}if(total<=0){p.setColor(0xff294563);c.drawCircle(cx,cy,r,p);p.setColor(muted);p.setTextSize(dp(12));p.setTextAlign(Paint.Align.CENTER);c.drawText("Tiada jualan",cx,cy+dp(4),p);return;}float start=-90;for(int i=0;i<values.length;i++){if(values[i]<=0)continue;float sweep=values[i]*360f/total;p.setColor(colors[i%colors.length]);c.drawArc(cx-r,cy-r,cx+r,cy+r,start,sweep,true,p);start+=sweep;}p.setColor(surface);c.drawCircle(cx,cy,r*.52f,p);p.setColor(ink);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(13));p.setTypeface(Typeface.DEFAULT_BOLD);c.drawText(money((int)total),cx,cy+dp(5),p);p.setTextAlign(Paint.Align.LEFT);p.setTypeface(Typeface.DEFAULT);float y=dp(30);for(int i=0;i<names.length;i++){if(values[i]<=0)continue;p.setColor(colors[i%colors.length]);c.drawCircle(w*.57f,y-dp(4),dp(5),p);p.setColor(ink);p.setTextSize(dp(10));String label=(i<3?"Sate · ":"")+names[i].replace("Sate ","");c.drawText(label,w*.60f,y,p);p.setColor(muted);p.setTextAlign(Paint.Align.RIGHT);c.drawText(String.format(Locale.US,"%.1f%%",values[i]*100f/total),w-dp(12),y,p);p.setTextAlign(Paint.Align.LEFT);y+=dp(24);}}
  }
  class CashDonutChart extends View {
    final int[] totals=new int[3];
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    final String[] labels={"Masuk","Keluar","Rosak"};

    CashDonutChart(String month){
      super(MainActivity.this);
      int[][] v=cashSeries(month);
      for(int k=0;k<3;k++)for(int n:v[k])totals[k]+=Math.abs(n);
      setContentDescription("Graf bulat duit masuk, duit keluar dan stok rosak. Nilai tepat tersedia dalam Pecahan harian graf.");
    }

    @Override protected void onDraw(Canvas c){
      super.onDraw(c);
      float w=getWidth(),h=getHeight();
      float cx=w*.50f,cy=dp(118),outer=dp(78),stroke=dp(27);
      float sum=totals[0]+totals[1]+totals[2];
      int[] colors=themeLight?
        new int[]{0xff087F65,0xffB42332,0xff986300}:
        new int[]{0xff4ADEB9,0xffff727B,0xffFFC46C};

      p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(stroke);p.setStrokeCap(Paint.Cap.BUTT);
      android.graphics.RectF oval=new android.graphics.RectF(cx-outer,cy-outer,cx+outer,cy+outer);
      if(sum<=0){
        p.setColor(themeLight?0xffD7E2EE:surfaceAlt);c.drawArc(oval,-90,360,false,p);
      }else{
        float angle=-90f;
        for(int k=0;k<3;k++){
          if(totals[k]<=0)continue;
          float sweep=360f*totals[k]/sum;
          p.setColor(colors[k]);c.drawArc(oval,angle,sweep,false,p);angle+=sweep;
        }
      }

      p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.DEFAULT_BOLD);
      p.setColor(ink);p.setTextSize(dp(12));c.drawText("ALIRAN DUIT",cx,cy-dp(5),p);
      p.setTypeface(Typeface.DEFAULT);p.setColor(muted);p.setTextSize(dp(10));c.drawText("bulan dipilih",cx,cy+dp(13),p);

      float y=h-dp(35);float slot=w/3f;
      for(int k=0;k<3;k++){
        float x=slot*k+slot/2f;
        p.setColor(colors[k]);c.drawCircle(x-dp(30),y-dp(9),dp(4),p);
        p.setColor(ink);p.setTextAlign(Paint.Align.LEFT);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(dp(10));c.drawText(ui(labels[k]),x-dp(21),y-dp(5),p);
        p.setColor(ink);p.setTypeface(Typeface.DEFAULT);p.setTextSize(dp(10));c.drawText(money(totals[k]),x-dp(30),y+dp(13),p);
      }
    }
  }
  void backupPicker(boolean restore){Intent intent=new Intent(restore?Intent.ACTION_OPEN_DOCUMENT:Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType(restore?"*/*":"application/json");if(!restore)intent.putExtra(Intent.EXTRA_TITLE,"WarisanPOS-Backup-"+date()+".json");try{startActivityForResult(intent,restore?IMPORT_BACKUP:EXPORT_BACKUP);}catch(Exception e){message("Pilihan fail tidak dapat dibuka");}}
  JSONObject backupJson()throws JSONException{return backupJsonFor(posPrefs());}
  boolean isLegacyGatewaySetting(String key){
    return java.util.Arrays.asList("payment_provider","payment_merchant_id","payment_api_key","payment_secret","payment_base_url","payment_collection_id","payment_callback_url","payment_redirect_url","payment_customer_email").contains(key);
  }
  JSONObject backupJsonFor(android.content.SharedPreferences source)throws JSONException{
    JSONObject root=new JSONObject(),data=new JSONObject();
    root.put("app","my.warisan.pos");root.put("format",1);root.put("created",timestamp());
    for(Map.Entry<String,?> e:source.getAll().entrySet()){
      if(isLegacyGatewaySetting(e.getKey()))continue;
      Object value=e.getValue();JSONObject item=new JSONObject();
      String type=value instanceof Integer?"int":value instanceof Long?"long":value instanceof Float?"float":value instanceof Boolean?"boolean":value instanceof Set?"set":"string";
      item.put("type",type);
      item.put("value",value instanceof Set?new JSONArray((Set<?>)value):value);
      data.put(e.getKey(),item);
    }
    root.put("preferences",data);return root;
  }
  void snapshotBeforeUpdate317(){
    // On-device recovery copies are made BEFORE any update migration or cloud recovery.
    // Data stays in original SharedPreferences; no clear/delete, no automatic restore.
    android.content.SharedPreferences safeguard=getSharedPreferences("warisan_upgrade_safeguard",MODE_PRIVATE);
    if(safeguard.getBoolean("snapshot_317_done",false))return;
    try{
      android.content.SharedPreferences legacy=getPreferences(0);
      if(!legacy.getAll().isEmpty()){
        java.io.File file=new java.io.File(getFilesDir(),"before-update-317-legacy.json");
        if(!file.exists())try(java.io.FileOutputStream out=new java.io.FileOutputStream(file)){
          out.write(backupJsonFor(legacy).toString().getBytes(StandardCharsets.UTF_8));out.getFD().sync();
        }
      }
      if(branchAccounts!=null&&branchAccounts.active()&&posPrefs()!=legacy&&!posPrefs().getAll().isEmpty()){
        java.io.File file=new java.io.File(getFilesDir(),"before-update-317-branch.json");
        if(!file.exists())try(java.io.FileOutputStream out=new java.io.FileOutputStream(file)){
          out.write(backupJson().toString().getBytes(StandardCharsets.UTF_8));out.getFD().sync();
        }
      }
      safeguard.edit().putBoolean("snapshot_317_done",true).commit();
    }catch(Exception e){message("Salinan sebelum kemas kini gagal. Sila backup ke telefon dahulu.");}
  }
  com.google.firebase.firestore.DocumentReference branchCloudBackup(){
    if(branchAccounts!=null&&branchAccounts.active())
      return firestore.collection("workspaces").document(branchAccounts.ownerUid())
        .collection("branches").document(branchAccounts.branchId())
        .collection("backups").document("current");
    FirebaseUser u=firebaseAuth.getCurrentUser();
    return firestore.collection("users").document(u.getUid()).collection("warisanpos").document("current");
  }
  void syncToCloud(){
  if(branchAccounts.staff()){message("Backup hanya Owner.");return;}
  FirebaseUser user=firebaseAuth.getCurrentUser();

  if(user==null){
    message("Sila sambungkan akaun Google dahulu");
    return;
  }

  if(cloudSyncBusy)return;
  cloudSyncBusy=true;

  try{
    Map<String,Object> cloudData=new HashMap<>();
    cloudData.put("backup",backupJson().toString());
    cloudData.put("updatedAt",System.currentTimeMillis());

    branchCloudBackup()
      .set(cloudData,SetOptions.merge())
      .addOnSuccessListener(v->{
        cloudSyncBusy=false;
        message("Data berjaya sync ke Google");
      })
      .addOnFailureListener(e->{
        cloudSyncBusy=false;
        message("Sync gagal: "+e.getMessage());
      });

  }catch(Exception e){
    cloudSyncBusy=false;
    message("Sync gagal: "+e.getMessage());
  }
  }void restoreFromCloud(){
    if(branchAccounts.staff()){message("Pulih cloud hanya Owner.");return;}
    FirebaseUser user=firebaseAuth.getCurrentUser();

    if(user==null){
      message("Sila sambungkan akaun Google dahulu");
      return;
    }

    if(cloudSyncBusy)return;
    cloudSyncBusy=true;

    branchCloudBackup()
      .get()
      .addOnSuccessListener(doc->{
        cloudSyncBusy=false;

        if(!doc.exists()){
          message("Backup Google belum ada");
          return;
        }

        String backup=doc.getString("backup");
        if(backup==null || backup.trim().isEmpty()){
          message("Backup Google kosong");
          return;
        }

        try{
          JSONObject root=new JSONObject(backup);
          JSONObject data;

          // Format backup WarisanPOS semasa:
          // {app, format, created, preferences:{...}}
          if(root.has("preferences") && root.opt("preferences") instanceof JSONObject){
            data=root.getJSONObject("preferences");
          }else{
            // Sokongan backup lama yang menyimpan preferences terus di root.
            data=root;
            data.remove("app");
            data.remove("version");
            data.remove("createdAt");
            data.remove("format");
            data.remove("created");
          }

          validateBackup(data);

          darkBuilder()
            .setTitle("Pulihkan dari Google?")
            .setMessage("Data semasa akan digantikan dengan backup Google. Salinan data semasa akan disimpan dahulu dalam telefon.")
            .setPositiveButton("Pulihkan",(d,w)->restoreBackup(data))
            .setNegativeButton("Batal",null)
            .show();

        }catch(Exception e){
          message("Gagal pulihkan backup: "+e.getMessage());
        }
      })
      .addOnFailureListener(e->{
        cloudSyncBusy=false;
        message("Gagal ambil backup: "+e.getMessage());
      });
  }
  void readBackup(Uri uri){try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException();java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] bytes=new byte[8192];int n;while((n=in.read(bytes))!=-1){if(out.size()+n>32*1024*1024)throw new IOException("Fail terlalu besar");out.write(bytes,0,n);}JSONObject root=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));if(!"my.warisan.pos".equals(root.getString("app"))||root.getInt("format")!=1)throw new IOException("Format backup tidak serasi");JSONObject data=root.getJSONObject("preferences");validateBackup(data);darkBuilder().setTitle("Pulihkan backup?").setMessage("Backup: "+root.optString("created")+"\nData semasa akan digantikan dengan backup ini. Salinan sebelum pulih disimpan dalam telefon. Gambar menu mungkin perlu dipilih semula jika berpindah telefon.").setPositiveButton("Pulihkan",(d,w)->restoreBackup(data)).setNegativeButton("Batal",null).show();}catch(Exception e){message("Backup tidak sah. Data semasa tidak diubah.");}}
  void validateBackup(JSONObject data) throws Exception {
    if(data==null)throw new Exception("Backup kosong");

    Iterator<String> keys=data.keys();
    while(keys.hasNext()){
      String key=keys.next();
      Object raw=data.opt(key);

      if(raw==null || raw==JSONObject.NULL)continue;
      if(!(raw instanceof JSONObject))
        throw new Exception("Format "+key+" tidak sah");

      JSONObject item=(JSONObject)raw;
      String type=item.optString("type","");
      if(type.isEmpty())
        throw new Exception("No value for type pada "+key);

      if(!item.has("value"))
        throw new Exception("No value pada "+key);

      Object value=item.opt("value");

      if("int".equals(type)){
        if(!(value instanceof Number))Integer.parseInt(String.valueOf(value));
      }else if("long".equals(type)){
        if(!(value instanceof Number))Long.parseLong(String.valueOf(value));
      }else if("float".equals(type)){
        Float.parseFloat(String.valueOf(value));
      }else if("boolean".equals(type)){
        if(!(value instanceof Boolean) &&
           !"true".equalsIgnoreCase(String.valueOf(value)) &&
           !"false".equalsIgnoreCase(String.valueOf(value)))
          throw new Exception("Boolean "+key+" tidak sah");
      }else if("string".equals(type)){
        if(value==JSONObject.NULL)throw new Exception("String "+key+" kosong");
      }else if("set".equals(type)){
        if(!(value instanceof JSONArray))
          throw new Exception("Set "+key+" tidak sah");
      }else{
        throw new Exception("Jenis "+type+" tidak disokong");
      }

      // Lima rekod utama disimpan sebagai JSON array dalam String.
      if(("stock_entries".equals(key) ||
          "stock_sales".equals(key) ||
          "stock_damage".equals(key) ||
          "cash_entries".equals(key) ||
          "custom_menu".equals(key)) && "string".equals(type)){
        new JSONArray(String.valueOf(value));
      }
    }
  }
  void restoreBackup(JSONObject data){
    try{
      validateBackup(data);

      // Simpan snapshot data semasa sebelum overwrite.
      try(java.io.FileOutputStream out=openFileOutput("before-restore.json",MODE_PRIVATE)){
        out.write(backupJson().toString().getBytes(StandardCharsets.UTF_8));
        out.getFD().sync();
      }

      android.content.SharedPreferences.Editor editor=posPrefs().edit().clear();
      Iterator<String> keys=data.keys();

      while(keys.hasNext()){
        String key=keys.next();
        if(isLegacyGatewaySetting(key))continue;
        JSONObject e=data.getJSONObject(key);
        String type=e.getString("type");
        Object value=e.opt("value");

        switch(type){
          case "int":
            editor.putInt(key,value instanceof Number?((Number)value).intValue():Integer.parseInt(String.valueOf(value)));
            break;
          case "long":
            editor.putLong(key,value instanceof Number?((Number)value).longValue():Long.parseLong(String.valueOf(value)));
            break;
          case "float":
            editor.putFloat(key,Float.parseFloat(String.valueOf(value)));
            break;
          case "boolean":
            editor.putBoolean(key,value instanceof Boolean?(Boolean)value:Boolean.parseBoolean(String.valueOf(value)));
            break;
          case "string":
            editor.putString(key,value==JSONObject.NULL?"":String.valueOf(value));
            break;
          case "set":
            Set<String> values=new HashSet<>();
            JSONArray a=e.getJSONArray("value");
            for(int i=0;i<a.length();i++)values.add(a.getString(i));
            editor.putStringSet(key,values);
            break;
          default:
            throw new IOException("Jenis data tidak disokong: "+type);
        }
      }

      if(!editor.commit())throw new IOException("Gagal menulis data");
      loadMenu();
      cachedStock=null;
      Arrays.fill(qty,0);
      draw();
      message("Backup berjaya dipulihkan");
    }catch(Exception e){
      message("Pemulihan gagal: "+e.getMessage());
    }
  }

  void snapshotBeforeUpdate(){if(posPrefs().getInt("data_version",0)>=20)return;try{if(!posPrefs().getAll().isEmpty()){java.io.File file=new java.io.File(getFilesDir(),"before-update-20.json");if(!file.exists())try(java.io.FileOutputStream out=new java.io.FileOutputStream(file)){out.write(backupJson().toString().getBytes(StandardCharsets.UTF_8));out.getFD().sync();}}posPrefs().edit().putInt("data_version",20).commit();}catch(Exception e){message("Salinan sebelum update gagal. Eksport backup melalui Setting.");}}
  void recoverInternal(){
    String[] files={"before-update-317-legacy.json","before-update-317-branch.json","before-update-20.json","before-restore.json"};
    String[] labels={"Data asal sebelum update v3.17","Data branch sebelum update v3.17","Sebelum update 3.15","Sebelum pemulihan terakhir"};
    darkBuilder().setTitle("Pilih salinan dalaman")
      .setMessage("Pemulihan adalah pilihan manual. Update app tidak memulihkan atau mengosongkan data sendiri.")
      .setItems(labels,(d,index)->{
        java.io.File file=new java.io.File(getFilesDir(),files[index]);
        if(!file.exists()){message("Salinan ini belum tersedia");return;}
        readBackup(Uri.fromFile(file));
      }).setNegativeButton("Batal",null).show();
  }

}
