// Harmony port for app/src/main/kotlin/io/github/mangi/eta/data/repository/AgentMemoryRepository.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). Uses existing RuntimeDatabase atomic writes; does not switch conversation storage.
import {textSha256} from './TextSha256';
import {AgentMemoryRepository} from '../core/eta/memory/agentMemoryRepository';
import {RuntimeDatabase,DatabaseDocumentStorage} from './RuntimeStorage';
export function createEtaMemoryRepository(db:RuntimeDatabase):AgentMemoryRepository{return new AgentMemoryRepository(new DatabaseDocumentStorage(db,'eta_memory_md'),textSha256,new DatabaseDocumentStorage(db,'eta_memory_enabled'));}
