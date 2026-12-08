package my.warisan.pos;

import java.util.Arrays;

public final class SataySalesSeriesSmoke {
  private static void check(long[] actual,long...expected) {
    if(!Arrays.equals(actual,expected))throw new AssertionError(Arrays.toString(actual));
  }
  public static void main(String[] args) {
    check(SataySalesSeries.parts(122000,78000,44000),78000,44000,0);
    check(SataySalesSeries.parts(1000,300,250),300,250,450);
    check(SataySalesSeries.parts(1000,800,400),0,0,1000);
    check(SataySalesSeries.parts(1000,-50,300),0,300,700);
    check(SataySalesSeries.parts(0,0,0),0,0,0);
    check(SataySalesSeries.parts(10000,4600,2800,2600),4600,2800,2600,0);
    check(SataySalesSeries.parts(10000,4600,2800,1700),4600,2800,1700,900);
    check(SataySalesSeries.parts(10000,4600,2800,2700),0,0,0,10000);
    check(SataySalesSeries.parts(Long.MAX_VALUE,Long.MAX_VALUE,1,0),0,0,0,Long.MAX_VALUE);
    check(SataySalesSeries.providerParts(2600,800,1200,600),800,1200,600,0);
    check(SataySalesSeries.providerParts(2600,0,1200,600),0,1200,600,800);
    check(SataySalesSeries.providerParts(2600,900,1200,600),0,0,0,2600);
    if(!SataySalesSeries.move("2027-01-03",-6).equals("2026-12-28"))throw new AssertionError("cross-year");
    if(SataySalesSeries.days("2028-02-01","2028-02-29").size()!=29)throw new AssertionError("leap month");
    long[] split={0,0,0};
    for(long[] line:new long[][]{{13000,8500,4500},{16000,10000,6000},{14000,9200,4800},
        {18000,11300,6700},{19000,12500,6500},{20000,12700,7300},{22000,13800,8200}}){
      long[] p=SataySalesSeries.parts(line[0],line[1],line[2]);
      for(int i=0;i<p.length;i++)split[i]+=p[i];
    }
    check(split,78000,44000,0);
    System.out.println("PASS: 7-day reconciliation, unknown payments, zero sales and cross-month periods");
  }
}
