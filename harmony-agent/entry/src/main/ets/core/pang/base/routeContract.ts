// PANG 41 local navigation metadata. Android reference AppRoute.kt:
// bc97071646536047e93e2c1f2ca8a19f68e89816; read-only names/presentation contract.
// 每条线的页面从这里登记，照 docs/43 第 3 节接进应用。
export const PANG_SETTINGS_CATEGORY_KEYS = [
  'Models','Conversation','Tools','PhoneTasks','Computer','Assistant',
  'Permissions','General','About'
] as const;
export type PangSettingsCategoryKey = typeof PANG_SETTINGS_CATEGORY_KEYS[number];

export type PangRouteLine = 'shell'|'chat'|'model'|'library'|'data'|'media'|'tasks'|'tools'|'desktop';
export type PangRoutePresentation = 'page'|'window';
export type PangExistingLocalCallback = 'home'|'settings'|'appearance'|'memory'|'providers'|
  'providerDetail'|'localUsage'|'localDiagnostics';

// Frozen Android reference classification used by routeReferenceScreens. Product additions are below.
export const PANG_ANDROID_ROUTE_NAMES = [
  'Home','Browser','Tools','WebToolsSettings','ImageGenSettings','ImageGenGallery',
  'ArtifactLibrary','Skills','Tasks','ScheduledTasks','ScheduledTaskDetail','ScheduledTaskEditor',
  'Subagents','ConversationTitleSettings','ModelPresets','ContextCompactionSettings',
  'Characters','CharacterDetail','CharacterEditor','CharacterPersona','CharacterMemory',
  'Permissions','Settings','SettingsCategory','SettingsSearch','Usage','Onboarding',
  'AssistantSettings','AppearanceSettings','LocalDiagnostics','SpeechSettings',
  'SpeechRecognition','SpeechSynthesis','SpeechOss','DataBackup','Memory','ModelProviders',
  'CommunityCatalog','CommunityCatalogProvider','McpServers','McpServerDetail','McpServerHost',
  'McpServerCalls','ModelProviderDetail','ModelProviderNew','DesktopSessions','DesktopChat',
  'DesktopBridgeSettings','DesktopSchedules'
] as const;
// Product line pages can now include the sandboxed workspace. This leaves the
// original handover reference inventory and its screen counts reproducible.
export const PANG_PRODUCT_ROUTES = [...PANG_ANDROID_ROUTE_NAMES,'Workspace','EvidenceStorage','AssistantOverlaySettings','ActionSafety','ActionTimeline'] as const;
export type PangAndroidRouteName = typeof PANG_PRODUCT_ROUTES[number];

// Unregistered at the reference snapshot only. Runtime validation uses PANG_PRODUCT_ROUTES.
export const PANG_UNREGISTERED_ANDROID_ROUTES = [
  'Terminal','CommonTasks','AssistantOverlaySettings','SystemEnhance','ActionSafety',
  'ActionTimeline','IslandCalibration','EvidenceStorage','LinuxEnvironment','SharedFolders',
  'Workspace','LinuxFiles'
] as const;

export interface PangRouteDeclaration {
  readonly name: PangAndroidRouteName;
  readonly line: PangRouteLine;
  readonly presentation: PangRoutePresentation;
  readonly argument: 'none'|'local-id'|'category'|'local-id-optional'|'reserved-typed';
  readonly available: boolean;
  readonly existingLocalCallback: PangExistingLocalCallback|null;
  /** 页面已经写在自己那条线的 <线>Pages.ets 里，可以打开。 */
  readonly linePage?: true;
  /** 这一页在设置里对应哪一行（安卓 SettingsCategory.kt 的字符串名）；页面能打开了，那一行才出现。 */
  readonly settingsRow?: string;
}
export function isPangSettingsCategoryKey(value:unknown):value is PangSettingsCategoryKey{
  return typeof value==='string' && PANG_SETTINGS_CATEGORY_KEYS.some(key=>key===value);
}
