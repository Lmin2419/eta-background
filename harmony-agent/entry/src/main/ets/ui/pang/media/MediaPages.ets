import { SpeechOssScreen } from './SpeechOssScreen';
import { ImageGenPages } from './ImageGenPages';
import { SpeechSettingsScreen } from './SpeechSettingsScreen';
// 语音、画图、文件线的页面都从这里挂出来，只有这条线改它。
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
@Component
export struct MediaPages {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  /** 页面名是 routes/media.ts 里登记的那个；同一层不会变。 */
  name:string='';
  argument:string='';
  build(){
    // 每一页写成一段 if(this.name==='页面名'){ 页面组件 }，样子照 ui/pang/model/ModelPages.ets。
    Column(){
      if(this.name==='ImageGenSettings'||this.name==='ImageGenGallery'){ImageGenPages({controller:this.controller,name:this.name})}
      if(this.name==='SpeechOss'){SpeechOssScreen({controller:this.controller})}
      if(this.name==='SpeechSettings'||this.name==='SpeechRecognition'||this.name==='SpeechSynthesis'){
        SpeechSettingsScreen({voice:this.state.voice,route:this.name,controller:this.controller})
      }
    }.width('100%').height('100%')
  }
}
