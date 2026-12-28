// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaFonts.kt @ 3b1794d (font registration only).
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { previewCatalog } from '../core/pang/model/previewCatalogAsset';
import { util } from '@kit.ArkTS';
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';
import { LongImagePaletteInput } from '../ui/pang/data/PangLongImageMemoryPreview';

/** DevEco preview and headless UI tests (tests/ui): the production Eta shell with in-memory data and a fake model. Not in main_pages.json. */
@Entry
@Component
struct FoundationPreview {
  @State private state: ShellState = emptyShellState();
  private controller = previewController(false,undefined,undefined,undefined,async()=>{
    if(previewCatalog)return previewCatalog;
    const context=this.getUIContext().getHostContext();
    if(!context)throw Error('Bundled catalog unavailable');
    return util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(
      await context.resourceManager.getRawFileContent('catalog/models-dev-api.json'));
  });
  private unsubscribe: (() => void) | undefined;
  aboutToAppear(): void {
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme', false);
    this.unsubscribe = this.controller.subscribe((): void => { this.state = this.controller.shellProperties(); });
    void this.controller.initialize();
  }
  aboutToDisappear(): void { this.unsubscribe?.(); }
  onBackPress(): boolean { return this.controller.back(); }
  // Dedicated Previewer synthetic input, exact light tokens from existing bitmap fixture.
  private longImagePalette():LongImagePaletteInput{return {paperArgb:0xFFFFFFFF,inkArgb:0xFF1A1A19,secondaryArgb:0xFF555450,questionArgb:0xFFF0EFEC,userLabel:'我'};}
  build() { Column() { AgentAppShell({ state: this.state, keyboardVisible: false, preview: true, controller: this.controller,readLongImagePreviewFixturePalette:()=>this.longImagePalette() }) }.width('100%').height('100%') }
}
