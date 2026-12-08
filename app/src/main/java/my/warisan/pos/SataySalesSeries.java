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
