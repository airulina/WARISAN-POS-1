package my.warisan.pos;

/** Exact price quote for a pending order. All amounts are integer sen. */
final class SatayCheckoutDiscount {
  final int originalCents, discountCents, netCents;

  private SatayCheckoutDiscount(int originalCents,int discountCents) {
    this.originalCents=originalCents;
    this.discountCents=discountCents;
    this.netCents=originalCents-discountCents;
  }

  /** Parse a ringgit amount as exact whole sen, never rounded. Blank means zero. */
  static SatayCheckoutDiscount parseRm(int originalCents,String input) {
    String value=input==null?"":input.trim();
    if(value.isEmpty())return of(originalCents,0);
    if(value.length()>12||!value.matches("(?:[0-9]+(?:[.,][0-9]{1,2})?|[.,][0-9]{1,2})"))return null;
    try{
      return of(originalCents,new java.math.BigDecimal(value.replace(',','.')).movePointRight(2).intValueExact());
    }catch(NumberFormatException|ArithmeticException error){return null;}
  }

  static SatayCheckoutDiscount of(int originalCents,int discountCents) {
    return originalCents>0&&discountCents>=0&&discountCents<originalCents?
      new SatayCheckoutDiscount(originalCents,discountCents):null;
  }

  /** Reads a settled record; null legacy discount does not change its stored total. */
  static SatayCheckoutDiscount settled(Long net,Long discount) {
    if(net==null||net<=0||net>Integer.MAX_VALUE)return null;
    long reduction=discount==null?0:discount;
    if(reduction<0||reduction>Integer.MAX_VALUE-net)return null;
    return of((int)(net+reduction),(int)reduction);
  }
}
