package my.warisan.pos;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

final class SataySalesSeries {
  private SataySalesSeries() {}

  // The authoritative total always wins. An inconsistent historical split
  // must not move real money from one payment method to another.
  static long[] parts(long sales, long cash, long qr) {
    long t=Math.max(0,sales), a=Math.max(0,cash), b=Math.max(0,qr);
    if(a>t || b>t-a)return new long[]{0,0,t};
    return new long[]{a,b,t-a-b};
  }

  // Four mutually exclusive buckets: cash, QR, platforms, unclassified.
  // Keep the recorded total even if historical method counters conflict.
  static long[] parts(long sales,long cash,long qr,long platforms) {
    long t=Math.max(0,sales), c=Math.max(0,cash), q=Math.max(0,qr), p=Math.max(0,platforms);
    if(c>t||q>t-c||p>t-c-q)return new long[]{0,0,0,t};
    return new long[]{c,q,p,t-c-q-p};
  }

  // Positive provider values can subdivide the platform bucket, but are
  // never a second source of revenue.
  static long[] providerParts(long platform,long grab,long shopee,long misi) {
    long p=Math.max(0,platform),g=Math.max(0,grab),s=Math.max(0,shopee),m=Math.max(0,misi);
    if(g>p||s>p-g||m>p-g-s)return new long[]{0,0,0,p};
    return new long[]{g,s,m,p-g-s-m};
  }

  static String move(String day,int delta) {
    SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd",Locale.US);
    f.setLenient(false);
    try {
      Calendar c=Calendar.getInstance();c.setTime(f.parse(day));
      c.add(Calendar.DATE,delta);return f.format(c.getTime());
    }catch(Exception e){throw new IllegalArgumentException("Invalid sales date",e);}
  }

  static List<String> days(String from,String to) {
    ArrayList<String> days=new ArrayList<>();
    for(String date=from;date.compareTo(to)<=0 && days.size()<62;date=move(date,1))days.add(date);
    return days;
  }
}
