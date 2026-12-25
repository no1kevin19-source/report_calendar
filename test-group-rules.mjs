// Local emulators ONLY. No credentials, tokens, or production data are written to disk.
import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
const project = 'demo-report-calendar';
const root = `http://127.0.0.1:8085/v1/projects/${project}/databases/(default)/documents`;
const prefix = `projects/${project}/databases/(default)/documents/`;
let count = 0;
async function user(label, anonymous = false) {
  const body = anonymous ? { returnSecureToken: true } : {
    email: `${label}-${Date.now()}@example.test`, password: 'Test-only-password-42!', returnSecureToken: true
  };
  const r = await fetch('http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=emulator', {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body)
  });
  assert.equal(r.status, 200); const data = await r.json();
  return { uid: data.localId, token: data.idToken };
}
function value(v) {
  if (typeof v === 'string') return { stringValue: v };
  if (typeof v === 'boolean') return { booleanValue: v };
  if (typeof v === 'number') return { integerValue: String(v) };
  if (Array.isArray(v)) return { arrayValue: { values: v.map(value) } };
  return { mapValue: { fields: fields(v) } };
}
function fields(o) { return Object.fromEntries(Object.entries(o).map(([k,v]) => [k,value(v)])); }
function write(path, data, exists, timestamp = true) {
  const w = { update: { name: prefix + path, fields: fields(data) }, currentDocument: { exists } };
  if (timestamp) w.updateTransforms = [{ fieldPath: 'updatedAt', setToServerValue: 'REQUEST_TIME' }];
  return w;
}
async function request(label, u, path, method, body, allowed) {
  const r = await fetch(root + path, { method, headers: {
    'Content-Type': 'application/json', ...(u ? { Authorization: `Bearer ${u.token}` } : {})
  }, ...(body ? { body: JSON.stringify(body) } : {}) });
  const text = await r.text();
  assert.equal(r.status, allowed ? 200 : 403, `${label}: HTTP ${r.status} ${text.slice(0,600)}`);
  count++; return text ? JSON.parse(text) : null;
}
const commit = (label,u,w,ok) => request(label,u,':commit','POST',{writes:w},ok);
const get = (label,u,p,ok) => request(label,u,'/'+p,'GET',null,ok);
const owner = await user('leader'), member = await user('member'), outsider = await user('outside'), anon = await user('anon',true);
const id = randomBytes(16).toString('hex'), gid = 'groups/'+id;
let group = {id, name:'QA group', ownerUid:owner.uid, members:[owner.uid], names:{[owner.uid]:'Leader'}, blocked:[]};
await commit('cannot create group without invite',owner,[write(gid,group,false)],false);
await commit('create group and invitation atomically',owner,[write(gid,group,false),write('groupInvites/'+id,{groupId:id,ownerUid:owner.uid},false,false)],true);
await get('owner reads group',owner,gid,true);
await get('outsider cannot read members',outsider,gid,false);
await get('legacy invitation no longer accessible',outsider,'groupInvites/'+id,false);
await get('anonymous cannot read invite',anon,'groupInvites/'+id,false);
await get('signed out cannot read invite',null,'groupInvites/'+id,false);
await request('cannot enumerate invitations',outsider,'/groupInvites','GET',null,false);
const query = uid => ({structuredQuery:{from:[{collectionId:'groups'}],where:{fieldFilter:{field:{fieldPath:'members'},op:'ARRAY_CONTAINS',value:value(uid)}}}});
await request('members query allowed',owner,':runQuery','POST',query(owner.uid),true);
await request('query another member denied',outsider,':runQuery','POST',query(owner.uid),false);
await request('unfiltered group query denied',owner,':runQuery','POST',{structuredQuery:{from:[{collectionId:'groups'}]}},false);
let joined = {...group,members:[owner.uid,member.uid],names:{...group.names,[member.uid]:'Member'}};
await commit('member cannot join by id alone',member,[write(gid,joined,true)],false);
const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const short = Array.from(randomBytes(5), b=>alphabet[b%32]).join('');
const other = (short[0] === 'Z' ? 'A' : 'Z') + short.slice(1);
const lookup = 'shortInvites/'+short, pointer='groupCodes/'+id;
const pair = (s, exists=false) => [write('shortInvites/'+s,{groupId:id},false),write(pointer,{code:s},exists)];
await commit('no unpaired invite',owner,[write(lookup,{groupId:id},false)],false);
await commit('no unpaired pointer',owner,[write(pointer,{code:short},false)],false);
await commit('outsider cannot issue',outsider,pair(short),false);
await commit('anonymous cannot issue',anon,pair(short),false);
await commit('invalid length',owner,pair(short+'A'),false);
await commit('invalid symbols',owner,pair('I0O1Z'),false);
await commit('cannot inject extra fields',owner,[write(lookup,{groupId:id,admin:true},false),pair(short)[1]],false);
await commit('cannot set expiry manually',owner,[write(lookup,{groupId:id,updatedAt:10},false,false),pair(short)[1]],false);
await commit('owner creates short invite',owner,pair(short),true);
const memberProof = (code,exists=false)=>write('guestPasses/'+member.uid,{groupId:id,code},exists);
await commit('group ID is not a code',member,[write(gid,joined,true),memberProof(id)],false);
await commit('member joins with current proof',member,[write(gid,joined,true),memberProof(short)],true);
group=joined;
await get('member reads group',member,gid,true);
await commit('existing member cannot write a fresh pass',member,[write(gid,joined,true),memberProof(short,true)],false);
await get('owner sees group code',owner,pointer,true);
await get('outsider cannot read group code',outsider,pointer,false);
assert.equal((await get('login can resolve exact short code',outsider,lookup,true)).fields.groupId.stringValue,id);
await get('guest resolves live code',anon,lookup,true);
await get('guest cannot see group before joining',anon,gid,false);
await request('guest cannot enumerate codes',anon,'/shortInvites','GET',null,false);
await request('signed out cannot list groups',null,'/groups','GET',null,false);
const passPath = 'guestPasses/'+anon.uid;
const proof = (code,exists=false) => write(passPath,{groupId:id,code},exists);
const guestGroup = () => ({...group,members:[...group.members,anon.uid],names:{...group.names,[anon.uid]:'학생'}});
const guestJoin = () => write(gid,guestGroup(),true);
await commit('guest cannot join by id',anon,[guestJoin()],false);
await commit('cannot write pass alone',anon,[proof(short)],false);
await commit('wrong code rejected',anon,[guestJoin(),proof(other)],false);
await commit('pass belongs to current uid',anon,[guestJoin(),write('guestPasses/'+owner.uid,{groupId:id,code:short},false)],false);
await commit('empty nickname rejected',anon,[write(gid,{...guestGroup(),names:{...group.names,[anon.uid]:'   '}},true),proof(short)],false);
const guestId=randomBytes(16).toString('hex');
await commit('guest cannot create group',anon,[write('groups/'+guestId,{...group,id:guestId,ownerUid:anon.uid,members:[anon.uid],names:{[anon.uid]:'Me'}},false),write('groupInvites/'+guestId,{groupId:guestId,ownerUid:anon.uid},false,false)],false);
await get('signed out cannot resolve',null,lookup,false);
await request('no listing short invites',owner,'/shortInvites','GET',null,false);
await request('no listing group codes',owner,'/groupCodes','GET',null,false);
await commit('member cannot rotate code',member,pair(other,true),false);
await commit('cannot overwrite existing invite',member,[write(lookup,{groupId:id},true)],false);
await commit('cannot delete active invite',owner,[{delete:prefix+lookup}],false);
// Age the active code without changing the current group pointer.
for (const [path, data] of [[lookup,{groupId:id}],[pointer,{code:short}]]) {
  const expired=write(path,data,true,false);
  expired.update.fields.updatedAt={timestampValue:'2020-01-01T00:00:00Z'};
  await commit('seed expired '+path,{token:'owner'},[expired],true);
}
await get('years-old current invite accepted',outsider,lookup,true);
await get('years-old current invite accepted for guest',anon,lookup,true);
const oldGuest = await user('oldGuest',true);
await commit('guest enters using old current code',oldGuest,[
  write(gid,{...group,members:[...group.members,oldGuest.uid],names:{...group.names,[oldGuest.uid]:'학생'}},true),
  write('guestPasses/'+oldGuest.uid,{groupId:id,code:short},false)],true);
