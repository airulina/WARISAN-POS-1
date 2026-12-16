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
  private static int mix(int a,int b,float t){
    return Color.rgb(Math.round(Color.red(a)*(1-t)+Color.red(b)*t),
      Math.round(Color.green(a)*(1-t)+Color.green(b)*t),
      Math.round(Color.blue(a)*(1-t)+Color.blue(b)*t));
  }
  private final RectF shadow=new RectF();
  private final RectF inset=new RectF();
  @Override public void draw(Canvas c){
    Rect r=getBounds();if(r.width()<=0||r.height()<=0)return;
    float unit=Math.max(1f,stroke);
    // Built-in contact shadow and substantial lower bevel: visible even on a black
    // background or when a parent clips the platform elevation shadow.
    float depth=product>=0?unit:Math.min(8f*unit,r.height()*.14f);
    bounds.set(r.left+unit,r.top+unit,r.right-unit,r.bottom-depth-unit);
    if(bounds.width()<=0||bounds.height()<=0)return;
    float rad=Math.min(radius,Math.min(bounds.width(),bounds.height())/2f);
    paint.setColorFilter(filter);paint.setStyle(Paint.Style.FILL);paint.setShader(null);
    if(product<0){
      shadow.set(bounds);shadow.offset(0,depth);
      color(0xff080607);c.drawRoundRect(shadow,rad,rad,paint);
      shadow.offset(0,-depth*.30f);
      color(mix(bottom,Color.BLACK,.50f));c.drawRoundRect(shadow,rad,rad,paint);
      shadow.offset(0,-depth*.35f);
      color(mix(bottom,Color.BLACK,.26f));c.drawRoundRect(shadow,rad,rad,paint);
    }
    paint.setColor(Color.WHITE);paint.setAlpha(alpha);
    paint.setShader(new LinearGradient(bounds.left,bounds.top,bounds.left,bounds.bottom,
      new int[]{top,mix(top,bottom,.30f),bottom,bottom},
      new float[]{0f,.28f,.83f,1f},Shader.TileMode.CLAMP));
    c.drawRoundRect(bounds,rad,rad,paint);paint.setShader(null);
    if(product>=0){
      c.save();Path clip=new Path();clip.addRoundRect(bounds,rad,rad,Path.Direction.CW);
      c.clipPath(clip);
      float scale=Math.min(bounds.width()/160f,bounds.height()/82f);
      c.translate(bounds.centerX()-80*scale,bounds.centerY()-41*scale);c.scale(scale,scale);
      drawFood(c,product);c.restore();
    }
    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(unit);
    paint.setShader(new LinearGradient(bounds.left,bounds.top,bounds.left,bounds.bottom,
      new int[]{mix(rim,Color.WHITE,.55f),rim,mix(rim,Color.BLACK,.35f)},
      new float[]{0f,.38f,1f},Shader.TileMode.CLAMP));
    paint.setAlpha(alpha);c.drawRoundRect(bounds,rad,rad,paint);paint.setShader(null);
    if(product<0){
      inset.set(bounds);inset.inset(unit*1.8f,unit*1.8f);
      if(inset.width()>0&&inset.height()>0){
        paint.setStrokeWidth(Math.max(1f,unit*.55f));
        paint.setShader(new LinearGradient(inset.left,inset.top,inset.left,inset.bottom,
          new int[]{0x66ffffff,0x10ffffff,0x00000000},new float[]{0f,.32f,1f},Shader.TileMode.CLAMP));
        paint.setAlpha(alpha);c.drawRoundRect(inset,Math.max(0,rad-unit),Math.max(0,rad-unit),paint);
        paint.setShader(null);
      }
    }
    paint.setStyle(Paint.Style.FILL);paint.setAlpha(alpha);
  }
  @Override public void getOutline(android.graphics.Outline outline){
    Rect r=getBounds();
    if(r.width()>0&&r.height()>0){
      outline.setRoundRect(r,Math.min(radius,Math.min(r.width(),r.height())/2f));
      outline.setAlpha(.75f);
    }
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
