package my.warisan.pos;

import java.util.Arrays;
import java.util.List;

/** Delivery sales are revenue, but never till cash or directly received QR. */
final class SatayDelivery {
  private static final String[] NAMES={"GrabFood","ShopeeFood","MISI Delivery"};
  private static final String[] FIELDS={"grabFoodSales","shopeeFoodSales","misiDeliverySales"};
  static final String TOTAL="platformSales";
  private SatayDelivery(){}
  static List<String> methods(){return Arrays.asList(NAMES.clone());}
  static int index(String method){for(int i=0;i<NAMES.length;i++)if(NAMES[i].equals(method))return i;return -1;}
  static String field(String method){int i=index(method);if(i<0)throw new IllegalArgumentException("platform");return FIELDS[i];}
  static boolean isPlatform(String method){return index(method)>=0;}
  static boolean isDirectQr(String method){return !isPlatform(method)&&!"Tunai".equals(method);}
  /** Stable order for ties; platform subtotal and unknown amount are not ranked. */
  static int[] rank(long[] totals){
    int[] result={0,1,2};
    for(int i=1;i<result.length;i++)
      for(int j=i;j>0&&totals[result[j]]>totals[result[j-1]];j--){
        int prior=result[j-1];result[j-1]=result[j];result[j]=prior;
      }
    return result;
  }
}
