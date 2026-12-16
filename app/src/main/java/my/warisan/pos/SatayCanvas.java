package my.warisan.pos;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Canvas-only decoration. Native Android widgets own all labels and actions. */
final class SatayCanvas extends Drawable {
  private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF bounds=new RectF();
  private final float radius,stroke;
  private final int top,bottom,rim;
  private final int product;
  private int alpha=255;
  private ColorFilter filter;
  SatayCanvas(float radius,float stroke,int top,int bottom,int rim){
    this(radius,stroke,top,bottom,rim,-1);
  }
  SatayCanvas(float radius,float stroke,int top,int bottom,int rim,int product){
    this.radius=radius;this.stroke=stroke;this.top=top;this.bottom=bottom;
    this.rim=rim;this.product=product;
  }
  @Override public void draw(Canvas c){
    Rect r=getBounds();if(r.width()<=0||r.height()<=0)return;
    bounds.set(r.left+stroke/2,r.top+stroke/2,r.right-stroke/2,r.bottom-stroke/2);
    paint.setStyle(Paint.Style.FILL);paint.setColorFilter(filter);paint.setAlpha(alpha);
    paint.setShader(new LinearGradient(bounds.left,bounds.top,bounds.left,bounds.bottom,
        top,bottom,Shader.TileMode.CLAMP));
    c.drawRoundRect(bounds,radius,radius,paint);paint.setShader(null);
    if(product>=0){
      c.save();
      Path clip=new Path();clip.addRoundRect(bounds,radius,radius,Path.Direction.CW);
      c.clipPath(clip);
      float scale=Math.min(bounds.width()/160f,bounds.height()/82f);
      c.translate(bounds.centerX()-80*scale,bounds.centerY()-41*scale);c.scale(scale,scale);
      drawFood(c,product);c.restore();
    }
    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(stroke);paint.setColor(rim);
    paint.setAlpha(alpha);c.drawRoundRect(bounds,radius,radius,paint);
    paint.setStyle(Paint.Style.FILL);
  }
  private void color(int value){paint.setColor(value);paint.setAlpha(alpha);}
  private void drawFood(Canvas c,int id){
    color(0xff17291b);c.drawOval(new RectF(8,10,152,74),paint);
    color(0xff31542c);c.drawOval(new RectF(13,14,147,70),paint);
    if(id<3){
      for(int k=0;k<3;k++){
        c.save();c.translate(28+k*24,60-k*7);c.rotate(-27);
        color(0xffe9bc72);paint.setStrokeWidth(2.5f);paint.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(-9,0,91,0,paint);
        for(int n=0;n<4;n++){
          float x=n*15;
          RectF meat=new RectF(x,-9,x+16,9);
          paint.setShader(new LinearGradient(x,-9,x,9,
              id==0?0xffffc16b:0xffbb7340,0xff63311b,Shader.TileMode.CLAMP));
          c.drawRoundRect(meat,5,5,paint);paint.setShader(null);
          color(0xff63311b);paint.setStrokeWidth(1.3f);
          c.drawLine(x+5,-6,x+9,5,paint);c.drawLine(x+9,-6,x+13,4,paint);
        }c.restore();
      }
    }else if(id==3){
      for(int i=0;i<6;i++){
        int x=40+(i%3)*26,y=21+(i/3)*22;
        color(0xffd8c8a5);c.drawRoundRect(new RectF(x,y,x+25,y+23),4,4,paint);
        color(0xfffff5dc);c.drawRoundRect(new RectF(x,y,x+24,y+15),3,3,paint);
      }
    }else if(id==4||id==5){
      color(0xffd6a76b);c.drawOval(new RectF(34,15,126,70),paint);
      color(id==4?0xffb86a26:0xffb84123);c.drawOval(new RectF(40,20,120,61),paint);
      color(0xffe7ac58);
      for(int i=0;i<5;i++)c.drawCircle(54+i*12,31+(i%2)*13,2,paint);
    }else{
      color(0xffd39a4b);for(int i=0;i<5;i++)c.drawOval(new RectF(37+i*16,28+(i%2)*9,58+i*16,46+(i%2)*9),paint);
    }
  }
  @Override public void setAlpha(int value){alpha=value;invalidateSelf();}
  @Override public void setColorFilter(ColorFilter value){filter=value;invalidateSelf();}
  @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
