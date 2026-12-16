package my.warisan.pos;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Seven display-only themes. A single device preference is used regardless of
 * Owner/Staff/branch; this never touches POS stock, sales, Firestore, receipts,
 * payments, or any branch-scoped preferences.
 */
final class WarisanTheme {
  private static final String PREFS = "warisan_theme";
  private static final String KEY = "selected_theme";
  static final String DEFAULT = "orange";

  static final class Palette {
    final String id,name,description;
    final int background,card,cardAlt,text,subtle,accent,primary;
    final int onPrimary,onAccent,navUnselected,navUnselectedText;
    final boolean light;
    Palette(String id,String name,String description,String background,String card,
      String cardAlt,String text,String subtle,String accent,String primary,
      String onPrimary,String onAccent,String navUnselected,String navUnselectedText,
      boolean light){
      this.id=id;this.name=name;this.description=description;
      this.background=Color.parseColor(background);
      this.card=Color.parseColor(card);
      this.cardAlt=Color.parseColor(cardAlt);
      this.text=Color.parseColor(text);
      this.subtle=Color.parseColor(subtle);
      this.accent=Color.parseColor(accent);
      this.primary=Color.parseColor(primary);
      this.onPrimary=Color.parseColor(onPrimary);
      this.onAccent=Color.parseColor(onAccent);
      this.navUnselected=Color.parseColor(navUnselected);
      this.navUnselectedText=Color.parseColor(navUnselectedText);
      this.light=light;
    }
  }

  private static final Palette[] THEMES = new Palette[]{
    new Palette("satay_premium","Satay Premium","Merah marun + emas + arang",
      "#100B0B","#251719","#44282B","#FFF8ED","#D8BDB5",
      "#FFC857","#9C202C","#FFFFFF","#19110D","#2C1A1B","#F4D8CD",false),
    new Palette("orange","Warisan Dark","Hitam arang + oren moden",
      "#111111","#1C1C1E","#303033","#F5F5F7","#B7B7C0",
      "#FF8A4C","#FF8A4C","#19120E","#19120E","#1C1C1E","#B7B7C0",false),
    new Palette("classic","Warisan Classic","Biru gelap + emas",
      "#071422","#122840","#203F61","#EEF4FC","#A6B7CC",
      "#DAA630","#356BBC","#FFFFFF","#131822","#143A65","#FFFFFF",false),
    new Palette("black","Black Gold","Hitam + emas premium",
      "#090A0C","#1B1D22","#303136","#FFF8E8","#B4B0A4",
      "#F6C653","#B58A36","#151515","#191919","#25262A","#E3D5BA",false),
    new Palette("carbon","Carbon Red","Graphite + merah",
      "#101215","#23272C","#393D42","#F8F8F8","#B3BAC3",
      "#FF685D","#D83735","#FFFFFF","#1A1A1A","#2D3136","#E5E9ED",false),
    new Palette("jade","Jade Dark","Hijau zamrud",
      "#061C19","#12352D","#225345","#F0FFF8","#A9D0BF",
      "#B4E3AE","#0C765D","#FFFFFF","#08241E","#194339","#E2F7EA",false),
    new Palette("light","Clean Blue","Putih + biru moden",
      "#EAF1F9","#FFFFFF","#DBE7F6","#1B2E49","#4F6684",
      "#1D5FC0","#276ECF","#FFFFFF","#FFFFFF","#DBE7F6","#254467",true)
  };

