package my.warisan.pos;
import java.util.Arrays;
final class SatayDeliverySmoke {
  private static void check(boolean ok){if(!ok)throw new AssertionError();}
  public static void main(String[] args){
    check(SatayDelivery.methods().size()==3);
    for(String platform:SatayDelivery.methods()){
      check(SatayDelivery.index(platform)>=0&&!SatayDelivery.isDirectQr(platform));
      check(SatayDelivery.field(platform).endsWith("Sales"));
    }
    check(!SatayDelivery.isPlatform("Tunai")&&!SatayDelivery.isDirectQr("Tunai"));
    check(!SatayDelivery.isPlatform("QR")&&SatayDelivery.isDirectQr("QR"));
    check(Arrays.equals(SatayDelivery.rank(new long[]{0,2000,1000,9999}),new int[]{1,2,0}));
    check(Arrays.equals(SatayDelivery.rank(new long[]{1500,1500,2000,0}),new int[]{2,0,1}));
    check(ClosingMath.expectedCash(5000,1200,1500)==4700);
    System.out.println("PASS: three platform totals, ranking by sales, cash closing unchanged");
  }
}