await commit('old guest leaves',oldGuest,[write(gid,group,true)],true);
await commit('owner rotates code',owner,pair(other,true),true);
await get('new invite after rotation',outsider,'shortInvites/'+other,true);
await get('retired invite denied for guest',anon,lookup,false);
await commit('retired guest invite denied',anon,[guestJoin(),proof(short)],false);
await get('retired invite still denied',member,lookup,false);
group = {...group, name:'Updated group'};
await commit('owner changes group name',owner,[write(gid,group,true)],true);
group = {...group, names:{...group.names,[member.uid]:'Updated member'}};
await commit('member changes own display name',member,[write(gid,group,true)],true);
group = {...group, names:{...group.names,[owner.uid]:'Admin'}};
await commit('owner changes own display name',owner,[write(gid,group,true)],true);
group = {...group, names:{...group.names,[owner.uid]:'Leader'}};
await commit('owner restores display name',owner,[write(gid,group,true)],true);
await commit('cannot add someone else',member,[write(gid,{...group,members:[...group.members,outsider.uid],names:{...group.names,[outsider.uid]:'Other'}},true)],false);
await commit('cannot change leader',member,[write(gid,{...group,ownerUid:member.uid},true)],false);
await commit('cannot rename group',member,[write(gid,{...group,name:'Hijacked'},true)],false);
await commit('cannot change someone else name',member,[write(gid,{...group,names:{...group.names,[owner.uid]:'Hijacked'}},true)],false);
await commit('cannot remove leader',member,[write(gid,{...group,members:[member.uid],names:{[member.uid]:'Member'}},true)],false);
await commit('cannot inject member role field',member,[write(gid,{...group,admin:true},true)],false);
await commit('cannot delete group',owner,[{delete:prefix+gid}],false);
await commit('cannot overwrite invite',member,[write('groupInvites/'+id,{groupId:id,ownerUid:member.uid},true,false)],false);
const aid='task', taskPath=gid+'/assignments/'+aid;
let task={id:aid,groupId:id,ownerUid:owner.uid,visibility:'group',title:'Group task',subject:'Science',period:'1교시',detail:'Details',dueMillis:1790000000000,complete:false};
await commit('owner creates assignment',owner,[write(taskPath,task,false)],true);
await commit('guest atomic join',anon,[guestJoin(),proof(other)],true);
await get('guest cannot read pass',anon,passPath,false);
await get('guest cannot read pointer',anon,pointer,false);
await get('guest member reads group',anon,gid,true);
await get('guest member reads task',anon,taskPath,true);
await request('guest lists tasks',anon,'/'+gid+'/assignments','GET',null,true);
await request('guest own groups',anon,':runQuery','POST',query(anon.uid),true);
await request('guest cannot list all groups',anon,'/groups','GET',null,false);
await request('guest cannot query others',anon,':runQuery','POST',query(owner.uid),false);
await commit('guest member cannot create task',anon,[write(gid+'/assignments/new',{...task,id:'new',ownerUid:anon.uid},false)],false);
await commit('guest member cannot edit task',anon,[write(taskPath,{...task,complete:true},true)],false);
await commit('guest member cannot delete task',anon,[{delete:prefix+taskPath}],false);
await commit('guest cannot delete group',anon,[{delete:prefix+gid}],false);
await commit('guest cannot issue code',anon,pair('QW7E4',true),false);
await commit('guest cannot take over',anon,[write(gid,{...guestGroup(),ownerUid:anon.uid},true)],false);
await commit('guest cannot rename group',anon,[write(gid,{...guestGroup(),name:'Other'},true)],false);
await commit('guest cannot rename leader',anon,[write(gid,{...guestGroup(),names:{...guestGroup().names,[owner.uid]:'Other'}},true)],false);
await commit('guest cannot add fields',anon,[write(gid,{...guestGroup(),admin:true},true)],false);
const {blocked,...incomplete}=guestGroup();
await commit('guest cannot omit fields',anon,[write(gid,incomplete,true)],false);
for (const name of ['x'.repeat(61),42,'']) {
  await commit('invalid guest name',anon,[write(gid,{...guestGroup(),names:{...group.names,[anon.uid]:name}},true)],false);
}
await commit('guest cannot forge timestamp',anon,[write(gid,{...guestGroup(),updatedAt:1},true,false)],false);
await commit('guest renames self',anon,[write(gid,{...guestGroup(),names:{...group.names,[anon.uid]:'학생2'}},true)],true);
await commit('guest leaves',anon,[write(gid,group,true)],true);
await commit('stale pass denied',anon,[guestJoin()],false);
await commit('guest may rejoin on fresh proof',anon,[guestJoin(),proof(other,true)],true);
await commit('guest leaves again',anon,[write(gid,group,true)],true);
const blockedGuest = await user('guest2',true);
const newGroupId = randomBytes(16).toString('hex');
const newGroupPath = 'groups/'+newGroupId;
const newGroup = {id:newGroupId,name:'Class B',ownerUid:owner.uid,members:[owner.uid],names:{[owner.uid]:'Leader'},blocked:[]};
await commit('second group',owner,[write(newGroupPath,newGroup,false),write('groupInvites/'+newGroupId,{groupId:newGroupId,ownerUid:owner.uid},false,false)],true);
const guestB={...newGroup,members:[owner.uid,blockedGuest.uid],names:{...newGroup.names,[blockedGuest.uid]:'학생B'}};
const proofB = (code,exists=false) => write('guestPasses/'+blockedGuest.uid,{groupId:newGroupId,code},exists);
await commit('cross-group code denied',blockedGuest,[write(newGroupPath,guestB,true),proofB(other)],false);
const codeB = other.slice(0,4)+(other[4]==='C'?'D':'C');
await commit('second invite',owner,[write('shortInvites/'+codeB,{groupId:newGroupId},false),write('groupCodes/'+newGroupId,{code:codeB},false)],true);
await commit('guest enters class B',blockedGuest,[write(newGroupPath,guestB,true),proofB(codeB)],true);
await get('guest B cannot access A assignments',blockedGuest,taskPath,false);
await commit('leader removes guest',owner,[write(newGroupPath,{...newGroup,blocked:[blockedGuest.uid]},true)],true);
await get('blocked guest cannot read group',blockedGuest,newGroupPath,false);
await commit('blocked guest with active invite denied',blockedGuest,[write(newGroupPath,guestB,true),proofB(codeB,true)],false);
for (const [label,u,allowed] of [['owner',owner,true],['member',member,true],['outside',outsider,false],['anonymous',anon,false],['signedout',null,false]]) {
  await get(label+' reads task',u,taskPath,allowed);
  await request(label+' lists tasks',u,'/'+gid+'/assignments','GET',null,allowed);
  if (u !== owner) {
    await commit(label+' cannot create task',u,[write(gid+'/assignments/new',{...task,id:'new',ownerUid:u?.uid??'none'},false)],false);
    await commit(label+' cannot modify task',u,[write(taskPath,{...task,title:'Changed',ownerUid:u?.uid??'none'},true)],false);
    await commit(label+' cannot toggle completion',u,[write(taskPath,{...task,complete:true},true)],false);
    await commit(label+' cannot delete task',u,[{delete:prefix+taskPath}],false);
  }
}
await commit('owner edits and completes',owner,[write(taskPath,{...task,title:'Edited',complete:true},true)],true);
for (const [label,change] of [
  ['extra photos',{photos:['content://private']}],['wrong visibility',{visibility:'public'}],['wrong group',{groupId:'other'}],
  ['wrong id',{id:'wrong'}],['wrong owner',{ownerUid:member.uid}],['long title',{title:'x'.repeat(201)}],
  ['empty title',{title:''}],['long subject',{subject:'x'.repeat(101)}],['long detail',{detail:'x'.repeat(10001)}],
  ['negative date',{dueMillis:-1}],['string date',{dueMillis:'tomorrow'}],['string complete',{complete:'yes'}]
]) {
  await commit(label+' update denied',owner,[write(taskPath,{...task,...change},true)],false);
  await commit(label+' create denied',owner,[write(gid+'/assignments/bad',{...task,id:'bad',...change},false)],false);
}
await commit('group payload cannot leak into public collection',owner,[write('assignments/task',task,false)],false);
await commit('member voluntarily leaves',member,[write(gid,{...group,members:[owner.uid],names:{[owner.uid]:'Leader'}},true)],true);
await get('left member loses access',member,taskPath,false);
await commit('old proof cannot be reused',member,[write(gid,group,true)],false);
await commit('retired code fails for member',member,[write(gid,group,true),memberProof(short,true)],false);
await commit('left member can rejoin with invite',member,[write(gid,group,true),memberProof(other,true)],true);
const kicked={...group,members:[owner.uid],names:{[owner.uid]:'Leader'},blocked:[member.uid]};
await commit('leader removes and blocks member',owner,[write(gid,kicked,true)],true);
await get('removed member loses access',member,taskPath,false);
await commit('removed member cannot rejoin',member,[write(gid,{...kicked,members:group.members,names:group.names},true),memberProof(other,true)],false);
await commit('removed member cannot clear block',member,[write(gid,group,true)],false);
await commit('owner deletes assignment',owner,[{delete:prefix+taskPath}],true);
const legacyPath='assignments/'+id;
const legacy={...task,id,visibility:'public'};
delete legacy.groupId;
await commit('public create retired',owner,[write(legacyPath,legacy,false)],false);
await commit('seed historical assignment',{token:'owner'},[write(legacyPath,legacy,false)],true);
await commit('public update retired',owner,[write(legacyPath,legacy,true)],false);
const ownQuery={structuredQuery:{from:[{collectionId:'assignments'}],where:{fieldFilter:{field:{fieldPath:'ownerUid'},op:'EQUAL',value:value(owner.uid)}}}};
for (const who of [owner,member,anon,null]) {
  await get('historical assignment read',who,legacyPath,who===owner);
  await request('only own legacy query',who,':runQuery','POST',ownQuery,who===owner);
}
await request('unfiltered legacy list denied',owner,':runQuery','POST',{structuredQuery:{from:[{collectionId:'assignments'}]}},false);
await commit('foreign delete denied',member,[{delete:prefix+legacyPath}],false);
await commit('own delete allowed',owner,[{delete:prefix+legacyPath}],true);
const remove = path=>({delete:prefix+path});
for (const path of [pointer,'groupInvites/'+id,gid]) {
  await commit('other account cannot delete '+path,outsider,[remove(path)],false);
  await commit('owner may not detach metadata alone '+path,owner,[remove(path)],false);
}
const removeGroup = [remove(pointer),remove('groupInvites/'+id),remove(gid)];
await commit('other account cannot delete entire group',outsider,removeGroup,false);
await commit('owner removes group and metadata together',owner,removeGroup,true);
await get('deleted group code is unusable',member,'shortInvites/'+other,false);
await commit('guest pass cannot be removed by another member',owner,[remove(passPath)],false);
await commit('guest can delete own proof',anon,[remove(passPath)],true);
await commit('member can delete own proof',member,[remove('guestPasses/'+member.uid)],true);
await commit('missing proof cleanup is idempotent',member,[remove('guestPasses/'+member.uid)],true);
console.log(`PASS: ${count} group-rule integration cases against local Auth/Firestore emulators only.`);
