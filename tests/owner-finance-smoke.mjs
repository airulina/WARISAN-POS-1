import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const main=readFileSync('app/src/main/java/my/warisan/pos/MainActivity.java','utf8');
const cash=readFileSync('app/src/main/java/my/warisan/pos/OwnerCashflow.java','utf8');
const chart=readFileSync('app/src/main/java/my/warisan/pos/ProductSalesChart.java','utf8');

// Profits must preserve their sign; operating and product costs can create a loss.
assert.match(main,/return netSales-productCostBetween\(start,end\)-operatingExpenseTotal\(period,daily\)/);
assert.match(main,/if\(cents>0\)return themeLight\?0xff007D45:0xff4AF0A0/);
assert.match(main,/if\(cents<0\)return themeLight\?0xffB42332:0xffff727B/);
assert.match(main,/if\(cents<0\)[\s\S]*?return muted;/);

// Profit inputs remain compatible with the legacy ledger but are not shown in current sales views.
const dash=cash.slice(cash.indexOf('void drawOverview()'), cash.indexOf('private static final class SalesReceipt'));
const detail=cash.slice(cash.indexOf('void drawUnifiedReport()'), cash.indexOf('String reportText('));
assert.match(dash,/rm\(total\.sales\)/);
assert.doesNotMatch(dash,/UNTUNG|Local profit|supplierHub\(/i);
assert.doesNotMatch(detail,/UNTUNG|Local profit|supplierDue\(/i);
assert.doesNotMatch(main,/metric\([^\n]+,"UNTUNG/);

// Product chart must count daily sold quantities, not revenue or returned orders.
assert.match(main,/void drawProductSalesSummary\(String day\)/);
assert.match(cash,/host\.soldNetBetween\(from,to\)/);
assert.match(main,/if\(cashDailyMode\)drawProductSalesSummary\(selectedCashDay\)/);
assert.match(chart,/private static final int DAYS=7/);
assert.match(chart,/receipt\.optBoolean\("refunded",false\)/);
assert.match(chart,/quantity\[product\]\[day\]\+=Math\.max\(0,items\.optInt\(product\)\)/);
assert.match(main,/bukan semua cawangan/);

console.log('PASS: sales-only totals and local product chart wiring');
