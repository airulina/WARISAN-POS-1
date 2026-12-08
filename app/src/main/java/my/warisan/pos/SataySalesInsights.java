package my.warisan.pos;

/** Offline sales comparisons and preparation estimates. No POS data is written here. */
final class SataySalesInsights {
  private SataySalesInsights() {}

  static final class Trend {
    final long currentCents, previousCents, differenceCents;
    final boolean hasBaseline;
    /** Signed percentage; NaN when a percentage would have no positive baseline. */
    final double percent;

    private Trend(long currentCents,long previousCents,long differenceCents,
        boolean hasBaseline,double percent) {
      this.currentCents=currentCents;
      this.previousCents=previousCents;
      this.differenceCents=differenceCents;
      this.hasBaseline=hasBaseline;
      this.percent=percent;
    }
  }

  static Trend compare(long currentCents,long previousCents) {
    long difference=currentCents-previousCents;
    boolean overflow=((currentCents^previousCents)&(currentCents^difference))<0;
    if(overflow)difference=currentCents<previousCents?Long.MIN_VALUE:Long.MAX_VALUE;
    boolean hasBaseline=previousCents>0;
    double percent=!hasBaseline?Double.NaN:
      (overflow?(double)currentCents-previousCents:(double)difference)*100.0/previousCents;
    return new Trend(currentCents,previousCents,difference,hasBaseline,percent);
  }

  static final class Forecast {
    final boolean available,usedSameWeekday;
    final int expected,additional,samples;

    private Forecast(boolean available,int expected,int additional,int samples,
        boolean usedSameWeekday) {
      this.available=available;
      this.expected=expected;
      this.additional=additional;
      this.samples=samples;
      this.usedSameWeekday=usedSameWeekday;
    }
  }

  /** Arrays contain units sold on completed trading days (zero is valid, negative is unknown). */
  static Forecast estimate(int[] sameWeekdaySold,int[] recentTradingDaysSold,int stockOnHand) {
    Samples sameWeekday=new Samples(sameWeekdaySold);
    boolean useSame=sameWeekday.count>=2;
    Samples selected=useSame?sameWeekday:new Samples(recentTradingDaysSold);
    if(selected.count<2)
      return new Forecast(false,0,0,Math.max(sameWeekday.count,selected.count),false);
    int expected=(int)((selected.total+selected.count/2L)/selected.count);
    int additional=Math.max(0,expected-Math.max(0,stockOnHand));
    return new Forecast(true,expected,additional,selected.count,useSame);
  }

  private static final class Samples {
    int count;
    long total;
    Samples(int[] sold) {
      if(sold==null)return;
      for(int value:sold)if(value>=0){count++;total+=value;}
    }
  }
}
