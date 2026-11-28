import test from 'node:test';
import assert from 'node:assert/strict';
import { buildIndex, isExcludedShortcut, scopedShortcutPolicy } from '../scripts/cinema-central-index.mjs';
const folderMime='application/vnd.google-apps.folder';
const root={id:'root_00000000',name:'Root',mimeType:folderMime,resourceKey:'private_key_001'};
const child={id:'child_0000000',name:'Films',mimeType:folderMime,resourceKey:'private_key_002'};
const media={id:'movie_0000000',name:'Late title.mp3',mimeType:'audio/mpeg',size:'1234',resourceKey:'private_key_003'};
test('traverses over 40 pages, resolves folders and removes all secrets from output',async()=>{
  let calls=0;
  const snapshot=await buildIndex({sourceID:'audesc-es',root,listPage:async(folder,path,token)=>{
    calls++;
    if(folder.id===root.id){
      const page=Number(token||0);
      if(page<45)return {files:page===0?[child]:[],nextPageToken:String(page+1)};
      return {files:[]};
    }
    return {files:[media]};
  }});
  assert.equal(calls,47);
  assert.equal(snapshot.complete,true);
  assert.equal(snapshot.hits.length,1);
  assert.equal(snapshot.hits[0].entry.name,media.name);
  assert.equal(snapshot.hits[0].entry.size,1234);
  assert.deepEqual(snapshot.hits[0].path.map(p=>p.id),[root.id,child.id]);
  assert.doesNotMatch(JSON.stringify(snapshot),/resourceKey|private_key|nextPageToken|pageCursor/);
});
test('refuses incomplete, shortcut and repeated pagination; no false complete index',async()=>{
  for(const listPage of [
    async()=>({files:[],incompleteSearch:true}),
    async()=>({files:[{id:'shortcut_0000',name:'Unresolved',mimeType:'application/vnd.google-apps.shortcut'}]}),
    async()=>({files:[],nextPageToken:'repeat'})
  ]) await assert.rejects(buildIndex({sourceID:'audesc-es',root,listPage}));
});
test('does not traverse unapproved sources',async()=>{
  let called=false;
  await assert.rejects(buildIndex({sourceID:'private',root,listPage:async()=>{called=true;return {files:[]}}}));
  assert.equal(called,false);
});

test('internal folder and file shortcuts resolve after traversal without extra requests or duplicates',async()=>{
  const shortcut=(id,targetId,targetMimeType)=>({id,name:'Alias',mimeType:'application/vnd.google-apps.shortcut',shortcutDetails:{targetId,targetMimeType}});
  let report, calls=0;
  const snapshot=await buildIndex({sourceID:'audesc-latino',root,onShortcutReport:r=>report=r,listPage:async(folder)=>{
    calls++;
    return folder.id===root.id?{files:[shortcut('alias_00000001',child.id,folderMime),shortcut('alias_00000002',media.id,media.mimeType),child]}:{files:[media]};
  }});
  assert.equal(calls,2);
  assert.equal(snapshot.hits.length,1);
  assert.equal(report.internal,2);
  assert.equal(report.outsideOrMissing,0);
  assert.deepEqual(snapshot.hits[0].path.map(p=>p.id),[root.id,child.id]);
});
test('outside shortcut targets never trigger a request; report aggregates without identifiers',async()=>{
  const external='outside_000001';
  let report,calls=0;
  await assert.rejects(buildIndex({sourceID:'audesc-latino',root,onShortcutReport:r=>report=r,listPage:async(folder)=>{
    calls++;
    assert.equal(folder.id,root.id);
    return {files:[{id:'alias_00000003',name:'External alias',mimeType:'application/vnd.google-apps.shortcut',shortcutDetails:{targetId:external,targetMimeType:folderMime}}]};
  }}),/publisher scope must be confirmed/);
  assert.equal(calls,1);
  assert.equal(report.outsideOrMissing,1);
  assert.equal(report.unresolvedFolders,1);
  assert.doesNotMatch(JSON.stringify(report),/outside_000001|External alias/);
});

test('opt-in private diagnostic names only unresolved shortcut paths and never follows targets',async()=>{
  const mimeType='application/vnd.google-apps.shortcut';
  const alias=(id,name,targetId,targetMimeType)=>({id,name,mimeType,resourceKey:'private_key_004',shortcutDetails:{targetId,targetMimeType}});
  const unresolved=[],queried=[];
  let report;
  await assert.rejects(buildIndex({sourceID:'audesc-latino',root,
    onShortcutReport:r=>report=r,onUnresolvedShortcut:r=>unresolved.push(r),
    listPage:async folder=>{
      queried.push(folder.id);
      if(folder.id===root.id)return {files:[child,alias('alias_00000004','Root alias','outside_000001',folderMime)]};
      return {files:[media,alias('alias_00000005','Redundant',media.id,media.mimeType),
        alias('alias_00000006','Nested alias','outside_000002',media.mimeType)]};
    }}),/publisher scope must be confirmed/);
  assert.deepEqual(queried,[root.id,child.id]);
  assert.deepEqual(unresolved,[
    {location:['Root','Root alias'],targetKind:'folder',reason:'outside-or-missing'},
    {location:['Root','Films','Nested alias'],targetKind:'file-or-other',reason:'outside-or-missing'}
  ]);
  assert.equal(report.internal,1);
  assert.doesNotMatch(JSON.stringify({report,unresolved}),/outside_00000|private_key|alias_00000|Redundant/);
});

