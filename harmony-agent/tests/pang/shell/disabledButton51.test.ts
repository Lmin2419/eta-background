// EtaButton.kt @ bc970716 uses the same disabled fill and text for primary and tonal buttons.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';

test('disabled PANG buttons use the palette once and remain disabled for pointer and accessibility',()=>{
  const raw=readFileSync('entry/src/main/ets/ui/eta/components/EtaControls.ets','utf8').split('export struct EtaSwitch')[0];
  const functions=raw.slice(raw.indexOf('private containerColor('),raw.indexOf('  build()'))
    .replace(/private /g,'').replace(/: ResourceColor/g,'');
  const methods=runInNewContext('new class {'+functions+'}',{$r:(name:string)=>name});
  for(const primary of [false,true]){
    for(const small of [true,false]){
      for(const ghost of [false,true]){
        Object.assign(methods,{isEnabled:false,ghost,small,primary});
        assert.equal(methods.foreground(),'app.color.pang_text_tertiary');
        assert.equal(methods.containerColor(),ghost?'app.color.eta_transparent':'app.color.pang_control_fill');
      }
    }
  }
  assert.match(raw,/\.enabled\(this.isEnabled\)\.opacity\(1\)/);
  assert.match(raw,/if \(this.isEnabled\) \{ this.onAction\(\)/);
});
