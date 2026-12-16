import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const main = readFileSync('app/src/main/java/my/warisan/pos/MainActivity.java', 'utf8');
const owner = readFileSync('app/src/main/java/my/warisan/pos/OwnerCashflow.java', 'utf8');
const branches = readFileSync('app/src/main/java/my/warisan/pos/BranchAccounts.java', 'utf8');
const gradle = readFileSync('app/build.gradle', 'utf8');

// Stok and Cawangan now live under Owner settings. Staff destinations are unchanged.
assert.match(main, /int\[\] pages=worker\?new int\[\]\{0,11,12,5\}:new int\[\]\{0,11,3,4\}/);
assert.match(main, /boolean isOwnerManagementPage\(int page\)\{return page==1\|\|page==13\|\|page==15;\}/);
assert.match(main, /page==4&&\(\(activePage>=4&&activePage<=9\)\|\|isOwnerManagementPage\(activePage\)\)/);
assert.match(main, /if\(branchAccounts\.owner\(\)&&\(isOwnerManagementPage\(activePage\).*?\)\)\{\s*activePage=4;draw\(\);return;/);
const settings = main.slice(main.indexOf('}else if(activePage==4){'),main.indexOf('}else if(activePage==5){'));
assert.match(settings, /if\(!branchAccounts\.owner\(\)\)\{[\s\S]*?else\{[\s\S]*?ownerTile\(operations,"STOK"[\s\S]*?\(\)->\{activePage=1;draw\(\);\}\);/);
assert.match(settings, /ownerTile\(operations,"BRANCH"[\s\S]*?\(\)->\{activePage=15;draw\(\);\}\);/);
assert.match(settings, /WarisanTheme\.settingsSummary\(this\)/);
assert.match(main, /new String\[\]\{"MENU","ORDER","SALE","SETTING"\}/);
assert.match(main, /if\(activePage!=0\)\{drawPage\(\);addNavigation\(screen\);return;\}/);
assert.match(main, /else if\(activePage==3&&branchAccounts\.owner\(\)\)\{\s*ownerCashflow\.drawOverview\(\)/);
assert.match(main, /else if\(activePage==1\)\{\s*if\(branchAccounts\.owner\(\)\)branchAccounts\.showStockBranches\(\)/);

// Original v3.46 operational controls must remain reachable, including a
// zero-value Opening, staff Closing, Owner override, stock and pending orders.
assert.match(main, /void drawPosSession\(\)/);
assert.match(main, /action\("CLOSING POS · "\+day,\(\)->requireClosingExpenses\(\)\)/);
assert.match(main, /action\("BUKA POS \/ OPENING BALANCE",\(\)->openPosSession\(\)\)/);
assert.match(main, /live\.showOwnerForcedClosing\(\)/);
assert.match(main, /drawPendingOrders\(\)/);
assert.match(branches, /void showStockBranches\(\)/);
assert.match(branches, /void openStockBranch\(String id,String name\)/);

// All shown branches are active. Closed locations survive in the existing
// archive/monthly report, not in the Owner's live overview.
assert.match(owner, /if\(b\.archived\)continue;/);
assert.match(owner, /new SataySalesCharts\(host,dates,days\)/);
assert.match(owner, /showSalesTransactions\(scope,from,to\)/);
assert.match(owner, /host\.text\(rm\(total\.sales\),30,host\.ink,true\)/);
assert.match(owner, /filtered==null\|\|filtered\.id\.equals\(accounts\.branchId\(\)\)/);

// Android may have a v3.47 preview installed. The build must update it
// without changing the v3.46 functional baseline or the package identity.
assert.match(gradle, /applicationId 'my\.warisan\.pos'/);
assert.match(gradle, /versionCode (?:63|64|65|66|67|68|69|70|71|72|73|74|75|76|77|78)\b/);
assert.match(gradle, /versionName '3\.46\.(?:12|13|14|15|16|17|18|19|20|21|22|23|24|25|26|27)'/);

console.log('PASS: v3.46 Owner/Staff tabs, all critical access routes and UI-only branch display');
