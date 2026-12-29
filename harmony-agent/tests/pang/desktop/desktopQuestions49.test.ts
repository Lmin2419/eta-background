import test from 'node:test';
import assert from 'node:assert/strict';
import {activeQuestion,addQuestion,blankAnswers,projectQuestions,toggleOption,typeAnswer,reviewAnswer,validAnswers} from '../../../entry/src/main/ets/core/pang/desktop/desktopQuestions';
const ask={id:'q1',sessionId:'s1',callId:'c',questions:[
  {id:'format',question:'Format?',options:[{label:'Markdown'},{label:'PDF'}]},
  {id:'parts',question:'Parts?',multiSelect:true,options:[{label:'progress'},{label:'risks'}]},
  {id:'review',question:'Plan?',options:[{label:'Approve'},{label:'Revise'}],intent:{kind:'plan-review',approve:'Approve'}}
]};
const target=activeQuestion(ask)!;
test('desktop questions separate typed and chosen single answers, multi-select keeps both',()=>{
  const picked=blankAnswers(target);
  const [one,many,plan]=target.items;
  picked[0]=toggleOption(one,typeAnswer(one,picked[0],'cancelled'),'Markdown');
  assert.equal(picked[0].custom,undefined);
  assert.deepEqual(toggleOption(one,picked[0],'PDF').selected,['PDF']);
  assert.deepEqual(typeAnswer(one,picked[0],'html').selected,[]);
  picked[1]=toggleOption(many,toggleOption(many,typeAnswer(many,picked[1],'cost'),'progress'),'risks');
  assert.deepEqual(picked[1],{id:'parts',selected:['progress','risks'],custom:'cost'});
  assert.deepEqual(toggleOption(many,picked[1],'progress').selected,['risks']);
  const feedback=typeAnswer(plan,picked[2],' change this ');
  picked[2]=reviewAnswer(plan,feedback,false)!;
  assert.deepEqual(picked[2],{id:'review',selected:['Revise'],custom:'change this'});
  assert.deepEqual(reviewAnswer(plan,feedback,true),{id:'review',selected:['Approve'],custom:undefined});
  assert.equal(reviewAnswer({...plan,approve:''},feedback,true),null);
  assert.ok(validAnswers(target,picked));
  assert.equal(validAnswers(target,picked.slice(0,2)),false);
  assert.equal(validAnswers(target,[{id:'format',selected:['arbitrary']},...picked.slice(1)]),false);
});
test('desktop questions survive unrelated projections and never submit a waiting call through reply',()=>{
  const row={callId:ask.callId,state:'continued',questions:ask.questions};
  const deferred=projectQuestions([],'s1',{active:[row]});
  assert.equal(deferred[0].questionId,'');
  assert.deepEqual(projectQuestions([],'s1',{active:[{...row,state:'waiting'}]}),[]);
  assert.deepEqual(projectQuestions(deferred,'s2',{active:[]}),deferred);
  assert.deepEqual(projectQuestions(deferred,'s1',{active:[]}),[]);
  assert.deepEqual(addQuestion(deferred,target),[target]);
  assert.deepEqual(addQuestion([target],target),[target]);
  assert.deepEqual(projectQuestions([target],'s1',{active:[row]}),[target]);
  assert.equal(activeQuestion({...ask,questions:[ask.questions[0],ask.questions[0]]}),null);
});
