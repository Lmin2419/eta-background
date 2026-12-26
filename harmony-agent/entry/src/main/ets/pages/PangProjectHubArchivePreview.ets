// Independent Previewer-only actual component and synthetic local repository; no product route.
import {ProjectHubArchivePreviewFixture} from '../core/pang/library/projectHubArchivePreviewFixture';
import {PangProjectsHubTab} from '../ui/pang/library/PangProjectsHubTab';
import {registerEtaFonts} from '../platform/EtaFonts';
@Entry
@Component
struct PangProjectHubArchivePreview {
 private fixture:ProjectHubArchivePreviewFixture=new ProjectHubArchivePreviewFixture();
 @State private ready:boolean=false;
 aboutToAppear():void{registerEtaFonts(this.getUIContext());AppStorage.setOrCreate('darkTheme',false);void this.load();}
 private async load():Promise<void>{await this.fixture.initialize();this.ready=true;}
 build(){Column(){if(this.ready){PangProjectsHubTab({readSnapshot:()=>this.fixture.snapshot(),onCreate:(name:string)=>this.fixture.create(name),onRename:(id:string,name:string)=>this.fixture.rename(id,name),onMove:(id:string,projectId:string|null)=>this.fixture.move(id,projectId),onOpenSource:(id:string)=>this.fixture.select(id),newChatAvailable:false})}}.width('100%').height('100%')}
}
