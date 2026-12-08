package my.warisan.pos;

public final class SatayCheckoutDiscountSmoke {
  private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
  public static void main(String[] args){
    SatayCheckoutDiscount quote=SatayCheckoutDiscount.parseRm(260,"0.20");
    check(quote!=null&&quote.originalCents==260&&quote.discountCents==20&&quote.netCents==240,
      "20 sen reduces RM2.60 to RM2.40 exactly");
    check(SatayCheckoutDiscount.parseRm(260,"   ").netCents==260,"optional blank");
    check(SatayCheckoutDiscount.parseRm(260,"0").netCents==260,"explicit zero");
    check(SatayCheckoutDiscount.parseRm(260,"2.5").netCents==10,"one decimal digit means 50 sen");
    check(SatayCheckoutDiscount.parseRm(260,"1").netCents==160,"whole ringgit");
    check(SatayCheckoutDiscount.parseRm(260," .20 ").netCents==240,"leading decimal point");
    check(SatayCheckoutDiscount.parseRm(260,"0,20").netCents==240,"decimal comma keyboard");
    for(String input:new String[]{"-1","0.200","2.60","2.61","20","260","261"," 2 0 ","99999999999999999","21474836.48","1e-2","oops"})
      check(SatayCheckoutDiscount.parseRm(260,input)==null,"reject "+input);
    check(SatayCheckoutDiscount.of(0,0)==null,"invalid gross");
    check(SatayCheckoutDiscount.settled(240L,20L).originalCents==260,"recover quote from cloud net");
    check(SatayCheckoutDiscount.settled(260L,null).discountCents==0,"old cloud history unchanged");
    check(SatayCheckoutDiscount.settled((long)Integer.MAX_VALUE,1L)==null,"cloud overflow");
    check(SatayCheckoutDiscount.settled(240L,-1L)==null,"invalid cloud discount");
    System.out.println("PASS: exact optional checkout discount and legacy-compatible recovery");
  }
}
