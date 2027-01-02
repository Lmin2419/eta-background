import { ProviderDeployment,vertexInference,vertexModelRoot } from './pang/model/providerDeployment';
import type { RequestBodies } from './pang/model/customBody';
import { ModelMetadata, metadataFor, safeHeaders } from './modelMetadata';
import { Message, ModelClient, ModelReply, RunControl } from './types';
import { ModelProtocol, completeProtocol } from './protocols';
import { completeFoundationProvider,compactFoundationHistory } from './eta/protocol/foundationProviderBridge';
import {fetchGeminiCatalog} from './eta/geminiModelCatalog';
import { normalizeBaseUrl } from './eta/protocol/providerUrls';
import { anthropicVersion } from './eta/protocol/providerRequestHeaders';
import { ModelReasoningCapabilities } from './eta/protocol/providerTypes';

export interface HttpGetOptions { timeoutMs:number; maxBytes:number; rejectAccepted:boolean }
export interface HttpTransport { post(url: string, headers: Record<string,string>, body: string): Promise<string>; get?(url: string, headers: Record<string,string>, options?:HttpGetOptions): Promise<string>; stream?(url:string,headers:Record<string,string>,body:string,onChunk:(chunk:string)=>boolean|void,onStatus?:(status:number)=>void):Promise<void>; cancel(): void }
import { normalizedGeminiId,validGeminiModelId } from './eta/geminiModelCapabilities';
export interface ModelSettings extends RequestBodies,ProviderDeployment { elapsedClock?:()=>number;  purpose?:import('./eta/protocol/providerTypes').ProviderPurpose; anthropicVersion?:string; contextWindow?:number;autoCompactionEnabled?:boolean;contextCompaction?:import('./eta/context/textContextRunner').TextContextOptions; sessionId?:string;providerId?:string;providerSourceType?:string;thinkingEnabled?:boolean;reasoningCapabilities?:ModelReasoningCapabilities|null;systemPrompt?:string; baseUrl: string; model: string; apiKey: string; screenshots: boolean; allowInsecureHttp?: boolean; streaming?: boolean; protocol?:ModelProtocol; maxOutputTokens?:number; reasoningEffort?:string;extraHeaders?:Record<string,string> }
export const field = (type: string, description: string): Record<string,unknown> => ({type, description});
const observation = field('string','最近一次观察返回的 observation.id');
export function tool(name: string, description: string, properties: Record<string,unknown>, required: string[]): Record<string,unknown> {
  return {type:'function',function:{name,description,parameters:{type:'object',properties,required,additionalProperties:false}}};
}
export const TOOLS = [
  tool('observe_screen','读取当前页面控件，并按配置附带截图。操作前使用。',{},[]),
  tool('tap_element','点击当前观察中的控件；返回新页面。',{observation_id:observation,node_id:field('integer','控件 ID')},['observation_id','node_id']),
  tool('tap','按当前截图像素坐标点击；返回新页面。',{observation_id:observation,x:field('number','横坐标'),y:field('number','纵坐标')},['observation_id','x','y']),
  tool('swipe','滑动；坐标基于当前观察的屏幕像素。',{observation_id:observation,x1:field('number','起点横坐标'),y1:field('number','起点纵坐标'),x2:field('number','终点横坐标'),y2:field('number','终点纵坐标')},['observation_id','x1','y1','x2','y2']),
  tool('input_text','在指定可编辑控件输入文本，随后检查页面。',{observation_id:observation,node_id:field('integer','可编辑控件 ID'),text:field('string','输入内容，最多 1000 字符')},['observation_id','node_id','text']),
  tool('back','返回上一页。',{observation_id:observation},['observation_id']),
  tool('home','返回桌面。',{observation_id:observation},['observation_id']),
  tool('launch_app','启动已知应用入口，不猜测包名；不知道时从桌面操作。',{bundle:field('string','应用 bundleName'),ability:field('string','入口 abilityName')},['bundle','ability']),
  tool('long_press','长按当前观察中的位置。',{observation_id:observation,x:field('number','横坐标'),y:field('number','纵坐标')},['observation_id','x','y']),
  tool('drag','拖动当前页面对象。',{observation_id:observation,x1:field('number','起点横坐标'),y1:field('number','起点纵坐标'),x2:field('number','终点横坐标'),y2:field('number','终点纵坐标')},['observation_id','x1','y1','x2','y2']),
  tool('scroll','滚动明确的容器。多个容器必须指定 node_id；返回目标变化证据。',{observation_id:observation,node_id:field('integer','滚动容器 ID'),direction:{type:'string',enum:['up','down','left','right']}},['observation_id','direction']),
  tool('wait_for','有限等待页面出现指定文本；超时不表示内容不存在。',{text:field('string','目标文本'),timeout_ms:field('integer','100–10000毫秒，默认5000')},['text']),
  tool('wait','等待页面加载，最长 3 秒，再返回新观察。',{milliseconds:field('integer','100 到 3000')},['milliseconds'])
];

