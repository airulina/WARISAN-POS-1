package my.warisan.pos;

public final class SatayCheckoutDiscountSmoke {
  private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
  public static void main(String[] args){
    SatayCheckoutDiscount quote=SatayCheckoutDiscount.parse(260,"20");
    check(quote!=null&&quote.originalCents==260&&quote.discountCents==20&&quote.netCents==240,
      "20 sen reduces RM2.60 to RM2.40 exactly");
    check(SatayCheckoutDiscount.parse(260,"   ").netCents==260,"optional blank");
    check(SatayCheckoutDiscount.parse(260,"0").netCents==260,"explicit zero");
    for(String input:new String[]{"-1","2.5","0.20","260","261"," 2 0 ","99999999999999999","oops"})
      check(SatayCheckoutDiscount.parse(260,input)==null,"reject "+input);
    check(SatayCheckoutDiscount.of(0,0)==null,"invalid gross");
    check(SatayCheckoutDiscount.settled(240L,20L).originalCents==260,"recover quote from cloud net");
    check(SatayCheckoutDiscount.settled(260L,null).discountCents==0,"old cloud history unchanged");
    check(SatayCheckoutDiscount.settled((long)Integer.MAX_VALUE,1L)==null,"cloud overflow");
    check(SatayCheckoutDiscount.settled(240L,-1L)==null,"invalid cloud discount");
    System.out.println("PASS: exact optional checkout discount and legacy-compatible recovery");
  }
}
