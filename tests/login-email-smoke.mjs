import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const main = readFileSync('app/src/main/java/my/warisan/pos/MainActivity.java', 'utf8');

// The existing login and signup entry points remain available when signed out.
assert.match(main, /if\(branchAccounts!=null&&branchAccounts\.blocked\(\)\)/);
assert.match(main, /if\(signed==null\)\{/);
assert.match(main, /staffSecurity\.loginWithCredentials\(/);
assert.match(main, /googleSignInClient\.getSignInIntent\(\)/);
assert.match(main, /showNewUserSignup\(\)/);

// Only Settings renders the authenticated email; sign-in navigation remains unchanged.
assert.match(main, /void showSignedInEmail\(\)/);
assert.match(main, /FirebaseUser signed=firebaseAuth==null\?null:firebaseAuth\.getCurrentUser\(\)/);
assert.match(main, /String email=signed\.getEmail\(\)/);
assert.doesNotMatch(main.slice(main.indexOf("void draw(){"),main.indexOf("void addNavigation(")),/showSignedInEmail\(\)/);
assert.doesNotMatch(main.slice(main.indexOf("void heading("),main.indexOf("void showSignedInEmail(")),/showSignedInEmail\(\)/);
assert.match(main, /ownerSection\("AKAUN & BACKUP"\);\s*showSignedInEmail\(\)/);
assert.match(main, /void drawStaffSettings\(\)\{[\s\S]*?showSignedInEmail\(\)/);

console.log('PASS: login entry points remain available; signed-in email limited to Settings');