// The approved shortcut's ID is encoded from the observed public entry, not its target.
// Test the actual exclusion, including source/root/type boundaries.
test('only the specifically excluded Latino root folder shortcut may be skipped',async()=>{
  const id=Buffer.from('MWRIR3pZazVvcWN0WTdqcWN5cDV6YmFZeWJtWEV5bDNo','base64').toString('utf8');
  const alias={id,name:'Redundant collection',mimeType:'application/vnd.google-apps.shortcut',
    shortcutDetails:{targetId:'outside_000001',targetMimeType:folderMime}};
  assert.equal(isExcludedShortcut('audesc-latino',root,root,alias),true);
  assert.equal(isExcludedShortcut('audesc-es',root,root,alias),false);
  assert.equal(isExcludedShortcut('audesc-latino',root,child,alias),false);
  assert.equal(isExcludedShortcut('audesc-latino',root,root,{...alias,id:'different_00001'}),false);
  assert.equal(isExcludedShortcut('audesc-latino',root,root,{...alias,shortcutDetails:{targetId:'outside_000001',targetMimeType:media.mimeType}}),false);
  let report,calls=0;
  const snapshot=await buildIndex({sourceID:'audesc-latino',root,onShortcutReport:r=>report=r,listPage:async()=>{
    calls++;return {files:[alias,media]};
  }});
  assert.equal(calls,1);
  assert.equal(snapshot.hits.length,1);
  assert.equal(report.excluded,1);
  assert.equal(report.outsideOrMissing,0);
  await assert.rejects(buildIndex({sourceID:'audesc-latino',root,listPage:async()=>({files:[alias,{...alias,id:'different_00001'}]})}),/publisher scope must be confirmed/);
});

test('three additional excluded shortcuts are scoped to exact Latino parent and identity; no target requests',async()=>{
  const latino={...root,id:'1QLdGMKfZBKo7KtCyXGQM4UJUoL7P8id0'};
  const entries=[{"parent":"1Pbrolzpg7zcRNWXkA8NXerouwC_QUoPX","id":"12LUl5iP7lcgZUJnutlZ46wen31-8eu9Z","kind":"folder"},{"parent":"12TREBBwe_dcVorRwunT3eVF-drbRhS9I","id":"1rOyDk16PdH92fz5NpM0jcEIgF3qPfr0c","kind":"file"},{"parent":"12TREBBwe_dcVorRwunT3eVF-drbRhS9I","id":"1LbxhSjxuxxLRTYr0t3GTcBJ2w9Ns3sjP","kind":"file"}];
  for(const item of entries){
    const folder={...child,id:item.parent};
    const alias={id:item.id,name:'Excluded',mimeType:'application/vnd.google-apps.shortcut',
      shortcutDetails:{targetId:'outside_000001',targetMimeType:item.kind==='folder'?folderMime:media.mimeType}};
    assert.equal(isExcludedShortcut('audesc-latino',latino,folder,alias),true);
    assert.equal(isExcludedShortcut('audesc-es',latino,folder,alias),false);
    assert.equal(isExcludedShortcut('audesc-latino',latino,child,alias),false);
    let attempts=0,report;
    const snapshot=await buildIndex({sourceID:'audesc-latino',root:latino,
      listPage:async f=>({files:f.id===latino.id?[folder]:[alias,media]}),
      resolveApprovedShortcut:async()=>{attempts++;throw Error('must never follow exclusion')},onShortcutReport:r=>report=r});
    assert.equal(snapshot.complete,true);
    assert.equal(report.excluded,1);assert.equal(attempts,0);
  }
});
test('a known approved shortcut with changed target is rejected before any external request',async()=>{
  const latino={...root,id:'1QLdGMKfZBKo7KtCyXGQM4UJUoL7P8id0'};
  const folder={...child,id:'1DEmHUN-xBHxhTlfyYVFGvPW9SThjpSiZ'};
  const alias={id:'17GZZao6FwH587yIJyUWO5exe0Z73RdEr',name:'Changed',mimeType:'application/vnd.google-apps.shortcut',shortcutDetails:{targetId:'outside_000001',targetMimeType:folderMime}};
  let attempts=0;
  await assert.rejects(buildIndex({sourceID:'audesc-latino',root:latino,listPage:async f=>({files:f.id===latino.id?[folder]:[alias]}),
    resolveApprovedShortcut:async()=>{attempts++;}}),/Approved shortcut destination changed/);
  assert.equal(attempts,0);
});
