// Existing ordinary-chat measured counters only; exact local labels, no provider calls.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync,readdirSync } from 'node:fs';
import { knownMessageUsageCounts,messageUsageLine } from '../../../entry/src/main/ets/core/eta/presentation/messageUsageLine';
import { TokenUsageUi } from '../../../entry/src/main/ets/core/eta/model/conversation';
const usage=(input:number|null,output:number|null):TokenUsageUi=>({inputTokens:input,outputTokens:output,contextTokens:null,reasoningTokens:null,cachedTokens:null});
test('validated direct-resource input and output keep known zero and exact safe counters; no inferred values',()=>{
  assert.deepEqual(knownMessageUsageCounts(null),{input:null,output:null});
  assert.deepEqual(knownMessageUsageCounts(usage(12,3)),{input:12,output:3});
  assert.deepEqual(knownMessageUsageCounts(usage(0,null)),{input:0,output:null});
  assert.deepEqual(knownMessageUsageCounts(usage(null,0)),{input:null,output:0});
  assert.deepEqual(knownMessageUsageCounts(usage(-1,3)),{input:null,output:3});
  assert.deepEqual(knownMessageUsageCounts(usage(0.5,Infinity)),{input:null,output:null});
  assert.deepEqual(knownMessageUsageCounts(usage(Number.MAX_SAFE_INTEGER,Number.MAX_SAFE_INTEGER+1)),{input:Number.MAX_SAFE_INTEGER,output:null});
  assert.deepEqual(knownMessageUsageCounts({...usage(null,null),contextTokens:99,reasoningTokens:7,cachedTokens:6}),{input:null,output:null});
  assert.equal(messageUsageLine(usage(12,3),'令牌','输入','输出'),'令牌 · 输入 12 · 输出 3');
});
interface Entry{ name:string;value:string; }
interface StringFile{string?:Entry[];}
test('three direct resource templates preserve exact existing locale wording, positional strings and unique keys',()=>{
  const root=new URL('../../../entry/src/main/resources/',import.meta.url);
  const expected:Record<string,string[]>={base:['令牌','输入','输出'],en_US:['Tokens','Input','Output'],zh_Hant:['權杖','輸入','輸出']};
  for(const locale of Object.keys(expected)){
    const [token,input,output]=expected[locale];
    const folder=new URL(locale+'/element/',root);
    const all=readdirSync(folder).filter(n=>n.endsWith('.json')).flatMap(n=>(JSON.parse(readFileSync(new URL(n,folder),'utf8')) as StringFile).string||[]);
    for(const [name,value] of [
      ['pang_message_usage_tokens',token],
      ['pang_message_usage_both',token+' · '+input+' %1$s · '+output+' %2$s'],
      ['pang_message_usage_input_only',token+' · '+input+' %1$s'],
      ['pang_message_usage_output_only',token+' · '+output+' %1$s']
    ]){
      assert.deepEqual(all.filter(x=>x.name===name),[{name,value}]);
    }
  }
});
