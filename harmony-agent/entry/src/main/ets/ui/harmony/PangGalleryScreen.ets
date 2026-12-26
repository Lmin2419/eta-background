// Local PANG gallery: only committed app-local artifact metadata, never webpage execution.
import { LengthMetrics } from '@kit.ArkUI';
import { ConversationDocument } from '../../core/conversations';
import { ArtifactKind, CatalogResult, CatalogEntry, localArtifactCatalog } from '../../core/eta/presentation/localArtifactCatalog';
import { localGalleryView, localGallerySourceId, GalleryView } from '../../core/eta/presentation/localGalleryView';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../eta/components/MiuixScaffoldPage';

@Component
export struct PangGalleryScreen {
  // Root must supply its already-loaded ConversationRepository.snapshot and existing local select action.
  readSnapshot: () => ConversationDocument | null = () => null;
  onOpenSource: (id: string) => Promise<boolean> = async (_id: string) => false;
  onBack: () => void = () => {};
  @State private catalog: CatalogResult = { entries: [], complete: true };
  @State private query: string = '';
  @State private kind: ArtifactKind | null = null;
  @State private pages: number = 1;
  @State private available: boolean = false;
  @State private opening: boolean = false;
  @State private failed: boolean = false;
  private generation: number = 0;

  aboutToAppear(): void { this.generation++; this.opening = false; this.refresh(); }
  aboutToDisappear(): void { this.generation++; this.catalog = { entries: [], complete: true }; this.query = ''; }

  private refresh(): void {
    const document = this.readSnapshot();
    this.available = document !== null;
    this.catalog = document ? localArtifactCatalog(document) : { entries: [], complete: true };
    this.pages = 1;
  }
  private view(): GalleryView { return localGalleryView(this.catalog, this.query, this.kind, this.pages); }
  private async open(entry: CatalogEntry): Promise<void> {
    if (this.opening) return;
    this.failed = false;
    const latest = this.readSnapshot();
    const id = latest ? localGallerySourceId(latest, entry) : null;
    if (id === null) { this.refresh(); this.failed = true; return; }
    const generation = this.generation;
    this.opening = true;
    try {
      const selected = await this.onOpenSource(id);
      if (generation === this.generation && !selected) this.failed = true;
    } catch (_) {
      if (generation === this.generation) this.failed = true;
    } finally {
      if (generation === this.generation) this.opening = false;
    }
  }
  private category(kind: ArtifactKind): Resource {
    switch (kind) {
      case 'page': return $r('app.string.pang_gallery_page');
      case 'graphic': return $r('app.string.pang_gallery_graphic');
      case 'chart': return $r('app.string.pang_gallery_chart');
      default: return $r('app.string.pang_gallery_table');
    }
  }
  @Builder private filter(label: Resource, value: ArtifactKind | null) {
    Button({ type: ButtonType.Normal }) {
      Text(label).fontSize(T.Callout).fontColor(this.kind === value ? $r('app.color.pang_on_primary_button') : $r('app.color.pang_text_primary'))
    }.constraintSize({ minHeight: S.MinTouchTarget, minWidth: S.MinTouchTarget })
      .padding({left:S.Md,right:S.Md,top:S.Sm,bottom:S.Sm})
      .borderRadius(R.Md).backgroundColor(this.kind === value ? $r('app.color.pang_primary_button') : $r('app.color.pang_surface_raised'))
      .onClick(() => { this.kind = value; this.pages = 1; })
  }
  @Builder private item(entry: CatalogEntry) {
    Button({ type: ButtonType.Normal }) {
      Column({space:S.Sm}) {
        Text(this.category(entry.reference.kind)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
        if (entry.title.length > 0) {
          Text(entry.title).fontSize(T.Headline).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
        } else {
          Text($r('app.string.pang_gallery_untitled')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
        }
        Text($r('app.string.pang_gallery_open')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      }.width('100%').alignItems(HorizontalAlign.Start)
    }.width('100%').constraintSize({ minHeight:S.MinTouchTarget }).padding(S.Lg)
      .borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface')).enabled(!this.opening)
      .onClick(() => { void this.open(entry); })
  }

  @Builder private content() {
    Column({space:S.Md}) {
      Text($r('app.string.pang_gallery_scope')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
      if (!this.available) {
        Text($r('app.string.pang_gallery_unavailable')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
      } else {
        TextInput({placeholder:$r('app.string.pang_gallery_search'),text:this.query})
          .fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface'))
          .constraintSize({minHeight:S.MinTouchTarget}).borderRadius(R.Lg)
          .onChange((value:string) => { this.query=value; this.pages=1; })
        Flex({wrap:FlexWrap.Wrap,space:{ main:LengthMetrics.vp(S.Sm), cross:LengthMetrics.vp(S.Sm) }}) {
          this.filter($r('app.string.pang_gallery_all'),null)
          this.filter($r('app.string.pang_gallery_chart'),'chart')
          this.filter($r('app.string.pang_gallery_table'),'table')
          this.filter($r('app.string.pang_gallery_page'),'page')
          this.filter($r('app.string.pang_gallery_graphic'),'graphic')
        }.width('100%')
        if (!this.catalog.complete) {
          Text($r('app.string.pang_gallery_partial')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
        }
        if (this.failed) {
          Text($r('app.string.pang_gallery_missing')).fontSize(T.Body).fontColor($r('app.color.pang_danger'))
        }
        if (this.view().entries.length === 0) {
          Text($r('app.string.pang_gallery_empty')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))
        }
        ForEach(this.view().entries,(entry:CatalogEntry) => {this.item(entry)},(entry:CatalogEntry) => entry.id)
        if (this.view().more) {
          Button($r('app.string.pang_gallery_more')).fontSize(T.Callout).constraintSize({minHeight:S.MinTouchTarget})
            .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_raised'))
            .onClick(() => { this.pages++; })
        }
      }
      Button($r('app.string.pang_gallery_refresh')).fontSize(T.Callout).constraintSize({minHeight:S.MinTouchTarget})
        .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_raised'))
        .enabled(!this.opening).onClick(() => { this.failed=false; this.refresh(); })
    }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Lg)
  }
  build() {
    MiuixScaffoldPage({title:$r('app.string.pang_gallery_title'),alignContentTop:true,onBack:this.onBack,content:() => {this.content();}})
  }
}
