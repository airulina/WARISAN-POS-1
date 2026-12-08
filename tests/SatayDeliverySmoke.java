package my.warisan.pos;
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
    check(SatayDelivery.expectedDay("2026-12-30").equals("2027-01-02"));
    check(!SatayDelivery.isLate("2027-01-02","2027-01-02"));
    check(SatayDelivery.isLate("2027-01-02","2027-01-03"));
    check(SatayDelivery.parseBanked("12.15")==1215);
    check(SatayDelivery.parseBanked("0")==0);
    check(SatayDelivery.parseBanked("")==null&&SatayDelivery.parseBanked("-0.25")==null&&SatayDelivery.parseBanked("2.123")==null);
    check(ClosingMath.expectedCash(5000,1200,1500)==4700);
    System.out.println("PASS: all three delivery methods, year rollover, manual net payout, separate till balance");
  }
}