  static Palette byId(String id){
    for(Palette p:THEMES)if(p.id.equals(id))return p;
    for(Palette p:THEMES)if(DEFAULT.equals(p.id))return p;
    return THEMES[0];
  }
  static Palette current(Context context){
    SharedPreferences settings=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
    // Use the default palette for fresh installs without overriding a saved choice.
    // All previous palettes remain selectable. No branch or transaction data is touched.
    if(!settings.getBoolean("dark_orange_v3466",false)&&!settings.contains(KEY)){
      settings.edit().putString("previous_theme",settings.getString(KEY,"classic"))
        .putString(KEY,DEFAULT).putBoolean("dark_orange_v3466",true).commit();
    }
    // Restore the pre-redesign colors once, without reverting any layout.
    // Respect an explicit choice of another palette made after installing Build 75.
    if(!settings.getBoolean("palette_restored_v34625",false)){
      String selected=settings.getString(KEY,DEFAULT);
      String previous=settings.getString("theme_before_premium",DEFAULT);
      SharedPreferences.Editor edit=settings.edit();
      if("satay_premium".equals(selected)){
        if("satay_premium".equals(previous))previous=DEFAULT;
        edit.putString(KEY,previous);
      }
      edit.putBoolean("palette_restored_v34625",true).commit();
    }
    return byId(settings.getString(KEY,DEFAULT));
  }
  static String settingsSummary(MainActivity host){
    return current(host).name+" · "+THEMES.length+(host.english()?" themes":" tema");
  }
  private static double linear(int component){
    double v=component/255.0;
    return v<=0.04045?v/12.92:Math.pow((v+0.055)/1.055,2.4);
  }
  private static double luminance(int color){
    return 0.2126*linear(Color.red(color))+
      0.7152*linear(Color.green(color))+0.0722*linear(Color.blue(color));
  }
  static double contrastRatio(int first,int second){
    double a=luminance(first),b=luminance(second);
    return (Math.max(a,b)+0.05)/(Math.min(a,b)+0.05);
  }
  private static int blend(int from,int to,float fraction){
    return Color.rgb(
      Math.round(Color.red(from)*(1-fraction)+Color.red(to)*fraction),
      Math.round(Color.green(from)*(1-fraction)+Color.green(to)*fraction),
      Math.round(Color.blue(from)*(1-fraction)+Color.blue(to)*fraction));
  }
  /** Protects text on every palette, including legacy literal foreground colors. */
  static int readableText(int preferred,int background,int fallback){
    if(contrastRatio(preferred,background)>=4.5)return preferred;
    int max=Math.max(Color.red(preferred),Math.max(Color.green(preferred),Color.blue(preferred)));
    int min=Math.min(Color.red(preferred),Math.min(Color.green(preferred),Color.blue(preferred)));
    // Neutral old white/grey lettering should use the current theme's text.
    if(max-min<30&&contrastRatio(fallback,background)>=4.5)return fallback;
    // Preserve warning/accent hue, but lighten or darken it until readable.
    int target=luminance(background)>0.179?Color.BLACK:Color.WHITE;
    for(int step=1;step<=20;step++){
      int adjusted=blend(preferred,target,step/20f);
      if(contrastRatio(adjusted,background)>=4.5)return adjusted;
    }
    return contrastRatio(fallback,background)>=4.5?fallback:target;
  }
  static void apply(MainActivity host){
    Palette p=current(host);
    host.cream=p.background;
    host.surface=p.card;
    host.surfaceAlt=p.cardAlt;
    host.ink=p.text;
    host.muted=p.subtle;
    host.gold=p.accent;
    host.blue=p.primary;
    host.onPrimary=p.onPrimary;
    host.onAccent=p.onAccent;
    host.navOff=p.navUnselected;
    host.navOffText=p.navUnselectedText;
    host.themeLight=p.light;
    host.premiumTheme="satay_premium".equals(p.id);
  }
  private static TextView previewText(MainActivity host,String label,int size,int foreground,
      Palette palette,boolean bold){
    TextView view=host.text(label,size,foreground,bold);
    view.setTextColor(readableText(foreground,palette.background,palette.text));
    return view;
  }
  private static String description(Palette palette,boolean english){
    if(!english)return palette.description;
    switch(palette.id){
      case "orange":return "Charcoal and orange";
      case "classic":return "Navy and gold";
      case "black":return "Black and gold";
      case "carbon":return "Graphite and red";
      case "jade":return "Emerald green";
      case "light":return "White and blue";
      default:return palette.description;
    }
  }
  static void choose(MainActivity host){
    Palette selected=current(host);
    ScrollView scroll=new ScrollView(host);
    LinearLayout list=host.col();
    list.setPadding(host.dp(14),host.dp(10),host.dp(14),host.dp(10));
    list.setBackgroundColor(host.surface);
    scroll.addView(list);
    boolean english=host.english();
    AlertDialog dialog=host.darkBuilder().setTitle(english?"SATAY CORNER THEMES":"TEMA SATAY CORNER")
      .setView(scroll).setNegativeButton(english?"CLOSE":"TUTUP",null).create();
    for(Palette p:THEMES){
      boolean active=p.id.equals(selected.id);
      LinearLayout tile=host.row();
      tile.setGravity(Gravity.CENTER_VERTICAL);
      tile.setPadding(host.dp(11),host.dp(10),host.dp(11),host.dp(10));
      GradientDrawable tileBackground=host.shape(p.background,13);
      tileBackground.setStroke(host.dp(active?2:1),active?p.accent:p.cardAlt);
      tile.setBackground(tileBackground);

      LinearLayout preview=host.col();
      preview.setGravity(Gravity.CENTER);
      preview.setBackground(host.raisedColor(p.card,9,p.cardAlt));
      preview.setPadding(host.dp(8),host.dp(7),host.dp(8),host.dp(7));
      TextView sample=host.text("Aa 123",12,readableText(p.accent,p.card,p.text),true);
      sample.setTextColor(readableText(p.accent,p.card,p.text));
      sample.setGravity(Gravity.CENTER);
      host.add(preview,sample,-1,-2);
      host.gap(preview,4);
      LinearLayout swatches=host.row();
      for(int color:new int[]{p.background,p.card,p.accent,p.primary}){
        View swatch=new View(host);
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);shape.setCornerRadius(host.dp(5));
        shape.setStroke(host.dp(1),p.subtle);
        swatch.setBackground(shape);
        LinearLayout.LayoutParams params=host.params(16,16);
        params.setMargins(host.dp(2),0,host.dp(2),0);
        swatches.addView(swatch,params);
      }
      host.add(preview,swatches,-2,-2);
      host.add(tile,preview,-2,-2);

      LinearLayout info=host.col();
      info.setPadding(host.dp(12),0,0,0);
      host.add(info,previewText(host,p.name,15,p.text,p,true),-1,-2);
      host.add(info,previewText(host,description(p,english),11,p.subtle,p,false),-1,-2);
      if(active)host.add(info,previewText(host,english?"✓ Selected":"✓ Dipilih",11,p.accent,p,true),-1,-2);
      tile.setSelected(active);
      host.surfacePressFeedback(tile,13);
      tile.addView(info,new LinearLayout.LayoutParams(0,-2,1));
      host.add(list,tile,-1,-2);
      host.gap(list,8);
      tile.setOnClickListener(v->{
        SharedPreferences settings=host.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        if(settings.edit().putString(KEY,p.id).commit()){
          apply(host);
          dialog.dismiss();
          host.draw();
          host.message(english?"Theme changed to "+p.name+".":"Tema ditukar kepada "+p.name+".");
        }else host.message(english?"Theme could not be saved. Try again.":"Tema gagal disimpan. Cuba semula.");
      });
    }
    host.applyDarkReportDialog(dialog);
  }
}
