// Ported from agent/browser/BrowserDomScripts.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Read visible text nodes without serializing form values, script bodies or hidden nodes.
export function readableScript(offset:number,maxChars:number):string{
  if(!Number.isInteger(offset)||offset<0||offset>200000||!Number.isInteger(maxChars)||maxChars<256||maxChars>12000)throw Error('INVALID_ARGUMENT');
  return `(()=>{
    const state={remainingNodes: 8000, deadline: Date.now() + 750, visited:0, left:200000, truncated:false};
    const parts=[];
    const boundedString=(value,max)=>String(value).slice(0,max);
    const visible=node=>{const style=getComputedStyle(node);return style.visibility!=='hidden'&&style.display!=='none'&&style.opacity!=='0'&&!node.hidden;};
    const absolute=value=>{
      try{
        const parsed=new URL(value,document.baseURI);
        if(parsed.username||parsed.password||!['http:','https:'].includes(parsed.protocol))return '';
        return boundedString(parsed.href,320);
      }catch{return '';}
    };
    const emit=value=>{
      if(!value||state.truncated)return;
      let piece=String(value).slice(0,state.left);
      if(piece.length<value.length){state.truncated=true;if(/[\\uD800-\\uDBFF]$/.test(piece))piece=piece.slice(0,-1);}
      state.left-=piece.length;parts.push(piece);
    };
    const visit=(node,depth)=>{
      if(state.truncated||!node)return;
      state.visited++;
      if(--state.remainingNodes<0||state.visited%64===0&&Date.now()>state.deadline||state.left<=0||depth>60){state.truncated=true;return;}
      if(node.nodeType===3){emit(String(node.nodeValue||'').slice(0,state.left+1).replace(/\\s+/g,' '));return;}
      if(node.nodeType!==1||!visible(node))return;
      const tag=node.tagName;
      if(['SCRIPT','STYLE','NOSCRIPT','TEMPLATE','INPUT','TEXTAREA','SELECT'].includes(tag))return;
      const block=['P','DIV','ARTICLE','SECTION','MAIN','BR','LI','TR','H1','H2','H3','H4','H5','H6'].includes(tag);
      if(block)emit('\\n');
      const href=tag==='A'&&node.getAttribute('href')?absolute(node.getAttribute('href')):'';
      if(href)emit('[');
      for(let child=node.firstChild;child&&!state.truncated;child=child.nextSibling)visit(child,depth+1);
      if(href)emit(']('+href+')');
      if(block)emit('\\n');
    };
    const target=document.querySelector('main,article,[role=main]');
    visit(target&&visible(target)?target:document.body,0);
    const source=parts.join('').replace(/\\n{3,}/g,'\\n\\n').trim();
    const start=Math.min(${offset},source.length);
    let end=Math.min(start+${maxChars},source.length);
    if(end<source.length&&end>start&&/[\\uD800-\\uDBFF]/.test(source[end-1]))end--;
    if(start>0&&/[\\uDC00-\\uDFFF]/.test(source[start]||''))throw Error('INVALID_ARGUMENT');
    return JSON.stringify({text:source.slice(start,end),offset:start,text_length:source.length,
      returned_chars:end-start,next_offset:end<source.length?end:null,source_truncated:state.truncated,
      truncated:state.truncated||end<source.length,visited_nodes:state.visited});
  })()`;
}

export function scrollScript(direction:string,amount:number):string{
  if(!['up','down'].includes(direction)||!Number.isInteger(amount)||amount<1||amount>2147483647)throw Error('INVALID_ARGUMENT');
  return `(()=>{
    const findPrimaryInnerScroller=()=>{
      const root=document.scrollingElement||document.documentElement;
      if(root.scrollHeight>root.clientHeight+1)return root;
      let cursor=document.elementFromPoint(innerWidth/2,innerHeight/2);
      while(cursor&&cursor!==root){
        if(cursor.scrollHeight>cursor.clientHeight+1&&['scroll','auto'].includes(getComputedStyle(cursor).overflowY))return cursor;
        cursor=cursor.parentElement;
      }
      return root;
    };
    const el=findPrimaryInnerScroller(),before=el.scrollTop;
    const max_scroll=Math.max(0,el.scrollHeight-el.clientHeight);
    el.scrollTo({top:Math.min(max_scroll,Math.max(0,before+(${direction==='down'?amount:-amount}))),behavior: 'instant'});
    const after=el.scrollTop;
    return JSON.stringify({before,after,max_scroll,moved:Math.abs(after-before)>0,
      at_top:after<=1,at_bottom:after>=max_scroll-1});
  })()`;
}
