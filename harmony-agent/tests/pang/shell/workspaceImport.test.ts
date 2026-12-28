import test from 'node:test';
import assert from 'node:assert/strict';
import {safeWorkspaceName,workspaceImportLabel,workspaceImportName} from '../../../entry/src/main/ets/core/workspace';

test('Android AgentFileReferenceGateway import cases and UTF-16 boundary',()=>{
  assert.equal(workspaceImportLabel('../../secret\nname'),'.._.._secret_name');
  assert.equal(workspaceImportLabel('..'),'imported-file');
  assert.equal(workspaceImportLabel('  '),'imported-file');
  assert.equal(workspaceImportLabel('x\\y\u007fz\u0085'),'x_y_z_');
  assert.equal(workspaceImportLabel('a'.repeat(79)+'🌱.txt'),'a'.repeat(79));
  assert.equal(workspaceImportLabel('前'.repeat(82)+'尾'),'前'.repeat(80));
});

test('ordinary files survive multi-selection, duplicate and reserved names cannot overwrite files',()=>{
  const used=new Set<string>();
  for(let i=0;i<12;i++){
    const raw='稿'.repeat(73)+i+'.txt';
    const name=workspaceImportName(raw,used,'00000000');
    assert.equal(name,raw);
    used.add(name);
    assert.equal(workspaceImportName(raw,used,'12345678'),'12345678-'+raw);
  }
  assert.equal(workspaceImportName('MEMORY-role-abc.md',used,'12345678'),'12345678-MEMORY-role-abc.md');
  assert.equal(workspaceImportName('../../hi',used,'12345678'),'12345678-.._.._hi');
  assert.throws(()=>workspaceImportName('a',new Set(['a','12345678-a']),'12345678'));
  assert.equal(workspaceImportName('稿'.repeat(80),new Set(['稿'.repeat(80)]),'12345678'),'12345678-'+'稿'.repeat(80));
});

test('ordinary workspace names use filesystem bytes without a 128-character cutoff',()=>{
  const name='a'.repeat(251)+'.txt';
  assert.equal(safeWorkspaceName(name),name);
  assert.equal(safeWorkspaceName('稿'.repeat(85)),'稿'.repeat(85));
  for(const invalid of [name+'x','稿'.repeat(86),'.hidden','a/b','..','..\\b','a\0b'])assert.throws(()=>safeWorkspaceName(invalid));
});
