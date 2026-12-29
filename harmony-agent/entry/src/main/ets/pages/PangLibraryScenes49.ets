// Test-only unregistered parity scene. LibraryScenes39Test with real persisted card shapes.
import { ChatTurn, ConversationDocument } from '../core/conversations';
import { ArtifactLibraryScreen } from '../ui/pang/data/ArtifactLibraryScreen';
import { registerEtaFonts } from '../platform/EtaFonts';
@Entry
@Component
struct PangLibraryScenes49 {
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',((this.getUIContext().getHostContext()?.resourceManager.getColorSync($r('app.color.pang_canvas').id)||0)&255)<125);
  }
  private source():ConversationDocument{
    const cards:string[]=["```chart\n{\"kind\": \"bar\", \"title\": \"工作室本周进度\", \"data\": [[\"A\", 20], [\"B\", 9], [\"C\", 17]]}\n```", "```csv\n日期,进度\n一月,18\n二月,20\n三月,21\n四月,22\n五月,23\n六月,24\n七月,25\n八月,26\n```", "```html\n<html><title>本地任务页面</title></html>\n```", "```chart\n{\"kind\": \"bar\", \"title\": \"非常长的标题用于验证完整阅读体验\", \"data\": [[\"D\", 5], [\"E\", 32], [\"F\", 13]]}\n```", ""];
    const turns:ChatTurn[]=cards.map((reply:string,index:number):ChatTurn=>{
      const turn:ChatTurn={id:'fixture-'+index,request:'',reply,mode:'chat',startedAt:5-index,endedAt:5-index,
        modelLabel:'preview',status:'completed',steps:[],notice:''};
      if(!reply)turn.steps.push({id:'notes',tool:'file_write',status:'completed',startedAt:1,
        detail:'notes.txt',argsLength:9});
      return turn;
    });
    const document:ConversationDocument={version:1,selectedId:'demo',conversations:[{id:'demo',title:'Library',
      profileId:'',mode:'chat',createdAt:1,updatedAt:1766450000000,turns:turns}]};
    return document;
  }
  build(){Column(){ArtifactLibraryScreen({readSnapshot:()=>this.source()})}.width('100%').height('100%')}
}
