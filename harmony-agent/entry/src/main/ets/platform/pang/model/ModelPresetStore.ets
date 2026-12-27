// Uses the existing fixed RuntimeDatabase documents transaction; no new table or version.
import { RuntimeDatabase, DatabaseDocumentStorage } from '../../RuntimeStorage';
import { ModelPresetRepository } from '../../../core/pang/model/modelPresets';
export function createModelPresetRepository(db:RuntimeDatabase,uuid:()=>string):ModelPresetRepository{
  return new ModelPresetRepository(new DatabaseDocumentStorage(db,'pang_model_presets_v1'),uuid);
}
