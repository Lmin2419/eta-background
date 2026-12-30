import test from 'node:test';
import assert from 'node:assert/strict';
import {deflateSync,inflateSync} from 'node:zlib';
import {readFileSync} from 'node:fs';
import {AttachmentPreviewSelection,ATTACHMENT_PREFIX_BYTES,AttachmentPreviewCandidate} from '../../../entry/src/main/ets/core/attachment/selectedAttachmentPreview';
import {checkedStaticPng,prepareSelectedPng,SelectedPngSession,SelectedPngBytes,PreviewDecodedImage} from '../../../entry/src/main/ets/core/pang/media/selectedPngPreview';
function chunk(type:string,data:Buffer){const out=Buffer.alloc(data.length+12);out.writeUInt32BE(data.length,0);out.write(type,4,'ascii');data.copy(out,8);let crc=0xffffffff;for(const b of out.subarray(4,8+data.length)){crc^=b;for(let i=0;i<8;i++)crc=(crc>>>1)^((crc&1)?0xedb88320:0);}out.writeUInt32BE((crc^0xffffffff)>>>0,8+data.length);return out;}
const signature=Buffer.from([137,80,78,71,13,10,26,10]);
function png(w=2,h=1,extra:Buffer[]=[],bitDepth=8,interlace=0){const hdr=Buffer.alloc(13);hdr.writeUInt32BE(w,0);hdr.writeUInt32BE(h,4);hdr[8]=bitDepth;hdr[9]=6;hdr[12]=interlace;const pixels=Buffer.from([0,255,0,0,255,0,255,0,255]);return Buffer.concat([signature,chunk('IHDR',hdr),...extra,chunk('IDAT',deflateSync(pixels)),chunk('IEND',Buffer.alloc(0))]);}
function selected(bytes:Uint8Array):SelectedPngBytes {
 const selection=new AttachmentPreviewSelection(),generation=selection.begin();assert.equal(selection.complete(generation,[{mimeType:'image/png',displayName:'fixture.png',sizeBytes:bytes.length,header:bytes.slice(0,ATTACHMENT_PREFIX_BYTES)}]),'accepted');return {candidate:selection.snapshot()[0],bytes};
}
const fakeImage=()=>({releaseCount:0});
function delay<T>(){let resolve!:(v:T)=>void;return {promise:new Promise<T>(r=>resolve=r),resolve:(v:T)=>resolve(v)};}

