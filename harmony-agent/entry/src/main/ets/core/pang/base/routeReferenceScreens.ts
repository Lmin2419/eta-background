// Read-only reference screenshot filename inventory; NOT evidence of Harmony implementation.
// Android reference ZIP SHA256 98427fb229435c0af1fd0104e65a5a53011bde766026db5378d9858a7fa9e883.
// 530 PNG members total; 56 distinct page-*.png names; other 474 images include detail/hub scenarios.
import { PANG_ANDROID_ROUTE_NAMES,PANG_UNREGISTERED_ANDROID_ROUTES } from './routeContract';

export const PANG_REFERENCE_PAGE_KEYS = [
  'ActionSafety','ActionTimeline','AppearanceSettings','AssistantOverlaySettings','AssistantSettings','Browser',
  'CharacterDetail','CharacterEditor','CharacterMemory','CharacterPersona','Characters','CommonTasks',
  'CommunityCatalog','CommunityCatalogProvider','ContextCompactionSettings','ConversationTitleSettings','DataBackup','DesktopBridgeSettings',
  'DesktopSchedules','DesktopSessions','EvidenceStorage','ImageGenGallery','ImageGenSettings','IslandCalibration',
  'LinuxEnvironment','LinuxFiles','LocalDiagnostics','McpServerDetail','McpServers','Memory',
  'ModelPresets','ModelProviderDetail','ModelProviderNew','ModelProviders','Onboarding','Permissions',
  'ScheduledTaskDetail','ScheduledTaskEditor','ScheduledTasks','Settings','SettingsCategory','SettingsSearch',
  'SharedFolders','Skills','SpeechOss','SpeechRecognition','SpeechSettings','SpeechSynthesis',
  'Subagents','SystemEnhance','Tasks','Terminal','Tools','Usage',
  'WebToolsSettings','Workspace',
] as const;

// Exact filename identity only. These counts must never be called implemented or visually matched.
export const PANG_REFERENCE_SCREEN_COUNTS = Object.freeze({
  routeNames: PANG_ANDROID_ROUTE_NAMES.length + PANG_UNREGISTERED_ANDROID_ROUTES.length,
  registeredMetadata: PANG_ANDROID_ROUTE_NAMES.length,
  excludedMetadata: PANG_UNREGISTERED_ANDROID_ROUTES.length,
  exactPageReferences: PANG_REFERENCE_PAGE_KEYS.length,
  registeredExactPageReferences: PANG_ANDROID_ROUTE_NAMES.filter(name=>PANG_REFERENCE_PAGE_KEYS.some(ref=>ref===name)).length,
  excludedExactPageReferences: PANG_UNREGISTERED_ANDROID_ROUTES.filter(name=>PANG_REFERENCE_PAGE_KEYS.some(ref=>ref===name)).length,
});
export const PANG_REGISTERED_WITHOUT_EXACT_PAGE_REFERENCE = PANG_ANDROID_ROUTE_NAMES.filter(
  name=>!PANG_REFERENCE_PAGE_KEYS.some(ref=>ref===name));
