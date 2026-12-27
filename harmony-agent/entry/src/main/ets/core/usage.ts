export interface TokenUsage {input:number;output:number;total:number;decodeMs?:number;decodeTokens?:number}
function measured(ms:unknown,tokens:unknown):Pick<TokenUsage,'decodeMs'|'decodeTokens'>{
 if(typeof ms!=='number'||!Number.isSafeInteger(ms)||ms<=0||typeof tokens!=='number'||!Number.isSafeInteger(tokens)||tokens<=0)return {};
 return {decodeMs:ms,decodeTokens:tokens};
}
export function usageOf(value:any):TokenUsage|undefined{
 if(!value)return undefined;const input=value.input_tokens??value.prompt_tokens??value.promptTokenCount??value.input,output=value.output_tokens??value.completion_tokens??value.candidatesTokenCount??value.output;
 if(typeof input!=='number'||typeof output!=='number'||!Number.isSafeInteger(input)||!Number.isSafeInteger(output)||input<0||output<0)return undefined;
 const total=value.total_tokens??value.totalTokenCount??value.total??input+output;return {...measured(value.decodeMs,value.decodeTokens??output),input,output,total:typeof total==='number'&&Number.isSafeInteger(total)&&total>=0?total:input+output};
}
export function sumUsage(a:TokenUsage|undefined,b:TokenUsage):TokenUsage{
 const first=measured(a?.decodeMs,a?.decodeTokens??a?.output),next=measured(b.decodeMs,b.decodeTokens??b.output);
 return {...measured((first.decodeMs||0)+(next.decodeMs||0),(first.decodeTokens||0)+(next.decodeTokens||0)),input:(a?.input||0)+b.input,output:(a?.output||0)+b.output,total:(a?.total||0)+b.total};}
