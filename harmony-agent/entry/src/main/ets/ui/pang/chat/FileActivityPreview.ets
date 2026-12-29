// Ported from ui/components/FileActivityPresentation.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FileActivityRow,WorkspaceActivity,inlineFileRows } from '../../../core/pang/chat/fileActivity';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { FileActivityCardActions } from './FileActivityCard';
import { settingText } from '../shell/SettingText';

@Component
export struct FileActivityPreview {
  @Prop @Watch('refresh') entry:WorkspaceActivity;
  @State private rows:FileActivityRow[]=[];
  aboutToAppear():void{this.refresh();}
  private refresh():void{this.rows=inlineFileRows(this.entry);}
  private title():Resource{
    switch(this.entry.kind){
      case 'append':return $r('app.string.file_activity_title_append',this.entry.path);
      case 'edit':return $r('app.string.file_activity_title_edit',this.entry.path);
      case 'write':return $r('app.string.file_activity_title_write',this.entry.path);
      case 'read':return $r('app.string.file_activity_title_read',this.entry.path);
      case 'grep':return $r('app.string.file_activity_title_grep',this.entry.query||'');
      case 'glob':return $r('app.string.file_activity_title_glob',this.entry.query||'');
      case 'stat':return $r('app.string.file_activity_title_stat',this.entry.path);
      default:return $r('app.string.file_activity_title_list',settingText(this.getUIContext(),'desktop_workspaces'));
    }
  }
  build(){
    Column({space:6}){
      Text(this.title()).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary')).width('100%')
        .maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis}).id('workspace-activity-title')
      if(!this.rows.length){
        Text(this.entry.kind==='list'?$r('app.string.trace_file_dir_empty'):$r('app.string.trace_file_no_files'))
          .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
      }else{
        Column(){
          ForEach(this.rows,(line:FileActivityRow,index:number)=>{
            Row({space:8}){
              if(line.no){Text(line.no).fontFamily('monospace').fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary'))}
              Text(line.mark+line.text).fontFamily('monospace').fontSize(T.Footnote).layoutWeight(1)
                .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
                .fontColor(line.mark==='+'?$r('app.color.eta_status_success'):line.mark==='-'?$r('app.color.eta_status_error'):$r('app.color.pang_text_primary'))
            }.width('100%').constraintSize({minHeight:20})
          },(line:FileActivityRow,index:number)=>String(index)+line.no+line.mark+line.text)
        }.width('100%').padding(8).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(10)
      }
      FileActivityCardActions({entry:this.entry})
    }.width('100%').padding({top:6,bottom:6}).alignItems(HorizontalAlign.Start).id('workspace-activity-preview')
  }
}
