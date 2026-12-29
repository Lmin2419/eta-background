import test from 'node:test';
import assert from 'node:assert/strict';
import { boundImagePan,imageScale,privatePhotoPath } from '../../../entry/src/main/ets/core/pang/chat/chatImage';

test('pinch scaling clamps overshoot and permits only the painted extent of the image to pan',()=>{
  assert.equal(imageScale(0.1),0.85);
  assert.equal(imageScale(2.5),2.5);
  assert.equal(imageScale(10),4);
  assert.deepEqual(boundImagePan(400,800,1,1,200,200),{x:0,y:0});
  assert.deepEqual(boundImagePan(400,800,2,2.5,800,100),{x:300,y:0});
  assert.deepEqual(boundImagePan(400,800,0.25,2.5,-800,-800),{x:-50,y:-600});
  assert.deepEqual(boundImagePan(800,400,2,2,224,108),{x:224,y:108});
});

test('the photo chooser receives decoded images only from private attachment or generation storage',()=>{
  const base='/app/files';
  assert.ok(privatePhotoPath(base+'/generated-images/first.png',base));
  for(const suffix of ['jpg','jpeg','heic','heif','gif','bmp','webp','png']){
    assert.ok(privatePhotoPath(base+'/chat-attachments/chat/a.'+suffix,base));
  }
  for(const file of ['other/a.png','generated-images/../secrets.png','generated-images/a.txt',
    'chat-attachments/../a.png','chat-attachments/%2e%2e/a.jpg','chat-attachments/group/a.pdf',
    'chat-attachments/group/sub/a.png','chat-attachments/group/a\\b.jpg']){
    assert.equal(privatePhotoPath(base+'/'+file,base),false,file);
  }
  assert.equal(privatePhotoPath(base+'2/generated-images/image.png',base),false);
});
