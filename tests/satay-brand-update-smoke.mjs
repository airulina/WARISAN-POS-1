import assert from 'node:assert/strict';
import {readFileSync,existsSync} from 'node:fs';
const read=p=>readFileSync(p,'utf8');
const root='app/src/main/java/my/warisan/pos/';
const main=read(root+'MainActivity.java'), update=read(root+'SatayAppUpdate.java'), gradle=read('app/build.gradle'), manifest=read('app/src/main/AndroidManifest.xml');
assert.match(manifest,/android:label="Satay Corner"/);
assert.match(gradle,/applicationId 'my\.warisan\.pos'/);
assert.match(gradle,/versionCode (?:63|64|65|66|67|68)\b/);
assert.match(gradle,/versionName '3\.46\.(?:12|13|14|15|16|17)'/);
assert.match(main,/SATAY CORNER/);
assert.match(main,/SatayAppUpdate\.check\(this\)/);
assert.match(update,/releases\/latest/);
assert.ok(existsSync('app/src/main/res/drawable-nodpi/warisan_logo.jpg'));
console.log('PASS: brand and update wiring');

assert.doesNotMatch(main,/ToyyibPay|QR AUTO|getCategoryDetails|checkDuitNowQRStatus|startBillplzPending|editPaymentProvider/i);
const pay = main.slice(main.indexOf('  void pay(){'), main.indexOf('  int cashCents'));
const pending = main.slice(main.indexOf('  void payPendingOrder('), main.indexOf('  void cashPaymentPending('));
for(const flow of [pay,pending]){
  assert.match(flow,/new String\[\]\{"TUNAI","QR"\}/);
  assert.match(flow,/showStoredQrPayment/);
}
assert.match(pay,/completePayment\("QR",due,due\)/);
assert.match(pending,/completePendingPayment\(index,"QR",due\)/);
assert.match(main,/action\("QR Kedai",\(\)->openQrDuitNowSettings\(\)\)/);
const qr = main.slice(main.indexOf('  void showStoredQrPayment('),main.indexOf('  String line('));
assert.match(qr,/sharedPaymentQr\.display\(image\)/);
assert.match(qr,/\.setPositiveButton\("Bayaran diterima",\(d,w\)->markPaid\.run\(\)\)/);
assert.match(qr,/\.setNegativeButton\("Batal",null\)/);
assert.equal((qr.match(/markPaid\.run\(\)/g)||[]).length,1);
assert.match(main,/isLegacyGatewaySetting\(e\.getKey\(\)\)/);
console.log('PASS: Cash and static shop QR only, shared confirmation, and no payment API.');

const render = main.slice(main.indexOf('  void draw(){'), main.indexOf('  void startHeaderClock('));
assert.equal((render.match(/drawBrandHeader\(\);/g)||[]).length,1);
assert.ok(render.indexOf('drawBrandHeader();')<render.indexOf('branchAccounts.blocked()'));
assert.ok(render.indexOf('drawBrandHeader();')<render.indexOf('drawPage()'));
const header = main.slice(main.indexOf('  void drawBrandHeader('), main.indexOf('  TextView pageTitle('));
assert.match(header,/brandLogoBadge\(46\)/);
const badge = main.slice(main.indexOf('  ImageView brandLogoBadge('), main.indexOf('  void surfacePressFeedback('));
assert.match(badge,/setStoreLogo\(logo\)/);
assert.match(badge,/oval\.setShape\(GradientDrawable\.OVAL\)/);
assert.match(badge,/logo\.setClipToOutline\(true\)/);
assert.match(badge,/logo\.setPadding\(inset,inset,inset,inset\)/);
assert.match(badge,/ImageView\.ScaleType\.FIT_CENTER/);
assert.equal((main.match(/ImageView logo=brandLogoBadge\(\d+\);/g)||[]).length,2);
console.log('PASS: one shared round brand header across Login, Menu, Owner/Staff pages and round receipt previews');
