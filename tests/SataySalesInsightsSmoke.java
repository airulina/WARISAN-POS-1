package my.warisan.pos;

public final class SataySalesInsightsSmoke {
  private static void check(boolean result,String what) {
    if(!result)throw new AssertionError(what);
  }
  private static void trend(long current,long previous,long delta,double percent) {
    SataySalesInsights.Trend trend=SataySalesInsights.compare(current,previous);
    check(trend.currentCents==current&&trend.previousCents==previous,"cents preserved");
    check(trend.differenceCents==delta,"delta");
    check(trend.hasBaseline&&Math.abs(trend.percent-percent)<0.000001,"percentage");
  }
  private static void forecast(int[] same,int[] recent,int stock,int expected,int additional,
      int count,boolean usedSame) {
    SataySalesInsights.Forecast forecast=SataySalesInsights.estimate(same,recent,stock);
    check(forecast.available&&forecast.expected==expected&&forecast.additional==additional&&
      forecast.samples==count&&forecast.usedSameWeekday==usedSame,"forecast");
  }
  public static void main(String[] args) {
    trend(12000,10000,2000,20);
    trend(8000,10000,-2000,-20);
    trend(10000,10000,0,0);
    trend(0,10000,-10000,-100);
    SataySalesInsights.Trend newSales=SataySalesInsights.compare(10000,0);
    check(!newSales.hasBaseline&&Double.isNaN(newSales.percent)&&newSales.differenceCents==10000,
      "a new period gets a delta, not an invented percentage");
    check(SataySalesInsights.compare(Long.MIN_VALUE,Long.MAX_VALUE).differenceCents==Long.MIN_VALUE,
      "delta must not wrap when current drops sharply");
    forecast(new int[]{20,31,-1},new int[]{90,100},6,26,20,2,true);
    forecast(new int[]{20},new int[]{90,99,100},10,96,86,3,false);
    forecast(new int[]{0,0},new int[]{90,99,100},10,0,0,2,true);
    forecast(null,new int[]{8,9,-1},10,9,0,2,false);
    forecast(null,new int[]{8,9},-1,9,9,2,false);
    forecast(new int[]{Integer.MAX_VALUE,Integer.MAX_VALUE},null,Integer.MAX_VALUE,
      Integer.MAX_VALUE,0,2,true);
    check(!SataySalesInsights.estimate(null,null,50).available,"missing history");
    SataySalesInsights.Forecast insufficient=SataySalesInsights.estimate(
      new int[]{20,-1},new int[]{20},50);
    check(!insufficient.available&&insufficient.samples==1,"one day unavailable, not counted twice");
    System.out.println("PASS: local sales trend and stock preparation forecast");
  }
}
