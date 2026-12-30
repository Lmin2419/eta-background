import test from 'node:test';
import assert from 'node:assert/strict';
import {recentDesktopWorkspace,desktopReferenceRows,desktopReferenceWorkspaces,projectDesktopReference,toggleDesktopReferenceGroup,DesktopReferenceRow,referenceListed,referenceRowStatus,referenceRowShowsUnread,referenceGroupStatus} from '../../../entry/src/main/ets/core/pang/desktop/desktopReference';
const ids=(rows:DesktopReferenceRow[])=>rows.map(r=>r.id);
test('Android recent attention, busy, activity ordering and workspace pinned order; blank and archive excluded',()=>{
 const rows=desktopReferenceRows(), before=JSON.stringify(rows),p=projectDesktopReference(rows,desktopReferenceWorkspaces(),'',[]);
 assert.equal(p.showRecent,true); assert.deepEqual(p.groups.map(g=>g.key),['recent','workspace:w1','other','archived']);
 assert.deepEqual(ids(p.groups[0].rows),['s1','s4','s6','s2']); assert.deepEqual(ids(p.groups[1].rows),['s2','s1','s6']);
 assert.deepEqual(ids(p.groups[2].rows),['s4']); assert.deepEqual(ids(p.groups[3].rows),['s5']);
 assert.deepEqual(p.groups.map(g=>g.expanded),[true,false,false,false]); assert.equal(JSON.stringify(rows),before);
});
test('folding only changes local presentation and empty workspaces remain listed',()=>{
 const rows=desktopReferenceRows(),workspaces=desktopReferenceWorkspaces().concat([{id:'w2',title:'empty fixture'}]);
 const fold=toggleDesktopReferenceGroup([], 'workspace:w1');
 const p=projectDesktopReference(rows,workspaces,'',fold); assert.equal(p.groups[1].expanded,true);assert.deepEqual(ids(p.groups[2].rows),[]);
 assert.deepEqual(toggleDesktopReferenceGroup(fold,'workspace:w1'),[]);
 const single=projectDesktopReference(rows.filter(r=>r.id==='s1'),workspaces,'',[]);assert.equal(single.showRecent,false);assert.equal(single.groups[0].expanded,true);
});
test('search trims and folds case, includes archived titles but excludes blank/subagent and does not change folding',()=>{
 const rows=desktopReferenceRows();rows.push({...rows[0],id:'child',subagent:true,title:'CI hidden'});
 const fold=['workspace:w1'];const p=projectDesktopReference(rows,desktopReferenceWorkspaces(),'  ci  ',fold);
 assert.equal(p.searching,true);assert.deepEqual(ids(p.results),['s2']);assert.deepEqual(p.groups,[]);
 assert.deepEqual(ids(projectDesktopReference(rows,desktopReferenceWorkspaces(),'数据库',fold).results),['s5']);
 assert.deepEqual(ids(projectDesktopReference(rows,desktopReferenceWorkspaces(),'not found',fold).results),[]);
 assert.equal(referenceListed(rows[6]),false);assert.deepEqual(fold,['workspace:w1']);
});
test('recent limit five, unknown workspace becomes other, group sorting does not mutate supplied arrays',()=>{
 const rows=desktopReferenceRows();for(let i=0;i<5;i++)rows.push({...rows[5],id:'more'+i,workspaceId:'unknown',updatedAt:1000+i});
 const copy=JSON.stringify(rows),p=projectDesktopReference(rows,desktopReferenceWorkspaces(),'',[]);
 assert.equal(p.groups[0].rows.length,5);assert.deepEqual(ids(p.groups[0].rows).slice(0,2),['s1','s4']);
 assert.equal(p.groups.find(g=>g.kind==='other')?.rows.length,6);assert.equal(JSON.stringify(rows),copy);
});

test('Android display priority: attention before running, no unread dot alongside active status',()=>{
 const sample=desktopReferenceRows()[0];
 const both={...sample,attention:true,busy:true,unread:true};
 assert.equal(referenceRowStatus(both),'attention');
 assert.equal(referenceRowShowsUnread(both),false);
 const running={...both,attention:false};
 assert.equal(referenceRowStatus(running),'running');
 assert.equal(referenceRowShowsUnread(running),false);
 const idle={...running,busy:false};
 assert.equal(referenceRowStatus(idle),'none');
 assert.equal(referenceRowShowsUnread(idle),true);
 assert.equal(referenceRowShowsUnread({...idle,unread:false}),false);
});
test('Android collapsed group summarizes attention or running in the fixed status slot, archive never does',()=>{
 const rows=desktopReferenceRows();
 const group=projectDesktopReference(rows,desktopReferenceWorkspaces(),'',[]).groups[1];
 assert.equal(group.expanded,false);
 assert.equal(referenceGroupStatus(group),'attention');
 assert.equal(referenceGroupStatus({...group,expanded:true}),'none');
 assert.equal(referenceGroupStatus({...group,kind:'archived'}),'none');
 const running=group.rows.map(row=>({...row,attention:false}));
 assert.equal(referenceGroupStatus({...group,rows:running}),'running');
 assert.equal(referenceGroupStatus({...group,rows:running.map(row=>({...row,busy:false}))}),'none');
 assert.equal(referenceGroupStatus({...group,rows:[]}),'none');
});

test('toolbar creation follows the first listed recent workspace even when the group is closed',()=>{
 const rows=desktopReferenceRows(),before=JSON.stringify(rows);
 const workspaces=[{id:'default',title:'Default'},...desktopReferenceWorkspaces()];
 assert.equal(recentDesktopWorkspace(rows,workspaces),'w1');
 assert.equal(recentDesktopWorkspace(rows.filter(r=>r.id==='s2'),workspaces),'w1');
 assert.equal(recentDesktopWorkspace(rows.filter(r=>r.id!=='s1'),workspaces),'default');
 assert.equal(recentDesktopWorkspace(rows,[workspaces[0]]),'default');
 assert.equal(recentDesktopWorkspace(rows.filter(r=>r.archived||r.blank),workspaces),'default');
 assert.equal(recentDesktopWorkspace(rows,[]),'');
 assert.equal(JSON.stringify(rows),before);
});
