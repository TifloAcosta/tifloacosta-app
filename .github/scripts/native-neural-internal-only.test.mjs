import test from 'node:test';
import assert from 'node:assert/strict';
import {assertInternalAudience,assertExclusiveGroup,internalOnlyExportOptions} from './native-neural-internal-only.mjs';
test('only Apple internal-only audience can be assigned',()=>{
  assert.doesNotThrow(()=>assertInternalAudience({attributes:{buildAudienceType:'INTERNAL_ONLY'}}));
  for (const audience of ['APP_STORE_ELIGIBLE',undefined,null]) assert.throws(()=>assertInternalAudience({attributes:{buildAudienceType:audience}}));
});
test('actual group linkage must be exclusive and confirmed',()=>{
  assert.equal(assertExclusiveGroup([], 'target'),false);
  assert.equal(assertExclusiveGroup([{id:'target'}],'target'),true);
  assert.throws(()=>assertExclusiveGroup([{id:'target'},{id:'other'}],'target'));
  assert.throws(()=>assertExclusiveGroup([{id:'other'}],'target'));
  assert.equal(assertExclusiveGroup([{id:'target'},{id:'target'}],'target'),false);
});
test('Xcode export and upload configurations prohibit public reuse and auto-renumbering',()=>{
  for(const destination of ['export','upload']) {
    const options=internalOnlyExportOptions({appProfile:'a',extensionProfile:'b',destination});
    assert.equal(options.destination,destination);
    assert.equal(options.testFlightInternalTestingOnly,true);
    assert.equal(options.manageAppVersionAndBuildNumber,false);
    assert.equal(options.provisioningProfiles['com.tifloacosta.app.ShareExtension'],'b');
  }
  assert.throws(()=>internalOnlyExportOptions({destination:'upload'}));
});
