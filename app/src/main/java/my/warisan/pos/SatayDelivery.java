package my.warisan.pos;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

/** Delivery sales are revenue, but never till cash or directly received QR. */
final class SatayDelivery {
  private static final String[] NAMES={"GrabFood","ShopeeFood","MISI Delivery"};
  private static final String[] FIELDS={"grabFoodSales","shopeeFoodSales","misiDeliverySales"};
  static final String TOTAL="platformSales";
  static final String EXPECTED="platformPayoutDay";
  static final String RECEIVED="platformBankedCents";
  static final String RECEIVED_DAY="platformBankedDay";
  private SatayDelivery(){}
  static List<String> methods(){return Arrays.asList(NAMES.clone());}
  static int index(String method){for(int i=0;i<NAMES.length;i++)if(NAMES[i].equals(method))return i;return -1;}
  static String field(String method){int i=index(method);if(i<0)throw new IllegalArgumentException("platform");return FIELDS[i];}
  static String expectedDay(String paidDay){return SataySalesSeries.move(paidDay,3);}
  static boolean isPlatform(String method){return index(method)>=0;}
  static boolean isLate(String expected,String today){return expected!=null&&!expected.isEmpty()&&expected.compareTo(today)<0;}
  static boolean isDirectQr(String method){return !isPlatform(method)&&!"Tunai".equals(method);}
  static Integer parseBanked(String value){
    String s=value==null?"":value.trim();
    if(s.length()>12||!s.matches("[0-9]+(?:[.,][0-9]{1,2})?"))return null;
    try{return new BigDecimal(s.replace(',','.')).movePointRight(2).intValueExact();}
    catch(ArithmeticException|NumberFormatException e){return null;}
  }
}
