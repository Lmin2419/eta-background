import test from 'node:test';
import assert from 'node:assert/strict';
import { BrowserSites, BrowserSiteStore } from '../../../entry/src/main/ets/core/pang/tools/browserSites';

function memory(){
  const rows=new Map<string,string>();
  const store:BrowserSiteStore={
    read:key=>rows.get(key)??'',
    write:(key,value)=>{rows.set(key,value);},
    remove:key=>{rows.delete(key);}
  };
  return {rows,store};
}

test('site shortcuts survive reopening more than six sites, never keeping a search, path, or fragment',()=>{
  const {rows,store}=memory();
  const sites=new BrowserSites('first',store);
  for(let index=0;index<65;index++)sites.visit('https://site'+index+'.example/page?private=1#private');
  const current=sites.visit('HTTPS://SiTe2.Example:443/path');
  assert.equal(current.length,65);
  assert.equal(current[0],'https://site2.example');
  assert.equal(current.at(-1),'https://site0.example');
  assert.doesNotMatch(Array.from(rows.values()).join(''),/private|page|path/);
  assert.deepEqual(new BrowserSites('first',store).all(),current);
  assert.equal(sites.visit('https://site2.example:8443/index')[0],'https://site2.example:8443');
  assert.deepEqual(new BrowserSites('first',store).all(),sites.all());
});

test('owners stay separate, including the unassigned old list, and clearing a chat leaves others untouched',()=>{
  const {rows,store}=memory();
  rows.set('origins','["https://legacy.example"]');
  assert.throws(()=>new BrowserSites('',store));
  const a=new BrowserSites('甲/乙',store),b=new BrowserSites('甲%2F乙',store);
  assert.deepEqual(a.all(),[]);assert.deepEqual(b.all(),[]);
  a.visit('https://a.example/');
  b.visit('https://b.example/');
  assert.deepEqual(new BrowserSites('甲/乙',store).all(),['https://a.example']);
  a.clear();
  assert.deepEqual(new BrowserSites('甲/乙',store).all(),[]);
  assert.deepEqual(new BrowserSites('甲%2F乙',store).all(),['https://b.example']);
  assert.equal(rows.get('origins'),'["https://legacy.example"]');
});

test('large lists restore every valid origin in order and tolerate a bad entry without allowing unsafe addresses',()=>{
  const {rows,store}=memory();
  new BrowserSites('test',store).visit('https://one.example');
  const key=Array.from(rows.keys())[0];
  const valid=Array.from({length:5000},(_,i)=>'https://site'+i+'.example');
  rows.set(key,JSON.stringify([null,...valid,'file:///tmp','http://test.example',3,'https://site4.example/page']));
  const sites=new BrowserSites('test',store);
  assert.deepEqual(sites.all(),valid);
  for(const value of ['file:///tmp','http://test.example','https://localhost','https://user@example.org/']){
    assert.throws(()=>sites.visit(value));
  }
  assert.deepEqual(sites.all(),valid);
  store.write=()=>{throw Error('storage unavailable');};
  store.remove=()=>{throw Error('storage unavailable');};
  assert.throws(()=>sites.visit('https://next.example/'));
  assert.throws(()=>sites.clear());
  assert.deepEqual(sites.all(),valid);
});
