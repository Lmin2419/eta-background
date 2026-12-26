import test from 'node:test';
import assert from 'node:assert/strict';
import { localDocumentPreviewName } from '../entry/src/main/ets/core/attachment/localDocumentPreview';
import { attachmentMimeForName, ATTACHMENT_MAX_SINGLE_BYTES, AttachmentPreviewSelection,
  SelectedAttachmentMetadata } from '../entry/src/main/ets/core/attachment/selectedAttachmentPreview';

const root='file://docs/storage/Users/currentUser/';
test('only selected document local folders, one decoded filename and expected type; no URI returned',()=>{
  assert.deepEqual(localDocumentPreviewName(root+'Download/fixture.PNG'),
    {displayName:'fixture.PNG',expectedMime:'image/png'});
  assert.deepEqual(localDocumentPreviewName(root+'Documents/%E5%90%88%E6%88%90%20%E5%90%8D.pdf'),
    {displayName:'合成 名.pdf',expectedMime:'application/pdf'});
  assert.deepEqual(localDocumentPreviewName(root+'Documents/fixture.txt'),
    {displayName:'fixture.txt',expectedMime:'text/plain'});
  const preview=localDocumentPreviewName(root+'Documents/fixture.txt');
  assert.ok(preview);assert.equal(Object.keys(preview).sort().join(','),'displayName,expectedMime');
});

test('unknown provider, cloud, media, other user, absolute URL and paths rejected',()=>{
  for(const uri of ['https://synthetic.invalid/fixture.png','/Documents/fixture.png',
    'file://media/Photo/fixture.jpg','file://docs/storage/Users/otherUser/Download/a.png',
    'file://com.example.other/base/a.png','file://docs/storage/Users/currentUser/CloudDrive/a.png',
    root+'Pictures/a.png',root+'Documents/folder/a.png',root+'Download/',root+'Download/a.exe',
    root+'Download/a.png?query=fixture',root+'Download/a.png#fragment']){
    assert.equal(localDocumentPreviewName(uri),undefined,uri);
  }
});

test('malformed or ambiguous encoding, traversal and misleading names fail before open',()=>{
  for(const path of ['Download/../Documents/a.png','Documents/%2e%2e/a.png','Documents/a%2Fb.png',
    'Documents/a%5Cb.png','Documents/a%252Fb.png','Documents/bad%00.png',
    'Documents/bad%E2%80%AE.png','Documents/%ZZ.png','Documents/.hidden/a.png','Documents/sub//a.png',
    'Documents/%20file.png','Documents/a%20.png','Documents/file.png%20','Documents/a%3Fb.png']){
    // Space immediately before the extension is a valid ordinary filename, not ambiguity.
    if(path==='Documents/a%20.png'){assert.ok(localDocumentPreviewName(root+path));continue;}
    assert.equal(localDocumentPreviewName(root+path),undefined,path);
  }
});

test('expected extension is not format proof; actual bounded signature still required and no source bytes survive',()=>{
  const target=localDocumentPreviewName(root+'Download/expected.png');
  assert.ok(target);
  const selection=new AttachmentPreviewSelection();
  const bad:SelectedAttachmentMetadata={displayName:target.displayName,mimeType:target.expectedMime,
    sizeBytes:32,header:new Uint8Array(32)};
  assert.equal(selection.complete(selection.begin(),[bad]),'rejected');
  assert.equal(selection.snapshot().length,0);
  const valid=new Uint8Array(32);
  valid.set([137,80,78,71,13,10,26,10,0,0,0,13,73,72,68,82,0,0,0,16,0,0,0,8]);
  const g=selection.begin();
  assert.equal(selection.complete(g,[{...bad,header:valid}]),'accepted');
  valid.fill(0);
  const result=selection.snapshot()[0];
  assert.deepEqual(Object.keys(result).sort(),['displayName','id','mimeType','sizeBytes','status']);
  assert.equal(result.status,'preflight-only');
  selection.clear();
  assert.equal(selection.complete(g,[bad]),'stale');
  assert.deepEqual(selection.snapshot(),[]);
});

test('existing single-file size cap exported and never rounded or guessed; filename whitelist',()=>{
  assert.equal(ATTACHMENT_MAX_SINGLE_BYTES,4000000);
  assert.equal(attachmentMimeForName('a.JPG'),'image/jpeg');
  assert.equal(attachmentMimeForName('a.zip'),undefined);
  assert.equal(attachmentMimeForName('../a.txt'),undefined);
});
