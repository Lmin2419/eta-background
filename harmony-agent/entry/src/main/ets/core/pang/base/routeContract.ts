// PANG 41 local navigation metadata. Android reference AppRoute.kt:
// bc97071646536047e93e2c1f2ca8a19f68e89816; read-only names/presentation contract.
// No route execution, dynamic provider, external target or capability integration.
export const PANG_SETTINGS_CATEGORY_KEYS = [
  'Models','Conversation','Tools','PhoneTasks','Computer','Assistant',
  'Permissions','General','About'
] as const;
export type PangSettingsCategoryKey = typeof PANG_SETTINGS_CATEGORY_KEYS[number];

export type PangRouteLine = 'shell'|'chat'|'model'|'library'|'data'|'media'|'tasks'|'tools'|'desktop';
export type PangRoutePresentation = 'page'|'window';
export type PangExistingLocalCallback = 'home'|'settings'|'appearance'|'memory'|'providers'|
  'providerDetail'|'localUsage'|'localDiagnostics';

// Android AppRoute names eligible for metadata. Unavailable routes have no callback.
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
export type PangAndroidRouteName = typeof PANG_ANDROID_ROUTE_NAMES[number];

// Explicitly unregistered: system/Linux and excluded C/action/evidence capabilities.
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
}
export function isPangSettingsCategoryKey(value:unknown):value is PangSettingsCategoryKey{
  return typeof value==='string' && PANG_SETTINGS_CATEGORY_KEYS.some(key=>key===value);
}
