// EtaPreferenceRow.kt @ bc970716, fixed-choice settings menus.
import test from 'node:test';
import assert from 'node:assert/strict';
import {choiceLetterSpacing,measuredChoiceMenu,preferenceActionBounds,settingsMenuWidth} from '../../../entry/src/main/ets/core/eta/etaPreferenceRowLayout';

test('a six-character title on 320 dp gives the menu value the same room as Android without moving the arrow',()=>{
 const row=320-32;
 const width=measuredChoiceMenu(row,true,6*17);
 assert.equal(width,102);
 assert.equal(width-22-6,74);
 assert.equal(320-32-width+(width-22-6),260);
 assert.equal(320-32-width+(width-22-6)+22,282);
 assert.equal(320-32-width-12-72,102);
 for(const content of [null,row-32]){
   assert.deepEqual(preferenceActionBounds(content,24,true,width),{gap:12,maxWidth:102});
   assert.deepEqual(preferenceActionBounds(content,24,true),{gap:12,maxWidth:'38%'});
   assert.deepEqual(preferenceActionBounds(content,24,false,width),preferenceActionBounds(content,24,false));
 }
});

test('measured menus preserve short titles and at least the Android title share when wrapping on narrow screens',()=>{
 for(const row of [218,288,366,379,748]){
   for(const leading of [true,false]){
     for(const title of [17,102,148.5,380,1024]){
       const available=row-32-12-(leading?40:0);
       const width=measuredChoiceMenu(row,leading,title);
       assert.equal(available-width,Math.min(Math.ceil(title),Math.floor(available*.55)));
       assert.ok(width>28);
     }
     for(const missing of [NaN,Infinity,0,-12]){
       assert.equal(measuredChoiceMenu(row,leading,missing),settingsMenuWidth(row));
     }
   }
 }
});

test('an overflowing label just short of another full glyph shares the rounding gap without reallocating its column',()=>{
 const width=measuredChoiceMenu(288,true,102)-22-6;
 const spacing=choiceLetterSpacing(width,90,15);
 assert.ok(spacing<0&&spacing>=-15/16);
 assert.ok(5*15+4*spacing<=width);
 for(const [available,natural,size] of [[width,30,15],[width,74,15],[width,90,0],[60,90,15],[61,90,15],[NaN,90,15],[width,Infinity,15]]){
   assert.equal(choiceLetterSpacing(available,natural,size),0);
 }
});
