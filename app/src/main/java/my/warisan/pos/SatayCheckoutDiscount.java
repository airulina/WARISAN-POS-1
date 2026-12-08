package my.warisan.pos;

/** Exact price quote for a pending order. All amounts are integer sen. */
final class SatayCheckoutDiscount {
  final int originalCents, discountCents, netCents;

  private SatayCheckoutDiscount(int originalCents,int discountCents) {
    this.originalCents=originalCents;
    this.discountCents=discountCents;
    this.netCents=originalCents-discountCents;
  }

  /** Blank selects no discount; fractional/negative/over-total discounts are not valid. */
  static SatayCheckoutDiscount parse(int originalCents,String input) {
    String value=input==null?"":input.trim();
    if(value.isEmpty())return of(originalCents,0);
    if(value.length()>10||!value.matches("[0-9]+"))return null;
    try{return of(originalCents,Integer.parseInt(value));}
    catch(NumberFormatException e){return null;}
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