test('real synthetic static PNG bytes with valid CRC and original two pixels are accepted, exact bounded byte copy',()=>{
 const raw=png();assert.deepEqual(checkedStaticPng(raw),{width:2,height:1});
 // Verify the fabricated fixture itself, not a claimed native decode.
 const pos=8+25;const count=raw.readUInt32BE(pos);assert.deepEqual(inflateSync(raw.subarray(pos+8,pos+8+count)),Buffer.from([0,255,0,0,255,0,255,0,255]));
 const input=selected(raw),checked=prepareSelectedPng(input)!;assert.equal(checked.id,input.candidate.id);assert.deepEqual(new Uint8Array(checked.buffer),new Uint8Array(raw));
 raw.fill(0);assert.equal(new Uint8Array(checked.buffer)[0],137);
});
test('bad CRC, invalid dimensions, unsupported animation/metadata, trailing bytes and ambiguous candidate reject before decoder',()=>{
 const bad=png();bad[29]^=1;
 for(const bytes of [bad,png(2049),png(2048,2048),png(2,1,[],16),png(2,1,[],8,1),png(2,1,[chunk('acTL',Buffer.alloc(8))]),png(2,1,[chunk('iCCP',Buffer.alloc(8))]),Buffer.concat([png(),Buffer.from([1])]),png().subarray(0,png().length-1)])assert.equal(checkedStaticPng(bytes),null);
 const valid=selected(png());for(const change of [{displayName:'outside.png/path'},{mimeType:'image/jpeg'},{sizeBytes:valid.bytes.length+1},{status:'other'}])assert.equal(prepareSelectedPng({...valid,candidate:{...valid.candidate,...change} as AttachmentPreviewCandidate}),null);
});
test('explicit accepted decode only, mismatch releases, close clears the held resource exactly once',async()=>{
 let decodeCount=0;const value=fakeImage();const session=new SelectedPngSession({decode:async(_buffer,size)=>{decodeCount++;return {value,size,release:async()=>{value.releaseCount++;}};}});
 const valid=selected(png());assert.equal(await session.open({...valid,bytes:valid.bytes.subarray(0,20)}),null);assert.equal(decodeCount,0);
 assert.equal(await session.open(valid),value);assert.equal(decodeCount,1);await session.clear();await session.clear();assert.equal(value.releaseCount,1);
 let mismatched=0;const wrong=new SelectedPngSession({decode:async()=>({value:{},size:{width:3,height:1},release:async()=>{mismatched++;}})});assert.equal(await wrong.open(valid),null);assert.equal(mismatched,1);
});
test('closing while async decode pending releases stale result, no overlapping decode, explicit later selection works',async()=>{
 let calls=0,released=0;const gate=delay<PreviewDecodedImage<string>>(),entered=delay<void>();
 const session=new SelectedPngSession<string>({decode:async(_buffer,size)=>{calls++;if(calls===1){entered.resolve();return gate.promise;}return {value:'later',size,release:async()=>{released++;}};}});
 const input=selected(png());const first=session.open(input);await entered.promise;await session.clear();assert.equal(await session.open(input),null);assert.equal(calls,1);
 gate.resolve({value:'stale',size:{width:2,height:1},release:async()=>{released++;}});assert.equal(await first,null);assert.equal(released,1);
 assert.equal(await session.open(input),'later');await session.clear();assert.equal(calls,2);assert.equal(released,2);
});
test('resource manifest exact, public decoder uses bytes only and viewer has no URI/file/network/send/save controls',()=>{
 const root=new URL('../../../entry/src/main/',import.meta.url),manifest=JSON.parse(readFileSync(new URL('RESOURCE_REFERENCES.source',import.meta.url),'utf8')) as {keys:string[];sources:{locale:string;values:string[]}[]};
 for(const s of manifest.sources){const rows=JSON.parse(readFileSync(new URL('resources/'+s.locale+'/element/pang41_media_string.json',root),'utf8')).string;assert.deepEqual(rows,manifest.keys.map((name,i)=>({name,value:s.values[i]})));}
 const platform=readFileSync(new URL('ets/platform/pang/media/SelectedPngDecoder.ets',root),'utf8');assert.match(platform,/image\.createImageSource\(buffer\)/);assert.match(platform,/source\.release\(\)/);assert.doesNotMatch(platform,/fileIo|openSync|fetch\(|http\.|upload|save\(/);
 const view=readFileSync(new URL('ets/ui/pang/media/SelectedPngViewer.ets',root),'utf8');assert.match(view,/Image\(this\.pixel\).*ImageFit\.Contain/);assert.match(view,/action_close/);assert.doesNotMatch(view,/Web\(|save\(|share\(|send\(|loadUrl/);
});

test('preview-only wrapper embeds the exact verified 71-byte synthetic PNG and is absent from production pages',()=>{
  const root=new URL('../../../entry/src/main/',import.meta.url),wrapper=readFileSync(new URL('ets/pages/PangSelectedPngPreview.ets',root),'utf8');
  const embedded=/const FIXTURE_PNG:number\[\]=\[([\d,]+)\];/.exec(wrapper);assert.ok(embedded);assert.deepEqual(Buffer.from(embedded[1].split(',').map(Number)),png());
  const pages=JSON.parse(readFileSync(new URL('resources/base/profile/main_pages.json',root),'utf8')).src as string[];assert.equal(pages.includes('pages/PangSelectedPngPreview'),false);
  assert.match(wrapper,/onClick\(\(\)=>this\.open\(\)\)/);assert.doesNotMatch(wrapper,/fileIo|createImageSource|fetch\(|upload|send\(|save\(/);
  const manifest=JSON.parse(readFileSync(new URL('preview-manifest.json',import.meta.url),'utf8'));assert.deepEqual(manifest,[{file:'selected-png-preview.json',page:'pages/PangSelectedPngPreview'},{file:'selected-text-preview.json',page:'pages/PangSelectedPngPreview'},{file:'image-settings.json',page:'pages/FoundationPreview'},{file:'media48-oss-fields-in-app.json',page:'pages/FoundationPreview'},{file:'media48-voice-read-in-app.json',page:'pages/FoundationPreview'},{file:'media48-word-pages-in-app.json',page:'pages/FoundationPreview'},{file:'media49-asr-providers-in-app.json',page:'pages/FoundationPreview'},{file:'media49-tts-providers-in-app.json',page:'pages/FoundationPreview'},{file:'media49-account-voices-in-app.json',page:'pages/FoundationPreview'},{file:'media49-voice-presets-in-app.json',page:'pages/FoundationPreview'},{file:'media49-speech-recovery-in-app.json',page:'pages/PangSpeechRecoveryPreview'},{file:'media49-realtime-in-app.json',page:'pages/FoundationPreview'},{file:'media49-models-in-app.json',page:'pages/FoundationPreview'},{file:'media49-probe-in-app.json',page:'pages/FoundationPreview'},{file:'media49-bound-in-app.json',page:'pages/PangBoundSpeechPreview'},{file:'media49-image-options-in-app.json',page:'pages/FoundationPreview'},{file:'media49-generated-in-app.json',page:'pages/PangGeneratedPreview'},{file:'media49-gallery-in-app.json',page:'pages/PangGeneratedPreview'},{file:'media49-browser-stage-in-app.json',page:'pages/FoundationPreview'},{file:'media49-browser-dock-in-app.json',page:'pages/FoundationPreview'},{file:'media49-browser-address-in-app.json',page:'pages/FoundationPreview'},{file:'media49-browser-companion-in-app.json',page:'pages/FoundationPreview'},{file:'media49-browser-receipts-in-app.json',page:'pages/FoundationPreview'},{file:'media49-catalog-in-app.json',page:'pages/FoundationPreview'},{file:'media50-gallery-reopen-in-app.json',page:'pages/FoundationPreview'},{file:'media50-browser-submit-in-app.json',page:'pages/FoundationPreview'},{file:'media51-browser-drag-in-app.json',page:'pages/FoundationPreview'}]);
});

test('SpeechOssScreen terms match Android labels and field coverage preserves every original OSS step',()=>{
  // These protocol labels come from ui/voice/SpeechOssScreen.kt (bc97071), not strings_imagegen.xml.
  for (const locale of ['base','zh_Hant','en_US']) {
    const path = new URL('../../../entry/src/main/resources/'+locale+'/element/pang48_speech_oss.json',import.meta.url);
    assert.deepEqual(JSON.parse(readFileSync(path,'utf8')).string,[
      {name:'pang_oss_endpoint',value:'Endpoint'},
      {name:'pang_oss_bucket',value:'Bucket'},
      {name:'pang_oss_access_id',value:'AccessKey ID'},
      {name:'pang_oss_access_secret',value:'AccessKey Secret'}
    ]);
  }
  const original = JSON.parse(readFileSync(new URL('../../ui/media48-oss-in-app.json',import.meta.url),'utf8'));
  const fields = JSON.parse(readFileSync(new URL('./media48-oss-fields-in-app.json',import.meta.url),'utf8'));
  assert.equal(fields.page,original.page);
  let i=0;
  const extra=[];
  for (const step of fields.steps) {
    if (JSON.stringify(step)===JSON.stringify(original.steps[i])) i++;
    else extra.push(step);
  }
  assert.equal(i,original.steps.length);
  assert.deepEqual(extra,[
    {expect:{id:'speech-asr-key',enabled:true}},
    {expectMissing:{id:'speech-asr-key'}},
    ...['region','endpoint','bucket','prefix','access-id','access-secret']
      .map(key=>({expect:{id:'speech-oss-'+key,enabled:true}}))
  ]);
});

test('ASR connections run through the home screen, invalid input and restored selection',()=>{
  const scenario=JSON.parse(readFileSync(new URL('media49-asr-providers-in-app.json',import.meta.url),'utf8'));
  assert.equal(scenario.page,'pages/FoundationPreview');
  assert.equal(scenario.devicePage,'pages/Index');
  const steps=JSON.stringify(scenario.steps);
  assert.match(steps,/会话历史.*speech-open-recognition.*AsrMimo.*AsrMissingKey.*AsrReopen/);
  assert.match(steps,/speech-provider-url-clear.*speech-save-feedback/);
  assert.match(steps,/speech-engine-deepseek.*speech-engine-openai.*speech-provider-language/);
});
