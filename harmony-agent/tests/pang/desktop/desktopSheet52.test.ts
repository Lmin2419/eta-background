// DesktopSessionSheets.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { desktopBodyLimit } from '../../../entry/src/main/ets/core/pang/desktop/desktopSheet';

test('centered desktop settings can scroll the last row into the visible sheet',()=>{
  // API 26, desktop48-goals: sheet 287..857, content starts at 351;
  // last goal button ended at y903. Window based limit (880) hid that row.
  const limit=desktopBodyLimit(1100,570);
  assert.equal(limit,456);
  assert.ok(351+limit<857);
  assert.ok(903-351-limit>0);
  assert.equal(desktopBodyLimit(1100,570,true),427.5);
  assert.equal(desktopBodyLimit(1100,460),368);
});

test('phone sheets retain Android fractions without feeding the fitted height back into layout',()=>{
  assert.equal(desktopBodyLimit(896,0),716.8);
  assert.equal(desktopBodyLimit(896,0,true),672);
  assert.equal(desktopBodyLimit(896,Number.NaN),716.8);
  assert.equal(desktopBodyLimit(0,0),undefined);
  assert.equal(desktopBodyLimit(560,1080),448);
});
