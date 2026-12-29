// Strict decoder for SKILL.md, archive member names and references.
// Operates on the supplied subarray only. Reject overlong, truncated,
// surrogate and out of range sequences rather than changing file names.
export function skillUtf8(bytes:Uint8Array):string{
  let result='';
  for(let i=0;i<bytes.length;){
    const start=bytes[i++];
    if(start<128){result+=String.fromCharCode(start);continue;}
    if(start<194||start>244)throw Error('INVALID_UTF8');
    const extra=start<224?1:start<240?2:3;
    let cp=start&(63>>extra);
    for(let j=0;j<extra;j++){
      const next=bytes[i++];
      if((next&192)!==128)throw Error('INVALID_UTF8');
      cp=cp*64+(next&63);
    }
    if((extra===2&&cp<2048)||(extra===3&&cp<65536)||(cp>=55296&&cp<=57343)||cp>1114111)throw Error('INVALID_UTF8');
    if(cp===65279&&i===3)continue;
    result+=String.fromCodePoint(cp);
  }
  return result;
}