/** Accept a base URL or the full endpoint; never silently change a provider host. */
export function modelEndpoint(settings: ModelSettings, kind: 'chat' | 'models' = 'chat'): string {
  const value = normalizeBaseUrl(settings.baseUrl);
  if (/[\s\\?#\u0000-\u001f\u007f]/.test(value)) throw new Error('模型 API 地址无效：不能包含空白、查询参数或片段');
  const match = /^(https?):\/\/([^/]+)(\/.*)?$/.exec(value);
  if (!match || match[2].includes('@') || !/^(?:[a-zA-Z0-9.-]+|\[[0-9a-fA-F:]+\])(?::[0-9]{1,5})?$/.test(match[2])) throw new Error('模型 API 地址必须为 HTTPS，例如 https://api.example.com/v1');
  const port = /:([0-9]+)$/.exec(match[2]);
  if (port && (Number(port[1]) < 1 || Number(port[1]) > 65535)) throw new Error('API 端口无效');
  if (match[1] !== 'https' && !settings.allowInsecureHttp) throw new Error('默认仅允许 HTTPS；本地 HTTP 服务需手动开启明文连接');
  if(settings.protocol==='gemini'&&settings.geminiVertex){
    const root=vertexModelRoot(settings);
    if(kind==='models')return root;
  }
  let base = value.replace(/\/(?:chat\/completions|responses|messages|interactions)$/, '');
  if(settings.protocol==='anthropic'){base=base.replace(/\/v1$/,'');if(kind==='models')return base+'/v1/models';}
  return base + (kind === 'chat' ? '/chat/completions' : '/models');
}
function headers(settings: ModelSettings): Record<string,string> {
  if (/[\r\n\u0000]/.test(settings.apiKey)) throw new Error('API Key 包含无效字符');
  const result: Record<string,string> = {'Content-Type':'application/json'};
  if(settings.apiKey.trim()){if(settings.protocol==='anthropic')result['x-api-key']=settings.apiKey.trim();else if(settings.protocol==='gemini')result['x-goog-api-key']=settings.apiKey.trim();else result.Authorization='Bearer '+settings.apiKey.trim();}
  if(settings.protocol==='anthropic')result['anthropic-version']=anthropicVersion(settings.anthropicVersion)||'2023-06-01';
  return result;
}
// GeminiModelCatalog.testVertexConnection uses countTokens rather than generating a reply.
export async function testVertexConnection(settings:ModelSettings,io:HttpTransport):Promise<string>{
  if(!settings.geminiVertex||settings.protocol!=='gemini')throw Error('VERTEX_CONFIG_INVALID');
  if(!settings.apiKey.trim())throw Error('VERTEX_KEY_REQUIRED');
  if(!settings.model.trim())throw Error('VERTEX_MODEL_REQUIRED');
  modelEndpoint(settings);
  const url=vertexInference(settings,settings.model,false).replace(/:generateContent$/,':countTokens');
  const response=await io.post(url,{...headers(settings),...safeHeaders(settings.extraHeaders),Accept:'application/json',
    'Content-Type':'application/json; charset=utf-8'},JSON.stringify({contents:[{role:'user',parts:[{text:'ping'}]}]}));
  const result=parse(response);
  if(typeof result?.totalTokens!=='number'||!Number.isFinite(result.totalTokens)||result.totalTokens<0)throw Error('VERTEX_COUNT_INVALID');
  return normalizedGeminiId(settings.model);
}
function parse(raw: string): any {
  try { return JSON.parse(raw); } catch (_) { throw new Error('服务返回的内容不是有效 JSON，请检查接口地址'); }
}
export interface ModelList { ids: string[]; partial: boolean;metadata?:ModelMetadata[] }
export async function fetchModels(settings: ModelSettings, transport: HttpTransport): Promise<ModelList> {
  if (!transport.get) throw new Error('当前传输不支持模型列表，请手动输入模型 ID');
  const base=modelEndpoint(settings,'models');
  if(settings.protocol==='gemini'&&settings.geminiVertex){
    // Vertex uses the Google publisher catalog. The AI Studio /models endpoint
    // has a different API and would ignore the project scope.
    const response=parse(await transport.get(base,headers(settings)));
    const list=response?.publisherModels??response?.models;
    if(!Array.isArray(list))throw Error('VERTEX_CONFIG_INVALID');
    const ids:string[]=[];
    for(const entry of list){
      const name=typeof entry?.name==='string'?normalizedGeminiId(entry.name):'';
      if(validGeminiModelId(name)&&!ids.includes(name))ids.push(name);
    }
    return {ids,partial:!!response.nextPageToken};
  }
  if(settings.protocol==='gemini'){const metadata=await fetchGeminiCatalog({...settings,id:settings.providerId,baseUrl:base.replace(/\/models$/,'')},new RunControl(),(url,h)=>transport.get!(url,h));if(!metadata.length)throw Error('没有可选模型，请手动输入模型 ID');return {ids:metadata.map(m=>m.id),metadata,partial:false};}
  const metadata:ModelMetadata[]=[];const ids: string[] = [];const seen=new Set<string>();const cursors=new Set<string>();
  let url=base,partial=false;
  for(;;) {
    const data=parse(await transport.get(url,{...headers(settings),...safeHeaders(settings.extraHeaders)}));
    if(!Array.isArray(data?.data))throw new Error('服务未提供标准模型列表，请手动输入模型 ID');
    for(const row of data.data) {
      if(typeof row?.id==='string'&&row.id.trim()&&!seen.has(row.id)) {
        seen.add(row.id);ids.push(row.id);metadata.push(metadataFor(row,row.id));
      }
    }
    if(!data.has_more) {partial=Boolean(data.next);break;}
    const cursor=data.last_id||data.data[data.data.length-1]?.id;
    if(typeof cursor!=='string'||!cursor||cursors.has(cursor)){partial=true;break;}
    cursors.add(cursor);
    // Never follow a server-supplied URL with the user's bearer token.
    url=base+'?after='+encodeURIComponent(cursor)+'&limit=100';
  }
  if (!ids.length) throw new Error('没有可选模型，请手动输入模型 ID');
  return {ids,partial,metadata};
}
/** This probe sends synthetic text only; returned tools are validated, never executed. */
export async function testModel(settings: ModelSettings, transport: HttpTransport): Promise<string> {
  const probeTools = [tool('connection_check','Connection test only. Return {ok:true}.',{ok:{type:'boolean',enum:[true]}},['ok'])];
  const response = await new OpenAIClient(settings, transport, probeTools).complete([
    {role:'user',content:'Call connection_check with ok=true exactly once. This is a connection test; do not call any other tool.'}
  ], new RunControl());
  if (response.finishReason === 'length') throw new Error('测试回复被截断，尚未验证工具调用');
  const calls = response.message.tool_calls || [];
  if (calls.length !== 1 || calls[0].function.name !== 'connection_check') return '接口可用，但未验证 Tool Calling；执行手机任务前请换用支持工具调用的模型';
  const args = parse(calls[0].function.arguments);
  if (!args || args.ok !== true || Object.keys(args).length !== 1) throw new Error('测试工具参数无效，尚未验证工具调用');
  return '文本接口与工具调用测试通过；截图理解能力仍需实际任务验证';
}
export class OpenAIClient implements ModelClient {
  private requested=false;
  private sessionId = 'request-' + Date.now().toString(36) + '-' + Math.random().toString(36).slice(2);
  constructor(private settings: ModelSettings, private transport: HttpTransport, private tools: Record<string,unknown>[] = TOOLS,
    private projectMessages?:(messages:Message[])=>Message[]) {}
  cancel(): void { this.transport.cancel(); }
  async compactAfterTools(messages:Message[],inputTokens:number,control:RunControl):Promise<Message[]>{
    const config=this.settings,context=config.contextCompaction;
    if(!context||!config.autoCompactionEnabled||!config.contextWindow||inputTokens<config.contextWindow*0.85)return messages;
    const event={operationId:context.operationId,before:inputTokens};
    try{
      context.onCompaction?.({...event,phase:'started'});
      const next=await compactFoundationHistory(config,modelEndpoint(config).replace(/\/chat\/completions$/,''),this.transport,messages,control,context.operationId);
      control.check();
      if(next!==messages){
        context.carriedToolSummary=true;
        context.onCompaction?.({...event,phase:'completed'});
        return next;
      }
    }catch(_){
      control.check();
      context.onCompaction?.({...event,phase:'failed',reasonCode:'CONTEXT_SUMMARY_FAILED'});
    }
    return messages;
  }
  async complete(messages: Message[], control: RunControl, onText?: (text:string)=>void,onReasoning?:(text:string)=>void): Promise<ModelReply> {
    control.check();
    if(this.settings.systemPrompt?.trim())messages=[{role:'system',content:this.settings.systemPrompt.trim()},...messages.filter(m=>m.role!=='system')];
    // Project the role card only for the outward request. Never retain its
    // depth or post-history instructions in the mutable tool loop / checkpoints.
    if(this.projectMessages)messages=this.projectMessages(messages);
    if (!this.settings.model.trim()) throw new Error('请填写模型名称');
    const base=modelEndpoint(this.settings).replace(/\/chat\/completions$/,'');
    if(this.settings.protocol==='gemini'&&(this.settings.geminiGenerateContent||this.settings.geminiVertex)){
      return completeProtocol('gemini',base,this.settings,this.transport,this.tools,messages,control,onText||(()=>{}),onReasoning||(()=>{}));
    }
    const context=this.settings.contextCompaction;
    const afterFirstRequest=this.requested;
    this.requested=true;
    return completeFoundationProvider({...this.settings,contextCompaction:context?{...context,afterFirstRequest}:undefined,sessionId:this.settings.sessionId||this.sessionId},base,this.transport,this.tools,messages,control,onText,onReasoning);
  }
}
