package my.warisan.pos;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import java.util.List;
import java.util.Map;

final class SataySalesCharts extends View {
  private final MainActivity host;
  private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  private final long[] ring;
  private final String label;
  private final List<String> dates;
  private final Map<String,OwnerCashflow.Day> values;
  private final int[] colors;

  static int cash(MainActivity h){return h.themeLight?0xff865807:0xffF6BF54;}
  static int qr(MainActivity h){return h.themeLight?0xff087462:0xff65E0CC;}
  static int platform(MainActivity h){return h.themeLight?0xff135EAC:0xff88BBFF;}
  static int other(MainActivity h){return h.themeLight?0xff674990:0xffD4B4FF;}
  SataySalesCharts(MainActivity h,long[] parts,String text) {this(h,parts,text,null,null);}
  SataySalesCharts(MainActivity h,List<String> d,Map<String,OwnerCashflow.Day> v) {this(h,null,null,d,v);}
  private SataySalesCharts(MainActivity h,long[] r,String l,List<String>d,Map<String,OwnerCashflow.Day>v){
    super(h);host=h;ring=r;label=l;dates=d;values=v;
    colors=new int[]{cash(h),qr(h),platform(h),other(h)};
  }
  private float dp(float n){return getResources().getDisplayMetrics().density*n;}
  private void text(Canvas c,String value,float x,float y,float size,int color,Paint.Align a){
    p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTextAlign(a);p.setTextSize(dp(size));
    c.drawText(value,x,y,p);
  }
  @Override protected void onDraw(Canvas c){
    super.onDraw(c);
    if(ring!=null)donut(c);else bars(c);
  }
  private void donut(Canvas c){
    float x=getWidth()/2f,y=getHeight()/2f;
    float r=Math.min(x,y)-dp(12);
    if(r<=0)return;
    p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(16));p.setColor(0x77000000);
    RectF bounds=new RectF(x-r,y-r,x+r,y+r);
    RectF shadow=new RectF(bounds);shadow.offset(0,dp(3));c.drawOval(shadow,p);
    p.setStrokeWidth(dp(14));p.setColor(host.surfaceAlt);c.drawOval(bounds,p);
    double sum=0;for(long amount:ring)sum+=amount;
    float angle=-90;
    if(sum>0)for(int i=0;i<ring.length;i++){
      if(ring[i]<=0)continue;
      float a=(float)(ring[i]*360.0/sum);p.setColor(colors[i]);
      p.setStrokeWidth(dp(14));c.drawArc(bounds,angle,a,false,p);
      // A narrow highlight on the outside of the ring suggests a rounded rim.
      RectF rim=new RectF(bounds);rim.inset(-dp(5),-dp(5));
      p.setStrokeWidth(dp(1.5f));p.setColor(0x99ffffff);
      c.drawArc(rim,angle,a,false,p);angle+=a;
    }
    // If a large amount cannot fit inside the ring, keep it on the
    // headline above the ring rather than drawing it over the rim.
    p.setTextSize(dp(11));
    if(p.measureText(label)<=2*r-dp(16))
      text(c,label,x,y+dp(4),11,host.ink,Paint.Align.CENTER);
  }
  private void bars(Canvas c){
    if(dates==null || dates.isEmpty())return;
    float left=dp(50),right=getWidth()-dp(5),top=dp(22),bottom=getHeight()-dp(23);
    if(right<=left||bottom<=top)return;
    long peak=0;
    for(String d:dates){OwnerCashflow.Day v=values.get(d);if(v!=null)peak=Math.max(peak,v.sales);}
    double ceiling=Math.max(300,Math.ceil(peak/300.0)*300);
    for(int i=0;i<=3;i++){
      float y=bottom-(bottom-top)*i/3f;
      p.setColor(host.surfaceAlt);p.setStrokeWidth(dp(1));c.drawLine(left,y,right,y,p);
      long tick=Math.round(ceiling*i/3/100.0);
      text(c,i==0?"0":("RM"+(tick>=10000?String.format(java.util.Locale.US,"%.0fk",tick/1000.0):tick)),left-dp(4),y+dp(3),9,host.muted,Paint.Align.RIGHT);
    }
    final float interval=(right-left)/dates.size();
    for(int i=0;i<dates.size();i++){
      String d=dates.get(i);OwnerCashflow.Day v=values.get(d);
      float x=left+interval*(i+0.5f), y=bottom, w=Math.min(dp(28),interval*.64f);
      long[] parts=v==null?new long[4]:v.parts();
      for(int j=0;j<parts.length;j++)if(parts[j]>0){
        float h=(float)((bottom-top)*parts[j]/ceiling);p.setColor(colors[j]);p.setStyle(Paint.Style.FILL);
        int color=colors[j];
        int bright=Color.rgb((Color.red(color)*4+255)/5,(Color.green(color)*4+255)/5,(Color.blue(color)*4+255)/5);
        int dark=Color.rgb(Color.red(color)*3/4,Color.green(color)*3/4,Color.blue(color)*3/4);
        p.setShader(new LinearGradient(x-w/2,0,x+w/2,0,
          new int[]{bright,color,dark},new float[]{0f,.30f,1f},Shader.TileMode.CLAMP));
        c.drawRect(x-w/2,y-h,x+w/2,y,p);p.setShader(null);y-=h;
      }
      if(dates.size()<=7||i==0||i==dates.size()-1||i%5==0)
        text(c,d.substring(8),x,bottom+dp(15),10,host.muted,Paint.Align.CENTER);
    }
  }
}
