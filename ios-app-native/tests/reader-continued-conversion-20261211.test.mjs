import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = name => readFileSync(new URL('../Sources/'+name, import.meta.url),'utf8');
test('user initiated conversion has a unique permitted background identifier and short fallback',()=>{
 const s=read('NativeTifloLector.swift'), p=read('Info.plist');
 assert.ok(p.includes('$(PRODUCT_BUNDLE_IDENTIFIER).reader-conversion.*'));
 assert.match(s,/if #available\(iOS 26\.0, \*\)/);
 assert.match(s,/bundle \+ "\.reader-conversion\." \+ id\.uuidString/);
 assert.match(s,/request\.strategy = \.fail/);
 assert.match(s,/try BGTaskScheduler\.shared\.submit\(request\)/);
 assert.match(s,/beginBackgroundTask\(withName: "TifloLector conversion"/);
 assert.match(s,/requestContinuedProcessing\(conversionID\)/);
 assert.match(s,/self\.continuedCompletion == nil/);
});
test('continued task reports bounded progress, cancels and completes only after durable import',()=>{
 const s=read('NativeTifloLector.swift');
 assert.match(s,/processing\.progress\.totalUnitCount = 1000/);
 assert.match(s,/processing\.expirationHandler = \{ \[weak self\]/);
 assert.match(s,/self\?\.expireConversion\(id\)/);
 assert.match(s,/guard activeConversionID == id, busy else \{ return \}/);
 assert.match(s,/processing\.setTaskCompleted\(success: success\)/);
 assert.match(s,/finishContinuedProcessing\(success: completed\)/);
 assert.match(s,/savedURL = persistentURL\s+completed = true/);
 assert.match(s,/BGTaskScheduler\.shared\.cancel\(taskRequestWithIdentifier: identifier\)/);
});
